package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.network.BlobDataPacket;
import io.github.y15173334444.create_schematic_compute.network.BlobRegistry;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 复制封装时，每次重做都要重新上传曲目。 / Redoing a copied box must upload its song again. */
class CopiedSongHistoryTest implements GraphEditor.Host {
    private final NodeGraph graph = new NodeGraph();
    private final UUID actor = UUID.randomUUID();
    private final List<GraphOp> sent = new ArrayList<>();
    private final List<BlobDataPacket> chunks = new ArrayList<>();
    private final List<byte[]> songs = new ArrayList<>();
    private final GraphEditor ed = new GraphEditor(this, null);

    @Override public NodeGraph getGraph() { return graph; }
    @Override public GraphEditor getEditor() { return ed; }
    @Override public UUID getPlayerUUID() { return actor; }
    @Override public void saveGraph() {}
    @Override public void toggleRunning(boolean start) {}
    @Override public boolean isRunning() { return false; }
    @Override public Screen asScreen() { return null; }

    @Override public void uploadSongChunk(BlobDataPacket packet) {
        chunks.add(packet);
        BlobRegistry.receive(packet, actor);
    }

    @Override public void sendOp(GraphOp op) {
        sent.add(op);
        if (op.type() == OpType.SET_SONG) {
            // 和服务端一样在引用到达时取走字节，重放旧引用会拿到空值。
            // Consume the bytes on receipt, as the server does. A stale reference now resolves to null.
            songs.add(BlobRegistry.poll(op.blobRefId(), op.actor()));
        }
    }

    @Test
    void repeatedRedoUploadsOriginalSongToAssignedOwnerBeforeReferencingIt() {
        var rootMusic = graph.addNode(NodeType.MUSIC, 0, 0);
        rootMusic.song.songName = "root";
        var source = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        source.subGraph = new NodeGraph();
        var music = source.subGraph.addNode(NodeType.MUSIC, 0, 0);
        assertEquals(rootMusic.id, music.id);
        music.song.songName = "child";
        music.song.description = "x".repeat(BlobDataPacket.MAX_CHUNK_SIZE);
        music.song.putNote(5, 0, 1, 45, 90, 100, 0);
        var original = music.song.write();
        ed.selectedNodes.add(source);
        assertTrue(ed.sel.duplicateSelection());
        assertEquals(1, sent.size());
        handleAck(new GraphEditAckPacket(getBlockPos(), sent.getFirst().tempId(), 7, 1));
        for (int round = 0; round < 3; round++) {
            if (round > 0) {
                ed.history.opUndo();
                assertNull(graph.findNode(7));
                assertTrue(chunks.isEmpty());
                ed.history.opRedo();
            }
            var ops = sent.stream().filter(op -> op.type() == OpType.SET_SONG).toList();
            assertEquals(1, ops.size());
            var op = ops.getFirst();
            assertEquals(7, op.ownerNodeId());
            assertEquals(music.id, op.targetNodeId());
            assertEquals(2, chunks.size());
            for (var chunk : chunks) {
                assertEquals(op.blobRefId(), chunk.blobId());
                assertEquals(music.id, chunk.nodeId());
            }
            assertArrayEquals(original, songs.get(round));
            var copy = graph.findNode(7).subGraph.findNode(music.id);
            assertArrayEquals(original, copy.song.write());
            copy.song.songName = "edited";
            copy.song.removeNote(5, 0);
            assertArrayEquals(original, music.song.write());
            assertEquals("root", rootMusic.song.songName);
            chunks.clear();
            sent.clear();
        }
    }
}
