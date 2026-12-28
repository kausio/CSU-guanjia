package com.csu.dk.desktop;

import com.csu.dk.core.HttpSession;
import com.csu.dk.lms.LmsClient;
import com.csu.dk.lms.LmsParser;
import org.json.JSONArray;
import org.json.JSONObject;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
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
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 畅课平台页（移植自手机版 4.9.6 LmsActivity，并支持桌面端浏览课程与课件下载）。
 *
 * <p>支持：
 * <ul>
 *   <li>一键同步畅课待办作业与我的课程（静默统一认证，失败时自动引导浏览器登录）；</li>
 *   <li>查看作业截止倒计时；</li>
 *   <li>浏览课程列表、查看课程课件并通过默认浏览器下载。</li>
 * </ul>
 */
final class LmsPage extends JPanel {

    private static final String KEY_COURSES = "lms.courses";

    private static final class CoursewareEntry {
        final String courseName;
        final LmsClient.LmsCourseware file;

        CoursewareEntry(String courseName, LmsClient.LmsCourseware file) {
            this.courseName = courseName;
            this.file = file;
        }
    }

    private final DesktopPrefs prefs;
    private final LmsTodoStore todoStore;
    private final JPanel listPanel = new JPanel();
    private final JLabel statTodos = new JLabel("0");
    private final JLabel statSoon = new JLabel("0");
    private final JLabel statCourses = new JLabel("0");
    private JLabel updatedLabel;
    private String activeTab = "todos";
    private final List<CoursewareEntry> loadedCourseware = new ArrayList<>();
    private boolean loadingCourseware;

    LmsPage(DesktopPrefs prefs) {
        this.prefs = prefs;
        this.todoStore = new LmsTodoStore(prefs);
        setLayout(new BorderLayout());
        setOpaque(false);
        build();
    }

