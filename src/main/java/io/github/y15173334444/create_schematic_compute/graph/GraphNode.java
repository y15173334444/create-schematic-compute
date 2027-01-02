package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 图中的单个节点实例。 / A single node instance in the graph. */
public class GraphNode {

    private static final Logger LOGGER = LoggerFactory.getLogger(GraphNode.class);
    public int id;
    public NodeType type;
    /** 自定义节点的稳定字符串 id（{@code "modid:node_id"}，公开 API 波 1）；内置节点恒为
     *  null。形状（引脚/参数/标题）查 {@link CustomNodeRegistry#get} —— 提供方缺席时
     *  {@code type} 仍是 CUSTOM 哨兵而 schema 解析失败，节点按降级占位壳运作（图不损）。
     *  <p>A custom node's stable string id ("modid:node_id", public-API wave 1); always null
     *  for built-in nodes. The shape (pins/params/title) resolves via
     *  {@link CustomNodeRegistry#get} — with the provider absent, {@code type} stays the
     *  CUSTOM sentinel while the schema lookup fails and the node runs as a degraded
     *  placeholder shell (the graph survives).</p> */
    public String customId;
    /** 自定义节点的求值运行态（transient，懒创建；处置梯子记账——见
     *  {@link CustomNodeRunState}）。持久化面不携带（运行期安全态）。
     *  The custom node's evaluation run-state (transient, lazy; the escalation ladder's
     *  accounting — see {@link CustomNodeRunState}). Never persisted (runtime safety state). */
    public transient CustomNodeRunState customRun;
    /** 自定义节点 TEXT 参数存储（key → 文本；公开 API 波 1 批 C）。随节点 NBT 持久化
     *  （键 "ctp"）；懒创建。TEXT 控件的编辑经 SET_CUSTOM_TEXT op（执行器按 schema
     *  校验 kind==TEXT），求值回调经 {@code api.CustomNodeContext#textParam} 读取。
     *  占位节点只提供只读文本，保存时仍以原始 NBT 为准。
     *  Custom-node TEXT param storage (key → text; wave 1 batch C). Persisted with the
     *  node NBT (key "ctp"); created lazily. Edited via the SET_CUSTOM_TEXT op (the
     *  executor validates kind==TEXT against the schema) and read through
     *  {@code api.CustomNodeContext#textParam}. On placeholders this map is read-only,
     *  and saves still use the original NBT. */
    public java.util.Map<String, String> customTextParams;
    public float x, y;
    public float[] params;           // 数值参数（常量值、kp、ki 等）/ numeric parameters (const value, kp, ki, etc.)
    public ItemStack[] itemParams;   // 物品参数（频率堆）/ item parameters (frequency stacks)
    public String signalName = "";   // PRIVATE_IN/OUT 节点的总线名称 / bus name for PRIVATE_IN/OUT nodes
    public java.util.List<String> signalBands = new java.util.ArrayList<>(); // BUS/BUS_OUT 的频段名称 / band names for BUS/BUS_OUT
    /** 动态引脚的**声明载荷类型**表（与 signalBands 平行，缺省全 FLOAT）：BUS_IN/BUS_OUT 逐频段、
     *  PRIVATE_IN/PRIVATE_OUT 单元素（= 频道声明类型）。NBT 键 "bandTypes"。
     *  <p>槽位 {@code null} = 载入时类型码解析不到（新版本码/损坏存档），按「解析不到即剪」
     *  剪除该槽位的触点连线后<b>自愈</b>为 FLOAT（{@link NodeGraph#rebuildInputCache}）；
     *  {@link #bandType} 对 null 槽位读取侧降 FLOAT，保证求值/渲染不断档。</p>
     *  Declared payload types for the dynamic pins (parallel to signalBands, FLOAT by
     *  default): per-band for BUS_IN/BUS_OUT, single-entry for PRIVATE_IN/PRIVATE_OUT
     *  (= the channel's declared type). NBT key "bandTypes".
     *  <p>A {@code null} slot = its type code was unparseable at load (a newer version's
     *  code / a corrupt save): wires touching the slot are cut ("unresolvable → prune")
     *  and the slot self-heals to FLOAT in {@link NodeGraph#rebuildInputCache};
     *  {@link #bandType} degrades null slots to FLOAT at read so evaluation and
     *  rendering stay operational.</p> */
    public java.util.List<PinType> bandTypes = new java.util.ArrayList<>();
    /** BUS_OUT 内部 band→value 映射。注册到 SignalBus.CHANNELS 后，此引用与全局表共享，求值写入立即可见。
     *  BUS_OUT internal band→value map. Once registered with SignalBus.CHANNELS,
     *  this reference is shared with the global table — eval writes are immediately visible. */
    public java.util.Map<String, Float> busInternalMap;
    /** 运行时标记：此发布节点（BUS_OUT / PRIVATE_OUT）的频道名被另一个 owner 占用
     * （registerChannel / registerPrivateChannel 返回 false）——冲突方不写值、不算定义。
     *  Runtime flag: this publisher's (BUS_OUT / PRIVATE_OUT) channel name is taken by another
     *  owner (registerChannel / registerPrivateChannel returned false) — a conflicted node
     *  writes no values and defines nothing. */
    public boolean busConflict;
    /** 冲突持续 tick 数，用于 recoverConflictedChannels 的超时机制。
     *  Number of ticks this node has been in conflict, used by recoverConflictedChannels timeout. */
    public int busConflictTicks = 0;
    /** 运行时标记（transient，不进 NBT）：此节点的音频发布与另一发布方同名冲突（AudioBands 冲突纪律）——
     *  冲突双方旗标同亮、频道整体静默；每 tick 由求值器按发布返回值重算，持久化只会带进陈旧值。
     *  Runtime flag (transient): this node's audio publish collides with another publisher on
     *  the same band name — both sides flag and the band serves silence; recomputed per eval
     *  tick from the publish result, so persisting would only carry stale state. */
    public boolean audioConflict;
    /** 频段列表是否已变更（用于避免每 tick 重复调用 registerBands）。
     *  Whether the band list has changed (avoids redundant registerBands calls per tick). */
    public boolean bandsDirty = true;
    public String formula = "";      // FORMULA 节点的公式表达式 / formula expression for FORMULA node
    public int dynamicInputCount = 0; // FORMULA 节点的动态输入数 / dynamic inputs for FORMULA node
    public int dynamicOutputCount = 1; // FORMULA 节点的动态输出数 (v1.2+) / dynamic outputs for FORMULA node (v1.2+)
    public List<String> outputLabels = null; // FORMULA 节点的 @output 名称（延迟解析）/ @output names for FORMULA node (lazy-parsed)
    public transient FormulaParser.ScriptParseResult cachedScript = null; // 缓存的解析结果 / cached parse result
    // ── 刀5:挂起-lite 收敛态(transient,存盘丢弃;generation/sourceFormula 变更即作废)──
    // Knife 5: suspend-lite convergence state (transient; invalidated by generation/sourceFormula change)
    public transient FormulaInterpreter.Carrier formulaCarrier = null; // 跨 tick 收敛态 / cross-tick convergence state
    public transient float formulaSpreadProgress = 0f;                 // 渲染态进度:0..1,-1 不定 / render progress
    public transient boolean formulaShedWarned = false;                // MAX_ITER shed 已告警一次 / shed warned once per formula
    public transient int formulaDeadlineStreak = 0;                    // K6:连续超 deadline 的 tick 数(仅节点自身超份额时计数) / K6: consecutive deadline-overflow ticks (only when the node itself outlives its slice)
    public transient double formulaFrozenBudgetMs = 0.0;               // K6:deadline 冻结时的预算值(调大即自动解冻;0=MAX_ITER 冻结/未冻结,与预算无关) / K6: the budget at deadline-freeze time (raised budget thaws; 0=MAX_ITER freeze or none, budget-independent)
    // ── R3 native 路径节点态（字节 carrier 表示;与 formulaCarrier 对象态互斥——
    //    AVAILABLE 是进程级静态,同一节点永不跨路径,两态不转换。§4.7-3）──
    // R3 native-path node state (byte-carrier representation; mutually exclusive with
    // the formulaCarrier object state — AVAILABLE is process-static, a node never
    // crosses paths, the two states never convert. §4.7-3).
    public transient int formulaNativeSlot = -1;          // native 节点态槽位(-1=未分配) / native node-state slot (-1 = unallocated)
    public transient int formulaNativeStatus = 0;          // 上次批量面状态码(挂起性镜像:1/4=挂起中) / last batch-face status (1/4 = suspended)
    public transient float[] formulaNativeFrozen = null;   // spread 期间冻结输入快照 / frozen input snapshot during the spread
    public transient boolean formulaNativeDone = false;    // emit-on-done(输入未变整节点跳过) / emit-on-done (skip while inputs unchanged)
    public transient java.util.List<FormulaParser.FormulaIssue> formulaIssues = null; // 客户端校验问题 (client-side validation issues)
    // Display node fields (Monitor block)  /  显示节点字段（Monitor 方块）
    public String displayText = "";               // TEXT 节点内容 / TEXT node content
    public int layerIndex = 0;                     // 显示编辑器中的 z 序（越高越靠前）/ z-order in display editor (higher = front)
    public int sortB = 0;                          // 图编辑器中的 B 层 z 序（越高越靠前）/ B-layer z-order in graph editor (higher = front)
    public int textColor = 0;                      // ARGB 文字颜色（0 = 使用类型默认）/ ARGB text color (0 = use type default)
    public int[] imagePixels;                      // IMAGE 节点：ARGB 像素（延迟分配，尺寸=imageWidth×imageHeight）/ IMAGE node: ARGB pixels (lazy, size=imageWidth×imageHeight)
    /** 像素内容版本号（transient，不入 NBT）：**原位**改写像素的路径（像素编辑器的
     *  paintBrush / floodFill——不换数组引用、不 bump 图代际）必须递增，供渲染侧的
     *  逐像素 mesh 缓存做 O(1) 新鲜度判定；换引用的路径（op 应用 / undo/redo / 切帧）
     *  无需递增（引用比较已覆盖）。
     *  Pixel-content version (transient, never in NBT): paths that mutate the pixels
     *  **in place** (the pixel editor's paintBrush / floodFill — no reference change, no
     *  graph-generation bump) must increment this so the renderer's per-pixel mesh cache
     *  can judge freshness in O(1); reference-replacing paths (op application, undo/redo,
     *  frame switch) need not bother (the reference compare already covers them). */
    public transient int imagePixelsVersion = 0;
    public int imageWidth = 16, imageHeight = 16;  // IMAGE 节点画布尺寸（默认 16×16，可长方形 1..32）/ IMAGE canvas size (default 16×16, rectangular 1..32 allowed)
    public java.util.List<int[]> imageSequenceFrames; // IMAGE_SEQUENCE 帧（延迟分配）/ IMAGE_SEQUENCE frames (lazy)
    /** MUSIC 节点：NBS 曲目数据（IMAGE 像素同款数据面，直存节点 NBT）。MVP 空曲默认分配。
     *  MUSIC node: NBS song data (IMAGE-pixel-style data plane, stored in node NBT). */
    public NbsSong song;
    public float layoutX = 0.5f, layoutY = 0.5f;  // 显示区域中的归一化 [0,1] 坐标 / normalized [0,1] position in display area
    public float displayScale = 1.0f;              // 大小倍数 / size multiplier
    public float displayRotation = 0f;             // 旋转角度（度）/ rotation (degrees)
    /** 每单位信号移动量（归一化坐标），默认每1信号移动1%宽度。
     *  Movement per unit signal (normalized coordinates), default 1% width per 1 signal. */
    public float moveScale = 0.01f;
    /** Comment 节点字段 / Comment node fields */
    public float commentWidth = 160;      // 默认宽度（图空间像素）/ default width in graph-space pixels
    public float commentHeight = 100;     // 默认高度（图空间像素）/ default height in graph-space pixels
    public int commentBgColor = 0xFFFFF8E7;    // 背景色，默认米色 / background color, default cream
    public int commentBorderColor = 0xFFE6D8B0; // 边框色，默认浅棕 / border color, default light brown
    public int commentTextColor = 0xFF333333;   // 文字色，默认深灰 / text color, default dark gray
    public transient int commentScrollOff = 0;  // 垂直滚动偏移（UI 状态，不持久化）/ vertical scroll offset (UI state, not persisted)
    // Remote move interpolation (for smooth multiplayer drag)  /  远程移动插值（多人拖动平滑过渡）
    // 仅用于没有临场预览的离散移动，按客户端单调时钟计时。
    // Client monotonic timestamps for discrete moves without a live preview.
    public transient long remoteMoveStartNs, layoutMoveStartNs;
    public transient float remoteLerpT = 1f;
    public transient float remoteStartX, remoteStartY, remoteTargetX, remoteTargetY;
    // 显示布局的远端拖拽平滑（SET_DISPLAY_LAYOUT）——与上方节点 x/y 的 remote* 同一套 smoothstep。
    // Display-layout remote drag smoothing (SET_DISPLAY_LAYOUT) — the same smoothstep scheme
    // as the node x/y remote* fields above.
    public transient float layoutLerpT = 1f;
    public transient float layoutStartX, layoutStartY, layoutTargetX, layoutTargetY;

