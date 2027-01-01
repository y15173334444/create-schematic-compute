package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State;
import io.github.y15173334444.create_schematic_compute.client.editor.DragonViewport.View;
import io.github.y15173334444.create_schematic_compute.client.editor.LivePresets.Mode;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Button;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Icon;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.function.Supplier;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.*;
import static javax.swing.Box.*;

/** 直播与两个可编辑文档隔离。只在开启按钮的事件中连接设备。
 *  A separate rehearsal stage. Only the camera button may initiate a connection. */
final class LivePanel extends JPanel {
    private final LiveSession session;
    private final DragonViewport viewport;
    private final Timer timer = new Timer(1000/30,e -> update());
    private final EnumMap<View,Button> views = new EnumMap<>(View.class);
    private final EnumMap<Mode,Button> modes = new EnumMap<>(Mode.class);
    private final JLabel state = label("",16,INK,true), detail = label("",13,DIM,false);
    private final JLabel source = label("",13,DIM,true), nowPlaying = label("",13,BLUE,true);
    private final JLabel calibration = label("正对镜头，睁眼并自然闭嘴",12,DIM,false);
    private final JLabel gaze = label("",12,DIM,false);
    private final Button camera, phone, demo, center, mirror;
    private final Supplier<LiveSession.Input> connectPhone;
    private final JComponent signal, progress;
    private long noticeUntil;
    private State displayed;
    private final Button report = new Button("测试结果",null,"查看本次跟随测试汇总",84,30,this::report).solid();

