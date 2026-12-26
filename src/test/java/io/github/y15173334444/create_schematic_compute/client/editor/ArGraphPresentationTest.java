package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.FormulaSuggestPopup;
import io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 用真实编辑框检查面板隔离与传输上限。 / Exercise panel isolation and payload limits with real widgets. */
class ArGraphPresentationTest {
    @BeforeAll
    static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    private static final class Host implements GraphEditor.Host {
        final NodeGraph graph = new NodeGraph();
        @Override public NodeGraph getGraph() { return graph; }
        @Override public void saveGraph() { fail("spectator save"); }
        @Override public void toggleRunning(boolean start) { fail("spectator toggle"); }
        @Override public boolean isRunning() { return false; }
        @Override public Screen asScreen() { return null; }
        @Override public int canvasWidth() { return 640; }
        @Override public int canvasHeight() { return 360; }
        @Override public void sendOp(GraphOp op) { fail("unexpected graph op"); }
    }

    @Test
    void focusedDraftMenuWireAndSelectionStayLocalToOnePanel() {
        var host = new Host();
        var editor = new GraphEditor(host, null);
        var node = host.graph.addNode(NodeType.BUS_OUT, 0, 0);
        node.expanded = true;
        node.signalName = "committed";
        var wire = host.graph.addNode(NodeType.CONST, 10, 20);
        var state = NodeEditStateFactory.create(editor, node);
        editor.expandedNodeIds.add(node.id);
        editor.nodeEditStatesById.put(node.id, state);
        state.busBox.setValue("draft");
        state.busBox.setFocused(true);
        state.busBox.setCursorPosition(3);
        editor.showMenu = true;
        editor.menuX = 123;
        editor.renderer.addMenu.setMenuSearchText("logic");
        editor.renderer.addMenu.toggleMenuColumns();
        editor.draggingWire = true;
        editor.wireFromNode = wire.id;
        editor.wireFromPin = 0;
        editor.wireEndX = 37;
        editor.selectedNodes.add(node);
        editor.selectedNode = wire;
        editor.boxSelecting = true;
        editor.boxSX = 28;
        var tag = ArGraphPresentation.capture(editor);
        var spectator = new GraphEditor(host, null, true);
        var view = new ArGraphPresentation();
        assertFalse(view.render(tag, editor, null, 0, 0));
        view.apply(tag, spectator);
        assertTrue(spectator.showMenu);
        assertEquals(123, spectator.menuX);
        assertTrue(spectator.renderer.addMenu.isMenuTwoColumns());
        assertEquals("logic", tag.getCompound("menu").getString("query"));
        assertTrue(spectator.draggingWire);
        assertEquals(37, spectator.wireEndX);
        assertSame(wire, spectator.selectedNode);
        assertTrue(spectator.selectedNodes.contains(node));
        assertTrue(spectator.boxSelecting);
        assertEquals(28, spectator.boxSX);
        var copy = assertInstanceOf(SpectatorEditState.class, spectator.nodeEditStatesById.get(node.id));
        assertNull(copy.busBox);
        assertTrue(spectator.enterActions.isEmpty());
        var box = copy.fields.getFirst();
        assertTrue(box.isFocused());
        assertEquals("draft", box.getValue());
        assertEquals(3, box.getCursorPosition());
        assertEquals("committed", node.signalName);

        state.busBox.setFocused(false);
        editor.showMenu = editor.draggingWire = editor.boxSelecting = false;
        editor.selectedNodes.clear();
        var next = ArGraphPresentation.capture(editor);
        var other = new GraphEditor(host, null, true);
        new ArGraphPresentation().apply(next, other);
        assertEquals("committed", other.nodeEditStatesById.get(node.id).fields.getFirst().getValue());
        assertEquals("draft", box.getValue());
        view.apply(next, spectator);
        assertEquals("committed", spectator.nodeEditStatesById.get(node.id).fields.getFirst().getValue());
        assertFalse(spectator.showMenu || spectator.boxSelecting || spectator.draggingWire);
        assertTrue(spectator.selectedNodes.isEmpty());
        tag.putInt("owner", 77);
        assertFalse(view.render(tag, spectator, null, 0, 0));
    }

    @Test
    void graphNameUsesAReadOnlyWidgetAndDoesNotFollowTheViewer() {
        var host = new Host();
        var spectator = new GraphEditor(host, null, true);
        var name = new CompoundTag();
        name.putString("text", "uncommitted");
        name.putBoolean("focus", true);
        var tag = new CompoundTag();
        tag.putInt("section", GraphSidebar.Section.GRAPH.ordinal());
        tag.put("name", name);
        spectator.sidebar.applyPanel(tag);
        assertEquals("uncommitted", spectator.topBarNameEdit.getValue());
        assertTrue(spectator.topBarNameEdit.isFocused());
        spectator.sendPresenceIfNeeded();
        var active = new GraphEditor(host, null);
        active.sidebar.applyPanel(tag);
        assertNull(active.topBarNameEdit);
        tag.putInt("section", GraphSidebar.Section.FILES.ordinal());
        tag.putInt("filePage", 1);
        spectator.sidebar.applyPanel(tag);
        assertEquals(GraphSidebar.Section.FILES, spectator.sidebar.openSection());
        assertFalse(spectator.topBarNameEdit.isFocused());
    }

