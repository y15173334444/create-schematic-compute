package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static io.github.y15173334444.create_schematic_compute.client.editor.AddFixture.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** 教程旁观快照的往返、课程键、remote 时钟与隔离。 / Round trip, course keys, the remote clock and isolation. */
class ArTutorialPresentationTest {

    /** 只当尺寸载体的空屏，与旁观侧 SpectatorScreen 同款。 / A size-carrier screen, like the spectator's. */
    private static Screen carrier() {
        return new Screen(Component.empty()) {};
    }

    private static TutorialController openController() {
        var controller = new TutorialController(carrier());
        controller.open(false, ADD);
        assertTrue(controller.active());
        return controller;
    }

    @Test
    void courseKeysResolveForBuiltinsChainsAndCustomIds() {
        assertEquals("add", ArTutorialPresentation.courseKey(ADD));
        assertSame(ADD, ArTutorialPresentation.course("add"));
        // 信号课按链顺延：同一类型三个示例各占一个键。 / Signal chains own one key per example.
        NodeTutorial first = TutorialRegistry.builtIn(NodeType.PRIVATE_IN);
        NodeTutorial second = SignalTutorials.next(first);
        NodeTutorial third = SignalTutorials.next(second);
        assertNotNull(first);
        assertNotNull(second);
        assertNotNull(third);
        assertNull(SignalTutorials.next(third));
        assertEquals("private_in", ArTutorialPresentation.courseKey(first));
        assertEquals("private_in#1", ArTutorialPresentation.courseKey(second));
        assertEquals("private_in#2", ArTutorialPresentation.courseKey(third));
        assertSame(second, ArTutorialPresentation.course("private_in#1"));
        // 未注册的自定义键解析为空，调用方回退实时图。 / An unregistered custom key resolves to nothing.
        assertNull(ArTutorialPresentation.course("custom:missing:addon"));
        assertNull(ArTutorialPresentation.course("no_such_type"));
        assertNull(ArTutorialPresentation.course("add#bogus"));
    }

    @Test
    void captureApplyRoundTripIsLossless() {
        var controller = openController();
        var lesson = controller.lesson();
        // 推进到练习并接一根线，让接线表进入快照。 / Reach practice and land a wire so the table is non-trivial.
        for (var line : ADD.intro()) lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        lesson.connect(FIVE, A);
        assertEquals(FIVE, lesson.source(A));

        // 画布侧制造瞬时态：按下平移并拖动镜头。 / Give the canvas a transient: press to pan and move the camera.
        var overlay = controller.overlay();
        overlay.layout(640, 360);
        overlay.click(120, 120, GLFW_MOUSE_BUTTON_LEFT);
        overlay.drag(160, 140, GLFW_MOUSE_BUTTON_LEFT, 40, 20);

        var tag = ArTutorialPresentation.capture(controller);
        assertNotNull(tag);
        assertEquals("add", tag.getString("course"));

        var watch = new TutorialOverlay(carrier(), false, ADD);
        watch.applyRemote(tag);
        var again = new CompoundTag();
        watch.captureRemote(again);
        again.putString("course", tag.getString("course"));
        assertEquals(tag, again);
    }

    @Test
    void remoteClockNeverFlipsPhasesOnItsOwn() {
        var controller = openController();
        var lesson = controller.lesson();
        for (var line : ADD.intro()) lesson.advance();
        assertEquals(DEMO, lesson.phase());
        var tag = ArTutorialPresentation.capture(controller);
        assertNotNull(tag);

        var watch = new TutorialOverlay(carrier(), false, ADD);
        watch.applyRemote(tag);
        // 远超幕长的本地时钟推进只把演示时钟压到幕尾，绝不落线换幕。
        // A local tick far beyond the step only clamps the demo clock at the step's end.
        watch.lesson.tick(600_000);
        assertEquals(DEMO, watch.lesson.phase());
        // 快照重放仍能纠正回操作者状态。 / A fresh snapshot still snaps back to the operator's state.
        watch.applyRemote(tag);
        assertEquals(lesson.phase(), watch.lesson.phase());
        assertEquals(lesson.demoProgress(), watch.lesson.demoProgress(), 1e-9);
    }

    @Test
    void replicaIsolationKeepsPracticeOffTheRealGraphAndLocalPrefs() {
        boolean intro = TutorialPreferences.introSeen();
        boolean hint = TutorialPreferences.hintSeen();
        var controller = openController();
        var tag = ArTutorialPresentation.capture(controller);
        assertNotNull(tag);
        var watch = new ArTutorialPresentation();
        assertTrue(watch.adopt(tag, carrier()));
        // 旁观副本不得写本人的一次性提示/登场偏好。 / The replica never writes the watcher's one-time flags.
        assertEquals(intro, TutorialPreferences.introSeen());
        assertEquals(hint, TutorialPreferences.hintSeen());
        // 练习画布是隔离预览图，不接触宿主图。 / The practice canvas is an isolated preview, never the host graph.
        var canvas = new TutorialCanvas(carrier(), ADD);
        assertTrue(canvas.preview(new TutorialLesson(ADD)).isIsolatedPreview());
    }

    @Test
    void unknownCourseAndMissingTutorialFallBack() {
        var watch = new ArTutorialPresentation();
        var bogus = new CompoundTag();
        bogus.putString("course", "custom:missing:addon");
        bogus.put("lesson", new CompoundTag());
        bogus.put("canvas", new CompoundTag());
        assertFalse(watch.adopt(bogus, carrier()));
        var controller = openController();
        var tag = ArTutorialPresentation.capture(controller);
        assertNotNull(tag);
        assertTrue(watch.adopt(tag, carrier()));
        watch.reset();
        // 清理后必须从头再解析（无残留副本）。 / After reset everything must resolve from scratch.
        assertTrue(watch.adopt(tag, carrier()));
        assertFalse(new ArTutorialPresentation().adopt(bogus, carrier()));
    }
}
