package com.csu.dk.core;

import java.util.List;

/**
 * 自动打卡补跑的判定逻辑（纯函数，便于单元测试）。
 *
 * <p>抽出来的原因：这条链路以前只看「槽位有没有被认领」，一旦某个通道失败也把槽位占了，
 * 当天就再也不会补跑。现在改为看「今天到底有没有成功打卡」，逻辑简单、可测试。
 */
public final class CatchUpLogic {

    private CatchUpLogic() {
    }

    /**
     * 今天是否已经成功打卡。
     *
     * @param status   打卡状态文案（「已打卡」/「未打卡」/空）
     * @param lastTime 上次打卡时间，形如 {@code "12-08 21:11"}
     * @param todayPrefix 今天的月日前缀，形如 {@code "12-08"}
     */
    public static boolean alreadyCheckedIn(String status, String lastTime, String todayPrefix) {
        if (status == null || !status.contains("已打卡")) {
            return false;
        }
        if (lastTime == null || lastTime.isEmpty()) {
            // 状态是已打卡但没时间：谨慎起见当作已打卡，避免重复打卡
            return true;
        }
        return todayPrefix != null && lastTime.startsWith(todayPrefix);
    }

    /**
     * 今天是否有设定时间点落在「最近 windowMillis 内且已经过去」。
     *
     * @param times      设定时间点，每项 {hour, minute}
     * @param nowMillis  当前时间
     * @param windowMillis 回看窗口
     */
    public static boolean passedTimePoint(List<int[]> times, long nowMillis, long windowMillis) {
        if (times == null || times.isEmpty()) {
            return false;
        }
        long from = nowMillis - Math.max(0L, windowMillis);
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        for (int[] time : times) {
            if (time == null || time.length < 2) {
                continue;
            }
            calendar.setTimeInMillis(nowMillis);
            calendar.set(java.util.Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, time[0])));
            calendar.set(java.util.Calendar.MINUTE, Math.max(0, Math.min(59, time[1])));
            calendar.set(java.util.Calendar.SECOND, 0);
            calendar.set(java.util.Calendar.MILLISECOND, 0);
            long target = calendar.getTimeInMillis();
            if (target <= nowMillis && target >= from) {
                return true;
            }
        }
        return false;
    }
}