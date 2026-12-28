package com.csu.dk.desktop;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.CardLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * 带平滑过渡动效的页面容器（淡入淡出 + 轻微上滑，180ms Cubic Ease-Out）。
 *
 * <p>在不可见或无头自检（--selftest / --uicheck / --uishots）时自动跳过动画，保持零开销。
 */
final class TransitionPane extends JPanel {

    private static final int DURATION_MS = 180;
    private static final int FRAME_MS = 14;
    private static final int SLIDE_IN_PX = 14;
    private static final int SLIDE_OUT_PX = 6;

    private final CardLayout cards = new CardLayout();
    private BufferedImage fromSnapshot;
    private BufferedImage toSnapshot;
    private float progress = 1f;
    private long startNanos;
    private Timer timer;
    private boolean animating;
    private String activeId;

    TransitionPane() {
        setLayout(cards);
        setOpaque(false);
    }

    void addPage(String id, JComponent component) {
        add(component, id);
    }

    void showPage(String id) {
        if (id == null) {
            return;
        }
        if (id.equals(activeId)) {
            cards.show(this, id);
            return;
        }
        boolean canAnimate = isShowing() && getWidth() > 40 && getHeight() > 40 && activeId != null;
        if (!canAnimate) {
            stopAnimation();
            activeId = id;
            cards.show(this, id);
            revalidate();
            repaint();
            return;
        }

        // 1) 抓取当前画面作为退场帧
        BufferedImage outgoing = captureCurrent();

        // 2) 切换到目标页并强制完成布局，抓取进场帧
        stopAnimation();
        activeId = id;
        cards.show(this, id);
        validate();
        BufferedImage incoming = captureCurrent();

        if (outgoing == null || incoming == null) {
            repaint();
            return;
        }

        fromSnapshot = outgoing;
        toSnapshot = incoming;
        progress = 0f;
        animating = true;
        startNanos = System.nanoTime();

        timer = new Timer(FRAME_MS, event -> {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            float t = Math.min(1f, elapsedMs / (float) DURATION_MS);
            // Cubic ease-out
            float inv = 1f - t;
            progress = 1f - inv * inv * inv;
            if (t >= 1f) {
                stopAnimation();
            }
            repaint();
        });
        timer.setCoalesce(true);
        timer.start();
        repaint();
    }

    private void stopAnimation() {
        if (timer != null) {
            timer.stop();
            timer = null;
        }
        animating = false;
        fromSnapshot = null;
        toSnapshot = null;
        progress = 1f;
    }

    private BufferedImage captureCurrent() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return null;
        }
        try {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            super.paint(g);
            g.dispose();
            return img;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public void paint(Graphics graphics) {
        if (!animating || fromSnapshot == null || toSnapshot == null) {
            super.paint(graphics);
            return;
        }
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        float p = Math.max(0f, Math.min(1f, progress));

        // 退场：轻微上移并淡出
        if (p < 0.99f) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f - p));
            int outY = -Math.round(SLIDE_OUT_PX * p);
            g.drawImage(fromSnapshot, 0, outY, null);
        }

        // 进场：从下方 14px 平滑上滑并淡入
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, p));
        int inY = Math.round(SLIDE_IN_PX * (1f - p));
        g.drawImage(toSnapshot, 0, inY, null);

        g.dispose();
    }
}