    LivePanel(StarryNightSampler sampler, BufferedImage atlas, Supplier<LiveSession.Input> start,
              Supplier<LiveSession.Input> connectPhone) {
        super(new BorderLayout(1,1));
        this.connectPhone = connectPhone;
        session = new LiveSession(sampler.controls(),start);
        viewport = new DragonViewport(sampler,atlas);
        viewport.setName("live.viewport");
        setBackground(BG);
        var stage = new JPanel(new BorderLayout(0,1));
        stage.setBackground(BG);
        stage.add(viewport);
        viewport.setLayout(new BorderLayout());
        var top = row();
        top.setBorder(BorderFactory.createEmptyBorder(14,16,0,16));
        view(top,View.FACE,"头肩");
        view(top,View.FRONT,"正面");
        view(top,View.BODY,"全身");
        view(top,View.SIDE,"侧面");
        view(top,View.WIDE,"展翼");
        top.add(icon(Icon.FIT,"适配当前姿势",viewport::fit));
        top.add(createHorizontalGlue());
        report.setName("live.report");
        report.setVisible(false);
        top.add(report);
        top.add(createHorizontalStrut(10));
        top.add(source);
        viewport.add(top,BorderLayout.NORTH);
        setView(View.FACE);
        var deck = new JPanel(new BorderLayout(0,12));
        deck.setBackground(HEADER);
        deck.setBorder(BorderFactory.createEmptyBorder(14,20,15,20));
        var info = row();
        info.add(label("翼尾预设",15,INK,true));
        info.add(createHorizontalStrut(16));
        info.add(nowPlaying);
        info.add(createHorizontalGlue());
        info.add(label("数字键 0–3 切换  ·  手选后单段循环",12,DIM,false));
        deck.add(info,BorderLayout.NORTH);
        var pads = new JPanel(new GridLayout(1,4,9,0));
        pads.setOpaque(false);
        for (Mode mode : Mode.values()) {
            var b = new Button(mode.ordinal() + "   " + mode.label,null,
                    mode == Mode.AUTO ? "依次循环三段动作" : "循环" + mode.label,125,36,() -> select(mode)).solid();
            b.setName("live.mode."+mode);
            modes.put(mode,b);
            pads.add(b);
        }
        deck.add(pads);
        progress = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(LINE);
                g.fillRoundRect(0,0,getWidth(),4,4,4);
                g.setColor(BLUE);
                g.fillRoundRect(0,0,Math.round(getWidth()*session.presets.progress()),4,4,4);
            }
        };
        progress.setPreferredSize(new Dimension(0,4));
        deck.add(progress,BorderLayout.SOUTH);
        stage.add(deck,BorderLayout.SOUTH);
        add(stage);

        var side = new JPanel(new BorderLayout());
        side.setPreferredSize(new Dimension(336,0));
        side.setBackground(PANEL);
        var stack = createVerticalBox();
        stack.setBorder(BorderFactory.createEmptyBorder(18,18,0,18));
        state.setName("live.status");
        stack.add(line(state));
        stack.add(createVerticalStrut(7));
        detail.setName("live.detail");
        stack.add(line(detail));
        stack.add(createVerticalStrut(14));
        camera = new Button("Mac 相机",null,"开启或关闭 Mac 默认摄像头",94,35,() -> camera(false)).solid();
        camera.setName("live.camera");
        phone = new Button("安卓 USB",null,"连接手机，随后在手机浏览器开启前摄",98,35,() -> camera(true)).solid();
        phone.setName("live.usb");
        demo = new Button("模拟试演",Icon.PLAY,"用模拟输入测试表情，摄像头保持关闭",94,35,this::demo).solid();
        demo.setName("live.demo");
        stack.add(line(camera,createHorizontalGlue(),phone,createHorizontalGlue(),demo));
        stack.add(createVerticalStrut(13));
        stack.add(line(label("仅在本机处理  ·  不录制、不上传",12,DIM,false)));
        stack.add(createVerticalStrut(21));
        center = new Button("正脸校准",Icon.FIT,"将当前正脸设为中性参考",144,32,this::calibrate).solid();
        center.setName("live.calibrate");
        mirror = new Button("镜像开启",Icon.REFRESH,"反转水平动作并交换两侧表情",144,32,() -> mirror()).solid();
        mirror.setName("live.mirror");
        mirror.setSelected(true);
        stack.add(line(center,createHorizontalGlue(),mirror));
        stack.add(createVerticalStrut(7));
        stack.add(line(calibration));
        stack.add(createVerticalStrut(10));
        var gain = new JSlider(50,200,100);
        gain.setName("live.sensitivity");
        gain.setFocusable(false);
        gain.setOpaque(false);
        var amount = label("100%",13,BLUE,true);
        amount.setHorizontalAlignment(SwingConstants.RIGHT);
        gain.addChangeListener(e -> {
            session.sensitivity(gain.getValue() / 100f);
            amount.setText(gain.getValue() + "%");
        });
        stack.add(line(label("灵敏度",13,INK,false),createHorizontalStrut(8),gain,fixed(amount,53,24)));
        stack.add(createVerticalStrut(20));
        stack.add(line(label("头脸输入",15,INK,true),createHorizontalGlue(),gaze));
        stack.add(createVerticalStrut(9));
        side.add(stack,BorderLayout.NORTH);
        signal = new Signals();
        signal.setName("live.signals");
        side.add(signal);
        side.setBorder(BorderFactory.createEmptyBorder(0,0,14,0));
        add(side,BorderLayout.EAST);
    }

    private static JPanel line(Component... children) {
        var row = row();
        for (var child : children) row.add(child);
        if (children.length == 1) row.add(createHorizontalGlue());
        row.setMaximumSize(new Dimension(300,Math.max(21,row.getPreferredSize().height)));
        return row;
    }

    private void view(JPanel row, View view, String text) {
        var b = new Button(text,null,text + "视角",53,31,() -> setView(view));
        b.setName("live.view."+view);
        row.add(b);
        views.put(view,b);
    }

    private void setView(View view) {
        viewport.view(view);
        views.forEach((v,b) -> b.setSelected(v == view));
    }

    private static long now() { return System.nanoTime()/1_000_000; }
    void enter() {
        session.enter(now());
        timer.start();
        update();
    }

    void leave() {
        timer.stop();
        session.leave();
        noticeUntil = 0;
        displayed = null;
    }

    void select(Mode mode) {
        session.presets.select(mode);
        update();
    }

    private void camera(boolean usb) {
        if (session.running() && session.usb() == usb) session.off();
        else if (usb) session.phone(connectPhone);
        else session.camera();
        displayed = null;
        noticeUntil = 0;
        update();
    }

    // 显式启动 USB 只建立通道，仍需用户在手机端开启前摄。
    // Explicit USB launch connects the cable only. Camera access requires a tap on the phone.
    void connectUsb() {
        if (!session.running()) camera(true);
    }

    private void demo() {
        if (session.state() == State.DEMO) session.off();
        else session.demo();
        noticeUntil = 0;
        update();
    }

    private void mirror() {
        boolean on = !mirror.isSelected();
        mirror.setSelected(on);
        mirror.setText(on ? "镜像开启" : "镜像关闭");
        session.mirror(on);
    }

    private void calibrate() {
        boolean success = session.calibrate(now());
        calibration.setText(success ? "已校准，本次连接有效" : "请正对镜头，睁眼闭嘴后重试");
        calibration.setForeground(success ? BLUE : ALERT);
        noticeUntil = now()+3200;
    }

    private void update() { update(now()); }

    private void report() {
        var test = session.result();
        if (test == null) return;
        var text = new JTextArea(test.details());
        text.setFont(new Font(Font.MONOSPACED,Font.PLAIN,13));
        text.setEditable(false);
        text.setBorder(BorderFactory.createEmptyBorder(12,14,12,14));
        JOptionPane.showMessageDialog(this,new JScrollPane(text),"跟随测试 · 仅本次直播有效",JOptionPane.PLAIN_MESSAGE);
    }

    void update(long time) {
        session.tick(time);
        var result = session.result();
        report.setVisible(result != null);
        if (result != null && !result.brief().equals(report.getToolTipText())) report.setToolTipText(result.brief());
        viewport.showLive(session.seconds());
        var s = session.state();
        if (displayed != s) {
            displayed = s;
            boolean rehearsal = s == State.DEMO;
            Color color = s.terminal() ? ALERT : s == State.TRACKING ? new Color(0x88e3c6) : BLUE;
            state.setText(s.label);
            state.setForeground(color);
            detail.setText(s.tip);
            boolean android = session.usb();
            boolean active = session.running();
            source.setText("●  " + (rehearsal ? "模拟输入" : android && active ? "安卓 USB" : s == State.STARTING || s == State.REQUESTING ?
                    s.label : session.running() ? "摄像头开启" : "本地预览"));
            source.setForeground(rehearsal ? new Color(0xffcf8a) : color);
            camera.setSelected(active && !android);
            camera.setText(camera.isSelected() ? "关闭相机" : !android && s.terminal() ? "重连相机" : "Mac 相机");
            phone.setSelected(active && android);
            phone.setText(phone.isSelected() ? "断开 USB" : android && s.terminal() ? "重连 USB" : "安卓 USB");
            demo.setSelected(rehearsal);
            demo.setText(rehearsal ? "结束试演" : "模拟试演");
            demo.glyph = rehearsal ? Icon.PAUSE : Icon.PLAY;
            center.setEnabled(s == State.TRACKING);
        }
        if (time >= noticeUntil) {
            calibration.setForeground(DIM);
            calibration.setText("正对镜头，睁眼并自然闭嘴");
        }
        gaze.setText(s == State.TRACKING || s == State.DEMO ?
                session.hasGaze() ? "视线估计" : "瞳孔不可见，短暂保持后回中" : "等待输入");
        var playing = session.presets;
        modes.forEach((m,b) -> b.setSelected(playing.mode() == m));
        nowPlaying.setText(playing.current().label);
        progress.repaint();
        signal.repaint();
    }

    /** 监看的是控制器的实际输入权重，不展示摄像头画面。 / Show weighted rig inputs without a camera image. */
    private final class Signals extends JComponent {
        private final Channel[] channels = {HEAD_YAW,HEAD_PITCH,HEAD_ROLL,LOOK_X,LOOK_Y,
                BLINK_LEFT,BLINK_RIGHT,BROW_LEFT,BROW_RIGHT,JAW_OPEN};
        private final String[] names = {"转头","点头","偏头","视线水平","视线上下","左眼闭合","右眼闭合","左侧抬眉","右侧抬眉","张喙"};

        @Override protected void paintComponent(Graphics g) {
            var p = graphics(g);
            p.setFont(font(12,false));
            int x = 85, w = getWidth()-155;
            for (int i=0; i<channels.length; i++) {
                Channel c = channels[i];
                int y = Math.round((i+.5f)*getHeight()/channels.length);
                p.setColor(DIM);
                p.drawString(names[i],18,y+4);
                p.setColor(LINE);
                p.fillRoundRect(x,y-2,w,5,5,5);
                float v = session.value(c);
                int zero = c.min < 0 ? x+w/2 : x;
                int point = zero+Math.round(w*(c.min < 0 ? .5f : 1)*v/(v < 0 ? -c.min : c.max));
                p.setColor(BLUE);
                p.fillRoundRect(Math.min(zero,point),y-2,Math.abs(point-zero),5,5,5);
                p.fillOval(point-3,y-3,7,7);
                String text = i < 3 ? Math.round(v)+"°" : Math.round(v*100)+"%";
                p.setColor(INK);
                p.drawString(text,getWidth()-18-p.getFontMetrics().stringWidth(text),y+4);
            }
            p.dispose();
        }
    }
}
