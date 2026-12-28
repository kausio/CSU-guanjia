package com.csu.dk.desktop;

import javax.swing.SwingUtilities;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;

/**
 * 运行控制：一键终止本程序在电脑上的所有后台服务。
 *
 * <p>用户场景：「我不想让这个软件继续在我电脑上跑」——点一下就把定时打卡、定时器、
 * 后台线程全部停掉并退出进程，不用去任务管理器里一个个结束。
 *
 * <p>注意：程序本身不注册开机自启，所以不需要额外清理启动项。
 */
final class DesktopRuntime {

    /** 各页面/服务可注册自己的停止钩子。 */
    private static final List<Runnable> STOPPERS = new ArrayList<>();

    private DesktopRuntime() {
    }

    static synchronized void registerStopper(Runnable stopper) {
        if (stopper != null && !STOPPERS.contains(stopper)) {
            STOPPERS.add(stopper);
        }
    }

    /** 终止所有服务并退出进程。 */
    static void terminateAll(DesktopPrefs prefs) {
        // 1) 关闭自动任务，避免下次启动又自动打卡
        try {
            prefs.setAutoEnabled(false);
        } catch (Exception ignored) {
        }
        // 2) 执行各模块的停止钩子（取消定时器、停止轮询等）
        List<Runnable> stoppers;
        synchronized (DesktopRuntime.class) {
            stoppers = new ArrayList<>(STOPPERS);
            STOPPERS.clear();
        }
        for (Runnable stopper : stoppers) {
            try {
                stopper.run();
            } catch (Exception ignored) {
            }
        }
        // 3) 关闭所有窗口
        try {
            SwingUtilities.invokeLater(() -> {
                for (Window window : Window.getWindows()) {
                    try {
                        window.dispose();
                    } catch (Exception ignored) {
                    }
                }
            });
        } catch (Exception ignored) {
        }
        // 4) 中断所有非守护线程（后台登录、抓取、更新检查等）
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread == Thread.currentThread() || thread.isDaemon()) {
                continue;
            }
            String name = thread.getName() == null ? "" : thread.getName();
            if (name.equals("DestroyJavaVM") || name.startsWith("AWT-") || name.startsWith("Swing")) {
                continue;
            }
            try {
                thread.interrupt();
            } catch (Exception ignored) {
            }
        }
        // 5) 退出进程（启动器会跟着结束，不留 javaw 残留）
        System.out.println("[runtime] 已终止所有软件服务，进程退出");
        System.exit(0);
    }
}