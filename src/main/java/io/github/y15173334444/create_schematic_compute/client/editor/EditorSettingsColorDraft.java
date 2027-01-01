package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** 一次设置会话的配色草稿；实时预览与显式保存分开。 / A settings-session palette draft; live preview and explicit saving are separate. */
final class EditorSettingsColorDraft {
    private final Consumer<int[]> preview;
    private final BooleanSupplier persist;
    private final int[] defaults;
    private int[] saved;
    private int[] working;
    private boolean saveFailed;
    // 旁观者只知道是否有改动，无需传输上一次已保存的配色。
    // Spectators only need the dirty flag, never a copy of the operator's saved palette.
    private Boolean panelDirty;

    EditorSettingsColorDraft(int[] current, int[] defaults, Consumer<int[]> preview, BooleanSupplier persist) {
        this.saved = current.clone();
        this.working = current.clone();
        this.defaults = defaults.clone();
        this.preview = preview;
        this.persist = persist;
    }

    int color(int idx) { return working[idx]; }
    int[] snapshot() { return working.clone(); }
    boolean panelView() { return panelDirty != null; }
    boolean dirty() { return panelView() ? panelDirty : !Arrays.equals(saved, working); }
    boolean saveFailed() { return saveFailed; }

    /** 仅替换旁观草稿，不触发本机的预览和保存回调。
     *  Replace a spectator draft without invoking local preview or persistence callbacks. */
    void applyPanel(int[] colors, boolean dirty, boolean failed) {
        working = colors.clone();
        panelDirty = dirty;
        saveFailed = failed;
    }

    void change(int idx, int color) {
        if (panelView() || working[idx] == color) return;
        working[idx] = color;
        publishPreview();
    }

    void defaults() {
        if (panelView() || Arrays.equals(working, defaults)) return;
        working = defaults.clone();
        publishPreview();
    }

    void discard() {
        if (panelView()) return;
        if (dirty()) {
            working = saved.clone();
            publishPreview();
        }
        saveFailed = false;
    }

    boolean save() {
        if (panelView()) return false;
        if (!dirty()) return true;
        saveFailed = !persist.getAsBoolean();
        if (!saveFailed) saved = working.clone();
        return !saveFailed;
    }

    private void publishPreview() {
        saveFailed = false;
        preview.accept(working.clone());
    }
}
