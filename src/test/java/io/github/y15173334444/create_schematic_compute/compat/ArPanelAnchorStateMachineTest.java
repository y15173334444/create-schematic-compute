package io.github.y15173334444.create_schematic_compute.compat;

import io.github.y15173334444.create_schematic_compute.compat.ArPanelAnchorStateMachine.TickAction;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.DragOwners;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.DragOwners.ReleasedClaim;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Decision;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Phase;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Verdict;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AR 图面板锚定状态机与拖动所有权收口测试：
 * 区分拖动暂停、首个 MOVE 解旧锚、原来无锚拖进船体重判、跨维度隔离清扫、加载宽限、卸载/holding
 * 休眠（防永久卡死）与真实销毁（REMOVED）。
 * Tests for the AR panel anchor state machine and drag-claim settlement: drag pause, first-move
 * detach, previously-unanchored drop re-evaluation, cross-dimensional sweep isolation, load grace,
 * bounded unload hold (no permanent stuck anchor) and real removal.
 */
class ArPanelAnchorStateMachineTest {

    @Test
    void liveSubLevelFollowsEveryTick() {
        ArPanelAnchorStateMachine sm = new ArPanelAnchorStateMachine(true);
        assertEquals(TickAction.FOLLOW, sm.onServerTick(false, true, false));
        assertEquals(TickAction.FOLLOW, sm.onServerTick(false, true, false));
        assertTrue(sm.anchored());
        assertEquals(0, sm.missingTicks());
    }

    @Test
    void dragDetachesOnFirstMoveAndReEvaluatesBothAnchoredAndPreviouslyUnanchoredPanels() {
        // 专项回归 ①：原来有锚 → 拖动中暂停旧锚；首个合法 MOVE 立即解旧锚，但收口仍按最后落点重判；
        // 无合法移动不改原锚。
        ArPanelAnchorStateMachine sm = new ArPanelAnchorStateMachine(true);
        for (int i = 0; i < 150; i++) {
            assertEquals(TickAction.HOLD_WORLD_POSE, sm.onServerTick(true, false, false));
        }
        assertEquals(0, sm.missingTicks());
        assertFalse(sm.onDragFinished(false), "unmoved drag must NOT change intact anchor");
        assertTrue(sm.anchored());
        assertEquals(TickAction.FOLLOW, sm.onServerTick(false, true, false));

        // 首个合法 MOVE 解除旧锚，保留 dragMoved=true，收口时必须触发按最后落点重判
        sm.onDragDetachedOldAnchor();
        assertFalse(sm.anchored(), "old anchor cleared on first legal MOVE");
        assertTrue(sm.onDragFinished(false), "settled drag with a legal MOVE must re-evaluate anchor");

        // 原来无锚（世界锚定）的面板拖进船体：有过合法 MOVE → 收口必须重判挂上新船；无移动 → 不动
        ArPanelAnchorStateMachine worldOnly = new ArPanelAnchorStateMachine(false);
        assertFalse(worldOnly.onDragFinished(false), "unmoved world panel needs no re-anchor");
        worldOnly.markDragMoved();
        assertTrue(worldOnly.onDragFinished(false),
            "previously unanchored panel that moved must re-evaluate anchor on END/timeout/logout");
    }

    @Test
    void loadOrderGraceHoldsAnchorUntilSubLevelArrivesWithinWindow() {
        ArPanelAnchorStateMachine sm = new ArPanelAnchorStateMachine(true);
        for (int i = 0; i < ArPanelAnchorStateMachine.LOAD_GRACE_TICKS; i++) {
            assertEquals(TickAction.HOLD_WORLD_POSE, sm.onServerTick(false, false, false),
                "must keep anchor during load grace tick " + i);
            assertTrue(sm.anchored());
        }
        assertEquals(TickAction.FOLLOW, sm.onServerTick(false, true, false));
        assertTrue(sm.anchored());
        assertEquals(0, sm.missingTicks());
    }

    @Test
    void permanentAbsenceBeyondGraceFallsBackToWorldPose() {
        ArPanelAnchorStateMachine sm = new ArPanelAnchorStateMachine(true);
        for (int i = 0; i < ArPanelAnchorStateMachine.LOAD_GRACE_TICKS; i++) {
            assertEquals(TickAction.HOLD_WORLD_POSE, sm.onServerTick(false, false, false));
        }
        assertEquals(TickAction.UNANCHOR_FALLBACK, sm.onServerTick(false, false, false));
        assertFalse(sm.anchored());
        assertEquals(TickAction.HOLD_WORLD_POSE, sm.onServerTick(false, false, false));
    }

    @Test
    void holdingSleepKeepsAnchorIndefinitelyWhileMissingUnloadFallsBackWithoutStickingForever() {
        // 1. holding 存储实锤存活 → 即使长期离线也不误解锚，重载回来立刻恢复跟随
        ArPanelAnchorStateMachine sm = new ArPanelAnchorStateMachine(true);
        assertFalse(sm.onSubLevelRemoved(false));
        for (int i = 0; i < ArPanelAnchorStateMachine.UNLOAD_HOLD_TICKS * 5; i++) {
            assertEquals(TickAction.HOLD_WORLD_POSE, sm.onServerTick(false, false, true));
        }
        assertTrue(sm.anchored(), "live holding entry keeps anchor alive indefinitely");
        assertEquals(TickAction.FOLLOW, sm.onServerTick(false, true, false));

        // 2. 收到 UNLOADED 后若 holding 表也查不到（异常外部删档），超过 UNLOAD_HOLD_TICKS 回落防永久卡死
        assertFalse(sm.onSubLevelRemoved(false));
        for (int i = 0; i < ArPanelAnchorStateMachine.UNLOAD_HOLD_TICKS; i++) {
            assertEquals(TickAction.HOLD_WORLD_POSE, sm.onServerTick(false, false, false));
        }
        assertEquals(TickAction.UNANCHOR_FALLBACK, sm.onServerTick(false, false, false),
            "absent from both live container and holding past unload cap must unanchor, never stick forever");
        assertFalse(sm.anchored());

        // 3. 真实销毁（REMOVED）立即永久解锚
        sm.setAnchored();
        assertTrue(sm.onSubLevelRemoved(true));
        assertFalse(sm.anchored());
        assertFalse(sm.onSubLevelRemoved(true));
    }

