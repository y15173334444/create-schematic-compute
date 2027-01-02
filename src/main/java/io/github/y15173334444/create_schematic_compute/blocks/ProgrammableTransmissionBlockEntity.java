package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.infrastructure.config.AllConfigs;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.EvaluatorObservationView;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;

/**
 * 可编程变速器方块实体：官方 SpeedController 语义复刻的从动件。
 * Programmable transmission block entity: a driven member replicating the official
 * SpeedController semantics.
 *
 * <p><b>传播语义</b>（{@code RotationPropagatorMixin} 注入
 * {@code getConveyedSpeed}，四方向全覆盖，见
 * {@link #getConveyedSpeed}/{@link #getDesiredOutputSpeed}）：
 * 输入侧驱动本方块；输出侧按 {@code appliedTarget}（绝对值）向外传播；
 * 官方 max/min 符号钳制保证传播过程中不跨零。</p>
 *
 * <p><b>目标变更</b>：官方 {@code SpeedControllerBlockEntity.updateTargetRotation}
 * 同款拆建序列 —— network.remove → handleRemoved → removeSource → attachKinetics
 * （桌面源码核对，2026-08-28）。带冷却限频保护 flickerScore（官方 128 上限炸方块）。</p>
 *
 * <p><b>目标来源</b>：图运行且存在 {@code TX_OUT} 节点时取节点输出；否则回落
 * 滚轮设定值（官方 SC 同款 ValueBox）。</p>
 *
 * <p><b>代理态显示（2026-09-27）</b>：谁在控制这个值必须让玩家看得见 —— 图在代理时滚轮
 * 拒收输入（{@code TransmissionScrollValueBehaviour.acceptsValueSettings}），值盒显示
 * 「已应用目标 (代理)」，悬停提示第一行改说「由节点控制」。代理态判定与目标取值
 * <b>同一处</b>发生（见 {@link #tick()}），并随方块实体包同步（{@code CscTxProxy}）——
 * 客户端只消费这个权威值，不自己按本地图推导（本地图会被未 ACK 的编辑带偏）。</p>
 * <p><b>Proxy display (2026-09-27)</b>: who owns the value must be visible — while the graph
 * drives it the wheel refuses input, the value box reads "applied target (proxy)" and the hover
 * tip's first line says node-controlled. The proxy flag and the target are decided at the same
 * site (see {@link #tick()}) and shipped in the block-entity packet ({@code CscTxProxy}); the
 * client consumes that authoritative value instead of deriving it from its local graph copy,
 * which local un-ACKed edits can skew.</p>
 */
