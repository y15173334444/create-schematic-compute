package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.PoseLibrary.Entry;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Button;
import io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.Icon;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static io.github.y15173334444.create_schematic_compute.client.editor.StudioStyle.*;
import static javax.swing.Box.*;

/** 按姿势文件显示项目库，缩略图在首次可见时生成。 / Render thumbnails lazily for visible project files. */
final class PoseShelf extends JPanel {
    private final DragonViewport viewport;
    private final Consumer<Entry> select;
    private final Box rows = createVerticalBox();
    private final JLabel count = label("",13,MUTED,false);
    private final Button rename, delete, warnings;
    private final Map<Path,Tile> tiles = new LinkedHashMap<>();
    private final Box modes = createVerticalBox(), poseActions = createVerticalBox();
    private final Button append, insert;
    private final JLabel help = label("",12,DIM,false);
    private boolean timeline, compact;

    PoseShelf(DragonViewport viewport, Consumer<Entry> select, Runnable create, Runnable reload,
              Runnable folder, Runnable editName, Runnable remove, Runnable showWarnings) {
        super(new BorderLayout());
        this.viewport = viewport;
        this.select = select;
        setPreferredSize(new Dimension(LEFT,0));
        setBackground(PANEL);
        var title = row();
        title.setBorder(BorderFactory.createEmptyBorder(12,18,10,11));
        title.add(label("姿势库",16,INK,true));
        title.add(createHorizontalStrut(9));
        title.add(count);
        title.add(createHorizontalGlue());
        title.add(icon(Icon.REFRESH,"从项目重新加载姿势",reload));
        title.add(icon(Icon.FOLDER,"打开项目姿势目录",folder));
        var top = createVerticalBox();
        title.setAlignmentX(.5f);
        top.add(title);
        var steps = row();
        steps.setAlignmentX(.5f);
        append = new Button("追加到末尾",null,"点姿势追加到末尾，间隔 12 帧",98,29,() -> insertion(false));
        insert = new Button("插入此帧",null,"点姿势插入播放头位置，已有键时确认替换",98,29,() -> insertion(true));
        append.setName("append");
        insert.setName("insert");
        steps.add(append);
        steps.add(createHorizontalStrut(5));
        steps.add(insert);
        modes.add(steps);
        help.setAlignmentX(.5f);
        help.setBorder(BorderFactory.createEmptyBorder(9,0,13,0));
        modes.add(help);
        modes.setAlignmentX(.5f);
        top.add(modes);
        add(top,BorderLayout.NORTH);
        rows.setBorder(BorderFactory.createEmptyBorder(0,10,0,10));
        add(scroll(rows));
        var actions = createVerticalBox();
        actions.setBorder(BorderFactory.createEmptyBorder(12,14,13,14));
        warnings = new Button("",null,"查看无法加载的文件",LEFT-28,32,showWarnings);
        warnings.setForeground(ALERT);
        warnings.setAlignmentX(.5f);
        actions.add(warnings);
        var manage = row();
        manage.setAlignmentX(.5f);
        rename = new Button("改名",Icon.EDIT,"修改当前姿势名称",82,30,editName);
        delete = new Button("删除",Icon.TRASH,"删除当前姿势文件",82,30,remove);
        rename.setForeground(DIM);
        delete.setForeground(DIM);
        manage.add(rename);
        manage.add(createHorizontalGlue());
        manage.add(delete);
        poseActions.add(manage);
        poseActions.add(createVerticalStrut(10));
        var newPose = new Button("新建姿势",Icon.PLUS,"从日常待机开始",LEFT-28,37,create).solid();
        newPose.setForeground(BLUE);
        newPose.setAlignmentX(.5f);
        newPose.setName("new");
        poseActions.add(newPose);
        poseActions.setAlignmentX(.5f);
        actions.add(poseActions);
        add(actions,BorderLayout.SOUTH);
        timeline(false);
    }

    void timeline(boolean active) {
        timeline = active;
        modes.setVisible(active);
        poseActions.setVisible(!active);
        insertion(false);
        revalidate();
    }

