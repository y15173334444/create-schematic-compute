# 代码结构文档 / Code Architecture

> 更新日期 / Last Updated：2027-01-01
> 版本 / Version：1.3.0（WIP）

---

## 包结构总览 / Package Overview

```
io.github.y15173334444.create_schematic_compute/
├── SchematicCompute.java          ← @Mod 入口 / @Mod entry point
├── Config.java                    ← 服务端配置定义 / Server config spec
├── api/                          ← 公开 API 门面，含节点、宿主与创造页分区 / Public API for nodes, hosts and creative sections
├── creative/                     ← 创造物品栏分区注册表 / Creative tab section registry
├── graph/          (65 files)     ← 节点图核心引擎 + 音频纯类（零非平台依赖，平台能力经端口注入）/ Node graph core engine + audio pure classes (zero non-platform dependencies; platform capabilities arrive via injected ports)
├── blocks/         (44 files)     ← 方块·BE·宿主 Screen·图引擎 / Blocks, BEs, host Screens, graph engine
├── network/        (79 files)     ← 网络包·BUS 总线·音频频段表·编辑会话注册表 / Packets, BUS, audio bands, edit-session registry
├── client/         (165 files)    ← 客户端渲染·编辑器家族·NBS/像素编辑器·音频引擎 / Rendering, editor family, NBS/pixel editors, audio engine
│   ├── (46 根目录 / root)  ├── editor/ (89)  ├── colorpicker/ (4)  ├── renderer/ (20)  └── audio/ (6)
├── compat/         (11 files)     ← Sable 物理引擎兼容层（含 AR 图面板锚定桥、编解码与状态机）/ Sable physics compat layer (incl. AR panel anchor bridge, codec & state machine)
├── radar/           (1 file)      ← 雷达目标管理 / Radar target management
├── entity/          (2 files)     ← 控制座椅实体 + AR 图面板实体 / Control seat + AR graph panel entities
├── items/           (1 file)      ← 便携终端物品 / Portable terminal item
└── mixin/                        ← Mixin 注入，配合 duck/ 接口 / Mixin injection with duck/ interfaces
```

### `api/` — 公开 API 门面（1.3.0 公开 API 波 1）/ Public API facade

