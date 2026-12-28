package com.csu.dk.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONObject;

/** CAS 统一身份认证（对应 Python cas.py）。 */
public class CasClient {

    /** 登录完成后最终落地的 URL（含 ticket 等参数，供 SSO 回调解析）。 */
    public String lastFinalUrl = "";
    public static final String CAS_BASE = "https://ca.csu.edu.cn/authserver";
    public static final String UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36";

    private static final String[][] CAS_ERRORS = {
            {"badCredentials", "密码错误", "密码有误", "用户名或密码错"},
            {"inactive", "未激活"},
            {"locked", "锁定"},
            {"captcha", "验证码"},
            {"sessionExpired", "会话已失效", "会话失效"},
    };

    private static final Pattern INPUT_TAG = Pattern.compile("(?is)<input\\b[^>]*>");
    private static final Pattern WS = Pattern.compile("[\\s\\u00a0\\u3000]+");

    private final HttpSession session;

    public CasClient(HttpSession session) {
        this.session = session;
    }

    /** 登录 CAS 并返回回调页 HTML；已有有效会话时免密返回。 */
    public String login(String username, String password, String service) throws CasException {
        // 统一闸门：所有走 CAS 的功能（打卡/教务门户/邮箱/校园卡/畅课）都受频率与冷却保护。
        // 若刚刚登录过（15 秒内），这里**等待窗口结束**而不是直接报错：
        // 打卡失败重试、一键登录连续获取多模块都会遇到这种情况，报错会让用户误以为打卡失败。
        try {
            CasGuard.checkBefore(username);
        } catch (CasGuard.TooFrequentException tooFrequent) {
            if (!CasGuard.waitForSlot(username, 20_000L)) {
                throw tooFrequent;
            }
            CasGuard.checkBefore(username);
        }
        try {
            String html = loginInternal(username, password, service);
            CasGuard.onSuccess(username);
            return html;
        } catch (PasswordRequiredException error) {
            // 仅提示需要密码，没有真正尝试登录，不计失败
            throw error;
        } catch (CasException error) {
            if (CasGuard.shouldCountFailure(error.getMessage())) {
                CasGuard.onFailure(username);
            }
            throw error;
        } catch (RuntimeException error) {
            // 其它运行时异常（如网络层）不计失败次数
            throw error;
        }
    }

    private String loginInternal(String username, String password, String service) throws CasException {
        String loginUrl = CAS_BASE + "/login?service=" + percentEncode(service);
        try {
            HttpResult first = session.get(loginUrl, uaHeaders());
            CasException frozen = detectIpFrozen(first.body);
            if (frozen != null) {
                throw frozen;
            }

            if (!isCasHost(first.url)) {
                return first.body;
            }

            String execution = inputValue(first.body, "execution");
            String salt = inputValue(first.body, "pwdEncryptSalt");
            if (execution == null || execution.isEmpty() || salt == null || salt.isEmpty()) {
                throw new CasException("未找到 CAS 登录表单（页面结构可能已变更）");
            }

            if (password == null || password.isEmpty()) {
                throw new PasswordRequiredException("登录态已失效，请提供密码重新登录");
            }

            if (needsCaptcha(username)) {
                throw new CasException("CAS 要求输入验证码，请先在浏览器登录一次后再试");
            }

            Map<String, String> form = new LinkedHashMap<String, String>();
            form.put("username", username == null ? "" : username);
            form.put("password", Crypto.encryptPassword(password, salt));
            form.put("captcha", "");
            form.put("execution", execution);
            form.put("_eventId", "submit");
            form.put("cllt", "userNameLogin");
            form.put("dllt", "generalLogin");
            form.put("lt", "");
            form.put("rememberMe", "true");

            Map<String, String> headers = new LinkedHashMap<String, String>();
            headers.put("user-agent", UA);
            headers.put("content-type", "application/x-www-form-urlencoded");

            HttpResult posted = session.postForm(loginUrl, form, headers);

            frozen = detectIpFrozen(posted.body);
            if (frozen != null) {
                throw frozen;
            }

            String tip = errorTip(posted.body);
            if (tip != null) {
                String kind = classifyError(tip);
                if ("captcha".equals(kind)) {
                    throw new CasException("CAS 要求输入验证码，请先在浏览器登录一次后再试");
                }
                if ("badCredentials".equals(kind)) {
                    throw new CasException("学号或密码有误，请检查后重试");
                }
                if ("inactive".equals(kind)) {
                    throw new CasException("账号未激活，请先在学校统一身份认证平台激活");
                }
                if ("locked".equals(kind)) {
                    throw new CasException("账号已被锁定，请联系学校处理");
                }
                throw new CasException("CAS 登录失败：" + tip);
            }

            if (isCasHost(posted.url)) {
                String snippet = stripHtml(posted.body);
                throw new CasException("CAS 登录未完成（仍停留在登录页）："
                        + Json.truncate(snippet, 160));
            }

            lastFinalUrl = posted.url == null ? "" : posted.url;
            return posted.body;
        } catch (IOException e) {
            throw new CasException("网络请求失败：" + e.getMessage(), e);
        }
    }

