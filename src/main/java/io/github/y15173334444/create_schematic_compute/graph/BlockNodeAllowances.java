package io.github.y15173334444.create_schematic_compute.graph;

import java.util.EnumSet;

/**
 * 12 个方块节点图的准入名单（分类白名单 + 类内黑名单）。
 * Per-block node allowances for the twelve graph editors.
 *
 * <p>与 docs/node-category-allowance-plan.md §3 表对应（2026-10-24 复核见该文末尾）。
 * 封装接口只允许在子图中创建。菜单、建点和导入共用 {@link NodeAdmission} 的接口判定。</p>
 * <p>Matches the §3 table in docs/node-category-allowance-plan.md (see the 2026-10-24
 * review addendum at the end of that doc). The menu, adds and imports use
 * {@link NodeAdmission} to recognize subgraph-only ports.</p>
 */
public final class BlockNodeAllowances {

    private BlockNodeAllowances() {}

    /** 蓝图计算机：主图；不含显示器与动力宿主节点。
     *  齿轮箱/变速器专属（MOVE 系、TX_OUT）仅数控齿轮箱/变速器图，见 docs/node-guide.md。
     *  含 {@code input_pose}：POSE_CONVERT / SPLIT 本就在蓝图可用，归类搬家后保留。
     *  Blueprint computer: main graph; no display / kinetic-host nodes. Gearbox/transmission
     *  nodes (MOVE family, TX_OUT) stay in their own hosts (docs/node-guide.md). Includes
     *  {@code input_pose} so POSE_CONVERT / SPLIT survive the category move. */
    public static final NodeAllowance BLUEPRINT = NodeAllowance.of(
        "csc:blueprint",
        EnumSet.of(NodeCategory.VALUES, NodeCategory.MATH_BASIC, NodeCategory.MATH_ADVANCED,
            NodeCategory.TRIG, NodeCategory.LOGIC, NodeCategory.CONTROL,
            NodeCategory.OUTPUT, NodeCategory.SEQUENTIAL_ACC, NodeCategory.DEBUG,
            NodeCategory.STRUCTURE, NodeCategory.INPUT_POSE, NodeCategory.VECTOR,
            // CUSTOM（公开 API 波 1 批 C，机械默认可否决）：蓝图机是验收①的闭环宿主——
            // 类目放行 + 服务端注册表 id 校验（审查批 (b)2）= 只有已注册 id 进得来；
            // D5 名单制再按宿主细分。
            // CUSTOM (wave 1 batch C, mechanical default, reviewable): the blueprint host
            // closes acceptance-1's loop — the category pass plus the server-side
            // registered-id check (review (b)2) admits only registered ids; the D5 roster
            // subdivides per host.
            NodeCategory.CUSTOM),
        NodeType.ENCAP_INPUT, NodeType.ENCAP_OUTPUT);

    /** 程序计算机：逻辑 / 数学 / 时序齐全，无运动与宿主专属节点。
     *  Program computer: full math/logic/sequential; no motion or host-specific nodes. */
    public static final NodeAllowance PROGRAM_COMPUTER = NodeAllowance.of(
        "csc:program_computer",
        EnumSet.of(NodeCategory.VALUES, NodeCategory.MATH_BASIC, NodeCategory.MATH_ADVANCED,
            NodeCategory.TRIG, NodeCategory.LOGIC, NodeCategory.CONTROL,
            NodeCategory.OUTPUT, NodeCategory.SEQUENTIAL_ACC, NodeCategory.SEQUENTIAL_STATE,
            NodeCategory.VECTOR, NodeCategory.DEBUG));

    /** 数控齿轮箱：可编程运动机的功能面——值/四则/三角/逻辑（含比较）+ 时序编排 + 运动指令 +
     *  调试。2026-10-24 按功能面指派（用户裁定）：去高级运算（公式/插值/向量转角度，蓝图向
     *  脚本/曲线工具），控制（PID 系）、累计（累加器/积分器）、动力读数（应力/转速）三组
     *  整类隐藏——已放入的节点照常求值，动力读数仍是动力宿主求值域（仪表/变速器/齿轮箱）。
     *  CNC gearbox: a programmable motion machine's functional surface — values/arithmetic/
     *  trig/logic (with compare) + sequential orchestration + motion commands + debug.
     *  Assigned per functional surface, 2026-10-24 (user decision): math_advanced
     *  (formula/interp/direction — blueprint-tier script &amp; curve tools) plus the control,
     *  accumulator and kinetic groups are withheld whole-category; nodes already placed
     *  still evaluate, and kinetic readings remain in the kinetic hosts' evaluation domain
     *  (gauge / transmission / gearbox). */
    public static final NodeAllowance CNC_GEARBOX = NodeAllowance.of(
        "csc:cnc_gearbox",
        EnumSet.of(NodeCategory.VALUES, NodeCategory.MATH_BASIC, NodeCategory.TRIG,
            NodeCategory.LOGIC, NodeCategory.OUTPUT, NodeCategory.SEQUENTIAL_STATE,
            NodeCategory.VECTOR, NodeCategory.GEARBOX, NodeCategory.DEBUG));

