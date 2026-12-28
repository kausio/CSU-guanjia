package com.csu.dk.desktop;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;

/**
 * 全局主题：浅色 / 深色 / 跟随系统，统一 Apple Liquid Glass 液态玻璃色彩与光影体系。
 *
 * <p>所有页面只能通过本类取色，禁止硬编码颜色。
 */
final class Theme {

    /** 主题模式。 */
    enum Mode {
        LIGHT("浅色"),
        DARK("深色"),
        SYSTEM("跟随系统");

        final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    // ---------------- 浅色（Apple Liquid Glass 液态玻璃） ----------------
    private static final Color L_BG = new Color(0xE6, 0xEE, 0xF9);
    private static final Color L_SURFACE = new Color(0xFF, 0xFF, 0xFF, 214);
    private static final Color L_SIDEBAR = new Color(0xFF, 0xFF, 0xFF, 198);
    private static final Color L_TEXT = new Color(0x11, 0x18, 0x27);
    private static final Color L_TEXT2 = new Color(0x52, 0x63, 0x7A);
    private static final Color L_TEXT3 = new Color(0x86, 0x96, 0xAC);
    private static final Color L_BORDER = new Color(0xFF, 0xFF, 0xFF, 232);
    private static final Color L_HOVER = new Color(0xFF, 0xFF, 0xFF, 236);
    private static final Color L_SELECTED = new Color(0x00, 0x7A, 0xFF, 32);
    private static final Color L_INPUT = new Color(0xFF, 0xFF, 0xFF, 188);

    // ---------------- 深色（Apple Liquid Glass 深海蓝宝石） ----------------
    private static final Color D_BG = new Color(0x0A, 0x10, 0x20);
    private static final Color D_SURFACE = new Color(0x1A, 0x26, 0x42, 162);
    private static final Color D_SIDEBAR = new Color(0x13, 0x1D, 0x35, 186);
    private static final Color D_TEXT = new Color(0xF0, 0xF5, 0xFF);
    private static final Color D_TEXT2 = new Color(0x9E, 0xB0, 0xCC);
    private static final Color D_TEXT3 = new Color(0x6D, 0x7F, 0x9C);
    private static final Color D_BORDER = new Color(0xFF, 0xFF, 0xFF, 48);
    private static final Color D_HOVER = new Color(0x25, 0x35, 0x5B, 178);
    private static final Color D_SELECTED = new Color(0x4D, 0xA3, 0xFF, 52);
    private static final Color D_INPUT = new Color(0x16, 0x22, 0x3C, 175);

    /** 品牌色（Apple Blue 液态发光色）。 */
    static final Color BRAND_LIGHT = new Color(0x00, 0x7A, 0xFF);
    static final Color BRAND_DARK = new Color(0x4D, 0xA3, 0xFF);
    static final Color BRAND_HOVER_LIGHT = new Color(0x00, 0x62, 0xCC);
    static final Color BRAND_HOVER_DARK = new Color(0x6B, 0xB4, 0xFF);
    static final Color OK_LIGHT = new Color(0x16, 0xA3, 0x6A);
    static final Color OK_DARK = new Color(0x4A, 0xDE, 0x80);
    static final Color WARN_LIGHT = new Color(0xF5, 0x9E, 0x0B);
    static final Color WARN_DARK = new Color(0xFB, 0xBF, 0x24);
    static final Color ERR_LIGHT = new Color(0xEF, 0x44, 0x44);
    static final Color ERR_DARK = new Color(0xF8, 0x71, 0x71);

    // ---------------- 当前生效值 ----------------
    static Color BG = L_BG;
    static Color SURFACE = L_SURFACE;
    static Color SIDEBAR = L_SIDEBAR;
    static Color TEXT = L_TEXT;
    static Color TEXT2 = L_TEXT2;
    static Color TEXT3 = L_TEXT3;
    /** 兼容旧名称。 */
    static Color TEXT_HINT = L_TEXT3;
    /** 兼容旧名称（次要文字）。 */
    static Color TEXT_SUB = L_TEXT2;
    static Color BORDER = L_BORDER;
    static Color HOVER = L_HOVER;
    static Color SELECTED = L_SELECTED;
    static Color INPUT = L_INPUT;
    static Color BRAND = BRAND_LIGHT;
    static Color BRAND_HOVER = BRAND_HOVER_LIGHT;
    static Color OK = OK_LIGHT;
    static Color WARN = WARN_LIGHT;
    static Color ERR = ERR_LIGHT;

