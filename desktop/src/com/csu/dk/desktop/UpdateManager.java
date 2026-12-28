package com.csu.dk.desktop;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;

/**
 * 电脑版应用内更新：检查 version.json → 下载新 exe → 校验 SHA-256 →
 * 生成替换脚本，退出后自动替换并重启。
 *
 * <p>运行中的 exe 无法自我覆盖，所以由启动器（Launcher.exe）把自身路径与 PID 传给 Java
 * （{@code -Dzn.exe} / {@code -Dzn.pid}），更新脚本等该 PID 退出后再替换文件。
 */
final class UpdateManager {

    /** 默认清单地址（可在设置里修改）。 */
    static final String DEFAULT_MANIFEST =
            "https://raw.githubusercontent.com/kausio/CSU-guanjia/main/version.json";

    /** 清单多通道回退（raw 在国内常被干扰，依次尝试其它通道）。 */
    static final String[] MANIFEST_FALLBACKS = {
            DEFAULT_MANIFEST,
            "https://ghfast.top/https://raw.githubusercontent.com/kausio/CSU-guanjia/main/version.json",
            "https://gh-proxy.com/https://raw.githubusercontent.com/kausio/CSU-guanjia/main/version.json",
            "https://cdn.jsdelivr.net/gh/kausio/CSU-guanjia@main/version.json",
    };

    /** 下载镜像前缀。 */
    static final String[] DOWNLOAD_PROXIES = {"", "https://ghfast.top/", "https://gh-proxy.com/"};

    static String[] manifestCandidates(DesktopPrefs prefs) {
        String custom = prefs.get("update.manifest", "");
        if (custom != null && !custom.trim().isEmpty()) {
            return new String[]{custom.trim()};
        }
        return MANIFEST_FALLBACKS.clone();
    }

    static final class Info {
        String version = "";
        String url = "";
        String sha256 = "";
        String notes = "";
        boolean force;
    }

    interface CheckCallback {
        void onResult(Info info, String error);
    }

    private UpdateManager() {
    }

    static String manifestUrl(DesktopPrefs prefs) {
        String custom = prefs.get("update.manifest", "");
        return custom == null || custom.trim().isEmpty() ? DEFAULT_MANIFEST : custom.trim();
    }

    static void setManifestUrl(DesktopPrefs prefs, String url) {
        prefs.set("update.manifest", url == null ? "" : url.trim());
    }

    /** 后台检查。 */
    static void check(final DesktopPrefs prefs, final CheckCallback callback) {
        Thread worker = new Thread(() -> {
            Info info = null;
            String error = null;
            StringBuilder failures = new StringBuilder();
            try {
                JSONObject json = null;
                Exception lastError = null;
                for (String candidate : manifestCandidates(prefs)) {
                    try {
                        json = fetchJson(candidate);
                        failures.setLength(0);
                        break;
                    } catch (Exception exception) {
                        lastError = exception;
                        failures.append(candidate).append(": ")
                                .append(exception.getMessage()).append("\n");
                    }
                }
                if (json == null) {
                    throw lastError == null
                            ? new IllegalStateException("所有清单通道均不可用")
                            : new IllegalStateException("所有清单通道均不可用：\n"
                            + failures.toString().trim(), lastError);
                }
                JSONObject windows = json.optJSONObject("windows");
                if (windows == null) {
                    windows = json;
                }
                String version = windows.optString("version", "");
                if (isNewer(version, DesktopApp.VERSION)) {
                    info = new Info();
                    info.version = version;
                    info.url = windows.optString("url", "");
                    info.sha256 = windows.optString("sha256", "");
                    info.notes = windows.optString("notes", "");
                    info.force = windows.optBoolean("force", false);
                }
            } catch (Exception exception) {
                error = exception.getMessage() == null ? "检查更新失败" : exception.getMessage();
            }
            final Info finalInfo = info;
            final String finalError = error;
            javax.swing.SwingUtilities.invokeLater(() -> callback.onResult(finalInfo, finalError));
        }, "zn-update-check");
        worker.setDaemon(true);
        worker.start();
    }

    /** 版本比较：4.0.10 > 4.0.9。 */
    static boolean isNewer(String remote, String local) {
        if (remote == null || remote.trim().isEmpty()) {
            return false;
        }
        String[] left = remote.trim().split("\\.");
        String[] right = local == null ? new String[0] : local.trim().split("\\.");
        int length = Math.max(left.length, right.length);
        for (int i = 0; i < length; i++) {
            int a = i < left.length ? parseInt(left[i]) : 0;
            int b = i < right.length ? parseInt(right[i]) : 0;
            if (a != b) {
                return a > b;
            }
        }
        return false;
    }

    private static int parseInt(String text) {
        try {
            return Integer.parseInt(text.replaceAll("[^0-9]", ""));
        } catch (Exception error) {
            return 0;
        }
    }

