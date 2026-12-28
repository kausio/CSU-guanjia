package com.csu.dk.desktop;

import com.csu.dk.schedule.Course;
import com.csu.dk.schedule.CoursePalette;
import com.csu.dk.schedule.SectionTimes;
import com.csu.dk.schedule.TimetableLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** 新增 / 编辑课程对话框（含冲突检查、周次作用范围、颜色、备注）。 */
final class CourseDialog {

    private CourseDialog() {
    }

    /** 编辑结果回调。 */
    interface Callback {
        /** 保存：scopeCurrentWeek=true 表示只改当前教学周。 */
        void onSave(Course draft, boolean scopeCurrentWeek, Course existing);

        void onDelete(Course existing, boolean scopeCurrentWeek);
    }

    static void show(Component owner, Course existing, int defaultDay, int defaultSection,
                     int currentWeek, List<Course> allCourses, SectionTimes times,
                     Callback callback) {
        final JDialog dialog = new JDialog(
                (java.awt.Frame) javax.swing.SwingUtilities.getWindowAncestor(owner),
                existing == null ? "新增课程" : "编辑课程", true);
        dialog.setLayout(new BorderLayout());

        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(Color.WHITE);
        form.setBorder(BorderFactory.createEmptyBorder(16, 18, 8, 18));
        GridBagConstraints gc = new GridBagConstraints();
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(4, 0, 4, 10);
        gc.weightx = 1;

        JTextField nameField = Ui.textField(existing == null ? "" : existing.name);
        JTextField teacherField = Ui.textField(existing == null ? "" : existing.teacher);
        JTextField locationField = Ui.textField(existing == null ? "" : existing.location);
        JTextArea noteArea = Ui.textArea2(2);
        noteArea.setText(existing == null ? "" : existing.note);
        noteArea.setRows(2);

        String[] days = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        JComboBox<String> dayCombo = new JComboBox<>(days);
        dayCombo.setFont(Ui.font(13, false));
        int day = existing != null ? existing.dayOfWeek
                : (defaultDay >= 1 && defaultDay <= 7 ? defaultDay : 1);
        dayCombo.setSelectedIndex(Math.max(0, Math.min(6, day - 1)));

        JSpinner startSpinner = new JSpinner(new SpinnerNumberModel(
                existing != null ? existing.startSection
                        : Math.max(1, Math.min(SectionTimes.MAX_SECTIONS, defaultSection)),
                1, SectionTimes.MAX_SECTIONS, 1));
        JSpinner endSpinner = new JSpinner(new SpinnerNumberModel(
                existing != null ? existing.endSection
                        : Math.max(1, Math.min(SectionTimes.MAX_SECTIONS, defaultSection)),
                1, SectionTimes.MAX_SECTIONS, 1));

        JTextField weeksField = Ui.textField(existing == null ? "" : joinWeeks(existing.weeks));

        String[] colors = new String[CoursePalette.size() + 1];
        colors[0] = "自动（按课程名）";
        for (int i = 0; i < CoursePalette.size(); i++) {
            colors[i + 1] = "配色 " + (i + 1) + " · " + CoursePalette.colorName(i);
        }
        JComboBox<String> colorCombo = new JComboBox<>(colors);
        colorCombo.setFont(Ui.font(13, false));
        int colorIndex = existing == null ? -1 : existing.colorIndex;
        colorCombo.setSelectedIndex(colorIndex >= 0 && colorIndex < CoursePalette.size()
                ? colorIndex + 1 : 0);

        int row = 0;
        addRow(form, gc, row++, "课程名称", nameField);
        addRow(form, gc, row++, "任课教师", teacherField);
        addRow(form, gc, row++, "上课地点", locationField);
        addRow(form, gc, row++, "上课星期", dayCombo);

        JPanel sectionPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        sectionPanel.setOpaque(false);
        sectionPanel.add(startSpinner);
        sectionPanel.add(new JLabel("至"));
        sectionPanel.add(endSpinner);
        sectionPanel.add(new JLabel("节"));
        addRow(form, gc, row++, "起止节次", sectionPanel);

        addRow(form, gc, row++, "上课周次", weeksField);
        JLabel weeksHint = new JLabel("留空 = 每周；支持 1-16 或 1,3,5,7");
        weeksHint.setFont(Ui.font(11, false));
        weeksHint.setForeground(Theme.TEXT_HINT);
        gc.gridx = 1;
        gc.gridy = row++;
        form.add(weeksHint, gc);
        addRow(form, gc, row++, "课程颜色", colorCombo);

        JScrollPane noteScroll = new JScrollPane(noteArea);
        noteScroll.setPreferredSize(new Dimension(280, 54));
        noteScroll.setBorder(BorderFactory.createLineBorder(new Color(0xE5, 0xE7, 0xEB)));
        addRow(form, gc, row++, "课程备注", noteScroll);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        buttons.setBackground(Color.WHITE);
        JButton cancel = Ui.secondary("取消");
        JButton save = Ui.primary(existing == null ? "新增课程" : "保存修改");
        JButton delete = null;
        if (existing != null) {
            delete = Ui.danger("删除课程");
            buttons.add(delete);
        }
        buttons.add(cancel);
        buttons.add(save);

        dialog.add(form, BorderLayout.CENTER);
        dialog.add(buttons, BorderLayout.SOUTH);
        dialog.getRootPane().setDefaultButton(save);

        cancel.addActionListener(e -> dialog.dispose());
        dialog.pack();
        dialog.setLocationRelativeTo(owner);

        Runnable doSave = () -> {
            String courseName = nameField.getText().trim();
            if (courseName.isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "请填写课程名称", "提示",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }
            int start = (Integer) startSpinner.getValue();
            int end = (Integer) endSpinner.getValue();
            if (end < start) {
                JOptionPane.showMessageDialog(dialog, "结束节次不能早于起始节次", "提示",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }
            List<Integer> weeks = parseWeeks(weeksField.getText().trim());
            int selectedColor = colorCombo.getSelectedIndex() - 1;
            Course draft = new Course(courseName, teacherField.getText().trim(),
                    locationField.getText().trim(), dayCombo.getSelectedIndex() + 1,
                    start, end,
                    existing == null ? "" : existing.startTime,
                    existing == null ? "" : existing.endTime,
                    weeks, selectedColor, noteArea.getText().trim());

            List<Course> conflicts = TimetableLayout.conflicts(allCourses, draft, existing);
            if (!conflicts.isEmpty()) {
                StringBuilder message = new StringBuilder("该时段已有课程：\\n");
                for (Course conflict : conflicts) {
                    message.append("· ").append(conflict.name)
                            .append("（第").append(conflict.startSection).append("-")
                            .append(conflict.endSection).append("节）\\n");
                }
                message.append("\\n仍要保存吗？（不会覆盖原有课程）");
                int choice = JOptionPane.showConfirmDialog(dialog, message.toString(),
                        "时间冲突", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (choice != JOptionPane.YES_OPTION) {
                    return;
                }
            }
            boolean multiWeek = existing != null
                    && (existing.weeks.isEmpty() || existing.weeks.size() > 1);
            if (multiWeek) {
                Object[] options = {"仅当前教学周（第 " + currentWeek + " 周）", "全部教学周"};
                int choice = JOptionPane.showOptionDialog(dialog, "这次修改作用于：", "修改范围",
                        JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                        options, options[1]);
                if (choice < 0) {
                    return;
                }
                dialog.dispose();
                callback.onSave(draft, choice == 0, existing);
                return;
            }
            dialog.dispose();
            callback.onSave(draft, false, existing);
        };

        save.addActionListener(e -> doSave.run());
        if (delete != null) {
            delete.addActionListener(e -> {
                int confirm = JOptionPane.showConfirmDialog(dialog,
                        "确定删除「" + existing.name + "」吗？此操作不可撤销。", "删除课程",
                        JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (confirm != JOptionPane.YES_OPTION) {
                    return;
                }
                boolean multiWeek = existing.weeks.isEmpty() || existing.weeks.size() > 1;
                boolean scopeCurrent = false;
                if (multiWeek) {
                    Object[] options = {"仅当前教学周（第 " + currentWeek + " 周）", "全部教学周"};
                    int choice = JOptionPane.showOptionDialog(dialog, "删除范围：", "删除范围",
                            JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                            options, options[1]);
                    if (choice < 0) {
                        return;
                    }
                    scopeCurrent = choice == 0;
                }
                dialog.dispose();
                callback.onDelete(existing, scopeCurrent);
            });
        }
        dialog.setVisible(true);
    }

    private static void addRow(JPanel form, GridBagConstraints gc, int row,
                               String label, JComponent field) {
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

    /** 解析周次文本：1-16 / 1,3,5 / 空=每周。 */
    static List<Integer> parseWeeks(String text) {
        List<Integer> weeks = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) {
            return weeks;
        }
        for (String part : text.split("[,，\\\\s]+")) {
            if (part.isEmpty()) {
                continue;
            }
            int dash = part.indexOf('-');
            if (dash > 0) {
                try {
                    int from = Integer.parseInt(part.substring(0, dash).trim());
                    int to = Integer.parseInt(part.substring(dash + 1).trim());
                    for (int week = Math.max(1, from); week <= Math.min(40, to); week++) {
                        if (!weeks.contains(week)) {
                            weeks.add(week);
                        }
                    }
                } catch (NumberFormatException ignored) {
                }
            } else {
                try {
                    int week = Integer.parseInt(part.trim());
                    if (week >= 1 && week <= 40 && !weeks.contains(week)) {
                        weeks.add(week);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        java.util.Collections.sort(weeks);
        return weeks;
    }

    private static String joinWeeks(List<Integer> weeks) {
        if (weeks == null || weeks.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (Integer week : weeks) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(week);
        }
        return builder.toString();
    }
}