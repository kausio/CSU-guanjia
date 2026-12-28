package com.csu.dk.desktop;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 提醒事项页（移植自手机版 4.9.6 ReminderActivity）。
 *
 * <p>整合课前提醒开关、考试/作业截止提醒、Windows 桌面托盘通知与自定义提醒事项。
 */
final class ReminderPage extends JPanel {

    private final DesktopPrefs prefs;
    private final ReminderStore store;
    private final JPanel listPanel = new JPanel();
    private String filter = "pending";

    ReminderPage(DesktopPrefs prefs) {
        this.prefs = prefs;
        this.store = new ReminderStore(prefs);
        setLayout(new BorderLayout());
        setOpaque(false);
        build();
    }

    private void build() {
        removeAll();
        JPanel page = Ui.page();

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        Ui.FlatButton test = Ui.secondary("测试通知");
        test.addActionListener(event -> {
            boolean ok = ReminderService.notifyDesktop("中南管家提醒测试",
                    "Windows 桌面通知已就绪，课前与截止提醒将自动弹出。");
            Ui.toast(this, ok ? "已发送 Windows 系统通知" : "当前环境不支持系统托盘通知",
                    ok ? "success" : "warning");
        });
        Ui.FlatButton add = Ui.iconTextButton(Ui.Icon.PLUS, "新增提醒", true);
        add.addActionListener(event -> editDialog(null));
        actions.add(test);
        actions.add(add);

        page.add(Ui.header("提醒事项", "课前提醒、考试临近通知与自定义待办提醒", actions),
                BorderLayout.NORTH);

        Ui.RoundPanel configCard = buildConfigCard();

        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tabs.setOpaque(false);
        String[][] options = {{"pending", "待提醒"}, {"done", "已完成"}, {"all", "全部"}};
        for (String[] option : options) {
            boolean active = option[0].equals(filter);
            Ui.FlatButton btn = active ? Ui.primary(option[1]) : Ui.secondary(option[1]);
            btn.addActionListener(event -> {
                filter = option[0];
                build();
            });
            tabs.add(btn);
        }

        listPanel.setOpaque(false);
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));

        Ui.RoundPanel listCard = Ui.card();
        listCard.add(tabs, BorderLayout.NORTH);
        listCard.add(Ui.listScroll(listPanel), BorderLayout.CENTER);

        JPanel body = new JPanel(new BorderLayout(0, Ui.GAP));
        body.setOpaque(false);
        body.add(configCard, BorderLayout.NORTH);
        body.add(listCard, BorderLayout.CENTER);

        page.add(body, BorderLayout.CENTER);
        add(page, BorderLayout.CENTER);
        render();
        revalidate();
        repaint();
    }

    private Ui.RoundPanel buildConfigCard() {
        Ui.RoundPanel card = Ui.card();
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 16, 4));
        row.setOpaque(false);

        JCheckBox courseBox = new JCheckBox("课前桌面提醒");
        courseBox.setOpaque(false);
        courseBox.setFont(Ui.font(13, false));
        courseBox.setForeground(Theme.TEXT);
        courseBox.setSelected(prefs.courseReminderEnabled());
        courseBox.addActionListener(event -> {
            prefs.setCourseReminderEnabled(courseBox.isSelected());
            Ui.toast(this, courseBox.isSelected() ? "已开启课前提醒" : "已关闭课前提醒", "success");
        });

        JComboBox<String> leadCombo = Ui.combo(new String[]{"10 分钟", "15 分钟", "20 分钟", "30 分钟"});
        int currentLead = prefs.remindMinutesBefore();
        leadCombo.setSelectedItem(currentLead + " 分钟");
        leadCombo.addActionListener(event -> {
            String sel = String.valueOf(leadCombo.getSelectedItem());
            try {
                int min = Integer.parseInt(sel.replaceAll("\\D+", ""));
                prefs.setRemindMinutesBefore(min);
                Ui.toast(this, "已设为提前 " + min + " 分钟提醒", "success");
            } catch (Exception ignored) {
            }
        });

        JCheckBox deadlineBox = new JCheckBox("考试临近提醒（提前 2 小时）");
        deadlineBox.setOpaque(false);
        deadlineBox.setFont(Ui.font(13, false));
        deadlineBox.setForeground(Theme.TEXT);
        deadlineBox.setSelected(store.deadlineReminderEnabled());
        deadlineBox.addActionListener(event -> {
            store.setDeadlineReminderEnabled(deadlineBox.isSelected());
            Ui.toast(this, deadlineBox.isSelected() ? "已开启考试临近提醒" : "已关闭考试临近提醒",
                    "success");
        });

        row.add(courseBox);
        row.add(Ui.subtitle("提前"));
        row.add(leadCombo);
        row.add(deadlineBox);
        card.add(row, BorderLayout.CENTER);
        return card;
    }

    void render() {
        listPanel.removeAll();
        List<ReminderStore.Item> items = store.all();
        int shown = 0;
        long now = System.currentTimeMillis();
        for (ReminderStore.Item item : items) {
            if ("pending".equals(filter) && item.done) {
                continue;
            }
            if ("done".equals(filter) && !item.done) {
                continue;
            }
            listPanel.add(itemRow(item, now));
            listPanel.add(Box.createVerticalStrut(6));
            shown++;
        }
        if (shown == 0) {
            listPanel.add(Ui.emptyState("🔔", "暂无提醒事项",
                    "点击右上角「新增提醒」创建一条桌面提醒", null));
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    private JComponent itemRow(ReminderStore.Item item, long now) {
        Ui.RoundPanel row = new Ui.RoundPanel(10);
        row.setFill(item.done ? Theme.HOVER : Theme.SURFACE);
        row.setShadow(false);
        row.setStroke(Theme.BORDER);
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 66));

        JCheckBox check = new JCheckBox();
        check.setOpaque(false);
        check.setSelected(item.done);
        check.addActionListener(event -> {
            store.setDone(item.id, check.isSelected());
            render();
        });
        row.add(check, BorderLayout.WEST);

        JPanel info = new JPanel();
        info.setOpaque(false);
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(item.title);
        title.setFont(Ui.font(13, true));
        title.setForeground(item.done ? Theme.TEXT3 : Theme.TEXT);
        String sub = ReminderStore.formatTime(item.timeMillis)
                + (item.note.isEmpty() ? "" : " · " + item.note);
        info.add(title);
        info.add(Box.createVerticalStrut(3));
        info.add(Ui.hint(sub));
        row.add(info, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        if (!item.done && item.timeMillis > 0) {
            boolean due = item.timeMillis <= now;
            right.add(Ui.badge(due ? "已到点" : "待触发", due ? "error" : "brand"));
        }
        Ui.FlatButton edit = Ui.textButton("编辑");
        edit.addActionListener(event -> editDialog(item));
        Ui.FlatButton del = Ui.textButton("删除");
        del.addActionListener(event -> {
            store.remove(item.id);
            render();
            Ui.toast(this, "已删除提醒", "success");
        });
        right.add(edit);
        right.add(del);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    private void editDialog(ReminderStore.Item existing) {
        ReminderStore.Item item = existing == null ? new ReminderStore.Item() : existing.copy();
        if (existing == null) {
            item.id = ReminderStore.newId();
        }
        Ui.TextInput title = Ui.input("提醒标题（如 交大物实验报告）");
        title.setText(item.title);
        Ui.TextInput time = Ui.input("yyyy-MM-dd HH:mm", 180);
        if (item.timeMillis > 0) {
            time.setText(ReminderStore.formatTime(item.timeMillis));
        } else {
            time.setText(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
                    .format(new Date(System.currentTimeMillis() + 3_600_000L)));
        }
        Ui.TextInput note = Ui.input("备注（可选）");
        note.setText(item.note);

        JPanel form = new JPanel(new GridLayout(3, 2, 10, 10));
        form.setOpaque(false);
        form.add(Ui.subtitle("提醒标题"));
        form.add(title);
        form.add(Ui.subtitle("提醒时间"));
        form.add(time);
        form.add(Ui.subtitle("备注"));
        form.add(note);

        int result = JOptionPane.showConfirmDialog(this, form,
                existing == null ? "新增提醒" : "编辑提醒",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }
        if (title.getText().trim().isEmpty()) {
            Ui.toast(this, "请填写提醒标题", "warning");
            return;
        }
        item.title = title.getText().trim();
        item.note = note.getText().trim();
        item.timeMillis = parseDateTime(time.getText().trim());
        item.notified = false;
        store.upsert(item);
        render();
        Ui.toast(this, existing == null ? "已新增提醒" : "已保存提醒", "success");
    }

    private static long parseDateTime(String text) {
        if (text == null || text.trim().isEmpty()) {
            return 0L;
        }
        String value = text.trim().replace('/', '-');
        String[] patterns = {"yyyy-MM-dd HH:mm", "yyyy-MM-dd"};
        for (String pattern : patterns) {
            try {
                return new SimpleDateFormat(pattern, Locale.CHINA).parse(value).getTime();
            } catch (Exception ignored) {
            }
        }
        return 0L;
    }
}
