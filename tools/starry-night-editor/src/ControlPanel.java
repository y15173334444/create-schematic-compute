package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Button;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Icon;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.EnumMap;
import java.util.Locale;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.*;
import static javax.swing.Box.*;

/** 右侧的部位控制。空轨道始终跟随底层动作。 / The inspector leaves unset channels under clip control. */
final class ControlPanel extends JPanel {
    private PoseTarget session;
    private final Runnable pause, changed;
    private final Box stack = createVerticalBox();
    private final EnumMap<Channel, Track> tracks = new EnumMap<>(Channel.class);
    private final JLabel count = label("",12,MUTED,false);
    private final JLabel heading = label("姿势控制",16,INK,true);
    private final Button reset, folding;
    private Pose displayed;
    private Track dragging;

    ControlPanel(PoseTarget initial, Runnable pause, Runnable changed) {
        super(new BorderLayout());
        this.session = initial;
        this.pause = pause;
        this.changed = changed;
        setPreferredSize(new Dimension(RIGHT,0));
        setBackground(PANEL);
        var title = row();
        title.setBorder(BorderFactory.createEmptyBorder(12,18,10,12));
        title.add(heading);
        title.add(createHorizontalStrut(10));
        title.add(count);
        title.add(createHorizontalGlue());
        reset = new Button("全部重置",Icon.RESET,"让所有部位跟随底层动作",87,30,
                () -> edit(() -> session.pose(Pose.EMPTY)));
        reset.setForeground(DIM);
        title.add(reset);
        add(title,BorderLayout.NORTH);
        section("头颈",null);
        track(HEAD_PITCH,"点头","负值抬头，正值低头");
        track(HEAD_YAW,"转头","水平转动头颈");
        track(HEAD_ROLL,"偏头","左右倾斜头部");
        section("视线与表情",null);
        track(LOOK_X,"视线水平","负值向左，正值向右");
        track(LOOK_Y,"视线上下","负值看上方，正值看下方");
        pair(BLINK_LEFT,BLINK_RIGHT,"眨眼","从睁眼到闭眼");
        pair(BROW_LEFT,BROW_RIGHT,"抬眉","抬起眉羽");
        track(JAW_OPEN,"张喙","从闭喙到张开 21°");
        track(CREST,"展冠","舒展三根冠羽");
        folding = new Button("",Icon.DOWN,"切换展开或收拢轨迹，同一数值下的翼形会改变",100,26,
                () -> edit(() -> session.folding(!session.current().pose().folding())));
        folding.setForeground(DIM);
        section("双翼",folding);
        pair(WING_LEFT,WING_RIGHT,"展翼","0% 收拢，100% 完全展开");
        section("尾部与身体",null);
        track(TAIL_YAW,"摆尾","水平摆动四节尾椎");
        track(TAIL_PITCH,"抬尾","负值下压，正值抬尾");
        track(BREATH,"呼吸","负值呼气，正值吸气");
        track(WEIGHT_SHIFT,"重心","负值下沉，正值上抬");
        stack.add(createVerticalStrut(5));
        add(scroll(stack));
        var caption = label("点击数值精调  ·  右击滑杆恢复跟随",12,DIM,false);
        caption.setBorder(BorderFactory.createEmptyBorder(11,18,13,4));
        add(caption,BorderLayout.SOUTH);
    }

    private void edit(Runnable work) {
        pause.run();
        work.run();
        changed.run();
    }

    void target(PoseTarget target) {
        finishDrag();
        session = target;
        heading.setText(target instanceof MotionSession ? "关键帧控制" : "姿势控制");
    }

    // 快捷键可以在按住鼠标时触发，先结束当前手势，后续移动不得写到别的键。
    // Finish before shortcuts can change the target. Ignore drags until another press.
    void finishDrag() {
        if (dragging == null) return;
        dragging = null;
        session.finish();
        changed.run();
    }

    void refresh() {
        Pose pose = session.current().pose();
        if (pose == displayed) return;
        displayed = pose;
        count.setText(pose.channels().size() + " / " + tracks.size());
        folding.setText(pose.folding() ? "收拢轨迹" : "展开轨迹");
        reset.setEnabled(!pose.channels().isEmpty() || pose.folding());
        tracks.values().forEach(Track::update);
    }

