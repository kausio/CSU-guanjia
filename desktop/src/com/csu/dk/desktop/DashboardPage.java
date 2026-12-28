package com.csu.dk.desktop;

import com.csu.dk.exam.Exam;
import com.csu.dk.lms.LmsParser;
import com.csu.dk.schedule.Course;
import com.csu.dk.schedule.ScheduleMath;
import com.csu.dk.schedule.SectionTimes;
import org.json.JSONArray;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Campus OS 现代化首页仪表盘（响应式无横向溢出布局）。
 *
 * <p>严格实现 {@link Scrollable}（锁定宽度贴合视口），六大区域按桌面工作台节奏组织：
 * <ol>
 *   <li>紧凑欢迎区（动态问候 + 用户 + 日期星期 + 教学周/凭据徽章）；</li>
 *   <li>一键登录与数据同步条（连接 {@link LoginCenter}，保留原有同步逻辑）；</li>
 *   <li>响应式统计卡（今日课程 / 校园卡余额 / 待完成作业 / 今日打卡，自动适配列数）；</li>
 *   <li>双栏核心区（左 62% 今日课程时间轴 · 右 38% 下一场考试倒计时，窄屏自动堆叠）；</li>
 *   <li>快捷服务与学习平台（全部 12 项服务，响应式自适应排列）；</li>
 *   <li>待办与提醒（整合畅课待办、本地作业、自定义提醒，带来源与截止状态标签）。</li>
 * </ol>
 */
final class DashboardPage extends JPanel implements Scrollable {

    private final DesktopPrefs prefs;
    private final Shell shell;

    DashboardPage(DesktopPrefs prefs, Shell shell) {
        this.prefs = prefs;
        this.shell = shell;
        setLayout(new BorderLayout());
        setOpaque(false);
        refresh();
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 28;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return Math.max(120, visibleRect.height - 40);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    /** 重新计算并刷新整个首页（Apple Liquid Glass Pro 工作台布局）。 */
    void refresh() {
        removeAll();
        ResponsiveLayout.ScrollablePage page =
                new ResponsiveLayout.ScrollablePage(14, 20, 16, 1480);

        page.add(buildHeroBanner());
        page.add(buildStatsGrid());
        page.add(new ResponsiveLayout.SplitRow(
                buildTodayCoursesCard(),
                buildRightFocusColumn(),
                0.60, 16, 820));
        page.add(buildQuickServicesCard());
        page.add(buildTodosCard());

        add(page, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    // ------------------------------------------------------------------
    // 1. Apple Liquid Glass 蓝宝石主视觉横幅（问候 + 天气/教学周 + 一键同步）
    // ------------------------------------------------------------------

    private JComponent buildHeroBanner() {
        JPanel hero = new JPanel(new BorderLayout(18, 0)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                // 柔和蓝色悬浮阴影
                g.setColor(Theme.alpha(new Color(0x00, 0x56, 0xD6), Theme.isDark() ? 65 : 36));
                g.fillRoundRect(2, 5, w - 4, h - 5, 24, 24);
                // 蓝宝石液态渐变主体
                Color c1 = Theme.isDark() ? new Color(0x1D, 0x4E, 0xD8, 228) : new Color(0x00, 0x7A, 0xFF, 238);
                Color c2 = Theme.isDark() ? new Color(0x12, 0x2F, 0x78, 236) : new Color(0x1D, 0x4E, 0xD8, 244);
                java.awt.geom.RoundRectangle2D body =
                        new java.awt.geom.RoundRectangle2D.Float(1, 1, w - 3, h - 5, 22, 22);
                g.setPaint(new java.awt.GradientPaint(0, 0, c1, w, h, c2));
                g.fill(body);
                // 顶部柔和镜面高光（不使用 g.clip，保持 Swing 双缓冲纯净）
                int sh = Math.min(44, h / 2);
                g.setPaint(new java.awt.GradientPaint(0, 2, new Color(255, 255, 255, 62),
                        0, sh, new Color(255, 255, 255, 0)));
                g.fillRoundRect(2, 2, w - 5, sh, 20, 20);
                // 白色高光描边
                g.setColor(new Color(255, 255, 255, Theme.isDark() ? 78 : 120));
                g.setStroke(new java.awt.BasicStroke(1.2f));
                g.draw(body);
                g.dispose();
            }
        };
        hero.setOpaque(false);
        hero.setBorder(BorderFactory.createEmptyBorder(20, 24, 22, 24));

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greeting = hour < 6 ? "夜深了"
                : hour < 12 ? "早上好"
                : hour < 14 ? "中午好"
                : hour < 18 ? "下午好" : "晚上好";
        String name = "欢迎回来";
        List<String> accounts = prefs.accounts();
        if (!accounts.isEmpty() && !accounts.get(0).isEmpty()) {
            name = Shell.maskId(accounts.get(0));
        }

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));

        // 顶部透明白玻璃胶囊行
        JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        pills.setOpaque(false);
        pills.setAlignmentX(LEFT_ALIGNMENT);
        pills.add(heroPill(weekText()));
        com.csu.dk.weather.Weather weather = WeatherHelper.cached(prefs);
        if (weather != null) {
            pills.add(heroPill(WeatherHelper.shortSummary(weather)));
            if (weather.needUmbrella()) {
                pills.add(heroPill("☂ 记得带伞"));
            }
        }
        if (!WeatherHelper.isFresh(weather)) {
            WeatherHelper.refreshAsync(prefs, w -> refresh());
        }
        pills.add(heroPill(hasCredentials() ? "● 统一认证已保存" : "○ 待配置账号"));

        JLabel title = new JLabel(greeting + "，" + name);
        title.setFont(Ui.display(24));
        title.setForeground(Color.WHITE);
        title.putClientProperty("keepColor", Boolean.TRUE);
        title.setAlignmentX(LEFT_ALIGNMENT);

        String summary = prefs.get("login.lastSummary", "");
        long lastRun = parseLongSafe(prefs.get("login.lastRun", "0"));
        JLabel sub = new JLabel(buildDateLine() + "  ·  " + loginSummaryText(summary, lastRun));
        sub.setFont(Ui.font(12, false));
        sub.setForeground(new Color(255, 255, 255, 218));
        sub.putClientProperty("keepColor", Boolean.TRUE);
        sub.setAlignmentX(LEFT_ALIGNMENT);

        left.add(pills);
        left.add(Box.createVerticalStrut(10));
        left.add(title);
        left.add(Box.createVerticalStrut(5));
        left.add(sub);
        hero.add(left, BorderLayout.CENTER);

        // 右侧白玻璃操作按钮组
        JPanel right = new JPanel();
        right.setOpaque(false);
        right.setLayout(new BoxLayout(right, BoxLayout.Y_AXIS));
        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btnRow.setOpaque(false);

        javax.swing.JButton syncBtn = heroActionButton("一键登录 / 重新同步", true);
        syncBtn.addActionListener(event -> showLoginCenter());
        javax.swing.JButton phoneBtn = heroActionButton("iPhone 随身版", false);
        phoneBtn.addActionListener(event -> MobileCompanionDialog.show(
                (javax.swing.JFrame) javax.swing.SwingUtilities.getWindowAncestor(this)));
        btnRow.add(phoneBtn);
        btnRow.add(syncBtn);

        right.add(Box.createVerticalGlue());
        right.add(btnRow);
        right.add(Box.createVerticalGlue());
        hero.add(right, BorderLayout.EAST);
        return hero;
    }

