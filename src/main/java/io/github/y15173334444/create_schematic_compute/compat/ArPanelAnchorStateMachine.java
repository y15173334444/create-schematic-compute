package io.github.y15173334444.create_schematic_compute.compat;

/**
 * AR 图面板 Sable 锚定的服务端生命周期状态机（纯 JDK，可无头测试）。
 * Server-side anchor lifecycle state machine for AR graph panels (pure JDK; headless-testable).
 *
 * <p>区分四种容易混淆的状态并防永久卡死：</p>
 * <ol>
 *   <li><b>拖动中暂停与首个合法 MOVE 解除旧锚</b>：合法拖动期间不把面板拉回旧锚点，也不累计缺席；
 *       首个合法 {@code MOVE} 立即解除旧锚并同步给旁观者，{@code END} / 超时 / 拒绝收口 / 登出
 *       只要本次拖动发生过合法移动，一律按最后合法落点重判（含原来无锚拖进船体的情况）；无合法移动不改锚；</li>
 *   <li><b>加载时序宽限</b>：实体从区块 NBT 加载进来可能早于 Sable 子级加载——未超宽限期
 *       （{@value #LOAD_GRACE_TICKS} tick）时保留锚定，面板停在最后世界位姿；</li>
 *   <li><b>结构暂时卸载（{@code SubLevelRemovalReason.UNLOADED}）与 holding 存储休眠</b>：只要
 *       Sable holding 存储中仍存在该 UUID（{@code inHoldingStorage == true}）即持续保活等待重载；
 *       收到 {@code UNLOADED} 事件但 holding 表暂不可用时，保留最多 {@value #UNLOAD_HOLD_TICKS} tick
 *       宽限——既保护卸载重载，又防止异常删档后永久卡死；</li>
 *   <li><b>真实销毁 / 永久缺席（{@code SubLevelRemovalReason.REMOVED} 或超宽限且无 holding）</b>：
 *       解除锚定回落为世界锚定，保留最后世界位姿与完整朝向。</li>
 * </ol>
 * <p>Distinguishes four states while preventing permanent stuck anchors: drag pause + first-move
 * detach &amp; settle re-evaluation (including previously unanchored panels), load-order grace,
 * unloaded / holding-storage retention with bounded fallback grace, and real removal / absence
 * fallback back to world pose.</p>
 */
public final class ArPanelAnchorStateMachine {

    /** 区块加载时序宽限（tick）：5 秒内允许实体先于 Sable 子级进场。
     *  Load-order grace window (ticks): 5 s for an entity to load ahead of its Sable sub-level. */
    public static final int LOAD_GRACE_TICKS = 100;

    /**
     * 收到 {@code UNLOADED} 后若 holding 存储未命中的有界等待上限（tick，10 秒）：
     * 只要 {@code inHoldingStorage == true} 就持续保活、不计数；仅当 holding 表也查不到且超过
     * 此上限时回落世界位姿，防异常卸载后永久卡死。
     * Bounded fallback grace (ticks, 10 s) after {@code UNLOADED} if holding storage never reports
     * the UUID: live holding entries keep the anchor indefinitely; absent past this cap falls back
     * to world pose instead of sticking forever.
     */
    public static final int UNLOAD_HOLD_TICKS = 200;

    /** 服务端每 tick 对单个已锚定面板的动作。 / Per-tick action for an anchored panel on the server. */
    public enum TickAction {
        /** 子级在场：按 logicalPose 更新世界位姿。 / Sub-level present: update world pose from logicalPose. */
        FOLLOW,
        /** 暂停或等待（拖动中 / 卸载休眠 / 加载宽限）：保留最后世界位姿。 / Paused or waiting: hold last world pose. */
        HOLD_WORLD_POSE,
        /** 确认永久缺席：解锚回落为世界锚定，保留最后世界位姿。 / Confirmed absent: unanchor back to world pose. */
        UNANCHOR_FALLBACK
    }

    private boolean anchored;
    private boolean dragMoved;
    private boolean unloadedByEvent;
    private int missingTicks;

    public ArPanelAnchorStateMachine(boolean anchored) {
        this.anchored = anchored;
    }

    public boolean anchored() { return anchored; }

    public boolean unloadedByEvent() { return unloadedByEvent; }

    public boolean dragMoved() { return dragMoved; }

    public int missingTicks() { return missingTicks; }

    /** 绑定或更换新锚点（召唤命中 / 拖放释放重判命中）。 / Bind or replace the anchor. */
    public void setAnchored() {
        this.anchored = true;
        this.dragMoved = false;
        this.unloadedByEvent = false;
        this.missingTicks = 0;
    }

    /** 清除锚定（世界锚定 / 已解锚）。 / Clear the anchor. */
    public void clearAnchor() {
        this.anchored = false;
        this.dragMoved = false;
        this.unloadedByEvent = false;
        this.missingTicks = 0;
    }

