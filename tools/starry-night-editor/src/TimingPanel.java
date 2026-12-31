package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.PartTiming.Part;
import io.github.y15173334444.create_schematic_compute.client.editor.PartTiming.Span;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Button;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Icon;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.ParseException;
import java.util.EnumMap;

import static io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.*;
import static javax.swing.Box.*;

/** 两个端点仍由姿势面板编辑。每个部位只改变这段时间内的进度。
 *  Edit endpoint poses separately. Each range remaps progress within one segment. */
final class TimingPanel extends JPanel {
    private static final int LEFT_EDGE = 61, RIGHT_INSET = 96;
    private final MotionSession session;
    private final TimelinePanel timeline;
    private final Runnable changed;
    private final JLabel range = label("",14,INK,true);
    private final JLabel names = label("",12,DIM,false);
    private final JLabel hint = label("",12,DIM,false);
    private final Button prev, next, lead, follow, reset;
    private final EnumMap<Part, Lane> lanes = new EnumMap<>(Part.class);
    private PartTiming timing = PartTiming.NONE;
    private float progress;
    private Lane dragging;

    TimingPanel(MotionSession session, TimelinePanel timeline, Runnable changed) {
        super(new BorderLayout());
        this.session = session;
        this.timeline = timeline;
        this.changed = changed;
        setBackground(PANEL);
        setPreferredSize(new Dimension(RIGHT,0));
        var top = createVerticalBox();
        var nav = new JPanel(new BorderLayout());
        nav.setOpaque(false);
        nav.setBorder(BorderFactory.createEmptyBorder(2,9,0,9));
        prev = icon(Icon.PREV,"上一段",() -> jump(-1));
        next = icon(Icon.NEXT,"下一段",() -> jump(1));
        prev.setName("timing.prev");
        next.setName("timing.next");
        nav.add(prev,BorderLayout.WEST);
        nav.add(next,BorderLayout.EAST);
        range.setHorizontalAlignment(SwingConstants.CENTER);
        nav.add(range);
        top.add(nav);
        names.setAlignmentX(.5f);
        names.setHorizontalAlignment(SwingConstants.CENTER);
        names.setMaximumSize(new Dimension(RIGHT-28,20));
        top.add(names);
        var presets = row();
        presets.setBorder(BorderFactory.createEmptyBorder(10,0,10,0));
        lead = preset("眼神先行","lead",PartTiming.LEAD,"视线先到，眨眼和头颈随后，其余部位同步");
        follow = preset("自然跟随","follow",PartTiming.FOLLOW,"视线先行，身体与双翼跟随，冠羽和尾巴稍后到位");
        reset = new Button("重置",Icon.RESET,"本段恢复全身同步",76,29,() -> edit(PartTiming.NONE));
        reset.setName("timing.reset");
        presets.add(lead);
        presets.add(createHorizontalStrut(6));
        presets.add(follow);
        presets.add(createHorizontalStrut(5));
        presets.add(reset);
        top.add(presets);
        var columns = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                var p = graphics(g);
                p.setFont(font(11,false));
                p.setColor(DIM);
                for (int percent = 0; percent <= 100; percent += 50) {
                    String value = percent + "%";
                    int x = LEFT_EDGE + Math.round((getWidth()-LEFT_EDGE-RIGHT_INSET)*percent/100f);
                    p.drawString(value,x-p.getFontMetrics().stringWidth(value)/2,getHeight()/2+4);
                }
                p.dispose();
            }
        };
        columns.setBackground(CARD);
        columns.setBorder(BorderFactory.createEmptyBorder(4,17,4,17));
        columns.add(label("部位",12,DIM,false),BorderLayout.WEST);
        columns.add(label("开始 – 到位",11,DIM,false),BorderLayout.EAST);
        top.add(columns);
        add(top,BorderLayout.NORTH);
        var rows = new JPanel(new GridLayout(Part.values().length,1));
        rows.setOpaque(false);
        for (var part : Part.values()) {
            var lane = new Lane(part);
            lanes.put(part,lane);
            rows.add(lane);
        }
        add(rows);
        hint.setHorizontalAlignment(SwingConstants.CENTER);
        hint.setBorder(BorderFactory.createEmptyBorder(7,0,11,0));
        add(hint,BorderLayout.SOUTH);
    }

    private Button preset(String text, String id, PartTiming choice, String tip) {
        var b = new Button(text,null,tip,89,29,() -> edit(choice)).solid();
        b.setName("timing." + id);
        return b;
    }

    private void jump(int direction) {
        int i = session.segment();
        if (i < 0) i = session.keys().size()-1;
        int target = i+direction;
        if (target >= 0 && target+1 < session.keys().size()) timeline.seek(session.keys().get(target).at());
    }

    private void edit(PartTiming value) {
        int i = session.segment();
        if (i < 0 || value.equals(session.keys().get(i).timing())) return;
        // 起始键本身不会变，第一次修改时定位到段中以便直接看到效果。
        // A key itself is invariant. Move to an interior preview on the first edit at that key.
        var left = session.keys().get(i);
        session.timing(value);
        if (session.cursor() == left.at() && left.ease() != MotionSequence.Ease.HOLD)
            session.seek((left.at()+session.keys().get(i+1).at())/2);
        changed.run();
    }

    void finishDrag() {
        if (dragging == null) return;
        dragging = null;
        session.finish();
        changed.run();
    }

    void refresh(boolean compare) {
        int i = session.segment();
        var a = i < 0 ? null : session.keys().get(i);
        var b = i < 0 ? null : session.keys().get(i+1);
        int duration = i < 0 ? 0 : b.at()-a.at();
        boolean hold = i >= 0 && a.ease() == MotionSequence.Ease.HOLD;
        boolean editable = i >= 0 && !timeline.playing() && !compare;
        boolean active = editable && !hold && duration > 1;
        timing = i < 0 ? PartTiming.NONE : a.timing();
        progress = i < 0 ? 0 : (session.cursor()-a.at())/(float)duration;
        prev.setEnabled(i > 0 || i < 0 && session.keys().size() >= 2);
        next.setEnabled(i >= 0 && i+2 < session.keys().size());
        range.setText(i < 0 ? "没有后续区段" : "第 " + a.at() + " – " + b.at() + " 帧   ·   " + a.ease().label);
        names.setText(i < 0 ? "请选择一段或添加下一姿势" : a.name() + "   →   " + b.name());
        names.setToolTipText(names.getText());
        lead.setEnabled(active);
        follow.setEnabled(active);
        lead.setSelected(timing.equals(PartTiming.LEAD));
        follow.setSelected(timing.equals(PartTiming.FOLLOW));
        reset.setEnabled(editable && !timing.isDefault());
        for (var lane : lanes.values()) {
            lane.setEnabled(active);
            lane.repaint();
        }
        hint.setText(i < 0 ? "两键之间可设置独立时序" : compare ? "正在对比原节奏，返回后可调整" :
                hold ? "保持到下一键，切回平滑或线性后生效" :
                duration == 1 ? "仅隔一帧，拉开两键后可调整" :
                timeline.playing() ? "正在播放，暂停后可调整" : "拖动两端  ·  点数值精调  ·  右击复位");
    }

    private final class Lane extends JComponent {
        private final Part part;
        private boolean first, hover;
        private int origin;
        private Span initial;

        Lane(Part part) {
            this.part = part;
            setName("timing." + part);
            setToolTipText(part.label + "的开始和到位时间（占本段时长的百分比）");
            var mouse = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseMoved(MouseEvent e) {
                    int type = !isEnabled() ? Cursor.DEFAULT_CURSOR :
                            e.getX() >= xAt(100)+10 ? Cursor.HAND_CURSOR : Cursor.E_RESIZE_CURSOR;
                    setCursor(Cursor.getPredefinedCursor(type));
                }
                @Override public void mousePressed(MouseEvent e) {
                    if (!isEnabled()) return;
                    int x = e.getX();
                    if (SwingUtilities.isRightMouseButton(e) || e.isControlDown()) {
                        edit(timing.with(part,0,100));
                    } else if (SwingUtilities.isLeftMouseButton(e) && x >= xAt(100)+10) {
                        input();
                    } else if (SwingUtilities.isLeftMouseButton(e) && x >= xAt(0)-10) {
                        initial = timing.span(part);
                        first = 2*x <= xAt(initial.start()) + xAt(initial.end());
                        // 保留抓取偏移，单击圆点不会造成一次细小的移动。
                        // Keep the grab offset so pressing a handle alone does not edit the range.
                        int handle = xAt(first ? initial.start() : initial.end());
                        origin = Math.abs(handle-x) <= 7 ? x : handle;
                        dragging = Lane.this;
                        session.begin();
                        moveHandle(x);
                    }
                }
                @Override public void mouseDragged(MouseEvent e) {
                    if (dragging == Lane.this) moveHandle(e.getX());
                }
                @Override public void mouseReleased(MouseEvent e) {
                    if (dragging == Lane.this) finishDrag();
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        private int length() { return Math.max(1,getWidth()-LEFT_EDGE-RIGHT_INSET); }
        private int xAt(int percent) { return LEFT_EDGE + Math.round(length()*percent/100f); }

        private void moveHandle(int x) {
            int delta = Math.round((x-origin)*100f/length());
            int start = initial.start(), end = initial.end();
            if (first) start = Math.clamp(start+delta,0,end-1);
            else end = Math.clamp(end+delta,start+1,100);
            edit(timing.with(part,start,end));
        }

        private void input() {
            Span value = timing.span(part);
            var start = new JSpinner(new SpinnerNumberModel(value.start(),0,99,1));
            var end = new JSpinner(new SpinnerNumberModel(value.end(),1,100,1));
            Object[] fields = {"开始（%）",start,"到位（%）",end};
            while (JOptionPane.showConfirmDialog(this,fields,part.label + " · 本段时序",
                    JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
                try {
                    start.commitEdit();
                    end.commitEdit();
                    edit(timing.with(part,(int)start.getValue(),(int)end.getValue()));
                    return;
                } catch (ParseException | IllegalArgumentException ex) {
                    JOptionPane.showMessageDialog(this,"请输入 0 至 100 的整数，开始时间需早于到位时间。");
                }
            }
        }

        @Override protected void paintComponent(Graphics g) {
            var p = graphics(g);
            int y = getHeight()/2, a = xAt(0), b = xAt(100);
            var span = timing.span(part);
            int from = xAt(span.start()), to = xAt(span.end());
            boolean focus = dragging == this || hover && isEnabled();
            if (focus) {
                p.setColor(CARD);
                p.fillRoundRect(7,1,getWidth()-14,getHeight()-2,9,9);
            }
            Color accent = !isEnabled() ? MUTED : span.equals(Span.FULL) ? DIM : BLUE;
            p.setFont(font(13,focus));
            p.setColor(isEnabled() ? INK : DIM);
            p.drawString(part.label,17,y+5);
            p.setColor(LINE);
            p.fillRoundRect(a,y-2,length(),4,4,4);
            p.setColor(accent);
            p.fillRoundRect(from,y-3,to-from,6,6,6);
            for (int x : new int[]{from,to}) {
                p.fillOval(x-5,y-5,10,10);
                p.setColor(PANEL);
                p.fillOval(x-2,y-2,4,4);
                p.setColor(accent);
            }
            int cursor = a+Math.round(progress*(b-a));
            p.setColor(new Color(0xffcf8a));
            p.fillRoundRect(cursor-1,y-9,2,18,2,2);
            p.setFont(font(12,focus));
            String text = span.start() + " – " + span.end() + "%";
            p.setColor(accent);
            p.drawString(text,getWidth()-17-p.getFontMetrics().stringWidth(text),y+4);
            p.dispose();
        }
    }
}
