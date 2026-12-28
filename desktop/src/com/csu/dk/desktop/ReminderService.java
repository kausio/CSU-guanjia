package com.csu.dk.desktop;

import com.csu.dk.exam.Exam;
import com.csu.dk.schedule.Course;
import com.csu.dk.schedule.ScheduleMath;
import com.csu.dk.schedule.SectionTimes;
import org.json.JSONArray;
import org.json.JSONObject;

import javax.imageio.ImageIO;
import java.awt.Image;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;

/**
 * Windows 桌面提醒后台服务（课前提醒 + 自定义提醒 + 考试截止提醒）。
 *
 * <p>通过守护 Timer 每 60 秒扫描一次，并使用 Windows 系统托盘通知展示；
 * 已接入 {@link DesktopRuntime#registerStopper}，终止所有服务时自动停止。
 */
final class ReminderService {

    private static Timer timer;
    private static TrayIcon trayIcon;
    private static final Set<String> SENT_KEYS = new HashSet<>();

    private ReminderService() {
    }

    static synchronized void start(final DesktopPrefs prefs) {
        stop();
        timer = new Timer("zn-reminder-service", true);
        timer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                try {
                    tick(prefs);
                } catch (Throwable ignored) {
                }
            }
        }, 15_000L, 60_000L);
        DesktopRuntime.registerStopper(ReminderService::stop);
    }

    static synchronized void stop() {
        if (timer != null) {
            try {
                timer.cancel();
            } catch (Exception ignored) {
            }
            timer = null;
        }
        if (trayIcon != null && SystemTray.isSupported()) {
            try {
                SystemTray.getSystemTray().remove(trayIcon);
            } catch (Exception ignored) {
            }
            trayIcon = null;
        }
    }

    private static void tick(DesktopPrefs prefs) {
        long now = System.currentTimeMillis();
        ReminderStore reminderStore = new ReminderStore(prefs);

        // 1) 自定义提醒事项
        for (ReminderStore.Item item : reminderStore.pending()) {
            if (!item.notified && item.timeMillis > 0 && item.timeMillis <= now) {
                notifyDesktop("提醒事项：" + item.title,
                        item.note.isEmpty() ? "时间到了" : item.note);
                reminderStore.markNotified(item.id);
            }
        }

        // 2) 课前提醒
        if (prefs.courseReminderEnabled()) {
            checkCourseReminders(prefs, now);
        }

        // 3) 考试临近提醒（提前 2 小时内提醒一次）
        if (reminderStore.deadlineReminderEnabled()) {
            checkExamReminders(prefs, now);
        }
    }

    private static void checkCourseReminders(DesktopPrefs prefs, long now) {
        long firstMonday = prefs.firstMondayMillis();
        if (firstMonday <= 0) {
            return;
        }
        int currentWeek = ScheduleMath.weekOf(firstMonday, now);
        if (currentWeek < 1) {
            return;
        }
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        int dow = cal.get(Calendar.DAY_OF_WEEK);
        int dayOfWeek = dow == Calendar.SUNDAY ? 7 : dow - 1;
        int nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        int lead = prefs.remindMinutesBefore();
        String todayKey = new SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(new Date(now));

        String raw = prefs.timetable();
        if (raw == null || raw.trim().isEmpty()) {
            return;
        }
        SectionTimes times = prefs.sectionTimes();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                Course course = Course.fromJson(obj);
                if (course == null || course.dayOfWeek != dayOfWeek) {
                    continue;
                }
                if (!course.weeks.isEmpty() && !course.weeks.contains(currentWeek)) {
                    continue;
                }
                String startStr = times.start(course.startSection);
                int startMin = parseMinutes(startStr);
                if (startMin < 0) {
                    continue;
                }
                int diff = startMin - nowMin;
                if (diff >= 0 && diff <= lead) {
                    String key = "course:" + todayKey + ":" + course.name + ":" + course.startSection;
                    if (SENT_KEYS.add(key)) {
                        String loc = course.location.isEmpty() ? "" : " · " + course.location;
                        notifyDesktop("上课提醒：" + course.name,
                                "还有 " + diff + " 分钟上课（" + startStr + "）" + loc);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void checkExamReminders(DesktopPrefs prefs, long now) {
        List<Exam> upcoming = new ExamStore(prefs).upcoming();
        for (Exam exam : upcoming) {
            if (exam.startMillis <= 0) {
                continue;
            }
            long diff = exam.startMillis - now;
            if (diff > 0 && diff <= 2L * 3_600_000L) {
                String key = "exam:" + exam.courseName + ":" + exam.startMillis;
                if (SENT_KEYS.add(key)) {
                    String room = exam.displayRoom();
                    notifyDesktop("考试临近：" + exam.courseName,
                            exam.timeText + (room.isEmpty() ? "" : " · " + room));
                }
            }
        }
    }

    private static int parseMinutes(String hhmm) {
        if (hhmm == null || !hhmm.contains(":")) {
            return -1;
        }
        try {
            String[] parts = hhmm.trim().split(":");
            return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
        } catch (Exception ignored) {
            return -1;
        }
    }

    /** 发送一条 Windows 系统托盘通知（复用 TraySupport 单一托盘图标）。 */
    static boolean notifyDesktop(String title, String message) {
        return TraySupport.notifyDesktop(title, message);
    }

    private static synchronized TrayIcon ensureTrayIcon() {
        if (trayIcon != null) {
            return trayIcon;
        }
        try {
            Image image = null;
            URL url = DesktopApp.class.getResource("/icon.png");
            if (url != null) {
                image = ImageIO.read(url);
            }
            if (image == null) {
                image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            }
            TrayIcon icon = new TrayIcon(image, "中南管家");
            icon.setImageAutoSize(true);
            SystemTray.getSystemTray().add(icon);
            trayIcon = icon;
            return trayIcon;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
