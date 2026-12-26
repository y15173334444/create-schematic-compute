package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.FormulaSuggestPopup;
import io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerButton;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * 单块 AR 面板的瞬时界面。节点只按当前作用域的 id 引用，字段只在只读控件上回显。
 * A panel's transient UI. Node references are scoped IDs and drafts only reach read-only controls.
 */
public final class ArGraphPresentation {
    static final int MAX_BYTES = 21 * 1024;
    private static final int MAX_NODES = 1024;
    private final Map<Integer, SpectatorEditState> drafts = new HashMap<>();

    public static CompoundTag capture(GraphEditor ed) {
        var tag = new CompoundTag();
        tag.putInt("owner", ed.ownerNodeId());
        tag.putBoolean("grid", ed.gridSnapEnabled);
        tag.putBoolean("bottom", ed.renderer.toolbarAtBottom());
        ed.sidebar.capturePanel(tag, false);
        if (ed.selectedNode != null) tag.putInt("primary", ed.selectedNode.id);
        if (ed.draggingWire) {
            tag.putInt("wire", ed.wireFromNode);
            tag.putInt("pin", ed.wireFromPin);
            tag.putFloat("endX", ed.wireEndX);
            tag.putFloat("endY", ed.wireEndY);
        }
        if (ed.boxSelecting) {
            tag.putFloat("left", ed.boxSX);
            tag.putFloat("top", ed.boxSY);
            tag.putFloat("right", ed.boxEX);
            tag.putFloat("bottomY", ed.boxEY);
        }
        if (ed.showMenu || ed.sidebar.isNodesOpen()) {
            var menu = new CompoundTag();
            ed.renderer.addMenu.capturePanel(menu);
            if (ed.showMenu) {
                menu.putFloat("x", ed.menuX);
                menu.putFloat("y", ed.menuY);
            }
            tag.put("menu", menu);
        }
        ed.nodeLibDrag.capturePanel(tag);
        ed.viewBookmarks.capturePanel(tag);
        capturePopups(ed, tag);
        captureFields(ed, tag);
        captureGeometry(ed, tag);
        return bounded(tag);
    }

    // 布局模式仅显示侧栏，不发送被遮住的图编辑草稿。
    // Only the sidebar survives in layout mode. Omit drafts from the hidden graph.
    public static CompoundTag captureDisplay(GraphEditor ed) {
        var tag = new CompoundTag();
        tag.putInt("owner", ed.ownerNodeId());
        ed.sidebar.capturePanel(tag, true);
        return bounded(tag);
    }

    public void applyDisplay(CompoundTag tag, GraphEditor ed) {
        if (ed.spectatorView() && ed.ownerNodeId() == tag.getInt("owner")) ed.sidebar.applyPanel(tag);
    }

    private static CompoundTag bounded(CompoundTag tag) {
        if (encodedSize(tag) <= MAX_BYTES) return tag;
        // 以后新增的面板即使单独超限，也不妨碍本地绘制图与工具栏。
        // A future oversized section must still leave the graph and toolbar drawable.
        var fallback = new CompoundTag();
        fallback.putInt("owner", tag.getInt("owner"));
        if (tag.contains("grid")) fallback.putBoolean("grid", tag.getBoolean("grid"));
        if (tag.contains("bottom")) fallback.putBoolean("bottom", tag.getBoolean("bottom"));
        return fallback;
    }

    private static void capturePopups(GraphEditor ed, CompoundTag tag) {
        long now = System.currentTimeMillis();
        if (ed.cycleWarning != null) tag.putString("warning", limit(ed.cycleWarning, 160));
        if (ed.saveFeedbackUntil > now) tag.putBoolean("saved", true);
        if (ed.popups.importFeedbackUntil > now) tag.putString("feedback", limit(ed.saveFeedbackText, 160));
        if (ed.popups.editingCommentColorNode != null) tag.putInt("colors", ed.popups.editingCommentColorNode.id);
        if (ed.colorPicker.isVisible()) tag.put("picker", ed.colorPicker.capturePanel());
        // 只分享已弹出的九个槽的物品类型，不发物品组件、背包或隐藏物品。
        // Send item types of the visible nine slots only, excluding components and the rest of the inventory.
        if (ed.popups.hotbarNode != null && Minecraft.getInstance().player != null) {
            tag.putInt("hotbar", ed.popups.hotbarNode.id);
            var slots = new ListTag();
            var items = Minecraft.getInstance().player.getInventory().items;
            for (int i = 0; i < 9; i++)
                slots.add(StringTag.valueOf(limit(BuiltInRegistries.ITEM.getKey(items.get(i).getItem()).toString(), 128)));
            tag.put("slots", slots);
        }
    }

