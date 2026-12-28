package com.csu.dk.desktop;

import com.csu.dk.core.Outcome;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;

/** 打卡页：状态概览、账号卡片、操作区、运行日志。 */
final class CheckinPage extends JPanel {

    private final DesktopPrefs prefs;
    private final CheckinService service;
    private final JPanel accountsBox = new JPanel();
    private Ui.TextInput timesField;
    private javax.swing.JCheckBox autoCheck;
    private javax.swing.JTextArea logArea;
    private javax.swing.JLabel statusLabel;
    private javax.swing.JLabel statusValue;
    private javax.swing.JLabel lastTimeValue;
    private javax.swing.JLabel accountCountValue;
    private javax.swing.JLabel runningValue;
    private String selectedAccount = "";

    private Timer timer;

    /** 所有活动中的定时器（用于「终止所有软件服务」时统一关掉）。 */
    private static final java.util.List<Timer> ACTIVE_TIMERS =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    static {
        DesktopRuntime.registerStopper(CheckinPage::stopAllTimers);
    }

    /** 停止所有定时打卡定时器（不修改用户设置）。 */
    static void stopAllTimers() {
        for (Timer active : ACTIVE_TIMERS) {
            try {
                active.cancel();
            } catch (Exception ignored) {
            }
        }
        ACTIVE_TIMERS.clear();
    }
    private String lastFired = "";
    private boolean logAutoScroll = true;
    private final List<String> logLines = new ArrayList<>();

    CheckinPage(DesktopPrefs prefs) {
        this.prefs = prefs;
        this.service = new CheckinService(prefs);
        setLayout(new BorderLayout());
        setOpaque(false);
        build();
        restoreAutoTimes();
    }

    private void build() {
        removeAll();
        JPanel page = Ui.page();

        Ui.FlatButton addAccount = Ui.iconTextButton(Ui.Icon.PLUS, "添加账号", true);
        addAccount.addActionListener(event -> addAccountDialog());
        JPanel header = Ui.header("打卡", "统一身份认证 · 一键完成每日校园打卡", addAccount);
        page.add(header, BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, Ui.GAP));
        body.setOpaque(false);
        body.add(buildStats(), BorderLayout.NORTH);

        JPanel columns = new JPanel(new GridLayout(1, 2, Ui.GAP, 0));
        columns.setOpaque(false);
        columns.add(buildAccountsCard());
        columns.add(buildActionsCard());
        body.add(columns, BorderLayout.CENTER);
        body.add(buildLogCard(), BorderLayout.SOUTH);

