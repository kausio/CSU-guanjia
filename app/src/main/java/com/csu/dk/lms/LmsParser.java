package com.csu.dk.lms;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 畅课（TronClass）作业/待办解析。
 *
 * <p>接口：{@code GET https://lms.csu.edu.cn/api/todos}，
 * 返回 {@code {"todo_list":[{"id","title","type","end_time","course_name",...}]}}，
 * {@code end_time} 为 ISO-8601 UTC（如 {@code 2026-12-10T15:59:00Z}）。
 */
public final class LmsParser {

    /** 一条作业/待办。 */
    public static final class Todo {
        public final long id;
        public final String title;
        public final String courseName;
        public final String type;
        public final long endTimeMillis;

        public Todo(long id, String title, String courseName, String type, long endTimeMillis) {
            this.id = id;
            this.title = title == null ? "" : title;
            this.courseName = courseName == null ? "" : courseName;
            this.type = type == null ? "" : type;
            this.endTimeMillis = endTimeMillis;
        }

        /** 距截止还有多少小时（负数表示已过期）；无截止时间返回 null。 */
        public Long hoursLeft() {
            if (endTimeMillis <= 0) {
                return null;
            }
            long diff = endTimeMillis - System.currentTimeMillis();
            return Math.round(diff / 3600000.0);
        }

        public boolean overdue() {
            Long hours = hoursLeft();
            return hours != null && hours < 0;
        }
    }

    /** 解析结果。 */
    public static final class Result {
        public final boolean ok;
        public final String message;
        public final List<Todo> todos;

        public Result(boolean ok, String message, List<Todo> todos) {
            this.ok = ok;
            this.message = message == null ? "" : message;
            this.todos = todos == null ? new ArrayList<Todo>() : todos;
        }
    }

    private LmsParser() {
    }

    public static Result parseTodos(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new Result(false, "接口返回为空", null);
        }
        JSONObject root;
        try {
            root = new JSONObject(json.trim());
        } catch (Exception error) {
            return new Result(false, "接口返回异常（登录可能已失效）", null);
        }
        JSONArray list = root.optJSONArray("todo_list");
        if (list == null) {
            if ("未找到资源".equals(root.optString("message", ""))) {
                return new Result(false, "接口路径不正确", null);
            }
            return new Result(true, "", new ArrayList<Todo>());
        }
        List<Todo> todos = new ArrayList<Todo>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null) {
                continue;
            }
            todos.add(new Todo(item.optLong("id", 0L),
                    item.optString("title", ""),
                    item.optString("course_name", ""),
                    item.optString("type", ""),
                    parseIsoTime(item.optString("end_time", ""))));
        }
        Collections.sort(todos, (left, right) -> {
            long a = left.endTimeMillis <= 0 ? Long.MAX_VALUE : left.endTimeMillis;
            long b = right.endTimeMillis <= 0 ? Long.MAX_VALUE : right.endTimeMillis;
            return Long.compare(a, b);
        });
        return new Result(true, "", todos);
    }

    /** 从 Cookie 串里取 role_token / session。 */
    public static String extractCookie(String input, String name) {
        if (input == null || name == null) {
            return "";
        }
        for (String part : input.split(";")) {
            String piece = part.trim();
            if (piece.startsWith(name + "=")) {
                return piece.substring(name.length() + 1).trim();
            }
        }
        return "";
    }

    /** 解析 ISO-8601 UTC 时间（{@code 2026-12-10T15:59:00Z}）。 */
    public static long parseIsoTime(String text) {
        if (text == null || text.trim().isEmpty()) {
            return 0L;
        }
        String value = text.trim();
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            java.util.Date date = format.parse(value);
            return date == null ? 0L : date.getTime();
        } catch (Exception error) {
            return 0L;
        }
    }

    /** 剩余时间的可读文案数据：{天数, 小时}；已过期为负。 */
    public static int[] remaining(long endTimeMillis) {
        if (endTimeMillis <= 0) {
            return null;
        }
        long diff = endTimeMillis - System.currentTimeMillis();
        long hours = diff / 3600000L;
        int days = (int) (hours / 24);
        int restHours = (int) (hours % 24);
        return new int[]{days, restHours};
    }

    /** 截止日期（本地时区 MM-dd HH:mm）。 */
    public static String formatDeadline(long endTimeMillis) {
        if (endTimeMillis <= 0) {
            return "";
        }
        SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
        return format.format(new java.util.Date(endTimeMillis));
    }

    static Calendar localCalendar() {
        return Calendar.getInstance();
    }
}
