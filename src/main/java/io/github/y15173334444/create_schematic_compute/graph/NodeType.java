package io.github.y15173334444.create_schematic_compute.graph;

import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.*;

public enum NodeType {
    CONST("const", "node.create_schematic_compute.const", 0, 1, "value"),
    REDSTONE_IN("redstone_in", "node.create_schematic_compute.redstone_in", 0, 1, ""),
    REDSTONE_OUT("redstone_out", "node.create_schematic_compute.redstone_out", 1, 0, ""),
    ADD("add", "node.create_schematic_compute.add", 2, 1, ""),
    SUB("sub", "node.create_schematic_compute.sub", 2, 1, ""),
    MUL("mul", "node.create_schematic_compute.mul", 2, 1, ""),
    DIV("div", "node.create_schematic_compute.div", 2, 1, ""),
    MOD("mod", "node.create_schematic_compute.mod", 2, 1, ""),
    POW("pow", "node.create_schematic_compute.pow", 2, 1, ""),
    ROOT("root", "node.create_schematic_compute.root", 2, 1, ""),
    ABS("abs", "node.create_schematic_compute.abs", 1, 1, ""),
    INTERP("interp", "node.create_schematic_compute.interp", 2, 2, ""),
    CEIL("ceil", "node.create_schematic_compute.ceil", 1, 1, ""),
    FLOOR("floor", "node.create_schematic_compute.floor", 1, 1, ""),
    GT("gt", "node.create_schematic_compute.gt", 2, 1, ""),
    LT("lt", "node.create_schematic_compute.lt", 2, 1, ""),
    EQ("eq", "node.create_schematic_compute.eq", 2, 1, ""),
    GE("ge", "node.create_schematic_compute.ge", 2, 1, ""),
    LE("le", "node.create_schematic_compute.le", 2, 1, ""),
    PID("pid", "node.create_schematic_compute.pid", 2, 1, "kp,ki,kd,scale,ilimit,deadband"),
    PID_POWER("pid_power", "node.create_schematic_compute.pid_power", 3, 1, "kp,ki,kd,ilimit,deadband"),
    CLAMP("clamp", "node.create_schematic_compute.clamp", 1, 1, "min,max"),
    MAP("map", "node.create_schematic_compute.map", 1, 1, "in_min,in_max,out_min,out_max"),
    SPEED_CTRL("speed_ctrl", "node.create_schematic_compute.speed_ctrl", 2, 1, "rev"),
    BOOL("bool", "node.create_schematic_compute.bool", 1, 1, "inverted"),
    GATE("gate", "node.create_schematic_compute.gate", 4, 1, "default"),
    AND("and", "node.create_schematic_compute.and", 2, 1, ""),
    OR("or", "node.create_schematic_compute.or", 2, 1, ""),
    PRIVATE_IN("private_in", "node.create_schematic_compute.private_in", 0, 1, ""),
    PRIVATE_OUT("private_out", "node.create_schematic_compute.private_out", 1, 0, ""),
    BUS_IN("bus_in", "node.create_schematic_compute.bus_in", 0, 0, ""),
    BUS_OUT("bus_out", "node.create_schematic_compute.bus_out", 0, 0, ""),
    DELAY("delay", "node.create_schematic_compute.delay", 1, 1, "ticks"),
    LATCH("latch", "node.create_schematic_compute.latch", 2, 1, "default"),
    T_FLIPFLOP("t_flipflop", "node.create_schematic_compute.t_flipflop", 1, 1, "default"),
    PULSE_EXTEND("pulse_extend", "node.create_schematic_compute.pulse_extend", 1, 1, "ticks"),
    LOOP("loop", "node.create_schematic_compute.loop", 1, 1, "count,interval"),
    FUSE("fuse", "node.create_schematic_compute.fuse", 1, 1, "cooldown"),
    ROUND("round", "node.create_schematic_compute.round", 1, 1, "decimals"),
    SIN("sin", "node.create_schematic_compute.sin", 1, 1, ""),
    COS("cos", "node.create_schematic_compute.cos", 1, 1, ""),
    TAN("tan", "node.create_schematic_compute.tan", 1, 1, ""),
    ASIN("asin", "node.create_schematic_compute.asin", 1, 1, ""),
    ACOS("acos", "node.create_schematic_compute.acos", 1, 1, ""),
    ATAN2("atan2", "node.create_schematic_compute.atan2", 2, 1, ""),
    SINH("sinh", "node.create_schematic_compute.sinh", 1, 1, ""),
    COSH("cosh", "node.create_schematic_compute.cosh", 1, 1, ""),
    SQRT("sqrt", "node.create_schematic_compute.sqrt", 1, 1, ""),
    LN("ln", "node.create_schematic_compute.ln", 1, 1, ""),
    LOG("log", "node.create_schematic_compute.log", 1, 1, ""),
    EXP("exp", "node.create_schematic_compute.exp", 1, 1, ""),
    SEC("sec", "node.create_schematic_compute.sec", 1, 1, ""),
    CSC("csc", "node.create_schematic_compute.csc", 1, 1, ""),
    COT("cot", "node.create_schematic_compute.cot", 1, 1, ""),
    // 双角度比对：a、b 两路角度入 → 差角折返出（无状态、输出有界）。折返区间 = 可编辑
    // 参数 mode（编辑区两段切换）：0 折入 [-180,180]（双向有号差角），1 折入 [0,360)
    // （0~360 正向角）。旧「逐 tick 累计」形态已移除（输出会涨到几千度，比对不稳定）。
    // Two-angle compare: angles a and b in → the folded delta out (stateless, bounded).
    // The fold range is the editable "mode" param (edit-panel segmented toggle): 0 folds
    // into [-180,180] (signed shortest delta), 1 into [0,360) (0~360 forward delta). The
    // old per-tick accumulator is gone (it ran into the thousands and compared unstably).
    ANGLE_UNWRAP("angle_unwrap", "node.create_schematic_compute.angle_unwrap", 2, 1, "mode"),
    DIRECTION("direction", "node.create_schematic_compute.direction", 0, 3, "ax,ay,az,bx,by,bz"),
    POSITION("position", "node.create_schematic_compute.position", 0, 3, "offsetX,offsetY,offsetZ"),
    ACCUMULATOR("accumulator", "node.create_schematic_compute.accumulator", 2, 1, "step"),
    INTEGRATOR("integrator", "node.create_schematic_compute.integrator", 3, 1, "step,interval,limit"),
    FORMULA("formula", "node.create_schematic_compute.formula", 0, 1, "warm"),
    POSE_CONVERT("pose_convert", "node.create_schematic_compute.pose_convert", 3, 2, ""),
    // Control Seat 输入节点 / Control Seat input nodes
    KEYBOARD("keyboard", "node.create_schematic_compute.keyboard", 0, 1, "key"),
    MOUSE_JOYSTICK("mouse_joystick", "node.create_schematic_compute.mouse_joystick", 0, 2, "abs"),
    VIEW_ANGLE("view_angle", "node.create_schematic_compute.view_angle", 0, 2, ""),
    MOUSE_BUTTON("mouse_button", "node.create_schematic_compute.mouse_button", 0, 2, ""),
    GAMEPAD_JOYSTICK("gamepad_joystick", "node.create_schematic_compute.gamepad_joystick", 0, 4, ""),
    GAMEPAD_BUTTON("gamepad_button", "node.create_schematic_compute.gamepad_button", 0, 1, "button"),
    GAMEPAD_TRIGGER("gamepad_trigger", "node.create_schematic_compute.gamepad_trigger", 0, 2, ""),
    WORLD_VIEW("world_view", "node.create_schematic_compute.world_view", 0, 2, ""),
    ATTITUDE("attitude", "node.create_schematic_compute.attitude", 0, 2, ""),
    FORWARD("forward", "node.create_schematic_compute.forward", 0, 2, ""),
    ACCELERATION("acceleration", "node.create_schematic_compute.acceleration", 0, 3, ""),
    VELOCITY("velocity", "node.create_schematic_compute.velocity", 0, 3, ""),
    SPLIT("split", "node.create_schematic_compute.split", 1, 2, ""),
    TEXT("text", "node.create_schematic_compute.text", 0, 0, ""),
    DATA("data", "node.create_schematic_compute.data", 1, 0, ""),
    IMAGE("image", "node.create_schematic_compute.image", 3, 0, "moveScaleX,moveScaleY,rotationScale,invertX,invertY"),
    IMAGE_SEQUENCE("image_sequence", "node.create_schematic_compute.image_sequence", 4, 0, "moveScaleX,moveScaleY,rotationScale,invertX,invertY"),
    // HUD 组件 / HUD components（AR HUD Phase 2）
    HUD_PITCH_LADDER("hud_pitch_ladder", "node.create_schematic_compute.hud_pitch_ladder", 2, 2, "range,interval"),
    ENCAPSULATION("encapsulation", "node.create_schematic_compute.encapsulation", 0, 0, ""),
    ENCAP_INPUT("encap_input", "node.create_schematic_compute.encap_input", 0, 1, "name"),
    ENCAP_OUTPUT("encap_output", "node.create_schematic_compute.encap_output", 1, 0, "name"),
    // Radar  /  Radar
    TARGET_OUT("target_out", "node.create_schematic_compute.target_out", 0, 5, ""),
    // Kinetic 线宿主专用 / Kinetic-line hosts（变速器 / 数控齿轮箱）
    // Programmable transmission: program target RPM (absolute, mixin-conveyed)
    TX_OUT("tx_out", "node.create_schematic_compute.tx_out", 1, 1, "rev"),
    // 指令栈节点：触点上升沿入队 / command-stack nodes: rising edge enqueues
    // （触点=实引脚；数值为可编辑参数+可选连线覆盖 / trigger = real pin; value =
    //   editable param with optional wire override，与 CLAMP min/max 同机制）
    // （速度由上游变速器决定，运动方块只做离合 / speed comes from the upstream
    //   transmission; the motion block only clutches）
    MOVE("move", "node.create_schematic_compute.move", 1, 1, "meters,rev"),
    ROTATE("rotate", "node.create_schematic_compute.rotate", 1, 1, "degrees,rev"),
    WAIT("wait", "node.create_schematic_compute.wait", 1, 1, "ticks"),
    // 常接合意图（离合保持）/ standing clutch intent
    CLUTCH("clutch", "node.create_schematic_compute.clutch", 0, 1, "engaged"),
    // 清零 = 节点体输入引脚（电平触发；旧「编辑区 reset 参数」连线经 V6 迁移钉在 0 号输入）
    // Reset is a body input pin (level-triggered; old edit-area "reset" param wires
    // are pinned to input 0 by the V6 migration).
    ENCODER("encoder", "node.create_schematic_compute.encoder", 1, 3, ""),
    // Debug tools / 调试工具
    DEBUG_SIGNAL_GEN("debug_signal_gen", "node.create_schematic_compute.debug_signal_gen", 0, 1, "setMode,outMode,speed,amplitude,inputX"),
    DEBUG_PROBE("debug_probe", "node.create_schematic_compute.debug_probe", 1, 1, "windowSize,autoScale"),
    RELAY_A("relay_a", "node.create_schematic_compute.relay_a", 3, 2, ""),
    RELAY_B("relay_b", "node.create_schematic_compute.relay_b", 3, 1, ""),
    COMMENT("comment", "node.create_schematic_compute.comment", 0, 0, ""),
    // ⚠️ 新节点只能追加在枚举末尾（此处之后）：REMOVE_NODE 的撤销记录按序号
    //    存储节点类型，中途插入会错位历史数据（NBT 用字符串 id 不受影响）。
    // ⚠️ New node types may ONLY be appended at the end (after this point): REMOVE_NODE
    //    undo entries store the node type by ordinal — inserting mid-enum corrupts
    //    history data (NBT uses stable string ids and is unaffected).

