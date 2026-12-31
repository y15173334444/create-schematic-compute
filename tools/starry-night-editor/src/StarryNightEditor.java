package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.DragonViewport.View;
import io.github.y15173334444.create_schematic_compute.client.editor.PoseLibrary.Entry;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Button;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Icon;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.*;
import static javax.swing.Box.*;

/** 洛星遥独立姿势编辑器，所有 UI 和采样共用一个事件线程。
 *  Desktop pose editor. All UI and sampler access stays on the event dispatch thread. */
public final class StarryNightEditor extends JFrame {
    private static final String TITLE = "洛星遥  ·  StarryNight 动作编辑器 v35";
    private final Path directory;
    private final PoseLibrary library;
    private final PoseSession session;
    private final DragonViewport viewport;
    private final ControlPanel controls;
    private final PlaybackPanel playback;
    private final PoseShelf shelf;
    private final MotionSession motion = new MotionSession();
    private final MotionDocuments documents;
    private final TimelinePanel timeline;
    private final TweenInspector tween;
    private final TimingPanel timing;
    private final JPanel inspectorTabs = row();
    private final Button poseTab = new Button("关键帧控制",null,"调整姿势或查看补间端点",132,30,() -> timingMode(false));
    private final Button timingTab = new Button("分部位时序",Icon.SLIDERS,"调整本段各部位的开始和到位时间",
            142,30,() -> timingMode(true));
    private final JPanel inspector = new JPanel(new CardLayout());
    private final LivePanel live;
    private final JPanel pages = new JPanel(new CardLayout()), editTools = row();
    private final Button liveTab = new Button("直播",Icon.EYE,"本机摄像头与翼尾预设",72,32,this::goLive);
    private final Button posesTab = new Button("姿势",Icon.SLIDERS,"编辑单个姿势",75,32,() -> mode(false));
    private final Button motionTab = new Button("时间轴",Icon.LIST,"编排完整动作",89,32,() -> mode(true));
    private final Button saveButton = new Button("保存姿势",Icon.SAVE,"保存当前文档  ⌘S",112,34,() -> save(false)).primary();
    private boolean composing;
    private final JLabel title = label("",14,INK,true);
    private final JLabel status = label("",12,MUTED,false);
    private final Button undo = icon(Icon.UNDO,"撤销  ⌘Z",() -> history(false));
    private final Button redo = icon(Icon.REDO,"重做  ⇧⌘Z",() -> history(true));
    private final Button compare = new Button("对比原动作",Icon.EYE,"切换原动作与手调姿势",111,31,this::compare).solid();
    private final EnumMap<View,Button> views = new EnumMap<>(View.class);
    private View camera = View.BODY;