    @Override public void doLayout() {
        // 小窗仍能直接取用四个示例。 / Keep the four examples accessible in a short window.
        boolean small = timeline && getHeight() < 510;
        if (compact != small) {
            compact = small;
            tiles.values().forEach(Tile::sizeForPanel);
        }
        super.doLayout();
    }

    boolean inserting() { return insert.isSelected(); }

    void insertion(boolean on) {
        insert.setSelected(on);
        append.setSelected(!on);
        help.setText(on ? "点击下方姿势，插到播放头位置" : "点击下方姿势，间隔 12 帧追加");
    }

    void load(List<Entry> entries, int skipped) {
        count.setText(String.valueOf(entries.size()));
        tiles.clear();
        rows.removeAll();
        warnings.setVisible(skipped > 0);
        warnings.setText("跳过 " + skipped + " 个文件，查看原因");
        if (entries.isEmpty()) {
            var empty = label("可在姿势页新建姿势",13,DIM,false);
            empty.setAlignmentX(.5f);
            rows.add(empty);
        }
        for (var entry : entries) {
            var tile = new Tile(entry);
            tiles.put(entry.file(),tile);
            rows.add(tile);
            rows.add(createVerticalStrut(8));
        }
        revalidate();
        repaint();
    }

    void highlight(Entry entry) {
        rename.setEnabled(entry != null);
        delete.setEnabled(entry != null);
        tiles.forEach((file,tile) -> {
            boolean selected = entry != null && file.equals(entry.file());
            tile.setSelected(selected);
            if (selected) SwingUtilities.invokeLater(() -> tile.scrollRectToVisible(new Rectangle(tile.getSize())));
        });
    }

    private final class Tile extends JButton {
        final Entry item;
        BufferedImage thumbnail;
        Tile(Entry entry) {
            item = entry;
            setName("pose." + item.name());
            getAccessibleContext().setAccessibleName(item.name());
            setToolTipText(item.file().getFileName().toString());
            sizeForPanel();
            setOpaque(false);
            setFocusable(false);
            setRolloverEnabled(true);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> select.accept(entry));
        }

        void sizeForPanel() {
            int h = compact ? 60 : 82;
            setMaximumSize(new Dimension(Integer.MAX_VALUE,h));
            setPreferredSize(new Dimension(0,h));
            setMinimumSize(new Dimension(0,h));
        }

        protected void paintComponent(Graphics g) {
            if (thumbnail == null) thumbnail = viewport.thumbnail(item.clip(),item.frame(),item.pose(),148,120);
            var p = graphics(g);
            p.setColor(isSelected() || getModel().isPressed() ? SELECT : getModel().isRollover() ? HOVER : CARD);
            var rect = new RoundRectangle2D.Float(1,1,getWidth()-2,getHeight()-2,16,16);
            p.fill(rect);
            if (isSelected()) {
                p.setColor(BLUE);
                p.setStroke(new BasicStroke(1.3f));
                p.draw(rect);
            }
            Shape clip = p.getClip();
            int w = compact ? 56 : 74, h = compact ? 44 : 60, top = (getHeight()-h)/2;
            p.clip(new RoundRectangle2D.Float(11,top,w,h,10,10));
            p.drawImage(thumbnail,11,top,w,h,null);
            p.setClip(clip);
            p.setFont(font(14,true));
            p.setColor(isSelected() ? BLUE : INK);
            fitText(p,item.name(),getHeight()/2-7);
            p.setFont(font(11,false));
            p.setColor(DIM);
            fitText(p,PlaybackPanel.title(item.clip()) + "  ·  " + item.frame() + " 帧",getHeight()/2+15);
            if (timeline && getModel().isRollover()) {
                p.setColor(DEEP);
                p.fillOval(w-16,h+top-27,22,22);
                Icon.PLUS.draw(p,w-13,h+top-24,16,BLUE);
            }
            p.dispose();
        }

        private void fitText(Graphics2D g, String text, int baseline) {
            String visible = text;
            int x = compact ? 78 : 96;
            while (visible.length() > 1 && g.getFontMetrics().stringWidth(visible) > getWidth()-x-10) {
                text = text.substring(0,text.offsetByCodePoints(text.length(),-1));
                visible = text + "…";
            }
            g.drawString(visible,x,baseline);
        }
    }
}
