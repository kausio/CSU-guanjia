package com.csu.dk.jwgl;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 经由「信息门户（统一身份认证）→ 教务系统」取得教务会话。
 *
 * <p>已实测确认：信息门户里的「本科生教务」入口就是
 * {@code http://csujwc.its.csu.edu.cn/sso.jsp}（门户应用列表的 pcAccessUrl）。
 * 教务系统通过统一身份认证的票据（ticket）换发自己的 {@code JSESSIONID}，
 * 所以只要用<b>信息门户账号</b>登录 CAS（和门户同一个登录页），落地即教务首页，
 * 之后就能直接抓课表——不需要教务密码、不需要验证码、不需要复制 Cookie。
 *
 * <p>本类同时提供 WebView / 浏览器登录页地址 {@link #loginUrl()}，移动端和电脑端
 * 共用同一套地址与判定逻辑。
 */
public final class JwglPortalLogin {

    /** 教务系统在信息门户里的 SSO 入口（与门户应用列表一致）。 */
    public static final String SSO_SERVICE = "http://csujwc.its.csu.edu.cn/sso.jsp";
    /** 统一身份认证（信息门户）登录页。 */
    public static final String CAS_LOGIN = "https://ca.csu.edu.cn/authserver/login";
    /** 教务系统域名。 */
    public static final String JWGL_HOST = "csujwc.its.csu.edu.cn";
    private static final String JWGL_MAIN =
            "http://" + JWGL_HOST + "/jsxsd/framework/xsMain.jsp";

    private JwglPortalLogin() {
    }

    /** 信息门户登录页（WebView / 系统浏览器直接打开这个地址）。 */
    public static String loginUrl() {
        return CAS_LOGIN + "?service=" + encode(SSO_SERVICE);
    }

    /** 结果：成功时 {@link #cookie} 非空。 */
    public static final class Result {
        /** 可直接用于 {@link JwglClient#fetchKbWithCookieHeader} 的教务 Cookie 串。 */
        public final String cookie;
        /** 登录后落地的 URL（诊断用，已脱敏展示）。 */
        public final String finalUrl;
        /** 失败原因（成功后为空串）。 */
        public final String error;
        public final JwglDiagnostics diagnostics;

        Result(String cookie, String finalUrl, String error, JwglDiagnostics diagnostics) {
            this.cookie = cookie == null ? "" : cookie;
            this.finalUrl = finalUrl == null ? "" : finalUrl;
            this.error = error == null ? "" : error;
            this.diagnostics = diagnostics;
        }

        public boolean ok() {
            return !cookie.isEmpty();
        }
    }

    /**
     * 用信息门户（统一身份认证）账号密码登录，并换出教务会话。
     *
     * <p>不抛异常：失败时 {@link Result#ok()} 为 false，{@link Result#error} 为可读原因，
     * {@link Result#diagnostics} 带脱敏诊断信息。
     */
    public static Result login(String username, String password) {
        JwglDiagnostics diag = new JwglDiagnostics();
        HttpSession session = new HttpSession();
        String finalUrl = "";
        try {
            CasClient cas = new CasClient(session);
            cas.login(username == null ? "" : username.trim(), password, SSO_SERVICE);
            finalUrl = cas.lastFinalUrl == null ? "" : cas.lastFinalUrl;
            diag.add("信息门户登录", "统一身份认证完成，落地=" + JwglDiagnostics.maskUrl(finalUrl));

            // 登录成功与否以「教务首页」为准：未登录时任何 jsxsd 地址都会返回登录页。
            HttpResult main = session.get(JWGL_MAIN, headers());
            String body = main == null || main.body == null ? "" : main.body;
            String landed = main == null ? "" : main.url;
            diag.add("教务首页", "HTTP " + (main == null ? 0 : main.status)
                    + "，落地=" + JwglDiagnostics.maskUrl(landed) + "，长度=" + body.length());

            if (isJwglLoginPage(body)) {
                String reason = describeLoginPage(body);
                diag.add("结论", reason);
                return new Result("", landed, reason, diag);
            }
            if (body.isEmpty() || !looksLikeJwglMain(body)) {
                String reason = "已登录信息门户，但教务系统没有返回首页（可能正在维护）。"
                        + "请稍后重试，或直接用浏览器从信息门户进入教务。";
                diag.add("结论", reason);
                return new Result("", landed, reason, diag);
            }

            String cookie = jwglCookie(session);
            if (cookie.isEmpty()) {
                String reason = "登录成功，但没有拿到教务会话（JSESSIONID）。请重试一次。";
                diag.add("结论", reason);
                return new Result("", landed, reason, diag);
            }
            diag.add("教务会话", "已获取，Cookie 长度=" + cookie.length());
            return new Result(cookie, landed, "", diag);
        } catch (CasClient.CasException error) {
            String message = error.getMessage() == null || error.getMessage().isEmpty()
                    ? "信息门户登录失败" : error.getMessage();
            diag.add("信息门户登录失败", JwglDiagnostics.maskSecrets(message));
            return new Result("", finalUrl, message, diag);
        } catch (Exception error) {
            String message = "信息门户登录失败：" + (error.getMessage() == null
                    ? error.getClass().getSimpleName() : error.getMessage());
            diag.add("异常", JwglDiagnostics.maskSecrets(message));
            return new Result("", finalUrl, message, diag);
        }
    }

    /** 登录后落地的地址是否已经进入教务系统（WebView / 浏览器判定用）。 */
    public static boolean isJwglUrl(String url) {
        if (url == null) {
            return false;
        }
        String value = url.toLowerCase();
        return value.contains(JWGL_HOST) && value.contains("/jsxsd/");
    }

    /** 是否是教务系统的登录页（还没登录成功）。 */
    public static boolean isJwglLoginPage(String html) {
        if (html == null || html.isEmpty()) {
            return false;
        }
        return html.contains("RANDOMCODE")
                || html.contains("id=\"userAccount\"")
                || html.contains("LoginToXk")
                || html.contains("SafeCodeImg");
    }

    /** 是否像教务首页（已登录）。 */
    public static boolean looksLikeJwglMain(String html) {
        if (html == null || html.isEmpty() || isJwglLoginPage(html)) {
            return false;
        }
        return html.contains("我的桌面") || html.contains("退出") || html.contains("jsxsd");
    }

    private static String describeLoginPage(String html) {
        if (html != null && html.contains("您的账号在其它地方登录")) {
            return "教务系统提示「您的账号在其它地方登录」。"
                    + "请先在别的设备/浏览器里退出教务，或在信息门户重新进入一次教务后重试。";
        }
        return "信息门户登录成功，但教务系统仍停留在登录页（SSO 票据没有生效）。"
                + "请重试一次；若仍失败，请用浏览器从信息门户进入一次教务。";
    }

    /** 组装教务 host 的 Cookie 串。 */
    public static String jwglCookie(HttpSession session) {
        if (session == null) {
            return "";
        }
        try {
            JSONArray cookies = session.exportCookies();
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < cookies.length(); i++) {
                JSONObject item = cookies.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String name = item.optString("name", "");
                String value = item.optString("value", "");
                String domain = item.optString("domain", "");
                if (name.isEmpty() || value.isEmpty()) {
                    continue;
                }
                if (!domain.isEmpty() && !domain.toLowerCase().contains(JWGL_HOST)) {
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

    private static Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "text/html,application/xhtml+xml,*/*");
        headers.put("referer", SSO_SERVICE);
        return headers;
    }

    /** 与 CasClient 内部一致的百分号编码（service 参数需要编码）。 */
    public static String encode(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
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
}