    // ── 曲线控制点（DEBUG_SIGNAL_GEN / AMP / WSHAPE；持久化，多人协作同步）──
    // Control points for the curve nodes; persisted, synced via SET_CTRL_POINTS.
    // X 固定排序递增（0~1），Y 含义随类型（DEBUG=信号值；AMP=输出力度；WSHAPE=输出幅度）。
    // 默认两点：DEBUG (0,0)→(1,0)（零信号）；AMP/WSHAPE (0,0)→(1,1)（恒等）。
    public float[] curveX = new float[]{0f, 1f};
    public float[] curveY = new float[]{0f, 0f};
    /** 本节点是否携带可编辑曲线（DEBUG_SIGNAL_GEN 手动曲线 / AMP 力度曲线 / WSHAPE 整形曲线）。
     *  Whether this node owns an editable curve. */
    public boolean isCurveNode() {
        return type == NodeType.DEBUG_SIGNAL_GEN || type == NodeType.AMP || type == NodeType.WSHAPE;
    }
    // 自定义公式编译缓存（避免每 tick 重新编译）
    public transient java.util.List<Object> debugFormulaRpn;
    // ── F13: DEBUG_SIGNAL_GEN 公式编译/求值失败告警标记（transient，不持久化）──
    // F13: DEBUG_SIGNAL_GEN formula compile/eval failure warn marker (transient, not persisted).
    // 失效键 = 告警时的脚本文本：脚本变化后允许重新告警（对齐 formulaShedWarned 的
    // "编辑即复位"口径，但 DEBUG 公式的编辑没有 ensureScriptParsed 这类集中失效点，
    // 故显式记录告警时的脚本作为失效键，而不是靠单一复位调用点）。
    // Invalidation key = script text at warn time: editing the formula re-arms the warning
    // (aligned with formulaShedWarned's "reset on edit" policy — but DEBUG formula edits have
    // no central invalidation point like ensureScriptParsed, so the warned script is recorded
    // explicitly as the invalidation key instead of relying on a single reset call site).
    public transient boolean debugFormulaCompileWarned = false;
    /** 告警时的脚本文本（失效键）。 / Script text at warn time (the invalidation key). */
    public transient String debugFormulaWarnedScript = null;

    // ── DEBUG_PROBE 历史采样（transient，不序列化）──
    // Ring buffer of recent samples; transient, not serialized.
    public transient float[] probeHistory = new float[100];
    public transient int probeHead = 0;
    public transient int probeCount = 0;
    public transient boolean probeFrozen = false;

    // ── MOUSE_JOYSTICK absolute-mode stick accumulator (transient, per-node) ──
    // 绝对值模式摇杆累加器（transient，每节点独立）
    public transient float runtimeStickX = 0, runtimeStickY = 0;

    /** 封装节点的嵌套子图（非该类型则为 null）。/ Encapsulation node's nested sub-graph (null for other types). */
    public NodeGraph subGraph;

    /** 仅封装 I/O 使用。由子图的内线派生，父图读取同一值，不另存声明。
     *  Derived from internal wires on the child I/O nodes. Parent pins read this same value. */
    transient PinType encapType = PinType.EMPTY;

    private PinType subPinType(NodeType kind, int index) {
        var pins = getSubNodes(kind);
        return index >= 0 && index < pins.size() ? pins.get(index).encapType : PinType.EMPTY;
    }

    private String encapPinId() {
        return PinId.format(encapType, String.valueOf(id));
    }

    /** NBT 持久化的展开/折叠状态。
     *  NBT-persisted expand/collapse state. */
    public boolean expanded = false;

    /** F15 诊断标记：未知或损坏的 type 在装载时告警。缺少附属的 CUSTOM 仍是已知类型。
     *  F15 diagnostic flag for an unknown or malformed type. A missing CUSTOM provider
     *  still has a known type. */
    public transient boolean unknownTypeFallback = false;

    // 仅为装载的占位节点保存私有副本。原始类型、参数、物品与子图均留在 NBT 中，重载时再解释。
    // Only loaded placeholders own a private copy. Type, controls, items and subgraphs
    // stay opaque until the next load.
    private CompoundTag placeholderTag;

    /** 有原始存档可恢复的占位节点。 / A placeholder with an original record to restore. */
    public boolean isPlaceholder() { return placeholderTag != null; }

    /** 占位节点显示原 type 或附属 cid。 / Show the original type or custom id on a placeholder. */
    public String placeholderTypeId() {
        if (!isPlaceholder()) return type.id;
        String originalType = placeholderTag.getString("type");
        return NodeType.CUSTOM.id.equals(originalType) ? placeholderTag.getString("cid") : originalType;
    }

    /** BUS 频段数（仅供评估器和编辑区使用，不在节点体渲染引脚）。
     *  BUS band count (for evaluator and editor use only; pins are not rendered on the node body). */
    public int bandCount() { return signalBands != null ? signalBands.size() : 0; }
    /** 有效输入引脚数（FORMULA/ENCAPSULATION 动态决定，通用参数引脚自动追加）。
     *  Effective input pin count (dynamically determined for FORMULA/ENCAPSULATION;
     *  generic parameter pins are automatically appended). */
    public int inputs() {
        // 刀5:warm 是求值策略设置,以编辑区按钮配置,不占输入引脚(2026-08-15 联调决策)
        // Knife 5: warm is an evaluation-policy setting configured via the edit-panel button — no input pin
        if (type == NodeType.FORMULA) return Math.max(1, Math.min(dynamicInputCount, 26));
        if (type == NodeType.ENCAPSULATION && subGraph != null) return countSubNodes(NodeType.ENCAP_INPUT);
        // 自定义节点：引脚数来自 schema（FLOAT 域，标签列表长度）；schema 未解析 = 0
        // Custom nodes: pin count comes from the schema (FLOAT domain, label-list length); 0 while unresolved
        if (type == NodeType.CUSTOM) {
            if (isPlaceholder()) return 0;
            var spec = CustomNodeRegistry.get(customId);
            return spec != null ? spec.inputs() : 0;
        }

        return type.inputs + type.editableParamCount();
    }
    /** 节点主体上的功能输入引脚数（不含编辑区参数引脚，BUS_OUT 引脚仅在编辑区）。
     *  Number of functional input pins on the node body (excluding editor parameter pins;
     *  BUS_OUT pins are editor-only). FORMULA:warm 参数无引脚,功能引脚 = 全部输入。 */
    public int functionalInputs() {
        if (type == NodeType.FORMULA) return inputs(); // pinless warm param / warm 无引脚
        return inputs() - type.editableParamCount();
    }
    /** 参数引脚在输入侧的实际索引（刀5：FORMULA 功能引脚数是动态的，参数排在功能引脚之后；
     *  其他类型恒等于 type.inputs + paramIdx）。编辑区渲染/连线检测/求值器 extraBase 共用。
     *  Actual input-pin index of a param pin (knife 5: FORMULA's functional pin count is dynamic;
     *  other types equal type.inputs + paramIdx). Shared by edit-panel render, connection
     *  checks and the evaluator's extraBase. */
    public int paramPinIndex(int paramIdx) { return functionalInputs() + paramIdx; }
    public int outputs() {
        if (type == NodeType.FORMULA) return Math.max(1, Math.min(dynamicOutputCount, 16));
        if (type == NodeType.ENCAPSULATION && subGraph != null) return countSubNodes(NodeType.ENCAP_OUTPUT);
        // CHANNEL：每声道一个动态输出引脚（pinId = 声道名，signalBands）/ one dynamic output pin per channel
        if (type == NodeType.CHANNEL) { ensureChannelBands(); return signalBands != null ? signalBands.size() : 0; }
        // 自定义节点：引脚数来自 schema；未解析 = 0 / custom nodes: schema-derived; 0 while unresolved
        if (type == NodeType.CUSTOM) {
            if (isPlaceholder()) return 0;
            var spec = CustomNodeRegistry.get(customId);
            return spec != null ? spec.outputs() : 0;
        }

        return type.outputs;
    }

