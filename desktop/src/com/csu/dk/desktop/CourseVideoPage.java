package com.csu.dk.desktop;

import org.json.JSONArray;
import org.json.JSONObject;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.Scrollable;
import java.net.URI;
import java.net.http.HttpClient;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 本学期课程视频页（对接中南大学本科生院网上教学服务平台 bkwsfw.csu.edu.cn/portal/user-center）。
 *
 * <p>支持：
 * <ul>
 *   <li>浏览器辅助登录（自动读取 token-portal 会话与当前页视频链接）；</li>
 *   <li>一键拉取本学期所学课程与各节录播视频列表，按课程筛选或关键词搜索；</li>
 *   <li>点击「▶ 观看视频」一键用默认浏览器打开对应录播视频页面。</li>
 * </ul>
 */
final class CourseVideoPage extends JPanel {

    private static final String KEY_COOKIE = CourseVideoClient.KEY_COOKIE;
    private static final String KEY_PORTAL = CourseVideoClient.KEY_PORTAL;
    private static final String KEY_LIST = CourseVideoClient.KEY_LIST;
    private static final String KEY_TERM = CourseVideoClient.KEY_TERM;
    private static final String KEY_UPDATED = CourseVideoClient.KEY_UPDATED;

    private final DesktopPrefs prefs;
    private final JPanel listPanel = new TrackWidthPanel();
    private final JLabel statCourses = new JLabel("0 门");
    private final JLabel statVideos = new JLabel("0 节");
    private final JLabel statTerm = new JLabel("--");
    private final JLabel statStatus = new JLabel("自动登录就绪");
    private JLabel updatedLabel;
    private JComboBox<String> courseFilter;
    private Ui.TextInput searchField;
    private String selectedCourse = "全部课程";
    private boolean syncing = false;
    private boolean autoSyncedOnce = false;

