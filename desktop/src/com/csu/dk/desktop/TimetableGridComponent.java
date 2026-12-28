package com.csu.dk.desktop;

import com.csu.dk.schedule.Course;
import com.csu.dk.schedule.CoursePalette;
import com.csu.dk.schedule.SectionTimes;
import com.csu.dk.schedule.TimetableLayout;

import javax.swing.JComponent;
import javax.swing.JPopupMenu;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 现代彩色卡片式周课表（Swing 自绘）。
 *
 * <p>特点：七列等宽、跨节次卡片、卡片内文字按宽度换行并裁剪、悬停高亮 + 提示、
 * 空白格悬停显示加号、左键编辑/新增、右键快捷菜单、随窗口自适应。
 */
final class TimetableGridComponent extends JComponent {

    /** 交互回调。 */
    interface Listener {
        void onCourseClick(Course course, int x, int y);

        void onEmptyCellClick(int dayOfWeek, int section);

        void onCourseMenu(Course course, int x, int y, String action);
    }

    private static final int HEADER_HEIGHT = 52;
    private static final int TIME_COLUMN_WIDTH = 96;
    private static final int CARD_GAP = 4;
    private static final int CARD_RADIUS = 13;
    // 颜色全部在绘制时从 Theme 读取，保证深色模式生效
    private static Color gridLine() {
        return Theme.BORDER;
    }

    private static Color weekendTint() {
        return Theme.HOVER;
    }

    private static Color todayTint() {
        return Theme.brandSoft();
    }

    private static Color hoverCell() {
        return Theme.brandSoft();
    }

    private static Color textPrimary() {
        return Theme.TEXT;
    }

    private static Color textSecondary() {
        return Theme.TEXT2;
    }

    private static Color accent() {
        return Theme.BRAND;
    }

    private final List<TimetableLayout.Block> blocks = new ArrayList<>();
    private final List<CardHit> cardHits = new ArrayList<>();
    private List<Course> courses = new ArrayList<>();
    private SectionTimes times = SectionTimes.defaults();
    private int week = 1;
    private int totalWeeks = 20;
    private int periods = 12;
    private int rowHeight = 62;
    private int baseFontSize = 14;
    private boolean showTeacher = true;
    private boolean showWeekend = true;
    private long firstMonday = 0;

    private int hoverDay = 0;
    private int hoverSection = 0;
    private String hoverText = "";
    private Listener listener;
    private boolean drawHeader = true;

    /** 命中区域（像素矩形 + 课程）。 */
    private static final class CardHit {
        final Course course;
        final java.awt.Rectangle rect;

        CardHit(Course course, java.awt.Rectangle rect) {
            this.course = course;
            this.rect = rect;
        }
    }

    TimetableGridComponent() {
        setOpaque(true);
        setBackground(Theme.SURFACE);
        setFont(Ui.font(13, false));
        ToolTipManager.sharedInstance().registerComponent(this);
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                updateHover(event.getX(), event.getY());
            }

            @Override
            public void mouseExited(MouseEvent event) {
                hoverDay = 0;
                hoverSection = 0;
                hoverText = "";
                setCursor(Cursor.getDefaultCursor());
                repaint();
            }

            @Override
            public void mouseClicked(MouseEvent event) {
                handleClick(event);
            }