    /** 页面里 input#execution / input#pwdEncryptSalt 的值，未找到返回 null。 */
    public static String inputValue(String html, String fieldId) {
        if (html == null || fieldId == null) {
            return null;
        }
        Matcher matcher = INPUT_TAG.matcher(html);
        while (matcher.find()) {
            String tag = matcher.group();
            String id = attr(tag, "id");
            if (id != null && id.equals(fieldId)) {
                return attr(tag, "value");
            }
        }
        return null;
    }

    /** 页面 #showErrorTip 文本，未找到返回 null。 */
    public static String errorTip(String html) {
        if (html == null) {
            return null;
        }
        Pattern open = Pattern.compile(
                "(?is)<([a-zA-Z][a-zA-Z0-9]*)\\b[^>]*\\bid\\s*=\\s*(?:\"showErrorTip\"|'showErrorTip'|showErrorTip)[^>]*>");
        Matcher matcher = open.matcher(html);
        if (!matcher.find()) {
            return null;
        }
        String tagName = matcher.group(1);
        int contentStart = matcher.end();
        Pattern tags = Pattern.compile("(?is)<(/?)" + Pattern.quote(tagName) + "\\b[^>]*>");
        Matcher scanner = tags.matcher(html);
        scanner.region(contentStart, html.length());
        int depth = 1;
        int contentEnd = html.length();
        while (scanner.find()) {
            if (scanner.group(1).isEmpty()) {
                depth++;
            } else {
                depth--;
            }
            if (depth == 0) {
                contentEnd = scanner.start();
                break;
            }
        }
        String inner = html.substring(contentStart, contentEnd);
        String text = inner.replaceAll("(?is)<[^>]*>", " ");
        text = unescapeHtml(text);
        text = WS.matcher(text).replaceAll(" ").trim();
        return text.isEmpty() ? null : text;
    }

    /** 从默认字符集生成随机串（secrets.choice 等价）。 */
    static String percentEncode(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        StringBuilder builder = new StringBuilder(bytes.length);
        for (byte raw : bytes) {
            int b = raw & 0xff;
            char c = (char) b;
            boolean unreserved = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '.' || c == '_' || c == '~';
            if (unreserved) {
                builder.append(c);
            } else {
                builder.append('%');
                builder.append(Character.toUpperCase(Character.forDigit(b >>> 4, 16)));
                builder.append(Character.toUpperCase(Character.forDigit(b & 0x0f, 16)));
            }
        }
        return builder.toString();
    }

    private boolean needsCaptcha(String username) {
        try {
            String url = CAS_BASE + "/checkNeedCaptcha.htl?username=" + percentEncode(username)
                    + "&_=" + System.currentTimeMillis();
            HttpResult response = session.get(url, uaHeaders());
            if (response.status < 200 || response.status >= 300) {
                return false;
            }
            JSONObject body = Json.parseObject(response.body);
            return body != null && Json.truthy(body.opt("isNeed"));
        } catch (IOException e) {
            return false;
        }
    }