    /** CHANNEL：由布局预设（params[0] = ChannelLayout 序号）派生声道 pinId 列表——引脚集合
     *  由布局表整体决定。
     *  Derive the channel pinId list from the layout preset in params[0] (ChannelLayout
     *  ordinal) — the pin set comes from the layout table as a whole. */
    public void ensureChannelBands() {
        if (type != NodeType.CHANNEL) return;
        int layout = params.length > 0 ? (int) params[0] : ChannelLayout.STEREO;
        String[] pinIds = ChannelLayout.pins(layout);
        if (signalBands != null && signalBands.size() == pinIds.length
                && signalBands.equals(java.util.Arrays.asList(pinIds))) return;
        signalBands = new java.util.ArrayList<>(java.util.Arrays.asList(pinIds));
    }
    private int countSubNodes(NodeType t) {
        int n = 0;
        for (var node : subGraph.nodes) if (node.type == t) n++;
        return n;
    }
    /** 获取内部 ENCAP_INPUT/OUTPUT 节点，按 Y 位置排序（上→下），以 ID 作为决胜条件
     *  以保证确定性排序。这使得外部引脚顺序与内部视觉布局一致。
     *  Get internal ENCAP_INPUT/OUTPUT nodes sorted by Y position (top → bottom),
     *  tie-breaking by ID for deterministic ordering.
     *  This makes the external pin order match the internal visual layout. */
    public java.util.List<GraphNode> getSubNodes(NodeType t) {
        var list = new java.util.ArrayList<GraphNode>();
        if (subGraph != null) for (var n : subGraph.nodes) if (n.type == t) list.add(n);
        list.sort(java.util.Comparator.<GraphNode>comparingDouble(n -> n.y).thenComparingInt(n -> n.id));
        return list;
    }
    /** 确保 FORMULA 节点的脚本已解析，更新 dynamicInputCount/dynamicOutputCount。
     *  在渲染连线（A=2）之前调用，避免 inputLabel()/outputLabel() 中的懒解析副作用
     *  导致连线渲染与引脚渲染使用不同的 pin 数量。
     *  Ensure the FORMULA node's script is parsed and pin counts are up-to-date.
     *  Call before renderConnections() (A=2) so that connection and pin rendering
     *  see the same pin counts — eliminates the stale-count race condition.
     *
     *  <p>Uses sourceFormula to detect staleness: if the formula string changed since
     *  the last parse, re-parse even when cachedScript is non-null. This is the
     *  single source of truth for both pin-index resolution and evaluation
     *  (GraphEvaluator.eval FORMULA branch also calls ensureScriptParsed),
     *  eliminating the dual-cache inconsistency that caused ~20° angle errors.</p>
     *  <p>通过 sourceFormula 检测陈旧：若 formula 字符串自上次解析以来已变化，
     *  即使 cachedScript 非 null 也重新解析。这是引脚索引解析和求值（GraphEvaluator.eval
     *  FORMULA 分支也调用 ensureScriptParsed）的唯一真相源，消除了双缓存不一致
     *  导致的 ~20° 角度误差。</p> */
    public void ensureScriptParsed() {
        if (type == NodeType.FORMULA && !formula.isEmpty()) {
            if (cachedScript == null || !cachedScript.sourceFormula.equals(formula)) {
                var oldOutLabels = outputLabels;
                cachedScript = FormulaParser.parseScript(formula);
                // 公式变更:作废收敛态全集(旧 AST 身份/Env 快照/native 镜像不再有效)。
                // Formula changed: invalidate the full convergence state (stale AST
                // identity/Env/native mirror alike).
                invalidateConvergence();
                dynamicInputCount = Math.max(dynamicInputCount, Math.max(1, cachedScript.inputVars.size()));
                dynamicOutputCount = Math.max(dynamicOutputCount, Math.max(1, cachedScript.outputLabels.size()));
                var merged = new java.util.ArrayList<>(cachedScript.outputLabels);
                if (oldOutLabels != null) {
                    for (int i = merged.size(); i < dynamicOutputCount && i < oldOutLabels.size(); i++) {
                        String old = oldOutLabels.get(i);
                        merged.add(old != null && !old.isEmpty() ? old : "out" + i);
                    }
                }
                outputLabels = merged;
            }
        }
    }

    /**
     * 作废公式收敛态全集（公式编辑/换公式时调用）：刀 5 carrier、渲染态进度、shed 冻结标记、
     * K6 连续超时计数与冻结预算值、R3 native 镜像（done/frozen/status）与槽位挂起态一并清。
     * 编辑是冻结的补救之一——新公式不得继承旧公式的任何收敛/冻结记忆（K6：否则可能不足
     * 20 tick 就被冻结）；native 镜像不清会让 done-skip 拿旧公式的解挡住新公式（编辑不重算）。
     * Invalidate the full formula convergence state (formula edit / replacement): the knife-5
     * carrier, render progress, shed freeze flag, K6 consecutive-overflow count and freeze
     * budget, plus the R3 native mirror (done/frozen/status) and the slot's suspend state.
     * Editing is one of the freeze remedies — a new formula must inherit none of the old
     * formula's convergence/freeze memory (K6: otherwise it could freeze in fewer than
     * 20 ticks); an un-cleared native mirror lets done-skip hide the new formula behind the
     * old one's answer (an edit that never recomputes).
     */
    public void invalidateConvergence() {
        formulaCarrier = null;
        formulaSpreadProgress = 0f;
        formulaShedWarned = false;
        formulaDeadlineStreak = 0;
        formulaFrozenBudgetMs = 0.0;
        formulaNativeDone = false;
        formulaNativeFrozen = null;
        formulaNativeStatus = 0;
        FormulaNativeSession.clearNodeSlot(this);
    }

    // ── 载荷类型声明（pinId 类型段的真相源）/ payload-type declarations ──────────

    /** 频段/频道引脚 i 的声明载荷类型（缺省 FLOAT）。 / Declared payload type of band/channel
     *  pin i (FLOAT by default). */
    public PinType bandType(int i) {
        if (bandTypes != null && i >= 0 && i < bandTypes.size()) {
            PinType t = bandTypes.get(i);
            return t != null ? t : PinType.FLOAT;
        }
        return PinType.FLOAT;
    }

    /** 频段名 → 声明类型的**发布表**（BAND_TYPES 发布的单一取型源）：BusEval 的求值发布与
     *  BusChannelHelper 的各注册点共用本方法，避免两处手搓 map 漂移。
     *  Band name → declared type, the single source for publishing BAND_TYPES: the
     *  evaluator's publication and every registration point in BusChannelHelper share
     *  this method so two hand-rolled maps can't drift apart. */
    public java.util.Map<String, PinType> bandTypeMap() {
        var m = new java.util.HashMap<String, PinType>();
        if (signalBands != null) for (int i = 0; i < signalBands.size(); i++)
            m.put(signalBands.get(i), bandType(i));
        return m;
    }

    /** 与 {@link #signalBands} 平行的类型码列表（{@code BusBandSyncPacket} 的 codes 字段，
     *  与 {@link #bandTypeMap()} 同源）。
     *  Type codes parallel to {@link #signalBands} (the codes field of
     *  {@code BusBandSyncPacket}; same source as {@link #bandTypeMap()}). */
    public java.util.List<String> bandTypeCodes() {
        var codes = new java.util.ArrayList<String>();
        if (signalBands != null) for (int i = 0; i < signalBands.size(); i++)
            codes.add(bandType(i).code);
        return codes;
    }

    /** 输入引脚 i 的载荷类型（唯一真相源）：BUS_OUT/PRIVATE_OUT 的动态引脚查 {@link #bandTypes}
     *  声明表，封装查子图 I/O，其余委托 {@link NodeType#inputType}。
     *  Payload type of input pin i (single source of truth): BUS_OUT/PRIVATE_OUT dynamic
     *  pins consult {@link #bandTypes}, encapsulations consult child I/O, others use
     *  {@link NodeType#inputType}. */
    public PinType inputType(int i) {
        if (type == NodeType.ENCAP_OUTPUT) return encapType;
        if (type == NodeType.ENCAPSULATION) return subPinType(NodeType.ENCAP_INPUT, i);
        if ((type == NodeType.BUS_OUT || type == NodeType.PRIVATE_OUT) && bandTypes != null
                && i >= 0 && i < bandTypes.size()) return bandType(i);
        return type.inputType(i);
    }

    /** 输出引脚 i 的载荷类型（唯一真相源）：BUS_IN/PRIVATE_IN 的动态引脚查 {@link #bandTypes}
     *  声明表，封装查子图 I/O，其余委托 {@link NodeType#outputType}。
     *  Payload type of output pin i (single source of truth): BUS_IN/PRIVATE_IN dynamic
     *  pins consult {@link #bandTypes}, encapsulations consult child I/O, others use
     *  {@link NodeType#outputType}. */
    public PinType outputType(int i) {
        if (type == NodeType.ENCAP_INPUT) return encapType;
        if (type == NodeType.ENCAPSULATION) return subPinType(NodeType.ENCAP_OUTPUT, i);
        if ((type == NodeType.BUS_IN || type == NodeType.PRIVATE_IN) && bandTypes != null
                && i >= 0 && i < bandTypes.size()) return bandType(i);
        return type.outputType(i);
    }

    // ── 稳定 pinId 方法（v1.2.4；1.3.0 起带类型段）/ Stable pinId methods (v1.2.4 / typed in 1.3.0) ──

    /** Resolve a stable pinId to the current input pin index, or -1 if not found.
     *  pinId 形态 = {@code 类型码:参段}（{@link PinId}）；解析 = 与 {@link #inputPinId(int)}
     *  生成值全串比对（类型段与参段同时校验，严格口径）。
     *  FORMULA: 参段 = 变量名（如 "A"、"x"）；旧版额外引脚（dynamicInputCount > inputVars.size()）
     *           参段 = 十进制索引
     *  ENCAP:   参段 = String.valueOf(subNode.id)
     *  BUS_OUT: 参段 = signalBands.get(i)（类型码 = 频段声明类型）
     *  generic: 参段 = 十进制索引
     *  <p>The pinId shape is {@code type-code:param} ({@link PinId}); resolution is a
     *  full-string match against {@link #inputPinId(int)}'s generated value (type segment
     *  and param checked together — strict). FORMULA: param = the variable name (e.g.
     *  "A", "x"); legacy extra pins (dynamicInputCount &gt; inputVars.size()) use the
     *  decimal index. ENCAP: param = String.valueOf(subNode.id). BUS_OUT: param =
     *  signalBands.get(i) (type code = the band's declared type). Generic: param = the
     *  decimal index.</p> */
    public int inputPinIndex(String pinId) {
        if (pinId == null) return -1;
        if (type == NodeType.FORMULA) {
            // 全串扫描覆盖变量名与旧版额外引脚的数字参段两类形态（inputPinId 内含
            // ensureScriptParsed，warm 参数无引脚、不参与解析）。
            // The full-string scan covers both variable names and legacy extra pins'
            // numeric params (inputPinId runs ensureScriptParsed; the warm param has
            // no pin and never resolves).
            int maxIn = inputs();
            for (int i = 0; i < maxIn; i++) if (pinId.equals(inputPinId(i))) return i;
            return -1;
        }
        if (type == NodeType.ENCAPSULATION && subGraph != null) {
            var ins = getSubNodes(NodeType.ENCAP_INPUT);
            for (int i = 0; i < ins.size(); i++)
                if (pinId.equals(ins.get(i).encapPinId())) return i;
            return -1;
        }
        if ((type == NodeType.BUS_OUT) && signalBands != null) {
            for (int i = 0; i < signalBands.size(); i++)
                if (pinId.equals(inputPinId(i))) return i;
            return rescueByParam(pinId, this::inputPinId, signalBands.size());
        }
        // 通用/参数引脚 / generic / param pins
        int maxIn = inputs();
        for (int i = 0; i < maxIn; i++) if (pinId.equals(inputPinId(i))) return i;
        return rescueByParam(pinId, this::inputPinId, maxIn);
    }

