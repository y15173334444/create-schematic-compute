package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class EditorSettingsColorDraftTest {
    private final AtomicReference<int[]> preview = new AtomicReference<>();
    private final AtomicInteger writes = new AtomicInteger();
    private final AtomicBoolean writable = new AtomicBoolean(true);
    private final EditorSettingsColorDraft draft = new EditorSettingsColorDraft(
        new int[] {1, 2}, new int[] {9, 8}, preview::set, () -> {
            writes.incrementAndGet();
            return writable.get();
        });

    @Test
    void previewAndRestoreDoNotPersist() {
        draft.change(0, 3);
        assertArrayEquals(new int[] {3, 2}, preview.get());
        assertTrue(draft.dirty());
        draft.defaults();
        assertArrayEquals(new int[] {9, 8}, preview.get());
        draft.discard();
        assertArrayEquals(new int[] {1, 2}, preview.get());
        assertFalse(draft.dirty());
        assertEquals(0, writes.get());
    }

    @Test
    void saveBecomesTheNextRollbackPoint() {
        draft.change(0, 3);
        assertTrue(draft.save());
        assertTrue(draft.save());
        assertEquals(1, writes.get());
        draft.change(1, 5);
        draft.discard();
        assertArrayEquals(new int[] {3, 2}, preview.get());
    }

    @Test
    void saveFailureRetainsDraftAndOriginalRollbackPoint() {
        writable.set(false);
        draft.change(1, 7);
        assertFalse(draft.save());
        assertTrue(draft.saveFailed());
        assertTrue(draft.dirty());
        assertEquals(7, draft.color(1));
        draft.discard();
        assertFalse(draft.saveFailed());
        assertArrayEquals(new int[] {1, 2}, preview.get());
    }

    @Test
    void manuallyReturningToSavedColorsClearsDirtyState() {
        draft.change(0, 3);
        draft.change(0, 1);
        assertFalse(draft.dirty());
        assertTrue(draft.save());
        assertEquals(0, writes.get());
    }
}
