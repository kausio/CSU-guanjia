package com.csu.dk.desktop;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JMenuItem;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 应用外壳：左侧导航栏 + 顶部操作栏 + 主内容区。
 *
 * <p>导航分组、折叠状态、当前用户与版本信息统一由本类管理；页面通过 {@link #register} 注册。
 */
final class Shell extends JPanel {

    /** 导航分组。 */
    private static final class Group {
        final String title;
        final List<String> pageIds = new ArrayList<>();

        Group(String title) {
            this.title = title;
        }
    }

    /** 页面定义。 */
    static final class Page {
        final String id;
        final String title;
        final String description;
        final Ui.Icon icon;
        final JComponent component;

        Page(String id, String title, String description, Ui.Icon icon, JComponent component) {
            this.id = id;
            this.title = title;
            this.description = description;
            this.icon = icon;
            this.component = component;
        }
    }

    private static final int SIDEBAR_COLLAPSED_W = 68;
    private static final int SIDEBAR_EXPANDED_W = 216;

    private final DesktopPrefs prefs;
    private final JFrame frame;
    private final Map<String, Page> pages = new LinkedHashMap<>();
    private final Map<String, JButton> navButtons = new LinkedHashMap<>();
    private final List<Group> groups = new ArrayList<>();

    private final TransitionPane content = new TransitionPane();
    private final JPanel sidebar = new JPanel(new BorderLayout()) {
        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            Theme.paintGlassSurface(g, 0, 0, getWidth(), getHeight(), 22, true, null, Theme.glassRim());
            g.dispose();
            super.paintComponent(graphics);
        }
    };
    private final JPanel navBox = new JPanel();
    private final JLabel topTitle = new JLabel("首页");
    private final JLabel topBreadcrumb = new JLabel("概览");
    private final JLabel userLabel = new JLabel();
    private final JLabel userStatus = new JLabel();
    private final JLabel versionLabel = new JLabel();
    private JLabel topAuthBadge;
    private JTextField searchField;
    private Ui.IconButton themeButton;
    private String currentId = "dashboard";
    private boolean collapsed;
    private javax.swing.Timer sidebarAnim;

    Shell(JFrame frame, DesktopPrefs prefs) {
        this.frame = frame;
        this.prefs = prefs;
        this.collapsed = prefs.uiSidebarCollapsed();
        setLayout(new BorderLayout());
        setOpaque(true);
        setBackground(Theme.BG);

        add(buildSidebar(), BorderLayout.WEST);
        add(buildMain(), BorderLayout.CENTER);

        Theme.onChanged(this::applyTheme);
        Theme.onChanged(this::refreshVisiblePages);
        installShortcuts();
        applyTheme();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        Theme.paintLiquidCanvas(g, getWidth(), getHeight());
        g.dispose();
    }

    /** 全局快捷键：Ctrl/Cmd+K 聚焦搜索框，Ctrl/Cmd+R 刷新当前数据视图。 */
    private void installShortcuts() {
        int shortcutMask = java.awt.Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        javax.swing.InputMap im = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        javax.swing.ActionMap am = getActionMap();
        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_K,
                shortcutMask), "focusSearch");
        am.put("focusSearch", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (searchField != null) {
                    searchField.requestFocusInWindow();
                    searchField.selectAll();
                }
            }
        });
        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_R,
                shortcutMask), "refreshView");
        am.put("refreshView", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                DesktopApp.refreshTimetableAndDashboard();
                refreshUser();
                Ui.toast(Shell.this, Theme.IS_MAC ? "已刷新数据视图（⌘R）" : "已刷新数据视图（Ctrl+R）", "info");
            }
        });
    }

    // ------------------------------------------------------------------
    // 页面注册与导航
    // ------------------------------------------------------------------

    void register(String groupTitle, Page page) {
        pages.put(page.id, page);
        content.addPage(page.id, page.component);
        Group group = null;
        for (Group item : groups) {
            if (item.title.equals(groupTitle)) {
                group = item;
                break;
            }
        }
        if (group == null) {
            group = new Group(groupTitle);
            groups.add(group);
        }
        group.pageIds.add(page.id);
        rebuildNav();
    }

    /** 切换到指定页面（带 180ms 淡入上滑过渡动效）。 */
    void show(String pageId) {
        Page page = pages.get(pageId);
        if (page == null) {
            return;
        }
        currentId = pageId;
        if ("timetable".equals(pageId)) {
            DesktopApp.focusTimetableCurrentWeek();
        } else if ("videos".equals(pageId)) {
            DesktopApp.onCourseVideosShown();
        }
        content.showPage(pageId);
        topTitle.setText(page.title);
        topBreadcrumb.setText(breadcrumbFor(pageId));
        for (Map.Entry<String, JButton> entry : navButtons.entrySet()) {
            JButton button = entry.getValue();
            button.putClientProperty("selected", entry.getKey().equals(pageId));
            button.repaint();
        }
        prefs.set("ui.lastPage", pageId);
    }

    String currentPage() {
        return currentId;
    }

    private String breadcrumbFor(String pageId) {
        for (Group group : groups) {
            if (group.pageIds.contains(pageId)) {
                Page page = pages.get(pageId);
                return group.title + " / " + (page == null ? "" : page.title);
            }
        }
        return "概览";
    }

    /** 供页面跳转使用。 */
    void navigate(String pageId) {
        show(pageId);
    }

    // ------------------------------------------------------------------
    // 侧边栏
    // ------------------------------------------------------------------

    private JComponent buildSidebar() {
        sidebar.setOpaque(false);
        sidebar.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        sidebar.setPreferredSize(new Dimension(collapsed ? SIDEBAR_COLLAPSED_W : SIDEBAR_EXPANDED_W, 0));
        sidebar.add(buildSidebarContent(), BorderLayout.CENTER);
        JPanel floatWrap = new JPanel(new BorderLayout());
        floatWrap.setOpaque(false);
        floatWrap.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 0));
        floatWrap.add(sidebar, BorderLayout.CENTER);
        return floatWrap;
    }

    private JComponent buildUserFooter() {
        if (collapsed) {
            JPanel compactFooter = new JPanel();
            compactFooter.setOpaque(false);
            compactFooter.setLayout(new BoxLayout(compactFooter, BoxLayout.Y_AXIS));
            compactFooter.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                    BorderFactory.createEmptyBorder(10, 0, 12, 0)));

            Ui.IconButton settingsBtn = new Ui.IconButton(Ui.Icon.SETTINGS, "账号与设置");
            settingsBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
            settingsBtn.addActionListener(event -> show("settings"));
            compactFooter.add(settingsBtn);
            compactFooter.add(Box.createVerticalStrut(6));

            Avatar avatar = new Avatar(32);
            avatar.setAlignmentX(Component.CENTER_ALIGNMENT);
            avatar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            avatar.setToolTipText("个人账号与菜单");
            avatar.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    showUserMenu(avatar);
                }
            });
            compactFooter.add(avatar);
            refreshUser();
            return compactFooter;
        }

        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 12, 12, 10)));

        Avatar avatar = new Avatar(32);
        avatar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        avatar.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                showUserMenu(avatar);
            }
        });
        footer.add(avatar, BorderLayout.WEST);

        JPanel info = new JPanel();
        info.setOpaque(false);
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        userLabel.setFont(Ui.font(12, true));
        userLabel.setForeground(Theme.TEXT);
        userStatus.setFont(Ui.font(10, false));
        userStatus.setForeground(Theme.TEXT3);
        info.add(userLabel);
        info.add(Box.createVerticalStrut(2));
        info.add(userStatus);

        JPanel right = new JPanel(new BorderLayout());
        right.setOpaque(false);
        right.add(info, BorderLayout.CENTER);
        versionLabel.setFont(Ui.font(9, false));
        versionLabel.setForeground(Theme.TEXT3);
        versionLabel.setText("v" + DesktopApp.VERSION);
        right.add(versionLabel, BorderLayout.SOUTH);
        footer.add(right, BorderLayout.CENTER);

        Ui.IconButton more = new Ui.IconButton(Ui.Icon.SETTINGS, "账号与设置");
        more.addActionListener(event -> show("settings"));
        footer.add(more, BorderLayout.EAST);

        refreshUser();
        return footer;
    }

    /** 刷新侧栏与顶栏用户信息（脱敏学号 + 登录/同步状态）。 */
    void refreshUser() {
        List<String> accounts = prefs.accounts();
        String account = accounts.isEmpty() ? "" : accounts.get(0);
        userLabel.setText(account.isEmpty() ? "未登录" : maskId(account));
        boolean hasPassword = !account.isEmpty() && prefs.password(account) != null
                && !prefs.password(account).isEmpty();
        userStatus.setText(hasPassword ? "● 统一认证已保存" : "○ 未保存凭据");
        userStatus.setForeground(hasPassword ? Theme.OK : Theme.TEXT3);
        if (topAuthBadge != null) {
            refreshAuthBadge(topAuthBadge);
        }
        repaint();
    }

    private void rebuildNav() {
        navBox.removeAll();
        for (Group group : groups) {
            if (!collapsed) {
                JLabel caption = new JLabel(group.title);
                caption.setFont(Ui.font(10, true));
                caption.setForeground(Theme.TEXT3);
                caption.setBorder(BorderFactory.createEmptyBorder(10, 10, 4, 0));
                navBox.add(caption);
            } else {
                navBox.add(Box.createVerticalStrut(8));
            }
            for (String pageId : group.pageIds) {
                Page page = pages.get(pageId);
                if (page == null) {
                    continue;
                }
                JButton button = createNavButton(page);
                navButtons.put(pageId, button);
                navBox.add(button);
                navBox.add(Box.createVerticalStrut(2));
            }
        }
        navBox.add(Box.createVerticalGlue());
        navBox.revalidate();
        navBox.repaint();
    }

    private JButton createNavButton(Page page) {
        JButton button = new JButton(page.title) {
            private float hoverLevel;
            private javax.swing.Timer hoverAnim;

            {
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseEntered(MouseEvent event) {
                        animate(1f);
                    }

                    @Override
                    public void mouseExited(MouseEvent event) {
                        animate(0f);
                    }
                });
            }

            private void animate(final float target) {
                if (!isShowing()) {
                    hoverLevel = target;
                    repaint();
                    return;
                }
                if (hoverAnim != null) {
                    hoverAnim.stop();
                }
                hoverAnim = new javax.swing.Timer(15, event -> {
                    float step = 0.2f;
                    if (Math.abs(hoverLevel - target) <= step) {
                        hoverLevel = target;
                        ((javax.swing.Timer) event.getSource()).stop();
                    } else {
                        hoverLevel += (target > hoverLevel ? step : -step);
                    }
                    repaint();
                });
                hoverAnim.setCoalesce(true);
                hoverAnim.start();
            }

            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
                boolean selected = Boolean.TRUE.equals(getClientProperty("selected"));
                if (selected) {
                    g.setColor(Theme.SELECTED);
                    g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                    g.setColor(Theme.glassSelectedRim());
                    g.setStroke(new java.awt.BasicStroke(1f));
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                } else if (hoverLevel > 0.01f) {
                    g.setColor(Theme.alpha(Theme.HOVER, Math.round(180 * hoverLevel)));
                    g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                }
                Color fg = selected ? Theme.BRAND
                        : Theme.mix(Theme.TEXT2, Theme.TEXT, hoverLevel);
                int iconSize = Theme.size(17);
                int iconY = (getHeight() - iconSize) / 2;
                Ui.drawIcon(g, page.icon, collapsed ? (getWidth() - iconSize) / 2 : 14,
                        iconY, iconSize, fg);
                if (!collapsed) {
                    g.setFont(Ui.font(13, selected));
                    FontMetrics metrics = g.getFontMetrics();
                    g.setColor(fg);
                    g.drawString(getText(), 14 + iconSize + 10,
                            (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
                }
                g.dispose();
            }
        };
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setPreferredSize(new Dimension(collapsed ? 48 : 192, Theme.size(38)));
        button.setMaximumSize(new Dimension(collapsed ? 48 : Integer.MAX_VALUE, Theme.size(38)));
        button.setAlignmentX(collapsed ? Component.CENTER_ALIGNMENT : Component.LEFT_ALIGNMENT);
        button.setToolTipText(page.title);
        button.putClientProperty("selected", page.id.equals(currentId));
        button.addActionListener(event -> show(page.id));
        return button;
    }

    private void toggleCollapse() {
        collapsed = !collapsed;
        prefs.setUiSidebarCollapsed(collapsed);
        final int startW = sidebar.getWidth() > 0 ? sidebar.getWidth()
                : (collapsed ? SIDEBAR_EXPANDED_W : SIDEBAR_COLLAPSED_W);
        final int targetW = collapsed ? SIDEBAR_COLLAPSED_W : SIDEBAR_EXPANDED_W;
        if (sidebarAnim != null) {
            sidebarAnim.stop();
        }
        if (!isShowing()) {
            sidebar.setPreferredSize(new Dimension(targetW, 0));
            sidebar.removeAll();
            sidebar.add(buildSidebarContent(), BorderLayout.CENTER);
            rebuildNav();
            sidebar.revalidate();
            sidebar.repaint();
            return;
        }
        sidebar.removeAll();
        sidebar.add(buildSidebarContent(), BorderLayout.CENTER);
        rebuildNav();
        final long startNanos = System.nanoTime();
        sidebarAnim = new javax.swing.Timer(14, event -> {
            long elapsed = (System.nanoTime() - startNanos) / 1_000_000L;
            float t = Math.min(1f, elapsed / 180f);
            float inv = 1f - t;
            float ease = 1f - inv * inv * inv;
            int w = Math.round(startW + (targetW - startW) * ease);
            sidebar.setPreferredSize(new Dimension(w, 0));
            revalidate();
            repaint();
            if (t >= 1f) {
                ((javax.swing.Timer) event.getSource()).stop();
            }
        });
        sidebarAnim.setCoalesce(true);
        sidebarAnim.start();
    }

    private JComponent buildSidebarContent() {
        sidebar.setOpaque(false);
        sidebar.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));

        JPanel top;
        if (collapsed) {
            top = new JPanel();
            top.setOpaque(false);
            top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
            top.setBorder(BorderFactory.createEmptyBorder(14, 0, 10, 0));
            LogoMark logo = new LogoMark(32);
            logo.setAlignmentX(Component.CENTER_ALIGNMENT);
            logo.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            logo.setToolTipText("展开侧边栏");
            logo.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    toggleCollapse();
                }
            });
            top.add(logo);
            top.add(Box.createVerticalStrut(6));
            Ui.IconButton expand = new Ui.IconButton(Ui.Icon.COLLAPSE, "展开侧边栏");
            expand.setAlignmentX(Component.CENTER_ALIGNMENT);
            expand.addActionListener(event -> toggleCollapse());
            top.add(expand);
        } else {
            top = new JPanel(new BorderLayout(8, 0));
            top.setOpaque(false);
            top.setBorder(BorderFactory.createEmptyBorder(16, 14, 12, 10));
            JPanel brand = new JPanel(new BorderLayout(10, 0));
            brand.setOpaque(false);
            brand.add(new LogoMark(32), BorderLayout.WEST);
            JPanel brandText = new JPanel();
            brandText.setOpaque(false);
            brandText.setLayout(new BoxLayout(brandText, BoxLayout.Y_AXIS));
            JLabel name = new JLabel("中南管家");
            name.setFont(Ui.font(14, true));
            name.setForeground(Theme.TEXT);
            JLabel en = new JLabel("Campus OS");
            en.setFont(Ui.font(10, false));
            en.setForeground(Theme.TEXT3);
            brandText.add(name);
            brandText.add(Box.createVerticalStrut(1));
            brandText.add(en);
            brand.add(brandText, BorderLayout.CENTER);
            top.add(brand, BorderLayout.WEST);
            Ui.IconButton collapse = new Ui.IconButton(Ui.Icon.COLLAPSE, "收起侧边栏");
            collapse.addActionListener(event -> toggleCollapse());
            top.add(collapse, BorderLayout.EAST);
        }

        navBox.setOpaque(false);
        navBox.setLayout(new BoxLayout(navBox, BoxLayout.Y_AXIS));
        navBox.setBorder(BorderFactory.createEmptyBorder(4, collapsed ? 6 : 10, 10, collapsed ? 6 : 10));
        javax.swing.JScrollPane navScroll = new javax.swing.JScrollPane(navBox);
        navScroll.setBorder(BorderFactory.createEmptyBorder());
        navScroll.setOpaque(false);
        navScroll.getViewport().setOpaque(false);
        navScroll.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        navScroll.getVerticalScrollBar().setUnitIncrement(18);
        Ui.styleScrollBar(navScroll.getVerticalScrollBar());

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.add(top, BorderLayout.NORTH);
        wrapper.add(navScroll, BorderLayout.CENTER);
        wrapper.add(buildUserFooter(), BorderLayout.SOUTH);
        return wrapper;
    }

    // ------------------------------------------------------------------
    // 顶部操作栏
    // ------------------------------------------------------------------

    private JComponent buildMain() {
        JPanel main = new JPanel(new BorderLayout());
        main.setOpaque(false);
        main.add(buildTopBar(), BorderLayout.NORTH);
        content.setOpaque(false);
        main.add(content, BorderLayout.CENTER);
        return main;
    }

    private JComponent buildTopBar() {
        JPanel bar = new JPanel(new BorderLayout(12, 0)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                Theme.paintGlassSurface(g, 0, 0, getWidth(), getHeight(), 18, true, null, Theme.glassRim());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        bar.setOpaque(false);
        bar.setPreferredSize(new Dimension(0, 58));
        bar.setMinimumSize(new Dimension(0, 58));
        bar.setBorder(BorderFactory.createEmptyBorder(8, 18, 8, 14));

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        topTitle.setFont(Ui.font(16, true));
        topTitle.setForeground(Theme.TEXT);
        topBreadcrumb.setFont(Ui.font(11, false));
        topBreadcrumb.setForeground(Theme.TEXT3);
        titles.add(topTitle);
        titles.add(Box.createVerticalStrut(2));
        titles.add(topBreadcrumb);
        bar.add(titles, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        right.setOpaque(false);

        searchField = Ui.input("搜索页面、服务…", 180);
        searchField.setPreferredSize(new Dimension(180, 34));
        searchField.addActionListener(event -> quickSearch(searchField.getText()));
        right.add(searchField);

        topAuthBadge = new JLabel("○ 未登录");
        topAuthBadge.setFont(Ui.font(11, true));
        topAuthBadge.setForeground(Theme.TEXT2);
        topAuthBadge.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 2));
        right.add(topAuthBadge);
        refreshAuthBadge(topAuthBadge);

        Ui.FlatButton mobileBtn = Ui.secondary("iPhone 随身版");
        mobileBtn.setToolTipText("电脑开着，用 iPhone Safari 随身查看课表、远程打卡与使用 AI 助手");
        mobileBtn.addActionListener(event -> MobileCompanionDialog.show(frame));
        Runnable syncMobileBtn = () -> {
            boolean on = MobileWebServer.isRunning();
            mobileBtn.setText(on ? "● iPhone 已开启" : "iPhone 随身版");
            mobileBtn.repaint();
        };
        MobileWebServer.onStatusChanged(() -> javax.swing.SwingUtilities.invokeLater(syncMobileBtn));
        syncMobileBtn.run();
        right.add(mobileBtn);

        Ui.IconButton refreshBtn = new Ui.IconButton(Ui.Icon.REFRESH, "刷新当前视图");
        refreshBtn.addActionListener(event -> {
            DesktopApp.refreshTimetableAndDashboard();
            refreshUser();
            Ui.toast(this, "已刷新数据视图", "info");
        });
        right.add(refreshBtn);

        themeButton = new Ui.IconButton(Theme.isDark() ? Ui.Icon.SUN : Ui.Icon.MOON,
                "切换深浅色");
        themeButton.addActionListener(event -> Theme.toggleMode());
        right.add(themeButton);

        Ui.IconButton bell = new Ui.IconButton(Ui.Icon.BELL, "提醒事项");
        bell.addActionListener(event -> show("reminders"));
        right.add(bell);

        Avatar avatar = new Avatar(30);
        avatar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        avatar.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                showUserMenu(avatar);
            }
        });
        right.add(avatar);

        bar.add(right, BorderLayout.EAST);
        JPanel topWrap = new JPanel(new BorderLayout());
        topWrap.setOpaque(false);
        topWrap.setBorder(BorderFactory.createEmptyBorder(12, 14, 2, 14));
        topWrap.add(bar, BorderLayout.CENTER);
        return topWrap;
    }

    private void refreshAuthBadge(JLabel label) {
        List<String> accounts = prefs.accounts();
        boolean logged = false;
        for (String account : accounts) {
            String password = prefs.password(account);
            if (password != null && !password.isEmpty()) {
                logged = true;
                break;
            }
        }
        label.setText(logged ? "● 已保存凭据" : "○ 未登录");
        label.setForeground(logged ? Theme.OK : Theme.TEXT3);
    }

    private void quickSearch(String text) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        String query = text.trim();
        for (Page page : pages.values()) {
            if (page.title.contains(query)) {
                show(page.id);
                Ui.toast(this, "已跳转到「" + page.title + "」", "info");
                return;
            }
        }
        Ui.toast(this, "没有找到与「" + query + "」相关的页面", "warning");
    }

    private void showUserMenu(Component anchor) {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem settings = new JMenuItem("设置");
        settings.addActionListener(event -> show("settings"));
        JMenuItem theme = new JMenuItem(Theme.isDark() ? "切换到浅色模式" : "切换到深色模式");
        theme.addActionListener(event -> Theme.toggleMode());
        JMenuItem logout = new JMenuItem("一键退出登录");
        logout.addActionListener(event -> {
            int confirm = javax.swing.JOptionPane.showConfirmDialog(this,
                    "将清除所有账号密码、各系统会话 Cookie 与缓存，确定退出登录吗？",
                    "一键退出登录", javax.swing.JOptionPane.YES_NO_OPTION,
                    javax.swing.JOptionPane.WARNING_MESSAGE);
            if (confirm == javax.swing.JOptionPane.YES_OPTION) {
                SessionLogout.logoutAll(prefs, false);
                DesktopApp.refreshAllAfterLogout();
                Ui.toast(this, "已退出登录并清除所有会话", "success");
            }
        });
        JMenuItem about = new JMenuItem("关于中南管家");
        about.addActionListener(event -> Ui.toast(this,
                "中南管家 · 电脑版 v" + DesktopApp.VERSION, "info"));
        JMenuItem exit = new JMenuItem("退出");
        exit.addActionListener(event -> frame.dispose());
        menu.add(settings);
        menu.add(theme);
        menu.add(logout);
        menu.addSeparator();
        menu.add(about);
        menu.add(exit);
        menu.show(anchor, 0, anchor.getHeight() + 4);
    }

    // ------------------------------------------------------------------
    // 主题刷新
    // ------------------------------------------------------------------

    /** 主题切换后重建当前页面，确保自绘组件（课表网格等）取到新颜色。 */
    private void refreshVisiblePages() {
        for (Page page : pages.values()) {
            page.component.repaint();
            page.component.revalidate();
        }
        repaint();
    }

    private void applyTheme() {
        setBackground(Theme.BG);
        sidebar.setBackground(Theme.SIDEBAR);
        content.setOpaque(false);
        for (Component component : getComponents()) {
            styleRecursively(component);
        }
        if (themeButton != null) {
            themeButton.setIconKind(Theme.isDark() ? Ui.Icon.SUN : Ui.Icon.MOON);
            themeButton.repaint();
        }
        rebuildNav();
        revalidate();
        repaint();
        frame.repaint();
    }

    private void styleRecursively(Component component) {
        if (component instanceof Ui.RoundPanel) {
            ((Ui.RoundPanel) component).setFill(Theme.SURFACE);
            ((Ui.RoundPanel) component).setStroke(Theme.BORDER);
        }
        if (component instanceof JPanel) {
            JPanel panel = (JPanel) component;
            if (panel.isOpaque()) {
                Color background = panel.getBackground();
                if (background != null && !(panel instanceof Ui.RoundPanel)) {
                    if (isNeutral(background)) {
                        panel.setBackground(Theme.BG);
                    }
                }
            }
            for (Component child : panel.getComponents()) {
                styleRecursively(child);
            }
        } else if (component instanceof JLabel) {
            JLabel label = (JLabel) component;
            if (Boolean.TRUE.equals(label.getClientProperty("keepColor"))) {
                label.repaint();
                return;
            }
            Color foreground = label.getForeground();
            if (isNeutral(foreground == null ? Color.BLACK : foreground)) {
                int lum = foreground == null ? 0
                        : (foreground.getRed() * 3 + foreground.getGreen() * 6 + foreground.getBlue()) / 10;
                boolean muted = lum >= 75 && lum <= 185;
                label.setForeground(muted ? Theme.TEXT2 : Theme.TEXT);
            }
        } else if (component instanceof JTextField) {
            component.setForeground(Theme.TEXT);
            component.setBackground(Theme.INPUT);
        } else if (component instanceof JButton) {
            ((JButton) component).repaint();
        } else if (component instanceof java.awt.Container) {
            for (Component child : ((java.awt.Container) component).getComponents()) {
                styleRecursively(child);
            }
        }
        component.repaint();
    }

    private static boolean isNeutral(Color color) {
        int r = color.getRed();
        int g = color.getGreen();
        int b = color.getBlue();
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        return (max - min) <= 48;
    }

    // ------------------------------------------------------------------
    // 小部件
    // ------------------------------------------------------------------

    /** 品牌 Logo：圆角方块 + 内部渐变字母。 */
    static final class LogoMark extends JComponent {
        private final int size;

        LogoMark(int size) {
            this.size = size;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
            setMaximumSize(new Dimension(size, size));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
            g.setPaint(new java.awt.GradientPaint(0, 0, Theme.BRAND, size, size,
                    Theme.brandGradientEnd()));
            g.fillRoundRect(0, 0, size, size, size / 3, size / 3);
            g.setColor(Color.WHITE);
            g.setFont(new java.awt.Font("Microsoft YaHei UI", java.awt.Font.BOLD,
                    Math.round(size * 0.52f)));
            String text = "中";
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(text, (size - metrics.stringWidth(text)) / 2,
                    (size - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    }

    /** 头像：渐变圆形 + 首字母。 */
    static final class Avatar extends JComponent {
        private final int size;

        Avatar(int size) {
            this.size = size;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
            setMaximumSize(new Dimension(size, size));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.brandSoft());
            g.fillOval(0, 0, size, size);
            g.setColor(Theme.BRAND);
            String text = "学";
            java.util.List<String> accounts = prefsForAvatar();
            if (!accounts.isEmpty()) {
                String account = accounts.get(0);
                text = account.isEmpty() ? "学" : account.substring(account.length() - 1);
            }
            g.setFont(Ui.font(Math.max(11, Math.round(size * 0.42f)), true));
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(text, (size - metrics.stringWidth(text)) / 2,
                    (size - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }

        private java.util.List<String> prefsForAvatar() {
            return DesktopApp.sharedPrefs() == null ? new ArrayList<String>()
                    : DesktopApp.sharedPrefs().accounts();
        }
    }

    /** 学号脱敏：保留前 3 位与后 2 位。 */
    static String maskId(String account) {
        if (account == null || account.isEmpty()) {
            return "";
        }
        if (account.length() <= 5) {
            return account.charAt(0) + "****";
        }
        return account.substring(0, 3) + "****" + account.substring(account.length() - 2);
    }

    /** 空页面占位（未实现的模块使用，保证不崩溃）。 */
    static JPanel placeholder(String text) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        panel.add(Ui.emptyState("◌", text, "该模块正在完善中", null));
        return panel;
    }
}