package com.csu.dk.jwgl;

import android.content.Context;

import com.csu.dk.AppPrefs;
import com.csu.dk.CourseStore;
import com.csu.dk.core.HttpSession;
import com.csu.dk.schedule.Course;
import com.csu.dk.schedule.JwglKbParser;

import java.util.ArrayList;
import java.util.List;

/**
 * 教务课表导入：把「抓课表 + 解析 + 落库 + 自动设开学第一周」抽成可复用逻辑，
 * 供课表页「导入」和「一键登录」共用。
 *
 * <p>登录方式按可用性降级：
 * <ol>
 *   <li>本地已保存的教务 Cookie（最快，不触发 CAS）；</li>
 *   <li>用信息门户账号走一次 CAS → 教务 SSO（一键登录用这个）。</li>
 * </ol>
 */
public final class JwglImporter {

    /** 导入结果。 */
    public static final class Result {
        public final int courseCount;
        public final long firstMonday;
        public final String error;

        Result(int courseCount, long firstMonday, String error) {
            this.courseCount = courseCount;
            this.firstMonday = firstMonday;
            this.error = error == null ? "" : error;
        }

        public boolean ok() {
            return courseCount > 0;
        }
    }

    private JwglImporter() {
    }

    /** 是否已经有课表数据（含开学第一周）。 */
    public static boolean hasImported(Context context) {
        try {
            CourseStore store = new CourseStore(context);
            return !store.courses().isEmpty() && store.firstMondayMillis() > 0;
        } catch (Exception error) {
            return false;
        }
    }

    /** 用已保存的教务 Cookie 导入；没有 Cookie 时返回失败结果。 */
    public static Result importWithSavedCookie(Context context) {
        String cookie = new AppPrefs(context).jwglCookie();
        if (cookie == null || cookie.isEmpty()) {
            return new Result(0, 0, "没有保存的教务会话");
        }
        return importWithCookie(context, cookie);
    }

    /** 用信息门户账号登录教务后导入（一键登录用）。 */
    public static Result importWithPortalAccount(Context context, String username, String password) {
        if (username == null || username.isEmpty() || password == null || password.isEmpty()) {
            return new Result(0, 0, "没有可用的信息门户账号");
        }
        try {
            JwglPortalLogin.Result portal = JwglPortalLogin.login(username, password);
            if (portal == null || !portal.ok()) {
                return new Result(0, 0, "信息门户登录教务失败");
            }
            return importWithCookie(context, portal.cookie);
        } catch (Exception error) {
            return new Result(0, 0, describe(error));
        }
    }

    /** 用指定教务 Cookie 导入课表并保存（含开学第一周）。 */
    public static Result importWithCookie(Context context, String cookie) {
        return importWithCookie(context, cookie, JwglClient.defaultTerm());
    }

    /** 用指定教务 Cookie 与学期导入。 */
    public static Result importWithCookie(Context context, String cookie, String term) {
        try {
            JwglClient client = new JwglClient(new HttpSession());
            String raw = client.fetchKbWithCookieHeader(cookie, term);
            JwglKbParser.Result parsed = JwglKbParser.parse(raw);
            if (parsed.courses.isEmpty()) {
                return new Result(0, 0, parsed.warnings.isEmpty()
                        ? "教务没有返回课程" : parsed.warnings.get(0));
            }
            CourseStore store = new CourseStore(context);
            store.saveCourses(parsed.courses);
            AppPrefs prefs = new AppPrefs(context);
            prefs.setJwglCookie(cookie);

            // 自动按教务校历设置开学第一周（新用户无需手动设置）
            long firstMonday = 0L;
            try {
                String calendar = client.fetchCalendar(cookie, term);
                firstMonday = JwglKbParser.parseFirstMonday(calendar);
                if (firstMonday > 0) {
                    store.setFirstMondayMillis(firstMonday);
                }
            } catch (Exception ignored) {
                // 校历失败不影响课表本身
            }
            return new Result(parsed.courses.size(), firstMonday, "");
        } catch (Exception error) {
            return new Result(0, 0, describe(error));
        }
    }

    /** 解析出的课程（便于测试/诊断）。 */
    public static List<Course> parseOnly(String raw) {
        JwglKbParser.Result parsed = JwglKbParser.parse(raw);
        return parsed == null ? new ArrayList<Course>() : parsed.courses;
    }

    private static String describe(Throwable error) {
        if (error == null) {
            return "未知错误";
        }
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = error.getClass().getSimpleName();
        }
        return message.replaceAll("(?i)(ticket|token|session|cookie|password)=([^&;\\s]+)",
                "$1=***");
    }
}