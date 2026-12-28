package com.csu.dk.desktop;

/**
 * 畅课（LMS）网页登录兜底：打开一个带调试端口的浏览器窗口，
 * 用户像平时一样登录畅课，App 自动从浏览器读回 Cookie。
 *
 * <p>为什么需要兜底：畅课走 Keycloak 联邦登录，静默 CAS 登录在部分时段
 * 会被学校侧拦截（实测会有「仍停留在登录页」）；而浏览器里用户通常已有
 * 统一身份认证会话，点一下就进去了，比让用户复制 Cookie 友好得多。
 */
final class LmsBrowserLogin {

    static final String LOGIN_URL = "https://lms.csu.edu.cn/login";
    static final String HOST = "lms.csu.edu.cn";
    private static final long TIMEOUT_MS = 180_000L;

    interface Callback {
        void onResult(String cookie, String error);
    }

    private LmsBrowserLogin() {
    }

    /** 在后台线程打开浏览器并等待用户登录（调用方不要在主线程调用）。 */
    static void loginInBrowser(DesktopPrefs prefs, Callback callback) {
        String error = "";
        String cookie = "";
        Process process = null;
        try {
            String browser = BrowserCookieGrabber.findBrowser();
            if (browser == null || browser.isEmpty()) {
                error = "没有找到 Edge 或 Chrome 浏览器";
            } else {
                process = BrowserCookieGrabber.openLoginWindow(browser, LOGIN_URL);
                cookie = BrowserCookieGrabber.waitForCookieJar(HOST, TIMEOUT_MS, () -> false);
                if (cookie == null || cookie.isEmpty()) {
                    error = "没有抓到畅课会话（请在打开的浏览器里完成登录后重试）";
                } else {
                    prefs.setSecret("lms.cookie", cookie);
                }
            }
        } catch (Throwable failure) {
            error = CheckinService.describe(failure);
        } finally {
            if (process != null) {
                try {
                    process.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
        if (callback != null) {
            callback.onResult(cookie == null ? "" : cookie, error);
        }
    }
}