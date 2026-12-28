package com.csu.dk.desktop;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * 单实例锁（仅绑定本机回环 127.0.0.1:47621）。
 *
 * <p>防止重复启动出现多个窗口与多个托盘图标：
 * 若已有实例在运行，新启动的进程会发送「SHOW」指令唤醒已有实例的主窗口并立即退出。
 */
final class SingleInstance {

    private static final int PORT = 47621;
    private static ServerSocket server;
    private static volatile Runnable onShowRequest;

    private SingleInstance() {
    }

    /**
     * 尝试抢占单实例锁。
     *
     * @return {@code true} 表示当前是唯一实例，可以继续启动；
     *         {@code false} 表示已有实例在运行（已通知其置顶显示，当前进程应直接退出）。
     */
    static synchronized boolean acquire() {
        try {
            server = new ServerSocket(PORT, 8, InetAddress.getByName("127.0.0.1"));
            Thread listener = new Thread(SingleInstance::listenLoop, "zn-single-instance");
            listener.setDaemon(true);
            listener.start();
            DesktopRuntime.registerStopper(SingleInstance::release);
            return true;
        } catch (Exception alreadyRunning) {
            notifyExistingInstance();
            return false;
        }
    }

    static void setOnShowRequest(Runnable callback) {
        onShowRequest = callback;
    }

    private static void listenLoop() {
        while (server != null && !server.isClosed()) {
            try (Socket client = server.accept()) {
                client.setSoTimeout(1500);
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                String line = reader.readLine();
                if ("SHOW".equals(line)) {
                    Runnable cb = onShowRequest;
                    if (cb != null) {
                        cb.run();
                    }
                }
            } catch (Exception ignored) {
                if (server == null || server.isClosed()) {
                    break;
                }
            }
        }
    }

    private static void notifyExistingInstance() {
        try (Socket socket = new Socket(InetAddress.getByName("127.0.0.1"), PORT)) {
            socket.setSoTimeout(1500);
            OutputStream out = socket.getOutputStream();
            out.write("SHOW\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (Exception ignored) {
        }
    }

    static synchronized void release() {
        if (server != null) {
            try {
                server.close();
            } catch (Exception ignored) {
            }
            server = null;
        }
    }
}
