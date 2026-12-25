package io.github.y15173334444.create_schematic_compute.api;

import javax.annotation.Nullable;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * 第三方宿主的不可变声明，指定宿主键、节点准入规则和每个 tick 的执行顺序。
 * 将声明与 {@link HostGraphBehavior} 一起传给 {@link HostGraphs#bind}，即可获得
 * 驱动该宿主的 {@link HostGraphHandle}。
 * <p>An immutable declaration of a third-party host's key, node admission rules and
 * tick sequence. Pass it with a {@link HostGraphBehavior} to {@link HostGraphs#bind}
 * to obtain the {@link HostGraphHandle} that drives the host.</p>
 *
 * <p>{@link #of} 采用蓝图机的默认设置。停机检查位为 {@link StopSlot#AFTER_RECOMPILE}，
 * 未指定运行指示属性。只有 {@code litAbsentAbortsTick} 和 {@code stopEndsTick} 默认为
 * {@code true}。每个 {@code with*} 方法返回一个新声明，保留其他设置。</p>
 * <p>{@link #of} uses the blueprint defaults. It checks for a stop at
 * {@link StopSlot#AFTER_RECOMPILE} and sets no indicator property. Only
 * {@code litAbsentAbortsTick} and {@code stopEndsTick} default to {@code true}.
 * Each {@code with*} method returns a new declaration with all other settings unchanged.</p>
 *
 * @param hostKey              宿主键（{@code modid:name}）/ the host key ({@code modid:name})
 * @param admission            准入偏好 / the admission preference
 * @param evalVariant          ⑨ 求值档 / the evaluate variant (step ⑨)
 * @param stopSlot             ⑤ 停机检查位 / the stop-check slot (step ⑤)
 * @param lightRecompile       ④ true = L 档轻量重编译 / step ④: the Light recompile tier
 * @param litAbsentAbortsTick  ② true = LIT 属性缺席即中止 / step ②: abort on an absent LIT property
 * @param stopEndsTick         ⑤ 重编译后停机时是否结束本 tick / step ⑤: end the tick on a post-recompile stop
 * @param activeInputRefresh   ⑥ true = 主动输入刷新档 / step ⑥: the active input-refresh tier
 * @param wantsStep7Recover    ⑦ 遗留第二自愈挂点 / step ⑦: the legacy second self-heal hook
 * @param wantsFlipflopDiff    ⑬ 触发器差分广播 / step ⑬: the flipflop-diff broadcast
 * @param litProperty          ② LIT 属性（null = 无步 ②）/ step ②: the LIT property (null = no step ②)
 */
public record HostGraphType(String hostKey,
                            HostAdmission admission,
                            EvalVariant evalVariant,
                            StopSlot stopSlot,
                            boolean lightRecompile,
                            boolean litAbsentAbortsTick,
                            boolean stopEndsTick,
                            boolean activeInputRefresh,
                            boolean wantsStep7Recover,
                            boolean wantsFlipflopDiff,
                            @Nullable BooleanProperty litProperty) {

    /**
     * 显式指定所有设置。宿主键的格式与命名空间在 {@link HostGraphs#bind} 时检查。
     * <p>Sets every option explicitly. {@link HostGraphs#bind} checks the key format and namespace.</p>
     *
     * @param hostKey 宿主类型的非空白键 / non-blank host type key
     * @param admission 节点准入规则 / node admission rules
     * @param evalVariant 求值档 / evaluation variant
     * @param stopSlot 停机检查时机 / when to check for a stopped host
     * @param lightRecompile 是否轻量重编译 / whether to use lightweight recompilation
     * @param litAbsentAbortsTick 方块状态缺少指定属性时是否中止本 tick
     *                            / whether to abort the tick if the block state lacks the configured property
     * @param stopEndsTick 重编译后停机时是否跳过共用尾段
     *                     / whether a post-recompile stop skips the shared tail
     * @param activeInputRefresh 是否主动刷新红石链路输入 / whether to actively refresh redstone link inputs
     * @param wantsStep7Recover 是否在刷新输入后再次尝试恢复冲突频道
     *                          / whether to retry conflicted channel recovery after refreshing inputs
     * @param wantsFlipflopDiff 是否在触发器状态变化时广播 / whether to broadcast flip-flop state changes
     * @param litProperty 运行指示属性，{@code null} 表示禁用同步
     *                    / running indicator property, or {@code null} to disable indicator sync
     * @throws IllegalArgumentException 宿主键为空白，或除 {@code litProperty} 外的参数为 {@code null}
     *                                  / if the key is blank or any argument except {@code litProperty} is null
     */
    public HostGraphType {
        if (hostKey == null || hostKey.isBlank())
            throw new IllegalArgumentException("HostGraphType hostKey must be non-blank");
        if (admission == null) throw new IllegalArgumentException("HostGraphType admission must be non-null");
        if (evalVariant == null) throw new IllegalArgumentException("HostGraphType evalVariant must be non-null");
        if (stopSlot == null) throw new IllegalArgumentException("HostGraphType stopSlot must be non-null");
    }

    /** ⑨ 求值档（与内部偏差矩阵的 evaluate 列一致）。The evaluate variant (the internal
     *  deviation matrix's evaluate column). */
    public enum EvalVariant {
        /** 全状态档：时序/状态走宿主权威状态表。The full-state form: timing/state ride the
         *  host's authoritative state tables. */
        FULL_STATE,
        /** 基础档（内部按空状态表走全状态路径）——大多数第三方宿主的档位。The basic form
         *  (internally routes the full-state path with empty state maps) — the tier most
         *  third-party hosts want. */
        BASIC,
        /** 空表档：时序节点不跨 tick 演进。The empty-table form: timing nodes never evolve
         *  across ticks. */
        EMPTY_TABLE,
    }

    /** ⑤ 停机检查的执行位。The stop-check's execution slot. */
    public enum StopSlot {
        /** 图检查之前（停机早退最靠前）。Before the graph check (the earliest stop
         *  early-return). */
        BEFORE_GRAPH_CHECK,
        /** 图检查之后、重编译之前（停机不重编译）。After the graph check, before the
         *  recompile (no recompile while stopped). */
        AFTER_GRAPH_CHECK,
        /** 重编译之后（基准口径）。After the recompile (the baseline). */
        AFTER_RECOMPILE,
    }

    /**
     * 按蓝图机的默认设置创建宿主声明。 / Creates a host declaration with the blueprint defaults.
     *
     * @param hostKey 宿主类型的键（{@code modid:name}） / host type key ({@code modid:name})
     * @param admission 宿主的节点准入规则 / the host's node admission rules
     * @param variant 每个 tick 使用的求值档 / evaluation variant used each tick
     * @return 默认在重编译后检查停机、无运行指示属性的新声明
     *         / a new declaration that checks for a stop after recompilation and has no indicator property
     * @throws IllegalArgumentException 任一参数为 {@code null} 或宿主键为空白
     *                                  / if any argument is null or the key is blank
     */
    public static HostGraphType of(String hostKey, HostAdmission admission, EvalVariant variant) {
        return new HostGraphType(hostKey, admission, variant, StopSlot.AFTER_RECOMPILE,
            false, true, true, false, false, false, null);
    }

    /**
     * 图变更时使用轻量重编译。 / Uses lightweight recompilation when the graph changes.
     * @return 启用轻量重编译的新声明 / a new declaration with lightweight recompilation enabled
     */
    public HostGraphType withLightRecompile() {
        return new HostGraphType(hostKey, admission, evalVariant, stopSlot, true, litAbsentAbortsTick,
            stopEndsTick, activeInputRefresh, wantsStep7Recover, wantsFlipflopDiff, litProperty);
    }

    /**
     * 指定停机检查在 tick 中的位置。 / Selects when to check for a stopped host during a tick.
     * @param slot 停机检查时机 / stop-check slot
     * @return 使用指定检查时机的新声明 / a new declaration with the specified stop-check slot
     * @throws IllegalArgumentException 若 {@code slot} 为 {@code null} / if {@code slot} is null
     */
    public HostGraphType withStopSlot(StopSlot slot) {
        return new HostGraphType(hostKey, admission, evalVariant, slot, lightRecompile, litAbsentAbortsTick,
            stopEndsTick, activeInputRefresh, wantsStep7Recover, wantsFlipflopDiff, litProperty);
    }

    /**
     * 在 {@link StopSlot#AFTER_RECOMPILE} 检测到停机时，跳过求值，继续执行共用尾段。
     * 其余两个检查位在停机后总是立即返回。
     * <p>At {@link StopSlot#AFTER_RECOMPILE}, a stopped host skips evaluation and runs
     * the shared tail. Both earlier slots always return immediately on stop.</p>
     * @return 将 {@code stopEndsTick} 设为 {@code false} 的新声明
     *         / a new declaration with {@code stopEndsTick} set to {@code false}
     */
    public HostGraphType withStopNotEndingTick() {
        return new HostGraphType(hostKey, admission, evalVariant, stopSlot, lightRecompile, litAbsentAbortsTick,
            false, activeInputRefresh, wantsStep7Recover, wantsFlipflopDiff, litProperty);
    }

    /**
     * 每次刷新红石链路输入时都写入扫描值，包括零值。
     * <p>Updates redstone link inputs with each sampled signal strength, including zero.</p>
     * @return 启用主动输入刷新的新声明 / a new declaration with active input refresh enabled
     */
    public HostGraphType withActiveInputRefresh() {
        return new HostGraphType(hostKey, admission, evalVariant, stopSlot, lightRecompile, litAbsentAbortsTick,
            stopEndsTick, true, wantsStep7Recover, wantsFlipflopDiff, litProperty);
    }

    /**
     * 刷新输入后再次尝试恢复冲突频道。 / Retries conflicted channel recovery after refreshing inputs.
     * @return 启用第二次自愈的新声明 / a new declaration with the second recovery attempt enabled
     */
    public HostGraphType withStep7Recover() {
        return new HostGraphType(hostKey, admission, evalVariant, stopSlot, lightRecompile, litAbsentAbortsTick,
            stopEndsTick, activeInputRefresh, true, wantsFlipflopDiff, litProperty);
    }

    /**
     * 启用触发器状态变化广播，适用于 {@link EvalVariant#FULL_STATE} 宿主。
     * <p>Enables broadcasts of flip-flop state changes, intended for {@link EvalVariant#FULL_STATE} hosts.</p>
     * @return 启用广播且保留原求值档的新声明
     *         / a new declaration with broadcasts enabled and the evaluation variant unchanged
     */
    public HostGraphType withFlipflopDiff() {
        return new HostGraphType(hostKey, admission, evalVariant, stopSlot, lightRecompile, litAbsentAbortsTick,
            stopEndsTick, activeInputRefresh, wantsStep7Recover, true, litProperty);
    }

    /**
     * 将运行指示同步到方块状态。仅当宿主运行且图中有节点时，该属性为真。
     * <p>Syncs the running indicator to the block state. The property is true only
     * while the host is running and its graph contains nodes.</p>
     * @param lit 运行指示属性，传 {@code null} 禁用此同步
     *            / indicator property, or {@code null} to disable indicator sync
     * @return 使用指定指示属性的新声明 / a new declaration with the specified indicator property
     */
    public HostGraphType withLitProperty(@Nullable BooleanProperty lit) {
        return new HostGraphType(hostKey, admission, evalVariant, stopSlot, lightRecompile, litAbsentAbortsTick,
            stopEndsTick, activeInputRefresh, wantsStep7Recover, wantsFlipflopDiff, lit);
    }

    /**
     * 方块状态缺少已指定的运行指示属性时，跳过指示同步并继续本 tick。
     * <p>Skips indicator sync and continues the tick if the block state lacks the configured property.</p>
     * @return 将 {@code litAbsentAbortsTick} 设为 {@code false} 的新声明
     *         / a new declaration with {@code litAbsentAbortsTick} set to {@code false}
     */
    public HostGraphType withLitAbsentSkipped() {
        return new HostGraphType(hostKey, admission, evalVariant, stopSlot, lightRecompile, false,
            stopEndsTick, activeInputRefresh, wantsStep7Recover, wantsFlipflopDiff, litProperty);
    }
}
