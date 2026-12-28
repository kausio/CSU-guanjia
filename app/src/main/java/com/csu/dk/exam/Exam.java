package com.csu.dk.exam;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 一门考试安排（来自教务系统「考试安排查询」）。
 *
 * <p>字段对应教务表格：序号 / 考试阶段 / 考试场次 / 课程编号 / 课程名称 /
 * 考试时间 / 考场 / 座位号 / 准考证号 / 备注说明。
 */
public final class Exam {

    /** 考试阶段：期末 / 期中 / 期初 等。 */
    public final String stage;
    /** 考试场次（如「25级大物A、B（二）」）。 */
    public final String session;
    public final String courseCode;
    public final String courseName;
    /** 原始时间文本，如 {@code 2027-01-14 14:00~15:40}。 */
    public final String timeText;
    /** 开始时间（毫秒），解析失败为 0。 */
    public final long startMillis;
    /** 结束时间（毫秒），解析失败为 0。 */
    public final long endMillis;
    public final String room;
    public final String seat;
    public final String ticket;
    public final String note;
    /** 所属学期（如 2026-2027-1）。 */
    public final String term;

    public Exam(String stage, String session, String courseCode, String courseName,
                String timeText, long startMillis, long endMillis,
                String room, String seat, String ticket, String note, String term) {
        this.stage = safe(stage);
        this.session = safe(session);
        this.courseCode = safe(courseCode);
        this.courseName = safe(courseName);
        this.timeText = safe(timeText);
        this.startMillis = startMillis;
        this.endMillis = endMillis;
        this.room = safe(room);
        this.seat = safe(seat);
        this.ticket = safe(ticket);
        this.note = safe(note);
        this.term = safe(term);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 去掉相邻重复的楼栋名：教务返回形如「潇湘校区C座C座402」。
     *
     * <p>只合并形如 {@code C座C座} / {@code B楼B楼} 的重复，不会误伤
     * 「1010」「A座A区」这类正常内容。
     */
    public String displayRoom() {
        if (room.isEmpty()) {
            return "";
        }
        String value = room;
        java.util.regex.Pattern duplicated = java.util.regex.Pattern.compile(
                "([\\w\\u4e00-\\u9fa5]{1,3}[座楼栋馆区室])\\1");
        for (int guard = 0; guard < 4; guard++) {
            String next = duplicated.matcher(value).replaceAll("$1");
            if (next.equals(value)) {
                break;
            }
            value = next;
        }
        return value;
    }

    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("stage", stage);
            json.put("session", session);
            json.put("courseCode", courseCode);
            json.put("courseName", courseName);
            json.put("timeText", timeText);
            json.put("start", startMillis);
            json.put("end", endMillis);
            json.put("room", room);
            json.put("seat", seat);
            json.put("ticket", ticket);
            json.put("note", note);
            json.put("term", term);
        } catch (Exception ignored) {
        }
        return json;
    }

    public static Exam fromJson(JSONObject json) {
        if (json == null) {
            return null;
        }
        return new Exam(
                json.optString("stage", ""),
                json.optString("session", ""),
                json.optString("courseCode", ""),
                json.optString("courseName", ""),
                json.optString("timeText", ""),
                json.optLong("start", 0L),
                json.optLong("end", 0L),
                json.optString("room", ""),
                json.optString("seat", ""),
                json.optString("ticket", ""),
                json.optString("note", ""),
                json.optString("term", ""));
    }

    public static JSONArray toJsonArray(List<Exam> exams) {
        JSONArray array = new JSONArray();
        if (exams == null) {
            return array;
        }
        for (Exam exam : exams) {
            array.put(exam.toJson());
        }
        return array;
    }

    public static List<Exam> fromJsonArray(String raw) {
        List<Exam> list = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            return list;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                Exam exam = fromJson(array.optJSONObject(i));
                if (exam != null) {
                    list.add(exam);
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    @Override
    public String toString() {
        return courseName + " " + timeText + " @" + displayRoom();
    }
}