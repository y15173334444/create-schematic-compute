package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomPad;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;
import java.util.ArrayList;
import java.util.function.ToIntFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Vector2i;

/**
 * 跟随节点的实际绘制顺序选取悬停目标，退出缩放和裁剪后才绘制提示。
 * Pick in node paint order. Draw the hint after leaving the canvas zoom and scissor.
 */
final class CustomNodeHints {
    private static final int DELAY_MS = 350;
    private static final String PRIORITY = "gui.create_schematic_compute.custom.wire_priority";
    record Target(String key, String title, boolean wireable) {}

    private Target candidate;
    private int nodeId, left, right;
    private String previousKey;
    private int previousId;
    private long since;

    void beginFrame() {
        candidate = null;
    }

    void consider(GraphNode node, int x, int y, int width, int editTop, GraphEditor.EditState edit,
                  int screenLeft, int screenRight) {
        // 后画的不透明节点也会遮挡下层提示。 / An opaque node painted later covers earlier hints.
        if (x >= 0 && x < width) candidate = null;
        // 占位标题可能被截断，悬停时显示完整标识。 / Show the full ID when a placeholder title is clipped.
        if (node.isPlaceholder()) {
            if (x >= 0 && x < width) {
                candidate = new Target("gui.create_schematic_compute.missing_node", node.placeholderTypeId(), false);
                nodeId = node.id;
                left = screenLeft;
                right = screenRight;
            }
            return;
        }
        if (node.type != NodeType.CUSTOM) return;
        var spec = CustomNodeRegistry.get(node.customId);
        if (spec == null) return;
        Target hit = y < editTop
            ? body(spec, x, y, width, Minecraft.getInstance().font::width)
            : edit == null ? null : editor(spec, x, y, width, editTop, edit.customScroll);
        if (hit != null) {
            candidate = hit;
            nodeId = node.id;
            left = screenLeft;
            right = screenRight;
        }
    }

    static Target body(CustomNodeType spec, int x, int y, int width, ToIntFunction<String> measure) {
        int edge = NodeRenderer.PR + NodeRenderer.PIN_BORDER;
        if (y < 0 || x < -edge || x > width + edge) return null;
        String id = spec.id();
        if (y < NodeRenderer.HH)
            return x >= 0 && x < width ? new Target(CustomNodeText.base(id), CustomNodeText.title(spec), false) : null;
        int row = (y - NodeRenderer.HH) / NodeRenderer.PH;
        boolean input = row < spec.inputLabels().size();
        int index = input ? row : row - spec.inputLabels().size();
        if (!input && index >= spec.outputLabels().size()) return null;
        String raw = (input ? spec.inputLabels() : spec.outputLabels()).get(index);
        String title = CustomNodeText.pin(id, input, raw);
        if ((input ? x : width - x) > measure.applyAsInt(title) + 12) return null;
        boolean bound = input && (spec.ui().widgets().stream().anyMatch(w -> w.pin() == index)
            || spec.ui().pads().stream().anyMatch(p -> p.xPin() == index || p.yPin() == index));
        return new Target(CustomNodeText.pinKey(id, input, raw), title, bound);
    }