    // ── 动力网络读数（动力仪表宿主注入）/ Kinetic network readings (kinetic gauge host) ──
    // 应力状态：占比 / 已用 / 未用 / 剩余（0..1 比值与 SU 绝对值各一对）
    // Stress status: ratio / used / unused / remaining (one 0..1 pair, one SU pair)
    STRESS("stress", "node.create_schematic_compute.stress", 0, 4, ""),
    // 转速：网络转速（RPM，带符号） Speed: network rotation speed (RPM, signed)
    RPM("rpm", "node.create_schematic_compute.rpm", 0, 1, ""),
    // ── 音频（功放电脑宿主）/ Audio (amplifier computer host) ──
    // 曲目宿主：数据住节点（NBS 二进制）；seek 值变化当帧快照、done 尾脉冲。播放编辑区三槽：
    // loop（循环开关）、level（输入激活：1 = 高电平持续播放/拉低即停，0 = 上升沿开始播放，
    // 旧默认）、fromHead（起播：1 = 从头，0 = 继续，旧默认）。
    // Song host: data lives on the node (NBS binary); seek snapshots on value change,
    // done pulses at end of a non-looping play-through. Playback edit-panel slots:
    // loop, level (input activation: 1 = high keeps playing / low stops, 0 = rising edge
    // starts, the legacy default) and fromHead (start policy: 1 = from the head,
    // 0 = continue, the legacy default).
    MUSIC("music", "node.create_schematic_compute.music", 3, 5, "loop,level,fromHead"),
    // 「功放」增益：audio（AUDIO 域）→ audio（AUDIO 域），gain 浮点引脚（钳 0..4，可接图信号自动化）。
    // Gain stage: audio (AUDIO domain) → audio (AUDIO domain); gain float pin (clamped 0..4).
    AMP("amp", "node.create_schematic_compute.amp", 1, 1, "gain"),
    // 波形整形（客户端逐采样整形）：audio 入 → audio 出，恒等直通——曲线控制点骑 AudioRef
    // 随频段表/音符包送达客户端，按序烘 LUT、起音时保号整形固化进采样（先于重采样插值）；
    // 恒等曲线 = 真旁路（不入链不进包）。功放图与音响图均可放。/ Wave shaper (client-side
    // per-sample shaping): audio in → audio out, identity passthrough — curve control points
    // ride the AudioRef through the band table into the note packet; the client bakes the
    // LUT chain and bakes the sign-preserving shape into the sample at voice start (before
    // resampling interpolation); an identity curve is a true bypass (never enters the chain
    // or the wire). Works in amplifier and speaker graphs alike.
    WSHAPE("wshape", "node.create_schematic_compute.wshape", 1, 1, ""),
    // 频段发布（单引脚多声道）：audio 入（多声道 AudioRef）→ 发布到音频频段（band=signalName）。
    // Band publish (single-pin multi-channel): audio in (multi-channel AudioRef) → audio band.
    AUDIO_OUT("audio_out", "node.create_schematic_compute.audio_out", 1, 0, ""),
    // ── R1 多声道 / 音响图 / R1 multi-channel & speaker graph ──
    // 声道拆分（多引脚）：audio 入 → 多个声道出；编辑区选标准布局（聚合/2.0/4.0/5.1/7.1，
    // 见 ChannelLayout——引脚集合由布局表整体决定，不再是「前 N 个」）。
    // Channel split (multi-pin): audio in → per-channel outputs; the edit panel picks a
    // standard layout (mix/2.0/4.0/5.1/7.1, see ChannelLayout — the pin set comes from the
    // layout table as a whole, not "first N").
    CHANNEL("channel", "node.create_schematic_compute.channel", 1, 0, "layout"),
    // 播放 sink（音响图）：在本坐标播放音源；编辑区选声道（聚合/左/右，单引脚多声道里的选声道）。
    // Playback sink (speaker graph): plays the source at this block's position; the edit
    // panel selects the channel (mix/left/right) from the single multi-channel pin.
    // （频段读取无专属节点：BUS_IN 输出接音频线即走音频分支读 AudioBands，2026-10-03 移除 AUDIO_IN）
    // (No dedicated band-read node: a BUS_IN output wired to an audio pin reads AudioBands
    // via the evaluator's audio branch — AUDIO_IN removed 2026-10-03.)
    SPEAKER_PLAY("speaker_play", "node.create_schematic_compute.speaker_play", 1, 0, ""),
    // ── 公开 API 波 1：第三方自定义节点哨兵 / public-API wave 1: third-party custom-node sentinel ──
    // 全部自定义节点共用这一个枚举值；实际形状（引脚/参数/标题）由
    // CustomNodeRegistry 里以 "modid:node_id" 字符串 id 注册的 CustomNodeType schema
    // 决定，GraphNode.customId 携带该 id。枚举追加令不变：既有 ordinal/迁移面零影响。
    // 内置分支（inputs/outputs/paramNames 等按 this 的 switch）对 CUSTOM 全走
    // default（0/0/空），真实值由 GraphNode 按 schema 覆写。
    // Every custom node shares this single enum value; the actual shape (pins/params/title)
    // comes from the CustomNodeType schema registered under its "modid:node_id" string id
    // in CustomNodeRegistry, carried by GraphNode.customId. The append-only rule stands:
    // existing ordinal/migration faces are untouched. Built-in per-this switches all fall
    // to their defaults for CUSTOM (0/0/empty); GraphNode overrides from the schema.
    CUSTOM("custom", "node.create_schematic_compute.custom", 0, 0, ""),

