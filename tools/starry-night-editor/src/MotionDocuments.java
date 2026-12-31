package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Button;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Icon;
import io.github.y15173334444.create_schematic_compute.client.editor.MotionLibrary.Entry;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import javax.swing.*;

import static io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.*;

/** 动作库操作始终作用于整份动作，和左侧的姿势列表分开。 / Whole-motion commands never write to the pose shelf. */
final class MotionDocuments {
    private final JFrame window;
    private final Path directory;
    private final MotionLibrary library;
    private final MotionSession session;
    private final TimelinePanel timeline;
    private final Runnable opened, changed;
    final JPanel toolbar = row();
    private final Button menu;

    MotionDocuments(JFrame window, Path directory, StarryNightSampler sampler, MotionSession session,
                    TimelinePanel timeline, Runnable opened, Runnable changed) throws IOException {
        this.window = window;
        this.directory = directory;
        this.library = new MotionLibrary(directory,sampler);
        this.session = session;
        this.timeline = timeline;
        this.opened = opened;
        this.changed = changed;
        menu = new Button("动作库",Icon.FOLDER,"打开、改名或删除项目动作",91,32,this::menu).solid();
        menu.setName("motions");
        toolbar.add(menu);
        toolbar.add(Box.createHorizontalStrut(4));
        var create = new Button("新建动作",Icon.PLUS,"新建动作  ⌘N",91,32,this::create);
        create.setForeground(DIM);
        create.setName("new.motion");
        toolbar.add(create);
        toolbar.add(Box.createHorizontalStrut(10));
    }

    void initial() throws IOException {
        var entries = scan();
        session.open(entries.stream().filter(e -> e.file().endsWith("gentle-response-timed.json")).findFirst()
                .or(() -> entries.stream().filter(e -> e.file().endsWith("gentle-response.json")).findFirst())
                .orElse(entries.isEmpty() ? null : entries.getFirst()));
    }

    private List<Entry> scan() throws IOException {
        var list = library.load();
        boolean skipped = !library.warnings().isEmpty();
        menu.setForeground(skipped ? ALERT : INK);
        menu.setText(skipped ? "动作库 !" : "动作库");
        return list;
    }

    String title() { return session.source() == null ? "未命名动作" : session.source().name(); }
    String file() { return (session.source() == null ? directory : session.source().file()).toString(); }

    private void open(Entry entry) {
        session.open(entry);
        timeline.fit();
        opened.run();
    }

    void create() { if (mayLeave()) open(null); }

    boolean mayLeave() {
        timeline.pause();
        timeline.release();
        if (!session.dirty()) return true;
        int choice = JOptionPane.showOptionDialog(window,"动作「" + title() + "」的修改还没有保存。",
                "保存当前动作？",JOptionPane.DEFAULT_OPTION,JOptionPane.WARNING_MESSAGE,null,
                new Object[]{"保存","放弃修改","取消"},"保存");
        return choice == 1 || choice == 0 && save(false);
    }

    private String prompt(String action, String initial) {
        return (String) JOptionPane.showInputDialog(window,"动作名称",action,
                JOptionPane.PLAIN_MESSAGE,null,null,initial);
    }

    boolean save(boolean copy) {
        timeline.pause();
        timeline.release();
        if (session.empty()) {
            message("点击姿势库中的姿势，加入关键帧后再保存。");
            return false;
        }
        Entry target = copy ? null : session.source();
        String name = target == null ? prompt(copy ? "另存动作" : "保存动作",
                session.source() == null ? "" : title() + " 副本") : target.name();
        if (name == null) return false;
        try {
            session.saved(library.save(target,name,session.sequence()));
            changed.run();
            return true;
        } catch (IOException ex) { message(ex.getMessage()); return false; }
    }

    private void rename() {
        Entry entry = session.source();
        String name = prompt("修改动作名称",title());
        if (name == null || name.equals(title())) return;
        try {
            session.renamed(library.save(entry,name,entry.sequence()));
            changed.run();
        } catch (IOException ex) { message(ex.getMessage()); }
    }

    private void delete() {
        String text = "从项目中删除动作「" + title() + "」？" + (session.dirty() ? "\n未保存的修改也会丢失。" : "");
        if (JOptionPane.showOptionDialog(window,text,"删除动作",JOptionPane.DEFAULT_OPTION,JOptionPane.WARNING_MESSAGE,
                null,new Object[]{"取消","删除"},"取消") != 1) return;
        try {
            library.delete(session.source());
            open(null);
        } catch (IOException ex) { message(ex.getMessage()); }
    }

    private void menu() {
        timeline.pause();
        var popup = new JPopupMenu();
        try {
            var entries = scan();
            for (Entry entry : entries) {
                String name = entry.name();
                if (name.codePointCount(0,name.length()) > 26) name = name.substring(0,name.offsetByCodePoints(0,25)) + "…";
                var item = item(popup,name + "     ·     " + entry.sequence().last() + " 帧",() -> {
                    // 保存提示可能改写刚才列出的文件，选择后重新读入。
                    // A save prompt may have changed the selected file since the menu opened.
                    if (!mayLeave()) return;
                    try {
                        var fresh = scan().stream().filter(e -> e.file().equals(entry.file())).findFirst();
                        if (fresh.isEmpty()) message("该动作已移走或无法读取，请重新打开动作库。");
                        else open(fresh.get());
                    } catch (IOException ex) { message(ex.getMessage()); }
                });
                item.setName("motion." + entry.name());
                item.setToolTipText(entry.file().getFileName().toString());
                if (session.source() != null && entry.file().equals(session.source().file())) item.setForeground(BLUE);
            }
            if (!library.warnings().isEmpty())
                item(popup,"查看无法加载的文件",() -> message(String.join("\n",library.warnings()))).setForeground(ALERT);
            if (popup.getComponentCount() > 0) popup.addSeparator();
        } catch (IOException ex) { message(ex.getMessage()); }
        item(popup,"新建动作",this::create);
        item(popup,"修改动作名称",this::rename).setEnabled(session.source()!=null);
        item(popup,"删除当前动作",this::delete).setEnabled(session.source()!=null);
        item(popup,"打开动作目录",() -> {
            try { Desktop.getDesktop().open(directory.toFile()); }
            catch (IOException | UnsupportedOperationException ex) { message(directory.toString()); }
        });
        popup.show(menu,0,menu.getHeight()+4);
    }

    private static JMenuItem item(JPopupMenu popup,String text,Runnable action) {
        var item = new JMenuItem();
        item.putClientProperty("html.disable",Boolean.TRUE);
        item.setText(text);
        item.setFont(font(14,false));
        item.setBorder(BorderFactory.createEmptyBorder(6,14,6,14));
        item.addActionListener(e -> action.run());
        popup.add(item);
        return item;
    }

    private void message(String text) {
        JOptionPane.showMessageDialog(window,text,"项目动作库",JOptionPane.WARNING_MESSAGE);
    }
}
