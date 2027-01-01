package io.github.y15173334444.create_schematic_compute.api.client;

import java.util.List;
import java.util.Objects;

/**
 * 客户端节点教程。示例图独立于玩家工程，可在接线讲解与练习前演示面板操作并让玩家练习。
 * 台词和提示使用附属语言文件里的完整翻译键。所有列表都会复制。
 * <p>A client tutorial with an isolated graph. An optional panel demonstration and practice
 * precede the wiring lesson. Supply full translation keys in the addon's
 * language files. All lists are copied.</p>
 *
 * @param target 示例图中主讲节点的局部键 / local key of the node being taught
 * @param nodes 示例节点，按列排列 / nodes of the example, arranged in columns
 * @param initial 接线演示和接线练习的初始连线 / initial wires for wiring demonstrations and practice
 * @param intro 至少一句讲解，每句由玩家推进 / one or more player-advanced lines
 * @param demo 自动逐条接入的线，无接线演示时留空 / wires to connect in order, empty to omit wiring
 * @param result 讲解或演示后的总结 / summary after narration or demonstration
 * @param practice 接线练习邀请和任务，无接线练习时传 null / invitation and task, null to omit wiring practice
 * @param scenes 按完整接线匹配的读数和反馈 / scripted readouts and feedback for exact wiring states
 * @param panel 主讲节点的手调面板课程，无面板时传 null / manual controls on the target, null to omit the panel
 * @see CustomNodeTutorials#register
 */
public record NodeTutorial(String target, List<Node> nodes, List<Wire> initial, List<Line> intro,
                           List<Demo> demo, Line result, Practice practice, List<Scene> scenes, Panel panel) {
    /**
     * 保留原有的无面板课程构造方式。 / Preserve the original constructor for courses without a panel.
     * @param target 主讲节点键 / target key
     * @param nodes 示例节点 / example nodes
     * @param initial 初始连线 / initial wires
     * @param intro 开场讲解 / introduction
     * @param demo 接线演示 / wiring demonstration
     * @param result 演示总结 / summary
     * @param practice 可选接线练习 / optional wiring practice
     * @param scenes 接线场景 / wiring scenes
     */
    public NodeTutorial(String target, List<Node> nodes, List<Wire> initial, List<Line> intro,
                        List<Demo> demo, Line result, Practice practice, List<Scene> scenes) {
        this(target, nodes, initial, intro, demo, result, practice, scenes, null);
    }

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
     * @param typeId 同命名空间的自定义节点 ID，或下列内置示例节点之一
     *               / a custom node ID in the same namespace, or one of these built-in helpers
     *               {@code const/add/sub/mul/div/mod/pow/root/abs/interp/ceil/floor/gt/lt/eq/ge/le}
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

    /**
     * 面板演示和练习均从无接线的默认参数开始。每步操作主讲节点的一个参数，可重复操作同一键。
     * The panel demo and practice each start unwired with default values. Each step addresses
     * one target parameter. Later steps may address the same key again.
     * @param open 打开面板时的讲解 / introduction when the panel opens
     * @param demo 至少一步演示，按顺序执行 / one or more adjustments in order
     * @param result 演示总结 / demonstration summary
     * @param invite 练习邀请，无目标时传 null / practice invitation, null when there are no goals
     * @param goals 按顺序完成的目标，纯演示时留空 / ordered goals, empty for a demonstration only
     * @param success 全部完成时的反馈，无目标时传 null / completion feedback, null when there are no goals
     */
    public record Panel(Line open, List<Adjustment> demo, Line result, Line invite, List<Goal> goals, Line success) {
        /** 固定步骤并检查练习提示。 / Snapshot the steps and check the practice prompts. */
        public Panel {
            Objects.requireNonNull(open, "open");
            demo = List.copyOf(demo);
            Objects.requireNonNull(result, "result");
            goals = List.copyOf(goals);
            if (demo.isEmpty()) throw new IllegalArgumentException("A tutorial panel needs a demonstration");
            if (goals.isEmpty() != (invite == null) || goals.isEmpty() != (success == null))
                throw new IllegalArgumentException("Panel invitation and success are required exactly when goals exist");
        }
    }

    /**
     * 演示一次开关、滑块、循环按钮、步进按钮或二维面板单轴的操作。演示值须符合控件范围和步长。
     * Demonstrate a toggle, slider, cycler, stepper or one axis of a two-dimensional pad.
     * The value must respect the control's range and step.
     * @param key 主讲节点的参数键 / parameter key on the target
     * @param value 控件目标值，开关为 0 或 1，循环按钮从 0 编号 / control value, 0 or 1 for toggles, zero-based for cyclers
     * @param line 演示台词与提示 / narration and caption
     */
    public record Adjustment(String key, float value, Line line) {
        /** 检查参数和讲解。 / Check the parameter and narration. */
        public Adjustment {
            requireValue(key, value);
            Objects.requireNonNull(line, "line");
        }
    }

    /**
     * 一步手调目标，参数键和值的含义同 {@link Adjustment}。滑块或二维面板可能只有部分刻度能被
     * 鼠标选中，容差内至少要有一个可选值。开关和循环按钮的目标必须是合法档位。
     * One manual adjustment goal using the same keys and values as {@link Adjustment}.
     * Sliders and pads may skip ticks between pixels. At least one selectable value must lie
     * within tolerance. Toggles and cyclers always require a valid state as the target.
     * @param key 主讲节点的参数键 / parameter key on the target
     * @param value 目标值 / desired value
     * @param tolerance 允许的最大绝对误差，可覆盖控件量化误差 / maximum absolute error, allowing for quantization
     * @param task 任务对白与提示 / task dialogue and caption
     * @param retry 重试台词译键 / retry dialogue translation key
     */
    public record Goal(String key, float value, float tolerance, Line task, String retry) {
        /** 检查参数、容差和提示。 / Check the parameter, tolerance and prompts. */
        public Goal {
            requireValue(key, value);
            if (!Float.isFinite(tolerance) || tolerance < 0)
                throw new IllegalArgumentException("Invalid tutorial tolerance for " + key);
            Objects.requireNonNull(task, "task");
            requireKey(retry);
        }

        /**
         * 注册校验和练习判定共用的比较，额外允许百万分之一的浮点误差。
         * Registration and practice both allow an extra 0.000001 for floating-point error.
         * @param actual 控件实际值 / actual control value
         * @return 值有限且在容差内 / whether the value is finite and within tolerance
         */
        public boolean accepts(float actual) {
            return Float.isFinite(actual) && Math.abs(actual - value) <= tolerance + 1e-6f;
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

    private static void requireValue(String key, float value) {
        requireKey(key);
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Invalid tutorial value for " + key);
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Missing tutorial key");
    }
}
