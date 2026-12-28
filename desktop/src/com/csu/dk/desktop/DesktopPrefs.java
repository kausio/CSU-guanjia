package com.csu.dk.desktop;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * 桌面版配置存储：%APPDATA%/ZhongnanGuanjia/config.properties
 * 密码与凭据用 AES-GCM 加密后保存。
 */
final class DesktopPrefs implements com.csu.dk.core.LoginGuard.Store {

    private static final String APP_DIR = "ZhongnanGuanjia";
    private final File file;
    private final AesCrypto crypto;
    private final Properties props = new Properties();

    DesktopPrefs() {
        File dir = resolveDir();
        this.file = new File(dir, "config.properties");
        this.crypto = new AesCrypto(new File(dir, "secret.key"));
        load();
    }

    /** 依次尝试 %APPDATA%、%LOCALAPPDATA%、用户目录、临时目录，取第一个可写的。 */
    private static File resolveDir() {
        List<File> candidates = new ArrayList<>();
        String override = System.getenv("ZHONGNAN_HOME");
        if (override != null && !override.trim().isEmpty()) {
            candidates.add(new File(override.trim()));
        }
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isEmpty()) {
            candidates.add(new File(appData, APP_DIR));
        }
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData != null && !localAppData.isEmpty()) {
            candidates.add(new File(localAppData, APP_DIR));
        }
        candidates.add(new File(System.getProperty("user.home"), APP_DIR));
        candidates.add(new File(System.getProperty("user.home"), "." + APP_DIR));
        candidates.add(new File(System.getProperty("java.io.tmpdir"), APP_DIR));

        for (File dir : candidates) {
            try {
                if (!dir.exists() && !dir.mkdirs()) {
                    continue;
                }
                File probe = new File(dir, ".writable");
                if (probe.exists() || probe.createNewFile()) {
                    probe.delete();
                    return dir;
                }
            } catch (Exception ignored) {
            }
        }
        File fallback = new File(System.getProperty("java.io.tmpdir"), APP_DIR);
        fallback.mkdirs();
        return fallback;
    }

    File directory() {
        return file.getParentFile();
    }

    private void load() {
        if (!file.exists()) {
            return;
        }
        try (FileInputStream in = new FileInputStream(file)) {
            props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    void save() {
        try (FileOutputStream out = new FileOutputStream(file)) {
            props.store(new OutputStreamWriter(out, StandardCharsets.UTF_8), "Zhongnan Guanjia config");
        } catch (Exception ignored) {
        }
    }

    // ---------- 账号 ----------

    List<String> accounts() {
        List<String> list = new ArrayList<>();
        String raw = props.getProperty("accounts", "");
        for (String part : raw.split(",")) {
            String name = part.trim();
            if (!name.isEmpty() && !list.contains(name)) {
                list.add(name);
            }
        }
        return list;
    }

    void addAccount(String username) {
        String name = username == null ? "" : username.trim();
        if (name.isEmpty()) {
            return;
        }
        List<String> list = accounts();
        if (!list.contains(name)) {
            list.add(name);
        }
        props.setProperty("accounts", String.join(",", list));
        save();
    }

    void removeAccount(String username) {
        List<String> list = accounts();
        list.remove(username);
        props.setProperty("accounts", String.join(",", list));
        props.remove("password." + username);
        props.remove("state." + username);
        props.remove("enabled." + username);
        save();
    }

    boolean enabled(String username) {
        return Boolean.parseBoolean(props.getProperty("enabled." + username, "true"));
    }

    void setEnabled(String username, boolean value) {
        props.setProperty("enabled." + username, String.valueOf(value));
        save();
    }

    String password(String username) {
        return crypto.decrypt(props.getProperty("password." + username, ""));
    }

    void setPassword(String username, String password) {
        if (password == null || password.isEmpty()) {
            props.remove("password." + username);
        } else {
            props.setProperty("password." + username, crypto.encrypt(password));
        }
        save();
    }

    String state(String username) {
        return crypto.decrypt(props.getProperty("state." + username, ""));
    }

    void setState(String username, String json) {
        if (json == null || json.isEmpty()) {
            props.remove("state." + username);
        } else {
            props.setProperty("state." + username, crypto.encrypt(json));
        }
        save();
    }

    // ---------- 定时打卡 ----------

    List<String> autoTimes() {
        List<String> list = new ArrayList<>();
        for (String part : props.getProperty("auto.times", "").split(",")) {
            String time = part.trim();
            if (time.matches("\\d{1,2}:\\d{2}")) {
                list.add(time);
            }
        }
        return list;
    }

    void setAutoTimes(List<String> times) {
        props.setProperty("auto.times", String.join(",", times));
        save();
    }

    boolean autoEnabled() {
        return Boolean.parseBoolean(props.getProperty("auto.enabled", "false"));
    }

    void setAutoEnabled(boolean value) {
        props.setProperty("auto.enabled", String.valueOf(value));
        save();
    }

    // ---------- 各服务凭据 ----------

    String get(String key, String def) {
        return props.getProperty(key, def);
    }

    String getSecret(String key) {
        return crypto.decrypt(props.getProperty(key, ""));
    }

    void setSecret(String key, String value) {
        if (value == null || value.isEmpty()) {
            props.remove(key);
        } else {
            props.setProperty(key, crypto.encrypt(value));
        }
        save();
    }

    void set(String key, String value) {
        if (value == null || value.isEmpty()) {
            props.remove(key);
        } else {
            props.setProperty(key, value);
        }
        save();
    }

    // ---------- 课表 ----------

    String timetable() {
        return props.getProperty("timetable", "");
    }

    void setTimetable(String json) {
        props.setProperty("timetable", json == null ? "" : json);
        save();
    }

    // ------------------------------------------------------------------
    // LoginGuard 持久化
    // ------------------------------------------------------------------

    @Override
    public int failures(String scope) {
        String raw = props.getProperty("guard.failures." + scope, "0");
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    @Override
    public void setFailures(String scope, int count) {
        props.setProperty("guard.failures." + scope, String.valueOf(count));
        save();
    }

    @Override
    public long cooldownUntil(String scope) {
        String raw = props.getProperty("guard.cooldown." + scope, "0");
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException error) {
            return 0L;
        }
    }

    @Override
    public void setCooldownUntil(String scope, long timeMillis) {
        props.setProperty("guard.cooldown." + scope, String.valueOf(timeMillis));
        save();
    }

    // ------------------------------------------------------------------
    // 课表外观 / 设置
    // ------------------------------------------------------------------

    /** 学期总周数。 */
    public int timetableTotalWeeks() {
        return parseInt(props.getProperty("timetable.totalWeeks", "20"), 20, 1, 40);
    }

    public void setTimetableTotalWeeks(int weeks) {
        props.setProperty("timetable.totalWeeks", String.valueOf(clamp(weeks, 1, 40)));
        save();
    }

    /** 每日节次数量。 */
    public int timetablePeriods() {
        return parseInt(props.getProperty("timetable.periods", "12"), 12, 1, 16);
    }

    public void setTimetablePeriods(int periods) {
        props.setProperty("timetable.periods", String.valueOf(clamp(periods, 1, 16)));
        save();
    }

    /** 行高（像素，按 100% 缩放计）。 */
    public int timetableRowHeight() {
        return parseInt(props.getProperty("timetable.rowHeight", "62"), 62, 40, 120);
    }

    public void setTimetableRowHeight(int height) {
        props.setProperty("timetable.rowHeight", String.valueOf(clamp(height, 40, 120)));
        save();
    }

    /** 课程字号（基准磅值）。 */
    public int timetableFontSize() {
        return parseInt(props.getProperty("timetable.fontSize", "14"), 14, 10, 20);
    }

    public void setTimetableFontSize(int size) {
        props.setProperty("timetable.fontSize", String.valueOf(clamp(size, 10, 20)));
        save();
    }

    /** 是否在卡片上显示教师。 */
    public boolean timetableShowTeacher() {
        return Boolean.parseBoolean(props.getProperty("timetable.showTeacher", "true"));
    }

    public void setTimetableShowTeacher(boolean value) {
        props.setProperty("timetable.showTeacher", String.valueOf(value));
        save();
    }

    /** 是否显示周末两列。 */
    public boolean timetableShowWeekend() {
        return Boolean.parseBoolean(props.getProperty("timetable.showWeekend", "true"));
    }

    public void setTimetableShowWeekend(boolean value) {
        props.setProperty("timetable.showWeekend", String.valueOf(value));
        save();
    }

    /** 作息时间 JSON（缺省时用学校默认）。 */
    public com.csu.dk.schedule.SectionTimes sectionTimes() {
        return com.csu.dk.schedule.SectionTimes.fromJson(props.getProperty("timetable.sectionTimes", ""));
    }

    public void setSectionTimes(com.csu.dk.schedule.SectionTimes times) {
        if (times == null) {
            return;
        }
        props.setProperty("timetable.sectionTimes", times.toJson());
        save();
    }

    /** 上课提醒是否开启。 */
    public boolean courseReminderEnabled() {
        return Boolean.parseBoolean(props.getProperty("timetable.reminder", "false"));
    }

    public void setCourseReminderEnabled(boolean value) {
        props.setProperty("timetable.reminder", String.valueOf(value));
        save();
    }

    /** 提前提醒分钟数。 */
    public int remindMinutesBefore() {
        return parseInt(props.getProperty("timetable.remindMinutes", "15"), 15, 0, 120);
    }

    public void setRemindMinutesBefore(int minutes) {
        props.setProperty("timetable.remindMinutes", String.valueOf(clamp(minutes, 0, 120)));
        save();
    }

    /** 开学第一周周一（毫秒，0 表示未设置）。 */
    public long firstMondayMillis() {
        String raw = props.getProperty("timetable.firstMonday", "0");
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException error) {
            return 0L;
        }
    }

    public void setFirstMondayMillis(long millis) {
        props.setProperty("timetable.firstMonday", String.valueOf(millis));
        save();
    }

    private static int parseInt(String raw, int fallback, int min, int max) {
        try {
            return clamp(Integer.parseInt(raw.trim()), min, max);
        } catch (Exception error) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        return Math.min(value, max);
    }

    // ------------------------------------------------------------------
    // 界面（v4.0 设计系统）
    // ------------------------------------------------------------------

    /** 侧边栏是否折叠（Campus OS 默认 68px 紧凑图标栏，可一键展开）。 */
    public boolean uiSidebarCollapsed() {
        return Boolean.parseBoolean(props.getProperty("ui.sidebarCollapsed", "true"));
    }

    public void setUiSidebarCollapsed(boolean value) {
        props.setProperty("ui.sidebarCollapsed", String.valueOf(value));
        save();
    }

    /** 字号缩放百分比（100 = 标准）。 */
    public int uiFontScale() {
        try {
            return Integer.parseInt(props.getProperty("ui.fontScale", "100").trim());
        } catch (Exception error) {
            return 100;
        }
    }

    public void setUiFontScale(int value) {
        props.setProperty("ui.fontScale", String.valueOf(Math.max(85, Math.min(125, value))));
        save();
    }

    /** 紧凑模式（行高与内边距略小）。 */
    public boolean uiCompact() {
        return Boolean.parseBoolean(props.getProperty("ui.compact", "false"));
    }

    public void setUiCompact(boolean value) {
        props.setProperty("ui.compact", String.valueOf(value));
        save();
    }

    /** 关闭主窗口时是否最小化到系统托盘后台运行。 */
    public boolean uiMinimizeToTray() {
        return Boolean.parseBoolean(props.getProperty("ui.minimizeToTray", "true"));
    }

    public void setUiMinimizeToTray(boolean value) {
        props.setProperty("ui.minimizeToTray", String.valueOf(value));
        save();
    }

    /** 是否已开启开机自启。 */
    public boolean uiAutoStart() {
        return Boolean.parseBoolean(props.getProperty("ui.autoStart", "false"));
    }

    public void setUiAutoStart(boolean value) {
        props.setProperty("ui.autoStart", String.valueOf(value));
        save();
    }

    /** 默认启动页面。 */
    public String uiStartPage() {
        return props.getProperty("ui.startPage", "dashboard");
    }

    public void setUiStartPage(String pageId) {
        props.setProperty("ui.startPage", pageId == null ? "dashboard" : pageId);
        save();
    }

    // ------------------------------------------------------------------
    // 数据备份 / 恢复
    // ------------------------------------------------------------------

    /** 把当前配置导出到文件（凭据保持密文）。 */
    public void backupTo(java.io.File target) throws java.io.IOException {
        java.util.Properties copy = new java.util.Properties();
        for (String name : props.stringPropertyNames()) {
            copy.setProperty(name, props.getProperty(name));
        }
        java.io.OutputStream out = new java.io.FileOutputStream(target);
        try {
            copy.store(out, "ZhongnanGuanjia backup v" + com.csu.dk.desktop.DesktopApp.VERSION);
        } finally {
            out.close();
        }
    }

    /** 从备份文件恢复（覆盖同名配置项）。 */
    public void restoreFrom(java.io.File source) throws java.io.IOException {
        java.util.Properties backup = new java.util.Properties();
        java.io.InputStream in = new java.io.FileInputStream(source);
        try {
            backup.load(in);
        } finally {
            in.close();
        }
        for (String name : backup.stringPropertyNames()) {
            props.setProperty(name, backup.getProperty(name));
        }
        save();
    }
}
