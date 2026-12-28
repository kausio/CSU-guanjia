package com.csu.dk.desktop;

import javax.swing.JPanel;
import javax.swing.Scrollable;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;

/**
 * 现代桌面响应式布局原语：彻底消除 Swing 里的横向溢出与硬编码列宽。
 *
 * <ul>
 *   <li>{@link ScrollablePage}：实现 {@link Scrollable}，锁定宽度贴合视口（永不产生横向滚动条），
 *       内容纵向自然堆叠，超宽屏（&gt;1520px）下自动居中限宽保持良好阅读节奏；</li>
 *   <li>{@link ResponsiveGrid}：按可用宽度与最小项宽动态计算列数（1..N 列），同行等高、间距统一；</li>
 *   <li>{@link SplitRow}：宽屏按比例左右分栏（如 62% / 38%），窄屏自动切换为上下堆叠。</li>
 * </ul>
 */
final class ResponsiveLayout {

    private ResponsiveLayout() {
    }

    // ------------------------------------------------------------------
    // 1. 纵向可滚动页面容器（严格贴合视口宽度，无横向溢出）
    // ------------------------------------------------------------------

    static final class ScrollablePage extends JPanel implements Scrollable {
        private final int gap;
        private final int maxContentWidth;

        ScrollablePage(int padV, int padH, int gap, int maxContentWidth) {
            this.gap = gap;
            this.maxContentWidth = maxContentWidth;
            setOpaque(false);
            setBorder(javax.swing.BorderFactory.createEmptyBorder(padV, padH, padV, padH));
            setLayout(new VerticalStackLayout(gap, maxContentWidth));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 28;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(120, visibleRect.height - 40);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private static final class VerticalStackLayout implements LayoutManager {
        private final int gap;
        private final int maxContentWidth;

        VerticalStackLayout(int gap, int maxContentWidth) {
            this.gap = gap;
            this.maxContentWidth = maxContentWidth;
        }

        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        private int effectiveWidth(Container parent) {
            int w = parent.getWidth();
            if (w <= 0 && parent.getParent() != null) {
                w = parent.getParent().getWidth();
            }
            if (w <= 0) {
                w = 1080;
            }
            Insets in = parent.getInsets();
            int avail = Math.max(320, w - in.left - in.right);
            return maxContentWidth > 0 ? Math.min(avail, maxContentWidth) : avail;
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            Insets in = parent.getInsets();
            int contentW = effectiveWidth(parent);
            int y = in.top;
            int visible = 0;
            for (Component c : parent.getComponents()) {
                if (!c.isVisible()) {
                    continue;
                }
                if (visible > 0) {
                    y += gap;
                }
                int h = heightForWidth(c, contentW);
                y += h;
                visible++;
            }
            y += in.bottom;
            return new Dimension(contentW + in.left + in.right, y);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(320, 200);
        }

        @Override
        public void layoutContainer(Container parent) {
            Insets in = parent.getInsets();
            int avail = Math.max(320, parent.getWidth() - in.left - in.right);
            int contentW = maxContentWidth > 0 ? Math.min(avail, maxContentWidth) : avail;
            int startX = in.left + Math.max(0, (avail - contentW) / 2);
            int y = in.top;
            int visible = 0;
            for (Component c : parent.getComponents()) {
                if (!c.isVisible()) {
                    continue;
                }
                if (visible > 0) {
                    y += gap;
                }
                int h = heightForWidth(c, contentW);
                c.setBounds(startX, y, contentW, h);
                c.doLayout();
                y += h;
                visible++;
            }
        }
    }

    /** 辅助：查询组件在指定宽度下的理想高度。 */
    interface HeightAware {
        int preferredHeightForWidth(int width);
    }

    static int heightForWidth(Component c, int width) {
        if (c instanceof HeightAware) {
            return ((HeightAware) c).preferredHeightForWidth(width);
        }
        Dimension pref = c.getPreferredSize();
        return pref == null ? 0 : pref.height;
    }

    // ------------------------------------------------------------------
    // 2. 响应式网格（自动按宽度调整列数，同行等高）
    // ------------------------------------------------------------------

    static final class ResponsiveGrid extends JPanel implements HeightAware {
        private final int minItemWidth;
        private final int minCols;
        private final int maxCols;
        private final int hgap;
        private final int vgap;
        private final int fixedRowHeight;

        ResponsiveGrid(int minItemWidth, int minCols, int maxCols, int hgap, int vgap, int fixedRowHeight) {
            this.minItemWidth = Math.max(60, minItemWidth);
            this.minCols = Math.max(1, minCols);
            this.maxCols = Math.max(this.minCols, maxCols);
            this.hgap = hgap;
            this.vgap = vgap;
            this.fixedRowHeight = fixedRowHeight;
            setOpaque(false);
            setLayout(new GridFlowLayout());
        }

        private int computeCols(int width) {
            int usable = Math.max(1, width);
            int cols = (usable + hgap) / (minItemWidth + hgap);
            cols = Math.max(minCols, Math.min(maxCols, cols));
            int count = visibleCount();
            if (count > 0 && count < cols) {
                cols = Math.max(minCols, Math.min(cols, count));
            }
            return Math.max(1, cols);
        }

        private int visibleCount() {
            int n = 0;
            for (Component c : getComponents()) {
                if (c.isVisible()) {
                    n++;
                }
            }
            return n;
        }

        @Override
        public int preferredHeightForWidth(int width) {
            Insets in = getInsets();
            int avail = Math.max(120, width - in.left - in.right);
            int cols = computeCols(avail);
            int count = visibleCount();
            if (count == 0) {
                return in.top + in.bottom;
            }
            int cellW = Math.max(40, (avail - (cols - 1) * hgap) / cols);
            int totalH = in.top + in.bottom;
            int rows = (count + cols - 1) / cols;
            Component[] comps = getComponents();
            int idx = 0;
            for (int r = 0; r < rows; r++) {
                int rowH = fixedRowHeight > 0 ? fixedRowHeight : 0;
                if (fixedRowHeight <= 0) {
                    int placed = 0;
                    while (idx < comps.length && placed < cols) {
                        if (comps[idx].isVisible()) {
                            rowH = Math.max(rowH, heightForWidth(comps[idx], cellW));
                            placed++;
                        }
                        idx++;
                    }
                }
                if (r > 0) {
                    totalH += vgap;
                }
                totalH += rowH;
            }
            return totalH;
        }

        private final class GridFlowLayout implements LayoutManager {
            @Override
            public void addLayoutComponent(String name, Component comp) {
            }

            @Override
            public void removeLayoutComponent(Component comp) {
            }

            @Override
            public Dimension preferredLayoutSize(Container parent) {
                int w = parent.getWidth();
                if (w <= 0 && parent.getParent() != null) {
                    w = parent.getParent().getWidth();
                }
                if (w <= 0) {
                    w = 960;
                }
                return new Dimension(w, preferredHeightForWidth(w));
            }

            @Override
            public Dimension minimumLayoutSize(Container parent) {
                return new Dimension(120, fixedRowHeight > 0 ? fixedRowHeight : 60);
            }

            @Override
            public void layoutContainer(Container parent) {
                Insets in = parent.getInsets();
                int avail = Math.max(120, parent.getWidth() - in.left - in.right);
                int cols = computeCols(avail);
                int cellW = Math.max(40, (avail - (cols - 1) * hgap) / cols);
                int extra = avail - (cellW * cols + (cols - 1) * hgap);

                java.util.List<Component> vis = new java.util.ArrayList<>();
                for (Component c : parent.getComponents()) {
                    if (c.isVisible()) {
                        vis.add(c);
                    }
                }
                int y = in.top;
                int rows = (vis.size() + cols - 1) / cols;
                for (int r = 0; r < rows; r++) {
                    int start = r * cols;
                    int end = Math.min(vis.size(), start + cols);
                    int rowH = fixedRowHeight > 0 ? fixedRowHeight : 0;
                    if (fixedRowHeight <= 0) {
                        for (int i = start; i < end; i++) {
                            rowH = Math.max(rowH, heightForWidth(vis.get(i), cellW));
                        }
                    }
                    int x = in.left;
                    for (int i = start; i < end; i++) {
                        int colIdx = i - start;
                        int w = cellW + (colIdx == cols - 1 ? extra : 0);
                        Component comp = vis.get(i);
                        comp.setBounds(x, y, w, rowH);
                        comp.doLayout();
                        x += w + hgap;
                    }
                    y += rowH + vgap;
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 3. 响应式双栏容器（宽屏左右比例分栏，窄屏自动上下堆叠）
    // ------------------------------------------------------------------

    static final class SplitRow extends JPanel implements HeightAware {
        private final Component left;
        private final Component right;
        private final double leftRatio;
        private final int gap;
        private final int stackThreshold;

        SplitRow(Component left, Component right, double leftRatio, int gap, int stackThreshold) {
            this.left = left;
            this.right = right;
            this.leftRatio = leftRatio;
            this.gap = gap;
            this.stackThreshold = stackThreshold;
            setOpaque(false);
            setLayout(new SplitLayout());
            add(left);
            add(right);
        }

        @Override
        public int preferredHeightForWidth(int width) {
            Insets in = getInsets();
            int avail = Math.max(200, width - in.left - in.right);
            if (avail < stackThreshold) {
                return in.top + heightForWidth(left, avail) + gap
                        + heightForWidth(right, avail) + in.bottom;
            }
            int leftW = (int) Math.round((avail - gap) * leftRatio);
            int rightW = avail - gap - leftW;
            int h = Math.max(heightForWidth(left, leftW), heightForWidth(right, rightW));
            return in.top + h + in.bottom;
        }

        private final class SplitLayout implements LayoutManager {
            @Override
            public void addLayoutComponent(String name, Component comp) {
            }

            @Override
            public void removeLayoutComponent(Component comp) {
            }

            @Override
            public Dimension preferredLayoutSize(Container parent) {
                int w = parent.getWidth();
                if (w <= 0 && parent.getParent() != null) {
                    w = parent.getParent().getWidth();
                }
                if (w <= 0) {
                    w = 960;
                }
                return new Dimension(w, preferredHeightForWidth(w));
            }

            @Override
            public Dimension minimumLayoutSize(Container parent) {
                return new Dimension(200, 120);
            }

            @Override
            public void layoutContainer(Container parent) {
                Insets in = parent.getInsets();
                int avail = Math.max(200, parent.getWidth() - in.left - in.right);
                if (avail < stackThreshold) {
                    int lh = heightForWidth(left, avail);
                    int rh = heightForWidth(right, avail);
                    left.setBounds(in.left, in.top, avail, lh);
                    left.doLayout();
                    right.setBounds(in.left, in.top + lh + gap, avail, rh);
                    right.doLayout();
                    return;
                }
                int leftW = (int) Math.round((avail - gap) * leftRatio);
                int rightW = avail - gap - leftW;
                int h = Math.max(heightForWidth(left, leftW), heightForWidth(right, rightW));
                left.setBounds(in.left, in.top, leftW, h);
                left.doLayout();
                right.setBounds(in.left + leftW + gap, in.top, rightW, h);
                right.doLayout();
            }
        }
    }
}
