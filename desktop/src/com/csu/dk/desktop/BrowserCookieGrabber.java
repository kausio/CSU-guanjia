package com.csu.dk.desktop;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

/**
 * 用系统浏览器（Edge/Chrome）+ Chrome DevTools Protocol 自动抓取教务系统会话。
 *
 * <p>流程：带 {@code --remote-debugging-port} 启动一个独立 profile 的浏览器窗口并打开门户/教务，
 * 用户在窗口里正常登录并点进教务，App 通过 CDP 轮询 Cookie，拿到教务 {@code JSESSIONID} 后直接导入。
 *
 * <p>这样用户完全不需要复制 Cookie，也不需要教务密码（只要能像平时一样从门户进教务）。
 */
final class BrowserCookieGrabber {

    static final int PORT = 9333;
    private static final String JWGL_HOST = "csujwc.its.csu.edu.cn";

    private BrowserCookieGrabber() {
    }

    /**
     * 找到用户**真实使用**的浏览器配置目录（Default / Profile N）。
     *
     * <p>复用该配置时，浏览器里已有的教务登录态可以直接拿来用，不必再登录一次。
     */
    static java.io.File resolveExistingProfile(String browser) {
        java.util.List<java.io.File> bases = new java.util.ArrayList<>();
        String local = System.getenv("LOCALAPPDATA");
        if (local != null) {
            bases.add(new java.io.File(local, "Microsoft/Edge/User Data"));
            bases.add(new java.io.File(local, "Google/Chrome/User Data"));
        }
        String appData = System.getenv("APPDATA");
        if (appData != null) {
            bases.add(new java.io.File(appData, "Microsoft/Edge/User Data"));
        }
        if (Theme.IS_MAC) {
            String home = System.getProperty("user.home", "");
            if (!home.isEmpty()) {
                bases.add(new java.io.File(home, "Library/Application Support/Google/Chrome"));
                bases.add(new java.io.File(home, "Library/Application Support/Microsoft Edge"));
            }
        }
        for (java.io.File base : bases) {
            if (!base.isDirectory()) {
                continue;
            }
            java.io.File preferred = new java.io.File(base, "Default");
            if (new java.io.File(preferred, "Network/Cookies").isFile()
                    || new java.io.File(preferred, "Cookies").isFile()) {
                return preferred;
            }
            java.io.File[] children = base.listFiles();
            if (children == null) {
                continue;
            }
            for (java.io.File child : children) {
                if (child.isDirectory() && child.getName().startsWith("Profile")
                        && new java.io.File(child, "Network/Cookies").isFile()) {
                    return child;
                }
            }
        }
        return null;
    }

