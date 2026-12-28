package com.csu.dk.desktop;

import com.csu.dk.core.Outcome;
import com.csu.dk.exam.Exam;
import com.csu.dk.lms.LmsParser;
import com.csu.dk.schedule.Course;
import com.csu.dk.schedule.ScheduleMath;
import com.csu.dk.schedule.SectionTimes;
import com.csu.dk.weather.Weather;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * 电脑端内置「iPhone / 手机液态玻璃随身版」本地 Web 服务。
 *
 * <p>基于 JDK 17 内置 {@link HttpServer}（零第三方依赖），绑定局域网端口（默认 18920），
 * 供同一 Wi-Fi（或通过 Tailscale / Cloudflare Tunnel 穿透后）的 iPhone Safari 直接访问并
 * 「添加到主屏幕」作为全屏 Apple Liquid Glass 伴侣应用使用。
 */
final class MobileWebServer {

    static final int DEFAULT_PORT = 18920;
    private static final String KEY_ENABLED = "mobile.web.enabled";
    private static final String KEY_PORT = "mobile.web.port";
    private static final String KEY_PIN = "mobile.web.pin";

    private static HttpServer server;
    private static DesktopPrefs prefs;
    private static int activePort = DEFAULT_PORT;
    private static final Set<String> VALID_TOKENS = ConcurrentHashMap.newKeySet();
    private static final List<Runnable> STATUS_LISTENERS = new ArrayList<>();

    private MobileWebServer() {
    }

    static synchronized void initAndMaybeStart(DesktopPrefs desktopPrefs) {
        prefs = desktopPrefs;
        ensurePin();
        DesktopRuntime.registerStopper(MobileWebServer::stop);
        if (isEnabledPref()) {
            try {
                start(configuredPort());
            } catch (Exception ignored) {
            }
        }
    }

    static synchronized boolean isRunning() {
        return server != null;
    }

    static synchronized int activePort() {
        return activePort;
    }

    static synchronized boolean isEnabledPref() {
        return prefs != null && "true".equalsIgnoreCase(prefs.get(KEY_ENABLED, "false"));
    }

    static synchronized int configuredPort() {
        if (prefs == null) {
            return DEFAULT_PORT;
        }
        try {
            int p = Integer.parseInt(prefs.get(KEY_PORT, String.valueOf(DEFAULT_PORT)).trim());
            return (p >= 1024 && p <= 65535) ? p : DEFAULT_PORT;
        } catch (Exception ignored) {
            return DEFAULT_PORT;
        }
    }

    static synchronized String pin() {
        return ensurePin();
    }

    static synchronized String regeneratePin() {
        String fresh = randomPin();
        if (prefs != null) {
            prefs.set(KEY_PIN, fresh);
        }
        VALID_TOKENS.clear();
        notifyListeners();
        return fresh;
    }

    private static String ensurePin() {
        String existing = prefs == null ? "" : prefs.get(KEY_PIN, "");
        if (existing != null && existing.matches("\\d{6}")) {
            return existing;
        }
        String fresh = randomPin();
        if (prefs != null) {
            prefs.set(KEY_PIN, fresh);
        }
        return fresh;
    }

    private static String randomPin() {
        SecureRandom rng = new SecureRandom();
        return String.format(Locale.ROOT, "%06d", rng.nextInt(1_000_000));
    }

    static synchronized void onStatusChanged(Runnable listener) {
        if (listener != null && !STATUS_LISTENERS.contains(listener)) {
            STATUS_LISTENERS.add(listener);
        }
    }

    private static void notifyListeners() {
        for (Runnable r : new ArrayList<>(STATUS_LISTENERS)) {
            try {
                r.run();
            } catch (Exception ignored) {
            }
        }
    }

    /** 启动本地伴侣服务（端口被占用时自动顺延尝试）。 */
    static synchronized int start(int preferredPort) throws IOException {
        if (server != null) {
            return activePort;
        }
        ensurePin();
        IOException lastError = null;
        int base = (preferredPort >= 1024 && preferredPort <= 65535) ? preferredPort : DEFAULT_PORT;
        for (int offset = 0; offset < 10; offset++) {
            int candidate = base + offset;
            try {
                HttpServer s = HttpServer.create(new InetSocketAddress("0.0.0.0", candidate), 32);
                registerRoutes(s);
                s.setExecutor(Executors.newFixedThreadPool(4, r -> {
                    Thread t = new Thread(r, "mobile-web-" + candidate);
                    t.setDaemon(true);
                    return t;
                }));
                s.start();
                server = s;
                activePort = candidate;
                if (prefs != null) {
                    prefs.set(KEY_ENABLED, "true");
                    prefs.set(KEY_PORT, String.valueOf(candidate));
                }
                notifyListeners();
                return candidate;
            } catch (IOException err) {
                lastError = err;
            }
        }
        throw lastError != null ? lastError : new IOException("无法绑定本地端口");
    }

    static synchronized void stop() {
        if (server != null) {
            try {
                server.stop(0);
            } catch (Exception ignored) {
            }
            server = null;
        }
        VALID_TOKENS.clear();
        if (prefs != null) {
            prefs.set(KEY_ENABLED, "false");
        }
        notifyListeners();
    }

