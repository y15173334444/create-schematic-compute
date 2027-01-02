package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomPad;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.ChannelLayout;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditWidgetGeometry.*;

/** 教程未接线阶段的临时节点。坐标原点在编辑区左上角，手势只改示例参数。
 *  The unwired tutorial node. Coordinates start at the panel's top left and gestures only edit the example. */
final class TutorialPanelControls {
    // 开关直接绑定参数，摇杆的两轴共享一个命中框。
    // Toggles use the parameter alone. Both axes of a pad share its hit box.
    record Control(int row, int slot, CustomWidget widget, CustomPad pad, boolean numeric) {
        Control(int row, int slot, CustomWidget widget, CustomPad pad) {
            this(row, slot, widget, pad, false);
        }
    }

    private final GraphNode node;
    private final CustomNodeType spec;
    private final Map<String, Control> controls = new HashMap<>();
    private final int width, viewHeight, contentHeight;
    private SpectatorEditState preview;
    private Control active;
    private Control editing;
    private String draft;
    private int caret;
    private boolean scrolling;
    private int scroll, lastY;

    TutorialPanelControls(GraphNode node) {
        this.node = node;
        spec = node.type == NodeType.CUSTOM ? CustomNodeRegistry.get(node.customId) : null;
        width = NodeRenderer.nw(node);
        viewHeight = SpatialIndex.editHeight(node);
        contentHeight = spec == null ? viewHeight : SpatialIndex.customEditContentHeight(spec);
        if (spec == null) {
            switch (node.type) {
                case CONST, VEC3_CONST, PID, PID_POWER, CLAMP, MAP, DELAY, PULSE_EXTEND, LOOP, FUSE, ROUND, DIRECTION,
                        POSITION, ACCUMULATOR, INTEGRATOR, WAIT, CLUTCH, DEBUG_PROBE, AMP -> {
                    for (int i = 0; i < node.type.editableParamCount(); i++)
                        controls.put(node.type.paramNames[i], new Control(i, i, null, null, true));
                }
                // 手动曲线、频率发生。前两行是模式按钮，后两行才有数字框。
                // Manual curve in frequency mode. Two mode rows precede the two text fields.
                case DEBUG_SIGNAL_GEN -> {
                    controls.put("speed", new Control(2, 2, null, null, true));
                    controls.put("amplitude", new Control(3, 3, null, null, true));
                }
                // 行程是数值框，反转是独立按钮，不占第二个参数引脚。
                // Travel is numeric. Reverse is a separate button with no parameter pin.
                case MOVE, ROTATE -> {
                    controls.put(node.type.paramNames[0], new Control(0, 0, null, null, true));
                    controls.put("rev", new Control(1, 1, null, null));
                }
                // 图像三行数字框不带参数引脚，后两行切换方向。俯仰梯只有两行步进器。
                // The three image fields have no pins and precede two toggles. Both ladder rows are steppers.
                case IMAGE, IMAGE_SEQUENCE, HUD_PITCH_LADDER -> {
                    for (int i = 0; i < node.type.paramNames.length; i++)
                        controls.put(node.type.paramNames[i], new Control(i, i, null, null, image() && i < 3));
                }
                case BOOL, SPEED_CTRL, TX_OUT, ANGLE_UNWRAP, CHANNEL, MOUSE_JOYSTICK, KEYBOARD, GAMEPAD_BUTTON ->
                    controls.put(node.type.paramNames[0], new Control(0, 0, null, null));
                // 曲目首行选择激活方式，参数槽 0 留给循环。 / Activation uses row 0 and slot 1. Slot 0 is Loop.
                case MUSIC -> controls.put("level", new Control(0, 1, null, null));
                // 闸门、锁存器和 T 触发器的首行切换当前态，旧 default 槽不参与操作。
                // The gate, latch and T flip-flop toggle the current state, leaving the legacy default slot alone.
                case GATE, LATCH, T_FLIPFLOP -> controls.put("current", new Control(0, 1, null, null));
                default -> { }
            }
            return;
        }
        int row = SpatialIndex.customRowCounts(spec)[0];
        for (int i = 0; i < spec.paramCount(); i++) {
            var param = spec.params().get(i);
            if (param.kind() == CustomNodeType.CustomParam.ParamKind.BOOL)
                controls.put(param.key(), new Control(row++, i, null, null));
        }
        for (int i = 0; i < spec.ui().padCount(); i++) {
            var pad = spec.ui().pads().get(i);
            int padRow = padRow(spec, i);
            controls.put(pad.xParamKey(), new Control(padRow, paramIndex(spec, pad.xParamKey()), null, pad));
            controls.put(pad.yParamKey(), new Control(padRow, paramIndex(spec, pad.yParamKey()), null, pad));
        }
        for (int i = 0; i < spec.ui().widgetCount(); i++) {
            var widget = spec.ui().widgets().get(i);
            String key = widget.paramKey();
            controls.put(key, new Control(widgetRowWithPads(spec, i), paramIndex(spec, key), widget, null));
        }
    }

