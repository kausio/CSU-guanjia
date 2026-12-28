package com.csu.dk.desktop;

import com.csu.dk.schedule.SectionTimes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一键退出登录（移植自手机版 4.9.6 SessionLogout）。
 *
 * <p>支持两种模式：
 * <ul>
 *   <li>仅退出登录：清除所有账号密码、教务/邮箱/畅课/图书馆/校园卡会话与首页缓存，保留本地课表与待办；</li>
 *   <li>彻底退出并清空本地数据：与手机版 4.9.6 一致，同时清空课表、作业、提醒、考试与畅课缓存，回到初始状态。</li>
 * </ul>
 */
final class SessionLogout {

    private SessionLogout() {
    }

    static int logoutAll(DesktopPrefs prefs, boolean clearLocalData) {
        if (prefs == null) {
            return 0;
        }
        int cleared = 0;

        // 1) 账号密码与打卡登录态（保留是否参与打卡的开关）
        List<String> accounts = prefs.accounts();
        Map<String, Boolean> enabledMap = new LinkedHashMap<>();
        for (String account : accounts) {
            if (account == null || account.isEmpty()) {
                continue;
            }
            enabledMap.put(account, prefs.enabled(account));
            prefs.setPassword(account, "");
            prefs.setState(account, "");
            prefs.setSecret("checkin.state." + account, "");
            cleared++;
        }

        // 2) 各子系统会话 / Cookie / Token
        String[] secretKeys = {
                "jwgl.cookie", "mail.cookie", "lms.cookie", "library.auth", "card.token",
                "lab.cookie", "chaoxing.cookie", "zhs.cookie"
        };
        for (String key : secretKeys) {
            String value = prefs.getSecret(key);
            if (value != null && !value.isEmpty()) {
                prefs.setSecret(key, "");
                cleared++;
            }
        }

        // 3) 首页概览缓存与一键登录摘要
        String[] cacheKeys = {
                "card.balance", "card.updated",
                "checkin.lastStatus", "checkin.lastTime",
                "login.lastSummary", "login.lastRun", "login.lastSuccess",
                "lms.todos", "lms.updated", "lms.courses",
                "lab.sessions", "lab.scores", "lab.updated",
                "chaoxing.loginAt", "zhs.loginAt"
        };
        for (String key : cacheKeys) {
            prefs.set(key, "");
        }
        cleared++;

        // 4) 可选：彻底清空本地业务数据（与手机版 4.9.6 SessionLogout 一致）
        if (clearLocalData) {
            prefs.setTimetable("");
            prefs.setFirstMondayMillis(0L);
            prefs.setSectionTimes(SectionTimes.defaults());
            prefs.set("jwgl.term", "");
            new HomeworkStore(prefs).save(new java.util.ArrayList<HomeworkStore.Item>());
            new ReminderStore(prefs).clear();
            new ExamStore(prefs).clear();
            cleared += 4;
        }

        // 5) 恢复账号打卡开关状态
        for (Map.Entry<String, Boolean> entry : enabledMap.entrySet()) {
            prefs.setEnabled(entry.getKey(), entry.getValue());
        }
        return cleared;
    }
}
