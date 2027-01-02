package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.ChannelLayout;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinId;
import io.github.y15173334444.create_schematic_compute.graph.PinType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 注册和播放共用节点构造与接线规则。 / Registration and playback share graph and wiring rules. */
final class TutorialGraphs {
    static final Node AUDIO_BUS = new Node(NodeType.BUS_IN.id, NodeType.BUS_IN.id, 0);
    static final Port SOUND = new Port(AUDIO_BUS.key(), "audio:sound");

    private TutorialGraphs() {}

    static GraphNode add(NodeGraph graph, Node spec) {
        return add(graph, spec, null);
    }

    static GraphNode add(NodeGraph graph, Node spec, NodeTutorial course) {
        var signal = course == null ? null : SignalTutorials.example(course);
        if (CustomNodeRegistry.isRegistered(spec.typeId()))
            return graph.addNode(NodeType.CUSTOM, spec.typeId(), 0, 0);
        NodeType type = NodeType.BY_ID.get(spec.typeId());
        if (type == null || signal == null && TutorialRegistry.builtIn(type) == null
                && !InputTutorials.helper(course, spec) && !EncapTutorials.contains(course))
            throw new IllegalArgumentException("Unsupported or unknown tutorial node " + spec.typeId());
        GraphNode node = graph.addNode(type, 0, 0);
        if (type == NodeType.CONST) node.params[0] = spec.value();
        if (signal != null) signal.configure(node);
        if (type == NodeType.VEC3_CONST && VectorTutorials.contains(course))
            VectorTutorials.configure(node, spec);
        configureExample(course, node);
        if (EncapTutorials.contains(course)) EncapTutorials.configure(graph, node, spec);
        // 解析后再收集动态引脚。单节点演示从默认公式开始，接线图使用示范终稿。
        // Resolve dynamic pins before indexing. The panel starts at the default, wiring at the finished example.
        if (course == FormulaTutorial.COURSE && type == NodeType.FORMULA)
            FormulaTutorial.update(node, FormulaTutorial.SCRIPT);
        return node;
    }

    // 课程覆盖范围可以扩大，附属 API 的内置助手名单仍与 NodeTutorial.Node 一致。
    // Adding a course must not implicitly expand the addon helper list documented on NodeTutorial.Node.
    private static boolean helper(NodeType type) {
        return switch (type) {
            case CUSTOM, CONST, ADD, SUB, MUL, DIV, MOD, POW, ROOT, ABS, INTERP, CEIL, FLOOR,
                GT, LT, EQ, GE, LE -> true;
            default -> false;
        };
    }

    static boolean usesAudioBus(NodeTutorial course) {
        return course == AmplifierTutorial.COURSE || course == WaveShaperTutorial.COURSE
            || course == ChannelSplitTutorial.COURSE || course == SpeakerPlayTutorial.COURSE;
    }

    // 示例音频只声明在临时图中。整形课的手调从默认直线开始，接线图用演示终稿。
    // Declare audio only on the isolated graph. The shaper starts straight and uses the final curve for wiring.
    static void configureExample(NodeTutorial course, GraphNode node) {
        if (node.type == NodeType.BUS_IN && usesAudioBus(course)) {
            node.signalName = "drive";
            node.signalBands.add("sound");
            node.bandTypes.add(PinType.AUDIO);
            if (course == SpeakerPlayTutorial.COURSE) {
                node.signalBands.addAll(List.of("left", "rpm"));
                node.bandTypes.addAll(List.of(PinType.AUDIO, PinType.FLOAT));
            }
        } else if (BasicTutorials.frequency(course) && node.type.id.equals(course.target()))
            BasicTutorials.setFrequency(node);
        else if (course == AmplifierTutorial.COURSE) AmplifierTutorial.configure(node);
        else if (course == WaveShaperTutorial.COURSE && node.type == NodeType.WSHAPE)
            WaveShaperTutorial.setPoint(node, WaveShaperTutorial.GOAL);
        else InputTutorials.configure(course, node);
    }

    // 常量和向量常数仅在各自主讲课开放参数引脚。辅助常量仍然只读。
    // Only the target of each constant lesson exposes its parameters. Helpers remain read-only.
    static int visibleInputs(GraphNode node, NodeTutorial course, Node spec) {
        return (course == BasicTutorials.CONSTANT || course == VectorTutorials.CONSTANT) && spec.key().equals(course.target())
            ? node.inputs() : visibleInputs(node);
    }

