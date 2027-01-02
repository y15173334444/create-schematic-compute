package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.CutEdgePlanner;
import io.github.y15173334444.create_schematic_compute.graph.HostEvalOrder;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.graph.TopoStats;
import io.github.y15173334444.create_schematic_compute.graph.TopoStats.ChannelEdge;
import io.github.y15173334444.create_schematic_compute.graph.TopoStats.HostId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 音频面进全局拓扑序的锚（§9.1-5 平台级收口，2026-11-20 扩面）：音频身份边
 * （{@link HostChannelCensus#audioCensusKey}）进 BE 级依赖图之后——
 * <ul>
 *   <li>BUS_OUT→BUS_IN 音频对按拓扑序收敛（发布方在前 = 同刻收敛）；</li>
 *   <li>跨维度音频对凭维度无关身份同样成边、同样有序（AudioBands 全局表口径）；</li>
 *   <li>含音频边的混合环进切边规划（每真环分量恰切一条、全员入序）；</li>
 *   <li>音频自环照自环边优先被切。</li>
 * </ul>
 * 从真实节点图普查，测试拓扑核心（{@code TopoStats.buildHostGraph(Map)} / {@link HostEvalOrder} /
 * {@link CutEdgePlanner} 全 headless）。
 *
 * <p>Anchors for the audio plane joining the global topological order (the §9.1-5
 * platform-level closure, the 2026-11-20 widening): with audio-identity edges
 * ({@link HostChannelCensus#audioCensusKey}) inside the BE-level dependency graph —</p>
 * <ul>
 *   <li>BUS_OUT→BUS_IN audio pairs converge topologically (publisher first = same-tick
 *       convergence);</li>
 *   <li>cross-dimension audio pairs form and honor edges through the dimension-agnostic
 *       identity (the AudioBands global-table criterion);</li>
 *   <li>mixed cycles containing an audio edge enter the cut planning (exactly one cut per
 *       genuine cyclic component, every member enters the order);</li>
 *   <li>an audio self-loop is cut under the self-loop-first rule.</li>
 * </ul>
 * <p>Censuses from real node graphs drive the topology tests headlessly.</p>
 */
@DisplayName("音频面拓扑序：身份边成图、发布方在前、跨维度成边、混合环切边")
class AudioCensusOrderTest {

    private static final String DIM_A = "csc_test:dim_a";
    private static final String DIM_B = "csc_test:dim_b";

    private static HostId host(String dim, int x) { return new HostId(dim, x, 64, 100); }

    private static NodeGraph musicBus(NodeType... types) {
        var g = new NodeGraph();
        for (NodeType type : types) {
            var n = g.addNode(type, 0, 0);
            n.signalName = "music";
            n.signalBands.add("lead");
            n.bandTypes.add(PinType.AUDIO);
        }
        return g;
    }

    private static void privateSignal(NodeGraph g, NodeType type, String name, PinType pin) {
        var n = g.addNode(type, 0, 0);
        n.signalName = name;
        n.bandTypes.set(0, pin);
    }

    private static TopoStats.HostGraph musicPair(HostId pub, HostId reader) {
        return TopoStats.buildHostGraph(Map.of(
            pub, HostChannelCensus.census(musicBus(NodeType.BUS_OUT), pub.dimension()),
            reader, HostChannelCensus.census(musicBus(NodeType.BUS_IN), reader.dimension())));
    }

    private static String musicBand() {
        return HostChannelCensus.audioCensusKey(AudioBands.bandKey("music", "lead"));
    }

    @Test
    @DisplayName("同维度的音频身份边和逻辑通道边并存，BUS_OUT 先于 BUS_IN 求值")
    void audioIdentityEdgeOrdersPublisherBeforeReader() {
        var pub = host(DIM_A, 10);
        var reader = host(DIM_A, 1);
        var g = musicPair(pub, reader);

        String channel = SignalBus.runInDimension(DIM_A, () -> SignalBus.key("music"));
        assertEquals(List.of(new ChannelEdge(musicBand(), pub, reader), new ChannelEdge(channel, pub, reader)),
            g.edges());
        assertEquals(List.of(pub, reader), HostEvalOrder.evaluationOrder(g, Set.of()),
            "发布方先于读者——同刻收敛（§5.2 方案 A；纯音频链由此从稳定 1 刻变 0 刻）");
    }

    @Test
    @DisplayName("跨维度仅靠音频身份成边，dim_b 的发布方先于 dim_a 的读者")
    void crossDimensionAudioPairsAreOrderedThroughTheAgnosticIdentity() {
        var pub = host(DIM_B, 1);
        var reader = host(DIM_A, 10);
        var g = musicPair(pub, reader);

        assertEquals(List.of(new ChannelEdge(musicBand(), pub, reader)), g.edges());
        assertEquals(List.of(pub, reader), HostEvalOrder.evaluationOrder(g, Set.of()),
            "跨维度音频对同样进同刻收敛序");
    }

    @Test
    @DisplayName("含音频边的混合环进切边规划：恰切一条、全员入序")
    void mixedCycleWithAnAudioEdgeGetsExactlyOneCut() {
        // 两条音频边分别跨维度去、回，避免同维度的逻辑通道边掩盖音频边缺失。
        // Both audio links cross dimensions so a local channel edge cannot hide a missing audio dependency.
        var pub = host(DIM_A, 1);
        var reader = host(DIM_B, 10);
        var relay = host(DIM_A, 20);
        var source = musicBus(NodeType.BUS_OUT);
        privateSignal(source, NodeType.PRIVATE_IN, "ch", PinType.FLOAT);
        var sink = musicBus(NodeType.BUS_IN);
        privateSignal(sink, NodeType.PRIVATE_OUT, "reply", PinType.AUDIO);
        var feedback = new NodeGraph();
        privateSignal(feedback, NodeType.PRIVATE_IN, "reply", PinType.AUDIO);
        privateSignal(feedback, NodeType.PRIVATE_OUT, "ch", PinType.FLOAT);
        var g = TopoStats.buildHostGraph(Map.of(
            pub, HostChannelCensus.census(source, pub.dimension()),
            reader, HostChannelCensus.census(sink, reader.dimension()),
            relay, HostChannelCensus.census(feedback, relay.dimension())));

        var music = new ChannelEdge(musicBand(), pub, reader);
        String channel = SignalBus.runInDimension(DIM_A, () -> SignalBus.key("ch"));
        assertEquals(List.of(music, new ChannelEdge(HostChannelCensus.audioCensusKey("reply"), reader, relay),
            new ChannelEdge(channel, relay, pub)), g.edges());
        var plan = CutEdgePlanner.plan(g);
        assertEquals(Set.of(music), plan.cutEdges(), "只切全序最小的 BUS 音频边");
        var order = HostEvalOrder.evaluationOrder(g, plan.cutEdges());
        assertEquals(List.of(reader, relay, pub), order, "全员按剩余 PRIVATE 音频边和浮点通道边入序");
    }

    @Test
    @DisplayName("音频自环（同宿主发读同频段）成自环边，切边规划按自环边优先截断")
    void audioSelfLoopFormsAndIsCutFirst() {
        var h = host(DIM_A, 1);
        var graph = musicBus(NodeType.BUS_OUT, NodeType.BUS_IN);
        var g = TopoStats.buildHostGraph(Map.of(h, HostChannelCensus.census(graph, h.dimension())));

        var audio = new ChannelEdge(musicBand(), h, h);
        String channel = SignalBus.runInDimension(DIM_A, () -> SignalBus.key("music"));
        assertEquals(List.of(audio, new ChannelEdge(channel, h, h)), g.edges());
        var plan = CutEdgePlanner.plan(g);
        assertEquals(Set.of(audio), plan.cutEdges(), "同一分量只切排序最前的音频自环");
        assertEquals(List.of(h), HostEvalOrder.evaluationOrder(g, plan.cutEdges()));
    }
}
