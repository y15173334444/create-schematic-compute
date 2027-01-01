package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.creative.CreativeSectionRegistry;
import io.github.y15173334444.create_schematic_compute.creative.CreativeSectionRegistry.Section;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CreativeTabLayoutTest {
    private static ResourceLocation id(String name) {
        return ResourceLocation.parse("addon:" + name);
    }

    private static final Section AVIATION = new Section(id("aviation"), 100, id("banner"),
            List.of(id("rotor"), id("coaxial"), id("bearing")));
    private static final Section EXTRA = new Section(id("extra"), 200, id("extra_banner"), List.of(id("gear")));

    @Test
    void twoBannersAndSixteenItemsFitExactlyFiveRows() {
        var slots = new ArrayList<>(Collections.nCopies(13, "base"));
        slots.addAll(List.of("rotor", "coaxial", "bearing"));
        var rows = CreativeTabLayout.arrange(slots, "", CreativeTabLayoutTest::id, List.of(AVIATION));
        assertEquals(List.of(new CreativeTabLayout.Banner(0, CreativeSectionRegistry.MAIN_BANNER),
                new CreativeTabLayout.Banner(3, AVIATION.banner())), rows);
        assertEquals(39, slots.size());
        assertEquals(Collections.nCopies(9, ""), slots.subList(0, 9));
        assertEquals(Collections.nCopies(13, "base"), slots.subList(9, 22));
        assertEquals(Collections.nCopies(14, ""), slots.subList(22, 36));
        assertEquals(List.of("rotor", "coaxial", "bearing"), slots.subList(36, 39));
    }

    @Test
    void sixthRowStaysHiddenUntilScrolledAndFirstRowDisappears() {
        var slots = new ArrayList<>(Collections.nCopies(13, "base"));
        slots.addAll(List.of("gear", "rotor"));
        var rows = CreativeTabLayout.arrange(slots, "", CreativeTabLayoutTest::id, List.of(AVIATION, EXTRA));
        assertEquals(5, rows.getLast().row());
        assertFalse(rows.getLast().visible(0));
        assertTrue(rows.getLast().visible(1));
        assertFalse(rows.getFirst().visible(1));
        assertTrue(rows.getLast().visible(5));
        assertFalse(rows.getLast().visible(6));
        assertEquals("gear", slots.get(54));
    }

    @Test
    void missingSectionAndFullRowDoNotLeaveGapsOrDiscardVariants() {
        var slots = new ArrayList<>(Collections.nCopies(8, "base"));
        slots.addAll(List.of("gear", "event_item", "gear"));
        var rows = CreativeTabLayout.arrange(slots, "", CreativeTabLayoutTest::id, List.of(AVIATION, EXTRA));
        assertEquals(2, rows.size());
        assertEquals(new CreativeTabLayout.Banner(2, EXTRA.banner()), rows.getLast());
        assertEquals("event_item", slots.get(17));
        assertEquals(List.of("gear", "gear"), slots.subList(27, slots.size()));
    }

    @Test
    void baseOnlyAndEmptyTabsDoNotCreatePhantomRows() {
        var slots = new ArrayList<String>();
        assertTrue(CreativeTabLayout.arrange(slots, "", CreativeTabLayoutTest::id, List.of(AVIATION)).isEmpty());
        slots.add("base");
        var rows = CreativeTabLayout.arrange(slots, "", CreativeTabLayoutTest::id, List.of());
        assertEquals(List.of(new CreativeTabLayout.Banner(0, CreativeSectionRegistry.MAIN_BANNER)), rows);
        assertEquals(10, slots.size());
    }
}