    static boolean dark;
    static Mode mode = Mode.LIGHT;
    static int fontScale = 100;
    static boolean compact;

    private static DesktopPrefs prefs;
    private static final java.util.List<Runnable> LISTENERS = new java.util.ArrayList<>();

    private Theme() {
    }

    /** 初始化（读取持久化配置并求值）。 */
    static void init(DesktopPrefs desktopPrefs) {
        prefs = desktopPrefs;
        if (prefs != null) {
            String raw = prefs.get("ui.theme", "LIGHT");
            try {
                mode = Mode.valueOf(raw);
            } catch (Exception error) {
                mode = Mode.LIGHT;
            }
            fontScale = prefs.uiFontScale();
            compact = prefs.uiCompact();
        }
        refresh();
    }

    static void onChanged(Runnable listener) {
        LISTENERS.add(listener);
    }

    static void setMode(Mode newMode) {
        mode = newMode;
        if (prefs != null) {
            prefs.set("ui.theme", newMode.name());
        }
        refresh();
    }

    /** 在浅色/深色间快速切换（跟随系统时切到相反模式）。 */
    static void toggleMode() {
        setMode(isDark() ? Mode.LIGHT : Mode.DARK);
    }

    static final boolean IS_MAC = System.getProperty("os.name", "")
            .toLowerCase(java.util.Locale.ROOT).contains("mac");

    /** 跟随系统：Windows 读注册表，macOS 读 AppleInterfaceStyle。 */
    private static boolean systemPrefersDark() {
        try {
            if (IS_MAC) {
                Process process = new ProcessBuilder("defaults", "read", "-g", "AppleInterfaceStyle")
                        .redirectErrorStream(true).start();
                java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(process.getInputStream()));
                String line = reader.readLine();
                process.waitFor();
                return line != null && line.trim().equalsIgnoreCase("Dark");
            }
            Process process = new ProcessBuilder("reg", "query",
                    "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                    "/v", "AppsUseLightTheme")
                    .redirectErrorStream(true).start();
            java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(process.getInputStream()));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.contains("AppsUseLightTheme")) {
                    return line.trim().endsWith("0x0");
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    static void refresh() {
        dark = mode == Mode.DARK || (mode == Mode.SYSTEM && systemPrefersDark());
        BG = dark ? D_BG : L_BG;
        SURFACE = dark ? D_SURFACE : L_SURFACE;
        SIDEBAR = dark ? D_SIDEBAR : L_SIDEBAR;
        TEXT = dark ? D_TEXT : L_TEXT;
        TEXT2 = dark ? D_TEXT2 : L_TEXT2;
        TEXT3 = dark ? D_TEXT3 : L_TEXT3;
        TEXT_HINT = TEXT3;
        TEXT_SUB = TEXT2;
        BORDER = dark ? D_BORDER : L_BORDER;
        HOVER = dark ? D_HOVER : L_HOVER;
        SELECTED = dark ? D_SELECTED : L_SELECTED;
        INPUT = dark ? D_INPUT : L_INPUT;
        BRAND = dark ? BRAND_DARK : BRAND_LIGHT;
        BRAND_HOVER = dark ? BRAND_HOVER_DARK : BRAND_HOVER_LIGHT;
        OK = dark ? OK_DARK : OK_LIGHT;
        WARN = dark ? WARN_DARK : WARN_LIGHT;
        ERR = dark ? ERR_DARK : ERR_LIGHT;
        for (Runnable listener : new java.util.ArrayList<>(LISTENERS)) {
            try {
                listener.run();
            } catch (Exception ignored) {
            }
        }
    }

    static boolean isDark() {
        return dark;
    }

    static String modeLabel() {
        return (dark ? "深色" : "浅色") + (mode == Mode.SYSTEM ? "（跟随系统）" : "");
    }

    /** 按百分比缩放字号（配合界面缩放设置）。 */
    static int size(int base) {
        int value = Math.round(base * fontScale / 100f);
        return compact ? Math.max(10, value - 1) : value;
    }

    /** 半透明色（用于浅色底）。 */
    static Color alpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(),
                Math.max(0, Math.min(255, alpha)));
    }

