package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.network.ArPanelCamera;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphSnapshot;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.Kind;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 真正的 AR 子屏和旁观详情通道。 / Exercise the embedded screen and spectator detail channel together. */
class ArPanelSettingsTest {
    private static final ArPanelCamera CAMERA = new ArPanelCamera(-1, 200, -120, .75f);

    static class Silent extends GameNarrator {
        Silent() { super(null); }
        @Override public boolean isActive() { return false; }
    }

    @BeforeAll static void bootstrap() throws Exception {
        NbsEditorOutletFunnelTest.bootstrapHeadlessGui();
        var mc = Minecraft.getInstance();
        mc.setLastInputType(InputType.MOUSE);
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var unsafe = (sun.misc.Unsafe) field.get(null);
        unsafe.putObject(mc, unsafe.objectFieldOffset(Minecraft.class.getDeclaredField("narrator")),
            unsafe.allocateInstance(Silent.class));
    }

    @AfterEach void cleanup() {
        Minecraft.getInstance().screen = null;
        ArPanelContentSurface.releaseAll(null);
    }

    private static final class Panel extends ArGraphScreen {
        Panel() {
            super(BlockPos.ZERO, 108, UUID.randomUUID(), null);
            minecraft = Minecraft.getInstance();
            minecraft.screen = this;
            var graph = new ArPanelGraph(BlockPos.ZERO);
            assertTrue(graph.install(new ArPanelGraphSnapshot(new NodeGraph(), false, "csc:blueprint",
                NodeAllowance.of("csc:blueprint", Set.of(NodeCategory.VALUES)), Map.of(), Map.of()), false));
            confirm(graph);
        }

        @Override ArPanelCamera openingCamera() { return CAMERA; }
        @Override public int canvasWidth() { return 800; }
        @Override public int canvasHeight() { return 480; }
        @Override public void onClose() { fail("settings must not close the AR session"); }
    }

    @Test void openingSettingsKeepsTheHostAndCameraAndSharesOnlyTheCurrentPage() throws Exception {
        var panel = new Panel();
        var graph = panel.getGraph();
        var entry = panel.getEditor().getClass().getDeclaredMethod("openSettingsFromChrome");
        entry.setAccessible(true);
        entry.invoke(panel.getEditor());
        assertSame(panel, Minecraft.getInstance().screen);
        assertFalse(panel.showsDismissButton());
        assertFalse(panel.isPixelEditorOpen());
        assertFalse(panel.canStartPerfTest());
        assertEquals(CAMERA, panel.currentCamera());
        var sample = panel.capturePresentation();
        assertEquals(Kind.GRAPH, sample.kind());
        assertEquals(Set.of("settings"), sample.state().getAllKeys());
        var sender = new ArPanelViewState();
        var receiver = new ArPanelViewState();
        var first = sender.publish(800, 480, .2f, .4f, sample, false, 1);
        assertTrue(receiver.receive(first, 1));
        var pointer = sender.publish(800, 480, .7f, .4f, panel.capturePresentation(), false, 2);
        assertEquals(0, pointer.details().length);
        assertTrue(receiver.receive(pointer, 2));
        assertEquals(sample.state(), receiver.active(1, 2).state());
        assertTrue(panel.handleKeyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        assertTrue(panel.handleKeyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        assertTrue(panel.handleKeyReleased(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        assertSame(panel, Minecraft.getInstance().screen);
        assertSame(graph, panel.getGraph());
        assertEquals(CAMERA, panel.currentCamera());
        assertTrue(panel.showsDismissButton());
        assertTrue(panel.capturePresentation().state().contains("graph"));
        assertFalse(panel.capturePresentation().state().contains("settings"));
    }
}
