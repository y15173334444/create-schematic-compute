package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 五拍对照表与临时图的布局和手势边界。 / Layout and gesture boundaries for the five-tick comparison. */
class TutorialProbeTableTest {
    private static final List<NodeType> LESSONS = List.of(WORLD_VIEW, ATTITUDE, FORWARD, ACCELERATION, VELOCITY, SPLIT,
        TARGET_OUT, DEBUG_SIGNAL_GEN, DEBUG_PROBE, STRESS, RPM, MUSIC);

    @Test
    void headerAndFiveColumnsFitWithoutMovingPinsWhenResultsAppear() {
        for (var type : LESSONS) {
            var course = TutorialRegistry.builtIn(type);
            var table = InputTutorials.table(course);
            var canvas = new TutorialCanvas(null, course);
            for (var layout : List.of(new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480))) {
                var area = layout.canvas();
                int graphHeight = table.layout(area);
                assertEquals(area.bottom(), table.bounds().bottom());
                assertEquals(area.y() + graphHeight, table.bounds().y());
                assertTrue(graphHeight > area.h() / 2);
                assertTrue(table.column(0).w() >= 40);
                for (int i = 1; i <= 5; i++) {
                    var col = table.column(i);
                    assertEquals(table.column(i - 1).right(), col.x());
                    // 最宽的运动样本为 -0.25。 / Reserve space for the widest sample, -0.25.
                    assertTrue(col.w() >= 27 && col.right() <= area.right());
                }
                canvas.layout(area.x(), area.y(), area.w(), area.h());
                var lesson = new TutorialLesson(course);
                lesson.skipPanel();
                canvas.preview(lesson);
                var wire = course.demo().getFirst().wire();
                var start = canvas.output(wire.from());
                var end = canvas.input(wire.to());
                assertTrue(area.has(start.x(), start.y()) && start.y() < table.bounds().y());
                assertTrue(area.has(end.x(), end.y()) && end.y() < table.bounds().y());
                assertNull(table.current(lesson));
                for (var line : course.intro()) lesson.advance();
                lesson.skipDemo();
                canvas.preview(lesson);
                assertNotNull(table.current(lesson));
                assertEquals(start, canvas.output(wire.from()));
                assertEquals(end, canvas.input(wire.to()));
                lesson.replay();
                canvas.preview(lesson);
                assertNull(table.current(lesson));
            }
        }
    }

    @Test
    void theTableCannotPanZoomOrReceiveWiresAndHidesWhenTooNarrow() {
        var course = TutorialRegistry.builtIn(VELOCITY);
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        var area = new TutorialUi.Layout(320, 240).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        for (var line : course.intro()) lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        var wire = course.demo().getFirst().wire();
        var start = canvas.output(wire.from());
        int x = area.w() / 2, y = area.bottom() - 10;
        assertTrue(canvas.overSampleTable(x, y, lesson));
        assertTrue(canvas.click(x, y, 0, lesson));
        canvas.drag(x, y, 0, 60, 60);
        canvas.release(x, y, 0, lesson);
        canvas.scroll(x, y, 2);
        canvas.pinch(1.5, x, y);
        assertEquals(start, canvas.output(wire.from()));
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        canvas.release(x, y, 0, lesson);
        assertFalse(canvas.dragging());
        assertTrue(lesson.connections().isEmpty());

        var tiny = new Box(0, 21, 160, 110);
        assertEquals(tiny.h(), InputTutorials.table(course).layout(tiny));
        canvas.layout(tiny.x(), tiny.y(), tiny.w(), tiny.h());
        assertFalse(canvas.overSampleTable(x, tiny.bottom() - 1, lesson));
        lesson.connect(wire.from(), wire.to());
        var probe = canvas.preview(lesson).nodes.stream().filter(n -> n.type == DEBUG_PROBE).findFirst().orElseThrow();
        assertEquals(5, probe.probeCount);
        assertFalse(lesson.readout().isEmpty());
    }

    @Test
    void reusingLocalKeysDoesNotGrantProbeHelpersOrComparisons() {
        var course = TutorialRegistry.builtIn(WORLD_VIEW);
        var clone = new NodeTutorial(course.target(), course.nodes(), course.initial(), course.intro(),
            course.demo(), course.result(), course.practice(), course.scenes(), course.panel());
        assertEquals(course, clone);
        assertNull(InputTutorials.table(clone));
        assertThrows(IllegalArgumentException.class, () -> TutorialGraphs.validate(clone, WORLD_VIEW.id));
    }
}
