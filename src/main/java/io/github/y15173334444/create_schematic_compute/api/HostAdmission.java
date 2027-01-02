package io.github.y15173334444.create_schematic_compute.api;

import java.util.Set;

/**
 * 有可用类目的宿主默认允许单层封装，显式排除 {@code "encapsulation"} 可禁用。
 * Hosts with a nonempty category set allow one level of encapsulation unless they exclude {@code "encapsulation"}.
 * 第三方宿主的节点准入规则。宿主显式选择允许的类目，再按节点类型 ID 排除个别类型。
 * 排除项使用不带命名空间的内置类型 ID，如 {@code "add"}。
 * {@link HostGraphs#bind} 解析排除项时，遇到未知 ID 会抛出 {@link IllegalArgumentException}。
 * 要准入自定义节点，须选中 {@link HostCategory#CUSTOM}，并通过
 * {@link CustomNodes#admitToHost} 将各自定义节点 ID 加入宿主名单。
 *
 * <p>Node admission rules for a third-party host. Select the allowed categories, then
 * exclude individual types by their bare built-in IDs, such as {@code "add"}.
 * {@link HostGraphs#bind} throws {@link IllegalArgumentException} for an unknown exclusion ID.
 * To admit custom nodes, select {@link HostCategory#CUSTOM} and add each custom node ID to
 * the host's roster via {@link CustomNodes#admitToHost}.</p>
 *
 * @param categories 允许的节点类目 / allowed node categories
 * @param excludedNodeIds 要从这些类目中排除的节点类型 ID / node type IDs excluded from these categories
 */
public record HostAdmission(Set<HostCategory> categories, Set<String> excludedNodeIds) {

    /**
     * 将两个集合分别复制为不可变集合，{@code null} 按空集处理。
     * / Copies each set into an immutable set, treating {@code null} as empty.
     *
     * @param categories 允许的节点类目 / allowed node categories
     * @param excludedNodeIds 要排除的节点类型 ID / node type IDs to exclude
     * @throws NullPointerException 任一集合含 {@code null} 元素
     *  / either set contains a {@code null} element
     */
    public HostAdmission {
        categories = categories == null ? Set.of() : Set.copyOf(categories);
        excludedNodeIds = excludedNodeIds == null ? Set.of() : Set.copyOf(excludedNodeIds);
    }

    /**
     * 创建不准入任何类目的规则，适用于占位宿主。 / Creates a policy for a placeholder host.
     *
     * @return 类目与排除项均为空的规则 / a policy with no allowed categories or exclusions
     */
    public static HostAdmission none() {
        return new HostAdmission(Set.of(), Set.of());
    }

    /**
     * 按类目准入节点。 / Admits nodes by category.
     *
     * @param first 首个允许的类目 / first allowed category
     * @param rest 其余允许的类目，可省略 / additional allowed categories, if any
     * @return 允许指定类目且无排除项的规则 / a policy allowing the specified categories without exclusions
     */
    public static HostAdmission of(HostCategory first, HostCategory... rest) {
        return new HostAdmission(java.util.EnumSet.of(first, rest), Set.of());
    }

    /**
     * 按类目准入节点并排除指定类型。 / Admits nodes by category with individual type exclusions.
     *
     * @param categories 允许的节点类目，{@code null} 按空集处理 / allowed categories, or {@code null} for none
     * @param firstExcluded 首个要排除的节点类型 ID，如 {@code "add"}
     *  / first node type ID to exclude, e.g. {@code "add"}
     * @param moreExcluded 其余要排除的节点类型 ID，可省略 / additional node type IDs to exclude, if any
     * @return 应用指定排除项的准入规则 / a policy for the given categories and exclusions
     */
    public static HostAdmission ofExcluding(Set<HostCategory> categories,
                                            String firstExcluded, String... moreExcluded) {
        var ids = new java.util.LinkedHashSet<String>();
        ids.add(firstExcluded);
        java.util.Collections.addAll(ids, moreExcluded);
        return new HostAdmission(categories, ids);
    }
}