    private void section(String title, Button option) {
        var header = row();
        header.setBackground(new Color(0x202a38));
        header.setOpaque(true);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE,34));
        header.setPreferredSize(new Dimension(0,34));
        header.setBorder(BorderFactory.createEmptyBorder(3,18,3,12));
        header.add(label(title,13,INK,true));
        header.add(createHorizontalGlue());
        if (option != null) header.add(option);
        stack.add(header);
    }

    private void pair(Channel a, Channel b, String title, String hint) {
        var left = track(a,"左" + title,hint);
        var right = track(b,"右" + title,hint);
        left.twin = right;
        right.twin = left;
        for (var t : new Track[]{left,right}) {
            t.link.glyph = Icon.UNLINK;
            t.link.setToolTipText("同步调整左右" + title);
            t.link.setVisible(true);
            t.link.getAccessibleContext().setAccessibleName("联动" + title);
        }
    }

    private Track track(Channel key, String title, String hint) {
        var track = new Track(key,title,hint);
        tracks.put(key,track);
        stack.add(track.row);
        return track;
    }

    private final class Track {
        final Channel key;
        final String title;
        final boolean degrees;
        final JPanel row = row();
        final Button value, resetOne, link;
        final JComponent bar;
        Track twin;

        Track(Channel key, String title, String hint) {
            this.key = key;
            this.title = title;
            degrees = key.max > 1;
            row.setBorder(BorderFactory.createEmptyBorder(0,18,0,8));
            row.setPreferredSize(new Dimension(0,34));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE,34));
            var name = fixed(label(title,13,DIM,false),55,26);
            name.setToolTipText(hint);
            row.add(name);
            link = new Button("",null,null,21,22,this::toggleLink);
            link.setVisible(false);
            link.setForeground(MUTED);
            var holder = fixed(row(),23,24);
            holder.add(link);
            row.add(holder);
            bar = new JComponent() {
                @Override protected void paintComponent(Graphics g) { paintBar(g); }
            };
            bar.setName(key.name());
            bar.setToolTipText(hint + "    " + format(key.min) + " ～ " + format(key.max));
            bar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            bar.setMaximumSize(new Dimension(Integer.MAX_VALUE,28));
            var mouse = new MouseAdapter() {
                public void mousePressed(MouseEvent e) {
                    pause.run();
                    if (SwingUtilities.isRightMouseButton(e) || e.isControlDown()) { change(null); return; }
                    session.begin();
                    dragging = Track.this;
                    drag(e);
                }
                public void mouseDragged(MouseEvent e) {
                    if (dragging == Track.this && SwingUtilities.isLeftMouseButton(e) && !e.isControlDown()) drag(e);
                }
                public void mouseReleased(MouseEvent e) { finishDrag(); }
            };
            bar.addMouseListener(mouse);
            bar.addMouseMotionListener(mouse);
            row.add(bar);
            row.add(createHorizontalStrut(7));
            value = new Button("",null,"输入" + title + "数值",55,25,this::type).solid();
            value.setName("value." + key);
            value.setFont(font(12,false));
            row.add(value);
            resetOne = new Button("",Icon.RESET,"恢复跟随底层动作",24,22,() -> edit(() -> change(null)));
            resetOne.setName("reset." + key);
            resetOne.setForeground(DIM);
            row.add(resetOne);
        }

        void update() {
            boolean active = displayed.has(key);
            resetOne.setEnabled(active);
            value.setText(active ? format(displayed.value(key)) : "跟随");
            value.setForeground(active ? BLUE : MUTED);
            bar.repaint();
        }

        void toggleLink() {
            boolean active = !link.isSelected();
            for (var pair : new Track[]{this,twin}) {
                pair.link.glyph = active ? Icon.LINK : Icon.UNLINK;
                pair.link.setSelected(active);
            }
        }

        void change(Float amount) {
            session.edit(key,amount,link.isSelected() ? twin.key : null);
            changed.run();
        }

        void drag(MouseEvent event) {
            float progress = Math.clamp((event.getX()-6f)/Math.max(1,bar.getWidth()-12),0,1);
            int steps = degrees ? 10 : 100;
            change(Math.round((key.min + (key.max-key.min)*progress)*steps)/(float)steps);
        }

        String format(float number) {
            return degrees ? String.format(Locale.ROOT,"%.1f°",number) : Math.round(number*100) + "%";
        }

        void type() {
            pause.run();
            String input = format(displayed.value(key));
            String message = title + "    " + format(key.min) + " ～ " + format(key.max);
            while (true) {
                var text = (String) JOptionPane.showInputDialog(row,message,"精确调整",
                        JOptionPane.PLAIN_MESSAGE,null,null,input.substring(0,input.length()-1));
                if (text == null) return;
                try {
                    float amount = Float.parseFloat(text.trim().replaceFirst("[°%％]$","")) / (degrees ? 1 : 100f);
                    if (Float.isFinite(amount) && amount >= key.min && amount <= key.max) {
                        change(amount);
                        return;
                    }
                } catch (NumberFormatException ignored) {
                    // 重新输入，不写入无效值。 / Retry without applying invalid values.
                }
                message = "请输入 " + format(key.min) + " 至 " + format(key.max) + " 范围内的数值";
            }
        }

        int x(float v) { return 6 + Math.round((v-key.min)/(key.max-key.min)*(bar.getWidth()-12)); }
        void paintBar(Graphics g) {
            if (displayed == null) return;
            var p = graphics(g);
            int y = bar.getHeight()/2, zero = x(0), thumb = x(displayed.value(key));
            p.setColor(new Color(0x415065));
            p.fillRoundRect(5,y-2,bar.getWidth()-10,4,4,4);
            if (key.min < 0) {
                p.setColor(MUTED);
                p.fillRect(zero,y-4,1,8);
            }
            if (displayed.has(key)) {
                p.setColor(BLUE);
                p.fillRoundRect(Math.min(zero,thumb),y-2,Math.abs(thumb-zero),4,4,4);
                p.fillOval(thumb-5,y-5,10,10);
            } else {
                p.setColor(DIM);
                p.setStroke(new BasicStroke(1.5f));
                p.drawOval(thumb-4,y-4,8,8);
                p.setColor(PANEL);
                p.fillOval(thumb-3,y-3,6,6);
            }
            p.dispose();
        }
    }
}