    @Test
    void duplicateMovesMalformedCoordinatesAndThrowingDrawCannotLeakGeometry() {
        var graph = new NodeGraph();
        var node = graph.addNode(NodeType.COMMENT, 7, 9);
        int sort = node.sortB;
        float width = node.commentWidth, height = node.commentHeight;
        node.commentScrollOff = 3;
        var tag = new CompoundTag();
        tag.putIntArray("moves", new int[]{node.id, 0, 0, 6, node.id, Float.floatToIntBits(35),
            Float.floatToIntBits(Float.NaN), 77, 42});
        tag.putIntArray("notes", new int[]{node.id, 99});
        tag.putInt("resize", node.id);
        tag.putFloat("width", 123456);
        tag.putFloat("height", Float.NEGATIVE_INFINITY);
        assertThrows(IllegalStateException.class, () -> ArGraphPresentation.withGeometry(graph, tag, () -> {
            assertEquals(35, node.x);
            assertEquals(0, node.y);
            assertEquals(77, node.sortB);
            assertEquals(99, node.commentScrollOff);
            assertEquals(8000, node.commentWidth);
            assertEquals(40, node.commentHeight);
            throw new IllegalStateException("draw failed");
        }));
        assertEquals(7, node.x);
        assertEquals(9, node.y);
        assertEquals(sort, node.sortB);
        assertEquals(3, node.commentScrollOff);
        assertEquals(width, node.commentWidth);
        assertEquals(height, node.commentHeight);
    }

    @Test
    void hugeSelectionAndMultibyteTextStayWithinBudget() {
        var host = new Host();
        var editor = new GraphEditor(host, null);
        for (int i = 0; i < 1300; i++) editor.selectedNodes.add(host.graph.addNode(NodeType.CONST, i, 1));
        editor.multiDragging = editor.showMenu = true;
        editor.renderer.addMenu.setMenuSearchText("调试".repeat(8192));
        editor.cycleWarning = "图".repeat(8192);
        var tag = ArGraphPresentation.capture(editor);
        assertTrue(ArGraphPresentation.encodedSize(tag) <= 21 * 1024);
        assertEquals(1024 * 4, tag.getIntArray("moves").length);
        var spectator = new GraphEditor(host, null, true);
        new ArGraphPresentation().apply(tag, spectator);
        assertEquals(1024, spectator.selectedNodes.size());
        assertEquals("图", ArGraphPresentation.limit("图🗺", 2));
    }

    @Test
    void layoutModeOnlyExchangesTheSidebar() {
        var host = new Host();
        var editor = new GraphEditor(host, null);
        var node = host.graph.addNode(NodeType.BUS_OUT, 0, 0);
        node.expanded = true;
        var state = NodeEditStateFactory.create(editor, node);
        editor.expandedNodeIds.add(node.id);
        editor.nodeEditStatesById.put(node.id, state);
        state.busBox.setValue("hidden");
        state.busBox.setFocused(true);
        editor.selectedNode = editor.draggingNode = editor.popups.hotbarNode = node;
        editor.selectedNodes.add(node);
        editor.showMenu = editor.draggingWire = editor.boxSelecting = true;
        editor.renderer.addMenu.setMenuSearchText("hidden");
        editor.cycleWarning = "hidden";
        var tag = ArGraphPresentation.captureDisplay(editor);
        assertEquals(Set.of("owner", "section", "page", "expanded"), tag.getAllKeys());
        var spectator = new GraphEditor(host, null, true);
        var view = new ArGraphPresentation();
        tag.putInt("section", GraphSidebar.Section.FILES.ordinal());
        tag.putInt("primary", node.id);
        tag.putString("warning", "not a sidebar");
        view.applyDisplay(tag, spectator);
        assertEquals(GraphSidebar.Section.FILES, spectator.sidebar.openSection());
        assertNull(spectator.selectedNode);
        assertNull(spectator.cycleWarning);
        assertTrue(spectator.nodeEditStatesById.isEmpty());
        tag.putInt("owner", 20);
        tag.putInt("section", GraphSidebar.Section.TERMINAL.ordinal());
        view.applyDisplay(tag, spectator);
        assertEquals(GraphSidebar.Section.FILES, spectator.sidebar.openSection());
    }

