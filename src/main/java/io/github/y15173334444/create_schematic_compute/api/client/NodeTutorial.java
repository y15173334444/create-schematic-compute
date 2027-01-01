package io.github.y15173334444.create_schematic_compute.api.client;

import java.util.List;
import java.util.Objects;

/**
 * 客户端节点教程。示例图独立于玩家工程，课程按讲解、逐线演示、结果、可选练习播放。
 * 台词和提示使用附属语言文件里的完整翻译键。所有列表都会复制。
 * <p>A client tutorial with an isolated graph. Narration leads to an optional sequence of
 * wire demonstrations, a result and optional practice. Supply full translation keys in the
 * addon's language files. All lists are copied.</p>
 *
 * @param target 示例图中主讲节点的局部键 / local key of the node being taught
 * @param nodes 示例节点，按列排列 / nodes of the example, arranged in columns
 * @param initial 开始、重播和练习时已有的连线 / wiring at start, replay and practice reset
 * @param intro 至少一句讲解，每句由玩家推进 / one or more player-advanced lines
 * @param demo 自动逐条接入的线，纯讲解时留空 / wires to connect in order, empty for narration only
 * @param result 讲解或演示后的总结 / summary after narration or demonstration
 * @param practice 练习邀请和任务，纯观看时传 null / invitation and task, null to omit practice
 * @param scenes 按完整接线匹配的读数和反馈 / scripted readouts and feedback for exact wiring states
 * @see CustomNodeTutorials#register
 */
