package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 每份草稿独立解码到临时节点。只调用真实子屏的绘制入口，不接入输入、会话或屏幕生命周期。
 * Decode each draft onto a detached node. Only draw the real child screen, without joining
 * a session, dispatching input or running the screen lifecycle.
 */
final class ArPanelMediaView {
    // 为 NBT 包装留出余量。音符按剩余空间截断，优先保留编辑位置周围的内容。
    // Reserve the NBT envelope. Dense scores spend the remaining bytes near the edit position first.
    static final int MAX_DATA = 23 * 1024 - 32;
    private static final int MUSIC = 1, PIXELS = 2;
    private CompoundTag lastTag;
    private Screen painter;
    private NodeGraph lastScope;
    private int lastGeneration;

    static CompoundTag capture(Screen mediaEditor) {
        CompoundTag tag = new CompoundTag();
        if (mediaEditor == null) return tag;
        var b = new FriendlyByteBuf(Unpooled.buffer(512, MAX_DATA));
        try {
            if (mediaEditor instanceof NbsEditorScreen nbs) {
                b.writeByte(MUSIC);
                nbs.writePanelView(b);
            } else if (mediaEditor instanceof PixelEditorScreen pixels) {
                b.writeByte(PIXELS);
                pixels.writePanelView(b);
                tag.put("palette", pixels.panelPalette());
            } else return tag;
            byte[] bytes = new byte[b.readableBytes()];
            b.readBytes(bytes);
            tag.putByteArray("draft", bytes);
        } catch (IndexOutOfBoundsException | IllegalArgumentException | EncoderException invalid) {
            // 草稿过大或已失效时让面板回退到图。 / Fall back to the graph for stale or oversized drafts.
        } finally {
            b.release();
        }
        return tag;
    }

    boolean render(CompoundTag tag, NodeGraph root, int ownerNodeId, GuiGraphics g,
                   int width, int height, int mx, int my) {
        // 仅光标移动时复用控件和谱面，序列缩略图还依赖本作用域的图增量。
        // Cursor-only updates reuse the widgets and score. Sequence thumbnails also depend on graph ops.
        NodeGraph graph = scope(root, ownerNodeId);
        int generation = graph == null ? 0 : graph.graphGeneration;
        if (painter == null || tag != lastTag || graph != lastScope || generation != lastGeneration
            || painter.width != width || painter.height != height) {
            painter = decode(tag, root, ownerNodeId, width, height);
            lastTag = tag;
            lastScope = graph;
            lastGeneration = generation;
        }
        if (painter == null) return false;
        painter.render(g, mx, my, 0f);
        return true;
    }

    static Screen decode(CompoundTag tag, NodeGraph root, int ownerNodeId, int width, int height) {
        if (tag == null || ownerNodeId < -1 || width < 1 || height < 1
            || width > ArPanelViewPacket.MAX_DIMENSION || height > ArPanelViewPacket.MAX_DIMENSION) return null;
        byte[] data = tag.getByteArray("draft");
        if (data.length == 0 || data.length > MAX_DATA) return null;
        var b = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
        try {
            Screen screen = switch (b.readUnsignedByte()) {
                case MUSIC -> tag.size() == 1 ? NbsEditorScreen.readPanelView(b, width, height) : null;
                case PIXELS -> tag.size() == 2 && tag.contains("palette", Tag.TAG_COMPOUND)
                    ? PixelEditorScreen.readPanelView(b, tag.getCompound("palette"), scope(root, ownerNodeId), width, height)
                    : null;
                default -> null;
            };
            return b.isReadable() ? null : screen;
        } catch (RuntimeException invalid) {
            // 原版 VarInt 对超长编码抛普通 RuntimeException。 / Vanilla throws RuntimeException for overlong VarInts.
            return null;
        } finally {
            b.release();
        }
    }

    private static NodeGraph scope(NodeGraph graph, int owner) {
        if (owner == -1 || graph == null) return graph;
        GraphNode parent = graph.findNode(owner);
        return parent != null && parent.type == NodeType.ENCAPSULATION ? parent.subGraph : null;
    }

    static int checked(int value, int min, int max) {
        if (value < min || value > max) throw new IllegalArgumentException("Invalid media index");
        return value;
    }

    static float checked(float value, float min, float max) {
        if (!(value >= min && value <= max)) throw new IllegalArgumentException("Invalid media coordinate");
        return value;
    }

    static void text(FriendlyByteBuf b, String value, int max) {
        int end = Math.min(value.length(), max);
        if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))) end--;
        b.writeUtf(value.substring(0, end), max);
    }

    // 只对正在显示的输入框调用，关闭弹窗后的旧内容不能进入旁观数据。
    // Call only for visible fields, keeping previous dialogs' text out of later snapshots.
    static void writeField(FriendlyByteBuf b, EditBox box) {
        String value = box.getValue();
        int cursor = box.getCursorPosition();
        String selection = box.getHighlighted();
        int anchor = value.startsWith(selection, cursor)
            ? cursor + selection.length() : cursor - selection.length();
        b.writeUtf(value, 48);
        b.writeBoolean(box.isFocused());
        b.writeByte(cursor);
        b.writeByte(anchor);
    }

    static void readField(FriendlyByteBuf b, EditBox box, int max) {
        String value = b.readUtf(max);
        box.setValue(value);
        if (!value.equals(box.getValue())) throw new IllegalArgumentException("Invalid media field");
        box.setFocused(b.readBoolean());
        box.setCursorPosition(checked(b.readUnsignedByte(), 0, value.length()));
        box.setHighlightPos(checked(b.readUnsignedByte(), 0, value.length()));
    }
}
