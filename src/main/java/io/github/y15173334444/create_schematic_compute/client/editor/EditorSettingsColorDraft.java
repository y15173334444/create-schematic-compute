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

    EditorSettingsColorDraft(int[] current, int[] defaults, Consumer<int[]> preview, BooleanSupplier persist) {
        this.saved = current.clone();
        this.working = current.clone();
        this.defaults = defaults.clone();
        this.preview = preview;
        this.persist = persist;
    }

    int color(int idx) { return working[idx]; }
    boolean dirty() { return !Arrays.equals(saved, working); }
    boolean saveFailed() { return saveFailed; }

    void change(int idx, int color) {
        if (working[idx] == color) return;
        working[idx] = color;
        publishPreview();
    }

    void defaults() {
        if (Arrays.equals(working, defaults)) return;
        working = defaults.clone();
        publishPreview();
    }

    void discard() {
        if (dirty()) {
            working = saved.clone();
            publishPreview();
        }
        saveFailed = false;
    }

    boolean save() {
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
