package io.github.y15173334444.create_schematic_compute.client.editor;

/** 按用途组织色槽，不改变配置中的索引。 / Group palette slots by purpose without changing config indices. */
enum EditorSettingsColorGroup {
    INTERFACE("group_interface", 19, 20, 21, 22, 23, 24, 25, 12, 13, 15, 16),
    NODES("group_nodes", 0, 1, 2, 3, 4, 14, 11, 5, 17, 6, 18, 7, 8, 9, 10, 26, 27, 28, 29, 30);

    final String key;
    private final int[] slots;

    EditorSettingsColorGroup(String key, int... slots) {
        this.key = key;
        this.slots = slots;
    }

    int size() { return slots.length; }
    int slot(int row) { return slots[row]; }
}