- `api.client.BlockSettingsPanel.revision(context)` 默认返回 0。附属可在客户端收到设置变化时更新版本。侧栏空闲后重建控件，滚动只移动原有控件，保留编辑焦点。 / The default revision is zero. Addons can change it when the client receives updated settings. The sidebar rebuilds controls when idle. Scrolling moves existing controls and keeps input focus.
- `api.client.BlockSettingsUi.widget(height, factory)` 为附属提供整行 `AbstractWidget`。工厂按 `(x, y, width, height)` 创建控件，布局测量可能重复调用。自绘与命中使用控件当前坐标。侧栏管理滚动与视口裁剪，拖动和释放只发给接收按下事件的控件。 / Addons can supply a full-width `AbstractWidget` through a factory that receives `(x, y, width, height)`. Layout may invoke it more than once. Drawing and hit testing use the widget's current coordinates. The sidebar owns scrolling and viewport clipping. Only the widget that accepted a press receives the drag and release.
- `CustomNodeType` — 声明式 schema 值类型（稳定 id `modid:node_id`、标题、FLOAT 域引脚标签、控件参数〔NUMBER/TEXT/BOOL/ITEM〕）；`MAX_SCHEMA_PARAMS = 32` = schema 控件数帽 = **K15 静态预检**对 CUSTOM `SET_HOTBAR_ITEM` 槽位的上界（精确槽位数由执行器按节点 schema 裁定；面板高度按实际控件计数）。**批 D 增 `MAX_TEXT_PARAM_LENGTH = 32768`**（TEXT 控件单条帽，包层预检 REJECT + 执行器纵深；聚合帽 = `OpExecutor.MAX_TEXT_TOTAL_PER_NODE` 32KB/节点，比照批 B 状态 blob 纪律）。/ The declarative schema value type; MAX_SCHEMA_PARAMS caps a schema's controls and bounds K15's packet-layer CUSTOM slot check (the precise count ruled per node by the executor; panel height counts real controls). Batch D adds MAX_TEXT_PARAM_LENGTH = 32768 (the per-control TEXT cap: a packet pre-check REJECT plus executor defense in depth; the aggregate cap is OpExecutor.MAX_TEXT_TOTAL_PER_NODE, 32KB per node, mirroring the batch-B state-blob discipline).
- `CustomNodeType.CustomParam.defaultNumber` 仅用于新建节点。服务端、发起编辑的客户端和协作者按相同的参数顺序读取声明。旧图缺失的参数沿用零值。顶层和封装内节点的复制都要保留显式零值。 / The server, the originating editor and peers apply `CustomNodeType.CustomParam.defaultNumber` in schema order when creating a new node. Missing parameters in legacy saves remain zero. Copies preserve explicit zeros at the top level and inside subgraphs.
- `CustomNodeBehavior` / `CustomNodeContext` / `CustomNodeResult` — 求值行为契约（服务端主线程回调、值级交付、`sliceExpired()` 检查点、done/suspended 形态）。 / The evaluation contract: server-main-thread callbacks, value-level delivery, the sliceExpired() checkpoint, and the done/suspended result shapes.
- `CustomNodes` — 注册门面（api → graph 委托是门面实现边；**结构规则 = api 签名零图域类型**，非禁止委托边）。javadoc 自足（批 E：内部探索稿锚全数内联为语义本体）。 / The registration facade (the api → graph delegation is the facade's implementation edge; the structural rule is zero graph-domain types in api signatures, not a ban on delegation). The javadoc is self-contained (batch E: every internal exploration-doc anchor rewritten into its semantics) and doclint-clean (0 errors, 0 warnings).
- [`CreativeTabSections.register`](#creative-tab-sections) 在模组构造期接收分区 ID、顺序、横幅和物品 ID。`creative/CreativeSectionRegistry` 将并行登记结果按顺序和 ID 排好，供主创造页和客户端共用。 / Register sections during mod construction. The creative tab and client layout share one snapshot sorted by order and ID.
- [`api.client.CustomNodeTutorials.register`](addon-node-kit-plan.md#14-附属节点教程) 接收已注册的 `CustomNodeType` 原实例和不可变的 `NodeTutorial`。登记时核对 NeoForge 当前模组，`TutorialGraphs` 验证主讲节点、辅助节点归属、稳定引脚和练习解后，`TutorialRegistry` 按节点类型 ID 登记课程。查询时复核实例，防止同名新节点继承旧课。 / The client API takes the original registered schema and an immutable lesson. After validation of the active mod, target, namespace, pins and solutions, the registry stores the lesson by type ID. It rechecks schema identity on lookup so a replacement node cannot inherit a stale lesson.
- [`CustomNodes.registerCategory`](addon-node-kit-plan.md#11-附属节点菜单分类) 接受分类 ID、翻译键和一组已注册的同命名空间节点 ID。`CustomNodeRegistry` 在整组校验通过后一次发布分组映射，保留求值状态。 / Addons pass a category ID, a translation key and registered node IDs in the same namespace. `CustomNodeRegistry` publishes the mapping after validating every member and preserves evaluation state.
- [`CustomNodes.registerLegacyParameters`](addon-node-kit-plan.md#13-兼容旧版参数顺序) 按节点 ID 和旧参数总数登记旧键顺序。`GraphNode.restoreParams` 在装载、导入和撤销时按键恢复数值和开关，过滤已删除的文本键。 / Addons register previous key orders by node ID and saved parameter count. Loading, importing and undoing share `GraphNode.restoreParams` to remap numeric values and toggles and filter obsolete text keys.
- **观测面（批 E）**：`GraphEvaluator` 在 `evalExt` 分派外圈对全节点做墙钟 EMA（覆盖「default 落 eval 档」与「七类时序直转 TimingEval.evalState」两条路径；transient 表，随求值器存亡）→ `GraphBlockEntity.evaluatorView()`（default null = 诊断面缺数据非错误；当前交出活求值器引用、只读为消费约定，收敛见 known-open-issues 条目「观测面 evaluatorView 交出活求值器 + 探针每 tick 装箱」）→ 指令 `/cscperf`（OP，按 `BlockHitResult.getBlockPos()` 取视线所指宿主，打 top-20，CUSTOM 行带 modid+id）。格式化纯函数 = `SchematicComputeCommands.formatPerfSummary`（headless 锚 NodePerfProbeTest）。/ The observability face: GraphEvaluator times every node at evalExt's dispatch outer ring (both the eval fall-through and the seven timing types' direct turn) into a transient EMA table living with the evaluator → GraphBlockEntity.evaluatorView() (null = no diagnostics, not an error; it currently hands out the live evaluator, read-only by consumer convention — see the registry entry named above) → the OP command /cscperf (the host under the crosshair via BlockHitResult.getBlockPos(), top-20, CUSTOM lines carry modid + id); the pure formatter SchematicComputeCommands.formatPerfSummary is anchored headless in NodePerfProbeTest.
- [航空附属](https://github.com/y15173334444/csc-aviation)在配套源码的 `client/AviationTutorials.java` 中注册「周期变距」和「物理轴承」课程。航空附属编译和运行时需要包含教程 API 的 CSC，主模组独立构建。主仓的 `AddonTutorialTest` 从公开接口验证注册与播放，测试节点及其语言文件只在 `src/test` 中加载。 / The matching CSC Aviation sources register Cyclic Pitch and Physics Bearing in `client/AviationTutorials.java`. Aviation requires a CSC build with the tutorial API at compile time and runtime. CSC builds independently. `AddonTutorialTest` verifies registration and playback through the public API using a node and translations confined to `src/test`.
- 自定义节点实现侧住 `graph/`：`CustomNodeRegistry`（注册表+世代号）、`CustomNodeCompute`（独立预算池）、`CustomNodeEval`（分类处理器+处置梯子）、`CustomNodeRunState`（transient 运行态）。 / The custom node implementation lives in graph/: CustomNodeRegistry (registry + generation counter), CustomNodeCompute (independent budget pool), CustomNodeEval (category handler + escalation ladder), CustomNodeRunState (transient run state).

<a id="creative-tab-sections"></a>
#### 创造物品栏分区 / Creative tab sections

附属在模组构造时调用公开接口。下例的三个物品均为 `DeferredItem`，此时只取 ID。主分区始终在前，附属按顺序值从小到大排列，同值按分区 ID 字符串排序。分区、横幅和物品均不能重复登记。CSC 的分区 ID、物品 ID 及主横幅均为保留项。

Register from the addon constructor using deferred item IDs. The base section comes first, followed by ascending order and then section ID. Section IDs, dedicated banner sprites and item IDs must be unique. CSC reserves its own section IDs, items and main banner.

```java
import io.github.y15173334444.create_schematic_compute.api.CreativeTabSections;
import net.minecraft.resources.ResourceLocation;

// 在附属构造函数中调用。 / Call from the addon constructor.
CreativeTabSections.register(ResourceLocation.parse("csc_aviation:aviation"), 100,
        ResourceLocation.parse("csc_aviation:banner"),
        CYCLIC_ROTOR_ITEM.getId(), COAXIAL_ROTOR_ITEM.getId(), PHYSICS_BEARING_ITEM.getId());
```

`csc_aviation:banner` 对应 `assets/csc_aviation/textures/gui/sprites/banner.png`。每帧 162×18，动画竖排并在相邻的 `banner.png.mcmeta` 中指定帧高 18。`TAB_MAIN` 只输出注册表中存在的真实物品，由原版过滤功能开关。横幅与填充空格只写入客户端菜单副本，不进入全局搜索或其他页。没有可见物品的分区不占行。

Use a 162×18 GUI sprite. For animation, stack frames vertically and set the frame height to 18 in `banner.png.mcmeta`. The tab publishes registered items for vanilla feature filtering. Only the client menu copy gets banner rows and padding, so search and other tabs keep their original contents. Empty sections take no space.

---

## 1. `graph/` — 节点图核心引擎 / Node Graph Core Engine

### NodeType (enum)
`NodeType` 定义稳定的 NBT 字符串 ID、输入输出引脚数和参数名。下表按 `NodeCategory` 列出 **111 种内置节点**，其中包含 10 种向量节点。附属节点共用的 `CUSTOM` 另计。[节点指南](node-guide.md)与内置教程覆盖全部 111 种节点，[向量节点](node-guide.md#102-向量常数--vec3-constant)排在第 102–111 项。
/ `NodeType` defines each type’s stable NBT string ID, pin counts and parameter names. The table groups **111 built-in types** by `NodeCategory`, including 10 vector types. Addons share a separate `CUSTOM` entry. The [node guide](node-guide.md) and tutorials cover all 111 types. The [vector nodes](node-guide.md#102-向量常数--vec3-constant) are entries 102–111.

| 分类 / Category | 节点 / Nodes |
|------|------|
| 数值 / Values | CONST, REDSTONE_IN, PRIVATE_IN, BUS_IN |
| 基础运算 / Basic Math | ADD, SUB, MUL, DIV, MOD, POW, ROOT, ABS, CEIL, FLOOR, ROUND, SQRT, LN, LOG, EXP |
| 高级运算 / Advanced Math | FORMULA, INTERP, DIRECTION |
| 三角函数 / Trigonometry | SIN, COS, TAN, ASIN, ACOS, ATAN2, SINH, COSH, SEC, CSC, COT, ANGLE_UNWRAP |
| 逻辑 / Logic | GT, LT, GE, LE, EQ, BOOL, GATE, AND, OR, RELAY_A, RELAY_B |
| 控制 / Control | PID, PID_POWER, CLAMP, MAP |
| 累计 / Accumulators | ACCUMULATOR, INTEGRATOR |
| 时序状态 / Sequential State | DELAY, LATCH, T_FLIPFLOP, PULSE_EXTEND, LOOP, FUSE |
| 键鼠手柄 / Controls | KEYBOARD, MOUSE_BUTTON, MOUSE_JOYSTICK, GAMEPAD_JOYSTICK, GAMEPAD_BUTTON, GAMEPAD_TRIGGER |
| 视角 / View | VIEW_ANGLE, WORLD_VIEW |
| 姿态运动 / Motion | ATTITUDE, FORWARD, ACCELERATION, VELOCITY, POSITION |
| 姿态转换 / Pose Convert | POSE_CONVERT, SPLIT |
| 齿轮箱运动 / Gearbox Motion | MOVE, ROTATE, WAIT, CLUTCH, ENCODER |
| 变速 / Transmission | TX_OUT |
| 转速 / Speed | SPEED_CTRL |
| 动力读数 / Kinetic Readings | STRESS, RPM |
| 输出 / Output | REDSTONE_OUT, PRIVATE_OUT, BUS_OUT |
| 音频 / Audio | MUSIC, AMP, WSHAPE, CHANNEL, SPEAKER_PLAY |
| 雷达 / Radar | TARGET_OUT |
| 显示 / Display | TEXT, DATA, IMAGE, IMAGE_SEQUENCE, HUD_PITCH_LADDER |
| 结构 / Structure | ENCAPSULATION, ENCAP_INPUT, ENCAP_OUTPUT |
| 调试 / Debug | DEBUG_SIGNAL_GEN, DEBUG_PROBE, COMMENT |
| 向量 / Vector | VEC3_CONST, VEC3_JOIN, VEC3_SPLIT, VEC3_ADD, VEC3_SUB, VEC3_SCALE, VEC3_DOT, VEC3_CROSS, VEC3_LENGTH, VEC3_NORMALIZE |

### GraphNode
所有节点共用扁平的 `GraphNode` 数据类，用 `type` 字段区分类型。
/ All nodes share the flat `GraphNode` data class. The `type` field identifies the node type.

[占位节点](missing-node-recovery.md)保留原节点 NBT。缺席的附属保留 `cid`，无法识别的内建类型保留原 `type`。
两者在运行时共用零引脚的 `CUSTOM`，`GraphEvaluator.evalExt` 跳过占位节点，封装子图沿用同一规则。
/ [Placeholders](missing-node-recovery.md) retain the original node NBT, including the missing addon's `cid` or an unknown built-in's `type`.
Both use a pinless `CUSTOM` at runtime. The shared `GraphEvaluator.evalExt` entry skips them in root and nested graphs.

**核心字段 / Core Fields**：
- `id` — 唯一标识，服务端权威分配 / Unique ID, server-authoritative allocation
- `type` — NodeType 枚举 / NodeType enum
- `x, y` — 图中位置 / Graph-space position
- `params[]` — 数值参数（如 PID 的 kp/ki/kd、CONST 的值）/ Numeric parameters
- `itemParams[]` — 物品参数（红石频率堆；CUSTOM 节点按 schema ITEM 控件预分配槽位，SET_HOTBAR_ITEM 的 CUSTOM 形态承载 schema 槽位）/ Item parameters (redstone frequency stacks; CUSTOM nodes pre-size slots from the schema's ITEM controls, and SET_HOTBAR_ITEM's CUSTOM form carries the schema slot)
- `customId` — 自定义节点稳定字符串 id（`modid:node_id`，公开 API 波 1；NBT 键 `cid`；内置恒 null）/ A custom node's stable string id (wave 1; NBT key `cid`; always null for built-ins)
- `customTextParams` — 自定义节点 TEXT 控件存储（key → 文本，公开 API 波 1 批 C；NBT 键 `ctp`；经 SET_CUSTOM_TEXT op 写入、执行器按 schema 校验 kind==TEXT；装载时 schema 已解析则按声明 TEXT key 过滤陈旧键）/ Custom-node TEXT control storage (key → text, wave-1 batch C; NBT key `ctp`; written via SET_CUSTOM_TEXT with schema-validated kinds; on load, a resolved schema filters stale keys against declared TEXT controls)
- `customRun` — 自定义节点求值运行态（transient 不持久化：处置梯子记账，见 CustomNodeRunState）/ Custom-node eval run-state (transient: the escalation ladder's accounting, see CustomNodeRunState)
- `formula` — FORMULA 节点的公式文本 / Formula expression for FORMULA nodes
- `signalName` — BUS/PRIVATE/REDSTONE 的信号名 / Signal name for I/O nodes
- `signalBands` — 总线频段名或 `CHANNEL` 布局中的声道名 / Bus band names or channel names in the selected `CHANNEL` layout
- `busInternalMap` — BUS_OUT 求值输出映射（与 SignalBus CHANNELS 共享引用）/ Shared map with SignalBus
- `busConflict` / `busConflictTicks` / `bandsDirty` — BUS 冲突标记与脏检查 / BUS conflict flags
- `audioConflict` — `BusEval` 根据音频发布结果设置的临时标记。`BUS_OUT` 任一音频频段冲突时置位。 / `BusEval` sets this transient flag from audio publish results. A conflict on any audio band sets it for the whole `BUS_OUT` node.
- `outputValues[]` — 运行时计算值（由 GraphEvaluator 填充）/ Runtime values filled by evaluator
- `displayText, textColor, imagePixels[]` — 显示节点数据 / Display node data
- `song` — MUSIC 节点曲目（NBS 原始字节，NBT 键 `song`；坏数据降级空曲不炸节点）/ Song bytes for MUSIC nodes (NBT key `song`; malformed data degrades to an empty song)
- `layerIndex, imageSequenceFrames, layoutX, layoutY, displayScale, displayRotation, moveScale` — IMAGE 显示布局 / Image display layout
- `commentWidth, commentHeight, commentBgColor, commentBorderColor, commentTextColor, commentScrollOff` — COMMENT 节点样式 / Comment node styling
- `subGraph` — ENCAPSULATION 单层子图 / One level of encapsulation
- `expanded` — 编辑器展开状态 / Editor expanded state
- `sortB` — Z 序 / Z-order
- `dynamicInputCount, dynamicOutputCount, outputLabels, cachedScript, formulaIssues` — FORMULA 解析状态（`ensureScriptParsed()` 维护）/ Parsed script state
- `formulaCarrier, formulaSpreadProgress, formulaShedWarned` — 刀5 挂起-lite 收敛态（**transient**，不进 NBT；generation/公式文本变更即作废）/ Knife-5 suspend-lite convergence state (transient; invalidated by generation/formula change)
- `formulaDeadlineStreak, formulaFrozenBudgetMs` — K6 预算兜底记账（**transient**，不进 NBT）：前者 = 节点自身超份额的连续超时 tick 数（20 → MAX_ITER 同款冻结），后者 = 冻结时记录的预算毫秒值（预算调大即自动解冻；0 = MAX_ITER 冻结/未冻结，与预算无关）/ K6 budget-backstop bookkeeping (transient): the consecutive over-own-slice tick count (20 → the MAX_ITER-style freeze) and the budget-ms recorded at freeze time (a raised budget thaws automatically; 0 = MAX_ITER freeze or none, budget-independent)
- `curveX[], curveY[]` 保存 DEBUG_SIGNAL_GEN 等曲线节点的控制点，写入 NBT `dcx` 和 `dcy`，协作通过 `SET_CTRL_POINTS` 同步。 / Curve nodes including DEBUG_SIGNAL_GEN persist control points as `dcx` and `dcy` in NBT and sync edits via `SET_CTRL_POINTS`.
- `debugFormulaRpn` — 公式模式 RPN 编译缓存 / Compiled formula cache
- `probeHistory[], probeHead, probeCount, probeFrozen` 保存本机临时采样与冻结状态。`GraphChartEditor` 从当前图的服务端快照采样，最多保留 100 个值。`NodeCharts` 默认显示最近 50 个，窗口限制在 2 到 100 之间。 / The probe keeps its samples and freeze state locally. `GraphChartEditor` samples the active graph’s server snapshot into a 100-value buffer. `NodeCharts` displays 50 samples by default and clamps the window to 2–100.
- `runtimeStickX, runtimeStickY` — MOUSE_JOYSTICK 绝对值累积 / Absolute-joystick accumulation
- `remoteLerpT, remoteStartX/Y, remoteTargetX/Y` — 多人协作远程拖拽插值 / Remote-drag lerp (transient)

**序列化 / Serialization**：`save()` / `load()` 通过 NBT。transient 字段不入 NBT（remote lerp 字段不入 NBT）。

**稳定引脚方法 / Stable pinId methods (v1.2.4)**：
- `inputPinId(i)` / `outputPinId(i)` — 引脚索引 → 稳定 pinId（FORMULA=变量名、ENCAP=子节点 ID、BUS=频段名、通用=十进制索引）
- `inputPinIndex(pinId)` / `outputPinIndex(pinId)` — pinId → 当前索引（找不到返回 -1）
- `getSubNodes(NodeType)` — 子图 ENCAP_INPUT/OUTPUT 按 Y 升序、同 Y 按 ID 排序 / Sort I/O sub-nodes deterministically
- `ensureScriptParsed()` — 按 `sourceFormula` 检测公式陈旧，刷新 dynamicInput/OutputCount（引脚解析与求值共用的唯一真相源）；公式变更同时作废刀5 carrier 与 shed 冻结 / Re-parse FORMULA when stale; a formula change also invalidates the knife-5 carrier and shed freeze
- `functionalInputs()` — 功能引脚数（= `inputs() − editableParamCount()`）；FORMULA 参数引脚（warm）索引的基数——pinId 解析、`inputLabel`、求值器 `extraBase` 三处同源 / Param-pin index base — single source across pinId resolution, labels and evaluator extraBase

### NodeConnection (v1.2.4 起 / since v1.2.4)
连线数据类。整数索引 `fromPin`/`toPin` 是从稳定 pinId 派生的缓存值；`fromPinId`/`toPinId` 为稳定字符串；
端点身份 `fromId`/`toId` 是 **final**（治本批拆分项 3：原地改端点编译期封死——改号只能换新对象）。
/ Connection data class. `fromPin`/`toPin` are cached int indices derived from the stable `fromPinId`/`toPinId`
strings; the endpoint identities `fromId`/`toId` are **final** (split item 3: in-place endpoint rewrites are
compile-time dead — a renumber swaps in a fresh object).

- 自 v1.2.4 起连线绑定稳定 pinId：引脚插入/删除/重排不再使既有连线串线 / Connections bind stable pinIds since v1.2.4
- `save()` / `load()` — NBT 键 `fPin/tPin/fPinId/tPinId`，向后兼容（旧存档无 pinId 字段）/ NBT, backward-compatible
- 两个构造函数：纯索引（旧）/ 索引+pinId（新）/ Two constructors: index-only (legacy) and index+pinId
- `withEndpointIds(newFrom, newTo)` — 改号换对象时迁移端点（照传 pinId 与缓存索引）/ Endpoint migration for a renumber's object swap (pinIds and cached indices ride over)

### NodeGraph
图的容器。管理节点列表、连接表（私有表 + 对外只读活视图 + 变更口）、O(1) 查找缓存、拓扑排序。
/ Graph container. Manages node list, the connection table (private list behind a read-only live view plus
change methods), O(1) lookup caches, and topological sort.

**核心方法 / Core Methods**：
- `connections` 与输入缓存、求值拓扑只含有效线。`storedConnections()` 供存档、导出、编辑和增线环路检查使用，包含失效线。/ `connections`, the input cache and evaluation topology use active wires only. Save, export, editing and cycle checks for new wires use `storedConnections()`, which also includes inactive wires.
- `isInactiveConnection(c)` — 任一端是占位节点时连线失效。改接到可用输入成功后移除该输入的旧失效线。/ A wire touching a placeholder is inactive. A successful replacement at an available input retires the old inactive wire.
- `addNode(type, x, y)` — 创建节点 + 分配 ID / Create node + allocate ID
- `removeNode(id)` — 删除节点 + 级联删除所有关联连接 / Remove node + cascade delete connections
- `addConnection(fromId, fromPin, toId, toPin)` — 去重 + 自环保护，自动派生 pinId / Dedup + self-loop guard, derives pinIds
- `addConnectionWithPinIds(fromId, fromPinId, toId, toPinId)` — v1.2.4 按稳定 pinId 建连 / Connect by stable pinIds
- `removeConnection(fromId, fromPin, toId, toPin)` — 索引优先，pinId 回退 / Index-first, pinId fallback
- `connections` — 连线表只读活视图（结构增删只走变更口；视图直改抛 `UnsupportedOperationException`，治本批拆分项 2）/ Read-only live view of the connection table (structural changes go through the change methods; direct writes on the view throw)
- `removeConnectionsIf(pred)` / `adoptConnection(c)` / `remapNodeId(old, new)` — 连线变更口（谓词摘除 / 原样登记 / 改号换对象），口内发图变更信号 / Connection change methods (predicate removal / raw adoption / renumber-with-object-swap) — each carries the graph-change signal
- `signalGraphChange()` — **图变更信号唯一出口**（拆分项 4）：清拓扑序 + 递增 `topoVersion` + 重建输入缓存 + 递增 `graphGeneration`——改变节点/连线集、端点身份或引脚身份绑定的路径都从它发；「只刷一半」被源码锁禁绝 / The one graph-change signal (split item 4): topo-order clear + `topoVersion` bump + input-cache rebuild + generation bump — every path that changes the node/connection set, endpoint identity or pin-identity binding leaves through it; half-refreshing is locked out by a source lock
- `invalidateTopo()` — 拓扑半边（调用方自理渲染半边时用，内含输入缓存重建）/ Topology half alone (for callers that manage the redraw half; includes the input-cache rebuild)
- `getInputValue(nodeId, pin, outputs)` / `getInputValueOrDefault(...)` / `hasInputConnection(...)` — O(1) 输入查询 / O(1) input lookup via inputCache
- `getTopoOrder()` — 缓存 Kahn 算法拓扑排序 / Cached Kahn topological sort
- `hasCycles()` — topo 排序大小 < 节点数 → 有环 / Sort size < node count → cycle exists
- `wouldCreateCycle(fromId, toId)` — BFS 预检测 / BFS pre-check
- `bumpGeneration()` / `graphGeneration` — 图代际号（求值器重建判定；纯重绘半边，参数/位置/显示态变更用）/ Generation counter for evaluator recompile (the plain redraw half — param/position/display changes)
- `findNode(id)` / `adoptNode(node)` — 节点查找与归属 / Node lookup / adoption
- `setSignalBus(SignalBusPort)` — 频道定义读口接线（接口下沉：graph 包不直连 `network.SignalBus`；`privateType`/`bandType` 声明读口与徽标同源，按线程作用域读各自键空间）/ Wire the channel-definition read face (interface sinking: the graph package never touches network.SignalBus; the `privateType`/`bandType` declaration reads are one source with the badge, per-thread keyspace)
- `firstNodeIdOfType(type)` 只查当前图，按存储顺序返回首个匹配节点的 ID，未找到时返回 −1。跨图选择控制节点用 `ScopedNode.first(root, type)`，先查主图，再按封装存储顺序查直接子图，每张图内也按存储顺序查找。 / `firstNodeIdOfType(type)` returns the first matching ID in the current graph’s storage order, or −1. For control across graphs, `ScopedNode.first(root, type)` searches the root first, then its immediate children in encapsulation storage order. Each graph uses node storage order.
- `topoVersion()` — 拓扑版本号 / Topology version
- `isTransferWired(nodeId, pin, output)` — 该 (节点, 引脚) 是否连着 BUS/PRIVATE 传输节点（编辑器引脚自动着色用；缓存随拓扑版本失效，O(E) 重建摊销到首次查询）/ Whether the pin is wired to a BUS/PRIVATE transfer node (editor pin auto-tinting; cache invalidates with the topo version, O(E) rebuild amortised into the first query)
- `copy()` — 深拷贝（新 ID）/ Deep copy with new IDs
- `save()` / `load()` — NBT 序列化，带版本迁移 / NBT serialization with migration
- `customName` — 图级玩家可见名称（编辑器顶栏编辑、便携终端按此查找；可选 NBT 键，空 = 回退到方块类型名，经 SET_BLOCK_NAME op 同步，纯视觉不 bump）/ Graph-level player-visible name (edited in the editor top bar, used by the portable terminal; optional NBT key, empty = fall back to the block type name; synced via the SET_BLOCK_NAME op, visual-only, no bump)
- 书签 / Bookmarks — `List<Bookmark>` 记录（`addBookmark`/`moveBookmark`/`renameBookmark`/`removeBookmark` 经 op 同步）/ Bookmark list synced via ops

### GraphEvaluator
服务端唯一求值器。客户端不实例化此类，通过 `ClientboundGraphEvalPacket` 接收 `EvalSnapshot`。
/ Server-side only evaluator. Clients never instantiate this; they receive `EvalSnapshot` via `ClientboundGraphEvalPacket`.

**求值流程 / Evaluation Flow**：
1. `graph.getTopoOrder()` 获取拓扑排序 / Get cached topological order
2. `evalExt()` 跳过占位节点，直接处理时序状态，其余节点交给 `eval()` 按分类分派。 / `evalExt()` skips placeholders and handles sequential state. It passes other nodes to `eval()` for dispatch by category.
3. 生成 `OutputResult` 列表（REDSTONE_OUT 节点）/ Collect OutputResult list
4. `captureSnapshot()` 创建 `EvalSnapshot` 广播客户端 / Capture and broadcast to clients

**求值器自身字段 / Evaluator-Owned Fields**：
- `outputs` — `Map<nodeId, float[]>` 中间输出 / Intermediate outputs
- `subEvaluators` — ENCAPSULATION 子图求值器（懒创建 + generation 陈旧检测）/ Lazy sub-evaluators with stale detection
- `subGraphGenerations` — 子图代际缓存 / Sub-graph generation cache
- `subDelayQueues` / `subFlipflopStates` / `subPulseTimers` — 子图时序组件状态 / Sub-graph sequential state
- `debugTime` — DEBUG_SIGNAL_GEN 相位时间 / Phase time (persisted via RuntimeState)
- `runtimeState` — 运行时状态引用（读写子图状态持久化）/ RuntimeState reference
- `radarPos` — 雷达扫描位置上下文 / Radar scan position context
- `payloadRefs`（EvalContext）— 类型化载荷旁路表（`EvalContext.payloadKey(节点 id, 引脚)` → `PinPayload`，现载 `AudioRef`/`Vec3f`，沿拓扑序传递，与浮点输出数组隔离）/ typed payload side channel (`EvalContext.payloadKey(node id, pin)` → `PinPayload`, currently AudioRef/Vec3f, passed along the topo order, isolated from the float outputs)

**音频处理和传输 / Audio processing and routing**

- `AudioEval.eval(ctx)` 处理五种音频节点。`MUSIC` 通过 `MusicTransport` 生成带播放时间的音符和停止标志。`AMP` 映射力度并累乘增益，`WSHAPE` 把非恒等曲线追加到 `AudioRef.waveCurves`，由客户端处理采样。`CHANNEL` 拆分声道，`SPEAKER_PLAY` 把接入的音频交给音响的 `SpeakerSink`。 / `AudioEval.eval(ctx)` handles five audio nodes. `MUSIC` uses `MusicTransport` to produce timed notes and stop markers. `AMP` maps note levels and multiplies gain. `WSHAPE` appends nonidentity curves to `AudioRef.waveCurves` for client-side sample processing. `CHANNEL` splits the audio, and `SPEAKER_PLAY` passes its input to the speaker’s `SpeakerSink`.
- `ChannelLayout.pins(layout)` 按 `CHANNEL.params[0]` 选择聚合、2.0、4.0、5.1 或 7.1 布局。聚合原样传递。左右声道按声像等功率分配，有中置时在左、中、右之间分配。低音声道收低音乐器和键位低于 24 的音符，侧环绕和后环绕按两端的声像取音。切换布局会移除已消失的声道接线。 / `ChannelLayout.pins(layout)` uses `CHANNEL.params[0]` to select mix, 2.0, 4.0, 5.1 or 7.1. Mix passes the input through. Equal-power panning distributes notes between left and right, with a center channel when present. The subwoofer receives bass instruments and keys below 24. Side and rear channels take notes panned near either extreme. A layout change removes wires to channels that disappear.
- `BusEval.eval(ctx)` 按引脚声明类型选择传输方式。声明为 `AUDIO` 时，`BUS_OUT` 和 `PRIVATE_OUT` 向 [AudioBands](#audiobands) 发布，`BUS_IN` 和 `PRIVATE_IN` 按同一套键读取。向量通过 `SignalBus` 的向量表传递。`NodeGraph.pinDomainsMatch` 要求两端类型相同且非空。 / `BusEval.eval(ctx)` selects the transport by declared pin type. For `AUDIO`, `BUS_OUT` and `PRIVATE_OUT` publish to [AudioBands](#audiobands). `BUS_IN` and `PRIVATE_IN` read with the corresponding keys. Vectors use the `SignalBus` vector table. `NodeGraph.pinDomainsMatch` requires equal, nonempty types at both ends.

> 主图时序状态（`pidState`/`delayQueues`/`flipflopStates`/`pulseTimers`）**不是**求值器字段——由 `RuntimeState` 持有，作为 `evaluate()` 参数传入并回写。
> / Main-graph sequential state is NOT a field — it lives in `RuntimeState` and is passed into `evaluate()`.

**封装引脚与求值 / Encapsulation pins and evaluation**

- `NodeGraph` 先按子图内的消费者给输入定型，再处理直通和输出。父图按 `类型码:子节点编号` 解析外线。子图重新接线时按最终类型裁剪父图外线，撤销先恢复内线。详见[封装 I/O 规则](encapsulation-io-pin-types.md)。 / Child consumers determine types before pass-throughs and outputs. The parent resolves each wire by type and child ID. Undo restores inner wires first.
- `EncapEval` 在同一 tick 注入、求值并收集结果。每张图有自己的浮点表和载荷表。向量和音频跨边界传引用，保留音频停止标志。子图输出保留到下次注入前，供宿主取值和快照读取。 / Each graph owns its output and payload maps. Vectors and audio references cross the boundary in the same tick, including audio stops. Hosts can still read child outputs after snapshot capture.
- `ScopedNode` 用封装编号与图内节点编号区分控制输出、运动完成脉冲、曲目、显示图层和雷达目标。主图用 -1 标记，单一控制器按主图优先、同层存储顺序选择。 / Host lookups use owner and local node ID. Owner -1 identifies the root. Single-controller hosts search the root first, then children in storage order.

**FORMULA 内联门控 / FORMULA Inline Gating (v1.2.5 刀5)**：FORMULA 在拓扑位置原地求值（无中央队列、无 1-tick 延迟）；循环边界协作超时（每 16 迭代墙钟检查，超 `FormulaCompute.sliceNs()` 即挂起存 carrier 于 `GraphNode.formulaCarrier`，下 tick 寻径续算）；emit-on-done——spread 期间输出冻结，done 才写新值；done 且输入未变整节点跳过（1e-3 容差）；输入变更默认严格冻结、`warm` 参数 opt-in 温启动；MAX_ITER 1M 按 spread 累计兜底 shed；tick 级去重（脚本,输入）由 `FormulaCompute` 提供。**K6 deadline 兜底（2026-10-31 接线）**：表达式栈机 `evaluateValue` 以**调用内局部计数**每 256 ops 采样 tick deadline（`deadlineExhausted()` 带 0=未接线守卫），超限抛 `DeadlineShedException` 对闭式巨脚本紧急 shed——解释器转 `fromDeadline` 挂起（carrier 保住、输出保持 lastGood、**不计 yield** 不挤压循环份额）；公平规则 = 仅节点自身超份额（执行墙钟 > slice）才计连续超时（`formulaDeadlineStreak`，输出阶段每 tick 恰计一次），连续 20 tick 走 MAX_ITER 同款冻结并记录当时预算值（`formulaFrozenBudgetMs`）——**预算调大下一 tick 自动解冻**（装不下再重新冻结记录新值）；MAX_ITER 冻结按迭代数裁定、与预算无关不参与解冻；聚合压力受害者（其它源拖慢 tick、自身在份额内）只保持不惩罚；DEBUG 试算/曲线瞬态豁免。
/ FORMULA evaluates in place at its topological position (no central queue, no added tick latency); cooperative timeout at loop boundaries (wall clock every 16 iterations, suspends past `FormulaCompute.sliceNs()` with a carrier on `GraphNode.formulaCarrier`, resumed next tick via seek execution); emit-on-done — outputs frozen during spread, fresh on done; done nodes skip while inputs unchanged (1e-3); input change = strict freeze by default, warm restart opt-in via the `warm` param; MAX_ITER 1M spread-wide sheds pathological loops; per-tick (script, inputs) dedup via `FormulaCompute`. **K6 deadline backstop (wired 2026-10-31)**: the expression machine `evaluateValue` samples the tick deadline every 256 ops via a **call-local counter** (`deadlineExhausted()` carries the 0=unwired guard) and throws `DeadlineShedException` to emergency-shed closed-form monsters — the interpreter converts it to a `fromDeadline` suspend (carrier kept, outputs hold lastGood, **no yield counted** so loops keep their shares); the fairness rule counts consecutive overflows only when the node itself outlives its own slice (`formulaDeadlineStreak`, exactly once per tick even when the output phase sheds), and 20 consecutive ticks take the MAX_ITER-style freeze recording the budget at freeze time (`formulaFrozenBudgetMs`) — **a raised budget thaws the node next tick automatically** (it re-freezes under the new key if it still doesn't fit); the MAX_ITER freeze is ruled by iteration count, budget-independent, and never thaws; aggregate-pressure victims only hold; the DEBUG probe/curve take the transient exemption.

### 求值依赖注入 / Injected Eval Dependencies（v1.2.6）

graph 包对平台/宿主包**零出边**——求值期需要的平台能力经构造注入：宿主在每次求值器构建后接线，ENCAP 子求值器逐层携带；未接线即走「缺席语义」（频道不存在、频段为空源、无目标、数据拒绝）。
/ The graph package has zero outbound edges to platform/host packages — platform capabilities needed during evaluation are injected at construction: the host wires them after every evaluator build and ENCAP sub-evaluators carry them down; an unwired evaluator runs the absence semantics (channels absent, bands empty sources, no target, data rejected).

- `GraphHost.recompileEvaluatorFull()` 注入 `SignalBus.PORT` 和 `AudioBands.PORT`。`SignalBusPort` 管理频道与频段声明，读写浮点和向量。`AudioBandsPort` 构造总线频段键，按发布者写入音频，按消费者读取。 / `GraphHost.recompileEvaluatorFull()` injects `SignalBus.PORT` and `AudioBands.PORT`. `SignalBusPort` handles channel and band declarations, floats and vectors. `AudioBandsPort` builds bus band keys and provides audio writes by publisher and reads by consumer.
- `TargetLookup` — TARGET_OUT 的目标查询（radar 侧接线 `TargetAssignment::getTarget`，与 `setRadarPos` 同点）；目标值类型 `TargetRecord`（纯数据）随之沉入 graph / TARGET_OUT's target lookup (radar wires `TargetAssignment::getTarget` alongside `setRadarPos`); the target value type `TargetRecord` (pure data) sank into graph with it
- `BlobStore` — OpExecutor 的 SET_SONG 分片字节源（根包接 `BlobRegistry::poll`）；未接线返回 null → op 拒收数据保原曲（既有坏数据策略）/ SET_SONG's blob-byte source for OpExecutor (the root wires `BlobRegistry::poll`); unwired yields null → the op rejects the data and keeps the old song (the existing bad-data policy)
- `FormulaCompute.setBudgetMsSource(DoubleSupplier)` — 预算毫秒来源（根包接 `Config.FORMULA_BUDGET_MS`，读取保持实时、配置重载即时生效）；未接线或配置未加载窗口回退 3.0ms / the budget-ms source (the root wires `Config.FORMULA_BUDGET_MS`; reads stay live so config reloads apply immediately); falls back to 3.0ms when unwired or before config load
- `CustomNodeCompute.setBudgetMsSource(DoubleSupplier)` — 自定义节点独立预算池同款接线（`Config.CUSTOM_NODE_BUDGET_MS`，默认 3ms；与 FORMULA 池账本互不挤压）；`setCustomLevel`/`setCustomHostPos`（GraphHost 两条重建路径注入，`api.CustomNodeContext` 的 level/hostPos 来源；未注入 = null，提供方自行降级）/ the custom-node independent pool's same wiring (`Config.CUSTOM_NODE_BUDGET_MS`, default 3ms; ledger-isolated from the FORMULA pool); `setCustomLevel`/`setCustomHostPos` (injected on both GraphHost rebuild paths — the source of api.CustomNodeContext's level/hostPos; null when unwired, providers degrade themselves)

### RuntimeState
可序列化的运行时状态快照，由 BE 持有。
/ Serializable runtime state snapshot, owned by the BE.

**持久化状态 / Persisted State**：`pidState`, `delayQueues`, `flipflopStates`, `pulseTimers`, `debugTime`, `nodeEdge`（触发电平，v1.2.5 起持久化）/ Trigger level, persisted since v1.2.5, `customStates`（公开 API 波 1：自定义节点状态 blob，nodeId → 第三方不透明 NBT；挂起检查点与完成写回共此表）/ custom-node state blobs (wave 1: nodeId → the provider's opaque NBT; suspension checkpoints and completion write-backs share this table)
**子图状态 / Sub-graph State**：`SubState` — 每个封装直接持有各自的运行态，包含时序、触发沿与自定义节点检查点。按所属图保存、恢复并剪枝。 / Each child owns its timing, trigger and custom checkpoint maps. Persistence and pruning follow graph scope.
**API**：`clear()`、`save()`/`load()`（NBT 键 `pid/nodeEdge/delay/ff/pt/dt/custom/sub`）、`putAllFrom(src)`（存档恢复的唯一入口，继承线与 Kinetic 线共用）、`getOrCreateSubState(id)`、`pruneToAliveIds(aliveIds)`（按存活节点剪除时序/积分状态含辅助槽 `-(id+1)`/`id+100000`/`id+200000`，重编译保留状态用）/ prune sequential/integral state to alive nodes incl. aux slots (used by recompiles to preserve state)

> **恢复语义（v1.2.5 阶段 0 统一）/ Restore semantics (unified in v1.2.5 phase 0)**：
> `save()` 始终写全量七类，存档恢复必须经 `putAllFrom()` 一并恢复全部七类。此前各 BE 恢复项
> 互不相同（Blueprint / ProgramComputer / Radar 各补不同子集，其余 BE 只有 `pidState`，
> Kinetic 线又不恢复 `subStates`），导致延时/触发器/脉冲/相位/触发电平在重载后静默归零。
> `save()` always writes all seven categories, and a save restore must go through
> `putAllFrom()` to bring back all seven. Previously each BE restored a different subset
> (Blueprint / ProgramComputer / Radar each patched in a different one, four BEs got only
> `pidState`, and the kinetic line skipped `subStates`), so delay/flipflop/pulse/phase and
> trigger-level state silently reset on every reload.

### FormulaParser
数学表达式解析器。调车场算法编译中缀→RPN（表达式叶子的共享 Value 栈机）；`parseScript` 统一走 AST 前端——双前端退役（2026-10-31）：旧单行表达式模式与逐行 RPN 前端已删除，无控制流脚本统一升格 AST。
/ Math expression parser. Shunting-yard algorithm: infix → RPN (the shared Value stack machine for expression leaves); `parseScript` runs the unified AST frontend — dual-frontend retirement (2026-10-31): the legacy single-expression / per-line RPN frontends are gone, non-control-flow scripts promoted to AST.

**功能 / Features**：
- `compile(formula)` — 编译中缀表达式为 RPN token 列表 / Compile infix to RPN token list
- `evaluate(rpn, vars)` — 执行 RPN / Execute RPN with variable bindings
- `parseScript(formula)` — 统一 AST 前端（赋值、@output、注释、续行、控制流；深度守卫降级 = 输出恒 0 + ERROR）/ Unified AST frontend (assignments, @output, comments, continuations, control flow; depth-guard degradation pins outputs to 0 with an ERROR issue)
- **AST 语句树（刀3/刀4）**：Stmt 树 + RPN 叶子；`@output` hoist、vec3 输出展开为 3 标量引脚、保守类型推断、向量形态校验 ERROR / Stmt tree with RPN leaves; `@output` hoisting, vec3 output expansion, conservative type inference, vector-shape validation errors
- `evaluateValue(rpn, env)` — 统一 `Value` 栈机（标量与 AST 共用单一求值引擎，刀3）/ Unified Value stack machine — one eval engine for scalar and AST scripts
- `tokenize()` / `validate()` — 语法高亮、实时校验 / Tokenize, validate
- 记录类型 / Records：`Token`、`FormulaIssue`、`ScriptParseResult`（含 `sourceFormula` 陈旧检测字段；`Assignment`/`isLegacy` 已随双前端退役）；AST 记录见 `FormulaAst`（Stmt/RPN 混合）
- **15 个标量函数**（三角函数取度为输入）+ **7 个向量函数**（`vec3 length normalize dot cross dist yaw pitch`，yaw/pitch 逐字对齐 DIRECTION 节点）
  / **15 scalar functions** (trig takes degrees) + **7 vector functions** (`vec3 length normalize dot cross dist yaw pitch`, yaw/pitch mirror the DIRECTION node):
  标量 `sin` `cos` `tan` `asin` `acos` `atan2` `sinh` `cosh` `sqrt` `ln` `log` `exp` `sec` `csc` `cot`

### FormulaInterpreter / FormulaCompute（v1.2.5 刀3/刀5）
- `FormulaInterpreter` — AST 语句解释器：控制流语句级执行、表达式走 `evaluateValue` 栈机；循环边界协作超时（`CHECK_EVERY=16` 墙钟检查）挂起 `SuspendSignal` 携 carrier（循环栈计数 + Env 快照），续算**寻径执行**跳过已快照化前缀；`MAX_ITER=1M` 按 spread 累计 → `ShedSignal`。/ AST statement interpreter with cooperative suspend at loop boundaries and seek-execution resume.
- `FormulaCompute` — 预算门面（刀1）：`beginTick()`（ServerTickEvent.Pre 单点复位 + 轮转 `N_heavy_prev` + 清 dedup 表）、`sliceNs() = budgetMs / max(1, N_heavy_prev)`、`reportYield()`、tick 级去重缓存；预算来源经 `setBudgetMsSource` 注入（见「求值依赖注入」），graph 不直连 Config。/ Budget facade: per-tick reset/rotate/dedup-clear, adaptive slice, tick-level dedup; the budget source is injected via `setBudgetMsSource` (see "Injected Eval Dependencies") — graph never touches Config directly.

### FormulaNative 家族 · Rust 求值后端（1.3.0 native 线）
- `FormulaNative` — JNI 门面与加载探测：cargo cdylib（`native/formula-core/`）经 `buildNative` 进 jar `natives/<os>-<arch>/`，运行时提取到临时缓存（尺寸+CRC32 双判）后 `System.load`；`AVAILABLE=false` 全链短路走 Java 解释器兜底（双路径由对拍网锁定同语义）。导出面 = 会话创建/销毁、programUpload、逐节点 exec（过渡面）与 tickBatch（批量面）。/ JNI facade + load probe; when unavailable everything short-circuits to the Java interpreter (parity-locked).
- `FormulaNativeSession` — 世界级会话柄 + 程序缓存：**懒建**（首次使用，不挂 ServerStarting）+ ServerStoppingEvent 销毁（与 FormulaCompute.clearAll 同块）；程序按脚本文本去重（programId + pinSlots 映射 + 槽数），编码/上传失败走 FAILED 负缓存（warn 一次）；节点态槽位（挂起 carrier 会话内自持不跨界）+ clearNodeSlot 镜像。/ World-scoped lazily-created session handle + program cache; encode/upload failures are warn-once negative-cached.
- `FormulaTokEncoder` — Tok 二进制编码器（Java 前端唯一）：AST+RPN → 定宽 16B token 字节码；格式契约 = `bridge.rs` 模块头（v3：槽位表 + loop 表 + 语句 + 输出表达式段 + **引脚槽位段**——warm refresh 仅刷引脚的契约面），双端同步 + 夹具重生成纪律（`TokFixtureTest` 唯一权威生成/校验面）。/ Tok binary encoder; the wire contract lives in bridge.rs module docs, fixtures regenerated via TokFixtureTest.
- `FormulaBatchCoordinator` — 批量段协调器（R3b）：把 FORMULA 逐节点 exec 收敛为「每连续段一次 tickBatch」。段 = 拓扑序连续可入段 FORMULA 节点且与段内成员无图内连线（双向皆查）；段首一次 gather+exec+write 与逐位置求值逐位等价（证明概要见探索稿 §4.7-6）；批内同脚本同输入的后到者骑行 dedup。/ Batch-segment coordinator: one tickBatch per contiguous joinable segment, bit-exact vs per-position evaluation; in-batch dedup riders mirror the cache-hit branch.
- 契约细节与批次记录：`docs/rust-backend-exploration.md`（§4.7）。/ Contract details and batch records: the exploration doc.

### OpExecutor
`GraphOp` 应用执行器。服务端和客户端共享，确保变更逻辑单一定义。
/ Shared `GraphOp` executor used by both server and client — single source of truth for all mutations.

**处理 37 种 OpType / Handles 37 OpTypes**：ADD_NODE_REQUEST, ADD_NODE, REMOVE_NODE, MOVE_NODE, ADD_CONN, REMOVE_CONN, SET_PARAM, SET_FORMULA, SET_COMMENT_TEXT, SET_COMMENT_COLORS, SET_COMMENT_SIZE, SET_DISPLAY_TEXT, SET_TEXT_COLOR, SET_BANDS, SET_BLOCK_NAME, SET_ZORDER, SET_LAYER_INDEX, SET_KEY_BINDING, SET_IMAGE_FRAME_TOGGLE, SET_DISPLAY_LAYOUT, TOGGLE_BOOL, SET_HOTBAR_ITEM, SET_IMAGE_PIXELS, SET_IMAGE_SIZE, REMOVE_IMAGE_FRAME, MOVE_IMAGE_FRAME, EXPAND_NODE, COLLAPSE_NODE, ADD_BOOKMARK, REMOVE_BOOKMARK, RENAME_BOOKMARK, MOVE_BOOKMARK, SET_CTRL_POINTS, SET_SONG, REJECT, TOGGLE_CUR_STATE, SET_CUSTOM_TEXT

### GraphOp / OpType
`GraphOp`：**29 字段** record + **26 个静态方法**（25 个工厂 + `parseCtrlPoints` helper；尾部 `customNodeId` 只与 CUSTOM 哨兵同现，其余 op 恒 null）。
/ 29-field record + 26 static methods (25 factories + 1 helper; the trailing customNodeId only ever rides the CUSTOM sentinel, null on every other op).
- `blobRefId` — 非零 → 经注入的 `BlobStore` 端口取大数据（生产由根包接 `BlobRegistry::poll`，见「求值依赖注入」）/ non-zero → large data via the injected `BlobStore` port (production wires `BlobRegistry::poll`; see "Injected Eval Dependencies")
- `imageData` — IMAGE 像素直接以 `int[]` 传输（替代 Base64 `stringValue`）/ direct pixel array
- `OpType`：**37 种**操作枚举（新值只追加在枚举尾——枚举序 = 网络序；`SET_CUSTOM_TEXT` 为公开 API 波 1 批 C 追加，承载自定义节点 TEXT 控件写入）/ 37-operation enum (new values append only — ordinal order is the wire order; SET_CUSTOM_TEXT appended in wave-1 batch C, carrying custom-node TEXT control writes)
- `SET_PARAM` — `stringValue` 可携带输入框**草稿原文**（含空串），只驱动对端 EditBox 显示；权威数值在 `paramValue`。OpExecutor 对值相同的写入跳过 `bumpGeneration`（草稿-only op 不触发全量重编译）/ `stringValue` may carry the raw EditBox draft (incl. clear) for peer display only; the authoritative number is `paramValue`. OpExecutor skips `bumpGeneration` when the value is unchanged so draft-only ops do not force a full recompile.
- `SET_BLOCK_NAME` — 图级 op（targetNodeId=0 忽略）：设置 `NodeGraph.customName`，纯视觉不 bump（同 SET_ZORDER）；已加入 EditSessionRegistry 的显示 op 白名单，未开编辑器的协作者也能收到 / Graph-level op (targetNodeId=0, ignored): sets `NodeGraph.customName`; visual-only, no bump (same as SET_ZORDER); whitelisted in EditSessionRegistry's display ops so collaborators without the editor open still receive it
- `SET_SONG` — MUSIC 曲目写入/替换：`blobRefId` 经注入的 `BlobStore` 取重组字节应用，坏数据/超限拒存保原曲 / Song write/replace: reassembled bytes come from the injected `BlobStore`; malformed/oversized data is rejected and the original song kept

### DebugSignals
DEBUG_SIGNAL_GEN 信号计算（无状态静态方法）。
/ Stateless signal computation for DEBUG_SIGNAL_GEN.

- `DebugSignals.computeCurve()` 把 x 限制在 [0, 1]。`SET_MANUAL` 对控制点做线性插值，`SET_FORMULA` 求公式 f(x)。`computeVisibleRange()` 对手动曲线使用固定纵轴，对公式曲线按采样值的百分位数缩放。 / `DebugSignals.computeCurve()` clamps x to [0, 1]. `SET_MANUAL` interpolates linearly between points and `SET_FORMULA` evaluates f(x). `computeVisibleRange()` uses a fixed vertical range for manual curves and percentile scaling for formulas.
- `DebugEval` 在 `OUT_FREQ` 下先推进 `debugTime`，减去向下取整的部分，再采样。`OUT_INPUT` 读取参数 `inputX`，由编辑器拖动标记线设置。手动曲线的速度和幅值取参数，公式模式固定为 0.05 和 1。 / In `OUT_FREQ`, `DebugEval` advances `debugTime`, subtracts its floor and then samples. `OUT_INPUT` reads the `inputX` parameter set by dragging the marker. Manual curves use the configured speed and amplitude. Formulas use 0.05 and 1.
- `DEBUG_PROBE` 将输入原值写入快照。`NodeRenderer` 和 `GraphEditor` 均隐藏探针的输出引脚。`GraphFileFormat.buildFragment` 过滤当前层的两种调试节点和相连的线，保留所选封装内部的子图。 / `DEBUG_PROBE` forwards its input to the snapshot. Both rendering and hit testing omit its output pin. `GraphFileFormat.buildFragment` skips both debug node types and their wires at the exported level, preserving subgraphs inside selected encapsulations.

### EvalSnapshot
不可变 record：`(outputs, debugTimes, subOutputs, subDebugTimes, formulaSpreads, subFormulaSpreads)`。服务端→客户端广播。
/ Immutable record for server→client broadcast. Sub-graph (ENCAP) outputs and debug times merged since v1.2.4; `formulaSpreads`（刀5）携带 FORMULA 节点 spread 渲染态进度（0=空闲、0..1=repeat 进度、-1=while 不定），仅渲染进度条、无数值。/ `formulaSpreads` (knife 5) carries FORMULA spread render-state progress (0 = idle, 0..1 = repeat progress, -1 = indeterminate while) — render-only, no values.

服务端按接收顺序把封装内外的边界接线和拆线操作也回传给发起者，以免迟到的换源操作剪掉撤销时刚恢复的外线。并发接线遭拒时只重放相关口的定型线和目标引脚当前的来源。监听设置使用包含封装编号的长整型键，子图进度在快照末尾按需发送。客户端和服务端使用相同的网络版本 `create_schematic_compute_3`。 / The server echoes boundary edits in order on both sides of a box. After a conflict it replays only the affected constraints and current driver. Scoped monitor keys, child progress and timestamped speaker stops require matching network versions.

### GraphMigration / NbtVersions
- `NbtVersions.DATA_VERSION = 10`（`VERSION_KEY = "data_version"`）/ Data format version 10
- `GraphMigration.migrate(rawTag, registries)` 从存档版本逐级迁移至 V10。V0→V1 由 `NodeType.byOrdinalSafe` 把旧序号转换为字符串 ID。AR 面板的 `EditorSettingsGuideTab` 用 `legacyOrdinal()` 编码，按同一映射解码。两条路径都保留旧序号 99 的空位，声道拆分仍用 100。[节点指南](node-guide.md)按条目连续编号，声道拆分为第 99 项。 / `GraphMigration.migrate(rawTag, registries)` upgrades each save one version at a time to V10. V0→V1 uses `NodeType.byOrdinalSafe` to convert old ordinals to string IDs. The AR panel’s `EditorSettingsGuideTab` encodes with `legacyOrdinal()` and decodes with the same mapping. Both paths leave ordinal 99 vacant and keep Channel Split at 100. The [written guide](node-guide.md) numbers entries consecutively, with Channel Split at 99.
- **V3→V4（v1.2.4）**：为每条连线派生稳定 `fPinId`/`tPinId`（FORMULA=变量名、ENCAP=子节点 ID、BUS=频段名）；pinId 无法映射的连线丢弃 / Derive stable pinIds; drop unmappable connections
- **V4→V5（v1.2.5）**：ENCAPSULATION 子图递归迁移。（早期草稿曾盖章 AR HUD 锚定 `am`/`ay`/`ap`——该功能从未落地，已移除；未实现字段与渲染消费前不要加回）/ Recurse into ENCAPSULATION sub-graphs. (An earlier draft stamped AR-HUD anchors `am`/`ay`/`ap` — never landed, removed again; do not re-add without implementing the fields + renderer.)
- **V5→V6（v1.2.5.2）**：① ENCODER 清零从编辑区参数改为节点体 0 号输入——旧连线 `tPinId="0"` 显式钉死，清掉过期 `reset` 参数；② PID / PID_POWER 追加 `deadband` 参数（|err|≤deadband 时积分保持，不增长也不清除；默认 0.001）——旧节点补默认值，用户已设值不覆盖 / ① ENCODER reset moves to body input 0 — pin old `tPinId="0"` wires explicitly and drop the stale `reset` param; ② PID / PID_POWER gain a trailing `deadband` param (integral holds when |err| ≤ deadband — neither grows nor clears; default 0.001); legacy nodes get the default, user-set values survive
- **V6→V9** 依次补齐 `ANGLE_UNWRAP` 模式、`MUSIC` 播放参数和引脚类型段。V8→V9 仍识别旧 `audio_out` 的唯一输入，按旧引脚 ID 或明确的 0 号索引恢复 `audio:0`，并为上游 `BUS_IN` 或 `PRIVATE_IN` 回填音频类型。 / V6→V9 adds the `ANGLE_UNWRAP` mode, `MUSIC` playback controls and typed pin IDs. V8→V9 recognizes the sole input of the retired `audio_out` type. Its old pin ID or an explicit index of zero identifies `audio:0` and supplies the audio type for an upstream `BUS_IN` or `PRIVATE_IN`.
- 主图和封装子图中的旧 `audio_out` 都载入为占位节点，保留原始 NBT 和信号名 `sig`。`storedConnections()` 保留可解析的旧线，这些线不再传输音频。占位节点不求值、不发布音频，也不能新建。 / In root graphs and subgraphs, old `audio_out` nodes load as placeholders with their original NBT, including the signal name `sig`. Valid old wires remain inactive in `storedConnections()`. The retired nodes cannot be created and perform no evaluation or audio publishing.
- **V9→V10** 递归升级子图，在装载内线后推导封装引脚类型。旧直通保留浮点，仅有外线的口回灰并剪线。旧运动指令缺少所属封装时归主图。 / Upgrade child graphs and derive types from loaded internal wires. Float pass-throughs survive. Empty ports lose dangling outer wires. Old motion commands belong to the root.

### GraphFileFormat（2026-11-28 文件系统线 / the file-system line）
- 图文件格式纯函数面（无头可测）：新格式 `<方块类型>+<数据>.nbt`（压缩 NBT 包装 = `FormatVersion` + `SourceBlockType` 类型戳 + `Graph` = `NodeGraph.save` 产物——与存盘同一条 round-trip 面，`GraphMigration` 自动生效）；旧版封装导出件（已发布 1.2.x，单 GraphNode NBT）解析时归一化为单节点片段、免类型戳检；文件名三态解析（已知短类型前缀 / 未知前缀或无前缀 = 兼容件 / 数据段可含 `+`）
- `buildFragment`（导出片段：调试节点剔除 + 端点过滤，独立复制节点并保留图层和子节点编号）/ `insertFragment`（服务端落图：id 换发 + 锚点偏移 + 环校验，全有或全无）/ `validateFragmentAdmission`（与 `NodeAdmission.violation` 同判据：名单 ∪ 装载普查谓词 + 作用域 ENCAP_INPUT/OUTPUT + customNodeId 卫生）/ The graph file format's pure face (headless-testable): the new `<blocktype>+<data>.nbt` wrapper (FormatVersion + a SourceBlockType stamp + Graph = a NodeGraph.save product riding the same round-trip surface as world saves, so GraphMigration applies), legacy encapsulation exports normalized into one-node fragments exempt from the stamp, three-shape filename parsing; buildFragment (export fragment) / insertFragment (server landing, all-or-nothing) / validateFragmentAdmission (the NodeAdmission.violation criterion)

### SpatialIndex / ZOrder（v1.2.3 遮挡系统 / occlusion system）
- `ZOrder` — A/B/C 三层遮挡记录（网格→注释→连线→节点→覆盖层→工具提示）/ Occlusion record
- `SpatialIndex` — 网格空间哈希（`CELL_SIZE=256`），O(k) 命中过滤；也是**节点几何单一真相源**——`nwStatic`/`nhStatic`/`editHeight`（原 `EditPanel.calcRenderHeight` 的静态估计）住在这里，`EditState` 实测值（动态字段数、脚本文本框高）作参数传入，`EditPanel` 只做提取并委托，渲染与命中测试共享同一几何 / Grid spatial hash for O(k) hit filtering; also the **single geometry source for node size** — `nwStatic`/`nhStatic`/`editHeight` (the static estimate formerly in `EditPanel.calcRenderHeight`) live here with the `EditState`-measured values (dynamic field count, script-box height) passed in as parameters; `EditPanel` extracts and delegates, so rendering and hit-testing share one geometry

---

## 2. `blocks/` — 方块·宿主 Screen·图引擎 / Blocks, Host Screens & Graph Engine

> 编辑器家族现居 `client.editor/`（批 4，2026-10-30 迁入，见 §4 尾）；`EditSessionRegistry` 现居 `network/`（见 §3 尾）。/ The editor family now lives in `client/editor/` (batch 4, 2026-10-30 — see the end of §4) and `EditSessionRegistry` in `network/` (end of §3).

### SyncedGraphBlockEntity (抽象基类 / abstract base class)
GraphHost 引擎之上的**薄壳**（v1.2.5 阶段 1）：持有 `private final GraphHost host`，
托管字段与图逻辑全部住在引擎里，与组合线（Kinetic BE 直接持有 GraphHost）共用同一实现。
子类/外部一律经同名访问器桥与契约访问，不耦合引擎字段（`host` 为 private）。
A thin shell over the GraphHost engine (v1.2.5 phase 1): it holds a
`private final GraphHost host`; all hosted fields and graph logic live in the engine,
shared with the composition line (kinetic BEs hold a GraphHost directly). Subclasses
and outsiders go through same-name accessor bridges and the contract only — no engine
field coupling (`host` is private).

**托管字段（引擎 GraphHost 内）/ Hosted fields (inside the GraphHost engine)**：`graph`, `running`, `runtimeState`, `evaluator`, `lastEvaluatedGraph`, `lastGraphGeneration`, `needsFullSync`, `cachedEvalSnapshot`, `graphReady`, `rs`（RedstoneLinkHelper）, `lastBusHashMap`, `lastBusOutKeys`, `busRegistrationPending`, `lastFullSyncGameTime`, `pendingLocalOps`

**同名访问器桥（基类 protected）/ Same-name accessor bridges (base, protected)**：`graph()` / `setGraph(g)` / `runtimeState()` / `evaluator()` / `rs()` / `lastBusHashMap()` / `invalidateEvaluator()` —— 子类把旧的字段读写机械改写为这些方法（`graph.nodes` → `graph().nodes`）/ subclasses mechanically rewrite old field accesses to these (`graph.nodes` → `graph().nodes`)

**共享方法 / Shared Methods**：
- 以下方法在基类均为**一行委托**（唯一实现在 `GraphHost`，与组合线共用）：`ensureBusRegistered` / `registerBusChannels` / `cleanupBusChannels` / `unregisterBusChannels` / `graphChanged` / `recompileEvaluatorFull` / `recompileEvaluatorLight` / `onStopRunning` / `broadcastEvalSnapshot` / `flagFullSync` / `requestFullSync` / `flushPendingFullSync` / each base method is a **one-line delegate** (the single implementation lives in `GraphHost`, shared with the composition line)
- `ensureBusRegistered()` — 首次 tick 注册 BUS 频道 / Register BUS on first tick
- `recompileEvaluatorFull()` / `recompileEvaluatorLight()` — 两级求值器重建（老 `recompileEvaluator()` 已于 v1.2.5 阶段 0 删除，调用点全部迁 Full）/ Two-tier evaluator rebuild — the legacy `recompileEvaluator()` was removed in v1.2.5 phase 0 and every call site moved to Full
  - `recompileEvaluatorFull()` — 保留主图 + 子图全部运行时状态（含 `debugTime` 相位），剪除已删节点；Blueprint / ProgramComputer / Radar / Sensor / ControlSeat 使用 / preserves all main-graph and sub-graph runtime state (incl. the `debugTime` phase), pruning removed nodes
  - `recompileEvaluatorLight()` — 最小化重建：不 clear/restore 主图运行时状态（仅保留 `debugTime` 相位），仍做 diff 重注册；Monitor / SpeedProxy 使用 / minimal rebuild: never clears/restores the main-graph runtime maps (keeps only the `debugTime` phase), still diff-re-registers; used by Monitor / SpeedProxy
- `onLoad()` — 服务端 `graph.bumpGeneration()` 强制首 tick 全量重编译 / Bump generation to force first-tick full recompile
- `loadHostNBT()` — 世界加载 / 存档恢复读公共段（graph/running/runtime）；客户端回弹保护统一走 `isGraphReplaceBlocked` / World load / save restore reads the common section; client bounce-back via `isGraphReplaceBlocked`
- `applyCompileReset()` / `markDirtyAndSyncGraph()` — 编译语义（触发器当前态回归初始态，含子图）与保存落盘 + 全量同步（issue #17：`GraphSaveRequestPacket` 服务端钩子，不再整图覆盖） / Compile semantics (flip-flop current→initial, incl. sub-graphs) and save persist + full sync (server hook, no whole-graph overwrite)
- `broadcastEvalSnapshot()` — 广播 EvalSnapshot → ClientboundGraphEvalPacket
- `getUpdateTag()` — 网络同步（始终发送完整图）/ Network sync (full graph, unconditional)
- `flagFullSync()` — 触发完整图同步 / Trigger full graph sync
- `accept(BlockEntity)` — IMergeableBE 合并（Create contraption 放置/粘贴）；v1.2.5 阶段 1 由 7 个子类上提，类型段走 `acceptTypeSpecific(src)` 钩子 / IMergeableBE merge; hoisted from the seven subclasses in v1.2.5 phase 1, type fields via the `acceptTypeSpecific(src)` hook
  - 类型判定：**两类存在继承关系（任一方向 `isInstance`）** —— 必须放行基类 ↔ Sable 变体（`compat/*BlockEntitySable` 四个子类不覆写 accept），**不可用 `getClass()` 相等**（会静默丢图）/ the two classes must be in an inheritance relation either way: base ↔ Sable variant merges must pass; class equality would silently drop the graph
- `acceptTypeSpecific(src)` — 合并时复制类型特定字段的钩子，默认空实现；Monitor / Radar 覆写 / merge hook for type-specific fields; overridden by Monitor and Radar
- `loadAdditional()` / `saveAdditional()` — 公共段委托 `host.loadHostNBT` / `host.saveHostNBT`（v1.2.5 阶段 1），类型段由 `loadTypeSpecific` / `saveTypeSpecific` 钩子承载，公共段 → 类型段顺序与 NBT 键不变；客户端回弹保护在引擎内判定，统一走 `GraphHostOwner.isGraphReplaceBlocked(pendingLocalOps)`（与组合线共用一份）/ the common sections delegate to `host.loadHostNBT` / `host.saveHostNBT` (v1.2.5 phase 1) with type sections carried by the `loadTypeSpecific` / `saveTypeSpecific` hooks — section order and NBT keys unchanged; the client bounce-back decision lives in the engine via `GraphHostOwner.isGraphReplaceBlocked(pendingLocalOps)` (shared with the composition line)

**实现的接口 / Implemented interfaces**：`IMergeableBE`、`GraphBlockEntity`
（v1.2.5 阶段 2 起 `GraphBlockEntity` 是**唯一契约** —— 数据面 + 原 `GraphHostOwner`
的宿主绑定面已并入，`GraphHostOwner` 接口删除；`GraphHost` 引擎以契约为其构造参数，
SablePacketHelper / 屏幕 / 渲染器 / 包类只依赖契约，不 instanceof 具体类型。
`getLevel`/`getBlockPos`/`setChanged` 由 `BlockEntity` 直接满足，只需补
`asBlockEntity()` 与 `sendBlockUpdated()`）
/ Implements `IMergeableBE` and `GraphBlockEntity`. Since v1.2.5 phase 2
`GraphBlockEntity` is **the single contract** — data surface plus the host-binding
surface merged in from the former `GraphHostOwner` (interface deleted); the
`GraphHost` engine takes the contract as its constructor parameter, and
SablePacketHelper / screens / renderers / packets depend on the contract only.
`getLevel`/`getBlockPos`/`setChanged` come from `BlockEntity`, so only
`asBlockEntity()` and `sendBlockUpdated()` are new.

**阶段 3 清理（2026-08-29）/ Phase-3 cleanup**：三个子类 `loadGraphFromBytes` 覆写
（Blueprint / Radar 删除、Monitor 收缩为"解析一次 → 先取屏幕设置段 → 引擎路径"）统一走
引擎编辑器保存路径，顺带修复 Radar 缺 BUS 注销（SignalBus 泄漏）与 Blueprint/Radar 缺
子图状态清理两处分叉；Blueprint / ProgramComputer 的逐字 30 行 flipflop 差分广播孪生块
上提为引擎 `broadcastFlipflopDiff()`（基线随引擎）。引擎曾新增 `loadEditorTag(tag)`
（编辑器保存的 tag 级入口）——**已随 issue #17 整图保存退役**（连同 `loadGraphFromBytes`
链）；世界加载/存档恢复走 `loadHostNBT`，保存请求走 `GraphSaveRequestPacket` +
`applyCompileReset`/`markDirtyAndSyncGraph`。
`broadcastFlipflopDiff()` 保留 / Phase-3 cleanup hoisted flipflop diff broadcast;
`loadEditorTag` was retired with issue #17 along with the `loadGraphFromBytes` chain.

**过渡桥 @Deprecated / Transitional bridges @Deprecated**（v1.2.5 阶段 2 标注，阶段 3 随
子类薄壳化删除）：7 个同名访问器桥（`graph()` / `setGraph()` / `runtimeState()` /
`evaluator()` / `rs()` / `lastBusHashMap()` / `invalidateEvaluator()`）+ 10 个引擎逻辑
一行委托（`ensureBusRegistered` / BUS 生命周期 / `graphChanged` / `recompileEvaluatorFull/Light` /
`onStopRunning` / `broadcastEvalSnapshot` / `flushPendingFullSync`）。新子类代码数据读走契约、
时序操作收敛进引擎；契约覆写与 loadTypeSpecific/saveTypeSpecific/acceptTypeSpecific 类型钩子
**不是**过渡 API（钩子是最终架构）/ 17 transitional bridges deprecated in phase 2, deleted in
phase 3; contract overrides and the type hooks are the final architecture, not transitional.

**编辑回弹保护（三道护栏）/ Editor bounce-back protection (three guards)**

存档或服务端同步包替换本地图之前，由 `GraphHostOwner.isGraphReplaceBlocked(pendingLocalOps)`
统一判定 —— 继承线与组合线 `GraphHost` 共用同一份实现（v1.2.5 阶段 1 收敛；此前两处各写一份，
判定漂移会让两条线行为不一致）：

| # | 护栏 / Guard | 为什么需要 / Why |
| - | ---- | ---- |
| 1 | 未 ACK 的本地编辑 op：`pendingLocalOps > 0` 且编辑器已打开 | 本地有未落库的编辑，替换会回弹 / local edits not yet ACKed; a replacement bounces them |
| 2 | 像素编辑器打开 / pixel editor open | 绘画**不逐笔发 op**，`pendingLocalOps` 守不住；替换会孤儿化 `pixelEdit.node`，下次 saveGraph 把旧数据推回服务端（"拖拽后图像变透明"）/ painting sends no per-stroke op, so the op guard cannot cover it |
| 3 | 显示区元素拖拽中 / display drag in progress | 替换会孤儿化 `draggedDisplayNode`，元素冻结到松手才跳变（"拖拽不跟手、松手才同步"）/ orphans the node, freezing the element until release |

服务端永远返回 `false`（服务端是权威，必须接受 NBT）；加入者 `pendingLocalOps == 0`，
即使编辑器已打开也总是加载权威图 / the server is authoritative and always takes the NBT;
joiners have no pending ops and always load the authoritative graph.

### 9 个方块类 / 9 Block Types

| 类 / Class | 功能 / Function | 特殊能力 / Special Capability |
|----|------|---------|
| `BlueprintBlockEntity` | 蓝图计算机 / Blueprint Computer | 红石 I/O + BUS + 时序节点 / Redstone I/O + BUS + sequential |
| `MonitorBlockEntity` | 全息显示器 / Holographic Monitor | 3D 悬浮屏幕 + 像素编辑器 / 3D floating screen + pixel editor |
| `RadarBlockEntity` | 3D 全息雷达 / 3D Holographic Radar | 实体扫描 + Sable 兼容 / Entity scanning + Sable compat |
| `ControlSeatBlockEntity` | 控制座椅 / Control Seat | 58 键 + 手柄 + Sable 姿态 / 58 keys + gamepad + Sable pose |
| `SensorBlockEntity` | 姿态传感器 / Attitude Sensor | Sable 子世界姿态读取 / Sable sub-level pose reading |
| `SpeedProxyBlockEntity` | 转速代理 / Speed Proxy | Create SpeedController 直控 / Direct speed controller access |
| `ProgramComputerBlockEntity` | 编程计算机 / Program Computer | 时序逻辑专用 / Sequential logic only |
| `AmplifierComputerBlockEntity` | 功放电脑 / Amplifier Computer | `afterRecover()` 注入宿主坐标、游戏刻和曲目播放状态。按所属图和节点 ID 持久化播放状态，清理已删除曲目。通过 `BUS_OUT` 或 `PRIVATE_OUT` 发送音频。 / `afterRecover()` supplies the host position, game tick and music transports. The host persists playback state by graph and node ID, prunes deleted tracks and sends audio via `BUS_OUT` or `PRIVATE_OUT`. |
| `SpeakerBlockEntity` | 音响 / Speaker | 图由玩家搭建。`beforeInputs()` 注入坐标、游戏刻和 `SpeakerSink`。`play()` 应用音响增益并向追踪区块的玩家发送音符、范围和整形曲线。手动或红石静音会拦截音符，停止包仍可发送。 / Players build the graph. `beforeInputs()` supplies position, game tick and the `SpeakerSink`. `play()` applies speaker gain and sends notes, radius and shaping curves to players tracking the chunk. Manual and redstone mute block notes while allowing stop packets. |

### 动力组合线 BE / Kinetic composition-line BEs（v1.2.5+）

| 类 / Class | 基类 / Extends | 要点 / Notes |
|----|------|---------|
| `ProgrammableTransmissionBlockEntity` | `KineticBlockEntity` | `RotationPropagatorMixin` 调用 `getConveyedSpeed`。用 `getTheoreticalSpeed()` 检查动力源，避免过载时误拆下游。运行时 `afterEvalBroadcast()` 调用一次 `ScopedNode.first(host.graph, NodeType.TX_OUT)`，同时确定目标来源与 `proxyControlled`。按所属图和局部节点 ID 读取带符号的浮点输出，仅变速器目标取整、限幅。未接线也接管，目标为 0。停机或找不到节点时回到滚轮控制。仅代理标志或已应用目标改变时同步 `CscTxProxy` 和 `CscTxApplied`。 |
| `CncGearboxBlockEntity` | **`SplitShaftBlockEntity`**（v1.2.5.2 起） | 两端轴面恒在，放置和空闲时自动识别输入端。每拍保留执行指令的符号直到积分完成，按 `ENGAGED` 和 `REVERSED` 同步输出面传动比 0、1 或 −1。连续接合时仅换向才先断开下游、写状态、再接回。编码器、Flywheel 和原版渲染都读取已应用的方向。 |
| `KineticGaugeBlockEntity` | `KineticBlockEntity` | 仪表只读网络 |
| `TransmissionScrollValueBehaviour` | Create `KineticScrollValueBehaviour` | 滚轮行为的代理态变体：`acceptsValueSettings()` = 非代理（Create 在客户端输入 / 服务端收包 / 剪贴板读写**三处**真检查，堵住剪贴板回灌旁路）；`formatValue()` = 手动态滚轮值 / 代理态 `CscTxApplied` + 本地化后缀（`TransmissionScrollDisplay` 纯函数）；只读 BE 的 `isProxyControlled()`，不自行推导 |

/ Kinetic composition-line BEs. The CNC gearbox extends Create's `SplitShaftBlockEntity` so `RotationPropagator.getAxisModifier` calls its `getRotationSpeedModifier` (output face: 0 disengaged, -1 while a negative-travel ROTATE/MOVE executes = reverse, else 1) — shaft faces stay present for placement snap, isolation is the modifier. The gearbox retains the executing direction through the final tick. The encoder and both shaft renderers use the applied direction from `ENGAGED` and `REVERSED`. A sign change under continuous engagement detaches the downstream branch before the state update and reconnects it afterward. The transmission's orphaned-state pre-check must use `getTheoreticalSpeed()` (raw field), never `getSpeed()` (zeroed while overStressed). While the transmission graph runs, `afterEvalBroadcast()` calls `ScopedNode.first(host.graph, NodeType.TX_OUT)` once to determine both the target source and `proxyControlled`. It reads the signed float by graph owner and local ID. Only the transmission target is rounded and clamped. An unwired input retains control at zero. Stopping the graph or finding no controller restores wheel control. The block entity sends `CscTxProxy` and `CscTxApplied` when either changes. `TransmissionScrollValueBehaviour` uses the synced flag to gate input and display the applied target’s magnitude while under graph control.

### 9 个编辑界面 / The 9 Editor Screens（无 Menu 架构 / menu-less, v1.2.5）

自 v1.2.5 起，编辑界面全部继承 **`AbstractGraphScreen`**（`extends Screen implements GraphEditor.Host`；现居 `client.editor/` / now in `client.editor/`），不再使用 `AbstractContainerScreen`/`Menu` 体系。
/ Since v1.2.5 all editors extend `AbstractGraphScreen`; the container-screen/menu system is gone.

| Screen | BlockEntity | 打开方式 / Opened by |
|--------|-------------|----------------------|
| `BlueprintScreen` | `BlueprintBlockEntity` | `BlueprintBlock.useWithoutItem` → 客户端 `setScreen` / client-side setScreen |
| `SpeedProxyScreen` | `SpeedProxyBlockEntity` | 同上 / same |
| `ProgramComputerScreen` | `ProgramComputerBlockEntity` | 同上 / same |
| `SensorScreen` | `SensorBlockEntity` | 同上 / same |
| `ControlSeatScreen` | `ControlSeatBlockEntity` | Shift+右键 → `setScreen` / Shift+RMB |
| `MonitorScreen` | `MonitorBlockEntity` | 同上 / same |
| `RadarScreen` | `RadarBlockEntity` | Shift+右键 → `setScreen` / Shift+RMB |
| `AmplifierComputerScreen` | `AmplifierComputerBlockEntity` | 右键 → `setScreen`；双击 MUSIC 节点 → `NbsEditorScreen` / RMB → setScreen; double-click a MUSIC node → NbsEditorScreen |
| `SpeakerScreen` | `SpeakerBlockEntity` | 右键 → `setScreen`（运行开关 + 播放设置）/ RMB → setScreen (run toggle + playback settings) |

> **dist 边界 / dist boundary**：打开动作不能把客户端类的 `new` 指令写进公共 Block 代码——专用服务端校验公共类时会尝试加载 `Screen` 导致 `invalid dist DEDICATED_SERVER` 崩溃。每个 Block 的 `useWithoutItem` 调用私有 `@OnlyIn(Dist.CLIENT) openScreen(pos)` 助手，方法体由 `runtimedistcleaner` 在专用服务端剥离（`0f033a2`）。
> / The opener cannot inline `new XxxScreen(...)` in common block code — the dedicated server fails class verification with `invalid dist`. Each block calls a private `@OnlyIn(Dist.CLIENT) openScreen(pos)` helper whose body the runtime dist cleaner strips on the server.

**`AbstractGraphScreen` 基类职责 / Base class responsibilities**：
- `AbstractGraphScreen(Component title, BlockPos pos)` 持有 `blockPos` 和 `GraphEditor`。子类通过 `setNodeAllowance` 设置准入规则，编辑器用 `allowance.hostKey()` 取宿主名单，先过滤自定义节点再分组。进入子图时，`GraphEditor` 还会应用子图过滤条件。 / The screen owns `blockPos` and a `GraphEditor`. Subclasses call `setNodeAllowance` to set admission rules. The editor filters custom nodes through the roster for `allowance.hostKey()` before grouping. `GraphEditor` applies additional filters when entering a subgraph.
- `graph/NodeCategory` 为每个 `NodeType` 指定唯一的准入和求值分类。所有附属节点共用 `CUSTOM`。蓝图机允许该类，附属还须用 `CustomNodes.admitToHost` 将节点逐个加入 `CustomNodeRoster`。服务端也允许恢复装载时已存在的节点 ID。 / Each `NodeType` has one category for admission and evaluation. All addon nodes share `CUSTOM`. The blueprint computer accepts this category and requires individual enrolment via `CustomNodes.admitToHost`. The server also allows restoration of node IDs present at load time.
- `graph/NodeAllowance` + `graph/BlockNodeAllowances` — 方块准入 = **宿主键 hostKey（批 D）** + 分类白名单 + 类内黑名单；12 方块名单集中在此，hostKey 是 D5 名单制（服务端门与客户端菜单）的单一来源 / Per-block allowance = **hostKey (batch D)** + category allowlist + in-category exclusions; the twelve lists live here, and hostKey is the D5 roster's single source (server gate and client menu)
- `added()` 每次上屏加入一次会话。终端包装屏转发给内部图，窗口缩放只重跑 `init()`。独立 NBS 和像素编辑器保留原屏及其临时 ID 映射。 / Join once in `added()`, including inside terminal wrappers. Resizing only repeats `init()`. Standalone media editors keep the original screen and its ID mappings.
- `onClose()` 先提交字段、拖动和布局。若仍有编辑或复制组等待正式 ID，`GraphCloseWait` 保留会话至补发完成。5 秒后恢复输入，迟到回执仍补发，再次关闭才放弃。仅 `finishClose()` 复位计数、清理编辑器并退出会话。宿主失效直接收尾。 / Closing commits fields, drags and layout, then waits only for IDs required by unsent edits or copies. After five seconds input resumes and a second close discards unsent work. Invalidation skips the wait. Only final closure clears state and leaves.
- `render()` 契约：`renderBackground` → `renderGraphCanvas()` 钩子（默认 `editor.renderBg`，Monitor 切换为显示布局画布并画完整侧栏）→ `renderables` widget → tooltip 由编辑器自绘 / Canvas hook for per-screen overlays
- `sendOp()` 自增 `pendingLocalOps` 后发送 `GraphEditOpPacket` / pending-op guard on send
- `GraphEditReceipts` 按所属图、节点、操作和参数槽跟踪最新请求。可校正的 C→S 赋值用 `editVersion` 携带请求号。定点 `REJECT` 回显此号，用 `paramIndex` 标识原类型、`tempId` 标识参数槽，普通广播的 `editVersion` 仍由服务端分配。 / Track the latest request per graph scope, node, operation and slot. Correctable assignments and their private rejections carry the request ID in `editVersion`. In a correction, `paramIndex` holds the original operation type and `tempId` carries the slot. Broadcast versions remain server-assigned.
- 限流或预检拒绝时，`EditSessionRegistry.rejectUnapplied` 检查会话、区块与距离后才读取字段。`GraphEditCorrection` 只返回服务端当前值。文本总量超限不进入成功路径。客户端忽略过期校正，每个拒绝仍归还一次待确认计数。 / Early refusals check membership, chunk availability and reach before returning the current field. Text overflows never enter the success path. Stale corrections still release one pending operation.
- 普通节点图中，`TutorialController` 通过 `TutorialRegistry` 为画布节点或常驻库磁贴查找内置或附属课程。`GraphKeyRouter` 优先处理文本框和弹层。`TutorialHold` 将长按 W 绑定到目标和课程，切换磁贴即取消。教程在原屏幕内接管渲染和输入，协作回执继续生效，退出时消费对应的按键或鼠标释放事件。 / On standard graph screens, the controller asks `TutorialRegistry` for the built-in or addon lesson associated with a canvas node or pinned tile. Text and popups take priority. Holding W is bound to the target and lesson, so switching tiles cancels the hold. The tutorial handles drawing and input in place, keeps receipts active and consumes the matching release on exit.
- 前 16 门运算和比较课由 `MathTutorialScript` 统一生成 `NodeTutorial`，复用引脚、对白顺序和练习流程。`ArithmeticTutorials` 声明四则运算、模运算、次幂、次方根和比较路由，`UnaryTutorials` 声明绝对值与上下取整，`ComparisonTutorials` 声明五种比较。`TutorialGraphs` 允许附属用常量和这 16 种节点辅助演示，主讲节点仍限附属自有节点。 / The first 16 math and comparison lessons use `MathTutorialScript` to build `NodeTutorial` declarations with common wiring, dialogue and practice conventions. `ArithmeticTutorials` covers the four basic operations, Modulo, Power, Root and Comparison Router. `UnaryTutorials` covers Absolute Value, Ceil and Floor. `ComparisonTutorials` covers five comparisons. Addons may use Constant and these 16 nodes as helpers in lessons for their own nodes.
- `ControlTutorialScript` 把每个演示参数复用为练习目标。`ControlTutorials` 与 `SwitchTutorials` 分别声明第 20–23 项和第 24–27 项。原生数字框的草稿保存在 `TutorialPanelControls`，回车才写入临时节点。切到接线图时，`TutorialGraphs.preset` 只为本体主讲节点应用演示终值。`SPEED_CTRL` 入口检查当前图过滤器，接线校验、命中与高亮共用 `NodeRenderer.drawsOutputPins`。 / `ControlTutorialScript` turns each demonstrated setting into a practice goal for entries 20–23 in `ControlTutorials` and 24–27 in `SwitchTutorials`. Numeric drafts stay in `TutorialPanelControls` until Enter. Only built-in targets start wiring with the scripted final settings. Speed Control respects the active graph filter. Validation, hit testing and highlights share the renderer’s output visibility rule.
- `SignalTutorials` 为私有信号和总线的输入、输出各声明数值、向量和音频三段。仅内置脚本实例可使用配对节点。`TutorialSignalSetup` 和 `TutorialPanelView` 共用 `TutorialPanelStage` 的单节点镜头。命名演示只读，切段重建画布并延续对话。 / Each of the four signal lessons has number, vector and audio sections. Only built-in script instances can use these paired helpers. The read-only naming demo shares its single-node camera with the other panels. Each section gets a fresh canvas and retains the dialogue history.
- `NodeGraph.isolatedPreview()` 及其副本只在示例图内维护频道类型。接线、删线、引脚和线色都使用图内声明。总线以类型和频段名绑定稳定引脚 ID，命中和绘制共用 `EditAreaGeometry.bandPinX`。练习按预设接线判定，不向共享频道写入，也不求值或播放音频。 / Isolated preview graphs and their copies keep channel declarations local for wiring, deletion, pins and wire colors. Bus pin IDs include the type and band name. Rendering and hit testing share `EditAreaGeometry.bandPinX`. Exercises match scripted wiring without writing to shared channels, evaluating graphs or playing audio.
- `TimingTutorials` 声明 11 课，临时图预接常量 1 和上游 `LOOP`。连续积分器在第 3 拍清零，其余十课的上游循环在第 2、4 拍发出脉冲。每种接线对应八拍样本，`TutorialTiming` 使用课堂时钟，`TutorialTimingStrip` 负责时序表和逐拍操作。`TutorialCanvas` 为表格预留高度，切换读数时同步锁存器与 T 触发器的当前态。仅测试用保留跨拍状态的 `GraphEvaluator` 核对样本。 / The 11 timing lessons prewire a constant to an upstream Loop. The Integrator gets a reset pulse on tick 3. In the other ten lessons the Loop sends pulses on ticks 2 and 4. `TutorialTiming` plays eight scripted samples per wiring on the lesson clock. `TutorialTimingStrip` renders the table and handles seeking. The canvas reserves its height and follows the selected tick on latch and flip-flop controls. Only tests run the stateful evaluator to check samples.
- 第 38–55 项复用 `MathTutorialScript`。`UnaryTutorials` 可声明多个达标来源，`AngleTutorials` 为双输入和坐标练习声明读数。`EditAreaGeometry` 统一参数引脚和角度按钮的位置。向量转角度展示六个坐标引脚，只接受课程指定的 Bx 和 By，保留其他字段与原图。 / Entries 38–55 reuse `MathTutorialScript`. Unary lessons can accept alternative sources. `AngleTutorials` declares paired inputs and coordinate readouts. The editor and tutorials share parameter pin and angle button geometry. Direction shows six coordinates and only accepts Bx and By in this exercise.
- `SpatialTutorials` 用固定的示例宿主声明坐标偏移和姿态换算读数。世界坐标与向量转角度共用编辑区参数引脚的位置和命中规则。姿态换算固定前两根线，允许修改滚转。 / `SpatialTutorials` scripts world coordinates and pose outputs for a fixed example host. World Position and Direction share parameter pin geometry and hit testing. Pose Convert keeps pitch and yaw wired while the learner changes roll.
- `TutorialFormulaPanel` 在独立示例图上复用多行框和高亮。输入只更新本节点的 `cachedScript`、动态引脚和诊断。`FormulaTutorial` 按解析后的赋值、输入和输出声明检查答案。接线图创建和注册校验都先解析示范脚本，再按变量名绑定引脚。 / `TutorialFormulaPanel` reuses the multiline field and highlighter on a separate graph. Typing updates only the local script cache, pins and diagnostics. `FormulaTutorial` checks the parsed assignment, inputs and output declaration. Both validation and wiring parse the sample before indexing pins by name.
- `InputTutorials` 为控制座椅和姿态传感器的 12 门输入课按稳定输出引脚保存五拍样本。只有原始内置脚本允许带入信号探针。接线变化时，`TutorialCanvas` 更新临时探针的历史和末值，断开时清空读数。标题保留主讲节点，结果高亮与读数指向探针。`TutorialBindingPanel` 用屏幕模拟键设置临时参数，校验与绘制共用同一组按键。 / `InputTutorials` stores five samples per output pin for twelve Control Seat and Sensor lessons. Only the original scripts can include the probe. On wiring changes, `TutorialCanvas` shows or clears the isolated probe history and last sample. The title still names the source while results highlight the probe. `TutorialBindingPanel` changes local parameters using the same on-screen keys it validates.
- 第 68–72 项的 `TutorialProbeTable` 按探针输入所接的稳定输出引脚选择五拍对照数据和高亮行。世界视角按角度含义对应视角差的另一行。姿态和前方朝向共享俯仰采样。速度和加速度复用同一轴的对照表。表格与波形共用预设数据，连线时不改变节点位置。 / For entries 68–72, `TutorialProbeTable` selects the comparison and highlighted row by the stable source pin connected to the probe. World View matches the opposite pin order of View Angle. Attitude and Forward share pitch samples, and Velocity and Acceleration share a table for each axis. The table and probe use scripted data and keep pins in place during wiring.
- 第 73 项复用五拍对照表。只有内置分割脚本能同时放置发生器和探针。固定的发生器接到分割，玩家选择正部或负部。 / Entry 73 reuses the five-tick table. Only the built-in Split script can place both a generator and a probe. A fixed wire feeds Split, and the learner chooses an output.
- 第 74–78 项的 `DisplayTutorials` 限于显示器图。`TutorialDisplayPanel` 将输入框和练习色板绑定到临时节点，图像和俯仰梯沿用 `TutorialPanelView`。`TutorialMonitorPreview` 独立生成示例像素，按稳定引脚接收预设常量并复用 HUD 的俯仰投影。手调与接线切换、接线变化时更新小屏输入。无需宿主快照或客户端求值器。 / Entries 74–78 use `DisplayTutorials` on Monitor graphs. `TutorialDisplayPanel` binds text and practice colors to a temporary node. Images and the ladder use `TutorialPanelView`. `TutorialMonitorPreview` generates its own pixels and uses the HUD pitch projection. Stable pins select scripted constants on stage and wiring changes, with no host snapshot or client evaluation.
- 第 79–81 项由 `EncapTutorials` 声明，入口遵循当前图的节点过滤器。`TutorialEncapSetup` 展示独立子图，父图引脚用类型和子节点 ID 定位。脚本以未接线的 `empty:0` 标识子图端口，实际连线的类型段随内线变化。练习复用 [`NodeGraph` 的封装定型规则](encapsulation-io-pin-types.md#玩家如何接线)。`TutorialEncapLink` 展示临时父图中连接探针的线。直接换源走原子替换，先拆再接时不自动恢复外线。 / `EncapTutorials` defines entries 79–81 and respects the active graph filter. `TutorialEncapSetup` shows an isolated subgraph. Parent pins use the type and child node ID. Scripts address child ports by their unwired ID `empty:0`. The actual wire IDs change type as connections change. Practice uses `NodeGraph` for type inference. `TutorialEncapLink` shows the probe wire in the isolated parent. An atomic swap preserves compatible wires. Reconnecting a source after a cut leaves the outside wire disconnected.
- [第 82 项目标输出](node-tutorial-design.md#目标输出)限定在雷达图。`InputTutorials.registerTargetOutput` 为 `float:0` 到 `float:4` 预设五拍样本。`TutorialProbeTable` 高亮接到探针的行，只有距离引脚 `float:4` 能通过。示例不读取现场扫描或锁定列表。 / [Entry 82, Target Output](node-tutorial-design.md#目标输出), is available in Radar graphs. `InputTutorials.registerTargetOutput` supplies five scripted samples for each pin from `float:0` through `float:4`. `TutorialProbeTable` highlights the connected row. Only Distance (`float:4`) passes. The lesson reads no live scans or locks.
- [第 83 项目标转速](node-tutorial-design.md#目标转速)由 `SwitchTutorials.TX_OUT` 声明。`TutorialController` 检查变速器图的准入条件，`TutorialPanelControls` 处理正反转按钮。接线图用预设读数对照右侧引脚的浮点转速和变速器的整数目标。服务端原有的取整与限幅逻辑提取为包内静态方法 `ProgrammableTransmissionBlockEntity.graphTargetRpm`，行为不变。 / `SwitchTutorials.TX_OUT` defines [entry 83, Target Speed](node-tutorial-design.md#目标转速). `TutorialController` checks transmission graph admission and `TutorialPanelControls` handles the direction toggle. Scripted readouts compare floating-point RPM at the output pin with the integer transmission target. The package-private static method `ProgrammableTransmissionBlockEntity.graphTargetRpm` preserves the server’s existing rounding and clamping rules.
- [第 84–88 项数控齿轮箱](node-tutorial-design.md#数控齿轮箱)的画布和常驻库入口共用当前图的准入条件。`TimingTutorials` 为移动、转动和等待预排八拍触发与完成信号，完成脉冲在指令结束后的下一拍出现。`TutorialPanelControls` 将米数或角度绑定到第一个参数，第二个参数只用作正反转按钮。`GearboxTutorials` 声明离合和编码器两课。`float:0` 在离合课定位到编辑区「接合」行，在编码器课定位到节点体「复位」输入。三路读数来自同一组预设样本，课程不访问真实齿轮箱。 / [CNC Gearbox entries 84–88](node-tutorial-design.md#数控齿轮箱) use the same graph filter for canvas nodes and library tiles. `TimingTutorials` scripts eight ticks of trigger and done signals for Move, Rotate and Wait. Each done pulse appears one tick after completion. `TutorialPanelControls` binds distance or angle to the first parameter and reserves the second for the direction toggle. `GearboxTutorials` defines Clutch and Encoder. Input `float:0` targets the Engaged row in the Clutch panel and the reset pin on the Encoder body. All three readings come from the same scripted sample. The lessons never access the live gearbox.
- [第 89、90 项信号发生器与信号探针](node-tutorial-design.md#信号发生器与信号探针)由 `InputTutorials.registerDebugSignals` 共用一组五拍三角波样本。`TutorialPanelControls` 将两行模式按钮下的速度、幅值映射到前两个数字框。`InputTutorials.probeInput` 区分辅助探针和主讲探针，`mirrorProbe` 与 `TutorialProbeTable` 依据同一个输入所接的来源选择波形和高亮行。两路末值同为 2，判题使用完整接线。 / [Entries 89 and 90](node-tutorial-design.md#信号发生器与信号探针) share five triangle wave samples in `InputTutorials.registerDebugSignals`. `TutorialPanelControls` maps Speed and Amp below two mode rows to the first two numeric fields. `InputTutorials.probeInput` identifies the probe input whether the probe is the helper or the lesson target. `mirrorProbe` and `TutorialProbeTable` use the same source pin to select the trace and highlighted row. Both traces end at 2, so practice checks the wiring.
- [第 91、92 项继电器 A 与继电器 B](node-tutorial-design.md#继电器-a-与继电器-b)由 `SwitchTutorials.relay` 声明。`TutorialController` 对画布与常驻库应用当前图的准入条件。`TutorialLesson` 保护 A、B 两条预接线，按完整接线匹配触点（`float:2`）的五种状态。相同读数可以对应不同反馈。 / `SwitchTutorials.relay` defines [entries 91 and 92](node-tutorial-design.md#继电器-a-与继电器-b). `TutorialController` applies the active graph’s filter to both the canvas and pinned library. `TutorialLesson` protects the two initial wires to A and B and matches the full wiring against five states of Contact (`float:2`). Identical readings can lead to different feedback.
- [第 93 项注释](node-tutorial-design.md#注释)由 `CommentTutorial` 声明。`TutorialCommentPanel` 在隔离的临时图中编辑一个无引脚的 `COMMENT`，收起多行框时检查非空行数，松开右下角时检查宽度和高度。课堂不求值，也不向服务端发送编辑操作。 / `CommentTutorial` defines [entry 93, Comment](node-tutorial-design.md#注释). `TutorialCommentPanel` edits a single pinless `COMMENT` in an isolated graph. It counts nonblank lines when editing ends and checks both dimensions when the player releases the resize handle. The lesson never evaluates the graph or sends edits to the server.
- [第 94、95 项应力状态与转速](node-tutorial-design.md#应力状态与转速)由 `InputTutorials.registerKineticReadings` 预设五拍读数。`TutorialProbeTable` 按接入探针的输出引脚高亮对应行。应力课以容量为参照，目标是剩余（`float:3`）。转速课复用占比行，目标是转速（`float:0`）。实际图的 `MotionEval` 通过 `KineticNetworkView` 读取宿主的应力、容量和带符号的 `getSpeed()`，课堂不访问现场网络。 / `InputTutorials.registerKineticReadings` scripts five ticks for [entries 94 and 95](node-tutorial-design.md#应力状态与转速). `TutorialProbeTable` highlights the output wired to the probe. Stress Status pairs the four outputs with capacity and asks for “left” (`float:3`). Speed reuses the ratio row and asks for “rpm” (`float:0`). Live graphs use `MotionEval` and `KineticNetworkView` to read stress, capacity and signed `getSpeed()` from the host. The lessons never access the live network.
- [第 96 项曲目](node-tutorial-design.md#曲目)由 `InputTutorials.registerMusic` 预设五拍非循环读数。教程与普通编辑器共用 `EditAreaGeometry` 的分段按钮位置。`TutorialPanelControls` 将首行左侧映射到 `level=1`，保留 `fromHead=0`。`TutorialProbeTable` 首行显示播放输入，后四行按接入的数值引脚高亮。只有把「完成」（`float:4`）接到探针才通过。`TutorialLesson` 对 `audio:0` 误接单独提示。全程静音，客户端不调用 `AudioEval`。 / `InputTutorials.registerMusic` scripts five ticks of non-looping playback for [entry 96, Music](node-tutorial-design.md#曲目). The lesson and editor share button positions through `EditAreaGeometry`. `TutorialPanelControls` maps the top left button to `level=1` and keeps `fromHead=0`. Below the play input, `TutorialProbeTable` highlights the connected numeric output. Only “done” (`float:4`) passes. `TutorialLesson` gives a specific hint for `audio:0`. The lesson stays silent and never runs `AudioEval`.
- [第 97 项功放](node-tutorial-design.md#功放)由 `AmplifierTutorial` 在临时图中预设 `drive` 频道的 `sound` 音频频段和三点力度曲线。课堂按接线显示预设算式，不读取实际频道或播放声音。先把 `BUS_IN` 的 `audio:sound` 接到功放的 `audio:0`，再把常量 2 接到 `float:1`。`GraphEditor` 与 `WireGeometry` 共用 `EditAreaGeometry.paramPinY`，增益引脚的命中位置和连线端点都计入曲线区的 84 像素高度。教程也在图表下方接线。实际图中，`AudioEval` 将曲线结果写入音符的 `instanceVolume`，把本级增益限制在 0 到 4 后乘入 `AudioRef.gain`。 / For [entry 97, Amplifier](node-tutorial-design.md#功放), `AmplifierTutorial` sets up the `sound` band on channel `drive` and a three-point dynamics curve in an isolated graph. The lesson matches wiring to preset equations without accessing live channels or playing audio. Players connect `audio:sound` on Bus Input to `audio:0` on Amplifier, then wire a constant of 2 to `float:1`. `GraphEditor` and `WireGeometry` use `EditAreaGeometry.paramPinY` to place the Gain drop target and wire endpoint below the 84-pixel chart. The lesson uses the same position. In live graphs, `AudioEval` writes the mapped level to each note’s `instanceVolume` and multiplies `AudioRef.gain` by this stage’s gain clamped to 0–4.
- [第 98 项波形整形](node-tutorial-design.md#波形整形)由 `WaveShaperTutorial` 定义。`TutorialWaveShaperPanel` 在临时图中从恒等曲线开始，只在手调目标附近吸附控制点。接线阶段单独载入经过 `(0, 0)`、`(0.5, 1.5)`、`(1, 1)` 的曲线，把示例频道 `drive` 的 `audio:sound` 接到 `WSHAPE` 的 `audio:0` 即可查看预设采样值。课堂不播放音频。普通编辑器的输入和输出都标为「音频」，两端的引脚 ID 各自保留 `audio:0`。实际图中，`AudioEval` 跳过恒等曲线，按顺序将其余曲线追加到 `AudioRef.waveCurves`。客户端按浮点控制点生成查找表，`AudioMixer` 通过插值求出幅度并保留采样的正负号。 / `WaveShaperTutorial` defines [entry 98, Wave Shaper](node-tutorial-design.md#波形整形). `TutorialWaveShaperPanel` starts with the identity curve in a temporary graph. Control points snap only near the practice targets. The wiring stage loads a separate curve through `(0, 0)`, `(0.5, 1.5)` and `(1, 1)`. Wiring `audio:sound` on the example channel `drive` to `audio:0` on `WSHAPE` reveals preset sample values without playing audio. The standard editor labels both pins “audio” and keeps the ID `audio:0` for each direction. In live graphs, `AudioEval` skips identity curves and appends the others to `AudioRef.waveCurves` in order. The client builds a lookup table from the floating-point coordinates. `AudioMixer` interpolates the magnitude and preserves the sample’s sign.
- [第 99 项声道拆分](node-tutorial-design.md#声道拆分)由 `ChannelSplitTutorial` 定义。普通编辑器和教程共用 `EditAreaGeometry.layoutButton`。手调从立体声开始，`TutorialPanelView` 预留八路高度，切换布局时保持按钮位置。校验和绘制接线图时，先应用 5.1 再收集稳定引脚 ID。预接的 `audio:sound` 保持锁定，六个场景按连到默认直通 `WSHAPE` 的声道显示预设权重，只有 `audio:c` 通过。 / [Channel Split](node-tutorial-design.md#声道拆分) shares button geometry with the editor. Its panel starts in stereo and reserves room for eight outputs to keep the buttons in place. Validation and wiring apply 5.1 before indexing pin IDs. The fixed audio feed and six scripted routes to the identity Wave Shaper keep the lesson silent. Only `audio:c` completes the exercise.
- [第 100 项播放](node-tutorial-design.md#播放)由 `SpeakerPlayTutorial` 定义。音频课入口统一检查宿主过滤器，只有音响允许 `SPEAKER_PLAY`。示例按接到 `audio:0` 的频段显示音符数，`audio:sound` 为 2，`audio:left` 为 1，`float:rpm` 无法接入。临时图不调用求值器或音响。测试在副本上用 `SpeakerSink` 记录先停后播的调用顺序。 / [Speaker Play](node-tutorial-design.md#播放) checks the host filter like all audio lessons. Only speakers admit it. The isolated lesson shows two notes for `audio:sound` or one for `audio:left` and rejects `float:rpm`. Only tests evaluate copies of the graph, using a recording `SpeakerSink` to verify that stop precedes play.
- [常量与红石输入输出](node-tutorial-design.md#常量与红石输入输出)由 `BasicTutorials` 定义常量覆盖、发送强度和配频目标，`InputTutorials` 提供接收端的五拍记录。`TutorialGraphs.visibleInputs` 只在常量课主讲节点开放「值」。两门红石课通过 `TutorialFrequencyPanel` 向独立示例图复制物品，不访问玩家背包或红石链接网络。 / [Constant and Redstone](node-tutorial-design.md#常量与红石输入输出) use `BasicTutorials` for overrides, transmitted strengths and frequency goals. `InputTutorials` supplies five sample ticks. Only the target constant exposes Value. Both redstone lessons copy items into isolated previews without accessing the inventory or link network.
- [向量十课](node-tutorial-design.md#向量节点)用 `VectorTutorials` 提供示例向量与接线读数，拆分课复用 `InputTutorials` 的五拍探针。`ControlTutorialScript` 按固定引脚的声明类型生成稳定 ID，缩放课分别使用 `vec3:0` 和 `float:1`。接线按完整端点组合判定，缺线时点积即使为 0 也不能过关。 / The [vector lessons](node-tutorial-design.md#向量节点) use scripted examples from `VectorTutorials` and the five-tick probe from `InputTutorials` for Split. `ControlTutorialScript` builds stable IDs from declared pin types. Scale takes `vec3:0` and `float:1`. Matching both endpoints prevents a missing wire from passing the zero dot product exercise.
- [第 101 项与门](node-tutorial-design.md#与门)复用 `ControlTutorialScript`。每个输入可留空、接 0.5 或接 1，`SwitchTutorials.AND` 按九种接法提供读数和反馈。A、B 的显示名称来自 `NodeType.inputLabel`，连线仍按 `float:0` 和 `float:1` 匹配。 / [AND Gate](node-tutorial-design.md#与门) uses `ControlTutorialScript` for all nine combinations of unwired, 0.5 and 1. The labels A and B come from `NodeType.inputLabel`. Wires keep their IDs `float:0` and `float:1`.
- 教程与编辑器共用 `GraphEditor.drainGestureZoom`。教程打开时，原生捏合只作用于左侧临时画布。退出时丢弃最后一帧之后积累的手势，防止改变原图视角。/ Both views drain native pinch events through `GraphEditor.drainGestureZoom`. While the tutorial is open, only its private canvas can zoom. Closing it discards gestures queued since the last frame to preserve the original camera.
- 教程中断线时，`TutorialReconnect` 在客户端内存中保留各层相机、选中节点标识和侧栏导航。普通 `GraphJoinPacket` 将本次加载的设备实例 UUID 附在仅发给加入者的原有整图包上。该标识不落盘。即使主图代际相同，`GraphHost` 仍在通过本地编辑保护后装入加入快照。服务器、玩家、维度、坐标与设备实例均匹配时，新编辑器才在最新图上恢复视图一次。/ On a tutorial disconnect, `TutorialReconnect` keeps only cameras, selection references and sidebar navigation in client memory. The ordinary join reply carries a transient device instance UUID in the joining player's existing snapshot. After local edit guards pass, `GraphHost` loads this snapshot even when the root generation matches. The new editor restores the view once on a match across server, player, dimension, block position and device instance.
- 附属的 `NodeTutorial.Panel` 在接线前演示主讲节点的手调控件。`TutorialGraphs` 和 `TutorialPanelControls` 共用控件表与量化逻辑。`TutorialPanelView` 只在独立的无接线图中写示例参数，通过 `NodeRenderer` 与 `SpectatorEditState` 绘制真实编辑区。松手时由 `Goal.accepts` 判定，切换到接线课后丢弃手调结果。 / Optional addon panels share control lookup and quantization between registration and playback. The isolated, unwired node uses the standard renderer and a detached edit state. Goals are checked on release. Wiring starts with fresh defaults.
- [节点教程](node-tutorial-design.md)的 `TutorialCanvas` 和待机演示 `GraphIdleDemo` 各有独立的 `NodeGraph`。两者共用 `NodeRenderer` 的连线和节点绘制流程，通过 `NodeEditStateFactory.createIdlePreview` 展开只读参数框。教程按稳定引脚 ID 同步示例连线，拖线和命中共用 `WireGeometry` 锚点。`TutorialLesson` 按接线判题，算式采用课程预排数值。练习不发送工程操作、不写撤销历史、不构造客户端求值器。`TutorialDragon` 绘制[构建时导出的角色资源](../gradle/tutorial-dragon.gradle)。/ The tutorial and the idle demo each own a private graph. Both use the editor’s wire and node passes and its read-only parameter previews. Tutorial wires use stable pin IDs, with shared anchors for dragging and hit testing. Practice checks wiring and displays scripted values without edit packets, undo entries or local evaluation. The portrait uses build-time exports of the separately licensed assets.
- `TutorialLesson` 用 `TutorialMotion` 和递增的事件序号区分台词与操作，同一句提示再次触发时也能唤醒角色。`TutorialPortrait` 优先响应拖线和最新事件，单次反馈结束后回到倾听。对白和演示结束后才计时进入待机。回看时 `TutorialOverlay` 暂停课堂时钟。/ The lesson pairs a motion with a cue number so repeated feedback can wake the portrait without duplicating text. Dragging and the latest cue take priority. One-shot reactions return to listening. Idle time starts after speech and demonstration finish. History pauses the lesson clock.
- 每个近景独立保存局部姿态。`TutorialDragonModel` 在换段后的 6 帧内从上一帧混合位移和四元数旋转，缺失轨道平滑归位。`TutorialGaze` 与 `TutorialCanvas` 共用线头和引脚位置，在合成矩阵时依次为虹膜、头、颈叠加不同速度的追视，不写回混合缓存。登场和指南重播不共享近景状态。/ Each portrait owns its last local pose. The model blends translations and quaternion rotations over six frames, easing missing tracks to rest. Gaze uses the canvas wire tip and pin anchors. Eyes, head and neck track at different speeds during matrix composition without feeding back into the blend. Entrance and guide replays share no portrait state.
- `TutorialSpeech` 按本地化台词生成字形显示时间和开合关键帧。近景与登场各自持有一条时间轴。基础动画混合之后、合成骨骼矩阵之前，口型只覆盖 `Mandible` 的局部旋转。/ `TutorialSpeech` schedules grapheme reveals and jaw keys from localized lines. Portrait and entrance clocks are independent. Speech overrides only the local mandible rotation after base blending and before hierarchy composition.
- [v31 控制骨架](starry-night-control-rig.md)与教程的动作调度分离。`StarryNightControls` 保存实例级手调和面捕输入。`StarryNightRig` 在基础动画混合后按部位编辑局部姿势副本，受控的视线和下喙按权重接替追视及对白。`StarryNightStance` 分别解算左右后腿。`StarryNightSampler` 复用同一套 SN1 数据和骨架，支持在游戏外按绝对时间采样。/ The v31 rig is independent of lesson scheduling. Per-instance controls edit copies of blended local poses. Head, eye and beak control weights govern overrides of tracking and speech. The stance solver plants each hind foot independently. The standalone sampler uses the same SN1 model and rig for direct seeks outside the game.
- [v32 独立动作编辑器](../tools/starry-night-editor/README.md)单独编译，Swing 事件线程持有一个 `StarryNightSampler`。视口与缩略图共享烘焙几何、贴图和 v31 求解结果。`PoseSession` 管理单个姿势的撤销与重做，`PoseLibrary` 在项目资源目录读写 JSON。编辑器和姿势库均不进入模组 JAR。/ The separately built desktop editor samples the v31 rig on the Swing event thread. The viewport and thumbnails share baked geometry, the texture and the sampler. PoseSession manages per-document undo and redo. PoseLibrary stores JSON in the project art directory. The mod JAR excludes the tool and pose library.
- [v33 时间轴](../tools/starry-night-editor/src/TimelinePanel.java)将播放头与文档历史分开。`MotionSequence` 保存按时间排序的姿势副本和出段曲线，`MotionSession` 管理编辑与撤销，`MotionLibrary` 在项目的 `motions` 目录保存动作。`StarryNightSampler.sampleBetween` 在父子合成前混合两端的局部姿势，并沿原稿轨迹重采样左右翼。游戏不读取动作库。/ The v33 timeline separates navigation from undo history. MotionSequence stores snapshots with outgoing easing, MotionSession owns edits and MotionLibrary stores documents under `motions`. The offline sampler blends local poses before hierarchy composition and resamples each wing along the original paths. The game does not read these files.
- [v34 分部位时序](starry-night-control-rig.md#分部位时序)仅在独立编辑器中生效。`PartTiming` 将段内时间映射为九组部位各自的进度。`TimedPose` 对每个不同的补间权重调用一次 `StarryNightSampler.sampleBetween`，在跨组处移除采样时的父骨变换，再接到重新合成的父骨上。每侧翼的整棵子树沿原稿轨迹展收。/ In the desktop editor, PartTiming maps segment time to progress for nine groups. TimedPose calls the existing sampler once per distinct blend weight. At group boundaries it removes the sampled parent transform and applies the recomposed parent transform. Each wing follows its authored path as a single subtree.
- [v35 直播面捕](starry-night-control-rig.md#直播面捕)仅用于 macOS 独立编辑器的本机预览。用户手动开启后，[FaceCapture](../tools/starry-night-editor/native/FaceCapture.swift) 用 AVFoundation 采集、Vision 分析，仅向 `CameraFeed` 发送状态和测量值。`LiveSession` 在 Swing 事件线程读取最新样本，经 `FaceMapper` 驱动 10 条头脸通道。`LivePresets` 独立控制翼尾。离开直播页即停止采集并清除校准。 / The v35 Live tab is a local preview in the macOS editor. On explicit request, FaceCapture uses AVFoundation and Vision and sends only status and measurements to CameraFeed. On the Swing event thread, LiveSession passes the latest sample through FaceMapper to drive ten head and face channels. LivePresets controls the wings and tail independently. Leaving the tab stops capture and clears calibration.
- [安卓 USB](../tools/starry-night-editor/src/AndroidFeed.java)通过 `UsbBridge` 将手机回环端口 17351 转到 Mac 临时回环端口。`UsbPage` 验证主机、来源与本次连接标记，限制帧大小和并发。手机自行授权后，[前摄页面](../tools/starry-night-editor/phone/index.html)逐帧发送 JPEG。`FaceCapture --jpeg` 复用 Vision 和原有表情映射。关闭时核对设备和端口对，仅移除本次转发。 / Android USB maps phone port 17351 to an ephemeral Mac loopback port. UsbPage checks the host, origin and session, limiting frame size and concurrency. After an explicit tap the phone sends one JPEG at a time to the existing Vision pipeline. Cleanup checks the USB transport and port pair before removing the mapping.
- [手机跟随测试](../tools/starry-night-editor/src/FollowCheck.java)在 USB 收帧线程按提示分组统计，独立的 `FaceMapper` 固定采用镜像和 100% 灵敏度。每次校准的正脸均值只交给当前连接一次，界面保留最近一轮汇总直到离开直播页。手机只送最新一帧，Mac 通过 204 响应头返回跟踪状态。 / The guided USB check aggregates each prompt with a dedicated mapper at mirrored 100% gain. The live session consumes each neutral reference once and drops the report on leaving Live. The phone sends the newest frame, and a 204 response header carries tracking status.
- 教程以外的输入先经 `GraphIdleSession`，再调用 `handle*` 钩子（默认委托 `GraphEditor`）。唤醒操作的拖动、释放、字符与重复事件不能落入宿主控件。/ Outside a tutorial, input passes through the idle session before the host hooks. Follow-up drag, release, text and repeat events from a wake gesture stay out of host controls.
- 节点图无输入两分钟后，`render()` 改画独立的 `GraphIdleShowcase`，不走背景、画布和控件路径，不改图或编辑视角，也不改变协作 tick。显示布局模式不触发。 / After two minutes without input in node-graph mode, `render()` draws the independent `GraphIdleShowcase` instead of the background, canvas, and widgets, leaving graph data, editor camera, and collaboration ticks alone. Display layout mode is excluded.
- 待机切换绑定在模组自有键位表 `EditorKeys`（动作 `IDLE_TOGGLE`，出厂未绑，编辑器设置键位页录入，出厂/绑定冲突沿用同域前缀歧义校验），由节点图屏幕在宿主输入处理前单步匹配（键步修饰包含语义、鼠标步比按钮）；按住产生的重复事件不会反复切换。引擎四环（纯键/混合域的命中与前缀）与 PAN 同款排除该动作。 / The idle toggle binds in the mod's own key table `EditorKeys` (action `IDLE_TOGGLE`, unbound by default, bound on the settings keys tab with the same-domain prefix-ambiguity clash checks); the node-graph screen matches it single-step ahead of host input (modifier-containment for key steps, button comparison for mouse steps), and repeats never re-toggle. All four engine loops (key/mixed match and prefix) exclude the action like PAN.
- `GraphIdleDemo` 用独立、无宿主的示例图复用 `NodeRenderer` 绘制节点与连线，并用 `NodeEditStateFactory` 的只读字段展开当前展示节点；`GraphIdleShowcase` 仅在演示绘制期间设置透视投影，绘制字幕前恢复 GUI 投影。 / `GraphIdleDemo` draws a separate, hostless graph through `NodeRenderer`, expanding the featured node with read-only fields from `NodeEditStateFactory`; `GraphIdleShowcase` scopes the perspective projection to the demo pass and restores the GUI projection before drawing captions.
- 演示图幕镜头分三段：特写巡礼（关键帧俯身到每个被介绍的节点）、跟拍窗（第 6 拍：`Shot.at` 分支进 `follow()`，目标逐帧取 `GraphIdleDemo.pulseAt` 的图空间脉冲位置——与画面脉冲同源 WireGeometry 原语，周期边界的双精度余数误舍由相位吸附兜住）、其余时间走关键帧插值；探针节点按其实际宽体（240）单独排布在 `PROBE_X`，两条连线各留 28 图像素（测试布局钉封口）。 / The demo-graph camera has three movements: the close-up tour (keyframes lean into each captioned node), the follow window (beat 6: `Shot.at` branches into `follow()`, whose target reads the pulse's graph-space position frame by frame from `GraphIdleDemo.pulseAt` — the same WireGeometry primitives as the drawn pulse, with a phase snap absorbing the double-remainder mis-round at the period boundary), and keyframe interpolation elsewhere; the probe node sits at its own `PROBE_X` per its real 240-wide body, keeping 28 graph pixels on both wires (a layout pin guards this).
- 调色板幕五等分为巡览窗（`GraphIdlePalette.tourWindow`，边界取整带 1e-9 容差）：窗内镜头向 `ColorPickerWidget.previewControlRect` 给出的控件俯身（窗缘归零保跨窗连续），金色描边高亮画在同一张透视画布里随面板一起倾斜，字幕逐一命名参数。 / The palette scene splits into fifths as tour windows (`GraphIdlePalette.tourWindow` with a 1e-9 floor slack): inside each window the camera leans toward the rect from `ColorPickerWidget.previewControlRect` (zero at window edges keeps windows continuous), a breathing gold outline drawn on the same perspective canvas tilts with the panel, and captions name each parameter.
- 幕间转场在交叉淡入淡出期间给整幅画布加同向横移（visibility=1 零偏移，跟拍窗不受影响）；唤醒改为「压黑 0.25s（罩下演示继续走）→ 揭黑 0.3s（罩下已是编辑器）」的纯视觉淡出：输入语义不变、时刻表不被淡出期输入重启、淡出中 toggle 不重进演示（过期按时刻判断而非渲染帧）；perf 统计开启时待机画面右下角画 FPS 角标。 / Scene handoffs slide the whole canvas one way during the cross-fade (zero at visibility 1, follow window untouched); waking dips to black for 0.25s (the showcase keeps playing beneath) and reveals the editor over 0.3s — purely visual, input semantics untouched, the schedule unrestartable by inputs during the fade, and a mid-fade toggle never re-enters (expiry judged from the clock, not render frames); with perf stats on, an FPS badge sits in the idle view's bottom-right.

**不再存在的部分 / Removed**：7 个 `XxxMenu` 类、`SchematicCompute.MENUS` DeferredRegister（7 个 MenuType 注册项）、`ClientSetup.registerScreens`、`SyncedGraphBlockEntity implements MenuProvider` 及 7 个 BE 的 `getDisplayName`/`createMenu`。
/ The 7 menu classes, MENUS registry, registerScreens, MenuProvider and per-BE getDisplayName/createMenu are all deleted.

**终端虚拟路径 / Terminal path**：`PortableTerminalScreen.openBlockUI()` 直接 `new XxxScreen(editingPos)` 并包进 `TerminalWrapper`，不再构造虚拟 Menu。
/ The portable terminal constructs the screens directly from editingPos, no virtual menus.


---

## 3. `network/` — 网络包与 BUS 总线 / Network & BUS

### 网络包分类 / Packet Catalog

**注册中枢 / Registration hub** — `AllPackets` 注册 24 个 C→S 和 23 个 S→C 包，其中 AR 面板每个方向各 4 个。 / `AllPackets` registers 24 serverbound and 23 clientbound packets, including four AR panel packets in each direction.

| 方向 / Dir | 包 / Packet | 用途 / Purpose |
|------|-----|------|
| C→S | `GraphEditOpPacket` | 编辑操作（含安全校验）/ Edit with validation |
| C→S | `GraphJoinPacket` / `GraphLeavePacket` | 加入/离开编辑会话 / Join/leave edit session |
| C→S | `GraphPresencePacket` | 光标/选区位置 / Cursor/selection position |
| C→S | `GraphSaveRequestPacket` | 保存/编译请求（服务端在权威图上执行编译复位 + 环检测 + 落盘；**不再**上传整图 — issue #17）/ Save/compile request (server runs compile reset + cycle check + persist on its own graph; **no** whole-graph upload — issue #17) |
| C→S | `BlueprintTogglePacket` | 启动/停止执行 / Start/stop execution |
| C→S | `BusBandUploadPacket` | BUS 频段上传 / BUS band upload |
| C→S | `BlobDataPacket` | 分片大数据上传（≤30KB/片）/ Chunked bulk data upload |
| C→S | `ControlSeatInputPacket` | 座椅输入 / Seat input |
| C→S | `RadarSettingsPacket` / `RadarLockPacket` | 雷达扫描/锁定配置（显示字段已拆出）/ Radar scan & lock settings (visual fields split out) |
| C→S | `RadarVisualSettingsPacket` | 雷达显示增量（只带改动字段，mask 位）/ Radar visual delta (changed fields only, mask bits) |
| C→S | `MonitorSettingsPacket` | 屏幕参数 / Monitor screen params |
| C→S | `SpeakerSettingsPacket` | 音响播放设置（gain/radius/mute 等，reach 校验）/ Speaker playback settings with reach validation |
| C→S | `ScanSablePacket` | 便携终端扫描请求 / Portable terminal scan request |
| S→C | `GraphEditOpSyncPacket` | 远程编辑操作同步 / Remote edit sync |
| S→C | `GraphEditAckPacket` | ADD_NODE_REQUEST 回执 / Server ID allocation ack |
| S→C | `GraphPresenceSyncPacket` | 远程光标同步 / Remote cursor sync |
| S→C | `ClientboundGraphEvalPacket` | 求值结果快照 / Eval result snapshot |
| S→C | `BusBandSyncPacket` | BUS 频段同步 / BUS band sync |
| S→C | `RadarVisualSyncPacket` | 雷达显示增量回显（编辑会话 + 跟踪客户端）/ Radar visual delta echo (editors + tracking clients) |
| S→C | `RuntimeStateSyncPacket` | 时序组件状态同步（含子图 flipflop）/ Sequential state sync (incl. sub-graph flipflop) |
| S→C | `BlobDataSyncPacket` | Blob 数据转发 / Blob data relay |
| S→C | `MonitorRedstoneSyncPacket` | Monitor 红石输入同步 / Monitor redstone input sync |
| S→C | `NoteEventPacket` | 音符带音响下发刻与原始延迟。客户端按这两项计算起音刻，另用迟到量校正本地播放帧。 / Each note uses its dispatch tick and original delay for onset. Late arrival adjusts local placement only. |
| S→C | `MusicStopPacket` | 音响位置与服务端停止刻。取消同一音响尚未混出样本、且在停止刻或以后才到期的旧声部。跳转时先停后发。 / Speaker position and server stop tick. Drop unrendered old voices due at or after the cut. A seek sends the stop before the new notes. |
| S→C | `ScanSableResponsePacket` | 终端按世界坐标绘图、按结构坐标编辑。附属宿主用 `host:<方块翻译键>` 和服务端自定义名复用两个字符串字段，客户端翻译类型名。 / The terminal plots world positions and edits at plot addresses. For bound addons the two strings carry `host:<translation key>` and the custom name for client-side localization. |
| C→S | `BudgetSetPacket` | 公式预算调整请求（K6；服务端裁定 OP、钳 0.5–20、写当前世界 SERVER 配置并广播）/ Formula-budget adjust request (K6; the server rules on OP, clamps 0.5–20, writes this world's SERVER config and broadcasts) |
| S→C | `BudgetSyncPacket` | 公式预算权威值 + 该玩家调整权限（登录同步 + 运行期广播；落点 `BudgetClientState`）/ Authoritative formula budget + the player's can-adjust ruling (login sync + runtime broadcast; lands in `BudgetClientState`) |
| S→C | `OpenSettingsPacket` | `/cscsettings` 的空载荷——所有玩家均可使用（无需 OP），无编辑器上下文打开设置的首个 tab「界面颜色」，关闭后回到游戏 / Empty payload for `/cscsettings`: any player can run it without OP; it opens Settings on the first tab (Colors) without an editor parent, and closing returns to the game |
| C→S | `ArPanelSummonPacket` / `ArPanelMovePacket` | 召唤或找回面板。服务端校验抓取、位姿更新和放置。取消时仅从持有者的原位姿快照恢复。 / Summon or recall panels. The server validates grabs, pose updates and drops. Cancellation restores only the holder’s server-side snapshot. |
| S→C | `ArPanelOpenPacket` / `ArPanelPoseSyncPacket` | AR 图面板召唤开屏与权威完整位姿同步（含滚转四元数；`StartTracking` 补发支持后来者/重进世界；批 3）/ AR panel open reply and authoritative full-pose sync (roll included; sent on `StartTracking` for late joiners / reload; batch 3) |
| C→S | `ArPanelJoinPacket` / `ArPanelLeavePacket` | 核对图坐标、面板 ID、UUID 与开屏序号。只有当前操作者显式请求收回且复核通过时，才在退会后移除该面板。限流退会只释放会话。 / Bind an opening to the host position, panel ID, UUID and session number. Only an explicit, revalidated request from the current operator removes that panel after leaving. Throttled leaves only release the session. |
| S→C | `ArPanelGraphPacket` / `ArPanelStatePacket` | 直发分片快照或失效通知。运行开关和频道冲突按需单发。 / Send a chunked snapshot or invalidate the view. Running and channel conflict flags travel as deltas. |
| C→S | `ArPanelDevicePacket` | 校验当前开屏、16 格距离与原设备实例，只允许雷达、显示器和功放设置。 / Validate the active opening, 16-block range and original device instance before applying radar, monitor or amplifier settings. |
| S→C | `ArPanelDeviceSyncPacket` | 将变更的设置组与预览朝向发给面板编辑者。 / Send changed settings groups and preview facing to the panel editor. |

**辅助类型 / Helper types**：`BlobPacketHandler`（Blob 收发）、`BlobType`（IMAGE_PIXELS/ITEMSTACK_NBT/RAW_BYTES/SONG_BYTES）、`ChannelEntry`（CHANNELS 值类型，含 refCount）、`ChannelOwner`（`BlockPos+nodeId` 所有者标识）、`AudioBands`（音频频段表，见下）、`SongSync`（曲目上传编排：NBS 字节分片 + `SET_SONG` 引用 op，分片先转发其他编辑者再广播 op）

**安全校验 / Security** — `GraphEditOpPacket`、`BlobDataPacket` 和 `ArPanelMovePacket` 均校验距离与编辑会话成员资格。
/ Graph edits, blob uploads and AR panel moves require both proximity and an active editor session.
- `ArPanelMoveRules` 在服务端检查拖动所有权和落点。`ArPanelOpRelay` 将图操作转给追踪面板的旁观者，排除已收到会话广播的编辑者。 / The server checks drag ownership and drop positions. Observers receive incremental edits once, excluding editors already served by the session.
- `ArPanelSessions` 按维度与图坐标维护追踪者。普通编辑须靠近设备，远程编辑须打开同图的具体面板且距离 ≤16 格。服务端只用已加载的设备，卸载即撤权，重载后恢复旁观。 / The server tracks viewers per dimension and graph position. Remote edits require an open, matching panel within 16 blocks. Host unload revokes editing without forcing chunks. Reload restores spectator access.
- `ArPanelEntity` 在服务端逐块面板检查图绑定。坐标无效，或已加载的区块内连续 100 tick 没有图宿主时，服务端回收面板。设备恢复或区块卸载会清零计时，计时不写入存档。 / The server removes a panel after 100 consecutive ticks with an invalid address or a confirmed missing host in a loaded chunk. Host recovery and chunk unload reset the timer. The timer is never persisted.
- `ArPanelSessions` 按面板互斥，图编辑会话仍允许多人协作。`ArPanelBroadcast` 按面板和当前开屏核验订阅、限制流量。 / One operator per panel, with graph collaboration intact. `ArPanelBroadcast` validates the opening, viewer tracking and traffic budgets.
- `ArPanelGraphSnapshot` 仅在追踪、加入或整图变化时发送。`ArPanelLiveSync` 将实时增量送达设备和面板的追踪者，每人一份。 / Send graph snapshots on tracking, join and full replacements. Live updates reach each device or panel watcher once.
- `ControlSeatInputPacket` / `RadarLockPacket` — 仅距离检查 / distance only
- `ScanSablePacket` — 无距离/成员校验 / no validation before scan
- `GraphJoinPacket` — 距离 + 目标为 GraphBlockEntity / distance + block-type check
- `GraphPresencePacket` / `GraphLeavePacket` — 无成员校验（Presence 转发给会话编辑者）/ no membership check

### SignalBus
全局静态 BUS 注册表 / Global static BUS registry (`ConcurrentHashMap`).

- `SIGNALS` — PRIVATE_IN/OUT 信号 / Private signals (`name → float`)
- `CHANNELS` — BUS_OUT 频道 / BUS output channels (`name → ChannelEntry`)
- `BAND_REGISTRY` — 频段定义 / Band definitions (`name → List<String>`)
- `PRIVATE_OWNERS` — 私有频道占用（BUS 同款占用检测）/ Private channel occupancy (BUS-parity) (`name → ChannelOwner`)
- `PRIVATE_TYPES` / `PRIVATE_TYPE_STAMPS` — 私有频道**声明载荷类型** + 版本戳（变化才自增，宿主据此推送 `PrivateChannelTypePacket`）/ Private channel declared payload type + version stamp (bumps on change; hosts push the sync packet on change)

**核心方法 / Core Methods**：
- `registerChannel(name, map, owner)` — 首次注册创建（refCount=1）；**同 owner 重注册不递增 refCount**，仅更新 map 引用并保留原计数；不同 owner 返回 false / First registration creates; same-owner re-registration preserves ref-count; different owner → conflict (false)
- `updateChannel(name, map, owner)` — 更新 map 引用不改变 refCount / Update map ref without touching refCount
- `unregisterChannel(name, owner)` — refCount--，归零时移除 + clearBus / Decrement ref; remove + clearBus at zero
- `registerPrivateChannel(name, owner)` / `unregisterPrivateChannel(name, owner)` — 私有频道占用（BUS 同款：首个注册者获胜，同名不同 owner 拒注册；owner 校验释放，值/占用/定义一起撤，竞争者随后接管）/ Private occupancy (BUS discipline: first registrant wins; owner-checked release takes value+occupancy+definition together, contenders take over)
- `setPrivateType(name, type)` / `privateType(name)` / `privateTypeStamp(name)` — 私有频道声明类型（发布方**声明制**；变化才自增版本，宿主据此推送同步）/ Private channel declared type (publisher-declared; version bumps only on change, hosts push on change)
- `registerBands(name, bands)` / `getBands(name)` / `clearBus(name)`
- `PORT` — `graph.SignalBusPort` 适配器：信号 get/put 与频道活动映射委托给静态表，供 graph 依赖下沉后注入求值器 / adapter for `graph.SignalBusPort`: delegates signal get/put and the live channel map to the statics for injection into the evaluator

### AudioBands
服务端的音频频段表跨维度共享，求值器通过 `AudioBandsPort` 的以下接口访问。`HostChannelCensus` 为声明了音频的总线和私有引脚记录读写关系，供全局拓扑排序使用。
/ The server shares its audio band table across dimensions. The evaluator accesses it through the following `AudioBandsPort` methods. `HostChannelCensus` records reads and writes on audio-typed bus and private pins for global topological ordering.

- `String bandKey(String channel, String band)` 用空字符分隔总线频道名和频段名，得到 `channel\0band`。私有信号直接使用 `signalName`。 / Bus keys join the channel and band names with a null character, producing `channel\0band`. Private signals use `signalName` directly.
- `boolean publish(String bandKey, AudioRef ref, long gameTick, String owner)` 写入当前刻的音频引用和时间戳。不同发布者在本刻或上一刻占用同一键时，后到的写入被拒绝，冲突期间读取静音。冲突证据过期后恢复。 / The publisher writes an audio reference and a tick stamp. If another owner has published to the same key this tick or last, the new write is rejected. Reads return silence until the conflict expires.
- `AudioRef get(String consumer, String bandKey, long nowTick)` 只接受本刻和上一刻的数据。同一消费者对同一键不会重复接收同一批音符。已读过有效数据的消费者在发布过期时收到一次停止标志，撤销排队中的音符。 / Reads accept the current or previous tick. Each consumer receives a batch at most once per key. When a previously fresh publication expires, the consumer receives a single stop marker to cancel queued notes.
- `EvalContext.consumerKey(node)` 为读写两端生成身份，包含宿主坐标、所属图和节点 ID。 / Both publishers and readers use `EvalContext.consumerKey(node)`, which combines the host position, graph scope and local node ID.

### BusChannelHelper
BUS 频道生命周期管理器 / BUS channel lifecycle manager.

- `registerChannels()` — 注册所有 BUS_OUT / 私有发布节点（PRIVATE_OUT），设置 busConflict，同步 bands / Register all publishers (BUS_OUT + PRIVATE_OUT), set conflict flag, sync bands
- `unregisterChannels()` — 注销所有 BUS_OUT / 私有发布节点（owner 校验释放私有频道）/ Unregister all publishers (owner-checked release for private channels)
- `reRegisterChannels()` — 差异式重注册（只注销移除的，保留现有的）/ Diff-based: unregister removed only
- `recoverConflictedChannels()` — 原 owner 消失时接管频道（BUS 与私有同款：存活判定 + 40t/200t 超时回收）/ Take over when the original owner is gone (BUS and private alike: liveness + 40t/200t timeout reclamation)
- `syncBandsFromServer()` — 服务端推送频段到客户端图：走 `NodeGraph.reconcileBands` 唯一规则——**改名**（同长度双射换名）重绑 pinId 保线，重排保线，仅断开实际删除的频段 / Push bands via the single `NodeGraph.reconcileBands` rule — renames (same-length bijective) rebind pinIds and keep wires, reorders keep wires, only actually-removed bands disconnect
- `syncIfBandsChanged()` — tick 级频段变更检测 / Per-tick band change detection
- `cleanupClientBands(graph, pos, level)` — 卸载/销毁前清空 BUS_OUT 频段同步 + PRIVATE_OUT / Clear client bands before unload
- `syncDeletedBusNames(oldGraph, newGraph, pos, level)` — 旧图有而新图无的 BUS_OUT 名发空同步 / Sync deleted bus names
- `resolveBusInBands(graph, self, name)` — BUS_IN 频段的**服务端唯一解析点**（issue #11）：同图非冲突 BUS_OUT → 全局频段注册表 → 空；冲突的 BUS_OUT 绝不当来源（issue #14）/ The **single** server-side resolution point for a BUS_IN's bands: same-graph non-conflicted BUS_OUT → global band registry → empty; a conflicted BUS_OUT is never a source
- `mergeLocalBusConflicts(graph)` — 客户端唯一的冲突推断（issue #12）：只由同表同图重名**抬高** `busConflict`（BUS 与私有分表，跨表同名不算冲突），绝不下调服务端同步来的权威值 / The only client-side conflict inference: raised only by same-table same-graph duplicates (the tables are isolated — cross-table names never collide) — never lowers the server-synced flag
- `convergeBusInBands(graph)` — 服务端不变量（issue #15）：把本图每个 BUS_IN 的频段列表收敛到频道定义，返回变化了的频道 → 列表，由调用方经 `BusBandSyncPacket`（节点数据通道）下发；列表对齐走 `NodeGraph.reconcileBands` 唯一规则（改名重绑保线、增删按名剪除）；解析为空**且** CHANNELS 无该名字条目（无已加载发布方）时**跳过**——缺席不是定义，照常收敛会把瞬时缺席当成空定义剪光输入连线 / Server-side invariant: converge every BUS_IN's band list to the channel definition, returning changed channels for the caller to ship over `BusBandSyncPacket`; alignment goes through the single `NodeGraph.reconcileBands` rule (renames rebind and keep wires, additions/removals prune by name); a channel that resolves empty **and** has no CHANNELS entry (no loaded publisher) is **skipped** — absence is not a definition, and converging on it would prune every input wire of a transiently absent publisher

> **v1.2.4.1 行为要点 / Behavior note**：`loadGraphFromBytes` **跳过** `cleanupBusChannels`（避免向客户端广播空频段、永久删除连线），并**跳过立即重编译**——通过 `graph.bumpGeneration()` + `lastGraphGeneration = -1` 推迟到下一 tick 重编译时恢复频段。
> / loadGraphFromBytes skips bus cleanup and immediate recompile; next-tick recompile restores correct bands.

### SablePacketHelper
Sable 子层级兼容工具 / Sable sub-level compat utilities.

- `findSubLevel(overworld, pos)` — 查找包含 pos 的子层级 / Find sub-level containing pos
- `scanDevices(overworld, playerPos, range)` — 扫描 Sable 结构上的可编程方块；每条带世界坐标，经 Sable 位姿库 `toWorld` 换算（含旋转中心与缩放），距离过滤与落点同源 / Scan for graph blocks on Sable structures; every entry carries its world position through the Sable pose library (`toWorld`, rotation point and scale included) — the range test and the terminal plane's marker share that one computation
- `isWithinReachableRange(sp, pos, maxDistSq)` — 按设备世界坐标检查距离 / Check reach in world coordinates
- `hostWorldCenter(level, pos, out)` — 将设备中心从 Sable 局部坐标转换到世界坐标，供面板拖动时校验落点距离。 / Convert the host center to world coordinates to validate panel drag distances.

### BlobRegistry
分片数据重组器。接收 `BlobDataPacket` 分片（≤30KB/片），重组后供 `GraphOp.blobRefId` 引用。30 秒超时，每 20 tick 清理一次。
/ Chunked data reassembler. 30 KB/chunk, 30s timeout, cleaned every 20 ticks.

### EditSessionRegistry（批 4 迁入 `network/` / moved to `network/` in batch 4）
多人编辑会话注册表 / Multiplayer edit session registry. **回引 blocks 已解环（2026-10-31）**：经 `graph.EditSessionTarget` 窄口（图访问/applyCurrentState/requestFullSync/setChanged/**准入门应答**——P2-7：宿主名单 `nodeAllowance()` + 装载普查 `loadTimeNodeTypes()`；批 D 增第四问 `loadTimeCustomIds()`——装载时 CUSTOM 节点的 cid 普查，撤销面字符串化；建点前过 `graph.NodeAdmission`）与 `CoalescedFullSync` 窄口（Monitor 限流全量同步）消费，`markDirty` 形参收窄直调 `setChanged()` / reverse edge broken: consumed through the EditSessionTarget / CoalescedFullSync narrow ports with the markDirty param narrowed.

**三个 Map / Three Maps**：
- `editors` — `GlobalPos → Set<UUID>` 活跃编辑者 / Active editors
- `editVersions` — `GlobalPos → Long` 单调自增版本号 / Monotonically increasing version
- `opLogs` — `GlobalPos → Deque<GraphOp>` 操作日志（最多 200 条 / max 200 entries）

**核心方法 / Core Methods**：
- `join(level, pos, uuid)` — 加入会话 / Join session
- `leave(level, pos, uuid)` — 离开会话 / Leave session
- `applyOp(level, pos, op, player)` — 验证 + 执行 + 广播 + ACK / Validate + execute + broadcast + ack
- `editTarget` 为编辑和导入核实封装父节点。可编辑宿主默认开放一层封装，空名单或显式排除时禁用。`NodeAdmission.allowedInSubGraph` 令边界口仅用于子图，频道、红石与封装体仅用于主图。 / Edits and imports validate the parent. Editable hosts get one level by default unless excluded. Ports belong to children. Channels, redstone and boxes belong to the root.
- `applyGraphImport(level, pos, player, gbe, ownerNodeId, anchor, blobId)` — 图文件导入落地（追加式片段：blob 取回 → 严格同型 → 准入 → 全有或全无落图 → 落盘 + 全量同步；不进 op 流/opLogs）+ 纯核 `applyGraphImportBytes` 无头可测 / graph-file import landing (an additive fragment: blob retrieval → strict same-type → admission → all-or-nothing insertion → persist + full sync; not op-flow/opLogs) with the headless-testable pure core `applyGraphImportBytes`

---

## 4. `client/` — 客户端渲染 / Client Rendering

| 类 / Class | 功能 / Function |
|----|------|
| `ClientSetup.java` | 客户端初始化 / Client init |
| `ArPanelClientState` / `ArGraphScreen` / `ArPanelDrag` / `ArPanelCarry` | 右键已占用的面板时继续旁观。其他右键申请合并去重，收到匹配的图快照后开屏。头栏右端「收回」沿用关屏提交流程，其余区域按准星定位，支持行走、调距、相对旋转和撤销。 / Keep watching occupied panels. Coalesce repeated clicks and open only after a matching graph snapshot arrives. Dismiss at the right of the header commits edits through normal close. The rest of the header starts crosshair placement with movement, distance, rotation and cancellation controls. |
| `ArPanelGraph` / `ArPanelCamera` | 同一世界内同图面板共享图副本，客户端无需加载设备区块。视角按面板实体独立保留，与全屏编辑器的临时视角隔离。 / Within a world, panels for the same graph share a copy even if the device chunk is unloaded on the client. Each panel keeps its own camera, separate from the full-screen editor’s temporary view. |
| `ArGraphScreen` / `ArPanelStreams` / `ArPanelSpectatorView` | 本次开屏的图和视角可按任意顺序到达。两者到齐即恢复视角，允许绘制编辑器和接收编辑输入。等待时保留同一面板的只读图，丢弃上一位操作者的草稿。等待视角时显示同步提示。旁观者已有视角但设备不可用时保留未加载提示。 / The graph and camera for the current opening can arrive in either order. As soon as both arrive, restore the camera and enable editor rendering and input. While waiting, keep the panel’s read-only graph and discard the previous operator’s drafts. Show the sync message until the camera arrives. Viewers with a camera but no graph retain the device unavailable message. |
| `ArPanelDevices` / `MonitorDisplayTools` | 每次开屏独立接收设备设置。全屏与 AR 共用显示布局工具，图层操作走图编辑协议。 / Each opening gets its own settings. Full-screen and AR editors share layout tools and the graph protocol for layer edits. |
| `ArPanelCursor` | 操作者在窗口坐标系中以点击位置为原点，将箭头等比缩至 12 个界面像素高。旁观者在适配后的面板画布上按原高 14 个界面像素绘制同一贴图。只有操作者临时隐藏系统指针，抓取时交还鼠标。 / Operators scale the arrow about its tip to a height of 12 GUI pixels in window coordinates. Spectators draw the same sprite at its original height of 14 GUI pixels on the fitted canvas. Only the operator hides the system cursor and releases it before carrying the panel. |
| `ArPanelMedia` / `ArGraphScreen` | 同一节点双击后，把投影输入与画布交给 NBS 或像素编辑器，保留面板会话、回执和视角。写回前核对作用域与节点实例。 / On a double-click, the panel routes projected input and drawing to the NBS or pixel editor while retaining its session, acknowledgments and camera. Writes check scope and node identity. |
| `ArGraphScreen` / `EditorSettingsScreen.Preview` | AR 设置借用原面板的画布和输入，保留图会话。`GRAPH` 详情只携带 `settings` 当前页。旁观者按面板创建只读控件，配色预览仅在这一次绘制中使用操作者的主题。 / AR settings reuse the panel canvas and input while keeping the graph session open. The `GRAPH` payload carries only the active `settings` page. Each panel has detached viewer controls. The operator’s palette is scoped to the color preview draw call. |
| `SpectatorEditState` | 旁观刷新时读取展开状态和字段值，复用未变化的只读控件，避免触发 BUS 回写。 / Each spectator refresh reconciles expansion and field values, reusing unchanged read-only controls without writing to the bus. |
| `ArGraphScreen.paintEditorToSurface` | 离屏渲染驱动运镜、采样与报告。关闭或取消时恢复原图和视角。 / The offscreen pass drives benchmark scenes, sampling and reports. Closing or cancelling restores the graph and camera. |
| `ArPanelStreams` / `ArPanelViewState` | 有观众时发布界面状态，移动光标、调整视角和心跳只引用详情版本。退订或交接时丢弃草稿。 / Publish UI state on demand. Cursor, camera and heartbeat updates reuse a revision. Discard drafts on unsubscribe or handoff. |
| `ArPanelIdleView` / `GraphIdleSession` / `GraphIdleShowcase` | 待机时按相对进度重绘内置演示。新详情校准播放时钟，光标包沿用原计时。两端共用唤醒渐变，演示镜头独立于图视角。 / Redraw the built-in showcase from elapsed time. New details synchronize playback while cursor updates leave its clock running. Both views share the wake fade and keep the demo camera separate from the graph. |
| `ArPanelViewPacket` / `ArPanelPresentation` | 持续转发时每秒最多 24 次，每次详情最多 28 KiB。新观众补齐完整状态。2.5 秒无更新回到实时图。 / Relay up to 24 updates per second on average with up to 28 KiB of details each. New viewers receive complete state. Fall back to the live graph after 2.5 seconds of silence. |
| `ArGraphPresentation` / `ArPanelMediaView` / `ArPanelBenchmarkView` | 旁观端根据图副本、可见字段、音符和当前作品帧进行只读重绘。设备布局和测试场景使用本地画布，不传屏幕像素。 / Redraw read-only views from the local graph, visible fields, notes and current artwork. Layout and benchmark views use the local canvas. No screen pixels are transmitted. |
| `ArPanelCadence` / `ArPanelMotion` | 在面板渲染后采样，游戏逻辑更新提供后备。旁观端用一个采样周期平滑光标、视角和拖动，离散操作立即呈现。 / Sample after panel rendering with a tick fallback. Spectators interpolate cursor, camera and drags over one sample period and apply discrete changes immediately. |
| `ArPanelFrame` | 所有入镜面板参与绘制和拾取。只给编辑板和最近的旁观板分配图纹理，超出上限的面板保留空屏、头栏和边框。 / Draw and pick all visible panels. Allocate textures to the editor first, then the nearest spectators. Extra panels keep their blank screen, header and border. |
| `ArPanelContentSurface` / `ArPanelSpectatorView` | 共用离屏目标，独立纹理按需回收。编辑和活动旁观画布逐帧重绘，旁观端在两次收包之间按本地帧率插值。空闲图按 10 FPS 刷新，位姿逐帧跟随。 / One shared render target feeds separate textures. Refresh the editor and all poses every frame. Spectators interpolate between packets and redraw active panels every local frame. Idle panels refresh at 10 FPS. |
| `ArPanelDepth` / `ArPanelHit` | 保存世界深度用于逐像素遮挡，保留 HUD 深度。指针按方块视觉形状检测遮挡。直接右键和隔玻璃右键都按准星与画面或头栏的最近交点选板。 / A copy of scene depth clips the panel without changing HUD depth. Picking checks block visual shapes. Direct clicks and clicks through glass select the nearest screen or header under the crosshair. |
| `ArPanelRenderer` / `ArPanelBasis` / `ArPanelViewMath` | HUD 绘制与点击共用面板坐标系。裁剪和鼠标映射使用 GUI 逻辑尺寸。观看和占用消息按面板在本机绘制，共享世界深度，独立于内容纹理和旁观数据。 / HUD drawing and picking share one panel basis. Clipping and pointer mapping use logical GUI dimensions. Local viewing and occupancy notices use world depth and stay separate from content textures and shared state. |
| `ArPanelPoseTracker` / `ArPanelSmoother` | 抓取时逐帧预测，放置后最多等 500 ms 确认。结构跟随直接使用帧间插值，世界坐标修正单独平滑。 / Predict locally while carrying and wait up to 500 ms for placement confirmation. Interpolate structure motion directly and smooth world-space corrections separately. |
| `ControlSeatInputHandler.java` | 座椅 GLFW 原始输入；原始→归一化摇杆缩放常量（JOYSTICK_SCALE/ABS_SCALE）随快照类型住 `graph.SeatInputState`（预备者与消费者的契约） / Raw GLFW input bypassing MC keybindings; the raw→normalized stick scaling constants (JOYSTICK_SCALE/ABS_SCALE) live on the snapshot type `graph.SeatInputState` — the preparer↔consumer contract |
| `CreativeTabLayout.java` | 按实际物品分组，跳过空分区，在各组前对齐到新行并留出 9 格横幅。 / Groups actual stacks and reserves one full row before each populated section. |
| `CreativeTabBanner.java` | 菜单各自记录首行，绘制 9×5 可见窗口内的横幅。悬停播放，切页、关闭或滚走即停。 / Each menu tracks its first visible row. Banners play on hover within the nine-by-five viewport and pause on exit. |
| `FormulaCompletion.java` | FORMULA 编辑器自动补全候选构建 / Autocomplete candidate builder |
| `FormulaSuggestPopup.java` | 自动补全浮层（光标附近，z 层 C=5.5）/ Suggestion dropdown overlay |
| `GeometryConstants.java` | 统一布局常量 / Unified layout constants |
| `MultiLineEditBox.java` | 多行文本编辑 / Multi-line text editing |
| `PortableTerminalScreen.java` | 便携终端界面：扫描与设备列表（本地 + Sable，带世界坐标 `worldPos`）、搜索框与筛选缓存、设备界面路由与编辑包装层；平面区域委托 `TerminalPlaneView`（实现其 `Host`） / Portable terminal screen: scanning and the device list (local + Sable, each with `worldPos`), the search box and filter cache, device-screen routing and the editing wrapper; the plane area is delegated to `TerminalPlaneView` (which it hosts) |
| `TerminalPlane.java` | 便携终端 2D 平面的**纯内核**：投影 / 反投影、缩放锚定、平移钳制、网格间距、拾取与点击循环、标签避让、四向字母落点、箭头转角；无 MC 依赖，`TerminalPlaneTest` 覆盖。渲染与命中共用这份几何 / **Pure kernel** of the terminal's 2D plane: projection, anchored zoom, pan clamp, grid spacing, picking and click cycling, label decluttering, rim letters, arrow angle; no MC dependency, covered by `TerminalPlaneTest`. Rendering and hit-testing share this geometry |
| `TerminalPlaneView.java` | 便携终端 2D 平面视图：相机 / 朝向 / 悬停 / 选中状态（随屏幕实例存活，编辑器返回后接续）、分层渲染（网格、标记、标签、玩家箭头、详情卡、图例、两钮）、鼠标与键盘输入；设备与搜索命中经 `Host` 读取 / Terminal 2D plane view: camera / heading / hover / selection state (living with the screen instance, resumed after an editor), layered rendering (grid, markers, labels, player arrow, detail card, legend, two buttons), mouse and keyboard input; devices and matches read through `Host` |
| `PixelEditorScreen.java` | 独立像素编辑器（v1.2.6+，绘画软件式 UI：**响应式瓦片布局**——顶栏 + 左面板（PS 式单列工具列：紧贴左缘/右分隔线、无单独按钮边框、仅悬停/选中时整块高亮矩形，约 30px 宽；笔刷/透明度/当前色当前隐藏）+ 默认收起的右取色器面板已改为**内嵌式常驻右侧面板**（约 0.8x，面板铺满右缘到屏幕底部、无标题，常用/最近标题字放大+更多行，实心底+左分隔线、非浮空弹窗）+ 可缩放平移画布（无边框、无 scissor 遮罩，画布被组件用深度缓冲遮挡）+ 底部序列区（±/导航等按钮行紧靠在缩略图条上方，缩略图条紧贴屏幕底部、缩略图按宽高比动态缩放：高固定、宽动态、无边框）；每个面板内容约束在自身条带内、控件相对面板锚点定位，任何窗口尺寸不重叠；画布尺寸为「画布」按钮弹窗；另有 G 网格开关、Fit 缩放按钮、上下文状态栏与 B/E/F/I/L/R/H、1..7、`[`/`]` 快捷键（工具/网格/笔刷大小已入 `EditorKeys` 键位系统可重绑；1..7 轨道顺序保持固定）；实现 `GraphEditor.Host` 使整图同步守卫与 sendOp 计数生效；双击 IMAGE/IMAGE_SEQUENCE 节点从 MonitorScreen 打开，关闭后恢复图编辑器或终端包装；v1.2.5.1 后按步骤 4 拆出**像素内核 / 帧条 / 工具列**（见下三行），屏幕保留布局、输入路由与画布工具调度）/ Standalone pixel editor (painting-app UI: **responsive tile layout** — top bar + left panel (PS-style single-column tool rail: flush against the left edge and the right divider, no per-cell borders, only a full-cell highlight on hover/selected, ~30px wide; brush/opacity/current color currently hidden) + collapsed-by-default right color-picker panel replaced by an embedded always-on right panel (scaled ~0.8x, the panel fills the right band down to the screen bottom with no title, bigger section titles and more favorite/recent rows, solid bg + left divider, not a floating popup) + zoomable/pannable canvas (borderless, no scissor mask — the canvas is occluded by the panels via the depth buffer) + bottom sequence area (a button row with ◀/▶ nav, +New and Delete directly above a thumbnail strip that is flush against the bottom of the screen, with thumbnails scaled to the image aspect — fixed height, dynamic width, borderless); each panel keeps its content in its own strip and positions controls relative to its own anchor, so nothing overlaps at any window size; canvas size via a "Canvas" button popup; plus a G grid toggle, a Fit zoom button, a context status bar and B/E/F/I/L/R/H + 1..7 + `[`/`]` shortcuts (tools/grid/brush-size are rebindable via the `EditorKeys` system; the 1..7 rail order stays fixed); implements `GraphEditor.Host` so the full-sync guard and sendOp counting keep working; opened by double-clicking an IMAGE/IMAGE_SEQUENCE node, restores the graph editor or terminal wrapper on close; since v1.2.5.1 the pixel kernel / frame strip / tool rail are split out per roadmap step 4 (see the next rows) — the screen keeps layout, input routing and the canvas tool dispatch) |
| `PixelEditorKernel.java` | 像素编辑器**纯内核**（步骤 4 第一刀）：绘制算法（`blendAlpha` / `paintBrush` / `floodFill` / `drawLineCells` / `drawRectCells`，static 纯函数，笔刷大小 / 透明度作参数）+ 撤销/重做状态机（笔划 / 帧列表 / 尺寸三类快照，meta -1 / N / -2，`MAX_UNDO=100`）；只依赖 `GraphNode`、无 MC bootstrap，由 `PixelEditorKernelTest` 覆盖 / The pixel editor's **pure kernel** (step-4 first cut): painting algorithms (brush size / opacity as parameters) + the undo/redo state machine (stroke / frames / resize snapshots, `MAX_UNDO=100`); depends only on `GraphNode`, no MC bootstrap, covered by `PixelEditorKernelTest` |
| `PixelEditorFrameStrip.java` | 序列**帧条**（第二刀）：缩略图条 + 按钮行渲染、点击 / 滚轮 / 拖拽重排、帧操作（切换 / 新建 / 删除 / 重排）；帧状态（当前帧号 / 滚动 / 拖拽 / 新建菜单）随类，条带几何与落库同步经 Host，kernel 注入供帧撤销 / The sequence **frame strip** (second cut): thumbnail strip + button row, click / wheel / drag-reorder, frame ops; frame state moves with the class, strip geometry and persistence/sync via Host, kernel injected for frames-list undo |
| `PixelEditorToolRail.java` | 左侧**工具列**（第三刀）：PS 式单列（图标 / 悬停提示 / 点击选择 + 默认隐藏的笔刷区块）；`Tool` 枚举随迁，当前工具与画笔参数留屏幕经 Host 读写 / The left **tool rail** (third cut): the PS-style column (icons, tooltips, click selection + the hidden brush section); the `Tool` enum moves with it, the active tool and brush parameters stay on the screen behind the Host |
| `RadarLockHandler.java` | 雷达锁定交互 / Radar lock interaction |
| `NbsEditorKernel.java` | NBS 钢琴卷帘**纯内核**：曲目编辑操作 + 撤销/重做状态机（精确逆操作 + 结构级快照、笔划分组、dirty 标记）；无 MC 依赖，`NbsEditorKernelTest` 覆盖 / Piano-roll **pure kernel**: song edit ops + undo/redo state machine (exact inverse ops + structural snapshots, stroke grouping, dirty flag); MC-free, covered by `NbsEditorKernelTest` |
| `NbsPianoRoll.java` | tick×键卷帘渲染：点放 / 擦除 / 拖拽涂抹 / 缩放滚动 / Tick×key piano-roll rendering: place / erase / drag-paint / zoom & scroll |
| `NbsEditorScreen.java` | NBS 编辑器屏幕：层面板（名称/音量/声像/锁定）+ 传输条 + 试听（按听者位置发声）+ 导入/导出 .nbs（目录 `<gameDir>/create_schematic_compute/nbs/`）+ 指南弹窗；实现 `GraphEditor.Host` / The NBS editor screen: layer panel, transport bar, listener-positioned audition, .nbs import/export, guide dialog; implements `GraphEditor.Host` |
| `audio/AudioMixer.java` | 纯混音核心：调度 / 重采样变调 / 等功率声像 / 线性距离衰减 / 密度增益分级（≤24 不缩放）/ 块级包络限幅；`MAX_VOICES=1024` 超出优先剥夺最轻；`AudioMixerTest` 覆盖 / Pure mixing core: scheduling, resampling pitch, equal-power pan, linear distance attenuation, density-scaled gain, block envelope limiter; quietest-first voice stealing past MAX_VOICES=1024 |
| `audio/SampleBank.java` | 原版 16 音色 JOrbis 运行时解码缓存（引用 ≠ 再分发，jar 零资产；显式不做峰值归一化）/ Vanilla 16-timbre runtime decode cache (reference not redistribution, no bundled assets; explicitly no peak normalisation) |
| `audio/CscAudioStream.java` | `AudioStream`：混音渲染 → 立体声 16-bit LE PCM；80 ms 回填粒度（4 块预填 ≈ 320 ms 余量）；**必须 direct buffer**（堆缓冲喂 `alBufferData` 原生崩溃）/ Mixer output as stereo 16-bit LE PCM; 80 ms refill quanta (4-buffer pre-fill ≈ 320 ms cushion); **direct buffers only** — heap buffers crash natively in `alBufferData` |
| `audio/CscAudioEngine.java` | 引擎入口：世界发声/试听唯一入口；通道生命周期自愈（惰性挂接 / `isStopped` 重建 / 按渲染帧补泵）；**绝对帧落点调度**（锚点（帧, 时刻）成对更新）+ 预播提前量 / Engine entry: the single world/audition playback path; channel self-healing (lazy attach, isStopped rebuild, render-frame pumping); absolute-frame scheduling with paired (frame, time) anchors + pre-roll |
| `audio/AudioTimelineDiag.java` | 时序诊断：`[TimelineDiag]` 周期聚合日志（限幅/重挂/批次跨度）+ `REPLAY-Blocked` 限频告警 / Timing diagnostician: periodic `[TimelineDiag]` aggregate logs (limiter/reattach/batch span) + rate-limited `REPLAY-Blocked` warnings |
| `colorpicker/ColorPickerButton.java` | 颜色选择按钮 / Color picker button |
| `colorpicker/ColorPickerWidget.java` | 颜色选择器组件：支持 `setScale`（缩放渲染 + 鼠标逆变换）与 `setEmbedded`（内嵌模式：无浮空外框、无标题、无「确定/橡皮擦」按钮、不随外部点击关闭；常用/最近 4 行、标题字放大、更高）供像素编辑器内嵌式常驻调色板停靠；**这些行数/高度/标题改动只在内嵌模式生效**，浮空模式（GraphEditor/MonitorScreen）保持原 2 行、246 高、确定键在原位；橡皮擦按钮及逻辑已整体移除；其余调用方仍作浮空弹窗使用（浮空模式保留「确定」按钮）/ Color picker widget: supports `setScale` (scaled render + inverse mouse mapping) and `setEmbedded` (embedded mode: no floating frame, no title, no OK/eraser buttons, no outside-click close; 4 favorite/recent rows, bigger titles, taller) for the pixel editor's embedded palette; **these row/height/title changes apply only in embedded mode** — floating mode (GraphEditor/MonitorScreen) keeps the original 2-row, 246px layout and OK position; the eraser button & logic were removed; other callers keep the floating-popup behaviour (floating mode retains the OK button) |
| `colorpicker/ColorUtils.java` | 颜色工具 / Color utilities |
| `colorpicker/RecentColors.java` | 最近使用颜色持久化 / Recent colors persistence |
| `renderer/MonitorBlockEntityRenderer.java` | 全息显示器 3D 渲染 + HUD 虚像（近处玻璃 + 远处画布 + 相机空间深度锚定 + 手动字形文字）；v1.2.5.1 起纯几何 / 裁剪 / 投影数学拆至 `MonitorClipMath`（渲染器保留 `ladderCanvasY` 委托 + 其余静态导入）/ Holographic monitor 3D renderer + HUD virtual image (near glass + far canvas + camera-space depth anchor + manual-glyph text); since v1.2.5.1 the pure geometry/clipping/projection math lives in `MonitorClipMath` (the renderer keeps a delegating `ladderCanvasY` + static imports for the rest) |
| `renderer/MonitorClipMath.java` | 显示器 HUD **纯数学**（v1.2.5.1 拆分，行为逐字节不变）：俯仰梯（`LADDER_CANVAS_SCALE`/`ladderCanvasY`）、相机平面裁剪（`clipPolyToCameraPlane`/`cameraPlaneState`/`CAM_FRONT/CROSSING/BEHIND`/`MAX_ANCHOR_S`）、4-gon 遮罩投影与多边形工具（`projectGlassCornersToCanvas`/`pointInConvexQuad`/`clipPolyToQuad`/`clipPolyByDepth`/`polyAabb`/`rotatedAabb` 等）；纯函数由 `ConformalProjectionTest`、`FacingOverflowDiagTest` 覆盖 / Monitor HUD **pure math** (split in v1.2.5.1, byte-identical behaviour): pitch ladder (`LADDER_CANVAS_SCALE`/`ladderCanvasY`), camera-plane clipping (`clipPolyToCameraPlane`/`cameraPlaneState`/`CAM_FRONT/CROSSING/BEHIND`/`MAX_ANCHOR_S`), 4-gon mask projection + polygon utils (`projectGlassCornersToCanvas`/`pointInConvexQuad`/`clipPolyToQuad`/`clipPolyByDepth`/`polyAabb`/`rotatedAabb` etc.); the pure functions are covered by `ConformalProjectionTest` and `FacingOverflowDiagTest` |
| `renderer/MonitorRenderTypes.java` | Monitor 自定义 RenderType（SCREEN_PIXEL / HUD_DEPTH_ANCHOR）/ Custom RenderTypes |
| `renderer/RadarBlockEntityRenderer.java` | 雷达 3D 渲染（BER）/ Radar 3D renderer |
| `renderer/MonitorScreenPreview.java` | 侧栏「屏幕设置」页的 3D 线框预览：方块底座 + 草稿姿态的屏幕线框 + 引导线 + 参考网格；屏幕位姿由纯函数 `screenFrame` 单源给出（测试对照世界渲染器的位姿公式），取景按 2 格台阶跳档，线宽按像素归一 / Wireframe 3D preview for the sidebar's Screen Settings page (block base + screen outline in the draft pose + guide line + reference grid); the pure `screenFrame` alone gives the screen pose (tested against the world renderer's pose math), framing steps in 2-block buckets and strokes are normalised to pixels |
| `renderer/WireframePrimitives.java` | 位置-颜色缓冲上的线框图元（四边形发射器 / 粗线 / 标记方块 / 线框盒 / 底面参考网格），自雷达渲染器原样迁出；两种 GUI 预览与雷达世界渲染共用 / Wireframe primitives on a position-colour buffer (quad emitter / thick lines / marker cubes / wire box / ground reference grid), moved verbatim out of the radar renderer; shared by both GUI previews and the radar's world rendering |

### HUD 虚像渲染架构（v1.2.5，2026-08-24 更新）/ HUD Virtual-Image Rendering Architecture

✅ 已解决 — 深度锚定（东西溢出）/ 文字遮挡 / 俯仰梯样式；详见 [monitor-hud-mode-design.md](./monitor-hud-mode-design.md) 交叉引用。

- **近处玻璃 + 远处画布**：近处玻璃只画边框（`SCREEN_PIXEL`）；内容画在沿 -FACING 100 格的虚像画布（×D 缩放保持角尺寸，`VIRTUAL_IMAGE_D=100`）。
- **相机空间深度锚定（`emitAnchored`，2026-08-24）**：BER poseStack 只含相机平移（相机旋转在 RenderSystem modelView 栈），此前直接取世界 Z 分量当视线深度——玩家面朝东西时 `fz≈0` → `s=zAnchor/fz` 爆炸（虚像溢出）。现在顶点先经 `viewRot`（`camera.rotation()` 的逆）到**真正相机空间**取视线深度，锚定 `V'=(fx·gz/fz, fy·gz/fz, gz)` 到玻璃平面再经 `viewRotInv` 回世界；`s` 钳制 ±`MAX_ANCHOR_S` 防掠射 `fz→0⁻` 的 float 溢出（GPU 视锥干净裁剪）。
- **文字手动字形锚定（方案 X，2026-08-24）**：`font.drawInBatch` 的 buffer 被 Iris `BufferSourceWrapper` 包装（`instanceof BufferSource` 失效，拦截路径不可行）→ 改为反射 `Font.getFontSet`（包私有）+ `BakedGlyph` 私有字段（left/right/up/down/u0/v1，锁定 1.21.1 稳定），手动生成字形 4 顶点（`charMat` 复刻原 drawInBatch 变换链）+ 锚定到玻璃深度，写入独立 `textBuf`（`TRIANGLES` + `POSITION_COLOR_TEX_LIGHTMAP`）。**字符级部分遮罩**：字形 4 角与玩家屏幕 4-gon 求交（`clipPolyToQuad`）+ UV 双线性插值 + 三角扇；冲刷用字形自身 RenderType（正确字体 atlas，`RenderType.text` 在部分环境纹理绑定不可靠→紫黑块）+ `depthMask(false)`（不写深度）+ `disableCull`。**缓存粒度（2026-09-19，勿"简化"回 `== null`）**：`getFontSet` **每次实取**（只是 `this.fonts.apply(id)` 一次 map 查找），字形 `RenderType` 缓存绑定**取到的 FontSet 实例**。不能按 `Font` 实例做守卫 —— `Minecraft.font` 只在构造器赋值一次，重载时变的是 FontManager 内部的 `FontSet`（`fontSets.clear()` + `new FontSet`），绑 Font 的守卫永不触发 → 返回已 `close()` 的旧 FontSet → 切语言后文字乱线 / Cache granularity: `getFontSet` is **fetched every time** (a single `fonts.apply(id)` map lookup) and the glyph `RenderType` cache is bound to the **fetched FontSet instance**. Never guard on the `Font` instance — `Minecraft.font` is assigned once in the constructor; a reload swaps the `FontSet` inside FontManager, so a Font-bound guard never fires and hands back a closed FontSet → garbled text after a language switch.
- **俯仰梯（`drawPitchLadder`）**：tan 透视 `ladderCanvasY(pitch−θ)`（+10° 刻度在中心上方，抬头地平线下移）；两段式中空绿色档线 + **两段式白色地平线**（中心留空让准星通过）+ ±10° 起白色度数标注（**±90 分侧**一边一个——tan 周期 180° 使 ±90 刻度同 y，数字分侧避免重叠；其余度数两端标注）。准星 = 固定白色四段中空十字（1/3 尺寸）。
- **三层裁剪（指示线不超出虚像屏幕）**：① **相机平面**（`clipPolyByDepth` 逐顶点 fz，阈值 0，只切相机后方镜像内容）；② **画布矩形**（±hw×±hh 屏幕边框——贴脸时 mask > 画布，档线 pitch 大时兜底）；③ **玩家屏幕 4-gon 遮罩**（`projectGlassCornersToCanvas` + `clipPolyToQuad` + `pointInConvexQuad`）。
- **RenderType**：`HUD_DEPTH_ANCHOR`（vanilla `position_color`，LEQUAL + COLOR_WRITE 不写深度——前方遮挡/后方不遮挡、不污染深度缓冲）；`SCREEN_PIXEL`（玻璃边框）。纯函数（`ladderCanvasY`/`projectGlassCornersToCanvas`/`clipPolyToQuad`/`clipPolyByDepth`/`pointInConvexQuad`/`polyAabb`/`rotatedAabb`）均有单测（`ConformalProjectionTest`、`FacingOverflowDiagTest`）。

### `client/editor/` — 节点图编辑器家族（批 4 迁入 / moved in batch 4）

25 个编辑器家族类自 `blocks/` 迁入：GraphEditor 与其 GUI 拆分协作者、MonitorDisplayEditor 三分、EditorSettings 家族、NodeAddMenu、注释/连线渲染器，以及 NodeRenderer/NodeCharts/WireGeometry（包级取色口被家族调用，必须同刀 / the NodeRenderer family rides along — its package-level colour accessors are called by the family）。以下小节随之迁移，正文未改（仅方法体内 FQCN 包段与 3 处注记性可见性放宽）/ the subsections below moved unchanged (only in-body FQCN package segments and three annotated visibility widenings differ)。**反向包边已解环（2026-10-31）**：本包回引 `blocks.` 全归零——GraphEditor.Host 能力查询（`toolbarWidth`/`supportsEncapImportExport`/`peekSubStateFlipflops`）+ 窄视图 `EditStateView`（`getBE()`/GraphRemoteApplier 的编辑记账面）+ `graph.MonitorBeView`（Monitor 面板的几何/图/快照/HUD 面），`PackageEdgeDirectionTest` 方向锁钉住 / reverse package edges broken: this package reaches zero `blocks.` references (Host capability queries + the EditStateView / MonitorBeView narrow ports), locked by PackageEdgeDirectionTest.

### GraphEditor (~2,939 行 / lines；2026-11-28 功能面拆分后收敛为字段中枢+分发表+生命周期 / field hub + dispatch + lifecycle after the feature-face split)
核心节点图编辑器：字段中枢（相机/选中/展开态/编辑态表）+ 输入分发表 + 生命周期 + `Host` 门面。
渲染/输入/交互的功能面由下列卫星承载（功能面拆分九刀，见
[`graph-editor-feature-face-split-plan.md`](graph-editor-feature-face-split-plan.md)，落点守则在其 §四）。
/ Core node graph editor: field hub (camera / selection / expand set / edit-state table) +
input dispatch + lifecycle + the `Host` facade. The rendering / input / interaction faces
live in the satellites below (the nine feature-face cuts — see the split plan, whose §四
holds the growth routing rules).

**关键子系统 / Key Subsystems**：
- 节点渲染 / Node rendering — `renderBg()` 委托 `renderer.renderNodes(...)`（`NodeRenderer`）/ Node drawing lives in NodeRenderer
- A=0~A=5 六层遮挡 / Six-layer occlusion (A=0 Grid → A=1 Comment backgrounds → A=2 Connections → A=3 Node bodies + edit areas → A=4 Overlays → A=5 Tooltips/menu)
- Ctrl+D 复制时，`GraphSelectionOps` 通过 `ADD_NODE_REQUEST` 申请 ID。频道副本携带引脚声明和输入端的订阅名。服务端校验后通过 `GraphOp.assignedNode` 广播。子图操作等父节点回执，`flushCopyGroup()` 等全组改号后再接外部连线。 / Ctrl+D requests server IDs with pin declarations and reader subscriptions for channel copies. The server broadcasts validated fields through `GraphOp.assignedNode`. Child operations wait for the parent ACK. Outer wires follow all ACKs in the group.
- 图控制台的 `ConsoleQueryPacket` 将请求者语言传给 `ConsoleProtocol`。`ConsoleHelp` 从模组语言文件准备帮助表。`bus` 按 `ChannelCensus` 的读写类型分行，空普查时在目标维度查询 `SignalBus` 占用表。 / The graph console selects help from bundled language files using the requesting player's locale. The `bus` command groups rows by carrier and looks up retained ownership in the target dimension for empty censuses.
- 添加节点菜单搜索框 / Add-node menu search (`NodeRenderer.menuSearchText` + `appendMenuSearch`/`menuSearchBackspace`，双语 `search_hint`)/ Menu search box
- 图导航 / Graph navigation — 主图在侧栏「方块」面板编辑图名（逐字符同步 `SET_BLOCK_NAME`）。进入子图时图名框失焦，侧栏保持原状。左侧工具栏改为[封装导航](encapsulation-io-pin-types.md#进入和退出封装)，沿用置顶或置底设置。工具栏、侧栏返回按钮和 Esc 都能返回主图，`GraphEditor.exitSubGraph()` 恢复父图视角和缩放。 / Edit the main graph name in the Block panel. Each keystroke sends `SET_BLOCK_NAME`. Entering a subgraph releases name field focus and preserves the sidebar. The left toolbar switches to subgraph navigation at the same top or bottom position. Both back buttons and Esc return to the main graph. `GraphEditor.exitSubGraph()` restores the parent camera and zoom.
- 独立设置界面 / Standalone settings screen (`EditorSettingsScreen`) — 普通图编辑器的设置按钮打开全屏、不暂停的独立 Screen，沿用上次选项卡；返回原编辑器时编辑会话保持，重 join 幂等。`/cscsettings` 无需 OP，直接打开首个「界面颜色」tab，关闭后回游戏。界面含「界面颜色 / 键位绑定 / 节点指南 / 公式预算 / 性能」五页，返回按钮固定在侧栏底部；布局、调色和各页职责见下节。 / In a regular graph editor, Settings opens a standalone, non-pausing full-screen Screen on the last-used tab; the edit session survives, and returning to the editor rejoins idempotently. Any player can use `/cscsettings` to open the first tab (Colors) and close back to the game. The five tabs are Colors, Key Bindings, Node Guide, Formula Budget and Performance, and a Back button pinned to the sidebar foot; see the settings section below for layout, palette and tab responsibilities.
- 画布交互键位 / Canvas-interaction bindings (`EditorKeys`) — **43 个动作**（图 12 / 像素 10 / NBS 21）的「动作 → 触发器」单一来源，**单触发组合键模型**（每动作至多一条生效触发器，**序列的步骤既可以是按键也可以是鼠标点击**（鼠标步=负键码；纯键序、纯鼠标手势、键鼠组合是同一种东西的三个特例），任意交错如 Tab → 左键 → A → 右键——设置里点键帽追加键步、点鼠标键把按钮加入/再次点击移出队列，「确定绑定」整条提交；引擎分纯键域/混合域独立缓冲推进（keyPressed 推进键步、feedClick 推进鼠标步），同域前缀歧义拒绝（等长全同对与修饰 ⊆ 前缀对必拒，修饰可区分的不等长对可共存）、跨域共存（出厂 BOX_SELECT=Tab 纯键域与 DELETE_WIRE=Tab → 左键 混合域并存——Tab 按键触发框选的同时为组合入混合缓冲，事件被引擎消费）；纯鼠标与组合可共享按钮（PAN 左键拖动+删线组合——PAN 的拖动按钮由拖拽管线消费、引擎不可见）；PAN 的键盘绑定=按住抓图（keyPressed 拦截、press 引擎永不触发、单步、panKeyBound 停用按钮拖动、mouseMoved 物理键态轮询自愈）；菜单键步/鼠标步皆可（恢复键序触发——按绑定键在光标处打开、吞掉开菜单键的字符且标志在下一按键事件先行作废；菜单打开时引擎不喂键——模态菜单持有键盘）；像素动作与 BOX_SELECT 无鼠标半边；配置带 `editorKeys.format=2` 标记，无标记旧表照常读入——seq 键序值原样保留，历史脏数据所在的 .mouse 槽字段忽略不读、保存时移除并写回标记）：图编辑器（平移/上下文菜单/删除节点/删除选中/**删除连线（出厂 Tab+左键 组合）**/撤销/重做/复制/重置视角/保存书签/框选）+ 像素编辑器（画笔/橡皮/填充/取色/直线/矩形/抓手/网格开关/笔刷变小/变大——出厂键 = 原 B/E/F/I/L/R/H/G/`[`/`]` 硬编码）+ NBS 编辑器（播放/停止/撤销/重做/保存/导入/导出/视图切换/循环/乐器与八度切换/框选/复制/剪切/粘贴/删除选中/全选/反选/放置共 21 项），持久化到客户端 config（`editorKeys.` 前缀） / Single source of truth for **43 action→trigger bindings** (12 graph / 10 pixel / 21 NBS) under the **one-trigger combo model** (each action holds at most one live trigger, **sequence steps may be key presses or MOUSE clicks** (mouse steps = negative keycodes; a pure key sequence, a plain mouse gesture and a key+mouse combo are three special cases of the same thing), interleaving freely as Tab → left-click → A → right-click - in settings, keycap clicks append key steps, a chip click adds the button to the pending queue and a second click removes it, Bind commits in one go; the engine advances independent pure-key/mixed domains (keyPressed advances key steps, feedClick advances mouse steps), same-domain prefix ambiguity refused (equal-length all-equal pairs and mods-contained prefixes; modifier-distinguishable pairs coexist), cross-domain coexisting (factory BOX_SELECT=Tab key-domain vs DELETE_WIRE=Tab → left-click mixed-domain - the Tab press fires box-select while arming the chord in the mixed buffer, the key event consumed by the engine); the later binding replaces the action's earlier trigger wholesale; a plain and a combo may share a button (PAN left-drag + the wire chord - PAN's drag button is consumed by the drag pipeline, engine-invisible); PAN's keyboard binding = the hold-grab (keyPressed-intercepted, never press-fired, single-step, panKeyBound disables button-drag, mouseMoved polls the physical key to self-heal); the menu takes key and mouse steps (its key-sequence trigger is back - opens at the cursor on the bound key, swallowing the opening key's character with the flag voided on the next key event; the engine is not fed while the menu is open - the modal menu owns the keyboard); the pixel actions and BOX_SELECT take no mouse half; configs carry an `editorKeys.format=2` marker - marker-less tables load as before: seq values carry over verbatim, while the `.mouse` slot fields (where the historical dirty data from uninitialized 0 = left slots lived) are ignored on load and removed on save with the marker written back): (pan / context menu / delete node / delete selected / **delete wire (factory Tab+left-click combo)** / undo / redo / duplicate / reset view / save bookmark / box select) + pixel editor (brush / eraser / fill / eyedropper / line / rect / hand / grid toggle / brush smaller / bigger — factory keys are the old B/E/F/I/L/R/H/G/`[`/`]` hardcodes) + NBS editor (play/pause, stop, undo, redo, save, import, export, view toggle, loop, instrument & octave stepping, box-select, copy, cut, paste, delete-selected, select-all, invert, set — 21 of them), persisted into the client config (`editorKeys.` prefix)
- 书签系统 / Bookmark system（`GraphViewBookmarks` — 视角书签面板 + 命名对话框 + 相机过渡动画 + 临时视角，步骤 6e 拆出；输入块变为"是否消费"方法，编辑器保留原控制流 / the view-bookmark panel + name dialog + camera transition animation + temp view, split in step 6e; input blocks became consumed-style methods, the editor keeps the original control flow）
- BUS 冲突检测 / BUS conflict detection（`GraphBusEditor` — 总线编辑集群：频道名提交 `commitBusBox` / 旧频道释放 / 冲突重评估 / 频段同步 `syncBusBands`，步骤 6d 拆出；防抖编排 `tickDebouncedBusEdits` 留在编辑器 clientTick / the bus editing cluster — channel rename, old-channel release, conflict re-evaluation, band sync — split in step 6d; the debounce orchestration stays in the editor's clientTick）
- 调试工具交互 / Debug tool interaction (控制点拖拽、探针冻结 / control point drag, probe freeze)（已迁 `GraphChartEditor` / now in `GraphChartEditor`）
- `GraphOpHistory` — op 撤销/重做历史（步骤 6c 拆出）：撤销/重做栈、批量组、反向 op、服务端 ID 重映射（Host handleAck 经编辑器委托触达）；recordOp 经编辑器一行委托保持工厂与输入处理器调用点零改动 / The op undo/redo history (step 6c): stacks, batch groups, reverse ops, server ID remapping (Host handleAck goes through the editor's delegate); recordOp keeps a one-line editor delegate so factory and input-handler call sites are untouched
- `GraphRemoteApplier` — 远端编辑 op 应用器（步骤 6c 拆出）：展开/折叠 op 拆**数据半边**（`n.expanded` 恒应用——它是图数据、随 NBT 持久化，也是进子图时 init 恢复的唯一依据，跨作用域也要落到子图副本）与 **UI 半边**（展开集合/编辑状态仅同作用域）、REJECT 回滚 + 待 ACK 计数、子图定位 + OpExecutor 应用、远端删除的 UI 清理、编辑面板刷新与 BUS 冲突重评估；GraphEditOpSyncPacket 经编辑器公共委托触达 / The remote op applier (step 6c): expand/collapse ops split into a **data half** (`n.expanded` always applies — it is NBT-persisted graph data and the sole input of the sub-graph entry init-restore, so it must land on the sub-graph copy even cross-scope) and a **UI half** (expanded set/edit states are same-scope only), REJECT rollback + pending-ACK count, sub-graph resolution + OpExecutor apply, remote-remove UI cleanup, edit-panel refresh and bus conflict re-evaluation; GraphEditOpSyncPacket reaches it through the editor's public delegate
- `NodeEditStateFactory` 按节点类型构建展开面板 `EditState` 和调试信号发生器的模式切换逻辑。整图同步后可复用数值框，每次输入按原图层级和节点 ID 重新定位目标。通用参数框接收远端改参时保留草稿原文，以数值更新下一次撤销的起点。撤销与重做复用字段刷新逻辑，避免重复发包。 / `NodeEditStateFactory` builds the expanded `EditState` for each node type and handles debug signal generator modes. Numeric fields survive full syncs and resolve their target by scope and node ID on input. Generic parameter fields display remote drafts and use the received value as the next undo baseline. Undo and redo reuse field refresh without echoing edits.
- `GraphPresenceTracker` — 普通图和显示布局共用临场表。连续移动最高 24 Hz，静止约 1 Hz。选区、节点与显示组件软锁、封装占用判定 `encapOccupied` 直接读取最新包。30 秒失联或收到退出消息后清理。按本机帧率重绘光标和拖线，共用 `ArPanelCursor` 的箭头与彩色姓名。 / Both editors share presence at up to 24 Hz while moving and about 1 Hz at rest. Selection, mode-specific locks and encapsulation occupancy use the latest packet. A leave or 30 seconds of silence clears the peer. Wire tips and named arrows interpolate at the local frame rate.
- `GraphDragStreamTracker` — 拖动帧按作用域、节点和几何类型隔离。每秒最多 24 包，满包每秒 10 包，超过 512 条轮转。渲染帧临时覆盖位置或批注尺寸，帧末恢复。相同玩家松手时接续到服务端坐标，静默 500 ms 后预览失效。 / Drag previews are scoped by graph, node and geometry type. Send up to 24 packets per second, or 10 full packets, rotating above 512 entries. Render-only positions and comment sizes are restored after each frame. A matching release retargets the preview to the server’s coordinates. Previews expire after 500 ms of silence.

**功能面卫星（2026-11-28 功能面拆分九刀 / feature-face satellites — the nine face cuts）**：
- `GraphHitTester` — 命中测试纯读几何（hitNode / hitConn / compareHitOrder / 遮挡 z 序门控 / 展开指示器命中；`hitConn` 与 `isOccluderInHitOrder` 经一行门面留在 GraphEditor 供反射缝与测试锚 / read-only hit geometry; `hitConn` and `isOccluderInHitOrder` keep one-line GraphEditor facades for the reflection seam and test anchors）
- `EditAreaGeometry` — 编辑区几何单源（18px 行账本 `rowY`/`freqRowY`、编辑区顶部 `editAreaTop`（float/double 重载保留各调用点除法语义）、频段引脚 `bandPinY`；EditPanel 绘制 / 点击段 / WireGeometry 锚点三方同调用，高度账本留在 graph 侧 `SpatialIndex.editHeight` / the edit-area geometry single source shared by draw, click and wire anchors）
- `GraphSelectionOps` — 删除/复制管线（deleteHoveredNode / deleteHoveredWire / deleteSelectedNodes / duplicateSelection + `PendingCopyGroup` 两相协议；通用 temp-id 漏斗留守 GraphEditor / the delete & duplicate pipelines with the two-phase copy-group protocol）
- `GraphActionExecutor` — `EditorKeys.Action` → 行为的唯一映射；键鼠双链合一，语义差异收在 `keyStep`（键序步触发即消费、鼠标步按实际效果返回），**新动作只加此处** / the one Action→behavior mapping; the mouse and key chains share one body, their divergence lives in `keyStep`; **new actions land here only**
- `GraphKeyRouter` — keyPressed / keyReleased / charTyped 与键序、键位捕获、手柄轮询（公开签名留一行门面；弹窗键经 `ed.popups` 转发）/ the key & gamepad routing behind frozen one-line entry facades
- `GraphPopups` — 弹窗/对话框面（图文件系统导入/导出对话框 / 新建图确认弹窗 / 热栏弹窗 / 注释取色弹窗，render+click+key 三口同居 + 弹窗私有态；热栏弹窗与节点同缩放；共享件 colorPicker / saveFeedback / 滚动拖拽会话留在 GraphEditor / the popups & dialogs with their render/click/key entries and private state in one home; **new popups land here**）
- `GraphFileActions` — 「文件」面板动作面（2026-11-28 文件系统线）：新建图（确认弹窗 → 全选删除管线，批量撤销可整批恢复）/ 导出（默认整图、有选中存所选；`GraphFileFormat.buildFragment` 调试剔除 + `<方块类型>+<数据>.nbt` 落 `graphs/`）/ 导入（`graphs/`+旧 `exports/` 合并列表严格同型过滤 → Blob 分片先行 + `GraphImportPacket` 引用包，服务端权威落地后随全量同步收敛）/ 撤销重做（与 UNDO/REDO 动作同口径）；面板与其他侧栏组件同权常驻（宿主能力门已拆，2026-11-28）/ the Files-panel action face: new graph (confirm → select-all delete, one restorable undo batch), export (whole graph by default, the selection when present; debug pruned, `<blocktype>+<data>.nbt` under `graphs/`), import (a merged graphs/+legacy-exports list filtered strictly by type → blob chunks first + a GraphImportPacket reference; the server lands it authoritatively and full-syncs), undo/redo (the UNDO/REDO discipline)
- `GraphChartEditor` — 曲线编辑面（控制点 / X 标记 / yScale 映射 / 拖拽态与松手收尾器；渲染在 `NodeCharts`；`encodeCtrlPoints` 留一行门面 / the chart editing face with its drag state and release finishers; **new chart behaviour lands here**）
- `GraphCommentOps` — 注释交互面（点击 / 拖动含框内跟随与撞开 / 调尺寸 / 滚动条 / 取色入口；共享拖拽会话集合（contained/pushed/sortB、resizingComment）留守 GraphEditor 供节点拖放管线与拖动临场流共用 / the comment interaction face; the shared drag-session collections stay in GraphEditor for the node-drag pipeline）
- `GraphEditAreaClicks` — 编辑区点击路由（开关 / 音频面板 / 总线频段按钮 / 字段点击 / 引脚类型声明；头号生长面，**新节点编辑面落此** / the edit-area click router — the hottest growth face; **new node edit faces land here**）

### NodeRenderer（门面 + 主节点绘制；步骤 5 已拆出三件，见下）
节点图渲染器：`renderNodes()` / `drawNode()`、调试图表、`SpatialIndex` 命中过滤、A/B/C 遮挡排序，以及**主题色板单一来源**（`PBG`/`CSB`/`ACC` 等静态访问器 + 配置持久化——对外签名不变，17 个引用文件零改动；2026-12-05 起系统类界面的色槽由 `SystemTheme` 从 4 个种子派生，见下节设置界面）。添加节点菜单、注释节点、连线三件已拆至下列同类（门面委托）。
/ Graph renderer: `renderNodes()` / `drawNode()`, debug charts, spatial culling, occlusion ordering, and the **single-source theme palette** (the `PBG`/`CSB`/`ACC` static accessors + config persistence — signatures unchanged, zero caller changes). The add-node menu, comment nodes and wires are split into the classes below behind facade delegates.
- `NodeAddMenu` 的浮动菜单和侧栏节点库共用布局、搜索、滚动、双列开关和折叠状态。未分组节点留在「自定义」，附属分类按稳定 ID 排在其后。客户端翻译分类标题，隐藏空组，按节点标题跨组搜索。AR 旁观和教程重连按分类 ID 恢复附属分组的展开状态。 / The floating menu and sidebar library share layout, search, scrolling, column count and expansion state. Ungrouped nodes stay under Custom Nodes, followed by addon categories in ID order. The client localizes headers, hides empty groups and searches node titles across groups. AR spectators and tutorial reconnects restore expanded addon categories by ID.
- `NodeRenderer`、`EditPanel` 和 `NodeAddMenu` 共用[附属节点本地化约定](addon-node-kit-plan.md#12-附属节点本地化)。客户端从 `node.<namespace>.<path>` 查找标题和各项译文，缺键时沿用原显示。菜单同时匹配原题和译名。翻译不影响引脚 ID、存档或求值。 / The renderer, edit panel and menu look up optional translations under `node.<namespace>.<path>` and keep the original text for missing entries. Search matches both titles. Pin IDs, saved data and evaluation stay unchanged.
- `NodeCommentRenderer` — 注释节点（便签样式 / markdown 正文 / 缩放手柄 / 多人锁描边）/ Comment nodes (sticky-note style, markdown body, resize handle, multiplayer lock outline)
- `NodeWireRenderer` — 连线（贝塞尔 + 视口裁剪 + BUS 引脚动态定位 + 拖拽悬线）；音频域连线用专属色 `wire_audio`（拖拽预览同规则）/ Wires (bezier + viewport culling + dynamic BUS pins + the dragging wire); audio-domain wires take the dedicated `wire_audio` colour (drag preview included)

### 设置界面 / Settings screen

v1.2.5.1 将原有三个 tab 从 `EditorSettingsScreen` 拆出（[GUI 拆分计划](gui-decomposition-plan.md)步骤 3）；当前五页各自成类。屏幕管理导航、输入分发和退出确认，实现顶层 `EditorSettingsHost` 接口，向各页提供几何、字体和共享展开状态。2026-12-05 抛光线（[设置面板抛光计划](settings-panel-polish-plan.md)）把外壳换成跟随主题的控件套件，并给键位 / 指南 / 预算三页补上分组、搜索、物理录入等操作逻辑。
/ The three original tabs were extracted from `EditorSettingsScreen` in v1.2.5.1 (step 3 of the GUI decomposition plan); each of the five current tabs has its own class. The screen owns navigation, input routing and exit confirmation, and implements the top-level `EditorSettingsHost` interface for geometry, fonts and shared expansion state. The 2026-12-05 polish line (settings-panel-polish-plan.md) rethemed the shell as a shared widget kit and gave the keys / guide / budget tabs their grouping, search and physical-recording logic.

- `SystemTheme` / `EditorTheme` — 色板 = **44 色槽 + 4 种子**（48 长状态向量：节点 20 槽 + 系统角色 24 槽 + 种子 4）。节点色槽照旧存 `color.<槽>`；系统角色不存储、每次换装从种子派生（SHIFT / TOWARD / TEXT / FIXED 四规则，偏移由出厂值在 HSL 空间校准，默认种子走快路径逐字节复现现状），配置只写 `theme.base/primary/secondary/accent`。配置带 `color.format=2` 标记；无标记旧文件按「面板底 → 底色、系统边框 → 主色、悬停 → 次色、强调色 → 强调色」换算成种子（`SystemTheme.seedsFromPalette`），迁移在加载时于内存完成、下次保存才改写文件。6 套内置预设（`SystemTheme.PRESETS`）只管系统界面。角色词汇与例外清单见抛光计划 §3.3。 / The palette is **44 slots + 4 seeds** (a 48-long state vector: 20 node + 24 system roles + 4 seeds). Node slots still persist as `color.<slot>`; system roles are never stored — they derive from the seeds on every retheme (SHIFT / TOWARD / TEXT / FIXED, offsets calibrated against factory values in HSL; default seeds take a byte-exact fast path) and only `theme.base/primary/secondary/accent` are written. Configs carry `color.format=2`; marker-less legacy files convert panel-bg / sys-border / hover / accent into seeds (`SystemTheme.seedsFromPalette`) in memory at load, rewriting the file on the next save. Six built-in presets (`SystemTheme.PRESETS`) cover system UI only. Role vocabulary and the exception list live in the polish plan §3.3.
- `EditorSettingsChrome` / `EditorSettingsScroll` / `EditorSettingsSegments` / `EditorSettingsSlider` / `EditorSettingsMotion` / `EditorSettingsIcons` — 五页共用的控件套件：按钮（普通 / 主要 / 激活 / 禁用）、滚动条（一套实现取代原先五处；轨道 = 内凹井、滑块 = `scrollThumb`，拖拽 / 轨道翻页 / 滚轮共用纯函数几何）、开关、列表行、分组标题、键帽（标签按帽宽/帽高缩放、不截断）、分段开关、统一提示；颜色全部取自 `EditorTheme` 角色，类内不再有颜色字面量。动效是单一时钟助手（170ms ease-out cubic，与侧栏浮窗同曲线；关窗、收起展开区、悬停不动画，不加开关）。五枚 16×16 自绘像素图标（调色板 / 键帽 / 书 / 秒表 / 速度表，字符串位图逐像素填充）。 / The five tabs share one widget kit: buttons (normal / primary / active / disabled), a scrollbar (one implementation replaces the previous five; track = inset well, thumb = `scrollThumb`, drag / track-page / wheel share pure geometry), switches, list rows, group headers, keycaps (labels scale to the cap, never cut), segmented switches and a unified tooltip — every colour read live from an `EditorTheme` role, no colour literals left in the kit. Motion is one clock helper (170ms ease-out cubic, the sidebar popup's curve; closing, collapsing and hovering stay unanimated, no toggle). Five 16×16 drawn pixel icons (palette / keycap / book / stopwatch / speedometer, string bitmaps filled per pixel).
- `EditorSettingsNavigation` — 响应式侧栏：页签 = 图标 + 名称（放不下只留图标，悬停提示）；「返回」是侧栏底部固定的真按钮（不再是列表行）；↑/↓ 移动、Enter 选中、Ctrl+1..5 直达、Ctrl+PgUp/PgDn 循环；键位录入或指南详情展开时侧栏左滑让位，Esc 先收起展开内容；展开态统一谓词（并排放不下才收起导航，同一段滑动，取代原先的逐页各判与瞬间跳变）。 / Responsive sidebar: tabs are icon + name (icons alone when narrow, name on hover); Back is a real button pinned to the sidebar foot (no longer a list row); Up/Down move, Enter selects, Ctrl+1..5 jumps, Ctrl+PgUp/PgDn cycles; key recording or guide details slide the sidebar out, Esc collapses first; one expansion predicate (collapse only when the content doesn't fit side by side, one shared slide — replacing the per-page rules and the instant jump).
- `EditorSettingsThemePreviews` / `EditorSettingsColorGroup` / `EditorSettingsNodePreview` — 颜色页沿用「界面 / 节点配色」分段。界面段 = 预设行 + 4 个种子色行 + 三块小窗预览（系统界面 / 像素编辑器 / NBS 编辑器），小窗以真实角色取色画缩略场景（虚拟画布 104×78），悬停部位显示归属提示并高亮种子行、点击部位选中该种子行；系统界面小窗不画节点。节点配色段机制不变：20 个节点色槽 + 可点击示例（`EditorSettingsNodePreview` 复用节点渲染，不建图、不发包、不求值）。 / The Colors tab keeps its Interface / Node Colors segments. Interface = preset row + the 4 seed rows + three live preview panes (system UI / pixel editor / NBS editor) drawn through the real role accessors on a 104×78 virtual canvas; hovering a part names its seed and highlights that row, clicking selects it; the system-UI pane draws no nodes. The Node Colors segment is unchanged in mechanism: the 20 node slots plus clickable samples (`EditorSettingsNodePreview` reuses node rendering — no graph, no packets, no evaluation).
- `EditorSettingsColorsTab` / `EditorSettingsColorsLayout` — 界面段：预设行 + 种子列 + 小窗预览区 + **右侧弹出的取色面板**（顶部关闭钮 + 选中行标识 + ▼ 种子下拉；原尺寸 + 滚动条同节点调色；小窗占左全程可见、点部位换种子；窄窗 4:3 / 方窗才整占）。节点配色段：点击色槽行或预览部位打开取色器，宽屏侧向停靠、窄屏够高时预览在上取色器在下。渲染、命中和拖拽共享响应式几何，列表 / 预览 / 取色器视口溢出各自滚动。 / System segment: presets + seed column + preview panes + a **picker bottom band that pops up from below** (full width, close button and selection label on top; scrolls internally when tall; takes the body over only when the window is too short, keeping the three panes live above). Node segment: clicking a slot row or a preview part opens the picker — a right-hand dock on wide screens, preview above picker on tall narrow ones. Rendering, hit-testing and dragging share responsive geometry; the list / preview / picker viewports scroll independently.
- `EditorSettingsColorDraft` — 跟踪会话草稿与最后保存的快照，草稿同时携带种子与色板：改种子 = 重新派生系统槽，恢复默认 = 节点槽回出厂 + 种子回默认，撤回 = 回到最后一次保存的种子与色板。实时预览到 `EditorTheme`；只有显式保存写盘（成功才清除脏态）；切页关闭取色器但保留草稿；带未存改动退出三选，界面被直接替换则回滚未存预览。 / Tracks the session draft against the last saved snapshot, carrying both seeds and palette: changing a seed re-derives the system slots, Restore defaults returns node slots to factory plus seeds to default, Revert returns to the last saved pair. Previews live into `EditorTheme`; only explicit Save writes (the dirty flag clears only on success); switching tabs closes the picker but keeps the draft; unsaved changes on close offer three choices, and a forced screen replacement rolls back.
- `EditorSettingsKeysTab` — 按作用域分段（节点图 12 / 像素 10 / NBS 21，一次只看一个作用域，冲突只在同作用域内判）；行 = 动作名 + 一行说明（43 句双语）+ 键帽样式现值 + 「已改默认」标记。屏幕虚拟键盘保留；**物理按键录入是额外路径**（单击行即监听，修饰键先挂起随主键入列、左右不分，按住只算一步，Esc 取消、Enter 确定绑定，F 行与 Esc 不可绑，鼠标点击不录入，录入期间页面快捷键暂停）。冲突提示点名占用者（`EditorKeys.validate` 与 `defaultSequence` 已公开；`setSequence` 的判定与行为不变）。 / Scope segments (graph 12 / pixel 10 / NBS 21 — one scope at a time; clashes are judged per scope); rows are action name + one-line description (43 bilingual lines) + keycap-styled current value + a "changed from default" dot. The on-screen keyboard stays; **physical key recording is an extra path** (click a row to listen — modifiers hang first and ride in with the main key, left/right ignored, a held key counts once, Esc cancels, Enter binds, F-rows and Esc cannot be bound, mouse clicks are not recorded, page shortcuts pause while recording). Clash hints name the holder (`EditorKeys.validate` and `defaultSequence` are public; `setSequence`'s judgement is unchanged).
- `EditorSettingsGuideIndex` / `EditorSettingsGuideTab` — 按 `NodeCategory` 分组（组头可折叠、带数量；落不进分类的进「其他」）+ 搜索（名称 / 枚举名 / 说明，多词全命中，边输边筛；有搜索词时全展开、空组隐藏）。详情面板顶部是可折叠的节点样例（`renderPreviewNodes`，默认参数；样例与文字共用一个滚动区，高样例不挤文字；COMMENT 走注释门面渲染；样例节点自带 ▶/▼ 按钮展开/收起编辑区（只读 EditState 经 `NodeEditStateFactory.createIdlePreview` 构造，不接输入/提交/网络），下面保留名称、枚举名、入 / 出 / 参数、说明。不做「添加到编辑器」。 / Grouped by `NodeCategory` (collapsible headers with counts; unclassified types land in Other) with search (name / enum / description, all terms must hit, filtering as you type; a search expands all and hides empty groups). The details pane tops out with a real node sample via `renderPreviewNodes` (default parameters; unrenderable types fall back to plain text), then name, enum name, pins / params and description. No "add to editor".
- `EditorSettingsBudgetTab` / `EditorSettingsSlider` — 当前值大字读数（有待应用值时并排显示）；滑杆（0.5–20，40 档，带默认值刻度）与输入框双向同步，拖动 / 点击 / 长按步进 / 输入框聚焦 ↑/↓ 都只是暂存，「应用」或 Enter 才提交；非 OP 只读。 / The current value in a large readout (pending value beside it); a slider (0.5–20, 40 detents, default tick) two-way synced with the input box — drag / click / long-press / arrows while focused only stage, Apply or Enter commits; read-only for non-OPs.
- `EditorSettingsPerfTab` 控制文字 LOD、世界剔除、第一人称显示剔除、自定义节点画笔及 AR 面板显示。`EditorPerfSettings` 在本机保存内容上限（`perf.ar_panel_content_limit`，1–16 块，默认 4 块）与隐藏准星开关（`perf.hide_ar_crosshair`，默认开启）。AR 编辑保留世界和 HUD 绘制，`ClientSetup` 仅按开关取消原版准星层，保留面板放置标记。 / The performance tab controls text LOD, world and first-person culling, custom painters and AR panel display. `EditorPerfSettings` saves the AR content limit (1–16, default 4) and crosshair preference (hide by default) locally. During AR editing, `ClientSetup` can skip the vanilla crosshair layer while keeping the world, other HUD layers and placement marker visible.

### 雷达设置与预览 / Radar settings and previews

- 右侧栏原「图」格在所有宿主统一更名为「方块」（玩家读图名即方块名），并换成线框立方体图标；面板上半仍是图名编辑（子图为模式标识 + 返回）。雷达原画布工具栏（单/多目标、自动/手动锁定、玩家/生物/结构过滤）也收进「方块」格、排在名称下方两行直控（点击立即发包，带点击音与 140ms 提亮按压反馈；过滤开关开/关用填充与文字区分）；其后再接「视觉效果」「扫描设置」两行入口，不再各占一格。两页直接作为侧栏板块打开（`Section.RADAR_VISUAL/RADAR_SCAN`，沿用板块窄宽，返回键与 Esc 回「方块」页），不再是居中模态。3D 预览钉在页顶，其余控件在下方自然高度排布并于超出时滚动（滚轮/拖拽，几何共用 `EditorSettingsScroll`），操作按钮钉在页底；页对象经 `RadarSettingsSource` 读数与提交，共用编辑器实时主题控件。`RadarVisualPanel` 独立保存草稿，和世界渲染器共享全息几何，以示例目标预览；预览取景只随缩放与 8 格台阶的偏移量跳档，可拖预览转视角，并画方块底面参考网格与原点→全息中心引导线；预览不扫描、不求值、不修改客户端方块实体。 / The sidebar's former Graph slot is renamed Block on every host (players read the graph name as the block's name) and wears a wireframe-cube icon; the upper panel keeps the graph-name edit (mode indicator + Back inside sub-graphs). The radar's former canvas toolbar (single/multi target, auto/manual lock, players/mobs/Sable filters) also moves into the Block slot as two direct-toggle rows under the name (applied immediately, with a click sound and a 140ms press brighten; filter switches separate on/off by fill and label colour), followed by the Visual Effects and Scan Settings rows instead of their own rail rows. Both pages open as sidebar sections (`Section.RADAR_VISUAL/RADAR_SCAN`, the normal section width; Back and Esc return to the Block page) rather than centered modals. The 3D preview is pinned at the page top while the remaining controls lay out at their natural height below and scroll (wheel or drag, geometry from `EditorSettingsScroll`) when taller than the viewport, with the action buttons pinned to the page foot. Page objects read and submit through `RadarSettingsSource` and share the live editor-themed controls. `RadarVisualPanel` holds a local draft and shares the world renderer's hologram geometry, using sample targets without scanning, evaluating a graph, or mutating the client block entity; its framing follows the scale and offset in 8-block buckets only, the preview can be orbited by dragging, and a bottom-face reference grid plus an origin→hologram guide line make the offset readable.
- 扫描设置的范围与最小锁定距离都是紧凑行内的「滑块 + 同行右侧输入框」双向同步，草稿即时驱动预览：世界轴向扫描立方体、最小锁定距离球与固定示例目标（示例只按几何判资格）。输入途中无效时保留最近一次有效预览，不发包。 / Scan range and minimum lock distance are slider + same-row text field (compact row) in two-way sync; the draft drives the preview immediately — the world-aligned scan cube, minimum lock-distance sphere and fixed sample targets (eligibility is geometric only). Invalid text keeps the last valid preview and sends no packet.
- 「应用/保存」分别只提交改动过的视觉字段或扫描字段；服务端校验会话与距离后向跟踪客户端同步，不触发整图重发。返回键、Esc 与取消直接丢弃草稿。 / Apply/Save submit only changed visual or scan fields; after checking the edit session and reach, the server syncs to tracking clients without resending the graph. Back, Escape and Cancel discard the draft.

### 显示器显示编辑器 / Monitor display-layout editor (v1.2.5.1, docs/gui-decomposition-plan.md 步骤 2)

`MonitorScreen` 原以私有 `displayMode` 标志混载节点图编辑与全息显示器「显示布局」两个模式；v1.2.5.1 起显示布局模式整体迁入 `MonitorDisplayEditor`，各模式单一职责。
/ `MonitorScreen` used to mix the node-graph editor and the monitor's display-layout mode behind a private `displayMode` flag; since v1.2.5.1 the display-layout mode lives in `MonitorDisplayEditor`, one responsibility per mode.

- `MonitorDisplayEditor`（实现 `MonitorDisplayEditor.Host` 的屏幕提供最小接缝）— 显示布局模式的状态与画布：显示区渲染协调（DisplayArea 几何、元素收集 + Phase-2 渲染缓存、`renderPixels`；整帧绘制在 `MonitorDisplayCanvas`）、元素拖拽、图层状态（`MonitorLayerPanel`：缩略图 / 命中 / 拖拽排序 / 自动滚动 / 滚动条，按「方块」页里工具段给的矩形定位）、进出模式（`enterDisplayMode` / `leaveDisplayMode`：退出时落定进行中的拖拽、取消排序、清空选中并关掉当前板块（侧栏随即由 `GraphSidebar.exitDisplayMode()` 落回「方块」页、保持展开））、选中元素的缩放/旋转写入（`setLayerScaleRotation`：只改本地，或同时发 op）、协作存在（显示模式光标 + 软锁元素描边：拖拽**或**选中任一即常驻描边）、**远端拖拽平滑**（`advanceLayoutLerp` 每帧推进 `layoutLerpT/layoutStart*/layoutTarget*` smoothstep——与节点模式 remote* 同款；插值不 bump 代际，激活期间强制重建元素缓存；OpExecutor 在 `animateMoves` 且位移超归一化 0.005 时布点）、像素编辑器转移标志与关闭前拖拽补发。它不持有设置面板，也不自绘 chrome：整帧末尾画的是图编辑器的完整侧栏 / Holds the display-layout mode's state and canvas: display-area render coordination (DisplayArea geometry, element collection + the Phase-2 render cache, `renderPixels`; the frame itself is drawn by `MonitorDisplayCanvas`), element dragging, the layer state (`MonitorLayerPanel`: thumbnails / hit-testing / drag-to-reorder / auto-scroll / scrollbar, positioned by the rect the tools section inside the Block page supplies), entering and leaving the mode (`enterDisplayMode` / `leaveDisplayMode`: leaving lands an in-progress drag, cancels a reorder, clears the selection and closes the sidebar), writes to the selected element's scale/rotation (`setLayerScaleRotation`: local only, or shipping the op too), collaboration presence (display-mode cursor + soft-lock outline drawn for dragged OR selected elements), remote drag smoothing via `advanceLayoutLerp` — the node-mode smoothstep scheme, cache force-rebuilt while animating, armed by OpExecutor past a normalized 0.005 threshold under animateMoves — the pixel-editor transfer flag and the pre-close drag flush. It owns no settings panel and draws no chrome: the full graph-editor sidebar closes the frame
- `MonitorScreen` 保留：节点图模式、`GraphEditor.Host` 管线、像素编辑器双击入口，并实现 `MonitorDisplayEditor.Host`（屏幕几何、BE、`sendOp`、玩家 UUID、`openPixelEditor`）。它向图编辑器答四项宿主能力：`supportsDisplayTools` / `displayToolsSource`（侧栏页的数据缝实现）、`canvasInput`（显示布局模式激活时交出画布输入的接管对象，其余时候为 null）与 `canStartPerfTest`（显示布局模式下为 false） / `MonitorScreen` keeps the node-graph mode, the `GraphEditor.Host` plumbing and the pixel-editor double-click entry, implementing `MonitorDisplayEditor.Host` (screen geometry, BE, `sendOp`, player UUID, `openPixelEditor`). It answers three host capabilities for the graph editor: `supportsDisplayTools` / `displayToolsSource` (the sidebar pages' data seam), `canvasInput` (the canvas-input takeover, handed over only while display-layout mode is active, null otherwise) and `canStartPerfTest` (false during display-layout mode)
- **显示布局模式的输入路由 / Display-layout mode's input routing**：模式不绕开图编辑器的守卫链，而是接管其中的「画布段」。`GraphEditor.mouseClicked` 在书签面板之后、图画布处理之前询问 `Host.canvasInput()`；`GraphKeyRouter` 在图名框的按键与字符之后、节点字段与画布序列引擎之前询问同一个接管。于是侧栏列的各道守卫（侧栏本体、图名框失焦、命名对话框、书签面板、终端、文件页、侧栏页、节点库搜索框）在显示布局模式里照图模式工作，轮到画布时交给显示编辑器——Esc 退出显示布局模式，其余按键与字符吞掉。其余宿主返回 null，零行为变更 / The mode does not bypass the graph editor's guard chain; it takes over its canvas stage. `GraphEditor.mouseClicked` asks `Host.canvasInput()` after the bookmarks panel and before the graph canvas's own handling, and `GraphKeyRouter` asks the same takeover after the graph-name box's keys and characters and before node fields and the canvas sequence engine. So the sidebar column's guards (the sidebar itself, graph-name blur, the name dialog, the bookmarks panel, the console, the Files page, the sidebar pages, the node-library search box) work in display-layout mode exactly as in graph mode, and the canvas turn goes to the display editor — Esc leaves the mode and every other key and character is swallowed. Other hosts answer null and are unchanged

### 显示器侧栏：方块页内的显示布局工具段与屏幕设置 / Monitor sidebar: the display-layout tools section inside the Block page and Screen Settings (docs/monitor-sidebar-tools-plan.md)

- 「显示布局」不占图标条：图标条在所有宿主上都是八项（`RailItem` 无 `DISPLAY`）。「方块」页在图模式下除 HUD 直控与「屏幕设置」入口外多一行「显示布局」；点它进入显示布局模式，同一页随即换装成工具段（`GraphSidebar.inlineTools()` 按模式惰性建页对象）。退出走工具段的「返回方块设置」行或 Esc，落回「方块」页（模式已退，页面换回图模式的机制行，侧栏保持展开）。显示布局模式只属于「方块」页：点图标条的任何面板（书签/节点库/文件/性能监视器/终端/设置）会先退出模式（工具段与显示画布收回），面板在图模式下打开（设置退模式后落回「方块」页再开）。这样「方块」图标始终是回到工具段的入口（打开别的浮窗挤走它之后，再点「方块」即可回来），不会出现「点常亮图标反而退出模式」的双义 / Display Layout takes no rail slot: the rail is eight items on every host (no `DISPLAY` in `RailItem`). In graph mode the Block page gains a Display Layout row beside the HUD toggle and the Screen Settings entry; clicking it enters display-layout mode and the same page turns into the tools section (`GraphSidebar.inlineTools()` builds the page object lazily from the mode). Leaving goes through the section's Back to Block row or Esc and lands on the Block page again (the mode is off, the graph-mode mechanic rows return, and the sidebar stays open). Display-layout mode belongs to the Block page only: clicking any rail panel (bookmarks, node library, files, performance monitor, terminal, settings) leaves the mode first (the tools section and the display canvas step back) and the panel opens over the graph editor (settings lands on the Block page before opening). The Block icon therefore always leads back to the tools section (after another flyout displaces it, click Block again), with no ambiguity about a lit item that would exit the mode
- 工具段 `DisplayToolsPanel` 一段全包：顶部「返回方块设置」与「屏幕设置」入口两行，中间图层列表占满（点击选中、拖拽排序、滚轮滚动；绘制与拖拽状态机在 `MonitorLayerPanel`；**上方 = layerIndex 更高 = 画布最前**，画布按 `compareDrawOrder` 升序从后往前画，与世界/HUD 渲染同序），页底钉选中元素的缩放/旋转两行（`MonitorSliderRow`：滑块在左、精确输入在右，双向同步）。缩放/旋转即时生效：拖动中只改本地值并 bump 代际让画布重建，松手、回车、换选中、点到页外或离开页面时才发 `SET_DISPLAY_LAYOUT`；无选中、或元素被队友占用时两行置灰 / The tools section `DisplayToolsPanel` holds everything: Back to Block and Screen Settings rows at the top, the layer list filling the middle (click to select, drag to reorder, wheel to scroll; drawing and the drag state machine live in `MonitorLayerPanel`; **the top row is the higher layerIndex and the front-most**, and the canvas draws back to front through `compareDrawOrder`, the same order as the world / HUD renderers), and the selected element's scale/rotation rows pinned at the foot (`MonitorSliderRow`: slider left, exact field right, two-way synced). Scale and rotation apply at once — a moving slider only changes the local value and bumps the graph generation so the canvas rebuilds, and the `SET_DISPLAY_LAYOUT` op ships on release, Enter, a selection change, a click outside the page or leaving the page; both rows grey out with no selection or while a teammate holds the element
- 「方块」页在全息显示器宿主的图名下有 1 + 2 行机制行：HUD 模式直控（点击立即发包）与「屏幕设置」「显示布局」两个入口；「显示布局」进入模式并让该页换装。侧栏的机制行数按宿主给——直控行与入口行各算（雷达 2 + 2，显示器 1 + 2）——第三方附属的设置入口行排在其后 / The Block page carries 1 + 2 mechanic rows under the graph name on monitor hosts: the HUD-mode direct toggle (ships at once) and the Screen Settings / Display Layout entries; Display Layout enters the mode and turns the page into the tools section. The sidebar counts a host's mechanic rows per host — direct toggles and entries separately (radar 2 + 2, monitor 1 + 2) — and the third-party settings entry rows follow them
- 屏幕设置页 `MonitorSettingsPage`：页顶钉 3D 线框预览，下方是分「尺寸 / 位置 / 姿态」三段的九行滑块，末行虚像缩放（值域、步进与刻度映射单源在 `MonitorSettingsMath`），页底取消/应用。草稿制：只有「应用」发 `MonitorSettingsPacket`（协议不变，整组 10 字段），草稿的宽/长经数据缝覆写 2D 画布比例；取消/应用/返回回打开它的那一页（「方块」页或工具页） / The Screen Settings page `MonitorSettingsPage` pins the wireframe 3D preview at the top, lays the nine slider rows out in three groups (size / position / attitude) closed by the virtual-image scale row (ranges, steps and tick mapping single-sourced in `MonitorSettingsMath`), and pins Cancel/Apply at the foot. Draft-based: only Apply ships `MonitorSettingsPacket` (protocol unchanged, all ten fields), the draft's width/length override the 2D canvas's aspect through the seam, and Cancel/Apply/Back return to the page that opened it (the Block page or the tool page)
- 3D 预览 `MonitorScreenPreview`：方块底座、草稿姿态的屏幕线框（含内容内缩框）、方块中心到屏幕中心的引导线、底面参考网格；HUD 模式换玻璃配色并多一圈按虚像缩放放大的虚像框。屏幕位姿由纯函数 `screenFrame` 单源给出，`MonitorScreenPreviewTest` 对照世界渲染器位姿公式的手工转写逐元素校验；取景按 2 格台阶跳档，线宽按像素归一。粗线 / 线框盒 / 参考网格图元住在 `WireframePrimitives`（自雷达渲染器原样迁出，两种预览与雷达世界渲染共用）/ The 3D preview `MonitorScreenPreview` draws the block base, the screen outline in the draft pose with its content inset, the guide line from the block centre to the screen centre and the ground reference grid; HUD mode switches to the glass colour and adds a frame scaled by the virtual image. One pure function, `screenFrame`, gives the screen pose, and `MonitorScreenPreviewTest` checks it element by element against a by-hand transcription of the world renderer's pose math; framing steps in 2-block buckets and strokes are normalised to pixels. The thick-line / wire-box / reference-grid primitives live in `WireframePrimitives` (moved verbatim out of the radar renderer; both previews and the radar's world rendering share them)
- 数据缝 `DisplayToolsSource`（与 `RadarSettingsSource` 同构）：页只持草稿与控件状态，读取与提交都经 `MonitorScreen` 上的实现；屏幕几何以 `MonitorScreenGeometry` 值类型整组传递（住 `client` 根包，渲染器与编辑器都朝它引，不让渲染器反向依赖编辑器包）；提交走既有设置包，不做乐观改写 / The data seam `DisplayToolsSource` (same shape as `RadarSettingsSource`): pages hold only drafts and control state, and both reads and submissions go through the implementation on `MonitorScreen`; screen geometry travels as the `MonitorScreenGeometry` value type (in the `client` root package so the renderer and the editor both point at it, with no renderer → editor dependency), and submissions ride the existing settings packet with no optimistic local write
- 画布让位：显示画布矩形由纯函数 `DisplayLayoutGeometry.area` 给出——浮窗左缘以内、四周留边、保持屏幕比例并居中；右缘取 `GraphSidebar.flyoutLeftEdge()`，渲染与命中同一份几何。性能面板的「开始」在显示布局模式下置灰（`Host.canStartPerfTest`） / Canvas yielding: the pure `DisplayLayoutGeometry.area` gives the display canvas's rect — the largest screen-aspect rectangle inside the room left of the open flyout, margins all round, centred; its right edge is `GraphSidebar.flyoutLeftEdge()`, one geometry for render and hit-testing. The perf panel's Start greys out during display-layout mode (`Host.canStartPerfTest`)

### 功放电脑侧栏：监听音频页 / Amplifier computer sidebar: Monitor Audio page (docs/amplifier-monitor-sidebar-plan.md)

- 「方块」页在功放电脑宿主上多一行「监听音频节点」入口（机制行数：直控 0 + 入口 1），打开 `Section.AMPLIFIER_MONITOR` 页：第一行「自动（图最上方）」，其后每个 MUSIC 节点一行（曲名，空则未命名），生效行高亮（悬空编号回落时高亮自动）；点行即时发 `AmplifierSettingsPacket`（无草稿），Esc 或页底「返回」按钮回「方块」页。候选排序与解析单源在 `graph/MusicMonitorTargets`（MUSIC 节点，y 升序、id 决胜；指定有效优先，否则回落最上），侧栏页与盖子频谱取数同源。页对象 `AmplifierMonitorPanel` 经 `AmplifierMonitorSource` 读数与提交；画布上的按钮、浮层、滚动状态与四类输入覆写全部退役。 / The Block page gains a Monitor Audio Node entry on amplifier hosts (0 direct + 1 entry) opening `Section.AMPLIFIER_MONITOR`: the first row is Auto (graph topmost), then one row per MUSIC node (song name, or untitled), with the effective row highlighted (a dangling pin highlights Auto); a row click ships `AmplifierSettingsPacket` at once (no draft) and Esc or a Back button at the page foot returns to the Block page. Candidate ordering and resolution are single-sourced in `graph/MusicMonitorTargets` (MUSIC nodes, y ascending with an id tie-break; a valid pin wins, otherwise the topmost), shared by the sidebar page and the lid spectrum tap. The page object `AmplifierMonitorPanel` reads and submits through `AmplifierMonitorSource`; the canvas button, panel, scroll state and the four input overrides all retire.

---

## 5. `compat/` — Sable 兼容层 / Sable Compat Layer

P2-19 起 `SableReflection` 已退役，全仓统一为**编译期直连 + `ModList` / 延迟加载隔离**（只解析 `SubLevelContainer.getContainer(Level)` 重载，专用服务器安全；无 Sable 时 fail-soft，由 `SableAbsenceTest` 锁定）。
/ Since P2-19 `SableReflection` is retired; all Sable access uses compile-time direct calls behind `ModList` / lazy-holder guards (resolving only `SubLevelContainer.getContainer(Level)` for dedicated-server safety; fail-soft without Sable, pinned by `SableAbsenceTest`).

| 类 / Class | 功能 / Function |
|----|------|
| `SableAccess.java` | **编译期桥** — `SubLevelContainer.getContainer(Level)` / `getAllSubLevels`（`isClientSide` + `ModList.isLoaded("sable")` 守卫）/ Compile-time bridge entry point |
| `SablePoseHelper.java` | 子世界欧拉角提取、BE 查找与 Sable 感知可达性检测 / Sub-level Euler extraction, BE lookup and Sable-aware reachability |
| `SensorAttitudeMath.java` | 计算传感器的俯仰角与滚转角 / Compute sensor pitch and roll |
| `ArPanelSableMath.java` | AR 图面板 Sable 跟随纯数学内核（含旋转中心与 `scale` 的正逆变换、含滚转四元数、局部三轴 `[min, max+1]` 判定与重叠确定性择一，零 MC/Sable 依赖）/ Pure-math core for AR panel Sable following (pivot/scale transforms, roll quaternion, `[min, max+1]` local test, deterministic overlap) |
| `ArPanelAnchorCodec.java` | AR 图面板局部锚点与完整朝向的纯 NBT 双精度编解码器（零 MC `Entity` 依赖，防 ±20M plotgrid float32 漂移）/ Pure double-precision NBT codec for AR panel anchors and orientations (no MC `Entity` dependency) |
| `ArPanelAnchorStateMachine.java` | AR 图面板锚定生命周期纯状态机（拖动暂停、加载宽限、`UNLOADED`/holding 休眠保留与 `REMOVED`/缺席回落）/ Pure anchor lifecycle state machine (drag pause, load grace, unload/holding sleep, removal/absence fallback) |
| `ArPanelSableBridge.java` | AR 图面板 Sable 1.2.2 / companion 1.6.0 延迟加载桥（小世界盒 `getAllIntersecting` 初筛 + 共用 `BOUND_EPS` 局部三轴 `[min, max+1]` 闭区间、UUID O(1) 查表、服务端 `logicalPose()` 跟随、客户端 `lastPose() → logicalPose()` `lerp`+`slerp` 插值且禁 `renderPose`、`SubLevelObserver` 区分 `REMOVED`/`UNLOADED`；外层零 Sable 引用）/ Lazily loaded Sable 1.2.2 / companion 1.6.0 bridge for AR panels |
| `ControlSeatBlockEntitySable.java` | 座椅实体 yaw 追踪子世界旋转（`BlockEntitySubLevelActor`）/ Seat entity yaw tracks sub-level rotation |
| `RadarBlockEntitySable.java` | 雷达子层级扫描 / Radar sub-level scanning |
| `SensorBlockEntitySable.java` | 姿态传感器读取 logicalPose 四元数 / Read logicalPose quaternion |
| `MonitorBlockEntitySable.java` | 全息显示器子世界适配 / Holographic monitor sub-level adapter |

### `entity/` — 实体 / Entities

- `ControlSeatEntity` — 控制座椅隐形乘客实体（`noSave`）。
- `ArPanelEntity` — AR 图面板世界实体（持久化，图身份 `(level, graphPos)`）：支持世界锚定与 Sable 结构锚定（UUID + 双精度局部坐标 + 含滚转局部/世界四元数 NBT & `SynchedEntityData`），服务端每 tick 经 `ArPanelSableBridge` O(1) 跟随，客户端经 `ArPanelPoseTracker` 按本地 `logicalPose()` 平滑，渲染与点击/头栏/拖动共用 `arDisplayBasis()` 与 `arDisplayX/Y/Z()`。

---

## 6. `mixin/` — Mixin 注入 / Mixin Injection

| 类 / Class | 目标 / Target | 功能 / Function | 配置 / Config |
|----|------|---------|------|
| `LocalPlayerMixin.java` | `Entity.turn()` | 摇杆抑制 + 鼠标增量导出（HEAD 拦截）/ Joystick suppression + raw mouse delta export | `create_schematic_compute.mixins.json` (client) |
| `SoundManagerAccessor.java` | `SoundManager` | accessor：直取 `SoundEngine`（音频引擎通道自愈链入口）/ Accessor: reach the `SoundEngine` | `create_schematic_compute.mixins.json` (client) |
| `SoundEngineAccessor.java` | `SoundEngine` | accessor：直取 `ChannelAccess`（STREAMING 声部挂 `CscAudioStream`）/ Accessor: reach `ChannelAccess` to attach `CscAudioStream` to a STREAMING voice | `create_schematic_compute.mixins.json` (client) |
| `CreativeModeInventoryScreenAccessor.java` | `CreativeModeInventoryScreen` | accessor：读静态 `selectedTab`（搜索态原版切到全局搜索 tab，兼作非搜索守卫）/ Accessor: read the static `selectedTab` (vanilla swaps it to the global search tab in search mode — doubles as the not-searching guard) | `create_schematic_compute.mixins.json` (client) |
| `CreativeModeInventoryScreenMixin.java` | `CreativeModeInventoryScreen.render()`, `removed()` | 物品格之后、提示框之前绘制，关屏暂停。 / Draw between the grid and tooltips and pause on close. | `create_schematic_compute.mixins.json` (client) |
| `ItemPickerMenuMixin.java` | `ItemPickerMenu.scrollTo()`, `getScrollForRowIndex()` | 只给 CSC 页的菜单副本垫行，刷新时先排版再换算滚动位置。 / Pad only CSC's menu copy before calculating scroll positions. | `create_schematic_compute.mixins.json` (client) |
| `SpriteContentsMixin.java` | `SpriteContents.createTicker()` | 捕获动画 Ticker 进 duck 字段（以公开 `SpriteTicker` 接口持有，包私有的 `$Ticker` 不出 mixin 层）/ Captures the animation ticker into a duck field (held as the public `SpriteTicker` — the package-private `$Ticker` never leaves the mixin layer) | `create_schematic_compute.mixins.json` (client) |
| `SpriteContentsTickerMixin.java` | `SpriteContents$Ticker.tickAndUpload()` | HEAD 可取消注入：暂停 = 整个 tick 跳过（帧停原地，省无谓重传）；不用 WrapOperation 包 `frame` 写——MixinExtras 要求字段写处理器显式捕获 owner 实例，而 `SpriteContents$Ticker` 包私有不可引用（实机实证：validateParams 拒载 → 渲染线程死于资源重载 → 窗口永久冻结）/ Cancellable HEAD injection: pause skips the whole tick (frame frozen, no wasteful re-upload); deliberately not a WrapOperation over the `frame` write — MixinExtras demands the field-write handler capture the owner instance explicitly, and `SpriteContents$Ticker` is package-private/unreferencable (live-verified: validateParams refuses → render thread died mid resource-reload → window froze forever) | `create_schematic_compute.mixins.json` (client) |
| `RotationPropagatorMixin.java` | Create `RotationPropagator` | 变速器 `getConveyedSpeed` 语义接入转速传播链 / Lets the transmission's conveyed-speed semantics ride kinetic propagation | `create_schematic_compute.mixins.json` (common) |
| `ControlSeatCameraMixin.java` | Sable 相机 | 禁用 Sable 相机旋转防双重旋转 / Disable Sable camera rotation to prevent double-rotation | `create_schematic_compute.sable.mixins.json` (`required:false`) |

`duck/`（`SpriteContentsDuck` / `SpriteTickerDuck`，2 个纯接口、不注册 mixin，**故意住在 mixin 包外**——mixin JSON 声明的包内未声明类不可被生产代码先于 mixin 应用直接加载，`CreativeTabBanner` 先于 `SpriteContentsMixin` 类加载即炸（实机实证）；duck 是被 mixin 实现的普通接口，包外两种加载序都合法）：给 `SpriteContents` / 动画 Ticker 挂 `csc$` 缝隙方法，供 client 侧创造横幅调用。/ `duck/` (`SpriteContentsDuck` / `SpriteTickerDuck`, two plain interfaces not registered as mixins — **deliberately outside the mixin package**: undeclared classes inside the mixin JSON's package cannot be classloaded directly by production code before their mixin is applied, and classloading `CreativeTabBanner` before `SpriteContentsMixin` applied crashed the client (live-verified); a duck is a plain interface a mixin implements, so outside the package both load orders are legal) adds the `csc$` seams on `SpriteContents` / the animation ticker for the client-side creative banner.

---

## 数据流 / Data Flows

### 单 tick 求值周期 / Single-Tick Evaluation Cycle

```
ServerLevel.tick()
  → FormulaCompute.beginTick()     [ServerTickEvent.Pre:轮转 N_heavy_prev、清 dedup 表]
  → CustomNodeCompute.beginTick()  [ServerTickEvent.Pre:轮转独立池挂起计数（公开 API 波 1）]
  → BE.tick()
    → ensureBusRegistered()        [首 tick 注册 BUS；每 tick 收敛 BUS_IN 频段到频道定义（issue #15），
                                    变化才经 BusBandSyncPacket 下发；无已加载发布方的频道跳过 / first-tick
                                    registration; per-tick BUS_IN band convergence, shipped via
                                    BusBandSyncPacket only on change; publisher-less channels skipped]
    → recoverConflictedChannels()  [每 tick / every tick]
    → graphChanged()? → recompileEvaluatorFull()   [Blueprint / ProgramComputer / Radar / Sensor / ControlSeat]
                      → recompileEvaluatorLight()  [Monitor / SpeedProxy]
    → evaluator.evaluate(inputs, pidState, dt)
      → topo order → eval(node) → outputs
        └ FORMULA:dedup 查表 → 未命中 → 解释器(刀5:循环边界挂起/续算、emit-on-done)
    → saveDebugTimes(runtimeState) [服务端持久化 / server persistence]
    → broadcastEvalSnapshot()
      → ClientboundGraphEvalPacket → tracking clients
```

> 刀5 挂起时 FORMULA 输出冻结（emit-on-done），主图和封装的进度分别经 `EvalSnapshot.formulaSpreads` 与 `subFormulaSpreads` 同步客户端渲染进度条。
> / On knife-5 suspension the FORMULA outputs stay frozen (emit-on-done); the main and child progress bars use `EvalSnapshot.formulaSpreads` and `subFormulaSpreads`, respectively.

### 音频链（每 tick / Audio Chain, per tick）

功放电脑在主图发布音频，音响在主图读取对应的总线频段或私有信号。封装子图通过封装输入和输出传递音频。下图中的功放、整形和声道拆分均可省略。
/ The amplifier publishes audio from its root graph. The speaker reads the matching bus band or private signal in its root graph. Subgraphs pass audio through encapsulation ports. Gain, shaping and channel splitting are optional.

```
服务端功放电脑 / Server-side Amplifier Computer
  MUSIC → [AMP] → [WSHAPE] → [CHANNEL]
    ├─ BUS_OUT     → key = bandKey(channel, band)
    └─ PRIVATE_OUT → key = signalName
  → AudioBands.PORT.publish(key, ref, gameTick, owner)

服务端音响 / Server-side Speaker
  BUS_IN / PRIVATE_IN → AudioBands.PORT.get(consumer, key, nowTick)
    → SPEAKER_PLAY → SpeakerSink
      ① 停止标志 / Stop marker → stopPlayback() → MusicStopPacket
      ② 有音符时 / With notes → play(events, gain, waveCurves) → NoteEventPacket

客户端 / Client
  CscAudioEngine → AudioMixer → CscAudioStream → OpenAL
```

`MusicTransport` 提前 2 秒展开音符。停止标志和新音符同刻到达时，音响先发停止包，再发音符包。客户端用发送刻和音符延迟安排起音，按音响位置和停止刻取消尚未混出的旧声部。`CscAudioStream` 每次最多回填 80 毫秒的立体声采样。
/ `MusicTransport` schedules notes two seconds ahead. When a stop marker and new notes arrive together, the speaker sends the stop packet first. The client uses the dispatch tick and note delay to schedule each note. It cancels unrendered voices by speaker position and stop tick. Each `CscAudioStream` refill provides up to 80 ms of stereo samples.

### 编辑操作流程 / Edit Operation Flow

```
Client A 编辑节点 / edits node
  → GraphEditor → emitOp(GraphOp)
  → GraphEditOpPacket C→S
    → SablePacketHelper.isWithinReachableRange()  [128 格 / blocks]
    → EditSessionRegistry.getEditors()             [编辑会话 / session member]
  → EditSessionRegistry.applyOp()
    → OpExecutor.apply(graph, op)
    → 广播 / broadcast GraphEditOpSyncPacket → 其他编辑器 / other editors → onRemoteOp()
    → ACK / ack GraphEditAckPacket → 发起者 / originator → handleAck()
```

### BUS 频道生命周期 / BUS Channel Lifecycle

```
loadAdditional()/onLoad() → registerBusChannels() → registerChannels()
  → SignalBus.registerChannel(name, map, owner)
    → CHANNELS.putIfAbsent → ChannelEntry(map, owner, refCount=1)
  → n.busConflict = !ok

recompileEvaluatorFull()  [Light 路径同流程 / the Light path follows the same flow]
  → unregisterRemovedBusOutNodes()  [通过 lastBusOutKeys 检测移除 / detect removals]
  → reRegisterChannels(graph, oldGraph)
    → 移除的节点 / removed: unregisterChannel() → refCount-- → zero? → remove + clearBus
    → 保留的节点 / kept: updateChannel()       [不改变 refCount / refCount unchanged]
    → 新增的节点 / new: registerChannel()      [首次注册 / first registration]
  → snapshotBusOutKeys()  [保存当前快照 / save current snapshot]

loadHostNBT()（世界加载 / 存档恢复）
  → NodeGraph.load + rs.onLoad
  → graph.bumpGeneration() + lastGraphGeneration = -1 [下一 tick 重编译 / next-tick recompile]

GraphSaveRequestPacket（issue #17：仅坐标，不替换图）
  → applyCompileReset() [GATE/T_FLIPFLOP/LATCH 当前态回归初始态，含子图]
  → 环检测 + markDirtyAndSyncGraph() [落盘 + flagFullSync]

onChunkUnloaded / setRemoved
  → cleanupBusChannels()  [清空 BusBandSync / clear band syncs]
  → unregisterBusChannels()
    → unregisterChannel() → refCount-- → refCount==0 → CHANNELS.remove() + clearBus()
```
