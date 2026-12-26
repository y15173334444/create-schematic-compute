package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.gui.Font;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * 「滑块 + 精确输入框」同行控件：左滑块、右输入框，双向同步。值域由规格给定——拖滑块落到刻度上，
 * 输入框可以填范围内的任意值（滑块吸附到最近刻度），越界或非法输入标红并报告「无效」。
 * 控件沿用 {@link BlockSettingsControls} 的编辑器皮肤。
 * <p>A slider and an exact-value field on one row, two-way synced. The spec gives the range:
 * dragging the slider lands on ticks, the field accepts any value inside the range (the slider
 * snaps to the nearest tick), and out-of-range or malformed input tints red and reports
 * "invalid". Controls wear the {@link BlockSettingsControls} editor skin.</p>
 */
final class MonitorSliderRow {

    /** 值变化回调 / value-changed callback. */
    interface Change {
        /**
         * @param value 当前值（非有限时为 NaN）/ the current value (NaN when not finite)
         * @param valid 是否在范围内 / whether it is inside the range
         */
        void changed(float value, boolean valid);
    }

    /** 右侧输入框宽 / width of the field on the right. */
    static final int FIELD_W = 58;
    private static final int FIELD_GAP = 6;

    final BlockSettingsControls.Slider slider;
    final BlockSettingsControls.NumberField field;

    private final MonitorSettingsMath.Row row;
    private final Change onChange;
    private float value;
    /** 外部回显期间置位：输入框的 responder 不再外发回调。
     *  Set during an external echo so the field's responder emits no callback. */
    private boolean reflecting;

    /**
     * @param font 字体 / font
     * @param row 规格 / the row spec
     * @param label 标签（滑块文字与输入框提示）/ label (slider text and field hint)
     * @param initial 初值（按规格归一）/ initial value (normalised by the spec)
     * @param onChange 变化回调 / change callback
     */
    MonitorSliderRow(Font font, MonitorSettingsMath.Row row, Component label, float initial, Change onChange) {
        this.row = row;
        this.onChange = onChange;
        value = row.normalize(initial);
        field = new BlockSettingsControls.NumberField(font, 0, 0, FIELD_W, 18, label);
        field.setMaxLength(24);
        field.setValue(MonitorSettingsMath.format(value));
        slider = new BlockSettingsControls.Slider(0, 0, 10, 18, label, 0, row.ticks(), row.tickOf(value), tick -> {
            // 刻度值回写输入框，输入框的 responder 统一负责通知。
            // The tick value goes back into the field; the field's responder does the notifying.
            field.setValue(MonitorSettingsMath.format(row.valueOf(tick)));
        }) {
            @Override protected void updateMessage() { setMessage(label); }
        };
        field.setResponder(text -> {
            Float parsed = MonitorSettingsMath.parse(text);
            boolean valid = parsed != null && row.accepts(parsed);
            value = parsed == null ? Float.NaN : parsed;
            field.setValid(valid);
            if (parsed != null && Float.isFinite(parsed)) slider.reflect(row.tickOf(parsed));
            if (!reflecting) onChange.changed(value, valid);
        });
        field.setValid(row.accepts(value));
    }

    /** 当前值（非法输入时为 NaN）/ the current value (NaN on malformed input). */
    float value() { return value; }

    /** 当前值是否有效 / whether the current value is valid. */
    boolean valid() { return Float.isFinite(value) && row.accepts(value); }

    /** 摆放：滑块占左侧，输入框贴右缘。/ Lays out: slider on the left, field flush right. */
    void layout(int x, int y, int width) {
        slider.setX(x);
        slider.setY(y);
        slider.setWidth(Math.max(10, width - FIELD_W - FIELD_GAP));
        field.setX(x + width - FIELD_W);
        field.setY(y);
    }

    /** 外部设值：滑块与输入框同步，不发回调（节点被别人改掉后的回显）。
     *  External set: slider and field follow, no callback (echo after another player changed it). */
    void reflectPanel(CompoundTag draft) {
        // 复用解析与滑块映射，不触发图层预览回写。
        // Keep parsing and slider echo, suppress any layer write-back.
        reflecting = true;
        try { ArGraphPresentation.reflect(field, draft, 24); }
        finally { reflecting = false; }
    }

    void reflect(float next) {
        if (!Float.isFinite(next)) return;
        value = row.normalize(next);
        slider.reflect(row.tickOf(value));
        field.setValid(row.accepts(value));
        String text = MonitorSettingsMath.format(value);
        if (!text.equals(field.getValue())) {
            reflecting = true;
            try { field.setValue(text); }
            finally { reflecting = false; }
        }
    }
}
