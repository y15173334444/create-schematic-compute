package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeAdmission;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.RuntimeState;
import io.github.y15173334444.create_schematic_compute.graph.TopoStats;
import io.github.y15173334444.create_schematic_compute.network.BusBandSyncPacket;
import io.github.y15173334444.create_schematic_compute.network.BusChannelHelper;
import io.github.y15173334444.create_schematic_compute.network.ChannelOwner;
import io.github.y15173334444.create_schematic_compute.network.ClientboundGraphEvalPacket;
import io.github.y15173334444.create_schematic_compute.network.HostChannelCensus;
import io.github.y15173334444.create_schematic_compute.network.PrivateChannelTypePacket;
import io.github.y15173334444.create_schematic_compute.network.RuntimeStateSyncPacket;
import io.github.y15173334444.create_schematic_compute.network.SignalBus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 组合式图托管核心 —— 让挂在 Create {@code KineticBlockEntity} 继承线上的方块实体
 * （如 ProgrammableTransmission / CncGearbox）无需继承 {@link SyncedGraphBlockEntity}（原生 BlockEntity
 * 线，Java 单继承冲突）即可获得完整的图托管能力。
 * Composition-based graph-hosting core — lets block entities on Create's
 * {@code KineticBlockEntity} inheritance line (e.g. ProgrammableTransmission / CncGearbox) get full
 * graph-hosting capability without extending {@link SyncedGraphBlockEntity} (vanilla
 * BlockEntity line — Java single-inheritance conflict).
 *
 * <p>逻辑自 {@link SyncedGraphBlockEntity} 移植（Blueprint 风格的 recompileEvaluatorFull
 * 路径 + BUS 生命周期 + NBT 全套 + 编辑回弹保护），宿主 BE 持有一个本对象并在各
 * 生命周期钩子处转发。tick 编排骨架已两线共用（K23：{@link #tickBody} + {@link TickHooks}）；
 * 其余生命周期面仍由宿主转发。</p>
 * <p>Logic ported from {@link SyncedGraphBlockEntity} (Blueprint-style
 * recompileEvaluatorFull path + BUS lifecycle + full NBT handling + editor bounce-back
 * protection). The hosting BE owns one instance and forwards lifecycle hooks. The tick
 * orchestration is now shared by both lines (K23: {@link #tickBody} + {@link TickHooks});
 * the remaining lifecycle surfaces stay host-forwarded.</p>
 */
public class GraphHost {

    /** 最小全量同步间隔 tick。 / Min ticks between consecutive full syncs. */
    private static final int FULL_SYNC_GRACE_TICKS = 40;

    /** 宿主回调视图（图宿主契约）。 / Host callback view (the graph-host contract). */
    private final GraphBlockEntity owner;

    /** 托管节点图 —— 核心数据模型。 / Hosted node graph — core data model. */
    public NodeGraph graph = new NodeGraph();
    /** 是否每 tick 求值图。 / Whether to evaluate the graph every tick. */
    public boolean running = false;
    /** 运行时状态（PID 积分、触发器、延时队列等）。 / Runtime state (PID integrals, flipflops, delay queues...). */
    public final RuntimeState runtimeState = new RuntimeState();
    /** 红石链接 I/O 辅助器。 / Redstone link I/O helper. */
    protected final RedstoneLinkHelper rs;
    /** 每 tick 求值器；图变更时重建。 / Per-tick evaluator; rebuilt on graph change. */
    public GraphEvaluator evaluator = null;
    /** 上次构建求值器时的图代数。 / Graph generation at last evaluator build. */
    protected int lastGraphGeneration = -1;
    /** 上次求值的 BUS 哈希缓存。 / BUS hash cache from last evaluation. */
    protected final HashMap<Integer, Integer> lastBusHashMap = new HashMap<>();
    /** 待全量同步标志。 / Pending full-sync flag. */
    protected boolean needsFullSync = true;
    /** 上次全量同步时间。 / Last full-sync game time. */
    private long lastFullSyncGameTime = 0;
    /** 上次重编译的发布者键快照（删除/改名检测与释放的**唯一基线**；不别名——键集是独立
     *  拷贝，与图对象无别名关系，diff 恒真）。/ Publisher-key snapshot from the last
     *  recompile (the **sole baseline** for delete/rename detection and release; non-aliased —
     *  the key set is an independent copy holding no alias to the graph object, so the diff
     *  is always true). */
    private final Set<String> lastBusOutKeys = new HashSet<>();
    /** 服务端权威求值快照（客户端渲染读取）。 / Server-authoritative eval snapshot (client rendering). */
    public volatile EvalSnapshot cachedEvalSnapshot = EvalSnapshot.EMPTY;
    /** 本次运行中最近广播的求值快照，仅服务端写入。
     *  Last snapshot broadcast in the current run, set only on the server. */
    private EvalSnapshot lastSentEvalSnapshot;
    /** 首次 tick 注册 BUS 守卫。 / First-tick BUS registration guard. */
    private boolean busRegistrationPending = true;
    /** 客户端：图已从服务端加载。 / Client: graph loaded from server. */
    public transient boolean graphReady = false;
    /** 本地未 ACK op 计数（回弹保护）。 / Un-ACKed local ops (bounce guard). */
    public transient int pendingLocalOps = 0;

    /**
     * 求值器重建后的定制回调（宿主用它注入 encoderView 等）。
     * Post-rebuild evaluator customizer (host injects encoderView etc. through it).
     */
    @Nullable
    private Consumer<GraphEvaluator> evaluatorCustomizer;

    public GraphHost(GraphBlockEntity owner) {
        this.owner = owner;
        this.rs = new RedstoneLinkHelper(owner.asBlockEntity());
    }

    /** 设置求值器定制回调，并立即应用到现有求值器（若已存在）。
     *  Set the evaluator customizer; applies to an existing evaluator immediately if present. */
    public void setEvaluatorCustomizer(@Nullable Consumer<GraphEvaluator> c) {
        this.evaluatorCustomizer = c;
        if (evaluator != null && c != null) c.accept(evaluator);
    }

    // ── 宿主访问 / host accessors ──

    private BlockPos pos() { return owner.getBlockPos(); }
    @Nullable private net.minecraft.world.level.Level lvl() { return owner.getLevel(); }
    private void markDirty() { owner.setChanged(); }

    /** 触发放块更新使追踪客户端收到新 getUpdateTag。
     *  Trigger a block update so tracking clients receive a fresh getUpdateTag. */
    private void pushBlockUpdate() {
        owner.sendBlockUpdated();
    }

    // ── tick 编排骨架（K23 收敛）/ tick orchestration skeleton (K23) ──

    /** ⑤ 停机检查的执行位（偏差矩阵「停止路径」列的三种口径）。
     *  Where the stopped-host check runs (the three shapes of the matrix's stop-path column). */
    public enum StopSlot {
        /** ③ 之前（Speaker：停止早退先于图检查）。 / before ③ (Speaker: the stop early-return precedes the graph check). */
        BEFORE_GRAPH_CHECK,
        /** ③ 与 ④ 之间（Monitor / SpeedProxy：停机不重编译）。 / between ③ and ④ (Monitor / SpeedProxy: no recompile while stopped). */
        AFTER_GRAPH_CHECK,
        /** ④ 之后（Blueprint 基准口径）。 / after ④ (the Blueprint baseline). */
        AFTER_RECOMPILE,
    }

    /** ⑨ 求值档（偏差矩阵「evaluate」列的三档）。档位合一（2026-10-31 拍板）：原 4 参
     *  SeatInput 无状态档并入全状态档——七类时序/状态节点在 Sensor/ControlSeat 上随
     *  runtimeState 三表真正工作，静默空转怪癖熄灭。
     *  The evaluate variant (the matrix's three forms). Tier unification (2026-10-31
     *  ruling): the old 4-arg SeatInput stateless form merged into the full-state
     *  form — the seven timing/state types actually run on Sensor/ControlSeat via
     *  runtimeState's tables, the silently-idling quirk extinguished. */
    public enum EvalVariant {
        /** 全状态档：delay/flipflop/pulse 走宿主权威状态表（runtimeState 三表），seat 随行
         *  （Sensor / ControlSeat 的座椅输入；其余宿主零值）。八宿主。
         *  The full-state form: delay/flipflop/pulse ride the host's authoritative maps
         *  (runtimeState's three tables), seat riding along (the Sensor / ControlSeat
         *  seat input; zero state on the other hosts). Eight hosts. */
        FULL_STATE,
        /** 3 参基础档（Monitor / KineticGauge / SpeedProxy；内部按空状态表走全状态路径）。
         *  The 3-arg basic form (internally routes the full-state path with empty maps). */
        BASIC,
        /** 空表档：SeatInput + 每 tick 丢弃的空状态表（Radar —— 时序节点不跨 tick 演进）。
         *  Empty-table form: SeatInput + throwaway per-tick state maps (Radar — timing nodes
         *  never evolve across ticks). */
        EMPTY_TABLE,
    }

    /**
     * tick 骨架的宿主钩子（K23）：模板步序住骨架，宿主特有行为经本接口的缝与策略保留。
     * 默认值 = Blueprint 基准口径；各宿主只覆写自己的偏差列。**组合不建继承层次**——
     * 宿主 BE 直接实现本接口并把 {@code this} 传给 {@link #tickBody(TickHooks)}。
     * Host hooks for the tick skeleton (K23): the template step order lives in the
     * skeleton, host-specific behaviour rides the seams and policies below. Defaults =
     * the Blueprint baseline; each host overrides only its own deviation columns.
     * **Composition, no inheritance hierarchy** — the host BE implements this interface
     * and hands {@code this} to {@link #tickBody(TickHooks)}.
     */
    public interface TickHooks {

        // ── 步序策略（偏差矩阵各列的变体）/ step policy (the matrix's column variants) ──

        /** ② LIT 属性；null = 本宿主无 ②（KineticGauge / CncGearbox / PT / Speaker）。
         *  Step ② LIT property; null = this host has no step ②. */
        @Nullable
        default BooleanProperty litProperty() { return null; }

        /** ② 属性缺席时中止本 tick（蓝图机等六宿主口径）；false = 跳过 ② 继续（功放电脑 / 雷达）。
         *  两形在 12 块方块均注册 LIT 的前提下逐调用等价（hasProperty 恒真）。
         *  Step ②: abort the tick when the property is absent (six hosts); false = skip
         *  step ② and continue (AmplifierComputer / Radar). Both shapes are
         *  call-for-call equivalent since every block registers LIT. */
        default boolean litAbsentAbortsTick() { return true; }

        /** ④ 重编译档：true = Light（Monitor / KineticGauge / SpeedProxy），false = Full。
         *  Step ④ recompile variant: true = Light, false = Full. */
        default boolean lightRecompile() { return false; }

        /** ⑤ 停机检查的执行位。 / Step ⑤ stop-check slot. */
        default StopSlot stopSlot() { return StopSlot.AFTER_RECOMPILE; }

        /** ⑤ 停机后是否立即结束本 tick；false = 落入共用尾段（CncGearbox / PT 的 if/else 口径）。
         *  Step ⑤: end the tick on stop; false = fall into the shared tail (the
         *  CncGearbox / PT if-else shape). */
        default boolean stopEndsTick() { return true; }

        /** ⑥ 刷新档：true = refreshInputsActive（A 档），false = refreshInputs（H 档，混合回退）。
         *  Step ⑥ refresh variant: true = refreshInputsActive (A), false = refreshInputs (H). */
        default boolean activeInputRefresh() { return false; }

        /** ⑨ 求值档（逐宿主必填——矩阵 ⑨ 列即此声明）。 / Step ⑨ evaluate variant —
         *  required per host (this declaration IS the matrix's ⑨ column). */
        EvalVariant evalVariant();

        /** ⑨ 全状态档/空表档的座位输入构造（Sensor / ControlSeat / Radar；其余宿主零值）。
         *  Step ⑨ seat input for the full-state/empty-table forms (zero state elsewhere). */
        default GraphEvaluator.SeatInputState seatInput() {
            return new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0);
        }

        /** ⑦ 冲突自愈的**遗留第二挂点**在位（六宿主）。注意：自愈的**主**挂点在 ①
         *  {@link #ensureBusRegistered()} 内（92d0dbf：每 tick 开头、图停止也跑、先于频段
         *  收敛）——其余六宿主**不**声明本步，避免同一 tick 双跑自愈（宿主编排批迁移账）。
         *  Step ⑦: the legacy second self-heal hook is present (six hosts). The PRIMARY
         *  heal already runs inside ① {@link #ensureBusRegistered()} (92d0dbf: every tick
         *  start, stopped or running, before the band convergence) — the other six hosts
         *  do NOT declare this step, avoiding a double heal per tick (host-orchestration
         *  migration account). */
        default boolean wantsStep7Recover() { return false; }

        /** ⑬ 触发器差分广播在位（全状态档八宿主；BASIC / EMPTY_TABLE 档宿主无此步——
         *  矩阵 ⑬ 列口径原样）。
         *  Step ⑬ flipflop-diff broadcast present (the eight full-state hosts; the
         *  BASIC / EMPTY_TABLE hosts carry no such step). */
        default boolean wantsFlipflopDiff() { return false; }

        // ── hook 缝（宿主特有行为按模板位置插入）/ seams (host behaviour at template slots) ──

        /** 缝 0：守卫后、① 前（KineticGauge 读数推送 / CncGearbox autoSenseInputFace）。
         *  Seam 0: after the guard, before ①. */
        default void afterGuard() {}

        /** 缝 1：⑮ 后、② 前（ControlSeat 消费输入 / Speaker 红石静音采样 / Radar 扫描关卡捕获）。
         *  Seam 1: after ⑮, before ②. */
        default void beforeLit() {}

        /** 缝 2：⑤ 早退后、③ 前（CncGearbox 离合意图复位 / PT 分叉前快照）。
         *  Seam 2: after the ⑤ early-return, before ③. */
        default void beforeGraphCheck() {}

        /** 缝 3：④/⑤ 后、⑥ 前（Sensor 姿态/加速度、Radar 扫描段、Speaker 音频注入）。
         *  Seam 3: after ④/⑤, before ⑥. */
        default void beforeInputs() {}

        /** 缝 4：⑦ 后、⑧ 前（AmplifierComputer 传输表剪枝 + 注入）。 / Seam 4: after ⑦, before ⑧. */
        default void afterRecover() {}

        /** 缝 5：⑧ 后、⑨ 前（ControlSeat mode-1 inflate + 姿态/加速度、Radar 注入）。
         *  Seam 5: after ⑧, before ⑨. */
        default void beforeEval() {}

        /** 缝 6：⑨ 后、⑩ 前（Radar setRadarPos(null) 清理）。 / Seam 6: after ⑨, before ⑩. */
        default void afterEval() {}

        /** 缝 7：⑩ 后、⑪ 前（Monitor 红石差分推送）。 / Seam 7: after ⑩, before ⑪. */
        default void afterWriteOutputs() {}

        /** 缝 8：⑫⑬ 后、共用尾段前（CncGearbox 指令推进 / PT 控制源判定 / SpeedProxy 转速落盘 /
         *  AmplifierComputer 频谱推进）。 Seam 8: after ⑫⑬, before the shared tail. */
        default void afterEvalBroadcast() {}

        /** 缝 9：⑭ 前（CncGearbox 编码器/离合/运行态、PT 目标回填/对账/差分发包）。
         *  Seam 9: before ⑭. */
        default void beforeSetChanged() {}

        /** 缝 10：⑭ 后（Radar 两平面同步尾段）。 / Seam 10: after ⑭. */
        default void afterSetChanged() {}

        /** ⑤ 停机路径本体。默认 = onStopRunning()；Radar 保留内联形态、AmplifierComputer /
         *  CncGearbox / PT 追加各自复位。 Step ⑤ stop-path body. Default = onStopRunning();
         *  Radar keeps its inlined shape, AmplifierComputer / CncGearbox / PT append resets. */
        default void stopBody(GraphHost engine) { engine.onStopRunning(); }
    }

    /**
     * 规范 tick 编排·**前段**（K23 收敛 + 全局拓扑重排 §5.2 A 拆分）——12 份宿主 tick 体的
     * 共同编排分两面：本方法 = BE tick 内跑的<b>前段</b>（①–⑦ + ⑮ + ②③④⑤ + 世界侧输入
     * 采样），求值段（⑧–⑬ + ⑭ 尾段）移入 {@link #evalSegment}（Post 求值遍逐宿主调用）。
     * 宿主特有行为经 {@link TickHooks} 缝/策略逐宿主保留（含全部偏差与缺失）。
     * 前段步序 = Blueprint 基准口径（矩阵编号 ≠ 执行位：⑮ 紧随 ①，见 P1-8）：
     * ①ensureBusRegistered → ⑮flushPendingFullSync → ②LIT → ③checkGraphChanged →
     * ④重编译(F/L) → ⑤停止路径 → ⑥refreshInputs(A/H) → ⑦recoverConflictedChannels(遗留挂点)
     * → <b>登记 {@link HostEvalPass}（未早退宿主入队）</b>。
     * The canonical tick orchestration, **prologue face** (K23 convergence + the global
     * topology reordering's §5.2 A split) — the common orchestration of the twelve host
     * tick bodies now has two faces: this method is the <b>prologue</b> running inside the
     * BE tick (①–⑦ + ⑮ + ②③④⑤ + the world-side input sampling), while the evaluation
     * segment (⑧–⑬ + the ⑭ tail) moved into {@link #evalSegment} (called per host by the
     * Post evaluation pass). Host-specific behaviour rides the {@link TickHooks}
     * seams/policies with every deviation and gap preserved verbatim. The prologue step
     * order = the Blueprint baseline (the matrix numbers are labels, not execution order:
     * ⑮ runs right after ①, see P1-8).
     *
     * <p>① 语义钉死（92d0dbf，v1.2.6.1 冲突自愈）：ensureBusRegistered 在每个 tick 开头、
     * **先于一切早退**执行——图停止也跑（内含冲突自愈 + issue #15 频段收敛 + 音频标志
     * 推送），自愈先于收敛。⑤ 的执行位/形态、④ F/L、⑥ A/H、⑦ 遗留挂点均按宿主声明保留；
     * 位置语义不得动：⑮ 在停机早退之前（P1-8）、⑦ 在 ⑥ 与（移至 Post 的）⑧ 之间。
     * ⑥ 的世界读取（红石链接整网扫描）留在 tick 开头采样——与 Post 时点采样同为每 tick
     * 一次，选 tick 开头是因为它紧邻雷达扫描（缝 1/3，宿主自身 tick 工作）且与求值序解耦
     * （输入采样按宿主自身时机，通道收敛才按全局拓扑序）。
     * The ① semantics are frozen (92d0dbf, the v1.2.6.1 conflict self-heal):
     * ensureBusRegistered runs at the top of every tick **before every early return** —
     * stopped graphs included (it carries the conflict heal + the issue-15 band
     * convergence + the audio-flag push), the heal ahead of the convergence. The ⑤
     * slot/shape, ④ F/L, ⑥ A/H and the ⑦ legacy hook follow the host declarations; the
     * position semantics are frozen: ⑮ before every stop early-return (P1-8), ⑦ between ⑥
     * and (the Post-relocated) ⑧. ⑥'s world read (the whole-network redstone-link scan)
     * keeps sampling at tick start — the same once-per-tick as Post-time sampling would be;
     * tick-start wins because it sits next to the radar scan (seams 1/3, the host's own
     * tick work) and stays decoupled from the evaluation order (input sampling keeps the
     * host's own timing; only the channel convergence rides the global topological order).
     *
     * <p><b>早退与登记的对应（行为面与前状态逐位一致）</b>：② 缺席中止、⑤ 早退口径
     * （stopEndsTick=true 十宿主）返回时<b>不登记</b>——旧 tick 体在这些路径上同样跳过求值
     * 段与尾段；⑤ if/else 形态（CncGearbox / PT）落穿到登记——尾段（缝 9/⑭/缝 10）在
     * Post 遍照跑，与旧共用尾段口径一致。</p>
     * <p><b>Early returns vs arming (the behaviour face stays bit-identical)</b>: the ②
     * absent-property abort and the ⑤ early-return shape (ten hosts,
     * stopEndsTick=true) return <b>without arming</b> — the old tick body skipped the
     * evaluation segment and the tail on exactly these paths; the ⑤ if/else shape
     * (CncGearbox / PT) falls through to arming — the tail (seam 9 / ⑭ / seam 10) still
     * runs in the Post pass, matching the old shared-tail shape.</p> */
    public void tickBody(TickHooks h) {
        // ── 守卫 / guard ──
        if (lvl() == null || lvl().isClientSide()) return;
        // ── 维度作用域（§6.4 步骤 2 隔离修复）：整个 tick 体在宿主自己的维度键空间内跑 ——
        //    ① 注册/收敛/类型推送、④ 重编译路径、⑨ 求值（经 SignalBusPort 的通道读写与
        //    私有/频段向量值）、⑤ 停机撤值全部命中同一前缀键空间，两个维度的同名通道从此
        //    互不串值。runInDimension 保证每条早退路径都恢复作用域；ChannelHelper 的服务端
        //    方法自带同款作用域，嵌套恢复先前值即回原样。
        // ── Dimension scope (the §6.4 step-2 isolation fix): the whole tick body runs inside
        //    the host's own dimension keyspace — ① registration/convergence/type push, ④ the
        //    recompile paths, ⑨ evaluation (channel reads/writes and private/band vector values
        //    via SignalBusPort) and ⑤ the stop-path withdrawal all hit the same prefixed
        //    keyspace, so same-named channels in two dimensions can no longer cross-contaminate.
        //    runInDimension restores the scope on every early return; the ChannelHelper server
        //    methods carry the same scope themselves, so nesting restores the previous value.
        String dimensionId = lvl().dimension().location().toString();
        SignalBus.runInDimension(dimensionId, () -> {
            h.afterGuard();

            // ① BUS 注册（92d0dbf 语义：内含冲突自愈 + issue #15 频段收敛 + 音频标志推送；
            //    图停止也跑、自愈先于收敛——见 ensureBusRegistered）。
            // ① BUS registration (92d0dbf semantics: conflict heal + issue-15 band convergence
            //    + audio-flag push inside; runs stopped, heal before convergence).
            ensureBusRegistered();
            // ⑮ 挂起全量同步冲刷（P1-8）：必须位于**一切**早退之前——停机宿主也要能把图
            //    推给新加入的编辑者。矩阵编号⑮列在末位，执行位在①之后（Blueprint 基准）。
            // ⑮ pending-full-sync flush (P1-8): before EVERY early return so a stopped host
            //    still ships its graph to a newly joined editor. The matrix numbers it last;
            //    it executes right after ① (Blueprint baseline).
            flushPendingFullSync();
            h.beforeLit();

            // ② LIT 指示同步（8 宿主有、4 宿主无）。形态归一：原「缺席即中止 / 缺席即跳过」
            //    两形在全部方块均注册 LIT（hasProperty 恒真）下逐调用等价，缺席分支语义仍按
            //    宿主保留（litAbsentAbortsTick）。
            // ② LIT indicator sync (8 hosts, 4 without). Shape unified: the old
            //    "abort-on-absent / skip-on-absent" pair is call-for-call equivalent since
            //    every block registers LIT (hasProperty always true); the absent-branch
            //    semantics still follow the host (litAbsentAbortsTick).
            BooleanProperty lit = h.litProperty();
            if (lit != null) {
                boolean shouldBeLit = running && !graph.nodes.isEmpty();
                var st = owner.asBlockEntity().getBlockState();
                if (st.hasProperty(lit)) {
                    if (st.getValue(lit) != shouldBeLit)
                        lvl().setBlock(pos(), st.setValue(lit, shouldBeLit), 3);
                } else if (h.litAbsentAbortsTick()) {
                    return;
                }
            }

            // ⑤ 停机路径——执行位按宿主（StopSlot），形态按 stopEndsTick：
            //    早退口径（十宿主）返回；CncGearbox / PT 的 if/else 口径落共用尾段。
            // ⑤ stop path — slot per host (StopSlot), shape per stopEndsTick: the
            //    early-return shape (ten hosts) bails; the CncGearbox / PT if-else shape
            //    falls into the shared tail.
            if (h.stopSlot() == StopSlot.BEFORE_GRAPH_CHECK && !running) {
                h.stopBody(this);
                return;
            }
            h.beforeGraphCheck();

            // ③ 图变更检测（红石链路注册的唯一自愈口，P2-18）
            // ③ graph-change detection (the only self-heal for link registration, P2-18)
            rs.checkGraphChanged(graph);

            if (h.stopSlot() == StopSlot.AFTER_GRAPH_CHECK && !running) {
                h.stopBody(this);
                return;
            }

            // ④ 重编译：F = 全状态保留 / L = 轻量（debugTime）
            // ④ recompile: F = state-preserving / L = light (debugTime)
            if (graphChanged()) {
                if (h.lightRecompile()) recompileEvaluatorLight();
                else recompileEvaluatorFull();
            }

            if (h.stopSlot() == StopSlot.AFTER_RECOMPILE && !running) {
                h.stopBody(this);
                if (h.stopEndsTick()) return;
            }

            if (running) {
                h.beforeInputs();
                // ⑥ 刷新红石链路输入（A = Active / H = Hybrid 混合回退）——世界侧输入采样
                //    留在 tick 开头（红石链接整网扫描 = 本宿主自身的 tick 工作，与雷达扫描
                //    缝 1/3 同期；采样时点论证见类 javadoc）。
                // ⑥ refresh redstone-link inputs (A = Active / H = Hybrid fallback) — the
                //    world-side input sampling stays at tick start (the whole-network
                //    redstone-link scan is this host's own tick work, alongside the radar
                //    scan seams 1/3; the sampling-time argument lives in the class javadoc).
                if (h.activeInputRefresh()) rs.refreshInputsActive();
                else rs.refreshInputs();
                // ⑦ 冲突频道自愈的**遗留第二挂点**（六宿主声明在位；主挂点已在 ① 内先行，
                //    Blueprint 样板：接管 + 超时回收；有恢复才全量同步 + 立即发包）。
                // ⑦ the legacy second conflicted-channel self-heal hook (declared by six
                //    hosts; the primary heal already ran inside ① — Blueprint style:
                //    takeover + stale-owner reclaim; full sync + immediate push only on recovery)
                if (h.wantsStep7Recover() && BusChannelHelper.recoverConflictedChannels(graph, pos(), lvl())) {
                    requestFullSync();
                    pushBlockUpdate();
                }
                h.afterRecover();
            }
            // 求值段（⑧–⑬ + ⑭ 尾段）已移入 Post 的宿主级拓扑序求值遍（§5.2 A）：本前段
            // 未早退的宿主在此登记入队。停机且早退口径的宿主（上方 return）不入队——旧
            // tick 体在这些路径上同样不跑求值段与尾段，行为面逐位一致。
            // The evaluation segment (⑧–⑬ + the ⑭ tail) moved into the Post host-level
            // topological evaluation pass (§5.2 A): hosts whose prologue did not early-return
            // arm here. A stopped host on the early-return shape (the returns above) never
            // arms — the old tick body skipped the segment and the tail on exactly these
            // paths, so the behaviour face stays bit-identical.
            HostEvalPass.arm(new TopoStats.HostId(dimensionId, pos().getX(), pos().getY(), pos().getZ()),
                this, h, dimensionId);
        });
    }

    /**
     * 规范 tick 编排·**求值段**（§5.2 A 全局拓扑重排）——由 {@link HostEvalPass#runPostPass}
     * 在 {@code ServerTickEvent.Post} 的宿主级拓扑序遍里逐宿主调用；本 tick 真正走过
     * {@link #tickBody} 前段的宿主才会被调用。段内步序与拆分前逐位一致：
     * ⑧buildInputs → 缝5 → ⑨evaluate(6/4/3/空表，口径 A 上下文两端) → 缝6 → ⑩writeOutputs
     * → 缝7 → ⑪broadcastEvalSnapshot → ⑫syncIfBandsChanged → ⑬broadcastFlipflopDiff
     * → 缝8 → 尾段：缝9 → ⑭markDirty → 缝10。停机宿主跳过 ⑧–⑬、只跑尾段——与拆分前
     * {@code if (running)} 的共用尾段口径逐位一致。
     * The canonical tick orchestration, **evaluation-segment face** (§5.2 A's global
     * topology reordering) — called per host by {@link HostEvalPass#runPostPass} inside the
     * host-level topological pass of {@code ServerTickEvent.Post}; only hosts that genuinely
     * ran their {@link #tickBody} prologue this tick get called. The in-segment step order
     * is bit-identical to the pre-split body: ⑧ buildInputs → seam 5 → ⑨ evaluate (the
     * 6/4/3/empty-table forms, the criterion-A context at both ends) → seam 6 → ⑩
     * writeOutputs → seam 7 → ⑪ broadcastEvalSnapshot → ⑫ syncIfBandsChanged → ⑬
     * broadcastFlipflopDiff → seam 8 → the tail: seam 9 → ⑭ markDirty → seam 10. A stopped
     * host skips ⑧–⑬ and runs only the tail — bit-identical to the pre-split
     * {@code if (running)} shared-tail shape.
     *
     * @param h           宿主钩子（缝 5–10 的宿主偏差） / the host hooks (the seam 5–10
     *                    deviations)
     * @param dimensionId 前段捕获的维度 id（求值段在宿主自己的维度键空间内跑，与前段同一
     *                    作用域形态） / the dimension id captured by the prologue (the
     *                    segment runs inside the host's own dimension keyspace, the same
     *                    scope shape as the prologue)
     */
    public void evalSegment(TickHooks h, String dimensionId) {
        SignalBus.runInDimension(dimensionId, () -> {
            if (running) {
                // ⑧ 按图构建求值输入 / build evaluation inputs from the graph
                var in = rs.buildInputs(graph);
                h.beforeEval();
                // ⑨ 求值——档位合一（2026-10-31 拍板）：全状态档 seat + runtimeState 三表，
                // 七类时序/状态节点真正工作；BASIC 弃置三表、EMPTY_TABLE seat + 弃置三表。
                // ⑨ evaluate — tier unification (2026-10-31 ruling): the full-state form
                //    passes seat + runtimeState's three tables so the seven timing/state
                //    types actually run; BASIC uses throwaway tables, EMPTY_TABLE seat +
                //    throwaway tables.
                float dt = 0.05f;
                // 求值宿主上下文（§3.3 + §5.3 切边路由）：求值记录点的宿主归属依据（口径 A）
                // 与被切读的读者身份（ChannelCuts 快照路由）共用同一静态。无条件设/清
                // （切边路由不受采集门控——§5.3 语义必须恒在）；try/finally 保证任何求值
                // 异常路径都恢复先前值；ENCAP 子求值器经同一静态天然延续，无需改求值重载。
                // 客户端本地求值永不进入本方法（前段 guard 已挡），§3.3 的采样语义闸门不变。
                // The evaluation-host context (§3.3 + §5.3's cut routing): the host attribution
                // of the evaluation record points (criterion A) and the cut reader's identity
                // (ChannelCuts snapshot routing) share one static. Set/cleared unconditionally
                // (the cut routing is not gated on collection — §5.3's semantics must always
                // be in force); try/finally restores the previous value on every exception
                // path; ENCAP sub-evaluators continue through the same static, no evaluation
                // overloads changed. Client-local evaluation never enters this method (the
                // prologue guard blocks it), so §3.3's sampling-semantics gate stands.
                TopoStats.HostId topoPrev = TopoStats.beginEvalContext(
                    new TopoStats.HostId(dimensionId, pos().getX(), pos().getY(), pos().getZ()));
                // §5.3 切边读路由：被切读者的求值端口经快照感知包装（无切边 = 原端口，
                // 零开销快路）。被切边读上一 tick 末快照、其余实时——S3 的语义在此落地。
                // §5.3's cut read routing: a cut reader's evaluation port rides the
                // snapshot-aware wrapper (no cuts = the bare port, the zero-overhead fast
                // path). A cut edge reads last tick's snapshot, everything else live — S3's
                // semantics land here.
                io.github.y15173334444.create_schematic_compute.graph.SignalBusPort port =
                    io.github.y15173334444.create_schematic_compute.graph.ChannelCuts.wrap(
                        io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
                evaluator.setSignalBus(port);
                List<GraphEvaluator.OutputResult> results;
                try {
                    results = switch (h.evalVariant()) {
                        case FULL_STATE -> evaluator.evaluate(in, runtimeState.pidState, dt, h.seatInput(),
                            runtimeState.delayQueues, runtimeState.flipflopStates, runtimeState.pulseTimers);
                        case BASIC -> evaluator.evaluate(in, runtimeState.pidState, dt);
                        case EMPTY_TABLE -> evaluator.evaluate(in, runtimeState.pidState, dt, h.seatInput(),
                            new HashMap<>(), new HashMap<>(), new HashMap<>());
                    };
                } finally {
                    TopoStats.endEvalContext(topoPrev);
                }
                h.afterEval();
                // ⑩ 写出红石输出 / write redstone outputs
                rs.writeOutputs(results);
                h.afterWriteOutputs();
                // ⑪ 求值快照广播（DEBUG_PROBE 采样）/ broadcast eval snapshot (DEBUG_PROBE)
                broadcastEvalSnapshot();
                // ⑫ 频段变更同步（12 宿主统一在位：275ec03 直呼形态收编进骨架，开关退役）
                // ⑫ band-change sync (wired for all twelve: the 275ec03 direct-call form
                //    absorbed into the skeleton, the switch retired)
                BusChannelHelper.syncIfBandsChanged(graph, pos(), lastBusHashMap, lvl());
                // ⑬ 触发器差分广播（基线去重，无变化零发包；BASIC / EMPTY_TABLE 档宿主无此步）
                // ⑬ flipflop-diff broadcast (baseline-diffed, silent while unchanged; the
                //    BASIC / EMPTY_TABLE hosts carry no such step)
                if (h.wantsFlipflopDiff()) broadcastFlipflopDiff();
                h.afterEvalBroadcast();
            }
            h.beforeSetChanged();
            // ⑭ 运行态落盘标记 / running-state persist marker
            markDirty();
            h.afterSetChanged();
        });
    }

    // ── BUS 生命周期 / BUS lifecycle ──

    /** 每个 tick 开始调用：保证 BUS 通道至少注册一次（旧存档自动修复），并维护
     *  「BUS_IN 的频段列表 = 频道定义」这条不变量（issue #15）。
     *  Call at tick start: guarantees channels register at least once (auto-repairs old saves) and
     *  maintains the invariant "a BUS_IN's band list equals the channel definition" (issue #15). */
    public void ensureBusRegistered() {
        if (busRegistrationPending) {
            busRegistrationPending = false;
            registerBusChannels();
        }
        // 冲突自愈先行（全宿主统一挂点，图停止运行也跑）：候选必须在**同一 tick 内**先接管、
        // 把频段定义带回来，再跑下面的收敛 —— 否则持有者改名走人后定义缺失，收敛与 BUS_IN
        // 只能看到空（用户症状：B 改名走人后 BUS_IN 频段被清，要手动去刷 BUS_OUT 才发得回来）。
        // 旧挂点散在各宿主 tick 且排在 isRunning() 早退之后：图一停就没人自愈。
        // Recovery first (one hook for every host, stopped or running): a claimant must take
        // over and bring the band definition back within the same tick, before the convergence
        // below runs — otherwise a departed holder leaves the definition missing and the
        // convergence/BUS_INs see only emptiness (user symptom: after B renamed away the BUS_IN
        // lost its bands and only a manual BUS_OUT refresh brought them back). The old per-host
        // hooks sat behind the isRunning() early return, so a stopped graph never self-healed.
        if (BusChannelHelper.recoverConflictedChannels(graph, pos(), lvl())) {
            requestFullSync();
            markDirty();
            pushBlockUpdate();
        }
        // issue #15：把本图 BUS_IN 的频段列表收敛到频道定义，**只有真的变了才发**节点数据。
        // 频道**无已加载发布方**时整轮跳过 —— 缺席不是定义，见 convergeBusInBands。
        // 走 **BusBandSyncPacket**（按方块 + 频道名推，客户端只改匹配节点的频段列表）——
        // **绝不能**改用整图 NBT 推送（flagFullSync），那会冲掉正在进行的编辑。
        // 挂在这里是因为**每个**图宿主每 tick 都会调用本方法（9 个宿主统一），无需在各宿主里
        // 重复挂接；只挂在 syncIfBandsChanged 上会漏掉 Monitor / 变速箱 / 可编程变速箱 / SpeedProxy。
        // issue #15: converge this graph's BUS_IN bands to the channel definition and send node
        // data only when that actually changed something. Channels with **no loaded publisher**
        // are skipped for the pass — absence is not a definition; see convergeBusInBands.
        // It travels as a **BusBandSyncPacket**
        // (per block + channel name; the client only rewrites the matching nodes' band lists) —
        // never as a whole-graph NBT push (flagFullSync), which would clobber edits in flight.
        // This hook lives here because **every** graph host calls this method each tick (all nine
        // of them); hanging it only off syncIfBandsChanged would miss Monitor, the gearbox, the
        // programmable transmission and SpeedProxy.
        if (lvl() instanceof ServerLevel sl) {
            var changedChannels = BusChannelHelper.convergeBusInBands(graph);
            if (!changedChannels.isEmpty()) {
                markDirty();   // 收敛结果要落盘 / persist the converged lists
                for (var e : changedChannels.entrySet()) {
                    PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(pos()),
                        new BusBandSyncPacket(pos(), e.getKey(), e.getValue()));
                }
            }
            // 私有读方收敛（convergeBusInBands 的私有面）：读方槽随频道定义，改型按
            // 「类型换段重绑 + 对端不匹配剪除」裁线（类型合法性优先于保线）——跨图读方的
            // 服务端权威侧；客户端由 clientTick 的戳跟随同步收敛（两侧同内核）。
            // The private reader convergence (convergeBusInBands' private face): reader
            // slots follow the channel definition, retypes cut mismatched wires via the
            // type-segment rebind (type legality wins over keeping wires) — the server's
            // authoritative side for cross-graph readers; the client converges through its
            // clientTick stamp follow (the same kernel on both sides).
            if (BusChannelHelper.convergePrivateInTypes(graph)) markDirty();
            pushTypeChanges(sl);
        }
    }

    /** 每频道上次推送的定义版本（pushTypeChanges 的去重缓存；宿主实例生命周期）。
     *  Per-channel last-pushed definition version (pushTypeChanges dedup cache; host lifetime). */
    private final java.util.Map<String, Integer> pushedTypeStamps = new java.util.HashMap<>();

    /** 频段**声明载荷类型**推送：本图引用的每个频道，定义版本与上次推送不同就重发频段定义 +
     *  类型码。发布方求值器负责把声明类型写入 SignalBus，这里只管变化检测与投递。
     *  Push per-band declared payload types: for every channel this graph references, resend
     *  the band definition + type codes when the definition version moved past the last push.
     *  The publisher's evaluator writes the declarations into SignalBus; this only detects
     *  and ships.
     *  <p>私有频道同款（引脚类型变换的同步面）：本图引用的私有名，定义版本变了就推
     *  {@link PrivateChannelTypePacket}。缓存键带表前缀——BUS 与私有分表，同名各自计版。</p> */
    private void pushTypeChanges(ServerLevel sl) {
        var busNames = new java.util.HashSet<String>();
        var privateNames = new java.util.HashSet<String>();
        for (var n : graph.nodes) {
            if (n.signalName.isEmpty()) continue;
            if (n.type == NodeType.BUS_IN || n.type == NodeType.BUS_OUT) busNames.add(n.signalName);
            else if (n.type == NodeType.PRIVATE_IN || n.type == NodeType.PRIVATE_OUT) privateNames.add(n.signalName);
        }
        for (String busName : busNames) {
            int stamp = io.github.y15173334444.create_schematic_compute.network.SignalBus.bandTypeStamp(busName);
            Integer sent = pushedTypeStamps.get("B:" + busName);
            if (sent != null && sent == stamp) continue;
            var bands = io.github.y15173334444.create_schematic_compute.network.SignalBus.getBands(busName);
            if (bands == null || bands.isEmpty()) { pushedTypeStamps.put("B:" + busName, stamp); continue; }
            var types = io.github.y15173334444.create_schematic_compute.network.SignalBus.getBandTypes(busName);
            var codes = new java.util.ArrayList<String>(bands.size());
            for (String band : bands) codes.add(types
                .getOrDefault(band, io.github.y15173334444.create_schematic_compute.graph.PinType.FLOAT).code);
            PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(pos()),
                new BusBandSyncPacket(pos(), busName, bands, codes));
            pushedTypeStamps.put("B:" + busName, stamp);
        }
        for (String name : privateNames) {
            int stamp = io.github.y15173334444.create_schematic_compute.network.SignalBus.privateTypeStamp(name);
            Integer sent = pushedTypeStamps.get("P:" + name);
            if (sent != null && sent == stamp) continue;
            PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(pos()),
                new PrivateChannelTypePacket(name,
                    io.github.y15173334444.create_schematic_compute.network.SignalBus.privateType(name).code));
            pushedTypeStamps.put("P:" + name, stamp);
        }
    }

    /** 向服务端 SignalBus 注册图中全部 BUS_IN/BUS_OUT。
     *  Register all BUS_IN/BUS_OUT in the graph with the server SignalBus. */
    public void registerBusChannels() {
        if (BusChannelHelper.registerChannels(graph, pos(), lvl())) {
            needsFullSync = true;
            markDirty();
            pushBlockUpdate();
        }
        // 注册即快照（known-open-issues 条目『频道释放依赖快照路径（含别名死守卫）』窄窗
        // 收口）：首 tick 注册与首个重编译快照之间不再存在「无快照」窗口——该窗口内删除
        // 发布节点会因 lastBusOutKeys 为空被跳过而泄漏 CHANNELS 条目，旧名的客户端
        // BAND_REGISTRY 残留也无人清。快照恒重建（小集合、幂等）。
        // Snapshot right after registration (the narrow-window close of register entry
        // "channel release rode the snapshot path (with the aliased dead guard)"): no
        // snapshot-less window remains between the first-tick registration and the first
        // recompile snapshot — a deletion inside that window used to leak the CHANNELS entry
        // (the empty-snapshot guard skipped it) and leave the client's old-name BAND_REGISTRY
        // residue uncleaned. The snapshot rebuilds wholesale (a small set, idempotent).
        snapshotBusOutKeys();
    }

    /** 清理客户端 BUS band 缓存（卸载/移除时）。 / Clear client BUS band caches (unload/remove). */
    public void cleanupBusChannels(NodeGraph g) { BusChannelHelper.cleanupClientBands(g, pos(), lvl()); }

    /** 从服务端 SignalBus 注销 BUS_IN/BUS_OUT 通道。 / Unregister channels from the server SignalBus. */
    public void unregisterBusChannels(NodeGraph g) { BusChannelHelper.unregisterChannels(g, pos(), lvl()); }

    // ── 图变更检测与重编译 / change detection & recompile ──

    /** 求值器需要重建时为 true。 / True when the evaluator needs rebuilding. */
    public boolean graphChanged() {
        return evaluator == null || lastGraphGeneration != graph.graphGeneration;
    }

    /**
     * 强制下一 tick 重编译：把"上次构建代数"重置为 -1。
     * Force a recompile next tick by resetting the last-built generation to -1.
     *
     * <p>替换图的调用点（{@link #loadHostNBT} / 客户端包加载）在 {@code graph.bumpGeneration()}
     * 之后必须调用本方法：NodeGraph.load 产生 generation=0 的新图，bump 一次到 1 可能与
     * 上次重编译留下的 lastGraphGeneration=1 冲突，graphChanged() 为 false → 重编译（及
     * BUS 重注册）被跳过 → BUS_IN 读 0（回归审计：反复编译+运行失效）。
     * Call sites that replace the graph (loadHostNBT / client packet loads) must
     * call this after {@code graph.bumpGeneration()}: a fresh loaded graph starts at
     * generation 0, and bumping once to 1 can collide with the prior compile's recorded
     * 1, making graphChanged() false — the recompile (and BUS re-registration) is skipped
     * and BUS_IN reads 0 (regression audit: repeated compile+run broke).
     * <p><b>不要</b>直接写 {@code lastGraphGeneration} 字段 —— 用本方法表达意图。
     * Do <b>not</b> poke the field directly; use this method to state the intent. */
    public void invalidateEvaluator() {
        lastGraphGeneration = -1;
    }

    /** 完整重建：保留主图全部运行时状态（仅剪除已删除节点）；注入定制回调。
     *  Full rebuild preserving all main-graph runtime state (pruned to alive nodes);
     *  applies the evaluator customizer. */
    public void recompileEvaluatorFull() {
        Map<Integer, Float> savedPid = null;
        Map<Integer, java.util.ArrayDeque<Float>> savedDelay = null;
        Map<Integer, Boolean> savedFf = null;
        Map<Integer, Integer> savedPulse = null;
        Map<Integer, Float> savedDebugTime = null;
        Map<Integer, RuntimeState.SubState> savedSubStates = null;
        // 触发电平记忆必须跨重编译保留：编辑器里每次改动都会重编译，清掉 nodeEdge
        // 会把"常高"触发误判为新上升沿 → 指令栈被反复入队（"输入指令后一直在转"）。
        // Trigger-level memory must survive recompiles: every editor change recompiles,
        // and wiping nodeEdge misjudges a held-high trigger as a NEW rising edge,
        // re-enqueueing commands forever ("command never stops").
        Map<Integer, Boolean> savedNodeEdge = null;
        // 发布者清理改吃不别名键集差集（known-open-issues 条目『频道释放依赖快照路径
        // （含别名死守卫）』）：lastBusOutKeys 与图对象无别名、diff 恒真；旧
        // lastEvaluatedGraph 别名 diff（oldGraph 与 graph 同对象、守卫恒空转）随字段退役。
        // Publisher cleanup rides the non-aliased key-set diff (register entry "channel
        // release rode the snapshot path (with the aliased dead guard)"): lastBusOutKeys holds
        // no alias to the graph object and the diff is always true; the old lastEvaluatedGraph
        // aliased diff (oldGraph === graph, the guard spun forever) retires with the field.
        var removedPublishers = BusChannelHelper.removedPublisherKeys(graph, lastBusOutKeys);
        var deletedNames = BusChannelHelper.deletedBusNames(graph, removedPublishers);
        if (!deletedNames.isEmpty()) BusChannelHelper.syncDeletedBusNames(deletedNames, pos(), lvl());
        unregisterRemovedBusOutNodes(removedPublishers);
        if (evaluator != null) {
            savedPid = new HashMap<>(runtimeState.pidState);
            savedDelay = new HashMap<>(runtimeState.delayQueues);
            savedFf = new HashMap<>(runtimeState.flipflopStates);
            savedPulse = new HashMap<>(runtimeState.pulseTimers);
            savedDebugTime = new HashMap<>(runtimeState.debugTime);
            if (!runtimeState.subStates.isEmpty()) savedSubStates = new HashMap<>(runtimeState.subStates);
            savedNodeEdge = new HashMap<>(runtimeState.nodeEdge);
            runtimeState.clear();
        }
        evaluator = new GraphEvaluator(graph);
        evaluator.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        evaluator.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        // 自定义节点宿主注入（公开 API 波 1）：世界 + 坐标随重建刷新（维度切换自动取新值）。
        // Custom-node host injection (public-API wave 1): level + position refresh on every
        // rebuild (a dimension switch picks up the new values automatically).
        evaluator.setCustomLevel(lvl() instanceof net.minecraft.server.level.ServerLevel sl ? sl : null);
        evaluator.setCustomHostPos(pos());
        if (savedSubStates != null) {
            var aliveIds = new HashSet<Integer>();
            for (var n : graph.nodes)
                if (n.type == NodeType.ENCAPSULATION) aliveIds.add(n.id);
            for (var entry : savedSubStates.entrySet())
                if (aliveIds.contains(entry.getKey()))
                    runtimeState.subStates.put(entry.getKey(), entry.getValue());
        }
        evaluator.restoreSubState(runtimeState);
        if (savedPid != null) runtimeState.pidState.putAll(savedPid);
        if (savedNodeEdge != null) runtimeState.nodeEdge.putAll(savedNodeEdge);
        if (savedDelay != null) runtimeState.delayQueues.putAll(savedDelay);
        if (savedFf != null) runtimeState.flipflopStates.putAll(savedFf);
        if (savedPulse != null) runtimeState.pulseTimers.putAll(savedPulse);
        if (savedDebugTime != null && !savedDebugTime.isEmpty()) {
            var alive = new HashSet<Integer>();
            for (var n : graph.nodes) alive.add(n.id);
            savedDebugTime.keySet().removeIf(k -> !RuntimeState.aliveStateKeys(alive).contains(k));
            evaluator.restoreDebugTimes(savedDebugTime);
        }
        pruneRuntimeStateToAlive();
        lastGraphGeneration = graph.graphGeneration;
        if (evaluatorCustomizer != null) evaluatorCustomizer.accept(evaluator);
        if (BusChannelHelper.reRegisterChannels(graph, lastBusOutKeys, pos(), lvl())) {
            needsFullSync = true;
            markDirty();
            pushBlockUpdate();
        }
        snapshotBusOutKeys();
    }

    /** 按当前图剪除已删除节点的运行时状态。 / Prune runtime state of removed nodes. */
    private void pruneRuntimeStateToAlive() {
        var alive = new HashSet<Integer>();
        for (var n : graph.nodes) alive.add(n.id);
        runtimeState.pruneToAliveIds(alive);
    }

    /** 最小化重建（保留 debugTime，不搬其余运行时状态）。供 Monitor / SpeedProxy 使用。
     *  跨重建保留 debugTime（DEBUG_SIGNAL_GEN 相位累加器），使频率发生模式在图编辑后
     *  平滑继续；同时检测并注销已删除的 BUS_OUT 节点，防止已删除频道泄漏。
     *  与 Full 的实质差异：不 clear/restore 主图运行时状态（映射原样留存，
     *  末尾按存活节点剪除）。
     *  Minimal rebuild (preserves debugTime, moves no other runtime state); used by
     *  Monitor and SpeedProxy. Keeps the DEBUG_SIGNAL_GEN phase accumulator across
     *  rebuilds so frequency-generate mode continues smoothly after graph edits, and
     *  unregisters removed BUS_OUT nodes so deleted channels don't leak. The material
     *  difference from Full: it never clears/restores the main-graph runtime maps —
     *  they persist as-is and are pruned to alive nodes at the tail.
     *  <p>自 SyncedGraphBlockEntity.recompileEvaluatorLight 移植（阶段 1 收敛）；
     *  无求值器定制回调（该路径的宿主用不到）。
     *  Ported from SyncedGraphBlockEntity.recompileEvaluatorLight (phase 1 convergence);
     *  no evaluator customizer (that path's hosts never used one). */
    public void recompileEvaluatorLight() {
        // 销毁旧求值器前保存 debugTime / save debugTime before destroying the old evaluator
        if (evaluator != null) evaluator.saveDebugTimes(runtimeState);
        // 发布者清理改吃不别名键集差集（同 Full 路径口径）。
        // Publisher cleanup rides the non-aliased key-set diff (same discipline as Full).
        var removedPublishers = BusChannelHelper.removedPublisherKeys(graph, lastBusOutKeys);
        var deletedNames = BusChannelHelper.deletedBusNames(graph, removedPublishers);
        if (!deletedNames.isEmpty()) BusChannelHelper.syncDeletedBusNames(deletedNames, pos(), lvl());
        // 注销自上次重编译以来已删除的 BUS_OUT 节点 / unregister BUS_OUT nodes removed since last recompile
        unregisterRemovedBusOutNodes(removedPublishers);
        evaluator = new GraphEvaluator(graph);
        evaluator.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        evaluator.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        // 自定义节点宿主注入（同 Full 路径——两路都要，未来 Light 宿主不重演「level 缺席」）。
        // Custom-node host injection (same as the Full path — both paths, so future Light
        // hosts never replay a "level absent" bug).
        evaluator.setCustomLevel(lvl() instanceof net.minecraft.server.level.ServerLevel sl ? sl : null);
        evaluator.setCustomHostPos(pos());
        // 定制回调（encoderView / commandSink 等）必须在每条重建路径上重放——与 Full 一致；
        // 只挂 Full 时，未来用 Light 的宿主会重演「ENCODER 恒 0」。
        // The evaluator customizer must replay on EVERY rebuild path — same as Full;
        // hanging it off Full only would re-run the "ENCODER pinned at 0" bug for any
        // future Light host that carries a customizer.
        if (evaluatorCustomizer != null) evaluatorCustomizer.accept(evaluator);
        // 从 RuntimeState 恢复 debugTime，使频率模式相位保持 / restore debugTime so the phase persists
        if (!runtimeState.debugTime.isEmpty()) evaluator.restoreDebugTimes(runtimeState.debugTime);
        lastGraphGeneration = graph.graphGeneration;
        // 保留积分状态（PID/ACCUMULATOR/INTEGRATOR），仅剪除已删除节点——编辑不再清空积分
        // Preserve integral state, prune only removed nodes — edits no longer wipe integrals.
        pruneRuntimeStateToAlive();
        // 基于快照键的重新注册以保留频道所有权 / snapshot-key-based re-registration keeps channel ownership
        if (BusChannelHelper.reRegisterChannels(graph, lastBusOutKeys, pos(), lvl())) {
            needsFullSync = true;
            markDirty();
            pushBlockUpdate();
        }
        // 快照当前 BUS_OUT 键供下次重编译检测删除 / snapshot BUS_OUT keys for next recompile's removal detection
        snapshotBusOutKeys();
    }

    /** 注销上次重编译后已删除节点的 BUS_OUT / 私有发布节点（改名 = 旧名移除，占用与值随之释放）。
     *  释放键集由调用方经 {@link BusChannelHelper#removedPublisherKeys} 的不别名差集喂入
     *  （known-open-issues 条目『频道释放依赖快照路径（含别名死守卫）』——本方法是**唯一
     *  释放点**，reRegisterChannels 的旧 Step-1 图级 diff 释放已并入此处）。
     *  Unregister BUS_OUT / private publishers removed since last recompile (a rename counts
     *  as removing the old name, releasing its occupancy and value). The released key set is
     *  fed by the caller via the non-aliased diff of
     *  {@link BusChannelHelper#removedPublisherKeys} (register entry "channel release rode
     *  the snapshot path (with the aliased dead guard)" — this is the **single release
     *  point**; reRegisterChannels' old Step-1 graph-diff release folded in here). */
    private void unregisterRemovedBusOutNodes(Set<String> removed) {
        if (lvl() == null || lvl().isClientSide() || removed.isEmpty()) return;
        for (var key : removed) {
            boolean priv = key.startsWith("P:");
            String rest = key.substring(2);
            int at = rest.lastIndexOf('@');
            if (at > 0) {
                String name = rest.substring(0, at);
                int nodeId = Integer.parseInt(rest.substring(at + 1));
                var owner = new ChannelOwner(pos(), nodeId);
                if (priv) SignalBus.unregisterPrivateChannel(name, owner);
                // 删除 = 确证离开：统一释放（owner 门控 + 死名退役），旧名 BUS_IN 得以清旧图
                // Delete = provable departure: unified release (owner-gated + dead-name
                // retirement) so old-name BUS_INs drop their stale lists.
                else SignalBus.releaseChannel(name, owner);
            }
        }
    }

    /** 快照当前发布节点（BUS_OUT / 私有）键集；键格式单一事实源 =
     *  {@link BusChannelHelper#publisherKey}。/ Snapshot the current publisher (BUS_OUT /
     *  private) key set; the key format's single source = {@link BusChannelHelper#publisherKey}. */
    private void snapshotBusOutKeys() {
        lastBusOutKeys.clear();
        for (var n : graph.nodes)
            if ((n.type == NodeType.BUS_OUT || n.type == NodeType.PRIVATE_OUT) && !n.signalName.isEmpty())
                lastBusOutKeys.add(BusChannelHelper.publisherKey(n));
    }

    // ── 引擎间接管（继承线合并用）/ inter-engine adoption (inheritance-line merge) ──

    /**
     * 吸收另一个引擎的状态：注销本图 BUS 通道 → 整体接管 graph/running → 清空运行时状态。
     * 由继承线（SyncedGraphBlockEntity）的 IMergeableBE.accept 在类型判定通过后调用；
     * 类型特定字段由宿主 BE 的 acceptTypeSpecific 钩子另行搬运，不经此方法。
     * Adopt another engine's state: unregister this graph's BUS channels, take over
     * graph/running wholesale, clear runtime state. Called from the inheritance line's
     * IMergeableBE.accept after the type check passes; type-specific fields are carried
     * by the host BE's acceptTypeSpecific hook, not here.
     *
     * @param src 被吸收的引擎 / the engine being absorbed */
    public void adoptFrom(GraphHost src) {
        // 先注销旧图的 BUS 频道——旧节点即将被整体替换，不注销会在 SignalBus 留下残留
        // 引用（泄漏）。Unregister the old graph's BUS channels first: the nodes are
        // about to be replaced wholesale, so skipping this leaks references.
        unregisterBusChannels(graph);
        graph = src.graph;
        updateRunningState(src.running);
        runtimeState.clear();
    }

    // ── 运行态收尾 / stop-running helper ──

    /** 停止运行：清 BUS_OUT、撤私有信号值与红石输出。
     *  <p>§9.1-2「停图 ≠ 撤值」的收口：BUS 与私有两条发布通道的停机语义对齐 —— BUS 清各
     *  BUS_OUT 节点的 {@code busInternalMap}（CHANNELS 注册保留），私有经
     *  {@link BusChannelHelper#clearPrivateSignalValues} 按 owner 门控只撤值（占用与定义保留，
     *  停机不打开接管窗口）。节点注销 / 停服 / 编辑器改名删除三条释放路径此前已完整，缺的
     *  就是这一条。</p>
     *  Stop: clear BUS_OUT maps, withdraw private-signal values and write empty redstone outputs.
     *  <p>This closes §9.1-2 ("stopping a graph is not withdrawing its values"): the stop
     *  semantics of both publish channels now align — BUS clears each BUS_OUT node's
     *  {@code busInternalMap} (the CHANNELS registration stays), while private channels withdraw
     *  values only, owner-gated, via {@link BusChannelHelper#clearPrivateSignalValues}
     *  (occupancy and definitions stay — a stop never opens a takeover window). Node
     *  unregistration / server stop / editor rename-delete were already complete; this was the
     *  missing path.</p>
     */
    public void onStopRunning() {
        for (var n : graph.nodes) {
            if (n.type == NodeType.BUS_OUT && n.busInternalMap != null)
                n.busInternalMap.clear();
        }
        // 撤值发生在宿主自己的维度键空间（§6.4 步骤 2）：tick 体已设作用域，此处自带同款
        // 作用域使方法自含 —— 任何调用方进来都命中正确的键空间（嵌套恢复先前值）。
        // The withdrawal happens in the host's own dimension keyspace (§6.4 step 2): the tick
        // body already set the scope, and carrying the same scope here keeps the method
        // self-contained — any caller lands in the right keyspace (nesting restores the
        // previous value).
        if (lvl() instanceof net.minecraft.server.level.ServerLevel sl) {
            SignalBus.runInDimension(sl.dimension().location().toString(), () -> {
                BusChannelHelper.clearPrivateSignalValues(graph, pos());
                // BUS 频段向量值随停机撤值（28.2 收口）：FLOAT 半边由上面的 busInternalMap
                // 清空完成，VEC3 半边此前残留到频道注销才清——owner 门控下补齐对称半边。
                // BUS band vector values withdraw with the stop (the 28.2 close): the FLOAT
                // half is the busInternalMap clear above, the VEC3 half used to linger until
                // the channel unregistered — the symmetric half lands under the owner gate.
                BusChannelHelper.clearBusVec3Values(graph, pos());
            });
        }
        rs.writeOutputs(java.util.Collections.emptyList());
    }

    // ── 快照广播 / snapshot broadcast ──

    /** 向追踪客户端广播求值快照——<b>内容变化才发</b>（flipflop 差分同款）：求值快照是节点值
     *  数据面，每刻重发不变内容正是「暂停时总线数据面反复刷新」的来源。新追踪玩家的首帧由
     *  ChunkWatchEvent.Sent 在区块包之后补发（SchematicCompute）。
     *  Broadcast the eval snapshot to tracking players — <b>only when its content changed</b>
     *  (same discipline as the flipflop diff). Reshipping unchanged values every tick is what
     *  kept the bus data plane "refreshing" while playback was paused; a newly tracking player
     *  gets their first frame after the chunk packet via ChunkWatchEvent.Sent (SchematicCompute). */
    public void broadcastEvalSnapshot() {
        if (lvl() instanceof ServerLevel sl && evaluator != null) {
            evaluator.saveDebugTimes(runtimeState);
            var snapshot = evaluator.captureSnapshot();
            if (!cacheForBroadcast(snapshot)) return;
            PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(pos()),
                new ClientboundGraphEvalPacket(pos(), snapshot.outputs(), snapshot.debugTimes(),
                    snapshot.subOutputs(), snapshot.subDebugTimes(), snapshot.formulaSpreads()));
        }
    }

    /** 保留最新求值结果，返回是否需要向追踪玩家广播。
     *  Cache the latest evaluation and decide whether tracking players need a broadcast. */
    boolean cacheForBroadcast(EvalSnapshot snapshot) {
        cachedEvalSnapshot = snapshot;
        if (snapshot.sameContent(lastSentEvalSnapshot)) return false;
        lastSentEvalSnapshot = snapshot;
        return true;
    }

    // ── 全量同步 / full sync ──

    /** 强制下次推送携带完整图（编辑会话加入时）。 / Force full graph in next push (session join). */
    public void flagFullSync() {
        needsFullSync = true;
        lastFullSyncGameTime = (lvl() != null) ? lvl().getGameTime() : 0;
        markDirty();
        pushBlockUpdate();
    }

    /** 合并版全量同步请求（高频路径用，不立即发送）。 / Coalesced full-sync request (no immediate send). */
    public void requestFullSync() {
        if (lvl() == null) return;
        needsFullSync = true;
        markDirty();
    }

    /** 全量同步是否仍处于挂起状态（BE 的 clientPacket 写入据此决定是否携带整图）。
     *  Whether a full sync is still pending (the BE's clientPacket write uses this to decide
     *  whether to ship the graph at all). */
    public boolean isFullSyncPending() { return needsFullSync; }

    /** 服务端 tick 调用：按 grace 间隔冲刷待同步请求。 / Flush pending request per grace interval (server tick). */
    public void flushPendingFullSync() {
        var l = lvl();
        if (l == null || l.isClientSide() || !needsFullSync) return;
        long now = l.getGameTime();
        if (now - lastFullSyncGameTime < FULL_SYNC_GRACE_TICKS) return;
        lastFullSyncGameTime = now;
        // 先推送再清标志：clientPacket 写入在 pushBlockUpdated 内同步序列化，
        // 必须仍能看到挂起标志才会在数据包里携带整图。
        // Push first, clear after: the clientPacket write serializes synchronously inside
        // pushBlockUpdated and must still see the pending flag to ship the graph.
        pushBlockUpdate();
        needsFullSync = false;
    }

    // ── 生命周期转发（由宿主 BE 的对应方法调用）/ lifecycle forwarding ──

    /** 宿主 onLoad 时调用。 / Call from host {@code onLoad}. */
    public void onHostLoad() {
        rs.onLoad(graph);
        var l = lvl();
        if (l != null && !l.isClientSide()) graph.bumpGeneration();   // 首 tick 强制重编译 / force first-tick recompile
        topoRegister();
    }

    /** 宿主 onChunkUnloaded 时调用。 / Call from host {@code onChunkUnloaded}. */
    public void onHostChunkUnloaded() {
        topoUnregister();
        cleanupBusChannels(graph);
        unregisterBusChannels(graph);
        rs.onChunkUnloaded();
    }

    /** 宿主 setRemoved 时调用。 / Call from host {@code setRemoved}. */
    public void onHostRemoved() {
        topoUnregister();
        cleanupBusChannels(graph);
        unregisterBusChannels(graph);
        rs.setRemoved();
    }

    // ── 观测注册表挂靠（§6.4 步骤 3 / issue #25，零行为接入）──
    //     Observation-registry attachment (§6.4 step 3 / issue #25, zero behaviour integration).

    /**
     * 登记进全局 host 注册表（{@link TopoStats}，跨维度平铺）：宿主身份 = 维度 + 方块坐标，
     * 条目携带<b>活普查</b>供给器 —— 每次构图时现枚举当前图（{@link HostChannelCensus}，
     * 主图 + ENCAP 子图递归），图变更无需任何失效。幂等：同键重登（区块卸载后重载、状态
     * 翻转拆建）替换供给器，不产生重复条目（步骤 0 实测过重载翻转，注册表对重载必须无幽灵
     * 也无丢失）。仅服务端：单人下客户端镜像 BE 与服务端共享 JVM 静态表、身份键同维度同
     * 坐标，客户端登记会覆盖服务端权威条目。
     * <p>原生线注记：{@link SyncedGraphBlockEntity} 的 onChunkUnloaded / setRemoved 内联
     * BUS 清理、不经 {@link #onHostChunkUnloaded} / {@link #onHostRemoved}（避免引用计数
     * 双扣），故其生命周期处另行调用 {@link #topoUnregister()} —— 两条线的挂靠点合起来
     * 覆盖全部 12 宿主。</p>
     * Register into the global host registry ({@link TopoStats}, flat across dimensions):
     * host identity = dimension + block position, the entry carrying a <b>live-census</b>
     * provider — each graph build enumerates the current graph on the spot
     * ({@link HostChannelCensus}, main graph + recursive ENCAP sub-graphs), so graph changes
     * need no invalidation. Idempotent: re-registering under the same key (a reload after a
     * chunk unload, a state-flip teardown/rebuild) replaces the provider without producing a
     * duplicate entry (step 0 measured reload flipping; the registry must have neither ghosts
     * nor losses across reloads). Server side only: in single-player the client's mirror BE
     * shares the JVM's static tables with the server and carries the same identity key (same
     * dimension, same position) — a client registration would overwrite the server's
     * authoritative entry.
     * <p>Native-line note: {@link SyncedGraphBlockEntity}'s onChunkUnloaded / setRemoved inline
     * their BUS cleanup and do NOT ride {@link #onHostChunkUnloaded} / {@link #onHostRemoved}
     * (a double ref-count decrement must not happen), so their lifecycle sites call
     * {@link #topoUnregister()} separately — the two lines' attachment points together cover
     * all twelve hosts.</p>
     */
    public void topoRegister() {
        var l = lvl();
        if (l == null || l.isClientSide()) return;
        String dimension = l.dimension().location().toString();
        // 捕获 this 而非 graph 字段值：graph 在 loadHostNBT / adoptFrom 会被整体替换，
        // 活普查必须每次读当前字段。/ Capture `this`, not the graph field's value: graph is
        // replaced wholesale by loadHostNBT / adoptFrom — the live census must read the field
        // fresh on every call.
        TopoStats.hostLoaded(new TopoStats.HostId(dimension, pos().getX(), pos().getY(), pos().getZ()),
            () -> topoCensus(dimension));
    }

    /**
     * 从全局 host 注册表摘除本宿主（卸载/移除路径；幂等，重复或未登记皆安全 no-op）。
     * 仅服务端判定与 {@link #topoRegister} 对称——客户端路径绝不触碰服务端条目。
     * Drop this host from the global registry (unload/remove paths; idempotent — repeats and
     * never-registered keys are safe no-ops). The server-side guard mirrors
     * {@link #topoRegister} — a client path never touches the server's entry.
     */
    public void topoUnregister() {
        var l = lvl();
        if (l == null || l.isClientSide()) return;
        TopoStats.hostGone(new TopoStats.HostId(l.dimension().location().toString(),
            pos().getX(), pos().getY(), pos().getZ()));
    }

    /**
     * §3.2 宿主范围口径在此收口：停机宿主（{@code running=false}）或空图宿主既不读也不写，
     * 交空普查——构图（{@code TopoStats.buildHostGraph}）据此把它挡在 DAG 分母外。
     * The §3.2 host-scope criterion lands here: a stopped host ({@code running=false}) or an
     * empty-graph host neither reads nor writes — it reports an empty census, and graph
     * building ({@code TopoStats.buildHostGraph}) keeps it out of the DAG's denominator.
     */
    private TopoStats.ChannelCensus topoCensus(String dimension) {
        var l = lvl();
        if (l == null || l.isClientSide() || !running || graph.nodes.isEmpty())
            return TopoStats.ChannelCensus.EMPTY;
        return HostChannelCensus.census(graph, dimension);
    }

    // ── flipflop 差分广播 / flipflop diff broadcast ──

    /** 已同步的主图触发器基线（差分避免每 tick 广播）。/ Last-synced main flipflop baseline. */
    private Map<Integer, Boolean> lastSyncedFlipflopStates = null;
    /** 已同步的子图触发器基线（encapNodeId → sub-node flipflop）。/ Last-synced sub-graph baseline. */
    private Map<Integer, Map<Integer, Boolean>> lastSyncedSubFlipflopStates = null;

    /**
     * 服务端 tick 调用：主图与子图触发器状态相对基线做差分，有变化才广播
     * RuntimeStateSyncPacket（子图按自己的基线差分，而不是"存在即变更"，
     * 避免每 tick 刷包）。
     * Call from the server tick: diff main- and sub-graph flipflop states against the
     * baselines and broadcast RuntimeStateSyncPacket only on change (sub-graphs diff
     * against their own baseline instead of treating presence as change — prevents
     * per-tick packet spam). */
    public void broadcastFlipflopDiff() {
        var l = lvl();
        if (!(l instanceof ServerLevel sl)) return;
        var currentFf = runtimeState.flipflopStates;
        boolean changed = !currentFf.equals(lastSyncedFlipflopStates);
        java.util.Map<Integer, Map<Integer, Boolean>> subFf = java.util.Collections.emptyMap();
        if (!runtimeState.subStates.isEmpty()) {
            var curSub = new HashMap<Integer, Map<Integer, Boolean>>();
            for (var se : runtimeState.subStates.entrySet()) {
                if (!se.getValue().flipflopStates.isEmpty())
                    curSub.put(se.getKey(), new HashMap<>(se.getValue().flipflopStates));
            }
            if (!curSub.equals(lastSyncedSubFlipflopStates)) {
                changed = true;
                subFf = curSub;
            }
        } else if (lastSyncedSubFlipflopStates != null && !lastSyncedSubFlipflopStates.isEmpty()) {
            // 子图全部消失（封装被删除等）也视为变更，通知客户端清空
            // All sub-states disappeared (e.g. encap removed) — also a change.
            changed = true;
        }
        if (changed) {
            lastSyncedFlipflopStates = new HashMap<>(currentFf);
            lastSyncedSubFlipflopStates = subFf.isEmpty() ? null : subFf;
            PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(pos()),
                new RuntimeStateSyncPacket(pos(), lastSyncedFlipflopStates, subFf));
        }
    }

    // ── NBT / NBT ──

    /** 写入公共字段（graph/running/runtime）；类型特定数据由宿主另行追加。
     *  Writes common fields (graph/running/runtime); type-specific data appended by host. */
    public void saveHostNBT(CompoundTag t, HolderLookup.Provider r) {
        t.put("graph", graph.save(r));
        // 图内容指纹 = 图代际（实例内单调计数，只随图变更增长，同代际即同内容）——
        // loadHostNBT 据此跳过「内容未变」的重复重载（雷达目标同步的每 tick 推送
        // 不再砸本地图）。/ Graph content fingerprint = the graph generation (a
        // per-instance monotonic counter that grows only on graph changes — same
        // generation means same content). loadHostNBT uses it to skip reloading
        // unchanged content (the radar's per-tick target pushes stop clobbering the
        // local graph).
        t.putInt("hostGraphGen", graph.graphGeneration);
        t.putBoolean("running", running);
        t.put("runtime", runtimeState.save());
    }

    /**
     * 读取公共字段。客户端编辑保护（编辑器打开且有未 ACK 本地 op / 像素编辑中 /
     * 显示拖拽中时跳过本地图替换）统一走
     * {@link GraphBlockEntity#isGraphReplaceBlocked(int)}。
     * Reads common fields. Client editor-protection (skip local replacement while an
     * editor is open with un-ACKed ops, or during pixel painting / display dragging)
     * now goes through {@link GraphBlockEntity#isGraphReplaceBlocked(int)}.
     */
    /** 上次成功装入的 hostGraphGen（图内容指纹）；MIN_VALUE = 尚未装入。
     *  The hostGraphGen (graph content fingerprint) of the last successful load;
     *  MIN_VALUE = nothing loaded yet. */
    private int lastLoadedGraphGen = Integer.MIN_VALUE;

    /** 装载时图树类型普查（P2-7 旧档兼容口径）：每次图替换点重算一次，本会话内不随节点
     *  增删变化——服务端准入门（`graph.NodeAdmission`）据此放行旧档已携带的类型。volatile：
     *  op 应用线程与装载线程可能不同步发布。
     *  Load-time graph-tree type census (the P2-7 legacy tolerance): recomputed once per
     *  graph replacement, unchanged by later node add/remove within the session — the
     *  server admission gate (`graph.NodeAdmission`) admits legacy-carried types from it.
     *  volatile: the op-application and load threads may publish unsynchronized. */
    private volatile java.util.Set<NodeType> loadTimeNodeTypes = java.util.Collections.emptySet();

    /** 装载时图树自定义节点 id 普查（批 D 撤销面字符串化，与类型普查同点同寿命）。
     *  Load-time custom-id census (batch D undo-face string-isation; recorded with the
     *  type census, same lifetime). */
    private volatile java.util.Set<String> loadTimeCustomIds = java.util.Collections.emptySet();

    public void loadHostNBT(CompoundTag t, HolderLookup.Provider r) {
        if (t.contains("graph")) {
            int tagGen = t.contains("hostGraphGen") ? t.getInt("hostGraphGen") : -1;
            // 图内容与已装入的完全一致（同代际）：跳过替换、不动本地图代际——目标/设置/
            // 运行段照常刷新。雷达目标同步的每 tick 推送正是这种包，重载它就是
            // 「图每次重建 / 拖拽卡顿」的直接来源。无指纹的旧数据（tagGen=-1）一律重载。
            // The tag's graph matches what is already loaded (same generation): skip the
            // replacement, leave the local graph and its generation alone — the
            // targets/settings/runtime sections still refresh. The radar's per-tick
            // target push is exactly this kind of packet; loading it is the direct source
            // of "the graph rebuilds every time" / drag stutter. Tags without the
            // fingerprint (tagGen=-1) always reload.
            if (tagGen != -1 && tagGen == lastLoadedGraphGen && graph != null && graphReady) {
                // skip graph replacement / 跳过图替换
            } else if (!owner.isGraphReplaceBlocked(pendingLocalOps)) {
                // 阶段 1：判定收敛到 GraphHostOwner —— 原先此处与 SyncedGraphBlockEntity
                // 各写一份，两线判定漂移会让客户端行为不一致。
                // Phase 1: the check converged into GraphHostOwner — this site and
                // SyncedGraphBlockEntity used to each keep a copy, and drift between them
                // would make the two lines behave differently on the client.
                graph = NodeGraph.load(t.getCompound("graph"), r);
                // 装载时类型普查（P2-7 旧档兼容口径）：在图替换点记一次，准入门据此放行
                // 旧档已在场的类型。同代际跳过路径不重算——内容未变，普查仍然准确。
                // Load-time type census (the P2-7 legacy tolerance): recorded once at the
                // graph-replacement site; the admission gate admits legacy-present types
                // from it. The same-generation skip path keeps the previous census — the
                // content is unchanged, so it stays accurate.
                this.loadTimeNodeTypes = NodeAdmission.census(graph);
                this.loadTimeCustomIds = NodeAdmission.censusCustomIds(graph);
                rs.onLoad(graph);
                this.graphReady = true;
                this.pendingLocalOps = 0;
                this.lastLoadedGraphGen = tagGen;
                var client = lvl();
                if (client != null && client.isClientSide()) {
                    graph.bumpGeneration();
                    // 整图替换后续命开着编辑器的客户端 UI 对象态（选中表/拖动起点按 id
                    // 重取活对象——替换会孤儿化它们，拖不动/点选即丢；条目 41 口径）。
                    // Rebind the open editor's UI object state after the replacement (the
                    // selection / drag origins re-fetch live objects by id — a replacement
                    // orphans them; entry 41's discipline).
                    owner.notifyGraphReplaced();
                } else {
                    // 服务端路径（NBT 加载 / /data merge）：新实例 gen 与上次重编译记录
                    // 可能同为 0，graphChanged() 将永远为假、求值器冻死在旧图上 ——
                    // bump + 置 lastGraphGeneration = -1 强制下一 tick 重编译。
                    // Server path (world load / data merge): a fresh instance can collide
                    // with the recorded generation at 0, freezing the old evaluator
                    // forever — bump + lastGraphGeneration = -1 forces next-tick recompile.
                    graph.bumpGeneration();
                    lastGraphGeneration = -1;
                }
            }
        }
        if (t.contains("running")) updateRunningState(t.getBoolean("running"));
        if (t.contains("runtime")) {
            // 运行时状态完整恢复（pid/延时/触发器/脉冲/调试时间/触发电平/子图）：
            // 方块实体随状态翻转重建（如数控齿轮箱离合 setBlock）或存档重载时，
            // 只恢复 pid 会丢掉其余全部时序与触发电平——触发电平丢失会把"常高"
            // 触发误判为新上升沿，指令栈被无限重新入队。
            // subStates 随阶段 0 一并补上：原生线（Blueprint/ProgramComputer/Radar）
            // 一直恢复子图状态，本线漏掉会让封装内的时序节点跨重载归零。
            // Full runtime-state restore: block entities recreated by state flips
            // (e.g. the CNC clutch setBlock) or world reloads previously lost every
            // map except pid — losing the trigger-level memory re-fired held-high
            // triggers and re-enqueued commands forever.
            // subStates added with phase 0: the native line (Blueprint /
            // ProgramComputer / Radar) has always restored sub-graph state, and missing
            // it here zeroed every timing node inside an encapsulation on reload.
            runtimeState.putAllFrom(RuntimeState.load(t.getCompound("runtime")));
        }
        markDirty();
    }

    // ── 接口桥接（宿主实现 GraphBlockEntity 时转发到这里）──
    //     Interface bridges (host forwards GraphBlockEntity methods here).

    /** @see GraphBlockEntity#isRunning */
    public boolean isRunning() { return running; }

    /** @see GraphBlockEntity#setRunning */
    public void setRunning(boolean r) { updateRunningState(r); markDirty(); }

    private void updateRunningState(boolean next) {
        // 停机期间加入的玩家没有收到旧快照。重新启动时使服务端旧快照失效，首刻即使同值也要发。
        // Clients joining while stopped missed the previous run. Invalidate the server cache on
        // restart so the first evaluation broadcasts even an identical value. Keep client history.
        if (next && !running && lastSentEvalSnapshot != null) {
            lastSentEvalSnapshot = null;
            cachedEvalSnapshot = EvalSnapshot.EMPTY;
        }
        running = next;
    }

    /** @see GraphBlockEntity#graphHasCycles */
    public boolean graphHasCycles() { return graph.hasCycles(); }

    /** @see GraphBlockEntity#clearPidState */
    public void clearPidState() { runtimeState.pidState.clear(); }

    /** @see GraphBlockEntity#syncFlipflopStates */
    public void syncFlipflopStates(Map<Integer, Boolean> states) {
        runtimeState.flipflopStates.clear();
        if (states != null) runtimeState.flipflopStates.putAll(states);
    }

    /** @see GraphBlockEntity#syncSubFlipflopStates */
    public void syncSubFlipflopStates(Map<Integer, Map<Integer, Boolean>> subStates) {
        runtimeState.subStates.clear();
        if (subStates != null) {
            for (var entry : subStates.entrySet()) {
                var ss = runtimeState.getOrCreateSubState(entry.getKey());
                ss.flipflopStates.putAll(entry.getValue());
            }
        }
    }

    /** @see GraphBlockEntity#syncBusBandsFromServer */
    public void syncBusBandsFromServer(String busName, java.util.List<String> bands) {
        BusChannelHelper.syncBandsFromServer(busName, bands, graph);
    }

    /** @see GraphBlockEntity#getCachedEvalSnapshot */
    public EvalSnapshot getCachedEvalSnapshot() { return cachedEvalSnapshot; }

    /** @see GraphBlockEntity#setCachedEvalSnapshot */
    public void setCachedEvalSnapshot(EvalSnapshot snapshot) { if (snapshot != null) cachedEvalSnapshot = snapshot; }

    /** @see GraphBlockEntity#getPendingLocalOps */
    public int getPendingLocalOps() { return pendingLocalOps; }

    /** 装载时图树类型普查（P2-7 旧档兼容口径，`EditSessionTarget.loadTimeNodeTypes` 的引擎侧
     *  事实源；服务端准入门据此放行旧档已携带的类型）。
     *  Load-time graph-tree type census (the P2-7 legacy tolerance; the engine-side fact
     *  source behind `EditSessionTarget.loadTimeNodeTypes` — the server admission gate
     *  admits legacy-carried types from it). */
    public java.util.Set<NodeType> loadTimeNodeTypes() { return loadTimeNodeTypes; }

    /** 装载时自定义节点 id 普查（`EditSessionTarget.loadTimeCustomIds` 的引擎侧事实源，
     *  批 D 撤销面字符串化）。
     *  Load-time custom-id census (the engine-side fact source behind
     *  `EditSessionTarget.loadTimeCustomIds`; batch D undo-face string-isation). */
    public java.util.Set<String> loadTimeCustomIds() { return loadTimeCustomIds; }

    /** @see GraphBlockEntity#setPendingLocalOps */
    public void setPendingLocalOps(int value) { pendingLocalOps = Math.max(0, value); }

    /** @see GraphBlockEntity#isGraphReady */
    public boolean isGraphReady() { return graphReady; }

    /** @see GraphBlockEntity#getFlipflopStates */
    public Map<Integer, Boolean> getFlipflopStates() { return runtimeState.flipflopStates; }

    /** @see GraphBlockEntity#peekSubStateFlipflops */
    public Map<Integer, Boolean> peekSubStateFlipflops(int encapNodeId) {
        RuntimeState.SubState ss = runtimeState.subStates.get(encapNodeId);
        return ss != null ? ss.flipflopStates : java.util.Collections.emptyMap();
    }

    /**
     * @see GraphBlockEntity#applyCurrentState
     *
     * <p>入口约定：{@code OpExecutor.apply} 已翻转 {@code params[1]}，这里把镜像值采纳进
     * 运行时映射（含子图条目随写随建），随后立即差分广播。Entry convention: {@code OpExecutor.apply}
     * has already flipped {@code params[1]}; this adopts the mirror value into the runtime
     * map (creating the sub-graph entry on demand), then broadcasts the diff at once. */
    public void applyCurrentState(int ownerNodeId, int nodeId) {
        NodeGraph scope = graph;
        if (ownerNodeId >= 0) {
            var encap = graph.findNode(ownerNodeId);
            scope = encap != null ? encap.subGraph : null;
        }
        var n = scope != null ? scope.findNode(nodeId) : null;
        if (n == null || n.params.length < 2) return;
        runtimeState.putFlipflop(ownerNodeId, nodeId, n.params[1] > 0.5f);
        broadcastFlipflopDiff();
    }
}
