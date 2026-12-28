package com.csu.dk.desktop;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridLayout;
import java.net.URI;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 网课学习平台页：学习通（超星）与智慧树（知到），移植自手机版 4.24.0 / 4.25.1。
 */
final class OnlineCoursePages {

    private OnlineCoursePages() {
    }

    // ==================================================================
    // 学习通（超星）
    // ==================================================================

    static final class ChaoxingPage extends JPanel {
        private static final String KEY_COOKIE = "chaoxing.cookie";
        private static final String KEY_LOGIN_AT = "chaoxing.loginAt";
        private static final String KEY_NOTE = "chaoxing.note";
        private static final String LOGIN_URL =
                "https://passport2.chaoxing.com/login?fid=12&refer=http%3A%2F%2Fi.chaoxing.com";

        private final DesktopPrefs prefs;
        private JLabel statusLabel;
        private JLabel timeLabel;

        ChaoxingPage(DesktopPrefs prefs) {
            this.prefs = prefs;
            setLayout(new BorderLayout());
            setOpaque(false);
            build();
        }

        void refresh() {
            build();
        }

        private void build() {
            removeAll();
            JPanel page = Ui.page();

            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            actions.setOpaque(false);
            Ui.FlatButton openHome = Ui.secondary("打开学习通");
            openHome.addActionListener(e -> openUrl(this, "https://i.chaoxing.com/"));
            Ui.FlatButton loginBtn = Ui.iconTextButton(Ui.Icon.USER, "浏览器登录", true);
            loginBtn.addActionListener(e -> startBrowserLogin());
            actions.add(openHome);
            actions.add(loginBtn);
            page.add(Ui.header("学习通（超星）", "课程章节、任务点进度与快速直达入口", actions),
                    BorderLayout.NORTH);

            JPanel body = new JPanel(new BorderLayout(0, Ui.GAP));
            body.setOpaque(false);

            // 顶部会话状态卡
            boolean logged = hasSession(prefs, KEY_COOKIE);
            Ui.RoundPanel hero = new Ui.RoundPanel(14);
            hero.setFill(Theme.brandSoft());
            hero.setStroke(Theme.BORDER);
            hero.setLayout(new BorderLayout(12, 0));
            hero.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
            JPanel heroInfo = new JPanel();
            heroInfo.setOpaque(false);
            heroInfo.setLayout(new BoxLayout(heroInfo, BoxLayout.Y_AXIS));
            statusLabel = new JLabel(logged ? "● 学习通会话已保存" : "○ 尚未登录学习通");
            statusLabel.setFont(Ui.font(15, true));
            statusLabel.setForeground(logged ? Theme.OK : Theme.BRAND);
            timeLabel = Ui.hint(logged ? "登录于 " + formatTime(prefs.get(KEY_LOGIN_AT, "0"))
                    : "点击右上角「浏览器登录」用个人学习通账号登录一次即可保存会话");
            heroInfo.add(statusLabel);
            heroInfo.add(Box.createVerticalStrut(4));
            heroInfo.add(timeLabel);
            hero.add(heroInfo, BorderLayout.CENTER);
            if (logged) {
                Ui.FlatButton clear = Ui.secondary("退出当前账号");
                clear.addActionListener(e -> {
                    prefs.setSecret(KEY_COOKIE, "");
                    prefs.set(KEY_LOGIN_AT, "0");
                    Ui.toast(this, "已清除学习通会话", "info");
                    build();
                });
                hero.add(clear, BorderLayout.EAST);
            }
            body.add(hero, BorderLayout.NORTH);

            // 快捷入口网格
            JPanel center = new JPanel(new BorderLayout(0, Ui.GAP));
            center.setOpaque(false);
            JPanel grid = new JPanel(new GridLayout(1, 3, Ui.GAP, 0));
            grid.setOpaque(false);
            grid.add(linkCard(this, "我学的课", "查看全部课程列表、章节视频与任务点进度",
                    "进入课程", "https://mooc2-ans.chaoxing.com/mooc2-ans/visit/interaction"));
            grid.add(linkCard(this, "学习通首页", "进入超星学习空间、作业与考试入口",
                    "打开空间", "https://i.chaoxing.com/"));
            grid.add(linkCard(this, "通知与收件箱", "查看老师发布的课程通知、签到与作业提醒",
                    "查看通知", "https://notice.chaoxing.com/pc/notice/myNotice"));
            center.add(grid, BorderLayout.NORTH);

            // 进度备忘卡
            center.add(memoCard(this, prefs, KEY_NOTE, "学习通任务备忘",
                    "可随手记录未完成的章节任务点、视频截止日期或测验提醒…"), BorderLayout.CENTER);

            body.add(center, BorderLayout.CENTER);
            page.add(body, BorderLayout.CENTER);
            add(page, BorderLayout.CENTER);
            revalidate();
            repaint();
        }