    // ── VEC3 向量核心运算集（v1.3.0，载荷类型 PinType.VEC3）/ VEC3 core math (v1.3.0,
    // the PinType.VEC3 payload). 逐引脚类型见 inputType/outputType：VEC3 载荷引脚走
    // payloadRefs 旁路，x/y/z/k 等标量引脚走浮点数组。类型码随 pinId 类型段持久化。
    // Per-pin types live in inputType/outputType: VEC3 payload pins ride the payloadRefs
    // side channel, scalar x/y/z/k pins ride the float arrays. The type code persists in
    // the pinId type segment.
    VEC3_CONST("vec3_const", "node.create_schematic_compute.vec3_const", 0, 1, "x,y,z"),
    VEC3_JOIN("vec3_join", "node.create_schematic_compute.vec3_join", 3, 1, ""),
    VEC3_SPLIT("vec3_split", "node.create_schematic_compute.vec3_split", 1, 3, ""),
    VEC3_ADD("vec3_add", "node.create_schematic_compute.vec3_add", 2, 1, ""),
    VEC3_SUB("vec3_sub", "node.create_schematic_compute.vec3_sub", 2, 1, ""),
    VEC3_SCALE("vec3_scale", "node.create_schematic_compute.vec3_scale", 2, 1, ""),
    VEC3_DOT("vec3_dot", "node.create_schematic_compute.vec3_dot", 2, 1, ""),
    VEC3_CROSS("vec3_cross", "node.create_schematic_compute.vec3_cross", 2, 1, ""),
    VEC3_LENGTH("vec3_length", "node.create_schematic_compute.vec3_length", 1, 1, ""),
    VEC3_NORMALIZE("vec3_normalize", "node.create_schematic_compute.vec3_normalize", 1, 1, "");

