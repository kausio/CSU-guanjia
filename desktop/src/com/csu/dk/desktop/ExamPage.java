package com.csu.dk.desktop;

import com.csu.dk.exam.Exam;
import com.csu.dk.exam.ExamClient;
import com.csu.dk.exam.ExamParser;
import com.csu.dk.jwgl.JwglPortalLogin;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridLayout;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

/**
 * 考试安排页（移植自手机版 4.9.6 ExamActivity）。
 *
 * <p>支持：教务系统一键同步（复用教务 Cookie / 信息门户自动登录 / 门户网页登录）、
 * 切换学期、手动新增与删除考试、倒计时统计与即将到来/已结束筛选。
 */
final class ExamPage extends JPanel {

    private final DesktopPrefs prefs;
    private final ExamStore store;
    private final JPanel listPanel = new JPanel();
    private final JLabel statUpcoming = new JLabel("0");
    private final JLabel statNext = new JLabel("—");
    private final JLabel statTotal = new JLabel("0");
    private JLabel termLabel;
    private JLabel updatedLabel;
    private String currentTerm;
    private String filter = "upcoming";

    ExamPage(DesktopPrefs prefs) {
        this.prefs = prefs;
        this.store = new ExamStore(prefs);
        this.currentTerm = store.term();
        setLayout(new BorderLayout());
        setOpaque(false);
        build();
    }

