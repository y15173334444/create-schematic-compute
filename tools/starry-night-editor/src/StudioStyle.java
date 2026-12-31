package io.github.y15173334444.create_schematic_compute.client.editor;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.*;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicScrollBarUI;

/** 桌面工具的配色、图标和紧凑控件。 / Shared palette, vector icons and compact desktop controls. */
final class StudioStyle {
    static final Color BG = new Color(0x131923), PANEL = new Color(0x1b2330), HEADER = new Color(0x1a222e),
            CARD = new Color(0x242f3f), HOVER = new Color(0x303f52), LINE = new Color(0x354253),
            INK = new Color(0xeaf1fb), DIM = new Color(0xa6b6ca), MUTED = new Color(0x8194ac),
            BLUE = new Color(0x84d7ff), DEEP = new Color(0x102536), SELECT = new Color(0x243e54),
            ALERT = new Color(0xffac9c);
    static final int LEFT = 229, RIGHT = 308;
    static Font font(int size, boolean bold) {
        return new Font(Font.DIALOG, bold ? Font.BOLD : Font.PLAIN, size);
    }

    static Graphics2D graphics(Graphics g) {
        var copy = (Graphics2D) g.create();
        copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        copy.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return copy;
    }

    static JPanel row() {
        var panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
        return panel;
    }

    static <T extends JComponent> T fixed(T component, int width, int height) {
        var size = new Dimension(width, height);
        component.setMinimumSize(size);
        component.setPreferredSize(size);
        component.setMaximumSize(size);
        return component;
    }

    static JLabel label(String text, int size, Color color, boolean bold) {
        var label = new JLabel(text);
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setFont(font(size, bold));
        label.setForeground(color);
        return label;
    }

