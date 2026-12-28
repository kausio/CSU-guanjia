package com.csu.dk.desktop;

import com.csu.dk.core.HttpSession;
import com.csu.dk.lab.LabClient;
import com.csu.dk.lab.LabScoreParser;
import com.csu.dk.schedule.Course;
import org.json.JSONArray;
import org.json.JSONObject;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridLayout;
import java.net.URI;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 大学物理实验页（移植自手机版 4.28.0 LabActivity）。
 *
 * <p>支持：
 * <ul>
 *   <li>浏览器登录大物实验系统（aryun.ustcori.com:6540）并自动保存会话；</li>
 *   <li>一键拉取全部教学周的实验课表与每次实验总成绩/分项成绩（预习、操作、报告）；</li>
 *   <li>一键将大物实验导入到桌面版周视图课表（自动去重替换旧的大物实验条目）。</li>
 * </ul>
 */
final class LabPage extends JPanel {

    private static final String KEY_COOKIE = "lab.cookie";
    private static final String KEY_SESSIONS = "lab.sessions";
    private static final String KEY_SCORES = "lab.scores";
    private static final String KEY_UPDATED = "lab.updated";
    private static final String TAG_PREFIX = "[大物实验] ";

    private final DesktopPrefs prefs;
    private final JPanel listPanel = new JPanel();
    private final JLabel statSessions = new JLabel("0");
    private final JLabel statScores = new JLabel("0");
    private final JLabel statStatus = new JLabel("未登录");
    private JLabel updatedLabel;
    private String activeTab = "sessions";

    LabPage(DesktopPrefs prefs) {
        this.prefs = prefs;
        setLayout(new BorderLayout());
        setOpaque(false);
        build();
    }

