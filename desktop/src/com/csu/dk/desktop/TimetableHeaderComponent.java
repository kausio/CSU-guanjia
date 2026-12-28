package com.csu.dk.desktop;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** 固定表头：星期 + 日期（随网格列宽同步）。 */
final class TimetableHeaderComponent extends JComponent {

    private final TimetableGridComponent grid;

    TimetableHeaderComponent(TimetableGridComponent grid) {
        this.grid = grid;
        setOpaque(true);
        setBackground(Theme.SIDEBAR);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(grid.getWidth(), 52);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(200, 52);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Theme.SIDEBAR);
        g.fillRect(0, 0, getWidth(), getHeight());
        try {
            grid.paintHeader(g, grid.visibleDays(), grid.dayColumnWidthFor(getWidth()));
        } catch (RuntimeException ignored) {
            // 表头绘制失败不影响主网格
        }
        g.dispose();
    }
}
