package io.github.y15173334444.create_schematic_compute.graph;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 功放电脑监听目标的纯解析：候选排序（y 升序、id 决胜，与封装 IO 同口径）与生效目标回落。
 * 侧栏「监听音频」页的高亮/列表顺序与频谱取数共用这一份逻辑。
 * <p>Pure resolution of the amplifier computer's monitored target: the candidate ordering
 * (y ascending, id tie-break — the encapsulation-IO rule) and the effective-target fallback.
 * The sidebar's Monitor Audio page and the spectrum tap share this one source.</p>
 */
public final class MusicMonitorTargets {
    private MusicMonitorTargets() {}

    /** 图内全部 MUSIC 节点，按 y 升序、id 决胜——列表顺序即「自动」的目标顺序。
     *  Every MUSIC node in the graph, y ascending with an id tie-break — the list order is
     *  the auto target's order.
     *  @param graph 节点图 / the node graph
     *  @return 候选（新列表）/ the candidates (a new list) */
    public static List<GraphNode> musicCandidates(NodeGraph graph) {
        var list = new ArrayList<GraphNode>();
        for (var n : graph.nodes) if (n.type == NodeType.MUSIC) list.add(n);
        list.sort(Comparator.<GraphNode>comparingDouble(n -> n.y).thenComparingInt(n -> n.id));
        return list;
    }

    /** 生效监听目标：指定编号有效且为 MUSIC → 该节点；否则（自动 / 悬空 / 无）回落最上方。
     *  The effective monitored node: a valid pinned MUSIC id wins; otherwise (auto, dangling,
     *  or none) the topmost candidate.
     *  @param graph 节点图 / the node graph
     *  @param pinned 指定编号 / the pinned id
     *  @param auto 自动哨兵值 / the auto sentinel
     *  @return 生效节点或 null / the effective node, or null */
    public static GraphNode resolve(NodeGraph graph, int pinned, int auto) {
        if (pinned != auto) {
            GraphNode n = graph.findNode(pinned);
            if (n != null && n.type == NodeType.MUSIC) return n;
        }
        var candidates = musicCandidates(graph);
        return candidates.isEmpty() ? null : candidates.get(0);
    }
}
