package com.csu.dk.desktop;

import com.csu.dk.exam.Exam;
import com.csu.dk.exam.ExamClient;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 桌面端考试安排本地存储。
 *
 * <p>同时保存教务抓取的考试记录与用户手动添加的考试记录，按开始时间升序排列。
 */
final class ExamStore {

    private static final String KEY_LIST = "exam.list";
    private static final String KEY_TERM = "exam.term";
    private static final String KEY_UPDATED = "exam.updated";

    private final DesktopPrefs prefs;

    ExamStore(DesktopPrefs prefs) {
        this.prefs = prefs;
    }

    String term() {
        String saved = prefs.get(KEY_TERM, "");
        return saved == null || saved.trim().isEmpty() ? ExamClient.defaultTerm() : saved.trim();
    }

    void setTerm(String term) {
        prefs.set(KEY_TERM, term == null ? "" : term.trim());
    }

    long updatedAt() {
        try {
            return Long.parseLong(prefs.get(KEY_UPDATED, "0"));
        } catch (Exception error) {
            return 0L;
        }
    }

    List<Exam> all() {
        List<Exam> list = Exam.fromJsonArray(prefs.get(KEY_LIST, ""));
        Collections.sort(list, Comparator.comparingLong(exam ->
                exam.startMillis <= 0 ? Long.MAX_VALUE : exam.startMillis));
        return list;
    }

    void save(List<Exam> exams, String term) {
        prefs.set(KEY_LIST, Exam.toJsonArray(exams).toString());
        if (term != null && !term.trim().isEmpty()) {
            prefs.set(KEY_TERM, term.trim());
        }
        prefs.set(KEY_UPDATED, String.valueOf(System.currentTimeMillis()));
    }

    void add(Exam exam) {
        if (exam == null) {
            return;
        }
        List<Exam> list = all();
        list.add(exam);
        save(list, term());
    }

    void remove(Exam target) {
        if (target == null) {
            return;
        }
        List<Exam> list = all();
        List<Exam> kept = new ArrayList<>();
        boolean removed = false;
        for (Exam item : list) {
            if (!removed
                    && item.courseName.equals(target.courseName)
                    && item.timeText.equals(target.timeText)
                    && item.room.equals(target.room)) {
                removed = true;
                continue;
            }
            kept.add(item);
        }
        save(kept, term());
    }

    void clear() {
        prefs.set(KEY_LIST, "");
        prefs.set(KEY_UPDATED, "0");
    }

    /** 未结束的考试（按开始时间升序）。 */
    List<Exam> upcoming() {
        long now = System.currentTimeMillis();
        List<Exam> result = new ArrayList<>();
        for (Exam exam : all()) {
            long end = exam.endMillis > 0 ? exam.endMillis : exam.startMillis;
            if (end <= 0 || end >= now) {
                result.add(exam);
            }
        }
        return result;
    }

    /** 已结束的考试。 */
    List<Exam> finished() {
        long now = System.currentTimeMillis();
        List<Exam> result = new ArrayList<>();
        for (Exam exam : all()) {
            long end = exam.endMillis > 0 ? exam.endMillis : exam.startMillis;
            if (end > 0 && end < now) {
                result.add(exam);
            }
        }
        return result;
    }

    /** 下一场尚未结束的考试；无则返回 null。 */
    Exam nextUpcoming() {
        List<Exam> list = upcoming();
        return list.isEmpty() ? null : list.get(0);
    }

    /** 倒计时短文案：今天 / 明天 / 剩 N 天 / 已结束。 */
    static String countdownText(Exam exam, long now) {
        if (exam == null || exam.startMillis <= 0) {
            return "待定";
        }
        long end = exam.endMillis > 0 ? exam.endMillis : exam.startMillis;
        if (end < now) {
            return "已结束";
        }
        if (exam.startMillis <= now && now <= end) {
            return "进行中";
        }
        long diff = exam.startMillis - now;
        long days = diff / 86_400_000L;
        if (days == 0) {
            long hours = Math.max(1L, diff / 3_600_000L);
            return hours <= 24 ? "今天 · " + hours + "h后" : "今天";
        }
        if (days == 1) {
            return "明天";
        }
        return "剩 " + days + " 天";
    }

    static String formatUpdated(long millis) {
        if (millis <= 0) {
            return "尚未同步";
        }
        return "更新于 " + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }
}