    private void build() {
        removeAll();
        JPanel page = Ui.page();

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        Ui.FlatButton openWeb = Ui.secondary("打开实验系统");
        openWeb.addActionListener(event -> openUrl(LabClient.LOGIN_URL));
        Ui.FlatButton loginBtn = Ui.secondary("浏览器登录");
        loginBtn.addActionListener(event -> browserLogin());
        Ui.FlatButton importBtn = Ui.secondary("导入到课表");
        importBtn.addActionListener(event -> importToTimetable());
        Ui.FlatButton syncBtn = Ui.iconTextButton(Ui.Icon.REFRESH, "同步实验", true);
        syncBtn.addActionListener(event -> syncLab());
        actions.add(openWeb);
        actions.add(loginBtn);
        actions.add(importBtn);
        actions.add(syncBtn);

        page.add(Ui.header("大物实验", "大学物理实验课表、分项成绩查询与一键导入课表", actions),
                BorderLayout.NORTH);

        JPanel stats = new JPanel(new GridLayout(1, 3, Ui.GAP, 0));
        stats.setOpaque(false);
        stats.add(statCard("实验安排", statSessions, Theme.BRAND));
        stats.add(statCard("已出成绩", statScores, Theme.OK));
        stats.add(statCard("会话状态", statStatus, Theme.TEXT2));

        JPanel tabsRow = new JPanel(new BorderLayout());
        tabsRow.setOpaque(false);
        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tabs.setOpaque(false);
        String[][] options = {{"sessions", "实验课表"}, {"scores", "实验成绩"}};
        for (String[] option : options) {
            boolean active = option[0].equals(activeTab);
            Ui.FlatButton btn = active ? Ui.primary(option[1]) : Ui.secondary(option[1]);
            btn.addActionListener(event -> {
                activeTab = option[0];
                build();
            });
            tabs.add(btn);
        }
        updatedLabel = Ui.hint(formatUpdated(updatedAt()));
        tabsRow.add(tabs, BorderLayout.WEST);
        tabsRow.add(updatedLabel, BorderLayout.EAST);

        listPanel.setOpaque(false);
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));

        Ui.RoundPanel card = Ui.card();
        card.add(tabsRow, BorderLayout.NORTH);
        card.add(Ui.listScroll(listPanel), BorderLayout.CENTER);

        JPanel body = new JPanel(new BorderLayout(0, Ui.GAP));
        body.setOpaque(false);
        body.add(stats, BorderLayout.NORTH);
        body.add(card, BorderLayout.CENTER);

        page.add(body, BorderLayout.CENTER);
        add(page, BorderLayout.CENTER);
        render();
        revalidate();
        repaint();
    }

    private Ui.RoundPanel statCard(String title, JLabel value, Color accent) {
        Ui.RoundPanel card = Ui.card();
        card.add(Ui.subtitle(title), BorderLayout.NORTH);
        value.setFont(Ui.display(24));
        value.setForeground(accent);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    void render() {
        List<LabClient.LabSession> sessions = loadSessions();
        List<LabScoreParser.LabScore> scores = loadScores();
        String cookie = prefs.getSecret(KEY_COOKIE);
        boolean hasCookie = cookie != null && !cookie.trim().isEmpty();

        statSessions.setText(sessions.size() + " 场");
        statScores.setText(scores.size() + " 项");
        statStatus.setText(hasCookie ? "已登录" : "未登录");
        statStatus.setForeground(hasCookie ? Theme.OK : Theme.TEXT3);
        if (updatedLabel != null) {
            updatedLabel.setText(formatUpdated(updatedAt()));
        }

        listPanel.removeAll();
        if ("scores".equals(activeTab)) {
            if (scores.isEmpty()) {
                listPanel.add(Ui.emptyState("★", "暂无大物实验成绩",
                        "点击右上角「浏览器登录」并同步实验数据", null));
            } else {
                for (LabScoreParser.LabScore score : scores) {
                    listPanel.add(scoreRow(score));
                    listPanel.add(Box.createVerticalStrut(6));
                }
            }
        } else {
            if (sessions.isEmpty()) {
                listPanel.add(Ui.emptyState("⚗", "暂无大物实验课表",
                        "点击右上角「浏览器登录」登录大物实验系统后自动拉取，再点「导入到课表」", null));
            } else {
                for (LabClient.LabSession session : sessions) {
                    listPanel.add(sessionRow(session));
                    listPanel.add(Box.createVerticalStrut(6));
                }
            }
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    private JComponent sessionRow(LabClient.LabSession s) {
        Ui.RoundPanel row = new Ui.RoundPanel(10);
        row.setFill(Theme.SURFACE);
        row.setShadow(false);
        row.setStroke(Theme.BORDER);
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 68));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));

        JPanel titleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        titleRow.setOpaque(false);
        titleRow.add(Ui.badge("第 " + s.week + " 周", "brand"));
        JLabel title = new JLabel(s.lab);
        title.setFont(Ui.font(13, true));
        title.setForeground(Theme.TEXT);
        titleRow.add(title);
        left.add(titleRow);
        left.add(Box.createVerticalStrut(3));

        int[] sec = s.sections();
        String sub = s.weekdayName() + " " + s.timePart + "（第" + sec[0] + "-" + sec[1] + "节）"
                + (s.room.isEmpty() ? "" : " · 实验室 " + s.room)
                + (s.teacher.isEmpty() ? "" : " · " + s.teacher);
        left.add(Ui.hint(sub));
        row.add(left, BorderLayout.CENTER);
        return row;
    }

    private JComponent scoreRow(LabScoreParser.LabScore score) {
        Ui.RoundPanel row = new Ui.RoundPanel(10);
        row.setFill(Theme.SURFACE);
        row.setShadow(false);
        row.setStroke(Theme.BORDER);
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 68));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(score.labName.isEmpty() ? "实验项目" : score.labName);
        title.setFont(Ui.font(13, true));
        title.setForeground(Theme.TEXT);
        left.add(title);
        left.add(Box.createVerticalStrut(3));

        String detail = score.summary()
                + (score.teacher.isEmpty() ? "" : " · " + score.teacher)
                + (score.weeks.isEmpty() ? "" : " · 第" + score.weeks + "周");
        left.add(Ui.hint(detail));
        row.add(left, BorderLayout.CENTER);

        String scoreText = score.labScore.isEmpty() ? "待评" : score.labScore + " 分";
        row.add(Ui.badge(scoreText, score.labScore.isEmpty() ? "neutral" : "success"), BorderLayout.EAST);
        return row;
    }

    private void browserLogin() {
        String browser = BrowserCookieGrabber.findBrowser();
        if (browser.isEmpty()) {
            Ui.toast(this, "未找到 Edge 或 Chrome 浏览器", "error");
            return;
        }
        final JDialog progress = new JDialog(
                (Frame) SwingUtilities.getWindowAncestor(this), "等待大物实验系统登录", true);
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBackground(Theme.BG);
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 12, 18));
        content.add(new JLabel("<html>已在浏览器打开大学物理实验系统（aryun.ustcori.com:6540）。<br>"
                + "请输入账号、密码和验证码登录，<b>跳转到首页（/BaseInfo/Index）后会自动读取会话</b>；<br>"
                + "若已进入首页但未自动继续，可点击下方「我已登录完成」。</html>"),
                BorderLayout.CENTER);
        final boolean[] cancelled = {false};
        final boolean[] manualDone = {false};
        Ui.FlatButton doneBtn = Ui.primary("我已登录完成");
        doneBtn.addActionListener(e -> manualDone[0] = true);
        Ui.FlatButton cancel = Ui.secondary("取消");
        cancel.addActionListener(e -> {
            cancelled[0] = true;
            progress.dispose();
        });
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        footer.add(cancel);
        footer.add(doneBtn);
        content.add(footer, BorderLayout.SOUTH);
        progress.setContentPane(content);
        progress.setSize(520, 200);
        progress.setLocationRelativeTo(this);

        final Process[] proc = new Process[1];
        try {
            proc[0] = BrowserCookieGrabber.openLoginWindow(browser, LabClient.LOGIN_URL);
        } catch (Exception error) {
            Ui.toast(this, "打开浏览器失败：" + Ui.describe(error), "error");
            return;
        }

        Thread worker = new Thread(() -> {
            // 注意：打开登录页就会下发未登录的 ASP.NET_SessionId，
            // 必须等到 URL 真正跳转到 /BaseInfo/Index（或用户手动点「我已登录完成」）后再取 Cookie！
            long deadline = System.currentTimeMillis() + 180_000L;
            boolean landed = false;
            while (!cancelled[0] && System.currentTimeMillis() < deadline) {
                if (manualDone[0]) {
                    landed = true;
                    break;
                }
                List<String> urls = BrowserCookieGrabber.listPages();
                for (String u : urls) {
                    if (u != null && u.toLowerCase(Locale.ROOT).contains("/baseinfo/index")) {
                        landed = true;
                        break;
                    }
                }
                if (landed) {
                    break;
                }
                try {
                    Thread.sleep(700L);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
            String jar = "";
            if (landed && !cancelled[0]) {
                jar = BrowserCookieGrabber.waitForCookieJar(
                        "aryun.ustcori.com", 5_000L, () -> cancelled[0]);
            }
            final String finalCookie = jar;
            SwingUtilities.invokeLater(() -> {
                progress.dispose();
                if (proc[0] != null && proc[0].isAlive()) {
                    try {
                        proc[0].destroy();
                    } catch (Exception ignored) {
                    }
                }
                if (cancelled[0]) {
                    return;
                }
                if (finalCookie == null || !finalCookie.contains("ASP.NET_SessionId=")) {
                    Ui.toast(this, "未读取到已登录的大物实验会话，请确认已成功登录首页", "warning");
                    return;
                }
                prefs.setSecret(KEY_COOKIE, finalCookie);
                Ui.toast(this, "大物实验登录成功，正在同步课表与成绩…", "info");
                syncLab();
            });
        }, "zn-lab-browser");
        worker.setDaemon(true);
        worker.start();
        progress.setVisible(true);
    }

    private void syncLab() {
        String cookie = prefs.getSecret(KEY_COOKIE);
        if (cookie == null || cookie.trim().isEmpty()) {
            browserLogin();
            return;
        }
        Ui.toast(this, "正在同步大物实验课表与成绩…", "info");
        Ui.async(() -> {
            LabClient client = new LabClient(new HttpSession(), cookie);
            if (!client.ready()) {
                throw new IllegalStateException("大物实验会话无效，请重新「浏览器登录」");
            }
            List<LabClient.LabCourse> courses = client.courses();
            List<LabClient.LabSession> allSessions = new ArrayList<>();
            List<LabScoreParser.LabScore> allScores = new ArrayList<>();

            String semId = "";
            try {
                List<LabClient.Semester> sems = client.semesters();
                for (LabClient.Semester s : sems) {
                    if (s.selected) {
                        semId = s.id;
                        break;
                    }
                }
                if (semId.isEmpty() && !sems.isEmpty()) {
                    semId = sems.get(sems.size() - 1).id;
                }
            } catch (Exception ignored) {
            }

            String userId = "";
            List<String> accounts = prefs.accounts();
            if (!accounts.isEmpty()) {
                userId = accounts.get(0);
            }

            for (LabClient.LabCourse course : courses) {
                try {
                    LabClient.CourseWeeks w = client.weeks(course.id);
                    int startW = (w != null && w.startWeek > 0) ? w.startWeek : 1;
                    int endW = (w != null && w.endWeek >= startW) ? w.endWeek : 20;
                    allSessions.addAll(client.sessions(course.id, startW, endW));
                } catch (Exception ignored) {
                }
            }

            // 与手机版 LabActivity 一致：先查 GetStudentScoreList 拿到真正的 scoreCourseId，再拉分项成绩
            if (!semId.isEmpty()) {
                try {
                    List<LabClient.ScoreRow> scoreRows = client.scores(semId, userId);
                    String scoreCourseId = "";
                    for (LabClient.ScoreRow row : scoreRows) {
                        if (row.courseId != null && !row.courseId.isEmpty()) {
                            scoreCourseId = row.courseId;
                            break;
                        }
                    }
                    if (!scoreCourseId.isEmpty()) {
                        List<LabClient.ScoreItem> structures = new ArrayList<>();
                        try {
                            structures = client.scoreStructure(scoreCourseId);
                        } catch (Exception ignored) {
                        }
                        String labJson = client.labScoreJson(semId, scoreCourseId, userId);
                        String showJson = "";
                        try {
                            showJson = client.showScoreJson(scoreCourseId, userId);
                        } catch (Exception ignored) {
                        }
                        allScores.addAll(LabScoreParser.parse(labJson, showJson, structures));
                    }
                } catch (Exception ignored) {
                }
            }
            return new Object[]{allSessions, allScores};
        }, data -> {
            @SuppressWarnings("unchecked")
            List<LabClient.LabSession> sessions = (List<LabClient.LabSession>) data[0];
            @SuppressWarnings("unchecked")
            List<LabScoreParser.LabScore> scores = (List<LabScoreParser.LabScore>) data[1];
            saveSessions(sessions);
            saveScores(scores);
            prefs.set(KEY_UPDATED, String.valueOf(System.currentTimeMillis()));
            render();
            Ui.toast(this, "同步完成：" + sessions.size() + " 场实验，" + scores.size() + " 条成绩",
                    "success");
        }, error -> Ui.toast(this, "同步失败：" + Ui.describe(error) + "（可点「浏览器登录」重试）", "error"));
    }

    /** 一键将大物实验课表合并导入到主课表（先清理旧的 [大物实验] 避免重复）。 */
    private void importToTimetable() {
        List<LabClient.LabSession> sessions = loadSessions();
        if (sessions.isEmpty()) {
            Ui.toast(this, "请先同步大物实验课表", "warning");
            return;
        }
        List<Course> existing = new ArrayList<>();
        String raw = prefs.timetable();
        if (raw != null && !raw.trim().isEmpty()) {
            try {
                JSONArray array = new JSONArray(raw);
                for (int i = 0; i < array.length(); i++) {
                    Course c = Course.fromJson(array.optJSONObject(i));
                    if (c != null && !c.name.startsWith(TAG_PREFIX)) {
                        existing.add(c);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        int added = 0;
        for (LabClient.LabSession s : sessions) {
            if (s.weekday < 1 || s.weekday > 7 || s.week < 1) {
                continue;
            }
            int[] sec = s.sections();
            Course c = new Course(
                    TAG_PREFIX + s.lab,
                    s.teacher,
                    s.room.isEmpty() ? "物理实验中心" : s.room,
                    s.weekday,
                    sec[0],
                    sec[1],
                    "",
                    "",
                    Collections.singletonList(s.week),
                    -1,
                    "大物实验自动导入");
            existing.add(c);
            added++;
        }
        JSONArray out = new JSONArray();
        for (Course c : existing) {
            out.put(c.toJson());
        }
        prefs.setTimetable(out.toString());
        DesktopApp.refreshTimetableAndDashboard();
        Ui.toast(this, "已导入 " + added + " 场大物实验到我的课表", "success");
    }

    /** 供 iPhone 随身版调用：阻塞式同步大物实验课表与分项成绩并写入本地缓存。 */
    static String syncBlocking(DesktopPrefs prefs) throws Exception {
        String cookie = prefs == null ? "" : prefs.getSecret(KEY_COOKIE);
        if (cookie == null || cookie.trim().isEmpty()) {
            throw new IllegalStateException("电脑端尚未登录大物实验，请先在电脑「大物实验」页点浏览器登录");
        }
        LabClient client = new LabClient(new HttpSession(), cookie);
        if (!client.ready()) {
            throw new IllegalStateException("大物实验会话已过期，请在电脑「大物实验」页重新登录");
        }
        List<LabClient.LabCourse> courses = client.courses();
        List<LabClient.LabSession> allSessions = new ArrayList<>();
        List<LabScoreParser.LabScore> allScores = new ArrayList<>();

        String semId = "";
        try {
            List<LabClient.Semester> sems = client.semesters();
            for (LabClient.Semester s : sems) {
                if (s.selected) {
                    semId = s.id;
                    break;
                }
            }
            if (semId.isEmpty() && !sems.isEmpty()) {
                semId = sems.get(sems.size() - 1).id;
            }
        } catch (Exception ignored) {
        }

        String userId = "";
        List<String> accounts = prefs.accounts();
        if (!accounts.isEmpty()) {
            userId = accounts.get(0);
        }

        for (LabClient.LabCourse course : courses) {
            try {
                LabClient.CourseWeeks w = client.weeks(course.id);
                int startW = (w != null && w.startWeek > 0) ? w.startWeek : 1;
                int endW = (w != null && w.endWeek >= startW) ? w.endWeek : 20;
                allSessions.addAll(client.sessions(course.id, startW, endW));
            } catch (Exception ignored) {
            }
        }

        if (!semId.isEmpty()) {
            try {
                List<LabClient.ScoreRow> scoreRows = client.scores(semId, userId);
                String scoreCourseId = "";
                for (LabClient.ScoreRow row : scoreRows) {
                    if (row.courseId != null && !row.courseId.isEmpty()) {
                        scoreCourseId = row.courseId;
                        break;
                    }
                }
                if (!scoreCourseId.isEmpty()) {
                    List<LabClient.ScoreItem> structures = new ArrayList<>();
                    try {
                        structures = client.scoreStructure(scoreCourseId);
                    } catch (Exception ignored) {
                    }
                    String labJson = client.labScoreJson(semId, scoreCourseId, userId);
                    String showJson = "";
                    try {
                        showJson = client.showScoreJson(scoreCourseId, userId);
                    } catch (Exception ignored) {
                    }
                    allScores.addAll(LabScoreParser.parse(labJson, showJson, structures));
                }
            } catch (Exception ignored) {
            }
        }
        saveSessionsStatic(prefs, allSessions);
        saveScoresStatic(prefs, allScores);
        prefs.set(KEY_UPDATED, String.valueOf(System.currentTimeMillis()));
        return "已同步 " + allScores.size() + " 条成绩，" + allSessions.size() + " 场实验";
    }

    private void saveSessions(List<LabClient.LabSession> sessions) {
        saveSessionsStatic(prefs, sessions);
    }

    private static void saveSessionsStatic(DesktopPrefs prefs, List<LabClient.LabSession> sessions) {
        JSONArray array = new JSONArray();
        for (LabClient.LabSession s : sessions) {
            JSONObject obj = new JSONObject();
            obj.put("week", s.week);
            obj.put("weekday", s.weekday);
            obj.put("timePart", s.timePart);
            obj.put("lab", s.lab);
            obj.put("room", s.room);
            obj.put("teacher", s.teacher);
            obj.put("className", s.className);
            array.put(obj);
        }
        prefs.set(KEY_SESSIONS, array.toString());
    }

    private List<LabClient.LabSession> loadSessions() {
        List<LabClient.LabSession> list = new ArrayList<>();
        String raw = prefs.get(KEY_SESSIONS, "");
        if (raw == null || raw.trim().isEmpty()) {
            return list;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                list.add(new LabClient.LabSession(
                        o.optInt("week", 1),
                        o.optInt("weekday", 1),
                        o.optString("timePart", ""),
                        o.optString("lab", ""),
                        o.optString("room", ""),
                        o.optString("teacher", ""),
                        o.optString("className", "")));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private void saveScores(List<LabScoreParser.LabScore> scores) {
        saveScoresStatic(prefs, scores);
    }

    private static void saveScoresStatic(DesktopPrefs prefs, List<LabScoreParser.LabScore> scores) {
        JSONArray array = new JSONArray();
        for (LabScoreParser.LabScore s : scores) {
            JSONObject obj = new JSONObject();
            obj.put("labName", s.labName);
            obj.put("teacher", s.teacher);
            obj.put("weekName", s.weekName);
            obj.put("weeks", s.weeks);
            obj.put("labScore", s.labScore);
            JSONObject parts = new JSONObject();
            for (Map.Entry<String, String> e : s.parts.entrySet()) {
                parts.put(e.getKey(), e.getValue());
            }
            obj.put("parts", parts);
            array.put(obj);
        }
        prefs.set(KEY_SCORES, array.toString());
    }

    private List<LabScoreParser.LabScore> loadScores() {
        List<LabScoreParser.LabScore> list = new ArrayList<>();
        String raw = prefs.get(KEY_SCORES, "");
        if (raw == null || raw.trim().isEmpty()) {
            return list;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                LabScoreParser.LabScore s = new LabScoreParser.LabScore();
                s.labName = o.optString("labName", "");
                s.teacher = o.optString("teacher", "");
                s.weekName = o.optString("weekName", "");
                s.weeks = o.optString("weeks", "");
                s.labScore = o.optString("labScore", "");
                JSONObject parts = o.optJSONObject("parts");
                if (parts != null) {
                    for (String k : parts.keySet()) {
                        s.parts.put(k, parts.optString(k, ""));
                    }
                }
                list.add(s);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private long updatedAt() {
        try {
            return Long.parseLong(prefs.get(KEY_UPDATED, "0"));
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static String formatUpdated(long millis) {
        if (millis <= 0) {
            return "尚未同步";
        }
        return "更新于 " + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }

    private void openUrl(String url) {
        try {
            Desktop.getDesktop().browse(new URI(url));
        } catch (Exception error) {
            Ui.toast(this, "打开浏览器失败：" + Ui.describe(error), "error");
        }
    }
}