    /** 动力仪表：动力读数 + 比较逻辑 + 值/输出。
     *  刻意不含 input/gearbox（读座舱/运动状态，仪表宿主不提供 → 恒 0）与
     *  SPEED_CTRL（仪表无目标转速概念），亦不含 display/math/control/sequential
     *  （可用但暂不提供，想要时加类即可）。
     *  Kinetic gauge: kinetic readings + comparison/logic + values/outputs.
     *  Excludes input/gearbox (they read seat/motion state this host never provides)
     *  and SPEED_CTRL (no target-speed concept); display/math/control/sequential are
     *  deliberately withheld (add the category when wanted). */
    public static final NodeAllowance KINETIC_GAUGE = NodeAllowance.of(
        "csc:kinetic_gauge",
        EnumSet.of(NodeCategory.VALUES, NodeCategory.LOGIC, NodeCategory.KINETIC,
            NodeCategory.OUTPUT, NodeCategory.DEBUG));

    /** 控制椅：键鼠手柄 / 视角 / 姿态运动 / 姿态转换；FORWARD 菜单不列出。
     *  Control seat: devices / view / motion / pose; FORWARD is menu-hidden. */
    public static final NodeAllowance CONTROL_SEAT = NodeAllowance.of(
        "csc:control_seat",
        EnumSet.of(NodeCategory.INPUT_CTRL, NodeCategory.INPUT_VIEW, NodeCategory.INPUT_MOTION,
            NodeCategory.INPUT_POSE, NodeCategory.OUTPUT, NodeCategory.DEBUG),
        NodeType.FORWARD);

    /** 传感器：姿态运动 / 姿态转换 / 输出。 */
    public static final NodeAllowance SENSOR = NodeAllowance.of(
        "csc:sensor",
        EnumSet.of(NodeCategory.INPUT_MOTION, NodeCategory.INPUT_POSE,
            NodeCategory.OUTPUT, NodeCategory.DEBUG));

    /** 显示器：数值 + 显示组件。 */
    public static final NodeAllowance MONITOR = NodeAllowance.of(
        "csc:monitor",
        EnumSet.of(NodeCategory.VALUES, NodeCategory.DISPLAY, NodeCategory.DEBUG));

    /** 雷达：目标输出。 */
    public static final NodeAllowance RADAR = NodeAllowance.of(
        "csc:radar",
        EnumSet.of(NodeCategory.OUTPUT, NodeCategory.RADAR, NodeCategory.DEBUG));

    /** 转速代理：转速指令。 */
    public static final NodeAllowance SPEED_PROXY = NodeAllowance.of(
        "csc:speed_proxy",
        EnumSet.of(NodeCategory.VALUES, NodeCategory.SPEED, NodeCategory.DEBUG));

    /** 可编程变速器：动力读数 + 变速输出。 */
    public static final NodeAllowance TRANSMISSION = NodeAllowance.of(
        "csc:programmable_transmission",
        EnumSet.of(NodeCategory.VALUES, NodeCategory.KINETIC, NodeCategory.TRANSMISSION,
            NodeCategory.DEBUG));

    /** 功放电脑可编排曲目、处理音频、通过总线和私有信号传输音频。播放由音响负责。
     *  The amplifier sequences tracks, processes audio and routes it over bus and private signals.
     *  The speaker handles playback. */
    public static final NodeAllowance AMPLIFIER = NodeAllowance.of(
        "csc:amplifier_computer",
        EnumSet.of(NodeCategory.VALUES, NodeCategory.LOGIC, NodeCategory.OUTPUT,
            NodeCategory.SEQUENTIAL_ACC, NodeCategory.SEQUENTIAL_STATE,
            NodeCategory.AUDIO, NodeCategory.DEBUG),
        NodeType.SPEAKER_PLAY);

    /** 音响接收、处理并播放音频，曲目编排在功放电脑完成。
     *  The speaker receives, processes and plays audio. The amplifier sequences tracks. */
    public static final NodeAllowance SPEAKER = NodeAllowance.of(
        "csc:speaker",
        EnumSet.of(NodeCategory.AUDIO, NodeCategory.VALUES, NodeCategory.DEBUG),
        NodeType.MUSIC);
}
