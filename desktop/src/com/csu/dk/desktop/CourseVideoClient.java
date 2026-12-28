package com.csu.dk.desktop;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpSession;
import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 中南大学「智学中南（netclass.csu.edu.cn/learn/videoreview）」课程视频客户端。
 *
 * <p>协议基于实测接口：
 * <ul>
 *   <li>CAS 统一身份认证：{@code https://ca.csu.edu.cn/authserver/login?service=https://netclass.csu.edu.cn/unifiedlogin/v1/cas/login}；</li>
 *   <li>学期列表：{@code GET https://netclass.csu.edu.cn/learn/videoreview} 页面内嵌 {@code window.schoolYearList}；</li>
 *   <li>本学期我的课程视频列表：{@code GET https://netclass.csu.edu.cn/learn/v1/course/video/review/1?type=1&orderBy=join_time&isDesc=true&schoolYear=...&semester=...&playType=0&courseTime=1&page=1&size=50}；</li>
 *   <li>课程录播观看地址：{@code https://netclass.csu.edu.cn/learn/videoreview/<courseId>?id=<id>&schoolYear=<schoolYear>&semester=<semester>}。</li>
 * </ul>
 */
final class CourseVideoClient {

    static final String BASE_URL = "https://netclass.csu.edu.cn";
    static final String CAS_SERVICE_URL = BASE_URL + "/unifiedlogin/v1/cas/login";
    static final String LOGIN_ENTRY_URL = BASE_URL + "/unifiedlogin/v1/loginmanage/login/direction";
    static final String PORTAL_URL = BASE_URL
            + "/learn/videoreview?type=1&orderBy=join_time&isDesc=true&playType=0&courseTime=1&page=1&size=12";
    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

    /** 会话失效或需要重新认证时抛出，供上层触发静默 CAS 重新登录。 */
    static final class AuthExpiredException extends IllegalStateException {
        AuthExpiredException(String message) {
            super(message);
        }
    }

    /** 单条课程录播记录。 */
    static final class VideoItem {
        String courseName = "";
        String title = "";
        String timeText = "";
        String teacher = "";
        String room = "";
        String playUrl = "";
        String term = "";

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            o.put("courseName", courseName);
            o.put("title", title);
            o.put("timeText", timeText);
            o.put("teacher", teacher);
            o.put("room", room);
            o.put("playUrl", playUrl);
            o.put("term", term);
            return o;
        }

        static VideoItem fromJson(JSONObject o) {
            if (o == null) {
                return null;
            }
            VideoItem item = new VideoItem();
            item.courseName = o.optString("courseName", "");
            item.title = o.optString("title", "");
            item.timeText = o.optString("timeText", "");
            item.teacher = o.optString("teacher", "");
            item.room = o.optString("room", "");
            item.playUrl = o.optString("playUrl", "");
            item.term = o.optString("term", "");
            return item;
        }
    }

    static final class SyncResult {
        final String term;
        final String portalUrl;
        final List<VideoItem> videos;
        final String note;

        SyncResult(String term, String portalUrl, List<VideoItem> videos, String note) {
            this.term = term == null ? "" : term;
            this.portalUrl = portalUrl == null || portalUrl.isEmpty() ? PORTAL_URL : portalUrl;
            this.videos = videos == null ? new ArrayList<>() : videos;
            this.note = note == null ? "" : note;
        }
    }

    private static final class SemesterInfo {
        String schoolYear = "";
        String semester = "";
        String showSemester = "";
    }

    static final String KEY_COOKIE = "video.netclass.cookie";
    static final String KEY_PORTAL = "video.netclass.portal";
    static final String KEY_LIST = "video.list";
    static final String KEY_TERM = "video.term";
    static final String KEY_UPDATED = "video.updated";

    /** 将智学中南目标链接包装为统一身份认证自动跳转链接，浏览器打开时自动走 CAS SSO。 */
    static String wrapSsoUrl(String targetUrl) {
        String target = (targetUrl == null || targetUrl.trim().isEmpty()) ? PORTAL_URL : targetUrl.trim();
        return LOGIN_ENTRY_URL + "?redirect_url=" + enc(target);
    }

    /** 使用已保存的信息门户账号密码自动静默登录智学中南并拉取本学期课程视频。 */
    static SyncResult syncWithAutoLogin(DesktopPrefs prefs, String username, String password) throws Exception {
        String existingCookie = prefs.getSecret(KEY_COOKIE);
        String cookie = existingCookie == null ? "" : existingCookie.trim();
        if (cookie.isEmpty()) {
            cookie = autoLogin(username, password);
            prefs.setSecret(KEY_COOKIE, cookie);
        }
        SyncResult result;
        try {
            result = new CourseVideoClient(cookie).fetchCurrentSemesterVideos();
        } catch (AuthExpiredException expired) {
            String freshCookie = autoLogin(username, password);
            prefs.setSecret(KEY_COOKIE, freshCookie);
            result = new CourseVideoClient(freshCookie).fetchCurrentSemesterVideos();
        }
        if (!result.term.isEmpty()) {
            prefs.set(KEY_TERM, result.term);
        }
        if (!result.portalUrl.isEmpty()) {
            prefs.set(KEY_PORTAL, result.portalUrl);
        }
        prefs.set(KEY_LIST, toJsonArray(result.videos).toString());
        prefs.set(KEY_UPDATED, String.valueOf(System.currentTimeMillis()));
        return result;
    }

    /**
     * 通过中南大学统一身份认证（信息门户 CAS）静默登录智学中南（netclass.csu.edu.cn），
     * 返回可直接用于请求的 Cookie 字符串。
     */
    static String autoLogin(String username, String password) throws Exception {
        if (username == null || username.trim().isEmpty()
                || password == null || password.isEmpty()) {
            throw new IllegalStateException("尚未保存信息门户账号密码，请先在「打卡」页添加账号");
        }
        HttpSession session = new HttpSession();
        CasClient cas = new CasClient(session);
        cas.login(username.trim(), password, CAS_SERVICE_URL);

        // 访问一次 /learn/videoreview 确保 learn 模块会话 Cookie 就绪
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", UA);
        try {
            session.get(BASE_URL + "/learn/videoreview", headers);
        } catch (Exception ignored) {
        }

        String cookieHeader = exportNetclassCookies(session.exportCookies());
        if (cookieHeader.isEmpty()) {
            throw new IllegalStateException("智学中南统一身份认证未返回会话 Cookie，可改用「浏览器登录」");
        }
        return cookieHeader;
    }

    private static String exportNetclassCookies(JSONArray arr) {
        if (arr == null) {
            return "";
        }
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject c = arr.optJSONObject(i);
            if (c == null) {
                continue;
            }
            String name = c.optString("name", "").trim();
            String value = c.optString("value", "");
            String domain = c.optString("domain", "").toLowerCase(Locale.ROOT);
            if (name.isEmpty()) {
                continue;
            }
            if (domain.contains("ca.csu.edu.cn")) {
                continue;
            }
            if (domain.isEmpty() || domain.contains("netclass.csu.edu.cn")
                    || domain.equals(".csu.edu.cn") || domain.equals("csu.edu.cn")) {
                map.put(name, value);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private final HttpClient http;
    private final String cookie;

    CourseVideoClient(String cookie) {
        this.cookie = cookie == null ? "" : cookie.trim();
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    boolean ready() {
        return !cookie.isEmpty();
    }

    /** 拉取智学中南本学期所学课程的录播视频列表。 */
    SyncResult fetchCurrentSemesterVideos() throws Exception {
        if (!ready()) {
            throw new AuthExpiredException("尚未登录智学中南");
        }

        String pageHtml = get(BASE_URL + "/learn/videoreview");
        SemesterInfo current = detectCurrentSemester(pageHtml);

        String termLabel = !current.showSemester.isEmpty()
                ? current.showSemester
                : (current.schoolYear + (current.semester.isEmpty() ? "" : " " + current.semester)).trim();

        String portalUrl = buildReviewPageUrl(current.schoolYear, current.semester);

        List<VideoItem> videos = fetchReviewPages(current.schoolYear, current.semester, termLabel);

        // 若本学期返回空，校验一次登录态，避免 Cookie 过期被误判为“本学期无课”
        if (videos.isEmpty() && !isSessionLoggedIn()) {
            throw new AuthExpiredException("智学中南登录会话已过期");
        }

        String note = videos.isEmpty()
                ? ("当前学期（" + (termLabel.isEmpty() ? "本学期" : termLabel) + "）暂无可回看课程视频")
                : ("已同步 " + (termLabel.isEmpty() ? "本学期" : termLabel) + " 共 " + videos.size() + " 门课程录播");
        return new SyncResult(termLabel, portalUrl, videos, note);
    }

    private boolean isSessionLoggedIn() {
        try {
            String raw = get(BASE_URL + "/learn/login/info");
            if (raw == null || raw.trim().isEmpty()) {
                return false;
            }
            JSONObject root = new JSONObject(raw);
            int status = root.optInt("status", root.optInt("code", 200));
            if (status == 401 || status == 403) {
                return false;
            }
            Object data = root.opt("data");
            if (data instanceof JSONObject) {
                return ((JSONObject) data).length() > 0;
            }
            return data != null && !JSONObject.NULL.equals(data);
        } catch (AuthExpiredException e) {
            return false;
        } catch (Exception ignored) {
            return true;
        }
    }

    private List<VideoItem> fetchReviewPages(String schoolYear, String semester, String termLabel) throws Exception {
        List<VideoItem> out = new ArrayList<>();
        Set<String> dedup = new LinkedHashSet<>();
        int page = 1;
        int size = 50;
        int maxPages = 10;

        while (page <= maxPages) {
            StringBuilder url = new StringBuilder(BASE_URL)
                    .append("/learn/v1/course/video/review/1?type=1&orderBy=join_time&isDesc=true")
                    .append("&playType=0&courseTime=1&page=").append(page)
                    .append("&size=").append(size);
            if (schoolYear != null && !schoolYear.isEmpty()) {
                url.append("&schoolYear=").append(enc(schoolYear));
            }
            if (semester != null && !semester.isEmpty()) {
                url.append("&semester=").append(enc(semester));
            }

            String raw = get(url.toString());
            JSONObject root = new JSONObject(raw);
            int status = root.optInt("status", 200);
            if (status == 401 || status == 403) {
                throw new AuthExpiredException("智学中南登录会话已过期");
            }
            if (status != 200) {
                String msg = root.optString("message", "");
                throw new IllegalStateException("智学中南接口返回状态 " + status + (msg.isEmpty() ? "" : "：" + msg));
            }

            JSONObject data = root.optJSONObject("data");
            if (data == null) {
                break;
            }
            int total = data.optInt("total", 0);
            JSONArray results = data.optJSONArray("results");
            if (results == null || results.length() == 0) {
                break;
            }

            for (int i = 0; i < results.length(); i++) {
                JSONObject row = results.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                VideoItem item = parseCourseRow(row, schoolYear, semester, termLabel);
                if (item == null) {
                    continue;
                }
                String key = item.playUrl + "|" + item.courseName + "|" + item.title;
                if (dedup.add(key)) {
                    out.add(item);
                }
            }

            if (out.size() >= total || results.length() < size) {
                break;
            }
            page++;
        }
        return out;
    }

    private VideoItem parseCourseRow(JSONObject row, String fallbackYear, String fallbackSem, String termLabel) {
        String courseName = optAny(row, "courseName", "course_name", "name");
        String courseId = optAny(row, "courseId", "course_id");
        String id = optAny(row, "id");
        if (courseName.isEmpty() && courseId.isEmpty()) {
            return null;
        }
        String sy = optAny(row, "schoolYear", "school_year");
        if (sy.isEmpty()) {
            sy = fallbackYear == null ? "" : fallbackYear;
        }
        String sem = optAny(row, "semester");
        if (sem.isEmpty()) {
            sem = fallbackSem == null ? "" : fallbackSem;
        }

        String teacher = joinValueList(row.opt("teacherList"));
        if (teacher.isEmpty()) {
            teacher = joinValueList(row.opt("teachers"));
        }
        String college = joinValueList(row.opt("collegeList"));

        StringBuilder roomSb = new StringBuilder();
        appendPart(roomSb, optAny(row, "campus"), " ");
        appendPart(roomSb, optAny(row, "academicBuilding", "building"), " ");
        appendPart(roomSb, optAny(row, "classroomNumber", "classroom"), " ");
        String room = roomSb.toString().trim();
        if (room.isEmpty() && !college.isEmpty()) {
            room = college;
        }

        String timeText = formatCourseTimeText(row.opt("courseTimeData"));
        if (timeText.isEmpty()) {
            timeText = optAny(row, "courseTime", "startTime", "updateTime");
        }
        if (timeText.isEmpty() && (!sy.isEmpty() || !sem.isEmpty())) {
            timeText = (sy + " " + sem).trim();
        }

        boolean live = row.optBoolean("live", false);
        int videoCount = row.optInt("videoCount", row.optInt("videoNum", row.optInt("backCount", 0)));
        StringBuilder titleSb = new StringBuilder();
        if (live) {
            titleSb.append("【上课中】");
        }
        if (videoCount > 0) {
            titleSb.append("共 ").append(videoCount).append(" 节课程录播");
        } else {
            titleSb.append("课程录播回看");
        }
        if (!sy.isEmpty() || !sem.isEmpty()) {
            titleSb.append(" · ").append(sy).append(sem);
        }

        String playUrl = PORTAL_URL;
        if (!courseId.isEmpty()) {
            StringBuilder u = new StringBuilder(BASE_URL).append("/learn/videoreview/").append(enc(courseId));
            List<String> qs = new ArrayList<>();
            if (!id.isEmpty()) {
                qs.add("id=" + enc(id));
            }
            if (!sy.isEmpty()) {
                qs.add("schoolYear=" + enc(sy));
            }
            if (!sem.isEmpty()) {
                qs.add("semester=" + enc(sem));
            }
            if (!qs.isEmpty()) {
                u.append('?').append(String.join("&", qs));
            }
            playUrl = u.toString();
        }

        VideoItem item = new VideoItem();
        item.courseName = courseName.isEmpty() ? "本学期课程" : courseName;
        item.title = titleSb.toString();
        item.timeText = timeText;
        item.teacher = teacher;
        item.room = room;
        item.playUrl = playUrl;
        item.term = termLabel == null ? "" : termLabel;
        return item;
    }

    private static SemesterInfo detectCurrentSemester(String html) {
        SemesterInfo info = new SemesterInfo();
        String arrJson = extractJsArray(html, "window.schoolYearList");
        if (arrJson.isEmpty()) {
            return info;
        }
        try {
            JSONArray arr = new JSONArray(arrJson);
            if (arr.length() == 0) {
                return info;
            }
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);
            long now = System.currentTimeMillis();
            JSONObject picked = null;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String startStr = o.optString("startTime", "");
                String endStr = o.optString("endTime", "");
                try {
                    if (!startStr.isEmpty() && !endStr.isEmpty()) {
                        Date s = fmt.parse(startStr);
                        Date e = fmt.parse(endStr);
                        if (s != null && e != null && now >= s.getTime() && now <= e.getTime()) {
                            picked = o;
                            break;
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            if (picked == null) {
                picked = arr.optJSONObject(0);
            }
            if (picked != null) {
                info.schoolYear = picked.optString("schoolYear", "");
                info.semester = picked.optString("semester", "");
                info.showSemester = picked.optString("showSemester", "");
            }
        } catch (Exception ignored) {
        }
        return info;
    }

    private static String extractJsArray(String html, String varName) {
        if (html == null || varName == null) {
            return "";
        }
        int idx = html.indexOf(varName);
        if (idx < 0) {
            return "";
        }
        int start = html.indexOf('[', idx);
        if (start < 0) {
            return "";
        }
        boolean inStr = false;
        boolean esc = false;
        int depth = 0;
        for (int i = start; i < html.length(); i++) {
            char ch = html.charAt(i);
            if (inStr) {
                if (esc) {
                    esc = false;
                } else if (ch == '\\') {
                    esc = true;
                } else if (ch == '"') {
                    inStr = false;
                }
                continue;
            }
            if (ch == '"') {
                inStr = true;
            } else if (ch == '[') {
                depth++;
            } else if (ch == ']') {
                depth--;
                if (depth == 0) {
                    return html.substring(start, i + 1);
                }
            }
        }
        return "";
    }

    private static String buildReviewPageUrl(String schoolYear, String semester) {
        StringBuilder sb = new StringBuilder(BASE_URL)
                .append("/learn/videoreview?type=1&orderBy=join_time&isDesc=true");
        if (schoolYear != null && !schoolYear.isEmpty()) {
            sb.append("&schoolYear=").append(enc(schoolYear));
        }
        if (semester != null && !semester.isEmpty()) {
            sb.append("&semester=").append(enc(semester));
        }
        sb.append("&playType=0&courseTime=1&page=1&size=12");
        return sb.toString();
    }

    private String get(String url) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", UA)
                .header("Accept", "application/json, text/html, text/plain, */*")
                .header("Referer", BASE_URL + "/learn/videoreview")
                .GET();
        if (!cookie.isEmpty()) {
            b.header("Cookie", cookie);
        }
        HttpResponse<String> resp = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() == 401 || resp.statusCode() == 403) {
            throw new AuthExpiredException("智学中南登录会话已过期");
        }
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("智学中南返回 HTTP " + resp.statusCode());
        }
        return resp.body();
    }

    /** 将智学中南的 courseTimeData（JSON 数组或字符串）格式化为简洁中文上课时间。 */
    static String formatCourseTimeText(Object raw) {
        if (raw == null || JSONObject.NULL.equals(raw)) {
            return "";
        }
        JSONArray arr = null;
        if (raw instanceof JSONArray) {
            arr = (JSONArray) raw;
        } else {
            String s = String.valueOf(raw).trim();
            if (s.isEmpty() || "null".equalsIgnoreCase(s)) {
                return "";
            }
            if (!s.startsWith("[")) {
                return s;
            }
            try {
                arr = new JSONArray(s);
            } catch (Exception ignored) {
                return "";
            }
        }
        if (arr.length() == 0) {
            return "";
        }
        int minWeek = Integer.MAX_VALUE;
        int maxWeek = Integer.MIN_VALUE;
        Set<String> slots = new LinkedHashSet<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String wStr = optAny(o, "week");
            try {
                if (!wStr.isEmpty()) {
                    int w = Integer.parseInt(wStr);
                    if (w > 0) {
                        minWeek = Math.min(minWeek, w);
                        maxWeek = Math.max(maxWeek, w);
                    }
                }
            } catch (Exception ignored) {
            }
            String day = chineseWeekday(optAny(o, "weekDay", "weekday", "day"));
            String sec = formatSection(optAny(o, "section", "jc"));
            if (!day.isEmpty() || !sec.isEmpty()) {
                slots.add((day + (sec.isEmpty() ? "" : " " + sec)).trim());
            }
        }
        StringBuilder out = new StringBuilder();
        if (minWeek <= maxWeek && minWeek != Integer.MAX_VALUE) {
            out.append(minWeek == maxWeek ? ("第" + minWeek + "周") : ("第" + minWeek + "-" + maxWeek + "周"));
        }
        if (!slots.isEmpty()) {
            List<String> list = new ArrayList<>(slots);
            int limit = Math.min(list.size(), 3);
            String joined = String.join("、", list.subList(0, limit));
            if (list.size() > limit) {
                joined += " 等";
            }
            if (out.length() > 0) {
                out.append(" · ");
            }
            out.append(joined);
        }
        return out.toString();
    }

    private static String chineseWeekday(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String low = raw.trim().toLowerCase(Locale.ROOT);
        switch (low) {
            case "monday": case "mon": case "1": return "周一";
            case "tuesday": case "tue": case "2": return "周二";
            case "wednesday": case "wed": case "3": return "周三";
            case "thursday": case "thu": case "4": return "周四";
            case "friday": case "fri": case "5": return "周五";
            case "saturday": case "sat": case "6": return "周六";
            case "sunday": case "sun": case "7": case "0": return "周日";
            default: return raw.trim();
        }
    }

    private static String formatSection(String sec) {
        if (sec == null || sec.isEmpty()) {
            return "";
        }
        String s = sec.trim();
        String[] parts = s.split("-");
        if (parts.length == 2 && parts[0].equals(parts[1])) {
            return "第" + parts[0] + "节";
        }
        return "第" + s + "节";
    }

    private static String joinValueList(Object obj) {
        if (obj == null || JSONObject.NULL.equals(obj)) {
            return "";
        }
        if (obj instanceof String) {
            return ((String) obj).trim();
        }
        if (obj instanceof JSONArray) {
            JSONArray arr = (JSONArray) obj;
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                Object el = arr.opt(i);
                String text = "";
                if (el instanceof JSONObject) {
                    text = optAny((JSONObject) el, "value", "name", "teacherName", "label");
                } else if (el != null) {
                    text = String.valueOf(el).trim();
                }
                if (!text.isEmpty() && !parts.contains(text)) {
                    parts.add(text);
                }
            }
            return String.join("、", parts);
        }
        return "";
    }

    private static void appendPart(StringBuilder sb, String part, String sep) {
        if (part == null || part.trim().isEmpty()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(sep);
        }
        sb.append(part.trim());
    }

    private static String enc(String v) {
        try {
            return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return v == null ? "" : v;
        }
    }

    private static String optAny(JSONObject obj, String... keys) {
        if (obj == null) {
            return "";
        }
        for (String k : keys) {
            if (obj.has(k) && !obj.isNull(k)) {
                Object v = obj.opt(k);
                if (v != null && !(v instanceof JSONObject) && !(v instanceof JSONArray)) {
                    String s = String.valueOf(v).trim();
                    if (!s.isEmpty() && !"null".equalsIgnoreCase(s)) {
                        return s;
                    }
                }
            }
        }
        return "";
    }

    static Map<String, List<VideoItem>> groupByCourse(List<VideoItem> items) {
        Map<String, List<VideoItem>> map = new LinkedHashMap<>();
        if (items == null) {
            return map;
        }
        for (VideoItem item : items) {
            String course = item.courseName == null || item.courseName.isEmpty() ? "未分组课程" : item.courseName;
            map.computeIfAbsent(course, k -> new ArrayList<>()).add(item);
        }
        return map;
    }

    static JSONArray toJsonArray(List<VideoItem> items) {
        JSONArray arr = new JSONArray();
        if (items != null) {
            for (VideoItem item : items) {
                arr.put(item.toJson());
            }
        }
        return arr;
    }

    static List<VideoItem> fromJsonArray(String raw) {
        List<VideoItem> out = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                VideoItem item = VideoItem.fromJson(arr.optJSONObject(i));
                if (item != null) {
                    out.add(item);
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }
}
