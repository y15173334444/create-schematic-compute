package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Button;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Icon;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.LinkedHashMap;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.*;
import static javax.swing.Box.*;

/** 定位底层动画的帧，不改变原片。 / Non-destructive source-clip transport. */
final class PlaybackPanel extends JPanel {
    private static final Map<String,String> TITLES = new LinkedHashMap<>();
    static {
        TITLES.put("idle.daily","日常待机");
        TITLES.put("dialogue.listen","倾听");
        TITLES.put("dialogue.explain","讲解");
        TITLES.put("dialogue.curious","好奇");
        TITLES.put("entrance.full","展翼登场");
        TITLES.put("reaction.follow","跟随连线");
        TITLES.put("reaction.correct","接对点头");
        TITLES.put("reaction.retry","纠错回应");
        for (String from : new String[]{"listen","explain","curious"}) {
            for (String to : new String[]{"listen","explain","curious"}) {
                if (!from.equals(to)) TITLES.put("transition." + from + "_to_" + to,
                        title("dialogue." + from) + " → " + title("dialogue." + to));
            }
        }
    }

    static String title(String clip) { return TITLES.getOrDefault(clip,clip); }

    private final StarryNightSampler sampler;
    private final PoseSession session;
    private final Runnable changed, frameChanged;
    private final Button play, menu, position;
    private final JLabel rate = label("",12,DIM,false);
    private final Ruler ruler = new Ruler();
    private final Timer timer = new Timer(1000 / PoseSession.FPS, e -> tick());
    private int offset;
    private long anchor;

    PlaybackPanel(StarryNightSampler sampler, PoseSession session, Runnable changed, Runnable frameChanged) {
        super(new BorderLayout());
        this.sampler = sampler;
        this.session = session;
        this.changed = changed;
        this.frameChanged = frameChanged;
        setBorder(BorderFactory.createEmptyBorder(14,19,12,19));
        setBackground(HEADER);
        var toolbar = row();
        toolbar.add(label("底层动作",13,DIM,false));
        toolbar.add(createHorizontalStrut(10));
        menu = new Button("",Icon.DOWN,"选择底层动作",126,32,this::choose).solid();
        menu.setName("clips");
        toolbar.add(menu);
        toolbar.add(createHorizontalGlue());
        toolbar.add(icon(Icon.PREV,"上一帧  ←",() -> step(-1)));
        play = new Button("",Icon.PLAY,"播放 / 暂停  空格",38,32,this::toggle).primary();
        play.setName("play");
        toolbar.add(play);
        toolbar.add(icon(Icon.NEXT,"下一帧  →",() -> step(1)));
        toolbar.add(createHorizontalGlue());
        toolbar.add(rate);
        toolbar.add(createHorizontalStrut(8));
        position = new Button("",null,"输入帧号",92,30,this::typeFrame).solid();
        position.setForeground(BLUE);
        position.setName("frame");
        toolbar.add(position);
        add(toolbar,BorderLayout.NORTH);
        add(ruler);
    }

    void refresh() {
        var frame = session.current();
        String clip = frame.clip();
        menu.setText(title(clip));
        rate.setText((sampler.loop(clip) ? "循环" : "单次") + "  ·  24 fps");
        play.glyph = timer.isRunning() ? Icon.PAUSE : Icon.PLAY;
        play.repaint();
        position.setText(frame.index() + " / " + session.last(clip) + " 帧");
        ruler.repaint();
    }

    void pause() {
        if (timer.isRunning()) {
            timer.stop();
            session.finish();
            changed.run();
        }
    }

    void toggle() {
        if (timer.isRunning()) { pause(); return; }
        session.begin();
        var frame = session.current();
        offset = frame.index() == session.last(frame.clip()) ? 0 : frame.index();
        session.seek(offset);
        anchor = System.nanoTime();
        timer.start();
        changed.run();
    }

    private void tick() {
        if (!timer.isRunning()) return;
        long frames = (System.nanoTime() - anchor) * PoseSession.FPS / 1_000_000_000L;
        if (!session.advance(offset + frames)) pause();
        else changed.run();
    }

    void step(int direction) {
        pause();
        session.seek(session.current().index()+direction);
        changed.run();
    }

    private void typeFrame() {
        pause();
        int last = session.last(session.current().clip());
        var frame = new JSpinner(new SpinnerNumberModel(session.current().index(),0,last,1));
        if (JOptionPane.showConfirmDialog(this,frame,"定位到第几帧（0 ～ " + last + "）",
                JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        try {
            frame.commitEdit();
            session.seek((Integer)frame.getValue());
            changed.run();
        } catch (java.text.ParseException ex) {
            JOptionPane.showMessageDialog(this,"帧号无效");
        }
    }

    private void choose() {
        pause();
        var popup = new JPopupMenu();
        var clips = sampler.clips();
        var order = new java.util.LinkedHashSet<>(TITLES.keySet());
        order.addAll(clips);
        for (String clip : order) {
            if (!clips.contains(clip)) continue;
            if (clip.equals("transition.listen_to_explain")) popup.addSeparator();
            var item = new JMenuItem(title(clip));
            item.setName(clip);
            item.setFont(font(14,false));
            item.setBorder(BorderFactory.createEmptyBorder(5,12,5,12));
            if (clip.equals(session.current().clip())) item.setForeground(BLUE);
            item.addActionListener(e -> {
                if (clip.equals(session.current().clip())) return;
                session.clip(clip);
                changed.run();
                frameChanged.run();
            });
            popup.add(item);
        }
        popup.show(menu,0,-popup.getPreferredSize().height-4);
    }

    private final class Ruler extends JComponent {
        Ruler() {
            setName("ruler");
            setPreferredSize(new Dimension(0,57));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            var mouse = new MouseAdapter() {
                public void mousePressed(MouseEvent e) { pause(); session.begin(); scrub(e); }
                public void mouseDragged(MouseEvent e) { scrub(e); }
                public void mouseReleased(MouseEvent e) { session.finish(); changed.run(); }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }
        void scrub(MouseEvent e) {
            session.seek(Math.round((e.getX()-10f)*session.last(session.current().clip())/Math.max(1,getWidth()-20)));
            changed.run();
        }
        protected void paintComponent(Graphics g) {
            var p = graphics(g);
            var frame = session.current();
            int last = session.last(frame.clip());
            int width = getWidth()-20;
            int head = Math.round(width*frame.index()/(float)last) + 10;
            p.setColor(LINE);
            p.fillRoundRect(10,19,width,4,4,4);
            p.setColor(BLUE);
            p.fillRoundRect(10,19,head-10,4,4,4);
            p.fillOval(head-6,15,12,12);
            p.setFont(font(11,false));
            p.setColor(MUTED);
            int step = 1;
            for (int n : new int[]{1,2,4,6,8,10,12,15,20,24,30,40,60}) {
                step = n;
                if (width * n >= 59 * last) break;
            }
            for (int n=0; n<=last; n++) {
                int x = 10 + Math.round(width*n/(float)last);
                if (n == last || (n % step == 0 && (last-n)*width >= 35*last)) {
                    p.drawLine(x,29,x,34);
                    var text = Integer.toString(n);
                    p.drawString(text,x-p.getFontMetrics().stringWidth(text)/2,50);
                } else if (n % Math.max(1,step/5) == 0) p.drawLine(x,29,x,31);
            }
            p.dispose();
        }
    }
}