    private void build() {
        removeAll();
        JPanel page = Ui.page();

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        Ui.FlatButton openWeb = Ui.secondary("打开畅课网页");
        openWeb.addActionListener(event -> openUrl(LmsClient.BASE + "/user/index"));
        Ui.FlatButton batchDl = Ui.secondary("批量下载课件");
        batchDl.addActionListener(event -> batchDownloadCourseware());
        Ui.FlatButton browserLogin = Ui.secondary("浏览器登录");
        browserLogin.addActionListener(event -> startBrowserLogin());
        Ui.FlatButton sync = Ui.iconTextButton(Ui.Icon.REFRESH, "一键同步", true);
        sync.addActionListener(event -> syncAll());
        actions.add(openWeb);
        actions.add(batchDl);
        actions.add(browserLogin);
        actions.add(sync);

        page.add(Ui.header("畅课平台", "TronClass 待办作业、课程列表与课件下载", actions),
                BorderLayout.NORTH);

        JPanel stats = new JPanel(new GridLayout(1, 3, Ui.GAP, 0));
        stats.setOpaque(false);
        stats.add(statCard("待办作业", statTodos, Theme.BRAND));
        stats.add(statCard("72 小时内截止", statSoon, Theme.WARN));
        stats.add(statCard("已同步课程", statCourses, Theme.OK));

        JPanel tabsRow = new JPanel(new BorderLayout());
        tabsRow.setOpaque(false);
        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tabs.setOpaque(false);
        String[][] options = {{"todos", "待办作业"}, {"courses", "我的课程"}, {"courseware", "畅课课件"}};
        for (String[] option : options) {
            boolean active = option[0].equals(activeTab);
            Ui.FlatButton button = active ? Ui.primary(option[1]) : Ui.secondary(option[1]);
            button.addActionListener(event -> {
                activeTab = option[0];
                build();
                if ("courseware".equals(activeTab) && loadedCourseware.isEmpty() && !loadingCourseware) {
                    loadAllCourseware();
                }
            });
            tabs.add(button);
        }
        updatedLabel = Ui.hint(formatUpdated(todoStore.updatedAt()));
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
        value.setFont(Ui.display(26));
        value.setForeground(accent);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    void render() {
        List<LmsParser.Todo> todos = todoStore.todos();
        List<LmsClient.LmsCourse> courses = loadCourses();

        int pending = 0;
        int soon = 0;
        for (LmsParser.Todo todo : todos) {
            if (!todo.overdue()) {
                pending++;
                Long hours = todo.hoursLeft();
                if (hours != null && hours <= 72L) {
                    soon++;
                }
            }
        }
        statTodos.setText(String.valueOf(pending));
        statSoon.setText(String.valueOf(soon));
        statCourses.setText(String.valueOf(courses.size()));
        if (updatedLabel != null) {
            updatedLabel.setText(formatUpdated(todoStore.updatedAt()));
        }

        listPanel.removeAll();
        if ("courseware".equals(activeTab)) {
            if (loadingCourseware) {
                listPanel.add(Ui.loadingState("正在拉取各课程的畅课课件…"));
            } else if (loadedCourseware.isEmpty()) {
                Ui.FlatButton fetchBtn = Ui.primary("加载全部课件");
                fetchBtn.addActionListener(e -> loadAllCourseware());
                listPanel.add(Ui.emptyState("📄", "尚未加载畅课课件",
                        "点击下方按钮拉取已同步课程下的全部 PPT / PDF / 讲义附件", fetchBtn));
            } else {
                for (CoursewareEntry entry : loadedCourseware) {
                    listPanel.add(coursewareRow(entry));
                    listPanel.add(Box.createVerticalStrut(6));
                }
            }
        } else if ("courses".equals(activeTab)) {
            if (courses.isEmpty()) {
                listPanel.add(Ui.emptyState("▤", "暂无畅课课程",
                        "点击右上角「一键同步」或「浏览器登录」拉取课程列表", null));
            } else {
                for (LmsClient.LmsCourse course : courses) {
                    listPanel.add(courseRow(course));
                    listPanel.add(Box.createVerticalStrut(6));
                }
            }
        } else {
            if (todos.isEmpty()) {
                listPanel.add(Ui.emptyState("✓", "暂无畅课待办",
                        "点击右上角「一键同步」刷新畅课作业与测验", null));
            } else {
                for (LmsParser.Todo todo : todos) {
                    listPanel.add(todoRow(todo));
                    listPanel.add(Box.createVerticalStrut(6));
                }
            }
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    private JComponent todoRow(LmsParser.Todo todo) {
        Ui.RoundPanel row = new Ui.RoundPanel(10);
        row.setFill(todo.overdue() ? Theme.HOVER : Theme.SURFACE);
        row.setShadow(false);
        row.setStroke(Theme.BORDER);
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 68));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));

        JPanel titleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        titleRow.setOpaque(false);
        if (!todo.type.isEmpty()) {
            titleRow.add(Ui.badge(typeLabel(todo.type), "brand"));
        }
        JLabel title = new JLabel(todo.title);
        title.setFont(Ui.font(13, true));
        title.setForeground(todo.overdue() ? Theme.TEXT3 : Theme.TEXT);
        titleRow.add(title);
        left.add(titleRow);
        left.add(Box.createVerticalStrut(3));

        String due = todo.endTimeMillis > 0
                ? "截止 " + LmsParser.formatDeadline(todo.endTimeMillis) : "无截止时间";
        String subText = (todo.courseName.isEmpty() ? "畅课课程" : todo.courseName) + " · " + due;
        left.add(Ui.hint(subText));
        row.add(left, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        Long hours = todo.hoursLeft();
        if (hours != null) {
            if (hours < 0) {
                right.add(Ui.badge("已过期", "neutral"));
            } else if (hours <= 24) {
                right.add(Ui.badge("剩 " + Math.max(1L, hours) + " 小时", "error"));
            } else if (hours <= 72) {
                right.add(Ui.badge("剩 " + (hours / 24) + " 天", "warning"));
            } else {
                right.add(Ui.badge("剩 " + (hours / 24) + " 天", "success"));
            }
        }
        row.add(right, BorderLayout.EAST);
        return row;
    }