    /** NBT 序列化的稳定字符串标识符 — 永远不要修改这些值。 / Stable string identifier for NBT serialisation — never change these. */
    public final String id;
    public final String displayName;
    public final int inputs;
    public final int outputs;
    public final String[] paramNames;

    /** 通过稳定字符串 ID 反序列化的查找表。 / Lookup table for deserialising from stable string id. */
    public static final Map<String, NodeType> BY_ID;
    static {
        var map = new HashMap<String, NodeType>();
        for (NodeType t : values()) {
            if (map.put(t.id, t) != null) {
                throw new IllegalStateException("Duplicate NodeType id: " + t.id);
            }
        }
        BY_ID = Collections.unmodifiableMap(map);
    }

    NodeType(String id, String n, int in, int out, String params) {
        this.id = id;
        displayName = n;
        inputs = in;
        outputs = out;
        paramNames = params.isEmpty() ? new String[0] : params.split(",");
    }

    /**
     * 安全的序号查找，仅供迁移使用。若序号超出范围（数据损坏）则返回 {@code null}。
     * Safe ordinal lookup for migration use only.
     * Returns {@code null} if ordinal is out of range (corrupted data).
     */
    public static @Nullable NodeType byOrdinalSafe(int ordinal) {
        NodeType[] vals = values();
        return (ordinal >= 0 && ordinal < vals.length) ? vals[ordinal] : null;
    }

