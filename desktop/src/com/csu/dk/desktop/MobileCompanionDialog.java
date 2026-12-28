package com.csu.dk.desktop;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.net.URI;
import java.util.List;

/**
 * 「iPhone 液态玻璃随身版」控制弹窗：一键开关、局域网地址、6 位安全口令与使用指引。
 */
final class MobileCompanionDialog {

    private MobileCompanionDialog() {
    }

    static void show(JFrame owner) {
        final JDialog dialog = new JDialog(owner, "iPhone 液态玻璃随身版", true);
        dialog.setSize(new Dimension(560, 560));
        dialog.setMinimumSize(new Dimension(520, 520));
        dialog.setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(0, 14)) {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                Theme.paintLiquidCanvas(g2, getWidth(), getHeight());
                g2.dispose();
            }
        };
        root.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 22));

        // 顶部状态与开关
        Ui.RoundPanel statusCard = Ui.card();
        JPanel statusRow = new JPanel(new BorderLayout(12, 0));
        statusRow.setOpaque(false);

        JPanel statusLeft = new JPanel();
        statusLeft.setOpaque(false);
        statusLeft.setLayout(new BoxLayout(statusLeft, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("电脑开着，iPhone Safari 随身使用");
        title.setFont(Ui.font(15, true));
        title.setForeground(Theme.TEXT);
        JLabel statusLabel = new JLabel();
        statusLabel.setFont(Ui.font(12, false));
        statusLeft.add(title);
        statusLeft.add(Box.createVerticalStrut(4));
        statusLeft.add(statusLabel);

        Ui.FlatButton toggleBtn = Ui.primary("开启随身服务");
        statusRow.add(statusLeft, BorderLayout.CENTER);
        statusRow.add(toggleBtn, BorderLayout.EAST);
        statusCard.add(statusRow, BorderLayout.CENTER);

        // 连接信息卡片
        Ui.RoundPanel infoCard = Ui.card();
        JPanel infoCol = new JPanel();
        infoCol.setOpaque(false);
        infoCol.setLayout(new BoxLayout(infoCol, BoxLayout.Y_AXIS));

        JLabel urlCaption = Ui.subtitle("iPhone 访问地址（同一 Wi-Fi / 热点）");
        urlCaption.setAlignmentX(JPanel.LEFT_ALIGNMENT);
        Ui.TextInput urlField = Ui.input("", 440);
        urlField.setEditable(false);
        urlField.setAlignmentX(JPanel.LEFT_ALIGNMENT);

        JPanel urlActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        urlActions.setOpaque(false);
        urlActions.setAlignmentX(JPanel.LEFT_ALIGNMENT);
        Ui.FlatButton copyWithPinBtn = Ui.primary("复制直达链接（免输口令）");
        Ui.FlatButton copyPlainBtn = Ui.secondary("复制纯地址");
        Ui.FlatButton previewBtn = Ui.secondary("本机预览");
        urlActions.add(copyWithPinBtn);
        urlActions.add(copyPlainBtn);
        urlActions.add(previewBtn);

        JLabel tsCaption = Ui.subtitle("Tailscale 5G 远程固定地址（外出用 5G 永久不变）");
        tsCaption.setAlignmentX(JPanel.LEFT_ALIGNMENT);
        Ui.TextInput tsField = Ui.input("未检测到 Tailscale 连接", 440);
        tsField.setEditable(false);
        tsField.setAlignmentX(JPanel.LEFT_ALIGNMENT);
        JPanel tsActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tsActions.setOpaque(false);
        tsActions.setAlignmentX(JPanel.LEFT_ALIGNMENT);
        Ui.FlatButton copyTsPinBtn = Ui.primary("复制 5G 远程直达链接");
        Ui.FlatButton copyTsPlainBtn = Ui.secondary("复制 5G 纯地址");
        tsActions.add(copyTsPinBtn);
        tsActions.add(copyTsPlainBtn);

        JLabel pinCaption = Ui.subtitle("6 位安全口令（防止校园网他人访问）");
        pinCaption.setAlignmentX(JPanel.LEFT_ALIGNMENT);
        JPanel pinRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        pinRow.setOpaque(false);
        pinRow.setAlignmentX(JPanel.LEFT_ALIGNMENT);
        JLabel pinValue = new JLabel();
        pinValue.setFont(Ui.display(22));
        pinValue.setForeground(Theme.BRAND);
        Ui.FlatButton resetPinBtn = Ui.secondary("重置口令");
        Ui.FlatButton copyFwBtn = Ui.secondary("复制防火墙放行命令");
        pinRow.add(pinValue);
        pinRow.add(resetPinBtn);
        pinRow.add(copyFwBtn);

        infoCol.add(urlCaption);
        infoCol.add(Box.createVerticalStrut(6));
        infoCol.add(urlField);
        infoCol.add(Box.createVerticalStrut(10));
        infoCol.add(urlActions);
        infoCol.add(Box.createVerticalStrut(12));
        infoCol.add(tsCaption);
        infoCol.add(Box.createVerticalStrut(6));
        infoCol.add(tsField);
        infoCol.add(Box.createVerticalStrut(8));
        infoCol.add(tsActions);
        infoCol.add(Box.createVerticalStrut(12));
        infoCol.add(pinCaption);
        infoCol.add(Box.createVerticalStrut(6));
        infoCol.add(pinRow);
        infoCard.add(infoCol, BorderLayout.CENTER);

        // 使用指引卡片
        Ui.RoundPanel tipCard = Ui.card();
        JLabel tips = new JLabel("<html><body style='width:440px;line-height:1.55'>"
                + "<b>使用步骤：</b><br>"
                + "1. 开启上方开关后，在 iPhone Safari 打开上面的地址（或微信发给自己点开）。<br>"
                + "2. 点击 Safari 底部「分享 → 添加到主屏幕」，即可以全屏液态玻璃 App 体验使用课表、待办、远程打卡与 AI 助手。<br>"
                + "3. <b>外出用 5G 流量</b>：电脑和 iPhone 同时装免费 <b>Tailscale</b>，把地址里的 IP 换成 Tailscale IP 即可远程连回宿舍电脑。"
                + "</body></html>");
        tips.setFont(Ui.font(12, false));
        tips.setForeground(Theme.TEXT2);
        tipCard.add(tips, BorderLayout.CENTER);

        JPanel center = new JPanel();
        center.setOpaque(false);
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
        center.add(statusCard);
        center.add(Box.createVerticalStrut(12));
        center.add(infoCard);
        center.add(Box.createVerticalStrut(12));
        center.add(tipCard);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        bottom.setOpaque(false);
        Ui.FlatButton closeBtn = Ui.secondary("关闭");
        closeBtn.addActionListener(e -> dialog.dispose());
        bottom.add(closeBtn);

        root.add(center, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(root);

        Runnable refreshUi = () -> {
            boolean running = MobileWebServer.isRunning();
            int port = MobileWebServer.isRunning() ? MobileWebServer.activePort() : MobileWebServer.configuredPort();
            List<String> ips = MobileWebServer.lanAddresses();
            statusLabel.setText(running
                    ? ("● 运行中 · 监听端口 " + port + "（已检测到 " + ips.size() + " 个局域网地址）")
                    : "○ 未开启（开启后重启软件也会自动保持开启）");
            statusLabel.setForeground(running ? Theme.OK : Theme.TEXT3);
            toggleBtn.setText(running ? "停止服务" : "开启随身服务");
            urlField.setText(MobileWebServer.primaryUrl(false));
            String tsUrl = MobileWebServer.tailscaleUrl(false);
            boolean hasTs = !tsUrl.isEmpty();
            tsField.setText(hasTs ? tsUrl : "未检测到 Tailscale（已安装并开启时自动识别）");
            copyTsPinBtn.setEnabled(hasTs);
            copyTsPlainBtn.setEnabled(hasTs);
            pinValue.setText(MobileWebServer.pin());
            previewBtn.setEnabled(running);
        };

        toggleBtn.addActionListener(e -> {
            if (MobileWebServer.isRunning()) {
                MobileWebServer.stop();
                Ui.toast(owner, "已停止 iPhone 随身访问服务", "info");
            } else {
                try {
                    int p = MobileWebServer.start(MobileWebServer.configuredPort());
                    Ui.toast(owner, "iPhone 随身服务已启动（端口 " + p + "）", "success");
                } catch (Exception err) {
                    Ui.toast(owner, "启动失败：" + Ui.describe(err), "error");
                }
            }
            refreshUi.run();
        });

        copyWithPinBtn.addActionListener(e -> {
            copyToClipboard(MobileWebServer.primaryUrl(true));
            Ui.toast(owner, "已复制直达链接（含安全口令），发到 iPhone Safari 打开即可", "success");
        });

        copyPlainBtn.addActionListener(e -> {
            copyToClipboard(MobileWebServer.primaryUrl(false));
            Ui.toast(owner, "已复制局域网地址", "info");
        });

        copyTsPinBtn.addActionListener(e -> {
            String u = MobileWebServer.tailscaleUrl(true);
            if (!u.isEmpty()) {
                copyToClipboard(u);
                Ui.toast(owner, "已复制 Tailscale 5G 远程直达链接，发到 iPhone Safari 打开即可", "success");
            }
        });

        copyTsPlainBtn.addActionListener(e -> {
            String u = MobileWebServer.tailscaleUrl(false);
            if (!u.isEmpty()) {
                copyToClipboard(u);
                Ui.toast(owner, "已复制 Tailscale 远程固定地址", "info");
            }
        });

        previewBtn.addActionListener(e -> {
            try {
                Desktop.getDesktop().browse(URI.create("http://127.0.0.1:" + MobileWebServer.activePort()
                        + "/?pin=" + MobileWebServer.pin()));
            } catch (Exception err) {
                Ui.toast(owner, "无法打开浏览器：" + Ui.describe(err), "warning");
            }
        });

        resetPinBtn.addActionListener(e -> {
            MobileWebServer.regeneratePin();
            refreshUi.run();
            Ui.toast(owner, "已重置 6 位安全口令，旧设备需重新验证", "info");
        });

        copyFwBtn.addActionListener(e -> {
            int port = MobileWebServer.isRunning() ? MobileWebServer.activePort() : MobileWebServer.configuredPort();
            String cmd = "netsh advfirewall firewall add rule name=\"ZhongnanGuanjia-Mobile\" dir=in action=allow protocol=TCP localport=" + port;
            copyToClipboard(cmd);
            Ui.toast(owner, "已复制放行命令，如手机连不上请在管理员终端粘贴执行", "info");
        });

        refreshUi.run();
        dialog.setVisible(true);
    }

    private static void copyToClipboard(String text) {
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        } catch (Exception ignored) {
        }
    }
}
