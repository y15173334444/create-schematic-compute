package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 显示布局、世界渲染与 HUD 共用的图层顺序。同层按主图、封装存储序从后往前画。
 *  Shared monitor draw order. Ties retain root then encapsulation storage order, back to front. */
public final class MonitorLayers {
    private record Child(GraphNode parent, int ownerId, NodeGraph graph, int generation) {}
    private final List<Child> children = new ArrayList<>();
    private NodeGraph root;
    private int generation;
    private List<ScopedNode> layers = List.of();

    /** 子图的单独编辑和同代际换图也应使缓存失效。只在失效时重新收集、排序。
     *  Child-only edits and equal-generation replacements invalidate the cached list too. */
    public List<ScopedNode> backToFront(NodeGraph graph) {
        if (graph == null) return List.of();
        if (root == graph && generation == graph.graphGeneration && childrenUnchanged()) return layers;
        root = graph;
        generation = graph.graphGeneration;
        children.clear();
        for (var n : graph.nodes) {
            if (n.type == NodeType.ENCAPSULATION)
                children.add(new Child(n, n.id, n.subGraph, n.subGraph == null ? 0 : n.subGraph.graphGeneration));
        }
        var ordered = new ArrayList<ScopedNode>();
        for (var entry : ScopedNode.all(graph)) {
            if (isLayer(entry.node())) ordered.add(entry);
        }
        ordered.sort(Comparator.comparingInt(layer -> layer.node().layerIndex));
        layers = List.copyOf(ordered);
        return layers;
    }

    private boolean childrenUnchanged() {
        for (var child : children) {
            if (child.parent.id != child.ownerId || child.parent.subGraph != child.graph
                    || child.graph != null && child.graph.graphGeneration != child.generation) return false;
        }
        return true;
    }

    public static boolean isLayer(GraphNode n) {
        return n != null && switch (n.type) {
            case TEXT, DATA, IMAGE, IMAGE_SEQUENCE, HUD_PITCH_LADDER -> true;
            default -> false;
        };
    }
}