    /** 线性插值两种颜色（用于悬停与选中过渡动画）。 */
    static Color mix(Color a, Color b, float t) {
        float clamped = Math.max(0f, Math.min(1f, t));
        int r = Math.round(a.getRed() + (b.getRed() - a.getRed()) * clamped);
        int g = Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * clamped);
        int bl = Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * clamped);
        int al = Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * clamped);
        return new Color(r, g, bl, al);
    }

    // ---------------- Apple Liquid Glass 专属材质接口 ----------------

    /** 玻璃卡片顶部反光渐变色。 */
    static Color glassTop() {
        return dark ? new Color(0x21, 0x31, 0x56, 178) : new Color(0xFF, 0xFF, 0xFF, 232);
    }

    /** 玻璃卡片底部通透渐变色。 */
    static Color glassBottom() {
        return dark ? new Color(0x14, 0x1F, 0x3A, 146) : new Color(0xF6, 0xFA, 0xFF, 194);
    }

    /** 玻璃卡片高光描边（Specular Rim）。 */
    static Color glassRim() {
        return dark ? new Color(0xFF, 0xFF, 0xFF, 58) : new Color(0xFF, 0xFF, 0xFF, 245);
    }

    /** 玻璃卡片外层柔和阴影。 */
    static Color glassShadow() {
        return dark ? new Color(0x00, 0x00, 0x00, 56) : new Color(0x10, 0x2A, 0x58, 18);
    }

    /** 玻璃侧栏 / 顶栏分隔线。 */
    static Color glassDivider() {
        return dark ? new Color(0xFF, 0xFF, 0xFF, 32) : new Color(0xC7, 0xD8, 0xEE, 160);
    }

    /** 选中态玻璃药丸的高光描边。 */
    static Color glassSelectedRim() {
        return dark ? new Color(0x4D, 0xA3, 0xFF, 108) : new Color(0x00, 0x7A, 0xFF, 76);
    }

    /** 绘制 Apple Liquid Glass Pro 多层通透玻璃材质（投影 + 垂直玻璃渐变 + 顶部内高光 + 外高光描边）。 */
    static void paintGlassSurface(Graphics2D g, int x, int y, int w, int h,
                                  int radius, boolean elevated, Color customFill, Color customStroke) {
        if (w <= 2 || h <= 2) {
            return;
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int inset = elevated ? 2 : 0;
        if (elevated) {
            g.setColor(alpha(glassShadow(), dark ? 64 : 18));
            g.fill(new java.awt.geom.RoundRectangle2D.Float(x + 1, y + 3, w - 2, h - 3, radius + 2, radius + 2));
            g.setColor(alpha(glassShadow(), dark ? 30 : 9));
            g.fill(new java.awt.geom.RoundRectangle2D.Float(x, y + 5, w, h - 5, radius + 4, radius + 4));
        }
        float bx = x + inset;
        float by = y + inset;
        float bw = w - inset * 2 - 1;
        float bh = h - inset * 2 - 1;
        java.awt.geom.RoundRectangle2D body = new java.awt.geom.RoundRectangle2D.Float(bx, by, bw, bh, radius, radius);
        if (customFill == null) {
            g.setPaint(new GradientPaint(bx, by, glassTop(), bx, by + bh, glassBottom()));
        } else {
            g.setColor(customFill);
        }
        g.fill(body);

        // 顶部柔和镜面高光折射条（不使用 g.clip，避免与 Swing 双缓冲冲突）
        if (bh > 24 && (customFill == null || customFill.getAlpha() < 245)) {
            Color sheenTop = dark ? new Color(255, 255, 255, 24) : new Color(255, 255, 255, 96);
            Color sheenBot = new Color(255, 255, 255, 0);
            float sh = Math.min(26f, bh * 0.35f);
            g.setPaint(new GradientPaint(bx, by, sheenTop, bx, by + sh, sheenBot));
            g.fill(new java.awt.geom.RoundRectangle2D.Float(bx + 1, by + 1, bw - 2, sh, radius, radius));
        }

        Color rim = customStroke != null ? customStroke : (customFill == null ? glassRim() : null);
        if (rim != null) {
            g.setColor(rim);
            g.setStroke(new java.awt.BasicStroke(1.2f));
            g.draw(new java.awt.geom.RoundRectangle2D.Float(bx + 0.6f, by + 0.6f,
                    bw - 1.2f, bh - 1.2f, radius, radius));
        }
    }

    /** 绘制 Apple Liquid Glass 环境光背景画布（对角通透渐变 + 三重柔和环境光晕）。 */
    static void paintLiquidCanvas(Graphics2D g, int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        Color start = dark ? new Color(0x06, 0x0B, 0x18) : new Color(0xD4, 0xE5, 0xFA);
        Color end = dark ? new Color(0x0D, 0x17, 0x30) : new Color(0xEE, 0xF5, 0xFF);
        g.setPaint(new GradientPaint(0, 0, start, w, h, end));
        g.fillRect(0, 0, w, h);

        // 1. 右上角天蓝环境光晕
        float r1 = Math.max(w, h) * 0.56f;
        Point2D c1 = new Point2D.Float(w * 0.85f, h * 0.08f);
        Color orb1 = dark ? new Color(0x25, 0x63, 0xEB, 68) : new Color(0x60, 0xA5, 0xFA, 66);
        g.setPaint(new RadialGradientPaint(c1, Math.max(1f, r1),
                new float[]{0f, 1f}, new Color[]{orb1, new Color(orb1.getRed(), orb1.getGreen(), orb1.getBlue(), 0)}));
        g.fillRect(0, 0, w, h);

        // 2. 左下角薰衣草紫蓝环境光晕
        float r2 = Math.max(w, h) * 0.50f;
        Point2D c2 = new Point2D.Float(w * 0.14f, h * 0.90f);
        Color orb2 = dark ? new Color(0x7C, 0x3A, 0xED, 48) : new Color(0x81, 0x8C, 0xF8, 46);
        g.setPaint(new RadialGradientPaint(c2, Math.max(1f, r2),
                new float[]{0f, 1f}, new Color[]{orb2, new Color(orb2.getRed(), orb2.getGreen(), orb2.getBlue(), 0)}));
        g.fillRect(0, 0, w, h);

        // 3. 右中偏下冰青柔光
        float r3 = Math.max(w, h) * 0.40f;
        Point2D c3 = new Point2D.Float(w * 0.68f, h * 0.62f);
        Color orb3 = dark ? new Color(0x0E, 0xA5, 0xE9, 32) : new Color(0x38, 0xBD, 0xF8, 32);
        g.setPaint(new RadialGradientPaint(c3, Math.max(1f, r3),
                new float[]{0f, 1f}, new Color[]{orb3, new Color(orb3.getRed(), orb3.getGreen(), orb3.getBlue(), 0)}));
        g.fillRect(0, 0, w, h);
    }

    /** 品牌渐变终点色（用于主按钮与品牌标识）。 */
    static Color brandGradientEnd() {
        return dark ? new Color(0x25, 0x63, 0xEB) : new Color(0x28, 0x8E, 0xFF);
    }

    /** 品牌浅底（半透明液态蓝）。 */
    static Color brandSoft() {
        return dark ? new Color(0x4D, 0xA3, 0xFF, 44) : new Color(0x00, 0x7A, 0xFF, 26);
    }

    /** 成功/警告/错误的浅底（通透半透明，适配液态玻璃卡片）。 */
    static Color soft(Color base) {
        if (dark) {
            return new Color(base.getRed(), base.getGreen(), base.getBlue(), 42);
        }
        return new Color(base.getRed(), base.getGreen(), base.getBlue(), 26);
    }
}