    /** 段漂移救援：全串失配时按**参段**（身份）解析——类型段是声明的影子，声明随线变化
     *  （落线即声明 / 摘线回灰）会让存量 pinId 的段过期；身份解析不被段挡住。参段在节点
     *  内唯一（频段名 / 索引），按参段匹配不会误配。
     *  Segment-drift rescue: when the full-string match fails, resolve by **param**
     *  (identity) — the type segment is the declaration's shadow and goes stale as the
     *  declaration follows the wire (declare at connect / grey on disconnect); identity
     *  resolution must not be blocked by the segment. Params are unique within a node
     *  (band name / index), so param matching cannot mis-resolve. */
    private int rescueByParam(String pinId, java.util.function.IntFunction<String> idAt, int count) {
        String p = PinId.paramOf(pinId);
        if (p == null) return -1;
        for (int i = 0; i < count; i++) {
            String cur = idAt.apply(i);
            if (cur != null && p.equals(PinId.paramOf(cur))) return i;
        }
        return -1;
    }

    /** Resolve a stable pinId to the current output pin index, or -1 if not found.
     *  pinId 形态 = {@code 类型码:参段}（{@link PinId}）；解析 = 与 {@link #outputPinId(int)}
     *  生成值全串比对。
     *  FORMULA: 参段 = outputLabels.get(i)（空标签回退 "out"+i）；旧档 "outN" 参段残迹按序号救援
     *  ENCAP:   参段 = String.valueOf(subNode.id)
     *  BUS_IN / CHANNEL: 参段 = signalBands.get(i)（类型码 = 声明类型）
     *  generic: 参段 = 十进制索引
     *  <p>The pinId shape is {@code type-code:param} ({@link PinId}); resolution is a
     *  full-string match against {@link #outputPinId(int)}'s generated value. FORMULA:
     *  param = outputLabels.get(i) (empty labels fall back to "out"+i); legacy "outN"
     *  param strays are rescued by index. ENCAP: param = String.valueOf(subNode.id).
     *  BUS_IN / CHANNEL: param = signalBands.get(i) (type code = the declared type).
     *  Generic: param = the decimal index.</p> */
    public int outputPinIndex(String pinId) {
        if (pinId == null) return -1;
        if (type == NodeType.FORMULA) {
            int maxOut = outputs();
            for (int i = 0; i < maxOut; i++) if (pinId.equals(outputPinId(i))) return i;
            // 旧档残迹救援：标签曾为空时的 "outN" 参段，标签补齐后仍按序号认脚（类型段须相符）。
            // Legacy rescue: a "outN" param from label-less times still resolves by index
            // after the label fills in (the type segment must match the pin's).
            String p = PinId.paramOf(pinId);
            if (p.startsWith("out")) {
                try {
                    int n = Integer.parseInt(p.substring(3));
                    if (n >= 0 && n < maxOut
                            && pinId.equals(PinId.format(outputType(n), "out" + n))) return n;
                } catch (NumberFormatException ignored) {}
            }
            return -1;
        }
        if (type == NodeType.ENCAPSULATION && subGraph != null) {
            var outs = getSubNodes(NodeType.ENCAP_OUTPUT);
            for (int i = 0; i < outs.size(); i++)
                if (pinId.equals(outs.get(i).encapPinId())) return i;
            return -1;
        }
        if ((type == NodeType.BUS_IN || type == NodeType.CHANNEL) && signalBands != null) {
            // CHANNEL 自派生（FORMULA ensureScriptParsed 同款教义）：服务端裸建节点
            // （ADD_NODE 不带快照）的 signalBands 是空表，而 CHANNEL 的引脚结构由 params[0]
            // 布局表唯一决定——首次解析接触即派生，pinId 严校验路径（ADD_CONN / 剪枝）才会在
            // 服务端与客户端同一引脚集上判定；否则客户端落线、服务端静默拒，首次权威同步
            // 即「丢输出连线」（v1.3.0 类型段严校验暴露，实测 2026-11-21）。BUS_IN 不在此
            // 派生：其频段表是频道定义的结构镜像（issue #11 服务端唯一解析），不可本地推导。
            // CHANNEL self-derives (the FORMULA ensureScriptParsed doctrine): a bare
            // server-built node (ADD_NODE without a snapshot) carries empty signalBands,
            // while a CHANNEL's pin structure is solely params[0]-derived — deriving at the
            // first resolution contact lets the strict pinId paths (ADD_CONN / pruning) judge
            // on the same pin set as the client; otherwise the client lands the wire, the
            // server silently rejects it, and the first authoritative sync wipes it (the
            // "output wires vanish" report, exposed by v1.3.0's type-segment strictness,
            // measured 2026-11-21). BUS_IN must not derive here: its band list mirrors the
            // channel definition (issue #11's server-side single resolution) — nothing this
            // node can derive on its own.
            if (type == NodeType.CHANNEL) ensureChannelBands();
            for (int i = 0; i < signalBands.size(); i++)
                if (pinId.equals(outputPinId(i))) return i;
            return rescueByParam(pinId, this::outputPinId, signalBands.size());
        }
        // 通用：参段 = 索引的十进制串 / Generic: param is the decimal string of the index
        int maxOut = outputs();
        for (int i = 0; i < maxOut; i++) if (pinId.equals(outputPinId(i))) return i;
        return rescueByParam(pinId, this::outputPinId, maxOut);
    }

    /** Get the stable pinId for an input pin at the given index.
     *  pinId 形态 = {@code 类型码:参段}：类型码 = {@link #inputType(int)} 声明类型，
     *  参段沿用 v1.2.4 约定（变量名 / 子节点 id / 频段名 / 十进制索引）。
     *  <p>The pinId shape is {@code type-code:param}: the type code is the declared
     *  {@link #inputType(int)}; the param keeps the v1.2.4 convention (variable name /
     *  sub-node id / band name / decimal index).</p>
     *  Returns null if the index is out of bounds. */
    public String inputPinId(int index) {
        if (index < 0) return null;
        if (type == NodeType.FORMULA) {
            ensureScriptParsed();
            if (cachedScript != null && index < cachedScript.inputVars.size())
                return PinId.format(inputType(index), cachedScript.inputVars.get(index));
            // FORMULA 的 warm 参数无引脚(编辑区按钮配置,刀5 联调决策),不参与 pinId 解析
            // FORMULA's warm param has no pin (edit-panel button, knife 5 decision) — no pinId resolution
            // Legacy extra pins (dynamicInputCount > inputVars.size()):
            // these were functionally dead in V3 but connections existed on them.
            // Use numeric pinId so migrateV3toV4 preserves them.
            // 旧版额外引脚（dynamicInputCount > inputVars.size()）：
            // 在 V3 中功能上已是死引脚，但连接存在于其上。使用数字 pinId 使迁移保留它们。
            if (index < inputs()) return PinId.format(inputType(index), String.valueOf(index));
            return null;
        }
        if (type == NodeType.ENCAPSULATION && subGraph != null) {
            var ins = getSubNodes(NodeType.ENCAP_INPUT);
            if (index < ins.size()) return ins.get(index).encapPinId();
            return null;
        }
        if ((type == NodeType.BUS_OUT) && signalBands != null) {
            if (index < signalBands.size()) return PinId.format(inputType(index), signalBands.get(index));
            return null;
        }
        // 通用：参段 = 索引的十进制串 / Generic: param = decimal string of index
        if (index < inputs()) return PinId.format(inputType(index), String.valueOf(index));
        return null;
    }

    /** Get the stable pinId for an output pin at the given index.
     *  pinId 形态 = {@code 类型码:参段}：类型码 = {@link #outputType(int)} 声明类型，
     *  参段沿用 v1.2.4 约定（输出标签 / 子节点 id / 频段名 / 十进制索引）。
     *  <p>The pinId shape is {@code type-code:param}: the type code is the declared
     *  {@link #outputType(int)}; the param keeps the v1.2.4 convention (output label /
     *  sub-node id / band name / decimal index).</p>
     *  Returns null if the index is out of bounds. */
    public String outputPinId(int index) {
        if (index < 0) return null;
        if (type == NodeType.FORMULA) {
            ensureScriptParsed();
            if (outputLabels != null && index < outputLabels.size()) {
                String name = outputLabels.get(index);
                return PinId.format(outputType(index), name.isEmpty() ? "out" + index : name);
            }
            // Legacy extra output pins (dynamicOutputCount > outputLabels.size()):
            // use "outN" fallback so migrateV3toV4 preserves them.
            // 旧版额外输出引脚（dynamicOutputCount > outputLabels.size()）：
            // 使用 "outN" 回退使迁移保留它们。
            if (index < outputs()) return PinId.format(outputType(index), "out" + index);
            return null;
        }
        if (type == NodeType.ENCAPSULATION && subGraph != null) {
            var outs = getSubNodes(NodeType.ENCAP_OUTPUT);
            if (index < outs.size()) return outs.get(index).encapPinId();
            return null;
        }
        if ((type == NodeType.BUS_IN || type == NodeType.CHANNEL) && signalBands != null) {
            // 与 outputPinIndex 的 CHANNEL 分支同一自派生口径：裸建节点首次生成 pinId
            // （如 ADD_CONN 的缺端补全路径）也拿到派生后的引脚集（见彼处注记）。
            // The same self-derivation criterion as outputPinIndex's CHANNEL branch: a bare
            // node's first pinId generation (e.g. ADD_CONN's fill-the-missing-end path) also
            // sees the derived pin set (see the note there).
            if (type == NodeType.CHANNEL) ensureChannelBands();
            if (index < signalBands.size()) return PinId.format(outputType(index), signalBands.get(index));
            return null;
        }
        // 通用：参段 = 索引的十进制串 / Generic: param = decimal string of index
        if (index < outputs()) return PinId.format(outputType(index), String.valueOf(index));
        return null;
    }