    // 仅渲染时需要字体。数值框可与滑杆并存，示例值改变后同步只读字段。
    // Only rendering needs a font. Refresh read-only fields when a slider also has a numeric box.
    GraphEditor.EditState state(NodeGraph graph) {
        if (preview == null || !preview.matches(graph, node)) preview = new SpectatorEditState(graph, node);
        preview.customScroll = scroll;
        if (editing != null) {
            // 保留旁观框的只读属性，只镜像教程草稿与光标，不绑定真实编辑器。
            // Mirror the local draft and caret in the read-only preview without attaching an editor.
            var field = preview.fields.get(fieldIndex(editing));
            if (!field.getValue().equals(draft)) field.setValue(draft);
            field.setFocused(true);
            field.setCursorPosition(caret);
        }
        return preview;
    }

    Control control(String key) { return controls.get(key); }

    // ── 旁观同步：数字框里的半截输入与列表滚动也要随操作者走。 ──
    // ── Spectator sync: the half-typed number and list scroll follow the operator. ──

    void captureRemote(net.minecraft.nbt.CompoundTag tag) {
        if (editing != null) {
            for (var entry : controls.entrySet()) {
                if (entry.getValue() != editing) continue;
                tag.putString("editKey", entry.getKey());
                tag.putString("editText", draft == null ? "" : draft);
                tag.putInt("editCaret", caret);
                break;
            }
        }
        if (scroll != 0) tag.putInt("scroll", scroll);
    }

    void applyRemote(net.minecraft.nbt.CompoundTag tag) {
        scroll = Math.max(0, tag.getInt("scroll"));
        if (!tag.contains("editKey")) {
            blur();
            return;
        }
        var control = controls.get(tag.getString("editKey"));
        if (control == null) {
            blur();
            return;
        }
        edit(control, tag.getString("editText"));
        caret = Math.clamp(tag.getInt("editCaret"), 0, draft.length());
    }
    int fieldIndex(Control control) {
        return node.type == NodeType.DEBUG_SIGNAL_GEN ? control.row - 2 : control.row;
    }

    int scroll() { return scroll; }

    private boolean image() { return node.type == NodeType.IMAGE || node.type == NodeType.IMAGE_SEQUENCE; }

    // 只允许从默认值逐格点到的数，拒绝越界或位于两档之间的目标。
    // Accept only reachable ticks within the native range, even for goals with a tolerance.
    static boolean validLadder(int slot, float value) {
        return (slot == 0 || slot == 1) && value == EditAreaGeometry.clampLadder(slot, (int) value)
            && value % EditAreaGeometry.ladderStep(slot) == 0;
    }

    void reset() {
        cancel();
        blur();
        scroll = 0;
    }

    void reveal(String key) {
        Box box = bounds(key);
        if (box == null) return;
        if (box.y() < EditAreaGeometry.ROW_GAP)
            scroll = clampScroll(spec, scroll + box.y() - EditAreaGeometry.ROW_GAP);
        else if (box.bottom() > viewHeight)
            scroll = clampScroll(spec, scroll + box.bottom() - viewHeight);
    }

    Box bounds(String key) {
        Control control = controls.get(key);
        return control == null ? null : bounds(control);
    }

    boolean segmented() {
        return node.type == NodeType.ANGLE_UNWRAP || node.type == NodeType.MUSIC || node.type == NodeType.CHANNEL;
    }

    // 俯仰梯只指向朝目标走的一侧，抵达后让玩家看整行读数。
    // Point at the ladder arrow leading to the goal, then show the whole value.
    Box targetBounds(String key, float value) {
        Box row = bounds(key);
        if (row == null) return null;
        if (node.type == NodeType.HUD_PITCH_LADDER) {
            int dir = Float.compare(value, node.params[controls.get(key).slot]);
            if (dir == 0) return row;
            return new Box(EditAreaGeometry.ladderArrowX(width, dir), row.y(), EditAreaGeometry.LADDER_ARROW_W, row.h());
        }
        if (!segmented()) return row;
        if (node.type == NodeType.CHANNEL) {
            var button = EditAreaGeometry.layoutButton(width, row.y(), (int) value);
            return new Box(button.x(), button.y(), button.w(), button.h());
        }
        // 曲目左键为 1，角度比对右键为 1。 / Music puts 1 on the left, Angle Compare on the right.
        int column = value > .5f ? 1 : 0;
        if (node.type == NodeType.MUSIC) column = 1 - column;
        return new Box(EditAreaGeometry.segmentX(width, column), row.y(), EditAreaGeometry.segmentWidth(width), row.h());
    }

