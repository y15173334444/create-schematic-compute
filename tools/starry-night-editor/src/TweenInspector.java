package io.github.y15173334444.create_schematic_compute.client.editor;

import java.awt.*;
import javax.swing.*;
import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Key;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Button;

import static io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.*;
import static javax.swing.Box.*;

/** 播放与补间时只显示实际端点，防止误把混合结果当成可编辑的手调通道。
 *  Show source keys during playback instead of presenting a blend as editable channel values. */
final class TweenInspector extends JPanel {
    private final JLabel title = label("",16,INK,true);
    private final JLabel caption = label("",13,DIM,false);
    private final JLabel note = label("",13,DIM,false);
    private final End left, right;
    private final JComponent progress;
    private int percent;

    TweenInspector(TimelinePanel timeline, DragonViewport viewport) {
        super(new BorderLayout());
        setPreferredSize(new Dimension(RIGHT,0));
        setBackground(PANEL);
        var stack = createVerticalBox();
        stack.setBorder(BorderFactory.createEmptyBorder(18,18,18,18));
        title.setAlignmentX(0);
        caption.setAlignmentX(0);
        note.setAlignmentX(0);
        stack.add(title);
        stack.add(createVerticalStrut(20));
        stack.add(caption);
        stack.add(createVerticalStrut(16));
        left = new End(timeline,viewport);
        right = new End(timeline,viewport);
        stack.add(left);
        stack.add(createVerticalStrut(12));
        progress = new JComponent() {
            protected void paintComponent(Graphics g) {
                g.setColor(LINE);
                g.fillRoundRect(0,0,getWidth(),4,4,4);
                g.setColor(BLUE);
                g.fillRoundRect(0,0,getWidth()*percent/100,4,4,4);
            }
        };
        progress.setAlignmentX(0);
        stack.add(fixed(progress,RIGHT-36,4));
        stack.add(createVerticalStrut(12));
        stack.add(right);
        stack.add(createVerticalStrut(24));
        stack.add(note);
        add(stack,BorderLayout.NORTH);
    }

    void refresh(MotionSession session, boolean playing) {
        int at = session.cursor(), i = session.sequence().floor(at);
        var a = i < 0 ? null : session.keys().get(i);
        var b = i < 0 || i+1 == session.keys().size() ? null : session.keys().get(i+1);
        left.showKey(a);
        right.showKey(b);
        progress.setVisible(b != null);
        title.setText(playing ? "播放预览" : b != null ? "补间预览" : "关键帧");
        if (a == null) {
            caption.setText("从左侧姿势库添加第一个姿势");
            note.setText("拖动菱形调整间隔，按空格预览。");
        } else if (b == null) {
            caption.setText("保持末尾姿势");
            note.setText("切换到「插入此帧」可延长动作。");
        } else {
            percent = Math.round(100f*(at-a.at())/(b.at()-a.at()));
            caption.setText(a.ease().label + "  ·  " + (b.at()-a.at()) + " 帧    /    第 " + at + " 帧");
            progress.repaint();
            note.setText("点击端点姿势，调整该关键帧。");
        }
    }

    private static final class End extends JPanel {
        private final JLabel image = new JLabel(), name = label("",14,INK,true);
        private final Button jump;
        private final DragonViewport viewport;
        private Key key;

        End(TimelinePanel timeline, DragonViewport viewport) {
            super(new BorderLayout(10,0));
            this.viewport = viewport;
            setAlignmentX(0);
            setBackground(CARD);
            setBorder(BorderFactory.createEmptyBorder(10,10,10,10));
            add(image,BorderLayout.WEST);
            var info = new JPanel(new GridLayout(2,1));
            info.setOpaque(false);
            info.add(name);
            jump = new Button("",null,"跳转并微调此关键帧",132,28,() -> timeline.seek(key.at()));
            jump.setForeground(BLUE);
            info.add(jump);
            add(info);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new java.awt.event.MouseAdapter() {
                public void mouseClicked(java.awt.event.MouseEvent e) { jump.doClick(0); }
            });
        }

        void showKey(Key next) {
            setVisible(next != null);
            if (next == null || next == key) return;
            key = next;
            var frame = key.frame();
            var thumb = viewport.thumbnail(frame.clip(),frame.index(),frame.pose(),176,140);
            image.setIcon(new ImageIcon(thumb.getScaledInstance(88,70,Image.SCALE_AREA_AVERAGING)));
            name.setText(key.name());
            jump.setText("第 " + key.at() + " 帧  ·  调整");
        }
    }
}
