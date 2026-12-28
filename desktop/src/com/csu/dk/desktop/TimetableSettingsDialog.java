package com.csu.dk.desktop;

import com.csu.dk.schedule.SectionTimes;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerDateModel;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

/** 课表设置对话框：开学周、周数、节次、作息、字号、行高、显示项、提醒。 */
final class TimetableSettingsDialog {

    private TimetableSettingsDialog() {
    }

    static void show(Component owner, DesktopPrefs prefs, Runnable onApply) {
        final JDialog dialog = new JDialog(
                (java.awt.Frame) javax.swing.SwingUtilities.getWindowAncestor(owner),
                "课表设置", true);
        dialog.setLayout(new BorderLayout());

        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(Color.WHITE);
        form.setBorder(BorderFactory.createEmptyBorder(16, 18, 8, 18));
        GridBagConstraints gc = new GridBagConstraints();
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(5, 0, 5, 10);

        // 开学第一周周一
        Calendar firstMonday = Calendar.getInstance();
        long saved = prefs.firstMondayMillis();
        if (saved > 0) {
            firstMonday.setTimeInMillis(saved);
        } else {
            firstMonday.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY);
        }
        JSpinner mondaySpinner = new JSpinner(new SpinnerDateModel(firstMonday.getTime(),
                null, null, Calendar.DAY_OF_MONTH));
        mondaySpinner.setEditor(new JSpinner.DateEditor(mondaySpinner, "yyyy-MM-dd"));
        mondaySpinner.setFont(Ui.font(13, false));

        JSpinner totalWeeks = new JSpinner(new SpinnerNumberModel(
                prefs.timetableTotalWeeks(), 1, 40, 1));
        JSpinner periods = new JSpinner(new SpinnerNumberModel(
                prefs.timetablePeriods(), 5, SectionTimes.MAX_SECTIONS, 1));
        JSpinner rowHeight = new JSpinner(new SpinnerNumberModel(
                prefs.timetableRowHeight(), 40, 120, 2));
        JSpinner fontSize = new JSpinner(new SpinnerNumberModel(
                prefs.timetableFontSize(), 10, 20, 1));
        JComboBox<String> remindCombo = new JComboBox<>(
                new String[]{"不提醒", "提前 5 分钟", "提前 10 分钟", "提前 15 分钟", "提前 30 分钟"});
        remindCombo.setFont(Ui.font(13, false));
        int minutes = prefs.remindMinutesBefore();
        boolean enabled = prefs.courseReminderEnabled();
        remindCombo.setSelectedIndex(enabled ? indexOfMinutes(minutes) : 0);

        JCheckBox showTeacher = new JCheckBox("卡片显示任课教师", prefs.timetableShowTeacher());
        showTeacher.setFont(Ui.font(13, false));
        showTeacher.setOpaque(false);
        JCheckBox showWeekend = new JCheckBox("显示周六、周日", prefs.timetableShowWeekend());
        showWeekend.setFont(Ui.font(13, false));
        showWeekend.setOpaque(false);

        final SectionTimes times = prefs.sectionTimes();
        JButton editTimes = Ui.secondary("编辑上下课时间…");
        JLabel timesHint = new JLabel("第1节 " + times.start(1) + "-" + times.end(1));
        timesHint.setFont(Ui.font(11, false));
        timesHint.setForeground(Theme.TEXT_HINT);
        final JLabel timesLabel = new JLabel();
        timesLabel.setFont(Ui.font(11, false));
        timesLabel.setForeground(Theme.TEXT_HINT);

        int row = 0;
        addRow(form, gc, row++, "开学第一周（周一）", mondaySpinner);
        addRow(form, gc, row++, "学期总周数", totalWeeks);
        addRow(form, gc, row++, "每日节次数量", periods);
        addRow(form, gc, row++, "课表行高（像素）", rowHeight);
        addRow(form, gc, row++, "课程字号", fontSize);
        addRow(form, gc, row++, "显示选项", aligned(showTeacher, showWeekend));
        addRow(form, gc, row++, "上课提醒", remindCombo);
        addRow(form, gc, row++, "上下课时间", aligned(editTimes, timesHint));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        buttons.setBackground(Color.WHITE);
        JButton cancel = Ui.secondary("取消");
        JButton save = Ui.primary("保存设置");
        buttons.add(cancel);
        buttons.add(save);
        dialog.add(form, BorderLayout.CENTER);
        dialog.add(buttons, BorderLayout.SOUTH);
        dialog.getRootPane().setDefaultButton(save);

