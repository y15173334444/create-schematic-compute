package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.transmission.SplitShaftBlockEntity;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.EvaluatorObservationView;
import io.github.y15173334444.create_schematic_compute.graph.GearboxCommandSink;
import io.github.y15173334444.create_schematic_compute.graph.KineticEncoderView;
import io.github.y15173334444.create_schematic_compute.graph.MotionCommand;
import io.github.y15173334444.create_schematic_compute.graph.MotionQuota;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Map;

/**
 * 数控齿轮箱方块实体：从动件 + 离合器 + 指令栈 + 图托管。
 * CNC gearbox block entity: driven member + clutch + command stack + graph hosting.
 *
 * <p><b>运动模型</b>：转速完全跟随网络（本方块不设速）；指令执行期间离合接合，
 * 位置/行程按官方换算开环记账（{@link MotionQuota}：度 = speed×0.3/tick、
 * 米 = speed/512/tick），配额耗尽即完成并打完成脉冲。这一模型在数学上不可能出现
 * "窗口跳过 → 指令永不完成 → 栈卡死"（前代位置采样法的事故根因）。</p>
 * <p><b>Motion model</b>: speed follows the network (this block never sets speed);
 * while a command executes the clutch engages and travel is booked open-loop via the
 * official conversions ({@link MotionQuota}). The quota completes at zero — the
 * window-skip wedge ("command sent but output never stops") is mathematically
 * impossible.</p>
 *
 * <p><b>离合</b>：指令执行中或 CLUTCH 节点意图为真 → 接合；空闲 → 分离。
 * 接合/分离走官方合并/失源路径（见 {@link CncGearboxBlock}）。两端轴面恒在
 * （放置吸附始终有效）；输出面转速修饰 {@link #getRotationSpeedModifier}：
 * 分离 0 / 负行程指令 -1（反转）/ 否则 1（官方 Clutch/SplitShaft 同款），不再抽掉
 * 输出轴面。</p>
 * <p><b>Clutch</b>: command executing or CLUTCH node intent → engage; idle →
 * disengage, via the official merge / missing-source paths. Both shaft faces stay
 * present (placement snap always works); the output face's
 * {@link #getRotationSpeedModifier} is 0 disengaged / -1 on a negative-travel
 * command (reverse) / 1 otherwise (official Clutch/SplitShaft) instead of
 * removing the output shaft face.</p>
 */