    private Box bounds(Control control) {
        int top = EditAreaGeometry.rowY(rowBase(0, scroll), control.row);
        if (control.numeric) {
            // EditPanel 绘制时按译名宽度摆放数字框。首帧前仅以引脚和右边距划出可用区。
            // EditPanel lays out each box after its translated label. Before first draw reserve pin and margin.
            if (preview != null) {
                var field = preview.fields.get(fieldIndex(control));
                if (field.getX() > 0) return new Box(field.getX(), top, field.getWidth(), 16);
            }
            return new Box(22, top, width - 28, 16);
        }
        int height = image() ? EditAreaGeometry.IMAGE_TOGGLE_H : control.pad == null ? 16 : padBlockH();
        if (node.type == NodeType.CHANNEL) height += EditAreaGeometry.ROW_H;
        return new Box(4, top, rowWidth(contentRight(spec, width)), height);
    }

    float snap(String key, float value) {
        Control control = controls.get(key);
        if (control == null) return value;
        if (node.type == NodeType.HUD_PITCH_LADDER) {
            int step = EditAreaGeometry.ladderStep(control.slot);
            return EditAreaGeometry.clampLadder(control.slot, Math.round(value / step) * step);
        }
        var pad = control.pad;
        if (pad != null) return key.equals(pad.xParamKey())
            ? padAxisSnap(pad.minX(), pad.maxX(), value) : padAxisSnap(pad.minY(), pad.maxY(), value);
        var widget = control.widget;
        return widget != null && widget.kind() == CustomWidget.Kind.SLIDER
            ? quantize(value, widget.step(), widget.min(), widget.max()) : value;
    }

    Pt target(String key, float value) {
        Control control = controls.get(key);
        if (control == null) return null;
        Box box = targetBounds(key, value);
        var pad = control.pad;
        if (pad != null) {
            float x = key.equals(pad.xParamKey()) ? value : node.params[paramIndex(spec, pad.xParamKey())];
            float y = key.equals(pad.yParamKey()) ? value : node.params[paramIndex(spec, pad.yParamKey())];
            return new Pt(padAxisCoord(pad.minX(), pad.maxX(), x, box.x() + 4, box.right() - 4, false),
                padAxisCoord(pad.minY(), pad.maxY(), y, box.y() + 4, box.bottom() - 4, true));
        }
        int x = box.x() + box.w() / 2;
        var widget = control.widget;
        if (widget != null && widget.kind() == CustomWidget.Kind.SLIDER)
            x = sliderKnobX(widget, value, sliderTrackX0(box.x(), box.w()), sliderTrackX1(box.x(), box.w()));
        else if (widget != null && widget.kind() == CustomWidget.Kind.STEPPER)
            x = (value - node.params[control.slot]) * widget.step() < 0 ? box.x() + 8 : box.right() - 8;
        return new Pt(x, box.y() + box.h() / 2);
    }

    boolean press(int x, int y, String key) {
        // 改绑由模拟键面板处理，不能用通用开关在 A、B 之间切换。
        // Bindings use the simulated keys, never the generic A/B toggle.
        if (InputTutorials.binding(node.type) || dragging() || spec != null && !rowVisibleAt(spec, 0, y)) return false;
        if (contentHeight > viewHeight && x >= railX0(width) && x <= railX1(width)
                && y >= railY0(0) && y <= railY1(0, viewHeight)) {
            int top = railY0(0), bottom = railY1(0, viewHeight);
            int h = thumbHeight(top, bottom, viewHeight, contentHeight);
            int thumb = thumbY0(top, bottom, h, viewHeight, contentHeight, scroll);
            if (y >= thumb && y < thumb + h) {
                scrolling = true;
                lastY = y;
            } else scroll = clampScroll(spec, scroll + (y < thumb ? -viewHeight : viewHeight));
            return true;
        }
        Control control = controls.get(key);
        if (control == null) return false;
        Box box = bounds(control);
        if (control.numeric) {
            if (!box.has(x, y)) return false;
            // 点击替换，鼠标松开不提交。 / Start a replacement, without committing on mouse-up.
            edit(control, "");
            return true;
        }
        if (x < box.x() || x > box.right() || y < box.y() || y > box.bottom()) return false;
        if (node.type == NodeType.HUD_PITCH_LADDER) {
            int dir = EditAreaGeometry.ladderDirection(width, x);
            if (dir == 0) return false;
            active = control;
            int slot = control.slot;
            int next = (int) node.params[slot] + dir * EditAreaGeometry.ladderStep(slot);
            node.params[slot] = EditAreaGeometry.clampLadder(slot, next);
            return true;
        }
        if (node.type == NodeType.CHANNEL) {
            for (int layout = 0; layout < ChannelLayout.layoutCount(); layout++) {
                if (!EditAreaGeometry.layoutButton(width, box.y(), layout).contains(x, y)) continue;
                active = control;
                node.params[control.slot] = layout;
                node.ensureChannelBands();
                return true;
            }
            return false;
        }
        if (segmented()) {
            for (int mode = 0; mode < 2; mode++) {
                Box button = targetBounds(key, mode);
                if (x < button.x() || x > button.right()) continue;
                active = control;
                node.params[control.slot] = mode;
                return true;
            }
            return false;
        }
        active = control;
        var widget = control.widget;
        int slot = control.slot;
        float current = node.params[slot];
        if (control.pad != null || widget != null && widget.kind() == CustomWidget.Kind.SLIDER) drag(x, y);
        else if (widget == null) node.params[slot] = current > 0.5f ? 0 : 1;
        else if (widget.kind() == CustomWidget.Kind.CYCLER) node.params[slot] = cycleNext(current, widget.states());
        else node.params[slot] = stepNext(current, x < box.x() + box.w() / 2 ? -widget.step() : widget.step());
        return true;
    }