    @Test
    void terminalCanBeSampledBetweenWheelInputAndRenderClamping() {
        var core = new GraphEditor(new Host(), null).console.core;
        core.receiveServerLines(List.of("oldest", "middle", "latest"));
        core.scrollOutput(-1);
        var sample = core.visibleOutput(2).reversed();
        assertEquals(List.of("middle", "latest"), GraphSidebar.visibleTerminalRows(sample, 2));
        assertEquals(List.of("latest"), GraphSidebar.visibleTerminalRows(sample, 1));
        core.scrollOutput(1);
        sample = core.visibleOutput(2).reversed();
        assertEquals(List.of("oldest", "middle"), GraphSidebar.visibleTerminalRows(sample, 128));
        core.receiveServerLines(List.of("new"));
        assertEquals(sample, core.visibleOutput(2).reversed());
        assertTrue(GraphSidebar.visibleTerminalRows(List.of(), 32).isEmpty());
        assertTrue(GraphSidebar.visibleTerminalRows(sample, -9).isEmpty());
    }

    @Test
    void formulaSuggestionsCarryOnlyVisibleLabelsAndSelection() {
        var host = new Host();
        var node = host.graph.addNode(NodeType.FORMULA, 0, 0);
        var source = (MultiLineEditBox) new SpectatorEditState(host.graph, node).fields.getFirst();
        var target = (MultiLineEditBox) new SpectatorEditState(host.graph, node).fields.getFirst();
        source.setValue("ab");
        source.setCursorPosition(2);
        source.setHighlightPos(1);
        source.setFocused(true);
        var popup = source.getSuggestPopup();
        popup.open(0, 0, List.of(new FormulaSuggestPopup.Candidate("abs", "(x)", "hidden insertion"),
            new FormulaSuggestPopup.Candidate("abs2", null, "another hidden insertion")));
        popup.moveDown();
        var tag = ArGraphPresentation.field(source, 2048);
        assertFalse(tag.toString().contains("hidden insertion"));
        ArGraphPresentation.reflect(target, tag, 2048);
        assertEquals(1, target.getSelectionAnchor());
        assertEquals("abs2", target.getSuggestPopup().getSelected().name());
        assertEquals("", target.getSuggestPopup().getSelected().insertText());
        source.setFocused(false);
        ArGraphPresentation.reflect(target, ArGraphPresentation.field(source, 2048), 2048);
        assertFalse(target.getSuggestPopup().isVisible());
    }

    @Test
    void reportSharesOnlyDisplayMetricsAndBoundsTrendSamples() {
        var shot = PerfBenchmark.Shot.values()[0];
        var trend = new float[1024];
        trend[0] = Float.NaN;
        trend[1] = 100;
        var row = new PerfBenchmark.Result(shot, 0, 0, 0, 0, 120, 30, 4, 5, 6, 7, 8, 9, 0, 2, 3, trend);
        var summary = new PerfBenchmark.Summary(120, 2, 3, 4, 5, 6, 7, 1000, 8, 9, 10, 11, 12);
        var screen = new PerfBenchDriver.ReportEnvironment(640, 360, true, false, false, 0);
        var report = new ArMonitorReport(List.of(row), summary, screen, int[]::new);
        var tag = report.capture(16);
        var copy = ArMonitorReport.read(tag);
        assertNotNull(copy);
        assertEquals(120, copy.summary().avgFps());
        assertEquals(1000, copy.summary().totalFrames());
        assertEquals(640, copy.reportEnvironment().width());
        assertEquals(16, copy.frameTimeHistogram(16).length);
        var spark = copy.results().getFirst().sparkFps();
        assertEquals(PerfBenchmark.SPARK_BUCKETS, spark.length);
        assertEquals(0, spark[0]);
        assertEquals(100, spark[1]);
        tag.getList("chapters", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).putInt("shot", -1);
        assertNull(ArMonitorReport.read(tag));
    }

    @Test
    void formulaLabelsUsePanelLocalParsingAndKeepTheSharedRuntimeIntact() {
        var host = new Host();
        var node = host.graph.addNode(NodeType.FORMULA, 0, 0);
        var spectator = new GraphEditor(host, null, true);
        node.formula = "a + b";
        node.cachedScript = null;
        node.formulaIssues = null;
        int inputs = node.dynamicInputCount;
        var first = spectator.renderer.panelFormula(node);
        assertTrue(first.inputs().contains("a"));
        assertSame(first, spectator.renderer.panelFormula(node));
        node.formula = "b + 1";
        var next = spectator.renderer.panelFormula(node);
        assertNotSame(first, next);
        assertTrue(next.inputs().contains("b"));
        assertNull(node.cachedScript);
        assertNull(node.formulaIssues);
        assertEquals(inputs, node.dynamicInputCount);
    }
}