    /** 输入引脚标签（FORMULA 用变量名，ENCAPSULATION 用内部节点名，BUS_OUT 用频段名）。
     *  Input pin label (variable names for FORMULA, internal node names for ENCAPSULATION,
     *  band names for BUS_OUT).
     *  NOTE: 不再有副作用——调用者需先调用 ensureScriptParsed()。 / No side effects — caller must call ensureScriptParsed() first. */
    public String inputLabel(int i) {
        if ((type == NodeType.BUS_OUT) && signalBands != null && i < signalBands.size())
            return signalBands.get(i);
        if (type == NodeType.FORMULA && !formula.isEmpty() && cachedScript != null) {
            if (i < cachedScript.inputVars.size()) return cachedScript.inputVars.get(i);
        }
        if (type == NodeType.ENCAPSULATION) {
            var ins = getSubNodes(NodeType.ENCAP_INPUT);
            if (i < ins.size()) {
                String name = ins.get(i).displayText;
                return name.isEmpty() ? "in" + (i + 1) : name;
            }
        }
        // 自定义节点：引脚标签来自 schema（FLOAT 域声明序）；schema 未解析 = 降级名。
        // Custom nodes: pin labels come from the schema (FLOAT-domain declaration order);
        // an unresolved schema degrades to positional names.
        if (type == NodeType.CUSTOM) {
            var spec = CustomNodeRegistry.get(customId);
            if (spec != null && i < spec.inputs()) return spec.inputLabels().get(i);
            return "in" + (i + 1);
        }
        // 参数输入引脚：显示参数名（如 "step", "kp" 等）  /  Param input pins: show param names (e.g. "step", "kp", etc.)
        int extraBase = type == NodeType.FORMULA ? Math.max(1, Math.min(dynamicInputCount, 26)) : type.inputs;
        int paramIdx = i - extraBase;
        if (paramIdx >= 0 && paramIdx < type.paramNames.length) return type.paramNames[paramIdx];
        return type.inputLabel(i);
    }
    /** 输出引脚标签（FORMULA 用 @output 名，ENCAPSULATION 用内部节点名，BUS_IN 用频段名）。
     *  Output pin label (@output names for FORMULA, internal node names for ENCAPSULATION,
     *  band names for BUS_IN).
     *  NOTE: 不再有副作用——调用者需先调用 ensureScriptParsed()。 / No side effects — caller must call ensureScriptParsed() first. */
    public String outputLabel(int i) {
        if ((type == NodeType.CHANNEL) && signalBands != null && i < signalBands.size())
            return NodeType.channelDisplayKey(signalBands.get(i)); // 聚合/左/右…（本地化）
        if (type == NodeType.BUS_IN && signalBands != null && i < signalBands.size())
            return signalBands.get(i);
        if (type == NodeType.FORMULA && !formula.isEmpty() && cachedScript != null) {
            if (i < outputLabels.size()) {
                String name = outputLabels.get(i);
                return name.isEmpty() ? type.outputLabel(i) : name;
            }
            return type.outputLabel(i);
        }
        if (type == NodeType.ENCAPSULATION) {
            var outs = getSubNodes(NodeType.ENCAP_OUTPUT);
            if (i < outs.size()) {
                String name = outs.get(i).displayText;
                return name.isEmpty() ? "out" + (i + 1) : name;
            }
        }
        // 自定义节点：输出引脚标签来自 schema；未解析 = 降级位名。
        // Custom nodes: output pin labels come from the schema; an unresolved schema
        // degrades to positional names.
        if (type == NodeType.CUSTOM) {
            var spec = CustomNodeRegistry.get(customId);
            if (spec != null && i < spec.outputs()) return spec.outputLabels().get(i);
            return "out" + (i + 1);
        }
        return type.outputLabel(i);
    }

    // 运行时计算值（由 evaluator 填充）/ Runtime computed values (filled by evaluator)
    public float[] outputValues;

    public GraphNode(int id, NodeType type, float x, float y) {
        this(id, type, null, x, y);
    }

    /** 自定义节点构造入口（公开 API 波 1）：{@code customId} 必须在构造期给出 ——
     *  params 尺寸来自 schema，而 schema 只有经 customId 才查得到。内置节点走
     *  四参重载（customId 恒 null，形状全由枚举决定）。
     *  <p>Custom-node construction entry (public-API wave 1): {@code customId} must be
     *  known at construction time — the params size comes from the schema, which is only
     *  reachable through the id. Built-in nodes use the 4-arg overload (customId always
     *  null; the shape is fully enum-derived).</p> */
    public GraphNode(int id, NodeType type, String customId, float x, float y) {
        this.id = id;
        this.type = type;
        this.customId = customId;
        this.x = x;
        this.y = y;
        // 私有频道单槽随节点出生（空态、类型由连线驱动）：缺了它 bandType(0) 永远降级
        // f32、连接自动声明无槽可写（2026-11-08 实测：私有类型不随线变化）。
        // The private channel's single slot is born with the node (empty, wire-driven):
        // without it bandType(0) forever degrades to f32 and connect-declare has no
        // slot (2026-11-08 in-game finding: the private type never followed the wire).
        if (type == NodeType.PRIVATE_IN || type == NodeType.PRIVATE_OUT)
            this.bandTypes.add(PinType.EMPTY);
        // ENCAP_INPUT/OUTPUT 的 name 存在 displayText 中，无需 params
        // ENCAP_INPUT/OUTPUT name is stored in displayText; no params needed
        this.params = (type == NodeType.ENCAP_INPUT || type == NodeType.ENCAP_OUTPUT)
            ? new float[0] : new float[type.paramNames.length];
        this.itemParams = new ItemStack[0];
        // 自定义节点：params 尺寸 = schema 声明的控件数；schema 解析失败（提供方缺席 /
        // cid 缺失）= 降级占位壳，params 空 —— 图不损，提供方回归后重载即恢复形状。
        // （schema 参数是控件不产引脚，与内置「可编辑参数追加参数引脚」的语义差异见
        // CustomNodeType 类注。）
        // Custom nodes: params size = the schema's declared control count; an unresolved
        // schema (missing provider / missing cid) degrades to a placeholder shell with
        // empty params — the graph survives and the shape returns once the provider is
        // back and the graph reloads. (Schema params are controls, not pins — the semantic
        // difference from built-ins' editable-param pins is documented on CustomNodeType.)
        if (type == NodeType.CUSTOM) {
            var spec = CustomNodeRegistry.get(customId);
            this.params = new float[spec != null ? spec.paramCount() : 0];
            // ITEM 控件槽位预分配（与 REDSTONE 双槽同款先例；槽位含 ItemStack.EMPTY 时
            // 该类型不可 headless 构造 —— 与 REDSTONE 同一禁区，测试 schema 避开 ITEM）。
            // ITEM control slots pre-allocated (the REDSTONE two-slot precedent; a type
            // whose slots hold ItemStack.EMPTY cannot be constructed headless — the same
            // REDSTONE exclusion zone, test schemas avoid ITEM).
            if (spec != null) {
                int items = 0;
                int index = 0;
                for (CustomNodeType.CustomParam cp : spec.params()) {
                    this.params[index++] = cp.defaultNumber();
                    if (cp.kind() == CustomNodeType.CustomParam.ParamKind.ITEM) items++;
                }
                if (items > 0) {
                    this.itemParams = new ItemStack[items];
                    java.util.Arrays.fill(this.itemParams, ItemStack.EMPTY);
                }
            }
        }
        // REDSTONE nodes always have 2 frequency slots / REDSTONE 节点始终有 2 个频率槽
        if (type == NodeType.REDSTONE_IN || type == NodeType.REDSTONE_OUT)
            this.itemParams = new ItemStack[]{ItemStack.EMPTY, ItemStack.EMPTY};
        // 设置基于参数的节点的默认值 / Set defaults for param-based nodes
        if (type == NodeType.CONST) this.params[0] = 1.0f;
        // AMP：新建默认单位增益（0 = 静音陷阱——插入链路即无声）。
        // AMP: fresh nodes default to unity gain (0 would silence the chain on insert).
        if (type == NodeType.AMP) this.params[0] = 1.0f;
        // AMP/WSHAPE：曲线默认恒等（45° 线）= 现行为。 / identity curve by default = current behaviour.
        if (type == NodeType.AMP || type == NodeType.WSHAPE) { this.curveY = new float[]{0f, 1f}; }
        // CHANNEL：新建默认立体声（l/r）；params[0] = ChannelLayout 布局序号
        if (type == NodeType.CHANNEL) this.params[0] = (float) ChannelLayout.STEREO;
        if (type == NodeType.PID) {
            this.params[0] = 1.0f;   // kp
            this.params[1] = 0.1f;   // ki
            this.params[2] = 0.05f;  // kd
            this.params[3] = 1.0f;   // scale
            this.params[4] = 3.0f;   // ilimit
            this.params[5] = 0.001f; // deadband（|err|≤此值时积分保持）/ deadband (integral holds when |err| ≤ this)
        }
        if (type == NodeType.PID_POWER) {
            this.params[0] = 2.0f;   // kp
            this.params[1] = 0.05f;  // ki
            this.params[2] = 3.0f;   // kd
            this.params[3] = 3.0f;   // ilimit
            this.params[4] = 0.001f; // deadband
        }
        if (type == NodeType.T_FLIPFLOP) { this.params = new float[2]; this.params[0] = 0f; this.params[1] = 0f; } // 默认关，当前关 / default off, current off
        if (type == NodeType.LATCH) { this.params = new float[2]; this.params[0] = 0f; this.params[1] = 0f; } // 默认复位，当前复位 / default reset, current reset
        if (type == NodeType.ACCUMULATOR) this.params[0] = 1f; // step=1
        if (type == NodeType.INTEGRATOR) {
            if (this.params.length > 0 && this.params[0] == 0f) this.params[0] = 1f;   // step
            if (this.params.length > 1 && this.params[1] == 0f) this.params[1] = 1f;   // interval
            if (this.params.length > 2 && this.params[2] == 0f) this.params[2] = 1000f; // limit
        }
        if (type == NodeType.ROUND) this.params[0] = 2f;      // 2 位小数  /  2 decimal places
        if (type == NodeType.DELAY) this.params[0] = 10f;     // 10 ticks
        if (type == NodeType.PULSE_EXTEND) this.params[0] = 10f;
        if (type == NodeType.LOOP) { this.params[0] = 5f; this.params[1] = 10f; }
        if (type == NodeType.FUSE) this.params[0] = 40f; // cooldown=40 ticks
        if (type == NodeType.BOOL) this.params[0] = 0f;  // inverted=0 (默认不反转 / default not inverted)
        if (type == NodeType.GATE) { this.params = new float[2]; this.params[0] = 0f; this.params[1] = 0f; } // 默认关，当前关 / default closed, current closed
        if (type == NodeType.KEYBOARD) this.params[0] = 0f; // 默认 A  /  default A
        if (type == NodeType.GAMEPAD_BUTTON) this.params[0] = 0f; // 默认 A  /  default A
        // IMAGE/IMAGE_SEQUENCE：延迟分配像素数组 + 设置参数默认值
        // IMAGE/IMAGE_SEQUENCE: lazy-allocate pixel array + set param defaults
        if (type == NodeType.IMAGE || type == NodeType.IMAGE_SEQUENCE) {
            this.imagePixels = new int[imageWidth * imageHeight];
            java.util.Arrays.fill(this.imagePixels, 0x00000000);
            if (this.params.length > 0 && this.params[0] == 0f) this.params[0] = 0.01f; // moveScaleX
            if (this.params.length > 1 && this.params[1] == 0f) this.params[1] = 0.01f; // moveScaleY
            if (this.params.length > 2 && this.params[2] == 0f) this.params[2] = 1f;    // rotationScale
            // invertX, invertY 默认保持 0  /  invertX, invertY defaults stay 0
        }
        // FORMULA：默认 "A+B"，折叠视图显示 2 输入 + 1 输出
        // FORMULA: default to "A+B" so collapsed view shows 2 inputs + 1 output
        if (type == NodeType.FORMULA) {
            this.formula = "A+B";
            this.dynamicInputCount = 2;
            this.dynamicOutputCount = 1;
            this.outputLabels = java.util.List.of("");
        }
        // MUSIC：默认分配空曲（数据面；曲目字节见 save/load 的 "song" 键）
        // MUSIC: allocate an empty song (data plane; bytes under the NBT "song" key)
        if (type == NodeType.MUSIC) {
            this.song = new NbsSong();
        }
        // DEBUG_SIGNAL_GEN：默认手动曲线 + 频率发生
        // DEBUG_SIGNAL_GEN: default manual curve + frequency generate
        if (type == NodeType.DEBUG_SIGNAL_GEN) {
            this.params[0] = 0f;       // setMode = 手动曲线 / manual curve
            this.params[1] = 0f;       // outMode = 频率发生 / frequency generate
            this.params[2] = 1f / 20f; // speed (每 tick 推进 1/20，1 秒循环一次)
            this.params[3] = 1f;       // amplitude
            this.params[4] = 0.5f;     // inputX (指定模式下的 x 值)
        }
        // DEBUG_PROBE：默认窗口 50 tick，自动缩放
        // DEBUG_PROBE: default window 50 ticks, auto-scale
        if (type == NodeType.DEBUG_PROBE) {
            this.params[0] = 50f;     // windowSize
            this.params[1] = 1f;      // autoScale = on
        }
        // ENCAPSULATION：outputValues 在 eval 期间根据 subGraph 动态调整大小
        // ENCAPSULATION: outputValues resized dynamically during eval based on subGraph
        // CUSTOM：按 schema 输出数定尺寸（type.outputs 恒 0——哨兵不携带形状；schema
        // 未解析 = 0，求值器在完成写入时按需重建，CustomNodeEval 同款漂移守卫）。
        // CUSTOM: sized from the schema's output count (the sentinel's type.outputs is
        // always 0; an unresolved schema = 0, and the evaluator rebuilds on demand at
        // write time — same drift guard as CustomNodeEval).
        this.outputValues = new float[type == NodeType.ENCAPSULATION ? 0
            : type == NodeType.CUSTOM ? (CustomNodeRegistry.get(customId) != null
                ? CustomNodeRegistry.get(customId).outputs() : 0)
            : type.outputs];
        // HUD_PITCH_LADDER：刻度全范围 ±90°、间隔 5°（Sable 四元数姿态覆盖全姿态）
        // HUD_PITCH_LADDER: full-range ±90° ladder, 5° interval (Sable quaternion attitude covers all attitudes)
        if (type == NodeType.HUD_PITCH_LADDER) {
            if (this.params.length > 0 && this.params[0] == 0f) this.params[0] = 90f;  // range
            if (this.params.length > 1 && this.params[1] == 0f) this.params[1] = 5f;   // interval
        }
    }

