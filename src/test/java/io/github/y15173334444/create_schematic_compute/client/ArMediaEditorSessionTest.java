package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.client.editor.HostGraphView;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.MusicTransport;
import io.github.y15173334444.create_schematic_compute.graph.NbsSong;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 无本地设备时，实际子屏仍读写面板的图。 / Exercise the real child editors without a local device. */
class ArMediaEditorSessionTest {
    @BeforeAll
    static void bootstrap() throws Exception {
        NbsEditorOutletFunnelTest.bootstrapHeadlessGui();
    }

    // 只替代面板实体和网络连接，保留真实 GraphEditor 出口。
    // Substitute the panel entity and connection, keeping the actual GraphEditor send path.
    private static final class Panel extends ArGraphScreen {
        ArPanelGraph graph;
        GraphEditor origin;
        List<GraphOp> sent;
        Screen closed;
        boolean discarded;

        private Panel() { super(null); }

        static Panel open() throws Exception {
            var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            var panel = (Panel) ((sun.misc.Unsafe) field.get(null)).allocateInstance(Panel.class);
            panel.graph = new ArPanelGraph(BlockPos.ZERO);
            panel.graph.followEditor(new NodeGraph());
            panel.graph.setRunning(true);
            panel.sent = new ArrayList<>();
            panel.origin = new GraphEditor(panel, null);
            return panel;
        }

        @Override public BlockPos getBlockPos() { return BlockPos.ZERO; }
        @Override public NodeGraph getGraph() { return graph.getNodeGraph(); }
        @Override public GraphEditor getEditor() { return origin; }
        @Override public void sendOp(GraphOp op) { sent.add(op); }
        @Override public HostGraphView mediaView(Screen child, int owner, GraphNode node) {
            return closed == null && owner == origin.ownerNodeId() && origin.getGraph().findNode(node.id) == node
                ? graph : null;
        }
        @Override public void closeMedia(Screen child) {
            closed = child;
            child.removed();
        }
        @Override public void discardMedia(Screen child) {
            discarded = true;
            closeMedia(child);
        }
    }

    @Test
    void songUsesPanelLedgerAndStopsPreviewWhenReplaced() throws Exception {
        var panel = Panel.open();
        var music = panel.getGraph().addNode(NodeType.MUSIC, 0, 0);
        var screen = new NbsEditorScreen(BlockPos.ZERO, music, panel, -1);
        assertSame(panel.graph, screen.editState());
        assertSame(panel.getGraph(), screen.getGraph());
        assertTrue(screen.isRunning());
        var op = GraphOp.setSong(BlockPos.ZERO, -1, music.id, 8, UUID.randomUUID());
        screen.sendOp(op);
        assertEquals(List.of(op), panel.sent);

        var field = NbsEditorScreen.class.getDeclaredField("preview");
        field.setAccessible(true);
        var preview = (MusicTransport) field.get(screen);
        preview.play(0);
        music.song = new NbsSong();
        assertNull(screen.editState());
        screen.sendOp(op);
        screen.tick();
        assertSame(screen, panel.closed);
        assertTrue(panel.discarded);
        assertFalse(preview.isPlaying());
        assertEquals(1, panel.sent.size());
    }

    @Test
    void closingAnImageSyncsOnlyItsActiveFrameAndReturnsToPanel() throws Exception {
        var panel = Panel.open();
        var image = panel.getGraph().addNode(NodeType.IMAGE, 0, 0);
        var screen = new PixelEditorScreen(BlockPos.ZERO, image, panel, -1);
        assertSame(panel.graph, screen.editState());
        assertSame(panel.getGraph(), screen.getGraph());
        assertTrue(screen.isRunning());
        image.imagePixels = new int[image.imageWidth * image.imageHeight];
        image.imagePixels[0] = 0xffffffff;
        screen.onClose();
        assertSame(screen, panel.closed);
        assertFalse(panel.discarded);
        assertEquals(1, panel.sent.size());
        var op = panel.sent.getFirst();
        assertEquals(OpType.SET_IMAGE_PIXELS, op.type());
        assertEquals(-1, op.ownerNodeId());
        assertEquals(image.id, op.targetNodeId());
        assertArrayEquals(image.imagePixels, op.imageData());
        assertNotSame(image.imagePixels, op.imageData());
    }