    private JLabel heroPill(String text) {
        JLabel pill = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(255, 255, 255, 44));
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
                g.setColor(new Color(255, 255, 255, 86));
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        pill.setFont(Ui.font(11, true));
        pill.setForeground(Color.WHITE);
        pill.putClientProperty("keepColor", Boolean.TRUE);
        pill.setOpaque(false);
        pill.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        return pill;
    }

    private javax.swing.JButton heroActionButton(String text, final boolean solidWhite) {
        javax.swing.JButton btn = new javax.swing.JButton(text) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                boolean hover = getModel().isRollover();
                if (solidWhite) {
                    g.setColor(hover ? Color.WHITE : new Color(255, 255, 255, 238));
                    g.fillRoundRect(0, 0, w - 1, h - 1, 14, 14);
                } else {
                    g.setColor(new Color(255, 255, 255, hover ? 64 : 42));
                    g.fillRoundRect(0, 0, w - 1, h - 1, 14, 14);
                    g.setColor(new Color(255, 255, 255, 110));
                    g.drawRoundRect(0, 0, w - 1, h - 1, 14, 14);
                }
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        btn.setFont(Ui.font(13, true));
        btn.setForeground(solidWhite ? new Color(0x00, 0x56, 0xD6) : Color.WHITE);
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setContentAreaFilled(false);
        btn.setOpaque(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setBorder(BorderFactory.createEmptyBorder(9, 16, 9, 16));
        return btn;
    }

    private JComponent buildRightFocusColumn() {
        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        JComponent exam = buildNextExamCard();
        exam.setAlignmentX(LEFT_ALIGNMENT);
        JComponent ai = buildQuickAiLabCard();
        ai.setAlignmentX(LEFT_ALIGNMENT);
        col.add(exam);
        col.add(Box.createVerticalStrut(14));
        col.add(ai);
        return col;
    }

    /** 右栏底部卡片：AI 校园助手 & 大物实验快捷入口。 */
    private JComponent buildQuickAiLabCard() {
        Ui.RoundPanel card = new Ui.RoundPanel(Ui.RADIUS_LARGE);
        card.setLayout(new BorderLayout(0, 10));
        card.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JLabel title = new JLabel("智能助手与实验速览");
        title.setFont(Ui.font(14, true));
        title.setForeground(Theme.TEXT);
        head.add(title, BorderLayout.WEST);
        Ui.FlatButton goAi = Ui.textButton("进入 AI ›");
        goAi.addActionListener(e -> shell.navigate("ai"));
        head.add(goAi, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

        int labScoreCount = 0;
        try {
            String raw = prefs.get("lab.scores", "");
            if (raw != null && !raw.trim().isEmpty()) {
                labScoreCount = new JSONArray(raw).length();
            }
        } catch (Exception ignored) {
        }
        JLabel desc = Ui.hint("大物实验已缓存 " + labScoreCount + " 项成绩 · AI 助手已自动注入今日课表与考试上下文");
        desc.setAlignmentX(LEFT_ALIGNMENT);
        body.add(desc);
        body.add(Box.createVerticalStrut(10));

        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        chips.setOpaque(false);
        chips.setAlignmentX(LEFT_ALIGNMENT);
        Ui.FlatButton b1 = Ui.secondary("问 AI 校园助手");
        b1.addActionListener(e -> shell.navigate("ai"));
        Ui.FlatButton b2 = Ui.secondary("查大物实验成绩");
        b2.addActionListener(e -> shell.navigate("lab"));
        Ui.FlatButton b3 = Ui.secondary("看本学期课程视频");
        b3.addActionListener(e -> shell.navigate("videos"));
        chips.add(b1);
        chips.add(b2);
        chips.add(b3);
        body.add(chips);

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    // ------------------------------------------------------------------
    // 1. 欢迎区（紧凑单行）
    // ------------------------------------------------------------------

    private JComponent buildGreeting() {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greeting = hour < 6 ? "夜深了"
                : hour < 12 ? "早上好"
                : hour < 14 ? "中午好"
                : hour < 18 ? "下午好" : "晚上好";
        String name = "欢迎回来";
        List<String> accounts = prefs.accounts();
        if (!accounts.isEmpty() && !accounts.get(0).isEmpty()) {
            name = Shell.maskId(accounts.get(0));
        }

        JLabel title = new JLabel(greeting + "，" + name);
        title.setFont(Ui.display(22));
        title.setForeground(Theme.TEXT);
        title.setAlignmentX(LEFT_ALIGNMENT);

        JLabel date = Ui.subtitle(buildDateLine());
        date.setAlignmentX(LEFT_ALIGNMENT);

        left.add(title);
        left.add(Box.createVerticalStrut(3));
        left.add(date);
        row.add(left, BorderLayout.CENTER);

        JPanel badges = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        badges.setOpaque(false);
        com.csu.dk.weather.Weather weather = WeatherHelper.cached(prefs);
        if (weather != null) {
            badges.add(Ui.badge(WeatherHelper.shortSummary(weather), "neutral"));
            if (weather.needUmbrella()) {
                badges.add(Ui.badge("☂ 记得带伞", "warning"));
            }
        }
        if (!WeatherHelper.isFresh(weather)) {
            WeatherHelper.refreshAsync(prefs, w -> refresh());
        }
        badges.add(Ui.badge(weekText(), "brand"));
        badges.add(Ui.badge(hasCredentials() ? "统一认证已保存" : "未保存凭据",
                hasCredentials() ? "success" : "neutral"));
        row.add(badges, BorderLayout.EAST);
        return row;
    }

    private String buildDateLine() {
        Calendar cal = Calendar.getInstance();
        String[] weekdays = {"星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六"};
        return cal.get(Calendar.YEAR) + "年" + (cal.get(Calendar.MONTH) + 1) + "月"
                + cal.get(Calendar.DAY_OF_MONTH) + "日，"
                + weekdays[cal.get(Calendar.DAY_OF_WEEK) - 1];
    }

    private String weekText() {
        long firstMonday = prefs.firstMondayMillis();
        if (firstMonday <= 0) {
            firstMonday = TimetablePanel.estimateFirstMondayMillis();
        }
        int week = ScheduleMath.weekOf(firstMonday, System.currentTimeMillis());
        return week >= 1 ? "第 " + week + " 教学周" : "学期未开始";
    }

    private boolean hasCredentials() {
        for (String account : prefs.accounts()) {
            String password = prefs.password(account);
            if (password != null && !password.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // 2. 一键登录与同步区（紧凑状态卡片）
    // ------------------------------------------------------------------

    private JComponent buildSyncBanner() {
        Ui.RoundPanel card = new Ui.RoundPanel(Ui.RADIUS_CARD);
        card.setFill(Theme.SURFACE);
        card.setStroke(Theme.BORDER);
        card.setLayout(new BorderLayout(14, 0));
        card.setBorder(BorderFactory.createEmptyBorder(13, 18, 13, 18));

        String summary = prefs.get("login.lastSummary", "");
        long lastRun = parseLongSafe(prefs.get("login.lastRun", "0"));
        boolean ok = !summary.isEmpty() && !summary.contains("0/") && !summary.contains("失败");
        boolean warn = !hasCredentials() || summary.contains("0/") || summary.contains("失败");
        Color dotColor = !hasCredentials() ? Theme.WARN : (ok ? Theme.OK : (warn ? Theme.WARN : Theme.BRAND));

        JPanel left = new JPanel(new BorderLayout(10, 0));
        left.setOpaque(false);

        JLabel dot = new JLabel("●");
        dot.setFont(Ui.font(12, false));
        dot.setForeground(dotColor);
        left.add(dot, BorderLayout.WEST);

        JPanel textCol = new JPanel();
        textCol.setOpaque(false);
        textCol.setLayout(new BoxLayout(textCol, BoxLayout.Y_AXIS));

        JPanel headRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        headRow.setOpaque(false);
        JLabel title = new JLabel("一键登录与数据同步");
        title.setFont(Ui.font(13, true));
        title.setForeground(Theme.TEXT);
        headRow.add(title);
        headRow.add(Box.createHorizontalStrut(8));
        String stateText = !hasCredentials() ? "需配置账号" : (ok ? "同步正常" : "待同步");
        String stateType = !hasCredentials() ? "warning" : (ok ? "success" : "brand");
        headRow.add(Ui.badge(stateText, stateType));
        headRow.setAlignmentX(LEFT_ALIGNMENT);
        textCol.add(headRow);
        textCol.add(Box.createVerticalStrut(2));

        JLabel sub = Ui.hint(loginSummaryText(summary, lastRun));
        sub.setAlignmentX(LEFT_ALIGNMENT);
        textCol.add(sub);
        left.add(textCol, BorderLayout.CENTER);
        card.add(left, BorderLayout.CENTER);

        Ui.FlatButton start = Ui.iconTextButton(Ui.Icon.REFRESH, "一键登录 / 重新同步", true);
        start.addActionListener(event -> showLoginCenter());
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 2));
        right.setOpaque(false);
        right.add(start);
        card.add(right, BorderLayout.EAST);
        return card;
    }

    private String loginSummaryText(String summary, long millis) {
        if (!summary.isEmpty() && millis > 0) {
            return "最近同步 " + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                    .format(new Date(millis)) + " · " + summary;
        }
        return "使用统一身份认证一次同步打卡状态、校园邮箱与学习待办";
    }

    private void showLoginCenter() {
        final javax.swing.JDialog dialog = new javax.swing.JDialog(
                (java.awt.Frame) javax.swing.SwingUtilities.getWindowAncestor(this),
                "一键登录与同步", true);
        dialog.setLayout(new BorderLayout());

        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBackground(Theme.SURFACE);
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 12, 18));

        JLabel hint = new JLabel("<html>使用统一身份认证同步支持 SSO 的模块；"
                + "课表 / 畅课 / 图书馆需各自授权（将如实展示状态）。</html>");
        hint.setFont(Ui.font(12, false));
        hint.setForeground(Theme.TEXT2);
        content.add(hint, BorderLayout.NORTH);

        final JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        content.add(rows, BorderLayout.CENTER);

        final JLabel summary = new JLabel(" ");
        summary.setFont(Ui.font(12, true));
        summary.setForeground(Theme.BRAND);
        content.add(summary, BorderLayout.SOUTH);

        dialog.add(content, BorderLayout.CENTER);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        footer.setBackground(Theme.SURFACE);
        Ui.FlatButton close = Ui.secondary("关闭");
        close.addActionListener(event -> dialog.dispose());
        footer.add(close);
        dialog.add(footer, BorderLayout.SOUTH);
        dialog.setSize(540, 520);
        dialog.setLocationRelativeTo(this);

        final Map<String, JLabel> statusLabels = new LinkedHashMap<>();
        String[][] modules = {
                {"checkin", "打卡状态"}, {"mail", "校园邮箱"}, {"timetable", "课表与校历"},
                {"exam", "考试安排"}, {"card", "校园卡余额"},
                {"lms", "畅课作业"}, {"videos", "课程视频"}, {"library", "图书借阅"}
        };
        for (String[] module : modules) {
            JPanel row = new JPanel(new BorderLayout(8, 0));
            row.setOpaque(false);
            row.setBorder(BorderFactory.createEmptyBorder(8, 0, 8, 0));
            JLabel name = new JLabel(module[1]);
            name.setFont(Ui.font(13, false));
            name.setForeground(Theme.TEXT);
            row.add(name, BorderLayout.WEST);
            JLabel status = new JLabel("等待中");
            status.setFont(Ui.font(12, true));
            status.setForeground(Theme.TEXT3);
            row.add(status, BorderLayout.EAST);
            statusLabels.put(module[0], status);
            rows.add(row);
        }

        java.awt.EventQueue.invokeLater(() -> dialog.setVisible(true));
        LoginCenter.runAll(prefs, new LoginCenter.Callback() {
            @Override
            public void onStep(LoginCenter.Step step) {
                JLabel label = statusLabels.get(step.key);
                if (label == null) {
                    return;
                }
                label.setText(step.status + (step.detail.isEmpty() ? "" : " · " + step.detail));
                label.setForeground(step.ok ? Theme.OK
                        : step.status.contains("需") ? Theme.WARN : Theme.ERR);
            }

            @Override
            public void onFinished(int okCount, int total, String text) {
                summary.setText(text);
                Ui.toast(DashboardPage.this, text, okCount > 0 ? "success" : "warning");
                refresh();
            }
        });
    }

    // ------------------------------------------------------------------
    // 3. 数据统计卡片（响应式 2~4 列，等高，不溢出）
    // ------------------------------------------------------------------

    private JComponent buildStatsGrid() {
        List<Course> todayCourses = todayCourses();
        Course next = nextCourse(todayCourses);
        String nextHint = next == null ? "今日后续无课" : "下一门 · " + truncate(next.name, 14);
        String checkinStatus = prefs.get("checkin.lastStatus", "尚未查询");
        if (checkinStatus.length() > 10) {
            checkinStatus = checkinStatus.substring(0, 10) + "…";
        }

        Ui.RoundPanel courseTile = Ui.statTile("今日课程", todayCourses.size() + " 节",
                nextHint, Theme.BRAND, Ui.Icon.CALENDAR);
        Ui.RoundPanel cardTile = Ui.statTile("校园卡余额", balanceText(),
                prefs.get("card.updated", "尚未查询"), Theme.OK, Ui.Icon.CARD);
        Ui.RoundPanel hwTile = Ui.statTile("待完成作业", pendingHomework() + " 项",
                dueHomeworkHint(), Theme.WARN, Ui.Icon.TASK);
        Ui.RoundPanel checkinTile = Ui.statTile("今日打卡", checkinStatus,
                prefs.get("checkin.lastTime", "点击进入打卡"), Theme.BRAND, Ui.Icon.CHECKIN);

        makeInteractive(courseTile, "timetable");
        makeInteractive(cardTile, "card");
        makeInteractive(hwTile, "homework");
        makeInteractive(checkinTile, "checkin");

        ResponsiveLayout.ResponsiveGrid grid =
                new ResponsiveLayout.ResponsiveGrid(220, 2, 4, 14, 14, 112);
        grid.add(courseTile);
        grid.add(cardTile);
        grid.add(hwTile);
        grid.add(checkinTile);
        return grid;
    }

    private void makeInteractive(final Ui.RoundPanel card, final String targetPage) {
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                shell.navigate(targetPage);
            }

            @Override
            public void mouseEntered(MouseEvent event) {
                card.setStroke(Theme.alpha(Theme.BRAND, 145));
            }

            @Override
            public void mouseExited(MouseEvent event) {
                card.setStroke(Theme.BORDER);
            }
        });
    }

    private String balanceText() {
        String balance = prefs.get("card.balance", "");
        return balance.isEmpty() ? "—" : "¥" + balance;
    }

    private String dueHomeworkHint() {
        List<HomeworkStore.Item> items = new HomeworkStore(prefs).pending();
        List<LmsParser.Todo> lms = new LmsTodoStore(prefs).todos();
        long nearest = 0L;
        long now = System.currentTimeMillis();
        for (HomeworkStore.Item item : items) {
            if (item.dueMillis > 0 && (nearest == 0 || item.dueMillis < nearest)) {
                nearest = item.dueMillis;
            }
        }
        for (LmsParser.Todo todo : lms) {
            if (todo.endTimeMillis >= now && (nearest == 0 || todo.endTimeMillis < nearest)) {
                nearest = todo.endTimeMillis;
            }
        }
        if (nearest <= 0) {
            return pendingHomework() == 0 ? "暂无待完成作业" : "点击查看作业列表";
        }
        return "最近截止 " + HomeworkStore.formatDate(nearest);
    }

    private int pendingHomework() {
        return new HomeworkStore(prefs).pending().size() + new LmsTodoStore(prefs).pendingCount();
    }

    // ------------------------------------------------------------------
    // 4A. 今日课程大卡片
    // ------------------------------------------------------------------

    private JComponent buildTodayCoursesCard() {
        Ui.RoundPanel card = new Ui.RoundPanel(Ui.RADIUS_LARGE);
        card.setLayout(new BorderLayout(0, 12));
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JPanel titleWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        titleWrap.setOpaque(false);
        titleWrap.add(Ui.title("今日课程"));
        List<Course> today = todayCourses();
        titleWrap.add(Ui.badge(today.size() + " 节", today.isEmpty() ? "neutral" : "brand"));
        head.add(titleWrap, BorderLayout.WEST);

        Ui.FlatButton viewAll = Ui.textButton("本周课表 ›");
        viewAll.addActionListener(e -> shell.navigate("timetable"));
        head.add(viewAll, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        if (today.isEmpty()) {
            JPanel empty = new JPanel(new BorderLayout(0, 6));
            empty.setOpaque(false);
            empty.setBorder(BorderFactory.createEmptyBorder(26, 12, 26, 12));
            JLabel h = new JLabel("今天没有课程", SwingConstants.CENTER);
            h.setFont(Ui.font(14, true));
            h.setForeground(Theme.TEXT2);
            JLabel sub = new JLabel("好好休息，或者查看本周课程安排", SwingConstants.CENTER);
            sub.setFont(Ui.font(12, false));
            sub.setForeground(Theme.TEXT3);
            JPanel btnWrap = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 6));
            btnWrap.setOpaque(false);
            Ui.FlatButton openTt = Ui.secondary("查看本周课表");
            openTt.addActionListener(e -> shell.navigate("timetable"));
            btnWrap.add(openTt);
            empty.add(h, BorderLayout.NORTH);
            empty.add(sub, BorderLayout.CENTER);
            empty.add(btnWrap, BorderLayout.SOUTH);
            list.add(empty);
        } else {
            SectionTimes times = prefs.sectionTimes();
            Course next = nextCourse(today);
            for (int i = 0; i < today.size(); i++) {
                list.add(timelineRow(today.get(i), times, next));
                if (i + 1 < today.size()) {
                    list.add(Box.createVerticalStrut(8));
                }
            }
        }
        card.add(list, BorderLayout.CENTER);
        return card;
    }

    private JComponent timelineRow(Course course, SectionTimes times, Course next) {
        boolean current = isRunning(course, times);
        boolean finished = isFinished(course, times);
        final Ui.RoundPanel row = new Ui.RoundPanel(10);
        row.setFill(current ? Theme.brandSoft() : (Theme.isDark() ? Theme.HOVER : new Color(0xF8, 0xFA, 0xFD)));
        row.setShadow(false);
        row.setStroke(current ? Theme.alpha(Theme.BRAND, 110) : Theme.BORDER);
        row.setLayout(new BorderLayout(12, 0));
        row.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JPanel timeBox = new JPanel();
        timeBox.setOpaque(false);
        timeBox.setPreferredSize(new Dimension(54, 38));
        timeBox.setLayout(new BoxLayout(timeBox, BoxLayout.Y_AXIS));
        String startStr = times.start(course.startSection);
        String endStr = times.end(course.endSection);
        JLabel start = new JLabel(startStr.isEmpty() ? "第" + course.startSection + "节" : startStr);
        start.setFont(Ui.font(12, true));
        start.setForeground(current ? Theme.BRAND : Theme.TEXT);
        JLabel end = new JLabel(endStr.isEmpty() ? "第" + course.endSection + "节" : endStr);
        end.setFont(Ui.font(10, false));
        end.setForeground(Theme.TEXT3);
        timeBox.add(start);
        timeBox.add(Box.createVerticalStrut(2));
        timeBox.add(end);
        row.add(timeBox, BorderLayout.WEST);

        JPanel info = new JPanel();
        info.setOpaque(false);
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        JLabel name = new JLabel(course.name);
        name.setFont(Ui.font(13, true));
        name.setForeground(finished ? Theme.TEXT3 : Theme.TEXT);
        String detailText = (course.location.isEmpty() ? "地点待定" : course.location)
                + (course.teacher.isEmpty() ? "" : " · " + course.teacher)
                + " · 第" + course.startSection + "-" + course.endSection + "节";
        JLabel detail = Ui.hint(detailText);
        info.add(name);
        info.add(Box.createVerticalStrut(2));
        info.add(detail);
        row.add(info, BorderLayout.CENTER);

        if (current) {
            row.add(Ui.badge("进行中", "brand"), BorderLayout.EAST);
        } else if (course == next) {
            String eta = minutesUntilText(startStr);
            row.add(Ui.badge(eta.isEmpty() ? "下一门" : eta, "warning"), BorderLayout.EAST);
        } else if (finished) {
            row.add(Ui.badge("已结束", "neutral"), BorderLayout.EAST);
        }

        row.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                shell.navigate("timetable");
            }
        });
        return row;
    }

    private static String minutesUntilText(String startHHmm) {
        if (startHHmm == null || !startHHmm.contains(":")) {
            return "";
        }
        try {
            String[] parts = startHHmm.trim().split(":");
            int targetMin = Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
            Calendar now = Calendar.getInstance();
            int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            int diff = targetMin - nowMin;
            if (diff <= 0) {
                return "";
            }
            if (diff < 60) {
                return diff + " 分钟后";
            }
            int h = diff / 60;
            int m = diff % 60;
            return m == 0 ? h + " 小时后" : h + "h" + m + "m后";
        } catch (Exception ignored) {
            return "";
        }
    }

    // ------------------------------------------------------------------
    // 4B. 下一场考试卡片
    // ------------------------------------------------------------------

    private JComponent buildNextExamCard() {
        final Ui.RoundPanel card = new Ui.RoundPanel(Ui.RADIUS_LARGE);
        card.setLayout(new BorderLayout(0, 12));
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        makeInteractive(card, "exam");

        Exam next = new ExamStore(prefs).nextUpcoming();

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(Ui.title("下一场考试"), BorderLayout.WEST);
        if (next != null) {
            String cd = ExamStore.countdownText(next, System.currentTimeMillis());
            String type = (cd.contains("今天") || cd.contains("明天") || cd.equals("进行中"))
                    ? "error" : "warning";
            head.add(Ui.badge(cd, type), BorderLayout.EAST);
        } else {
            Ui.FlatButton allBtn = Ui.textButton("全部考试 ›");
            allBtn.addActionListener(e -> shell.navigate("exam"));
            head.add(allBtn, BorderLayout.EAST);
        }
        card.add(head, BorderLayout.NORTH);

        if (next == null) {
            JPanel empty = new JPanel(new BorderLayout(0, 6));
            empty.setOpaque(false);
            empty.setBorder(BorderFactory.createEmptyBorder(26, 10, 26, 10));
            JLabel h = new JLabel("暂无即将到来的考试", SwingConstants.CENTER);
            h.setFont(Ui.font(14, true));
            h.setForeground(Theme.TEXT2);
            JLabel sub = new JLabel("可从教务系统一键同步或手动添加", SwingConstants.CENTER);
            sub.setFont(Ui.font(12, false));
            sub.setForeground(Theme.TEXT3);
            JPanel btnWrap = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 6));
            btnWrap.setOpaque(false);
            Ui.FlatButton sync = Ui.secondary("前往考试安排");
            sync.addActionListener(e -> shell.navigate("exam"));
            btnWrap.add(sync);
            empty.add(h, BorderLayout.NORTH);
            empty.add(sub, BorderLayout.CENTER);
            empty.add(btnWrap, BorderLayout.SOUTH);
            card.add(empty, BorderLayout.CENTER);
        } else {
            JPanel detail = new JPanel();
            detail.setOpaque(false);
            detail.setLayout(new BoxLayout(detail, BoxLayout.Y_AXIS));

            JPanel nameRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            nameRow.setOpaque(false);
            if (!next.stage.isEmpty()) {
                nameRow.add(Ui.badge(next.stage, "brand"));
            }
            String titleStr = next.courseName.isEmpty() ? next.session : next.courseName;
            JLabel courseLabel = new JLabel(titleStr);
            courseLabel.setFont(Ui.font(15, true));
            courseLabel.setForeground(Theme.TEXT);
            nameRow.add(courseLabel);
            nameRow.setAlignmentX(LEFT_ALIGNMENT);
            detail.add(nameRow);
            detail.add(Box.createVerticalStrut(10));

            detail.add(examMetaLine("考试时间", next.timeText.isEmpty() ? "时间待定" : next.timeText));
            detail.add(Box.createVerticalStrut(6));
            String room = next.displayRoom();
            String place = (room.isEmpty() ? "考场待定" : room)
                    + (next.seat.isEmpty() ? "" : "（座位 " + next.seat + "）");
            detail.add(examMetaLine("考试地点", place));
            if (!next.session.isEmpty() && !next.session.equals(next.courseName)) {
                detail.add(Box.createVerticalStrut(6));
                detail.add(examMetaLine("考试场次", next.session));
            }
            card.add(detail, BorderLayout.CENTER);

            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            foot.setOpaque(false);
            Ui.FlatButton more = Ui.textButton("查看全部考试 ›");
            more.addActionListener(e -> shell.navigate("exam"));
            foot.add(more);
            card.add(foot, BorderLayout.SOUTH);
        }
        return card;
    }

    private JComponent examMetaLine(String key, String value) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
        JLabel k = Ui.hint(key);
        k.setPreferredSize(new Dimension(56, 20));
        JLabel v = new JLabel(value);
        v.setFont(Ui.font(12, false));
        v.setForeground(Theme.TEXT);
        row.add(k, BorderLayout.WEST);
        row.add(v, BorderLayout.CENTER);
        return row;
    }

    // ------------------------------------------------------------------
    // 5. 快捷服务与学习平台（响应式 2~6 列，零截断）
    // ------------------------------------------------------------------

    private JComponent buildQuickServicesCard() {
        Ui.RoundPanel card = new Ui.RoundPanel(Ui.RADIUS_LARGE);
        card.setLayout(new BorderLayout(0, 14));
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(Ui.title("快捷服务与学习平台"), BorderLayout.WEST);
        Ui.FlatButton allSvc = Ui.textButton("全部校园服务 ›");
        allSvc.addActionListener(e -> shell.navigate("services"));
        head.add(allSvc, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        ResponsiveLayout.ResponsiveGrid grid =
                new ResponsiveLayout.ResponsiveGrid(114, 2, 6, 12, 12, 82);
        Object[][] items = {
                {"课表", Ui.Icon.CALENDAR, "timetable"},
                {"大物实验", Ui.Icon.GRID, "lab"},
                {"畅课课件", Ui.Icon.BOOK, "lms"},
                {"学习通", Ui.Icon.TASK, "chaoxing"},
                {"智慧树", Ui.Icon.INFO, "zhihuishu"},
                {"AI 助手", Ui.Icon.USER, "ai"},
                {"考试安排", Ui.Icon.CALENDAR, "exam"},
                {"提醒事项", Ui.Icon.BELL, "reminders"},
                {"校园卡", Ui.Icon.CARD, "card"},
                {"邮箱", Ui.Icon.MAIL, "mail"},
                {"图书借阅", Ui.Icon.BOOK, "library"},
                {"空教室", Ui.Icon.DOOR, "classroom"},
        };
        for (Object[] item : items) {
            grid.add(quickTile((String) item[0], (Ui.Icon) item[1], (String) item[2]));
        }
        card.add(grid, BorderLayout.CENTER);
        return card;
    }

    private JComponent quickTile(String label, final Ui.Icon icon, final String target) {
        final Color baseBg = Theme.isDark() ? Theme.HOVER : new Color(0xF8, 0xFA, 0xFD);
        final Ui.RoundPanel tile = new Ui.RoundPanel(10);
        tile.setFill(baseBg);
        tile.setShadow(false);
        tile.setStroke(Theme.BORDER);
        tile.setLayout(new BorderLayout(0, 6));
        tile.setBorder(BorderFactory.createEmptyBorder(11, 8, 10, 8));
        tile.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JPanel iconWrap = new JPanel() {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int box = 32;
                int bx = (getWidth() - box) / 2;
                int by = (getHeight() - box) / 2;
                g.setColor(Theme.brandSoft());
                g.fillRoundRect(bx, by, box, box, 8, 8);
                Ui.drawIcon(g, icon, (getWidth() - 16) / 2, (getHeight() - 16) / 2, 16, Theme.BRAND);
                g.dispose();
            }
        };
        iconWrap.setOpaque(false);
        iconWrap.setPreferredSize(new Dimension(0, 34));
        tile.add(iconWrap, BorderLayout.NORTH);

        JLabel text = new JLabel(label, SwingConstants.CENTER);
        text.setFont(Ui.font(12, false));
        text.setForeground(Theme.TEXT);
        tile.add(text, BorderLayout.CENTER);

        tile.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                shell.navigate(target);
            }

            @Override
            public void mouseEntered(MouseEvent event) {
                tile.setFill(Theme.brandSoft());
                tile.setStroke(Theme.alpha(Theme.BRAND, 135));
            }

            @Override
            public void mouseExited(MouseEvent event) {
                tile.setFill(baseBg);
                tile.setStroke(Theme.BORDER);
            }
        });
        return tile;
    }

    // ------------------------------------------------------------------
    // 6. 待办与提醒（整合畅课 + 本地作业 + 自定义提醒）
    // ------------------------------------------------------------------

    private JComponent buildTodosCard() {
        Ui.RoundPanel card = new Ui.RoundPanel(Ui.RADIUS_LARGE);
        card.setLayout(new BorderLayout(0, 12));
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));

        List<LmsParser.Todo> lmsTodos = new LmsTodoStore(prefs).todos();
        List<HomeworkStore.Item> hwItems = new HomeworkStore(prefs).pending();
        List<ReminderStore.Item> reminders = new ReminderStore(prefs).pending();

        long now = System.currentTimeMillis();
        List<JComponent> rows = new ArrayList<>();

        for (LmsParser.Todo todo : lmsTodos) {
            if (rows.size() >= 6) {
                break;
            }
            if (todo.endTimeMillis > 0 && todo.endTimeMillis < now) {
                continue;
            }
            Long hours = todo.hoursLeft();
            String statusText = hours == null ? "待提交"
                    : hours <= 24 ? "24h内截止"
                    : hours <= 72 ? "即将截止" : "进行中";
            String statusType = hours == null ? "neutral"
                    : hours <= 24 ? "error"
                    : hours <= 72 ? "warning" : "brand";
            String due = todo.endTimeMillis > 0 ? LmsParser.formatDeadline(todo.endTimeMillis) : "无截止";
            rows.add(unifiedTodoRow("畅课", "brand", todo.title, due, statusText, statusType, "lms"));
        }

        for (HomeworkStore.Item item : hwItems) {
            if (rows.size() >= 6) {
                break;
            }
            long days = item.daysLeft();
            String statusText = item.dueMillis <= 0 ? "待完成"
                    : days < 0 ? "已逾期"
                    : days <= 2 ? "即将截止" : "剩 " + days + " 天";
            String statusType = item.dueMillis <= 0 ? "neutral"
                    : days < 0 ? "error"
                    : days <= 2 ? "warning" : "success";
            String due = item.dueMillis > 0 ? HomeworkStore.formatDate(item.dueMillis) : "无截止";
            rows.add(unifiedTodoRow("作业", "warning", item.title, due, statusText, statusType, "homework"));
        }

        for (ReminderStore.Item rem : reminders) {
            if (rows.size() >= 6) {
                break;
            }
            boolean dueNow = rem.timeMillis > 0 && rem.timeMillis <= now;
            String due = ReminderStore.formatTime(rem.timeMillis);
            rows.add(unifiedTodoRow("提醒", "success", rem.title, due,
                    dueNow ? "已到点" : "待提醒", dueNow ? "error" : "neutral", "reminders"));
        }

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JPanel leftHead = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftHead.setOpaque(false);
        leftHead.add(Ui.title("待办与提醒"));
        leftHead.add(Ui.badge(rows.size() + " 项", rows.isEmpty() ? "neutral" : "brand"));
        head.add(leftHead, BorderLayout.WEST);

        JPanel rightHead = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightHead.setOpaque(false);
        Ui.FlatButton hwBtn = Ui.textButton("作业管理");
        hwBtn.addActionListener(e -> shell.navigate("homework"));
        Ui.FlatButton remBtn = Ui.textButton("提醒事项 ›");
        remBtn.addActionListener(e -> shell.navigate("reminders"));
        rightHead.add(hwBtn);
        rightHead.add(remBtn);
        head.add(rightHead, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        if (rows.isEmpty()) {
            JPanel empty = new JPanel(new BorderLayout(0, 4));
            empty.setOpaque(false);
            empty.setBorder(BorderFactory.createEmptyBorder(20, 10, 20, 10));
            JLabel h = new JLabel("当前没有待办事项", SwingConstants.CENTER);
            h.setFont(Ui.font(13, true));
            h.setForeground(Theme.TEXT2);
            JLabel sub = new JLabel("畅课作业、本地待办与个人提醒都会自动汇总到这里", SwingConstants.CENTER);
            sub.setFont(Ui.font(12, false));
            sub.setForeground(Theme.TEXT3);
            empty.add(h, BorderLayout.NORTH);
            empty.add(sub, BorderLayout.CENTER);
            list.add(empty);
        } else {
            for (int i = 0; i < rows.size(); i++) {
                list.add(rows.get(i));
                if (i + 1 < rows.size()) {
                    list.add(Box.createVerticalStrut(6));
                }
            }
        }
        card.add(list, BorderLayout.CENTER);
        return card;
    }

    private JComponent unifiedTodoRow(String source, String sourceType, String title,
                                      String due, String status, String statusType,
                                      final String targetPage) {
        final Color baseBg = Theme.isDark() ? Theme.HOVER : new Color(0xF8, 0xFA, 0xFD);
        final Ui.RoundPanel row = new Ui.RoundPanel(8);
        row.setFill(baseBg);
        row.setShadow(false);
        row.setStroke(Theme.BORDER);
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JPanel left = new JPanel(new BorderLayout(8, 0));
        left.setOpaque(false);
        left.add(Ui.badge(source, sourceType), BorderLayout.WEST);
        JLabel name = new JLabel(title);
        name.setFont(Ui.font(13, false));
        name.setForeground(Theme.TEXT);
        name.setMinimumSize(new Dimension(0, 20));
        left.add(name, BorderLayout.CENTER);
        row.add(left, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(Ui.hint(due));
        right.add(Ui.badge(status, statusType));
        row.add(right, BorderLayout.EAST);

        row.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                shell.navigate(targetPage);
            }

            @Override
            public void mouseEntered(MouseEvent event) {
                row.setStroke(Theme.alpha(Theme.BRAND, 130));
            }

            @Override
            public void mouseExited(MouseEvent event) {
                row.setStroke(Theme.BORDER);
            }
        });
        return row;
    }

    // ------------------------------------------------------------------
    // 数据工具（严格保持原有读取逻辑）
    // ------------------------------------------------------------------

    private List<Course> allCourses() {
        List<Course> courses = new ArrayList<>();
        String raw = prefs.timetable();
        if (raw == null || raw.trim().isEmpty()) {
            return courses;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                Course course = Course.fromJson(array.optJSONObject(i));
                if (course != null) {
                    courses.add(course);
                }
            }
        } catch (Exception ignored) {
        }
        return courses;
    }

    private int currentWeek() {
        long firstMonday = prefs.firstMondayMillis();
        if (firstMonday <= 0) {
            firstMonday = TimetablePanel.estimateFirstMondayMillis();
        }
        return Math.max(0, ScheduleMath.weekOf(firstMonday, System.currentTimeMillis()));
    }

    private List<Course> todayCourses() {
        int week = currentWeek();
        int day = ScheduleMath.dayOfWeek(System.currentTimeMillis());
        List<Course> result = new ArrayList<>();
        for (Course course : allCourses()) {
            if (course.dayOfWeek == day && (week <= 0 || course.inWeek(week))) {
                result.add(course);
            }
        }
        result.sort((left, right) -> Integer.compare(left.startSection, right.startSection));
        return result;
    }

    private Course nextCourse(List<Course> today) {
        SectionTimes times = prefs.sectionTimes();
        String now = new SimpleDateFormat("HH:mm").format(new Date());
        for (Course course : today) {
            String start = times.start(course.startSection);
            if (!start.isEmpty() && start.compareTo(now) > 0) {
                return course;
            }
        }
        return null;
    }

    private boolean isRunning(Course course, SectionTimes times) {
        String now = new SimpleDateFormat("HH:mm").format(new Date());
        String start = times.start(course.startSection);
        String end = times.end(course.endSection);
        return !start.isEmpty() && !end.isEmpty()
                && start.compareTo(now) <= 0 && end.compareTo(now) >= 0;
    }

    private boolean isFinished(Course course, SectionTimes times) {
        String now = new SimpleDateFormat("HH:mm").format(new Date());
        String end = times.end(course.endSection);
        return !end.isEmpty() && end.compareTo(now) < 0;
    }

    private static long parseLongSafe(String raw) {
        try {
            return Long.parseLong(raw == null ? "0" : raw.trim());
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text == null ? "" : text;
        }
        return text.substring(0, max) + "…";
    }
}