    /** 输入引脚 i 的静态载荷类型（节点固定形状引脚的声明类型）。AMP 的 audio 入、AUDIO_OUT 的
     *  全部频道入、CHANNEL/SPEAKER_PLAY 的 audio 入为 AUDIO，其余 FLOAT。
     *  动态引脚（BUS/PRIVATE 频段、FORMULA、ENCAP、CUSTOM、参数引脚）由
     *  {@link GraphNode#inputType} 按声明表/默认值覆盖。
     *  Static payload type of input pin i (declared type for fixed-shape pins).
     *  Dynamic pins (BUS/PRIVATE bands, FORMULA, ENCAP, CUSTOM, param pins) are
     *  overridden by {@link GraphNode#inputType} via the declaration table / defaults. */
    public PinType inputType(int i) {
        if (this == AMP && i == 0) return PinType.AUDIO;
        if (this == WSHAPE) return PinType.AUDIO;
        if (this == AUDIO_OUT) return PinType.AUDIO;
        if (this == CHANNEL && i == 0) return PinType.AUDIO;
        if (this == SPEAKER_PLAY && i == 0) return PinType.AUDIO;
        if (this == VEC3_SPLIT || this == VEC3_ADD || this == VEC3_SUB
            || this == VEC3_CROSS || this == VEC3_DOT
            || this == VEC3_LENGTH || this == VEC3_NORMALIZE) return PinType.VEC3;
        if (this == VEC3_SCALE && i == 0) return PinType.VEC3;
        return PinType.FLOAT;
    }

