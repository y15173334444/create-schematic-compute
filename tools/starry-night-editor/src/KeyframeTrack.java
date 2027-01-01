package io.github.y15173334444.create_schematic_compute.client.editor;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Path2D;
import java.util.function.IntConsumer;
import javax.swing.*;
import javax.swing.plaf.basic.BasicGraphicsUtils;

import static io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.MAX_FRAME;
import static io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.*;

/** 帧标尺和姿势轨道。编辑与播放均由宿主处理。 / A frame ruler and pose track driven by the host. */
final class KeyframeTrack extends JComponent {
    private static final int PAD = 28;
    private MotionSequence sequence = MotionSequence.EMPTY;
    private int frame;
    private double origin, scale, lockedScale;
    private boolean panning;

    KeyframeTrack(IntConsumer seek, IntConsumer beginDrag, IntConsumer dragTo, Runnable endDrag) {
        setName("timeline");
        setPreferredSize(new Dimension(0,108));
        setToolTipText("拖动菱形调节时间 · 滚轮缩放 · Shift + 拖动平移");
        var mouse = new MouseAdapter() {
            private int key, initial, x;

            @Override public void mousePressed(MouseEvent e) {
                x = e.getX();
                panning = e.isShiftDown() || !SwingUtilities.isLeftMouseButton(e);
                if (panning) {
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                    return;
                }
                // 拖末键会改变片长，松手前保持坐标系不变。 / The last key changes the duration. Freeze this gesture's scale.
                lockedScale = pixels();
                key = hit(e);
                if (key > 0) {
                    initial = sequence.keys().get(key).at();
                    beginDrag.accept(key);
                } else seek.accept(key == 0 ? 0 : frameAt(x));
            }

            @Override public void mouseDragged(MouseEvent e) {
                if (panning) {
                    panTo(origin + (x - e.getX()) / pixels());
                    x = e.getX();
                } else if (lockedScale != 0) {
                    if (key > 0) dragTo.accept(Math.clamp(Math.round(initial + (e.getX() - x) / pixels()),0,MAX_FRAME));
                    else if (key < 0) seek.accept(frameAt(e.getX()));
                }
            }

            @Override public void mouseReleased(MouseEvent e) {
                if (lockedScale != 0) {
                    lockedScale = 0;
                    if (key > 0) endDrag.run();
                    follow();
                }
                panning = false;
                mouseMoved(e);
                repaint();
            }

            @Override public void mouseMoved(MouseEvent e) {
                setCursor(Cursor.getPredefinedCursor(hit(e) > 0 ? Cursor.E_RESIZE_CURSOR : Cursor.HAND_CURSOR));
            }

            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                if (lockedScale != 0 || panning) return;
                double delta = e.getPreciseWheelRotation();
                if (e.isShiftDown()) panTo(origin + delta * 60 / pixels());
                else zoom(-delta, e.getX());
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    void display(MotionSequence sequence, int frame) {
        this.sequence = sequence;
        this.frame = frame;
        if (lockedScale == 0 && !panning) follow();
        repaint();
    }

    private int width() { return Math.max(1,getWidth() - 2 * PAD); }
    private int extent() {
        int last = sequence.last();
        return Math.min(MAX_FRAME,Math.max(48,Math.max(last + Math.max(12,last / 12),frame)));
    }
    private double pixels() { return lockedScale > 0 ? lockedScale : scale > 0 ? scale : width() / (double) extent(); }
    int xAt(int at) { return PAD + (int)Math.round((at - origin) * pixels()); }
    int keyY() { return 53; }
    private int frameAt(int x) { return Math.clamp(Math.round(origin + (x - PAD) / pixels()),0,MAX_FRAME); }

    void fit() {
        scale = origin = 0;
        repaint();
    }

    void zoom(int direction) {
        zoom(direction, Math.clamp(xAt(frame), PAD, PAD + width()));
    }

    private void zoom(double steps, int x) {
        double anchor = origin + (x - PAD) / pixels();
        scale = Math.min(96, pixels() * Math.pow(1.5,steps));
        if (scale <= width() / (double)extent()) fit();
        else panTo(anchor - (x - PAD) / scale);
    }

    private void panTo(double start) {
        origin = Math.clamp(start,0,Math.max(0,extent() - width()/pixels()));
        repaint();
    }

    // 播放头越过窗口时再翻页，保留一小段上下文。 / Page only at the edge, retaining a short lead-in.
    private void follow() {
        if (scale == 0 || getWidth() <= 2 * PAD) return;
        double span = width()/scale;
        if (frame < origin || frame > origin + span) panTo(frame - span * .2);
        else panTo(origin);
    }

    private int hit(MouseEvent e) {
        if (Math.abs(e.getY() - keyY()) > 12) return -1;
        var keys = sequence.keys();
        int found = -1, distance = 12;
        for (int i = Math.max(0,sequence.floor(frameAt(e.getX()-12))); i < keys.size(); i++) {
            int at = keys.get(i).at();
            int dx = xAt(at) - e.getX();
            if (dx > 12) break;
            dx = Math.abs(dx);
            if (dx < distance || (dx == distance && found >= 0 && at == frame)) {
                distance = dx;
                found = i;
            }
        }
        return found;
    }

    @Override public String getToolTipText(MouseEvent e) {
        int i = hit(e);
        if (i < 0) return super.getToolTipText(e);
        var key = sequence.keys().get(i);
        return "第 " + key.at() + " 帧 · " + key.name() + (i == 0 ? " · 起点固定" : " · 拖动调整帧号");
    }

    @Override protected void paintComponent(Graphics g) {
        var p = graphics(g);
        int head = xAt(frame), y = keyY();
        p.setColor(BG);
        p.fillRoundRect(0,31,getWidth(),getHeight()-34,12,12);
        p.setColor(LINE);
        p.drawLine(PAD,y,PAD + width(),y);
        ruler(p,head);
        p.setColor(BLUE);
        p.fillRect(head-1,23,2,y+19-23);
        var keys = sequence.keys();
        if (keys.isEmpty()) {
            p.setFont(font(13,false));
            p.setColor(DIM);
            String hint = "从姿势库添加姿势，开始编排动作";
            p.drawString(hint,(getWidth() - p.getFontMetrics().stringWidth(hint))/2,84);
        }
        int first = Math.max(0,sequence.floor(frameAt(-12)));
        for (int i = first; i + 1 < keys.size(); i++) {
            var key = keys.get(i);
            int end = keys.get(i+1).at();
            int a = xAt(key.at()), b = xAt(end);
            if (a > getWidth()) break;
            if (b >= 0) segment(p,key,a,b,end);
        }
        // 优先给选中姿势留出完整名称的位置。 / Reserve the selected pose's label before fitting its neighbors.
        int selected = sequence.floor(frame);
        int left = getWidth(), right = getWidth();
        if (selected >= 0 && keys.get(selected).at() == frame && head >= 0 && head < getWidth()) {
            p.setFont(font(13,true));
            String name = BasicGraphicsUtils.getClippedString(this,p.getFontMetrics(),keys.get(selected).name(),180);
            int w = p.getFontMetrics().stringWidth(name);
            left = Math.max(8,Math.min(head-6,getWidth()-8-w));
            right = left+w+10;
            p.setColor(BLUE);
            p.drawString(name,left,89);
        } else selected = -1;
        p.setFont(font(13,false));
        int previous = -20;
        for (int i = first; i < keys.size(); i++) {
            var key = keys.get(i);
            int x = xAt(key.at());
            if (x < -10) continue;
            if (x > getWidth()+10) break;
            boolean active = i == selected;
            // 缩小时优先保留选中键，稠密区域用短线代替菱形。 / Preserve selection and condense crowded keys into ticks.
            int next = i+1 == keys.size() ? getWidth()+4 : xAt(keys.get(i+1).at());
            int gap = selected < 0 ? 20 : Math.abs(head-x) - 11;
            if (active || (x - previous >= 3 && gap > 0)) {
                int radius = (Math.min(next-x,x-previous)-1)/2;
                int size = active ? 10 : Math.min(gap,Math.min(8,radius));
                p.setColor(active ? BLUE : INK);
                if (size < 3) p.fillRect(x-1,y-6,2,12);
                else {
                    StudioStyle.Icon.path(p,true,x-size,y,x,y-size,x+size,y,x,y+size);
                    p.setColor(DEEP);
                    p.fillOval(x-2,y-2,4,4);
                }
                previous = x;
            }
            int start = x-6;
            if (active || start < 0 || start >= left && start < right) continue;
            int room = Math.min(start < left ? left : getWidth(),next-6) - start - 6;
            if (room < 29) continue;
            p.setColor(DIM);
            String text = BasicGraphicsUtils.getClippedString(this,p.getFontMetrics(),key.name(),room);
            p.drawString(text,start,89);
        }
        p.dispose();
    }

    private void ruler(Graphics2D p, int head) {
        int step = 1;
        while (step * pixels() < 58 && step < MAX_FRAME)
            step = switch (step) { case 1 -> 2; case 2 -> 3; case 3 -> 6; default -> 2*step; };
        int tick = Math.max(1,step/6);
        p.setFont(font(12,true));
        String current = String.valueOf(frame);
        int half = Math.max(14, p.getFontMetrics().stringWidth(current)/2 + 6);
        p.setFont(font(11,false));
        int end = frameAt(getWidth());
        for (int n = frameAt(0)/tick*tick; n <= end; n += tick) {
            int x = xAt(n);
            boolean major = n % step == 0;
            p.setColor(major ? MUTED : LINE);
            p.drawLine(x,major ? 20 : 24,x,28);
            if (!major) continue;
            String text = String.valueOf(n);
            int w = p.getFontMetrics().stringWidth(text);
            if (Math.abs(x-head) > half + w/2 + 5 && x > w/2 && x+w/2 <= getWidth()) {
                p.setColor(DIM);
                p.drawString(text,x-w/2,15);
            }
        }
        p.setColor(BLUE);
        p.fillRoundRect(head-half,0,half*2,20,8,8);
        StudioStyle.Icon.path(p,true,head-6,19,head+6,19,head,26);
        p.setColor(DEEP);
        p.setFont(font(12,true));
        p.drawString(current,head-p.getFontMetrics().stringWidth(current)/2,15);
    }

    private void segment(Graphics2D p, MotionSequence.Key key, int a, int b, int end) {
        int y = keyY();
        boolean active = key.at() <= frame && frame < end;
        p.setColor(active ? SELECT : CARD);
        p.fillRoundRect(a,y-13,b-a,26,8,8);
        // 上下错开的短线表示这一段有独立的部位时序。
        // Staggered ticks flag a segment with per-part timing.
        if (!key.timing().isDefault() && b-a >= 40) {
            p.setColor(key.ease() == MotionSequence.Ease.HOLD ? MUTED : BLUE);
            p.fillRoundRect(a+12,y-5,10,3,3,3);
            p.fillRoundRect(a+16,y+1,10,3,3,3);
            a += 18;
        }
        if (b-a < 58) return;
        String text = (end-key.at()) + " 帧";
        p.setFont(font(12,false));
        int w = p.getFontMetrics().stringWidth(text);
        boolean label = b-a >= w+63;
        int left = (a+b - 24 - (label ? w+8 : 0))/2;
        var curve = new Path2D.Double();
        curve.moveTo(left,y+5);
        switch (key.ease()) {
            case SMOOTH -> curve.curveTo(left+14,y+5,left+10,y-5,left+24,y-5);
            case LINEAR -> curve.lineTo(left+24,y-5);
            case HOLD -> { curve.lineTo(left+24,y+5); curve.lineTo(left+24,y-5); }
        }
        p.setColor(active ? BLUE : DIM);
        p.setStroke(new BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        p.draw(curve);
        if (label) p.drawString(text,left+32,y+4);
    }
}