    /** 获取本机最合适的局域网 IPv4 地址（优先 Wi-Fi / 以太网，排除虚拟网卡）。 */
    static List<String> lanAddresses() {
        List<String> preferred = new ArrayList<>();
        List<String> fallback = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback() || nif.isVirtual()) {
                    continue;
                }
                String name = ((nif.getDisplayName() == null ? "" : nif.getDisplayName()) + " " + nif.getName())
                        .toLowerCase(Locale.ROOT);
                boolean isVirt = name.contains("virtual") || name.contains("vmware") || name.contains("vbox")
                        || name.contains("hyper-v") || name.contains("wsl") || name.contains("docker")
                        || name.contains("loopback") || name.contains("npcap") || name.contains("bluetooth");
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && addr.isSiteLocalAddress()) {
                        String ip = addr.getHostAddress();
                        if (!isVirt && (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172."))) {
                            preferred.add(ip);
                        } else {
                            fallback.add(ip);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        List<String> all = new ArrayList<>(preferred);
        for (String ip : fallback) {
            if (!all.contains(ip)) {
                all.add(ip);
            }
        }
        if (all.isEmpty()) {
            all.add("127.0.0.1");
        }
        return all;
    }

    /** 自动检测本机 Tailscale 固定虚拟 IPv4（100.64.0.0/10，CGNAT 网段），未连接返回空串。 */
    static String tailscaleAddress() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback()) {
                    continue;
                }
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address) {
                        byte[] b = addr.getAddress();
                        int first = b[0] & 0xFF;
                        int second = b[1] & 0xFF;
                        if (first == 100 && second >= 64 && second <= 127) {
                            return addr.getHostAddress();
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    static String tailscaleUrl(boolean includePin) {
        String ip = tailscaleAddress();
        if (ip.isEmpty()) {
            return "";
        }
        int port = isRunning() ? activePort : configuredPort();
        return "http://" + ip + ":" + port + (includePin ? ("/?pin=" + pin()) : "");
    }

    static String primaryUrl(boolean includePin) {
        String ip = lanAddresses().get(0);
        int port = isRunning() ? activePort : configuredPort();
        return "http://" + ip + ":" + port + (includePin ? ("/?pin=" + pin()) : "");
    }

    // ------------------------------------------------------------------
    // 路由注册
    // ------------------------------------------------------------------

    private static void registerRoutes(HttpServer s) {
        s.createContext("/", MobileWebServer::handleIndex);
        s.createContext("/manifest.json", MobileWebServer::handleManifest);
        s.createContext("/icon.svg", MobileWebServer::handleIcon);
        s.createContext("/api/ping", MobileWebServer::handlePing);
        s.createContext("/api/auth", MobileWebServer::handleAuth);
        s.createContext("/api/overview", ex -> withAuth(ex, MobileWebServer::handleOverview));
        s.createContext("/api/timetable", ex -> withAuth(ex, MobileWebServer::handleTimetable));
        s.createContext("/api/timetable/add", ex -> withAuth(ex, MobileWebServer::handleTimetableAdd));
        s.createContext("/api/timetable/update", ex -> withAuth(ex, MobileWebServer::handleTimetableUpdate));
        s.createContext("/api/timetable/delete", ex -> withAuth(ex, MobileWebServer::handleTimetableDelete));
        s.createContext("/api/todos", ex -> withAuth(ex, MobileWebServer::handleTodos));
        s.createContext("/api/services", ex -> withAuth(ex, MobileWebServer::handleServices));
        s.createContext("/api/lab", ex -> withAuth(ex, MobileWebServer::handleLab));
        s.createContext("/api/lab/refresh", ex -> withAuth(ex, MobileWebServer::handleLabRefresh));
        s.createContext("/api/action/checkin", ex -> withAuth(ex, MobileWebServer::handleCheckin));
        s.createContext("/api/action/sync", ex -> withAuth(ex, MobileWebServer::handleSync));
        s.createContext("/api/ai/chat", ex -> withAuth(ex, MobileWebServer::handleAiChat));
    }

    private interface Handler {
        void handle(HttpExchange ex) throws Exception;
    }

    private static void withAuth(HttpExchange ex, Handler handler) {
        try {
            if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
                sendText(ex, 204, "text/plain", "");
                return;
            }
            if (!isAuthorized(ex)) {
                JSONObject err = new JSONObject();
                err.put("ok", false);
                err.put("error", "未授权，请输入 6 位访问口令");
                sendJson(ex, 401, err);
                return;
            }
            handler.handle(ex);
        } catch (Throwable error) {
            try {
                JSONObject err = new JSONObject();
                err.put("ok", false);
                err.put("error", error.getMessage() == null ? error.toString() : error.getMessage());
                sendJson(ex, 500, err);
            } catch (Exception ignored) {
            }
        }
    }

    private static boolean isAuthorized(HttpExchange ex) {
        String token = ex.getRequestHeaders().getFirst("X-Token");
        if (token != null && VALID_TOKENS.contains(token.trim())) {
            return true;
        }
        String cookie = ex.getRequestHeaders().getFirst("Cookie");
        if (cookie != null) {
            for (String part : cookie.split(";")) {
                String trimmed = part.trim();
                if (trimmed.startsWith("zn_token=")) {
                    String val = trimmed.substring("zn_token=".length()).trim();
                    if (VALID_TOKENS.contains(val)) {
                        return true;
                    }
                }
            }
        }
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String qPin = q.get("pin");
        return qPin != null && qPin.equals(pin());
    }

    // ------------------------------------------------------------------
    // API 处理
    // ------------------------------------------------------------------

    private static void handlePing(HttpExchange ex) throws IOException {
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("version", DesktopApp.VERSION);
        out.put("port", activePort);
        sendJson(ex, 200, out);
    }

    private static void handleAuth(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, new JSONObject().put("ok", false).put("error", "Method Not Allowed"));
            return;
        }
        String body = readBody(ex);
        String supplied = "";
        try {
            supplied = new JSONObject(body).optString("pin", "").trim();
        } catch (Exception ignored) {
        }
        if (!pin().equals(supplied)) {
            sendJson(ex, 401, new JSONObject().put("ok", false).put("error", "口令错误，请在电脑端核对 6 位数字口令"));
            return;
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        VALID_TOKENS.add(token);
        ex.getResponseHeaders().add("Set-Cookie", "zn_token=" + token + "; Path=/; Max-Age=2592000; SameSite=Lax");
        sendJson(ex, 200, new JSONObject().put("ok", true).put("token", token));
    }

    private static void handleOverview(HttpExchange ex) throws IOException {
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("version", DesktopApp.VERSION);

        Calendar cal = Calendar.getInstance();
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        String greeting = hour < 6 ? "夜深了" : hour < 12 ? "早上好" : hour < 14 ? "中午好"
                : hour < 18 ? "下午好" : "晚上好";
        List<String> accounts = prefs == null ? Collections.emptyList() : prefs.accounts();
        String account = accounts.isEmpty() ? "" : Shell.maskId(accounts.get(0));
        out.put("greeting", greeting);
        out.put("account", account.isEmpty() ? "未登录" : account);
        out.put("dateText", new SimpleDateFormat("yyyy年M月d日 · EEEE", Locale.CHINA).format(new Date()));

        long fm = firstMondayMillis();
        int week = ScheduleMath.weekOf(fm, System.currentTimeMillis());
        int dow = ScheduleMath.dayOfWeek(System.currentTimeMillis());
        out.put("week", week);
        out.put("dayOfWeek", dow);

        Weather weather = WeatherHelper.cached(prefs);
        if (weather != null) {
            JSONObject w = new JSONObject();
            w.put("summary", WeatherHelper.shortSummary(weather));
            w.put("temp", weather.currentText());
            w.put("desc", weather.description());
            w.put("range", weather.rangeText());
            w.put("umbrella", weather.needUmbrella());
            out.put("weather", w);
        }

        SectionTimes times = prefs == null ? SectionTimes.defaults() : prefs.sectionTimes();
        List<Course> today = filterCourses(loadCourses(), week, dow);
        JSONArray todayArr = new JSONArray();
        for (Course c : today) {
            todayArr.put(courseToJson(c, times));
        }
        out.put("todayCourses", todayArr);
        out.put("todayCount", today.size());

        String balance = prefs == null ? "" : prefs.get("card.balance", "");
        out.put("cardBalance", balance.isEmpty() ? "--" : ("¥" + balance));
        out.put("cardUpdated", prefs == null ? "" : prefs.get("card.updated", ""));

        String checkinStatus = prefs == null ? "" : prefs.get("checkin.lastStatus", "尚未查询");
        out.put("checkinStatus", checkinStatus);
        out.put("checkinTime", prefs == null ? "" : prefs.get("checkin.lastTime", ""));

        List<LmsParser.Todo> lmsTodos = prefs == null ? Collections.emptyList() : new LmsTodoStore(prefs).todos();
        List<HomeworkStore.Item> localHw = prefs == null ? Collections.emptyList() : new HomeworkStore(prefs).pending();
        out.put("todoCount", lmsTodos.size() + localHw.size());

        List<Exam> exams = prefs == null ? Collections.emptyList() : new ExamStore(prefs).upcoming();
        if (!exams.isEmpty()) {
            Exam next = exams.get(0);
            JSONObject exObj = new JSONObject();
            exObj.put("course", next.courseName);
            exObj.put("time", next.timeText);
            exObj.put("room", next.displayRoom());
            exObj.put("countdown", ExamStore.countdownText(next, System.currentTimeMillis()));
            exObj.put("category", next.stage);
            out.put("nextExam", exObj);
        }

        sendJson(ex, 200, out);
    }

    private static void handleTimetable(HttpExchange ex) throws IOException {
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        long fm = firstMondayMillis();
        int currentWeek = Math.max(1, ScheduleMath.weekOf(fm, System.currentTimeMillis()));
        int week = currentWeek;
        try {
            if (q.containsKey("week")) {
                week = Math.max(1, Math.min(30, Integer.parseInt(q.get("week"))));
            }
        } catch (Exception ignored) {
        }
        int totalWeeks = prefs == null ? 20 : prefs.timetableTotalWeeks();
        SectionTimes times = prefs == null ? SectionTimes.defaults() : prefs.sectionTimes();
        List<Course> all = loadCourses();

        JSONArray days = new JSONArray();
        String[] dayNames = {"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        for (int d = 1; d <= 7; d++) {
            List<Integer> indices = new ArrayList<>();
            for (int idx = 0; idx < all.size(); idx++) {
                Course c = all.get(idx);
                if (c.dayOfWeek == d && (week <= 0 || c.inWeek(week))) {
                    indices.add(idx);
                }
            }
            indices.sort(Comparator.comparingInt(i -> all.get(i).startSection));
            JSONObject dayObj = new JSONObject();
            dayObj.put("dayOfWeek", d);
            dayObj.put("label", dayNames[d]);
            JSONArray items = new JSONArray();
            for (int idx : indices) {
                JSONObject cj = courseToJson(all.get(idx), times);
                cj.put("idx", idx);
                items.put(cj);
            }
            dayObj.put("courses", items);
            days.put(dayObj);
        }

        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("currentWeek", currentWeek);
        out.put("week", week);
        out.put("totalWeeks", totalWeeks);
        out.put("todayDow", ScheduleMath.dayOfWeek(System.currentTimeMillis()));
        out.put("days", days);
        sendJson(ex, 200, out);
    }

    private static synchronized void handleTimetableAdd(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, new JSONObject().put("ok", false).put("error", "Method Not Allowed"));
            return;
        }
        try {
            JSONObject body = new JSONObject(readBody(ex));
            Course course = parseCoursePayload(body, -1);
            List<Course> all = loadCourses();
            all.add(course);
            saveCourses(all);
            sendJson(ex, 200, new JSONObject().put("ok", true).put("message", "已添加课程「" + course.name + "」"));
        } catch (IllegalArgumentException err) {
            sendJson(ex, 400, new JSONObject().put("ok", false).put("error", err.getMessage()));
        }
    }

    private static synchronized void handleTimetableUpdate(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, new JSONObject().put("ok", false).put("error", "Method Not Allowed"));
            return;
        }
        try {
            JSONObject body = new JSONObject(readBody(ex));
            int idx = body.optInt("idx", -1);
            List<Course> all = loadCourses();
            if (idx < 0 || idx >= all.size()) {
                sendJson(ex, 400, new JSONObject().put("ok", false).put("error", "课程不存在，请刷新后重试"));
                return;
            }
            Course existing = all.get(idx);
            Course updated = parseCoursePayload(body, existing.colorIndex);
            all.set(idx, updated);
            saveCourses(all);
            sendJson(ex, 200, new JSONObject().put("ok", true).put("message", "已更新课程「" + updated.name + "」"));
        } catch (IllegalArgumentException err) {
            sendJson(ex, 400, new JSONObject().put("ok", false).put("error", err.getMessage()));
        }
    }

    private static synchronized void handleTimetableDelete(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, new JSONObject().put("ok", false).put("error", "Method Not Allowed"));
            return;
        }
        JSONObject body = new JSONObject(readBody(ex));
        int idx = body.optInt("idx", -1);
        List<Course> all = loadCourses();
        if (idx < 0 || idx >= all.size()) {
            sendJson(ex, 400, new JSONObject().put("ok", false).put("error", "课程不存在，请刷新后重试"));
            return;
        }
        Course removed = all.remove(idx);
        saveCourses(all);
        sendJson(ex, 200, new JSONObject().put("ok", true).put("message", "已删除课程「" + removed.name + "」"));
    }

    private static Course parseCoursePayload(JSONObject body, int colorIndex) {
        String name = body.optString("name", "").trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("请输入课程名称");
        }
        int day = body.optInt("dayOfWeek", 1);
        if (day < 1 || day > 7) {
            throw new IllegalArgumentException("星期范围应为周一至周日");
        }
        int start = body.optInt("startSection", 1);
        int end = body.optInt("endSection", start);
        if (start < 1 || start > 12 || end < start || end > 12) {
            throw new IllegalArgumentException("节次范围应为 1-12 节且结束节次不小于开始节次");
        }
        String teacher = body.optString("teacher", "").trim();
        String location = body.optString("location", "").trim();
        String note = body.optString("note", "").trim();
        List<Integer> weeks = parseWeeksText(body.optString("weeksText", ""));
        return new Course(name, teacher, location, day, start, end, "", "", weeks, colorIndex, note);
    }

    private static List<Integer> parseWeeksText(String raw) {
        List<Integer> list = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty() || "每周".equals(raw.trim())) {
            return list;
        }
        String s = raw.replace("，", ",").replace("、", ",").replace("周", "").trim();
        for (String part : s.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) {
                continue;
            }
            boolean oddOnly = p.contains("单");
            boolean evenOnly = p.contains("双");
            p = p.replace("单", "").replace("双", "").replace("(", "").replace(")", "")
                    .replace("（", "").replace("）", "").trim();
            if (p.contains("-")) {
                String[] ab = p.split("-");
                if (ab.length == 2) {
                    try {
                        int a = Math.max(1, Integer.parseInt(ab[0].trim()));
                        int b = Math.min(30, Integer.parseInt(ab[1].trim()));
                        for (int w = a; w <= b; w++) {
                            if (oddOnly && w % 2 == 0) continue;
                            if (evenOnly && w % 2 != 0) continue;
                            if (!list.contains(w)) list.add(w);
                        }
                    } catch (Exception ignored) {
                    }
                }
            } else {
                try {
                    int w = Integer.parseInt(p);
                    if (w >= 1 && w <= 30 && !list.contains(w)) {
                        list.add(w);
                    }
                } catch (Exception ignored) {
                }
            }
        }
        Collections.sort(list);
        return list;
    }

    private static String formatWeeksText(List<Integer> weeks) {
        if (weeks == null || weeks.isEmpty()) {
            return "每周";
        }
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < weeks.size()) {
            int start = weeks.get(i);
            int end = start;
            while (i + 1 < weeks.size() && weeks.get(i + 1) == end + 1) {
                i++;
                end = weeks.get(i);
            }
            if (sb.length() > 0) sb.append(",");
            sb.append(start == end ? String.valueOf(start) : (start + "-" + end));
            i++;
        }
        return sb.toString();
    }

    private static void saveCourses(List<Course> courses) {
        if (prefs == null) {
            return;
        }
        JSONArray arr = new JSONArray();
        for (Course c : courses) {
            if (c != null) {
                arr.put(c.toJson());
            }
        }
        prefs.setTimetable(arr.toString());
        DesktopApp.refreshTimetableAndDashboard();
    }

    private static void handleTodos(HttpExchange ex) throws IOException {
        JSONObject out = new JSONObject();
        out.put("ok", true);

        JSONArray lmsArr = new JSONArray();
        if (prefs != null) {
            for (LmsParser.Todo t : new LmsTodoStore(prefs).todos()) {
                JSONObject o = new JSONObject();
                o.put("title", t.title);
                o.put("course", t.courseName);
                o.put("deadline", LmsParser.formatDeadline(t.endTimeMillis));
                o.put("urgent", t.endTimeMillis > 0 && (t.endTimeMillis - System.currentTimeMillis()) < 48L * 3600_000L);
                lmsArr.put(o);
            }
        }
        out.put("lmsTodos", lmsArr);

        JSONArray hwArr = new JSONArray();
        if (prefs != null) {
            for (HomeworkStore.Item h : new HomeworkStore(prefs).pending()) {
                JSONObject o = new JSONObject();
                o.put("title", h.title);
                o.put("course", h.course);
                o.put("deadline", HomeworkStore.formatDate(h.dueMillis));
                hwArr.put(o);
            }
        }
        out.put("homeworks", hwArr);

        JSONArray remArr = new JSONArray();
        if (prefs != null) {
            for (ReminderStore.Item r : new ReminderStore(prefs).pending()) {
                JSONObject o = new JSONObject();
                o.put("title", r.title);
                o.put("note", r.note);
                o.put("time", r.timeMillis > 0
                        ? new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(r.timeMillis)) : "");
                remArr.put(o);
            }
        }
        out.put("reminders", remArr);

        JSONArray examArr = new JSONArray();
        if (prefs != null) {
            for (Exam e : new ExamStore(prefs).upcoming()) {
                JSONObject o = new JSONObject();
                o.put("course", e.courseName);
                o.put("time", e.timeText);
                o.put("room", e.displayRoom());
                o.put("category", e.stage);
                o.put("countdown", ExamStore.countdownText(e, System.currentTimeMillis()));
                examArr.put(o);
            }
        }
        out.put("exams", examArr);
        sendJson(ex, 200, out);
    }

    private static void handleServices(HttpExchange ex) throws IOException {
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("cardBalance", prefs == null ? "" : prefs.get("card.balance", ""));
        out.put("cardUpdated", prefs == null ? "" : prefs.get("card.updated", ""));
        out.put("checkinStatus", prefs == null ? "" : prefs.get("checkin.lastStatus", "尚未查询"));
        out.put("checkinTime", prefs == null ? "" : prefs.get("checkin.lastTime", ""));
        out.put("mailSummary", prefs == null ? "" : prefs.get("mail.summary", "请在电脑端邮箱页同步"));
        out.put("librarySummary", prefs == null ? "" : prefs.get("library.summary", "请在电脑端图书借阅页查看"));
        JSONArray labScores = parseJsonArray(prefs == null ? "" : prefs.get("lab.scores", ""));
        JSONArray labSessions = parseJsonArray(prefs == null ? "" : prefs.get("lab.sessions", ""));
        out.put("labSummary", labScores.length() > 0 || labSessions.length() > 0
                ? ("已出 " + labScores.length() + " 项成绩 · " + labSessions.length() + " 场实验（点击查看）")
                : "暂无缓存，点此查看或刷新大物实验成绩");
        out.put("labScoreCount", labScores.length());
        out.put("courseCount", loadCourses().size());
        sendJson(ex, 200, out);
    }

    private static void handleLab(HttpExchange ex) throws IOException {
        JSONArray scores = parseJsonArray(prefs == null ? "" : prefs.get("lab.scores", ""));
        JSONArray sessions = parseJsonArray(prefs == null ? "" : prefs.get("lab.sessions", ""));
        double sum = 0;
        int graded = 0;
        for (int i = 0; i < scores.length(); i++) {
            JSONObject s = scores.optJSONObject(i);
            if (s != null) {
                try {
                    String sc = s.optString("labScore", "").trim();
                    if (!sc.isEmpty()) {
                        sum += Double.parseDouble(sc);
                        graded++;
                    }
                } catch (Exception ignored) {
                }
            }
        }
        long updated = 0L;
        try {
            updated = Long.parseLong(prefs == null ? "0" : prefs.get("lab.updated", "0"));
        } catch (Exception ignored) {
        }
        String updatedText = updated > 0
                ? new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(updated))
                : "尚未同步";
        String cookie = prefs == null ? "" : prefs.getSecret("lab.cookie");

        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("scores", scores);
        out.put("sessions", sessions);
        out.put("gradedCount", graded);
        out.put("avgScore", graded > 0 ? String.format(Locale.ROOT, "%.1f", sum / graded) : "--");
        out.put("updatedText", updatedText);
        out.put("hasSession", cookie != null && !cookie.trim().isEmpty());
        sendJson(ex, 200, out);
    }

    private static void handleLabRefresh(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, new JSONObject().put("ok", false).put("error", "Method Not Allowed"));
            return;
        }
        try {
            String msg = LabPage.syncBlocking(prefs);
            sendJson(ex, 200, new JSONObject().put("ok", true).put("message", msg));
        } catch (Throwable err) {
            sendJson(ex, 200, new JSONObject().put("ok", false)
                    .put("error", err.getMessage() == null ? err.toString() : err.getMessage()));
        }
    }

    private static JSONArray parseJsonArray(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return new JSONArray();
        }
        try {
            return new JSONArray(raw);
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }

    private static void handleCheckin(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, new JSONObject().put("ok", false).put("error", "Method Not Allowed"));
            return;
        }
        if (prefs == null || prefs.accounts().isEmpty()) {
            sendJson(ex, 400, new JSONObject().put("ok", false).put("error", "电脑端尚未保存学号密码"));
            return;
        }
        String account = prefs.accounts().get(0);
        try {
            Outcome outcome = new CheckinService(prefs).runOne(account, false);
            String nowText = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date());
            String status = outcome.message == null || outcome.message.isEmpty()
                    ? outcome.status : outcome.message;
            prefs.set("checkin.lastStatus", status);
            prefs.set("checkin.lastTime", nowText);
            DesktopApp.refreshTimetableAndDashboard();
            JSONObject out = new JSONObject();
            out.put("ok", outcome.exitCode() == 0);
            out.put("status", status);
            out.put("time", nowText);
            sendJson(ex, 200, out);
        } catch (Throwable error) {
            sendJson(ex, 200, new JSONObject()
                    .put("ok", false)
                    .put("status", CheckinService.describe(error)));
        }
    }

    private static void handleSync(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, new JSONObject().put("ok", false).put("error", "Method Not Allowed"));
            return;
        }
        if (prefs == null || prefs.accounts().isEmpty()) {
            sendJson(ex, 400, new JSONObject().put("ok", false).put("error", "电脑端尚未保存学号密码"));
            return;
        }
        String account = prefs.accounts().get(0);
        String password = prefs.password(account);
        if (password == null || password.isEmpty()) {
            sendJson(ex, 400, new JSONObject().put("ok", false).put("error", "电脑端未保存统一认证密码"));
            return;
        }
        StringBuilder summary = new StringBuilder();
        int okCount = 0;
        // 1. 畅课待办静默同步
        LmsTodoStore.SyncResult lms = new LmsTodoStore(prefs).sync(account, password);
        if (lms.ok) {
            okCount++;
            summary.append("畅课待办(").append(lms.count).append(") ");
        }
        // 2. 长沙实时天气刷新
        try {
            String raw = new com.csu.dk.weather.WeatherClient(new com.csu.dk.core.HttpSession()).fetch();
            Weather w = com.csu.dk.weather.WeatherParser.parse(raw, System.currentTimeMillis());
            if (w != null) {
                prefs.set("weather.cache", w.toJson().toString());
                okCount++;
                summary.append("天气 ");
            }
        } catch (Exception ignored) {
        }
        // 3. 打卡状态查询
        try {
            Outcome o = new CheckinService(prefs).runOne(account, true);
            String st = o.message == null || o.message.isEmpty() ? o.status : o.message;
            prefs.set("checkin.lastStatus", st);
            prefs.set("checkin.lastTime", new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date()));
            okCount++;
            summary.append("打卡状态 ");
        } catch (Exception ignored) {
        }
        DesktopApp.refreshTimetableAndDashboard();
        JSONObject out = new JSONObject();
        out.put("ok", okCount > 0);
        out.put("message", okCount > 0 ? ("已同步：" + summary.toString().trim()) : "同步未能更新数据，请在电脑端检查登录状态");
        sendJson(ex, 200, out);
    }

    private static void handleAiChat(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, new JSONObject().put("ok", false).put("error", "Method Not Allowed"));
            return;
        }
        String body = readBody(ex);
        String question = "";
        try {
            question = new JSONObject(body).optString("question", "").trim();
        } catch (Exception ignored) {
        }
        if (question.isEmpty()) {
            sendJson(ex, 400, new JSONObject().put("ok", false).put("error", "请输入问题"));
            return;
        }
        try {
            String reply = AiPage.askFromCompanion(prefs, question);
            sendJson(ex, 200, new JSONObject().put("ok", true).put("reply", reply));
        } catch (Throwable error) {
            sendJson(ex, 200, new JSONObject().put("ok", false)
                    .put("error", error.getMessage() == null ? error.toString() : error.getMessage()));
        }
    }

    // ------------------------------------------------------------------
    // 静态资源（Apple Liquid Glass iOS PWA）
    // ------------------------------------------------------------------

    private static void handleIndex(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if (!"/".equals(path) && !"/index.html".equals(path)) {
            sendText(ex, 404, "text/plain; charset=utf-8", "Not Found");
            return;
        }
        sendText(ex, 200, "text/html; charset=utf-8", MobileWebUi.HTML);
    }

    private static void handleManifest(HttpExchange ex) throws IOException {
        String manifest = "{\n"
                + "  \"name\": \"中南管家\",\n"
                + "  \"short_name\": \"中南管家\",\n"
                + "  \"start_url\": \"/\",\n"
                + "  \"display\": \"standalone\",\n"
                + "  \"background_color\": \"#DCE9FA\",\n"
                + "  \"theme_color\": \"#007AFF\",\n"
                + "  \"icons\": [{\"src\": \"/icon.svg\", \"sizes\": \"any\", \"type\": \"image/svg+xml\"}]\n"
                + "}";
        sendText(ex, 200, "application/manifest+json; charset=utf-8", manifest);
    }

    private static void handleIcon(HttpExchange ex) throws IOException {
        String svg = "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 180 180'>"
                + "<defs><linearGradient id='g' x1='0' y1='0' x2='1' y2='1'>"
                + "<stop offset='0%' stop-color='#1A8CFF'/><stop offset='100%' stop-color='#0056D6'/>"
                + "</linearGradient></defs>"
                + "<rect width='180' height='180' rx='42' fill='url(#g)'/>"
                + "<text x='90' y='118' text-anchor='middle' fill='#fff' font-size='92' "
                + "font-weight='700' font-family='-apple-system,PingFang SC,sans-serif'>中</text>"
                + "</svg>";
        sendText(ex, 200, "image/svg+xml; charset=utf-8", svg);
    }

    // ------------------------------------------------------------------
    // 课表与通用工具
    // ------------------------------------------------------------------

    private static long firstMondayMillis() {
        long fm = prefs == null ? 0L : prefs.firstMondayMillis();
        return fm > 0 ? fm : TimetablePanel.estimateFirstMondayMillis();
    }

    private static List<Course> loadCourses() {
        List<Course> list = new ArrayList<>();
        if (prefs == null) {
            return list;
        }
        try {
            String raw = prefs.timetable();
            if (raw != null && !raw.trim().isEmpty()) {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    Course c = Course.fromJson(arr.optJSONObject(i));
                    if (c != null) {
                        list.add(c);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private static List<Course> filterCourses(List<Course> all, int week, int dow) {
        List<Course> out = new ArrayList<>();
        for (Course c : all) {
            if (c.dayOfWeek == dow && (week <= 0 || c.inWeek(week))) {
                out.add(c);
            }
        }
        out.sort(Comparator.comparingInt(c -> c.startSection));
        return out;
    }

    private static JSONObject courseToJson(Course c, SectionTimes times) {
        JSONObject o = new JSONObject();
        o.put("name", c.name);
        o.put("teacher", c.teacher);
        o.put("location", c.location);
        o.put("dayOfWeek", c.dayOfWeek);
        o.put("startSection", c.startSection);
        o.put("endSection", c.endSection);
        o.put("timeRange", times.start(c.startSection) + " ~ " + times.end(c.endSection));
        o.put("weeksText", formatWeeksText(c.weeks));
        o.put("note", c.note);
        return o;
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return map;
        }
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                map.put(pair.substring(0, eq), pair.substring(eq + 1));
            }
        }
        return map;
    }

    private static String readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            byte[] buf = in.readAllBytes();
            return new String(buf, StandardCharsets.UTF_8);
        }
    }

    private static void sendJson(HttpExchange ex, int code, JSONObject obj) throws IOException {
        sendText(ex, code, "application/json; charset=utf-8", obj.toString());
    }

    private static void sendText(HttpExchange ex, int code, String contentType, String body) throws IOException {
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", contentType);
        h.set("Cache-Control", "no-store");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(code, code == 204 ? -1 : bytes.length);
        if (code != 204) {
            try (OutputStream out = ex.getResponseBody()) {
                out.write(bytes);
            }
        }
    }

    // ------------------------------------------------------------------
    // Apple Liquid Glass iOS PWA 前端页面（原生 Safari 毛玻璃质感）
    // ------------------------------------------------------------------

    private static final String IOS_PWA_HTML = "<!DOCTYPE html>\n"
            + "<html lang='zh-CN'>\n<head>\n"
            + "<meta charset='utf-8'>\n"
            + "<meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1,viewport-fit=cover'>\n"
            + "<meta name='apple-mobile-web-app-capable' content='yes'>\n"
            + "<meta name='apple-mobile-web-app-status-bar-style' content='black-translucent'>\n"
            + "<meta name='apple-mobile-web-app-title' content='中南管家'>\n"
            + "<link rel='manifest' href='/manifest.json'>\n"
            + "<link rel='apple-touch-icon' href='/icon.svg'>\n"
            + "<title>中南管家 · iPhone 液态玻璃版</title>\n"
            + "<style>\n"
            + ":root{\n"
            + "  --bg:linear-gradient(145deg,#d8e8fc 0%,#eef5ff 48%,#e2ecfb 100%);\n"
            + "  --orb1:radial-gradient(circle,rgba(0,122,255,.22),transparent 68%);\n"
            + "  --orb2:radial-gradient(circle,rgba(124,92,255,.16),transparent 70%);\n"
            + "  --glass:rgba(255,255,255,.68);--glass-strong:rgba(255,255,255,.82);\n"
            + "  --rim:rgba(255,255,255,.88);--shadow:0 12px 32px rgba(15,37,74,.10);\n"
            + "  --text:#111827;--text2:#52637a;--text3:#8696ac;\n"
            + "  --brand:#007aff;--brand-soft:rgba(0,122,255,.15);--ok:#16a36a;--warn:#f59e0b;--err:#ef4444;\n"
            + "}\n"
            + "@media(prefers-color-scheme:dark){\n"
            + "  :root:not([data-theme='light']){\n"
            + "    --bg:linear-gradient(145deg,#070c1a 0%,#0f1a36 52%,#0a1124 100%);\n"
            + "    --orb1:radial-gradient(circle,rgba(59,130,246,.30),transparent 68%);\n"
            + "    --orb2:radial-gradient(circle,rgba(124,58,237,.22),transparent 70%);\n"
            + "    --glass:rgba(25,38,68,.54);--glass-strong:rgba(22,34,62,.76);\n"
            + "    --rim:rgba(255,255,255,.18);--shadow:0 14px 36px rgba(0,0,0,.42);\n"
            + "    --text:#f0f5ff;--text2:#9eb0cc;--text3:#6d7f9c;\n"
            + "    --brand:#4da3ff;--brand-soft:rgba(77,163,255,.22);--ok:#4ade80;--warn:#fbbf24;--err:#f87171;\n"
            + "  }\n"
            + "}\n"
            + ":root[data-theme='dark']{\n"
            + "  --bg:linear-gradient(145deg,#070c1a 0%,#0f1a36 52%,#0a1124 100%);\n"
            + "  --orb1:radial-gradient(circle,rgba(59,130,246,.30),transparent 68%);\n"
            + "  --orb2:radial-gradient(circle,rgba(124,58,237,.22),transparent 70%);\n"
            + "  --glass:rgba(25,38,68,.54);--glass-strong:rgba(22,34,62,.76);\n"
            + "  --rim:rgba(255,255,255,.18);--shadow:0 14px 36px rgba(0,0,0,.42);\n"
            + "  --text:#f0f5ff;--text2:#9eb0cc;--text3:#6d7f9c;\n"
            + "  --brand:#4da3ff;--brand-soft:rgba(77,163,255,.22);--ok:#4ade80;--warn:#fbbf24;--err:#f87171;\n"
            + "}\n"
            + "*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}\n"
            + "html,body{margin:0;min-height:100%;font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','SF Pro Display',sans-serif;color:var(--text);background:var(--bg);background-attachment:fixed}\n"
            + "body::before,body::after{content:'';position:fixed;border-radius:50%;pointer-events:none;z-index:0}\n"
            + "body::before{width:340px;height:340px;top:-80px;right:-90px;background:var(--orb1)}\n"
            + "body::after{width:320px;height:320px;bottom:40px;left:-100px;background:var(--orb2)}\n"
            + ".app{position:relative;z-index:1;max-width:520px;margin:0 auto;padding:calc(env(safe-area-inset-top) + 16px) 16px calc(env(safe-area-inset-bottom) + 96px)}\n"
            + ".glass{background:var(--glass);backdrop-filter:blur(26px) saturate(185%);-webkit-backdrop-filter:blur(26px) saturate(185%);border:1px solid var(--rim);border-radius:22px;box-shadow:var(--shadow)}\n"
            + ".hero{background:linear-gradient(135deg,rgba(0,122,255,.90),rgba(29,78,216,.94));color:#fff;border:1px solid rgba(255,255,255,.38);border-radius:24px;padding:18px;box-shadow:0 16px 36px rgba(0,122,255,.26)}\n"
            + ".top-row{display:flex;justify-content:space-between;align-items:flex-start;margin-bottom:14px}\n"
            + "h1{margin:0;font-size:26px;font-weight:700;letter-spacing:-.4px}\n"
            + ".sub{font-size:13px;color:var(--text2);margin-top:4px}\n"
            + ".pill{display:inline-flex;align-items:center;gap:5px;padding:5px 11px;border-radius:999px;font-size:12px;font-weight:600;background:var(--glass-strong);border:1px solid var(--rim);color:var(--text2)}\n"
            + ".pill.brand{background:var(--brand-soft);color:var(--brand);border-color:rgba(0,122,255,.28)}\n"
            + ".pill.warn{background:rgba(245,158,11,.18);color:var(--warn)}\n"
            + ".grid2{display:grid;grid-template-columns:1fr 1fr;gap:12px;margin-top:12px}\n"
            + ".card{padding:15px;margin-top:12px}\n"
            + ".stat-label{font-size:12px;color:var(--text2)}\n"
            + ".stat-val{font-size:22px;font-weight:700;margin-top:4px}\n"
            + ".stat-sub{font-size:11px;color:var(--text3);margin-top:3px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}\n"
            + ".sec-title{display:flex;justify-content:space-between;align-items:center;font-size:16px;font-weight:700;margin:16px 4px 8px}\n"
            + ".row{padding:12px 14px;border-radius:16px;background:rgba(255,255,255,.36);border:1px solid var(--rim);margin-top:8px}\n"
            + "@media(prefers-color-scheme:dark){:root:not([data-theme='light']) .row{background:rgba(255,255,255,.06)}}\n"
            + ":root[data-theme='dark'] .row{background:rgba(255,255,255,.06)}\n"
            + ".btn{border:none;border-radius:16px;padding:11px 16px;font-size:14px;font-weight:600;cursor:pointer;display:inline-flex;align-items:center;justify-content:center;gap:6px}\n"
            + ".btn-primary{background:linear-gradient(180deg,#1a8cff,#007aff);color:#fff;box-shadow:0 6px 18px rgba(0,122,255,.30)}\n"
            + ".btn-glass{background:var(--glass-strong);color:var(--text);border:1px solid var(--rim)}\n"
            + ".btn:active{transform:scale(.97)}\n"
            + ".dock-wrap{position:fixed;left:0;right:0;bottom:0;z-index:20;padding:8px 16px calc(env(safe-area-inset-bottom) + 12px);pointer-events:none}\n"
            + ".dock{pointer-events:auto;max-width:488px;margin:0 auto;display:grid;grid-template-columns:repeat(5,1fr);gap:4px;padding:6px;border-radius:30px;background:var(--glass-strong);backdrop-filter:blur(28px) saturate(190%);-webkit-backdrop-filter:blur(28px) saturate(190%);border:1px solid var(--rim);box-shadow:0 14px 36px rgba(15,37,74,.18)}\n"
            + ".tab{border:none;background:transparent;color:var(--text2);padding:8px 4px;border-radius:22px;font-size:11px;font-weight:600;display:flex;flex-direction:column;align-items:center;gap:3px;cursor:pointer}\n"
            + ".tab.active{background:var(--brand-soft);color:var(--brand);box-shadow:inset 0 0 0 1px rgba(0,122,255,.28)}\n"
            + ".tab span.ico{font-size:17px;line-height:1}\n"
            + ".lock{position:fixed;inset:0;z-index:50;display:flex;align-items:center;justify-content:center;padding:24px;background:var(--bg)}\n"
            + ".lock-card{width:100%;max-width:340px;padding:26px 22px;text-align:center}\n"
            + ".pin-input{width:100%;margin:16px 0;padding:14px;border-radius:16px;border:1px solid var(--rim);background:var(--glass-strong);color:var(--text);font-size:22px;text-align:center;letter-spacing:8px;outline:none}\n"
            + ".chat-box{display:flex;flex-direction:column;gap:10px;min-height:260px}\n"
            + ".bubble{max-width:86%;padding:11px 14px;border-radius:18px;font-size:14px;line-height:1.5;white-space:pre-wrap}\n"
            + ".bubble.ai{align-self:flex-start;background:var(--glass-strong);border:1px solid var(--rim);border-top-left-radius:6px}\n"
            + ".bubble.me{align-self:flex-end;background:linear-gradient(135deg,#1a8cff,#007aff);color:#fff;border-top-right-radius:6px}\n"
            + ".chat-bar{display:flex;gap:8px;margin-top:12px}\n"
            + ".chat-bar input{flex:1;padding:11px 14px;border-radius:16px;border:1px solid var(--rim);background:var(--glass-strong);color:var(--text);font-size:14px;outline:none}\n"
            + ".toast{position:fixed;top:calc(env(safe-area-inset-top) + 14px);left:50%;transform:translateX(-50%);z-index:60;padding:10px 18px;border-radius:999px;font-size:13px;font-weight:600;display:none}\n"
            + ".hidden{display:none!important}\n"
            + "</style>\n</head>\n<body>\n"
            + "<div id='toast' class='glass toast'></div>\n"
            + "<div id='lock' class='lock hidden'>\n"
            + "  <div class='glass lock-card'>\n"
            + "    <div style='font-size:34px;margin-bottom:8px'>🫧</div>\n"
            + "    <div style='font-size:20px;font-weight:700'>中南管家 · iPhone 随身版</div>\n"
            + "    <div class='sub'>请输入电脑端显示的 6 位安全口令</div>\n"
            + "    <input id='pinInput' class='pin-input' type='tel' maxlength='6' placeholder='••••••'>\n"
            + "    <button class='btn btn-primary' style='width:100%' onclick='unlock()'>验证并进入</button>\n"
            + "    <div id='lockErr' style='color:var(--err);font-size:12px;margin-top:10px'></div>\n"
            + "  </div>\n"
            + "</div>\n"
            + "<div class='app'>\n"
            + "  <div id='view-home'></div>\n"
            + "  <div id='view-timetable' class='hidden'></div>\n"
            + "  <div id='view-todos' class='hidden'></div>\n"
            + "  <div id='view-services' class='hidden'></div>\n"
            + "  <div id='view-ai' class='hidden'></div>\n"
            + "</div>\n"
            + "<div class='dock-wrap'><div class='dock'>\n"
            + "  <button class='tab active' data-tab='home' onclick='go(\"home\")'><span class='ico'>⌂</span>首页</button>\n"
            + "  <button class='tab' data-tab='timetable' onclick='go(\"timetable\")'><span class='ico'>◫</span>课表</button>\n"
            + "  <button class='tab' data-tab='todos' onclick='go(\"todos\")'><span class='ico'>✓</span>待办</button>\n"
            + "  <button class='tab' data-tab='services' onclick='go(\"services\")'><span class='ico'>✦</span>服务</button>\n"
            + "  <button class='tab' data-tab='ai' onclick='go(\"ai\")'><span class='ico'>◎</span>AI</button>\n"
            + "</div></div>\n"
            + "<script>\n"
            + "let token=localStorage.getItem('zn_token')||'';\n"
            + "let curWeek=0,activeTab='home';\n"
            + "const $=id=>document.getElementById(id);\n"
            + "function toast(msg){const t=$('toast');t.textContent=msg;t.style.display='block';clearTimeout(t._tm);t._tm=setTimeout(()=>t.style.display='none',2400)}\n"
            + "function esc(s){return String(s||'').replace(/[&<>\"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','\"':'&quot;',\"'\":'&#39;'}[c]))}\n"
            + "function toggleTheme(){const r=document.documentElement;const d=r.getAttribute('data-theme')==='dark';r.setAttribute('data-theme',d?'light':'dark');localStorage.setItem('zn_theme',d?'light':'dark')}\n"
            + "const savedTheme=localStorage.getItem('zn_theme');if(savedTheme)document.documentElement.setAttribute('data-theme',savedTheme);\n"
            + "async function api(path,opt){\n"
            + "  const headers=Object.assign({'Content-Type':'application/json'},(opt&&opt.headers)||{});\n"
            + "  if(token)headers['X-Token']=token;\n"
            + "  const res=await fetch(path,Object.assign({},opt,{headers}));\n"
            + "  if(res.status===401){$('lock').classList.remove('hidden');throw new Error('需要口令');}\n"
            + "  return res.json();\n"
            + "}\n"
            + "async function unlock(autoPin){\n"
            + "  const pin=autoPin||$('pinInput').value.trim();\n"
            + "  if(pin.length!==6){$('lockErr').textContent='请输入 6 位数字口令';return;}\n"
            + "  const res=await fetch('/api/auth',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({pin})});\n"
            + "  const d=await res.json();\n"
            + "  if(!d.ok){$('lockErr').textContent=d.error||'口令错误';$('lock').classList.remove('hidden');return;}\n"
            + "  token=d.token;localStorage.setItem('zn_token',token);$('lock').classList.add('hidden');$('lockErr').textContent='';\n"
            + "  if(location.search)history.replaceState(null,'','/');\n"
            + "  loadTab(activeTab);\n"
            + "}\n"
            + "function go(tab){\n"
            + "  activeTab=tab;\n"
            + "  document.querySelectorAll('.tab').forEach(b=>b.classList.toggle('active',b.dataset.tab===tab));\n"
            + "  ['home','timetable','todos','services','ai'].forEach(k=>$('view-'+k).classList.toggle('hidden',k!==tab));\n"
            + "  loadTab(tab);\n"
            + "}\n"
            + "function loadTab(tab){\n"
            + "  if(tab==='home')loadHome();\n"
            + "  else if(tab==='timetable')loadTimetable(curWeek);\n"
            + "  else if(tab==='todos')loadTodos();\n"
            + "  else if(tab==='services')loadServices();\n"
            + "  else if(tab==='ai')renderAi();\n"
            + "}\n"
            + "async function loadHome(){\n"
            + "  try{\n"
            + "    const d=await api('/api/overview');\n"
            + "    const w=d.weather;\n"
            + "    const courses=(d.todayCourses||[]).map(c=>`<div class='row'><div style='font-weight:700'>${esc(c.name)}</div><div class='sub'>第${c.startSection}-${c.endSection}节 · ${esc(c.timeRange)} · ${esc(c.location||'')}</div></div>`).join('')||`<div class='sub' style='padding:12px 2px'>今天没有课程，好好休息或查看本周课表</div>`;\n"
            + "    const ex=d.nextExam?`<div class='glass card'><div style='display:flex;justify-content:space-between;align-items:center'><span style='font-weight:700'>下一场考试</span><span class='pill warn'>${esc(d.nextExam.countdown)}</span></div><div style='font-weight:700;font-size:16px;margin-top:8px'>${esc(d.nextExam.course)}</div><div class='sub'>${esc(d.nextExam.time)} · ${esc(d.nextExam.room)}</div></div>`:'';\n"
            + "    $('view-home').innerHTML=`\n"
            + "      <div class='top-row'><div><h1>${esc(d.greeting)}，${esc(d.account)}</h1><div class='sub'>${esc(d.dateText)}</div></div>\n"
            + "      <div style='display:flex;gap:6px'><button class='btn btn-glass' style='padding:8px 11px' onclick='toggleTheme()'>◐</button><button class='btn btn-glass' style='padding:8px 11px' onclick='doSync()'>↻</button></div></div>\n"
            + "      <div style='display:flex;flex-wrap:wrap;gap:6px;margin-bottom:12px'>\n"
            + "        <span class='pill brand'>第 ${d.week} 教学周</span>\n"
            + "        ${w?`<span class='pill'>${esc(w.summary)}</span>`:''}\n"
            + "        ${w&&w.umbrella?`<span class='pill warn'>☂ 记得带伞</span>`:''}\n"
            + "      </div>\n"
            + "      <div class='hero'>\n"
            + "        <div style='display:flex;justify-content:space-between;align-items:center'><span style='font-size:13px;opacity:.88'>今日课程</span><span style='font-size:12px;opacity:.9'>电脑端实时同步</span></div>\n"
            + "        <div style='font-size:28px;font-weight:700;margin-top:6px'>${d.todayCount} 节</div>\n"
            + "        <div style='font-size:13px;opacity:.88;margin-top:4px'>${d.todayCount>0?esc(d.todayCourses[0].name)+' · '+esc(d.todayCourses[0].timeRange):'今日无课，可点底部查看本周课表'}</div>\n"
            + "      </div>\n"
            + "      <div class='grid2'>\n"
            + "        <div class='glass card' style='margin-top:0'><div class='stat-label'>校园卡余额</div><div class='stat-val'>${esc(d.cardBalance)}</div><div class='stat-sub'>${esc(d.cardUpdated||'已缓存')}</div></div>\n"
            + "        <div class='glass card' style='margin-top:0' onclick='go(\"todos\")'><div class='stat-label'>待完成作业</div><div class='stat-val'>${d.todoCount} 项</div><div class='stat-sub'>点击查看待办</div></div>\n"
            + "      </div>\n"
            + "      <div class='glass card'><div style='display:flex;justify-content:space-between;align-items:center'><div><div class='stat-label'>今日打卡</div><div style='font-weight:700;margin-top:3px'>${esc(d.checkinStatus)}</div><div class='stat-sub'>${esc(d.checkinTime)}</div></div><button class='btn btn-primary' onclick='doCheckin()'>远程打卡</button></div></div>\n"
            + "      ${ex}\n"
            + "      <div class='sec-title'><span>今日课程安排</span><span class='sub' onclick='go(\"timetable\")'>本周课表 ›</span></div>\n"
            + "      <div class='glass card' style='margin-top:0'>${courses}</div>`;\n"
            + "  }catch(e){}\n"
            + "}\n"
            + "async function loadTimetable(week){\n"
            + "  try{\n"
            + "    const q=week>0?('?week='+week):'';\n"
            + "    const d=await api('/api/timetable'+q);\n"
            + "    curWeek=d.week;\n"
            + "    const days=(d.days||[]).map(day=>{\n"
            + "      const isToday=(day.dayOfWeek===d.todayDow && d.week===d.currentWeek);\n"
            + "      const list=(day.courses||[]).map(c=>`<div class='row'><div style='font-weight:700'>${esc(c.name)}</div><div class='sub'>第${c.startSection}-${c.endSection}节 (${esc(c.timeRange)}) · ${esc(c.location||'')} ${esc(c.teacher||'')}</div></div>`).join('');\n"
            + "      if(!list)return '';\n"
            + "      return `<div class='glass card'><div style='display:flex;justify-content:space-between;align-items:center'><span style='font-weight:700'>${esc(day.label)}</span>${isToday?`<span class='pill brand'>今天</span>`:''}</div>${list}</div>`;\n"
            + "    }).join('')||`<div class='glass card' style='text-align:center;padding:28px'><div style='font-weight:700'>第 ${d.week} 周暂无课程</div><div class='sub'>可点击上方切换周次，或在电脑端导入课表</div></div>`;\n"
            + "    $('view-timetable').innerHTML=`\n"
            + "      <div class='top-row'><div><h1>本周课表</h1><div class='sub'>当前显示第 ${d.week} 周（本周为第 ${d.currentWeek} 周）</div></div></div>\n"
            + "      <div class='glass card' style='margin-top:0;display:flex;justify-content:space-between;align-items:center'>\n"
            + "        <button class='btn btn-glass' onclick='loadTimetable(Math.max(1,curWeek-1))'>‹ 上一周</button>\n"
            + "        <button class='btn btn-primary' onclick='loadTimetable(${d.currentWeek})'>第 ${d.week} 周</button>\n"
            + "        <button class='btn btn-glass' onclick='loadTimetable(Math.min(${d.totalWeeks},curWeek+1))'>下一周 ›</button>\n"
            + "      </div>${days}`;\n"
            + "  }catch(e){}\n"
            + "}\n"
            + "async function loadTodos(){\n"
            + "  try{\n"
            + "    const d=await api('/api/todos');\n"
            + "    const lms=(d.lmsTodos||[]).map(t=>`<div class='row'><div style='font-weight:700'>${esc(t.title)}</div><div class='sub'>${esc(t.course)} · 截止 ${esc(t.deadline)}</div></div>`).join('')||`<div class='sub'>暂无畅课待办</div>`;\n"
            + "    const exams=(d.exams||[]).map(e=>`<div class='row'><div style='display:flex;justify-content:space-between'><span style='font-weight:700'>${esc(e.course)}</span><span class='pill warn'>${esc(e.countdown)}</span></div><div class='sub'>${esc(e.time)} · ${esc(e.room)}</div></div>`).join('')||`<div class='sub'>暂无待考安排</div>`;\n"
            + "    const rems=(d.reminders||[]).map(r=>`<div class='row'><div style='font-weight:700'>${esc(r.title)}</div><div class='sub'>${esc(r.time)} ${esc(r.note)}</div></div>`).join('')||`<div class='sub'>暂无提醒事项</div>`;\n"
            + "    $('view-todos').innerHTML=`\n"
            + "      <h1>待办与考试</h1>\n"
            + "      <div class='sec-title'><span>畅课作业</span><button class='btn btn-glass' style='padding:5px 10px;font-size:12px' onclick='doSync()'>刷新同步</button></div>\n"
            + "      <div class='glass card' style='margin-top:0'>${lms}</div>\n"
            + "      <div class='sec-title'><span>考试安排</span></div>\n"
            + "      <div class='glass card' style='margin-top:0'>${exams}</div>\n"
            + "      <div class='sec-title'><span>提醒事项</span></div>\n"
            + "      <div class='glass card' style='margin-top:0'>${rems}</div>`;\n"
            + "  }catch(e){}\n"
            + "}\n"
            + "async function loadServices(){\n"
            + "  try{\n"
            + "    const d=await api('/api/services');\n"
            + "    $('view-services').innerHTML=`\n"
            + "      <h1>校园服务</h1><div class='sub'>由电脑端中南管家提供数据与远程操作</div>\n"
            + "      <div class='glass card'><div style='display:flex;justify-content:space-between;align-items:center'><div><div style='font-weight:700'>一键数据同步</div><div class='sub'>让电脑后台刷新畅课待办、天气与打卡状态</div></div><button class='btn btn-primary' onclick='doSync()'>立即同步</button></div></div>\n"
            + "      <div class='glass card'><div style='display:flex;justify-content:space-between;align-items:center'><div><div style='font-weight:700'>远程触发打卡</div><div class='sub'>${esc(d.checkinStatus)} ${esc(d.checkinTime)}</div></div><button class='btn btn-glass' onclick='doCheckin()'>执行打卡</button></div></div>\n"
            + "      <div class='glass card'><div style='font-weight:700'>校园卡余额</div><div class='stat-val'>${d.cardBalance?'¥'+esc(d.cardBalance):'--'}</div><div class='sub'>${esc(d.cardUpdated||'尚未同步')}</div></div>\n"
            + "      <div class='glass card'><div style='font-weight:700'>已缓存课表</div><div class='sub' style='margin-top:4px'>共 ${d.courseCount} 门课程已同步自电脑端</div></div>\n"
            + "      <div class='glass card'><div style='font-weight:700'>Safari 添加到主屏幕</div><div class='sub' style='margin-top:4px'>点击底部「分享」→「添加到主屏幕」，即可像原生 iPhone App 一样全屏使用。</div></div>`;\n"
            + "  }catch(e){}\n"
            + "}\n"
            + "let aiInited=false;\n"
            + "function renderAi(){\n"
            + "  if(aiInited)return;aiInited=true;\n"
            + "  $('view-ai').innerHTML=`\n"
            + "    <h1>AI 校园助手</h1><div class='sub'>自动结合你的课表、考试、作业与长沙天气回答</div>\n"
            + "    <div class='glass card'><div id='chatBox' class='chat-box'><div class='bubble ai'>你好！我是中南管家 AI。你可以直接问我今天还有什么课、最近考试安排、或者今天要不要带伞。</div></div>\n"
            + "    <div class='chat-bar'><input id='aiInput' placeholder='输入问题…' onkeydown='if(event.key===\"Enter\")sendAi()'><button class='btn btn-primary' onclick='sendAi()'>发送</button></div></div>`;\n"
            + "}\n"
            + "async function sendAi(){\n"
            + "  const inp=$('aiInput'),q=inp.value.trim();if(!q)return;inp.value='';\n"
            + "  const box=$('chatBox');\n"
            + "  box.innerHTML+=`<div class='bubble me'>${esc(q)}</div><div class='bubble ai' id='aiWait'>思考中…</div>`;\n"
            + "  try{\n"
            + "    const d=await api('/api/ai/chat',{method:'POST',body:JSON.stringify({question:q})});\n"
            + "    const w=$('aiWait');if(w)w.remove();\n"
            + "    box.innerHTML+=`<div class='bubble ai'>${esc(d.ok?d.reply:('请求失败：'+(d.error||'未知错误')))}</div>`;\n"
            + "  }catch(e){const w=$('aiWait');if(w)w.textContent='网络异常';}\n"
            + "}\n"
            + "async function doCheckin(){\n"
            + "  toast('正在通过电脑端执行打卡…');\n"
            + "  try{const d=await api('/api/action/checkin',{method:'POST'});toast(d.status||(d.ok?'打卡成功':'打卡失败'));loadTab(activeTab);}catch(e){}\n"
            + "}\n"
            + "async function doSync(){\n"
            + "  toast('正在同步电脑端数据…');\n"
            + "  try{const d=await api('/api/action/sync',{method:'POST'});toast(d.message||'同步完成');loadTab(activeTab);}catch(e){}\n"
            + "}\n"
            + "(async function boot(){\n"
            + "  const p=new URLSearchParams(location.search).get('pin');\n"
            + "  if(p&&p.length===6){await unlock(p);return;}\n"
            + "  loadHome();\n"
            + "})();\n"
            + "</script>\n</body>\n</html>";
}