            @Override
            public void mousePressed(MouseEvent event) {
                maybePopup(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                maybePopup(event);
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    /** 更新数据与外观设置。 */
    void setData(List<Course> courses, int week, SectionTimes times, long firstMonday,
                 int totalWeeks, int periods, int rowHeight, int baseFontSize,
                 boolean showTeacher, boolean showWeekend) {
        this.courses = courses == null ? new ArrayList<Course>() : new ArrayList<>(courses);
        this.week = Math.max(1, week);
        this.times = times == null ? SectionTimes.defaults() : times;
        this.firstMonday = firstMonday;
        this.totalWeeks = Math.max(1, totalWeeks);
        this.periods = Math.max(1, periods);
        this.rowHeight = Math.max(40, rowHeight);
        this.baseFontSize = Math.max(10, baseFontSize);
        this.showTeacher = showTeacher;
        this.showWeekend = showWeekend;
        this.blocks.clear();
        this.blocks.addAll(TimetableLayout.build(this.courses, this.week));
        revalidate();
        repaint();
    }

    int visibleDays() {
        return showWeekend ? 7 : 5;
    }

    /** 关闭内置表头（表头改由 {@link TimetableHeaderComponent} 固定绘制）。 */
    void setDrawHeader(boolean drawHeader) {
        this.drawHeader = drawHeader;
        revalidate();
        repaint();
    }

    boolean isDrawHeader() {
        return drawHeader;
    }

    private int dayColumnWidth() {
        return dayColumnWidthFor(getWidth());
    }

    int dayColumnWidthFor(int width) {
        int available = Math.max(200, width - TIME_COLUMN_WIDTH);
        return Math.max(60, available / visibleDays());
    }

    int timeColumnWidth() {
        return TIME_COLUMN_WIDTH;
    }

    int headerHeight() {
        return drawHeader ? HEADER_HEIGHT : 0;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(TIME_COLUMN_WIDTH + visibleDays() * 120,
                headerHeight() + periods * rowHeight + 8);
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        if (hoverText == null || hoverText.isEmpty()) {
            return null;
        }
        return hoverText;
    }

    // ------------------------------------------------------------------
    // 绘制
    // ------------------------------------------------------------------

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int width = getWidth();
        int days = visibleDays();
        int dayWidth = dayColumnWidth();
        int gridTop = headerHeight();
        int gridHeight = periods * rowHeight;

        g.setColor(Theme.SURFACE);
        g.fillRect(0, 0, width, getHeight());

        // 周末 / 今天的列底色
        for (int day = 1; day <= days; day++) {
            int x = TIME_COLUMN_WIDTH + (day - 1) * dayWidth;
            if (isToday(day)) {
                g.setColor(todayTint());
                g.fillRect(x, gridTop, dayWidth, gridHeight);
            } else if (day >= 6) {
                g.setColor(weekendTint());
                g.fillRect(x, gridTop, dayWidth, gridHeight);
            }
        }
        // 空白格悬停高亮
        if (hoverDay >= 1 && hoverDay <= days && hoverSection >= 1 && hoverSection <= periods
                && cardAt(mouseX, mouseY) == null) {
            g.setColor(hoverCell());
            int x = TIME_COLUMN_WIDTH + (hoverDay - 1) * dayWidth;
            int y = gridTop + (hoverSection - 1) * rowHeight;
            g.fillRect(x, y, dayWidth, rowHeight);
            g.setColor(Theme.BRAND);
            g.setFont(Ui.font(baseFontSize + 6, false));
            FontMetrics fm = g.getFontMetrics();
            String plus = "+";
            g.drawString(plus, x + (dayWidth - fm.stringWidth(plus)) / 2,
                    y + (rowHeight + fm.getAscent()) / 2 - 2);
        }

        // 网格线
        g.setStroke(new BasicStroke(1f));
        g.setColor(gridLine());
        for (int row = 0; row <= periods; row++) {
            int y = gridTop + row * rowHeight;
            g.drawLine(0, y, width, y);
        }
        for (int column = 0; column <= days; column++) {
            int x = TIME_COLUMN_WIDTH + column * dayWidth;
            g.drawLine(x, gridTop, x, gridTop + gridHeight);
        }
        g.drawLine(TIME_COLUMN_WIDTH, 0, TIME_COLUMN_WIDTH, getHeight());

        // 顶部星期/日期（表头独立时由外部组件绘制）
        if (drawHeader) {
            paintHeader(g, days, dayWidth);
        }

        // 左侧节次与时间
        for (int row = 1; row <= periods; row++) {
            int centerY = gridTop + (row - 1) * rowHeight + rowHeight / 2;
            g.setColor(textPrimary());
            g.setFont(Ui.font(13, true));
            FontMetrics fm = g.getFontMetrics();
            String label = "第" + row + "节";
            g.drawString(label, (TIME_COLUMN_WIDTH - fm.stringWidth(label)) / 2, centerY - 2);
            String start = times.start(row);
            String end = times.end(row);
            if (!start.isEmpty()) {
                g.setColor(textSecondary());
                g.setFont(Ui.font(10, false));
                FontMetrics small = g.getFontMetrics();
                String range = end.isEmpty() ? start : start + "-" + end;
                g.drawString(range, (TIME_COLUMN_WIDTH - small.stringWidth(range)) / 2,
                        centerY + 14);
            }
        }

        // 课程卡片
        cardHits.clear();
        for (TimetableLayout.Block block : blocks) {
            if (block.day > days) {
                continue;
            }
            int lanes = Math.max(1, block.lanes);
            int laneWidth = (dayWidth - CARD_GAP * 2) / lanes;
            int x = TIME_COLUMN_WIDTH + (block.day - 1) * dayWidth + CARD_GAP
                    + block.lane * laneWidth;
            int y = gridTop + (block.startSection - 1) * rowHeight + CARD_GAP;
            int cardWidth = Math.max(24, laneWidth - CARD_GAP);
            int cardHeight = Math.max(28,
                    (block.endSection - block.startSection + 1) * rowHeight - CARD_GAP * 2);
            paintCard(g, block.course, x, y, cardWidth, cardHeight, lanes > 1);
            cardHits.add(new CardHit(block.course, new java.awt.Rectangle(x, y, cardWidth, cardHeight)));
        }
        g.dispose();
    }

    /** 绘制表头（供外部固定表头组件复用）。 */
    void paintHeader(Graphics2D g, int days, int dayWidth) {
        g.setColor(Theme.SIDEBAR);
        g.fillRect(0, 0, getWidth(), HEADER_HEIGHT);
        g.setColor(gridLine());
        g.drawLine(0, HEADER_HEIGHT - 1, getWidth(), HEADER_HEIGHT - 1);

        // 月份（左栏）
        Calendar calendar = Calendar.getInstance();
        long monday = mondayMillis();
        if (monday > 0) {
            calendar.setTimeInMillis(monday);
            g.setColor(textSecondary());
            g.setFont(Ui.font(11, true));
            String month = (calendar.get(Calendar.MONTH) + 1) + "月";
            FontMetrics fm = g.getFontMetrics();
            g.drawString(month, (TIME_COLUMN_WIDTH - fm.stringWidth(month)) / 2, 32);
        }

        String[] names = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        for (int day = 1; day <= days; day++) {
            int columnX = TIME_COLUMN_WIDTH + (day - 1) * dayWidth;
            int centerX = columnX + dayWidth / 2;
            boolean today = isToday(day);
            g.setColor(today ? accent() : textSecondary());
            g.setFont(Ui.font(11, today));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(names[day - 1], centerX - fm.stringWidth(names[day - 1]) / 2, 20);

            String date = dayOfMonthText(day);
            g.setFont(Ui.font(13, true));
            FontMetrics dfm = g.getFontMetrics();
            int textWidth = dfm.stringWidth(date);
            int cx = centerX - textWidth / 2;
            int baseline = 42;
            if (today) {
                g.setColor(accent());
                int radius = 11;
                g.fillRoundRect(centerX - radius - 4, baseline - 15, textWidth + 8, 22, 12, 12);
                g.setColor(Color.WHITE);
            } else {
                g.setColor(textPrimary());
            }
            g.drawString(date, cx, baseline);
        }
    }

    private void paintCard(Graphics2D g, Course course, int x, int y, int width, int height,
                           boolean conflict) {
        boolean hovered = hoverCourse() == course;
        Color baseBg = new Color(CoursePalette.background(course) | 0xFF000000, true);
        Color foreground = new Color(CoursePalette.foreground(course) | 0xFF000000, true);
        Color fillTop = Theme.isDark()
                ? new Color(foreground.getRed(), foreground.getGreen(), foreground.getBlue(), hovered ? 92 : 68)
                : new Color(baseBg.getRed(), baseBg.getGreen(), baseBg.getBlue(), hovered ? 242 : 216);
        Color fillBot = Theme.isDark()
                ? new Color(foreground.getRed(), foreground.getGreen(), foreground.getBlue(), hovered ? 64 : 44)
                : new Color(baseBg.getRed(), baseBg.getGreen(), baseBg.getBlue(), hovered ? 210 : 178);

        g.setColor(Theme.isDark() ? new Color(0, 0, 0, hovered ? 52 : 30) : new Color(15, 37, 74, hovered ? 24 : 11));
        g.fill(new RoundRectangle2D.Float(x + 1, y + 2, width - 1, height - 1, CARD_RADIUS, CARD_RADIUS));

        RoundRectangle2D cardRect = new RoundRectangle2D.Float(x, y, width, height, CARD_RADIUS, CARD_RADIUS);
        g.setPaint(new java.awt.GradientPaint(x, y, fillTop, x, y + height, fillBot));
        g.fill(cardRect);

        Color rim = hovered
                ? new Color(foreground.getRed(), foreground.getGreen(), foreground.getBlue(), 185)
                : (Theme.isDark() ? new Color(255, 255, 255, 56) : new Color(255, 255, 255, 215));
        g.setColor(rim);
        g.setStroke(new BasicStroke(hovered ? 1.5f : 1.1f));
        g.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, width - 1f, height - 1f,
                CARD_RADIUS, CARD_RADIUS));
        // 左侧强调条
        g.setColor(new Color(foreground.getRed(), foreground.getGreen(), foreground.getBlue(), 165));
        g.fill(new RoundRectangle2D.Float(x + 3, y + 6, 3, Math.max(6, height - 12), 3, 3));