    static Target editor(CustomNodeType spec, int x, int y, int width, int top, int scroll) {
        if (!EditWidgetGeometry.rowVisibleAt(spec, top, y)
                || x < 4 || x > EditWidgetGeometry.contentRight(spec, width)) return null;
        int base = EditWidgetGeometry.rowBase(top, EditWidgetGeometry.clampScroll(spec, scroll));
        int offset = y - EditAreaGeometry.rowY(base, 0);
        int row = offset / EditAreaGeometry.ROW_H;
        int firstWidget = EditWidgetGeometry.widgetRowWithPads(spec, 0);
        int firstPad = EditWidgetGeometry.padRow(spec, 0);
        String id = spec.id();
        if (row >= firstPad && row < firstWidget) {
            int index = (row - firstPad) / CustomPad.PAD_ROWS;
            int padTop = EditAreaGeometry.rowY(base, EditWidgetGeometry.padRow(spec, index));
            int bottom = padTop + EditWidgetGeometry.padBlockH();
            if (y > bottom) return null;
            var pad = spec.ui().pads().get(index);
            String a = pad.xParamKey(), b = pad.yParamKey();
            // 摇杆底部的两条读数分别解释对应轴，缺少轴说明时仍显示整块提示。
            // Let each bottom readout explain its axis, falling back to the whole pad's hint.
            if (y >= bottom - 12 && y < bottom - 4) {
                boolean horizontal = x < (4 + EditWidgetGeometry.contentRight(spec, width)) / 2;
                var axis = parameter(id, horizontal ? a : b, (horizontal ? pad.xPin() : pad.yPin()) >= 0);
                if (Language.getInstance().has(axis.key() + ".hint")) return axis;
            }
            return new Target(CustomNodeText.padKey(id, a, b), CustomNodeText.pad(id, a, b),
                pad.xPin() >= 0 || pad.yPin() >= 0);
        }
        if (offset % EditAreaGeometry.ROW_H >= 16) return null;
        if (row >= firstWidget) {
            int index = row - firstWidget;
            if (index >= spec.ui().widgetCount()) return null;
            var w = spec.ui().widgets().get(index);
            return parameter(id, w.paramKey(), w.pin() >= 0);
        }
        // 字段、开关、物品槽按组展示，组内保持声明顺序。
        // Fields, toggles and slots are grouped, preserving schema order in each group.
        int[] counts = SpatialIndex.customRowCounts(spec);
        int field = 0, toggle = counts[0], slot = toggle + counts[1];
        for (var p : spec.params()) {
            int paramRow = switch (p.kind()) {
                case BOOL -> toggle++;
                case ITEM -> slot++;
                case NUMBER, TEXT -> p.fieldRow() ? field++ : -1;
            };
            if (paramRow == row) return parameter(id, p.key(), false);
        }
        return null;
    }

    private static Target parameter(String id, String key, boolean bound) {
        return new Target(CustomNodeText.paramKey(id, key), CustomNodeText.param(id, key), bound);
    }

    boolean ready(Target target, int id, long now) {
        if (target == null || previousId != id || !target.key().equals(previousKey)) {
            previousKey = target == null ? null : target.key();
            previousId = id;
            since = now;
            return false;
        }
        return now - since >= DELAY_MS;
    }

    // 优先使用靠近鼠标的节点外侧，画布太窄时才退到鼠标旁。
    // Prefer space outside the node on the hovered side. Fall back to the cursor on narrow canvases.
    record Placement(boolean before, int edge, int wrap) {
        int x(int width) { return before ? edge - 14 - width : edge + 14; }
    }

    static Placement place(int left, int right, int mouse, int canvas) {
        int l = Math.max(0, left), r = Math.max(0, canvas - right);
        boolean preferLeft = mouse - left <= right - mouse;
        if (Math.max(l, r) < 160) {
            l = mouse;
            r = canvas - mouse;
            left = right = mouse;
        }
        boolean before = (preferLeft ? l : r) >= 160 ? preferLeft : l >= r;
        return new Placement(before, before ? left : right, Math.clamp((before ? l : r) - 22, 32, 220));
    }

    void render(GuiGraphics g, int mx, int my, int canvas, boolean enabled) {
        if (!ready(enabled ? candidate : null, nodeId, Util.getMillis())) return;
        String text = Language.getInstance().getOrDefault(candidate.key() + ".hint", "");
        if (text.isBlank()) return;
        var font = Minecraft.getInstance().font;
        var position = place(left, right, mx, canvas);
        int wrap = position.wrap();
        var lines = new ArrayList<FormattedCharSequence>();
        if (!candidate.title().isBlank())
            lines.addAll(font.split(Component.literal(candidate.title()).withStyle(ChatFormatting.GOLD), wrap));
        lines.addAll(font.split(Component.literal(text), wrap));
        if (candidate.wireable())
            lines.addAll(font.split(Component.translatable(PRIORITY).withStyle(ChatFormatting.GRAY), wrap));
        g.renderTooltip(font, lines, (sw, sh, x, y, w, h) ->
            new Vector2i(Math.clamp(position.x(w), 6, Math.max(6, canvas - w - 6)),
                Math.clamp(y - 12, 6, Math.max(6, sh - h - 6))), mx, my);
    }
}
