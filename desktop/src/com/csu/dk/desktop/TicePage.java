package com.csu.dk.desktop;

import com.csu.dk.core.TiceClient;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.List;

/**
 * 体测成绩页（对应「CSU课外体育」/ 校园智慧体育平台）。
 *
 * <p>只凭学号即可查询（平台自带的单点登录，不需要密码）：体测总评与各项成绩等级、
 * 体测明细、课外锻炼计划成绩（摸底测试等）以及跑步证书。默认预填本机保存的第一个账号学号，
 * 也可以手动改成自己的学号。数据来自 run.csu.edu.cn，与手机版 TiceActivity、iPhone 随身版同源。
 */
final class TicePage extends JPanel {

    private final DesktopPrefs prefs;
    private final JPanel contentPanel = new JPanel();
    private JTextField studentInput;
    private Ui.FlatButton queryButton;

    TicePage(DesktopPrefs prefs) {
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
        studentInput = Ui.input("输入学号", 16);
        String initial = "";
        List<String> accounts = prefs.accounts();
        if (!accounts.isEmpty()) {
            initial = accounts.get(0);
        }
        studentInput.setText(initial);
        studentInput.addActionListener(event -> query());
        queryButton = Ui.iconTextButton(Ui.Icon.REFRESH, "查询成绩", true);
        queryButton.addActionListener(event -> query());
        actions.add(Ui.hint("学号"));
        actions.add(studentInput);
        actions.add(queryButton);

        page.add(Ui.header("体测成绩", "CSU课外体育 · 学号直连查询体测总评、明细、计划成绩与跑步证书", actions),
                BorderLayout.NORTH);

        contentPanel.setOpaque(false);
        Ui.RoundPanel card = Ui.card();
        card.add(Ui.listScroll(contentPanel), BorderLayout.CENTER);
        page.add(card, BorderLayout.CENTER);
        add(page, BorderLayout.CENTER);
        showPlaceholder();
    }

    private void showPlaceholder() {
        contentPanel.removeAll();
        contentPanel.add(Ui.emptyState("◎", "输入学号查询体测成绩",
                "仅查询本人学号：体测总评 / 体测明细 / 课外锻炼计划成绩 / 跑步证书", null));
        refreshContent();
    }

    private void refreshContent() {
        contentPanel.revalidate();
        contentPanel.repaint();
    }

    private void query() {
        final String studentNo = studentInput.getText() == null ? "" : studentInput.getText().trim();
        if (studentNo.isEmpty()) {
            Ui.toast(this, "请先填写学号", "warning");
            return;
        }
        if (queryButton != null) {
            queryButton.setEnabled(false);
        }
        contentPanel.removeAll();
        contentPanel.add(Ui.loadingState("正在查询体测成绩…"));
        refreshContent();
        Ui.async(() -> TiceClient.fetch(studentNo),
                report -> {
                    if (queryButton != null) {
                        queryButton.setEnabled(true);
                    }
                    render(report);
                },
                error -> {
                    if (queryButton != null) {
                        queryButton.setEnabled(true);
                    }
                    showError(Ui.describe(error));
                });
    }

    private void showError(String message) {
        contentPanel.removeAll();
        Ui.FlatButton retry = Ui.secondary("重试");
        retry.addActionListener(event -> query());
        contentPanel.add(Ui.errorState(message, retry));
        refreshContent();
    }

