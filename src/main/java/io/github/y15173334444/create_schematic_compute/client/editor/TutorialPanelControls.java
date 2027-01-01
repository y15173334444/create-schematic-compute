package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomPad;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;

import java.util.HashMap;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditWidgetGeometry.*;

/** 教程未接线阶段的临时节点。坐标原点在编辑区左上角，手势只改示例参数。
 *  The unwired tutorial node. Coordinates start at the panel's top left and gestures only edit the example. */
final class TutorialPanelControls {
    // 开关直接绑定参数，摇杆的两轴共享一个命中框。
    // Toggles use the parameter alone. Both axes of a pad share its hit box.
    record Control(int row, int slot, CustomWidget widget, CustomPad pad) {}

    private final GraphNode node;
    private final CustomNodeType spec;
    private final Map<String, Control> controls = new HashMap<>();
    private final int width, viewHeight, contentHeight;
    private SpectatorEditState preview;
    private Control active;
    private boolean scrolling;
    private int scroll, lastY;

    TutorialPanelControls(GraphNode node) {
        this.node = node;
        spec = CustomNodeRegistry.get(node.customId);
        width = NodeRenderer.nw(node);
        viewHeight = SpatialIndex.customEditViewHeight(spec);
        contentHeight = SpatialIndex.customEditContentHeight(spec);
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
        return preview;
    }

    Control control(String key) { return controls.get(key); }
    int scroll() { return scroll; }

    void reset() {
        cancel();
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

    private Box bounds(Control control) {
        int top = EditAreaGeometry.rowY(rowBase(0, scroll), control.row);
        return new Box(4, top, rowWidth(contentRight(spec, width)), control.pad == null ? 16 : padBlockH());
    }

    float snap(String key, float value) {
        Control control = controls.get(key);
        if (control == null) return value;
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
        Box box = bounds(control);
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
        if (dragging() || !rowVisibleAt(spec, 0, y)) return false;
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
        if (x < box.x() || x > box.right() || y < box.y() || y > box.bottom()) return false;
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