    /** 片段与子图需要独立对象，但必须保留原来的节点编号和图层。
     *  Fragments and child graphs own independent nodes with their original ids and layers. */
    GraphNode copyForGraph() {
        var copy = shallowCopyWithNewId(id);
        copy.sortB = sortB;
        copy.layerIndex = layerIndex;
        return copy;
    }

    /** 深拷贝除 id 外的所有字段（id 由 {@code newId} 指定）。递归复制 {@code subGraph}。
     *  Deep-copy all fields except id (which is assigned from {@code newId}). Recursively copies {@code subGraph}. */
    public GraphNode shallowCopyWithNewId(int newId) {
        if (isPlaceholder()) {
            // 拷贝不能因注册表变化提前激活。 / A registry change must not activate a copy.
            GraphNode n = loadPlaceholder(placeholderTag, customId);
            n.id = newId;
            n.x = x;
            n.y = y;
            n.sortB = sortB + 1;
            n.layerIndex = layerIndex;
            n.expanded = expanded;
            return n;
        }
        // customId 随拷贝传递（CUSTOM 节点的 params 尺寸来自 schema，构造期就必须有 id；
        // 内置节点传 null 与旧四参重载等价）。
        // customId rides the copy (a CUSTOM node's params size comes from the schema, so the
        // id must exist at construction; built-ins pass null, identical to the old 4-arg form).
        GraphNode n = new GraphNode(newId, type, customId, x, y);
        if (customTextParams != null) n.customTextParams = new java.util.HashMap<>(customTextParams);
        System.arraycopy(params, 0, n.params, 0, Math.min(params.length, n.params.length));
        if (itemParams != null) n.itemParams = itemParams.clone();
        n.signalName = signalName;
        if (signalBands != null) n.signalBands = new java.util.ArrayList<>(signalBands);
        if (bandTypes != null) n.bandTypes = new java.util.ArrayList<>(bandTypes);
        if (busInternalMap != null) n.busInternalMap = new java.util.HashMap<>(busInternalMap);
        n.formula = formula;
        n.dynamicInputCount = dynamicInputCount;
        n.dynamicOutputCount = dynamicOutputCount;
        if (outputLabels != null) n.outputLabels = new java.util.ArrayList<>(outputLabels);
        n.displayText = displayText;
        n.textColor = textColor;
        if (imagePixels != null) n.imagePixels = imagePixels.clone();
        if (song != null) n.song = song.copy();
        n.imageWidth = imageWidth; n.imageHeight = imageHeight;
        if (curveX != null) n.curveX = curveX.clone();
        if (curveY != null) n.curveY = curveY.clone();
        if (imageSequenceFrames != null) {
            n.imageSequenceFrames = new java.util.ArrayList<>();
            for (int[] f : imageSequenceFrames) n.imageSequenceFrames.add(f.clone());
        }
        n.layoutX = layoutX; n.layoutY = layoutY;
        n.sortB = sortB + 1; // 将副本带到最前面 / bring copy to front
        n.displayScale = displayScale; n.displayRotation = displayRotation;
        n.moveScale = moveScale;
        n.commentWidth = commentWidth;
        n.commentHeight = commentHeight;
        n.commentBgColor = commentBgColor;
        n.commentBorderColor = commentBorderColor;
        n.commentTextColor = commentTextColor;
        if (subGraph != null) n.subGraph = subGraph.copyPreservingIds();
        n.expanded = expanded;
        n.busConflict = busConflict;
        n.busConflictTicks = 0; // runtime counter, reset on copy
        n.audioConflict = false; // transient runtime flag, recomputed per eval tick
        n.bandsDirty = bandsDirty;
        return n;
    }

    /** 总线或私有频道的发布端。 / A BUS or PRIVATE publisher. */
    public boolean isChannelPublisher() {
        return type == NodeType.BUS_OUT || type == NodeType.PRIVATE_OUT;
    }

    /** 使用频道名和动态引脚的收发节点。 / Readers and publishers with named channels and dynamic pins. */
    public boolean isChannelNode() {
        return isChannelPublisher() || type == NodeType.BUS_IN || type == NodeType.PRIVATE_IN;
    }

    /**
     * 复制时只带订阅名和引脚声明。新发布端尚未占用频道，不能继承原件的运行数据。
     * Copy only subscriptions and pin declarations. A new publisher owns no channel or runtime values.
     * @return 频道快照，非频道或超出传输上限时为空 / the snapshot, or null for other nodes or oversized declarations
     */
    public String channelCopySnapshot() {
        if (!isChannelNode()) return null;
        if ((signalBands != null && signalBands.size() > OpExecutor.MAX_BANDS)
                || (bandTypes != null && bandTypes.size() > OpExecutor.MAX_BANDS)) return null;
        var tag = new CompoundTag();
        tag.putString("type", type.id);
        tag.putBoolean("channelCopy", true);
        if (!isChannelPublisher() && !signalName.isEmpty()) tag.putString("sig", signalName);
        writeBandDeclarations(tag);
        // 旧档异常长的名称不能超出操作包的 writeUtf 上限。 / Keep legacy names within the op's writeUtf limit.
        String snapshot = tag.toString();
        return snapshot.length() <= Short.MAX_VALUE ? snapshot : null;
    }

    private void writeBandDeclarations(CompoundTag tag) {
        if (signalBands != null && !signalBands.isEmpty()) {
            ListTag bandsTag = new ListTag();
            for (String b : signalBands) bandsTag.add(net.minecraft.nbt.StringTag.valueOf(b));
            tag.put("bands", bandsTag);
        }
        // 声明载荷类型表（缺省全 FLOAT；只在有动态声明引脚的节点上写）。
        // Declared payload-type table (all-FLOAT by default; written only on nodes
        // with declared dynamic pins).
        if (isChannelNode() && bandTypes != null && !bandTypes.isEmpty()) {
            ListTag typesTag = new ListTag();
            // null 槽位（未知码空标）写回 empty —— NBT 层面自愈（未连接⟺灰）：重存即
            // 固化，不把无法解析的码带进新档。
            // Null slots (unknown-code markers) write back as "empty" — NBT-level
            // self-heal (the unwired-⟹-grey rule): a resave cements the slot instead of
            // carrying the unparseable code into the new save.
            for (PinType t : bandTypes)
                typesTag.add(net.minecraft.nbt.StringTag.valueOf(t != null ? t.code : PinType.EMPTY.code));
            tag.put("bandTypes", typesTag);
        }
    }

    // 装载、导入、撤销共用。旧图缺失的自定义槽位保持为零，初值只用于新节点。
    // Loading, importing and undoing share this path. Missing slots stay zero. Defaults apply on creation only.
    void restoreParams(CompoundTag tag) {
        int savedCount = tag.getInt("pcount");
        if (type == NodeType.CUSTOM) {
            restoreCustomText(tag);
            if (savedCount != params.length) {
                var slots = CustomNodeRegistry.legacyParameterSlots(customId, savedCount);
                if (slots != null) {
                    for (int i = 0; i < params.length; i++) {
                        int old = slots.get(i);
                        params[i] = old < 0 ? 0f : tag.getFloat("p" + old);
                    }
                    return;
                }
            }
        }
        int count = Math.clamp(savedCount, 0, params.length);
        if (type == NodeType.CUSTOM) java.util.Arrays.fill(params, count, params.length, 0f);
        for (int i = 0; i < count; i++) params[i] = tag.getFloat("p" + i);
    }