        private void startBrowserLogin() {
            runBrowserLogin(this, "等待学习通登录",
                    "已在浏览器打开学习通登录页（passport2.chaoxing.com），请完成登录（最多等 3 分钟）…",
                    LOGIN_URL, "chaoxing.com", "UID", cookie -> {
                        prefs.setSecret(KEY_COOKIE, cookie);
                        prefs.set(KEY_LOGIN_AT, String.valueOf(System.currentTimeMillis()));
                        Ui.toast(this, "学习通登录成功，会话已保存", "success");
                        build();
                    });
        }
    }

    // ==================================================================
    // 智慧树（知到）
    // ==================================================================

    static final class ZhihuishuPage extends JPanel {
        private static final String KEY_COOKIE = "zhs.cookie";
        private static final String KEY_LOGIN_AT = "zhs.loginAt";
        private static final String KEY_NOTE = "zhs.note";
        private static final String LOGIN_URL = "https://passport.zhihuishu.com/login";
        private static final String HOME_URL = "https://onlineweb.zhihuishu.com/onlinestuh5";
        private static final String TODO_URL =
                "https://hike-teaching-center.polymas.com/stu-hike/agent-course-hike/ai-course-center";

        private final DesktopPrefs prefs;

        ZhihuishuPage(DesktopPrefs prefs) {
            this.prefs = prefs;
            setLayout(new BorderLayout());
            setOpaque(false);
            build();
        }

        void refresh() {
            build();
        }

