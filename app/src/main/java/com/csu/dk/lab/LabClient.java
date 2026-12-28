package com.csu.dk.lab;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 大学物理实验系统客户端（http://aryun.ustcori.com:6540）。
 *
 * <p>接口是 ASP.NET MVC，Cookie 鉴权：
 * <ul>
 *   <li>课程：GET /Common/Common/GetCourse?HasNull=0</li>
 *   <li>学期：GET /Common/Common/GetSemDropDownList?HasNull=0</li>
 *   <li>周次：POST /XPK/CLassTableCheck/GetWeeks?couid=</li>
 *   <li>实验课表：POST /XPK/CLassTableCheck/GetCouEle?week=&isall=0&couid=</li>
 *   <li>成绩列表：POST /XPK/StudentScoreSearch/GetStudentScoreList?SemID=&UserID=&page=&rows=</li>
 *   <li>成绩构成：GET /XPK/StudentScoreSearch/GetLabScoreStructure?CourseID=</li>
 * </ul>
 *
 * <p>注意：POST 接口的参数要放 query string（放 body 会 500），这是该系统的怪癖。
 */
public final class LabClient {

    public static final String BASE = "http://aryun.ustcori.com:6540";
    public static final String LOGIN_URL = BASE + "/";

    private final HttpSession session;
    private final boolean ready;

    public LabClient(HttpSession session, String cookie) {
        this.session = session;
        boolean ok = false;
        if (cookie != null) {
            for (String part : cookie.split(";")) {
                String piece = part.trim();
                int split = piece.indexOf('=');
                if (split <= 0) {
                    continue;
                }
                String name = piece.substring(0, split).trim();
                String value = piece.substring(split + 1).trim();
                if (name.isEmpty()) {
                    continue;
                }
                session.addCookie(name, value, "aryun.ustcori.com");
                if (name.equalsIgnoreCase("ASP.NET_SessionId")) {
                    ok = true;
                }
            }
        }
        this.ready = ok;
    }

    public boolean ready() {
        return ready;
    }

