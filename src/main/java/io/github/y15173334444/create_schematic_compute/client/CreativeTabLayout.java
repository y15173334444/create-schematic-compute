package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.creative.CreativeSectionRegistry;
import io.github.y15173334444.create_schematic_compute.creative.CreativeSectionRegistry.Section;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** 原版创造栏的 9×5 窗口。 / Vanilla's nine-column, five-row creative viewport. */
final class CreativeTabLayout {
    static final int COLUMNS = 9;
    static final int VISIBLE_ROWS = 5;

    record Banner(int row, ResourceLocation sprite) {
        boolean visible(int firstRow) {
            return row >= firstRow && row < firstRow + VISIBLE_ROWS;
        }
    }

    private CreativeTabLayout() {}

    /**
     * 依据实际可见物品分组，保留事件追加的物品与同物品的不同组件。行尾只在下一分区前补齐。
     * Group actual stacks, preserving event additions and component variants. Pad only between sections.
     */
    static <T> List<Banner> arrange(List<T> slots, T empty, Function<T, ResourceLocation> itemId,
                                    List<Section> sections) {
        Map<ResourceLocation, List<T>> owners = new HashMap<>();
        List<List<T>> groups = new ArrayList<>();
        List<T> main = new ArrayList<>();
        for (Section section : sections) {
            List<T> group = new ArrayList<>();
            groups.add(group);
            for (var id : section.items()) owners.put(id, group);
        }
        for (T stack : slots) {
            owners.getOrDefault(itemId.apply(stack), main).add(stack);
        }

        slots.clear();
        List<Banner> banners = new ArrayList<>();
        append(slots, empty, banners, CreativeSectionRegistry.MAIN_BANNER, main);
        for (int i = 0; i < sections.size(); i++) {
            append(slots, empty, banners, sections.get(i).banner(), groups.get(i));
        }
        return banners;
    }

    private static <T> void append(List<T> slots, T empty, List<Banner> banners, ResourceLocation sprite, List<T> items) {
        if (items.isEmpty()) return;
        while (slots.size() % COLUMNS != 0) slots.add(empty);
        banners.add(new Banner(slots.size() / COLUMNS, sprite));
        slots.addAll(Collections.nCopies(COLUMNS, empty));
        slots.addAll(items);
    }
}