        int padding = 8;
        int textX = x + padding + 4;
        int textWidth = Math.max(10, width - padding * 2 - 4);
        int textTop = y + padding;
        int textHeight = height - padding * 2;

        java.awt.Shape oldClip = g.getClip();
        g.clip(new RoundRectangle2D.Float(x, y, width, height, CARD_RADIUS, CARD_RADIUS));

        int nameSize = Math.max(11, baseFontSize);
        int locationSize = Math.max(10, baseFontSize - 2);
        int teacherSize = Math.max(9, baseFontSize - 3);

        int nameLines = textHeight >= nameSize * 2 + 6 ? 2 : 1;
        List<String> nameRows = wrap(course.name, g, nameSize, true, textWidth, nameLines);
        int used = nameRows.size() * (nameSize + 3);

        List<String> locationRows = new ArrayList<>();
        if (!course.location.isEmpty() && textHeight - used >= locationSize + 2) {
            locationRows = wrap("@" + course.location, g, locationSize, false, textWidth, 2);
            used += locationRows.size() * (locationSize + 2);
        }
        List<String> teacherRows = new ArrayList<>();
        if (showTeacher && !course.teacher.isEmpty()
                && textHeight - used >= teacherSize + 2) {
            teacherRows = wrap(course.teacher, g, teacherSize, false, textWidth, 1);
            used += teacherRows.size() * (teacherSize + 1);
        }

