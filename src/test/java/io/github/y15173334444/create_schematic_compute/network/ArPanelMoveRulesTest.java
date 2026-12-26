package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.DragOwners;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Decision;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Phase;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Verdict;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 图面板移动的服务端校验、所有权与逐包裁定（批 2）：无效输入、越权距离、瞬移式发包、远处抢锁、
 * 无起手的流包、失效与换手、边缘回拉。
 * Server-side validation, ownership and per-packet ruling for AR panel moves (batch 2): invalid
 * input, out-of-reach targets, teleport-style packets, a far-away grab, streams without a grab,
 * expiry and handover, and the edge pull-back.
 *
 * <p>场景数值：面板在世界坐标里；宿主中心默认在 (0.5, 64.5, 0.5)（已是世界坐标——Sable 子级宿主的
 * 换算在 {@code SablePacketHelper.hostWorldCenter}，这里只验换算之后的裁定）。</p>
 * <p>Scene values: the panel in world coordinates; the host centre defaults to (0.5, 64.5, 0.5)
 * (already world space — the Sable sub-level conversion lives in
 * {@code SablePacketHelper.hostWorldCenter}; only the post-conversion ruling is exercised here).</p>
 */
class ArPanelMoveRulesTest {

    private static final double[] HOST = {0.5, 64.5, 0.5};
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    private static final int PANEL = 7;
    private static final long STALE = DragOwners.STALE_MS;

    private static Verdict check(double cx, double cy, double cz, double rx, double ry, double rz,
                                 double ex, double ey, double ez, double[] host) {
        return MoveRules.check(cx, cy, cz, rx, ry, rz, ex, ey, ez, host);
    }

    /** 一次裁定的全部输入：阶段、发送者、门禁输入、眼睛、面板当前位置、落点、宿主中心。
     *  Every input of one ruling: phase, sender, gate inputs, eye, panel position, target, host centre. */
    private record Case(Phase phase, UUID sender, boolean member, boolean reachable,
                        double ex, double ey, double ez,
                        double px, double py, double pz,
                        double tx, double ty, double tz, double[] host) {

        Decision rule(DragOwners owners, long nowMs) {
            Verdict target = phase == Phase.BEGIN ? Verdict.OK
                : check(px, py, pz, tx, ty, tz, ex, ey, ez, host);
            return MoveRules.decide(phase, member, reachable,
                MoveRules.distSq(px, py, pz, ex, ey, ez), target, owners, PANEL, sender, nowMs);
        }
    }

    /** 面板在原点、拖动者眼睛在 (0,65,3)、落点为面板右上方一步的默认场景。
     *  The default scene: panel at the origin, the dragger's eye at (0, 65, 3), a small step. */
    private static Case near(Phase phase, UUID sender) {
        return new Case(phase, sender, true, true, 0, 65, 3, 0, 64, 0, 1, 64.5, -0.5, HOST);
    }

    // ── 落点校验 / target validation ──

    @Test
    void normalDragStepIsAccepted() {
        assertEquals(Verdict.OK, check(0, 64, 0, 1, 64.5, -0.5, 0, 65, 3, HOST));
        assertEquals(Verdict.OK, check(0, 64, 0, 0, 64, 0, 0, 65, 3, HOST), "a no-op target is fine");
    }

    @Test
    void invalidCoordinatesAreRejected() {
        double n = Double.NaN, inf = Double.POSITIVE_INFINITY;
        assertEquals(Verdict.BAD_COORDS, check(0, 64, 0, n, 64, 0, 0, 65, 3, HOST), "NaN x");
        assertEquals(Verdict.BAD_COORDS, check(0, 64, 0, 0, inf, 0, 0, 65, 3, HOST), "infinite y");
        assertEquals(Verdict.BAD_COORDS, check(0, 64, 0, 0, 64, -inf, 0, 65, 3, HOST), "-inf z");
        assertEquals(Verdict.BAD_COORDS, check(n, 64, 0, 0, 64, 0, 0, 65, 3, HOST),
            "a non-finite current position");
        assertEquals(Verdict.BAD_COORDS, check(0, 64, 0, 3.0E7, 64, 0, 0, 65, 3, HOST), "beyond the world edge");
        assertEquals(Verdict.BAD_COORDS, check(0, 64, 0, 0, 5000, 0, 0, 65, 3, HOST), "beyond the vertical margin");
    }

