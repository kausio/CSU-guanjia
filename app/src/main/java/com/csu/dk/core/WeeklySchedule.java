package com.csu.dk.core;

import java.util.Calendar;

/** 周期性时间点计算（纯函数，便于单测）。 */
public final class WeeklySchedule {

    private WeeklySchedule() {
    }

    /**
     * 下一个「周五 hour:minute」的时间戳。
     *
     * <p>若今天就是周五且还没到该时间，返回今天的；已过则返回下周五。
     *
     * @param nowMillis 当前时间
     * @param hour      小时（0-23）
     * @param minute    分钟（0-59）
     */
    public static long nextFridayAt(long nowMillis, int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(nowMillis);
        calendar.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, hour)));
        calendar.set(Calendar.MINUTE, Math.max(0, Math.min(59, minute)));
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        int today = calendar.get(Calendar.DAY_OF_WEEK);
        int diff = (Calendar.FRIDAY - today + 7) % 7;
        if (diff == 0 && calendar.getTimeInMillis() <= nowMillis) {
            diff = 7;
        }
        calendar.add(Calendar.DAY_OF_YEAR, diff);
        return calendar.getTimeInMillis();
    }
}