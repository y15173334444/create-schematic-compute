package io.github.y15173334444.create_schematic_compute.client.editor;

import static io.github.y15173334444.create_schematic_compute.client.EditorTheme.SEED_BASE;
import static io.github.y15173334444.create_schematic_compute.client.SystemTheme.ACCENT;
import static io.github.y15173334444.create_schematic_compute.client.SystemTheme.BASE;
import static io.github.y15173334444.create_schematic_compute.client.SystemTheme.PRIMARY;
import static io.github.y15173334444.create_schematic_compute.client.SystemTheme.SECONDARY;

/**
 * 按用途组织可编辑的调色板条目，不改变配置中的索引。
 * Group the editable palette entries by purpose without changing config indices.
 *
 * <p>SYSTEM 组 = 系统主题的四个种子（状态向量尾部的下标）。系统角色本身不在任何分组里：它们由种子派生，
 * 不逐槽编辑。NODES 组 = 20 个节点色槽，机制不变。
 * The SYSTEM group holds the system theme's four seeds (the trailing indexes of the state vector).
 * The system roles themselves belong to no group — they are derived from the seeds and never
 * edited per slot. The NODES group holds the 20 node slots, whose mechanism is unchanged.</p>
 */
enum EditorSettingsColorGroup {
    SYSTEM("group_interface", SEED_BASE + BASE, SEED_BASE + PRIMARY, SEED_BASE + SECONDARY, SEED_BASE + ACCENT),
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