    /** 输出引脚 i 的静态载荷类型。MUSIC 的 audio 出、AMP 的 audio 出、CHANNEL 的全部声道出
     *  为 AUDIO；VEC3 向量运算集的向量出脚为 VEC3；其余 FLOAT。
     *  Static payload type of output pin i. */
    public PinType outputType(int i) {
        if (this == MUSIC && i == 0) return PinType.AUDIO;
        if (this == AMP && i == 0) return PinType.AUDIO;
        if (this == WSHAPE) return PinType.AUDIO;
        if (this == CHANNEL) return PinType.AUDIO;
        if (this == VEC3_CONST || this == VEC3_JOIN || this == VEC3_ADD || this == VEC3_SUB
            || this == VEC3_SCALE || this == VEC3_CROSS || this == VEC3_NORMALIZE) return PinType.VEC3;
        return PinType.FLOAT;
    }

    /** 声道稳定 pinId（有序）：聚合/左/右/中置/低音/左后环绕/右后环绕/左侧环绕/右侧环绕。
     *  顺序即 CHANNEL 布局引脚表的成员序（布局表是它的裁剪前缀视图）。
     *  Stable per-channel pin ids (ordered): mix/left/right/center/sub/rear-L/rear-R/side-L/side-R.
     *  The order is the CHANNEL layout tables' member order (each layout trims it from the tail). */
    public static final String[] CHANNEL_PIN_IDS = {"mix", "l", "r", "c", "sub", "ls", "rs", "sl", "sr"};

    /** 声道 pinId → 显示 i18n 键（pin.create_schematic_compute.ch_*）。
     *  Channel pin id → display i18n key. */
    public static String channelDisplayKey(String pinId) { return pk("ch_" + pinId); }

    /** 数值 EditBox 参数的数量（这些参数获得额外输入引脚）。返回 0 表示无。
     *  Number of numeric EditBox params (these params get additional input pins). Returns 0 if none. */
    public int editableParamCount() {
        return switch (this) {
            case BOOL, GATE, T_FLIPFLOP, KEYBOARD, GAMEPAD_BUTTON, LATCH,
                 ENCAP_INPUT, ENCAP_OUTPUT, IMAGE, IMAGE_SEQUENCE,
                 BUS_IN, BUS_OUT, DEBUG_SIGNAL_GEN, MOUSE_JOYSTICK, HUD_PITCH_LADDER,
                 // loop = 循环开关（编辑区按钮，不走 EditBox）/ loop = toggle button, not an EditBox
                 // AUDIO_OUT 频道引脚由 signalBands 决定，同 BUS_OUT / channel pins from signalBands, like BUS_OUT
                 // CHANNEL 的「布局」= 编辑区按钮（非引脚）/ layout = edit-panel control, not a pin
                 MUSIC, AUDIO_OUT, CHANNEL, SPEAKER_PLAY, WSHAPE,
                 // rev = 正/反转开关（编辑区按钮，不走 EditBox / toggle button, not an EditBox）
                 TX_OUT, SPEED_CTRL,
                 // ANGLE_UNWRAP mode = 折返区间两段切换（编辑区按钮，不走 EditBox）
                 // ANGLE_UNWRAP mode = fold-range segmented toggle, not an EditBox
                 ANGLE_UNWRAP -> 0;
            // MOVE/ROTATE：只有 meters/degrees 走 EditBox+引脚；rev 是按钮，不占引脚
            // MOVE/ROTATE: only meters/degrees get an EditBox+pin; rev is a button
            case MOVE, ROTATE -> 1;
            default -> paramNames.length;
        };
    }

    public String getTitle() { return displayName; }
    public Component title() { return Component.translatable(displayName); }

    /** 是否为调试节点（导出/封装时过滤）。 / Whether this is a debug node (filtered on export/encapsulate). */
    public boolean isDebug() {
        return this == DEBUG_SIGNAL_GEN || this == DEBUG_PROBE;
    }

    /** 是否为显示器 HUD 专用组件（AR HUD：只在 Monitor 的 HUD 模式下渲染）。
     *  现仅作类型标记：菜单过滤已由 {@link NodeCategory#DISPLAY} 承担
     *  （只有 {@code BlockNodeAllowances.MONITOR} 放行该类）。新 HUD_* 类型请归入 DISPLAY。
     *  Whether this is a monitor-only HUD component (AR HUD: rendered only in the
     *  Monitor's HUD mode). Type marker only — menu filtering is now owned by
     *  {@link NodeCategory#DISPLAY} (only {@code BlockNodeAllowances.MONITOR} allows it).
     *  Put new HUD_* types in DISPLAY. */
    public boolean isMonitorOnly() {
        return this == HUD_PITCH_LADDER;
    }

