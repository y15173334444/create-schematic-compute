package io.github.y15173334444.create_schematic_compute.graph;

import java.util.Comparator;
import java.util.List;

/**
 * 功放监听的单一候选顺序。屏幕、AR 面板与服务端频谱共用。
 * One candidate order shared by the amplifier screen, AR panel and server-side spectrum.
 */
public final class MusicMonitorTargets {
    private MusicMonitorTargets() {}

    private static final Comparator<ScopedNode> ORDER = Comparator
        .comparingDouble((ScopedNode s) -> s.node().y).thenComparingInt(s -> s.node().id);

    /** 主图和所有封装合并按 y、局部 id 排序，同号同高度时沿用主图优先、封装存储序。
     *  Sort all songs by y and local id. Ties keep root-first, then encapsulation storage order. */
    public static List<ScopedNode> musicCandidates(NodeGraph graph) {
        var rows = ScopedNode.all(graph, NodeType.MUSIC);
        if (rows.size() > 1) rows.sort(ORDER);
        return rows;
    }

    /** 只在键指定的作用域中查曲目，不把相邻图中的同号节点当作它。
     *  Resolve strictly in the keyed scope. An equal id in a sibling graph is a different song. */
    public static ScopedNode find(NodeGraph graph, long key) {
        int owner = ScopedNode.owner(key);
        int id = ScopedNode.nodeId(key);
        if (owner < -1 || id < 0) return null;
        var node = ScopedNode.find(graph, owner, id);
        return node != null && node.type == NodeType.MUSIC ? new ScopedNode(owner, node) : null;
    }

    /** 指定键悬空时回落最上方，保留原设置以便撤销删除后重挂。
     *  A dangling pin falls back to the topmost song, keeping the setting for undo. */
    public static ScopedNode resolve(NodeGraph graph, long pinned, long auto) {
        if (pinned != auto) {
            var song = find(graph, pinned);
            if (song != null) return song;
        }
        // 服务端逐 tick 只取最上方，不排序整表。 / The per-tick server tap needs only the first song.
        ScopedNode first = null;
        for (var song : ScopedNode.all(graph, NodeType.MUSIC))
            if (first == null || ORDER.compare(song, first) < 0) first = song;
        return first;
    }
}
