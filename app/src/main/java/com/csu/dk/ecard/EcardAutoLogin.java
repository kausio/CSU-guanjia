package com.csu.dk.ecard;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import org.json.JSONObject;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 校园卡（慧新E校）统一身份认证自动登录。
 *
 * <p>真实链路（实测）：
 * <ol>
 *   <li>GET {@code /berserker-auth/cas/login/wisedu?targetUrl=<plat-pc>} → 302 到 CAS，
 *       其 {@code service} 为 {@code /berserker-auth/cas/callback/wisedu?redirectUrl=...}；</li>
 *   <li>用该 service 走 CAS 登录，回调后 URL 上带 {@code ticket=}；</li>
 *   <li>{@code POST /berserker-auth/oauth/token}（username=password=ticket,
 *       grant_type=password, scope=all, loginFrom=pc, logintype=sso）换 access_token，
 *       即 {@code synjones-auth} 请求头的值。</li>
 * </ol>
 */
public final class EcardAutoLogin {

    /** 登录入口（会 302 到 CAS，携带正确的回调 service）。 */
    public static final String SSO_ENTRY =
            "https://ecard.csu.edu.cn/berserker-auth/cas/login/wisedu?targetUrl=";

    /** 登录后回到的前端页面。 */
    public static final String TARGET_URL = "https://ecard.csu.edu.cn/plat-pc/?name=loginTransit";

    /** 兜底回调 service（入口解析失败时使用）。 */
    public static final String DEFAULT_CALLBACK_SERVICE =
            "https://ecard.csu.edu.cn/berserker-auth/cas/callback/wisedu?redirectUrl="
                    + encode(TARGET_URL);

    public static final String TOKEN_URL = "https://ecard.csu.edu.cn/berserker-auth/oauth/token";

    private static final Pattern TICKET = Pattern.compile("[?&]ticket=([A-Za-z0-9_.-]+)");
    private static final Pattern SERVICE = Pattern.compile("[?&]service=([^&]+)");
    /** 登录落地 URL 里直接携带的令牌参数。 */
    private static final Pattern SYNJONES_TOKEN = Pattern.compile("[?&]synjones-auth=([^&]+)");

    /** 最近一次失败原因（供 UI 展示）。 */
    private static volatile String lastError = "";

    private EcardAutoLogin() {
    }

    public static String lastError() {
        return lastError;
    }

    /** 登录并返回 synjones-auth 令牌；失败返回空串（原因见 {@link #lastError()}）。 */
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
            String service = resolveCasService(session);
            CasClient cas = new CasClient(session);
            cas.login(username.trim(), password, service);
            String finalUrl = cas.lastFinalUrl == null ? "" : cas.lastFinalUrl;

            // ① 实测：ecard 登录成功后直接把令牌放在落地 URL 上（synjones-auth=...）
            String token = extractSynjonesToken(finalUrl);
            if (!token.isEmpty()) {
                lastError = "";
                return token;
            }
            // ② 兜底：落地 URL 带 ticket 时用 ticket 换 token
            String ticket = extractTicket(finalUrl);
            if (!ticket.isEmpty()) {
                token = exchangeTicket(session, ticket);
                if (!token.isEmpty()) {
                    lastError = "";
                    return token;
                }
                lastError = "用 ticket 换取令牌失败（可能 ticket 已失效）";
                return "";
            }
            // ③ 再兜底：访问一次前台页面，看是否在跳转链上补发令牌
            try {
                com.csu.dk.core.HttpResult home = session.get(
                        "https://ecard.csu.edu.cn/plat-pc/?name=loginTransit", headers(null));
                token = extractSynjonesToken(home == null ? "" : home.url);
                if (!token.isEmpty()) {
                    lastError = "";
                    return token;
                }
            } catch (Exception ignored) {
            }
            lastError = "统一身份认证已通过，但落地页里没有 synjones-auth 令牌（落地："
                    + maskUrl(finalUrl) + "）";
            return "";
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

    /**
     * 访问登录入口，拿到 CAS 重定向里的 service（即 ecard 的 callback 地址）。
     * 解析不到时返回 {@link #DEFAULT_CALLBACK_SERVICE}。
     */
    public static String resolveCasService(HttpSession session) {
        try {
            HttpResult result = session.get(SSO_ENTRY + encode(TARGET_URL), headers(null));
            String url = result == null ? "" : result.url;
            String body = result == null || result.body == null ? "" : result.body;
            String service = extractService(url);
            if (service.isEmpty()) {
                service = extractService(body);
            }
            if (!service.isEmpty()) {
                return service;
            }
        } catch (Exception ignored) {
        }
        return DEFAULT_CALLBACK_SERVICE;
    }

    /** 从 URL（或 HTML）中提取并解码 service 参数。 */
    public static String extractService(String text) {
        if (text == null) {
            return "";
        }
        Matcher matcher = SERVICE.matcher(text);
        if (!matcher.find()) {
            return "";
        }
        String raw = matcher.group(1);
        try {
            return URLDecoder.decode(raw, "UTF-8");
        } catch (Exception error) {
            return raw;
        }
    }

    /** 从落地 URL 里取 {@code synjones-auth} 令牌（已 URL 解码）。 */
    public static String extractSynjonesToken(String url) {
        if (url == null || url.isEmpty()) {
            return "";
        }
        Matcher matcher = SYNJONES_TOKEN.matcher(url);
        if (!matcher.find()) {
            return "";
        }
        String raw = matcher.group(1);
        try {
            return URLDecoder.decode(raw, "UTF-8");
        } catch (Exception error) {
            return raw;
        }
    }

    /** 从回调 URL 里取 ticket。 */
    public static String extractTicket(String url) {
        if (url == null) {
            return "";
        }
        Matcher matcher = TICKET.matcher(url);
        return matcher.find() ? matcher.group(1) : "";
    }

    /** 用 ticket 换 access_token。 */
    public static String exchangeTicket(HttpSession session, String ticket) throws IOException {
        Map<String, String> form = new LinkedHashMap<String, String>();
        form.put("username", ticket);
        form.put("password", ticket);
        form.put("grant_type", "password");
        form.put("scope", "all");
        form.put("loginFrom", "pc");
        form.put("logintype", "sso");

        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("content-type", "application/x-www-form-urlencoded");
        headers.put("accept", "application/json, text/plain, */*");
        headers.put("origin", "https://ecard.csu.edu.cn");
        headers.put("referer", "https://ecard.csu.edu.cn/plat-pc/");
        headers.put("synAccessSource", "pc");

        HttpResult result = session.postForm(TOKEN_URL, form, headers);
        if (result == null || result.body == null) {
            return "";
        }
        try {
            JSONObject json = new JSONObject(result.body.trim());
            String token = json.optString("access_token", "");
            if (!token.isEmpty()) {
                return token;
            }
            JSONObject data = json.optJSONObject("data");
            return data == null ? "" : data.optString("access_token", "");
        } catch (Exception error) {
            return "";
        }
    }

    public static String encode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (UnsupportedEncodingException error) {
            return "";
        }
    }

    private static Map<String, String> headers(String referer) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "text/html,application/xhtml+xml,*/*");
        if (referer != null) {
            headers.put("referer", referer);
        }
        return headers;
    }

    private static String maskUrl(String url) {
        if (url == null || url.isEmpty()) {
            return "<空>";
        }
        String masked = url.replaceAll("(?i)(ticket|token|session|synjones-auth)=([^&;]+)", "$1=***");
        return masked.length() > 140 ? masked.substring(0, 140) + "…" : masked;
    }
}