    // 只开放本课要接线的参数。功放同时有主体音频口和编辑区增益口。
    // Expose parameter pins only where taught. Amplifier has a body input and a panel input.
    static int visibleInputs(GraphNode node) {
        return switch (node.type) {
            case BUS_OUT -> node.bandCount();
            case DIRECTION, POSITION, CLUTCH, AMP -> node.inputs();
            default -> node.functionalInputs();
        };
    }

    static int visibleOutputs(GraphNode node) {
        if (node.type == NodeType.BUS_IN) return node.bandCount();
        return NodeRenderer.drawsOutputPins(node) ? node.outputs() : 0;
    }

    // 内置课的接线图总从演示终值开始，跳过或改错手调都不影响读数。附属沿用注册默认值。
    // Seed built-in wiring from the scripted final settings, independent of skips or edits.
    // Addon diagrams continue to use registered defaults.
    static void preset(GraphNode node, Panel panel) {
        if (panel == null || node.type == NodeType.CUSTOM) return;
        var controls = new TutorialPanelControls(node);
        for (var step : panel.demo()) node.params[controls.control(step.key()).slot()] = step.value();
    }

    // 每个输入最多一条线。按输入匹配，忽略作者与玩家的接线顺序。
    // One wire per input. Match by destination, regardless of declaration or gesture order.
    static Map<Port, Port> wiring(List<Wire> wires) {
        return wiring(wires, false);
    }

    private static Map<Port, Port> wiring(List<Wire> wires, boolean swapOutput) {
        Map<Port, Port> map = new HashMap<>();
        for (var wire : wires) {
            if (map.put(wire.to(), wire.from()) != null && !swapOutput)
                throw new IllegalArgumentException("Duplicate tutorial input " + wire.to());
        }
        return Map.copyOf(map);
    }

