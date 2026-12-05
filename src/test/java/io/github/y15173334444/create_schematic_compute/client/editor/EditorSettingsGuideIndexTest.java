package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsGuideIndex.Group;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsGuideIndex.Kind;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsGuideIndex.Row;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 节点指南纯逻辑的契约：分组覆盖全部节点且不重不漏、搜索匹配规则、可见行随搜索词与折叠状态变化、
 * 详情面板宽度给列表留足位置。
 * The node guide's pure-logic contract: the groups cover every node exactly once, the search
 * matching rules, the visible rows under a search term and collapsed groups, and a detail pane
 * width that leaves the list enough room.
 */
class EditorSettingsGuideIndexTest {

    private static final java.util.function.Function<NodeType, String> NAME = NodeType::name;
    private static final java.util.function.Function<NodeType, String> DESC =
        t -> t == NodeType.FORMULA ? "自定义公式 f(x)" : "generic node";

    private static boolean matches(NodeType type, String query) {
        return EditorSettingsGuideIndex.matches(type, query, NAME, DESC);
    }

    private static List<Row> rows(String query, Set<NodeCategory> collapsed) {
        var groups = EditorSettingsGuideIndex.groups(List.of(NodeType.values()));
        return EditorSettingsGuideIndex.rows(groups, query, collapsed, t -> matches(t, query));
    }

    @Test
    void groupsCoverEveryNodeTypeExactlyOnceInCategoryOrder() {
        var groups = EditorSettingsGuideIndex.groups(List.of(NodeType.values()));
        int total = 0;
        NodeCategory previous = null;
        for (var group : groups) {
            assertNotNull(group.category(), "full coverage means no \"other\" group");
            if (previous != null) assertTrue(previous.ordinal() < group.category().ordinal(), "category order");
            previous = group.category();
            for (var type : group.types()) {
                assertSame(group.category(), NodeCategory.of(type), type.name());
                total++;
            }
        }
        assertEquals(NodeType.values().length, total);
        assertEquals(NodeCategory.values().length, groups.size(), "every category is in use");
    }

    @Test
    void aSubsetIsGroupedTooAndAnEmptyInputGivesNoGroups() {
        var groups = EditorSettingsGuideIndex.groups(List.of(NodeType.ADD, NodeType.SIN, NodeType.CONST));
        assertEquals(List.of(NodeCategory.VALUES, NodeCategory.MATH_BASIC, NodeCategory.TRIG),
            groups.stream().map(Group::category).toList());
        assertEquals(List.of(NodeType.CONST), groups.get(0).types());
        assertTrue(EditorSettingsGuideIndex.groups(List.of()).isEmpty());
    }

    @Test
    void searchMatchesTheNameTheEnumIdAndTheDescriptionIgnoringCase() {
        assertTrue(matches(NodeType.FORMULA, ""));          // 空查询匹配一切 / an empty query matches everything
        assertTrue(matches(NodeType.FORMULA, "   "));
        assertTrue(matches(NodeType.FORMULA, "formula"));   // 枚举名 / the enum id
        assertTrue(matches(NodeType.FORMULA, "FORmula"));   // 不区分大小写 / case-insensitive
        assertTrue(matches(NodeType.FORMULA, "f(x)"));      // 说明 / the description
        assertFalse(matches(NodeType.ADD, "formula"));
        assertTrue(matches(NodeType.VEC3_LENGTH, "vec3 length")); // 多个词都要命中 / every word must hit
        assertTrue(matches(NodeType.VEC3_LENGTH, "length vec3"));
        assertFalse(matches(NodeType.VEC3_LENGTH, "vec3 nothing"));
    }

    @Test
    void withoutASearchTermCollapsedGroupsShowOnlyTheirHeader() {
        Set<NodeCategory> collapsed = EnumSet.of(NodeCategory.MATH_BASIC);
        var rows = rows("", collapsed);
        int headers = 0, items = 0;
        for (var row : rows) {
            if (row.kind() == Kind.HEADER) {
                headers++;
                if (row.group().category() == NodeCategory.MATH_BASIC) {
                    assertEquals(NodeCategory.MATH_BASIC, row.group().category());
                }
            } else {
                items++;
                assertNotSame(NodeCategory.MATH_BASIC, row.group().category(), "a collapsed group lists no items");
            }
        }
        assertEquals(NodeCategory.values().length, headers);
        assertEquals(NodeType.values().length - NodeCategory.MATH_BASIC.types.size(), items);
        // 全部展开时是「组头 + 条目」的完整清单 / nothing collapsed: the full header + item list
        assertEquals(NodeType.values().length + NodeCategory.values().length, rows("", EnumSet.noneOf(NodeCategory.class)).size());
    }

    @Test
    void aSearchTermOpensEveryGroupAndHidesTheOnesWithoutAHit() {
        Set<NodeCategory> collapsed = EnumSet.allOf(NodeCategory.class); // 全部折叠也不影响搜索 / collapsed state is ignored while searching
        var rows = rows("FORMULA", collapsed);
        assertEquals(List.of(Kind.HEADER, Kind.ITEM), rows.stream().map(Row::kind).toList());
        assertEquals(NodeType.FORMULA, rows.get(1).type());
        assertEquals(NodeCategory.MATH_ADVANCED, rows.get(0).group().category());
        // 没有命中 = 没有行，界面显示空态文案 / no hit = no rows, so the page shows its empty state
        assertTrue(rows("no-such-node", collapsed).isEmpty());
    }

    @Test
    void togglingAGroupFlipsItAndTheOtherBucketCannotToggle() {
        Set<NodeCategory> collapsed = EnumSet.noneOf(NodeCategory.class);
        var groups = EditorSettingsGuideIndex.groups(List.of(NodeType.values()));
        var math = groups.get(1);
        assertTrue(EditorSettingsGuideIndex.toggle(collapsed, math));
        assertTrue(collapsed.contains(NodeCategory.MATH_BASIC));
        assertTrue(EditorSettingsGuideIndex.toggle(collapsed, math));
        assertTrue(collapsed.isEmpty());
        assertFalse(EditorSettingsGuideIndex.toggle(collapsed, new Group(null, List.of(NodeType.CONST))));
    }

    @Test
    void theDetailPaneAlwaysLeavesTheListItsMinimumWidth() {
        // 展开所需的最小可用宽：列表恰好在下限附近；再宽下去面板封顶、列表越来越宽。
        // At the minimum usable width the list sits near its floor; beyond it the pane caps and the list grows.
        int minUsable = EditorSettingsGuideTab.MIN_EXPANDED_W + 26;
        int narrowList = minUsable - 38 - EditorSettingsGuideTab.paneWidth(minUsable);
        assertTrue(narrowList >= 170, "list " + narrowList);
        for (int usable = minUsable; usable <= 1400; usable += 37) {
            int pane = EditorSettingsGuideTab.paneWidth(usable);
            assertTrue(pane <= 520, "pane " + pane);
            assertTrue(usable - 38 - pane >= narrowList, "usable " + usable);
        }
        assertEquals(520, EditorSettingsGuideTab.paneWidth(960));
    }
}
