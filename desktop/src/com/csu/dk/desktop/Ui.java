package com.csu.dk.desktop;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * 统一组件库：卡片、按钮、输入框、徽章、统计块、空/错/加载状态、表格、提示。
 * 所有颜色来自 {@link Theme}，所有尺寸按 {@link Theme#size(int)} 缩放。
 */
final class Ui {

    /** 大型容器圆角（Apple Liquid Glass）。 */
    static final int RADIUS_LARGE = 18;
    /** 普通卡片圆角（Apple Liquid Glass）。 */
    static final int RADIUS_CARD = 16;
    /** 按钮与输入控件圆角。 */
    static final int RADIUS_CONTROL = 10;
    /** 小型标签圆角。 */
    static final int RADIUS_BADGE = 8;
    /** 页面边距。 */
    static final int PAGE_PAD = 22;
    /** 卡片间距。 */
    static final int GAP = 14;

    private Ui() {
    }

    // ------------------------------------------------------------------
    // 基础字体
    // ------------------------------------------------------------------

    private static String uiFontFamily() {
        return Theme.IS_MAC ? "PingFang SC" : "Microsoft YaHei UI";
    }

    static Font font(int size, boolean bold) {
        return new Font(uiFontFamily(), bold ? Font.BOLD : Font.PLAIN, Theme.size(size));
    }

    static Font display(int size) {
        return new Font(uiFontFamily(), Font.BOLD, Theme.size(size));
    }

    /**
     * 等宽/日志字体：必须能显示中文。
     *
     * <p>Windows 优先 Cascadia Mono → Consolas → Microsoft YaHei UI；
     * macOS 优先 SF Mono → Menlo → PingFang SC。
     */
    static Font mono(int size) {
        int pixelSize = Theme.size(size);
        String[] preferred = Theme.IS_MAC
                ? new String[]{"SF Mono", "Menlo", "PingFang SC"}
                : new String[]{"Cascadia Mono", "Consolas", "Microsoft YaHei UI"};
        for (String family : preferred) {
            Font candidate = new Font(family, Font.PLAIN, pixelSize);
            if (canDisplayChinese(candidate)) {
                return candidate;
            }
        }
        return new Font(uiFontFamily(), Font.PLAIN, pixelSize);
    }

    /** 字体是否能完整显示常用中文（返回 true 表示可以）。 */
    static boolean canDisplayChinese(Font font) {
        String sample = "中文日志打卡课表校园邮箱";
        return font.canDisplayUpTo(sample) == -1;
    }

    /** 日志专用字体（中文安全，等宽优先）。 */
    static Font logFont(int size) {
        return mono(size);
    }

    // ------------------------------------------------------------------
    // 卡片 / 容器
    // ------------------------------------------------------------------

    /** 液态玻璃圆角卡片容器：自动绘制柔和阴影、半透明玻璃渐变与高光描边。 */
    static final class RoundPanel extends JPanel {
        private int radius = RADIUS_CARD;
        private Color fill = Theme.SURFACE;
        private Color stroke = Theme.BORDER;
        private boolean customFill;
        private boolean shadow = true;

        RoundPanel() {
            setOpaque(false);
        }

        RoundPanel(int radius) {
            this();
            this.radius = radius;
        }

        void setFill(Color color) {
            this.fill = color;
            this.customFill = color != null && !color.equals(Theme.SURFACE);
            repaint();
        }

        void setStroke(Color color) {
            this.stroke = color;
            repaint();
        }

        void setShadow(boolean value) {
            this.shadow = value;
            repaint();
        }

        void setRadius(int value) {
            this.radius = value;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            Color useFill = customFill ? fill : null;
            Color useStroke = stroke == null ? null : (!customFill && stroke.equals(Theme.BORDER) ? Theme.glassRim() : stroke);
            Theme.paintGlassSurface(g, 0, 0, getWidth(), getHeight(), radius, shadow, useFill, useStroke);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    /** 标准卡片（带内边距）。 */
    static RoundPanel card() {
        RoundPanel panel = new RoundPanel();
        panel.setLayout(new BorderLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        return panel;
    }

    /** 无内边距卡片（自绘内容）。 */
    static RoundPanel cardTight() {
        RoundPanel panel = new RoundPanel();
        panel.setLayout(new BorderLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        return panel;
    }

    /** 页面容器：统一 24px 边距。 */
    static JPanel page() {
        JPanel panel = new JPanel(new BorderLayout(0, GAP));
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(PAGE_PAD, PAGE_PAD, PAGE_PAD, PAGE_PAD));
        return panel;
    }

    // ------------------------------------------------------------------
    // 按钮
    // ------------------------------------------------------------------

    /** 扁平圆角按钮：主/次/文字/危险四种，带平滑悬停与按压动效。 */
    static final class FlatButton extends JButton {
        enum Kind { PRIMARY, SECONDARY, TEXT, DANGER }

        private final Kind kind;
        private boolean hovering;
        private boolean pressed;
        private float hoverLevel;
        private javax.swing.Timer anim;

        FlatButton(String text, Kind kind) {
            super(text);
            this.kind = kind;
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(font(13, kind == Kind.PRIMARY));
            setBorder(BorderFactory.createEmptyBorder(
                    kind == Kind.TEXT ? 6 : 9, kind == Kind.TEXT ? 10 : 16,
                    kind == Kind.TEXT ? 6 : 9, kind == Kind.TEXT ? 10 : 16));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent event) {
                    hovering = true;
                    animateHover(1f);
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    hovering = false;
                    pressed = false;
                    animateHover(0f);
                }

                @Override
                public void mousePressed(MouseEvent event) {
                    pressed = true;
                    repaint();
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    pressed = false;
                    repaint();
                }
            });
        }

        private void animateHover(final float target) {
            if (!isShowing()) {
                hoverLevel = target;
                repaint();
                return;
            }
            if (anim != null) {
                anim.stop();
            }
            anim = new javax.swing.Timer(15, event -> {
                float step = 0.18f;
                if (Math.abs(hoverLevel - target) <= step) {
                    hoverLevel = target;
                    ((javax.swing.Timer) event.getSource()).stop();
                } else {
                    hoverLevel += (target > hoverLevel ? step : -step);
                }
                repaint();
            });
            anim.setCoalesce(true);
            anim.start();
        }

        void setKindColors() {
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
            int height = getHeight();
            int width = getWidth();
            boolean enabled = isEnabled();
            float h = enabled ? hoverLevel : 0f;
            int yShift = (pressed && enabled) ? 1 : 0;
            Color fill = null;
            Color border = null;
            Color textColor = Theme.TEXT;

            switch (kind) {
                case PRIMARY:
                    fill = Theme.mix(Theme.BRAND, Theme.BRAND_HOVER, h);
                    if (pressed && enabled) {
                        fill = Theme.BRAND_HOVER.darker();
                    }
                    textColor = Color.WHITE;
                    break;
                case SECONDARY:
                    fill = Theme.mix(Theme.SURFACE, Theme.HOVER, h);
                    border = Theme.mix(Theme.BORDER, Theme.BRAND, h * 0.35f);
                    textColor = Theme.TEXT;
                    break;
                case TEXT:
                    fill = h > 0.01f ? Theme.alpha(Theme.HOVER, Math.round(255 * h)) : null;
                    textColor = Theme.BRAND;
                    break;
                case DANGER:
                    fill = Theme.mix(Theme.SURFACE, Theme.soft(Theme.ERR), h);
                    Color baseErrBorder = Theme.isDark() ? Theme.ERR.darker() : new Color(0xF3, 0xC7, 0xC3);
                    border = Theme.mix(baseErrBorder, Theme.ERR, h * 0.5f);
                    textColor = Theme.ERR;
                    break;
                default:
                    break;
            }
            if (!enabled) {
                textColor = Theme.TEXT3;
                if (fill != null) {
                    fill = Theme.alpha(fill, 90);
                }
            }
            int arc = RADIUS_CONTROL;
            if (kind == Kind.PRIMARY && enabled) {
                Color top = Theme.mix(Theme.brandGradientEnd(), Theme.BRAND_HOVER, h * 0.45f);
                Color bottom = fill;
                g.setPaint(new java.awt.GradientPaint(0, yShift, top, 0, height, bottom));
                g.fillRoundRect(0, yShift, width, height - yShift, arc, arc);
                g.setColor(new Color(255, 255, 255, 86));
                g.setStroke(new BasicStroke(1f));
                g.drawRoundRect(0, yShift, width - 1, height - 1 - yShift, arc, arc);
            } else {
                if (fill != null) {
                    if (kind == Kind.SECONDARY && enabled) {
                        g.setPaint(new java.awt.GradientPaint(0, yShift,
                                Theme.mix(Theme.glassTop(), Theme.HOVER, h),
                                0, height, Theme.mix(Theme.glassBottom(), Theme.HOVER, h)));
                    } else {
                        g.setColor(fill);
                    }
                    g.fillRoundRect(0, yShift, width, height - yShift, arc, arc);
                }
                if (border != null) {
                    g.setColor(kind == Kind.SECONDARY ? Theme.mix(Theme.glassRim(), Theme.BRAND, h * 0.4f) : border);
                    g.setStroke(new BasicStroke(1f));
                    g.drawRoundRect(0, yShift, width - 1, height - 1 - yShift, arc, arc);
                }
            }

            g.setFont(getFont());
            FontMetrics metrics = g.getFontMetrics();
            String text = getText() == null ? "" : getText();
            int textWidth = metrics.stringWidth(text);
            javax.swing.Icon btnIcon = getIcon();
            int iconW = btnIcon != null ? btnIcon.getIconWidth() : 0;
            int iconH = btnIcon != null ? btnIcon.getIconHeight() : 0;
            int gap = (btnIcon != null && !text.isEmpty()) ? getIconTextGap() : 0;
            int totalW = iconW + gap + textWidth;
            int startX = (width - totalW) / 2;
            if (btnIcon != null) {
                int iconY = (height - iconH) / 2 + yShift;
                btnIcon.paintIcon(this, g, startX, iconY);
                startX += iconW + gap;
            }
            int textY = (height - metrics.getHeight()) / 2 + metrics.getAscent() + yShift;
            g.setColor(textColor);
            g.drawString(text, startX, textY);
            g.dispose();
        }
    }

    static FlatButton primary(String text) {
        return new FlatButton(text, FlatButton.Kind.PRIMARY);
    }

    static FlatButton secondary(String text) {
        return new FlatButton(text, FlatButton.Kind.SECONDARY);
    }

    static FlatButton textButton(String text) {
        return new FlatButton(text, FlatButton.Kind.TEXT);
    }

    static FlatButton danger(String text) {
        return new FlatButton(text, FlatButton.Kind.DANGER);
    }

    /** 兼容旧调用名。 */
    static JButton button(String text, boolean primary) {
        return primary ? primary(text) : secondary(text);
    }

    // ------------------------------------------------------------------
    // 输入控件
    // ------------------------------------------------------------------

    /** 圆角输入框（带占位符与焦点高亮）。 */
    static final class TextInput extends JTextField {
        private final String placeholder;
        private boolean focused;

        TextInput(String placeholder) {
            this.placeholder = placeholder == null ? "" : placeholder;
            setOpaque(false);
            setFont(font(13, false));
            setForeground(Theme.TEXT);
            setCaretColor(Theme.BRAND);
            setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
            addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent event) {
                    focused = true;
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent event) {
                    focused = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.INPUT);
            g.fillRoundRect(1, 1, getWidth() - 3, getHeight() - 3,
                    RADIUS_CONTROL + 2, RADIUS_CONTROL + 2);
            if (focused) {
                g.setColor(Theme.alpha(Theme.BRAND, 58));
                g.setStroke(new BasicStroke(2.2f));
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3,
                        RADIUS_CONTROL + 2, RADIUS_CONTROL + 2);
            }
            g.setColor(focused ? Theme.BRAND : Theme.glassRim());
            g.setStroke(new BasicStroke(1.1f));
            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3,
                    RADIUS_CONTROL + 2, RADIUS_CONTROL + 2);
            g.dispose();
            super.paintComponent(graphics);
            if (getText().isEmpty() && !placeholder.isEmpty() && !focused) {
                Graphics2D g2 = (Graphics2D) graphics.create();
                g2.setColor(Theme.TEXT3);
                g2.setFont(getFont());
                FontMetrics metrics = g2.getFontMetrics();
                g2.drawString(placeholder, 12, (getHeight() - metrics.getHeight()) / 2
                        + metrics.getAscent());
                g2.dispose();
            }
        }
    }

    /** 圆角密码框。 */
    static final class PasswordInput extends JPasswordField {
        private boolean focused;

        PasswordInput() {
            setOpaque(false);
            setFont(font(13, false));
            setForeground(Theme.TEXT);
            setCaretColor(Theme.BRAND);
            setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
            addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent event) {
                    focused = true;
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent event) {
                    focused = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.INPUT);
            g.fillRoundRect(1, 1, getWidth() - 3, getHeight() - 3,
                    RADIUS_CONTROL + 2, RADIUS_CONTROL + 2);
            if (focused) {
                g.setColor(Theme.alpha(Theme.BRAND, 58));
                g.setStroke(new BasicStroke(2.2f));
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3,
                        RADIUS_CONTROL + 2, RADIUS_CONTROL + 2);
            }
            g.setColor(focused ? Theme.BRAND : Theme.glassRim());
            g.setStroke(new BasicStroke(1.1f));
            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3,
                    RADIUS_CONTROL + 2, RADIUS_CONTROL + 2);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    static TextInput input(String placeholder) {
        return new TextInput(placeholder);
    }

    static TextInput input(String placeholder, int width) {
        TextInput field = new TextInput(placeholder);
        field.setPreferredSize(new Dimension(width, 38));
        return field;
    }

    static PasswordInput password() {
        PasswordInput field = new PasswordInput();
        field.setPreferredSize(new Dimension(220, 38));
        return field;
    }

    static JComboBox<String> combo(String[] items) {
        JComboBox<String> box = new JComboBox<>(items);
        box.setFont(font(13, false));
        box.setBackground(Theme.INPUT);
        box.setForeground(Theme.TEXT);
        box.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        box.setPreferredSize(new Dimension(160, 38));
        return box;
    }

    /** 多行文本框（日志/正文）。 */
    static JTextArea textArea(int rows) {
        JTextArea area = new JTextArea(rows, 40);
        area.setFont(font(13, false));
        area.setForeground(Theme.TEXT);
        area.setBackground(Theme.INPUT);
        area.setCaretColor(Theme.BRAND);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        return area;
    }

    /** 日志专用等宽框。 */
    static JTextArea logArea() {
        JTextArea area = new JTextArea();
        area.setFont(logFont(12));
        area.setForeground(Theme.TEXT);
        area.setBackground(Theme.INPUT);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        return area;
    }

    // ------------------------------------------------------------------
    // 文本
    // ------------------------------------------------------------------

    static JLabel pageTitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(display(26));
        label.setForeground(Theme.TEXT);
        return label;
    }

    static JLabel title(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(16, true));
        label.setForeground(Theme.TEXT);
        return label;
    }

    static JLabel sectionTitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(17, true));
        label.setForeground(Theme.TEXT);
        return label;
    }

    static JLabel subtitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(13, false));
        label.setForeground(Theme.TEXT2);
        return label;
    }

    static JLabel hint(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(12, false));
        label.setForeground(Theme.TEXT3);
        return label;
    }

    static JLabel bigNumber(String text) {
        JLabel label = new JLabel(text);
        label.setFont(display(32));
        label.setForeground(Theme.TEXT);
        return label;
    }

    static JPanel header(String title, String description) {
        return header(title, description, (JComponent) null);
    }

    /** 页面标题区（标题 + 说明 + 右侧操作）。 */
    static JPanel header(String title, String description, JComponent right) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        JPanel left = new JPanel(new BorderLayout(0, 4));
        left.setOpaque(false);
        left.add(pageTitle(title), BorderLayout.NORTH);
        if (description != null && !description.isEmpty()) {
            left.add(subtitle(description), BorderLayout.SOUTH);
        }
        row.add(left, BorderLayout.WEST);
        if (right != null) {
            JPanel wrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            wrap.setOpaque(false);
            wrap.add(right);
            row.add(wrap, BorderLayout.EAST);
        }
        return row;
    }

    // ------------------------------------------------------------------
    // 徽章 / 统计块
    // ------------------------------------------------------------------

    /** 状态徽章：success / warning / error / neutral / brand。 */
    static final class Badge extends JLabel {
        private Color base = Theme.TEXT2;

        Badge(String text, String type) {
            super(text);
            setFont(font(11, true));
            setBorder(BorderFactory.createEmptyBorder(3, 9, 3, 9));
            setOpaque(false);
            setType(type);
        }

        void setType(String type) {
            switch (type == null ? "neutral" : type) {
                case "success":
                    base = Theme.OK;
                    break;
                case "warning":
                    base = Theme.WARN;
                    break;
                case "error":
                    base = Theme.ERR;
                    break;
                case "brand":
                    base = Theme.BRAND;
                    break;
                default:
                    base = Theme.TEXT2;
                    break;
            }
            setForeground(base);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int arc = getHeight();
            g.setColor(Theme.soft(base));
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            g.setColor(Theme.alpha(base, Theme.isDark() ? 76 : 48));
            g.setStroke(new BasicStroke(0.9f));
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    static Badge badge(String text, String type) {
        return new Badge(text, type);
    }

    /** 统计卡片：标题 + 小型图标 + 大数字 + 辅助说明（防文本撑爆）。 */
    static RoundPanel statTile(String title, String value, String hint, Color accent) {
        return statTile(title, value, hint, accent, null);
    }

    static RoundPanel statTile(String title, String value, String hint, Color accent, final Icon icon) {
        RoundPanel panel = new RoundPanel(RADIUS_CARD);
        panel.setLayout(new BorderLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        panel.setMinimumSize(new Dimension(0, 108));

        JPanel column = new JPanel(new BorderLayout(0, 8));
        column.setOpaque(false);

        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);
        JLabel label = new JLabel(title);
        label.setFont(font(12, true));
        label.setForeground(Theme.TEXT2);
        top.add(label, BorderLayout.CENTER);
        final Color badgeColor = accent != null ? accent : Theme.BRAND;
        if (icon != null) {
            JComponent iconChip = new JComponent() {
                @Override
                protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(Theme.soft(badgeColor));
                    g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 11, 11);
                    g.setColor(Theme.alpha(badgeColor, Theme.isDark() ? 86 : 55));
                    g.setStroke(new BasicStroke(1f));
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 11, 11);
                    drawIcon(g, icon, (getWidth() - 16) / 2, (getHeight() - 16) / 2, 16, badgeColor);
                    g.dispose();
                }
            };
            iconChip.setPreferredSize(new Dimension(32, 32));
            iconChip.setMinimumSize(new Dimension(32, 32));
            top.add(iconChip, BorderLayout.EAST);
        } else if (accent != null) {
            JLabel dot = new JLabel("●");
            dot.setFont(font(10, false));
            dot.setForeground(accent);
            top.add(dot, BorderLayout.EAST);
        }
        column.add(top, BorderLayout.NORTH);

        JLabel number = new JLabel(value);
        number.setFont(display(24));
        number.setForeground(Theme.TEXT);
        number.setMinimumSize(new Dimension(0, 28));
        column.add(number, BorderLayout.CENTER);

        if (hint != null && !hint.isEmpty()) {
            JLabel small = new JLabel(hint);
            small.setFont(font(11, false));
            small.setForeground(Theme.TEXT3);
            small.setMinimumSize(new Dimension(0, 16));
            column.add(small, BorderLayout.SOUTH);
        }
        panel.add(column, BorderLayout.CENTER);
        return panel;
    }

    /** 四列等宽卡片行。 */
    static JPanel statRow(JComponent... tiles) {
        JPanel row = new JPanel(new GridLayout(1, tiles.length, GAP, 0));
        row.setOpaque(false);
        for (JComponent tile : tiles) {
            row.add(tile);
        }
        return row;
    }

    // ------------------------------------------------------------------
    // 空 / 错 / 加载
    // ------------------------------------------------------------------

    /** 空状态：图标 + 标题 + 说明 + 可选操作。 */
    static JPanel emptyState(String glyph, String title, String description, JComponent action) {
        JPanel wrap = new JPanel(new java.awt.GridBagLayout());
        wrap.setOpaque(false);
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.insets = new Insets(0, 0, 6, 0);
        JLabel icon = new JLabel(glyph, SwingConstants.CENTER);
        icon.setFont(display(34));
        icon.setForeground(Theme.TEXT3);
        wrap.add(icon, c);
        c.gridy = 1;
        JLabel headline = new JLabel(title);
        headline.setFont(font(14, true));
        headline.setForeground(Theme.TEXT2);
        wrap.add(headline, c);
        if (description != null && !description.isEmpty()) {
            c.gridy = 2;
            JLabel desc = new JLabel(description);
            desc.setFont(font(12, false));
            desc.setForeground(Theme.TEXT3);
            wrap.add(desc, c);
        }
        if (action != null) {
            c.gridy = 3;
            c.insets = new Insets(10, 0, 0, 0);
            wrap.add(action, c);
        }
        return wrap;
    }

    static JPanel loadingState(String text) {
        JPanel wrap = new JPanel(new java.awt.GridBagLayout());
        wrap.setOpaque(false);
        JLabel label = new JLabel(text == null ? "正在加载…" : text);
        label.setFont(font(13, false));
        label.setForeground(Theme.TEXT2);
        wrap.add(label);
        return wrap;
    }

    static JPanel errorState(String text, JComponent action) {
        return emptyState("!", "出错了", text, action);
    }

    // ------------------------------------------------------------------
    // 表格
    // ------------------------------------------------------------------

    /** 现代风格表格：无竖线、行高 40、隔行浅底。 */
    static JTable table(String[] columns) {
        DefaultTableModel model = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        JTable table = new JTable(model);
        table.setFont(font(13, false));
        table.setForeground(Theme.TEXT);
        table.setBackground(Theme.SURFACE);
        table.setRowHeight(Theme.size(38));
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(Theme.BORDER);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setSelectionBackground(Theme.brandSoft());
        table.setSelectionForeground(Theme.TEXT);
        JTableHeader header = table.getTableHeader();
        header.setFont(font(12, true));
        header.setBackground(Theme.SURFACE);
        header.setForeground(Theme.TEXT2);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        header.setPreferredSize(new Dimension(0, Theme.size(36)));
        header.setReorderingAllowed(false);
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer();
        renderer.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        table.setDefaultRenderer(Object.class, renderer);
        return table;
    }

    static JScrollPane scroll(Component component) {
        JScrollPane scroll = new JScrollPane(component);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getViewport().setScrollMode(javax.swing.JViewport.SIMPLE_SCROLL_MODE);
        scroll.getVerticalScrollBar().setUnitIncrement(22);
        scroll.getHorizontalScrollBar().setUnitIncrement(22);
        styleScrollBar(scroll.getVerticalScrollBar());
        styleScrollBar(scroll.getHorizontalScrollBar());
        return scroll;
    }

    /** 现代极简细滚动条（圆角半透明胶囊，无上下箭头）。 */
    static void styleScrollBar(javax.swing.JScrollBar bar) {
        if (bar == null) {
            return;
        }
        bar.setOpaque(false);
        bar.setPreferredSize(new Dimension(8, 8));
        bar.setUI(new javax.swing.plaf.basic.BasicScrollBarUI() {
            @Override
            protected void configureScrollBarColors() {
                thumbColor = Theme.alpha(Theme.TEXT3, 95);
                trackColor = new Color(0, 0, 0, 0);
            }

            @Override
            protected JButton createDecreaseButton(int orientation) {
                return zeroButton();
            }

            @Override
            protected JButton createIncreaseButton(int orientation) {
                return zeroButton();
            }

            private JButton zeroButton() {
                JButton button = new JButton();
                button.setPreferredSize(new Dimension(0, 0));
                button.setMinimumSize(new Dimension(0, 0));
                button.setMaximumSize(new Dimension(0, 0));
                return button;
            }

            @Override
            protected void paintTrack(Graphics g, JComponent c, java.awt.Rectangle trackBounds) {
            }

            @Override
            protected void paintThumb(Graphics g, JComponent c, java.awt.Rectangle thumbBounds) {
                if (thumbBounds.isEmpty() || !bar.isEnabled()) {
                    return;
                }
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean active = isThumbRollover() || isDragging;
                g2.setColor(Theme.alpha(Theme.TEXT3, active ? 165 : 95));
                int pad = active ? 1 : 2;
                int x = thumbBounds.x + pad;
                int y = thumbBounds.y + 2;
                int w = Math.max(3, thumbBounds.width - pad * 2);
                int h = Math.max(12, thumbBounds.height - 4);
                g2.fillRoundRect(x, y, w, h, w, w);
                g2.dispose();
            }
        });
    }

    /** 通用「卡片列表」滚动容器。 */
    static JScrollPane listScroll(JPanel content) {
        content.setLayout(new javax.swing.BoxLayout(content, javax.swing.BoxLayout.Y_AXIS));
        content.setOpaque(false);
        JScrollPane scroll = scroll(content);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        return scroll;
    }

    // ------------------------------------------------------------------
    // Toast
    // ------------------------------------------------------------------

    /** 轻量提示（右下角滑入 + 淡出，2.3 秒）。 */
    static void toast(Component parent, String message, String type) {
        java.awt.Window owner = javax.swing.SwingUtilities.getWindowAncestor(parent);
        if (owner == null || !owner.isShowing()) {
            return;
        }
        final javax.swing.JWindow window = new javax.swing.JWindow(owner);
        window.setBackground(new Color(0, 0, 0, 0));
        final Color accent = "success".equals(type) ? Theme.OK
                : "error".equals(type) ? Theme.ERR
                : "warning".equals(type) ? Theme.WARN : Theme.BRAND;
        JPanel panel = new JPanel(new BorderLayout(10, 0)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(Theme.alpha(Color.BLACK, Theme.isDark() ? 70 : 18));
                g.fillRoundRect(2, 4, getWidth() - 4, getHeight() - 4, 14, 14);
                g.setColor(Theme.isDark() ? new Color(0x1E, 0x24, 0x30) : Color.WHITE);
                g.fillRoundRect(1, 1, getWidth() - 3, getHeight() - 5, 12, 12);
                g.setColor(Theme.BORDER);
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 5, 12, 12);
                g.setColor(accent);
                g.fillRoundRect(1, 1, 4, getHeight() - 5, 4, 4);
                g.dispose();
            }
        };
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(11, 16, 14, 18));
        JLabel dot = new JLabel("●");
        dot.setForeground(accent);
        dot.setFont(font(10, false));
        JLabel label = new JLabel(message);
        label.setFont(font(12, true));
        label.setForeground(Theme.TEXT);
        panel.add(dot, BorderLayout.WEST);
        panel.add(label, BorderLayout.CENTER);
        window.add(panel);
        window.pack();
        final java.awt.Point location = owner.getLocationOnScreen();
        final int targetX = location.x + owner.getWidth() - window.getWidth() - 28;
        final int targetY = location.y + owner.getHeight() - window.getHeight() - 34;
        window.setLocation(targetX, targetY + 14);
        try {
            window.setOpacity(0f);
        } catch (Throwable ignored) {
        }
        window.setVisible(true);

        final long start = System.nanoTime();
        final javax.swing.Timer anim = new javax.swing.Timer(15, null);
        anim.addActionListener(event -> {
            long ms = (System.nanoTime() - start) / 1_000_000L;
            if (ms < 160L) {
                float t = ms / 160f;
                float ease = 1f - (1f - t) * (1f - t) * (1f - t);
                window.setLocation(targetX, targetY + Math.round(14f * (1f - ease)));
                try {
                    window.setOpacity(ease);
                } catch (Throwable ignored) {
                }
            } else if (ms < 2100L) {
                window.setLocation(targetX, targetY);
                try {
                    window.setOpacity(1f);
                } catch (Throwable ignored) {
                }
            } else if (ms < 2350L) {
                float t = (ms - 2100f) / 250f;
                float alpha = Math.max(0f, 1f - t);
                window.setLocation(targetX, targetY - Math.round(6f * t));
                try {
                    window.setOpacity(alpha);
                } catch (Throwable ignored) {
                }
            } else {
                anim.stop();
                window.dispose();
            }
        });
        anim.setCoalesce(true);
        anim.start();
    }

    // ------------------------------------------------------------------
    // 图标（用几何线条绘制，避免 Emoji 风格不一致）
    // ------------------------------------------------------------------

    /** 线性图标集合。 */
    enum Icon {
        HOME, CALENDAR, TASK, DOOR, BOOK, CHECKIN, CARD, MAIL, GRID, SETTINGS,
        SEARCH, BELL, SUN, MOON, CHEVRON_LEFT, CHEVRON_RIGHT, PLUS, REFRESH,
        COLLAPSE, USER, LOGOUT, INFO
    }

    /** 在 (x,y) 处绘制 size×size 的线性图标。 */
    static void drawIcon(Graphics2D g, Icon icon, int x, int y, int size, Color color) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(color);
        g2.setStroke(new BasicStroke(Math.max(1.4f, size / 12f), BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND));
        float s = size;
        float left = x + s * 0.18f;
        float top = y + s * 0.18f;
        float w = s * 0.64f;
        float mid = x + s / 2f;
        float vmid = y + s / 2f;
        switch (icon) {
            case HOME:
                g2.drawLine((int) mid, (int) top, (int) (left + w), (int) (top + w * 0.55f));
                g2.drawLine((int) mid, (int) top, (int) left, (int) (top + w * 0.55f));
                g2.drawRect((int) (left + w * 0.15f), (int) (top + w * 0.5f),
                        (int) (w * 0.7f), (int) (w * 0.75f));
                break;
            case CALENDAR:
                g2.drawRoundRect((int) left, (int) (top + 2), (int) w, (int) (w * 0.86f), 4, 4);
                g2.drawLine((int) left, (int) (top + w * 0.3f), (int) (left + w), (int) (top + w * 0.3f));
                g2.drawLine((int) (left + w * 0.25f), (int) top, (int) (left + w * 0.25f), (int) (top + 5));
                g2.drawLine((int) (left + w * 0.75f), (int) top, (int) (left + w * 0.75f), (int) (top + 5));
                break;
            case TASK:
                g2.drawRoundRect((int) left, (int) top, (int) w, (int) (w * 0.9f), 3, 3);
                g2.drawLine((int) (left + w * 0.2f), (int) (top + w * 0.28f),
                        (int) (left + w * 0.34f), (int) (top + w * 0.42f));
                g2.drawLine((int) (left + w * 0.34f), (int) (top + w * 0.42f),
                        (int) (left + w * 0.58f), (int) (top + w * 0.16f));
                g2.drawLine((int) (left + w * 0.2f), (int) (top + w * 0.66f),
                        (int) (left + w * 0.7f), (int) (top + w * 0.66f));
                break;
            case DOOR:
                g2.drawRect((int) left, (int) top, (int) (w * 0.75f), (int) (w * 0.95f));
                g2.fillOval((int) (left + w * 0.55f), (int) (vmid), 3, 3);
                break;
            case BOOK:
                g2.drawRoundRect((int) left, (int) top, (int) w, (int) (w * 0.9f), 3, 3);
                g2.drawLine((int) mid, (int) top, (int) mid, (int) (top + w * 0.9f));
                break;
            case CHECKIN:
                g2.drawOval((int) left, (int) top, (int) (w * 0.9f), (int) (w * 0.9f));
                g2.drawLine((int) (left + w * 0.28f), (int) vmid,
                        (int) (left + w * 0.44f), (int) (vmid + w * 0.16f));
                g2.drawLine((int) (left + w * 0.44f), (int) (vmid + w * 0.16f),
                        (int) (left + w * 0.72f), (int) (vmid - w * 0.2f));
                break;
            case CARD:
                g2.drawRoundRect((int) left, (int) top, (int) w, (int) (w * 0.7f), 4, 4);
                g2.drawLine((int) left, (int) (top + w * 0.26f), (int) (left + w), (int) (top + w * 0.26f));
                g2.fillRoundRect((int) (left + w * 0.1f), (int) (top + w * 0.46f),
                        (int) (w * 0.32f), 4, 2, 2);
                break;
            case MAIL:
                g2.drawRoundRect((int) left, (int) (top + 2), (int) w, (int) (w * 0.72f), 3, 3);
                g2.drawLine((int) left, (int) (top + 3), (int) mid, (int) (top + w * 0.42f));
                g2.drawLine((int) mid, (int) (top + w * 0.42f), (int) (left + w), (int) (top + 3));
                break;
            case GRID:
                g2.drawRect((int) left, (int) top, (int) (w * 0.4f), (int) (w * 0.4f));
                g2.drawRect((int) (left + w * 0.55f), (int) top, (int) (w * 0.4f), (int) (w * 0.4f));
                g2.drawRect((int) left, (int) (top + w * 0.55f), (int) (w * 0.4f), (int) (w * 0.4f));
                g2.drawRect((int) (left + w * 0.55f), (int) (top + w * 0.55f),
                        (int) (w * 0.4f), (int) (w * 0.4f));
                break;
            case SETTINGS:
                g2.drawOval((int) (mid - w * 0.18f), (int) (vmid - w * 0.18f),
                        (int) (w * 0.36f), (int) (w * 0.36f));
                g2.drawOval((int) (mid - w * 0.42f), (int) (vmid - w * 0.42f),
                        (int) (w * 0.84f), (int) (w * 0.84f));
                break;
            case SEARCH:
                g2.drawOval((int) left, (int) top, (int) (w * 0.66f), (int) (w * 0.66f));
                g2.drawLine((int) (left + w * 0.56f), (int) (top + w * 0.56f),
                        (int) (left + w * 0.9f), (int) (top + w * 0.9f));
                break;
            case BELL:
                g2.drawArc((int) (mid - w * 0.32f), (int) (top + w * 0.16f),
                        (int) (w * 0.64f), (int) (w * 0.72f), 0, 180);
                g2.drawLine((int) (mid - w * 0.32f), (int) (top + w * 0.52f),
                        (int) (mid - w * 0.32f), (int) (top + w * 0.78f));
                g2.drawLine((int) (mid + w * 0.32f), (int) (top + w * 0.52f),
                        (int) (mid + w * 0.32f), (int) (top + w * 0.78f));
                g2.drawLine((int) (mid - w * 0.42f), (int) (top + w * 0.78f),
                        (int) (mid + w * 0.42f), (int) (top + w * 0.78f));
                break;
            case SUN:
                g2.drawOval((int) (mid - w * 0.24f), (int) (vmid - w * 0.24f),
                        (int) (w * 0.48f), (int) (w * 0.48f));
                for (int i = 0; i < 8; i++) {
                    double angle = Math.PI / 4 * i;
                    g2.drawLine((int) (mid + Math.cos(angle) * w * 0.36f),
                            (int) (vmid + Math.sin(angle) * w * 0.36f),
                            (int) (mid + Math.cos(angle) * w * 0.5f),
                            (int) (vmid + Math.sin(angle) * w * 0.5f));
                }
                break;
            case MOON:
                g2.drawArc((int) (mid - w * 0.42f), (int) (vmid - w * 0.42f),
                        (int) (w * 0.84f), (int) (w * 0.84f), 60, 240);
                break;
            case CHEVRON_LEFT:
                g2.drawLine((int) (mid + w * 0.14f), (int) (vmid - w * 0.28f),
                        (int) (mid - w * 0.16f), (int) vmid);
                g2.drawLine((int) (mid - w * 0.16f), (int) vmid,
                        (int) (mid + w * 0.14f), (int) (vmid + w * 0.28f));
                break;
            case CHEVRON_RIGHT:
                g2.drawLine((int) (mid - w * 0.14f), (int) (vmid - w * 0.28f),
                        (int) (mid + w * 0.16f), (int) vmid);
                g2.drawLine((int) (mid + w * 0.16f), (int) vmid,
                        (int) (mid - w * 0.14f), (int) (vmid + w * 0.28f));
                break;
            case PLUS:
                g2.drawLine((int) mid, (int) (top + w * 0.05f), (int) mid, (int) (top + w * 0.95f));
                g2.drawLine((int) (left + w * 0.05f), (int) vmid, (int) (left + w * 0.95f), (int) vmid);
                break;
            case REFRESH:
                g2.drawArc((int) left, (int) top, (int) w, (int) w, 40, 280);
                g2.drawLine((int) (left + w * 0.86f), (int) (top + w * 0.18f),
                        (int) (left + w * 0.86f), (int) (top + w * 0.5f));
                g2.drawLine((int) (left + w * 0.86f), (int) (top + w * 0.18f),
                        (int) (left + w * 0.56f), (int) (top + w * 0.2f));
                break;
            case COLLAPSE:
                g2.drawLine((int) left, (int) top, (int) left, (int) (top + w));
                g2.drawLine((int) (left + w * 0.35f), (int) (vmid - w * 0.2f),
                        (int) (left + w * 0.6f), (int) vmid);
                g2.drawLine((int) (left + w * 0.6f), (int) vmid,
                        (int) (left + w * 0.35f), (int) (vmid + w * 0.2f));
                break;
            case USER:
                g2.drawOval((int) (mid - w * 0.2f), (int) (top + w * 0.05f),
                        (int) (w * 0.4f), (int) (w * 0.4f));
                g2.drawArc((int) (mid - w * 0.36f), (int) (top + w * 0.5f),
                        (int) (w * 0.72f), (int) (w * 0.5f), 0, 180);
                break;
            case LOGOUT:
                g2.drawArc((int) (left + w * 0.05f), (int) (top + w * 0.05f),
                        (int) (w * 0.6f), (int) (w * 0.9f), 90, 180);
                g2.drawLine((int) (left + w * 0.5f), (int) vmid, (int) (left + w), (int) vmid);
                g2.drawLine((int) (left + w * 0.78f), (int) (vmid - w * 0.2f),
                        (int) (left + w), (int) vmid);
                g2.drawLine((int) (left + w * 0.78f), (int) (vmid + w * 0.2f),
                        (int) (left + w), (int) vmid);
                break;
            case INFO:
            default:
                g2.drawOval((int) left, (int) top, (int) w, (int) w);
                g2.drawLine((int) mid, (int) (vmid - w * 0.1f), (int) mid, (int) (vmid + w * 0.28f));
                g2.fillOval((int) mid - 1, (int) (vmid - w * 0.24f), 3, 3);
                break;
        }
        g2.dispose();
    }

    /** 图标按钮：绘制矢量图标，带平滑悬停圆角浅底。 */
    static final class IconButton extends JButton {
        private Icon icon;
        private float hoverLevel;
        private javax.swing.Timer anim;

        IconButton(Icon icon, String tooltip) {
            this.icon = icon;
            setToolTipText(tooltip);
            setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(Theme.size(34), Theme.size(34)));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent event) {
                    animateHover(1f);
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    animateHover(0f);
                }
            });
        }

        void setIconKind(Icon newIcon) {
            this.icon = newIcon;
            repaint();
        }

        private void animateHover(final float target) {
            if (!isShowing()) {
                hoverLevel = target;
                repaint();
                return;
            }
            if (anim != null) {
                anim.stop();
            }
            anim = new javax.swing.Timer(15, event -> {
                float step = 0.2f;
                if (Math.abs(hoverLevel - target) <= step) {
                    hoverLevel = target;
                    ((javax.swing.Timer) event.getSource()).stop();
                } else {
                    hoverLevel += (target > hoverLevel ? step : -step);
                }
                repaint();
            });
            anim.setCoalesce(true);
            anim.start();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (hoverLevel > 0.01f) {
                g.setColor(Theme.alpha(Theme.HOVER, Math.round(255 * hoverLevel)));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 9, 9);
            }
            int iconSize = Theme.size(17);
            int ix = (getWidth() - iconSize) / 2;
            int iy = (getHeight() - iconSize) / 2;
            Color fg = Theme.mix(Theme.TEXT2, Theme.BRAND, hoverLevel);
            drawIcon(g, icon, ix, iy, iconSize, fg);
            g.dispose();
        }
    }

    /** 带图标的自绘按钮（图标 + 文本）。 */
    static FlatButton iconTextButton(Icon icon, String text, boolean primary) {
        FlatButton button = new FlatButton(text, primary ? FlatButton.Kind.PRIMARY : FlatButton.Kind.SECONDARY);
        button.setIcon(new javax.swing.Icon() {
            @Override
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                drawIcon((Graphics2D) graphics, icon, x, y, 16,
                        primary ? Color.WHITE : Theme.TEXT2);
            }

            @Override
            public int getIconWidth() {
                return 16;
            }

            @Override
            public int getIconHeight() {
                return 16;
            }
        });
        button.setIconTextGap(6);
        return button;
    }

    // ------------------------------------------------------------------
    // 异步（网络请求不阻塞 UI 线程）
    // ------------------------------------------------------------------

    /** 后台执行任务，完成/失败回到 EDT。 */
    static <T> void async(final java.util.concurrent.Callable<T> task,
                          final java.util.function.Consumer<T> onSuccess,
                          final java.util.function.Consumer<Throwable> onError) {
        Thread worker = new Thread(() -> {
            try {
                T result = task.call();
                if (onSuccess != null) {
                    javax.swing.SwingUtilities.invokeLater(() -> onSuccess.accept(result));
                }
            } catch (Throwable error) {
                if (onError != null) {
                    javax.swing.SwingUtilities.invokeLater(() -> onError.accept(error));
                }
            }
        }, "zn-async");
        worker.setDaemon(true);
        worker.start();
    }

    /** 统一的错误文案（不泄露敏感信息）。 */
    static String describe(Throwable error) {
        if (error == null) {
            return "未知错误";
        }
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = error.getClass().getSimpleName();
        }
        return message.replaceAll("(?i)(ticket|token|session|cookie|password)=([^&;\\s]+)", "$1=***");
    }

    // ------------------------------------------------------------------
    // 兼容别名（旧页面/弹窗仍在使用）
    // ------------------------------------------------------------------

    static JTextField textField(String text) {
        TextInput field = new TextInput("");
        field.setText(text == null ? "" : text);
        return field;
    }

    static JTextArea textArea2(int rows) {
        return textArea(rows);
    }

    static Dimension size(int width, int height) {
        return new Dimension(width, height);
    }

    static JButton iconButton(String text, String tooltip) {
        JButton button = secondary(text);
        button.setToolTipText(tooltip);
        button.setPreferredSize(new Dimension(38, 34));
        return button;
    }

    static JLabel chip(String text, Color background, Color foreground) {
        JLabel label = new JLabel(text);
        label.setFont(font(11, true));
        label.setOpaque(true);
        label.setBackground(background);
        label.setForeground(foreground);
        label.setBorder(BorderFactory.createEmptyBorder(3, 9, 3, 9));
        return label;
    }
}
