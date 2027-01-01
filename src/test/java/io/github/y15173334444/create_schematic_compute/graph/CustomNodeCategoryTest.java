package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** 附属展示分类的登记、隔离和清理。 / Addon display category registration, isolation and cleanup. */
class CustomNodeCategoryTest {

    private static final String FLIGHT = "groupdemo:flight/controls";
    private static final String ENGINE = "groupdemo:engine";
    private static final String KEY = "category.groupdemo.flight";
    private static final String A = "groupdemo:stick";
    private static final String B = "groupdemo:pedals";
    private static final String C = "groupdemo:throttle";
    private static final String OTHER = "groupdemo_extra:stick";

    private static void register(String id) {
        CustomNodes.register(new CustomNodeType(id, id, List.of(), List.of()), null);
    }

    @BeforeEach
    void registerNodes() {
        for (String id : List.of(A, B, C, OTHER)) register(id);
    }

    @AfterEach
    void cleanup() {
        CustomNodeRegistry.unregisterProvider("groupdemo");
        CustomNodeRegistry.unregisterProvider("groupdemo_extra");
    }

    @Test
    void categoriesAreOptionalAndIndependentOfAdmissionAndEvaluation() {
        var roster = CustomNodeRoster.forHost(CustomNodes.HOST_BLUEPRINT);
        long generation = CustomNodeRegistry.providerGeneration();
        CustomNodes.registerCategory(FLIGHT, KEY, A, B);
        assertEquals(new CustomNodeRegistry.Category(FLIGHT, KEY), CustomNodeRegistry.categoryOf(A));
        assertEquals(CustomNodeRegistry.categoryOf(A), CustomNodeRegistry.categoryOf(B));
        assertNull(CustomNodeRegistry.categoryOf(C));
        assertNull(CustomNodeRegistry.categoryOf(null));
        assertNull(CustomNodeRegistry.categoryOf("groupdemo:missing"));

        CustomNodes.registerCategory(ENGINE, "category.groupdemo.engine", C);
        assertEquals(ENGINE, CustomNodeRegistry.categoryOf(C).id());
        assertEquals(roster, CustomNodeRoster.forHost(CustomNodes.HOST_BLUEPRINT));
        assertEquals(generation, CustomNodeRegistry.providerGeneration());
    }

    @Test
    void invalidRequestsLeaveMembersAndCategoryIdAvailable() {
        for (String id : new String[]{null, "", "plain", ":flight", "groupdemo:", "groupdemo:A",
                "groupdemo:a:b", "groupdemo:bad id"}) {
            assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerCategory(id, KEY, A));
        }
        for (String key : new String[]{null, "", "  "})
            assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerCategory(FLIGHT, key, A));
        assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerCategory(FLIGHT, KEY));
        assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerCategory(FLIGHT, KEY, (String[]) null));
        for (String bad : new String[]{null, "groupdemo:missing", OTHER, A}) {
            assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerCategory(FLIGHT, KEY, A, bad));
            assertNull(CustomNodeRegistry.categoryOf(A));
        }
        assertNull(CustomNodeRegistry.categoryOf(OTHER));
        CustomNodes.registerCategory(FLIGHT, KEY, A);
    }

    @Test
    void conflictsNeitherReplaceNorPartiallyExtendCategories() {
        CustomNodes.registerCategory(FLIGHT, KEY, A, B);
        assertThrows(IllegalStateException.class, () -> CustomNodes.registerCategory(FLIGHT, "other.key", C));
        assertThrows(IllegalStateException.class, () -> CustomNodes.registerCategory(ENGINE, "other.key", C, B));
        assertNull(CustomNodeRegistry.categoryOf(C));
        assertEquals(new CustomNodeRegistry.Category(FLIGHT, KEY), CustomNodeRegistry.categoryOf(B));
        CustomNodes.registerCategory(ENGINE, "other.key", C);
    }

    @Test
    void providerRemovalReleasesOnlyItsOwnCategoriesAndClearReleasesAll() {
        CustomNodes.registerCategory(FLIGHT, KEY, A, B);
        CustomNodes.registerCategory("groupdemo_extra:flight", KEY, OTHER);
        CustomNodeRegistry.unregisterProvider("groupdemo");
        assertNull(CustomNodeRegistry.categoryOf(A));
        assertNull(CustomNodeRegistry.categoryOf(B));
        assertEquals("groupdemo_extra:flight", CustomNodeRegistry.categoryOf(OTHER).id());
        register(A);
        CustomNodes.registerCategory(FLIGHT, KEY, A);

        CustomNodeRegistry.clearForTests();
        assertNull(CustomNodeRegistry.categoryOf(A));
        assertNull(CustomNodeRegistry.categoryOf(OTHER));
        register(A);
        CustomNodes.registerCategory(FLIGHT, KEY, A);
    }

    @Test
    void concurrentDeclarationsWithOneSharedNodeHaveOneCompleteWinner() throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var left = pool.submit(() -> tryRegister(start, FLIGHT, A));
            var right = pool.submit(() -> tryRegister(start, ENGINE, C));
            boolean flightWon = left.get();
            assertNotEquals(flightWon, right.get());
            assertEquals(flightWon ? FLIGHT : ENGINE, CustomNodeRegistry.categoryOf(B).id());
            assertEquals(CustomNodeRegistry.categoryOf(B), CustomNodeRegistry.categoryOf(flightWon ? A : C));
            assertNull(CustomNodeRegistry.categoryOf(flightWon ? C : A));
        }
    }

    private static boolean tryRegister(CyclicBarrier start, String categoryId, String first) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            CustomNodes.registerCategory(categoryId, KEY, first, B);
            return true;
        } catch (IllegalStateException conflict) {
            return false;
        }
    }
}