        private void build() {
            removeAll();
            JPanel page = Ui.page();

            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            actions.setOpaque(false);
            Ui.FlatButton openHome = Ui.secondary("打开在线学堂");
            openHome.addActionListener(e -> openUrl(this, HOME_URL));
            Ui.FlatButton loginBtn = Ui.iconTextButton(Ui.Icon.USER, "浏览器登录", true);
            loginBtn.addActionListener(e -> startBrowserLogin());
            actions.add(openHome);
            actions.add(loginBtn);
            page.add(Ui.header("智慧树（知到）", "共享课在线学堂、AI 课程中心与待办直达入口", actions),
                    BorderLayout.NORTH);

            JPanel body = new JPanel(new BorderLayout(0, Ui.GAP));
            body.setOpaque(false);

            boolean logged = hasSession(prefs, KEY_COOKIE);
            Ui.RoundPanel hero = new Ui.RoundPanel(14);
            hero.setFill(Theme.brandSoft());
            hero.setStroke(Theme.BORDER);
            hero.setLayout(new BorderLayout(12, 0));
            hero.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
            JPanel heroInfo = new JPanel();
            heroInfo.setOpaque(false);
            heroInfo.setLayout(new BoxLayout(heroInfo, BoxLayout.Y_AXIS));
            JLabel status = new JLabel(logged ? "● 智慧树会话已保存" : "○ 尚未登录智慧树");
            status.setFont(Ui.font(15, true));
            status.setForeground(logged ? Theme.OK : Theme.BRAND);
            JLabel sub = Ui.hint(logged ? "登录于 " + formatTime(prefs.get(KEY_LOGIN_AT, "0"))
                    : "支持手机号 / 学号 / 扫码登录；登录后可用下方入口直达在线学堂与待办中心");
            heroInfo.add(status);
            heroInfo.add(Box.createVerticalStrut(4));
            heroInfo.add(sub);
            hero.add(heroInfo, BorderLayout.CENTER);
            if (logged) {
                Ui.FlatButton clear = Ui.secondary("退出当前账号");
                clear.addActionListener(e -> {
                    prefs.setSecret(KEY_COOKIE, "");
                    prefs.set(KEY_LOGIN_AT, "0");
                    Ui.toast(this, "已清除智慧树会话", "info");
                    build();
                });
                hero.add(clear, BorderLayout.EAST);
            }
            body.add(hero, BorderLayout.NORTH);

            JPanel center = new JPanel(new BorderLayout(0, Ui.GAP));
            center.setOpaque(false);
            JPanel grid = new JPanel(new GridLayout(1, 3, Ui.GAP, 0));
            grid.setOpaque(false);
            grid.add(linkCard(this, "在线学堂（我的课程）", "查看共享课视频进度、章节测试与期末考试",
                    "进入学堂", HOME_URL));
            grid.add(linkCard(this, "AI 课程中心 / 待办", "进入智慧树新版学生端（polymas）查看待办任务",
                    "查看待办", TODO_URL));
            grid.add(linkCard(this, "智慧树官网", "登录账号管理、学分课选课与常见问题",
                    "打开官网", "https://www.zhihuishu.com/"));
            center.add(grid, BorderLayout.NORTH);

            center.add(memoCard(this, prefs, KEY_NOTE, "智慧树学习备忘",
                    "可随手记录网课刷课进度、见面课时间或章节测验截止日期…"), BorderLayout.CENTER);

            body.add(center, BorderLayout.CENTER);
            page.add(body, BorderLayout.CENTER);
            add(page, BorderLayout.CENTER);
            revalidate();
            repaint();
        }

        private void startBrowserLogin() {
            runBrowserLogin(this, "等待智慧树登录",
                    "已在浏览器打开智慧树登录页（passport.zhihuishu.com），请完成登录（最多等 3 分钟）…",
                    LOGIN_URL, "zhihuishu.com", "CASLOGC", cookie -> {
                        prefs.setSecret(KEY_COOKIE, cookie);
                        prefs.set(KEY_LOGIN_AT, String.valueOf(System.currentTimeMillis()));
                        Ui.toast(this, "智慧树登录成功，会话已保存", "success");
                        build();
                    });
        }
    }

    // ------------------------------------------------------------------
    // 共用组件与工具
    // ------------------------------------------------------------------

    private static JComponent linkCard(final JComponent owner, String title, String desc,
                                       String actionLabel, final String url) {
        Ui.RoundPanel card = Ui.card();
        card.setLayout(new BorderLayout(0, 10));
        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JLabel t = Ui.title(title);
        t.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        JLabel d = new JLabel("<html><body style='width:200px'>" + desc + "</body></html>");
        d.setFont(Ui.font(12, false));
        d.setForeground(Theme.TEXT2);
        d.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        top.add(t);
        top.add(Box.createVerticalStrut(6));
        top.add(d);
        card.add(top, BorderLayout.CENTER);

        Ui.FlatButton btn = Ui.secondary(actionLabel);
        btn.addActionListener(e -> openUrl(owner, url));
        card.add(btn, BorderLayout.SOUTH);
        return card;
    }

