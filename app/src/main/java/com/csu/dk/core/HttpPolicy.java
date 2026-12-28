package com.csu.dk.core;

import java.net.URI;

/**
 * 网络访问安全策略：统一处理「敏感域名必须走 HTTPS」与「URL 主机校验」。
 *
 * <p>背景：学校部分系统只提供 HTTP（教务 jsxsd、空教室），这些域名在
 * {@code network_security_config} 里单独放行；其余域名（统一认证、畅课、图书馆）
 * 一律强制 HTTPS，避免被中间人降级窃取凭据或会话。
 */
public final class HttpPolicy {

    /** 这些域名不允许走明文，遇到 http:// 自动升级为 https://。 */
    private static final String[] FORCE_HTTPS_HOSTS = {
            "ca.csu.edu.cn",
            "cas.csu.edu.cn",
            "lms.csu.edu.cn",
            "opac.lib.csu.edu.cn",
            "mail.csu.edu.cn",
    };

    /** 只提供 HTTP 的域名（明文放行，不能升级）。 */
    private static final String[] HTTP_ONLY_HOSTS = {
            "csujwc.its.csu.edu.cn",
            "122.207.98.160",
    };

    private HttpPolicy() {
    }

    /** 把敏感域名的 http:// 升级成 https://；其它 URL 原样返回。 */
    public static String forceHttps(String url) {
        if (url == null || url.isEmpty()) {
            return url;
        }
        String lower = url.toLowerCase();
        if (!lower.startsWith("http://")) {
            return url;
        }
        String host = hostOf(url);
        for (String sensitive : FORCE_HTTPS_HOSTS) {
            if (sensitive.equalsIgnoreCase(host)) {
                return "https://" + url.substring("http://".length());
            }
        }
        return url;
    }

    /** 该 URL 是否是非 http/https（如 intent://、file://、javascript:），应当拦截。 */
    public static boolean shouldBlockInWebView(String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        String lower = url.toLowerCase();
        return !(lower.startsWith("http://") || lower.startsWith("https://"));
    }

    /**
     * 严格判断：URL 是否为「https + 指定主机」。
     *
     * <p>不要用 {@code url.contains(host)}——那样 {@code https://evil.com/?ca.csu.edu.cn}
     * 也会命中，等于把密码送进攻击者页面。
     */
    public static boolean isHttpsHost(String url, String expectedHost) {
        if (url == null || expectedHost == null || expectedHost.isEmpty()) {
            return false;
        }
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(scheme) || host == null) {
                return false;
            }
            return expectedHost.equalsIgnoreCase(host);
        } catch (Exception error) {
            return false;
        }
    }

    /** 主机是否允许明文（用于 WebView Cookie 注入范围判断）。 */
    public static boolean isHttpOnlyHost(String host) {
        if (host == null) {
            return false;
        }
        for (String allowed : HTTP_ONLY_HOSTS) {
            if (allowed.equalsIgnoreCase(host)) {
                return true;
            }
        }
        return false;
    }

    /** 主机是否在可注入 Cookie 的白名单内（敏感域名 + 只提供 HTTP 的域名）。 */
    public static boolean isKnownHost(String host) {
        if (host == null || host.isEmpty()) {
            return false;
        }
        if (isHttpOnlyHost(host)) {
            return true;
        }
        for (String allowed : FORCE_HTTPS_HOSTS) {
            if (allowed.equalsIgnoreCase(host)) {
                return true;
            }
        }
        return false;
    }

    /** 取 URL 的主机名；解析失败返回空串。 */
    public static String hostOf(String url) {
        if (url == null || url.isEmpty()) {
            return "";
        }
        try {
            URI uri = URI.create(url.trim());
            String host = uri.getHost();
            return host == null ? "" : host;
        } catch (Exception error) {
            return "";
        }
    }
}