    CourseVideoPage(DesktopPrefs prefs) {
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
        Ui.FlatButton openPortal = Ui.secondary("打开智学中南");
        openPortal.addActionListener(e -> {
            String saved = prefs.get(KEY_PORTAL, "");
            openUrl(saved.isEmpty() ? CourseVideoClient.PORTAL_URL : saved);
        });
        Ui.FlatButton syncBtn = Ui.iconTextButton(Ui.Icon.REFRESH, "同步课程视频", true);
        syncBtn.addActionListener(e -> syncVideos(false));
        actions.add(openPortal);
        actions.add(syncBtn);

        page.add(Ui.header("课程视频", "自动通过统一身份认证平台登录智学中南（netclass.csu.edu.cn），免手动登录获取本学期课程录播", actions),
                BorderLayout.NORTH);

        JPanel stats = new JPanel(new GridLayout(1, 4, Ui.GAP, 0));
        stats.setOpaque(false);
        stats.add(statCard("本学期课程", statCourses, Theme.BRAND));
        stats.add(statCard("录播视频", statVideos, Theme.OK));
        stats.add(statCard("当前学期", statTerm, Theme.TEXT));
        stats.add(statCard("会话状态", statStatus, Theme.TEXT2));

        // 筛选栏
        JPanel filterBar = new JPanel(new BorderLayout(10, 0));
        filterBar.setOpaque(false);
        filterBar.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));

        JPanel filterLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filterLeft.setOpaque(false);
        courseFilter = Ui.combo(new String[]{"全部课程"});
        courseFilter.setPreferredSize(new Dimension(210, 34));
        courseFilter.addActionListener(e -> {
            Object sel = courseFilter.getSelectedItem();
            if (sel != null) {
                selectedCourse = String.valueOf(sel);
                renderListOnly();
            }
        });
        searchField = Ui.input("搜索课程名 / 节次 / 教师…", 220);
        searchField.setPreferredSize(new Dimension(220, 34));
        searchField.addActionListener(e -> renderListOnly());
        Ui.FlatButton searchBtn = Ui.secondary("筛选");
        searchBtn.addActionListener(e -> renderListOnly());
        filterLeft.add(courseFilter);
        filterLeft.add(searchField);
        filterLeft.add(searchBtn);

        updatedLabel = Ui.hint(formatUpdated(updatedAt()));
        filterBar.add(filterLeft, BorderLayout.WEST);
        filterBar.add(updatedLabel, BorderLayout.EAST);

        listPanel.setOpaque(false);
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));

        Ui.RoundPanel card = Ui.card();
        card.add(filterBar, BorderLayout.NORTH);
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
        value.setFont(Ui.display(22));
        value.setForeground(accent);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    void render() {
        List<CourseVideoClient.VideoItem> items = loadVideos();
        Map<String, List<CourseVideoClient.VideoItem>> grouped = CourseVideoClient.groupByCourse(items);
        String cookie = prefs.getSecret(KEY_COOKIE);
        boolean hasSession = cookie != null && !cookie.trim().isEmpty();
        boolean hasCas = resolveCasCredentials() != null;
        String term = prefs.get(KEY_TERM, "");

        statCourses.setText(grouped.size() + " 门");
        statVideos.setText(items.size() + " 节");
        statTerm.setText(term.isEmpty() ? "--" : term);
        if (syncing) {
            statStatus.setText("自动登录同步中…");
            statStatus.setForeground(Theme.BRAND);
        } else if (hasSession) {
            statStatus.setText("已自动登录");
            statStatus.setForeground(Theme.OK);
        } else if (hasCas) {
            statStatus.setText("自动登录就绪");
            statStatus.setForeground(Theme.BRAND);
        } else {
            statStatus.setText("待配置账号");
            statStatus.setForeground(Theme.TEXT3);
        }
        if (updatedLabel != null) {
            updatedLabel.setText(formatUpdated(updatedAt()));
        }

        if (courseFilter != null) {
            String keep = selectedCourse;
            courseFilter.removeAllItems();
            courseFilter.addItem("全部课程");
            for (String course : grouped.keySet()) {
                courseFilter.addItem(course);
            }
            if (grouped.containsKey(keep)) {
                courseFilter.setSelectedItem(keep);
            } else {
                selectedCourse = "全部课程";
                courseFilter.setSelectedItem("全部课程");
            }
        }
        renderListOnly();
    }

    private void renderListOnly() {
        listPanel.removeAll();
        List<CourseVideoClient.VideoItem> items = loadVideos();
        String query = searchField == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);

        List<CourseVideoClient.VideoItem> filtered = new ArrayList<>();
        for (CourseVideoClient.VideoItem item : items) {
            if (!"全部课程".equals(selectedCourse) && !selectedCourse.equals(item.courseName)) {
                continue;
            }
            if (!query.isEmpty()) {
                String hay = (item.courseName + " " + item.title + " " + item.teacher + " "
                        + item.room + " " + item.timeText).toLowerCase(Locale.ROOT);
                if (!hay.contains(query)) {
                    continue;
                }
            }
            filtered.add(item);
        }

        if (filtered.isEmpty()) {
            listPanel.add(Ui.emptyState("▶",
                    syncing ? "正在通过统一身份认证自动获取本学期课程视频…"
                            : (items.isEmpty() ? "暂无本学期课程视频" : "没有匹配的课程视频"),
                    syncing ? "无需手动登录，正在自动拉取智学中南课程录播列表"
                            : (items.isEmpty()
                                    ? "已接入统一身份认证自动登录，打开页面或点击「同步课程视频」即可自动获取本学期课程录播"
                                    : "试试清空搜索词或切换到「全部课程」"),
                    null));
        } else {
            for (CourseVideoClient.VideoItem item : filtered) {
                listPanel.add(videoRow(item));
                listPanel.add(Box.createVerticalStrut(8));
            }
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    /** 宽度始终跟随滚动视口，防止长文本把右侧按钮挤出可视区。 */
    private static final class TrackWidthPanel extends JPanel implements Scrollable {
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
            return 120;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private JComponent videoRow(CourseVideoClient.VideoItem item) {
        final String targetUrl = (item.playUrl == null || item.playUrl.isEmpty())
                ? CourseVideoClient.PORTAL_URL
                : item.playUrl;

        Ui.RoundPanel row = new Ui.RoundPanel(12);
        row.setShadow(false);
        row.setLayout(new BorderLayout(12, 0));
        row.setBorder(BorderFactory.createEmptyBorder(11, 15, 11, 15));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 76));
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JPanel left = new JPanel(new BorderLayout(0, 4));
        left.setOpaque(false);

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        top.setOpaque(false);
        JComponent courseBadge = Ui.badge(item.courseName.isEmpty() ? "课程" : item.courseName, "brand");
        courseBadge.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        top.add(courseBadge);
        JLabel title = new JLabel(item.title.isEmpty() ? "课程录播" : item.title);
        title.setFont(Ui.font(13, true));
        title.setForeground(Theme.TEXT);
        title.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        top.add(title);
        left.add(top, BorderLayout.NORTH);

        StringBuilder meta = new StringBuilder();
        String cleanTime = CourseVideoClient.formatCourseTimeText(item.timeText);
        if (!cleanTime.isEmpty()) {
            meta.append(cleanTime);
        }
        if (!item.teacher.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(item.teacher);
        }
        if (!item.room.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(item.room);
        }
        if (meta.length() == 0) {
            meta.append("点击标题即可跳转智学中南播放课程录播");
        }
        JLabel metaLabel = Ui.hint(meta.toString());
        metaLabel.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 0));
        metaLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        left.add(metaLabel, BorderLayout.SOUTH);
        row.add(left, BorderLayout.CENTER);

        MouseAdapter clickToPlay = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    openUrl(targetUrl);
                }
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                title.setForeground(Theme.BRAND);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                title.setForeground(Theme.TEXT);
            }
        };
        row.addMouseListener(clickToPlay);
        left.addMouseListener(clickToPlay);
        top.addMouseListener(clickToPlay);
        courseBadge.addMouseListener(clickToPlay);
        title.addMouseListener(clickToPlay);
        metaLabel.addMouseListener(clickToPlay);

        Ui.FlatButton watchBtn = Ui.primary("▶ 观看视频");
        watchBtn.addActionListener(e -> openUrl(targetUrl));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 6));
        right.setOpaque(false);
        right.add(watchBtn);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    private String[] resolveCasCredentials() {
        List<String> accounts = prefs.accounts();
        for (String acc : accounts) {
            if (prefs.enabled(acc)) {
                String pwd = prefs.password(acc);
                if (pwd != null && !pwd.isEmpty()) {
                    return new String[]{acc, pwd};
                }
            }
        }
        for (String acc : accounts) {
            String pwd = prefs.password(acc);
            if (pwd != null && !pwd.isEmpty()) {
                return new String[]{acc, pwd};
            }
        }
        return null;
    }

    /** 切换到「课程视频」页时自动通过统一身份认证静默登录并拉取本学期视频（无需手动点击）。 */
    void onPageShown() {
        if (autoSyncedOnce || syncing) {
            return;
        }
        String[] casCred = resolveCasCredentials();
        if (casCred == null) {
            return;
        }
        long age = System.currentTimeMillis() - updatedAt();
        if (loadVideos().isEmpty() || age > 30 * 60_000L) {
            autoSyncedOnce = true;
            syncVideos(true);
        }
    }

    private void syncVideos(boolean silent) {
        if (syncing) {
            return;
        }
        String[] casCred = resolveCasCredentials();
        if (casCred == null) {
            if (!silent) {
                Ui.toast(this, "尚未保存统一身份认证账号密码，请先在「打卡」页添加学号和密码", "warning");
            }
            return;
        }
        syncing = true;
        render();
        if (!silent) {
            Ui.toast(this, "正在通过统一身份认证自动登录并同步课程视频…", "info");
        }
        Ui.async(() -> CourseVideoClient.syncWithAutoLogin(prefs, casCred[0], casCred[1]),
                result -> {
                    syncing = false;
                    render();
                    if (!silent || !result.videos.isEmpty()) {
                        Ui.toast(this, result.note, result.videos.isEmpty() ? "warning" : "success");
                    }
                },
                err -> {
                    syncing = false;
                    render();
                    Ui.toast(this, "自动登录同步失败：" + Ui.describe(err), "error");
                });
    }

    private void saveDomFallback(String domJson) {
        try {
            JSONArray arr = new JSONArray(domJson);
            List<CourseVideoClient.VideoItem> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                CourseVideoClient.VideoItem item = CourseVideoClient.VideoItem.fromJson(arr.optJSONObject(i));
                if (item != null && !item.playUrl.isEmpty()) {
                    list.add(item);
                }
            }
            if (!list.isEmpty()) {
                saveVideos(list);
                prefs.set(KEY_UPDATED, String.valueOf(System.currentTimeMillis()));
            }
        } catch (Exception ignored) {
        }
    }

    private void saveVideos(List<CourseVideoClient.VideoItem> list) {
        JSONArray arr = new JSONArray();
        for (CourseVideoClient.VideoItem item : list) {
            if (item != null) {
                arr.put(item.toJson());
            }
        }
        prefs.set(KEY_LIST, arr.toString());
    }

    private List<CourseVideoClient.VideoItem> loadVideos() {
        List<CourseVideoClient.VideoItem> list = new ArrayList<>();
        String raw = prefs.get(KEY_LIST, "");
        if (raw == null || raw.trim().isEmpty()) {
            return list;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                CourseVideoClient.VideoItem item = CourseVideoClient.VideoItem.fromJson(arr.optJSONObject(i));
                if (item != null) {
                    list.add(item);
                }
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
        return "最近同步：" + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }

    private void openUrl(String url) {
        try {
            Desktop.getDesktop().browse(URI.create(url));
        } catch (Exception err) {
            Ui.toast(this, "无法打开浏览器：" + Ui.describe(err), "error");
        }
    }
}