    /** 引脚 i18n 键的简写：pin.create_schematic_compute.<label>  /  Shorthand for pin i18n key: pin.create_schematic_compute.<label> */
    private static String pk(String label) { return "pin.create_schematic_compute." + label; }

    public String inputLabel(int i) {
        if (this == FORMULA) return "" + (char)('A' + i);
        return switch(this){
        case ADD,SUB,MUL,DIV,MOD,POW,ROOT -> i==0?pk("a"):pk("b");
        case GT,LT,EQ,GE,LE,OR -> i==0?pk("a"):pk("b");
        case PID -> i==0?pk("sp"):pk("pv");
        case PID_POWER -> i==0?pk("sp"):i==1?pk("pv"):pk("base");
        case CLAMP -> i==0?pk("in"):i==1?pk("min"):pk("max");
        case MAP -> i==0?pk("in"):i==1?pk("in_min"):i==2?pk("in_max"):i==3?pk("out_min"):pk("out_max");
        case CEIL, FLOOR, BOOL, ABS, ROUND -> pk("in");
        // 与 atan2(y, x) 的实际接线顺序一致。 / Match the actual argument order of atan2(y, x).
        case ATAN2 -> i==0?pk("y"):pk("x");
        case REDSTONE_OUT -> pk("in");
        case PRIVATE_OUT -> pk("val");
        case LATCH -> i==0?pk("s"):pk("r");
        case GATE -> i==0?pk("val"):i==1?pk("open"):i==2?pk("close"):pk("tog");
        case SPEED_CTRL -> i==0?pk("speed"):pk("dir");
        case PULSE_EXTEND, T_FLIPFLOP, DELAY, LOOP, FUSE -> pk("in");
        case ACCUMULATOR -> i == 0 ? pk("plus") : i == 1 ? pk("minus") : pk("step");
        case INTEGRATOR -> i == 0 ? pk("plus") : i == 1 ? pk("minus") : i == 2 ? pk("clear") : i == 3 ? pk("step") : i == 4 ? pk("interval") : pk("limit");
        case KEYBOARD -> pk("value");
        case POSE_CONVERT -> i == 0 ? pk("pitch_a") : i == 1 ? pk("yaw_a") : pk("roll");
        case DATA -> pk("val");
        case IMAGE -> i == 0 ? pk("x") : i == 1 ? pk("y") : pk("rotation");
        case IMAGE_SEQUENCE -> i == 0 ? pk("x") : i == 1 ? pk("y") : i == 2 ? pk("frame") : pk("rotation");
        case HUD_PITCH_LADDER -> i == 0 ? pk("pitch") : pk("roll");
        case DIRECTION -> i==0?pk("ax"):i==1?pk("ay"):i==2?pk("az"):i==3?pk("bx"):i==4?pk("by"):pk("bz");
        case TX_OUT -> pk("rpm");
        case MOVE, ROTATE, WAIT -> pk("trigger");
        case ENCODER -> pk("reset");
        case ENCAPSULATION -> pk("in"); // 动态标签，来自子图 ENCAP_INPUT 名称 / dynamic label from sub-graph ENCAP_INPUT name
        case ENCAP_OUTPUT -> pk("val");
        case RELAY_A, RELAY_B -> switch(i) { case 0 -> pk("relay_a_in"); case 1 -> pk("relay_b_in"); default -> pk("relay_contact"); };
        case MUSIC -> i==0?pk("play"):i==1?pk("stop"):pk("seek");
        case AMP -> i==0?pk("audio"):pk("gain");
        case ANGLE_UNWRAP -> i==0?pk("a"):pk("b");
        case WSHAPE, CHANNEL, SPEAKER_PLAY -> pk("audio");
        case VEC3_CONST -> i==0?pk("x"):i==1?pk("y"):pk("z");
        case VEC3_JOIN -> i==0?pk("x"):i==1?pk("y"):pk("z");
        case VEC3_SPLIT, VEC3_LENGTH, VEC3_NORMALIZE -> pk("vec");
        case VEC3_ADD, VEC3_SUB, VEC3_CROSS, VEC3_DOT -> i==0?pk("a"):pk("b");
        case VEC3_SCALE -> i==0?pk("vec"):pk("k");
        default -> pk("in");
    };}
    public String outputLabel(int i) { return switch(this){
        case CONST -> pk("float");
        case REDSTONE_IN -> pk("signal");
        case ADD,SUB,MUL,DIV,MOD,POW,ROOT,ABS,ROUND,SIN,COS,TAN,ASIN,ACOS,ATAN2,SINH,COSH,SQRT,LN,LOG,EXP,SEC,CSC,COT,ANGLE_UNWRAP -> pk("float");
        case INTERP -> i==0?pk("a"):pk("b");
        case GT,LT,EQ,GE,LE, BOOL, AND, OR -> pk("bool");
        case PID -> pk("ctrl");
        case PID_POWER -> pk("power");
        case CLAMP,MAP -> pk("float");
        case CEIL, FLOOR -> pk("int");
        case DELAY -> pk("out");
        case LATCH, GATE -> pk("out");
        case T_FLIPFLOP -> pk("tog_out");
        case PULSE_EXTEND -> pk("pulse");
        case LOOP -> pk("clk");
        case FUSE -> pk("pulse");
        case PRIVATE_IN -> pk("val");
        case SPEED_CTRL -> pk("rpm");
        case MOUSE_JOYSTICK -> i == 0 ? pk("x") : pk("y");
        case KEYBOARD -> pk("one_zero");
        case VIEW_ANGLE -> i == 0 ? pk("pitch") : pk("yaw");
        case MOUSE_BUTTON -> i == 0 ? pk("l_btn") : pk("r_btn");
        case GAMEPAD_JOYSTICK -> switch (i) { case 0 -> pk("lx"); case 1 -> pk("ly"); case 2 -> pk("rx"); default -> pk("ry"); };
        case GAMEPAD_BUTTON -> pk("one_zero");
        case GAMEPAD_TRIGGER -> i == 0 ? pk("lt") : pk("rt");
        case WORLD_VIEW -> i == 0 ? pk("yaw") : pk("pitch");
        case ATTITUDE -> i == 0 ? pk("pitch") : pk("roll");
        case FORWARD -> i == 0 ? pk("yaw") : pk("pitch");
        case ACCELERATION -> i == 0 ? pk("accel_x") : i == 1 ? pk("accel_y") : pk("accel_z");
        case VELOCITY -> i == 0 ? pk("vel_x") : i == 1 ? pk("vel_y") : pk("vel_z");
        case POSITION -> i == 0 ? pk("x") : i == 1 ? pk("y") : pk("z");
        case SPLIT -> i == 0 ? pk("plus_out") : pk("minus_out");
        case ACCUMULATOR, INTEGRATOR -> pk("val");
        case POSE_CONVERT -> i == 0 ? pk("pitch_b") : pk("yaw_b");
        case DIRECTION -> i==0?pk("yaw"):i==1?pk("pitch"):pk("distance");
        case ENCAPSULATION -> pk("out"); // 动态标签，来自子图 ENCAP_OUTPUT 名称 / dynamic label from sub-graph ENCAP_OUTPUT name
        case ENCAP_INPUT -> pk("val");
        case TARGET_OUT -> switch(i) { case 0 -> pk("x"); case 1 -> pk("y"); case 2 -> pk("z"); case 3 -> pk("entity_id"); default -> pk("distance"); };
        case HUD_PITCH_LADDER -> i == 0 ? pk("pitch") : pk("roll");
        case RELAY_A -> switch(i) { case 0 -> pk("relay_a_out"); default -> pk("relay_b_out"); };
        case RELAY_B -> pk("relay_out");
        case TX_OUT -> pk("rpm");
        case CLUTCH -> pk("engaged");
        case ENCODER -> i == 0 ? pk("pos_deg") : i == 1 ? pk("pos_m") : pk("vel");
        case MOVE, ROTATE, WAIT -> pk("done");
        case STRESS -> i == 0 ? pk("pct") : i == 1 ? pk("used") : i == 2 ? pk("unused") : pk("left");
        case RPM -> pk("rpm");
        case MUSIC -> i==0?pk("audio"):i==1?pk("playing"):i==2?pk("tick"):i==3?pk("seconds"):pk("done");
        case AMP, WSHAPE -> pk("audio");
        case CHANNEL -> pk("audio"); // 声道名由 GraphNode.outputLabel 覆盖（聚合/左/右）
        case VEC3_CONST, VEC3_JOIN, VEC3_ADD, VEC3_SUB, VEC3_SCALE, VEC3_CROSS, VEC3_NORMALIZE -> pk("vec");
        case VEC3_SPLIT -> i==0?pk("x"):i==1?pk("y"):pk("z");
        case VEC3_DOT, VEC3_LENGTH -> pk("float");
        default -> "";
    };}
}
