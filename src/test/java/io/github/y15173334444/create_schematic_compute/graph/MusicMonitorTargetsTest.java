package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 功放电脑「监听音频节点」的候选排序与监听解析（{@link MusicMonitorTargets}）：y 升序、id 决胜；
 * 指定有效即用它，自动或悬空回落最上。侧栏页与盖子频谱都走这一份，是排序与回落的单源；
 * 接线锚在 client/editor 的 AmplifierMonitorWiringTest。
 * <p>Candidate ordering and target resolution for the amplifier computer's Monitor Audio Node
 * ({@link MusicMonitorTargets}): y ascending with an id tie-break; a valid pin wins, while
 * auto and a dangling pin fall back to the topmost. The sidebar page and the lid spectrum both
 * read this one source; the wiring anchors live in AmplifierMonitorWiringTest under
 * client/editor.</p>
 */
class MusicMonitorTargetsTest {

    @Test
    @DisplayName("候选排序与监听解析：y 升序、id 决胜；自动/悬空回落最上 / candidates sort y-ascending with an id tie-break and the fallback picks the topmost")
    void candidatesSortAndResolve() {
        NodeGraph g = new NodeGraph();
        GraphNode lower = g.addNode(NodeType.MUSIC, 0, 300);
        GraphNode top = g.addNode(NodeType.MUSIC, 0, 100);
        GraphNode tie = g.addNode(NodeType.MUSIC, 0, 100);
        g.addNode(NodeType.TEXT, 0, 0); // 非 MUSIC 不进候选 / non-MUSIC nodes stay out
        List<GraphNode> candidates = MusicMonitorTargets.musicCandidates(g);
        assertEquals(3, candidates.size(), "只收 MUSIC 节点");
        assertEquals(top.id, candidates.get(0).id, "y 最小在最上；同 y 时 id 小者在前");
        assertEquals(tie.id, candidates.get(1).id);
        assertEquals(lower.id, candidates.get(2).id);

        assertEquals(top.id, MusicMonitorTargets.resolve(g, -1, -1).id, "自动 = 最上");
        assertEquals(lower.id, MusicMonitorTargets.resolve(g, lower.id, -1).id, "指定有效即用它");
        assertEquals(top.id, MusicMonitorTargets.resolve(g, 99999, -1).id, "悬空回落最上");
        assertNull(MusicMonitorTargets.resolve(new NodeGraph(), -1, -1), "空图无目标");
    }
}
