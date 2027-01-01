package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.editor.AbstractGraphScreen;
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
import net.minecraft.nbt.IntTag;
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

    @Test void idleSharesOnlyTheClockUntilWakeRevealsTheOriginalGraph() throws Exception {
        var panel = new Panel();
        var graph = panel.getGraph();
        var original = panel.capturePresentation(0L);
        assertEquals(Set.of("graph"), original.state().getAllKeys());

        // 用合成时刻驱动真实面板的待机时钟。 / Drive the panel's own idle clock with synthetic times.
        var field = AbstractGraphScreen.class.getDeclaredField("idle");
        field.setAccessible(true);
        var idle = field.get(panel);
        var activity = idle.getClass().getDeclaredMethod("activity", long.class);
        var frame = idle.getClass().getDeclaredMethod("frame", long.class, boolean.class);
        activity.setAccessible(true);
        frame.setAccessible(true);
        activity.invoke(idle, 0L);
        long start = 120_000_000_000L;
        frame.invoke(idle, start, true);
        long wake = start + 23_000_000_000L;
        var sample = panel.capturePresentation(wake);
        assertEquals(Kind.GRAPH, sample.kind());
        assertEquals(Set.of("idle"), sample.state().getAllKeys());
        assertEquals(IntTag.valueOf(23_000), sample.state().get("idle"));
        assertSame(graph, panel.getGraph());
        assertEquals(CAMERA, panel.currentCamera());
        var view = new ArPanelViewState().publish(800, 480, .2f, .4f, sample, false, wake);
        assertEquals(.2f, view.u());
        assertEquals(.4f, view.v());

        assertTrue((boolean) activity.invoke(idle, wake));
        var dip = panel.capturePresentation(wake + 125_000_000L);
        assertEquals(Set.of("idle", "wake"), dip.state().getAllKeys());
        assertEquals(IntTag.valueOf(23_125), dip.state().get("idle"));
        assertEquals(IntTag.valueOf(125), dip.state().get("wake"));
        var reveal = panel.capturePresentation(wake + 250_000_000L);
        assertEquals(Set.of("graph", "wake"), reveal.state().getAllKeys());
        assertEquals(IntTag.valueOf(250), reveal.state().get("wake"));
        assertEquals(original.state().get("graph"), reveal.state().get("graph"));
        assertEquals(original, panel.capturePresentation(wake + 550_000_000L));
        assertSame(panel, Minecraft.getInstance().screen);
        assertSame(graph, panel.getGraph());
        assertEquals(CAMERA, panel.currentCamera());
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
        var sample = panel.capturePresentation(1);
        assertEquals(Kind.GRAPH, sample.kind());
        assertEquals(Set.of("settings"), sample.state().getAllKeys());
        var sender = new ArPanelViewState();
        var receiver = new ArPanelViewState();
        var first = sender.publish(800, 480, .2f, .4f, sample, false, 1);
        assertTrue(receiver.receive(first, 1));
        var pointer = sender.publish(800, 480, .7f, .4f, panel.capturePresentation(2), false, 2);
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
        var restored = panel.capturePresentation(3);
        assertTrue(restored.state().contains("graph"));
        assertFalse(restored.state().contains("settings"));
    }
}