    private void restoreCustomText(CompoundTag tag) {
        if (!tag.contains("ctp", Tag.TAG_COMPOUND)) return;
        var ctp = tag.getCompound("ctp");
        customTextParams = new java.util.HashMap<>();
        // 仅保留当前声明的文本键。缺少附属时保留原文，等提供方回归后再过滤。
        // Keep declared text keys only. Preserve all keys until a missing provider returns.
        var spec = isPlaceholder() ? null : CustomNodeRegistry.get(customId);
        for (var key : ctp.getAllKeys()) {
            if (spec == null || spec.params().stream().anyMatch(p ->
                    p.kind() == CustomNodeType.CustomParam.ParamKind.TEXT && p.key().equals(key)))
                customTextParams.put(key, ctp.getString(key));
        }
        if (isPlaceholder()) customTextParams = java.util.Collections.unmodifiableMap(customTextParams);
    }

    // 内部借用零引脚的 CUSTOM 哨兵。未知内置类型不向注册表提供任何 cid，即使原数据含此键。
    // Use the pinless CUSTOM sentinel internally. An unknown built-in never exposes a cid
    // to the registry, even when the original record happens to contain that key.
    private static GraphNode loadPlaceholder(CompoundTag tag, String customId) {
        GraphNode node = new GraphNode(tag.getInt("id"), NodeType.CUSTOM, tag.getFloat("x"), tag.getFloat("y"));
        node.placeholderTag = tag.copy();
        node.customId = customId;
        node.unknownTypeFallback = customId == null;
        if (customId != null) node.restoreCustomText(node.placeholderTag);
        node.sortB = tag.getInt("zb");
        node.layerIndex = tag.getInt("layer");
        node.expanded = tag.getBoolean("expanded");
        return node;
    }

    // 只覆盖已改动的编辑属性，保留未知字段及旧档中缺省键的原貌。
    // Overlay only changed editor fields, preserving unknown fields and absent legacy keys.
    private CompoundTag savePlaceholder() {
        CompoundTag tag = placeholderTag.copy();
        if (id != tag.getInt("id")) tag.putInt("id", id);
        if (Float.compare(x, tag.getFloat("x")) != 0) tag.putFloat("x", x);
        if (Float.compare(y, tag.getFloat("y")) != 0) tag.putFloat("y", y);
        if (sortB != tag.getInt("zb")) tag.putInt("zb", sortB);
        if (layerIndex != tag.getInt("layer")) tag.putInt("layer", layerIndex);
        if (expanded != tag.getBoolean("expanded")) tag.putBoolean("expanded", expanded);
        return tag;
    }

    // 保存到 NBT / Save to NBT
    public CompoundTag save(HolderLookup.Provider registries) {
        if (isPlaceholder()) return savePlaceholder();
        CompoundTag tag = new CompoundTag();
        tag.putInt("id", id);
        tag.putString("type", type.id);
        // 自定义节点：稳定字符串 id 走独立键（type 键保持封闭枚举面 "custom"）——
        // F15 的未知枚举类型容错路径不受第三方 id 污染。
        // Custom nodes: the stable string id rides its own key (the type key keeps the closed
        // enum face "custom") — the F15 unknown-enum-type tolerance path stays unpolluted.
        if (type == NodeType.CUSTOM && customId != null) tag.putString("cid", customId);
        // TEXT 参数存储（key → 文本；空表跳过减小存档）。/ TEXT param storage (key → text;
        // empty maps are skipped to keep saves lean).
        if (customTextParams != null && !customTextParams.isEmpty()) {
            CompoundTag ctp = new CompoundTag();
            for (var e : customTextParams.entrySet()) ctp.putString(e.getKey(), e.getValue());
            tag.put("ctp", ctp);
        }
        tag.putFloat("x", x);
        tag.putFloat("y", y);
        tag.putInt("pcount", params.length);
        for (int i = 0; i < params.length; i++)
            tag.putFloat("p" + i, params[i]);
        tag.putInt("icount", itemParams.length);
        for (int i = 0; i < itemParams.length; i++)
            tag.put("i" + i, itemParams[i].saveOptional(registries));
        if (!signalName.isEmpty()) tag.putString("sig", signalName);
        writeBandDeclarations(tag);
        // BUS_OUT internalMap — 仅保存本地数据，不保存全局状态
        // BUS_OUT internalMap — only save local data, not global state
        if (type == NodeType.BUS_OUT && busInternalMap != null && !busInternalMap.isEmpty()) {
            CompoundTag busData = new CompoundTag();
            for (var e : busInternalMap.entrySet())
                busData.putFloat(e.getKey(), e.getValue());
            tag.put("busData", busData);
        }
        // FORMULA 节点**恒写** formula 键（含空串）：空串曾按 isEmpty 跳键，load 侧
        // `contains("formula")` 不命中 → 回构造默认 "A+B"（din/dout 已如实落盘、与被顶回的
        // 文本错位，首 parse 后 face 弹回 2）——实测：全量同步 / 存档重载把空公式重置回默认。
        // 非公式节点保持 isEmpty 守卫（formula 恒空、无键）。
        // FORMULA nodes **always** write the formula key (empty string included): the empty
        // string used to be skipped, so load's `contains("formula")` missed and the
        // constructor default "A+B" came back (din/dout saved faithfully but mismatched the
        // reverted text; the face snapped back to 2 on the first parse) — measured live: a
        // full sync / save reload reset an emptied formula to the default. Non-formula nodes
        // keep the isEmpty guard (formula is always "" there, no key).
        if (type == NodeType.FORMULA || !formula.isEmpty()) tag.putString("formula", formula);
        // 控制点持久化（曲线节点：DEBUG 手动曲线 / AMP 力度曲线 / WSHAPE 整形曲线）
        // Control point persistence (curve nodes: DEBUG manual / AMP dynamics / WSHAPE shape)
        if (isCurveNode() && curveX != null && curveY != null) {
            int[] dcx = new int[curveX.length];
            int[] dcy = new int[curveY.length];
            for (int i = 0; i < curveX.length; i++) dcx[i] = Float.floatToRawIntBits(curveX[i]);
            for (int i = 0; i < curveY.length; i++) dcy[i] = Float.floatToRawIntBits(curveY[i]);
            tag.putIntArray("dcx", dcx);
            tag.putIntArray("dcy", dcy);
        }
        // FORMULA 节点恒写 din（含 0）：空公式的 din=0 曾按 >0 守卫跳键，load 回构造默认
        // 2——与已恒写的空 formula 键错位（face 弹回 2）。dout 不需要同款：缺省 1 与
        // FORMULA 的合法最小值 1 同值，跳过即还原。非公式节点保持原守卫。
        // FORMULA nodes always write din (0 included): an empty formula's din=0 used to skip
        // the >0 guard and load came back as the constructor default 2 — mismatched with the
        // now-always-written empty formula key (the face snapped back to 2). dout needs no
        // twin: the default 1 equals FORMULA's legitimate minimum 1, so skipping restores it.
        // Non-formula nodes keep the original guard.
        if (type == NodeType.FORMULA || dynamicInputCount > 0) tag.putInt("din", dynamicInputCount);
        if (type == NodeType.FORMULA && dynamicOutputCount > 1) tag.putInt("dout", dynamicOutputCount);
        if (type == NodeType.FORMULA && outputLabels != null && !outputLabels.isEmpty()) {
            ListTag lbls = new ListTag();
            for (String l : outputLabels) lbls.add(net.minecraft.nbt.StringTag.valueOf(l));
            tag.put("outlbls", lbls);
        }
        if (type == NodeType.COMMENT) {
            tag.putFloat("cw", commentWidth);
            tag.putFloat("ch", commentHeight);
            if (commentBgColor != 0xFFFFF8E7) tag.putInt("cbg", commentBgColor);
            if (commentBorderColor != 0xFFE6D8B0) tag.putInt("cbr", commentBorderColor);
            if (commentTextColor != 0xFF333333) tag.putInt("ctx", commentTextColor);
        }
        if (!displayText.isEmpty()) tag.putString("dtext", displayText);
        if (textColor != 0) tag.putInt("tcol", textColor);
        if (type == NodeType.IMAGE || type == NodeType.IMAGE_SEQUENCE) {
            if (imagePixels != null) tag.putIntArray("ipx", imagePixels);
            // 画布尺寸仅非默认时写入，节省空间 / write canvas size only when non-default
            if (imageWidth != 16) tag.putInt("iw", imageWidth);
            if (imageHeight != 16) tag.putInt("ih", imageHeight);
        }
        if (type == NodeType.IMAGE_SEQUENCE && imageSequenceFrames != null && !imageSequenceFrames.isEmpty()) {
            ListTag framesTag = new ListTag();
            for (int[] frame : imageSequenceFrames) {
                framesTag.add(new net.minecraft.nbt.IntArrayTag(frame));
            }
            tag.put("iframes", framesTag);
        }
        // MUSIC：曲目 NBS 二进制直存节点 NBT（IMAGE 像素同款；可选键，旧档无感）
        // MUSIC: song bytes stored directly in node NBT (IMAGE-pixel style; optional key)
        if (type == NodeType.MUSIC && song != null) {
            tag.putByteArray("song", song.write());
        }
        tag.putFloat("lx", layoutX);
        tag.putFloat("ly", layoutY);
        tag.putFloat("ds", displayScale);
        tag.putFloat("dr", displayRotation);
        if (moveScale != 0.01f) tag.putFloat("ms", moveScale);
        if (layerIndex != 0) tag.putInt("layer", layerIndex);
        if (sortB != 0) tag.putInt("zb", sortB);
        if (expanded) tag.putBoolean("expanded", true);
        if (busConflict) tag.putBoolean("busConflict", true);
        if (subGraph != null) tag.put("subGraph", subGraph.save(registries));
        return tag;
    }