    private static JComponent memoCard(final JComponent owner, final DesktopPrefs prefs,
                                       final String key, String title, String placeholder) {
        Ui.RoundPanel card = Ui.card();
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(Ui.title(title), BorderLayout.WEST);
        Ui.FlatButton saveBtn = Ui.primary("保存备忘");
        head.add(saveBtn, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        final JTextArea area = Ui.textArea(5);
        String saved = prefs.get(key, "");
        area.setText(saved == null || saved.isEmpty() ? placeholder : saved);
        area.setForeground(saved == null || saved.isEmpty() ? Theme.TEXT3 : Theme.TEXT);
        area.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                if (placeholder.equals(area.getText())) {
                    area.setText("");
                    area.setForeground(Theme.TEXT);
                }
            }
        });
        saveBtn.addActionListener(e -> {
            String text = area.getText().trim();
            if (placeholder.equals(text)) {
                text = "";
            }
            prefs.set(key, text);
            Ui.toast(owner, "备忘已保存", "success");
        });
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
        wrap.add(Ui.scroll(area), BorderLayout.CENTER);
        card.add(wrap, BorderLayout.CENTER);
        return card;
    }

    private static void runBrowserLogin(final JComponent parent, String title, String tipHtml,
                                        String loginUrl, final String host, final String keyCookie,
                                        final java.util.function.Consumer<String> onSuccess) {
        String browser = BrowserCookieGrabber.findBrowser();
        if (browser.isEmpty()) {
            Ui.toast(parent, "未找到 Edge 或 Chrome 浏览器", "error");
            return;
        }
        final JDialog progress = new JDialog(
                (Frame) SwingUtilities.getWindowAncestor(parent), title, true);
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBackground(Theme.BG);
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 12, 18));
        content.add(new JLabel("<html>" + tipHtml + "</html>"), BorderLayout.CENTER);
        final boolean[] cancelled = {false};
        Ui.FlatButton cancel = Ui.secondary("取消");
        cancel.addActionListener(e -> {
            cancelled[0] = true;
            progress.dispose();
        });
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        footer.add(cancel);
        content.add(footer, BorderLayout.SOUTH);
        progress.setContentPane(content);
        progress.setSize(470, 180);
        progress.setLocationRelativeTo(parent);

        final Process[] proc = new Process[1];
        try {
            proc[0] = BrowserCookieGrabber.openLoginWindow(browser, loginUrl);
        } catch (Exception error) {
            Ui.toast(parent, "打开浏览器失败：" + Ui.describe(error), "error");
            return;
        }

        Thread worker = new Thread(() -> {
            String token = BrowserCookieGrabber.waitForCookie(host, keyCookie, 180_000L, () -> cancelled[0]);
            String jar = "";
            if (token != null && !token.isEmpty() && !cancelled[0]) {
                jar = BrowserCookieGrabber.waitForCookieJar(host, 5_000L, () -> cancelled[0]);
                if (jar == null || jar.isEmpty()) {
                    jar = keyCookie + "=" + token;
                }
            }
            final String finalJar = jar;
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
                if (finalJar == null || finalJar.isEmpty()) {
                    Ui.toast(parent, "等待超时，未读取到登录会话", "warning");
                    return;
                }
                if (onSuccess != null) {
                    onSuccess.accept(finalJar);
                }
            });
        }, "zn-online-login");
        worker.setDaemon(true);
        worker.start();
        progress.setVisible(true);
    }

    private static boolean hasSession(DesktopPrefs prefs, String key) {
        String v = prefs.getSecret(key);
        return v != null && !v.trim().isEmpty();
    }

    private static String formatTime(String raw) {
        try {
            long ms = Long.parseLong(raw == null ? "0" : raw.trim());
            if (ms <= 0) {
                return "刚刚";
            }
            return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(ms));
        } catch (Exception ignored) {
            return "刚刚";
        }
    }

    private static void openUrl(JComponent parent, String url) {
        try {
            Desktop.getDesktop().browse(new URI(url));
        } catch (Exception error) {
            Ui.toast(parent, "打开浏览器失败：" + Ui.describe(error), "error");
        }
    }
}