        int startY = y + (height - used) / 2;
        int baseline = startY;
        g.setFont(Ui.font(nameSize, true));
        for (String line : nameRows) {
            baseline += nameSize;
            g.setColor(Theme.TEXT);
            g.drawString(line, textX, baseline);
            baseline += 3;
        }
        g.setFont(Ui.font(locationSize, false));
        for (String line : locationRows) {
            baseline += locationSize;
            g.setColor(foreground);
            g.drawString(line, textX, baseline);
            baseline += 2;
        }
        g.setFont(Ui.font(teacherSize, false));
        for (String line : teacherRows) {
            baseline += teacherSize;
            g.setColor(new Color(foreground.getRed(), foreground.getGreen(), foreground.getBlue(), 200));
            g.drawString(line, textX, baseline);
            baseline += 1;
        }

        if (conflict) {
            int badge = 16;
            g.setColor(new Color(0xFF, 0xE1, 0xE6));
            g.fillRoundRect(x + width - badge - 4, y + 4, badge, badge, badge, badge);
            g.setColor(new Color(0xB4, 0x23, 0x18));
            g.setFont(Ui.font(9, true));
            FontMetrics fm = g.getFontMetrics();
            String text = String.valueOf(blocksLanes(course));
            g.drawString(text, x + width - badge - 4 + (badge - fm.stringWidth(text)) / 2,
                    y + 4 + badge - 5);
        }
        if (oldClip != null) {
            g.setClip(oldClip);
        }
    }

    private int blocksLanes(Course course) {
        for (TimetableLayout.Block block : blocks) {
            if (block.course == course) {
                return block.lanes;
            }
        }
        return 1;
    }

    /** 按宽度换行（中文逐字），超出最大行数时末行加省略号。 */
    static List<String> wrap(String text, Graphics2D g, int fontSize, boolean bold,
                             int maxWidth, int maxLines) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return lines;
        }
        g.setFont(Ui.font(fontSize, bold));
        FontMetrics fm = g.getFontMetrics();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            String candidate = current.toString() + ch;
            if (fm.stringWidth(candidate) > maxWidth && current.length() > 0) {
                lines.add(current.toString());
                current.setLength(0);
                if (lines.size() == maxLines) {
                    break;
                }
            }
            current.append(ch);
        }
        if (lines.size() < maxLines && current.length() > 0) {
            lines.add(current.toString());
        }
        if (lines.size() == maxLines) {
            // 检查是否还有未显示内容 → 末行加省略号
            int shownChars = 0;
            for (String line : lines) {
                shownChars += line.length();
            }
            if (shownChars < text.length()) {
                String last = lines.get(maxLines - 1);
                while (last.length() > 1 && fm.stringWidth(last + "…") > maxWidth) {
                    last = last.substring(0, last.length() - 1);
                }
                lines.set(maxLines - 1, last + "…");
            }
        }
        return lines;
    }

    // ------------------------------------------------------------------
    // 交互
    // ------------------------------------------------------------------

    private int mouseX;
    private int mouseY;

    private void updateHover(int x, int y) {
        mouseX = x;
        mouseY = y;
        CardHit hit = cardAt(x, y);
        String tooltip = "";
        int day = 0;
        int section = 0;
        if (hit != null) {
            tooltip = buildTooltip(hit.course);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        } else if (y >= headerHeight() && x >= TIME_COLUMN_WIDTH) {
            int dayWidth = dayColumnWidth();
            day = (x - TIME_COLUMN_WIDTH) / dayWidth + 1;
            section = (y - headerHeight()) / rowHeight + 1;
            if (day > visibleDays()) {
                day = 0;
            }
            if (section > periods) {
                section = 0;
            }
            setCursor(Cursor.getDefaultCursor());
        } else {
            setCursor(Cursor.getDefaultCursor());
        }
        boolean changed = day != hoverDay || section != hoverSection
                || !tooltip.equals(hoverText);
        hoverDay = day;
        hoverSection = section;
        hoverText = tooltip;
        if (changed) {
            repaint();
        }
    }

    private String buildTooltip(Course course) {
        StringBuilder builder = new StringBuilder("<html><b>");
        builder.append(escape(course.name)).append("</b>");
        builder.append("<br>第").append(course.startSection);
        if (course.endSection != course.startSection) {
            builder.append("-").append(course.endSection);
        }
        builder.append("节 · ").append(dayName(course.dayOfWeek));
        builder.append("<br>").append(times.rangeText(course.startSection, course.endSection));
        if (!course.location.isEmpty()) {
            builder.append("<br>地点：").append(escape(course.location));
        }
        if (!course.teacher.isEmpty()) {
            builder.append("<br>教师：").append(escape(course.teacher));
        }
        builder.append("<br>周次：").append(weeksText(course));
        if (!course.note.isEmpty()) {
            builder.append("<br>备注：").append(escape(course.note));
        }
        return builder.append("</html>").toString();
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("<", "&lt;").replace(">", "&gt;");
    }

    private String weeksText(Course course) {
        if (course.weeks.isEmpty()) {
            return "每周";
        }
        StringBuilder builder = new StringBuilder();
        for (Integer week : course.weeks) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(week);
        }
        return builder.toString();
    }

    private String dayName(int day) {
        String[] names = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        return day >= 1 && day <= 7 ? names[day - 1] : "";
    }

    /** 命中课程卡片。 */
    private CardHit cardAt(int x, int y) {
        for (int i = cardHits.size() - 1; i >= 0; i--) {
            CardHit hit = cardHits.get(i);
            if (hit.rect.contains(x, y)) {
                return hit;
            }
        }
        return null;
    }

    private Course hoverCourse() {
        CardHit hit = cardAt(mouseX, mouseY);
        return hit == null ? null : hit.course;
    }

    private void handleClick(MouseEvent event) {
        if (SwingUtilities.isRightMouseButton(event)) {
            return;
        }
        CardHit hit = cardAt(event.getX(), event.getY());
        if (hit != null) {
            if (listener != null) {
                listener.onCourseClick(hit.course, event.getX(), event.getY());
            }
            return;
        }
        if (event.getY() < headerHeight() || event.getX() < TIME_COLUMN_WIDTH) {
            return;
        }
        int dayWidth = dayColumnWidth();
        int day = (event.getX() - TIME_COLUMN_WIDTH) / dayWidth + 1;
        int section = (event.getY() - headerHeight()) / rowHeight + 1;
        if (day < 1 || day > visibleDays() || section < 1 || section > periods) {
            return;
        }
        if (listener != null) {
            listener.onEmptyCellClick(day, section);
        }
    }

    private void maybePopup(MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        CardHit hit = cardAt(event.getX(), event.getY());
        if (hit == null) {
            return;
        }
        final Course course = hit.course;
        JPopupMenu menu = new JPopupMenu();
        JMenuItem edit = new JMenuItem("编辑课程");
        edit.addActionListener(e -> fireMenu(course, "edit"));
        JMenuItem copy = new JMenuItem("复制课程");
        copy.addActionListener(e -> fireMenu(course, "copy"));
        JMenuItem color = new JMenuItem("修改颜色");
        color.addActionListener(e -> fireMenu(course, "color"));
        JMenuItem delete = new JMenuItem("删除课程");
        delete.addActionListener(e -> fireMenu(course, "delete"));
        menu.add(edit);
        menu.add(copy);
        menu.add(color);
        menu.addSeparator();
        menu.add(delete);
        menu.show(this, event.getX(), event.getY());
    }

    private void fireMenu(Course course, String action) {
        if (listener != null) {
            listener.onCourseMenu(course, mouseX, mouseY, action);
        }
    }

    // ------------------------------------------------------------------
    // 日期
    // ------------------------------------------------------------------

    private long mondayMillis() {
        if (firstMonday <= 0) {
            return 0;
        }
        return firstMonday + (long) (week - 1) * 7L * 86400000L;
    }

    String dayOfMonthText(int day) {
        long monday = mondayMillis();
        if (monday <= 0) {
            return "--";
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(monday + (long) (day - 1) * 86400000L);
        return String.valueOf(calendar.get(Calendar.DAY_OF_MONTH));
    }

    boolean isToday(int day) {
        long monday = mondayMillis();
        if (monday <= 0) {
            return false;
        }
        Calendar today = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(monday + (long) (day - 1) * 86400000L);
        return today.get(Calendar.YEAR) == target.get(Calendar.YEAR)
                && today.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR);
    }

    int week() {
        return week;
    }

    /** 当前渲染出的课程卡片边界（用于自动化像素验收）。 */
    java.util.List<java.awt.Rectangle> cardBounds() {
        java.util.List<java.awt.Rectangle> list = new java.util.ArrayList<>();
        for (CardHit hit : cardHits) {
            list.add(hit.rect);
        }
        return list;
    }

    /** 每列宽度与时间栏宽度（用于对齐校验）。 */
    int columnWidth() {
        return dayColumnWidth();
    }

    int rowHeightValue() {
        return rowHeight;
    }

    int timeColumn() {
        return TIME_COLUMN_WIDTH;
    }
}