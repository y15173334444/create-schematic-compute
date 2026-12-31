package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** 教程中断线时只保留本地视图。重连后的节点一律从加入会话时收到的图中查找。
 *  Keep only the local view across a tutorial disconnect. Resolve nodes from the new join snapshot. */
final class TutorialReconnect {
    private TutorialReconnect() {}

    record Device(String server, UUID player, GlobalPos position, UUID instance) {}

    // 只保留一次断线。切服、换号、同址换机或玩家已开始操作时放弃恢复。
    // Keep one disconnect. Discard it on a server, account or device change, or fresh user input.
    static final class Pending {
        private Device device;
        private View view;

        void clear() {
            device = null;
            view = null;
        }

        void save(Device source, GraphEditor editor) {
            device = source;
            view = capture(editor);
        }

        boolean restore(Device target, GraphEditor editor, boolean interacted) {
            if (device == null) return false;
            if (!device.server.equals(target.server) || !device.player.equals(target.player)) {
                clear();
                return false;
            }
            if (!device.position.equals(target.position)) return false;
            var saved = view;
            boolean matches = device.instance.equals(target.instance);
            clear();
            if (!matches || interacted || editor.isInSubGraph() || editor.history.undoDepth() != 0) return false;
            saved.restore(editor);
            return true;
        }
    }

    private record Selection(int id, NodeType type, String customId) {
        static Selection of(GraphEditor editor, GraphNode n) {
            if (n == null || editor.awaitingNodeId(editor.ownerNodeId(), n.id)) return null;
            return new Selection(n.id, n.type, n.customId);
        }

        GraphNode resolve(NodeGraph graph) {
            var node = graph.findNode(id);
            return node != null && node.type == type && Objects.equals(node.customId, customId) ? node : null;
        }
    }

    static View capture(GraphEditor editor) {
        var menu = new CompoundTag();
        editor.renderer.addMenu.capturePanel(menu);
        menu.remove("focus");
        return new View(editor.cameraPath(), editor.ownerNodeId(), Selection.of(editor, editor.selectedNode),
            editor.selectedNodes.stream().map(n -> Selection.of(editor, n)).filter(Objects::nonNull).toList(),
            editor.sidebar.navigation(), menu);
    }

    record View(List<GraphEditor.CameraStep> path, int owner, Selection primary,
                List<Selection> selected, GraphSidebar.Navigation sidebar, CompoundTag menu) {
        void restore(GraphEditor editor) {
            // 如果队友已经删除封装，停在最后一个有效父图，不对同号节点应用子图选区。
            // Stop at the last surviving parent. Child selections must not leak into its ID space.
            for (var step : path) {
                editor.viewBookmarks.restoreCamera(step.x(), step.y(), step.zoom());
                if (step.childId() < 0) break;
                var child = editor.getGraph().findNode(step.childId());
                if (child == null || child.type != NodeType.ENCAPSULATION || child.subGraph == null) return;
                editor.enterSubGraph(child);
            }
            if (editor.ownerNodeId() != owner) return;
            var graph = editor.getGraph();
            editor.selectedNode = primary == null ? null : primary.resolve(graph);
            editor.selectedNodes.clear();
            for (var ref : selected) {
                var node = ref.resolve(graph);
                if (node != null) editor.selectedNodes.add(node);
            }
            editor.sidebar.restoreNavigation(sidebar);
            editor.renderer.addMenu.applyPanel(menu);
        }
    }
}
