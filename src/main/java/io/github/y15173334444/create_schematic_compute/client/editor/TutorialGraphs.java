package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 注册和播放共用节点构造与接线规则。 / Registration and playback share graph and wiring rules. */
final class TutorialGraphs {
    private TutorialGraphs() {}

    static GraphNode add(NodeGraph graph, Node spec) {
        if (CustomNodeRegistry.isRegistered(spec.typeId()))
            return graph.addNode(NodeType.CUSTOM, spec.typeId(), 0, 0);
        NodeType type = switch (spec.typeId()) {
            case "const", "add", "sub", "mul", "div" -> NodeType.BY_ID.get(spec.typeId());
            default -> throw new IllegalArgumentException("Unsupported or unknown tutorial node " + spec.typeId());
        };
        GraphNode node = graph.addNode(type, 0, 0);
        if (type == NodeType.CONST) node.params[0] = spec.value();
        return node;
    }

    // 每个输入最多一条线。按输入匹配，忽略作者与玩家的接线顺序。
    // One wire per input. Match by destination, regardless of declaration or gesture order.
    static Map<Port, Port> wiring(List<Wire> wires) {
        Map<Port, Port> map = new HashMap<>();
        for (var wire : wires) {
            if (map.put(wire.to(), wire.from()) != null)
                throw new IllegalArgumentException("Duplicate tutorial input " + wire.to());
        }
        return Map.copyOf(map);
    }

    static void validate(NodeTutorial course, String ownerId) {
        var graph = new NodeGraph();
        Set<String> keys = new HashSet<>();
        Set<Port> inputs = new HashSet<>(), outputs = new HashSet<>();
        String namespace = ownerId.substring(0, ownerId.indexOf(':') + 1);
        for (var spec : course.nodes()) {
            if (!keys.add(spec.key()))
                throw new IllegalArgumentException("Repeated tutorial node key " + spec.key());
            if (spec.key().equals(course.target()) && !spec.typeId().equals(ownerId))
                throw new IllegalArgumentException("The tutorial target must be " + ownerId);
            var node = add(graph, spec);
            if (node.type == NodeType.CUSTOM && !spec.typeId().startsWith(namespace))
                throw new IllegalArgumentException("Foreign tutorial node " + spec.typeId());
            // 只认当前 schema 的精确 ID，排除常量只读参数及旧存档的宽松引脚匹配。
            // Accept only canonical body pin IDs, excluding read-only parameters and save migration aliases.
            for (int i = 0; i < node.functionalInputs(); i++) inputs.add(new Port(spec.key(), node.inputPinId(i)));
            for (int i = 0; i < node.outputs(); i++) outputs.add(new Port(spec.key(), node.outputPinId(i)));
        }
        if (!keys.contains(course.target()))
            throw new IllegalArgumentException("Unknown tutorial target " + course.target());

        var demonstrated = new ArrayList<>(course.initial());
        for (var step : course.demo()) demonstrated.add(step.wire());
        var example = wiring(demonstrated);
        var initial = wiring(course.initial());
        validatePorts(demonstrated, inputs, outputs);

        Set<Map<Port, Port>> seen = new HashSet<>();
        boolean solved = false;
        for (Scene scene : course.scenes()) {
            validatePorts(scene.wires(), inputs, outputs);
            var state = wiring(scene.wires());
            if (!seen.add(state)) throw new IllegalArgumentException("Duplicate tutorial scene " + state);
            if (scene.feedback() == Feedback.CORRECT || scene.feedback() == Feedback.ALTERNATE) {
                if (course.practice() != null && state.equals(initial))
                    throw new IllegalArgumentException("Practice already solved at the start");
                if (scene.feedback() == Feedback.CORRECT && state.equals(example)) solved = true;
            }
        }
        if (course.practice() != null && !solved)
            throw new IllegalArgumentException("Practice needs a CORRECT scene for the demonstrated wiring");
    }

    private static void validatePorts(List<Wire> wires, Set<Port> inputs, Set<Port> outputs) {
        for (Wire wire : wires) {
            if (!outputs.contains(wire.from()) || !inputs.contains(wire.to())
                || wire.from().node().equals(wire.to().node()))
                throw new IllegalArgumentException("Invalid tutorial wire " + wire);
        }
    }
}
