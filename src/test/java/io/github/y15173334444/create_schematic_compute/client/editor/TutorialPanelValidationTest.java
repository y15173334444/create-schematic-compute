package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import io.github.y15173334444.create_schematic_compute.api.CustomPad;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.client.CustomNodeTutorials;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind.*;
import static org.junit.jupiter.api.Assertions.*;

/** 面板脚本在注册前须能用主讲节点的控件完成。 / Panel scripts must fit the target's controls before registration. */
class TutorialPanelValidationTest {
    private static final CustomNodeType TARGET = new CustomNodeType("lesson:panel", "Panel", List.of("In"), List.of(),
        List.of(new CustomParam("enabled", BOOL), new CustomParam("raw", NUMBER), new CustomParam("label", TEXT),
            new CustomParam("gain", NUMBER, false), new CustomParam("mode", NUMBER),
            new CustomParam("count", NUMBER, false, 1), new CustomParam("x", NUMBER), new CustomParam("y", NUMBER),
            new CustomParam("speed", NUMBER, false)),
        new CustomNodeUi(null, List.of(CustomWidget.slider("gain", -1, 1, 0.25f, 0),
            CustomWidget.cycler("mode", 3), CustomWidget.stepper("count", -2),
            CustomWidget.slider("speed", 0, 1000, 1)),
            List.of(new CustomPad("x", "y", -1, -1, -1, 1, 0, 100))));
    private static final Line LINE = new Line("lesson.line", "lesson.caption");
    private static final Adjustment ON = new Adjustment("enabled", 1, LINE);

    @BeforeEach
    void register() {
        TutorialModContext.activate("lesson");
        CustomNodes.register(TARGET, null);
    }

    @AfterEach
    void clear() {
        TutorialModContext.clear();
        TutorialRegistry.clearForTests();
        CustomNodeRegistry.clearForTests();
    }

    private static Goal goal(String key, float value, float tolerance) {
        return new Goal(key, value, tolerance, LINE, "lesson.retry");
    }

    private static NodeTutorial course(List<Adjustment> demo, Goal... goals) {
        var prompt = goals.length == 0 ? null : LINE;
        return new NodeTutorial("panel", List.of(Node.constant("source", 0, 1), new Node("panel", TARGET.id(), 1)),
            List.of(new Wire("source", "float:0", "panel", "float:0")), List.of(LINE), List.of(), LINE, null, List.of(),
            new Panel(LINE, demo, LINE, prompt, List.of(goals), prompt));
    }

    private static void reject(NodeTutorial course) {
        assertThrows(IllegalArgumentException.class, () -> CustomNodeTutorials.register(TARGET, course), course::toString);
        assertNull(TutorialRegistry.find(NodeType.CUSTOM, TARGET.id()));
    }