    @Test
    void crossDimensionalDragOwnersSweepOnlyOwnLevelAndNeverSilentlyDropOtherLevelClaims() {
        // 专项回归 ②：全局 DragOwners 跨维度清扫隔离——维度 A 的 tick / decide / isOwner 绝不
        // 删掉维度 B 面板（id=200）的过期锁，维度 B 随后仍能完整拿到 ReleasedClaim 做重判。
        DragOwners owners = new DragOwners();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        long t0 = 10_000L;

        int overworldPanel = 100;
        int netherPanel = 200;
        assertTrue(owners.tryClaim(overworldPanel, p1, t0));
        assertTrue(owners.tryClaim(netherPanel, p2, t0));
        owners.markMoved(netherPanel, p2, t0 + 100);

        // 两把锁均须过期，下界的最后一次移动续租了 100 ms。
        // Both leases must expire, including the Nether renewal at t0 + 100.
        long expiredNether = t0 + 100 + DragOwners.STALE_MS + 50;

        // 模拟先跑主世界 tick（在 expiredNether 时刻）：只清扫主世界面板 100，下界面板 200 必须原封不动留待下界结清
        List<ReleasedClaim> owExpired = new ArrayList<>();
        assertEquals(1, owners.sweepIf(expiredNether, id -> id == overworldPanel, owExpired));
        assertEquals(overworldPanel, owExpired.get(0).entityId());
        assertEquals(1, owners.size(), "nether panel 200 claim must survive overworld sweep");

        // 模拟主世界收到一个新包（在主世界 sweepScope 内跑 decide / isOwner）：仍绝不删下界 200
        owners.runWithSweepScope(id -> id == overworldPanel, () -> {
            assertFalse(owners.isOwner(netherPanel, p2, expiredNether));
            assertEquals(Decision.GRABBED, MoveRules.decide(
                Phase.BEGIN, true, true, 0, Verdict.OK, owners, overworldPanel, p1, expiredNether));
            return null;
        });
        assertEquals(2, owners.size(), "new overworld owner and expired Nether claim must coexist");
        assertTrue(owners.isOwner(overworldPanel, p1, expiredNether));

        // 轮到下界 tick：精确结清下界面板 200 且上报 moved=true
        List<ReleasedClaim> netherExpired = new ArrayList<>();
        assertEquals(1, owners.sweepIf(expiredNether, id -> id == netherPanel, netherExpired));
        assertEquals(1, netherExpired.size());
        assertEquals(netherPanel, netherExpired.get(0).entityId());
        assertTrue(netherExpired.get(0).moved());

        // 孤儿锁清理：全维度都找不到实体且已超时才回收
        assertTrue(owners.tryClaim(999, p1, t0));
        assertFalse(owners.tryClaim(overworldPanel, p2, expiredNether));
        assertEquals(1, owners.purgeMissing(expiredNether + DragOwners.STALE_MS + 1, id -> id == overworldPanel));
        assertEquals(1, owners.size());
    }

    @Test
    void dragOwnersTimeoutLogoutAndCancelReportMovedStateForSettlement() {
        DragOwners owners = new DragOwners();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        long t0 = 10_000L;

        assertTrue(owners.tryClaim(10, p1, t0));
        assertTrue(owners.isActivelyDragged(10, t0 + 500));
        assertFalse(owners.hasMoved(10, p1, t0 + 500));

        owners.markMoved(10, p1, t0 + 200);
        assertTrue(owners.hasMoved(10, p1, t0 + 300));
        List<ReleasedClaim> expired = new ArrayList<>();
        assertEquals(1, owners.sweep(t0 + 200 + DragOwners.STALE_MS + 1, expired));
        assertEquals(1, expired.size());
        assertEquals(10, expired.get(0).entityId());
        assertEquals(p1, expired.get(0).player());
        assertTrue(expired.get(0).moved());
        assertFalse(owners.isActivelyDragged(10, t0 + 200 + DragOwners.STALE_MS + 1));

        assertTrue(owners.tryClaim(20, p1, t0));
        owners.cancel(20);
        assertFalse(owners.isActivelyDragged(20, t0 + 10));
        assertTrue(owners.tryClaim(20, p2, t0 + 10));

        owners.markMoved(20, p2, t0 + 20);
        assertTrue(owners.tryClaim(30, p2, t0 + 20));
        List<ReleasedClaim> loggedOut = new ArrayList<>();
        owners.releasePlayer(p2, loggedOut);
        assertEquals(2, loggedOut.size());
        assertEquals(0, owners.size());
        assertTrue(loggedOut.stream().anyMatch(c -> c.entityId() == 20 && c.moved()));
        assertTrue(loggedOut.stream().anyMatch(c -> c.entityId() == 30 && !c.moved()));
    }
}