        editTimes.addActionListener(e -> editSectionTimes(dialog, times, timesHint));
        cancel.addActionListener(e -> dialog.dispose());
        save.addActionListener(e -> {
            Date date = (Date) mondaySpinner.getValue();
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(date);
            setToMonday(calendar);
            prefs.setFirstMondayMillis(calendar.getTimeInMillis());
            prefs.setTimetableTotalWeeks((Integer) totalWeeks.getValue());
            prefs.setTimetablePeriods((Integer) periods.getValue());
            prefs.setTimetableRowHeight((Integer) rowHeight.getValue());
            prefs.setTimetableFontSize((Integer) fontSize.getValue());
            prefs.setTimetableShowTeacher(showTeacher.isSelected());
            prefs.setTimetableShowWeekend(showWeekend.isSelected());
            int index = remindCombo.getSelectedIndex();
            prefs.setCourseReminderEnabled(index > 0);
            prefs.setRemindMinutesBefore(index > 0 ? minutesOfIndex(index) : prefs.remindMinutesBefore());
            prefs.setSectionTimes(times);
            dialog.dispose();
            if (onApply != null) {
                onApply.run();
            }
        });
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    /** 编辑每节上下课时间。 */
    private static void editSectionTimes(JDialog owner, SectionTimes times, JLabel hint) {
        JDialog dialog = new JDialog(owner, "上下课时间", true);
        dialog.setLayout(new BorderLayout());
        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(Color.WHITE);
        form.setBorder(BorderFactory.createEmptyBorder(14, 16, 8, 16));
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(3, 0, 3, 8);
        JTextField[] starts = new JTextField[SectionTimes.MAX_SECTIONS + 1];
        JTextField[] ends = new JTextField[SectionTimes.MAX_SECTIONS + 1];
        for (int i = 1; i <= SectionTimes.MAX_SECTIONS; i++) {
            gc.gridy = i - 1;
            gc.gridx = 0;
            gc.fill = GridBagConstraints.NONE;
            JLabel label = new JLabel("第" + i + "节");
            label.setFont(Ui.font(12, false));
            label.setForeground(new Color(0x6B, 0x72, 0x80));
            form.add(label, gc);
            gc.gridx = 1;
            gc.fill = GridBagConstraints.HORIZONTAL;
            gc.weightx = 1;
            starts[i] = Ui.textField(times.start(i));
            starts[i].setPreferredSize(new java.awt.Dimension(90, 30));
            form.add(starts[i], gc);
            gc.gridx = 2;
            ends[i] = Ui.textField(times.end(i));
            ends[i].setPreferredSize(new java.awt.Dimension(90, 30));
            form.add(ends[i], gc);
        }
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        buttons.setBackground(Color.WHITE);
        JButton cancel = Ui.secondary("取消");
        JButton save = Ui.primary("保存");
        buttons.add(cancel);
        buttons.add(save);
        dialog.add(new JScrollPane(form), BorderLayout.CENTER);
        dialog.add(buttons, BorderLayout.SOUTH);
        cancel.addActionListener(e -> dialog.dispose());
        save.addActionListener(e -> {
            for (int i = 1; i <= SectionTimes.MAX_SECTIONS; i++) {
                times.set(i, starts[i].getText().trim(), ends[i].getText().trim());
            }
            hint.setText("第1节 " + times.start(1) + "-" + times.end(1));
            dialog.dispose();
        });
        dialog.setSize(360, 520);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    private static JPanel aligned(javax.swing.JComponent... components) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        panel.setOpaque(false);
        for (javax.swing.JComponent component : components) {
            panel.add(component);
        }
        return panel;
    }

    private static void addRow(JPanel form, GridBagConstraints gc, int row,
                               String label, javax.swing.JComponent field) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 0;
        JLabel text = new JLabel(label);
        text.setFont(Ui.font(12, false));
        text.setForeground(new Color(0x6B, 0x72, 0x80));
        form.add(text, gc);
        gc.gridx = 1;
        gc.weightx = 1;
        form.add(field, gc);
    }

    private static void setToMonday(Calendar calendar) {
        int dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK);
        int delta = dayOfWeek == Calendar.SUNDAY ? -6 : Calendar.MONDAY - dayOfWeek;
        calendar.add(Calendar.DAY_OF_MONTH, delta);
    }

    private static int indexOfMinutes(int minutes) {
        if (minutes >= 30) {
            return 4;
        }
        if (minutes >= 15) {
            return 3;
        }
        if (minutes >= 10) {
            return 2;
        }
        if (minutes >= 5) {
            return 1;
        }
        return 3;
    }

    private static int minutesOfIndex(int index) {
        switch (index) {
            case 1:
                return 5;
            case 2:
                return 10;
            case 3:
                return 15;
            case 4:
                return 30;
            default:
                return 15;
        }
    }

    static String formatDate(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd").format(new Date(millis));
    }
}