public class ProgrammableTransmissionBlockEntity extends KineticBlockEntity
        implements GraphBlockEntity, io.github.y15173334444.create_schematic_compute.graph.KineticNetworkView, GraphHost.TickHooks {

    /** 组合式图托管核心。 Composition-based graph hosting core. */
    public final GraphHost host;

    /** 已应用目标转速（conveyed 取值、NBT 持久化）。
     *  Applied target speed (conveyed value, persisted). */
    private int appliedTarget = 0;
    /** 滚轮设定目标转速；图运行且有 TX_OUT 时被图覆盖。
     *  Scroll-set target; overridden by the graph while running with a TX_OUT node. */
    private int scrollTarget = 0;
    /** 期望目标（每 tick 对账）。 Desired target (reconciled per tick). */
    private int desiredTarget = 0;

    /** 节点图是否正在代理控制目标（服务端判定、随包同步；客户端只读）。
     *  Whether the node graph currently drives the target (server-decided, packet-synced;
     *  read-only on the client). */
    private boolean proxyControlled = false;

    /** 值盒标签两版：手动态 / 代理态。代理态那版把 Create 删不掉的「按住以编辑」提示
     *  在第一行纠正回来（代理态下滚轮是拒收的）。
     *  Two value-box labels: manual / proxied. The proxied one corrects Create's unremovable
     *  "hold to edit" tip line, since the wheel refuses input in that state. */
    private static final Component SCROLL_LABEL = Component.translatable(
            "container.create_schematic_compute.transmission.scroll");
    private static final Component SCROLL_LABEL_PROXIED = Component.translatable(
            "container.create_schematic_compute.transmission.scroll.proxied");

    /** 滚轮行为（官方 SC 同款 + 代理态闸门/显示；behaviour 自带 NBT 持久化）。
     *  Scroll behaviour (official SC-style + proxy gate/display; self-persisted by the behaviour). */
    public TransmissionScrollValueBehaviour scrollBehaviour;

    /** 拆建冷却（tick）：限频保护官方 flickerScore（>128 炸方块）。
     *  Teardown cooldown (ticks): rate-limits to protect the official flickerScore
     *  (destroy above 128). */
    private static final int TEARDOWN_COOLDOWN_TICKS = 4;
    private long lastTeardownTime = -100000;

    public ProgrammableTransmissionBlockEntity(BlockPos pos, BlockState state) {
        super(SchematicCompute.TRANSMISSION_BE.get(), pos, state);
        this.host = new GraphHost(this);
        // 注入动力网络视图（STRESS / RPM 节点；GraphHost 每次重建求值器都会重放）。
        // Inject the kinetic-network view (STRESS / RPM nodes; replayed on every rebuild).
        this.host.setEvaluatorCustomizer(ev -> ev.setKineticNetworkView(this));
    }

    // ── KineticNetworkView（STRESS / RPM 节点宿主视图）/ host view for STRESS / RPM ──

    @Override public float kineticSpeed() { return getSpeed(); }

    @Override public float kineticStress() { return stress; }

    @Override public float kineticCapacity() { return capacity; }

    /** 已应用目标转速只读取口（视觉层按此分流两端：输入端=网络速度，输出端=此值）。
     *  Read-only accessor of the applied target (visuals split the two shaft ends:
     *  input end = network speed, output end = this value). */
    public int getAppliedTarget() {
        return appliedTarget;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        int max = AllConfigs.server().kinetics.maxRotationSpeed.get();
        scrollBehaviour = new TransmissionScrollValueBehaviour(SCROLL_LABEL, this,
                new TransmissionValueBoxTransform());
        scrollBehaviour.between(-max, max);
        scrollBehaviour.value = 0;
        scrollBehaviour.withCallback(i -> this.updateTargetRotation());
        behaviours.add(scrollBehaviour);
    }

    // ── 目标应用 / target application ──

    /** 每 tick 对账：期望目标变化且冷却已过 → 官方拆建序列。
     *  Per-tick reconciliation: desired changed & cooldown elapsed → official teardown. */
    private void reconcileTarget() {
        if (level == null || level.isClientSide)
            return;
        if (desiredTarget == appliedTarget)
            return;
        long now = level.getGameTime();
        if (now - lastTeardownTime < TEARDOWN_COOLDOWN_TICKS)
            return;
        appliedTarget = desiredTarget;
        lastTeardownTime = now;
        updateTargetRotation();
    }

    /**
     * 官方 SpeedController.updateTargetRotation 同款拆建序列（桌面源码逐行核对）：
     * 先整体脱网 + 通知下游失源重灌 + 清自身源，再重新 attach —— 重建路径全部走
     * 官方合并/失源分支，规避同网 epsilon 加速摧毁与跨号摧毁。
     * The official SpeedController.updateTargetRotation teardown sequence (verified
     * line-by-line against Desktop source): detach from network, let downstream
     * re-source, clear own source, re-attach — the rebuild runs through official
     * merge/missing-source branches only.
     */
    public void updateTargetRotation() {
        if (level == null || level.isClientSide)
            return;
        if (hasNetwork())
            getOrCreateNetwork().remove(this);
        detachKinetics();
        removeSource();
        attachKinetics();
        setChanged();
    }

    // ── 每 tick / per tick ──

    /**
     * 孤儿动力态预检（必须在 super.tick() 之前跑）：官方 validateKinetics 的清理顺序是
     * removeSource → detachKinetics —— 先把自己的速度清 0，detach 再走 handleRemoved 时
     * 因 getTheoreticalSpeed()==0 短路早退，**以我们为源的下游树不会被清洗**（下游残留
     * 旧源+旧转速）。之后任何一次 attach 传播里，下游轴会经无源自驱引导把本变速器
     * 反向收编（source 指向输出侧），随后 TX→上游边把绝对目标推向异号的上游速度，
     * 触发官方 incompatible 守卫 destroyBlock（炸方块根因，2026-08-31 RCON 探针定位）。
     * 趁自身速度仍非 0 先 detach，handleRemoved 正常清洗下游；此后的收编顺序
     * （上游/下游谁先）都无害 —— 零速邻居被官方 fromSpeed==0 守卫跳过。
     * Orphaned-kinetic-state pre-check (must run BEFORE super.tick()): official
     * validateKinetics removes the source (zeroing our speed) before detaching, so
     * handleRemoved early-returns on speed==0 and the downstream tree stays sourced
     * to us and spinning. The next attach pass then lets the downstream claim us
     * backwards (source on the output side) and the TX->upstream edge pushes the
     * absolute target into an opposite-sign upstream speed — official incompatible
     * guard destroys the block (root cause pinned via RCON probe, 2026-08-31).
     * Detaching while our own speed is still non-zero lets handleRemoved clean the
     * tree; afterwards the claim order (upstream vs downstream first) is harmless —
     * zero-speed neighbours are skipped by the official fromSpeed==0 guard.
     *
     * <p><b>过载误判（2026-09-26）</b>：源健康判定必须用 {@code getTheoreticalSpeed()}
     * （= {@code speed} 字段，官方 {@code validateKinetics} 同款），不能用 {@code getSpeed()}。
     * 后者在 {@code overStressed} 时恒为 0 —— 整网过载（输出端负载超容）会把源打成
     * 「失速」，于是每 tick 都走 detach，把输出侧子树拆掉（「过载后自动断开应力」）。
     * 输入端应力恢复后 {@code getSpeed()} 变回非 0，预检认为源健康而早退，**不会**
     * 把已拆的下游接回来；只有改转速触发 {@link #updateTargetRotation} 全量拆建才恢复
     * （「改转速才可以刷新输出」）。</p>
     * <p><b>Overload false-positive (2026-09-26)</b>: source health must use
     * {@code getTheoreticalSpeed()} (the raw {@code speed} field — official
     * {@code validateKinetics} does the same), never {@code getSpeed()}. The latter
     * is hard-zeroed while {@code overStressed}, so a network-wide overload (output
     * load past capacity) marks a live source as dead and every tick detaches,
     * tearing down the output subtree ("stress auto-disconnects after overload").
     * Once input capacity recovers, {@code getSpeed()} is non-zero again and the
     * pre-check early-returns as "healthy" — it never re-attaches what it tore
     * down; only a target change's {@link #updateTargetRotation} full rebuild does
     * ("changing RPM is what refreshes the output").</p>
     */
    private void cleanOrphanedKineticState() {
        if (level == null || level.isClientSide)
            return;
        if (hasSource()) {
            if (level.getBlockEntity(source) instanceof KineticBlockEntity sourceBE
                    && sourceBE.getTheoreticalSpeed() != 0)
                return;   // 源健在（含过载压速）：勿动 / healthy source (incl. overload-gated): leave alone
            detachKinetics();   // 源已失速/丢失：趁速度非 0 清洗下游树 / source dead: clean tree now
        } else if (getTheoreticalSpeed() != 0) {
            detachKinetics();   // 幻影态（无源带速，如区块重载丢 source）：先清洗 / phantom speed: clean first
        } else {
            // 盲区：无源且速度 0，但下游树可能仍以我们为源挂在网上（NBT 重载/官方
            // validate 顺序漏洞的终态）。attach 前不清掉，下游会在传播里触发官方
            // epsilon-cycle（同网压制）或经依赖守卫外的路径炸方块。
            // Blind spot: sourceless AND zero speed, yet the downstream tree may still
            // be sourced to us (terminal state of the NBT reload / official validate
            // order hole). Clean it before any attach pass or the propagation hits the
            // official same-network epsilon-cycle guard.
            if (hasDependentNeighbours())
                forceCleanDependentTree();
        }
    }

    /** 是否存在仍以我们为源的邻居 / whether any neighbour is still sourced to us. */
    private boolean hasDependentNeighbours() {
        for (Direction d : Direction.values()) {
            if (level.getBlockEntity(worldPosition.relative(d)) instanceof KineticBlockEntity nb
                    && nb.hasSource() && nb.source.equals(worldPosition))
                return true;
        }
        return false;
    }

    /**
     * 强制清洗仍以本方块为源的下游子树（官方 handleRemoved 在 getTheoreticalSpeed()==0
     * 时短路早退，此状态下只能自walk）。逐节点调用官方 removeSource()（speed=0 +
     * source=null + setNetwork(null)），与 propagateMissingSource 的清理语义一致；
     * 不做潜在新源回搜 —— 随后的 attach 传播会按官方合并分支重建整棵树。
     * Forcibly clean the downstream subtree still sourced to us (official handleRemoved
     * early-returns at getTheoreticalSpeed()==0, so in that state we must walk
     * ourselves). Each node gets the official removeSource() (speed=0 + source=null +
     * setNetwork(null)) — same mutation semantics as propagateMissingSource, minus its
     * potential-new-source search; the attach pass right after rebuilds the tree
     * through the official merge branches anyway.
     */
    private void forceCleanDependentTree() {
        ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
        java.util.HashSet<BlockPos> visited = new java.util.HashSet<>();
        frontier.add(worldPosition);
        visited.add(worldPosition);
        while (!frontier.isEmpty()) {
            BlockPos pos = frontier.poll();
            for (Direction d : Direction.values()) {
                BlockPos np = pos.relative(d);
                if (!visited.add(np))
                    continue;
                if (!(level.getBlockEntity(np) instanceof KineticBlockEntity nb))
                    continue;
                if (nb.hasSource() && nb.source.equals(pos)) {
                    nb.removeSource();
                    frontier.add(np);
                }
            }
        }
    }

    /** 本 tick 的生效目标（原 tick 局部变量，收敛后转字段：停机分支与 TX_OUT 判定分支
     *  各自写入、共用尾段读取——逐 tick 语义与原局部等价）。
     *  This tick's effective target (the original per-tick local, now a field: written by
     *  the stopped branch and the TX_OUT decision, read in the shared tail — per-tick
     *  semantics identical to the original local). */
    private int target;
    /** 分叉前的代理态/生效值快照（差分发包的基线；beforeGraphCheck 每 tick 捕获）。
     *  Pre-fork proxy/applied snapshots (the diff-push baseline; captured per tick in
     *  beforeGraphCheck). */
    private boolean wasProxy;
    private int appliedBefore;

    /** tick 体已收敛进 GraphHost.tickBody（K23）：双端前段（cleanOrphanedKineticState +
     *  super.tick + refreshScrollLabel）留宿主，偏差化为声明与钩子（⑤ if/else 形态 +
     *  停机回落、⑥A 档、⑨ 全状态档、⑬ 在位）。/ The tick body converged into
     *  GraphHost.tickBody (K23); the both-sides front segment stays in the host and every
     *  deviation is a declaration or hook below. */
    @Override
    public void tick() {
        cleanOrphanedKineticState();
        super.tick();
        refreshScrollLabel();
        host.tickBody(this);
    }

    // ── tick 编排偏差声明（K23 骨架钩子）/ tick-orchestration deviations (K23 hooks) ──

    /** 缝 2（③ 前）：捕获分叉前的代理态/生效值（原「if/else 前一行」的等价落点——
     *  ①⑮③④ 均不触碰这两个字段）。
     *  Seam 2 (before ③): capture the pre-fork proxy/applied values (the equivalent of
     *  the original pre-if/else lines — ①⑮③④ never touch these fields). */
    @Override public void beforeGraphCheck() {
        wasProxy = proxyControlled;
        appliedBefore = appliedTarget;
    }

    /** ⑤ if/else 形态：停机不早退，落共用尾段（目标回填/对账两分支都跑）。
     *  Step ⑤ if-else shape: no early return on stop — the shared tail (target /
     *  reconcile) runs in both branches. */
    @Override public boolean stopEndsTick() { return false; }

    /** ⑤ 停机分支本体：onStopRunning + 目标回落滚轮值 + 退出代理态。
     *  Step ⑤ stopped-branch body: onStopRunning + fall back to the scroll value + drop
     *  the proxy flag. */
    @Override public void stopBody(GraphHost engine) {
        engine.onStopRunning();
        target = scrollTarget();   // 停机回落滚轮值 / stopped: fall back to the scroll value
        proxyControlled = false;
    }

    /** ⑥ A 档：refreshInputsActive。 / Step ⑥ A variant. */
    @Override public boolean activeInputRefresh() { return true; }

    /** ⑬ 触发器差分在位（P2-13 补线位）。 / Step ⑬ present (the P2-13 slot). */
    @Override public boolean wantsFlipflopDiff() { return true; }

    /** ⑨ 全状态档（6 参）。 / Step ⑨ full-state (6-arg) form. */
    @Override public GraphHost.EvalVariant evalVariant() { return GraphHost.EvalVariant.FULL_STATE; }

    /** P2-7 服务端准入门：本宿主答自己的名单（与 TransmissionScreen 的客户端过滤同源）。
     *  P2-7 server admission gate: this host answers its own allowlist (same source
     *  as TransmissionScreen's client-side filtering). */
    @Override public NodeAllowance nodeAllowance() { return BlockNodeAllowances.TRANSMISSION; }

    /** @see io.github.y15173334444.create_schematic_compute.graph.EditSessionTarget#loadTimeNodeTypes （引擎侧事实源转发，动能线不继承
     *  SyncedGraphBlockEntity，随本类自行实现）。/ Engine-side fact forward (see
     *  EditSessionTarget#loadTimeNodeTypes; the kinetic line does not extend
     *  SyncedGraphBlockEntity, so it implements the forward here). */
    @Override public java.util.Set<NodeType> loadTimeNodeTypes() { return host.loadTimeNodeTypes(); }

    @Override public java.util.Set<String> loadTimeCustomIds() { return host.loadTimeCustomIds(); }

    @Override public EvaluatorObservationView evaluatorView() { return host.evaluator; }

    /** 缝 8（⑬ 后）：控制来源与代理态判定。 / Seam 8 (after ⑬): control-source + proxy
     *  decision. */
    @Override public void afterEvalBroadcast() {
        // 控制来源与代理态在**同一处**判定：图运行时以存储序首个 TX_OUT 为准，否则回落
        // 滚轮值。两处分开写会长出「盒里写(代理)、实际听滚轮」这类死守卫式分叉。
        // Control source and proxy flag are decided HERE, once: the first TX_OUT in node
        // order while the graph runs, else the scroll value. Deciding them at two sites
        // grows the classic dead-guard drift ("box says proxied, wheel still wins").
        var control = ScopedNode.first(host.graph, NodeType.TX_OUT);
        if (control != null) {
            float max = AllConfigs.server().kinetics.maxRotationSpeed.get();
            float raw = host.evaluator.getNodeOutput(control.ownerNodeId(), control.node().id, 0);
            target = graphTargetRpm(raw, max);
            proxyControlled = true;
        } else {
            target = scrollTarget();
            proxyControlled = false;
        }
    }

    // 仅变速器目标需要取整和限幅。节点右侧引脚继续传递原始浮点转速。
    // Round and clamp the transmission target only. Downstream nodes still see the raw float.
    static int graphTargetRpm(float raw, float max) {
        raw = Float.isFinite(raw) ? raw : 0;
        return Mth.clamp(Math.round(raw), (int) -max, (int) max);
    }

    /** 缝 9（⑭ 前，共用尾段）：目标回填 + 对账 + 差分发包。
     *  Seam 9 (before ⑭, the shared tail): target fill-in + reconcile + diff push. */
    @Override public void beforeSetChanged() {
        desiredTarget = target;
        reconcileTarget();
        // 客户端要画「谁在控制 + 生效值」：只在两者真的变了时发包。appliedTarget 受 4 tick
        // 拆建冷却限频（最多每 4 tick 变一次），与官方 setValue→sendData 同量级。
        // The client renders "who is in control + the effective value": ship a packet only when
        // either actually changed. appliedTarget is cooldown-limited to at most one change per
        // 4 ticks — the same order as the official setValue->sendData.
        if (proxyControlled != wasProxy || appliedTarget != appliedBefore)
            sendData();
    }

    /** 值盒标签随代理态切换（双端都跑：客户端读包同步来的代理态）。
     *  Switch the value-box label with the proxy state (both sides run this; the client reads
     *  the packet-synced flag). */
    private void refreshScrollLabel() {
        if (scrollBehaviour == null)
            return;
        Component want = proxyControlled ? SCROLL_LABEL_PROXIED : SCROLL_LABEL;
        // 引用比较**仅因** want 恒为上面两个 static 常量之一才成立（同一实例复用）。
        // 将来若标签改成动态构造（带参数的 translatable / 拼字符串），这里会退化为每 tick
        // 都调 setLabel —— 失效方向是白做功，不是死守卫；但那时应改成比较代理态布尔。
        // The reference compare is valid ONLY because want is always one of the two static
        // constants above. If the label ever becomes dynamically built (parameterised
        // translatable / concatenation) this degrades to setLabel every tick — wasted work, not
        // a dead guard; at that point compare the proxy boolean instead.
        if (scrollBehaviour.label != want)
            scrollBehaviour.setLabel(want);
    }

    /** 节点图是否正在代理控制目标（服务端判定、随包同步的只读视图，供值盒与闸门使用）。
     *  Whether the node graph currently drives the target — server-decided, packet-synced
     *  read-only view consumed by the value box and the input gate. */
    public boolean isProxyControlled() {
        return proxyControlled;
    }

    /** 滚轮当前值（behaviour 可能尚未注册——首 tick 前）。
     *  Current scroll value (behaviour may not be registered yet — pre first tick). */
    private int scrollTarget() {
        return scrollBehaviour != null ? scrollBehaviour.getValue() : scrollTarget;
    }

    // ── 传播语义（官方 SC 复刻，mixin 入口）/ propagation semantics (official SC replica, mixin entry) ──

    /**
     * 官方 SC conveyed 复刻（含 max/min 符号钳制：传播过程中不跨零）。
     * Official SC conveyed replica (with the max/min sign clamp: never crosses zero
     * mid-propagation).
     *
     * @param from                对端（输入侧邻居或输出侧下游）/ the other end
     * @param tx                  本变速器 / this transmission
     * @param targetingController true = 对端朝向本方块传播（驱动我们）；false = 本方块向外传播
     */
    public static float getConveyedSpeed(KineticBlockEntity from, ProgrammableTransmissionBlockEntity tx,
                                         boolean targetingController) {
        float targetSpeed = tx.appliedTarget;
        float speed = tx.getTheoreticalSpeed();
        float fromSpeed = from.getTheoreticalSpeed();
        float desiredOutputSpeed = getDesiredOutputSpeed(from, tx, targetingController);

        float compareSpeed = targetingController ? speed : fromSpeed;
        if (desiredOutputSpeed >= 0 && compareSpeed >= 0)
            return Math.max(desiredOutputSpeed, compareSpeed);
        if (desiredOutputSpeed < 0 && compareSpeed < 0)
            return Math.min(desiredOutputSpeed, compareSpeed);
        return desiredOutputSpeed;
    }

    /**
     * 官方 getDesiredOutputSpeed 复刻（含无源自驱引导路径）+ **输出面相对符号语义**
     * （官方创造马达 {@link KineticBlockEntity#convertToDirection} 同款）。
     * Replica of the official getDesiredOutputSpeed (including the sourceless
     * self-drive bootstrap) plus FACE-RELATIVE sign semantics for the target (the
     * official creative motor's convertToDirection pattern).
     *
     * <p><b>符号约定</b>：{@code appliedTarget} 的正负以<b>输出面</b>为参考——
     * +target = 与一台朝输出方向放置的创造马达相同的旋转手性，与方块贴着哪个面
     * 放置、输出端在轴的正/负端无关。换算点有二：输出边（下游收到的世界符号速度）
     * 与输入边/无源引导（本体收敛到与输出轴相同的世界手性）。</p>
     * <p><b>Sign convention</b>: {@code appliedTarget} is interpreted RELATIVE TO THE
     * OUTPUT FACE — +target = the rotation handedness of a creative motor facing the
     * output direction, independent of which face the block was placed against or
     * which axis end the output sits on. Converted at two points: the output edge
     * (world-signed speed the downstream receives) and the input/bootstrap edge (the
     * body converges to the output shafts' world handedness).</p>
     *
     * <p><b>依赖方守卫</b>：source 指向本变速器的邻居是<b>下游依赖方</b>，永远无权
     * 经无源自驱引导反向收编我们（自环）。没有这条守卫时：本变速器一旦静默进入
     * 无源态（官方 validateKinetics 的 removeSource→detach 顺序漏洞 / NBT 重载丢
     * source），下游轴会在下一次 attach 传播里把本变速器收编（source 指到输出侧），
     * 随后 TX→上游边把绝对目标推向异号的上游速度 → 官方 incompatible 守卫
     * destroyBlock 炸方块（2026-08-31 RCON 探针定位，RCON 台架 T2=64→128 必炸）。</p>
     * <p><b>Dependent guard</b>: a neighbour whose source points at us is a DOWNSTREAM
     * DEPENDENT and may never claim us backwards via the sourceless bootstrap (that is
     * a cycle). Without this, any silent sourceless state (official validateKinetics
     * removeSource->detach order hole / NBT reload losing source) lets the spinning
     * downstream shaft claim the TX on the next attach pass; the TX->upstream edge then
     * pushes the absolute target into an opposite-sign upstream speed and the official
     * incompatible guard destroys the block (pinned via RCON probe, 2026-08-31; the
     * bench T2=64->128 used to detonate deterministically).</p>
     */
    public static float getDesiredOutputSpeed(KineticBlockEntity from, ProgrammableTransmissionBlockEntity tx,
                                              boolean targetingController) {
        float targetSpeed = tx.appliedTarget;
        float speed = tx.getTheoreticalSpeed();
        float fromSpeed = from.getTheoreticalSpeed();

        // 依赖方（source 指向我们）边必须完美 no-op：返回我们自己的当前转速，
        // 使 newSpeed==邻速 → 官方 |差|≤1e-4 → continue。不能返回 0 —— 官方传播的
        // 兜底重挂载块会在「无分支命中」时把邻居 setSpeed(newSpeed)+setSource(我们)，
        // 返回 0 会让依赖方把我们静默改挂到自己名下（速度 0），随后在上游边触发
        // epsilon/incompatible destroyBlock（2026-08-31 RCON 台架 T4 跨号实测）。
        // A dependent (source pointing at us) edge must be a PERFECT no-op: return our
        // own current speed so newSpeed==neighbour speed -> official |diff|<=1e-4 ->
        // continue. Returning 0 is NOT safe: the official fall-through re-parent block
        // sets neighbour.setSpeed(newSpeed)+setSource(us) when no branch hits, which
        // silently re-parents us under the dependent at speed 0 and detonates the
        // upstream edge (bench T4 sign-cross, 2026-08-31).
        if (targetingController && from.hasSource() && from.source.equals(tx.getBlockPos()))
            return speed;

        if (targetSpeed == 0)
            return 0;
        if (targetingController && fromSpeed == 0)
            return 0;

        // ── 输出面相对符号（官方创造马达 convertToDirection 同款）──
        // appliedTarget 的正负以「输出面」为参考：+target = 与一台朝输出方向放置的
        // 创造马达相同的旋转手性，与贴哪个面放置、输出端在轴的正/负端无关。没有这
        // 层换算时符号锁死在世界轴上（3 轴×2 符号共 6 种世界变化），输出面朝轴负端
        // 时相对转向与正端放置相反。
        // ── FACE-RELATIVE sign (official creative motor convertToDirection pattern):
        // appliedTarget's sign is interpreted relative to the OUTPUT face — +target =
        // the handedness of a motor facing the output direction, independent of which
        // face the block was placed against or which axis end the output sits on.
        // Without this the sign is world-axis-locked (3 axes × 2 signs = 6 world
        // variants) and the visual direction flips on negative-end outputs.
        Direction.Axis axis = tx.getBlockState().getValue(ProgrammableTransmissionBlock.AXIS);
        BlockPos pos = tx.getBlockPos();
        int step = axis == Direction.Axis.X ? from.getBlockPos().getX() - pos.getX()
                 : axis == Direction.Axis.Z ? from.getBlockPos().getZ() - pos.getZ()
                 : from.getBlockPos().getY() - pos.getY();
        Direction faceToFrom = Direction.fromAxisAndDirection(axis,
            step > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);

        if (!tx.hasSource()) {
            // 官方语义保留：无源时 targeting 方向自驱 targetSpeed —— 这正是放置时的
            // 引导路径（否则 conveyed=0 → 没人认领我们 → 永远无源，鸡生蛋死锁）。
            // 无发电机的网络由官方过载保护兜底（容量 0 → overStressed → 停转）。
            // 换算成 worldTarget：本体收敛到与输出轴相同的世界手性（from 侧 = 输入面）。
            // Official semantics kept: sourceless self-drive bootstraps the initial
            // drive-up; networks without a generator are caught by the official
            // over-stress guard. Converted to the world sign of the face-relative
            // target so the body converges to the output shafts' handedness (the from
            // side is the input face here).
            if (targetingController)
                return KineticBlockEntity.convertToDirection(targetSpeed, faceToFrom.getOpposite());
            return 0;
        }

        boolean fromPowersTx = tx.source != null && tx.source.equals(from.getBlockPos());

        if (fromPowersTx) {
            if (targetingController)
                // 输入边自驱：本体收敛到 worldTarget（输出面 = from 的对面）。
                // Input edge self-drive: the body converges to the world target (the
                // output face is opposite of `from`).
                return KineticBlockEntity.convertToDirection(targetSpeed, faceToFrom.getOpposite());
            return fromSpeed;
        }

        if (targetingController)
            return speed;
        // 输出边：下游收到的世界符号速度 = 面相对目标经 convertToDirection 换算。
        // Output edge: the downstream receives the face-relative target converted to a
        // world-signed speed via convertToDirection.
        return KineticBlockEntity.convertToDirection(targetSpeed, faceToFrom);
    }

    // ── 滚轮值盒变换（官方 ControllerValueBoxTransform 同款）──
    //     Value box transform (official ControllerValueBoxTransform-style).

    private class TransmissionValueBoxTransform extends ValueBoxTransform.Sided {
        @Override
        protected Vec3 getSouthLocation() {
            return VecHelper.voxelSpace(8, 11f, 15.5f);
        }

        @Override
        protected boolean isSideActive(BlockState state, Direction direction) {
            if (direction.getAxis().isVertical())
                return false;
            return state.getValue(ProgrammableTransmissionBlock.AXIS) != direction.getAxis();
        }

        @Override
        public float getScale() {
            return 0.5f;
        }
    }

    // ── goggle 面板 / goggle overlay ──

    @Override
    public boolean addToGoggleTooltip(java.util.List<net.minecraft.network.chat.Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(net.minecraft.network.chat.Component.literal("│ Programmable Transmission")
                .withStyle(net.minecraft.ChatFormatting.GOLD));
        tooltip.add(net.minecraft.network.chat.Component.literal(String.format(java.util.Locale.ROOT,
                        "│ target: %d rpm  |  input: %s rpm",
                        appliedTarget,
                        hasSource() ? String.valueOf((int) getTheoreticalSpeed()) : "-"))
                .withStyle(net.minecraft.ChatFormatting.AQUA));
        tooltip.add(net.minecraft.network.chat.Component.literal("│ mode: " + (host.running ? "program" : "scroll"))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        return true;
    }

    // ── 生命周期 / lifecycle ──

    @Override public void onLoad() { super.onLoad(); host.onHostLoad(); }

    @Override public void onChunkUnloaded() { host.onHostChunkUnloaded(); super.onChunkUnloaded(); }

    @Override public void remove() { host.onHostRemoved(); super.remove(); }

    // ── NBT（Create 的 saveAdditional/read 为 final，钩子在 write/read）──

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        // 与 CncGearboxBlockEntity.write 同口径：客户端数据包只在**显式全量同步挂起**时
        // 携带整图（join / flagFullSync）——Create 每次转速变化/状态翻转都 sendData，
        // 整图随包曾让打开编辑器的客户端反复整图重建。
        // Same policy as CncGearboxBlockEntity.write: client packets carry the full graph
        // only while an explicit full sync is pending (join / flagFullSync) — Create fires
        // sendData on every speed change / state flip, and graph-in-every-packet made open
        // editors rebuild wholesale.
        if (!clientPacket || host.isFullSyncPending()) {
            host.saveHostNBT(tag, registries);
        } else {
            tag.putBoolean("running", host.running);
        }
        tag.putInt("CscTxApplied", appliedTarget);
        tag.putInt("CscTxScroll", scrollTarget());
        // 代理态随包同步（值盒文本 / 标签 / 输入闸门都读它）——与上面两个字段同口径，
        // 存在与否都向后兼容（旧存档无此键 → false = 手动态）。
        // The proxy flag rides the packet (the box text, label and input gate all read it) —
        // same shape as the two fields above and backward compatible (absent key = manual).
        tag.putBoolean("CscTxProxy", proxyControlled);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        host.loadHostNBT(tag, registries);
        appliedTarget = tag.contains("CscTxApplied") ? tag.getInt("CscTxApplied") : 0;
        if (tag.contains("CscTxScroll")) scrollTarget = tag.getInt("CscTxScroll");
        proxyControlled = tag.contains("CscTxProxy") && tag.getBoolean("CscTxProxy");
    }

    // ── GraphBlockEntity 桥接 / interface bridges ──

    @Override public NodeGraph getNodeGraph() { return host.graph; }
    @Override public void adoptPanelGraph(NodeGraph graph) { host.adoptPanelGraph(graph); }

    @Override public boolean isRunning() { return host.isRunning(); }

    @Override public void setRunning(boolean r) { host.setRunning(r); }

    @Override public boolean graphHasCycles() { return host.graphHasCycles(); }

    @Override public void clearPidState() { host.clearPidState(); }

    @Override public void syncFlipflopStates(Map<Integer, Boolean> states) { host.syncFlipflopStates(states); }

    @Override public void applyCurrentState(int ownerNodeId, int nodeId) { host.applyCurrentState(ownerNodeId, nodeId); }

    @Override public void syncSubFlipflopStates(Map<Integer, Map<Integer, Boolean>> subStates) { host.syncSubFlipflopStates(subStates); }

    @Override public void syncBusBandsFromServer(String busName, java.util.List<String> bands) { host.syncBusBandsFromServer(busName, bands); }

    @Override public EvalSnapshot getCachedEvalSnapshot() { return host.getCachedEvalSnapshot(); }

    @Override public void setCachedEvalSnapshot(EvalSnapshot snapshot) { host.setCachedEvalSnapshot(snapshot); }

    @Override public int getPendingLocalOps() { return host.getPendingLocalOps(); }

    @Override public void setPendingLocalOps(int value) { host.setPendingLocalOps(value); }

    @Override public void flagFullSync() { host.flagFullSync(); }

    @Override public void requestFullSync() { host.requestFullSync(); }

    @Override public boolean isGraphReady() { return host.isGraphReady(); }

    @Override public Map<Integer, Boolean> peekSubStateFlipflops(int encapNodeId) { return host.peekSubStateFlipflops(encapNodeId); }
    @Override public Map<Integer, Boolean> getFlipflopStates() { return host.getFlipflopStates(); }

    // ── GraphBlockEntity 宿主绑定回调 / contract host-binding callbacks ──

    @Override public BlockEntity asBlockEntity() { return this; }

    @Override public net.minecraft.world.level.Level getLevel() { return level; }

    @Override public BlockPos getBlockPos() { return worldPosition; }

    @Override public void setChanged() { super.setChanged(); }

    @Override public void sendBlockUpdated() {
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }
}
