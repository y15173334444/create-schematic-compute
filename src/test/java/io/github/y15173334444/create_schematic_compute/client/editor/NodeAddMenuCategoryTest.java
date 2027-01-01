package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRoster;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/** 同一布局驱动浮动菜单、侧栏及命中测试。 / Both views and their hit tests use this layout. */
class NodeAddMenuCategoryTest {
    private static final String HOST = "planes:cockpit";
    private static final String GROUP = "planes:aviation";
    private static final String OTHER = "planes:controls";
    private static final String KEY = "category.planes.aviation";
    private static final String ROTOR = "planes:rotor";
    private static final String SERVO = "planes:servo";
    private static final String LEGACY = "planes:legacy";
    private static final String LEVER = "planes:lever";
    private static final String DENIED = "planes:restricted";
    private static final Predicate<NodeType> CUSTOM = type -> type == NodeType.CUSTOM;
    private final NodeAddMenu menu = new NodeAddMenu(null);

    @BeforeEach
    void register() {
        CustomNodeRoster.declareHostKey(HOST);
        register(ROTOR, "周期变距 / Cyclic Pitch");
        register(SERVO, "物理轴承 / Physics Bearing");
        register(LEGACY, "Legacy");
        register(LEVER, "Lever");
        register(DENIED, "Hidden bearing");
        for (String id : List.of(ROTOR, SERVO, LEGACY, LEVER)) CustomNodes.admitToHost(id, HOST);
        // 同译名仍是不同分类，登记顺序也不应影响显示顺序。
        // Distinct IDs may share a label. Register in reverse display order.
        CustomNodes.registerCategory(OTHER, KEY, LEVER);
        CustomNodes.registerCategory(GROUP, KEY, SERVO, DENIED, ROTOR);
        menu.setRosterHost(HOST);
    }

    private void register(String id, String title) {
        CustomNodes.register(new CustomNodeType(id, title, List.of("x"), List.of("y")), null);
    }

    @AfterEach
    void cleanup() {
        CustomNodeRoster.clearForTests();
        CustomNodeRegistry.clearForTests();
    }

    private static List<String> headers(NodeAddMenu.Layout layout) {
        return layout.headers().stream().map(NodeAddMenu.PlacedHeader::key).toList();
    }

    private static List<String> entries(NodeAddMenu.Layout layout) {
        return layout.entries().stream().map(NodeAddMenu.PlacedEntry::customId).toList();
    }

    @Test
    void groupsFollowCustomWithoutMovingVectorOrDuplicatingLegacyEntries() {
        Predicate<NodeType> visible = type -> CUSTOM.test(type) || type == NodeType.VEC3_ADD;
        var closed = menu.buildLayout(visible, false);
        assertEquals(List.of("CUSTOM", GROUP, OTHER, "VECTOR"), headers(closed));
        assertEquals(KEY, closed.headers().get(1).translationKey());
        assertTrue(closed.entries().isEmpty());
        menu.toggleCategory(GROUP);
        var open = menu.buildLayout(visible, false);
        assertEquals(List.of(ROTOR, SERVO), entries(open));
        assertEquals(28, open.contentH() - closed.contentH());
        assertEquals(28f, open.headers().get(2).y() - closed.headers().get(2).y());
        menu.toggleCategory(NodeCategory.CUSTOM.name());
        menu.toggleCategory(OTHER);
        assertEquals(List.of(LEGACY, ROTOR, SERVO, LEVER),
            entries(menu.buildLayout(CUSTOM, false)));
    }

    @Test
    void pinnedPreviewsAndCompactRowsShareOneFilteredOrderAndIndependentExpansion() {
        menu.toggleCategory(GROUP);
        menu.toggleMenuColumns();
        var tiles = menu.buildLayout(CUSTOM, true);
        assertEquals(entries(menu.buildLayout(CUSTOM, false)), entries(tiles));
        assertEquals(2, tiles.entries().size());
        var first = tiles.entries().getFirst();
        var last = tiles.entries().getLast();
        assertTrue(first.previewZoom() > 0 && last.previewZoom() > 0);
        assertEquals(first.y(), last.y());
        assertTrue(last.x() > first.x());
        assertTrue(tiles.headers().getLast().y() >= first.y() + first.h());
        menu.toggleCategory(GROUP);
        menu.toggleCategory(OTHER);
        assertEquals(List.of(LEVER), entries(menu.buildLayout(CUSTOM, true)));
    }

    @Test
    void emptySectionsAndDeniedNodesStayHiddenOnBothAdmissionPaths() {
        String rotorOnly = "planes:rotor_host";
        CustomNodeRoster.declareHostKey(rotorOnly);
        CustomNodes.admitToHost(ROTOR, rotorOnly);
        menu.toggleCategory(GROUP);
        menu.setRosterHost(rotorOnly);
        var layout = menu.buildLayout(CUSTOM, false);
        assertEquals(List.of(GROUP), headers(layout));
        assertEquals(List.of(ROTOR), entries(layout));
        assertTrue(menu.buildLayout(type -> false, false).headers().isEmpty());
        menu.setRosterHost(null);
        assertTrue(menu.buildLayout(CUSTOM, false).headers().isEmpty());
        menu.setRosterHost(HOST);
        CustomNodeRegistry.clearForTests();
        assertTrue(menu.buildLayout(CUSTOM, false).headers().isEmpty());
    }

    @Test
    void searchChecksNodeTitlesOnceEvenWhenEveryGroupIsCollapsed() {
        menu.setMenuSearchText("BEARING");
        var layout = menu.buildLayout(CUSTOM, false);
        assertTrue(layout.headers().isEmpty());
        assertEquals(List.of(SERVO), entries(layout));
        assertTrue(menu.buildLayout(type -> false, false).entries().isEmpty());
        menu.setMenuSearchText("周期");
        assertEquals(List.of(ROTOR), entries(menu.buildLayout(CUSTOM, true)));
        menu.setMenuSearchText("Le");
        assertEquals(List.of(LEGACY, LEVER), entries(menu.buildLayout(CUSTOM, false)));
    }

    @Test
    void panelRestoresStableIdsAndStillAcceptsLegacyBuiltinOrdinals() {
        menu.toggleCategory(NodeCategory.CUSTOM.name());
        menu.toggleCategory(GROUP);
        var state = new CompoundTag();
        menu.capturePanel(state);
        assertArrayEquals(new int[]{NodeCategory.CUSTOM.ordinal()}, state.getIntArray("categories"));
        var restored = new NodeAddMenu(null);
        restored.setRosterHost(HOST);
        restored.applyPanel(state);
        assertEquals(List.of(LEGACY, ROTOR, SERVO), entries(restored.buildLayout(CUSTOM, false)));
        state.remove("addonCategories");
        restored.applyPanel(state);
        assertEquals(List.of(LEGACY), entries(restored.buildLayout(CUSTOM, false)));
    }
}
