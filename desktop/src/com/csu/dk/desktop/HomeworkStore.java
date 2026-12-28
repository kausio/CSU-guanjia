package com.csu.dk.desktop;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** 本地作业存储（JSON 持久化到 DesktopPrefs）。 */
final class HomeworkStore {

    /** 作业项。 */
    static final class Item {
        String id = "";
        String title = "";
        String course = "";
        String note = "";
        /** 截止时间（毫秒，0 表示无截止）。 */
        long dueMillis;
        /** 优先级：high / normal / low。 */
        String priority = "normal";
        /** 状态：todo / doing / done。 */
        String status = "todo";

        Item copy() {
            Item item = new Item();
            item.id = id;
            item.title = title;
            item.course = course;
            item.note = note;
            item.dueMillis = dueMillis;
            item.priority = priority;
            item.status = status;
            return item;
        }

        boolean done() {
            return "done".equals(status);
        }

        /** 剩余天数（负数表示已逾期）。 */
        long daysLeft() {
            if (dueMillis <= 0) {
                return Long.MAX_VALUE;
            }
            long today = startOfDay(System.currentTimeMillis());
            long due = startOfDay(dueMillis);
            return (due - today) / 86400000L;
        }
    }

    private static final String KEY = "homework.items";
    private final DesktopPrefs prefs;

    HomeworkStore(DesktopPrefs prefs) {
        this.prefs = prefs;
    }

    List<Item> all() {
        List<Item> items = new ArrayList<>();
        String raw = prefs.get(KEY, "");
        if (raw == null || raw.trim().isEmpty()) {
            return items;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject json = array.optJSONObject(i);
                if (json == null) {
                    continue;
                }
                Item item = new Item();
                item.id = json.optString("id", "");
                item.title = json.optString("title", "");
                item.course = json.optString("course", "");
                item.note = json.optString("note", "");
                item.dueMillis = json.optLong("due", 0L);
                item.priority = json.optString("priority", "normal");
                item.status = json.optString("status", "todo");
                items.add(item);
            }
        } catch (Exception ignored) {
        }
        return items;
    }

    List<Item> pending() {
        List<Item> result = new ArrayList<>();
        for (Item item : all()) {
            if (!item.done()) {
                result.add(item);
            }
        }
        result.sort((left, right) -> {
            long l = left.dueMillis <= 0 ? Long.MAX_VALUE : left.dueMillis;
            long r = right.dueMillis <= 0 ? Long.MAX_VALUE : right.dueMillis;
            return Long.compare(l, r);
        });
        return result;
    }

    void save(List<Item> items) {
        JSONArray array = new JSONArray();
        for (Item item : items) {
            JSONObject json = new JSONObject();
            json.put("id", item.id);
            json.put("title", item.title);
            json.put("course", item.course);
            json.put("note", item.note);
            json.put("due", item.dueMillis);
            json.put("priority", item.priority);
            json.put("status", item.status);
            array.put(json);
        }
        prefs.set(KEY, array.toString());
    }

    Item find(String id) {
        for (Item item : all()) {
            if (item.id.equals(id)) {
                return item;
            }
        }
        return null;
    }

    void upsert(Item item) {
        List<Item> items = all();
        boolean replaced = false;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id.equals(item.id)) {
                items.set(i, item);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            items.add(item);
        }
        save(items);
    }

    void remove(String id) {
        List<Item> items = all();
        items.removeIf(item -> item.id.equals(id));
        save(items);
    }

    void setStatus(String id, String status) {
        Item item = find(id);
        if (item == null) {
            return;
        }
        item.status = status;
        upsert(item);
    }

    static String newId() {
        return "hw-" + System.currentTimeMillis() + "-" + (int) (Math.random() * 1000);
    }

    static String formatDate(long millis) {
        if (millis <= 0) {
            return "无截止";
        }
        return new SimpleDateFormat("MM-dd").format(new Date(millis));
    }

    static String formatFull(long millis) {
        if (millis <= 0) {
            return "无截止时间";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(millis));
    }

    private static long startOfDay(long millis) {
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0);
        calendar.set(java.util.Calendar.MINUTE, 0);
        calendar.set(java.util.Calendar.SECOND, 0);
        calendar.set(java.util.Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }
}