    @Test
    void targetMustStayNearTheDraggerInThreeDimensions() {
        double ex = 0, ey = 64, ez = 0;
        assertEquals(Verdict.OK, check(4, 64, 0, 16, 64, 0, ex, ey, ez, HOST), "16 blocks: on the boundary");
        assertEquals(Verdict.TOO_FAR_FROM_PLAYER, check(5, 64, 0, 17, 64, 0, ex, ey, ez, HOST), "17 blocks");
        assertEquals(Verdict.TOO_FAR_FROM_PLAYER, check(0, 64, 0, 0, 64 + 17, 0, ex, ey, ez, HOST),
            "the vertical axis counts");
        assertEquals(Verdict.OK, check(0, 64, 0, 0, 64 + 12, 0, ex, ey, ez, HOST));
    }

    @Test
    void teleportStyleStepsAreRejected() {
        double ex = 6, ey = 64, ez = 0;
        assertEquals(Verdict.OK, check(0, 64, 0, 12, 64, 0, ex, ey, ez, HOST));
        assertEquals(Verdict.TOO_BIG_STEP, check(0, 64, 0, 12.5, 64, 0, ex, ey, ez, HOST));
    }

    @Test
    void targetMustLandBackNearTheHostInWorldCoordinates() {
        double ex = 114, ey = 64, ez = 0;
        assertEquals(Verdict.OK, check(118, 64, 0, 126, 64, 0, ex, ey, ez, HOST));
        assertEquals(Verdict.TOO_FAR_FROM_HOST, check(118, 64, 0, 129.5, 64, 0, ex, ey, ez, HOST),
            "beyond the host's near distance");
        // 宿主世界坐标换算不出来（Sable 子级位姿不可用）：只跳过宿主距离门，其余门照旧
        // The host's world centre is unavailable (a Sable pose missing): only the host-distance
        // gate is skipped; every other gate stays.
        assertEquals(Verdict.OK, check(118, 64, 0, 129.5, 64, 0, ex, ey, ez, null), "no host gate");
        assertEquals(Verdict.TOO_FAR_FROM_PLAYER, check(118, 64, 0, 131, 64, 0, ex, ey, ez, null),
            "the dragger reach still applies");
        assertEquals(Verdict.TOO_BIG_STEP, check(118, 64, 0, 131, 64, 0, 125, ey, ez, null),
            "the step cap still applies");
    }

    @Test
    void worldBoundsAndFiniteness() {
        assertTrue(MoveRules.finite(0, -1, 2.5));
        assertFalse(MoveRules.finite(0, Double.NaN, 2.5));
        assertTrue(MoveRules.inWorld(0, -64, 0));
        assertFalse(MoveRules.inWorld(2.9E7 + 1, 0, 0));
        assertEquals(Double.POSITIVE_INFINITY, MoveRules.distSq(0, 0, 0, Double.NaN, 0, 0),
            "a non-finite component reads as out of range");
    }

    // ── 行为：逐包裁定 / behaviour: the per-packet ruling ──

    @Test
    void aFarawayEditorOfTheSameGraphCannotGrabTheLock() {
        // 远处抢锁：同图编辑者（成员、图可达）站在 40 格外——起手 / 流 / 收口全部丢弃，谁也拿不到锁
        // A far-away grab: an editor of the same graph (member, graph reachable) standing 40
        // blocks off — grab / stream / closing all dropped, nobody gets the lock.
        DragOwners owners = new DragOwners();
        for (Phase phase : Phase.values()) {
            Case far = new Case(phase, B, true, true, 40, 65, 0, 0, 64, 0, 0, 64, 0, HOST);
            Decision d = far.rule(owners, 0);
            assertEquals(phase == Phase.END ? Decision.DROPPED_NOT_HOLDER : Decision.DROPPED_PANEL_TOO_FAR, d,
                phase + " from 40 blocks away");
            assertEquals(0, owners.size(), "no lock acquired by " + phase);
        }
        // 16 格：边界内 / 16 blocks: on the boundary
        assertEquals(Decision.GRABBED, new Case(Phase.BEGIN, B, true, true, 16, 64, 0, 0, 64, 0, 0, 64, 0, HOST)
            .rule(owners, 0));
        // 距离是三维的：竖直方向同样计入 / 3-D: the vertical axis counts too
        assertEquals(Decision.DROPPED_PANEL_TOO_FAR,
            new Case(Phase.BEGIN, A, true, true, 0, 64 + 17, 0, 0, 64, 0, 0, 64, 0, HOST).rule(owners, 0));
    }