    /**
     * 拖动期间收到合法 {@code MOVE} 落位：标记本次拖动确实移动过面板，收口时必须按新落点重判。
     * A legal {@code MOVE} landed during the drag: mark moved so drag settlement re-evaluates the anchor.
     */
    public void markDragMoved() {
        this.dragMoved = true;
    }

    /**
     * 拖动期间首个合法 {@code MOVE} 立即解除旧锚：清空旧锚状态但保留 {@code dragMoved = true}，
     * 以便收口（END / 超时 / 拒绝 / 登出）仍按最后合法落点重判（含拖回原船或挂新船）。
     * Detach the old anchor on the first legal {@code MOVE}: clear the anchor while keeping
     * {@code dragMoved = true} so settlement still re-evaluates the final legal world drop point.
     */
    public void onDragDetachedOldAnchor() {
        this.anchored = false;
        this.unloadedByEvent = false;
        this.missingTicks = 0;
        this.dragMoved = true;
    }

    /**
     * 拖动正常结束（{@code PHASE_END}）或超时 / 拒绝收口 / 登出时调用。
     * Called when a drag settles on release, timeout, refused closing or logout.
     *
     * @param hadValidMove 本次拖动是否应用过至少一个合法落点
     *                     / whether at least one legal move landed during this drag
     * @return true = 发生过合法移动，需按当前最后合法落点重判锚定（含原来无锚的情况）；
     *         false = 无合法移动，不改动原锚（原锚存在则恢复跟随，原无锚则维持世界锚定）
     *         / true = moved, re-evaluate anchor at last legal world point (even if previously unanchored);
     *         false = no legal move, leave anchor unchanged
     */
    public boolean onDragFinished(boolean hadValidMove) {
        boolean moved = hadValidMove || this.dragMoved;
        this.dragMoved = false;
        return moved;
    }

    /**
     * 处理 Sable {@code SubLevelObserver.onSubLevelRemoved(sub, reason)}。
     * Handle Sable's {@code SubLevelObserver.onSubLevelRemoved(sub, reason)}.
     *
     * @param realRemoval true = {@code SubLevelRemovalReason.REMOVED}（真实销毁）；
     *                    false = {@code SubLevelRemovalReason.UNLOADED}（暂时卸载）
     * @return true = 需要立即永久解锚回落到世界位姿；false = 保持锚定（暂时卸载等待重载）
     *         / true = unanchor immediately; false = keep anchor while unloaded
     */
    public boolean onSubLevelRemoved(boolean realRemoval) {
        if (!anchored) return false;
        if (realRemoval) {
            clearAnchor();
            return true;
        }
        unloadedByEvent = true;
        missingTicks = 0;
        return false;
    }

    /**
     * 服务端每 tick 跟随判定。
     * Server per-tick follow decision.
     *
     * @param dragging         该面板当前是否被玩家合法拖动中 / whether a player currently holds a drag claim
     * @param subLevelPresent  容器 O(1) 查表命中且未移除 / container UUID lookup hit a live sub-level
     * @param inHoldingStorage 子级虽未在活跃容器，但仍在 Sable holding 存储中 / present in holding storage
     */
    public TickAction onServerTick(boolean dragging, boolean subLevelPresent, boolean inHoldingStorage) {
        if (!anchored) return TickAction.HOLD_WORLD_POSE;
        if (dragging) {
            // 拖动中暂停旧锚：不拉回旧锚，也不累计缺席计数 / pause old anchor during drag
            missingTicks = 0;
            return TickAction.HOLD_WORLD_POSE;
        }
        if (subLevelPresent) {
            missingTicks = 0;
            unloadedByEvent = false;
            return TickAction.FOLLOW;
        }
        if (inHoldingStorage) {
            // Sable holding 存储实锤存活：持续保活等待玩家回来重载，不累计缺席
            // Confirmed alive in Sable holding storage: keep anchor indefinitely until reload or REMOVED.
            unloadedByEvent = true;
            missingTicks = 0;
            return TickAction.HOLD_WORLD_POSE;
        }
        // 既不在活跃容器也不在 holding 存储：按加载宽限或卸载有界宽限计数，超时回落防永久卡死
        // Neither live nor in holding: count against load grace (or bounded unload grace if
        // previously unloaded), then unanchor back to world pose so the panel never sticks forever.
        missingTicks++;
        int limit = unloadedByEvent ? UNLOAD_HOLD_TICKS : LOAD_GRACE_TICKS;
        if (missingTicks <= limit) {
            return TickAction.HOLD_WORLD_POSE;
        }
        clearAnchor();
        return TickAction.UNANCHOR_FALLBACK;
    }
}