    private static void captureFields(GraphEditor ed, CompoundTag tag) {
        var extras = new ListTag();
        long now = System.currentTimeMillis();
        for (var entry : ed.nodeEditStatesById.entrySet()) {
            int id = entry.getKey();
            var state = entry.getValue();
            if (!ed.expandedNodeIds.contains(id)) continue;
            for (int i = 0; i < state.fields.size(); i++) {
                var box = state.fields.get(i);
                if (!box.isFocused()) continue;
                var draft = field(box, 2048);
                draft.putInt("node", id);
                draft.putInt("field", i);
                GraphNode node = ed.getGraph().findNode(id);
                if (node == null) continue;
                draft.putString("type", node.type.id);
                // 长公式/注释逐字走图操作。相同长正文不再传，保留全长脚本中的选区与光标。
                // Long formulas and comments travel in graph ops. Keep the caret in the full text.
                if (box instanceof MultiLineEditBox text && box.getValue().length() > 2048
                    && box.getValue().equals(node.type == NodeType.FORMULA ? node.formula : node.displayText)) {
                    draft.remove("text");
                    draft.putInt("caret", box.getCursorPosition());
                    draft.putInt("anchor", text.getSelectionAnchor());
                }
                tag.put("draft", draft);
                break;
            }
            if (extras.size() >= 24) continue;
            var extra = new CompoundTag();
            if (state.customScroll > 0) extra.putInt("scroll", state.customScroll);
            if (state.listeningForKey) extra.putBoolean("binding", true);
            if (state.freqSlotSelected >= 0) extra.putInt("slot", state.freqSlotSelected);
            if (state.pendingSetModeExpireMs > now) extra.putInt("set", state.pendingSetMode);
            if (state.pendingOutModeExpireMs > now) extra.putInt("out", state.pendingOutMode);
            if (!extra.isEmpty()) {
                extra.putInt("node", id);
                extras.add(extra);
            }
        }
        if (!extras.isEmpty()) tag.put("controls", extras);
    }

    static CompoundTag field(EditBox box, int max) {
        var t = new CompoundTag();
        String text = box.getValue();
        int caret = box.getCursorPosition();
        int start = Math.clamp(caret - max / 2, 0, Math.max(0, text.length() - max));
        if (start > 0 && Character.isLowSurrogate(text.charAt(start))) start--;
        t.putString("text", limit(text.substring(start), max));
        t.putBoolean("focus", box.isFocused());
        t.putInt("caret", caret - start);
        if (box instanceof MultiLineEditBox multi) {
            t.putInt("anchor", multi.getSelectionAnchor() - start);
            var popup = multi.getSuggestPopup();
            if (popup.isVisible()) {
                // 提示只传显示名和签名，不传插入动作。 / Suggestions carry labels only, no insertion action.
                var items = new ListTag();
                for (var item : popup.getCandidates()) {
                    if (items.size() == 8) break;
                    var row = new CompoundTag();
                    row.putString("name", limit(item.name(), 48));
                    if (item.signature() != null) row.putString("signature", limit(item.signature(), 64));
                    items.add(row);
                }
                t.put("suggestions", items);
                t.putInt("index", popup.getSelectedIndex());
            }
        } else {
            String selection = box.getHighlighted();
            int anchor = text.startsWith(selection, caret) ? caret + selection.length() : caret - selection.length();
            t.putInt("anchor", anchor - start);
        }
        return t;
    }

