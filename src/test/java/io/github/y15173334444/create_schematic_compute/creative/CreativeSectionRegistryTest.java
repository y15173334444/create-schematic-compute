package io.github.y15173334444.create_schematic_compute.creative;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CreativeSectionRegistryTest {
    private final CreativeSectionRegistry registry = new CreativeSectionRegistry();

    private static ResourceLocation id(String path) {
        return ResourceLocation.parse("example:" + path);
    }

    @Test
    void parallelModConstructionOrderDoesNotDetermineTheTabOrder() {
        ResourceLocation[] items = {id("one"), id("two")};
        registry.register(id("z"), 100, id("z_banner"), items);
        var before = registry.sections();
        items[0] = id("changed");
        registry.register(id("a"), 100, id("a_banner"), id("three"));
        registry.register(id("b"), -1, id("b_banner"), id("four"));

        assertEquals(List.of(id("b"), id("a"), id("z")),
                registry.sections().stream().map(CreativeSectionRegistry.Section::id).toList());
        assertEquals(1, before.size());
        assertEquals(List.of(id("one"), id("two")), before.getFirst().items());
        assertThrows(UnsupportedOperationException.class, () -> before.getFirst().items().clear());
        assertThrows(UnsupportedOperationException.class, () -> registry.sections().clear());
    }

    @Test
    void invalidRegistrationDoesNotClaimItemsOrBanners() {
        registry.register(id("one"), 0, id("header"), id("gear"));
        var before = registry.sections();
        assertThrows(IllegalArgumentException.class, () -> registry.register(id("two"), 0, id("next")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(id("one"), 0, id("next"), id("wing")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(id("two"), 0, id("header"), id("wing")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(id("two"), 0, id("next"), id("wing"), id("gear")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(id("two"), 0, id("next"), id("wing"), id("wing")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(id("two"), 0, id("next"),
                ResourceLocation.parse("create_schematic_compute:portable_terminal")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(id("two"), 0, id("next"),
                ResourceLocation.parse("minecraft:air")));
        assertSame(before, registry.sections());
        registry.register(id("two"), 0, id("next"), id("wing"));
        assertEquals(2, registry.sections().size());
    }
}