    /**
     * 下载并准备替换。
     *
     * @return 生成好的更新脚本；调用方应提示用户「重启后生效」并退出程序
     */
    static File downloadAndPrepare(DesktopPrefs prefs, Info info, ProgressListener listener)
            throws Exception {
        if (info.url == null || info.url.isEmpty()) {
            throw new IllegalStateException("更新地址为空");
        }
        File workDir = new File(System.getProperty("java.io.tmpdir"), "zn-update");
        if (!workDir.isDirectory() && !workDir.mkdirs()) {
            throw new IllegalStateException("无法创建临时目录");
        }
        File target = new File(workDir, "ZhongnanGuanjia-new.exe");
        download(info.url, target, listener);
        if (info.sha256 != null && !info.sha256.isEmpty()) {
            String actual = sha256(target);
            if (!actual.equalsIgnoreCase(info.sha256)) {
                throw new IllegalStateException("安装包校验失败（SHA-256 不匹配）");
            }
        }
        return writeUpdaterScript(target);
    }

    interface ProgressListener {
        void onPercent(int percent);
    }

    /** 生成「等待退出 → 替换 → 重启」脚本。 */
    private static File writeUpdaterScript(File newExe) throws Exception {
        String exe = System.getProperty("zn.exe", "");
        String pid = System.getProperty("zn.pid", "");
        if (exe == null || exe.trim().isEmpty()) {
            // 直接跑 jar 的场景（开发/诊断）：只提示文件位置
            return newExe;
        }
        File script = new File(newExe.getParentFile(), "apply-update.cmd");
        StringBuilder builder = new StringBuilder();
        builder.append("@echo off\r\n");
        builder.append("chcp 65001 >nul\r\n");
        builder.append("set TARGET=").append(exe).append("\r\n");
        builder.append("set SOURCE=").append(newExe.getAbsolutePath()).append("\r\n");
        if (pid != null && !pid.trim().isEmpty()) {
            builder.append(":wait\r\n");
            builder.append("tasklist /FI \"PID eq ").append(pid.trim())
                    .append("\" 2>nul | find \"").append(pid.trim()).append("\" >nul\r\n");
            builder.append("if not errorlevel 1 (\r\n");
            builder.append("  timeout /t 1 >nul\r\n");
            builder.append("  goto wait\r\n");
            builder.append(")\r\n");
        }
        builder.append("timeout /t 1 >nul\r\n");
        builder.append("move /y \"%SOURCE%\" \"%TARGET%\" >nul 2>&1\r\n");
        builder.append("start \"\" \"%TARGET%\"\r\n");
        builder.append("del \"%~f0\"\r\n");
        Files.write(script.toPath(), builder.toString().getBytes(StandardCharsets.UTF_8));
        return script;
    }

    /** 启动替换脚本（分离进程），随后调用方应退出程序。 */
    static void launchUpdater(File script) throws Exception {
        new ProcessBuilder("cmd", "/c", "start", "/min", "", script.getAbsolutePath())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
    }

    // ------------------------------------------------------------------
    // 网络与校验
    // ------------------------------------------------------------------

    private static JSONObject fetchJson(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(6000);
        connection.setRequestProperty("User-Agent", "CsuAssistant/" + DesktopApp.VERSION);
        try {
            int status = connection.getResponseCode();
            if (status != 200) {
                throw new IllegalStateException("清单返回 HTTP " + status);
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
            }
            return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            connection.disconnect();
        }
    }

    private static void download(String url, File target, ProgressListener listener)
            throws Exception {
        Exception last = null;
        StringBuilder reasons = new StringBuilder();
        for (String prefix : DOWNLOAD_PROXIES) {
            try {
                downloadOnce(prefix + url, target, listener);
                return;
            } catch (Exception error) {
                last = error;
                reasons.append(prefix.isEmpty() ? "直连" : prefix).append(": ")
                        .append(error.getMessage()).append("; ");
            }
        }
        throw new IllegalStateException("下载失败（已尝试多个通道）：" + reasons, last);
    }

    private static void downloadOnce(String url, File target, ProgressListener listener)
            throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(30000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "CsuAssistant/" + DesktopApp.VERSION);
        try {
            int status = connection.getResponseCode();
            if (status != 200) {
                throw new IllegalStateException("下载返回 HTTP " + status);
            }
            long total = connection.getContentLengthLong();
            long done = 0L;
            try (InputStream in = connection.getInputStream();
                 FileOutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[16384];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                    done += read;
                    if (total > 0 && listener != null) {
                        listener.onPercent((int) (done * 100 / total));
                    }
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
        }
        StringBuilder builder = new StringBuilder();
        for (byte value : digest.digest()) {
            builder.append(String.format(java.util.Locale.ROOT, "%02x", value));
        }
        return builder.toString();
    }
}
