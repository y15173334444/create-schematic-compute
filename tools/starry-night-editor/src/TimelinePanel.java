package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Ease;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Button;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Icon;

import java.awt.*;
import java.text.ParseException;
import java.util.EnumMap;
import java.util.Locale;
import javax.swing.*;

import static io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.*;
import static javax.swing.Box.*;

/** 底片标尺与动作时钟分开。 / A separate transport for the authored motion, independent of source clip time. */
final class TimelinePanel extends JPanel {
    private final MotionSession session;
    private final Runnable changed;
    private final KeyframeTrack track;
    private final Button play, loop, position, interval, remove;
    private final JLabel duration = label("",12,DIM,false);
    private final EnumMap<Ease,Button> eases = new EnumMap<>(Ease.class);
    private final Timer timer = new Timer(1000 / PoseSession.FPS,e -> tick());
    private long start;
    private int offset, dragged = -1;

    TimelinePanel(MotionSession session, Runnable changed) {
        super(new BorderLayout());
        this.session = session;
        this.changed = changed;
        setBackground(HEADER);
        setBorder(BorderFactory.createEmptyBorder(9,14,7,14));
        track = new KeyframeTrack(this::seek,this::grab,this::drag,this::release);
        var bar = row();
        bar.setBorder(BorderFactory.createEmptyBorder(0,4,7,4));
        var prev = icon(Icon.PREV,"上一个关键帧  ⇧←",() -> adjacent(-1));
        var next = icon(Icon.NEXT,"下一个关键帧  ⇧→",() -> adjacent(1));
        play = new Button("",Icon.PLAY,"播放或暂停动作  空格",38,31,this::toggle).primary();
        play.setName("motion.play");
        bar.add(prev);
        bar.add(play);
        bar.add(next);
        loop = new Button("循环",Icon.REFRESH,"切换单次和循环预览",70,29,() -> edit(session::toggleLoop));
        loop.setName("loop");
        bar.add(loop);
        bar.add(createHorizontalStrut(9));
        position = new Button("",null,"定位到动作帧",113,29,this::locate).solid();
        position.setName("motion.frame");
        position.setForeground(BLUE);
        bar.add(position);
        bar.add(createHorizontalStrut(12));
        bar.add(duration);
        bar.add(createHorizontalGlue());
        interval = new Button("间隔",null,"修改选中关键帧与前一键的间隔",104,29,this::retime).solid();
        interval.setName("interval");
        bar.add(interval);
        bar.add(createHorizontalStrut(18));
        bar.add(label("补间",13,DIM,false));
        bar.add(createHorizontalStrut(6));
        for (var ease : Ease.values()) {
            var button = new Button(ease.label,null,switch (ease) {
                case SMOOTH -> "前后放缓，中间加速";
                case LINEAR -> "匀速过渡到下一关键帧";
                case HOLD -> "保持当前姿势，到下一关键帧时切换";
            },51,29,() -> edit(() -> session.ease(ease)));
            button.setName("ease." + ease);
            eases.put(ease,button);
            bar.add(button);
        }
        bar.add(createHorizontalStrut(10));
        remove = new Button("删键",Icon.TRASH,"删除选中关键帧  ⌫",70,29,this::removeKey);
        remove.setName("remove.key");
        remove.setForeground(DIM);
        bar.add(remove);
        bar.add(createHorizontalGlue());
        bar.add(new Button("−",null,"缩小时间轴",30,29,() -> track.zoom(-1)));
        bar.add(icon(Icon.FIT,"适配整段动作",this::fit));
        bar.add(icon(Icon.PLUS,"放大时间轴",() -> track.zoom(1)));
        add(bar,BorderLayout.NORTH);
        add(track);
    }

    void fit() { track.fit(); }
    boolean playing() { return timer.isRunning(); }

    void refresh() {
        var seq = session.sequence();
        int cursor = session.cursor(), selected = session.selected(), segment = session.segment();
        track.display(seq,cursor);
        play.setEnabled(seq.last() > 0);
        play.glyph = playing() ? Icon.PAUSE : Icon.PLAY;
        play.repaint();
        loop.setSelected(seq.loop());
        loop.setText(seq.loop() ? "循环" : "单次");
        position.setText(cursor + " / " + seq.last() + " 帧");
        duration.setText(String.format(Locale.ROOT,"%.2f s  ·  24 fps",seq.last()/(double)PoseSession.FPS));
        boolean canEdit = !playing() && dragged < 0;
        remove.setEnabled(selected >= 0 && canEdit);
        interval.setEnabled(selected > 0 && canEdit);
        interval.setText(selected > 0 ? "间隔 " + (cursor-session.keys().get(selected-1).at()) + " 帧" : "间隔  —");
        eases.forEach((ease,button) -> {
            button.setSelected(segment >= 0 && session.keys().get(segment).ease() == ease);
            button.setEnabled(segment >= 0 && canEdit);
        });
    }

    void pause() {
        if (!playing()) return;
        timer.stop();
        changed.run();
    }

    void toggle() {
        if (playing()) { pause(); return; }
        if (session.sequence().last() == 0 || dragged >= 0) return;
        offset = session.cursor() >= session.sequence().last() ? 0 : session.cursor();
        session.seek(offset);
        start = System.nanoTime();
        timer.start();
        changed.run();
    }

    private void tick() {
        if (!playing()) return;
        long index = (System.nanoTime() - start) * PoseSession.FPS / 1_000_000_000L;
        if (!session.advance(offset + index)) timer.stop();
        changed.run();
    }

    private void edit(Runnable action) {
        if (dragged >= 0) return;
        timer.stop();
        action.run();
        changed.run();
    }

    void step(int direction) { seek(session.cursor()+direction); }
    void adjacent(int direction) { edit(() -> session.adjacent(direction)); }
    void seek(int at) { edit(() -> session.seek(at)); }
    void removeKey() { if (!playing()) edit(session::remove); }

    private void grab(int i) {
        timer.stop();
        dragged = i;
        session.seek(session.keys().get(i).at());
        session.begin();
        changed.run();
    }

    private void drag(int at) {
        if (dragged < 0) return;
        session.move(dragged,at);
        changed.run();
    }

    void release() {
        if (dragged < 0) return;
        session.finish();
        dragged = -1;
        changed.run();
    }

    private void locate() {
        pause();
        int result = input("定位到动作帧",session.cursor(),0,MotionSequence.MAX_FRAME);
        if (result >= 0) seek(result);
    }

    private void retime() {
        int i = session.selected();
        if (i <= 0) return;
        int from = session.keys().get(i-1).at();
        int result = input("与上一关键帧相隔的帧数",session.cursor()-from,1,session.latest(i)-from);
        if (result >= 1) edit(() -> session.move(i,from+result));
    }

    private int input(String title, int value, int min, int max) {
        var spinner = new JSpinner(new SpinnerNumberModel(value,min,max,1));
        if (JOptionPane.showConfirmDialog(this,spinner,title + "（" + min + "–" + max + "）",
                JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return -1;
        try {
            spinner.commitEdit();
            int result = (Integer)spinner.getValue();
            if (result >= min && result <= max) return result;
        } catch (ParseException ignored) {
            // 错误输入保留当前位置。 / Invalid input leaves the cursor untouched.
        }
        JOptionPane.showMessageDialog(this,"请输入 " + min + " 至 " + max + " 范围内的整数");
        return -1;
    }
}
