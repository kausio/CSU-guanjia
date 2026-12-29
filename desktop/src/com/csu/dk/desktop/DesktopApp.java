package com.csu.dk.desktop;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 中南管家 · 电脑版 v4.0.0 —— 应用入口。 */
public final class DesktopApp {

    /** 版本号（新增「课程视频」模块：对接 bkwsfw.csu.edu.cn/portal/user-center 获取本学期课程录播并一键观看）。 */
    public static final String VERSION = "5.1.0";

    private static DesktopPrefs sharedPrefs;
    private static JFrame frame;
    private static Shell shell;
    private static final Map<String, JComponent> PAGES = new LinkedHashMap<>();

    private DesktopApp() {
    }

    static DesktopPrefs sharedPrefs() {
        return sharedPrefs;
    }

    public static void main(String[] args) {
        if (Theme.IS_MAC) {
            System.setProperty("apple.laf.useScreenMenuBar", "true");
            System.setProperty("apple.awt.application.name", "中南管家");
            System.setProperty("apple.awt.application.appearance", "system");
        }
        try {
            javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        if (args.length > 0 && "--killcheck".equals(args[0])) {
            killCheck();
            return;
        }

        if (args.length > 0 && "--selftest".equals(args[0])) {
            selfTest();
            return;
        }
        if (args.length > 0 && "--uicheck".equals(args[0])) {
            uiCheck();
            return;
        }
        if (args.length > 0 && "--logcheck".equals(args[0])) {
            logCheck();
            return;
        }
        if (args.length > 0 && "--uishots".equals(args[0])) {
            uiShots();
            return;
        }
        if (args.length > 0 && "--sizecheck".equals(args[0])) {
            sizeCheck();
            return;
        }
        if (args.length > 0 && "--browsercheck".equals(args[0])) {
            browserCheck();
            return;
        }
        if (args.length > 0 && "--timetablecheck".equals(args[0])) {
            timetableCheck();
            return;
        }
        if (args.length > 0 && "--mobilecheck".equals(args[0])) {
            mobileCheck();
            return;
        }
        // 单实例保护：已有实例运行时直接唤醒原窗口并退出，避免出现多个窗口和托盘图标
        if (!SingleInstance.acquire()) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try {
        // 远程停用开关：命中就提示并退出（所有装了电脑版的机器都不可用）
        if (enforceRemoteKill()) {
            return;
        }
                buildFrame();
            } catch (Throwable error) {
                error.printStackTrace();
                javax.swing.JOptionPane.showMessageDialog(null,
                        "启动失败：" + Ui.describe(error), "中南管家",
                        javax.swing.JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    // ------------------------------------------------------------------
    // 主窗口
    // ------------------------------------------------------------------

    private static void buildFrame() {
        // 登录保护状态持久化（防止重复尝试把学校账号试到冻结）
        try {
            com.csu.dk.core.LoginGuard.setStore(new DesktopLoginGuardStore(sharedPrefs));
        } catch (Throwable ignored) {
        }
        sharedPrefs = new DesktopPrefs();
        com.csu.dk.core.LoginGuard.setStore(sharedPrefs);
        Theme.init(sharedPrefs);
        applyGlobalDefaults();

        frame = new JFrame("中南管家 · 电脑版 " + VERSION);
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(1120, 720));
        frame.setSize(1440, 900);
        applyWindowIcon(frame);

        shell = new Shell(frame, sharedPrefs);
        registerPages(shell);

        frame.setContentPane(shell);
        restoreBounds(frame);
        frame.setVisible(true);
        shell.show(sharedPrefs.uiStartPage());
        TraySupport.install(frame, shell, sharedPrefs);
        SingleInstance.setOnShowRequest(() -> TraySupport.restoreWindow(frame));
        ReminderService.start(sharedPrefs);
        MobileWebServer.initAndMaybeStart(sharedPrefs);
        checkUpdateOnStartup();

        frame.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent event) {
                saveBounds(frame);
                if (sharedPrefs.uiMinimizeToTray() && java.awt.SystemTray.isSupported()) {
                    TraySupport.hideToTray(frame);
                } else {
                    TraySupport.dispose();
                    System.exit(0);
                }
            }
        });
    }