    private JComponent courseRow(LmsClient.LmsCourse course) {
        Ui.RoundPanel row = new Ui.RoundPanel(10);
        row.setFill(Theme.SURFACE);
        row.setShadow(false);
        row.setStroke(Theme.BORDER);
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        JLabel name = new JLabel(course.name);
        name.setFont(Ui.font(13, true));
        name.setForeground(Theme.TEXT);
        left.add(name);
        left.add(Ui.hint("课程编号 #" + course.id));
        row.add(left, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        Ui.FlatButton files = Ui.secondary("查看课件");
        files.addActionListener(event -> showCoursewareDialog(course));
        Ui.FlatButton open = Ui.textButton("网页打开");
        open.addActionListener(event -> openUrl(LmsClient.BASE + "/course/" + course.id + "/content#/"));
        right.add(files);
        right.add(open);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    private JComponent coursewareRow(CoursewareEntry entry) {
        Ui.RoundPanel row = new Ui.RoundPanel(10);
        row.setFill(Theme.SURFACE);
        row.setShadow(false);
        row.setStroke(Theme.BORDER);
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        JPanel titleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        titleRow.setOpaque(false);
        titleRow.add(Ui.badge(entry.courseName, "brand"));
        JLabel name = new JLabel(entry.file.name);
        name.setFont(Ui.font(13, true));
        name.setForeground(Theme.TEXT);
        titleRow.add(name);
        left.add(titleRow);
        left.add(Box.createVerticalStrut(3));
        String sub = (entry.file.activityTitle.isEmpty() ? "课程资料" : entry.file.activityTitle)
                + (entry.file.sizeText().isEmpty() ? "" : " · " + entry.file.sizeText());
        left.add(Ui.hint(sub));
        row.add(left, BorderLayout.CENTER);

        Ui.FlatButton dl = Ui.secondary("下载课件");
        dl.addActionListener(event -> downloadCourseware(entry.file));
        row.add(dl, BorderLayout.EAST);
        return row;
    }

    private void loadAllCourseware() {
        String cookie = prefs.getSecret("lms.cookie");
        if (cookie == null || cookie.isEmpty()) {
            Ui.toast(this, "请先点右上角「一键同步」或「浏览器登录」畅课", "warning");
            return;
        }
        List<LmsClient.LmsCourse> courses = loadCourses();
        loadingCourseware = true;
        render();
        Ui.async(() -> {
            LmsClient client = new LmsClient(new HttpSession(), cookie);
            List<LmsClient.LmsCourse> targetCourses = courses.isEmpty() ? client.myCourses() : courses;
            if (courses.isEmpty() && !targetCourses.isEmpty()) {
                saveCourses(targetCourses);
            }
            List<CoursewareEntry> all = new ArrayList<>();
            for (LmsClient.LmsCourse c : targetCourses) {
                try {
                    for (LmsClient.LmsCourseware cw : client.courseware(c.id)) {
                        all.add(new CoursewareEntry(c.name, cw));
                    }
                } catch (Exception ignored) {
                }
            }
            return all;
        }, result -> {
            loadingCourseware = false;
            loadedCourseware.clear();
            loadedCourseware.addAll(result);
            render();
            Ui.toast(this, "已加载 " + result.size() + " 份畅课课件", "success");
        }, error -> {
            loadingCourseware = false;
            render();
            Ui.toast(this, "加载课件失败：" + Ui.describe(error), "error");
        });
    }

    private void showCoursewareDialog(LmsClient.LmsCourse course) {
        String cookie = prefs.getSecret("lms.cookie");
        if (cookie == null || cookie.isEmpty()) {
            Ui.toast(this, "请先同步或登录畅课", "warning");
            return;
        }
        Ui.toast(this, "正在读取《" + course.name + "》课件…", "info");
        Ui.async(() -> {
            LmsClient client = new LmsClient(new HttpSession(), cookie);
            List<LmsClient.LmsModule> modules = client.modules(course.id);
            List<LmsClient.LmsCourseware> items = client.courseware(course.id);
            Map<String, String> modNames = new LinkedHashMap<>();
            for (LmsClient.LmsModule module : modules) {
                modNames.put(module.id, module.name);
            }
            return new Object[]{modNames, items};
        }, data -> {
            @SuppressWarnings("unchecked")
            Map<String, String> modNames = (Map<String, String>) data[0];
            @SuppressWarnings("unchecked")
            List<LmsClient.LmsCourseware> items = (List<LmsClient.LmsCourseware>) data[1];
            openCoursewareModal(course, modNames, items);
        }, error -> Ui.toast(this, "读取课件失败：" + Ui.describe(error), "error"));
    }

    private void openCoursewareModal(LmsClient.LmsCourse course,
                                     Map<String, String> modNames,
                                     List<LmsClient.LmsCourseware> items) {
        JDialog dialog = new JDialog((Frame) SwingUtilities.getWindowAncestor(this),
                "课件列表 · " + course.name, true);
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(Theme.BG);
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));

        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        if (items.isEmpty()) {
            list.add(Ui.emptyState("◌", "暂无课件", "该课程下没有可展示的课件附件", null));
        } else {
            for (LmsClient.LmsCourseware file : items) {
                Ui.RoundPanel item = new Ui.RoundPanel(8);
                item.setFill(Theme.SURFACE);
                item.setShadow(false);
                item.setStroke(Theme.BORDER);
                item.setLayout(new BorderLayout(8, 0));
                item.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
                item.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));

                JPanel info = new JPanel();
                info.setOpaque(false);
                info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
                JLabel title = new JLabel(file.name);
                title.setFont(Ui.font(13, true));
                title.setForeground(Theme.TEXT);
                String mod = modNames.getOrDefault(file.moduleId, file.activityTitle);
                String sub = (mod == null || mod.isEmpty() ? "" : mod + " · ") + file.sizeText();
                info.add(title);
                info.add(Ui.hint(sub));
                item.add(info, BorderLayout.CENTER);

                Ui.FlatButton dl = Ui.secondary("下载");
                dl.addActionListener(event -> downloadCourseware(file));
                item.add(dl, BorderLayout.EAST);
                list.add(item);
                list.add(Box.createVerticalStrut(6));
            }
        }

        root.add(Ui.listScroll(list), BorderLayout.CENTER);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        Ui.FlatButton close = Ui.secondary("关闭");
        close.addActionListener(e -> dialog.dispose());
        footer.add(close);
        root.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.setSize(620, 460);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    /** 按课程分目录批量下载全部畅课课件到本地文件夹。 */
    private void batchDownloadCourseware() {
        final String cookie = prefs.getSecret("lms.cookie");
        if (cookie == null || cookie.isEmpty()) {
            Ui.toast(this, "请先同步或登录畅课", "warning");
            return;
        }
        javax.swing.JFileChooser chooser = new javax.swing.JFileChooser();
        chooser.setDialogTitle("选择课件保存目录（将按课程名自动建文件夹）");
        chooser.setFileSelectionMode(javax.swing.JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showSaveDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        final java.io.File targetRoot = chooser.getSelectedFile();
        final JDialog progress = new JDialog((Frame) SwingUtilities.getWindowAncestor(this),
                "正在批量下载畅课课件", false);
        final JLabel status = new JLabel("正在读取课程与课件列表…", SwingConstants.CENTER);
        status.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        progress.add(status);
        progress.setSize(460, 130);
        progress.setLocationRelativeTo(this);
        progress.setVisible(true);

        Thread worker = new Thread(() -> {
            int ok = 0;
            int skipped = 0;
            int failed = 0;
            try {
                LmsClient lms = new LmsClient(new HttpSession(), cookie);
                List<CoursewareEntry> entries = new ArrayList<>(loadedCourseware);
                if (entries.isEmpty()) {
                    List<LmsClient.LmsCourse> courses = loadCourses();
                    if (courses.isEmpty()) {
                        courses = lms.myCourses();
                        saveCourses(courses);
                    }
                    for (LmsClient.LmsCourse c : courses) {
                        try {
                            for (LmsClient.LmsCourseware cw : lms.courseware(c.id)) {
                                entries.add(new CoursewareEntry(c.name, cw));
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }
                java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
                        .followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
                        .connectTimeout(java.time.Duration.ofSeconds(15))
                        .build();
                int total = entries.size();
                for (int i = 0; i < total; i++) {
                    CoursewareEntry entry = entries.get(i);
                    final int idx = i + 1;
                    final String label = "正在下载 (" + idx + "/" + total + ")：" + entry.file.name;
                    SwingUtilities.invokeLater(() -> status.setText(label));
                    try {
                        java.io.File courseDir = new java.io.File(targetRoot, sanitizeFileName(entry.courseName));
                        if (!courseDir.exists()) {
                            courseDir.mkdirs();
                        }
                        java.io.File dest = new java.io.File(courseDir, sanitizeFileName(entry.file.name));
                        if (dest.isFile() && dest.length() > 0) {
                            skipped++;
                            continue;
                        }
                        String directUrl = lms.uploadUrl(entry.file.uploadId);
                        java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder()
                                .uri(URI.create(directUrl))
                                .timeout(java.time.Duration.ofSeconds(60))
                                .GET().build();
                        java.net.http.HttpResponse<java.nio.file.Path> resp = http.send(req,
                                java.net.http.HttpResponse.BodyHandlers.ofFile(dest.toPath()));
                        if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                            ok++;
                        } else {
                            dest.delete();
                            failed++;
                        }
                    } catch (Exception err) {
                        failed++;
                    }
                }
            } catch (Exception err) {
                failed++;
            }
            final int fOk = ok;
            final int fSkip = skipped;
            final int fFail = failed;
            SwingUtilities.invokeLater(() -> {
                progress.dispose();
                Ui.toast(this, "批量下载完成：成功 " + fOk + "，已存在跳过 " + fSkip
                        + (fFail > 0 ? "，失败 " + fFail : ""), fOk > 0 || fSkip > 0 ? "success" : "warning");
                try {
                    Desktop.getDesktop().open(targetRoot);
                } catch (Exception ignored) {
                }
            });
        }, "zn-lms-batch-dl");
        worker.setDaemon(true);
        worker.start();
    }

    private static String sanitizeFileName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "untitled";
        }
        return name.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private void downloadCourseware(LmsClient.LmsCourseware file) {
        String cookie = prefs.getSecret("lms.cookie");
        if (cookie == null || cookie.isEmpty()) {
            Ui.toast(this, "畅课会话无效，请重新同步", "warning");
            return;
        }
        Ui.toast(this, "正在获取下载链接…", "info");
        Ui.async(() -> new LmsClient(new HttpSession(), cookie).uploadUrl(file.uploadId),
                this::openUrl,
                error -> Ui.toast(this, "获取下载链接失败：" + Ui.describe(error), "error"));
    }

    private void syncAll() {
        String[] account = LoginCenter.resolveAccount(prefs);
        String savedCookie = prefs.getSecret("lms.cookie");
        if ((savedCookie == null || savedCookie.isEmpty()) && account == null) {
            startBrowserLogin();
            return;
        }
        Ui.toast(this, "正在同步畅课待办与课程…", "info");
        Ui.async(() -> {
            LmsTodoStore.SyncResult todoResult;
            if (account != null) {
                todoResult = todoStore.sync(account[0], account[1]);
            } else {
                todoResult = todoStore.fetchWithCookie(savedCookie);
            }
            if (!todoResult.ok) {
                return todoResult;
            }
            String cookie = prefs.getSecret("lms.cookie");
            if (cookie != null && !cookie.isEmpty()) {
                try {
                    LmsClient client = new LmsClient(new HttpSession(), cookie);
                    List<LmsClient.LmsCourse> courses = client.myCourses();
                    saveCourses(courses);
                } catch (Exception ignored) {
                }
            }
            return todoResult;
        }, result -> {
            if (result.ok) {
                render();
                Ui.toast(this, result.message, "success");
            } else {
                Ui.toast(this, "自动同步失败：" + result.message + "，可点「浏览器登录」", "warning");
            }
        }, error -> Ui.toast(this, "同步异常：" + Ui.describe(error), "error"));
    }

    private void startBrowserLogin() {
        JDialog progress = new JDialog((Frame) SwingUtilities.getWindowAncestor(this),
                "等待畅课登录", false);
        progress.setSize(380, 120);
        progress.setLocationRelativeTo(this);
        progress.add(new JLabel("已在浏览器打开畅课登录页，请完成登录（最多等 3 分钟）…",
                SwingConstants.CENTER));
        progress.setVisible(true);
        Thread worker = new Thread(() -> LmsBrowserLogin.loginInBrowser(prefs, (cookie, error) ->
                SwingUtilities.invokeLater(() -> {
                    progress.dispose();
                    if (cookie == null || cookie.isEmpty()) {
                        Ui.toast(this, "登录未完成：" + error, "error");
                        return;
                    }
                    syncWithCookie(cookie);
                })), "zn-lms-browser");
        worker.setDaemon(true);
        worker.start();
    }

    private void syncWithCookie(String cookie) {
        Ui.async(() -> {
            LmsTodoStore.SyncResult todoResult = todoStore.fetchWithCookie(cookie);
            try {
                LmsClient client = new LmsClient(new HttpSession(), cookie);
                saveCourses(client.myCourses());
            } catch (Exception ignored) {
            }
            return todoResult;
        }, result -> {
            render();
            Ui.toast(this, result.ok ? result.message : "同步失败：" + result.message,
                    result.ok ? "success" : "error");
        }, error -> Ui.toast(this, "同步异常：" + Ui.describe(error), "error"));
    }

    private void saveCourses(List<LmsClient.LmsCourse> courses) {
        JSONArray array = new JSONArray();
        if (courses != null) {
            for (LmsClient.LmsCourse course : courses) {
                JSONObject obj = new JSONObject();
                obj.put("id", course.id);
                obj.put("name", course.name);
                array.put(obj);
            }
        }
        prefs.set(KEY_COURSES, array.toString());
    }

    private List<LmsClient.LmsCourse> loadCourses() {
        List<LmsClient.LmsCourse> list = new ArrayList<>();
        String raw = prefs.get(KEY_COURSES, "");
        if (raw == null || raw.trim().isEmpty()) {
            return list;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String id = obj.optString("id", "");
                String name = obj.optString("name", "");
                if (!id.isEmpty() && !name.isEmpty()) {
                    list.add(new LmsClient.LmsCourse(id, name));
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private void openUrl(String url) {
        try {
            Desktop.getDesktop().browse(new URI(url));
        } catch (Exception error) {
            Ui.toast(this, "打开浏览器失败：" + Ui.describe(error), "error");
        }
    }

    private static String typeLabel(String type) {
        if ("homework".equalsIgnoreCase(type)) {
            return "作业";
        }
        if ("exam".equalsIgnoreCase(type) || "quiz".equalsIgnoreCase(type)) {
            return "测验";
        }
        return type;
    }

    private static String formatUpdated(long millis) {
        if (millis <= 0) {
            return "尚未同步";
        }
        return "更新于 " + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }
}
