package io.github.y15173334444.create_schematic_compute.creative;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * 模组并行构造时只登记 ID，创造页构建和客户端排版共用有序快照。
 * Store only IDs during parallel mod construction. Tab population and layout share one ordered snapshot.
 */
public final class CreativeSectionRegistry {
    public static final CreativeSectionRegistry INSTANCE = new CreativeSectionRegistry();
    public static final ResourceLocation MAIN_BANNER = ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "banner");

    public record Section(ResourceLocation id, int order, ResourceLocation banner, List<ResourceLocation> items) {}

    private volatile List<Section> sections = List.of();

    CreativeSectionRegistry() {}

    public List<Section> sections() {
        return sections;
    }

    public synchronized void register(ResourceLocation id, int order, ResourceLocation banner, ResourceLocation... items) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(banner);
        List<ResourceLocation> ids = List.of(items);
        if (ids.isEmpty() || new HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("Expected distinct items in creative section " + id);
        }
        if (id.getNamespace().equals(SchematicCompute.MOD_ID) || banner.equals(MAIN_BANNER)) {
            throw new IllegalArgumentException("Reserved CSC section or banner in " + id);
        }
        for (ResourceLocation item : ids) {
            if (item.getNamespace().equals(SchematicCompute.MOD_ID) || item.equals(ResourceLocation.withDefaultNamespace("air"))) {
                throw new IllegalArgumentException("Reserved item " + item + " in creative section " + id);
            }
        }
        for (Section existing : sections) {
            if (existing.id().equals(id) || existing.banner().equals(banner)
                    || !Collections.disjoint(existing.items(), ids)) {
                throw new IllegalArgumentException("Conflicting creative sections " + existing.id() + " and " + id);
            }
        }
        List<Section> next = new ArrayList<>(sections);
        next.add(new Section(id, order, banner, ids));
        next.sort(Comparator.comparingInt(Section::order).thenComparing(section -> section.id().toString()));
        sections = List.copyOf(next);
    }
}