    private void edit(Control control, String text) {
        editing = control;
        draft = text;
        caret = text.length();
    }

    void blur() {
        if (editing == null) return;
        editing = null;
        draft = null;
        // 即使值没变，也要丢掉旧框里的半截文字和焦点。
        // Discard the focused preview and any partial text even if the value never changed.
        preview = null;
    }

    // 演示与练习都只在回车时落值，逐字显示期间参数不变。
    // In the demo and practice, the parameter stays unchanged until Enter.
    void demonstrateNumber(String key, float value, float progress) {
        if (progress <= 0 || progress >= 1) {
            blur();
            return;
        }
        String text = GraphEditor.ff3Faithful(value);
        edit(controls.get(key), text.substring(0, (int) (progress * (text.length() + 1))));
    }

    boolean editing() { return editing != null; }

    void typed(char ch) {
        // 图像数字框限 8 字符，其余限 12。 / Image fields accept eight characters, other fields twelve.
        if (editing == null || draft.length() >= (image() ? 8 : 12) || "0123456789.+-eE".indexOf(ch) < 0) return;
        draft = draft.substring(0, caret) + ch + draft.substring(caret);
        caret++;
    }

    void editKey(int key, int mods) {
        switch (key) {
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (caret > 0) {
                    draft = draft.substring(0, caret - 1) + draft.substring(caret);
                    caret--;
                }
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (caret < draft.length()) draft = draft.substring(0, caret) + draft.substring(caret + 1);
            }
            case GLFW.GLFW_KEY_LEFT -> caret = Math.max(0, caret - 1);
            case GLFW.GLFW_KEY_RIGHT -> caret = Math.min(draft.length(), caret + 1);
            case GLFW.GLFW_KEY_HOME -> caret = 0;
            case GLFW.GLFW_KEY_END -> caret = draft.length();
            case GLFW.GLFW_KEY_A -> {
                if ((mods & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0) edit(editing, "");
            }
        }
    }

    float submit() {
        float value = NodeEditStateFactory.resolveParamDraftValue(draft, Float.NaN);
        if (Float.isFinite(value)) node.params[editing.slot] = value;
        return value;
    }

    void drag(int x, int y) {
        if (scrolling) {
            scroll = clampScroll(spec, scroll + Math.round((y - lastY) * (float) contentHeight / viewHeight));
            lastY = y;
            return;
        }
        if (active == null) return;
        Box box = bounds(active);
        var pad = active.pad;
        if (pad != null) {
            // 与编辑器一样同时移动两轴。课程只检查指定轴。
            // Move both axes as in the editor. The lesson checks only the requested axis.
            node.params[paramIndex(spec, pad.xParamKey())] = padAxisValue(
                pad.minX(), pad.maxX(), x, box.x() + 4, box.right() - 4, false);
            node.params[paramIndex(spec, pad.yParamKey())] = padAxisValue(
                pad.minY(), pad.maxY(), y, box.y() + 4, box.bottom() - 4, true);
        } else if (active.widget != null && active.widget.kind() == CustomWidget.Kind.SLIDER) {
            node.params[active.slot] = sliderValueAt(active.widget, x,
                sliderTrackX0(box.x(), box.w()), sliderTrackX1(box.x(), box.w()));
        }
    }

    boolean release(int x, int y) {
        drag(x, y);
        boolean edited = active != null;
        cancel();
        return edited;
    }

    boolean dragging() { return scrolling || active != null; }

    void cancel() {
        active = null;
        scrolling = false;
    }
}