    @Test
    void validatesScriptValuesAndPracticePrompts() {
        var demo = List.of(ON);
        var goals = List.of(goal("enabled", 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Panel(LINE, List.of(), LINE, null, List.of(), null));
        assertThrows(IllegalArgumentException.class, () -> new Panel(LINE, demo, LINE, LINE, List.of(), null));
        assertThrows(IllegalArgumentException.class, () -> new Panel(LINE, demo, LINE, null, List.of(), LINE));
        assertThrows(IllegalArgumentException.class, () -> new Panel(LINE, demo, LINE, null, goals, LINE));
        assertThrows(IllegalArgumentException.class, () -> new Panel(LINE, demo, LINE, LINE, goals, null));
        assertThrows(IllegalArgumentException.class, () -> new Adjustment(" ", 0, LINE));
        assertThrows(IllegalArgumentException.class, () -> goal("", 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Goal("gain", 0, 0, LINE, " "));
        assertThrows(IllegalArgumentException.class, () -> goal("gain", 0, -1));
        for (float value : new float[]{Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new Adjustment("gain", value, LINE));
            assertThrows(IllegalArgumentException.class, () -> goal("gain", value, 0));
            assertThrows(IllegalArgumentException.class, () -> goal("gain", 0, value));
            assertFalse(goals.getFirst().accepts(value));
        }
    }

    @Test
    void copiesBothSequencesAndKeepsPanelOptional() {
        var demo = new ArrayList<>(List.of(ON));
        var goal = goal("enabled", 1, 0);
        var goals = new ArrayList<>(List.of(goal));
        var panel = new Panel(LINE, demo, LINE, LINE, goals, LINE);
        demo.clear();
        goals.clear();
        assertEquals(List.of(ON), panel.demo());
        assertEquals(List.of(goal), panel.goals());
        assertThrows(UnsupportedOperationException.class, panel.demo()::clear);
        assertThrows(UnsupportedOperationException.class, panel.goals()::clear);
        var script = course(List.of(ON));
        var old = new NodeTutorial(script.target(), script.nodes(), script.initial(), script.intro(),
            script.demo(), script.result(), script.practice(), script.scenes());
        assertNull(old.panel());
        TutorialGraphs.validate(old, TARGET.id());
        CustomNodeTutorials.register(TARGET, script);
        assertSame(script, TutorialRegistry.find(NodeType.CUSTOM, TARGET.id()));
    }

    @Test
    void checksBothSequencesAgainstTheTargetsControlsAndRanges() {
        for (var invalid : List.of(new Adjustment("missing", 1, LINE), new Adjustment("raw", 1, LINE),
                new Adjustment("label", 1, LINE), new Adjustment("enabled", 0.5f, LINE),
                new Adjustment("mode", -1, LINE), new Adjustment("mode", 3, LINE), new Adjustment("mode", 1.5f, LINE),
                new Adjustment("gain", -1.1f, LINE), new Adjustment("gain", 1.1f, LINE),
                new Adjustment("x", 2, LINE), new Adjustment("y", -1, LINE))) {
            reject(course(List.of(ON, invalid)));
            reject(course(List.of(ON), goal("enabled", 1, 0), goal(invalid.key(), invalid.value(), 2)));
        }
        var builtin = new NodeTutorial("add", List.of(new Node("add", "add", 0)), List.of(),
            List.of(LINE), List.of(), LINE, null, List.of(), course(List.of(ON)).panel());
        assertThrows(IllegalArgumentException.class, () -> TutorialGraphs.validate(builtin, "add"));
    }

    @Test
    void aControlOnAnotherNodeCannotSupplyTheTarget() {
        var other = new CustomNodeType("lesson:other", "Other", List.of(), List.of(),
            List.of(new CustomParam("other_only", BOOL)));
        CustomNodes.register(other, null);
        var panel = course(List.of(new Adjustment("other_only", 1, LINE))).panel();
        reject(new NodeTutorial("panel", List.of(new Node("other", other.id(), 0), new Node("panel", TARGET.id(), 1)),
            List.of(), List.of(LINE), List.of(), LINE, null, List.of(), panel));
    }

    @Test
    void practiceMustReachARealPixelEvenWhenTheDemoCanSnapExactly() {
        // 滑块有 1001 档，二维面板纵轴有 101 档。两者的第一个非零档都落在相邻像素之间。
        // Both the 1001-state slider and the 101-state vertical pad axis skip the first nonzero tick.
        var demo = List.of(new Adjustment("speed", 1, LINE), new Adjustment("y", 1, LINE));
        reject(course(demo, goal("speed", 1, 0)));
        reject(course(demo, goal("y", 1, 0)));
        CustomNodeTutorials.register(TARGET, course(demo, goal("speed", 1, 1), goal("y", 1, 1)));
    }

    @Test
    void distinguishesExactDemonstrationsFromGoalsWithTolerance() {
        for (var offGrid : List.of(new Adjustment("gain", 0.3f, LINE), new Adjustment("count", 2, LINE),
                new Adjustment("x", 0.01f, LINE), new Adjustment("y", 45.5f, LINE))) {
            reject(course(List.of(offGrid)));
            reject(course(List.of(ON), goal(offGrid.key(), offGrid.value(), 0)));
        }
        // 接线课一开始就占用了 gain 绑定的引脚，面板仍从未接线的节点开始。
        // The wiring lesson starts with gain's pin occupied. The panel still starts unwired.
        var script = course(List.of(ON, new Adjustment("enabled", 0, LINE), new Adjustment("mode", 2, LINE),
            new Adjustment("gain", -0.5f, LINE), new Adjustment("count", -3, LINE),
            new Adjustment("x", 1, LINE), new Adjustment("y", 100, LINE)),
            goal("enabled", 1, 0), goal("enabled", 0, 0), goal("mode", 2, 0), goal("count", 3, 0),
            goal("gain", 0.3f, 0.05f), goal("x", 0.01f, 0.01f), goal("y", 45.5f, 0.5f));
        CustomNodeTutorials.register(TARGET, script);
        assertSame(script, TutorialRegistry.find(NodeType.CUSTOM, TARGET.id()));
        assertTrue(goal("gain", 0.3f, 0.05f).accepts(0.25f));
        assertFalse(goal("gain", 0.3f, 0.049f).accepts(0.25f));
    }
}
