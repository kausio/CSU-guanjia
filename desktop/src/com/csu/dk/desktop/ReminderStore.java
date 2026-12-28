package com.csu.dk.desktop;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 桌面端提醒事项存储（移植自手机版 4.9.6 ReminderStore）。
 */
final class ReminderStore {

    private static final String KEY_LIST = "reminder.list";
    private static final String KEY_DEADLINE = "reminder.deadlineEnabled";

    static final class Item {
        String id = "";
        String title = "";
        long timeMillis;
        String note = "";
        boolean done;
        boolean notified;

        Item copy() {
            Item clone = new Item();
            clone.id = id;
            clone.title = title;
            clone.timeMillis = timeMillis;
            clone.note = note;
            clone.done = done;
            clone.notified = notified;
            return clone;
        }
    }

    private final DesktopPrefs prefs;

    ReminderStore(DesktopPrefs prefs) {
        this.prefs = prefs;
    }

    static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    boolean deadlineReminderEnabled() {
        return Boolean.parseBoolean(prefs.get(KEY_DEADLINE, "true"));
    }

    void setDeadlineReminderEnabled(boolean enabled) {
        prefs.set(KEY_DEADLINE, String.valueOf(enabled));
    }

    List<Item> all() {
        List<Item> list = new ArrayList<>();
        String raw = prefs.get(KEY_LIST, "");
        if (raw == null || raw.trim().isEmpty()) {
            return list;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                Item item = new Item();
                item.id = obj.optString("id", newId());
                item.title = obj.optString("title", "");
                item.timeMillis = obj.optLong("time", 0L);
                item.note = obj.optString("note", "");
                item.done = obj.optBoolean("done", false);
                item.notified = obj.optBoolean("notified", false);
                list.add(item);
            }
        } catch (Exception ignored) {
        }
        Collections.sort(list, Comparator.comparingLong(it ->
                it.timeMillis <= 0 ? Long.MAX_VALUE : it.timeMillis));
        return list;
    }

    List<Item> pending() {
        List<Item> result = new ArrayList<>();
        for (Item item : all()) {
            if (!item.done) {
                result.add(item);
            }
        }
        return result;
    }

    void save(List<Item> items) {
        JSONArray array = new JSONArray();
        if (items != null) {
            for (Item item : items) {
                if (item == null) {
                    continue;
                }
                JSONObject obj = new JSONObject();
                obj.put("id", item.id);
                obj.put("title", item.title);
                obj.put("time", item.timeMillis);
                obj.put("note", item.note);
                obj.put("done", item.done);
                obj.put("notified", item.notified);
                array.put(obj);
            }
        }
        prefs.set(KEY_LIST, array.toString());
    }

    void upsert(Item item) {
        if (item == null) {
            return;
        }
        if (item.id == null || item.id.isEmpty()) {
            item.id = newId();
        }
        List<Item> list = all();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(item.id)) {
                list.set(i, item);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            list.add(item);
        }
        save(list);
    }

    void setDone(String id, boolean done) {
        List<Item> list = all();
        for (Item item : list) {
            if (item.id.equals(id)) {
                item.done = done;
                break;
            }
        }
        save(list);
    }

    void markNotified(String id) {
        List<Item> list = all();
        for (Item item : list) {
            if (item.id.equals(id)) {
                item.notified = true;
                break;
            }
        }
        save(list);
    }

    void remove(String id) {
        List<Item> list = all();
        list.removeIf(item -> item.id.equals(id));
        save(list);
    }

    void clear() {
        prefs.set(KEY_LIST, "");
    }

    static String formatTime(long millis) {
        if (millis <= 0) {
            return "未设时间";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }
}
