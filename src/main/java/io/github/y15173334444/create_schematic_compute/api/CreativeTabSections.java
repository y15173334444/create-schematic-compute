package io.github.y15173334444.create_schematic_compute.api;

import io.github.y15173334444.create_schematic_compute.creative.CreativeSectionRegistry;
import net.minecraft.resources.ResourceLocation;

/**
 * 将附属的物品和横幅加入蓝图计算机的创造物品栏页。
 * <p>Contribute items and a banner to the Create: Schematic Compute creative tab.</p>
 */
public final class CreativeTabSections {
    private CreativeTabSections() {}

    /**
     * 在模组构造时用注册名登记一次。此时可以传入延迟注册物品的 {@code getId()}。
     * 主分区始终在前，空分区隐藏。横幅只在鼠标悬停时播放动画。
     * <p>Register once during mod construction using item IDs, e.g. {@code getId()} on deferred items.
     * CSC comes first. Empty sections are hidden. Animated banners play only on hover.</p>
     *
     * @param id 分区唯一标识 / unique namespaced section ID
     * @param order 从小到大，同值按分区 ID 排序 / ascending order, ties broken by section ID
     * @param banner 独占的 162×18 GUI 精灵，如 {@code my_mod:banner} /
     *               dedicated 162×18 GUI sprite, e.g. {@code my_mod:banner}
     * @param items 按显示顺序排列的物品 ID / item IDs in display order
     * @throws IllegalArgumentException 空列表、重复、保留或冲突的 ID /
     *                                  empty item list, duplicate, reserved or conflicting IDs
     */
    public static void register(ResourceLocation id, int order, ResourceLocation banner, ResourceLocation... items) {
        CreativeSectionRegistry.INSTANCE.register(id, order, banner, items);
    }
}