    private static Map<String, String> uaHeaders() {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", UA);
        return headers;
    }

    static CasException detectIpFrozen(String html) {
        String text = html == null ? "" : html;
        if (!text.contains("IP冻结") && !text.contains("已被冻结")) {
            return null;
        }
        String suffix = "";
        Matcher matcher = Pattern.compile("您的IP[（(]([^）)]+)[）)]").matcher(text);
        if (matcher.find()) {
            suffix = "（" + matcher.group(1) + "）";
        }
        return new IpFrozenException("学校统一身份认证已冻结本机 IP" + suffix + "，请稍后再试");
    }

    static String classifyError(String text) {
        String value = text == null ? "" : text;
        for (String[] group : CAS_ERRORS) {
            String kind = group[0];
            for (int i = 1; i < group.length; i++) {
                if (value.contains(group[i])) {
                    return kind;
                }
            }
        }
        return null;
    }

    static boolean isCasHost(String url) {
        String value = url == null ? "" : url;
        return value.startsWith(CAS_BASE) || value.startsWith("https://ca.csu.edu.cn/");
    }

    static String stripHtml(String html) {
        String text = html == null ? "" : html;
        text = text.replaceAll("(?is)<script[\\s\\S]*?</script>", " ");
        text = text.replaceAll("(?is)<[^>]*>", " ");
        text = WS.matcher(text).replaceAll(" ").trim();
        return text;
    }

    private static String attr(String tag, String name) {
        Pattern pattern = Pattern.compile("(?i)(?:^|\\s)" + Pattern.quote(name)
                + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");
        Matcher matcher = pattern.matcher(tag);
        if (!matcher.find()) {
            return null;
        }
        String value = matcher.group(1) != null ? matcher.group(1)
                : (matcher.group(2) != null ? matcher.group(2) : matcher.group(3));
        return unescapeHtml(value);
    }

    private static String unescapeHtml(String text) {
        if (text == null || text.indexOf('&') < 0) {
            return text;
        }
        Pattern pattern = Pattern.compile("&(#[xX]?[0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]*);");
        Matcher matcher = pattern.matcher(text);
        // 注意：必须用 StringBuffer（而非 StringBuilder）配合 appendReplacement/appendTail，
        // 否则会绑定到 Android API 34 才有的 StringBuilder 重载，在 Android 7~13 上运行时报 NoSuchMethodError。
        StringBuffer builder = new StringBuffer();
        while (matcher.find()) {
            String entity = matcher.group(1);
            String replacement;
            if (entity.startsWith("#")) {
                try {
                    int code = entity.length() > 1 && (entity.charAt(1) == 'x' || entity.charAt(1) == 'X')
                            ? Integer.parseInt(entity.substring(2), 16)
                            : Integer.parseInt(entity.substring(1));
                    replacement = new String(Character.toChars(code));
                } catch (RuntimeException e) {
                    replacement = matcher.group();
                }
            } else if ("amp".equals(entity)) {
                replacement = "&";
            } else if ("lt".equals(entity)) {
                replacement = "<";
            } else if ("gt".equals(entity)) {
                replacement = ">";
            } else if ("quot".equals(entity)) {
                replacement = "\"";
            } else if ("apos".equals(entity)) {
                replacement = "'";
            } else if ("nbsp".equals(entity)) {
                replacement = " ";
            } else {
                replacement = matcher.group();
            }
            matcher.appendReplacement(builder, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(builder);
        return builder.toString();
    }

    public static class CasException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public CasException(String message) {
            super(message);
        }

        public CasException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class PasswordRequiredException extends CasException {
        private static final long serialVersionUID = 1L;

        public PasswordRequiredException(String message) {
            super(message);
        }
    }

    public static class IpFrozenException extends CasException {
        private static final long serialVersionUID = 1L;

        public IpFrozenException(String message) {
            super(message);
        }
    }
}
