package com.csu.dk.desktop;

import com.csu.dk.core.HttpSession;
import com.csu.dk.jwgl.JwglClient;
import com.csu.dk.schedule.Course;
import com.csu.dk.schedule.CoursePalette;
import com.csu.dk.schedule.ScheduleMath;
import com.csu.dk.schedule.JwglKbParser;
import com.csu.dk.schedule.ScheduleParser;
import com.csu.dk.schedule.SectionTimes;
import com.csu.dk.schedule.TimetableLayout;
import org.json.JSONArray;
import org.json.JSONObject;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * 课表页：现代化彩色卡片式周视图（自绘网格）。
 *
 * <p>导入课表只保留一条登录路径：<b>从信息门户（统一身份认证）登录</b>，
 * 登录成功后经教务 SSO 自动取会话并抓课表，不需要教务密码、验证码或复制 Cookie。
 * 本类只负责展示与交互层。
 */
final class TimetablePanel extends JPanel {

    private final DesktopPrefs prefs;
    private List<Course> courses = new ArrayList<>();
    private int week = 1;
    private long firstMonday;
    private SectionTimes sectionTimes = SectionTimes.defaults();

    private final TimetableGridComponent grid = new TimetableGridComponent();
    private final TimetableHeaderComponent header = new TimetableHeaderComponent(grid);
    private JLabel weekLabel;
    private JComboBox<String> weekCombo;
    private JLabel statusLabel;

    private JTextField termField;
    private JwglClient jwglClient;

    TimetablePanel(DesktopPrefs prefs) {
        this.prefs = prefs;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);

