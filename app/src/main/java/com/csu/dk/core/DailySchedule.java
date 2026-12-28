package com.csu.dk.core;

import java.util.Calendar;

/** 每日固定时间点的下一次触发时间（纯函数，便于单测）。 */
public final class DailySchedule {

    private DailySchedule() {
    }

    /**
     * 下一个「每天 hour:minute」的时间戳。
     *
     * <p>今天的该时间还没到就返回今天，已过或正好等于当前时间则返回明天。
     *
     * @param nowMillis 当前时间
     * @param hour      小时（0-23）
     * @param minute    分钟（0-59）
     */
    public static long nextAt(long nowMillis, int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(nowMillis);
        calendar.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, hour)));
        calendar.set(Calendar.MINUTE, Math.max(0, Math.min(59, minute)));
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        if (calendar.getTimeInMillis() <= nowMillis) {
            calendar.add(Calendar.DAY_OF_YEAR, 1);
        }
        return calendar.getTimeInMillis();
    }
}