    static JScrollPane scroll(JComponent view) {
        var pane = new JScrollPane(view, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(null);
        pane.getViewport().setBackground(PANEL);
        var bar = pane.getVerticalScrollBar();
        bar.setUnitIncrement(28);
        bar.setPreferredSize(new Dimension(8, 8));
        bar.setUI(new BasicScrollBarUI() {
            protected JButton createDecreaseButton(int orientation) { return fixed(new JButton(), 0, 0); }
            protected JButton createIncreaseButton(int orientation) { return createDecreaseButton(orientation); }
            protected void paintTrack(Graphics g, JComponent c, Rectangle b) {
                g.setColor(PANEL);
                g.fillRect(b.x, b.y, b.width, b.height);
            }
            protected void paintThumb(Graphics g, JComponent c, Rectangle b) {
                g.setColor(isThumbRollover() ? MUTED : LINE);
                g.fillRoundRect(b.x, b.y, 5, b.height, 5, 5);
            }
        });
        return pane;
    }

    enum Icon {
        PLUS, UNDO, REDO, SAVE, RESET, FOLDER, REFRESH, LINK, UNLINK, EDIT, TRASH,
        PLAY, PAUSE, PREV, NEXT, DOWN, FIT, EYE, ARROW, WING, MOUSE, LIST, SLIDERS;
        void draw(Graphics2D g, int x, int y, int size, Color color) {
            var pen = graphics(g);
            pen.translate(x, y);
            pen.scale(size / 24., size / 24.);
            pen.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            pen.setColor(color);
            switch (this) {
                case PLUS -> { pen.drawLine(5,12,19,12); pen.drawLine(12,5,12,19); }
                case REDO, UNDO -> {
                    if (this == REDO) { pen.translate(24,0); pen.scale(-1,1); }
                    pen.drawArc(4,7,17,16,-28,118);
                    path(pen, false, 12,7, 3,7, 8,2);
                    pen.drawLine(3,7,8,12);
                }
                case SAVE -> {
                    path(pen,false, 4,3,16,3,21,8,21,21,3,21,3,3,4,3);
                    path(pen,false, 7,21,7,13,17,13,17,21);
                    path(pen,false, 8,3,8,8,15,8,15,3);
                }
                case RESET, REFRESH -> {
                    pen.drawArc(4,4,16,16,0,this == RESET ? -231 : -148);
                    path(pen,false, 4,3,4,9,10,9);
                    if (this == REFRESH) {
                        pen.drawArc(4,4,16,16,32,148);
                        path(pen,false, 20,21,20,15,14,15);
                    } else pen.drawArc(4,4,16,16,45,110);
                }
                case FOLDER -> {
                    path(pen,false, 2,19,2,5,9,5,11,7,21,7,21,10);
                    path(pen,false, 2,19,5,10,23,10,20,19,2,19);
                }
                case LINK, UNLINK -> {
                    pen.rotate(-Math.PI/4,12,12);
                    pen.drawRoundRect(1,8,10,8,8,8);
                    pen.drawRoundRect(13,8,10,8,8,8);
                    if (this == LINK) pen.drawLine(7,12,17,12);
                    else { pen.drawLine(12,3,12,5); pen.drawLine(12,19,12,21); }
                }
                case EDIT -> {
                    path(pen,false, 3,21,4,16,17,3,21,7,8,20,3,21);
                    pen.drawLine(14,6,18,10);
                }
                case TRASH -> {
                    path(pen,false, 5,7,6,21,18,21,19,7);
                    pen.drawLine(3,6,21,6);
                    path(pen,false, 9,5,9,3,15,3,15,5);
                    pen.drawLine(10,10,10,17); pen.drawLine(14,10,14,17);
                }
                case PREV, NEXT, PLAY -> {
                    if (this == PREV) { pen.translate(24,0); pen.scale(-1,1); }
                    if (this != PLAY) pen.drawLine(19,5,19,19);
                    path(pen,true, 5,4, this == PLAY ? 20 : 16,12, 5,20);
                }
                case PAUSE -> { pen.fillRect(6,4,4,16); pen.fillRect(14,4,4,16); }
                case DOWN -> path(pen,false, 6,9,12,15,18,9);
                case FIT -> {
                    for (int i = 0; i < 4; i++) {
                        path(pen,false, 4,10,4,4,10,4);
                        pen.rotate(Math.PI/2,12,12);
                    }
                }
                case EYE -> {
                    var eye = new Path2D.Float();
                    eye.moveTo(1,12); eye.quadTo(12,-2,23,12); eye.quadTo(12,26,1,12);
                    pen.draw(eye); pen.fillOval(9,9,6,6);
                }
                case ARROW -> path(pen,false, 4,6,12,18,20,6);
                case WING -> {
                    path(pen,true, 1,3,17,7,13,12,10,9);
                    path(pen,true, 5,10,13,14,23,1,15,18,11,18);
                    path(pen,true, 10,20,15,20,12,23);
                }
                case MOUSE -> { pen.drawRoundRect(5,2,14,20,13,13); pen.drawLine(12,6,12,10); }
                case LIST -> {
                    for (int i = 4; i <= 14; i += 10)
                        for (int j = 4; j <= 14; j += 10) pen.drawRoundRect(i,j,6,6,1,1);
                }
                case SLIDERS -> {
                    for (int i = 5; i <= 19; i += 7) {
                        int position = i == 12 ? 16 : 8;
                        pen.drawLine(3,i,position-2,i); pen.drawLine(position+2,i,21,i);
                        pen.drawOval(position-2,i-2,4,4);
                    }
                }
            }
            pen.dispose();
        }
        static void path(Graphics2D g, boolean fill, int... xy) {
            var p = new Path2D.Float();
            p.moveTo(xy[0],xy[1]);
            for (int i = 2; i < xy.length; i+=2) p.lineTo(xy[i],xy[i+1]);
            if (fill) g.fill(p); else g.draw(p);
        }
    }

    static class Button extends JButton {
        Icon glyph;
        boolean solid, primary;
        Button(String title, Icon icon, String tip, int w, int h, Runnable action) {
            super(title);
            glyph = icon;
            setUI(new BasicButtonUI());
            setFont(font(13,false));
            setForeground(INK);
            setToolTipText(tip);
            getAccessibleContext().setAccessibleName(tip == null ? title : tip);
            setFocusable(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> action.run());
            fixed(this,w,h);
        }

        Button solid() { solid = true; return this; }
        Button primary() { primary = true; setFont(font(13,true)); return this; }
        protected void paintComponent(Graphics g) {
            var p = graphics(g);
            boolean hover = getModel().isRollover() && isEnabled();
            boolean held = getModel().isPressed();
            var bg = primary ? (hover ? BLUE.brighter() : BLUE) :
                    held || isSelected() ? SELECT : hover ? HOVER : solid ? CARD : null;
            if (bg != null) {
                p.setColor(bg);
                p.fill(new RoundRectangle2D.Float(0,0,getWidth(),getHeight(),12,12));
            }
            var fg = primary ? DEEP : isSelected() ? BLUE : getForeground();
            if (!isEnabled()) fg = new Color(fg.getRed(),fg.getGreen(),fg.getBlue(),85);
            int size = Math.min(17, getHeight()-6);
            var fm = p.getFontMetrics();
            int gap = glyph != null && !getText().isEmpty() ? 6 : 0;
            int x = (getWidth()-fm.stringWidth(getText())-(glyph==null?0:size)-gap)/2;
            if (glyph != null) {
                glyph.draw(p,x,(getHeight()-size)/2,size,fg);
                x += size + gap;
            }
            p.setColor(fg);
            p.drawString(getText(),x,(getHeight()+fm.getAscent()-fm.getDescent())/2);
            p.dispose();
        }
    }
    static Button icon(Icon glyph, String tip, Runnable action) {
        var button = new Button("",glyph,tip,30,30,action);
        button.setForeground(DIM);
        return button;
    }
}