    static void reflect(EditBox box, CompoundTag t, int max) {
        if (t.contains("text", Tag.TAG_STRING)) {
            String value = limit(t.getString("text"), max);
            if (!value.equals(box.getValue())) box.setValue(value);
        }
        int n = box.getValue().length();
        int caret = Math.clamp(t.getInt("caret"), 0, n);
        box.setCursorPosition(caret);
        box.setHighlightPos(t.contains("anchor") ? Math.clamp(t.getInt("anchor"), 0, n) : caret);
        boolean focus = t.getBoolean("focus");
        if (focus != box.isFocused()) box.setFocused(focus);
        if (box instanceof MultiLineEditBox multi) {
            var popup = multi.getSuggestPopup();
            var rows = t.getList("suggestions", Tag.TAG_COMPOUND);
            var items = new ArrayList<FormulaSuggestPopup.Candidate>();
            for (int i = 0; focus && i < Math.min(8, rows.size()); i++) {
                var row = rows.getCompound(i);
                items.add(new FormulaSuggestPopup.Candidate(limit(row.getString("name"), 48),
                    limit(row.getString("signature"), 64), ""));
            }
            if (items.isEmpty()) popup.close();
            else {
                popup.open(0, 0, items);
                for (int i = 0; i < Math.min(items.size() - 1, t.getInt("index")); i++) popup.moveDown();
            }
        }
    }

    static String limit(String value, int max) {
        if (value.length() <= max) return value;
        int end = Character.isHighSurrogate(value.charAt(max - 1)) ? max - 1 : max;
        return value.substring(0, end);
    }

    static float coord(float value) {
        return Float.isFinite(value) ? Math.clamp(value, -1_000_000f, 1_000_000f) : 0;
    }

