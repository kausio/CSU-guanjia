package com.csu.dk.jwgl;


import com.csu.dk.core.CasClient;
import com.csu.dk.core.LoginGuard;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import java.io.IOException;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 正方教务系统（jsxsd）课表抓取。
 *
 * <p>两种方式：
 * <ol>
 *   <li>账号密码登录（{@link #loginAndFetchKb}）：按正方标准登录流程，若学校开启验证码则需要用户填写；</li>
 *   <li>粘贴 Cookie（{@link #fetchKbWithCookieHeader}）：从浏览器 F12 复制 {@code JSESSIONID=...}，立即可用，</li>
 * </ol>
 *
 * <p>注意：教务系统是 HTTP 明文，App 的 network_security_config 只为该域名放行明文。
 */
public final class JwglClient {

    public static final String BASE = "http://csujwc.its.csu.edu.cn";
    private static final String LOGIN_PAGE = BASE + "/jsxsd/";
    private static final String LOGIN_POST = BASE + "/jsxsd/xk/LoginToXk";
    private static final String MAIN_PAGE = BASE + "/jsxsd/framework/xsMain.jsp";
    private static final String KB_API = BASE + "/jsxsd/kbxx/getKbxx.do";
    /** 校历查看页：含各教学周的起止日期（用于推导开学第一周周一）。 */
    private static final String CALENDAR_PAGE =
            BASE + "/jsxsd/jxzl/jxzl_query?Ves632DSdyV=NEW_XSD_XLCX";
    private static final String CAPTCHA_URL = BASE + "/jsxsd/verifycode.servlet";
    private static final String SESS_URL = BASE + "/jsxsd/xk/LoginToXk?flag=sess";
    private static final String HOST = "csujwc.its.csu.edu.cn";
    /** 登录保护的键（教务系统）。 */
    public static final String LOGIN_SCOPE = "jwgl";

    private final HttpSession session;
    private boolean prepared;
    private final Object LOCK = new Object();
    private final JwglDiagnostics diagnostics = new JwglDiagnostics();
    private String lastAccount = "";
    private String lastPassword = "";

    public JwglClient(HttpSession session) {
        this.session = session;
    }

    /** 需要验证码（或验证码错误）时抛出，调用方应展示验证码图片让用户填写后重试。 */
    public static class CaptchaRequiredException extends JwglException {
        private static final long serialVersionUID = 1L;

        public CaptchaRequiredException(String message) {
            super(message);
        }
    }

    /** 登录失败等业务错误。 */
    public static class JwglException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public JwglException(String message) {
            super(message);
        }

        public JwglException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * 用教务账号密码登录并抓取课表 JSON。
     *
     * @param captcha 验证码，可为空
     * @param term    学年学期，形如 {@code 2026-2027-1}
     */
    public String loginAndFetchKb(String username, String password, String captcha, String term)
            throws IOException {
        LoginGuard.check(LOGIN_SCOPE);
        try {
            login(username, password, captcha);
        } catch (CaptchaRequiredException error) {
            LoginGuard.onFailure(LOGIN_SCOPE);
            int left = LoginGuard.attemptsLeft(LOGIN_SCOPE);
            if (left <= 0) {
                throw new CaptchaRequiredException(error.getMessage() + "（已连续失败 "
                        + LoginGuard.MAX_FAILURES + " 次，登录暂停 "
                        + LoginGuard.describe(LoginGuard.COOLDOWN_MS)
                        + "；建议先在浏览器登录一次确认密码）");
            }
            throw new CaptchaRequiredException(error.getMessage()
                    + "（还剩 " + left + " 次尝试，别连续试，避免账号被冻结）");
        } catch (JwglException error) {
            LoginGuard.onFailure(LOGIN_SCOPE);
            throw error;
        }
        LoginGuard.onSuccess(LOGIN_SCOPE);
        return fetchKb(term);
    }

    /** 已保存的会话 Cookie（登录成功后导出，用于下次免登录抓课表）。 */
    public String exportSessionCookies() {
        try {
            org.json.JSONArray array = session.exportCookies();
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < array.length(); i++) {
                org.json.JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String name = item.optString("name", "");
                String value = item.optString("value", "");
                String domain = item.optString("domain", "");
                if (name.isEmpty() || value.isEmpty()) {
                    continue;
                }
                if (!domain.isEmpty() && !domain.contains("csujwc")) {
                    continue;
                }
                if (builder.length() > 0) {
                    builder.append("; ");
                }
                builder.append(name).append('=').append(value);
            }
            return builder.toString();
        } catch (Exception error) {
            return "";
        }
    }

    /** 先访问登录页，取得会话（验证码图片与登录必须同一个会话）。 */
    public void prepareLogin() throws IOException {
        if (prepared) {
            diagnostics.add("登录页", "复用已获取的会话，Cookie=" + cookieSummary());
            return;
        }
        try {
            HttpResult result = session.get(LOGIN_PAGE, headers(null));
            prepared = true;
            diagnostics.add("登录页", "HTTP " + (result == null ? 0 : result.status)
                    + "，落地=" + JwglDiagnostics.maskUrl(result == null ? "" : result.url)
                    + "，Cookie=" + cookieSummary());
        } catch (IOException error) {
            diagnostics.add("登录页失败", "无法连接 " + BASE + "，" + error.getClass().getSimpleName());
            throw new JwglException("无法连接教务系统（" + BASE + "），请确认在校园网或学校 VPN 下", error);
        }
    }

    /**
     * 拉取验证码图片（JPEG）。返回空数组表示学校未开启验证码或拉取失败。
     */
    public byte[] fetchCaptcha() throws IOException {
        prepareLogin();
        Map<String, String> h = headers(LOGIN_PAGE);
        h.put("accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
        byte[] bytes = session.getBytes(CAPTCHA_URL + "?_t=" + System.currentTimeMillis(), h);
        diagnostics.add("验证码", "HTTP 200，字节数=" + bytes.length
                + "，Cookie=" + cookieSummary());
        if (bytes.length < 100) {
            diagnostics.add("验证码", "字节数过小，可能不是图片");
            return new byte[0];
        }
        // JPEG / PNG 头部校验
        boolean jpeg = (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8;
        boolean png = bytes.length > 8 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P';
        return jpeg || png ? bytes : new byte[0];
    }

    /** 仅登录（不抓课表）；验证码错误/登录未通过时抛 {@link CaptchaRequiredException}。 */
    /** 仅登录（不抓课表）；失败时抛带可读文案的异常，并记录脱敏诊断信息。 */
    public void login(String username, String password, String captcha) throws IOException {
        if (username == null || username.trim().isEmpty()) {
            throw new JwglException("请填写教务系统账号");
        }
        if (password == null || password.isEmpty()) {
            throw new JwglException("请填写教务系统密码");
        }
        final String account = username.trim();
        final String code = captcha == null ? "" : captcha.trim();
        lastAccount = account;
        lastPassword = password;
        diagnostics.add("登录开始", "账号长度=" + account.length() + "，验证码长度=" + code.length()
                + "，学期=" + "（由上层传入）");

        synchronized (LOCK) {
            prepareLogin();

            String sess = fetchSessCode();
            if ("no".equalsIgnoreCase(sess) || sess.isEmpty()) {
                diagnostics.add("sess 失效", "重新获取登录页后重试一次");
                prepared = false;
                prepareLogin();
                sess = fetchSessCode();
            }

            String encoded;
            if (sess.contains("#")) {
                String[] parts = sess.split("#");
                String scode = parts[0].trim();
                String sxh = parts.length > 1 ? parts[1].trim() : "";
                encoded = encodeCredentials(account, password, scode, sxh);
                diagnostics.add("加密串", "scode 长度=" + scode.length()
                        + "，sxh 长度=" + sxh.length() + "，encoded 长度=" + encoded.length());
            } else if ("no".equalsIgnoreCase(sess)) {
                diagnostics.add("会话失效", "sess 返回 no");
                throw new JwglException("教务系统会话失效，请关闭对话框重试");
            } else {
                encoded = com.csu.dk.core.Base64Codec.encode(account + "%%" + password);
                diagnostics.add("加密串", "未取到 scode/sxh，改用旧版 base64（长度=" + encoded.length() + "）");
            }

            // 策略 A：与浏览器完全一致 —— 只提交 encoded + RANDOMCODE
            LoginOutcome first = postLogin(encoded, code, false);
            if (first == LoginOutcome.SUCCESS) {
                return;
            }
            if (first == LoginOutcome.BAD_CREDENTIALS) {
                // 服务端已明确说凭据不对：立刻停手，避免再失败一次把账号试到锁定
                diagnostics.add("停止重试", "服务端明确回「用户名或密码错误」，不再尝试策略 B");
                throw new JwglException("教务系统提示「用户名或密码错误」。请确认使用的是"
                        + "「教务系统密码」（可能与统一身份认证密码不同，部分账号是身份证后 6 位），"
                        + "或改用「内置浏览器登录」/「粘贴 JSESSIONID」");
            }

            // 策略 B：部分校区/版本需要附带明文账号密码与「记住密码」标记
            diagnostics.add("策略 A 未通过", "改用策略 B（附带账号/密码字段与 jzmmid）");
            LoginOutcome second = postLogin(encoded, code, true);
            if (second == LoginOutcome.SUCCESS) {
                diagnostics.add("登录成功", "使用策略 B");
                return;
            }

            if (second == LoginOutcome.BAD_CREDENTIALS) {
                throw new JwglException("教务系统提示「用户名或密码错误」。请确认使用的是"
                        + "「教务系统密码」，或改用「内置浏览器登录」/「粘贴 JSESSIONID」");
            }
            if (second == LoginOutcome.LOGIN_PAGE) {
                throw new CaptchaRequiredException(
                        "登录未通过：请核对验证码；若失败两次请改用「内置浏览器登录」方式");
            }
            throw new JwglException("教务系统返回了无法识别的内容，请展开诊断信息查看");
        }
    }

    private enum LoginOutcome {
        SUCCESS,
        LOGIN_PAGE,
        /** 服务端明确回「用户名或密码错误」——再重试只会增加失败次数。 */
        BAD_CREDENTIALS,
        OTHER
    }

    /** 提交一次登录表单并判定结果（含脱敏诊断）。 */
    private LoginOutcome postLogin(String encoded, String randCode, boolean includePlainFields)
            throws IOException {
        Map<String, String> form = new LinkedHashMap<String, String>();
        form.put("encoded", encoded);
        form.put("RANDOMCODE", randCode);
        if (includePlainFields) {
            form.put("userAccount", lastAccount);
            form.put("userPassword", lastPassword);
            form.put("jzmmid", "1");
        }
        Map<String, String> loginHeaders = headers(LOGIN_PAGE);
        loginHeaders.put("content-type", "application/x-www-form-urlencoded");

        HttpResult result = session.postForm(LOGIN_POST, form, loginHeaders);
        int status = result == null ? 0 : result.status;
        String body = result == null || result.body == null ? "" : result.body;
        diagnostics.add("登录提交" + (includePlainFields ? "（B）" : "（A）"),
                "HTTP " + status + "，落地=" + JwglDiagnostics.maskUrl(result == null ? "" : result.url)
                        + "，会话 Cookie=" + cookieSummary()
                        + "，响应" + JwglDiagnostics.summarize(body, 120));

        if (result != null && (status == 301 || status == 302 || status == 303)) {
            String location = result.headers.get("location");
            diagnostics.add("重定向", "Location=" + JwglDiagnostics.maskUrl(location));
        }

        return classify(body);
    }

    /** 判定登录结果。 */
    private LoginOutcome classify(String body) {
        String text = body == null ? "" : body;
        if (text.trim().isEmpty()) {
            diagnostics.add("判定", "响应为空");
            return LoginOutcome.OTHER;
        }
        boolean badCredentials = text.contains("用户名或密码错误")
                || text.contains("密码错误") || text.contains("用户名不存在");
        boolean loginPage = text.contains("id=\"encoded\"") || text.contains("id='encoded'")
                || text.contains("id=\"userAccount\"") || text.contains("name=\"RANDOMCODE\"")
                || text.contains("xk/LoginToXk");
        boolean success = text.contains("xsMain") || text.contains("main.jsp")
                || text.contains("framework/xsMain") || text.contains("退出")
                || text.contains("window.location") || text.contains("top.location");
        diagnostics.add("判定", "登录页标记=" + loginPage + "，成功标记=" + success
                + "，凭据错误标记=" + badCredentials);
        if (success && !loginPage) {
            return LoginOutcome.SUCCESS;
        }
        if (badCredentials) {
            return LoginOutcome.BAD_CREDENTIALS;
        }
        return loginPage || success ? LoginOutcome.LOGIN_PAGE : LoginOutcome.OTHER;
    }

    /** 当前会话 Cookie 名称与长度（不含值）。 */
    private String cookieSummary() {
        try {
            org.json.JSONArray array = session.exportCookies();
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < array.length(); i++) {
                org.json.JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String name = item.optString("name", "");
                String value = item.optString("value", "");
                if (!name.toLowerCase().contains("jsessionid") && !name.toLowerCase().contains("route")) {
                    continue;
                }
                if (builder.length() > 0) {
                    builder.append("，");
                }
                builder.append(JwglDiagnostics.maskCookie(name, value));
            }
            return builder.length() == 0 ? "<无 JSESSIONID>" : builder.toString();
        } catch (Exception error) {
            return "<读取失败>";
        }
    }

    /** 诊断信息（供 UI 展示/复制）。 */
    public JwglDiagnostics diagnostics() {
        return diagnostics;
    }

    /** 取登录加密串：POST /jsxsd/xk/LoginToXk?flag=sess → {@code scode#sxh}；失败返回空。 */
    private String fetchSessCode() throws IOException {
        Map<String, String> h = headers(LOGIN_PAGE);
        h.put("content-type", "application/x-www-form-urlencoded; charset=UTF-8");
        h.put("x-requested-with", "XMLHttpRequest");
        HttpResult result = session.postForm(SESS_URL, new LinkedHashMap<String, String>(), h);
        String body = result == null || result.body == null ? "" : result.body.trim();
        diagnostics.add("sess 接口", "HTTP " + (result == null ? 0 : result.status)
                + "，长度=" + body.length() + "，含#=" + body.contains("#"));
        if ("no".equalsIgnoreCase(body)) {
            return "no";
        }
        if (body.contains("#") && body.length() > 8) {
            return body;
        }
        return "";
    }

    /**
     * 复刻教务系统 submitForm1 的加密：
     * 对 {@code 账号%%%密码} 逐字符处理，第 i 位后追加 scode 的前 sxh[i] 个字符。
     */
    public static String encodeCredentials(String account, String password, String scode, String sxh) {
        String code = account + "%%%" + password;
        StringBuilder out = new StringBuilder(code.length() * 2);
        String remaining = scode == null ? "" : scode;
        for (int i = 0; i < code.length(); i++) {
            if (i >= 50) {
                out.append(code.substring(i));
                break;
            }
            out.append(code.charAt(i));
            int take = 0;
            if (sxh != null && i < sxh.length()) {
                char ch = sxh.charAt(i);
                if (ch >= '0' && ch <= '9') {
                    take = ch - '0';
                }
            }
            if (take > remaining.length()) {
                take = remaining.length();
            }
            if (take > 0) {
                out.append(remaining, 0, take);
                remaining = remaining.substring(take);
            }
        }
        return out.toString();
    }

    /** 用浏览器里复制的 Cookie（如 {@code JSESSIONID=xxx}）直接抓课表。 */
    public String fetchKbWithCookieHeader(String cookieHeader, String term) throws IOException {
        if (cookieHeader == null || cookieHeader.trim().isEmpty()) {
            throw new JwglException("请粘贴 JSESSIONID");
        }
        for (String part : cookieHeader.trim().split(";")) {
            String piece = part.trim();
            int split = piece.indexOf('=');
            if (split <= 0) {
                continue;
            }
            String name = piece.substring(0, split).trim();
            String value = piece.substring(split + 1).trim();
            if (!name.isEmpty()) {
                session.addCookie(name, value, HOST);
            }
        }
        return fetchKb(term);
    }

    /**
     * 抓取指定学期的校历页 HTML（含各教学周星期日期），用于推导「开学第一周」。
     *
     * <p>参数与教务页面一致：{@code ?Ves632DSdyV=NEW_XSD_XLCX&xnxq01id=<学期>}。
     */
    public String fetchCalendar(String cookieHeader, String term) throws IOException {
        if (cookieHeader == null || cookieHeader.trim().isEmpty()) {
            throw new JwglException("请先登录教务");
        }
        for (String part : cookieHeader.trim().split(";")) {
            String piece = part.trim();
            int split = piece.indexOf('=');
            if (split <= 0) {
                continue;
            }
            String name = piece.substring(0, split).trim();
            String value = piece.substring(split + 1).trim();
            if (!name.isEmpty()) {
                session.addCookie(name, value, HOST);
            }
        }
        String effectiveTerm = term == null || term.trim().isEmpty() ? defaultTerm() : term.trim();
        String url = CALENDAR_PAGE + "&xnxq01id=" + encodeQuery(effectiveTerm);
        HttpResult result = session.get(url, headers(MAIN_PAGE));
        String body = result == null || result.body == null ? "" : result.body;
        diagnostics.add("校历页", "学期=" + effectiveTerm + "，HTTP "
                + (result == null ? 0 : result.status) + "，返回"
                + JwglDiagnostics.summarize(body, 100));
        return body;
    }

    private static String encodeQuery(String value) {
        try {
            return java.net.URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception error) {
            return "";
        }
    }
    /** 调用课表接口，返回原始 JSON 文本。 */
    public String fetchKb(String term) throws IOException {
        String effectiveTerm = term == null || term.trim().isEmpty() ? defaultTerm() : term.trim();
        Map<String, String> form = new LinkedHashMap<String, String>();
        form.put("xnxq01id", effectiveTerm);
        form.put("zc", "");
        Map<String, String> headers = headers(MAIN_PAGE);
        headers.put("x-requested-with", "XMLHttpRequest");
        headers.put("content-type", "application/x-www-form-urlencoded; charset=UTF-8");
        HttpResult result = session.postForm(KB_API, form, headers);
        String body = result == null || result.body == null ? "" : result.body;
        String trimmed = body.trim();
        diagnostics.add("课表接口", "学期=" + effectiveTerm + "，HTTP "
                + (result == null ? 0 : result.status) + "，返回" + JwglDiagnostics.summarize(body, 100));
        if (trimmed.startsWith("[")) {
            return trimmed;
        }
        if (trimmed.toLowerCase().contains("<html") && trimmed.contains("login")) {
            throw new JwglException("教务系统登录已失效，请重新登录或在对话框里粘贴新的 JSESSIONID");
        }
        if (trimmed.contains("验证码")) {
            throw new JwglException("教务系统要求验证码，请先在浏览器登录一次再重试");
        }
        if (trimmed.isEmpty()) {
            throw new JwglException("教务系统课表接口返回为空，可能登录已失效");
        }
        throw new JwglException("教务系统课表接口返回异常：" + abbreviate(trimmed));
    }

    private Map<String, String> headers(String referer) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "*/*");
        headers.put("accept-language", "zh-CN,zh;q=0.9");
        if (referer != null) {
            headers.put("referer", referer);
        }
        return headers;
    }

    /** 默认学年学期：8 月~次年 1 月为第 1 学期，2~7 月为第 2 学期。 */
    public static String defaultTerm() {
        return defaultTerm(System.currentTimeMillis());
    }

    public static String defaultTerm(long nowMillis) {
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMillis);
        int year = now.get(Calendar.YEAR);
        int month = now.get(Calendar.MONTH) + 1;
        if (month >= 8) {
            return year + "-" + (year + 1) + "-1";
        }
        if (month == 1) {
            return (year - 1) + "-" + year + "-1";
        }
        return (year - 1) + "-" + year + "-2";
    }

    private static String abbreviate(String text) {
        String single = text.replace('\n', ' ').trim();
        return single.length() > 160 ? single.substring(0, 160) + "…" : single;
    }
}