        loadFromPrefs();
        week = currentWeek();
        autoSyncFirstMondayIfNeeded();

        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(0, 18, 10, 18));

        JPanel card = new JPanel(new BorderLayout());
        card.setBackground(Theme.SURFACE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER, 1, true),
                BorderFactory.createEmptyBorder(6, 6, 6, 6)));

        grid.setDrawHeader(false);
        grid.setListener(new TimetableGridComponent.Listener() {
            @Override
            public void onCourseClick(Course course, int x, int y) {
                editCourse(course);
            }

            @Override
            public void onEmptyCellClick(int dayOfWeek, int section) {
                addCourse(dayOfWeek, section);
            }

            @Override
            public void onCourseMenu(Course course, int x, int y, String action) {
                handleMenu(course, action);
            }
        });

        JScrollPane scroll = new JScrollPane(grid);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.SURFACE);
        scroll.setColumnHeaderView(header);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        card.add(scroll, BorderLayout.CENTER);

        body.add(buildToolbar(), BorderLayout.NORTH);
        body.add(card, BorderLayout.CENTER);

        add(body, BorderLayout.CENTER);
        add(buildStatusBar(), BorderLayout.SOUTH);

        refreshGrid();
        updateWeekControls();
    }

    // ------------------------------------------------------------------
    // 顶部工具栏
    // ------------------------------------------------------------------

    private JPanel buildToolbar() {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(14, 0, 12, 0));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        JLabel title = new JLabel("我的课表");
        title.setFont(Ui.font(20, true));
        title.setForeground(Theme.TEXT);
        left.add(title);

        weekLabel = new JLabel("第 1 周");
        weekLabel.setFont(Ui.font(13, true));
        weekLabel.setForeground(Theme.BRAND);
        weekLabel.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));
        left.add(weekLabel);

        JButton prev = Ui.iconButton("‹", "上一周");
        prev.addActionListener(e -> switchWeek(-1));
        JButton next = Ui.iconButton("›", "下一周");
        next.addActionListener(e -> switchWeek(1));
        left.add(prev);
        left.add(next);

        weekCombo = new JComboBox<>();
        weekCombo.setFont(Ui.font(13, false));
        weekCombo.setPreferredSize(new java.awt.Dimension(96, 32));
        weekCombo.addActionListener(e -> {
            int index = weekCombo.getSelectedIndex();
            if (index >= 0 && index + 1 != week) {
                week = index + 1;
                refreshGrid();
                updateWeekControls();
            }
        });
        left.add(weekCombo);

        JButton today = Ui.secondary("回到本周");
        today.addActionListener(e -> {
            week = currentWeek();
            refreshGrid();
            updateWeekControls();
        });
        left.add(today);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        JButton add = Ui.primary("+ 新增课程");
        add.addActionListener(e -> addCourse(0, 0));
        JButton importButton = Ui.secondary("导入课表");
        importButton.addActionListener(e -> showImportDialog());
        JButton exportBtn = Ui.secondary("导出日历");
        exportBtn.addActionListener(e -> exportIcs());
        JButton refresh = Ui.secondary("刷新");
        refresh.addActionListener(e -> {
            loadFromPrefs();
            refreshGrid();
            status("已刷新：" + courses.size() + " 门课");
        });
        JButton settings = Ui.secondary("设置");
        settings.addActionListener(e -> openSettings());
        right.add(add);
        right.add(importButton);
        right.add(exportBtn);
        right.add(refresh);
        right.add(settings);

        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildStatusBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Theme.SIDEBAR);
        bar.setBorder(BorderFactory.createEmptyBorder(6, 20, 6, 20));
        statusLabel = new JLabel("就绪");
        statusLabel.setFont(Ui.font(11, false));
        statusLabel.setForeground(Theme.TEXT_HINT);
        bar.add(statusLabel, BorderLayout.WEST);
        JLabel hint = new JLabel("单击空白格新增 · 单击卡片编辑 · 右键更多操作");
        hint.setFont(Ui.font(11, false));
        hint.setForeground(Theme.TEXT_HINT);
        bar.add(hint, BorderLayout.EAST);
        return bar;
    }

    // ------------------------------------------------------------------
    // 数据与刷新
    // ------------------------------------------------------------------

    void reloadFromPrefs() {
        loadFromPrefs();
        week = currentWeek();
        refreshGrid();
        updateWeekControls();
    }

    /** 每次切换到课表页时，若尚未设置开学日期则尝试从教务校历补齐，并确保定位到本周。 */
    void focusCurrentWeek() {
        loadFromPrefs();
        int target = currentWeek();
        if (week != target) {
            week = target;
            refreshGrid();
            updateWeekControls();
        }
        autoSyncFirstMondayIfNeeded();
    }

    private void autoSyncFirstMondayIfNeeded() {
        if (prefs.firstMondayMillis() > 0) {
            return;
        }
        String savedCookie = prefs.getSecret("jwgl.cookie");
        if (savedCookie == null || savedCookie.trim().isEmpty()) {
            return;
        }
        String term = prefs.get("jwgl.term", defaultTerm());
        if (term == null || term.trim().isEmpty()) {
            term = defaultTerm();
        }
        final String finalTerm = term;
        Ui.async(() -> {
            String cal = client().fetchCalendar(savedCookie, finalTerm);
            return JwglKbParser.parseFirstMonday(cal);
        }, fm -> {
            if (fm != null && fm > 0) {
                prefs.setFirstMondayMillis(fm);
                firstMonday = fm;
                week = currentWeek();
                refreshGrid();
                updateWeekControls();
                DesktopApp.refreshTimetableAndDashboard();
            }
        }, ignored -> {
        });
    }

    private void loadFromPrefs() {
        courses = new ArrayList<>();
        String raw = prefs.timetable();
        if (raw != null && !raw.trim().isEmpty()) {
            try {
                JSONArray array = new JSONArray(raw);
                for (int i = 0; i < array.length(); i++) {
                    JSONObject json = array.optJSONObject(i);
                    if (json == null) {
                        continue;
                    }
                    Course course = Course.fromJson(json);
                    if (course != null) {
                        courses.add(course);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        firstMonday = prefs.firstMondayMillis();
        if (firstMonday <= 0) {
            firstMonday = estimateFirstMondayMillis();
        }
        sectionTimes = prefs.sectionTimes();
    }

    /** 未手动设置且尚未拿到教务校历时，按中南大学校历规律估算本学期第 1 周周一（秋季 9 月第一个周一，春季 2 月最后一个周一）。 */
    static long estimateFirstMondayMillis() {
        java.util.Calendar now = java.util.Calendar.getInstance();
        int year = now.get(java.util.Calendar.YEAR);
        int month = now.get(java.util.Calendar.MONTH) + 1;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0);
        cal.set(java.util.Calendar.MINUTE, 0);
        cal.set(java.util.Calendar.SECOND, 0);
        cal.set(java.util.Calendar.MILLISECOND, 0);
        if (month >= 8 || month <= 1) {
            int fallYear = month <= 1 ? year - 1 : year;
            cal.set(fallYear, java.util.Calendar.SEPTEMBER, 1);
            while (cal.get(java.util.Calendar.DAY_OF_WEEK) != java.util.Calendar.MONDAY) {
                cal.add(java.util.Calendar.DAY_OF_MONTH, 1);
            }
        } else {
            cal.set(year, java.util.Calendar.FEBRUARY, 24);
            while (cal.get(java.util.Calendar.DAY_OF_WEEK) != java.util.Calendar.MONDAY) {
                cal.add(java.util.Calendar.DAY_OF_MONTH, 1);
            }
        }
        return cal.getTimeInMillis();
    }

    private void saveCourses() {
        prefs.setTimetable(toJson(courses));
    }

    private int currentWeek() {
        if (firstMonday <= 0) {
            return 1;
        }
        int computed = ScheduleMath.weekOf(firstMonday, System.currentTimeMillis());
        return Math.max(1, Math.min(prefs.timetableTotalWeeks() + 2, computed));
    }

    void refreshGrid() {
        grid.setData(courses, week, sectionTimes, firstMonday,
                prefs.timetableTotalWeeks(), prefs.timetablePeriods(),
                prefs.timetableRowHeight(), prefs.timetableFontSize(),
                prefs.timetableShowTeacher(), prefs.timetableShowWeekend());
        header.revalidate();
        header.repaint();
        if (weekLabel != null) {
            weekLabel.setText("第 " + week + " 周");
        }
        if (weekCombo != null && firstMonday > 0) {
            int total = prefs.timetableTotalWeeks();
            if (weekCombo.getItemCount() != total) {
                weekCombo.removeAllItems();
                for (int i = 1; i <= total; i++) {
                    weekCombo.addItem("第 " + i + " 周");
                }
            }
            if (week - 1 < weekCombo.getItemCount()) {
                weekCombo.setSelectedIndex(week - 1);
            }
        }
    }

    private void updateWeekControls() {
        refreshGrid();
    }

    private void switchWeek(int delta) {
        int next = week + delta;
        if (next < 1) {
            next = 1;
        }
        int total = prefs.timetableTotalWeeks();
        if (next > total) {
            next = total;
        }
        if (next == week) {
            return;
        }
        week = next;
        refreshGrid();
    }

    private void openSettings() {
        TimetableSettingsDialog.show(this, prefs, () -> {
            firstMonday = prefs.firstMondayMillis();
            sectionTimes = prefs.sectionTimes();
            week = currentWeek();
            refreshGrid();
            status("设置已保存");
        });
    }

    // ------------------------------------------------------------------
    // 课程增删改
    // ------------------------------------------------------------------

    private void addCourse(int day, int section) {
        CourseDialog.show(this, null, day, section, week, courses, sectionTimes,
                new CourseDialog.Callback() {
                    @Override
                    public void onSave(Course draft, boolean scopeCurrentWeek, Course existing) {
                        courses.add(draft);
                        saveCourses();
                        refreshGrid();
                        status("已新增：" + draft.name);
                    }

                    @Override
                    public void onDelete(Course existing, boolean scopeCurrentWeek) {
                        // 新增模式不会触发删除
                    }
                });
    }

    private void editCourse(Course course) {
        CourseDialog.show(this, course, course.dayOfWeek, course.startSection, week,
                courses, sectionTimes, new CourseDialog.Callback() {
                    @Override
                    public void onSave(Course draft, boolean scopeCurrentWeek, Course existing) {
                        applySave(existing, draft, scopeCurrentWeek);
                    }

                    @Override
                    public void onDelete(Course existing, boolean scopeCurrentWeek) {
                        applyDelete(existing, scopeCurrentWeek);
                    }
                });
    }

    private void applySave(Course existing, Course draft, boolean scopeCurrent) {
        int index = indexOf(existing);
        if (index < 0) {
            return;
        }
        if (!scopeCurrent) {
            courses.set(index, draft);
        } else if (existing.weeks.isEmpty()) {
            java.util.List<Integer> rest = new ArrayList<>();
            for (int i = 1; i <= prefs.timetableTotalWeeks(); i++) {
                if (i != week) {
                    rest.add(i);
                }
            }
            courses.set(index, rebuild(existing, rest));
            courses.add(rebuild(draft, java.util.Collections.singletonList(week)));
        } else {
            java.util.List<Integer> rest = new ArrayList<>(existing.weeks);
            rest.remove(Integer.valueOf(week));
            if (rest.isEmpty()) {
                courses.remove(index);
            } else {
                courses.set(index, rebuild(existing, rest));
            }
            courses.add(rebuild(draft, java.util.Collections.singletonList(week)));
        }
        saveCourses();
        refreshGrid();
        status("已保存：" + draft.name);
    }

    private void applyDelete(Course existing, boolean scopeCurrent) {
        int index = indexOf(existing);
        if (index < 0) {
            return;
        }
        if (!scopeCurrent) {
            courses.remove(index);
        } else if (existing.weeks.isEmpty()) {
            java.util.List<Integer> rest = new ArrayList<>();
            for (int i = 1; i <= prefs.timetableTotalWeeks(); i++) {
                if (i != week) {
                    rest.add(i);
                }
            }
            courses.set(index, rebuild(existing, rest));
        } else {
            java.util.List<Integer> rest = new ArrayList<>(existing.weeks);
            rest.remove(Integer.valueOf(week));
            if (rest.isEmpty()) {
                courses.remove(index);
            } else {
                courses.set(index, rebuild(existing, rest));
            }
        }
        saveCourses();
        refreshGrid();
        status("已删除：" + existing.name);
    }

    private void handleMenu(Course course, String action) {
        switch (action) {
            case "edit":
                editCourse(course);
                break;
            case "copy":
                copyCourse(course);
                break;
            case "color":
                changeColor(course);
                break;
            case "delete":
                int confirm = JOptionPane.showConfirmDialog(this,
                        "确定删除「" + course.name + "」吗？", "删除课程",
                        JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (confirm == JOptionPane.YES_OPTION) {
                    applyDelete(course, false);
                }
                break;
            default:
                break;
        }
    }

    private void copyCourse(Course course) {
        Course copy = new Course(course.name, course.teacher, course.location,
                course.dayOfWeek, course.startSection, course.endSection,
                course.startTime, course.endTime, new ArrayList<>(course.weeks),
                course.colorIndex, course.note);
        courses.add(copy);
        saveCourses();
        refreshGrid();
        status("已复制：" + course.name);
    }

    private void changeColor(Course course) {
        String[] options = new String[CoursePalette.size() + 1];
        options[0] = "自动（按课程名）";
        for (int i = 0; i < CoursePalette.size(); i++) {
            options[i + 1] = "配色 " + (i + 1) + " · " + CoursePalette.colorName(i);
        }
        Object choice = JOptionPane.showInputDialog(this, "选择课程颜色：", "修改颜色",
                JOptionPane.PLAIN_MESSAGE, null, options,
                options[course.colorIndex >= 0 && course.colorIndex < CoursePalette.size()
                        ? course.colorIndex + 1 : 0]);
        if (choice == null) {
            return;
        }
        int selected = 0;
        for (int i = 0; i < options.length; i++) {
            if (options[i].equals(choice)) {
                selected = i;
                break;
            }
        }
        Course updated = new Course(course.name, course.teacher, course.location,
                course.dayOfWeek, course.startSection, course.endSection,
                course.startTime, course.endTime, new ArrayList<>(course.weeks),
                selected - 1, course.note);
        int index = indexOf(course);
        if (index >= 0) {
            courses.set(index, updated);
            saveCourses();
            refreshGrid();
            status("已更新颜色：" + course.name);
        }
    }

    private int indexOf(Course course) {
        for (int i = 0; i < courses.size(); i++) {
            if (courses.get(i) == course) {
                return i;
            }
        }
        for (int i = 0; i < courses.size(); i++) {
            if (courses.get(i).equals(course)) {
                return i;
            }
        }
        return -1;
    }

    private static Course rebuild(Course source, java.util.List<Integer> weeks) {
        return new Course(source.name, source.teacher, source.location, source.dayOfWeek,
                source.startSection, source.endSection, source.startTime, source.endTime,
                weeks, source.colorIndex, source.note);
    }

    private void status(String text) {
        if (statusLabel != null) {
            statusLabel.setText(text == null || text.isEmpty() ? "就绪" : text);
        }
    }

    /** 导入区控件懒初始化。 */
    private void ensureImportFields() {
        if (termField != null) {
            return;
        }
        termField = Ui.textField(prefs.get("jwgl.term", defaultTerm()));
        termField.setPreferredSize(new Dimension(180, 32));
    }

    /** 导入课表：只保留「从信息门户登录」这一条路。 */
    private void showImportDialog() {
        ensureImportFields();
        final JDialog dialog = new JDialog(
                (java.awt.Frame) SwingUtilities.getWindowAncestor(this), "从信息门户登录", true);
        JPanel content = buildPortalLoginPanel(dialog);
        dialog.setContentPane(content);
        dialog.pack();
        java.awt.Dimension packed = dialog.getSize();
        dialog.setSize(Math.max(560, packed.width), Math.max(300, packed.height));
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    /** 信息门户登录对话框内容（抽成方法便于自检）。 */
    JPanel buildPortalLoginPanel(final JDialog dialog) {
        ensureImportFields();
        JPanel panel = new JPanel();
        panel.setLayout(new javax.swing.BoxLayout(panel, javax.swing.BoxLayout.Y_AXIS));
        panel.setBackground(Theme.BG);
        panel.setBorder(BorderFactory.createEmptyBorder(18, 22, 14, 22));

        JPanel info = new JPanel(new BorderLayout(0, 8));
        info.setOpaque(false);
        info.add(Ui.title("从信息门户登录导入课表"), BorderLayout.NORTH);
        JLabel tip = new JLabel("<html>用 <b>信息门户（统一身份认证）</b>账号登录，登录成功后自动导入课表。<br>"
                + "不需要教务密码、验证码，也不用复制 Cookie。<br><br>"
                + "<span style='color:#6B7280'>已保存信息门户账号时直接自动登录；"
                + "没有保存或需要验证码时，会打开信息门户登录页。</span></html>");
        tip.setFont(Ui.font(13, false));
        tip.setForeground(Theme.TEXT_SUB);
        info.add(tip, BorderLayout.CENTER);
        info.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        panel.add(info);
        panel.add(javax.swing.Box.createVerticalStrut(16));

        JPanel termRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        termRow.setOpaque(false);
        JLabel termLabel = new JLabel("学年学期");
        termLabel.setFont(Ui.font(13, false));
        termRow.add(termLabel);
        termRow.add(termField);
        JLabel termHint = new JLabel("形如 " + defaultTerm());
        termHint.setFont(Ui.font(11, false));
        termHint.setForeground(Theme.TEXT_HINT);
        termRow.add(termHint);
        termRow.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        panel.add(termRow);
        panel.add(javax.swing.Box.createVerticalGlue());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        JButton cancel = Ui.secondary("取消");
        cancel.addActionListener(e -> dialog.dispose());
        JButton login = Ui.primary("从信息门户登录");
        login.addActionListener(e -> {
            String term = termField.getText() == null || termField.getText().trim().isEmpty()
                    ? defaultTerm() : termField.getText().trim();
            dialog.dispose();
            startPortalImport(term);
        });
        footer.add(cancel);
        footer.add(login);
        footer.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        panel.add(footer);
        return panel;
    }

    private static String defaultTerm() {
        java.util.Calendar now = java.util.Calendar.getInstance();
        int year = now.get(java.util.Calendar.YEAR);
        int month = now.get(java.util.Calendar.MONTH) + 1;
        int start = month >= 9 ? year : year - 1;
        int termIndex = month >= 9 ? 1 : (month <= 2 ? 1 : 2);
        return start + "-" + (start + 1) + "-" + termIndex;
    }

    /**
     * 从信息门户登录并导入课表。
     *
     * <p>有已保存的信息门户账号时直接自动登录（CAS → 教务 SSO，一步到位）；
     * 没有账号或登录被拦（例如需要验证码）时，自动打开信息门户登录页，
     * 用户在窗口里登录成功后自动读取教务会话并导入。
     */
    private void startPortalImport(final String term) {
        final String[] account = resolveAccount();
        if (account == null || account[1] == null || account[1].isEmpty()) {
            openPortalLoginWindow(term, "");
            return;
        }
        status("正在通过信息门户登录…");
        final javax.swing.JDialog progress = progressDialog("正在登录信息门户",
                "正在用信息门户账号（" + escapeHtml(account[0]) + "）登录，请稍候…");
        progress.setVisible(true);
        Ui.async(() -> com.csu.dk.jwgl.JwglPortalLogin.login(account[0], account[1]),
                result -> {
                    progress.dispose();
                    if (result != null && result.ok()) {
                        status("信息门户登录成功，正在导入课表…");
                        importWithCookieString(result.cookie, term);
                        return;
                    }
                    String reason = result == null ? "" : result.error;
                    status("自动登录未完成，正在打开信息门户登录页…");
                    openPortalLoginWindow(term, reason);
                },
                error -> {
                    progress.dispose();
                    String message = CheckinService.describe(error);
                    status("信息门户登录失败：" + message);
                    openPortalLoginWindow(term, message);
                });
    }

    /** 非模态进度弹窗（后台任务完成后由回调关闭）。 */
    private javax.swing.JDialog progressDialog(String title, String message) {
        javax.swing.JOptionPane pane = new javax.swing.JOptionPane(message,
                javax.swing.JOptionPane.INFORMATION_MESSAGE);
        javax.swing.JDialog dialog = pane.createDialog(this, title);
        dialog.setModal(false);
        return dialog;
    }

    /**
     * 打开信息门户登录窗口（Edge/Chrome 独立配置），登录成功后自动读取教务会话。
     *
     * @param note 自动登录失败原因（为空表示本来就没有保存账号）
     */
    private void openPortalLoginWindow(final String term, final String note) {
        final String browser = BrowserCookieGrabber.findBrowser();
        if (browser.isEmpty()) {
            status("没有找到 Edge 或 Chrome 浏览器");
            javax.swing.JOptionPane.showMessageDialog(this,
                    "没有找到 Edge 或 Chrome 浏览器，无法打开信息门户登录页。\n\n"
                            + "请安装 Microsoft Edge 后重试。",
                    "未找到浏览器", javax.swing.JOptionPane.WARNING_MESSAGE);
            return;
        }
        final javax.swing.JDialog progress = new javax.swing.JDialog(
                (java.awt.Frame) SwingUtilities.getWindowAncestor(this),
                "从信息门户登录", true);
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBackground(Theme.BG);
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 12, 18));
        String message = "已打开<b>信息门户登录窗口</b>：请用统一身份认证账号登录，"
                + "登录成功后自动导入课表。";
        if (note != null && !note.isEmpty()) {
            message += "<br><br><span style='color:#B45309'>自动登录未完成：" + escapeHtml(note) + "</span>";
        }
        message += "<br><br><span style='color:#6B7280'>不需要教务密码；"
                + "窗口里的登录状态会保留，下次可直接导入。</span>";
        JLabel tip = new JLabel("<html>" + message + "</html>");
        tip.setFont(Ui.font(13, false));
        content.add(tip, BorderLayout.CENTER);

        final boolean[] cancelled = {false};
        JButton cancel = Ui.secondary("取消");
        cancel.addActionListener(e -> {
            cancelled[0] = true;
            progress.dispose();
        });
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        footer.add(cancel);
        content.add(footer, BorderLayout.SOUTH);
        progress.setContentPane(content);
        progress.setSize(520, 240);
        progress.setLocationRelativeTo(this);

        final Process[] processHolder = new Process[1];
        try {
            processHolder[0] = BrowserCookieGrabber.openLoginWindow(
                    browser, com.csu.dk.jwgl.JwglPortalLogin.loginUrl());
        } catch (Exception error) {
            javax.swing.JOptionPane.showMessageDialog(this,
                    "启动信息门户登录窗口失败：\n" + CheckinService.describe(error),
                    "打开失败", javax.swing.JOptionPane.ERROR_MESSAGE);
            return;
        }

        status("信息门户登录窗口已打开，等待登录…");
        final javax.swing.JDialog dialogRef = progress;
        Thread worker = new Thread(() -> {
            String cookieJar = BrowserCookieGrabber.waitForCookieJar(
                    "csujwc.its.csu.edu.cn", 180000L, () -> cancelled[0]);
            final String finalCookie = cookieJar;
            javax.swing.SwingUtilities.invokeLater(() -> {
                dialogRef.dispose();
                if (cancelled[0]) {
                    return;
                }
                closeWindowQuietly(processHolder[0]);
                if (finalCookie.isEmpty()) {
                    status("等待超时：没有读到教务会话");
                    if (resolveAccount() != null) {
                        Object[] options = {"用信息门户账号自动登录", "关闭"};
                        int choice = javax.swing.JOptionPane.showOptionDialog(this,
                                "等待超时（3 分钟），没有读到教务会话。\n\n"
                                        + "可以改用已保存的信息门户账号自动登录"
                                        + "（仍然是信息门户登录，不会用到教务密码）。",
                                "未读到会话", javax.swing.JOptionPane.DEFAULT_OPTION,
                                javax.swing.JOptionPane.WARNING_MESSAGE, null, options, options[0]);
                        if (choice == 0) {
                            startPortalImport(term);
                        }
                        return;
                    }
                    javax.swing.JOptionPane.showMessageDialog(this,
                            "等待超时（3 分钟），没有读到教务会话。\n\n"
                                    + "请确认在信息门户登录窗口里已经登录成功。",
                            "未读到会话", javax.swing.JOptionPane.WARNING_MESSAGE);
                    return;
                }
                status("已读到教务会话，正在导入课表…");
                importWithCookieString(finalCookie, term);
            });
        }, "zn-portal-login");
        worker.setDaemon(true);
        worker.start();
        progress.setVisible(true);
    }

    private static void closeWindowQuietly(Process process) {
        if (process == null || !process.isAlive()) {
            return;
        }
        try {
            process.destroy();
        } catch (Exception ignored) {
        }
    }

    /** 简易 HTML 转义（弹窗里展示账号/原因用）。 */
    private static String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** 已取得教务会话：抓课表 + 校历开学第一周、解析、保存（导入的唯一落库点）。 */
    private void importWithCookieString(final String cookie, final String term) {
        Ui.async(() -> {
            JwglClient client = client();
            String json = client.fetchKbWithCookieHeader(cookie, term);
            prefs.setSecret("jwgl.cookie", cookie);
            long fetchedFirstMonday = 0L;
            try {
                String cal = client.fetchCalendar(cookie, term);
                fetchedFirstMonday = JwglKbParser.parseFirstMonday(cal);
            } catch (Exception ignored) {
            }
            return new Object[]{JwglKbParser.parse(json), Long.valueOf(fetchedFirstMonday)};
        }, data -> {
            JwglKbParser.Result parsed = (JwglKbParser.Result) data[0];
            long fetchedFirstMonday = ((Long) data[1]).longValue();
            if (parsed == null || parsed.courses.isEmpty()) {
                status("课表为空：请检查学期（当前 " + term + "）");
                javax.swing.JOptionPane.showMessageDialog(this,
                        "已读取会话，但课表为空。请检查学期（当前 " + term + "）。",
                        "导入结果", javax.swing.JOptionPane.WARNING_MESSAGE);
                return;
            }
            courses = parsed.courses;
            prefs.setTimetable(toJson(courses));
            prefs.set("jwgl.term", term);
            if (fetchedFirstMonday > 0) {
                prefs.setFirstMondayMillis(fetchedFirstMonday);
                firstMonday = fetchedFirstMonday;
            } else if (firstMonday <= 0) {
                firstMonday = estimateFirstMondayMillis();
            }
            week = currentWeek();
            refreshGrid();
            updateWeekControls();
            DesktopApp.refreshTimetableAndDashboard();
            status("导入成功：" + courses.size() + " 门课 · 当前第 " + week + " 周");
            javax.swing.JOptionPane.showMessageDialog(this,
                    "导入成功：" + courses.size() + " 门课，已自动定位到本周（第 " + week + " 周）。",
                    "导入结果", javax.swing.JOptionPane.INFORMATION_MESSAGE);
        }, error -> {
            status("导入失败：" + CheckinService.describe(error));
            javax.swing.JOptionPane.showMessageDialog(this,
                    "导入失败：\n" + CheckinService.describe(error), "导入失败",
                    javax.swing.JOptionPane.ERROR_MESSAGE);
        });
    }

    private String[] resolveAccount() {
        java.util.List<String> accounts = prefs.accounts();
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

    private JwglClient client() {
        if (jwglClient == null) {
            jwglClient = new JwglClient(new HttpSession());
        }
        return jwglClient;
    }

    /** 将当前学期课表导出为标准 .ics 日历文件（可直接导入 Windows 日历 / Outlook / Apple 日历）。 */
    private void exportIcs() {
        if (courses == null || courses.isEmpty()) {
            Ui.toast(this, "当前没有可导出的课程", "warning");
            return;
        }
        javax.swing.JFileChooser chooser = new javax.swing.JFileChooser();
        chooser.setDialogTitle("导出课表为 .ics 日历文件");
        chooser.setSelectedFile(new java.io.File("中南大学课表.ics"));
        if (chooser.showSaveDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        java.io.File out = chooser.getSelectedFile();
        if (!out.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".ics")) {
            out = new java.io.File(out.getParentFile(), out.getName() + ".ics");
        }
        long baseMonday = firstMonday > 0 ? firstMonday : estimateFirstMondayMillis();
        int totalWeeks = prefs.timetableTotalWeeks();
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyyMMdd'T'HHmmss");
        StringBuilder sb = new StringBuilder();
        sb.append("BEGIN:VCALENDAR\r\n");
        sb.append("VERSION:2.0\r\n");
        sb.append("PRODID:-//ZhongnanGuanjia//CampusOS//CN\r\n");
        sb.append("X-WR-CALNAME:中南大学课表\r\n");
        sb.append("X-WR-TIMEZONE:Asia/Shanghai\r\n");
        int count = 0;
        for (Course c : courses) {
            List<Integer> weeks = c.weeks.isEmpty() ? rangeWeeks(totalWeeks) : c.weeks;
            String startHM = sectionTimes.start(c.startSection);
            String endHM = sectionTimes.end(c.endSection);
            int[] sHm = parseHm(startHM, 8, 0);
            int[] eHm = parseHm(endHM, sHm[0] + 1, 40);
            for (Integer w : weeks) {
                if (w == null || w < 1) {
                    continue;
                }
                java.util.Calendar cal = java.util.Calendar.getInstance();
                cal.setTimeInMillis(baseMonday);
                cal.add(java.util.Calendar.DAY_OF_YEAR, (w - 1) * 7 + (c.dayOfWeek - 1));
                cal.set(java.util.Calendar.HOUR_OF_DAY, sHm[0]);
                cal.set(java.util.Calendar.MINUTE, sHm[1]);
                cal.set(java.util.Calendar.SECOND, 0);
                String dtStart = fmt.format(cal.getTime());
                cal.set(java.util.Calendar.HOUR_OF_DAY, eHm[0]);
                cal.set(java.util.Calendar.MINUTE, eHm[1]);
                String dtEnd = fmt.format(cal.getTime());

                sb.append("BEGIN:VEVENT\r\n");
                sb.append("UID:csu-").append(count).append("-").append(System.currentTimeMillis()).append("@zhongnan\r\n");
                sb.append("DTSTART;TZID=Asia/Shanghai:").append(dtStart).append("\r\n");
                sb.append("DTEND;TZID=Asia/Shanghai:").append(dtEnd).append("\r\n");
                sb.append("SUMMARY:").append(icsEscape(c.name)).append("\r\n");
                if (!c.location.isEmpty()) {
                    sb.append("LOCATION:").append(icsEscape(c.location)).append("\r\n");
                }
                String desc = (c.teacher.isEmpty() ? "" : "教师：" + c.teacher + " ")
                        + "第" + c.startSection + "-" + c.endSection + "节 · 第" + w + "周";
                sb.append("DESCRIPTION:").append(icsEscape(desc)).append("\r\n");
                sb.append("END:VEVENT\r\n");
                count++;
            }
        }
        sb.append("END:VCALENDAR\r\n");
        try {
            java.nio.file.Files.write(out.toPath(), sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Ui.toast(this, "已导出 " + count + " 节课程到 " + out.getName(), "success");
        } catch (Exception error) {
            Ui.toast(this, "导出失败：" + Ui.describe(error), "error");
        }
    }

    private static List<Integer> rangeWeeks(int total) {
        List<Integer> list = new ArrayList<>();
        for (int i = 1; i <= total; i++) {
            list.add(i);
        }
        return list;
    }

    private static int[] parseHm(String hhmm, int defH, int defM) {
        if (hhmm != null && hhmm.contains(":")) {
            try {
                String[] p = hhmm.trim().split(":");
                return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])};
            } catch (Exception ignored) {
            }
        }
        return new int[]{defH, defM};
    }

    private static String icsEscape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n");
    }

    private static String toJson(List<Course> list) {
        JSONArray array = new JSONArray();
        for (Course course : list) {
            if (course != null) {
                array.put(course.toJson());
            }
        }
        return array.toString();
    }
}