    private static void applyGlobalDefaults() {
        // 主题字体：确保中文可显示（Consolas 等不含 CJK 的字体一律不用）
        java.util.Enumeration<Object> keys = javax.swing.UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object key = keys.nextElement();
            Object value = javax.swing.UIManager.get(key);
            if (value instanceof javax.swing.plaf.FontUIResource) {
                java.awt.Font current = (java.awt.Font) value;
                if (!Ui.canDisplayChinese(current)) {
                    javax.swing.UIManager.put(key,
                            new javax.swing.plaf.FontUIResource(Ui.font(current.getSize(), false)));
                }
            }
        }
        javax.swing.UIManager.put("ToolTip.font", Ui.font(12, false));
        javax.swing.UIManager.put("OptionPane.messageFont", Ui.font(13, false));
        javax.swing.UIManager.put("OptionPane.buttonFont", Ui.font(13, false));
        javax.swing.UIManager.put("Label.font", Ui.font(13, false));
        javax.swing.UIManager.put("Button.font", Ui.font(13, false));
        javax.swing.UIManager.put("CheckBox.font", Ui.font(13, false));
        javax.swing.UIManager.put("ComboBox.font", Ui.font(13, false));
        javax.swing.UIManager.put("TextField.font", Ui.font(13, false));
        javax.swing.UIManager.put("TextArea.font", Ui.font(13, false));
    }

    /** 每次启动异步检查更新：有新版立即弹窗提示，并支持一键直接下载替换重启。 */
    private static void checkUpdateOnStartup() {
        sharedPrefs.set("update.lastCheck", String.valueOf(System.currentTimeMillis()));
        UpdateManager.check(sharedPrefs, (info, error) -> {
            if (info == null || frame == null) {
                return;
            }
            String skipped = sharedPrefs.get("update.skip", "");
            if (skipped.equals(info.version)) {
                return;
            }
            StringBuilder message = new StringBuilder();
            message.append("发现新版本 ").append(info.version)
                    .append("（当前 ").append(VERSION).append("）\n\n");
            if (!info.notes.isEmpty()) {
                message.append(info.notes).append("\n\n");
            }
            message.append("点击「立即更新」将自动下载新版本、替换程序并重启，本地数据与配置全部保留。");
            Object[] options = {"立即更新", "稍后提醒", "跳过此版本"};
            int choice = javax.swing.JOptionPane.showOptionDialog(frame, message.toString(),
                    "发现新版本 " + info.version, javax.swing.JOptionPane.DEFAULT_OPTION,
                    javax.swing.JOptionPane.INFORMATION_MESSAGE, null, options, options[0]);
            if (choice == 2) {
                sharedPrefs.set("update.skip", info.version);
                return;
            }
            if (choice == 0) {
                downloadAndApplyUpdate(info);
            }
        });
    }

    /** 弹窗内直接下载新版本并自动替换重启（不再跳转设置页）。 */
    static void downloadAndApplyUpdate(final UpdateManager.Info info) {
        final javax.swing.JDialog dialog = new javax.swing.JDialog(frame, "正在下载更新 " + info.version, true);
        final javax.swing.JLabel label = new javax.swing.JLabel("0%");
        label.setFont(Ui.font(15, true));
        label.setForeground(Theme.BRAND);
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(BorderFactory.createEmptyBorder(20, 24, 18, 24));
        panel.add(new javax.swing.JLabel("正在下载中南管家 " + info.version + "，请稍候…"), BorderLayout.NORTH);
        panel.add(label, BorderLayout.CENTER);
        dialog.setContentPane(panel);
        dialog.setSize(380, 140);
        dialog.setLocationRelativeTo(frame);

        Thread worker = new Thread(() -> {
            try {
                File script = UpdateManager.downloadAndPrepare(sharedPrefs, info,
                        percent -> SwingUtilities.invokeLater(() -> label.setText(percent + "%")));
                SwingUtilities.invokeLater(() -> {
                    dialog.dispose();
                    try {
                        UpdateManager.launchUpdater(script);
                    } catch (Exception error) {
                        javax.swing.JOptionPane.showMessageDialog(frame,
                                "无法启动更新脚本：" + error.getMessage(), "更新失败",
                                javax.swing.JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    TraySupport.dispose();
                    System.exit(0);
                });
            } catch (Exception error) {
                SwingUtilities.invokeLater(() -> {
                    dialog.dispose();
                    javax.swing.JOptionPane.showMessageDialog(frame,
                            "下载失败：\n" + error.getMessage(), "更新失败",
                            javax.swing.JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "zn-startup-update");
        worker.setDaemon(true);
        worker.start();
        dialog.setVisible(true);
    }

    private static void registerPages(Shell shell) {
        DashboardPage dashboard = new DashboardPage(sharedPrefs, shell);
        PAGES.put("dashboard", dashboard);
        shell.register("概览", new Shell.Page("dashboard", "首页", "校园生活一览", Ui.Icon.HOME,
                wrapScrollable("dashboard", dashboard)));

        JPanel timetable = new JPanel(new BorderLayout());
        timetable.setBackground(Theme.BG);
        timetable.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        TimetablePanel timetablePanel = new TimetablePanel(sharedPrefs);
        timetable.add(timetablePanel, BorderLayout.CENTER);
        PAGES.put("timetable", timetablePanel);
        shell.register("学习管理", new Shell.Page("timetable", "课表", "七列周视图 · 彩色卡片",
                Ui.Icon.CALENDAR, timetable));

        MiscPages.HomeworkPage homework = new MiscPages.HomeworkPage(sharedPrefs);
        PAGES.put("homework", homework);
        shell.register("学习管理", new Shell.Page("homework", "作业", "本地待办与截止提醒",
                Ui.Icon.TASK, homework));

        ExamPage exam = new ExamPage(sharedPrefs);
        PAGES.put("exam", exam);
        shell.register("学习管理", new Shell.Page("exam", "考试安排", "教务考试时间、考场与倒计时",
                Ui.Icon.CALENDAR, exam));

        LmsPage lms = new LmsPage(sharedPrefs);
        PAGES.put("lms", lms);
        shell.register("学习管理", new Shell.Page("lms", "畅课与课件", "TronClass 待办作业、课程与课件下载",
                Ui.Icon.BOOK, lms));

        CourseVideoPage videos = new CourseVideoPage(sharedPrefs);
        PAGES.put("videos", videos);
        shell.register("学习管理", new Shell.Page("videos", "课程视频", "智学中南 · 统一身份认证自动登录与本学期课程录播",
                Ui.Icon.INFO, videos));

        LabPage lab = new LabPage(sharedPrefs);
        PAGES.put("lab", lab);
        shell.register("学习管理", new Shell.Page("lab", "大物实验", "实验课表、分项成绩与一键导入课表",
                Ui.Icon.GRID, lab));

        OnlineCoursePages.ChaoxingPage chaoxing = new OnlineCoursePages.ChaoxingPage(sharedPrefs);
        PAGES.put("chaoxing", chaoxing);
        shell.register("学习管理", new Shell.Page("chaoxing", "学习通", "超星课程、章节任务与学习备忘",
                Ui.Icon.TASK, chaoxing));

        OnlineCoursePages.ZhihuishuPage zhihuishu = new OnlineCoursePages.ZhihuishuPage(sharedPrefs);
        PAGES.put("zhihuishu", zhihuishu);
        shell.register("学习管理", new Shell.Page("zhihuishu", "智慧树", "知到在线学堂、AI 课程中心与备忘",
                Ui.Icon.INFO, zhihuishu));

        AiPage ai = new AiPage(sharedPrefs);
        PAGES.put("ai", ai);
        shell.register("学习管理", new Shell.Page("ai", "AI 助手", "结合课表、考试与作业的校园 AI 问答",
                Ui.Icon.USER, ai));

        CampusPages.ClassroomPage classroom = new CampusPages.ClassroomPage(sharedPrefs);
        PAGES.put("classroom", classroom);
        shell.register("学习管理", new Shell.Page("classroom", "空教室", "按楼栋与日期查询空闲教室",
                Ui.Icon.DOOR, classroom));

        CampusPages.LibraryPage library = new CampusPages.LibraryPage(sharedPrefs);
        PAGES.put("library", library);
        shell.register("学习管理", new Shell.Page("library", "图书借阅", "在借与到期提醒",
                Ui.Icon.BOOK, library));

        CheckinPage checkin = new CheckinPage(sharedPrefs);
        PAGES.put("checkin", checkin);
        shell.register("校园生活", new Shell.Page("checkin", "打卡", "统一身份认证一键打卡",
                Ui.Icon.CHECKIN, checkin));

        CampusPages.CardPage card = new CampusPages.CardPage(sharedPrefs);
        PAGES.put("card", card);
        shell.register("校园生活", new Shell.Page("card", "校园卡", "余额查询", Ui.Icon.CARD, card));

        CampusPages.MailPage mail = new CampusPages.MailPage(sharedPrefs);
        PAGES.put("mail", mail);
        shell.register("校园生活", new Shell.Page("mail", "邮箱", "收件箱与正文", Ui.Icon.MAIL, mail));

        ReminderPage reminders = new ReminderPage(sharedPrefs);
        PAGES.put("reminders", reminders);
        shell.register("校园生活", new Shell.Page("reminders", "提醒事项", "课前提醒、考试通知与自定义待办",
                Ui.Icon.BELL, reminders));

        MiscPages.ServicesPage services = new MiscPages.ServicesPage(sharedPrefs);
        PAGES.put("services", services);
        shell.register("校园生活", new Shell.Page("services", "校园服务", "常用系统一站直达",
                Ui.Icon.GRID, services));

        MiscPages.SettingsPage settings = new MiscPages.SettingsPage(sharedPrefs);
        PAGES.put("settings", settings);
        shell.register("系统", new Shell.Page("settings", "设置", "外观、账号、数据与关于",
                Ui.Icon.SETTINGS, settings));
    }

    /** 切换到课表页时自动定位到本周。 */
    static void focusTimetableCurrentWeek() {
        JComponent tt = PAGES.get("timetable");
        if (tt instanceof TimetablePanel) {
            ((TimetablePanel) tt).focusCurrentWeek();
        }
    }

    /** 切换到课程视频页时自动通过统一身份认证登录并同步。 */
    static void onCourseVideosShown() {
        JComponent v = PAGES.get("videos");
        if (v instanceof CourseVideoPage) {
            ((CourseVideoPage) v).onPageShown();
        }
    }

    /** 一键登录同步完课程视频后刷新页面。 */
    static void refreshCourseVideos() {
        JComponent v = PAGES.get("videos");
        if (v instanceof CourseVideoPage) {
            ((CourseVideoPage) v).render();
        }
    }

    /** 导入大物实验等外部课表后刷新课表与首页。 */
    static void refreshTimetableAndDashboard() {
        JComponent tt = PAGES.get("timetable");
        if (tt instanceof TimetablePanel) {
            ((TimetablePanel) tt).reloadFromPrefs();
        }
        JComponent dash = PAGES.get("dashboard");
        if (dash instanceof DashboardPage) {
            ((DashboardPage) dash).refresh();
        }
    }

    /** 一键退出登录后刷新主壳与各核心页面状态。 */
    static void refreshAllAfterLogout() {
        if (shell != null) {
            shell.refreshUser();
        }
        JComponent dash = PAGES.get("dashboard");
        if (dash instanceof DashboardPage) {
            ((DashboardPage) dash).refresh();
        }
        JComponent exam = PAGES.get("exam");
        if (exam instanceof ExamPage) {
            ((ExamPage) exam).render();
        }
        JComponent lms = PAGES.get("lms");
        if (lms instanceof LmsPage) {
            ((LmsPage) lms).render();
        }
        JComponent lab = PAGES.get("lab");
        if (lab instanceof LabPage) {
            ((LabPage) lab).render();
        }
        JComponent chaoxing = PAGES.get("chaoxing");
        if (chaoxing instanceof OnlineCoursePages.ChaoxingPage) {
            ((OnlineCoursePages.ChaoxingPage) chaoxing).refresh();
        }
        JComponent zhihuishu = PAGES.get("zhihuishu");
        if (zhihuishu instanceof OnlineCoursePages.ZhihuishuPage) {
            ((OnlineCoursePages.ZhihuishuPage) zhihuishu).refresh();
        }
        JComponent reminders = PAGES.get("reminders");
        if (reminders instanceof ReminderPage) {
            ((ReminderPage) reminders).render();
        }
        JComponent tt = PAGES.get("timetable");
        if (tt instanceof TimetablePanel) {
            ((TimetablePanel) tt).reloadFromPrefs();
        }
    }

    private static JComponent wrapScrollable(String id, JComponent page) {
        javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(page);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getViewport().setOpaque(false);
        scroll.getViewport().setScrollMode(javax.swing.JViewport.SIMPLE_SCROLL_MODE);
        scroll.setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        Ui.styleScrollBar(scroll.getVerticalScrollBar());
        return scroll;
    }

    private static void applyWindowIcon(JFrame window) {
        try {
            java.net.URL url = DesktopApp.class.getResource("/icon.png");
            if (url != null) {
                window.setIconImage(javax.swing.ImageIcon.class.cast(null) == null
                        ? javax.imageio.ImageIO.read(url) : null);
            }
        } catch (Exception ignored) {
        }
    }

    private static void restoreBounds(JFrame window) {
        String raw = sharedPrefs.get("ui.bounds", "");
        if (raw != null && raw.matches("\\d+,\\d+,\\d+,\\d+")) {
            String[] parts = raw.split(",");
            window.setBounds(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    Math.max(1120, Integer.parseInt(parts[2])),
                    Math.max(720, Integer.parseInt(parts[3])));
        } else {
            window.setLocationRelativeTo(null);
        }
    }

    private static void saveBounds(JFrame window) {
        sharedPrefs.set("ui.bounds", window.getX() + "," + window.getY() + ","
                + window.getWidth() + "," + window.getHeight());
    }

    /** 日志面板中文显示自检：字体覆盖 + 真实渲染 + 截图。 */
    private static void logCheck() {
        int failed = 0;
        try {
            sharedPrefs = new DesktopPrefs();
            Theme.init(sharedPrefs);
            applyGlobalDefaults();

            java.awt.Font mono = Ui.mono(12);
            java.awt.Font logFont = Ui.logFont(12);
            boolean monoOk = Ui.canDisplayChinese(mono);
            boolean logOk = Ui.canDisplayChinese(logFont);
            System.out.println((monoOk ? "PASS" : "FAIL") + " 等宽字体可显示中文："
                    + mono.getFamily() + " (" + mono.getName() + ")");
            System.out.println((logOk ? "PASS" : "FAIL") + " 日志字体可显示中文："
                    + logFont.getFamily());
            if (!monoOk || !logOk) {
                failed++;
            }

            javax.swing.JFrame frame = new javax.swing.JFrame("日志自检");
            javax.swing.JTextArea area = Ui.logArea();
            area.append("[21:07:37] SUCCESS  092****08 → 今日已打卡（2026-12-04 21:07:37）\n");
            area.append("[21:13:35] INFO  查询状态：1 个账号\n");
            area.append("[22:31:29] ERROR  业务接口返回异常：请求被网关拒绝\n");
            area.append("[22:31:30] WARN  定时打卡：明日 21:05 重试\n");
            area.append("[22:32:01] INFO  中文标点测试：，。！？（）【】——…\n");
            javax.swing.JPanel panel = new javax.swing.JPanel(new java.awt.BorderLayout());
            panel.setBackground(Theme.BG);
            panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(16, 16, 16, 16));
            panel.add(area, java.awt.BorderLayout.CENTER);
            frame.setContentPane(panel);
            frame.setSize(760, 260);
            frame.setVisible(true);
            frame.validate();

            java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(
                    panel.getWidth(), panel.getHeight(),
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = image.createGraphics();
            panel.paint(g);
            g.dispose();
            File dir = new File(System.getProperty("zhongnan.shots", "docs/screenshots"));
            if (!dir.isDirectory()) {
                dir.mkdirs();
            }
            File file = new File(dir, "desktop_log_chinese.png");
            javax.imageio.ImageIO.write(image, "png", file);
            System.out.println("截图: " + file.getAbsolutePath());

            // 像素校验：日志区必须有明显的中文墨迹（非纯背景）
            int ink = 0;
            for (int x = 16; x < image.getWidth() - 16; x += 3) {
                for (int y = 16; y < image.getHeight() - 16; y += 3) {
                    int rgb = image.getRGB(x, y) & 0xFFFFFF;
                    int brightness = ((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF);
                    if (brightness < 480) {
                        ink++;
                    }
                }
            }
            System.out.println((ink > 200 ? "PASS" : "FAIL") + " 日志渲染墨迹点数=" + ink);
            if (ink <= 200) {
                failed++;
            }
            frame.dispose();
        } catch (Throwable error) {
            failed++;
            System.out.println("FAIL 日志自检异常 -> " + error);
            error.printStackTrace();
        }
        System.out.println(failed == 0 ? "LOG CHECK OK" : "LOG CHECK FAILED(" + failed + ")");
        System.exit(failed == 0 ? 0 : 1);
    }

    /** 非交互自检：配置、主题、页面构建全部就绪后立即退出（供打包脚本调用）。 */
    /** 远程停用检查：返回 true 表示已被停用（应直接退出）。 */
    private static boolean enforceRemoteKill() {
        try {
            DesktopPrefs prefs = new DesktopPrefs();
            RemoteKill.State state = RemoteKill.fresh(prefs) ? RemoteKill.cached(prefs) : RemoteKill.check(prefs);
            if (!state.disabled) {
                return false;
            }
            String message = state.message == null || state.message.trim().isEmpty()
                    ? "本软件已被管理员停用，所有功能暂不可用。" : state.message;
            javax.swing.JOptionPane.showMessageDialog(null,
                    message + "\n\n如需恢复，请联系管理员重新开启。",
                    "服务已停止", javax.swing.JOptionPane.WARNING_MESSAGE);
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    /** 仅检查远程开关并打印结果（供打包/排障用）。 */
    private static void killCheck() {
        DesktopPrefs prefs = new DesktopPrefs();
        RemoteKill.State state = RemoteKill.check(prefs);
        System.out.println("KILL CHECK: disabled=" + state.disabled + " message=" + state.message);
        System.exit(0);
    }

    private static void selfTest() {
        int failed = 0;
        try {
            sharedPrefs = new DesktopPrefs();
            Theme.init(sharedPrefs);
            System.out.println("PASS 配置加载：" + sharedPrefs.accounts().size() + " 个账号");
        } catch (Throwable error) {
            failed++;
            System.out.println("FAIL 配置加载 -> " + Ui.describe(error));
        }
        for (Theme.Mode mode : Theme.Mode.values()) {
            try {
                Theme.setMode(mode);
            } catch (Throwable error) {
                failed++;
                System.out.println("FAIL 主题切换 " + mode + " -> " + Ui.describe(error));
            }
        }
        Theme.setMode(Theme.Mode.LIGHT);
        try {
            JFrame window = new JFrame("selftest");
            Shell testShell = new Shell(window, sharedPrefs);
            registerPages(testShell);
            window.setContentPane(testShell);
            window.setSize(1440, 900);
            window.validate();
            int pages = PAGES.size();
            window.dispose();
            System.out.println("PASS 页面构建：" + pages + " 个");
            if (pages < 10) {
                failed++;
                System.out.println("FAIL 页面数量不足");
            }
        } catch (Throwable error) {
            failed++;
            System.out.println("FAIL 页面构建 -> " + Ui.describe(error));
        }
        System.out.println(failed == 0 ? "SELF TEST OK" : "SELF TEST FAILED(" + failed + ")");
        System.exit(failed == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------
    // 自检：页面构建
    // ------------------------------------------------------------------

    private static void uiCheck() {
        try {
            sharedPrefs = new DesktopPrefs();
            Theme.init(sharedPrefs);
            JFrame window = new JFrame("uicheck");
            Shell testShell = new Shell(window, sharedPrefs);
            registerPages(testShell);
            window.setContentPane(testShell);
            window.setSize(1440, 900);
            window.setVisible(true);
            int failed = 0;
            for (String id : PAGES.keySet()) {
                try {
                    testShell.show(id);
                    window.validate();
                    window.repaint();
                } catch (Throwable error) {
                    failed++;
                    System.out.println("FAIL 页面渲染异常 " + id + " -> " + Ui.describe(error));
                }
            }
            System.out.println("PASS 主窗口构建成功（" + PAGES.size() + " 个页面）");
            System.out.println(failed == 0 ? "UI CHECK OK" : "UI CHECK FAILED(" + failed + ")");
            window.dispose();
            System.exit(failed == 0 ? 0 : 1);
        } catch (Throwable error) {
            error.printStackTrace();
            System.exit(1);
        }
    }

    // ------------------------------------------------------------------
    // 自检：页面截图（浅色 + 深色）
    // ------------------------------------------------------------------

    /** 多分辨率响应式与零横向溢出自检（1280x720 ~ 2048x1266），并输出真实渲染截图。 */
    private static void sizeCheck() {
        int failed = 0;
        try {
            sharedPrefs = new DesktopPrefs();
            Theme.init(sharedPrefs);
            applyGlobalDefaults();
            File dir = new File(System.getProperty("zhongnan.shots", "docs/screenshots/sizes"));
            if (!dir.isDirectory()) {
                dir.mkdirs();
            }
            JFrame window = new JFrame("sizecheck");
            Shell testShell = new Shell(window, sharedPrefs);
            registerPages(testShell);
            window.setContentPane(testShell);
            Theme.setMode(Theme.Mode.LIGHT);
            testShell.show("dashboard");

            int[][] sizes = {
                    {1280, 720},
                    {1366, 768},
                    {1440, 900},
                    {1920, 1080},
                    {2048, 1266}
            };
            window.setVisible(true);
            for (int[] sz : sizes) {
                window.setSize(sz[0], sz[1]);
                window.validate();
                Thread.sleep(160L);
                java.awt.Container cp = window.getContentPane();
                int cw = cp.getWidth();
                int ch = cp.getHeight();
                // 检查首页 DashboardPage 的实际渲染宽度是否严格不超过其父 Viewport
                JComponent dash = PAGES.get("dashboard");
                int dashW = dash == null ? 0 : dash.getWidth();
                int vpW = (dash != null && dash.getParent() != null) ? dash.getParent().getWidth() : cw;
                boolean overflow = dashW > vpW + 2;
                System.out.println((overflow ? "FAIL" : "PASS") + " " + sz[0] + "x" + sz[1]
                        + " content=" + cw + "x" + ch + " dashW=" + dashW + " vpW=" + vpW);
                if (overflow) {
                    failed++;
                }
                BufferedImage img = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = img.createGraphics();
                cp.paint(g);
                g.dispose();
                File out = new File(dir, "dashboard-" + sz[0] + "x" + sz[1] + ".png");
                javax.imageio.ImageIO.write(img, "png", out);
            }
            window.dispose();
        } catch (Throwable error) {
            failed++;
            error.printStackTrace();
        }
        System.out.println(failed == 0 ? "SIZE CHECK OK" : "SIZE CHECK FAILED(" + failed + ")");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static void uiShots() {
        try {
            sharedPrefs = new DesktopPrefs();
            Theme.init(sharedPrefs);
            File dir = new File(System.getProperty("zhongnan.shots", "docs/screenshots/v4"));
            if (!dir.isDirectory() && !dir.mkdirs()) {
                dir = new File(System.getProperty("java.io.tmpdir"), "zn-shots-v4");
                dir.mkdirs();
            }
            JFrame window = new JFrame("uishots");
            Shell shotShell = new Shell(window, sharedPrefs);
            registerPages(shotShell);
            window.setContentPane(shotShell);
            window.setSize(1440, 900);
            window.setVisible(true);
            window.validate();

            Theme.setMode(Theme.Mode.LIGHT);
            captureAll(shotShell, window, dir, "light");
            Theme.setMode(Theme.Mode.DARK);
            captureAll(shotShell, window, dir, "dark");
            Theme.setMode(Theme.Mode.LIGHT);

            System.out.println("UISHOTS OK -> " + dir.getAbsolutePath());
            window.dispose();
            System.exit(0);
        } catch (Throwable error) {
            error.printStackTrace();
            System.exit(1);
        }
    }

    private static void captureAll(Shell shotShell, JFrame window, File dir, String suffix) {
        for (String id : PAGES.keySet()) {
            try {
                shotShell.show(id);
                window.validate();
                Thread.sleep(180L);
                BufferedImage image = new BufferedImage(window.getContentPane().getWidth(),
                        window.getContentPane().getHeight(), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = image.createGraphics();
                window.getContentPane().paint(g);
                g.dispose();
                File file = new File(dir, id + "-" + suffix + ".png");
                javax.imageio.ImageIO.write(image, "png", file);
                System.out.println("截图: " + file.getName() + " ("
                        + image.getWidth() + "x" + image.getHeight() + ")");
            } catch (Throwable error) {
                System.out.println("FAIL 截图 " + id + " -> " + Ui.describe(error));
            }
        }
    }

    // ------------------------------------------------------------------
    // 自检：浏览器自动获取链路
    // ------------------------------------------------------------------

    private static void browserCheck() {
        int failed = 0;
        try {
            Class.forName("java.net.http.HttpClient");
            System.out.println("PASS java.net.http 模块可用");
        } catch (Throwable error) {
            failed++;
            System.out.println("FAIL java.net.http 模块缺失 -> " + error);
        }
        String browser = BrowserCookieGrabber.findBrowser();
        if (browser.isEmpty()) {
            System.out.println("WARN 未找到 Edge/Chrome");
        } else {
            System.out.println("PASS 浏览器: " + browser);
        }
        System.out.println(failed == 0 ? "BROWSER CHECK OK" : "BROWSER CHECK FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------
    // 自检：课表网格 + 导入面板 + 截图
    // ------------------------------------------------------------------

    private static void timetableCheck() {
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    runTimetableCheck();
                } catch (Throwable error) {
                    error.printStackTrace();
                }
            });
        } catch (Exception error) {
            error.printStackTrace();
            System.exit(1);
        }
    }

    private static void runTimetableCheck() throws Exception {
        File outDir = new File(System.getProperty("zhongnan.shots", "docs/screenshots"));
        if (!outDir.isDirectory() && !outDir.mkdirs()) {
            outDir = new File(System.getProperty("java.io.tmpdir"), "zn-shots");
            outDir.mkdirs();
        }
        sharedPrefs = new DesktopPrefs();
        Theme.init(sharedPrefs);
        sharedPrefs.setFirstMondayMillis(System.currentTimeMillis() - 12L * 7 * 86400000L);

        List<com.csu.dk.schedule.Course> courses = new java.util.ArrayList<>();
        courses.add(course("计算机组成原理", "张伟", "B座503", 1, 1, 2));
        courses.add(course("算法分析与设计", "李娜", "A座201", 2, 3, 4));
        courses.add(course("大学英语（四）", "Emily Chen", "外语楼302", 3, 1, 2));
        courses.add(course("数据结构与算法", "王强", "信息楼418", 2, 5, 6));
        courses.add(course("马克思主义基本原理", "刘洋", "文科楼101", 4, 3, 4));
        courses.add(course("操作系统", "赵敏", "B座207", 5, 5, 7));
        courses.add(course("体育（羽毛球）", "陈刚", "体育馆", 3, 7, 8));
        courses.add(course("机器学习导论", "孙立", "实验楼B301", 4, 9, 10));
        courses.add(course("编译原理", "周洁", "A座305", 5, 1, 2));
        courses.add(course("软件工程实践", "吴磊", "创新工坊", 6, 5, 7));
        org.json.JSONArray array = new org.json.JSONArray();
        for (com.csu.dk.schedule.Course item : courses) {
            array.put(item.toJson());
        }
        sharedPrefs.setTimetable(array.toString());

        TimetablePanel panel = new TimetablePanel(sharedPrefs);
        JFrame window = new JFrame("课表自检");
        window.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        window.add(panel);
        window.setSize(1440, 900);
        window.setLocation(40, 40);
        window.setVisible(true);
        Thread.sleep(900);

        TimetableGridComponent grid = resolveGrid(panel);
        if (grid == null) {
            System.out.println("FAIL 未找到课表网格");
            System.exit(1);
        }
        java.awt.Point origin = SwingUtilities.convertPoint(grid, 0, 0, panel);
        BufferedImage image = shoot(panel, outDir, "desktop_timetable.png");
        assertTimetablePixels(image, grid, origin.x, origin.y);
        assertImportPanel(panel, sharedPrefs);
        window.dispose();
        System.out.println("TIMETABLE CHECK OK");
        System.exit(0);
    }

    private static com.csu.dk.schedule.Course course(String name, String teacher, String location,
                                                     int day, int start, int end) {
        return new com.csu.dk.schedule.Course(name, teacher, location, day, start, end,
                "", "", new java.util.ArrayList<Integer>(), -1, "");
    }

    private static BufferedImage shoot(JComponent component, File outDir, String fileName)
            throws Exception {
        BufferedImage image = new BufferedImage(component.getWidth(), component.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        component.paint(g);
        g.dispose();
        File file = new File(outDir, fileName);
        javax.imageio.ImageIO.write(image, "png", file);
        System.out.println("截图: " + file.getAbsolutePath());
        return image;
    }

    private static void assertTimetablePixels(BufferedImage image, TimetableGridComponent grid,
                                              int offsetX, int offsetY) {
        int failed = 0;
        List<java.awt.Rectangle> cards = grid.cardBounds();
        System.out.println("PASS 课程卡片数=" + cards.size());
        if (cards.size() < 8) {
            failed++;
            System.out.println("FAIL 卡片数量偏少");
        }
        java.util.Set<Integer> colors = new java.util.HashSet<>();
        for (java.awt.Rectangle rect : cards) {
            int x = offsetX + rect.x + rect.width / 2;
            int y = offsetY + rect.y + rect.height / 2;
            if (x > 0 && y > 0 && x < image.getWidth() && y < image.getHeight()) {
                colors.add(image.getRGB(x, y) & 0xFFFFFF);
            }
        }
        System.out.println((colors.size() >= 6 ? "PASS" : "FAIL") + " 配色种类=" + colors.size());
        if (colors.size() < 6) {
            failed++;
        }
        int bleed = 0;
        for (java.awt.Rectangle rect : cards) {
            int cx = offsetX + rect.x + rect.width / 2;
            int cy = offsetY + rect.y + rect.height / 2;
            if (cx <= 0 || cy <= 0 || cx >= image.getWidth() || cy >= image.getHeight()) {
                continue;
            }
            int cardColor = image.getRGB(cx, cy) & 0xFFFFFF;
            for (int x = offsetX + rect.x + rect.width + 2;
                 x <= Math.min(image.getWidth() - 1, offsetX + rect.x + rect.width + 6); x++) {
                for (int y = offsetY + rect.y + 2;
                     y < offsetY + rect.y + rect.height - 2 && y < image.getHeight(); y += 3) {
                    if ((image.getRGB(x, y) & 0xFFFFFF) == cardColor) {
                        bleed++;
                    }
                }
            }
        }
        System.out.println((bleed == 0 ? "PASS" : "FAIL") + " 卡片外溢像素=" + bleed);
        if (bleed > 0) {
            failed++;
        }
        int rowHeight = grid.rowHeightValue();
        int two = 0;
        int three = 0;
        for (java.awt.Rectangle rect : cards) {
            if (rect.height > rowHeight * 2.4) {
                three++;
            } else if (rect.height > rowHeight * 1.6) {
                two++;
            }
        }
        System.out.println((two >= 1 && three >= 1 ? "PASS" : "FAIL")
                + " 跨节卡片：2节=" + two + "，3节=" + three);
        if (two < 1 || three < 1) {
            failed++;
        }
        System.out.println(failed == 0 ? "TIMETABLE PIXEL CHECK OK" : "TIMETABLE PIXEL CHECK FAILED");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void assertImportPanel(TimetablePanel panel, DesktopPrefs prefs) {
        try {
            java.lang.reflect.Method ensure = TimetablePanel.class
                    .getDeclaredMethod("ensureImportFields");
            ensure.setAccessible(true);
            ensure.invoke(panel);
            java.lang.reflect.Field termField = TimetablePanel.class.getDeclaredField("termField");
            termField.setAccessible(true);
            System.out.println(termField.get(panel) != null
                    ? "PASS 学期输入框就绪" : "FAIL 学期输入框未初始化");

            javax.swing.JDialog dialog = new javax.swing.JDialog((java.awt.Frame) null,
                    "从信息门户登录", false);
            java.lang.reflect.Method build = TimetablePanel.class
                    .getDeclaredMethod("buildPortalLoginPanel", javax.swing.JDialog.class);
            build.setAccessible(true);
            JPanel content = (JPanel) build.invoke(panel, dialog);
            boolean hasLoginButton = containsButton(content, "从信息门户登录");
            System.out.println(hasLoginButton
                    ? "PASS 导入入口只有「从信息门户登录」" : "FAIL 缺少「从信息门户登录」按钮");
            int inputCount = countComponents(content, javax.swing.JTextField.class)
                    + countComponents(content, javax.swing.JPasswordField.class);
            System.out.println(inputCount <= 1
                    ? "PASS 导入界面只有学期输入框（无账号/密码/验证码/Cookie 输入）"
                    : "FAIL 仍残留输入控件：" + inputCount);

            String[] removed = {"accountField", "passwordField", "captchaField", "captchaImage",
                    "casAccountField", "casPasswordField", "importArea"};
            int leftover = 0;
            for (String name : removed) {
                try {
                    TimetablePanel.class.getDeclaredField(name);
                    leftover++;
                    System.out.println("FAIL 仍存在旧控件字段：" + name);
                } catch (NoSuchFieldException expected) {
                }
            }
            System.out.println(leftover == 0 ? "PASS 旧导入控件字段已删除" : "FAIL 旧控件字段仍残留");
        } catch (Throwable error) {
            System.out.println("FAIL 导入检查异常：" + error);
        }
    }

    private static boolean containsButton(java.awt.Container root, String text) {
        for (java.awt.Component child : root.getComponents()) {
            if (child instanceof javax.swing.JButton
                    && text.equals(((javax.swing.JButton) child).getText())) {
                return true;
            }
            if (child instanceof java.awt.Container
                    && containsButton((java.awt.Container) child, text)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsText(java.awt.Container root, String text) {
        for (java.awt.Component child : root.getComponents()) {
            if (child instanceof javax.swing.JLabel) {
                String value = ((javax.swing.JLabel) child).getText();
                if (value != null && value.contains(text)) {
                    return true;
                }
            }
            if (child instanceof java.awt.Container
                    && containsText((java.awt.Container) child, text)) {
                return true;
            }
        }
        return false;
    }

    private static int countComponents(java.awt.Container root, Class<?> type) {
        int count = 0;
        for (java.awt.Component child : root.getComponents()) {
            if (type.isInstance(child)) {
                count++;
            }
            if (child instanceof java.awt.Container) {
                count += countComponents((java.awt.Container) child, type);
            }
        }
        return count;
    }

    private static void mobileCheck() {
        DesktopPrefs prefs = new DesktopPrefs();
        boolean wasEnabled = "true".equalsIgnoreCase(prefs.get("mobile.web.enabled", "false"));
        int prevPort = MobileWebServer.DEFAULT_PORT;
        try {
            prevPort = Integer.parseInt(prefs.get("mobile.web.port", String.valueOf(MobileWebServer.DEFAULT_PORT)));
        } catch (Exception ignored) {
        }
        try {
            MobileWebServer.initAndMaybeStart(prefs);
            int port = MobileWebServer.start(19820);
            String base = "http://127.0.0.1:" + port;
            java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();

            // 1. /api/ping
            java.net.http.HttpResponse<String> ping = client.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/ping")).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            if (ping.statusCode() != 200 || !ping.body().contains("\"ok\":true")) {
                throw new IllegalStateException("ping failed: " + ping.statusCode());
            }

            // 2. /api/overview without auth must return 401
            java.net.http.HttpResponse<String> unauth = client.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/overview")).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            if (unauth.statusCode() != 401) {
                throw new IllegalStateException("expected 401 without PIN, got " + unauth.statusCode());
            }

            // 3. /api/auth with valid PIN
            String pin = MobileWebServer.pin();
            java.net.http.HttpResponse<String> auth = client.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/auth"))
                            .header("Content-Type", "application/json")
                            .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"pin\":\"" + pin + "\"}"))
                            .build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            if (auth.statusCode() != 200) {
                throw new IllegalStateException("auth failed: " + auth.statusCode());
            }
            String token = new org.json.JSONObject(auth.body()).getString("token");

            // 4. Protected endpoints + PWA index & manifest
            String[] paths = {"/", "/manifest.json", "/api/overview", "/api/timetable", "/api/todos", "/api/services"};
            for (String p : paths) {
                java.net.http.HttpResponse<String> r = client.send(
                        java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + p))
                                .header("X-Token", token).GET().build(),
                        java.net.http.HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() != 200 || r.body().isEmpty()) {
                    throw new IllegalStateException("GET " + p + " failed: " + r.statusCode());
                }
            }
            System.out.println("PASS mobile web server port=" + port + " auth=401/200 endpoints=6");
            System.out.println("MOBILE CHECK OK");
        } catch (Throwable error) {
            error.printStackTrace();
            System.exit(1);
        } finally {
            MobileWebServer.stop();
            prefs.set("mobile.web.enabled", String.valueOf(wasEnabled));
            prefs.set("mobile.web.port", String.valueOf(prevPort));
        }
    }

    private static TimetableGridComponent resolveGrid(java.awt.Container root) {
        for (java.awt.Component child : root.getComponents()) {
            if (child instanceof TimetableGridComponent) {
                return (TimetableGridComponent) child;
            }
            if (child instanceof java.awt.Container) {
                TimetableGridComponent found = resolveGrid((java.awt.Container) child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
