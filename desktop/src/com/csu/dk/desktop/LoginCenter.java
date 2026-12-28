package com.csu.dk.desktop;

import org.json.JSONObject;

import java.util.List;

/**
 * 电脑版「一键登录中心」：用一次统一身份认证（CAS）自动获取支持 SSO 的模块，
 * 并对不支持 SSO 的模块给出明确状态。
 *
 * <p>与手机版同一套判定：打卡（zhxg）✅、邮箱（Coremail）✅；
 * 课表（教务 jsxsd）❌ 无 CAS、畅课 ⚠️ 联邦登录、图书馆 ❌ 独立账号。
 */
final class LoginCenter {

    /** 单模块结果。 */
    static final class Step {
        final String key;
        final String title;
        final boolean ok;
        final String status;
        final String detail;

        Step(String key, String title, boolean ok, String status, String detail) {
            this.key = key;
            this.title = title;
            this.ok = ok;
            this.status = status == null ? "" : status;
            this.detail = detail == null ? "" : detail;
        }
    }

    interface Callback {
        void onStep(Step step);

        void onFinished(int okCount, int total, String summary);
    }

    private LoginCenter() {
    }

    /** 在后台线程执行，回调在主线程。 */
    static void runAll(final DesktopPrefs prefs, final Callback callback) {
        Thread worker = new Thread(() -> {
            int ok = 0;
            int total = 8;

            // 连点保护：60 秒内只真正执行一次，避免短时间内多次 CAS 登录被学校风控
            long lastRun = parseLongSafe(prefs.get("login.lastSuccess", "0"));
            long now = System.currentTimeMillis();
            if (lastRun > 0 && now - lastRun < 60_000L) {
                long wait = (60_000L - (now - lastRun)) / 1000L + 1;
                String message = "刚刚同步过，请 " + wait + " 秒后再试"
                        + "（频繁登录会导致账号被冻结）";
                String[][] skipModules = {
                        {"checkin", "打卡状态"}, {"mail", "校园邮箱"}, {"timetable", "课表与校历"},
                        {"exam", "考试安排"}, {"card", "校园卡余额"},
                        {"lms", "畅课作业"}, {"videos", "课程视频"}, {"library", "图书借阅"}
                };
                for (String[] module : skipModules) {
                    emit(callback, new Step(module[0], module[1], false, "冷却中", message));
                }
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (callback != null) {
                        callback.onFinished(0, total, message);
                    }
                });
                return;
            }

            waitForCasSlot(prefs);
            Step checkin = loginCheckin(prefs);
            if (checkin.ok) {
                ok++;
            }
            emit(callback, checkin);

            waitForCasSlot(prefs);
            Step mail = loginMail(prefs);
            if (mail.ok) {
                ok++;
            }
            emit(callback, mail);

            Step timetable = syncTimetable(prefs);
            if (timetable.ok) {
                ok++;
            }
            emit(callback, timetable);

            Step exam = syncExam(prefs);
            if (exam.ok) {
                ok++;
            }
            emit(callback, exam);

            Step card = syncCard(prefs);
            if (card.ok) {
                ok++;
            }
            emit(callback, card);

            Step lms = syncLms(prefs);
            if (lms.ok) {
                ok++;
            }
            emit(callback, lms);

            Step videos = syncVideos(prefs);
            if (videos.ok) {
                ok++;
            }
            emit(callback, videos);

            Step library = checkLibrary(prefs);
            if (library.ok) {
                ok++;
            }
            emit(callback, library);

            String summary = "一键登录完成：" + ok + "/" + total + " 个模块可用";
            prefs.set("login.lastSummary", summary);
            prefs.set("login.lastRun", String.valueOf(System.currentTimeMillis()));
            if (ok > 0) {
                prefs.set("login.lastSuccess", String.valueOf(System.currentTimeMillis()));
            }
            final int finalOk = ok;
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (callback != null) {
                    callback.onFinished(finalOk, total, summary);
                }
            });
        }, "zn-login-center");
        worker.setDaemon(true);
        worker.start();
    }

    private static void emit(final Callback callback, final Step step) {
        javax.swing.SwingUtilities.invokeLater(() -> {
            if (callback != null) {
                callback.onStep(step);
            }
        });
    }

    // ------------------------------------------------------------------
    // 各模块
    // ------------------------------------------------------------------


    /** 等一个 CAS 登录槽位（同账号两次登录间隔需 15 秒），最多等 25 秒。 */
    private static void waitForCasSlot(DesktopPrefs prefs) {
        String[] account = resolveAccount(prefs);
        if (account == null) {
            return;
        }
        com.csu.dk.core.CasGuard.waitForSlot(account[0], 25_000L);
    }

    private static Step loginCheckin(DesktopPrefs prefs) {
        try {
            String[] account = resolveAccount(prefs);
            if (account == null) {
                return new Step("checkin", "打卡状态", false, "需账号", "请先在打卡页添加账号并保存密码");
            }
            if (!com.csu.dk.core.CasGuard.canAttempt(account[0])) {
                return new Step("checkin", "打卡状态", false, "跳过",
                        com.csu.dk.core.CasGuard.cooldownMessage(account[0]));
            }
            com.csu.dk.core.HttpSession session = new com.csu.dk.core.HttpSession();
            com.csu.dk.core.ZhxgClient client = new com.csu.dk.core.ZhxgClient(session);
            JSONObject state = new JSONObject();
            String saved = prefs.getSecret("checkin.state." + account[0]);
            if (saved != null && !saved.trim().isEmpty()) {
                try {
                    state = new JSONObject(saved);
                } catch (Exception ignored) {
                }
            }
            com.csu.dk.core.Buildings buildings =
                    new com.csu.dk.core.Buildings(CheckinService.buildingsJson());
            com.csu.dk.core.Checkin.Result result = com.csu.dk.core.Checkin.run(
                    account[0], account[1], state, true, 0.0, client, () -> account[1], buildings);
            prefs.setSecret("checkin.state." + account[0], result.state.toString());
            String message = result.outcome == null ? "无结果" : result.outcome.message;
            boolean normalWindow = message != null && (message.contains("未到打卡时间")
                    || message.contains("不在打卡时间") || message.contains("已打卡"));
            boolean ok = (result.outcome != null && ("ok".equals(result.outcome.status)
                    || "skipped".equals(result.outcome.status))) || normalWindow;
            if (ok) {
                prefs.set("checkin.lastStatus", normalWindow && !message.contains("已打卡")
                        ? "未到打卡时间" : message);
                prefs.set("checkin.lastTime", new java.text.SimpleDateFormat(
                        "MM-dd HH:mm", java.util.Locale.CHINA).format(new java.util.Date()));
            }
            return new Step("checkin", "打卡状态", ok,
                    ok ? (normalWindow && !message.contains("已打卡") ? "已连接" : "已获取") : "失败",
                    message);
        } catch (Throwable error) {
            return new Step("checkin", "打卡状态", false, "失败", CheckinService.describe(error));
        }
    }

    private static Step loginMail(DesktopPrefs prefs) {
        try {
            String[] account = resolveAccount(prefs);
            if (account == null) {
                return new Step("mail", "校园邮箱", false, "需账号", "请先保存打卡账号与密码");
            }
            if (!com.csu.dk.core.CasGuard.canAttempt(account[0])) {
                return new Step("mail", "校园邮箱", false, "跳过",
                        com.csu.dk.core.CasGuard.cooldownMessage(account[0]));
            }
            // 先试已保存的邮箱会话，能用就不触发 CAS（减少登录次数，避免封号）
            String cachedCookie = prefs.getSecret("mail.cookie");
            if (cachedCookie != null && !cachedCookie.isEmpty()) {
                try {
                    com.csu.dk.mail.MailClient cachedClient = new com.csu.dk.mail.MailClient(
                            new com.csu.dk.core.HttpSession(), cachedCookie);
                    if (com.csu.dk.mail.MailParser.isOk(cachedClient.fetchFolders())) {
                        return new Step("mail", "校园邮箱", true, "已登录", "复用已保存会话");
                    }
                } catch (Exception ignored) {
                }
            }
            String sid = com.csu.dk.mail.MailAutoLogin.login(account[0], account[1]);
            if (sid == null || sid.isEmpty()) {
                return new Step("mail", "校园邮箱", false, "失败",
                        com.csu.dk.mail.MailAutoLogin.lastError());
            }
            String cookie = com.csu.dk.mail.MailAutoLogin.cookieFromSid(sid);
            prefs.setSecret("mail.cookie", cookie);
            String detail = "会话已保存";
            try {
                com.csu.dk.mail.MailClient client = new com.csu.dk.mail.MailClient(
                        new com.csu.dk.core.HttpSession(), cookie);
                String foldersJson = client.fetchFolders();
                if (com.csu.dk.mail.MailParser.isOk(foldersJson)) {
                    int unread = 0;
                    int total = 0;
                    for (com.csu.dk.mail.MailParser.Folder folder
                            : com.csu.dk.mail.MailParser.parseFolders(foldersJson)) {
                        if ("收件箱".equals(folder.name)) {
                            unread = folder.unreadCount;
                            total = folder.messageCount;
                        }
                    }
                    detail = "未读 " + unread + " / 共 " + total + " 封";
                }
            } catch (Exception ignored) {
            }
            return new Step("mail", "校园邮箱", true, "已登录", detail);
        } catch (Throwable error) {
            return new Step("mail", "校园邮箱", false, "失败", CheckinService.describe(error));
        }
    }

    /** 课表与校历：已有课表则直接就绪；未导入时用已保存教务会话或信息门户自动导入。 */
    private static Step syncTimetable(DesktopPrefs prefs) {
        try {
            String raw = prefs.timetable();
            int count = 0;
            if (raw != null && !raw.trim().isEmpty()) {
                count = new org.json.JSONArray(raw).length();
            }
            if (count > 0 && prefs.firstMondayMillis() > 0) {
                return new Step("timetable", "课表与校历", true, "已就绪", count + " 门课程已保存");
            }
            String cookie = prefs.getSecret("jwgl.cookie");
            if (cookie == null || cookie.trim().isEmpty()) {
                String[] account = resolveAccount(prefs);
                if (account != null && com.csu.dk.core.CasGuard.canAttempt(account[0])) {
                    waitForCasSlot(prefs);
                    com.csu.dk.jwgl.JwglPortalLogin.Result login =
                            com.csu.dk.jwgl.JwglPortalLogin.login(account[0], account[1]);
                    if (login != null && login.ok()) {
                        cookie = login.cookie;
                        prefs.setSecret("jwgl.cookie", cookie);
                    }
                }
            }
            if (cookie == null || cookie.trim().isEmpty()) {
                return count > 0
                        ? new Step("timetable", "课表与校历", true, "已就绪", count + " 门课程已保存")
                        : new Step("timetable", "课表与校历", false, "需导入", "请在课表页点「导入课表」");
            }
            String term = prefs.get("jwgl.term", com.csu.dk.exam.ExamClient.defaultTerm());
            com.csu.dk.jwgl.JwglClient client = new com.csu.dk.jwgl.JwglClient(new com.csu.dk.core.HttpSession());
            if (count == 0) {
                String kbJson = client.fetchKbWithCookieHeader(cookie, term);
                com.csu.dk.schedule.JwglKbParser.Result parsed = com.csu.dk.schedule.JwglKbParser.parse(kbJson);
                if (parsed != null && !parsed.courses.isEmpty()) {
                    org.json.JSONArray arr = new org.json.JSONArray();
                    for (com.csu.dk.schedule.Course c : parsed.courses) {
                        arr.put(c.toJson());
                    }
                    prefs.setTimetable(arr.toString());
                    count = parsed.courses.size();
                }
            }
            if (prefs.firstMondayMillis() <= 0) {
                try {
                    String cal = client.fetchCalendar(cookie, term);
                    long fm = com.csu.dk.schedule.JwglKbParser.parseFirstMonday(cal);
                    if (fm > 0) {
                        prefs.setFirstMondayMillis(fm);
                    }
                } catch (Exception ignored) {
                }
            }
            if (count > 0) {
                return new Step("timetable", "课表与校历", true, "已同步", count + " 门课程已就绪");
            }
            return new Step("timetable", "课表与校历", false, "需导入", "请在课表页点「导入课表」");
        } catch (Throwable error) {
            return new Step("timetable", "课表与校历", false, "异常", CheckinService.describe(error));
        }
    }

    /** 考试安排：复用教务 Cookie 同步本学期考试。 */
    private static Step syncExam(DesktopPrefs prefs) {
        try {
            String cookie = prefs.getSecret("jwgl.cookie");
            ExamStore store = new ExamStore(prefs);
            if (cookie == null || cookie.trim().isEmpty()) {
                int cached = store.upcoming().size();
                return cached > 0
                        ? new Step("exam", "考试安排", true, "缓存可用", "已有 " + cached + " 场待考")
                        : new Step("exam", "考试安排", false, "需教务会话", "导入一次课表后即可自动同步");
            }
            String term = store.term();
            com.csu.dk.exam.ExamParser.Result res = com.csu.dk.exam.ExamClient.fetch(cookie, term);
            store.save(res.exams, term);
            return new Step("exam", "考试安排", true, "已同步", res.exams.size() + " 场考试（" + term + "）");
        } catch (Throwable error) {
            int cached = new ExamStore(prefs).upcoming().size();
            if (cached > 0) {
                return new Step("exam", "考试安排", true, "缓存可用", "已有 " + cached + " 场待考");
            }
            return new Step("exam", "考试安排", false, "跳过", CheckinService.describe(error));
        }
    }

    /** 校园卡余额：先用已保存令牌查询，失效时自动走统一认证刷新令牌再查。 */
    private static Step syncCard(DesktopPrefs prefs) {
        try {
            String token = prefs.getSecret("card.token");
            com.csu.dk.ecard.EcardParser.CardInfo info = queryCardInfo(token);
            if (info == null || !info.ok) {
                String[] account = resolveAccount(prefs);
                if (account != null && com.csu.dk.core.CasGuard.canAttempt(account[0])) {
                    waitForCasSlot(prefs);
                    String fresh = com.csu.dk.ecard.EcardAutoLogin.login(account[0], account[1]);
                    if (fresh != null && !fresh.isEmpty()) {
                        prefs.setSecret("card.token", fresh);
                        info = queryCardInfo(fresh);
                    }
                }
            }
            if (info != null && info.ok) {
                String bal = info.balanceYuan();
                String nowStr = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                        .format(new java.util.Date());
                prefs.set("card.balance", bal);
                prefs.set("card.updated", nowStr);
                return new Step("card", "校园卡余额", true, "已刷新", "余额 ¥" + bal);
            }
            String cachedBal = prefs.get("card.balance", "");
            if (!cachedBal.isEmpty()) {
                return new Step("card", "校园卡余额", true, "缓存可用", "上次余额 ¥" + cachedBal);
            }
            return new Step("card", "校园卡余额", false, "需登录", "可在校园卡页一键登录或粘贴令牌");
        } catch (Throwable error) {
            return new Step("card", "校园卡余额", false, "失败", CheckinService.describe(error));
        }
    }

    private static com.csu.dk.ecard.EcardParser.CardInfo queryCardInfo(String token) {
        if (token == null || token.trim().isEmpty()) {
            return null;
        }
        try {
            String json = new com.csu.dk.ecard.EcardClient(new com.csu.dk.core.HttpSession())
                    .fetchCurrentCard(token);
            return com.csu.dk.ecard.EcardParser.parse(json);
        } catch (Exception ignored) {
            return null;
        }
    }

    /** 畅课作业：用统一身份认证自动登录并同步待办（不再只是检查本地 Cookie）。 */
    private static Step syncLms(DesktopPrefs prefs) {
        try {
            String[] account = resolveAccount(prefs);
            if (account == null) {
                LmsTodoStore store = new LmsTodoStore(prefs);
                if (store.pendingCount() > 0) {
                    return new Step("lms", "畅课作业", true, "已就绪",
                            "已有 " + store.pendingCount() + " 项待办（缓存）");
                }
                return new Step("lms", "畅课作业", false, "需账号",
                        "请先在打卡页添加账号并保存密码");
            }
            LmsTodoStore store = new LmsTodoStore(prefs);
            String lmsCookie = prefs.getSecret("lms.cookie");
            LmsTodoStore.SyncResult result = (lmsCookie == null || lmsCookie.isEmpty())
                    ? new LmsTodoStore.SyncResult(false, 0, "还没有畅课会话")
                    : store.fetchWithCookie(lmsCookie);
            if (!result.ok && com.csu.dk.core.CasGuard.canAttempt(account[0])) {
                waitForCasSlot(prefs);
                result = store.sync(account[0], account[1]);
            }
            if (result.ok) {
                return new Step("lms", "畅课作业", true, "已同步", result.message);
            }
            if (store.pendingCount() > 0) {
                return new Step("lms", "畅课作业", true, "缓存可用",
                        result.message + "；显示上次缓存的 " + store.pendingCount() + " 项");
            }
            return new Step("lms", "畅课作业", false, "需登录",
                    result.message + "（如触发验证码可在畅课页点「浏览器登录」）");
        } catch (Throwable error) {
            return new Step("lms", "畅课作业", false, "异常", CheckinService.describe(error));
        }
    }


    /** 课程视频：通过统一身份认证自动登录智学中南并拉取本学期录播。 */
    private static Step syncVideos(DesktopPrefs prefs) {
        try {
            String[] account = resolveAccount(prefs);
            if (account == null) {
                return new Step("videos", "课程视频", false, "需账号",
                        "请先在打卡页添加账号并保存密码");
            }
            if (!com.csu.dk.core.CasGuard.canAttempt(account[0])) {
                int cached = CourseVideoClient.fromJsonArray(prefs.get(CourseVideoClient.KEY_LIST, "")).size();
                if (cached > 0) {
                    return new Step("videos", "课程视频", true, "缓存可用",
                            "已有 " + cached + " 门本学期课程录播");
                }
                return new Step("videos", "课程视频", false, "冷却中", "统一身份认证频控保护中，稍后自动同步");
            }
            waitForCasSlot(prefs);
            CourseVideoClient.SyncResult res = CourseVideoClient.syncWithAutoLogin(prefs, account[0], account[1]);
            javax.swing.SwingUtilities.invokeLater(DesktopApp::refreshCourseVideos);
            return new Step("videos", "课程视频", true, "已同步", res.note);
        } catch (Throwable error) {
            int cached = CourseVideoClient.fromJsonArray(prefs.get(CourseVideoClient.KEY_LIST, "")).size();
            if (cached > 0) {
                return new Step("videos", "课程视频", true, "缓存可用",
                        "同步异常，已保留 " + cached + " 门课程缓存");
            }
            return new Step("videos", "课程视频", false, "异常", CheckinService.describe(error));
        }
    }

    private static Step checkLibrary(DesktopPrefs prefs) {
        String auth = prefs.getSecret("library.auth");
        if (auth != null && !auth.isEmpty()) {
            return new Step("library", "图书借阅", true, "已绑定", "借阅凭据已保存");
        }
        return new Step("library", "图书借阅", false, "需绑定",
                "图书馆为独立账号体系，请在借阅页绑定一次");
    }

    /** 取第一个启用且保存了密码的账号。 */
    static String[] resolveAccount(DesktopPrefs prefs) {
        List<String> accounts = prefs.accounts();
        for (String name : accounts) {
            if (!prefs.enabled(name)) {
                continue;
            }
            String password = prefs.password(name);
            if (password != null && !password.isEmpty()) {
                return new String[]{name, password};
            }
        }
        for (String name : accounts) {
            String password = prefs.password(name);
            if (password != null && !password.isEmpty()) {
                return new String[]{name, password};
            }
        }
        return null;
    }

    /** 安全解析 long。 */
    private static long parseLongSafe(String text) {
        try {
            return Long.parseLong(text == null ? "0" : text.trim());
        } catch (Exception error) {
            return 0L;
        }
    }
}