    private void build() {
        removeAll();
        JPanel page = Ui.page();

        JPanel headActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        headActions.setOpaque(false);

        Ui.FlatButton prevTerm = Ui.secondary("‹ 上一学期");
        prevTerm.addActionListener(event -> switchTerm(-1));
        termLabel = new JLabel(currentTerm);
        termLabel.setFont(Ui.font(13, true));
        termLabel.setForeground(Theme.BRAND);
        Ui.FlatButton nextTerm = Ui.secondary("下一学期 ›");
        nextTerm.addActionListener(event -> switchTerm(1));

        Ui.FlatButton addBtn = Ui.iconTextButton(Ui.Icon.PLUS, "手动添加", false);
        addBtn.addActionListener(event -> addManualDialog());
        Ui.FlatButton syncBtn = Ui.iconTextButton(Ui.Icon.REFRESH, "同步考试", true);
        syncBtn.addActionListener(event -> syncExams());

        headActions.add(prevTerm);
        headActions.add(termLabel);
        headActions.add(nextTerm);
        headActions.add(addBtn);
        headActions.add(syncBtn);

        page.add(Ui.header("考试安排", "教务考试时间、考场与座位号 · 自动倒计时", headActions),
                BorderLayout.NORTH);

        JPanel stats = new JPanel(new GridLayout(1, 3, Ui.GAP, 0));
        stats.setOpaque(false);
        stats.add(statCard("待考场次", statUpcoming, Theme.BRAND));
        stats.add(statCard("下一场考试", statNext, Theme.WARN));
        stats.add(statCard("本学期总计", statTotal, Theme.TEXT2));

        JPanel tabsRow = new JPanel(new BorderLayout());
        tabsRow.setOpaque(false);
        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tabs.setOpaque(false);
        String[][] options = {{"upcoming", "即将到来"}, {"finished", "已结束"}, {"all", "全部"}};
        for (String[] option : options) {
            boolean active = option[0].equals(filter);
            Ui.FlatButton button = active ? Ui.primary(option[1]) : Ui.secondary(option[1]);
            button.addActionListener(event -> {
                filter = option[0];
                build();
            });
            tabs.add(button);
        }
        updatedLabel = Ui.hint(ExamStore.formatUpdated(store.updatedAt()));
        tabsRow.add(tabs, BorderLayout.WEST);
        tabsRow.add(updatedLabel, BorderLayout.EAST);

        listPanel.setOpaque(false);
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));

        Ui.RoundPanel listCard = Ui.card();
        listCard.add(tabsRow, BorderLayout.NORTH);
        listCard.add(Ui.listScroll(listPanel), BorderLayout.CENTER);

        JPanel body = new JPanel(new BorderLayout(0, Ui.GAP));
        body.setOpaque(false);
        body.add(stats, BorderLayout.NORTH);
        body.add(listCard, BorderLayout.CENTER);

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

    private void switchTerm(int delta) {
        currentTerm = ExamClient.shiftTerm(currentTerm, delta);
        store.setTerm(currentTerm);
        if (termLabel != null) {
            termLabel.setText(currentTerm);
        }
        Ui.toast(this, "已切换到学期 " + currentTerm + "，点「同步考试」拉取", "info");
    }

    void render() {
        List<Exam> all = store.all();
        List<Exam> upcoming = store.upcoming();
        List<Exam> finished = store.finished();

        statUpcoming.setText(String.valueOf(upcoming.size()));
        statTotal.setText(String.valueOf(all.size()));
        Exam next = upcoming.isEmpty() ? null : upcoming.get(0);
        if (next == null) {
            statNext.setText("暂无安排");
        } else {
            String title = next.courseName.isEmpty() ? next.session : next.courseName;
            if (title.length() > 10) {
                title = title.substring(0, 10) + "…";
            }
            statNext.setText(title + " · " + ExamStore.countdownText(next, System.currentTimeMillis()));
        }
        if (updatedLabel != null) {
            updatedLabel.setText(ExamStore.formatUpdated(store.updatedAt()));
        }

        List<Exam> showing = "upcoming".equals(filter) ? upcoming
                : "finished".equals(filter) ? finished : all;
        listPanel.removeAll();
        if (showing.isEmpty()) {
            listPanel.add(Ui.emptyState("✎", "暂无考试安排",
                    "点右上角「同步考试」从教务系统拉取，或「手动添加」记录", null));
        } else {
            long now = System.currentTimeMillis();
            for (Exam exam : showing) {
                listPanel.add(examRow(exam, now));
                listPanel.add(Box.createVerticalStrut(8));
            }
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    private JComponent examRow(Exam exam, long now) {
        Ui.RoundPanel row = new Ui.RoundPanel(10);
        long end = exam.endMillis > 0 ? exam.endMillis : exam.startMillis;
        boolean ended = end > 0 && end < now;
        row.setFill(ended ? Theme.HOVER : Theme.SURFACE);
        row.setShadow(false);
        row.setStroke(Theme.BORDER);
        row.setLayout(new BorderLayout(12, 0));
        row.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 92));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));

        JPanel titleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        titleRow.setOpaque(false);
        if (!exam.stage.isEmpty()) {
            titleRow.add(Ui.badge(exam.stage, "brand"));
        }
        String name = exam.courseName.isEmpty() ? exam.session : exam.courseName;
        JLabel title = new JLabel(name.isEmpty() ? "未命名考试" : name);
        title.setFont(Ui.font(14, true));
        title.setForeground(ended ? Theme.TEXT3 : Theme.TEXT);
        titleRow.add(title);
        if (!exam.courseCode.isEmpty()) {
            titleRow.add(Ui.hint(exam.courseCode));
        }
        left.add(titleRow);
        left.add(Box.createVerticalStrut(4));

        StringBuilder meta = new StringBuilder();
        if (!exam.timeText.isEmpty()) {
            meta.append("时间：").append(exam.timeText);
        }
        String room = exam.displayRoom();
        if (!room.isEmpty()) {
            if (meta.length() > 0) {
                meta.append("   ");
            }
            meta.append("考场：").append(room);
        }
        if (!exam.seat.isEmpty()) {
            meta.append("（座号 ").append(exam.seat).append("）");
        }
        left.add(Ui.hint(meta.length() == 0 ? "时间与考场待定" : meta.toString()));

        if (!exam.ticket.isEmpty() || !exam.note.isEmpty()) {
            StringBuilder extra = new StringBuilder();
            if (!exam.ticket.isEmpty()) {
                extra.append("准考证：").append(exam.ticket);
            }
            if (!exam.note.isEmpty()) {
                if (extra.length() > 0) {
                    extra.append(" · ");
                }
                extra.append(exam.note);
            }
            left.add(Box.createVerticalStrut(2));
            left.add(Ui.hint(extra.toString()));
        }
        row.add(left, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        String countdown = ExamStore.countdownText(exam, now);
        String badgeType = ended ? "neutral"
                : (countdown.contains("今天") || countdown.contains("明天") || countdown.equals("进行中"))
                ? "error" : "warning";
        right.add(Ui.badge(countdown, badgeType));

        Ui.FlatButton del = Ui.textButton("删除");
        del.addActionListener(event -> {
            store.remove(exam);
            render();
            Ui.toast(this, "已删除考试记录", "success");
        });
        right.add(del);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    /** 同步考试：先用已保存教务 Cookie -> 再试信息门户自动登录 -> 最后弹窗浏览器登录。 */
    private void syncExams() {
        final String term = currentTerm;
        Ui.toast(this, "正在同步 " + term + " 考试安排…", "info");
        Ui.async(() -> {
            String savedCookie = prefs.getSecret("jwgl.cookie");
            if (savedCookie != null && !savedCookie.trim().isEmpty()) {
                try {
                    return ExamClient.fetch(savedCookie, term);
                } catch (Exception ignored) {
                    // 会话过期则继续走自动登录
                }
            }
            String[] account = CampusPages.resolveAccount(prefs);
            if (account != null && account[1] != null && !account[1].isEmpty()) {
                JwglPortalLogin.Result login = JwglPortalLogin.login(account[0], account[1]);
                if (login != null && login.ok()) {
                    prefs.setSecret("jwgl.cookie", login.cookie);
                    return ExamClient.fetch(login.cookie, term);
                }
            }
            return null;
        }, result -> {
            if (result != null) {
                store.save(result.exams, term);
                render();
                Ui.toast(this, "已同步 " + result.exams.size() + " 场考试（" + term + "）",
                        "success");
                return;
            }
            offerPortalBrowserLogin(term);
        }, error -> offerPortalBrowserLogin(term));
    }

    private void offerPortalBrowserLogin(final String term) {
        int answer = JOptionPane.showConfirmDialog(this,
                "教务会话未就绪或已失效。\n\n是否打开浏览器从「信息门户」登录一次？\n"
                        + "登录后会自动同步 " + term + " 的考试安排（同时课表也可复用）。",
                "同步考试安排", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        String browser = BrowserCookieGrabber.findBrowser();
        if (browser.isEmpty()) {
            Ui.toast(this, "未找到 Edge 或 Chrome 浏览器", "error");
            return;
        }
        final JDialog progress = new JDialog(
                (Frame) SwingUtilities.getWindowAncestor(this), "等待信息门户登录", true);
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBackground(Theme.BG);
        panel.setBorder(BorderFactory.createEmptyBorder(16, 18, 12, 18));
        panel.add(new JLabel("<html>已在浏览器打开信息门户登录页，请完成登录（最多等 3 分钟）…</html>"),
                BorderLayout.CENTER);
        final boolean[] cancelled = {false};
        Ui.FlatButton cancel = Ui.secondary("取消");
        cancel.addActionListener(e -> {
            cancelled[0] = true;
            progress.dispose();
        });
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        footer.add(cancel);
        panel.add(footer, BorderLayout.SOUTH);
        progress.setContentPane(panel);
        progress.setSize(460, 180);
        progress.setLocationRelativeTo(this);

        final Process[] proc = new Process[1];
        try {
            proc[0] = BrowserCookieGrabber.openLoginWindow(browser, JwglPortalLogin.loginUrl());
        } catch (Exception error) {
            Ui.toast(this, "打开浏览器失败：" + Ui.describe(error), "error");
            return;
        }

        Thread worker = new Thread(() -> {
            String cookie = BrowserCookieGrabber.waitForCookieJar(
                    "csujwc.its.csu.edu.cn", 180_000L, () -> cancelled[0]);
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
                if (cookie == null || cookie.isEmpty()) {
                    Ui.toast(this, "等待超时，未读取到教务会话", "warning");
                    return;
                }
                prefs.setSecret("jwgl.cookie", cookie);
                Ui.async(() -> ExamClient.fetch(cookie, term),
                        parsed -> {
                            store.save(parsed.exams, term);
                            render();
                            Ui.toast(this, "已同步 " + parsed.exams.size() + " 场考试", "success");
                        },
                        err -> Ui.toast(this, "拉取考试失败：" + Ui.describe(err), "error"));
            });
        }, "zn-exam-browser");
        worker.setDaemon(true);
        worker.start();
        progress.setVisible(true);
    }

    private void addManualDialog() {
        Ui.TextInput name = Ui.input("课程名称（如 高等数学）");
        Ui.TextInput stage = Ui.input("考试阶段（如 期末 / 期中）");
        stage.setText("期末");
        Ui.TextInput time = Ui.input("yyyy-MM-dd HH:mm~HH:mm");
        Ui.TextInput room = Ui.input("考场（如 潇湘校区C座402）");
        Ui.TextInput seat = Ui.input("座位号（可选）");
        Ui.TextInput note = Ui.input("备注（可选）");

        JPanel form = new JPanel(new GridLayout(6, 2, 10, 10));
        form.setOpaque(false);
        form.add(Ui.subtitle("课程名称"));
        form.add(name);
        form.add(Ui.subtitle("考试阶段"));
        form.add(stage);
        form.add(Ui.subtitle("考试时间"));
        form.add(time);
        form.add(Ui.subtitle("考场地点"));
        form.add(room);
        form.add(Ui.subtitle("座位号"));
        form.add(seat);
        form.add(Ui.subtitle("备注"));
        form.add(note);

        int result = JOptionPane.showConfirmDialog(this, form, "手动添加考试",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }
        String courseName = name.getText().trim();
        if (courseName.isEmpty()) {
            Ui.toast(this, "请填写课程名称", "warning");
            return;
        }
        String timeText = time.getText().trim();
        long[] range = parseTimeRange(timeText);
        Exam exam = new Exam(stage.getText().trim(), "", "", courseName,
                timeText, range[0], range[1], room.getText().trim(),
                seat.getText().trim(), "", note.getText().trim(), currentTerm);
        store.add(exam);
        render();
        Ui.toast(this, "已添加考试：" + courseName, "success");
    }

    private static long[] parseTimeRange(String text) {
        if (text == null || text.trim().isEmpty()) {
            return new long[]{0L, 0L};
        }
        try {
            String cleaned = text.trim().replace('/', '-');
            if (cleaned.contains("~") || cleaned.contains("-")) {
                String[] parts = cleaned.split("\\s+");
                if (parts.length >= 2) {
                    String date = parts[0];
                    String[] hm = parts[1].split("[~\\-—至]");
                    SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
                    long start = fmt.parse(date + " " + hm[0].trim()).getTime();
                    long end = hm.length > 1
                            ? fmt.parse(date + " " + hm[1].trim()).getTime()
                            : start + 7_200_000L;
                    return new long[]{start, end};
                }
            }
            SimpleDateFormat dateOnly = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
            long start = dateOnly.parse(cleaned).getTime();
            return new long[]{start, start + 7_200_000L};
        } catch (Exception ignored) {
            return new long[]{0L, 0L};
        }
    }
}