public class CncGearboxBlockEntity extends SplitShaftBlockEntity
        implements GearboxCommandSink, GraphBlockEntity, KineticEncoderView, io.github.y15173334444.create_schematic_compute.graph.KineticNetworkView, GraphHost.TickHooks {


    /** 组合式图托管核心。 Composition-based graph hosting core. */
    public final GraphHost host;

    // ── 指令栈与执行态 / command stack & execution state ──

    /** FIFO 指令栈（队首执行、队尾压入）。 FIFO stack: head executes, tail enqueues. */
    public final ArrayDeque<MotionCommand> commandStack = new ArrayDeque<>();
    /** 当前执行中的指令；null = 空闲。 Current command; null = idle. */
    private MotionCommand currentCommand;
    /** 当前指令剩余配额（度或米）。 Remaining quota of the current command (deg/m). */
    private MotionQuota quota;
    /** WAIT 计时器（tick）。 WAIT timer in ticks. */
    private int waitTimer;
    private Status status = Status.IDLE;

    public enum Status { IDLE, RUNNING }

    // ── 编码器 / encoder ──

    /** 旋转累计（度，0-360 归一）。 Rotary integral (degrees). */
    private float positionDeg = 0.0f;
    /** 线性累计（米）。 Linear integral (meters). */
    private float positionMeters = 0.0f;

    public CncGearboxBlockEntity(BlockPos pos, BlockState state) {
        super(SchematicCompute.CNC_GEARBOX_BE.get(), pos, state);
        this.host = new GraphHost(this);
        // 注入两种求值器定制：指令栈 sink 与编码器视图（GraphHost 每次重建求值器都会重放此回调）。
        // Inject both evaluator customizations: the command-stack sink and the encoder
        // view (GraphHost replays this callback on every evaluator rebuild).
        this.host.setEvaluatorCustomizer(ev -> {
            ev.setCommandSink(this);
            ev.setEncoderView(this);
            ev.setKineticNetworkView(this);
        });
    }

    // 本拍分离、正转或相对输入反转。方向由本拍消耗配额的指令决定。
    // The command consuming travel this tick selects disengaged, forward or reverse relative to the input.
    enum Output {
        OPEN(0), FORWARD(1), REVERSE(-1);

        final float modifier;

        Output(float modifier) { this.modifier = modifier; }
    }

    // 图求值读取上一拍已应用的传动状态。新意图只在本拍积分和传动更新时生效。
    // Evaluation sees the applied drive from the previous tick. Commit the next drive with its travel.
    private Output outputIntent = Output.OPEN;

    Output appliedOutput() {
        BlockState state = getBlockState();
        if (!state.hasProperty(CncGearboxBlock.ENGAGED) || !state.getValue(CncGearboxBlock.ENGAGED))
            return Output.OPEN;
        return state.getValue(CncGearboxBlock.REVERSED) ? Output.REVERSE : Output.FORWARD;
    }

    @Override
    public float getRotationSpeedModifier(Direction face) {
        return face == CncGearboxBlock.outputFace(getBlockState(), worldPosition) ? appliedOutput().modifier : 1f;
    }

    /** tick 体已收敛进 GraphHost.tickBody（K23）：Create 的 super.tick() 前段留宿主，
     *  数控齿轮箱的偏差化为声明与钩子（⑤ if/else 形态不早退 + 停机复位、⑥A 档、
     *  ⑨ 全状态档、⑬ 在位）。/ The tick body converged into GraphHost.tickBody (K23);
     *  every CNC-gearbox deviation is now a declaration or hook below. */
    @Override
    public void tick() {
        super.tick();
        host.tickBody(this);
    }

    // ── tick 编排偏差声明（K23 骨架钩子）/ tick-orchestration deviations (K23 hooks) ──

    /** 缝 0（守卫后 ① 前）：输入面自动侦测。 / Seam 0: input-face auto-detection. */
    @Override public void afterGuard() {
        autoSenseInputFace();
    }

    // 停图会跳过求值，尾段仍需分离输出。 / A stopped graph skips evaluation but must release the output.
    @Override public void beforeGraphCheck() {
        outputIntent = Output.OPEN;
    }

    /** ⑤ if/else 形态：停机不早退，落共用尾段（编码器/离合/运行态两分支都跑）。
     *  Step ⑤ if-else shape: no early return on stop — the shared tail (encoder /
     *  clutch / run state) runs in both branches. */
    @Override public boolean stopEndsTick() { return false; }

    /** ⑤ 停机分支本体：onStopRunning + 指令栈复位。 / Step ⑤ stopped-branch body:
     *  onStopRunning + command-stack reset. */
    @Override public void stopBody(GraphHost engine) {
        engine.onStopRunning();
        clearMotion();
    }

    /** ⑥ A 档：refreshInputsActive。 / Step ⑥ A variant. */
    @Override public boolean activeInputRefresh() { return true; }

    /** ⑬ 触发器差分在位（P2-13 补线位：⑪⑫ 后；基线去重，无变化零发包）。
     *  Step ⑬ present (the P2-13 slot after ⑪⑫; baseline-diffed, silent while unchanged). */
    @Override public boolean wantsFlipflopDiff() { return true; }

    /** ⑨ 全状态档（6 参——GATE/T_FLIPFLOP/LATCH 真实演进）。
     *  Step ⑨ full-state (6-arg) form. */
    @Override public GraphHost.EvalVariant evalVariant() { return GraphHost.EvalVariant.FULL_STATE; }

    /** P2-7 服务端准入门：本宿主答自己的名单（与 CncGearboxScreen 的客户端过滤同源）。
     *  P2-7 server admission gate: this host answers its own allowlist (same source
     *  as CncGearboxScreen's client-side filtering). */
    @Override public NodeAllowance nodeAllowance() { return BlockNodeAllowances.CNC_GEARBOX; }

    /** @see io.github.y15173334444.create_schematic_compute.graph.EditSessionTarget#loadTimeNodeTypes （引擎侧事实源转发，动能线不继承
     *  SyncedGraphBlockEntity，随本类自行实现）。/ Engine-side fact forward (see
     *  EditSessionTarget#loadTimeNodeTypes; the kinetic line does not extend
     *  SyncedGraphBlockEntity, so it implements the forward here). */
    @Override public java.util.Set<NodeType> loadTimeNodeTypes() { return host.loadTimeNodeTypes(); }

    @Override public java.util.Set<String> loadTimeCustomIds() { return host.loadTimeCustomIds(); }

    @Override public EvaluatorObservationView evaluatorView() { return host.evaluator; }

    /** 消费上一拍的完成信号，推进队首并确定本拍的输出方向。
     *  Consume the previous pulse, advance the queue head and select this tick's drive. */
    @Override public void afterEvalBroadcast() {
        host.evaluator.clearCompletedNodeId();
        outputIntent = runMotionControl();
    }

    /** 缝 9（⑭ 前，共用尾段）：编码器积分 + 离合状态 + 运行状态灯。
     *  Seam 9 (before ⑭, the shared tail): encoder integral + clutch state + run lamp. */
    @Override public void beforeSetChanged() {
        // 按本拍与配额同时记账，停机和空闲分离时不积分。
        // Book the same tick as the quota. Hold both positions while disengaged.
        if (outputIntent != Output.OPEN) {
            float signedSpeed = outputIntent.modifier * getSpeed();
            positionDeg += signedSpeed * MotionQuota.DEG_PER_RPM_TICK;
            positionDeg -= (float) Math.floor(positionDeg / 360f) * 360f;
            positionMeters += signedSpeed * MotionQuota.METERS_PER_RPM_TICK;
        }

        // 连续接合时也可能换向。先按旧方向卸下下游，再让新方向接管。
        // Reverse under engagement by releasing the downstream branch before applying the new sign.
        Output previous = appliedOutput();
        if (previous != outputIntent && previous != Output.OPEN) detachKinetics();
        writeState(outputIntent);
        if (previous != outputIntent && outputIntent != Output.OPEN && appliedOutput() == outputIntent)
            attachKinetics();
    }

    private Output runMotionControl() {
        if (currentCommand == null) {
            currentCommand = commandStack.pollFirst();
            if (currentCommand == null) {
                status = Status.IDLE;
                // 无指令时，任一离合节点都可以请求正向接合。
                // With no command, any Clutch node can request forward engagement.
                for (var scoped : ScopedNode.all(host.graph, NodeType.CLUTCH)) {
                    float v = host.evaluator.getNodeOutput(scoped.ownerNodeId(), scoped.node().id, 0);
                    if (Float.isFinite(v) && v > 0.5f) return Output.FORWARD;
                }
                return Output.OPEN;
            }
            waitTimer = 0;
            quota = switch (currentCommand.kind()) {
                case ROTATE, MOVE -> MotionQuota.of(currentCommand.value());
                default -> null;
            };
            status = Status.RUNNING;
        }

        // 先记下本拍实际执行的指令。即使完成时清空队首，末拍仍按同一方向传动和积分。
        // Keep the executing command through its final tick, even when completion clears the queue head.
        MotionCommand executing = currentCommand;
        switch (executing.kind()) {
            case ROTATE, MOVE -> {
                float speed = getSpeed();
                quota.consumeAbs(executing.kind() == NodeType.ROTATE
                    ? MotionQuota.degreesPerTick(speed) : MotionQuota.metersPerTick(speed));
                if (quota.done()) completeCommand();
                return executing.value() < 0 ? Output.REVERSE : Output.FORWARD;
            }
            case WAIT -> {
                if (++waitTimer >= Math.max(0, Math.round(executing.value()))) completeCommand();
            }
            default -> completeCommand();
        }
        return Output.FORWARD;
    }

    private void completeCommand() {
        // 下一次图求值读出一拍完成信号。 / Pulse once on the next graph evaluation.
        host.evaluator.setCompletedNode(currentCommand.ownerNodeId(), currentCommand.sourceNodeId());
        currentCommand = null;
        quota = null;
        status = commandStack.isEmpty() ? Status.IDLE : Status.RUNNING;
    }

    // ── 离合状态机 / clutch state machine ──

    /**
     * 输入面自动跟随（仅空闲态）：分离 + 无源 + 停转、本侧邻轴不转而对侧邻轴在转时，
     * 自动把输入面翻向驱动侧并主动重探连接。用户「把动力换到另一侧」时方块会跟着
     * 换输入端——旧逻辑里输入面只在放置时感知一次，动力换边后台块死锁在旧端
     * （用户报的「内置轴输入/输出动画位置固定不随输入端变」）。
     * 输入面有源或本方块在转时不翻（运行中/有驱动的方块不自动换向）；两侧都在转时
     * 不翻（真歧义，保持现状）。状态翻转后必须显式 attachKinetics——仅 setBlock
     * 不会触发传播。
     * Input-face auto-follow (idle only): disengaged + sourceless + stopped, current
     * input-side neighbour not spinning while the OPPOSITE side spins -> flip the
     * input face toward the drive and re-probe the connection. Moving the power to
     * the other end now drags the input face with it — previously the face was only
     * sensed at placement, so re-routing the chain left the block dead-ended on its
     * old side (the reported "built-in shaft animation positions never follow the
     * switched input end"). Never flips while sourced/spinning/engaged, nor when
     * both sides spin (genuine ambiguity — stay put). The flip must call
     * attachKinetics explicitly: a bare setBlock triggers no propagation.
     */
    private void autoSenseInputFace() {
        BlockState st = getBlockState();
        if (!st.hasProperty(CncGearboxBlock.INPUT_NEGATIVE) || !st.hasProperty(CncGearboxBlock.ENGAGED))
            return;
        if (hasSource() || getSpeed() != 0 || st.getValue(CncGearboxBlock.ENGAGED))
            return;
        Direction in = CncGearboxBlock.inputFace(st, worldPosition);
        Direction out = in.getOpposite();
        boolean inSpins = neighbourSpins(in);
        boolean outSpins = neighbourSpins(out);
        if (!outSpins || inSpins)
            return;
        level.setBlock(worldPosition, st.cycle(CncGearboxBlock.INPUT_NEGATIVE), 3);
        attachKinetics();
    }

    /** 邻接方块实体是否在转 / whether the neighbour kinetic BE is spinning. */
    private boolean neighbourSpins(Direction d) {
        return level.getBlockEntity(worldPosition.relative(d)) instanceof KineticBlockEntity kbe
                && kbe.getSpeed() != 0;
    }

    // 合并离合、方向和运行灯的变更，客户端两种渲染路径都读同一份方块状态。
    // Publish clutch, direction and lamp in one block update for both client render paths.
    void writeState(Output next) {
        BlockState state = getBlockState();
        if (!state.hasProperty(CncGearboxBlock.ENGAGED)) return;
        CncGearboxBlock.RunState lamp = !host.running ? CncGearboxBlock.RunState.IDLE
            : currentCommand != null ? CncGearboxBlock.RunState.COMMAND : CncGearboxBlock.RunState.RUN;
        BlockState desired = state.setValue(CncGearboxBlock.ENGAGED, next != Output.OPEN)
            .setValue(CncGearboxBlock.REVERSED, next == Output.REVERSE)
            .setValue(CncGearboxBlock.RUN_STATE, lamp);
        if (desired != state) level.setBlock(worldPosition, desired, 3);
    }

    // ── GearboxCommandSink：指令栈入队 / 急停 ──

    @Override
    public void enqueue(MotionCommand command) {
        if (commandStack.size() >= MotionCommand.MAX_STACK)
            return;   // 满则拒收（防高频触发积压）/ drop when full (anti-flood)
        commandStack.addLast(command);
        setChanged();
    }

    private void clearMotion() {
        commandStack.clear();
        currentCommand = null;
        quota = null;
        waitTimer = 0;
        outputIntent = Output.OPEN;
        status = Status.IDLE;
    }

    @Override
    public void emergencyStop() {
        clearMotion();
        host.evaluator.setCompletedNodeId(null);
        setChanged();
    }

    // ── KineticEncoderView（ENCODER 节点宿主视图）/ encoder host view ──

    @Override public float encoderPosition() { return positionDeg; }

    @Override public float encoderPositionMeters() { return positionMeters; }

    @Override public float encoderVelocity() {
        Output applied = appliedOutput();
        if (applied == Output.OPEN) return 0f;
        float speed = getSpeed();
        return speed == 0 ? 0 : applied.modifier * speed;
    }

    /** 复位引脚（电平触发）：角度与线性累计同时清零。
     *  Reset pin (level-triggered): zero both accumulators. */
    @Override
    public void resetEncoder() {
        positionDeg = 0f;
        positionMeters = 0f;
        setChanged();
    }

    // ── KineticNetworkView（STRESS / RPM 节点宿主视图）/ host view for STRESS / RPM ──
    // 读数 = 本方块所在网络的实时状态（不区分离合 —— 网络读数与输出侧是否传轴无关）。
    // Readings = the live state of OUR network (clutch-agnostic — network readings
    // are independent of whether the output side carries the shaft).

    @Override public float kineticSpeed() { return getSpeed(); }

    @Override public float kineticStress() { return stress; }

    @Override public float kineticCapacity() { return capacity; }

    // ── goggle 面板 / goggle overlay ──

    @Override
    public boolean addToGoggleTooltip(java.util.List<net.minecraft.network.chat.Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(net.minecraft.network.chat.Component.literal("│ CNC Gearbox")
                .withStyle(net.minecraft.ChatFormatting.GOLD));
        tooltip.add(net.minecraft.network.chat.Component.literal("│ status: " + status
                + "  |  clutch: " + (getBlockState().getValue(CncGearboxBlock.ENGAGED) ? "engaged" : "open")
                + "  |  queue: " + (commandStack.size() + (currentCommand != null ? 1 : 0)))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        tooltip.add(net.minecraft.network.chat.Component.literal(String.format(java.util.Locale.ROOT,
                "│ speed: %d rpm  |  pos: %.1f° / %.3fm",
                (int) getSpeed(), positionDeg, positionMeters))
                .withStyle(net.minecraft.ChatFormatting.AQUA));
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
        // 客户端数据包只在**显式全量同步挂起**时携带整图（join / flagFullSync）：Create
        // 在每次转速变化/状态翻转都会 sendData，整图随包曾让打开编辑器的客户端反复整图
        // 重建（「断动力还在刷新图」）。图变化本就走 op 通道（编辑者）/ NBT 落盘（存档）；
        // running 等轻量字段照常随包同步。
        // Client packets ship the full graph only while an explicit full sync is pending
        // (join / flagFullSync): Create fires sendData on every speed change / state flip,
        // and graph-in-every-packet made open editors rebuild wholesale ("the graph
        // refreshes when power stops"). Graph changes travel as ops (editors) / NBT
        // (saves); light fields keep flowing in routine packets.
        if (!clientPacket || host.isFullSyncPending()) {
            host.saveHostNBT(tag, registries);
        } else {
            tag.putBoolean("running", host.running);
        }
        tag.put("CmdStack", MotionCommand.saveStack(commandStack));
        tag.putFloat("CscPosDeg", positionDeg);
        tag.putFloat("CscPosM", positionMeters);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        host.loadHostNBT(tag, registries);
        if (tag.contains("CmdStack"))
            MotionCommand.loadStack(tag.getList("CmdStack", Tag.TAG_COMPOUND), commandStack);
        else
            commandStack.clear();
        if (tag.contains("CscPosDeg")) positionDeg = tag.getFloat("CscPosDeg");
        if (tag.contains("CscPosM")) positionMeters = tag.getFloat("CscPosM");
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
