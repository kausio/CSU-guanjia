package com.csu.dk.schedule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** 一门课程（可序列化为 JSON 持久化）。 */
public final class Course {
    /** 1=周一 .. 7=周日。 */
    private static final String[] DAY_NAMES = {"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"};

    public final String name;
    public final String teacher;
    public final String location;
    public final int dayOfWeek;
    public final int startSection;
    public final int endSection;
    public final String startTime;
    public final String endTime;
    /** 周次（升序去重）；空列表 = 每周。 */
    public final java.util.List<Integer> weeks;
    /** 课程颜色索引；-1 表示按课程名自动配色。 */
    public final int colorIndex;
    /** 备注（可为空）。 */
    public final String note;

    public Course(String name, String teacher, String location, int dayOfWeek,
                  int startSection, int endSection, String startTime, String endTime,
                  java.util.List<Integer> weeks) {
        this(name, teacher, location, dayOfWeek, startSection, endSection,
                startTime, endTime, weeks, -1, "");
    }

    public Course(String name, String teacher, String location, int dayOfWeek,
                  int startSection, int endSection, String startTime, String endTime,
                  java.util.List<Integer> weeks, int colorIndex) {
        this(name, teacher, location, dayOfWeek, startSection, endSection,
                startTime, endTime, weeks, colorIndex, "");
    }

    public Course(String name, String teacher, String location, int dayOfWeek,
                  int startSection, int endSection, String startTime, String endTime,
                  java.util.List<Integer> weeks, int colorIndex, String note) {
        this.name = name == null ? "" : name;
        this.teacher = teacher == null ? "" : teacher;
        this.location = location == null ? "" : location;
        this.dayOfWeek = dayOfWeek;
        this.startSection = startSection;
        this.endSection = endSection;
        this.startTime = startTime == null ? "" : startTime;
        this.endTime = endTime == null ? "" : endTime;
        List<Integer> normalized = new ArrayList<Integer>();
        if (weeks != null) {
            for (Integer week : weeks) {
                if (week != null && week.intValue() > 0 && !normalized.contains(week)) {
                    normalized.add(week);
                }
            }
        }
        Collections.sort(normalized);
        this.weeks = normalized;
        this.colorIndex = colorIndex;
        this.note = note == null ? "" : note;
    }

    /** 该周是否上课；weeks 为空视为每周。 */
    public boolean inWeek(int week) {
        if (weeks.isEmpty()) {
            return true;
        }
        return weeks.contains(Integer.valueOf(week));
    }

    /** 例："周一 第1-2节 高等数学 @A101"（单节显示"第3节"；无地点省略 "@地点"）。 */
    public String summary() {
        StringBuilder builder = new StringBuilder();
        builder.append(dayName(dayOfWeek)).append(" 第").append(startSection);
        if (endSection != startSection) {
            builder.append('-').append(endSection);
        }
        builder.append("节 ").append(name);
        if (!location.isEmpty()) {
            builder.append(" @").append(location);
        }
        return builder.toString();
    }

    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        put(json, "name", name);
        put(json, "teacher", teacher);
        put(json, "location", location);
        put(json, "dayOfWeek", dayOfWeek);
        put(json, "startSection", startSection);
        put(json, "endSection", endSection);
        put(json, "startTime", startTime);
        put(json, "endTime", endTime);
        JSONArray array = new JSONArray();
        for (Integer week : weeks) {
            array.put(Integer.valueOf(week.intValue()));
        }
        put(json, "weeks", array);
        put(json, "colorIndex", Integer.valueOf(colorIndex));
        put(json, "note", note);
        return json;
    }

    /** 非法 JSON（缺课程名、星期/节次越界等）返回 null。 */
    public static Course fromJson(JSONObject json) {
        if (json == null) {
            return null;
        }
        String name = str(json.opt("name"));
        if (name.isEmpty()) {
            return null;
        }
        int dayOfWeek = toInt(json.opt("dayOfWeek"), -1);
        if (dayOfWeek < 1 || dayOfWeek > 7) {
            dayOfWeek = toInt(json.opt("day"), -1);
        }
        if (dayOfWeek < 1 || dayOfWeek > 7) {
            return null;
        }
        int startSection = toInt(json.opt("startSection"), -1);
        if (startSection < 1) {
            startSection = toInt(json.opt("start"), -1);
        }
        int endSection = toInt(json.opt("endSection"), -1);
        if (endSection < 1) {
            endSection = toInt(json.opt("end"), -1);
        }
        if (startSection < 1 || startSection > 12 || endSection < startSection || endSection > 12) {
            return null;
        }
        List<Integer> weeks = new ArrayList<Integer>();
        JSONArray array = json.optJSONArray("weeks");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                int week = toInt(array.opt(i), -1);
                if (week < 1) {
                    return null;
                }
                if (!weeks.contains(Integer.valueOf(week))) {
                    weeks.add(Integer.valueOf(week));
                }
            }
        }
        String startTime = ScheduleMath.normalizeTime(str(json.opt("startTime")));
        String endTime = ScheduleMath.normalizeTime(str(json.opt("endTime")));
        int colorIndex = toInt(json.opt("colorIndex"), -1);
        return new Course(name, str(json.opt("teacher")), str(json.opt("location")),
                dayOfWeek, startSection, endSection, startTime, endTime, weeks, colorIndex,
                str(json.opt("note")));
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Course)) {
            return false;
        }
        Course course = (Course) other;
        return dayOfWeek == course.dayOfWeek
                && startSection == course.startSection
                && endSection == course.endSection
                && name.equals(course.name)
                && teacher.equals(course.teacher)
                && location.equals(course.location)
                && startTime.equals(course.startTime)
                && endTime.equals(course.endTime)
                && weeks.equals(course.weeks)
                && colorIndex == course.colorIndex
                && note.equals(course.note);
    }

    @Override
    public int hashCode() {
        int result = name.hashCode();
        result = 31 * result + teacher.hashCode();
        result = 31 * result + location.hashCode();
        result = 31 * result + dayOfWeek;
        result = 31 * result + startSection;
        result = 31 * result + endSection;
        result = 31 * result + startTime.hashCode();
        result = 31 * result + endTime.hashCode();
        result = 31 * result + weeks.hashCode();
        result = 31 * result + colorIndex;
        result = 31 * result + note.hashCode();
        return result;
    }

    @Override
    public String toString() {
        return summary();
    }

    private static String dayName(int dayOfWeek) {
        if (dayOfWeek >= 1 && dayOfWeek <= 7) {
            return DAY_NAMES[dayOfWeek];
        }
        return "周?";
    }

    private static String str(Object value) {
        if (value == null || value == JSONObject.NULL) {
            return "";
        }
        return String.valueOf(value).trim();
    }

    private static int toInt(Object value, int fallback) {
        if (value == null || value == JSONObject.NULL) {
            return fallback;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // Android 平台 org.json 的 JSONException 是受检异常，统一包装避免编译失败。
    private static void put(JSONObject json, String key, Object value) {
        try {
            json.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException("JSON 写入失败：" + key, e);
        }
    }
}