    /** 该浏览器是否正在运行（复用配置前必须先关闭）。 */
    static boolean isBrowserRunning(String browser) {
        String lower = browser == null ? "" : browser.toLowerCase(java.util.Locale.ROOT);
        if (Theme.IS_MAC) {
            String proc = lower.contains("edge") ? "Microsoft Edge" : "Google Chrome";
            try {
                Process p = new ProcessBuilder("pgrep", "-fi", proc).redirectErrorStream(true).start();
                return p.waitFor() == 0;
            } catch (Exception ignored) {
                return false;
            }
        }
        String image = "chrome.exe";
        if (lower.contains("msedge")) {
            image = "msedge.exe";
        }
        try {
            Process process = new ProcessBuilder("tasklist", "/FI",
                    "IMAGENAME eq " + image, "/NH")
                    .redirectErrorStream(true).start();
            java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(process.getInputStream(),
                            java.nio.charset.Charset.defaultCharset()));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.toLowerCase(java.util.Locale.ROOT).contains(image)) {
                    return true;
                }
            }
            process.waitFor();
        } catch (Exception ignored) {
        }
        return false;
    }

    /** 在本机常见位置查找 Edge / Chrome（支持 Windows 与 macOS）。 */
    static String findBrowser() {
        String[] candidates = Theme.IS_MAC
                ? new String[]{
                        "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
                        "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge",
                        "/Applications/Chromium.app/Contents/MacOS/Chromium",
                        "/Applications/Brave Browser.app/Contents/MacOS/Brave Browser",
                        System.getProperty("user.home", "") + "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
                        System.getProperty("user.home", "") + "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge"
                }
                : new String[]{
                        System.getenv("ProgramFiles(x86)") + "\\Microsoft\\Edge\\Application\\msedge.exe",
                        System.getenv("ProgramFiles") + "\\Microsoft\\Edge\\Application\\msedge.exe",
                        System.getenv("ProgramFiles") + "\\Google\\Chrome\\Application\\chrome.exe",
                        System.getenv("ProgramFiles(x86)") + "\\Google\\Chrome\\Application\\chrome.exe",
                        System.getenv("LOCALAPPDATA") + "\\Google\\Chrome\\Application\\chrome.exe",
                };
        for (String path : candidates) {
            if (path == null || path.startsWith("null")) {
                continue;
            }
            if (new File(path).isFile()) {
                return path;
            }
        }
        return "";
    }

    /**
     * 选一个**确实可写**的 profile 目录：Edge 无法创建 profile 会立刻退出，
     * 调试端口就永远不出现（表现为「点了没反应」）。
     *
     * <p>顺序：程序自己的 app-data → %LOCALAPPDATA% → 工作目录 → %TEMP% → %APPDATA% → 用户目录。
     */
    static File resolveProfileDir() {
        String stamp = String.valueOf(System.currentTimeMillis());
        java.util.List<File> candidates = new java.util.ArrayList<>();

        // ① 程序所在目录（jar 的上级）下的 app-data，最稳（便携版就地可写）
        try {
            String classPath = System.getProperty("java.class.path", "");
            String first = classPath.split(java.io.File.pathSeparator)[0];
            File jar = new File(first);
            File base = jar.isFile() ? jar.getParentFile() : jar;
            if (base != null) {
                candidates.add(new File(base, "browser-profile-" + stamp));
            }
        } catch (Exception ignored) {
        }
        // ② 工作目录（启动器把工作目录设为程序目录）
        try {
            candidates.add(new File(System.getProperty("user.dir", "."),
                    "app-data/browser-profile-" + stamp));
        } catch (Exception ignored) {
        }
        // ③ 系统常规位置
        String local = System.getenv("LOCALAPPDATA");
        if (local != null) {
            candidates.add(new File(local, "ZhongnanGuanjia/browser-" + stamp));
        }
        String temp = System.getProperty("java.io.tmpdir");
        if (temp != null) {
            candidates.add(new File(temp, "ZhongnanGuanjia-browser-" + stamp));
        }
        String appData = System.getenv("APPDATA");
        if (appData != null) {
            candidates.add(new File(appData, "ZhongnanGuanjia/browser-" + stamp));
        }
        candidates.add(new File(System.getProperty("user.home", "."),
                "ZhongnanGuanjia-browser-" + stamp));

        for (File dir : candidates) {
            if (isWritableDir(dir)) {
                return dir;
            }
        }
        return null;
    }

    static Process launch(String browser, String url, File profileDir) throws Exception {
        return launch(browser, url, profileDir, true);
    }

    /**
     * 信息门户登录窗口使用的稳定配置目录（保留登录态，下次可免登录直接导入）。
     */
    static File resolveLoginProfileDir() {
        java.util.List<File> candidates = new java.util.ArrayList<>();
        try {
            String classPath = System.getProperty("java.class.path", "");
            String first = classPath.split(java.io.File.pathSeparator)[0];
            File jar = new File(first);
            File base = jar.isFile() ? jar.getParentFile() : jar;
            if (base != null) {
                candidates.add(new File(base, "app-data/portal-login-profile"));
            }
        } catch (Exception ignored) {
        }
        String local = System.getenv("LOCALAPPDATA");
        if (local != null) {
            candidates.add(new File(local, "ZhongnanGuanjia/portal-login-profile"));
        }
        String appData = System.getenv("APPDATA");
        if (appData != null) {
            candidates.add(new File(appData, "ZhongnanGuanjia/portal-login-profile"));
        }
        candidates.add(new File(System.getProperty("user.home", "."),
                "ZhongnanGuanjia-portal-login"));
        for (File dir : candidates) {
            if (isWritableDir(dir)) {
                return dir;
            }
        }
        return resolveProfileDir();
    }

    /**
     * 打开「信息门户登录」窗口：独立稳定配置 + 调试端口，用户登录后 App 自动读教务会话。
     */
    static Process openLoginWindow(String browser, String url) throws Exception {
        File profile = resolveLoginProfileDir();
        if (profile == null) {
            throw new IllegalStateException("找不到可写的浏览器配置目录（请把程序放到可写位置）");
        }
        List<String> command = new ArrayList<>();
        command.add(browser);
        command.add("--remote-debugging-port=" + PORT);
        command.add("--user-data-dir=" + profile.getAbsolutePath());
        command.add("--no-first-run");
        command.add("--no-default-browser-check");
        command.add("--disable-extensions");
        command.add("--disable-component-extensions-with-background-pages");
        command.add("--disable-sync");
        command.add("--no-service-autorun");
        command.add("--disable-background-networking");
        command.add("--remote-allow-origins=*");
        command.add("--window-size=1000,820");
        command.add("--new-window");
        command.add(url);
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(true);
        builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        return builder.start();
    }

    /** @param inPrivate true=隐身窗口（不加载扩展）；false=复用用户真实配置 */
    static Process launch(String browser, String url, File profileDir, boolean inPrivate)
            throws Exception {
        if (profileDir == null || !isWritableDir(profileDir)) {
            profileDir = resolveProfileDir();
        }
        if (profileDir == null) {
            throw new IllegalStateException("找不到可写的浏览器配置目录（请把程序放到 D 盘等可写位置）");
        }
        List<String> command = new ArrayList<>();
        command.add(browser);
        command.add("--remote-debugging-port=" + PORT);
        command.add("--user-data-dir=" + profileDir.getAbsolutePath());
        command.add("--no-first-run");
        command.add("--no-default-browser-check");
        // 独立窗口只用于登录抓会话：禁用扩展、同步、账号导入与侧边栏，避免加载用户的插件/书签/账号
        command.add("--disable-extensions");
        command.add("--disable-component-extensions-with-background-pages");
        command.add("--disable-sync");
        command.add("--disable-features=msEdgeSidebarV2,msImplicitSignin,msEdgeIdentityDefault");
        command.add("--no-service-autorun");
        command.add("--disable-background-networking");
        if (inPrivate) {
            // 隐身窗口：不加载扩展、不使用已登录账号，抓完即弃
            command.add(browser.toLowerCase(java.util.Locale.ROOT).contains("msedge")
                    ? "--inprivate" : "--incognito");
        } else {
            // 复用真实配置：保留已有登录态（会加载用户扩展与账号）
            command.add("--profile-directory=" + profileDir.getName());
        }
        command.add("--new-window");
        command.add("--window-size=1100,820");
        // 新版 Chromium 要求显式允许调试来源，否则 WebSocket 会被 403 拒绝
        command.add("--remote-allow-origins=*");
        command.add(url);
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(true);
        builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        return builder.start();
    }

    static boolean isWritableDir(File dir) {
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) {
                return false;
            }
            File probe = new File(dir, ".probe");
            java.nio.file.Files.write(probe.toPath(), new byte[]{1});
            probe.delete();
            return true;
        } catch (Exception error) {
            return false;
        }
    }

    /**
     * 抓取指定域名下的**全部** Cookie（拼成 {@code a=1; b=2} 形式）。
     *
     * <p>教务系统除 {@code JSESSIONID} 外还依赖其它会话 Cookie，只带一个 id 时
     * 接口可能返回「账号在其他地方登录」或「课表接口异常」，因此优先使用整包 Cookie。
     */
    static String waitForCookieJar(String host, long timeoutMillis, StringCanceller canceller) {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).build();
        while (System.currentTimeMillis() < deadline) {
            if (canceller != null && canceller.cancelled()) {
                return "";
            }
            try {
                String wsUrl = findPageWebSocket(http);
                if (!wsUrl.isEmpty()) {
                    String raw = readCookieJson(http, wsUrl);
                    String jar = extractCookieJar(raw, host);
                    if (!jar.isEmpty()) {
                        return jar;
                    }
                }
            } catch (Exception ignored) {
            }
            try {
                Thread.sleep(1500L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return "";
            }
        }
        return "";
    }

    /** 从 CDP Cookie JSON 中筛出指定域名的全部 Cookie。 */
    static String extractCookieJar(String raw, String host) {
        if (raw == null || raw.isEmpty() || host == null || host.isEmpty()) {
            return "";
        }
        try {
            JSONObject root = new JSONObject(raw);
            if (!root.has("result")) {
                return "";
            }
            JSONArray cookies = root.getJSONObject("result").optJSONArray("cookies");
            if (cookies == null) {
                return "";
            }
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < cookies.length(); i++) {
                JSONObject cookie = cookies.optJSONObject(i);
                if (cookie == null) {
                    continue;
                }
                String domain = cookie.optString("domain", "");
                String name = cookie.optString("name", "");
                String value = cookie.optString("value", "");
                if (name.isEmpty() || domain.isEmpty() || !domain.contains(host)) {
                    continue;
                }
                if (builder.length() > 0) {
                    builder.append("; ");
                }
                builder.append(name).append('=').append(value);
            }
            return builder.toString();
        } catch (Exception ignored) {
            return "";
        }
    }

    /** 轮询抓取教务 JSESSIONID；超时返回空串。 */
    static String waitForJwglCookie(long timeoutMillis, StringCanceller canceller) {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        HttpClient http;
        try {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        } catch (Throwable error) {
            throw new IllegalStateException("当前运行环境缺少 java.net.http 模块（HttpClient 不可用）", error);
        }
        while (System.currentTimeMillis() < deadline) {
            if (canceller != null && canceller.cancelled()) {
                return "";
            }
            try {
                String wsUrl = findPageWebSocket(http);
                if (!wsUrl.isEmpty()) {
                    String cookie = readCookies(http, wsUrl);
                    if (cookie != null && !cookie.isEmpty()) {
                        return cookie;
                    }
                }
            } catch (Exception ignored) {
            }
            try {
                Thread.sleep(1500L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return "";
            }
        }
        return "";
    }

    /** 取消信号（用户点「取消」时停止轮询）。 */
    interface StringCanceller {
        boolean cancelled();
    }

    /** 取当前页面的调试 WebSocket 地址。 */
    static String findPageWebSocket(HttpClient http) throws Exception {
        java.net.http.HttpRequest request = java.net.http.HttpRequest
                .newBuilder(URI.create("http://127.0.0.1:" + PORT + "/json/list"))
                .timeout(Duration.ofSeconds(3)).GET().build();
        java.net.http.HttpResponse<String> response =
                http.send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
        JSONArray targets = new JSONArray(response.body());
        String fallback = "";
        for (int i = 0; i < targets.length(); i++) {
            JSONObject target = targets.optJSONObject(i);
            if (target == null) {
                continue;
            }
            String ws = target.optString("webSocketDebuggerUrl", "");
            if (ws.isEmpty()) {
                continue;
            }
            if ("page".equals(target.optString("type", "")) && fallback.isEmpty()) {
                fallback = ws;
            }
            String url = target.optString("url", "");
            if (url.contains(JWGL_HOST) || url.contains("my.csu.edu.cn")) {
                return ws;
            }
        }
        return fallback;
    }

    /** 抓取过程的分阶段诊断（供界面展示，便于定位卡在哪一步）。 */
    static final class Diag {
        final java.util.List<String> lines = new java.util.ArrayList<>();
        final java.util.List<String> pageUrls = new java.util.ArrayList<>();

        synchronized void add(String line) {
            if (lines.size() < 40) {
                lines.add(line);
            }
        }

        synchronized void setPages(java.util.List<String> urls) {
            pageUrls.clear();
            pageUrls.addAll(urls);
        }

        synchronized String dump() {
            StringBuilder builder = new StringBuilder();
            for (String line : lines) {
                builder.append(line).append('\n');
            }
            if (!pageUrls.isEmpty()) {
                builder.append("当前页面：\n");
                int limit = Math.min(pageUrls.size(), 5);
                for (int i = 0; i < limit; i++) {
                    builder.append("  · ").append(pageUrls.get(i)).append('\n');
                }
            }
            return builder.toString().trim();
        }
    }

    /** 轮询抓取指定域名下的指定 Cookie（如 mail.csu.edu.cn 的 Coremail.sid）。 */
    static String waitForCookie(String host, String cookieName, long timeoutMillis,
                                StringCanceller canceller) {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).build();
        while (System.currentTimeMillis() < deadline) {
            if (canceller != null && canceller.cancelled()) {
                return "";
            }
            try {
                String wsUrl = findPageWebSocket(http);
                if (!wsUrl.isEmpty()) {
                    String raw = readCookieJson(http, wsUrl);
                    String value = extractCookieValue(raw, host, cookieName);
                    if (!value.isEmpty()) {
                        return value;
                    }
                }
            } catch (Exception ignored) {
            }
            try {
                Thread.sleep(1500L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return "";
            }
        }
        return "";
    }

    /** 通用 Cookie 解析：按域名后缀 + Cookie 名匹配。 */
    static String extractCookieValue(String raw, String host, String cookieName) {
        if (raw == null || raw.isEmpty() || host == null || cookieName == null) {
            return "";
        }
        try {
            JSONObject root = new JSONObject(raw);
            if (!root.has("result")) {
                return "";
            }
            JSONArray cookies = root.getJSONObject("result").optJSONArray("cookies");
            if (cookies == null) {
                return "";
            }
            for (int i = 0; i < cookies.length(); i++) {
                JSONObject cookie = cookies.optJSONObject(i);
                if (cookie == null) {
                    continue;
                }
                String name = cookie.optString("name", "");
                String domain = cookie.optString("domain", "");
                String value = cookie.optString("value", "");
                if (value.isEmpty() || !name.equals(cookieName)) {
                    continue;
                }
                if (domain.contains(host)) {
                    return value;
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    /** 通过 CDP 读取 Cookie，取教务 JSESSIONID。 */
    /** 通过 CDP 读取 Cookie（取教务 JSESSIONID）。 */
    static String readCookies(HttpClient http, String wsUrl) {
        return extractJsessionId(readCookieJson(http, wsUrl));
    }

    /** CDP WebSocket：Runtime.evaluate 执行单条 JS 表达式并返回字符串结果。 */
    static String evalJs(HttpClient http, String wsUrl, String expression) {
        java.util.concurrent.CompletableFuture<String> result =
                new java.util.concurrent.CompletableFuture<>();
        try {
            java.net.http.WebSocket socket = http.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .buildAsync(java.net.URI.create(wsUrl), new java.net.http.WebSocket.Listener() {
                        private final StringBuilder buffer = new StringBuilder();

                        @Override
                        public java.util.concurrent.CompletionStage<?> onText(
                                java.net.http.WebSocket webSocket, CharSequence data, boolean last) {
                            buffer.append(data);
                            if (last) {
                                String message = buffer.toString();
                                buffer.setLength(0);
                                if (message.contains("\"id\":2")) {
                                    if (!result.isDone()) {
                                        result.complete(message);
                                    }
                                }
                            }
                            webSocket.request(1);
                            return null;
                        }

                        @Override
                        public void onError(java.net.http.WebSocket webSocket, Throwable error) {
                            if (!result.isDone()) {
                                result.complete("");
                            }
                        }
                    }).get(6, TimeUnit.SECONDS);

            socket.sendText("{\"id\":1,\"method\":\"Runtime.enable\"}", true);
            JSONObject params = new JSONObject();
            params.put("expression", expression);
            params.put("returnByValue", true);
            JSONObject req = new JSONObject();
            req.put("id", 2);
            req.put("method", "Runtime.evaluate");
            req.put("params", params);
            socket.sendText(req.toString(), true);

            String raw;
            try {
                raw = result.get(6, TimeUnit.SECONDS);
            } catch (Exception error) {
                raw = "";
            }
            try {
                socket.sendClose(java.net.http.WebSocket.NORMAL_CLOSURE, "bye");
            } catch (Exception ignored) {
            }
            if (raw == null || raw.isEmpty()) {
                return "";
            }
            JSONObject root = new JSONObject(raw);
            JSONObject resObj = root.optJSONObject("result");
            if (resObj == null) {
                return "";
            }
            JSONObject inner = resObj.optJSONObject("result");
            if (inner == null) {
                return "";
            }
            Object val = inner.opt("value");
            return val == null ? "" : String.valueOf(val);
        } catch (Exception error) {
            return "";
        }
    }

    /** 通过 CDP 拉取全部 Cookie 的原始 JSON 响应。 */
    static String readCookieJson(HttpClient http, String wsUrl) {
        return readRaw(http, wsUrl);
    }

    /** CDP WebSocket：Network.enable + Network.getAllCookies，返回原始 JSON。 */
    static String readRaw(HttpClient http, String wsUrl) {
        java.util.concurrent.CompletableFuture<String> result =
                new java.util.concurrent.CompletableFuture<>();
        try {
            java.net.http.WebSocket socket = http.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .buildAsync(java.net.URI.create(wsUrl), new java.net.http.WebSocket.Listener() {
                        private final StringBuilder buffer = new StringBuilder();

                        @Override
                        public java.util.concurrent.CompletionStage<?> onText(
                                java.net.http.WebSocket webSocket, CharSequence data, boolean last) {
                            buffer.append(data);
                            if (last) {
                                String message = buffer.toString();
                                buffer.setLength(0);
                                if (message.contains("\"cookies\"")) {
                                    if (!result.isDone()) {
                                        result.complete(message);
                                    }
                                }
                            }
                            webSocket.request(1);
                            return null;
                        }

                        @Override
                        public void onError(java.net.http.WebSocket webSocket, Throwable error) {
                            if (!result.isDone()) {
                                result.complete("");
                            }
                        }
                    }).get(6, TimeUnit.SECONDS);

            socket.sendText("{\"id\":1,\"method\":\"Network.enable\"}", true);
            socket.sendText("{\"id\":2,\"method\":\"Network.getAllCookies\"}", true);
            String raw;
            try {
                raw = result.get(6, TimeUnit.SECONDS);
            } catch (Exception error) {
                raw = "";
            }
            try {
                socket.sendClose(java.net.http.WebSocket.NORMAL_CLOSURE, "bye");
            } catch (Exception ignored) {
            }
            return raw;
        } catch (Exception error) {
            return "";
        }
    }

    /** 从 CDP 返回的 JSON 里找教务域的 JSESSIONID。 */
    static String extractJsessionId(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        try {
            JSONObject root = new JSONObject(raw);
            if (!root.has("result")) {
                return "";
            }
            JSONArray cookies = root.getJSONObject("result").optJSONArray("cookies");
            if (cookies == null) {
                return "";
            }
            for (int i = 0; i < cookies.length(); i++) {
                JSONObject cookie = cookies.optJSONObject(i);
                if (cookie == null) {
                    continue;
                }
                String name = cookie.optString("name", "");
                String domain = cookie.optString("domain", "");
                String value = cookie.optString("value", "");
                if (!"JSESSIONID".equalsIgnoreCase(name) || value.isEmpty()) {
                    continue;
                }
                if (domain.contains(JWGL_HOST) || domain.contains("csujwc")) {
                    return value;
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }
    /** 检测 CDP 端口是否可用（浏览器是否真的带着调试端口启动）。 */
    static boolean isPortReady() {
        try {
            HttpClient http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(2))
                    .proxy(HttpClient.Builder.NO_PROXY).build();
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder(
                            java.net.URI.create("http://127.0.0.1:" + PORT + "/json/version"))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            return http.send(request, java.net.http.HttpResponse.BodyHandlers.ofString())
                    .statusCode() == 200;
        } catch (Exception error) {
            return false;
        }
    }

    /** 列出当前所有标签页的 URL（诊断用）。 */
    static java.util.List<String> listPages() {
        java.util.List<String> urls = new java.util.ArrayList<>();
        try {
            HttpClient http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(2))
                    .proxy(HttpClient.Builder.NO_PROXY).build();
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder(
                            java.net.URI.create("http://127.0.0.1:" + PORT + "/json/list"))
                    .timeout(Duration.ofSeconds(3)).GET().build();
            String body = http.send(request,
                    java.net.http.HttpResponse.BodyHandlers.ofString()).body();
            JSONArray targets = new JSONArray(body);
            for (int i = 0; i < targets.length(); i++) {
                JSONObject target = targets.optJSONObject(i);
                if (target == null) {
                    continue;
                }
                String url = target.optString("url", "");
                String type = target.optString("type", "");
                if (!url.isEmpty() && ("page".equals(type) || type.isEmpty())) {
                    urls.add(url);
                }
            }
        } catch (Exception ignored) {
        }
        return urls;
    }

}