    @Test
    void theHolderWhoDriftedAwayIsDroppedAtEveryPhaseAndLosesTheLockOnRelease() {
        // 持有者乘具把自己带出了 16 格：流包丢弃（所有权保留到失效）；收口丢弃且释放，不留锁
        // The holder rides out of the 16-block reach: the stream is dropped (the claim lasts
        // until expiry); the closing is dropped and releases, leaving no lock.
        DragOwners owners = new DragOwners();
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, A).rule(owners, 0));
        Case far = new Case(Phase.MOVE, A, true, true, 30, 64, 0, 0, 64, 0, 1, 64, 0, HOST);
        assertEquals(Decision.DROPPED_PANEL_TOO_FAR, far.rule(owners, 10));
        assertTrue(owners.isOwner(PANEL, A, 10), "the stream drop does not steal the claim");
        Case farEnd = new Case(Phase.END, A, true, true, 30, 64, 0, 0, 64, 0, 1, 64, 0, HOST);
        assertEquals(Decision.DROPPED_PANEL_TOO_FAR, farEnd.rule(owners, 20));
        assertEquals(0, owners.size(), "the closing always releases its sender's own claim");
    }

    @Test
    void aStreamWithoutAGrabNeverClaimsTheLock() {
        // 无合法 BEGIN 的 MOVE：成员、可达、就在面板旁——仍丢弃，且绝不自行抢占空闲锁
        // A MOVE without a legitimate BEGIN: member, reachable, right beside the panel — still
        // dropped, and it never self-claims the free lock.
        DragOwners owners = new DragOwners();
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.MOVE, A).rule(owners, 0));
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.MOVE, A).rule(owners, 100));
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.MOVE, A).rule(owners, 200));
        assertEquals(0, owners.size(), "the free lock stays free");
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.END, A).rule(owners, 250), "END without a grab");
    }

    @Test
    void aRefusedGrabLeavesNothingForLaterStreamsToPickUp() {
        // 被拒后：非成员 / 不可达 / 太远的起手被拒，随后的流包不会把空闲锁抢到手
        // After a refusal: a grab refused for non-membership / unreachability / distance leaves
        // nothing for later streams to pick up.
        DragOwners owners = new DragOwners();
        assertEquals(Decision.DROPPED_NOT_MEMBER,
            new Case(Phase.BEGIN, A, false, true, 0, 65, 3, 0, 64, 0, 0, 64, 0, HOST).rule(owners, 0));
        assertEquals(Decision.DROPPED_NOT_MEMBER,
            new Case(Phase.MOVE, A, false, true, 0, 65, 3, 0, 64, 0, 1, 64, 0, HOST).rule(owners, 10));
        assertEquals(Decision.DROPPED_GRAPH_UNREACHABLE,
            new Case(Phase.BEGIN, A, true, false, 0, 65, 3, 0, 64, 0, 0, 64, 0, HOST).rule(owners, 20));
        assertEquals(Decision.DROPPED_GRAPH_UNREACHABLE,
            new Case(Phase.MOVE, A, true, false, 0, 65, 3, 0, 64, 0, 1, 64, 0, HOST).rule(owners, 30));
        assertEquals(Decision.DROPPED_PANEL_TOO_FAR,
            new Case(Phase.BEGIN, A, true, true, 40, 65, 0, 0, 64, 0, 0, 64, 0, HOST).rule(owners, 40));
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.MOVE, A).rule(owners, 50),
            "the once-refused player's later stream still has no claim");
        assertEquals(0, owners.size());
        // 门禁输入转好之后，必须重新起手才能取得 / once the gate inputs turn valid, a fresh grab is needed
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, A).rule(owners, 60));
        assertEquals(Decision.MOVED, near(Phase.MOVE, A).rule(owners, 70));
    }

    @Test
    void anExpiredClaimIsSweptAndItsHolderIsDropped() {
        // 失效：A 起手后静默超过 1.5s——继续拖与松手都被丢，锁被清扫，别的合法编辑者可以起手
        // Expired: A falls silent for over 1.5 s after the grab — dragging on and releasing are
        // both dropped, the lock is swept, and another legitimate editor can grab.
        DragOwners owners = new DragOwners();
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, A).rule(owners, 0));
        long later = STALE + 400;
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.MOVE, A).rule(owners, later), "dragging on");
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.END, A).rule(owners, later + 50), "releasing");
        assertEquals(0, owners.size(), "the expired lock does not linger");
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, B).rule(owners, later + 100), "B can grab afterwards");
    }

    @Test
    void aTakenOverClaimBelongsToTheNewHolderOnly() {
        // 换手：A 失效后 B 起手接管——A 迟到的流 / 收口一律丢弃，B 的流照常
        // Handover: B grabs after A expired — A's late stream / closing are dropped, B's stream moves.
        DragOwners owners = new DragOwners();
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, A).rule(owners, 0));
        long handover = STALE + 1;
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, B).rule(owners, handover));
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.MOVE, A).rule(owners, handover + 10), "A's late stream");
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.END, A).rule(owners, handover + 20), "A's late closing");
        assertTrue(owners.isOwner(PANEL, B, handover + 20), "A's late closing cannot release B's claim");
        assertEquals(Decision.MOVED, near(Phase.MOVE, B).rule(owners, handover + 30));
        // B 有效持有时，A 再起手也拿不到 / while B holds a live claim, A cannot grab either
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.BEGIN, A).rule(owners, handover + 40));
    }

    @Test
    void theStillRenewalKeepsTheClaimAlivePastTheTimeout() {
        // 按住不动：500ms 一包的续租让所有权跨过 1.5s 失效线，松手照常结清
        // Held still: the 500 ms renewal carries the claim across the 1.5 s timeout and the
        // release settles as usual.
        DragOwners owners = new DragOwners();
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, A).rule(owners, 0));
        for (long t = 500; t <= 3000; t += 500) {
            assertEquals(Decision.MOVED, near(Phase.MOVE, A).rule(owners, t), "renewal at " + t);
        }
        assertEquals(Decision.SETTLED, near(Phase.END, A).rule(owners, 3200));
        assertEquals(0, owners.size());
    }

    @Test
    void anInvalidStreamPacketIsDroppedAndDoesNotRenew() {
        DragOwners owners = new DragOwners();
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, A).rule(owners, 0));
        // 合法持有人的非法落点：丢弃 / an invalid target from the legitimate holder: dropped
        Case bad = new Case(Phase.MOVE, A, true, true, 0, 65, 3, 0, 64, 0, 30, 64, 0, HOST);
        assertEquals(Decision.DROPPED_BAD_TARGET, bad.rule(owners, 100));
        assertTrue(owners.isOwner(PANEL, A, 100), "a bad packet neither steals nor frees the claim");
        // 非法包不续租：静默到失效后，合法流也被丢 / a bad packet renews nothing: once silence
        // passes the timeout even a valid stream is dropped
        assertEquals(Decision.DROPPED_NOT_HOLDER, near(Phase.MOVE, A).rule(owners, 100 + STALE + 1));
    }

    @Test
    void theClosingAlwaysSettlesAndReleases() {
        DragOwners owners = new DragOwners();
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, A).rule(owners, 0));
        assertEquals(Decision.MOVED, near(Phase.MOVE, A).rule(owners, 100));
        assertEquals(Decision.SETTLED, near(Phase.END, A).rule(owners, 200));
        assertEquals(0, owners.size());
        // 收口落点非法：不落位，但所有权照样释放 / an invalid closing target: not applied, the
        // claim released all the same
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, A).rule(owners, 300));
        Case badEnd = new Case(Phase.END, A, true, true, 0, 65, 3, 0, 64, 0, 40, 64, 0, HOST);
        assertEquals(Decision.DROPPED_BAD_TARGET, badEnd.rule(owners, 400));
        assertEquals(0, owners.size());
    }

    @Test
    void staleLocksAreSweptOnEveryPacket() {
        // 避免失效锁常驻：A 在面板 7 上起手后断线；之后任何人的任何包都会把过期条目清掉
        // No lingering stale locks: A grabbed panel 7 and disconnected; anyone's next packet
        // sweeps the expired entry.
        DragOwners owners = new DragOwners();
        assertEquals(Decision.GRABBED, near(Phase.BEGIN, A).rule(owners, 0));
        // B 在另一块面板（8）上起手：处理这一包时顺带清扫面板 7 的过期锁
        // B grabs another panel (8): handling that packet sweeps panel 7's expired lock.
        Decision d = MoveRules.decide(Phase.BEGIN, true, true, 0, Verdict.OK, owners, 8, B, STALE + 1);
        assertEquals(Decision.GRABBED, d);
        assertFalse(owners.isOwner(PANEL, A, STALE + 1), "panel 7's stale lock was swept");
        assertEquals(1, owners.size(), "only B's fresh claim remains");
        assertEquals(0, new DragOwners().sweep(0), "nothing to sweep in a fresh table");
    }

    @Test
    void edgePullBackBringsAnOutwardSummonedPanelHomeInLegalSteps() {
        // 边缘回拉：普通图在 128 格边缘朝外召唤，面板离宿主约 130 格。附近的合法编辑者能把它一步步
        // 拖回宿主近距；不朝宿主的落点、超步幅、远处编辑者照拒——不开放远程编辑。
        // Edge pull-back: a normal graph summoned outward at the 128-block edge leaves the panel
        // about 130 blocks from its host. A nearby legitimate editor drags it back step by step;
        // targets that do not head home, oversized steps and far-away editors are still refused —
        // remote editing stays closed.
        DragOwners owners = new DragOwners();
        double px = 130.5, py = 64, pz = 0.5;            // 面板当前位置（宿主近距之外）
        double ex = 126, ey = 65, ez = 0.5;              // 编辑者眼睛：离面板约 4.6 格，离宿主 125.5 格

        // 起手：当前位置不设宿主门 / the grab: no host gate on the current position
        assertEquals(Decision.GRABBED,
            new Case(Phase.BEGIN, A, true, true, ex, ey, ez, px, py, pz, 0, 0, 0, HOST).rule(owners, 0));

        // 第一步朝宿主：位移 11、落点离宿主 119 / first step toward the host: 11 blocks, 119 from it
        double t1 = 119.5;
        Case home = new Case(Phase.MOVE, A, true, true, ex, ey, ez, px, py, pz, t1, py, pz, HOST);
        assertEquals(Decision.MOVED, home.rule(owners, 100), "a legal step back toward the host");

        // 横着挪、停在宿主近距之外：拒 / sliding sideways and staying outside the host range: refused
        Case sideways = new Case(Phase.MOVE, A, true, true, ex, ey, ez, px, py, pz, 128.6, py, 3.0, HOST);
        assertEquals(Verdict.TOO_FAR_FROM_HOST, check(px, py, pz, 128.6, py, 3.0, ex, ey, ez, HOST));
        assertEquals(Decision.DROPPED_BAD_TARGET, sideways.rule(owners, 200));
        // 朝外推得更远：拒 / pushing farther out: refused
        assertEquals(Decision.DROPPED_BAD_TARGET,
            new Case(Phase.MOVE, A, true, true, ex, ey, ez, px, py, pz, 141, py, pz, HOST).rule(owners, 300));
        // 步幅照旧受限（哪怕方向朝宿主）/ the step cap holds even heading home
        assertEquals(Verdict.TOO_BIG_STEP, check(px, py, pz, 118.0, py, pz, ex, ey, ez, HOST));
        // 远处同图编辑者不能隔空拽 / a far-away editor of the same graph cannot pull it remotely
        assertEquals(Decision.DROPPED_PANEL_TOO_FAR,
            new Case(Phase.MOVE, A, true, true, 60, 65, 0.5, px, py, pz, t1, py, pz, HOST).rule(owners, 400));

        // 一步一步全在合法范围：到宿主近距内后收口 / a legal approach all the way: settle inside range
        Case step2 = new Case(Phase.MOVE, A, true, true, 112, 65, 0.5, t1, py, pz, 108.5, py, pz, HOST);
        assertEquals(Decision.MOVED, step2.rule(owners, 500));
        assertEquals(Decision.SETTLED,
            new Case(Phase.END, A, true, true, 112, 65, 0.5, 108.5, py, pz, 108.5, py, pz, HOST).rule(owners, 600));
        assertEquals(0, owners.size());
    }

    @Test
    void anUnknownHostFrameDegradesToTheReachabilityGateOnly() {
        // Sable 缺席 / 子级位姿不可用：宿主世界坐标换不出来，宿主距离门跳过；会话、可达、
        // 玩家到面板、步幅四道门原样生效。
        // Sable absent / a sub-level pose unavailable: the host's world centre cannot be
        // produced, so the host-distance gate is skipped; session, reach, player-to-panel and
        // the step cap all stay in force.
        DragOwners owners = new DragOwners();
        Case grab = new Case(Phase.BEGIN, A, false, true, 0, 65, 3, 0, 64, 0, 0, 64, 0, null);
        assertEquals(Decision.DROPPED_NOT_MEMBER, grab.rule(owners, 0), "membership still required");
        assertEquals(Decision.DROPPED_GRAPH_UNREACHABLE,
            new Case(Phase.BEGIN, A, true, false, 0, 65, 3, 0, 64, 0, 0, 64, 0, null).rule(owners, 10));
        assertEquals(Decision.DROPPED_PANEL_TOO_FAR,
            new Case(Phase.BEGIN, A, true, true, 40, 65, 0, 0, 64, 0, 0, 64, 0, null).rule(owners, 20));
        assertEquals(Decision.GRABBED,
            new Case(Phase.BEGIN, A, true, true, 0, 65, 3, 0, 64, 0, 0, 64, 0, null).rule(owners, 30));
        assertEquals(Decision.DROPPED_BAD_TARGET,
            new Case(Phase.MOVE, A, true, true, 0, 65, 3, 0, 64, 0, 13, 64, 0, null).rule(owners, 40),
            "the step cap still applies without a host frame");
        assertEquals(Decision.MOVED,
            new Case(Phase.MOVE, A, true, true, 0, 65, 3, 0, 64, 0, 1, 64, 0, null).rule(owners, 50));
    }

    // ── 所有权表 / the ownership table ──

    @Test
    void oneDraggerPerPanelWhileTheStreamIsAlive() {
        DragOwners owners = new DragOwners();
        assertTrue(owners.tryClaim(PANEL, A, 1000), "the first claim wins");
        assertTrue(owners.isOwner(PANEL, A, 1000));
        assertFalse(owners.tryClaim(PANEL, B, 1050), "a second player cannot take a live claim");
        assertFalse(owners.isOwner(PANEL, B, 1050));
        assertTrue(owners.tryClaim(PANEL, A, 1050), "the holder renews at will");
        owners.touch(PANEL, A, 1100);
        assertTrue(owners.isOwner(PANEL, A, 1100 + STALE));
        assertFalse(owners.isOwner(PANEL, A, 1101 + STALE), "silence expires the claim");
    }

    @Test
    void releaseOnlyCountsForTheHolder() {
        DragOwners owners = new DragOwners();
        assertTrue(owners.tryClaim(PANEL, A, 0));
        // 非持有者的 END 不能替别人收口 / a non-holder's END cannot close someone else's drag
        owners.release(PANEL, B);
        assertEquals(1, owners.size());
        assertTrue(owners.isOwner(PANEL, A, 10));
        owners.release(PANEL, A);
        assertEquals(0, owners.size());
        assertFalse(owners.isOwner(PANEL, A, 10));
    }

    @Test
    void touchAndClear() {
        DragOwners owners = new DragOwners();
        // 非持有者的 touch 不建所有权 / a non-holder's touch never creates a claim
        owners.touch(9, A, 0);
        assertEquals(0, owners.size());
        assertTrue(owners.tryClaim(9, A, 0));
        owners.clear();
        assertEquals(0, owners.size());
        assertFalse(owners.isOwner(9, A, 1));
    }
}