    @Test
    void frameStripPreservesScopeAndDeletedNodeIsNeverWrittenBack() throws Exception {
        var panel = Panel.open();
        var parent = panel.getGraph().addNode(NodeType.ENCAPSULATION, 0, 0);
        panel.origin.enterSubGraph(parent);
        var image = parent.subGraph.addNode(NodeType.IMAGE_SEQUENCE, 0, 0);
        var screen = new PixelEditorScreen(BlockPos.ZERO, image, panel, parent.id);
        screen.width = 800;
        screen.height = 480;
        int generation = parent.subGraph.graphGeneration;
        int[] row = screen.frameBtnRect();
        assertTrue(screen.mouseClicked(row[0] + 150, row[1] + 10, 0)); // 删除帧 / delete frame
        assertTrue(parent.subGraph.graphGeneration > generation);
        screen.sendFrameSync();
        assertEquals(List.of(OpType.REMOVE_IMAGE_FRAME, OpType.SET_IMAGE_PIXELS),
            panel.sent.stream().map(GraphOp::type).toList());
        assertTrue(panel.sent.stream().allMatch(op -> op.ownerNodeId() == parent.id));
        parent.subGraph.removeNode(image.id);
        screen.onClose();
        assertSame(screen, panel.closed);
        assertTrue(panel.discarded);
        assertEquals(2, panel.sent.size());
    }

    @Test
    void addingAndReorderingFramesCommitStrokesToTheirOriginalIndices() throws Exception {
        var panel = Panel.open();
        var image = panel.getGraph().addNode(NodeType.IMAGE_SEQUENCE, 0, 0);
        var screen = new PixelEditorScreen(BlockPos.ZERO, image, panel, -1);
        screen.width = 800;
        screen.height = 480;
        java.util.Arrays.fill(image.imagePixels, 0xff112233);
        assertTrue(screen.mouseClicked(410, 220, 1)); // 擦除一格 / erase one cell
        screen.mouseReleased(410, 220, 1);
        int[] painted = image.imagePixels.clone();
        assertTrue(java.util.Arrays.stream(painted).anyMatch(pixel -> pixel == 0));
        int[] row = screen.frameBtnRect();
        assertTrue(screen.mouseClicked(row[0] + 100, row[1] + 10, 0)); // 新建 / new
        assertTrue(screen.mouseClicked(row[0] + 100, row[1] + 24, 0)); // 空白帧 / blank frame
        assertEquals(2, panel.sent.size());
        assertEquals(0, panel.sent.getFirst().paramIndex());
        assertArrayEquals(painted, panel.sent.getFirst().imageData());
        assertEquals(1, panel.sent.getLast().paramIndex());
        assertArrayEquals(new int[painted.length], panel.sent.getLast().imageData());

        // 在第二帧绘制后拖动第一帧，第二帧内容必须先按原索引发出。
        // Drag the first frame after editing the second. Commit the latter before the reorder.
        panel.sent.clear();
        java.util.Arrays.fill(image.imagePixels, 0xff998877);
        assertTrue(screen.mouseClicked(410, 220, 1));
        screen.mouseReleased(410, 220, 1);
        int[] second = image.imagePixels.clone();
        int x = screen.thumbStartX() + 2, y = screen.frameStripY() + 6;
        assertTrue(screen.mouseClicked(x, y, 0));
        assertTrue(screen.mouseDragged(x + 100, y, 0, 100, 0));
        assertTrue(screen.mouseReleased(x + 100, y, 0));
        assertEquals(List.of(OpType.SET_IMAGE_PIXELS, OpType.MOVE_IMAGE_FRAME),
            panel.sent.stream().map(GraphOp::type).toList());
        assertEquals(1, panel.sent.getFirst().paramIndex());
        assertArrayEquals(second, panel.sent.getFirst().imageData());
    }
}
