package com.csu.dk.desktop;

import javax.imageio.ImageIO;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.Image;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.net.URL;

/**
 * Windows 系统托盘常驻与开机自启管理。
 *
 * <p>右键菜单使用 Swing {@link JPopupMenu}（走 Microsoft YaHei UI Unicode 渲染），
 * 彻底避免 Windows 下 {@code java.awt.PopupMenu} 在 {@code -Dfile.encoding=UTF-8} 时中文乱码的问题。
 */
final class TraySupport {

    private static TrayIcon trayIcon;
    private static boolean hintedOnce;

    private TraySupport() {
    }

    static synchronized boolean install(final JFrame frame, final Shell shell, final DesktopPrefs prefs) {
        if (!SystemTray.isSupported()) {
            return false;
        }
        if (trayIcon != null) {
            return true;
        }
        try {
            Image image = loadIcon();
            TrayIcon icon = new TrayIcon(image, "ZhongnanGuanjia v" + DesktopApp.VERSION);
            icon.setImageAutoSize(true);
            icon.addActionListener(e -> restoreWindow(frame));
            icon.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseReleased(MouseEvent e) {
                    if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                        java.awt.Point pt = null;
                        try {
                            java.awt.PointerInfo pi = java.awt.MouseInfo.getPointerInfo();
                            if (pi != null) {
                                pt = pi.getLocation();
                            }
                        } catch (Throwable ignored) {
                        }
                        int mx = pt != null ? pt.x : e.getXOnScreen();
                        int my = pt != null ? pt.y : e.getYOnScreen();
                        showSwingMenu(frame, shell, mx, my);
                    }
                }
            });
            SystemTray.getSystemTray().add(icon);
            trayIcon = icon;
            DesktopRuntime.registerStopper(TraySupport::dispose);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void showSwingMenu(final JFrame frame, final Shell shell, final int x, final int y) {
        SwingUtilities.invokeLater(() -> {
            final JDialog invoker = new JDialog((java.awt.Frame) null);
            invoker.setUndecorated(true);
            invoker.setAlwaysOnTop(true);
            invoker.setSize(1, 1);
            invoker.setLocation(x, y);

            JPopupMenu menu = new JPopupMenu();
            JMenuItem showItem = styledItem("打开中南管家");
            showItem.addActionListener(e -> restoreWindow(frame));
            JMenuItem ttItem = styledItem("查看本周课表");
            ttItem.addActionListener(e -> {
                restoreWindow(frame);
                SwingUtilities.invokeLater(() -> shell.show("timetable"));
            });
            JMenuItem aiItem = styledItem("AI 校园助手");
            aiItem.addActionListener(e -> {
                restoreWindow(frame);
                SwingUtilities.invokeLater(() -> shell.show("ai"));
            });
            JMenuItem exitItem = styledItem("彻底退出");
            exitItem.addActionListener(e -> {
                invoker.dispose();
                dispose();
                System.exit(0);
            });

            menu.add(showItem);
            menu.add(ttItem);
            menu.add(aiItem);
            menu.addSeparator();
            menu.add(exitItem);

            menu.addPopupMenuListener(new PopupMenuListener() {
                @Override
                public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                }

                @Override
                public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                    invoker.dispose();
                }

                @Override
                public void popupMenuCanceled(PopupMenuEvent e) {
                    invoker.dispose();
                }
            });

            invoker.setVisible(true);
            invoker.toFront();
            java.awt.Dimension pref = menu.getPreferredSize();
            java.awt.Rectangle screen = invoker.getGraphicsConfiguration().getBounds();
            int menuX = x;
            if (menuX + pref.width > screen.x + screen.width - 8) {
                menuX = screen.x + screen.width - pref.width - 8;
            }
            if (menuX < screen.x + 8) {
                menuX = screen.x + 8;
            }
            int menuY = y - pref.height - 6;
            if (menuY < screen.y + 8) {
                menuY = y + 6;
            }
            invoker.setLocation(menuX, menuY);
            menu.show(invoker, 0, 0);
        });
    }

    private static JMenuItem styledItem(String text) {
        JMenuItem item = new JMenuItem(text);
        item.setFont(Ui.font(13, false));
        return item;
    }

    static void restoreWindow(final JFrame frame) {
        if (frame == null) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            frame.setVisible(true);
            frame.setState(JFrame.NORMAL);
            frame.toFront();
            frame.requestFocus();
        });
    }

    static void hideToTray(JFrame frame) {
        if (frame == null) {
            return;
        }
        frame.setVisible(false);
        if (!hintedOnce) {
            hintedOnce = true;
            notifyDesktop("中南管家已转入后台运行",
                    "定时打卡与课前提醒将继续生效，双击右下角图标可随时恢复窗口。");
        }
    }

    static synchronized boolean notifyDesktop(String title, String message) {
        if (!SystemTray.isSupported()) {
            return false;
        }
        try {
            if (trayIcon == null) {
                TrayIcon icon = new TrayIcon(loadIcon(), "ZhongnanGuanjia");
                icon.setImageAutoSize(true);
                SystemTray.getSystemTray().add(icon);
                trayIcon = icon;
            }
            trayIcon.displayMessage(title, message, TrayIcon.MessageType.INFO);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static synchronized void dispose() {
        if (trayIcon != null && SystemTray.isSupported()) {
            try {
                SystemTray.getSystemTray().remove(trayIcon);
            } catch (Exception ignored) {
            }
            trayIcon = null;
        }
    }

    /** 设置或取消当前用户的 Windows 开机自启（仅在通过单文件 exe 运行时可用）。 */
    static String setAutoStart(boolean enable) {
        String exePath = System.getProperty("zn.exe", "").trim();
        if (enable && (exePath.isEmpty() || !new java.io.File(exePath).isFile())) {
            return "请通过单文件 .exe 启动后再开启开机自启";
        }
        try {
            ProcessBuilder pb = enable
                    ? new ProcessBuilder("reg", "add",
                            "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run",
                            "/v", "ZhongnanGuanjia", "/t", "REG_SZ",
                            "/d", "\"" + exePath + "\"", "/f")
                    : new ProcessBuilder("reg", "delete",
                            "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run",
                            "/v", "ZhongnanGuanjia", "/f");
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            int code = proc.waitFor();
            if (!enable && code != 0) {
                return "";
            }
            return code == 0 ? "" : "注册表写入返回码 " + code;
        } catch (Exception error) {
            return Ui.describe(error);
        }
    }

    private static Image loadIcon() {
        try {
            URL url = DesktopApp.class.getResource("/icon.png");
            if (url != null) {
                Image img = ImageIO.read(url);
                if (img != null) {
                    return img;
                }
            }
        } catch (Exception ignored) {
        }
        return new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
    }
}
