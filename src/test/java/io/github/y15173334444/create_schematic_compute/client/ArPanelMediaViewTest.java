package io.github.y15173334444.create_schematic_compute.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.MusicTransport;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 复用真实子屏的无头测试，旁观端不接入连接和音频。 / Real child screens without a network or audio context. */
class ArPanelMediaViewTest {
    @BeforeAll
    static void bootstrap() throws Exception {
        NbsEditorOutletFunnelTest.bootstrapHeadlessGui();
    }

    private static java.lang.reflect.Field field(Object object, String name) throws ReflectiveOperationException {
        var f = object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static EditBox box(Object screen, String name) throws ReflectiveOperationException {
        return (EditBox) field(screen, name).get(screen);
    }

    private static NbsEditorScreen music(GraphNode node) {
        var screen = new NbsEditorScreen(BlockPos.ZERO, node, null, -1);
        screen.width = 800;
        screen.height = 480;
        screen.init();
        return screen;
    }

    private static CompoundTag roundTrip(ArPanelViewPacket.Kind kind, CompoundTag tag) {
        byte[] bytes = new ArPanelPresentation(kind, tag).encode();
        assertNotNull(bytes);
        assertTrue(bytes.length <= 23 * 1024);
        CompoundTag decoded = ArPanelPresentation.decode(bytes);
        assertEquals(tag, decoded);
        return decoded;
    }

    @Test
    void songSharesViewportDraftAndTransportWithoutPlaybackOrWriteback() throws Exception {
        var root = new NodeGraph();
        var node = root.addNode(NodeType.MUSIC, 0, 0);
        var editor = music(node);
        node.song.songName = "working title";
        node.song.layers.getFirst().name = "Layer name";
        node.song.putNote(9, 0, 3, 45, 93, 100, 0);
        node.song.putNote(70_000, 0, 3, 45, 90, 100, 0);
        var transport = (MusicTransport) field(editor, "preview").get(editor);
        transport.playing = true;
        transport.head = 9.5f;
        var tempo = box(editor, "tempoBox");
        tempo.setValue("18.");
        tempo.setFocused(true);
        tempo.setCursorPosition(1);
        tempo.setHighlightPos(3);
        ((NbsSelection) field(editor, "selection").get(editor)).toggleCell(node.song, 9, 0);
        CompoundTag tag = roundTrip(ArPanelViewPacket.Kind.NBS, ArPanelMediaView.capture(editor));
        var view = assertInstanceOf(NbsEditorScreen.class, ArPanelMediaView.decode(tag, root, -1, 800, 480));
        assertNull(view.editState());
        var copy = ((NbsEditorKernel) field(view, "kernel").get(view)).song();
        assertNotSame(node.song, copy);
        assertEquals(1, copy.noteCount());
        assertEquals(93, copy.getNote(9, 0).velocity);
        assertEquals("Layer name", copy.layers.getFirst().name);
        assertTrue(((NbsSelection) field(view, "selection").get(view)).contains(9, 0));
        assertEquals("18.", box(view, "tempoBox").getValue());
        assertEquals("8.", box(view, "tempoBox").getHighlighted());
        assertTrue(box(view, "tempoBox").isFocused());
        var mirror = (MusicTransport) field(view, "preview").get(view);
        view.tick();
        view.sendOp(GraphOp.setSong(BlockPos.ZERO, -1, node.id, 1, UUID.randomUUID()));
        view.onClose();
        view.removed();
        assertEquals(9.5f, mirror.head);
        assertTrue(mirror.playing);
        assertTrue(ArPanelMediaView.capture(view).isEmpty());
        copy.removeNote(9, 0);
        assertEquals(2, node.song.noteCount());
        assertEquals(1000, node.song.tempo);
    }

    @Test
    void laneModeRestoresOnlyVisibleLayersAndUncommittedNames() throws Exception {
        var node = new GraphNode(1, NodeType.MUSIC, 0, 0);
        var editor = music(node);
        node.song.putNote(5000, 1, 0, 36, 90, 100, 0);
        node.song.putNote(5000, 150, 0, 36, 90, 100, 0);
        node.song.layers.get(1).name = "hidden row";
        node.song.layers.get(150).muted = true;
        var mode = field(editor, "view");
        mode.set(editor, mode.getType().getEnumConstants()[1]);
        var grid = (NbsLaneGrid) field(editor, "laneGrid").get(editor);
        grid.setScrollTick(4995.25f);
        grid.setPanelZoom(13.5f);
        field(editor, "layerScroll").setInt(editor, 149);
        field(editor, "nameEditLayer").setInt(editor, 150);
        box(editor, "layerNameBox").setValue("未提交");
        box(editor, "layerNameBox").setFocused(true);
        var tag = ArPanelMediaView.capture(editor);
        var viewer = assertInstanceOf(NbsEditorScreen.class, ArPanelMediaView.decode(tag, null, -1, 800, 480));
        var song = ((NbsEditorKernel) field(viewer, "kernel").get(viewer)).song();
        var remoteGrid = (NbsLaneGrid) field(viewer, "laneGrid").get(viewer);
        assertEquals(grid.scrollTick(), remoteGrid.scrollTick());
        assertEquals(grid.pxPerTick(), remoteGrid.pxPerTick());
        assertEquals(1, song.noteCount());
        assertNotNull(song.getNote(5000, 150));
        assertTrue(song.layers.get(1).name.isEmpty());
        assertTrue(song.layers.get(150).muted);
        assertEquals("未提交", box(viewer, "layerNameBox").getValue());
        assertFalse(viewer.charTyped('X', 0));
        assertFalse(viewer.mouseClicked(80, 80, 0));
        assertEquals("未提交", box(viewer, "layerNameBox").getValue());
    }

    @Test
    void denseScorePrioritizesPointerAndKeepsLengthAndTitles() throws Exception {
        var node = new GraphNode(1, NodeType.MUSIC, 0, 0);
        var editor = music(node);
        for (int tick = 0; tick < 60; tick++)
            for (int layer = 0; layer < 100; layer++)
                node.song.putNote(tick, layer, 0, 45, 95, 100, 0);
        node.song.putNote(70_000, 1, 0, 45, 100, 100, 0);
        node.song.songName = "visible title";
        editor.mouseMoved(710, 120);
        var tag = roundTrip(ArPanelViewPacket.Kind.NBS, ArPanelMediaView.capture(editor));
        var copy = assertInstanceOf(NbsEditorScreen.class, ArPanelMediaView.decode(tag, null, -1, 800, 480));
        var song = ((NbsEditorKernel) field(copy, "kernel").get(copy)).song();
        assertNotNull(song.getNote(50, 99));
        assertTrue(song.noteCount() < 6000);
        assertEquals(70_001, field(copy, "panelSongLength").getInt(copy));
        var g = Draws.create();
        assertTrue(new ArPanelMediaView().render(tag, null, -1, g, 800, 480, 710, 120));
        assertTrue(g.title && g.duration);
    }

    @Test
    void hiddenDraftAndFilePathsStayPrivateAndCursorOnlyUpdatesReuseContent() throws Exception {
        var node = new GraphNode(1, NodeType.MUSIC, 0, 0);
        var editor = music(node);
        node.song.putNote(10, 0, 1, 45, 90, 100, 0);
        node.song.putNote(27, 0, 1, 45, 90, 100, 0);
        node.song.description = "private metadata";
        box(editor, "exportNameBox").setValue("private filename");
        editor.mouseMoved(302, 140);
        var initial = ArPanelMediaView.capture(editor);
        editor.mouseMoved(502, 140);
        assertEquals(initial, ArPanelMediaView.capture(editor));
        field(editor, "importOpen").setBoolean(editor, true);
        var files = new ArrayList<Path>();
        for (int i = 0; i < 15; i++) files.add(Path.of("private folder", "song-" + i + ".nbs"));
        field(editor, "importFiles").set(editor, files);
        field(editor, "importScroll").setInt(editor, 3);
        var tag = ArPanelMediaView.capture(editor);
        String wire = new String(tag.getByteArray("draft"), StandardCharsets.ISO_8859_1);
        assertFalse(wire.contains("private"));
        assertFalse(wire.contains("song-0.nbs"));
        assertFalse(wire.contains("song-13.nbs"));
        var mirror = assertInstanceOf(NbsEditorScreen.class, ArPanelMediaView.decode(tag, null, -1, 800, 480));
        var labels = (List<?>) field(mirror, "panelImportNames").get(mirror);
        assertEquals("song-3.nbs", labels.getFirst());
        assertEquals("song-12.nbs", labels.getLast());
        assertTrue(((List<?>) field(mirror, "importFiles").get(mirror)).isEmpty());
    }

    @Test
    void onlyActiveArtworkCrossesWireAndThumbnailsComeFromCorrectScope() throws Exception {
        var root = new NodeGraph();
        root.addNode(NodeType.IMAGE_SEQUENCE, 0, 0);
        var parent = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        parent.subGraph = new NodeGraph();
        var image = parent.subGraph.addNode(NodeType.IMAGE_SEQUENCE, 0, 0);
        image.imageWidth = image.imageHeight = GraphNode.IMAGE_MAX_SIZE;
        image.imageSequenceFrames = new ArrayList<>();
        for (int i = 0; i < OpExecutor.MAX_SEQUENCE_FRAMES; i++) {
            int[] frame = new int[image.imageWidth * image.imageHeight];
            Arrays.fill(frame, 0xff123400 + i);
            image.imageSequenceFrames.add(frame);
        }
        var editor = new PixelEditorScreen(BlockPos.ZERO, image, null, parent.id);
        editor.width = 800;
        editor.height = 480;
        editor.setTool(PixelEditorToolRail.Tool.RECT);
        editor.setBrushOpacity(0.45f);
        editor.setBrushSize(7);
        var strip = (PixelEditorFrameStrip) field(editor, "frameStrip").get(editor);
        strip.setFrameIndex(2);
        image.imagePixels = image.imageSequenceFrames.get(2);
        field(editor, "sizeDialogOpen").setBoolean(editor, true);
        box(editor, "sizeWField").setValue("2");
        var tag = roundTrip(ArPanelViewPacket.Kind.PIXEL, ArPanelMediaView.capture(editor));
        assertTrue(tag.getByteArray("draft").length < 4500);
        image.imagePixels[0] = 0xff888888;
        var viewer = assertInstanceOf(PixelEditorScreen.class,
            ArPanelMediaView.decode(tag, root, parent.id, 800, 480));
        assertNotSame(image, viewer.node());
        assertEquals(0xff123402, viewer.node().imagePixels[0]);
        assertSame(viewer.node().imagePixels, viewer.node().imageSequenceFrames.get(2));
        assertEquals(0xff123401, viewer.node().imageSequenceFrames.get(1)[0]);
        assertNotSame(image.imageSequenceFrames.get(1), viewer.node().imageSequenceFrames.get(1));
        assertEquals(PixelEditorToolRail.Tool.RECT, viewer.tool());
        assertEquals(0.45f, viewer.brushOpacity());
        assertEquals(7, viewer.brushSize());
        assertEquals("2", box(viewer, "sizeWField").getValue());
        assertTrue(ArPanelMediaView.capture(viewer).isEmpty());
        assertFalse(viewer.mouseClicked(230, 230, 0));
        viewer.tick();
        viewer.onClose();
        viewer.sendFrameSync();
        viewer.removed();
        assertEquals(0xff888888, image.imagePixels[0]);
        var g = Draws.create();
        assertTrue(new ArPanelMediaView().render(tag, root, parent.id, g, 800, 480, -1, -1));
        assertTrue(g.activeFrame);
    }

    @Test
    void invalidDimensionsTruncationAndOverlongIntegersAreRejected() {
        var editor = new PixelEditorScreen(BlockPos.ZERO, new GraphNode(1, NodeType.IMAGE, 0, 0), null, -1);
        var tag = ArPanelMediaView.capture(editor);
        assertNotNull(ArPanelMediaView.decode(tag, null, -1, 800, 480));
        byte[] valid = tag.getByteArray("draft");
        tag.putByteArray("draft", Arrays.copyOf(valid, valid.length - 1));
        assertNull(ArPanelMediaView.decode(tag, null, -1, 800, 480));
        valid[1] = 0;
        tag.putByteArray("draft", valid);
        assertNull(ArPanelMediaView.decode(tag, null, -1, 800, 480));
        var nbs = new CompoundTag();
        nbs.putByteArray("draft", new byte[]{1, -1, -1, -1, -1, -1, -1});
        assertNull(ArPanelMediaView.decode(nbs, null, -1, 800, 480));
        nbs.putByteArray("draft", new byte[ArPanelMediaView.MAX_DATA + 1]);
        assertNull(ArPanelMediaView.decode(nbs, null, -1, 800, 480));
        assertTrue(ArPanelMediaView.capture(null).isEmpty());
    }

    // 与无头 Minecraft 夹具相同，跳过依赖游戏注册表的构造过程。真实 render 只替换 GPU 绘制原语。
    // As in the Minecraft fixture, skip registry-dependent construction. Stub only the GPU drawing primitives.
    private static final class Draws extends GuiGraphics {
        private boolean title, duration, activeFrame;
        private PoseStack pose;
        private Draws() { super(null, null); }
        static Draws create() throws ReflectiveOperationException {
            var unsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            unsafe.setAccessible(true);
            var g = (Draws) ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(Draws.class);
            g.pose = new PoseStack();
            return g;
        }
        @Override public PoseStack pose() { return pose; }
        @Override public void fill(int x, int y, int r, int b, int color) {
            if (color == 0xff123402) activeFrame = true;
        }
        @Override public void renderOutline(int x, int y, int w, int h, int color) {}
        @Override public void blitSprite(ResourceLocation sprite, int x, int y, int w, int h) {}
        @Override public boolean containsPointInScissor(int x, int y) { return true; }
        @Override public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            if (text.contains("visible title")) title = true;
            if (text.contains("/ 70001")) duration = true;
            return x;
        }
        @Override public int drawString(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
            return x;
        }
    }
}