    /** 课程（实验课）。 */
    public List<LabCourse> courses() throws IOException {
        String body = get("/Common/Common/GetCourse?HasNull=0");
        List<LabCourse> result = new ArrayList<LabCourse>();
        try {
            JSONArray array = new JSONArray(body.trim());
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String id = item.optString("id", "");
                String name = item.optString("text", "");
                if (!id.isEmpty() && !name.isEmpty()) {
                    result.add(new LabCourse(id, name));
                }
            }
        } catch (Exception error) {
            throw new IOException("解析实验课程失败：" + error.getMessage());
        }
        return result;
    }

    /** 学期列表。 */
    public List<Semester> semesters() throws IOException {
        String body = get("/Common/Common/GetSemDropDownList?HasNull=0");
        List<Semester> result = new ArrayList<Semester>();
        try {
            JSONArray array = new JSONArray(body.trim());
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String id = item.optString("id", "");
                String name = item.optString("text", "");
                boolean selected = item.optBoolean("selected", false);
                if (!id.isEmpty()) {
                    result.add(new Semester(id, name, selected));
                }
            }
        } catch (Exception error) {
            throw new IOException("解析学期失败：" + error.getMessage());
        }
        return result;
    }

    /** 课程起止周（含第一周周一日期）。 */
    public CourseWeeks weeks(String couId) throws IOException {
        JSONObject root = postWithQuery("/XPK/CLassTableCheck/GetWeeks", "couid=" + encode(couId));
        JSONArray data = root.optJSONArray("Data");
        if (data == null || data.length() == 0) {
            return null;
        }
        JSONObject first = data.optJSONObject(0);
        if (first == null) {
            return null;
        }
        return new CourseWeeks(first.optInt("CourseStartWeeks", 0),
                first.optInt("CourseEndWeeks", 0),
                first.optString("FirstWeekMondayDate", ""));
    }

    /** 逐周拉取实验安排（GetCouEle 一次只返回一周）。 */
    public List<LabSession> sessions(String couId, int startWeek, int endWeek) throws IOException {
        List<LabSession> result = new ArrayList<LabSession>();
        int from = Math.max(1, startWeek);
        int to = Math.max(from, endWeek);
        for (int week = from; week <= to; week++) {
            JSONObject root = postWithQuery("/XPK/CLassTableCheck/GetCouEle",
                    "week=" + week + "&isall=0&couid=" + encode(couId));
            JSONArray data = root.optJSONArray("Data");
            if (data == null) {
                continue;
            }
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String lab = item.optString("LabName", "").trim();
                if (lab.isEmpty()) {
                    continue;
                }
                result.add(new LabSession(
                        week,
                        item.optInt("WeekID", 0),
                        item.optString("TimePartName", "").trim(),
                        lab,
                        item.optString("ClassRoom", "").trim(),
                        item.optString("UserName", "").trim(),
                        item.optString("OrganizationName", "").trim()));
            }
        }
        return result;
    }

    /** 成绩列表（每门课一行，实验成绩在动态列里）。 */
    public List<ScoreRow> scores(String semId, String userId) throws IOException {
        JSONObject root = postWithQuery("/XPK/StudentScoreSearch/GetStudentScoreList",
                "SemID=" + encode(semId) + "&UserID=" + encode(userId) + "&page=1&rows=50");
        List<ScoreRow> result = new ArrayList<ScoreRow>();
        JSONArray rows = root.optJSONArray("rows");
        if (rows == null) {
            return result;
        }
        for (int i = 0; i < rows.length(); i++) {
            JSONObject item = rows.optJSONObject(i);
            if (item == null) {
                continue;
            }
            ScoreRow row = new ScoreRow();
            row.courseName = item.optString("CourseName", "").trim();
            row.courseId = item.optString("CourseID", "").trim();
            row.labName = item.optString("LabName", "").trim();
            row.labScore = item.optString("LabScore", "").trim();
            row.classDate = item.optString("ClassDate", "").trim();
            row.teacher = item.optString("TeacherName", "").trim();
            row.room = item.optString("ClassRoom", "").trim();
            row.timePart = item.optString("TimePartName", "").trim();
            row.weeks = item.optString("Weeks", "").trim();
            row.status = item.optString("LabStatusID", "").trim();
            row.raw = item;
            result.add(row);
        }
        return result;
    }

    /** 成绩构成（预习/操作/报告等权重）。 */
    public List<ScoreItem> scoreStructure(String courseId) throws IOException {
        String body = get("/XPK/StudentScoreSearch/GetLabScoreStructure?CourseID=" + encode(courseId));
        List<ScoreItem> result = new ArrayList<ScoreItem>();
        try {
            JSONObject root = new JSONObject(body.trim());
            JSONArray data = root.optJSONArray("Data");
            if (data == null) {
                return result;
            }
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String name = item.optString("LabScoreStructureName", "").trim();
                if (name.isEmpty()) {
                    continue;
                }
                result.add(new ScoreItem(name, item.optString("LabScoreStructureID", ""),
                        item.optString("ScoreWeight", "")));
            }
        } catch (Exception error) {
            throw new IOException("解析成绩构成失败：" + error.getMessage());
        }
        return result;
    }

    // ------------------------------------------------------------------

    /** 每次实验成绩原始 JSON（rows[]）。 */
    public String labScoreJson(String semId, String courseId, String userId) throws IOException {
        return postBody("/XPK/StudentScoreSearch/GetStudentLabScore",
                "SemID=" + encode(semId) + "&CourseID=" + encode(courseId)
                        + "&UserID=" + encode(userId) + "&page=1&rows=50");
    }

    /** 分项成绩原始 JSON（YXlist / BGlist / Lablist）。 */
    public String showScoreJson(String courseId, String studentId) throws IOException {
        return get("/XPK/StudentScoreSearch/ShowScore?CourseID=" + encode(courseId)
                + "&StudentID=" + encode(studentId));
    }

    /** POST（参数在查询串上）返回原始文本。 */
    private String postBody(String path, String query) throws IOException {
        Map<String, String> headers = headers(path);
        Map<String, String> empty = new LinkedHashMap<String, String>();
        HttpResult result = session.postForm(BASE + path + "?" + query, empty, headers);
        if (result == null || result.body == null) {
            throw new IOException("接口没有返回内容");
        }
        if (result.status < 200 || result.status >= 300) {
            throw new IOException("HTTP " + result.status);
        }
        return result.body;
    }

    private String get(String path) throws IOException {
        Map<String, String> headers = headers(path);
        HttpResult result = session.get(BASE + path, headers);
        if (result == null || result.body == null) {
            throw new IOException("接口没有返回内容");
        }
        if (result.status < 200 || result.status >= 300) {
            throw new IOException("HTTP " + result.status);
        }
        return result.body;
    }

    private JSONObject postWithQuery(String path, String query) throws IOException {
        Map<String, String> headers = headers(path);
        Map<String, String> empty = new LinkedHashMap<String, String>();
        HttpResult result = session.postForm(BASE + path + "?" + query, empty, headers);
        if (result == null || result.body == null) {
            throw new IOException("接口没有返回内容");
        }
        if (result.status < 200 || result.status >= 300) {
            throw new IOException("HTTP " + result.status);
        }
        try {
            return new JSONObject(result.body.trim());
        } catch (Exception error) {
            throw new IOException("返回格式异常：" + error.getMessage());
        }
    }

    private Map<String, String> headers(String path) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "application/json, text/javascript, */*; q=0.01");
        headers.put("accept-language", "zh-CN,zh;q=0.9");
        headers.put("x-requested-with", "XMLHttpRequest");
        headers.put("referer", BASE + path.split("\\?")[0]);
        return headers;
    }

    private static String encode(String value) {
        try {
            return java.net.URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception error) {
            return "";
        }
    }

    /** 实验课程。 */
    public static final class LabCourse {
        public final String id;
        public final String name;

        public LabCourse(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** 学期。 */
    public static final class Semester {
        public final String id;
        public final String name;
        public final boolean selected;

        public Semester(String id, String name, boolean selected) {
            this.id = id;
            this.name = name;
            this.selected = selected;
        }
    }

    /** 课程起止周。 */
    public static final class CourseWeeks {
        public final int startWeek;
        public final int endWeek;
        public final String firstMonday;

        public CourseWeeks(int startWeek, int endWeek, String firstMonday) {
            this.startWeek = startWeek;
            this.endWeek = endWeek;
            this.firstMonday = firstMonday;
        }
    }

    /** 一次实验安排。 */
    public static final class LabSession {
        /** 周次（教学周）。 */
        public final int week;
        /** 星期：1=周一 … 7=周日。 */
        public final int weekday;
        /** 时间片：「上午一」「下午二」「晚上」等。 */
        public final String timePart;
        /** 实验名称。 */
        public final String lab;
        /** 实验室号。 */
        public final String room;
        /** 教师。 */
        public final String teacher;
        /** 班级。 */
        public final String className;

        public LabSession(int week, int weekday, String timePart, String lab,
                          String room, String teacher, String className) {
            this.week = week;
            this.weekday = weekday;
            this.timePart = timePart;
            this.lab = lab;
            this.room = room;
            this.teacher = teacher;
            this.className = className;
        }

        /** 时间片换算成课表节次：返回 {startSection, endSection}。 */
        public int[] sections() {
            if ("上午一".equals(timePart)) {
                return new int[]{1, 2};
            }
            if ("上午二".equals(timePart)) {
                return new int[]{3, 4};
            }
            if ("下午一".equals(timePart)) {
                return new int[]{5, 6};
            }
            if ("下午二".equals(timePart)) {
                return new int[]{7, 8};
            }
            if ("晚上".equals(timePart)) {
                return new int[]{9, 10};
            }
            return new int[]{1, 2};
        }

        public String weekdayName() {
            String[] names = {"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"};
            if (weekday < 1 || weekday > 7) {
                return "周?";
            }
            return names[weekday];
        }
    }

    /** 成绩行。 */
    public static final class ScoreRow {
        public String courseName;
        public String courseId;
        public String labName;
        public String labScore;
        public String classDate;
        public String teacher;
        public String room;
        public String timePart;
        public String weeks;
        public String status;
        public JSONObject raw;
    }

    /** 成绩构成项。 */
    public static final class ScoreItem {
        public final String id;
        public final String name;
        public final String weight;

        public ScoreItem(String name, String id, String weight) {
            this.name = name;
            this.id = id;
            this.weight = weight;
        }
    }
}