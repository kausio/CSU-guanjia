package com.csu.dk.lms;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 畅课（lms.csu.edu.cn）统一身份认证自动登录。
 *
 * <p>链路（实测 2026-12-07 可用）：
 * <pre>
 * GET https://lms.csu.edu.cn/login
 *   → 302 到 CAS 登录页，service = https://cas.csu.edu.cn/auth/realms/csu/broker/cas-client/endpoint?state=...
 *   → 用统一身份认证账号登录 CAS
 *   → 回跳 https://lms.csu.edu.cn/user/index
 *   → 会话 Cookie（含 role_token）即可调用 App 的 /api/todos
 * </pre>
 *
 * <p>关键点：<b>service 和 state 必须来自实时跳转</b>（每次不同），不能写死。
 */
public final class LmsAutoLogin {

    public static final String LOGIN_PAGE = "https://lms.csu.edu.cn/login";
    private static final String HOME = "https://lms.csu.edu.cn/";
    private static final String HOST = "lms.csu.edu.cn";

    private static volatile String lastError = "";

    private LmsAutoLogin() {
    }

    /** 最近一次失败原因（成功时为空串）。 */
    public static String lastError() {
        return lastError;
    }

    /** 自动登录并返回畅课会话 Cookie；失败返回空串。 */
    public static String login(String username, String password) {
        lastError = "";
        if (username == null || username.trim().isEmpty()) {
            lastError = "未填写统一身份认证账号";
            return "";
        }
        if (password == null || password.isEmpty()) {
            lastError = "未保存统一身份认证密码";
            return "";
        }
        HttpSession session = new HttpSession();
        try {
            // ① 请求登录页，拿到带到 CAS 的 service（含实时 state）。
            //    state 与本次会话绑定，必须用同一个 session 走完，不能另开连接去取。
            //    注意：lms 会先 302 到 http://ca.csu.edu.cn/...（已在 network-security-config
            //    里为该域名放行明文；真正提交账号密码仍是 CasClient 的 HTTPS 请求）。
            HttpResult first = session.get(LOGIN_PAGE, headers());
            String casUrl = first == null ? "" : first.url;
            String service = serviceOf(casUrl);
            if (service.isEmpty()) {
                lastError = "畅课登录页没有跳转到统一身份认证（可能已登录或接口变更）";
                return "";
            }
            // ② CAS 登录
            CasClient cas = new CasClient(session);
            cas.login(username.trim(), password, service);
            // ③ 回跳畅课，建立会话
            HttpResult home = session.get(HOME, headers());
            String cookie = cookieJar(session);
            if (cookie.isEmpty()) {
                lastError = "统一身份认证已通过，但畅课没有下发会话 Cookie";
                return "";
            }
            if (home != null && home.url != null && home.url.contains("authserver")) {
                lastError = "统一身份认证已通过，但畅课未完成登录跳转";
                return "";
            }
            return cookie;
        } catch (com.csu.dk.core.LoginGuard.CooldownException error) {
            lastError = error.getMessage();
            return "";
        } catch (com.csu.dk.core.CasGuard.TooFrequentException error) {
            lastError = error.getMessage();
            return "";
        } catch (CasClient.PasswordRequiredException error) {
            lastError = "需要输入统一身份认证密码";
            return "";
        } catch (CasClient.CasException error) {
            lastError = "统一身份认证登录失败：" + error.getMessage();
            return "";
        } catch (Exception error) {
            lastError = "自动登录异常：" + error.getClass().getSimpleName()
                    + (error.getMessage() == null ? "" : "：" + error.getMessage());
            return "";
        }
    }

    /** 从 CAS 登录页 URL 里取 service 参数（解码后）。 */
    static String serviceOf(String casLoginUrl) {
        if (casLoginUrl == null || casLoginUrl.isEmpty()) {
            return "";
        }
        try {
            java.net.URI uri = java.net.URI.create(casLoginUrl);
            String query = uri.getRawQuery();
            if (query == null) {
                return "";
            }
            for (String pair : query.split("&")) {
                if (pair.startsWith("service=")) {
                    return java.net.URLDecoder.decode(pair.substring("service=".length()), "UTF-8");
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    /** 导出 lms.csu.edu.cn 域的所有 Cookie。 */
    static String cookieJar(HttpSession session) {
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
                if (!domain.isEmpty() && !domain.toLowerCase().contains(HOST)) {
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

    private static java.util.Map<String, String> headers() {
        java.util.Map<String, String> headers = new java.util.LinkedHashMap<>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "text/html,application/xhtml+xml,*/*");
        return headers;
    }

    /**
     * 请求畅课登录页并只读取第一次跳转的 Location，取出 CAS 的 service 参数。
     *
     * <p>跳转目标可能是 {@code http://ca.csu.edu.cn/...}，直接跟随会被明文流量策略拦截，
     * 这里禁止自动跟随，只解析 Location。
     */
    static String fetchService() {
        try {
            java.net.HttpURLConnection connection =
                    (java.net.HttpURLConnection) java.net.URI.create(LOGIN_PAGE).toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("user-agent", CasClient.UA);
            connection.setRequestProperty("accept", "text/html,application/xhtml+xml,*/*");
            connection.getResponseCode();
            String location = connection.getHeaderField("Location");
            connection.disconnect();
            if (location == null || location.isEmpty()) {
                return "";
            }
            // Location 可能是相对地址，补全
            if (location.startsWith("/")) {
                location = "https://lms.csu.edu.cn" + location;
            }
            return serviceOf(location);
        } catch (Exception error) {
            return "";
        }
    }
}
