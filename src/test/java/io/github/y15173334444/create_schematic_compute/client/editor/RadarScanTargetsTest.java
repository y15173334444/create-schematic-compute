package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 实际目标表来自宿主快照，独立于当前画布和扫描草稿。
 *  The host snapshot supplies the full assignment list regardless of the active canvas or preview. */
class RadarScanTargetsTest implements GraphEditor.Host {
    private final NodeGraph root = new NodeGraph();
    private EvalSnapshot snapshot;
    private boolean running = true;

    @Override public NodeGraph getGraph() { return root; }
    @Override public EvalSnapshot getCachedEvalSnapshot() { return snapshot; }
    @Override public boolean isRunning() { return running; }
    @Override public void toggleRunning(boolean start) { running = start; }
    @Override public void saveGraph() {}
    @Override public Screen asScreen() { return null; }

    @Test
    void listMatchesAllocationOrderAndReadsOnlyTheOwningGraph() {
        var main = root.addNode(NodeType.TARGET_OUT, 0, 0);
        var first = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        first.displayText = "North";
        first.subGraph = new NodeGraph();
        var sameId = first.subGraph.addNode(NodeType.TARGET_OUT, 0, 0);
        var second = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        second.subGraph = new NodeGraph();
        var missing = second.subGraph.addNode(NodeType.TARGET_OUT, 0, 0);
        var another = root.addNode(NodeType.TARGET_OUT, 0, 0);
        root.remapNodeId(first.id, 12);
        root.remapNodeId(another.id, 9);
        var lower = root.addNode(NodeType.TARGET_OUT, 0, 0);
        root.remapNodeId(lower.id, 8);
        assertEquals(main.id, sameId.id);
        assertEquals(main.id, missing.id);
        snapshot = EvalSnapshot.capture(Map.of(main.id, new float[]{1, 2, 3, 55, 5}), null,
            Map.of(first.id, Map.of(sameId.id, new float[]{0, 0, 0, -77, 7})), null, null);
        var list = RadarScanPanel.Targets.read(this);
        assertEquals(List.of(new ScopedNode(-1, main), new ScopedNode(-1, lower),
            new ScopedNode(-1, another), new ScopedNode(first.id, sameId),
            new ScopedNode(second.id, missing)), list.outputs());
        assertEquals(List.of(55, 0, 0, -77, 0), list.outputs().stream().map(list::entityId).toList());
        assertEquals(List.of("", "", "", "North", ""), list.outputs().stream().map(list::ownerName).toList());
    }

    @Test
    void absentSnapshotAndStoppedRadarKeepRowsWithoutStaleTargets() {
        var node = root.addNode(NodeType.TARGET_OUT, 0, 0);
        var noSnapshot = RadarScanPanel.Targets.read(this);
        assertEquals(0, noSnapshot.entityId(noSnapshot.outputs().getFirst()));
        snapshot = EvalSnapshot.capture(Map.of(node.id, new float[]{0, 0, 0, 33}), null, null, null, null);
        toggleRunning(false);
        var stopped = RadarScanPanel.Targets.read(this);
        assertEquals(0, stopped.entityId(stopped.outputs().getFirst()));
        root.removeNode(node.id);
        assertEquals(List.of(), RadarScanPanel.Targets.read(this).outputs());
    }
}
