package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GraphIdleShowcaseTest {
    @Test
    void bothSceneHandoffsReachTheSameDarkFrame() {
        for (double boundary : new double[] {22, 36}) {
            var outgoing = GraphIdleShowcase.Scene.at(boundary - 0.01);
            var handoff = GraphIdleShowcase.Scene.at(boundary);
            var incoming = GraphIdleShowcase.Scene.at(boundary + 0.01);

            assertNotEquals(outgoing.palette(), handoff.palette());
            assertEquals(handoff.palette(), incoming.palette());
            assertEquals(0, handoff.time());
            assertEquals(0, handoff.visibility());
            assertTrue(outgoing.visibility() > 0 && outgoing.visibility() < 0.001);
            assertEquals(outgoing.visibility(), incoming.visibility(), 1e-9);
        }
        assertEquals(1, GraphIdleShowcase.Scene.at(10).visibility());
        assertEquals(1, GraphIdleShowcase.Scene.at(29).visibility());
    }

    @Test
    void captionsFollowTheSceneFadeAndRespectTheirOwnTiming() {
        var arriving = GraphIdleShowcase.Scene.at(22.7);
        assertEquals(arriving.visibility(), arriving.captionOpacity(0, 14), 1e-9);
        var leaving = GraphIdleShowcase.Scene.at(35.3);
        assertEquals(leaving.visibility(), leaving.captionOpacity(0, 14), 1e-9);
        assertEquals(0, GraphIdleShowcase.Scene.at(22).captionOpacity(0, 14));

        assertEquals(1, GraphIdleShowcase.Scene.at(6).captionOpacity(4.5, 8.2));
        assertEquals(0, GraphIdleShowcase.Scene.at(8.5).captionOpacity(4.5, 8.2));
        double fadingText = GraphIdleShowcase.Scene.at(8.1).captionOpacity(4.5, 8.2);
        assertTrue(fadingText > 0 && fadingText < 1);
    }
}
