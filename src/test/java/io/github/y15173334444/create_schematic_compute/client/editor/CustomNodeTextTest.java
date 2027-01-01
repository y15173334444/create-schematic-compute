package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import io.github.y15173334444.create_schematic_compute.api.CustomPad;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.NodeBodySpec;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRoster;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CustomNodeTextTest {
    private static final String ID = "planes:rotor/pitch";
    private static final String ROOT = "node.planes.rotor/pitch";
    private static final String HOST = "planes:cockpit";

    private static Language language(Map<String, String> entries) {
        return new Language() {
            @Override public String getOrDefault(String key, String fallback) { return entries.getOrDefault(key, fallback); }
            @Override public boolean has(String key) { return entries.containsKey(key); }
            @Override public boolean isDefaultRightToLeft() { return false; }
            @Override public FormattedCharSequence getVisualOrder(FormattedText text) { return FormattedCharSequence.EMPTY; }
        };
    }

    @Test
    void languageReloadChangesPresentationAndSearchWithoutRebuildingTheGraph() {
        var before = Language.getInstance();
        try {
            var spec = new CustomNodeType(ID, "Cyclic Pitch", List.of("x", "legacy.pin"), List.of("x"));
            CustomNodeRoster.declareHostKey(HOST);
            CustomNodes.register(spec, null);
            CustomNodes.admitToHost(ID, HOST);
            var menu = new NodeAddMenu(null);
            menu.setRosterHost(HOST);
            var node = new GraphNode(1, NodeType.CUSTOM, ID, 0, 0);
            String in = node.inputPinId(0), out = node.outputPinId(0);
            Language.inject(language(Map.of(
                ROOT, "周期变距", ROOT + ".input.x", "左右倾斜", ROOT + ".output.x", "实测倾角",
                ROOT + ".param.x", "左右", ROOT + ".param.x.unit", "°",
                ROOT + ".param.mode.value.1", "舵机模式", ROOT + ".pad.x.y", "变距摇杆",
                ROOT + ".param.pos.placeholder", "留空为本机", "legacy.pin", "兼容")));
            assertEquals("周期变距", NodeRenderer.nodeTitle(node));
            assertEquals("左右倾斜", CustomNodeText.pin(ID, true, node.inputLabel(0)));
            assertEquals("实测倾角", CustomNodeText.pin(ID, false, node.outputLabel(0)));
            assertEquals("兼容", CustomNodeText.pin(ID, true, node.inputLabel(1)));
            assertEquals("左右", CustomNodeText.param(ID, "x"));
            assertEquals("°", CustomNodeText.unit(ID, "x"));
            assertEquals("舵机模式", CustomNodeText.option(ID, "mode", 1));
            assertEquals("留空为本机", CustomNodeText.placeholder(ID, "pos"));
            assertEquals("变距摇杆", CustomNodeText.pad(ID, "x", "y"));
            for (var query : List.of("周", "CYCLIC")) {
                menu.setMenuSearchText(query);
                for (boolean tiles : List.of(true, false)) {
                    var items = menu.buildLayout(type -> type == NodeType.CUSTOM, tiles).entries();
                    assertEquals(1, items.size());
                    assertEquals("周期变距", items.getFirst().label());
                }
            }
            Language.inject(language(Map.of()));
            assertEquals("Cyclic Pitch", NodeRenderer.nodeTitle(node));
            assertEquals("x", CustomNodeText.pin(ID, true, node.inputLabel(0)));
            assertEquals("x", CustomNodeText.param(ID, "x"));
            assertEquals("", CustomNodeText.unit(ID, "x"));
            assertEquals("", CustomNodeText.option(ID, "mode", 1));
            assertEquals("", CustomNodeText.placeholder(ID, "pos"));
            assertEquals("", CustomNodeText.pad(ID, "x", "y"));
            assertEquals(in, node.inputPinId(0));
            assertEquals(out, node.outputPinId(0));
        } finally {
            Language.inject(before);
            CustomNodeRoster.clearForTests();
            CustomNodeRegistry.clearForTests();
        }
    }

    private static CustomNodeType controls() {
        var params = new ArrayList<>(List.of(new CustomParam("mode", ParamKind.BOOL),
            new CustomParam("x", ParamKind.NUMBER, false), new CustomParam("y", ParamKind.NUMBER, false),
            new CustomParam("pos", ParamKind.TEXT)));
        var widgets = new ArrayList<CustomWidget>();
        for (int i = 0; i < 7; i++) {
            params.add(new CustomParam("p" + i, ParamKind.NUMBER, false));
            widgets.add(CustomWidget.slider("p" + i, 0, 10, 1, 1));
        }
        return new CustomNodeType(ID, "Pitch", List.of("x", "drive"), List.of("rpm"), params,
            new CustomNodeUi(NodeBodySpec.NONE, widgets, List.of(new CustomPad("x", "y", 0, -1))));
    }

    @Test
    void pinLabelsAndSocketsShareTheHintButEmptySpaceAndOppositeSideDoNot() {
        var spec = controls();
        int in = NodeRenderer.pinRowY(0), out = NodeRenderer.pinRowY(2);
        var input = CustomNodeHints.body(spec, -3, in, 180, String::length);
        assertEquals(ROOT + ".input.x", input.key());
        assertTrue(input.wireable());
        assertEquals(input, CustomNodeHints.body(spec, 11, in, 180, String::length));
        assertNull(CustomNodeHints.body(spec, 170, in, 180, String::length));
        assertNull(CustomNodeHints.body(spec, 90, out, 180, String::length));
        var output = CustomNodeHints.body(spec, 183, out, 180, String::length);
        assertEquals(ROOT + ".output.rpm", output.key());
        assertFalse(output.wireable());
        assertTrue(CustomNodeHints.body(spec, 1, NodeRenderer.pinRowY(1), 180, String::length).wireable());
    }

    @Test
    void scrollClippingAndGroupedControlOrderMatchThePanel() {
        var spec = controls();
        int top = 125, w = 180;
        int first = EditAreaGeometry.rowY(top, 0) + 5;
        assertEquals(ROOT + ".param.pos", CustomNodeHints.editor(spec, 60, first, w, top, 0).key());
        assertEquals(ROOT + ".param.mode", CustomNodeHints.editor(spec, 60, first + 18, w, top, 0).key());
        assertEquals(ROOT + ".pad.x.y", CustomNodeHints.editor(spec, 60, first + 90, w, top, 0).key());
        int last = EditAreaGeometry.rowY(top, EditWidgetGeometry.widgetRowWithPads(spec, 6)) + 5;
        int scroll = EditWidgetGeometry.maxScroll(spec);
        assertTrue(scroll > 0);
        assertNull(CustomNodeHints.editor(spec, 60, last, w, top, 0));
        assertNull(CustomNodeHints.editor(spec, 60, top + 3, w, top, scroll));
        assertNull(CustomNodeHints.editor(spec, w - 5, last - scroll, w, top, scroll));
        assertNull(CustomNodeHints.editor(spec, 60, top + SpatialIndex.customEditViewHeight(spec), w, top, scroll));
        var hit = CustomNodeHints.editor(spec, 60, last - scroll, w, top, scroll);
        assertEquals(ROOT + ".param.p6", hit.key());
        assertTrue(hit.wireable());
    }

    @Test
    void padReadoutsExplainTheCorrespondingAxisAndItsOwnConnection() {
        var before = Language.getInstance();
        try {
            var spec = controls();
            int top = 100;
            int y = EditAreaGeometry.rowY(top, EditWidgetGeometry.padRow(spec, 0))
                + EditWidgetGeometry.padBlockH() - 8;
            Language.inject(language(Map.of(ROOT + ".param.x.hint", "Left", ROOT + ".param.y.hint", "Forward")));
            var x = CustomNodeHints.editor(spec, 15, y, 180, top, 0);
            var vertical = CustomNodeHints.editor(spec, 120, y, 180, top, 0);
            assertEquals(ROOT + ".param.x", x.key());
            assertTrue(x.wireable());
            assertEquals(ROOT + ".param.y", vertical.key());
            assertFalse(vertical.wireable());
            Language.inject(language(Map.of()));
            assertEquals(ROOT + ".pad.x.y", CustomNodeHints.editor(spec, 15, y, 180, top, 0).key());
        } finally {
            Language.inject(before);
        }
    }

    @Test
    void hintsPreferTheFreeSpaceNextToTheNodeAndRespectTheSidebar() {
        var left = CustomNodeHints.place(246, 426, 264, 650);
        assertTrue(left.x(left.wrap()) > 0);
        assertTrue(left.x(left.wrap()) + left.wrap() < 246);
        var right = CustomNodeHints.place(246, 426, 412, 650);
        assertTrue(right.x(right.wrap()) > 426);
        assertTrue(right.x(right.wrap()) + right.wrap() < 650);
        assertTrue(CustomNodeHints.place(246, 426, 412, 480).before());
        var narrow = CustomNodeHints.place(-10, 400, 34, 320);
        assertTrue(narrow.x(narrow.wrap()) > 34);
        assertTrue(narrow.x(narrow.wrap()) + narrow.wrap() < 320);
    }

    @Test
    void delayResetsOnOverlayOrWhenChangingRowsOrNodes() {
        var hints = new CustomNodeHints();
        var a = new CustomNodeHints.Target("a", "Left", true);
        var b = new CustomNodeHints.Target("b", "Right", true);
        assertFalse(hints.ready(a, 1, 0));
        assertFalse(hints.ready(a, 1, 200));
        assertTrue(hints.ready(a, 1, 400));
        assertFalse(hints.ready(a, 2, 401));
        assertFalse(hints.ready(b, 2, 900));
        assertFalse(hints.ready(null, 2, 1350));
        assertFalse(hints.ready(b, 2, 1500));
    }
}