    public static void main(String[] args) {
        System.setProperty("apple.awt.application.name",TITLE);
        System.setProperty("apple.awt.application.appearance","NSAppearanceNameDarkAqua");
        SwingUtilities.invokeLater(() -> {
            try {
                theme();
                Path project = project();
                if (project == null) return;
                var art = project.resolve("assets-src/starry_night");
                var window = new StarryNightEditor(art.resolve("poses"),art.resolve("motions"));
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
                    Desktop.getDesktop().setQuitHandler((event,response) -> {
                        if (window.mayClose()) response.performQuit(); else response.cancelQuit();
                    });
                }
                if (args.length == 1 && args[0].equals("--live")) window.goLive();
                if (args.length == 1 && args[0].equals("--live-usb")) {
                    window.goLive();
                    window.live.connectUsb();
                }
                window.setVisible(true);
            } catch (Exception ex) {
                ex.printStackTrace();
                JOptionPane.showMessageDialog(null,"无法打开编辑器\n" + ex.getMessage(),TITLE,JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    static void theme() {
        UIManager.put("PopupMenu.background",PANEL);
        UIManager.put("MenuItem.background",PANEL);
        UIManager.put("MenuItem.foreground",INK);
        UIManager.put("MenuItem.selectionBackground",HOVER);
        UIManager.put("MenuItem.selectionForeground",BLUE);
        UIManager.put("OptionPane.okButtonText","确定");
        UIManager.put("OptionPane.cancelButtonText","取消");
        UIManager.put("ToolTip.font",font(13,false));
    }

    private static Path project() throws IOException {
        Path root = Path.of(System.getProperty("starrynight.project",".")).toAbsolutePath().normalize();
        if (!Files.isRegularFile(root.resolve("assets-src/starry_night/LICENSE"))) {
            var chooser = new JFileChooser();
            chooser.setDialogTitle("选择包含 assets-src 的项目根目录");
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return null;
            root = chooser.getSelectedFile().toPath();
            if (!Files.isRegularFile(root.resolve("assets-src/starry_night/LICENSE")))
                throw new IOException("项目内找不到 assets-src/starry_night/LICENSE");
        }
        return root;
    }

    static InputStream resource(String name) throws IOException {
        var in = StarryNightEditor.class.getResourceAsStream("/" + name);
        if (in == null) throw new IOException("缺少模型资源 " + name);
        return in;
    }

    StarryNightEditor(Path directory) throws IOException {
        this(directory,directory.resolve("motions"),false);
    }

    StarryNightEditor(Path directory, Path motions) throws IOException {
        this(directory,motions,true);
    }

    private StarryNightEditor(Path directory, Path motions, boolean startTimeline) throws IOException {
        this(directory,motions,startTimeline,CameraFeed::start,AndroidFeed::new);
    }

    StarryNightEditor(Path directory, Path motions, boolean startTimeline,
                      java.util.function.Supplier<LiveSession.Input> start,
                      java.util.function.Supplier<LiveSession.Input> phone) throws IOException {
        super(TITLE);
        this.directory = directory;
        StarryNightSampler sampler;
        try (var model = resource("starry_night.bin"); var texture = resource("starry_night.png")) {
            sampler = new StarryNightSampler(model);
            var atlas = ImageIO.read(texture);
            viewport = new DragonViewport(sampler,atlas);
            live = new LivePanel(sampler,atlas,start,phone);
        }
        library = new PoseLibrary(directory,sampler);
        session = new PoseSession(sampler);
        playback = new PlaybackPanel(sampler,session,this::refresh,this::chooseCamera);
        timeline = new TimelinePanel(motion,this::refresh);
        tween = new TweenInspector(timeline,viewport);
        timing = new TimingPanel(motion,timeline,this::refresh);
        documents = new MotionDocuments(this,motions,sampler,motion,timeline,this::motionOpened,this::refresh);
        controls = new ControlPanel(session,this::pause,() -> {
            compare.setSelected(false);
            refresh();
        });
        shelf = new PoseShelf(viewport,this::pick,() -> switchTo(null),this::reload,this::folder,
                this::rename,this::delete,() -> message(String.join("\n",library.warnings()),"无法加载的姿势"));
        var root = new JPanel(new BorderLayout(1,1));
        root.setBackground(BG);
        pages.add(root,"edit");
        pages.add(live,"live");
        setLayout(new BorderLayout(0,1));
        getContentPane().setBackground(BG);
        add(header(),BorderLayout.NORTH);
        add(pages);
        root.add(shelf,BorderLayout.WEST);
        inspector.add(controls,"controls");
        inspector.add(tween,"tween");
        inspector.add(timing,"timing");
        var right = new JPanel(new BorderLayout());
        right.setBackground(PANEL);
        poseTab.setName("inspector.pose");
        timingTab.setName("inspector.timing");
        inspectorTabs.setBorder(BorderFactory.createEmptyBorder(9,14,6,14));
        inspectorTabs.add(poseTab);
        inspectorTabs.add(createHorizontalStrut(6));
        inspectorTabs.add(timingTab);
        right.add(inspectorTabs,BorderLayout.NORTH);
        right.add(inspector);
        root.add(right,BorderLayout.EAST);
        root.add(timeline,BorderLayout.SOUTH);
        var center = new JPanel(new BorderLayout(0,1));
        center.setBackground(BG);
        center.add(scene());
        center.add(playback,BorderLayout.SOUTH);
        root.add(center);
        var entries = load();
        documents.initial();
        timingTab.setSelected(motion.sequence().hasTiming());
        session.open(entries.isEmpty() ? null : entries.getFirst());
        mode(startTimeline);
        shortcuts();
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) { if (mayClose()) dispose(); }
            public void windowClosed(WindowEvent e) { live.leave(); pause(); }
        });
        var area = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setMinimumSize(new Dimension(Math.min(area.width,1080),Math.min(area.height,670)));
        setSize(Math.min(area.width,1380),Math.min(area.height,890));
        setLocationRelativeTo(null);
    }

    private JPanel header() {
        var header = row();
        header.setBackground(HEADER);
        header.setOpaque(true);
        header.setBorder(BorderFactory.createEmptyBorder(12,18,12,18));
        var brand = row();
        brand.add(fixed(new JComponent() {
            protected void paintComponent(Graphics g) { Icon.WING.draw((Graphics2D)g,0,0,28,BLUE); }
        },32,28));
        brand.add(createHorizontalStrut(6));
        brand.add(label("洛星遥",17,INK,true));
        brand.add(createHorizontalStrut(9));
        brand.add(label("动作编辑器",13,DIM,false));
        brand.add(createHorizontalStrut(8));
        brand.add(label("v35",11,BLUE,true));
        header.add(fixed(brand,212,34));
        posesTab.setName("tab.poses");
        motionTab.setName("tab.motion");
        header.add(posesTab);
        header.add(motionTab);
        liveTab.setName("tab.live");
        header.add(liveTab);
        header.add(createHorizontalStrut(8));
        header.add(editTools);
        editTools.add(documents.toolbar);
        title.setMinimumSize(new Dimension(40,28));
        editTools.add(title);
        editTools.add(createHorizontalStrut(8));
        editTools.add(status);
        editTools.add(createHorizontalGlue());
        undo.setName("undo");
        redo.setName("redo");
        editTools.add(undo);
        editTools.add(redo);
        editTools.add(createHorizontalStrut(10));
        var copy = new Button("另存为",null,"另存为  ⇧⌘S",76,34,() -> save(true)).solid();
        copy.setName("copy");
        editTools.add(copy);
        editTools.add(createHorizontalStrut(10));
        saveButton.setName("save");
        editTools.add(saveButton);
        return header;
    }

    private DragonViewport scene() {
        viewport.setLayout(new BorderLayout());
        viewport.setName("viewport");
        var strip = row();
        strip.setBorder(BorderFactory.createEmptyBorder(15,16,0,16));
        viewButton(strip,View.BODY,"全身");
        viewButton(strip,View.FACE,"头肩");
        viewButton(strip,View.FRONT,"正面");
        viewButton(strip,View.SIDE,"侧面");
        viewButton(strip,View.WIDE,"展翼");
        strip.add(createHorizontalStrut(5));
        strip.add(icon(Icon.FIT,"重置视角并适配当前姿势",viewport::fit));
        strip.add(createHorizontalGlue());
        compare.setName("compare");
        strip.add(compare);
        viewport.add(strip,BorderLayout.NORTH);
        var hint = new JLabel("拖动旋转      Shift + 拖动平移      滚轮缩放      双击适配",SwingConstants.CENTER) {
            protected void paintComponent(Graphics g) {
                var p = graphics(g);
                p.setPaint(new GradientPaint(0,0,new Color(0x00131c29,true),0,getHeight(),new Color(0xcd131c29,true)));
                p.fillRect(0,0,getWidth(),getHeight());
                p.dispose();
                super.paintComponent(g);
            }
        };
        hint.setForeground(INK);
        hint.setFont(font(12,false));
        hint.setBorder(BorderFactory.createEmptyBorder(18,0,13,0));
        viewport.add(hint,BorderLayout.SOUTH);
        return viewport;
    }

    private void viewButton(JPanel bar, View view, String name) {
        var button = new Button(name,null,name + "视角",50,31,() -> camera(view));
        button.setSelected(view == camera);
        button.setName("view." + view);
        views.put(view,button);
        bar.add(button);
    }

    private void camera(View view) {
        camera = view;
        viewport.view(view);
        viewport.fit();
        views.forEach((key,button) -> button.setSelected(key == view));
    }

    private void pause() {
        controls.finishDrag();
        timing.finishDrag();
        playback.pause();
        timeline.pause();
        timeline.release();
    }

    private void goLive() {
        if (liveTab.isSelected()) return;
        pause();
        liveTab.setSelected(true);
        motionTab.setSelected(false);
        posesTab.setSelected(false);
        editTools.setVisible(false);
        ((CardLayout)pages.getLayout()).show(pages,"live");
        live.enter();
    }

    // 两种文档分别保留历史和未保存修改，切页时只暂停播放。
    // Preserve both documents and histories independently. Switching modes only stops playback.
    private void mode(boolean editingMotion) {
        if (liveTab.isSelected()) {
            live.leave();
            liveTab.setSelected(false);
            editTools.setVisible(true);
            ((CardLayout)pages.getLayout()).show(pages,"edit");
        }
        pause();
        composing = editingMotion;
        posesTab.setSelected(!composing);
        motionTab.setSelected(composing);
        documents.toolbar.setVisible(composing);
        timeline.setVisible(composing);
        playback.setVisible(!composing);
        shelf.timeline(composing);
        shelf.highlight(composing ? null : session.source());
        controls.target(composing ? motion : session);
        saveButton.setText(composing ? "保存动作" : "保存姿势");
        inspectorTabs.setVisible(composing);
        compare.setSelected(false);
        refresh();
        chooseCamera();
        getContentPane().revalidate();
        getContentPane().repaint();
    }

    private static boolean wide(PoseSession.Frame frame) {
        return frame.clip().equals("entrance.full") || frame.pose().value(Channel.WING_LEFT) > .25f
                || frame.pose().value(Channel.WING_RIGHT) > .25f;
    }

    private void chooseCamera() {
        boolean wide = composing ? motion.keys().stream().anyMatch(k -> wide(k.frame())) : wide(session.current());
        if (wide) camera(View.WIDE);
        else if (camera == View.WIDE) camera(View.BODY);
    }

    private void timingMode(boolean on) {
        pause();
        timingTab.setSelected(on);
        refresh();
    }

    private void compare() {
        compare.setSelected(!compare.isSelected());
        refresh();
    }

    private void refresh() {
        boolean timed = composing && timingTab.isSelected();
        boolean editable = !composing || !timed && motion.selected() >= 0 && !timeline.playing();
        if (composing) {
            boolean custom = motion.sequence().hasTiming();
            if (!custom) compare.setSelected(false);
            compare.setEnabled(custom);
            compare.setText(compare.isSelected() ? "返回分部位" : "对比原节奏");
            compare.setToolTipText("临时让全身共用原补间，保留关键帧和时序设置");
            poseTab.setSelected(!timed);
            poseTab.setText(motion.selected() >= 0 && !timeline.playing() ? "关键帧控制" : "补间预览");
            if (motion.empty()) viewport.showPose("idle.daily",0,Pose.EMPTY);
            else {
                var sample = motion.sequence().sample(motion.cursor());
                viewport.showBlend(compare.isSelected() ? sample.original() : sample);
            }
            timeline.refresh();
            if (timed) timing.refresh(compare.isSelected());
            else if (!editable) tween.refresh(motion,timeline.playing());
        } else {
            compare.setEnabled(true);
            compare.setText(compare.isSelected() ? "返回手调" : "对比原动作");
            compare.setToolTipText("切换原动作与手调姿势");
            var current = session.current();
            viewport.showPose(current.clip(),current.index(),compare.isSelected() ? Pose.EMPTY : current.pose());
            playback.refresh();
        }
        if (editable) controls.refresh();
        ((CardLayout)inspector.getLayout()).show(inspector,timed ? "timing" : editable ? "controls" : "tween");
        undo.setEnabled(composing ? motion.canUndo() : session.canUndo());
        redo.setEnabled(composing ? motion.canRedo() : session.canRedo());
        var entry = session.source();
        title.setText(composing ? documents.title() : entry == null ? "未命名姿势" : entry.name());
        title.setToolTipText(composing ? documents.file() : (entry == null ? directory : entry.file()).toString());
        boolean dirty = composing ? motion.dirty() : session.dirty();
        boolean fresh = composing ? motion.source() == null : entry == null;
        status.setText(dirty ? "●  未保存" : fresh ? (composing ? "新动作" : "新姿势") : "已保存");
        status.setForeground(dirty ? new Color(0xf3c685) : MUTED);
        posesTab.setText(!composing || !session.dirty() ? "姿势" : "姿势 •");
        motionTab.setText(composing || !motion.dirty() ? "时间轴" : "时间轴 •");
    }

    private void motionOpened() {
        shelf.insertion(false);
        compare.setSelected(false);
        timingTab.setSelected(motion.sequence().hasTiming());
        refresh();
        chooseCamera();
    }

    private void pick(Entry entry) {
        if (!composing) { switchTo(entry); return; }
        pause();
        if (session.dirty() && session.source() != null && entry.file().equals(session.source().file())) {
            int choice = JOptionPane.showOptionDialog(this,"姿势「" + entry.name() + "」有未保存的修改。要用哪一版？",
                    "加入关键帧",JOptionPane.DEFAULT_OPTION,JOptionPane.PLAIN_MESSAGE,null,
                    new Object[]{"当前修改","库中版本","取消"},"当前修改");
            if (choice == 0) {
                var frame = session.current();
                entry = new Entry(entry.file(),entry.name(),frame.clip(),frame.index(),frame.pose());
            } else if (choice != 1) return;
        }
        boolean occupied = shelf.inserting() && motion.selected() >= 0;
        if (occupied) {
            String question = "第 " + motion.cursor() + " 帧已有「" + motion.key().name() + "」，替换为「" + entry.name() + "」？";
            if (JOptionPane.showOptionDialog(this,question,"替换关键帧",JOptionPane.DEFAULT_OPTION,
                    JOptionPane.PLAIN_MESSAGE,null,new Object[]{"取消","替换"},"取消") != 1) return;
            motion.substitute(entry);
        } else {
            try { motion.add(entry,shelf.inserting()); }
            catch (IllegalArgumentException ex) { message(ex.getMessage(),"无法加入姿势"); return; }
        }
        refresh();
        if (wide(motion.current()) && camera != View.WIDE) camera(View.WIDE);
    }

    private List<Entry> load() throws IOException {
        var entries = library.load();
        shelf.load(entries,library.warnings().size());
        return entries;
    }

    private void opened() {
        var entry = session.source();
        shelf.highlight(entry);
        compare.setSelected(false);
        refresh();
    }

    private void open(Entry entry) {
        session.open(entry);
        opened();
        chooseCamera();
    }

    private void switchTo(Entry entry) {
        if (entry != null && session.source() != null && entry.file().equals(session.source().file())) return;
        if (mayLeave()) open(entry);
    }

    private void reload() {
        if (composing) {
            pause();
            try { load(); }
            catch (IOException ex) { error(ex); }
            return;
        }
        if (!mayLeave()) return;
        try {
            var entries = load();
            var source = session.source();
            var selected = entries.stream().filter(e -> source != null && e.file().equals(source.file())).findFirst();
            open(selected.orElse(entries.isEmpty() ? null : entries.getFirst()));
        } catch (IOException ex) { error(ex); }
    }

    private void folder() {
        try { Desktop.getDesktop().open(directory.toFile()); }
        catch (IOException | UnsupportedOperationException ex) { message(directory.toString(),"项目姿势目录"); }
    }

    // 返回 false 时保留当前编辑状态，包括在改名框里取消保存的情况。
    // Keep the current edits on cancellation, even in a nested Save As dialog.
    private boolean mayClose() {
        if (liveTab.isSelected()) mode(composing);
        pause();
        if (composing) return documents.mayLeave() && mayLeave();
        return mayLeave() && documents.mayLeave();
    }

    private boolean mayLeave() {
        playback.pause();
        if (!session.dirty()) return true;
        int choice = JOptionPane.showOptionDialog(this,"姿势「" + (session.source() == null ? "未命名姿势" : session.source().name()) + "」的修改还没有保存。",
                "保存当前姿势？",JOptionPane.DEFAULT_OPTION,JOptionPane.WARNING_MESSAGE,null,
                new Object[]{"保存","放弃修改","取消"},"保存");
        return choice == 1 || choice == 0 && savePose(false);
    }

    private boolean save(boolean copy) {
        return composing ? documents.save(copy) : savePose(copy);
    }

    private boolean savePose(boolean copy) {
        playback.pause();
        var target = copy ? null : session.source();
        String name = target == null ? name(copy ? "另存姿势" : "保存姿势",
                session.source() == null ? "" : session.source().name() + " 副本") : target.name();
        if (name == null) return false;
        var frame = session.current();
        try {
            var saved = library.save(target,name,frame.clip(),frame.index(),frame.pose());
            session.saved(saved);
            afterWrite();
            return true;
        } catch (IOException ex) { error(ex); return false; }
    }

    private String name(String action, String initial) {
        return (String)JOptionPane.showInputDialog(this,"姿势名称",action,JOptionPane.PLAIN_MESSAGE,null,null,initial);
    }

    private void rename() {
        playback.pause();
        var entry = session.source();
        if (entry == null) return;
        var text = name("修改姿势名称",entry.name());
        if (text == null || text.equals(entry.name())) return;
        try {
            session.renamed(library.save(entry,text,entry.clip(),entry.frame(),entry.pose()));
            afterWrite();
        } catch (IOException ex) { error(ex); }
    }

    // 磁盘写入已经成功，刷新失败也要指向刚保存的文件。 / A failed rescan must not undo a completed save.
    private void afterWrite() {
        try { load(); }
        catch (IOException ex) { message("已保存，但刷新列表失败\n" + ex.getMessage(),"姿势库"); }
        if (composing) refresh(); else opened();
    }

    private void delete() {
        playback.pause();
        var entry = session.source();
        if (entry == null) return;
        String prompt = "从项目中删除「" + entry.name() + "」的姿势文件？" +
                (session.dirty() ? "\n未保存的调整也会丢失。" : "");
        if (JOptionPane.showOptionDialog(this,prompt,"删除姿势",JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE,null,new Object[]{"取消","删除"},"取消") != 1) return;
        try {
            library.delete(entry);
            open(null);
            load();
            shelf.highlight(null);
        } catch (IOException ex) { error(ex); }
    }

    private void message(String text, String caption) {
        JOptionPane.showMessageDialog(this,text,caption,JOptionPane.WARNING_MESSAGE);
    }

    private void error(IOException ex) { message(ex.getMessage(),"无法更新项目姿势库"); }

    private void history(boolean forward) {
        pause();
        if (composing) {
            if (forward) motion.redo(); else motion.undo();
            refresh();
            return;
        }
        String previous = session.current().clip();
        if (forward) session.redo(); else session.undo();
        compare.setSelected(false);
        refresh();
        if (!session.current().clip().equals(previous)) chooseCamera();
    }

    private void shortcuts() {
        for (var preset : LivePresets.Mode.values()) {
            getRootPane().registerKeyboardAction(e -> {
                if (liveTab.isSelected()) live.select(preset);
            },KeyStroke.getKeyStroke(KeyEvent.VK_0+ preset.ordinal(),0),JComponent.WHEN_IN_FOCUSED_WINDOW);
        }
        int cmd = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx(), shift = InputEvent.SHIFT_DOWN_MASK;
        key(KeyEvent.VK_SPACE,0,() -> { if (composing) timeline.toggle(); else playback.toggle(); });
        for (int direction : new int[]{-1,1}) {
            int code = direction < 0 ? KeyEvent.VK_LEFT : KeyEvent.VK_RIGHT;
            key(code,0,() -> { if (composing) timeline.step(direction); else playback.step(direction); });
            key(code,shift,() -> { if (composing) timeline.adjacent(direction); });
        }
        for (int code : new int[]{KeyEvent.VK_BACK_SPACE,KeyEvent.VK_DELETE})
            key(code,0,() -> { if (composing) timeline.removeKey(); });
        key(KeyEvent.VK_S,cmd,() -> save(false));
        key(KeyEvent.VK_S,cmd | shift,() -> save(true));
        key(KeyEvent.VK_N,cmd,() -> { if (composing) documents.create(); else switchTo(null); });
        key(KeyEvent.VK_Z,cmd,() -> history(false));
        key(KeyEvent.VK_Z,cmd | shift,() -> history(true));
    }

    private void key(int code, int modifiers, Runnable action) {
        getRootPane().registerKeyboardAction(e -> {
            if (liveTab.isSelected()) return;
            controls.finishDrag();
            timing.finishDrag();
            action.run();
        },KeyStroke.getKeyStroke(code,modifiers),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }
}
