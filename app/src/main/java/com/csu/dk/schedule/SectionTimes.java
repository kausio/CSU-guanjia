package com.csu.dk.schedule;

import org.json.JSONObject;

/**
 * 作息时间表：第 1~{@value #MAX_SECTIONS} 节的上下课时间。
 *
 * <p>默认值来自学校作息（1~9 节），10~12 节默认没有时间（不编造），
 * 可在课表「设置」里修改并持久化。
 */
public final class SectionTimes {

    public static final int MAX_SECTIONS = 12;

    private static final String[] DEFAULT_START = {
            "", "08:00", "08:55", "10:00", "10:55", "14:00", "14:55", "16:00", "16:55", "19:00",
            "", "", ""
    };
    private static final String[] DEFAULT_END = {
            "", "08:45", "09:40", "10:45", "11:40", "14:45", "15:40", "16:45", "17:40", "19:45",
            "", "", ""
    };

    private final String[] start = new String[MAX_SECTIONS + 1];
    private final String[] end = new String[MAX_SECTIONS + 1];

    private SectionTimes() {
    }

    /** 学校默认作息（1~9 节有具体时间，其余留空）。 */
    public static SectionTimes defaults() {
        SectionTimes times = new SectionTimes();
        for (int i = 1; i <= MAX_SECTIONS; i++) {
            times.start[i] = DEFAULT_START[i];
            times.end[i] = DEFAULT_END[i];
        }
        return times;
    }

    /** 从持久化 JSON 读取；缺失或损坏时退回默认值。 */
    public static SectionTimes fromJson(String json) {
        SectionTimes times = defaults();
        if (json == null || json.trim().isEmpty()) {
            return times;
        }
        try {
            JSONObject root = new JSONObject(json.trim());
            for (int i = 1; i <= MAX_SECTIONS; i++) {
                String key = String.valueOf(i);
                JSONObject item = root.optJSONObject(key);
                if (item == null) {
                    continue;
                }
                String s = ScheduleMath.normalizeTime(item.optString("start", ""));
                String e = ScheduleMath.normalizeTime(item.optString("end", ""));
                times.start[i] = s == null ? "" : s;
                times.end[i] = e == null ? "" : e;
            }
        } catch (Exception ignored) {
        }
        return times;
    }

    public String toJson() {
        JSONObject root = new JSONObject();
        try {
            for (int i = 1; i <= MAX_SECTIONS; i++) {
                JSONObject item = new JSONObject();
                item.put("start", start[i]);
                item.put("end", end[i]);
                root.put(String.valueOf(i), item);
            }
        } catch (Exception ignored) {
        }
        return root.toString();
    }

    public String start(int section) {
        return section >= 1 && section <= MAX_SECTIONS ? start[section] : "";
    }

    public String end(int section) {
        return section >= 1 && section <= MAX_SECTIONS ? end[section] : "";
    }

    /** 设置某一节时间；格式非法则忽略该字段。 */
    public void set(int section, String startTime, String endTime) {
        if (section < 1 || section > MAX_SECTIONS) {
            return;
        }
        String s = ScheduleMath.normalizeTime(startTime);
        String e = ScheduleMath.normalizeTime(endTime);
        if (s != null) {
            start[section] = s;
        }
        if (e != null) {
            end[section] = e;
        }
    }

    /** 课程的起止时间文本，例如 {@code 08:00-09:40}；没有配置时返回空串。 */
    public String rangeText(int startSection, int endSection) {
        String s = start(startSection);
        String e = end(endSection <= 0 ? startSection : endSection);
        if (s.isEmpty() && e.isEmpty()) {
            return "";
        }
        if (s.isEmpty()) {
            return e;
        }
        if (e.isEmpty()) {
            return s;
        }
        return s + "-" + e;
    }
}