        page.add(body, BorderLayout.CENTER);
        add(page, BorderLayout.CENTER);
        reloadAccounts();
        revalidate();
        repaint();
    }

    private JPanel buildStats() {
        statusValue = new javax.swing.JLabel(prefs.get("checkin.lastStatus", "尚未查询"));
        lastTimeValue = new javax.swing.JLabel(prefs.get("checkin.lastTime", "—"));
        accountCountValue = new javax.swing.JLabel(String.valueOf(prefs.accounts().size()));
        runningValue = new javax.swing.JLabel(prefs.autoEnabled() ? "定时打卡已启用" : "手动模式");

        JPanel row = new JPanel(new GridLayout(1, 4, Ui.GAP, 0));
        row.setOpaque(false);
        String statusText = prefs.get("checkin.lastStatus", "尚未查询");
        String type = statusText.contains("成功") ? "success"
                : statusText.contains("失败") ? "error"
                : statusText.contains("尚未") ? "neutral" : "warning";
        row.add(tile("今日查询状态", statusValue, type));
        row.add(tileText("最近查询时间", lastTimeValue));
        row.add(tileText("已配置账号", accountCountValue));
        row.add(tileText("运行状态", runningValue));
        return row;
    }

    private Ui.RoundPanel tile(String title, javax.swing.JLabel value, String badgeType) {
        Ui.RoundPanel card = Ui.card();
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        javax.swing.JLabel label = Ui.subtitle(title);
        top.add(label, BorderLayout.WEST);
        card.add(top, BorderLayout.NORTH);
        value.setFont(Ui.font(17, true));
        value.setForeground(Theme.TEXT);
        card.add(value, BorderLayout.CENTER);
        card.add(Ui.badge("状态", badgeType), BorderLayout.SOUTH);
        return card;
    }

    private Ui.RoundPanel tileText(String title, javax.swing.JLabel value) {
        Ui.RoundPanel card = Ui.card();
        card.add(Ui.subtitle(title), BorderLayout.NORTH);
        value.setFont(Ui.font(17, true));
        value.setForeground(Theme.TEXT);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    // ------------------------------------------------------------------
    // 账号
    // ------------------------------------------------------------------

    private JPanel buildAccountsCard() {
        Ui.RoundPanel card = Ui.card();
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(Ui.title("账号管理"), BorderLayout.WEST);
        Ui.FlatButton add = Ui.textButton("+ 添加");
        add.addActionListener(event -> addAccountDialog());
        head.add(add, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        accountsBox.setOpaque(false);
        accountsBox.setLayout(new javax.swing.BoxLayout(accountsBox, javax.swing.BoxLayout.Y_AXIS));
        card.add(Ui.listScroll(accountsBox), BorderLayout.CENTER);
        return card;
    }

    private void reloadAccounts() {
        accountsBox.removeAll();
        List<String> accounts = prefs.accounts();
        if (accounts.isEmpty()) {
            accountsBox.add(Ui.emptyState("◌", "还没有账号",
                    "添加学号与统一身份认证密码后即可打卡", null));
        } else {
            for (String account : accounts) {
                accountsBox.add(accountCard(account));
                accountsBox.add(javax.swing.Box.createVerticalStrut(8));
            }
        }
        if (accountCountValue != null) {
            accountCountValue.setText(String.valueOf(accounts.size()));
        }
        accountsBox.revalidate();
        accountsBox.repaint();
        if (accountCountValue == null) {
            accountCountValue = new javax.swing.JLabel(String.valueOf(accounts.size()));
        }
    }

    private JComponent accountCard(String account) {
        boolean enabled = prefs.enabled(account);
        String password = prefs.password(account);
        boolean hasPassword = password != null && !password.isEmpty();
        final Ui.RoundPanel row = new Ui.RoundPanel(10);
        row.setFill(account.equals(selectedAccount) ? Theme.brandSoft() : Theme.SURFACE);
        row.setShadow(false);
        row.setStroke(Theme.BORDER);
        row.setLayout(new BorderLayout(12, 0));
        row.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        row.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));

        Shell.Avatar avatar = new Shell.Avatar(34);
        row.add(avatar, BorderLayout.WEST);

        JPanel info = new JPanel();
        info.setOpaque(false);
        info.setLayout(new javax.swing.BoxLayout(info, javax.swing.BoxLayout.Y_AXIS));
        javax.swing.JLabel id = new javax.swing.JLabel(Shell.maskId(account));
        id.setFont(Ui.font(13, true));
        id.setForeground(Theme.TEXT);
        javax.swing.JLabel sub = new JLabel(hasPassword ? "凭据已保存（已加密）" : "未保存密码");
        sub.setFont(Ui.font(11, false));
        sub.setForeground(hasPassword ? Theme.OK : Theme.WARN);
        info.add(id);
        info.add(javax.swing.Box.createVerticalStrut(2));
        info.add(sub);
        row.add(info, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        actions.setOpaque(false);
        actions.add(Ui.badge(enabled ? "已启用" : "已停用", enabled ? "success" : "neutral"));
        Ui.FlatButton toggle = Ui.textButton(enabled ? "停用" : "启用");
        toggle.addActionListener(event -> {
            prefs.setEnabled(account, !prefs.enabled(account));
            selectedAccount = account;
            reloadAccounts();
        });
        Ui.FlatButton remove = Ui.danger("删除");
        remove.addActionListener(event -> confirmRemove(account));
        actions.add(toggle);
        actions.add(remove);
        row.add(actions, BorderLayout.EAST);

        row.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                selectedAccount = account;
                reloadAccounts();
            }
        });
        return row;
    }

    private void addAccountDialog() {
        javax.swing.JPanel form = new javax.swing.JPanel(new GridLayout(2, 2, 10, 10));
        form.setOpaque(false);
        Ui.TextInput username = Ui.input("学号");
        Ui.PasswordInput password = Ui.password();
        form.add(Ui.subtitle("学号"));
        form.add(username);
        form.add(Ui.subtitle("统一身份认证密码"));
        form.add(password);
        int result = javax.swing.JOptionPane.showConfirmDialog(this, form, "添加账号",
                javax.swing.JOptionPane.OK_CANCEL_OPTION, javax.swing.JOptionPane.PLAIN_MESSAGE);
        if (result != javax.swing.JOptionPane.OK_OPTION) {
            return;
        }
        String name = username.getText().trim();
        if (name.isEmpty()) {
            Ui.toast(this, "请填写学号", "warning");
            return;
        }
        prefs.addAccount(name);
        prefs.setPassword(name, new String(password.getPassword()));
        selectedAccount = name;
        reloadAccounts();
        log("INFO", "已保存账号 " + Shell.maskId(name));
        Ui.toast(this, "账号已保存", "success");
    }

    private void confirmRemove(String account) {
        int answer = javax.swing.JOptionPane.showConfirmDialog(this,
                "确定删除账号 " + Shell.maskId(account) + " 吗？\n（只删除本机保存，不影响学校账号）",
                "删除账号", javax.swing.JOptionPane.YES_NO_OPTION,
                javax.swing.JOptionPane.WARNING_MESSAGE);
        if (answer != javax.swing.JOptionPane.YES_OPTION) {
            return;
        }
        prefs.removeAccount(account);
        reloadAccounts();
        log("WARN", "已删除账号 " + Shell.maskId(account));
    }

    // ------------------------------------------------------------------
    // 操作区
    // ------------------------------------------------------------------

    private JPanel buildActionsCard() {
        Ui.RoundPanel card = Ui.card();
        JPanel column = new JPanel(new BorderLayout(0, 12));
        column.setOpaque(false);
        column.add(Ui.title("执行操作"), BorderLayout.NORTH);

        JPanel buttons = new JPanel(new GridLayout(1, 3, 8, 0));
        buttons.setOpaque(false);
        Ui.FlatButton checkin = Ui.primary("一键打卡");
        checkin.addActionListener(event -> runAll(false));
        Ui.FlatButton status = Ui.secondary("只查状态");
        status.addActionListener(event -> runAll(true));
        Ui.FlatButton single = Ui.secondary("打卡选中账号");
        single.addActionListener(event -> runSelected());
        buttons.add(checkin);
        buttons.add(status);
        buttons.add(single);
        column.add(buttons, BorderLayout.CENTER);

        JPanel settings = new JPanel(new BorderLayout(0, 8));
        settings.setOpaque(false);
        JLabel caption = Ui.subtitle("定时打卡");
        settings.add(caption, BorderLayout.NORTH);
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        row.setOpaque(false);
        autoCheck = new javax.swing.JCheckBox("启用定时打卡");
        autoCheck.setOpaque(false);
        autoCheck.setFont(Ui.font(12, false));
        autoCheck.setForeground(Theme.TEXT2);
        timesField = Ui.input("21:30", 150);
        Ui.FlatButton apply = Ui.secondary("应用");
        apply.addActionListener(event -> applyAutoTimes());
        row.add(autoCheck);
        row.add(timesField);
        row.add(apply);
        settings.add(row, BorderLayout.CENTER);
        settings.add(Ui.hint("多个时间点用逗号分隔，例如 07:30,21:30"), BorderLayout.SOUTH);
        column.add(settings, BorderLayout.SOUTH);

        card.add(column, BorderLayout.CENTER);
        return card;
    }

    private List<String> enabledAccounts() {
        List<String> list = new ArrayList<>();
        for (String account : prefs.accounts()) {
            if (prefs.enabled(account)) {
                list.add(account);
            }
        }
        return list;
    }

    private void runAll(boolean statusOnly) {
        List<String> targets = enabledAccounts();
        if (targets.isEmpty()) {
            Ui.toast(this, "没有启用的账号", "warning");
            log("WARN", "没有启用的账号");
            return;
        }
        log("INFO", (statusOnly ? "查询状态：" : "开始打卡：") + targets.size() + " 个账号");
        statusLabel.setText("执行中…");
        Ui.async(() -> {
            service.runAll(targets, statusOnly, new CheckinService.Callback() {
                @Override
                public void onAccountStart(String username, int index, int total) {
                    SwingUtilities.invokeLater(() -> statusLabel.setText(
                            "(" + index + "/" + total + ") " + Shell.maskId(username)));
                }

                @Override
                public void onResult(String username, Outcome outcome) {
                    String message = outcome == null ? "无结果" : outcome.message;
                    SwingUtilities.invokeLater(() -> {
                        boolean ok = message.contains("成功") || message.contains("已打卡");
                        log(ok ? "SUCCESS" : "INFO", Shell.maskId(username) + " → " + message);
                        prefs.set("checkin.lastStatus", ok ? "查询成功" : "待处理");
                        prefs.set("checkin.lastTime",
                                new SimpleDateFormat("MM-dd HH:mm").format(new Date()));
                        refreshStats();
                    });
                }

                @Override
                public void onError(String username, String message) {
                    SwingUtilities.invokeLater(() -> log("ERROR",
                            Shell.maskId(username) + " ✗ " + message));
                }

                @Override
                public void onFinished(String summary) {
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText(summary);
                        log("INFO", summary);
                        prefs.set("checkin.lastTime",
                                new SimpleDateFormat("MM-dd HH:mm").format(new Date()));
                        refreshStats();
                    });
                }
            });
            return "";
        }, ignored -> {
        }, error -> {
            log("ERROR", "执行异常：" + Ui.describe(error));
            statusLabel.setText("执行失败");
        });
    }

    private void runSelected() {
        if (selectedAccount.isEmpty()) {
            Ui.toast(this, "请先在左侧选择账号", "warning");
            return;
        }
        Ui.async(() -> {
            try {
                Outcome outcome = service.runOne(selectedAccount, false);
                SwingUtilities.invokeLater(() -> log("INFO",
                        Shell.maskId(selectedAccount) + " → " + outcome.message));
            } catch (Exception error) {
                SwingUtilities.invokeLater(() -> log("ERROR",
                        Shell.maskId(selectedAccount) + " ✗ " + Ui.describe(error)));
            }
            return "";
        }, ignored -> {
        }, error -> log("ERROR", "执行异常：" + Ui.describe(error)));
    }

    private void refreshStats() {
        if (statusValue != null) {
            statusValue.setText(prefs.get("checkin.lastStatus", "尚未查询"));
        }
        if (lastTimeValue != null) {
            lastTimeValue.setText(prefs.get("checkin.lastTime", "—"));
        }
        if (runningValue != null) {
            runningValue.setText(prefs.autoEnabled() ? "定时打卡已启用" : "手动模式");
        }
    }

    private void applyAutoTimes() {
        List<String> times = new ArrayList<>();
        String raw = timesField.getText() == null ? "" : timesField.getText();
        for (String part : raw.split("[,，;； ]+")) {
            String time = part.trim();
            if (time.matches("\\d{1,2}:\\d{2}")) {
                times.add(time);
            }
        }
        if (times.isEmpty()) {
            Ui.toast(this, "时间格式应为 21:30", "warning");
            return;
        }
        prefs.setAutoTimes(times);
        prefs.setAutoEnabled(autoCheck.isSelected());
        startTimerIfNeeded();
        log("INFO", "定时打卡：" + String.join("、", times)
                + "（" + (autoCheck.isSelected() ? "已启用" : "未启用") + "）");
        Ui.toast(this, "定时打卡已保存", "success");
        refreshStats();
    }

    private void restoreAutoTimes() {
        if (timesField != null) {
            timesField.setText(String.join(",", prefs.autoTimes()));
        }
        if (autoCheck != null) {
            autoCheck.setSelected(prefs.autoEnabled());
        }
        startTimerIfNeeded();
    }

    private void startTimerIfNeeded() {
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
        if (!prefs.autoEnabled()) {
            return;
        }
        timer = new Timer("zn-checkin-timer", true);
        ACTIVE_TIMERS.add(timer);
        timer.schedule(new TimerTask() {
            @Override
            public void run() {
                String now = new SimpleDateFormat("HH:mm").format(new Date());
                if (prefs.autoTimes().contains(now) && !now.equals(lastFired)) {
                    lastFired = now;
                    SwingUtilities.invokeLater(() -> {
                        log("INFO", "定时触发 " + now);
                        runAll(false);
                    });
                }
            }
        }, 0, 20000);
    }

    // ------------------------------------------------------------------
    // 日志
    // ------------------------------------------------------------------

    private JPanel buildLogCard() {
        Ui.RoundPanel card = Ui.card();
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        left.add(Ui.title("运行日志"));
        statusLabel = Ui.hint("就绪");
        left.add(statusLabel);
        head.add(left, BorderLayout.WEST);

        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        tools.setOpaque(false);
        Ui.TextInput search = Ui.input("搜索日志", 150);
        search.setPreferredSize(new Dimension(150, 32));
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent event) {
                renderLogs(search.getText(), null);
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent event) {
                renderLogs(search.getText(), null);
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent event) {
            }
        });
        javax.swing.JComboBox<String> level = Ui.combo(new String[]{"全部", "成功", "信息", "警告", "错误"});
        level.setPreferredSize(new Dimension(96, 32));
        level.addActionListener(event -> renderLogs(search.getText(), (String) level.getSelectedItem()));
        Ui.FlatButton copy = Ui.textButton("复制");
        copy.addActionListener(event -> {
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(String.join("\n", logLines)), null);
            Ui.toast(this, "日志已复制", "success");
        });
        Ui.FlatButton clear = Ui.textButton("清空");
        clear.addActionListener(event -> {
            logLines.clear();
            renderLogs("", "全部");
        });
        Ui.FlatButton export = Ui.textButton("导出");
        export.addActionListener(event -> exportLogs());
        tools.add(search);
        tools.add(level);
        tools.add(copy);
        tools.add(clear);
        tools.add(export);
        head.add(tools, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        logArea = Ui.logArea();
        JScrollPane scroll = Ui.scroll(logArea);
        scroll.setPreferredSize(new Dimension(0, 150));
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    private void log(String level, String message) {
        String time = new SimpleDateFormat("HH:mm:ss").format(new Date());
        String line = "[" + time + "] " + level + "  " + message;
        logLines.add(line);
        if (logLines.size() > 500) {
            logLines.remove(0);
        }
        renderLogs("", null);
    }

    private void renderLogs(String keyword, String level) {
        if (logArea == null) {
            return;
        }
        StringBuilder builder = new StringBuilder();
        for (String line : logLines) {
            if (keyword != null && !keyword.isEmpty() && !line.contains(keyword)) {
                continue;
            }
            if (level != null && !"全部".equals(level)) {
                String tag = "成功".equals(level) ? "SUCCESS"
                        : "信息".equals(level) ? "INFO"
                        : "警告".equals(level) ? "WARN" : "ERROR";
                if (!line.contains(tag)) {
                    continue;
                }
            }
            builder.append(line).append('\n');
        }
        logArea.setText(builder.toString());
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private void exportLogs() {
        javax.swing.JFileChooser chooser = new javax.swing.JFileChooser();
        chooser.setSelectedFile(new java.io.File("zhongnan-checkin-log.txt"));
        if (chooser.showSaveDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            java.nio.file.Files.write(chooser.getSelectedFile().toPath(),
                    String.join("\n", logLines).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Ui.toast(this, "已导出日志", "success");
        } catch (Exception error) {
            Ui.toast(this, "导出失败：" + Ui.describe(error), "error");
        }
    }
}
