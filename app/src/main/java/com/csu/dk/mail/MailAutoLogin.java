package com.csu.dk.mail;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 校园邮箱 SSO 自动登录：用统一身份认证账号登录 CAS，
 * 回调 {@code /coremail/cmcu_addon/sso.jsp} 后从会话 Cookie（或落地 URL）取出
 * {@code Coremail.sid}。
 */
public final class MailAutoLogin {

    /** 邮箱在统一身份认证里登记的服务地址（来自 Coremail 页面 SYS_CONST.casLoginURL）。 */
    public static final String SSO_SERVICE =
            "https://mail.csu.edu.cn/coremail/cmcu_addon/sso.jsp";

    /** 登录后访问一次邮箱首页，确保 Coremail 下发会话 Cookie。 */
    private static final String MAIL_HOME = "https://mail.csu.edu.cn/";

    private static final Pattern SID_IN_URL = Pattern.compile("[?&]sid=([A-Za-z0-9_%.-]+)");

    /** 最近一次失败原因（供 UI 展示）。 */
    private static volatile String lastError = "";
    /** 最近一次登录后整包 Cookie（Coremail + Coremail.sid 等）。 */
    private static volatile String LAST_SESSION_COOKIE = "";

    private MailAutoLogin() {
    }

    public static String lastError() {
        return lastError;
    }

    /** 登录并返回 sid；失败返回空串（原因见 {@link #lastError()}）。 */
    public static String login(String username, String password) {
        lastError = "";
        LAST_SESSION_COOKIE = "";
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
            CasClient cas = new CasClient(session);
            cas.login(username.trim(), password, SSO_SERVICE);

            String sid = sidFromSession(session);
            if (sid.isEmpty()) {
                sid = sidFromUrl(cas.lastFinalUrl);
            }
            if (sid.isEmpty()) {
                try {
                    HttpResult home = session.get(MAIL_HOME, headers());
                    sid = sidFromSession(session);
                    if (sid.isEmpty() && home != null) {
                        sid = sidFromUrl(home.url);
                    }
                } catch (Exception ignored) {
                }
            }
            if (sid.isEmpty()) {
                lastError = "统一身份认证已通过，但邮箱没有下发会话（sid）";
                return "";
            }
            // 拿到 sid 还不够：必须访问一次入口页，服务端才会下发 Coremail/Coremail.sid 会话 Cookie
            establishSession(session, sid);
            return sid;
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

    /** 从会话 Cookie 里取 Coremail.sid。 */
    public static String sidFromSession(HttpSession session) {
        if (session == null) {
            return "";
        }
        try {
            JSONArray cookies = session.exportCookies();
            for (int i = 0; i < cookies.length(); i++) {
                JSONObject item = cookies.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String name = item.optString("name", "");
                String value = item.optString("value", "");
                if (name.endsWith("Coremail.sid") && !value.isEmpty()) {
                    return value;
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    /** 从 URL 的 {@code sid=} 参数里取 sid（部分链路把 sid 放在地址上）。 */
    public static String sidFromUrl(String url) {
        if (url == null || url.isEmpty()) {
            return "";
        }
        Matcher matcher = SID_IN_URL.matcher(url);
        if (!matcher.find()) {
            return "";
        }
        String sid = matcher.group(1);
        try {
            return java.net.URLDecoder.decode(sid, "UTF-8");
        } catch (Exception error) {
            return sid;
        }
    }

    /**
     * 组装 MailClient 需要的 Cookie 串。
     *
     * <p>优先返回登录时抓到的整包 Cookie（Coremail + Coremail.sid + 其它会话 Cookie）；
     * 只有拿不到整包时才退化成单个 {@code Coremail.sid=}。
     */
    public static String cookieFromSid(String sid) {
        if (LAST_SESSION_COOKIE != null && !LAST_SESSION_COOKIE.isEmpty()) {
            return LAST_SESSION_COOKIE;
        }
        return sid == null || sid.isEmpty() ? "" : "Coremail.sid=" + sid;
    }
    /**
     * 用 sid 访问 Coremail 入口页，让服务端建立真正的会话（会下发 Coremail + Coremail.sid 两个 Cookie）。
     *
     * <p>只把 sid 拼成 Cookie 直接调接口会返回
     * {@code {"code":"FA_SECURITY","summary":"Cookie not matched!"}} —— 因为缺 Coremail 会话 Cookie。
     */
    private static void establishSession(HttpSession session, String sid) {
        if (session == null || sid == null || sid.isEmpty()) {
            return;
        }
        try {
            String url = "https://mail.csu.edu.cn/coremail/XT5/index.jsp?sid="
                    + java.net.URLEncoder.encode(sid, "UTF-8");
            session.get(url, headers());
        } catch (Exception ignored) {
        }
            // 会话建立后把整包 Cookie 记下来（Coremail + Coremail.sid + 其它）
            LAST_SESSION_COOKIE = cookieJar(session);
    }

    /** 登录后整包 Cookie（可直接存起来供 MailClient 使用）。 */
    public static String loginCookie(String username, String password) {
        LAST_SESSION_COOKIE = "";
        String sid = login(username, password);
        if (sid.isEmpty()) {
            return "";
        }
        if (LAST_SESSION_COOKIE != null && !LAST_SESSION_COOKIE.isEmpty()) {
            return LAST_SESSION_COOKIE;
        }
        return cookieFromSid(sid);
    }

    /** 导出会话里 mail.csu.edu.cn 域的所有 Cookie。 */
    static String cookieJar(HttpSession session) {
        try {
            org.json.JSONArray cookies = session.exportCookies();
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < cookies.length(); i++) {
                org.json.JSONObject item = cookies.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String name = item.optString("name", "");
                String value = item.optString("value", "");
                String domain = item.optString("domain", "");
                if (name.isEmpty() || value.isEmpty()) {
                    continue;
                }
                if (!domain.isEmpty() && !domain.toLowerCase().contains("mail.csu.edu.cn")) {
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
        java.util.Map<String, String> headers = new java.util.LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "text/html,application/xhtml+xml,*/*");
        return headers;
    }
}
