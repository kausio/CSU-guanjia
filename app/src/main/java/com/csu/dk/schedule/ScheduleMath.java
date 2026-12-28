package com.csu.dk.schedule;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 课表相关的日期/周次/下一节课计算（纯 Java，不依赖 java.time）。 */
public final class ScheduleMath {
    private static final long DAY_MILLIS = 24L * 60L * 60L * 1000L;
    private static final Pattern CLOCK = Pattern.compile("^(\\d{1,2})\\s*[:：]\\s*(\\d{1,2})$");

    private ScheduleMath() {
    }

    /** 1=周一 .. 7=周日（使用设备本地时区）。 */
    public static int dayOfWeek(long dateMillis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(dateMillis);
        int day = calendar.get(Calendar.DAY_OF_WEEK);
        return day == Calendar.SUNDAY ? 7 : day - 1;
    }

    /** 以 firstMondayMillis 为第 1 周周一，返回 dateMillis 所在周次（>=1）；firstMonday<=0 或早于第一周返回 0。 */
    public static int weekOf(long firstMondayMillis, long dateMillis) {
        if (firstMondayMillis <= 0) {
            return 0;
        }
        long start = startOfDay(firstMondayMillis);
        long date = startOfDay(dateMillis);
        if (date < start) {
            return 0;
        }
        long days = Math.round((date - start) / (double) DAY_MILLIS);
        if (days < 0) {
            return 0;
        }
        return (int) (days / 7L) + 1;
    }

    /** 该周该天的课程，按 startSection 升序（同节次按 endSection、课程名）。 */
    public static List<Course> coursesOf(List<Course> all, int dayOfWeek, int week) {
        List<Course> result = new ArrayList<Course>();
        if (all != null) {
            for (Course course : all) {
                if (course != null && course.dayOfWeek == dayOfWeek && course.inWeek(week)) {
                    result.add(course);
                }
            }
        }
        Collections.sort(result, new Comparator<Course>() {
            @Override
            public int compare(Course left, Course right) {
                if (left.startSection != right.startSection) {
                    return left.startSection - right.startSection;
                }
                if (left.endSection != right.endSection) {
                    return left.endSection - right.endSection;
                }
                return left.name.compareTo(right.name);
            }
        });
        return result;
    }

    /** 今天剩余课程中最近的一节（nowHHmm 形如 "13:05"）；无则 null。 */
    public static Course nextCourse(List<Course> todayCourses, String nowHHmm) {
        String now = normalizeTime(nowHHmm);
        if (now.isEmpty() || todayCourses == null) {
            return null;
        }
        Course next = null;
        String nextTime = "";
        for (Course course : todayCourses) {
            if (course == null) {
                continue;
            }
            String start = normalizeTime(course.startTime);
            if (start.isEmpty() || start.compareTo(now) < 0) {
                continue;
            }
            if (next == null || start.compareTo(nextTime) < 0) {
                next = course;
                nextTime = start;
            }
        }
        return next;
    }

    /** "HH:mm" 规范化；非法返回 ""。 */
    public static String normalizeTime(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return "";
        }
        Matcher matcher = CLOCK.matcher(text);
        if (!matcher.matches()) {
            return "";
        }
        int hour = Integer.parseInt(matcher.group(1));
        int minute = Integer.parseInt(matcher.group(2));
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            return "";
        }
        String hourText = hour < 10 ? "0" + hour : String.valueOf(hour);
        String minuteText = minute < 10 ? "0" + minute : String.valueOf(minute);
        return hourText + ":" + minuteText;
    }

    private static long startOfDay(long millis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }
}