public record NodeTutorial(String target, List<Node> nodes, List<Wire> initial, List<Line> intro,
                           List<Demo> demo, Line result, Practice practice, List<Scene> scenes) {
    /** 复制脚本，避免调用方在播放期间修改。 / Snapshot the script before playback. */
    public NodeTutorial {
        requireKey(target);
        nodes = List.copyOf(nodes);
        initial = List.copyOf(initial);
        intro = List.copyOf(intro);
        demo = List.copyOf(demo);
        Objects.requireNonNull(result, "result");
        scenes = List.copyOf(scenes);
        if (intro.isEmpty()) throw new IllegalArgumentException("A tutorial needs an introduction");
    }

    /**
     * 同列节点按声明顺序从上到下排列。自定义节点使用已注册的默认参数。
     * Nodes in a column stack in declaration order. Custom nodes use registered defaults.
     * @param key 示例图内唯一的节点名 / unique local node key
     * @param typeId 同命名空间的自定义节点 ID 或 {@code const/add/sub/mul/div}
     *               / a custom node ID in the same namespace or one of those built-ins
     * @param column 非负列号，左小右大 / non-negative column, increasing to the right
     * @param value 常量的有限值，其他节点传 0 / finite constant value, zero for other nodes
     */
    public record Node(String key, String typeId, int column, float value) {
        /** 校验节点属性。 / Check node attributes. */
        public Node {
            requireKey(key);
            requireKey(typeId);
            if (column < 0 || !Float.isFinite(value) || (!"const".equals(typeId) && value != 0))
                throw new IllegalArgumentException("Invalid column or value for tutorial node " + key);
        }

        /**
         * 按默认参数摆放节点。 / Place a node with its defaults.
         * @param key 局部键 / local key
         * @param typeId 节点类型 ID / node type ID
         * @param column 列号 / column
         */
        public Node(String key, String typeId, int column) {
            this(key, typeId, column, 0);
        }

        /**
         * 放置只读常量。 / Place a read-only constant.
         * @param key 局部键 / local key
         * @param column 列号 / column
         * @param value 常量值 / constant value
         * @return 示例节点 / example node
         */
        public static Node constant(String key, int column, float value) {
            return new Node(key, "const", column, value);
        }
    }

    /**
     * 引脚方向由连线端点决定。 / The wire end determines pin direction.
     * @param node 局部键 / local node key
     * @param pinId 稳定引脚 ID，如 {@code float:0} / stable pin ID, e.g. {@code float:0}
     */
    public record Port(String node, String pinId) {
        /** 标签翻译不参与寻址。 / Labels do not participate in addressing. */
        public Port {
            requireKey(node);
            requireKey(pinId);
        }
    }

    /**
     * 一条输出到输入的连线。 / A connection from an output to an input.
     * @param from 源输出 / source output
     * @param to 目标输入 / destination input
     */
    public record Wire(Port from, Port to) {
        /** 需要两个端点。 / Both endpoints are required. */
        public Wire {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
        }

        /**
         * 用稳定 ID 描述连线。 / Describe a wire using stable IDs.
         * @param fromNode 源节点键 / source key
         * @param fromPinId 输出引脚 / output pin
         * @param toNode 目标节点键 / destination key
         * @param toPinId 输入引脚 / input pin
         */
        public Wire(String fromNode, String fromPinId, String toNode, String toPinId) {
            this(new Port(fromNode, fromPinId), new Port(toNode, toPinId));
        }
    }

    /**
     * 一句对白及画布提示。 / One line and its canvas caption.
     * @param dialogue 台词译键 / dialogue translation key
     * @param caption 画布简短提示译键 / short caption translation key
     */
    public record Line(String dialogue, String caption) {
        /** 检查两处译键。 / Require both translation keys. */
        public Line {
            requireKey(dialogue);
            requireKey(caption);
        }
    }

    /**
     * 一步演示。 / One step of the automatic demonstration.
     * @param wire 该步新增的连线 / wire added in this step
     * @param line 演示时的台词与提示 / narration and caption during this step
     */
    public record Demo(Wire wire, Line line) {
        /** 每步都要指定连线与台词。 / Require a wire and narration for each step. */
        public Demo {
            Objects.requireNonNull(wire, "wire");
            Objects.requireNonNull(line, "line");
        }
    }

    /**
     * 练习从初始图开始，玩家可以删除已有连线。 / Practice starts with the initial wiring, which can be removed.
     * @param invite 邀请练习 / invitation
     * @param task 开始练习时的对白与持续目标 / opening feedback and persistent goal
     * @param invalid 非法连线的台词译键 / invalid wire dialogue key
     * @param occupied 输入被占用时的默认台词译键 / default occupied input dialogue key
     */
    public record Practice(Line invite, Line task, String invalid, String occupied) {
        /** 检查练习所需的提示。 / Check required prompts. */
        public Practice {
            Objects.requireNonNull(invite, "invite");
            Objects.requireNonNull(task, "task");
            requireKey(invalid);
            requireKey(occupied);
        }
    }

    /** 练习动作和判定。 / Practice reactions and outcomes. */
    public enum Feedback {
        /** 提示，继续练习。 / Hint, continue. */
        HINT,
        /** 反馈错误，允许修正。 / Retry, allow corrections. */
        RETRY,
        /** 预期解，点头通过。 / Expected solution, nod and pass. */
        CORRECT,
        /** 其他有效解，好奇地通过。 / Alternative solution, pass with curiosity. */
        ALTERNATE
    }

    /**
     * 连线顺序无关。每种组合只能声明一次。读数由作者预设，客户端不求值。
     * Each wiring state may occur once, in any order. The client displays scripted values without evaluation.
     * @param wires 此时图中全部连线 / all wires present in this state
     * @param readout 主讲节点下的译键或数字算式，空串隐藏 / translation key or numeric expression, empty to hide
     * @param feedback 练习反馈 / reaction during practice
     * @param dialogue 练习时的台词译键 / practice dialogue key
     * @param occupied 输入占用提示译键，空串使用练习默认值 / occupied input key, empty for practice default
     */
    public record Scene(List<Wire> wires, String readout, Feedback feedback, String dialogue, String occupied) {
        /** 保存完整接线。 / Snapshot the full wiring. */
        public Scene {
            wires = List.copyOf(wires);
            Objects.requireNonNull(readout, "readout");
            Objects.requireNonNull(feedback, "feedback");
            requireKey(dialogue);
            Objects.requireNonNull(occupied, "occupied");
            if (!occupied.isEmpty()) requireKey(occupied);
        }

        /**
         * 复用练习的占用提示。 / Use the practice's default occupied input prompt.
         * @param wires 全部连线 / all wires
         * @param readout 预排读数 / scripted readout
         * @param feedback 练习反馈 / practice reaction
         * @param dialogue 台词译键 / dialogue key
         */
        public Scene(List<Wire> wires, String readout, Feedback feedback, String dialogue) {
            this(wires, readout, feedback, dialogue, "");
        }
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Missing tutorial key");
    }
}