    private void render(TiceClient.Report report) {
        contentPanel.removeAll();

        StringBuilder profile = new StringBuilder();
        append(profile, report.name);
        append(profile, report.studentNo);
        append(profile, report.college);
        append(profile, report.className);
        if (profile.length() > 0) {
            contentPanel.add(left(Ui.subtitle(profile + " · 数据来自 run.csu.edu.cn")));
            contentPanel.add(Box.createVerticalStrut(8));
        }

        if (report.terms.isEmpty()) {
            contentPanel.add(Ui.emptyState("—", "暂无体测成绩",
                    "平台没有返回体测记录，可能本学期尚未测试或成绩还未录入", null));
        } else {
            for (TiceClient.TermScore term : report.terms) {
                contentPanel.add(termBlock(term));
                contentPanel.add(Box.createVerticalStrut(10));
            }
            if (report.detailCount() == 0) {
                contentPanel.add(left(Ui.hint("体测明细：平台暂未返回原始明细（一般只有肺活量等已录入项目）")));
                contentPanel.add(Box.createVerticalStrut(8));
            }
        }

        contentPanel.add(sectionTitle("课外锻炼计划成绩"));
        if (report.plans.isEmpty()) {
            contentPanel.add(left(Ui.hint("暂无计划成绩（摸底测试等）")));
        } else {
            for (TiceClient.PlanRow plan : report.plans) {
                contentPanel.add(left(Ui.subtitle("· " + plan.describe())));
            }
        }
        contentPanel.add(Box.createVerticalStrut(12));

        contentPanel.add(sectionTitle("跑步证书"));
        if (report.certificates.isEmpty()) {
            String tip = report.runTip == null || report.runTip.trim().isEmpty()
                    ? "未查询到相关数据" : report.runTip.trim();
            contentPanel.add(left(Ui.hint(tip + "（校园跑记录仅在小程序内展示，平台未开放明细接口）")));
        } else {
            for (TiceClient.CertRow cert : report.certificates) {
                contentPanel.add(left(Ui.subtitle("· " + cert.describe())));
            }
        }
        contentPanel.add(Box.createVerticalStrut(4));
        refreshContent();
    }

    private JComponent termBlock(TiceClient.TermScore term) {
        Ui.RoundPanel block = new Ui.RoundPanel(14);
        block.setLayout(new BorderLayout(0, 8));
        block.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        block.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel head = new JPanel(new BorderLayout(8, 0));
        head.setOpaque(false);
        head.add(leftTitle(term.termLabel()), BorderLayout.WEST);
        head.add(Ui.badge(term.summary(), badgeType(term.conclusion)), BorderLayout.EAST);
        block.add(head, BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

        if (!term.items.isEmpty()) {
            JPanel grid = new JPanel(new GridLayout(0, 2, 14, 4));
            grid.setOpaque(false);
            for (TiceClient.ScoreItem item : term.items) {
                grid.add(left(Ui.subtitle(item.describe())));
            }
            body.add(left(grid));
            body.add(Box.createVerticalStrut(6));
        } else {
            body.add(left(Ui.hint("暂无分项成绩")));
            body.add(Box.createVerticalStrut(6));
        }

        if (!term.details.isEmpty()) {
            body.add(left(Ui.hint("体测明细")));
            for (TiceClient.DetailRow detail : term.details) {
                String line = "· " + detail.itemName + "：" + detail.score
                        + (detail.testDate.isEmpty() ? "" : "    " + detail.testDate);
                body.add(left(Ui.subtitle(line)));
            }
        }
        if (!term.updatedAt.isEmpty()) {
            body.add(Box.createVerticalStrut(4));
            body.add(left(Ui.hint("成绩更新时间：" + term.updatedAt)));
        }
        block.add(body, BorderLayout.CENTER);

        int height = block.getPreferredSize().height;
        block.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(height, 60)));
        return block;
    }

    private JComponent sectionTitle(String text) {
        JLabel label = Ui.sectionTitle(text);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        label.setBorder(BorderFactory.createEmptyBorder(4, 0, 6, 0));
        return label;
    }

    private static JLabel leftTitle(String text) {
        JLabel label = Ui.title(text);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private static <T extends JComponent> T left(T component) {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        return component;
    }

    private static String badgeType(String conclusion) {
        if (conclusion == null) {
            return "neutral";
        }
        if (conclusion.contains("不及格")) {
            return "error";
        }
        if (conclusion.contains("优秀") || conclusion.contains("良好") || conclusion.contains("及格")) {
            return "success";
        }
        return "brand";
    }

    private static void append(StringBuilder builder, String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        if (builder.length() > 0) {
            builder.append(" · ");
        }
        builder.append(value.trim());
    }
}