    // 算实际 NBT 长度，为多选拖动分配剩余空间。避免把字符数当字节数。
    // Count encoded NBT, including modified UTF-8, before allocating space to a large selection.
    static int encodedSize(CompoundTag tag) {
        try (var stream = new DataOutputStream(OutputStream.nullOutputStream())) {
            tag.write(stream);
            return 3 + stream.size();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static void captureGeometry(GraphEditor ed, CompoundTag tag) {
        var entries = ed.buildCurrentDragEntries();
        if (entries != null && ed.resizingComment != null) {
            tag.putInt("resize", ed.resizingComment.id);
            tag.putFloat("width", ed.resizingComment.commentWidth);
            tag.putFloat("height", ed.resizingComment.commentHeight);
            entries = null;
        }
        var scroll = ed.getGraph().nodes.stream().filter(n -> n.type == NodeType.COMMENT && n.commentScrollOff > 0)
            .limit(32).flatMapToInt(n -> java.util.stream.IntStream.of(n.id, n.commentScrollOff)).toArray();
        if (scroll.length > 0) tag.putIntArray("notes", scroll);
        int bytes = encodedSize(tag);
        if (bytes > MAX_BYTES) {
            // 极端长的文件列表/控制台与大段草稿同时出现时，优先保留输入。
            // Keep the current draft ahead of extremely long file or terminal listings.
            tag.remove("rows");
            bytes = encodedSize(tag);
        }
        if (bytes > MAX_BYTES) {
            tag.remove("controls");
            tag.remove("slots");
            tag.remove("draft");
            bytes = encodedSize(tag);
        }
        int words = Math.max(0, (MAX_BYTES - bytes - 64) / 4);
        if (entries != null) {
            int count = Math.min(words / 4, Math.min(entries.size(), MAX_NODES));
            int[] positions = new int[count * 4];
            for (int i = 0; i < count; i++) {
                var entry = entries.get(i);
                var node = ed.getGraph().findNode(entry.nodeId());
                positions[4 * i] = entry.nodeId();
                positions[4 * i + 1] = Float.floatToIntBits(entry.x());
                positions[4 * i + 2] = Float.floatToIntBits(entry.y());
                positions[4 * i + 3] = node == null ? 0 : node.sortB;
            }
            tag.putIntArray("moves", positions);
            words -= positions.length;
            if (ed.multiDragging) {
                tag.putBoolean("multi", true);
                return;
            }
        }
        if (!ed.selectedNodes.isEmpty()) tag.putIntArray("selection", ed.selectedNodes.stream()
            .limit(Math.min(words, MAX_NODES)).mapToInt(n -> n.id).toArray());
    }

    public void apply(CompoundTag tag, GraphEditor ed) {
        if (!ed.spectatorView() || ed.ownerNodeId() != tag.getInt("owner")) return;
        var graph = ed.getGraph();
        ed.gridSnapEnabled = tag.getBoolean("grid");
        ed.renderer.panelToolbarBottom = tag.getBoolean("bottom");
        ed.selectedNode = node(graph, tag, "primary");
        ed.selectedNodes.clear();
        int[] selected = tag.getIntArray("selection");
        for (int i = 0; i < Math.min(MAX_NODES, selected.length); i++) select(ed, graph, selected[i]);
        if (tag.getBoolean("multi")) {
            int[] moves = tag.getIntArray("moves");
            for (int i = 0; i + 3 < Math.min(MAX_NODES * 4, moves.length); i += 4) select(ed, graph, moves[i]);
        }
        var source = node(graph, tag, "wire");
        ed.wireFromNode = source == null ? -1 : source.id;
        ed.wireFromPin = tag.getInt("pin");
        ed.draggingWire = source != null && ed.wireFromPin >= 0 && ed.wireFromPin < source.outputs();
        ed.wireEndX = coord(tag.getFloat("endX"));
        ed.wireEndY = coord(tag.getFloat("endY"));
        ed.boxSelecting = tag.contains("left");
        ed.boxSX = coord(tag.getFloat("left"));
        ed.boxSY = coord(tag.getFloat("top"));
        ed.boxEX = coord(tag.getFloat("right"));
        ed.boxEY = coord(tag.getFloat("bottomY"));
        var menu = tag.getCompound("menu");
        ed.showMenu = menu.contains("x");
        ed.menuX = coord(menu.getFloat("x"));
        ed.menuY = coord(menu.getFloat("y"));
        ed.renderer.addMenu.applyPanel(menu);
        ed.nodeLibDrag.applyPanel(tag);
        ed.viewBookmarks.applyPanel(tag);
        ed.sidebar.applyPanel(tag);
        applyFields(ed, tag);
        applyPopups(ed, tag);
    }

    private static GraphNode node(NodeGraph graph, CompoundTag tag, String key) {
        return tag.contains(key, Tag.TAG_INT) ? graph.findNode(tag.getInt(key)) : null;
    }

    private static void select(GraphEditor ed, NodeGraph graph, int id) {
        var n = graph.findNode(id);
        if (n != null) ed.selectedNodes.add(n);
    }

    private void applyFields(GraphEditor ed, CompoundTag tag) {
        // 上次的草稿消失时即回到图真值，含同 id 的子图和全量替换。
        // Drop last update's overrides, even when a new graph or scope reuses the same ID.
        drafts.forEach((id, old) -> ed.nodeEditStatesById.remove(id, old));
        drafts.clear();
        ed.syncSpectatorEditStates(ed.getGraph());
        var t = tag.getCompound("draft");
        var n = node(ed.getGraph(), t, "node");
        int i = t.getInt("field");
        if (n != null && n.type.id.equals(t.getString("type"))
            && ed.nodeEditStatesById.get(n.id) instanceof SpectatorEditState state
            && i >= 0 && i < state.fields.size()) {
            drafts.put(n.id, state);
            reflect(state.fields.get(i), t, 2048);
        }
        var controls = tag.getList("controls", Tag.TAG_COMPOUND);
        for (int k = 0; k < Math.min(24, controls.size()); k++) {
            var extra = controls.getCompound(k);
            int id = extra.getInt("node");
            if (!(ed.nodeEditStatesById.get(id) instanceof SpectatorEditState state)) continue;
            drafts.put(id, state);
            state.customScroll = Math.clamp(extra.getInt("scroll"), 0, 1_000_000);
            state.listeningForKey = extra.getBoolean("binding");
            state.freqSlotSelected = extra.contains("slot") ? extra.getInt("slot") : -1;
            state.pendingSetMode = extra.contains("set") ? extra.getInt("set") : -1;
            state.pendingOutMode = extra.contains("out") ? extra.getInt("out") : -1;
            state.pendingSetModeExpireMs = state.pendingOutModeExpireMs = Long.MAX_VALUE;
        }
    }

    private static void applyPopups(GraphEditor ed, CompoundTag tag) {
        var popups = ed.popups;
        ed.cycleWarning = tag.contains("warning") ? limit(tag.getString("warning"), 160) : null;
        ed.saveFeedbackUntil = tag.getBoolean("saved") ? Long.MAX_VALUE : 0;
        ed.saveFeedbackText = limit(tag.getString("feedback"), 160);
        popups.importFeedbackUntil = tag.contains("feedback") ? Long.MAX_VALUE : 0;
        var note = node(ed.getGraph(), tag, "colors");
        popups.editingCommentColorNode = note != null && note.type == NodeType.COMMENT ? note : null;
        popups.commentButtons = popups.editingCommentColorNode == null ? null : new ColorPickerButton[]{
            new ColorPickerButton(() -> note.commentBgColor, ignored -> {}, ed.colorPicker),
            new ColorPickerButton(() -> note.commentBorderColor, ignored -> {}, ed.colorPicker),
            new ColorPickerButton(() -> note.commentTextColor, ignored -> {}, ed.colorPicker)
        };
        ed.colorPicker.applyPanel(tag.getCompound("picker"));
        var slots = tag.getList("slots", Tag.TAG_STRING);
        popups.hotbarNode = slots.size() == 9 ? node(ed.getGraph(), tag, "hotbar") : null;
        if (popups.hotbarNode != null) {
            popups.panelHotbar = new ItemStack[9];
            for (int i = 0; i < 9; i++) {
                var key = ResourceLocation.tryParse(limit(slots.getString(i), 128));
                popups.panelHotbar[i] = key == null ? ItemStack.EMPTY :
                    BuiltInRegistries.ITEM.getOptional(key).map(ItemStack::new).orElse(ItemStack.EMPTY);
            }
        } else popups.panelHotbar = null;
    }

    public boolean render(CompoundTag tag, GraphEditor spectator, GuiGraphics g, int mx, int my) {
        if (!spectator.spectatorView() || spectator.ownerNodeId() != tag.getInt("owner")) return false;
        apply(tag, spectator);
        withGeometry(spectator.getGraph(), tag, () -> spectator.renderBg(g, mx, my));
        return true;
    }

    public void renderSidebar(GraphEditor ed, GuiGraphics g, int mx, int my) {
        if (ed.spectatorView()) ed.sidebar.render(g, mx, my);
    }

    // 与协作拖动同样，仅在绘制期间覆盖几何。先保存再覆盖，重复 id、异常均能还原。
    // As with collaborative drags, shadow geometry only while drawing. Restore even on duplicate IDs or failure.
    static void withGeometry(NodeGraph graph, CompoundTag tag, Runnable draw) {
        var originals = new HashMap<GraphNode, Geometry>();
        try {
            int[] moves = tag.getIntArray("moves");
            for (int i = 0; i + 3 < Math.min(MAX_NODES * 4, moves.length); i += 4) {
                GraphNode n = graph.findNode(moves[i]);
                if (n == null) continue;
                originals.computeIfAbsent(n, Geometry::new);
                n.x = coord(Float.intBitsToFloat(moves[i + 1]));
                n.y = coord(Float.intBitsToFloat(moves[i + 2]));
                n.sortB = moves[i + 3];
            }
            GraphNode note = node(graph, tag, "resize");
            if (note != null && note.type == NodeType.COMMENT) {
                originals.computeIfAbsent(note, Geometry::new);
                note.commentWidth = Math.clamp(coord(tag.getFloat("width")), 80f, 8000f);
                note.commentHeight = Math.clamp(coord(tag.getFloat("height")), 40f, 6000f);
            }
            for (var n : graph.nodes) {
                if (n.type != NodeType.COMMENT || n.commentScrollOff == 0) continue;
                originals.computeIfAbsent(n, Geometry::new);
                n.commentScrollOff = 0;
            }
            int[] notes = tag.getIntArray("notes");
            for (int i = 0; i + 1 < Math.min(64, notes.length); i += 2) {
                GraphNode n = graph.findNode(notes[i]);
                if (n == null || n.type != NodeType.COMMENT) continue;
                originals.computeIfAbsent(n, Geometry::new);
                n.commentScrollOff = Math.clamp(notes[i + 1], 0, 4096);
            }
            draw.run();
        } finally {
            originals.forEach((node, geometry) -> geometry.restore(node));
        }
    }

    private record Geometry(float x, float y, float w, float h, int sort, int scroll) {
        Geometry(GraphNode n) { this(n.x, n.y, n.commentWidth, n.commentHeight, n.sortB, n.commentScrollOff); }
        void restore(GraphNode n) {
            n.x = x; n.y = y; n.commentWidth = w; n.commentHeight = h; n.sortB = sort; n.commentScrollOff = scroll;
        }
    }
}