    static void validate(NodeTutorial course, String ownerId) {
        var graph = NodeGraph.isolatedPreview();
        var signal = SignalTutorials.example(course);
        Set<String> keys = new HashSet<>();
        Set<Port> inputs = new HashSet<>(), outputs = new HashSet<>();
        String namespace = ownerId.substring(0, ownerId.indexOf(':') + 1);
        for (var spec : course.nodes()) {
            if (!keys.add(spec.key()))
                throw new IllegalArgumentException("Repeated tutorial node key " + spec.key());
            if (spec.key().equals(course.target()) && !spec.typeId().equals(ownerId))
                throw new IllegalArgumentException("The tutorial target must be " + ownerId);
            var node = add(graph, spec, course);
            boolean clock = TimingTutorials.contains(course) && spec.equals(TimingTutorials.CLOCK);
            if (signal == null && !clock && !spec.key().equals(course.target()) && !helper(node.type)
                    && !(VectorTutorials.contains(course) && node.type == NodeType.VEC3_CONST)
                    && !InputTutorials.helper(course, spec) && !(usesAudioBus(course) && AUDIO_BUS.equals(spec))
                    && !(course == ChannelSplitTutorial.COURSE && ChannelSplitTutorial.SHAPER.equals(spec))
                    && !EncapTutorials.contains(course))
                throw new IllegalArgumentException("Unsupported tutorial helper " + spec.typeId());
            if (node.type == NodeType.CUSTOM && !spec.typeId().startsWith(namespace))
                throw new IllegalArgumentException("Foreign tutorial node " + spec.typeId());
            if (course.panel() != null && spec.key().equals(course.target())) {
                validatePanel(course.panel(), node);
                // 布局决定接线图的输出集合。先验证默认面板，再按演示终值枚举引脚。
                // Validate the default panel, then collect ports for the demonstrated layout.
                preset(node, course.panel());
            }
            // 只认当前定义的精确 ID，排除只读参数及旧存档的宽松引脚匹配。
            // Accept canonical pin IDs only, excluding read-only parameters and save migration aliases.
            for (int i = 0; i < visibleInputs(node, course, spec); i++) inputs.add(new Port(spec.key(), node.inputPinId(i)));
            for (int i = 0; i < visibleOutputs(node); i++) outputs.add(new Port(spec.key(), node.outputPinId(i)));
        }
        if (!keys.contains(course.target()))
            throw new IllegalArgumentException("Unknown tutorial target " + course.target());

        var demonstrated = new ArrayList<>(course.initial());
        for (var step : course.demo()) demonstrated.add(step.wire());
        // 只有输出课的演示会按次序换源。每个静态场景仍要求每个输入只有一个来源。
        // Only the output demo swaps sources in sequence. Every snapshot still needs unique destinations.
        var example = wiring(demonstrated, course == EncapTutorials.OUTPUT);
        var initial = wiring(course.initial());
        validatePorts(course, demonstrated, inputs, outputs);

        Set<Map<Port, Port>> seen = new HashSet<>();
        boolean solved = false;
        for (Scene scene : course.scenes()) {
            validatePorts(course, scene.wires(), inputs, outputs);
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

    // 面板先于接线课，使用主讲节点的默认值。播放与校验共用同一份控件表和量化规则。
    // The panel precedes wiring and uses the target's defaults. Share controls and snapping with playback.
    private static void validatePanel(Panel panel, GraphNode node) {
        var controls = new TutorialPanelControls(node);
        for (var step : panel.demo()) {
            if (!canSet(controls, node, step.key(), step.value(), null))
                throw new IllegalArgumentException("Invalid tutorial adjustment " + step);
        }
        for (var goal : panel.goals()) {
            if (!canSet(controls, node, goal.key(), goal.value(), goal))
                throw new IllegalArgumentException("Unreachable tutorial goal " + goal);
        }
    }

    // 容差只能弥补量化误差，不能扩大范围或引入不存在的开关和循环档位。
    // Tolerance can cover quantization, never extend a range or invent toggle or cycler states.
    private static boolean canSet(TutorialPanelControls controls, GraphNode node, String key, float value, Goal goal) {
        var control = controls.control(key);
        if (control == null) return false;
        if (control.numeric()) return Float.isFinite(value);
        if (node.type == NodeType.CHANNEL)
            return value >= 0 && value < ChannelLayout.layoutCount() && value == Math.rint(value);
        if (node.type == NodeType.HUD_PITCH_LADDER) return TutorialPanelControls.validLadder(control.slot(), value);
        if (InputTutorials.binding(node.type)) return TutorialBindingPanel.offers(node.type, value);
        var pad = control.pad();
        var widget = control.widget();
        if (pad == null && widget == null) return value == 0 || value == 1;
        if (widget != null && widget.kind() == CustomWidget.Kind.CYCLER)
            return value >= 0 && value < widget.states() && value == Math.rint(value);
        if (widget != null && widget.kind() == CustomWidget.Kind.STEPPER) {
            // 步进从参数默认值起算，步长可以为负。 / Steppers start at the default and allow negative steps.
            double start = node.params[control.slot()];
            float nearest = (float) (start + Math.rint((value - start) / widget.step()) * widget.step());
            return goal == null ? Math.abs(nearest - value) <= 1e-6f : goal.accepts(nearest);
        }

        boolean vertical = pad != null && key.equals(pad.yParamKey());
        float min = pad == null ? widget.min() : vertical ? pad.minY() : pad.minX();
        float max = pad == null ? widget.max() : vertical ? pad.maxY() : pad.maxX();
        if (value < min || value > max) return false;
        if (goal == null) return Math.abs(controls.snap(key, value) - value) <= 1e-6f;

        // 练习还受轨道长度限制。只在注册时逐个检查逻辑像素，复用拖动的取值规则。
        // Practice is also limited by track length. Check each logical pixel once at registration using drag math.
        var low = controls.target(key, min);
        var high = controls.target(key, max);
        int span = Math.round(vertical ? low.y() - high.y() : high.x() - low.x());
        for (int pixel = 0; pixel <= span; pixel++) {
            float actual = pad == null ? EditWidgetGeometry.sliderValueAt(widget, pixel, 0, span)
                : EditWidgetGeometry.padAxisValue(min, max, pixel, 0, span, vertical);
            if (goal.accepts(actual)) return true;
        }
        return false;
    }

    private static void validatePorts(NodeTutorial course, List<Wire> wires, Set<Port> inputs, Set<Port> outputs) {
        // 内部端口开始时是灰色。逐条在空白副本上接线，按真实推断规则校验每个场景。
        // Inner ports start grey. Replay each scene in a fresh preview to validate real type inference.
        boolean dynamic = course == EncapTutorials.INPUT || course == EncapTutorials.OUTPUT;
        var graph = dynamic ? NodeGraph.isolatedPreview() : null;
        Map<String, GraphNode> nodes = dynamic ? new HashMap<>() : Map.of();
        if (dynamic) {
            for (var spec : course.nodes()) nodes.put(spec.key(), add(graph, spec, course));
        }
        for (Wire wire : wires) {
            if (!outputs.contains(wire.from()) || !inputs.contains(wire.to())
                || wire.from().node().equals(wire.to().node())
                || (dynamic ? !graph.addConnectionWithPinIds(nodes.get(wire.from().node()).id, wire.from().pinId(),
                        nodes.get(wire.to().node()).id, wire.to().pinId())
                    : PinId.typeOf(wire.from().pinId()) != PinId.typeOf(wire.to().pinId())))
                throw new IllegalArgumentException("Invalid tutorial wire " + wire);
        }
    }
}