    public static GraphNode load(CompoundTag tag, HolderLookup.Provider registries) {
        String typeId = tag.getString("type");
        NodeType type = NodeType.BY_ID.get(typeId);
        String customId = null;
        if (type == null) {
            if (!typeId.isBlank()) {
                LOGGER.warn("GraphNode.load: unknown node type '{}' on node id {} — kept as a placeholder", typeId, tag.getInt("id"));
                return loadPlaceholder(tag, null);
            }
            // 缺失、空白、v0 非法序号没有可恢复身份，沿用旧版 CONST 兜底。
            // Missing or blank types and invalid v0 ordinals retain the legacy CONST fallback.
            LOGGER.warn("GraphNode.load: invalid node type '{}' on node id {} — degraded to CONST", tag.get("type"), tag.getInt("id"));
        } else if (type == NodeType.CUSTOM) {
            customId = tag.getString("cid");
            if (!CustomNodeRegistry.isRegistered(customId)) {
                // 与 CustomNodeType 的 id 约束一致。坏 cid 不得进入装载普查或保存任意载荷。
                // Match CustomNodeType's id grammar. Malformed ids cannot enter the census or retain opaque payloads.
                if (customId.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")) return loadPlaceholder(tag, customId);
                LOGGER.warn("GraphNode.load: custom node id {} has no valid 'cid' — keeping an empty shell", tag.getInt("id"));
                customId = null;
            }
        }
        GraphNode node = new GraphNode(tag.getInt("id"), type == null ? NodeType.CONST : type, customId, tag.getFloat("x"), tag.getFloat("y"));
        node.unknownTypeFallback = (type == null);
        node.restoreParams(tag);
        int ic = tag.getInt("icount");
        node.itemParams = new ItemStack[ic];
        for (int i = 0; i < ic; i++) {
            if (tag.contains("i" + i, Tag.TAG_COMPOUND))
                node.itemParams[i] = ItemStack.parseOptional(registries, tag.getCompound("i" + i));
            else
                node.itemParams[i] = ItemStack.EMPTY;
        }
        // Legacy save compatibility: REDSTONE nodes always need at least 2 frequency slots
        // 旧存档兼容：REDSTONE 节点始终需要至少 2 个频率槽
        if ((node.type == NodeType.REDSTONE_IN || node.type == NodeType.REDSTONE_OUT) && node.itemParams.length < 2) {
            ItemStack[] expanded = new ItemStack[]{ItemStack.EMPTY, ItemStack.EMPTY};
            System.arraycopy(node.itemParams, 0, expanded, 0, node.itemParams.length);
            node.itemParams = expanded;
        }
        if (tag.contains("sig")) node.signalName = tag.getString("sig");
        if (tag.contains("bands")) {
            ListTag bandsTag = tag.getList("bands", Tag.TAG_STRING);
            node.signalBands = new java.util.ArrayList<>();
            for (int i = 0; i < bandsTag.size(); i++)
                node.signalBands.add(bandsTag.getString(i));
        }
        if (tag.contains("bandTypes")) {
            ListTag typesTag = tag.getList("bandTypes", Tag.TAG_STRING);
            node.bandTypes = new java.util.ArrayList<>();
            for (int i = 0; i < typesTag.size(); i++) {
                // 未知码留 null 空标（不降级 FLOAT）：「解析不到即剪」——该槽位的触点连线
                // 在 rebuildInputCache 剪除后自愈 FLOAT。读取侧 bandType 对 null 降 FLOAT。
                // Unknown codes stay as a null marker (not degraded to FLOAT):
                // "unresolvable → prune" — wires touching the slot are cut in
                // rebuildInputCache, then it self-heals to FLOAT; bandType() degrades
                // null slots to FLOAT at read.
                node.bandTypes.add(PinType.byCode(typesTag.getString(i)));
            }
        }
        if (node.type == NodeType.BUS_OUT && tag.contains("busData")) {
            CompoundTag busData = tag.getCompound("busData");
            node.busInternalMap = new java.util.HashMap<>();
            for (String key : busData.getAllKeys())
                node.busInternalMap.put(key, busData.getFloat(key));
        }
        if (tag.contains("formula")) { node.formula = tag.getString("formula"); node.cachedScript = null; }
        if (tag.contains("din")) node.dynamicInputCount = tag.getInt("din");
        if (tag.contains("dout")) node.dynamicOutputCount = tag.getInt("dout");
        if (tag.contains("outlbls")) {
            ListTag lbls = tag.getList("outlbls", Tag.TAG_STRING);
            node.outputLabels = new java.util.ArrayList<>();
            for (int i = 0; i < lbls.size(); i++)
                node.outputLabels.add(lbls.getString(i));
        }
        if (tag.contains("cw")) node.commentWidth = tag.getFloat("cw");
        if (tag.contains("ch")) node.commentHeight = tag.getFloat("ch");
        if (tag.contains("cc")) node.commentBgColor = tag.getInt("cc"); // 旧版键 / legacy key
        if (tag.contains("cbg")) node.commentBgColor = tag.getInt("cbg");
        if (tag.contains("cbr")) node.commentBorderColor = tag.getInt("cbr");
        if (tag.contains("ctx")) node.commentTextColor = tag.getInt("ctx");
        if (tag.contains("dtext")) node.displayText = tag.getString("dtext");
        if (tag.contains("tcol")) node.textColor = tag.getInt("tcol");
        if (tag.contains("ipx")) node.imagePixels = tag.getIntArray("ipx");
        if (tag.contains("iw")) node.imageWidth = Math.max(1, Math.min(32, tag.getInt("iw")));
        if (tag.contains("ih")) node.imageHeight = Math.max(1, Math.min(32, tag.getInt("ih")));
        // 控制点加载（DEBUG_SIGNAL_GEN 手动曲线模式）
        // Control point loading (curve nodes: DEBUG manual / AMP dynamics / WSHAPE shape)
        if (node.isCurveNode()) {
            if (tag.contains("dcx")) {
                int[] dcx = tag.getIntArray("dcx");
                node.curveX = new float[dcx.length];
                for (int i = 0; i < dcx.length; i++) node.curveX[i] = Float.intBitsToFloat(dcx[i]);
            }
            if (tag.contains("dcy")) {
                int[] dcy = tag.getIntArray("dcy");
                node.curveY = new float[dcy.length];
                for (int i = 0; i < dcy.length; i++) node.curveY[i] = Float.intBitsToFloat(dcy[i]);
            }
        }
        if (tag.contains("iframes")) {
            var framesTag = tag.getList("iframes", Tag.TAG_INT_ARRAY);
            node.imageSequenceFrames = new java.util.ArrayList<>();
            for (int i = 0; i < framesTag.size(); i++) {
                node.imageSequenceFrames.add(framesTag.getIntArray(i));
            }
        }
        // MUSIC：曲目字节（可选键）；解析失败保留默认空曲，不破坏节点
        // MUSIC: song bytes (optional key); parse failure keeps an empty song, never breaks the node
        if (node.type == NodeType.MUSIC && tag.contains("song")) {
            try {
                node.song = NbsSong.read(tag.getByteArray("song"));
            } catch (RuntimeException e) {
                node.song = new NbsSong();
            }
        }
        if (tag.contains("lx")) node.layoutX = tag.getFloat("lx");
        if (tag.contains("ly")) node.layoutY = tag.getFloat("ly");
        if (tag.contains("ds")) node.displayScale = tag.getFloat("ds");
        if (tag.contains("dr")) node.displayRotation = tag.getFloat("dr");
        if (tag.contains("ms")) node.moveScale = tag.getFloat("ms");
        if (tag.contains("layer")) node.layerIndex = tag.getInt("layer");
        if (tag.contains("zb")) node.sortB = tag.getInt("zb");
        node.expanded = tag.getBoolean("expanded");
        node.busConflict = tag.getBoolean("busConflict");
        if (tag.contains("subGraph")) node.subGraph = NodeGraph.load(tag.getCompound("subGraph"), registries);
        // 迁移保护：ipx/帧数组长度与 W×H 不符时按最小长度重排（兼容旧档/异常数据）
        // Migration guard: re-fit pixel arrays whose length disagrees with W×H (legacy saves)
        fixImagePixelsToSize(node);
        return node;
    }

    // ── 画布尺寸工具（IMAGE / IMAGE_SEQUENCE）──────────────────────────────
    // Canvas-size utilities (IMAGE / IMAGE_SEQUENCE)

    /** 尺寸上限（渲染与 UI 约束）/ canvas size cap (render + UI constraint) */
    public static final int IMAGE_MAX_SIZE = 32;

    /**
     * Resize the node's pixel arrays to W×H, preserving old content top-left aligned;
     * new area is transparent. All IMAGE_SEQUENCE frames are resized the same way.
     * 将节点像素数组按新 W×H 重分配，左上角对齐保留旧内容，新增区域透明；
     * IMAGE_SEQUENCE 的全部帧同步重分配。
     */
    public static void resizeImagePixels(GraphNode n, int newW, int newH) {
        int oldW = n.imageWidth, oldH = n.imageHeight;
        n.imageWidth = newW; n.imageHeight = newH;
        if (n.imagePixels != null)
            n.imagePixels = cropCopy(n.imagePixels, oldW, oldH, newW, newH);
        if (n.imageSequenceFrames != null) {
            for (int i = 0; i < n.imageSequenceFrames.size(); i++)
                n.imageSequenceFrames.set(i, cropCopy(n.imageSequenceFrames.get(i), oldW, oldH, newW, newH));
        }
    }

    /**
     * Re-fit pixel arrays to the node's current W×H when lengths disagree (legacy or
     * partially-updated data). Flat min-length copy — used only for inconsistent saves.
     * 长度与当前 W×H 不符时按最小长度重排（旧档/部分更新数据）。扁平最小长度拷贝。
     */
    public static void fixImagePixelsToSize(GraphNode n) {
        int size = n.imageWidth * n.imageHeight;
        if (n.imagePixels != null && n.imagePixels.length != size)
            n.imagePixels = fitPixelArray(n.imagePixels, size);
        if (n.imageSequenceFrames != null) {
            for (int i = 0; i < n.imageSequenceFrames.size(); i++) {
                int[] f = n.imageSequenceFrames.get(i);
                if (f != null && f.length != size) n.imageSequenceFrames.set(i, fitPixelArray(f, size));
            }
        }
    }

    /**
     * Copy an arbitrary-length pixel array into a new array of the target length,
     * zero-padded / truncated at the end. 按目标长度重排像素数组，尾部补零/截断。
     */
    public static int[] fitPixelArray(int[] src, int targetLen) {
        int[] dst = new int[Math.max(0, targetLen)];
        java.util.Arrays.fill(dst, 0x00000000);
        if (src != null && dst.length > 0)
            System.arraycopy(src, 0, dst, 0, Math.min(src.length, dst.length));
        return dst;
    }

    /** Row-wise crop copy preserving the top-left content region. 逐行裁剪拷贝，保留左上角内容。 */
    private static int[] cropCopy(int[] src, int srcW, int srcH, int dstW, int dstH) {
        int[] dst = new int[dstW * dstH];
        java.util.Arrays.fill(dst, 0x00000000);
        int rows = Math.min(srcH, dstH), cols = Math.min(srcW, dstW);
        for (int y = 0; y < rows; y++)
            System.arraycopy(src, y * srcW, dst, y * dstW, cols);
        return dst;
    }
}
