package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 节点指南的纯逻辑：按 {@link NodeCategory} 分组、搜索匹配、以及某一刻列表里可见的行（组头 + 条目）。
 * 不含任何绘制，文案由调用方以函数注入，可无头测。
 * The node guide's pure logic: grouping by {@link NodeCategory}, search matching, and the rows
 * visible in the list at a given moment (headers + items). No drawing; the caller injects the
 * localized text as functions, so it is headless-testable.
 */
final class EditorSettingsGuideIndex {

    /** 一组：分类（null = 落不进任何分类的「其他」）与组内类型。
     *  A group: its category (null = the "other" bucket for types outside every category) and the types in it. */
    record Group(NodeCategory category, List<NodeType> types) { }

    /** 行的类别：组头或条目。 / What a row is: a group header or an item. */
    enum Kind { HEADER, ITEM }

    /** 列表里的一行；组头的 type 为 null。 / One list row; type is null for a header. */
    record Row(Kind kind, Group group, NodeType type) { }

    private EditorSettingsGuideIndex() {}

    /** 全部分组：分类按枚举序，组内按 NodeType 枚举序，空组不出现；「其他」只在非空时排在最后。
     *  All groups: categories in enum order, types in NodeType order, empty groups left out; the
     *  "other" group comes last and only when non-empty. */
    static List<Group> groups(List<NodeType> types) {
        var byCategory = new EnumMap<NodeCategory, List<NodeType>>(NodeCategory.class);
        for (var category : NodeCategory.values()) byCategory.put(category, new ArrayList<>());
        var other = new ArrayList<NodeType>();
        for (var type : types) {
            var category = NodeCategory.of(type);
            (category == null ? other : byCategory.get(category)).add(type);
        }
        var out = new ArrayList<Group>();
        for (var entry : byCategory.entrySet()) {
            if (!entry.getValue().isEmpty()) out.add(new Group(entry.getKey(), List.copyOf(entry.getValue())));
        }
        if (!other.isEmpty()) out.add(new Group(null, List.copyOf(other)));
        return out;
    }

    /** 搜索匹配：空白分隔的每个词都要出现在 本地化名称 / 枚举名 / 说明 里（不区分大小写）；空查询匹配一切。
     *  Search match: every whitespace-separated word must occur in the localized name, the enum
     *  name or the description (case-insensitive); an empty query matches everything. */
    static boolean matches(NodeType type, String query, Function<NodeType, String> name,
                           Function<NodeType, String> description) {
        String normalized = normalize(query);
        if (normalized.isEmpty()) return true;
        String haystack = normalize(name.apply(type) + "\n" + type.name() + "\n" + description.apply(type));
        for (String word : normalized.split("\\s+")) {
            if (!word.isEmpty() && !haystack.contains(word)) return false;
        }
        return true;
    }

    /** 此刻可见的行。有搜索词时所有分组展开、没有命中的分组隐藏；否则按折叠状态（「其他」不可折叠）。
     *  The rows visible right now. With a search term every group opens and groups without a hit
     *  disappear; otherwise the collapsed set decides (the "other" group cannot collapse). */
    static List<Row> rows(List<Group> groups, String query, Set<NodeCategory> collapsed, Predicate<NodeType> shown) {
        var out = new ArrayList<Row>();
        for (var group : groups) {
            var visible = new ArrayList<NodeType>();
            for (var type : group.types()) if (shown.test(type)) visible.add(type);
            if (visible.isEmpty()) continue;
            out.add(new Row(Kind.HEADER, group, null));
            // 折叠的组只留组头。 / A folded group keeps only its header.
            if (!folded(group, query, collapsed)) for (var type : visible) out.add(new Row(Kind.ITEM, group, type));
        }
        return out;
    }

    /** 组此刻是否折叠：有搜索词或属于「其他」时永远算展开。 / Whether a group is folded right now:
     *  a search term or the "other" bucket always counts as open. */
    static boolean folded(Group group, String query, Set<NodeCategory> collapsed) {
        return group.category() != null && normalize(query).isEmpty() && collapsed.contains(group.category());
    }

    /** 折叠 / 展开一组；「其他」没有组头开关。 / Toggles one group; the "other" group has no header switch. */
    static boolean toggle(Set<NodeCategory> collapsed, Group group) {
        if (group.category() == null) return false;
        if (!collapsed.add(group.category())) collapsed.remove(group.category());
        return true;
    }

    private static String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT);
    }
}
