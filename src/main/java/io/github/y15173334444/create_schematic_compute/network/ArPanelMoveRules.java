package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.LocalAnchor;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.WorldPose;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * AR 图面板移动的服务端校验规则、拖动所有权与逐包裁定（无 MC 依赖，可无头测试）。
 * Server-side validation rules, drag ownership and the per-packet ruling for AR panel moves
 * (no MC dependencies; headless-testable).
 *
 * <p>面板位置<b>服务端权威</b>：客户端发来的落点只是请求。每一包（起手 / 流 / 收口）都先过同一道
 * 门——发送者是<b>这块面板的操作者</b>且在图编辑会话中、图可达、<b>玩家眼睛到面板当前位置的三维距离不超过
 * {@link MoveRules#MAX_REACH}</b>（远处的同图编辑者不能抢锁）。落点再过 {@link MoveRules#check}：
 * 有限坐标与世界边界、在拖动者近旁、单包位移不超限。普通全屏编辑者没有面板拖动权。</p>
 * <p><b>所有权</b>（{@link DragOwners}）：只有成功的起手才能取得，流包只许<b>当前合法持有人</b>续租
 * （含按住不动时的 500ms 续租）——没有起手、被拒过、已失效或已被接管的流包一律丢弃，绝不自行抢占
 * 空闲锁。收口包总是释放自己的所有权；失效的所有权每包处理时清扫，不常驻。</p>
 * <p>The panel position is <b>server-authoritative</b>: a client's target is only a request. Every
 * packet (grab / stream / closing) checks that the sender operates <b>this panel</b> and
 * is in its graph session, the graph is reachable, and the <b>3-D distance from the player's eye
 * to the panel's current position is at most {@link MoveRules#MAX_REACH}</b> (a far-away editor of
 * the same graph cannot grab the lock). The target then passes {@link MoveRules#check}: finite
 * coordinates inside the world bounds, near the dragger and a limited step. Ordinary
 * fullscreen editors cannot move panels.</p>
 * <p><b>Ownership</b> ({@link DragOwners}): only a successful grab acquires it, and stream packets
 * renew only for the <b>current legitimate holder</b> (the 500 ms still-renewal included) — a
 * stream without a grab, after a refusal, after expiry or after a takeover is dropped and never
 * self-claims a free lock. A closing packet always releases its sender's own claim; expired claims
 * are swept on every packet and never linger.</p>
 */
public final class ArPanelMoveRules {

    private ArPanelMoveRules() {}

    /** 服务端抓取快照。复制四元数，避免跟随后改写原朝向。 / Server grab snapshot with independent quaternions. */
    record DragPose(WorldPose world, @Nullable LocalAnchor anchor) {
        DragPose {
            world = world.canonical();
            if (anchor != null) anchor = anchor.canonical();
        }

        /**
         * 原结构仍在时回到其当前位姿，无法解析时回退起手世界位。取消只恢复服务端记录，
         * 不受单包位移和目标距离限制，仍须满足世界边界、区块与碰撞校验。
         * Follow the original structure if available, otherwise use the saved world pose. Only a
         * server snapshot may bypass step and target reach limits. World and collision checks still apply.
         */
        @Nullable DragPose restore(Function<LocalAnchor, Optional<WorldPose>> resolve, Predicate<WorldPose> legal) {
            var attached = anchor == null ? Optional.<WorldPose>empty() : resolve.apply(anchor);
            WorldPose target = attached.orElse(world);
            if (!target.isValid() || !MoveRules.inWorld(target.x(), target.y(), target.z())
                    || !legal.test(target)) return null;
            return new DragPose(target, attached.isPresent() ? anchor : null);
        }
    }

    /** 落点校验与逐包裁定。 / Target validation and the per-packet ruling. */
    public static final class MoveRules {
        private MoveRules() {}

        /** 玩家眼睛到面板（当前位置与落点皆是）的最大三维距离（方块）：面板只在拖动者近旁挪动。
         *  Max 3-D distance from the player's eye to the panel (current position and target
         *  alike): the panel only moves within its dragger's neighbourhood. */
        public static final double MAX_REACH = 16.0;
        /** 单包位移上限（方块）：100ms 一包的合法拖动远小于此，挡住瞬移式发包。
         *  Max movement per packet (blocks): a legitimate 100 ms stream moves far less, so
         *  teleport-style packets stop here. */
        public static final double MAX_STEP = 12.0;
        /** 落点到宿主（世界坐标中心）的最大三维距离（方块）：与召唤 / 编辑 op 的可达门同量级——
         *  已绑定本人的面板会话另走玩家到面板的距离门。
         *  Max 3-D target distance to the host for ordinary edits. Bound panel sessions instead
         *  use player-to-panel reach. */
        public static final double MAX_HOST_DIST = 128.0;
        /** 世界水平边界与竖直余量（与原版世界边界同量级）。
         *  Horizontal world edge and vertical margin (the vanilla world-border order of magnitude). */
        public static final double WORLD_EDGE = 2.9E7;
        public static final double Y_LIMIT = 4096.0;

        /** 包的阶段。 / The packet phase. */
        public enum Phase {
            /** 起手：申请所有权，不落位。 / Grab: claims ownership, moves nothing. */
            BEGIN,
            /** 拖动中的流包。 / A mid-drag stream packet. */
            MOVE,
            /** 收口：最终落点 + 释放。 / Closing: final target + release. */
            END
        }

        /** 落点校验结论。 / The target verdict. */
        public enum Verdict {
            /** 通过。 / Accepted. */
            OK,
            /** 非有限或越出世界边界。 / Not finite or outside the world bounds. */
            BAD_COORDS,
            /** 落点离拖动者太远。 / The target is too far from the dragger. */
            TOO_FAR_FROM_PLAYER,
            /** 落点离宿主（世界坐标）太远。 / The target is too far from the host (world space). */
            TOO_FAR_FROM_HOST,
            /** 单包位移超限。 / The per-packet step exceeds the cap. */
            TOO_BIG_STEP
        }

        /** 逐包裁定结论。 / The per-packet ruling. */
        public enum Decision {
            /** 起手成功：取得（或续上）所有权。 / Grab succeeded: the claim is acquired (or renewed). */
            GRABBED,
            /** 流包通过：落位。 / Stream packet passed: apply the target. */
            MOVED,
            /** 收口通过：落位并已释放所有权。 / Closing passed: apply the target; the claim is released. */
            SETTLED,
            /** 不是本图编辑会话成员。 / Not a member of this graph's edit session. */
            DROPPED_NOT_MEMBER,
            /** 图不可达。 / The graph is out of reach. */
            DROPPED_GRAPH_UNREACHABLE,
            /** 玩家离面板当前位置太远（三维）。 / The player is too far (3-D) from the panel's current position. */
            DROPPED_PANEL_TOO_FAR,
            /** 不是当前合法持有人（无起手 / 被拒过 / 已失效 / 已被接管）。 / Not the current legitimate
             *  holder (no grab / refused before / expired / taken over). */
            DROPPED_NOT_HOLDER,
            /** 落点非法。 / The target is invalid. */
            DROPPED_BAD_TARGET
        }

        /** 三个分量都有限。 / All three components are finite. */
        public static boolean finite(double x, double y, double z) {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
        }

        /** 有限且在世界边界内。 / Finite and inside the world bounds. */
        public static boolean inWorld(double x, double y, double z) {
            return finite(x, y, z)
                && Math.abs(x) <= WORLD_EDGE && Math.abs(z) <= WORLD_EDGE && Math.abs(y) <= Y_LIMIT;
        }

        /** 三维距离平方（任一分量非有限 → +∞，即「不在范围内」）。
         *  Squared 3-D distance (a non-finite component → +∞, i.e. "out of range"). */
        public static double distSq(double ax, double ay, double az, double bx, double by, double bz) {
            double dx = ax - bx, dy = ay - by, dz = az - bz;
            double d = dx * dx + dy * dy + dz * dz;
            return Double.isFinite(d) ? d : Double.POSITIVE_INFINITY;
        }

        /** 玩家眼睛到某点在拖动者近旁内。 / Whether a point is within the dragger's reach from the eye. */
        public static boolean withinPlayerReach(double eyeX, double eyeY, double eyeZ,
                                                double px, double py, double pz) {
            return distSq(px, py, pz, eyeX, eyeY, eyeZ) <= MAX_REACH * MAX_REACH;
        }

        /**
         * 落点校验。普通编辑只检查落点到宿主的距离，面板会话免除此项。
         * Validate targets. The host-distance gate applies only to an ordinary editor's target.
         *
         * @param curX,curY,curZ 面板当前的服务端位置 / the panel's current server position
         * @param reqX,reqY,reqZ 请求落点 / the requested target
         * @param eyeX,eyeY,eyeZ 拖动者眼睛位置 / the dragger's eye position
         * @param host            宿主的世界坐标中心 {x, y, z}；null = 本面板会话或不可换算，跳过宿主距离门
         *                        / the host's world-space centre; null = bound session or unavailable, skip the
         *                        host-distance gate
         * @return 第一个不通过的结论；全过为 {@link Verdict#OK} / the first failing verdict, else OK
         */
        public static Verdict check(double curX, double curY, double curZ,
                                    double reqX, double reqY, double reqZ,
                                    double eyeX, double eyeY, double eyeZ,
                                    double[] host) {
            if (!inWorld(reqX, reqY, reqZ) || !finite(curX, curY, curZ)) {
                return Verdict.BAD_COORDS;
            }
            if (!withinPlayerReach(eyeX, eyeY, eyeZ, reqX, reqY, reqZ)) {
                return Verdict.TOO_FAR_FROM_PLAYER;
            }
            if (host != null
                && distSq(reqX, reqY, reqZ, host[0], host[1], host[2]) > MAX_HOST_DIST * MAX_HOST_DIST) {
                return Verdict.TOO_FAR_FROM_HOST;
            }
            if (distSq(reqX, reqY, reqZ, curX, curY, curZ) > MAX_STEP * MAX_STEP) {
                return Verdict.TOO_BIG_STEP;
            }
            return Verdict.OK;
        }

        /**
         * 逐包裁定（纯逻辑）。
         * The per-packet ruling (pure logic).
         *
         * @param phase          阶段 / the phase
         * @param sessionMember  发送者是本图编辑会话成员 / the sender belongs to this graph's session
         * @param graphReachable 图可达（Sable 感知的可达性校验）/ the graph is reachable (Sable-aware check)
         * @param eyeToPanelSq   玩家眼睛到面板当前位置的三维距离平方 / squared 3-D distance eye → panel
         * @param target         落点校验结论（起手包传 {@link Verdict#OK}）/ the target verdict
         *                       ({@link Verdict#OK} for a grab)
         * @param entityId       面板实体 id / the panel entity id
         * @param sender         发送者 / the sender
         * @param nowMs          当前时刻（毫秒）/ now in ms
         * @return 裁定结论 / the ruling
         */
        public static Decision decide(Phase phase, boolean sessionMember, boolean graphReachable,
                                      double eyeToPanelSq, Verdict target,
                                      DragOwners owners, int entityId, UUID sender, long nowMs) {
            return decide(phase, sessionMember, graphReachable, eyeToPanelSq, target,
                owners, entityId, sender, nowMs, null);
        }

        static Decision decide(Phase phase, boolean sessionMember, boolean graphReachable,
                               double eyeToPanelSq, Verdict target, DragOwners owners,
                               int entityId, UUID sender, long nowMs, @Nullable DragPose start) {
            owners.sweep(nowMs);
            if (phase == Phase.END) {
                // 收口：持有者的所有权先释放——后面的门不过也不留锁；非持有者无事可释。
                // Closing: the holder's claim is released first — no lock lingers even when a
                // later gate fails; a non-holder has nothing to release.
                boolean holder = owners.isOwner(entityId, sender, nowMs);
                owners.release(entityId, sender);
                if (!holder) return Decision.DROPPED_NOT_HOLDER;
            }
            if (!sessionMember) return Decision.DROPPED_NOT_MEMBER;
            if (!graphReachable) return Decision.DROPPED_GRAPH_UNREACHABLE;
            // 每个阶段都查：玩家眼睛到面板当前位置的三维距离
            // Checked at every phase: the 3-D distance from the player's eye to the panel.
            if (!(eyeToPanelSq <= MAX_REACH * MAX_REACH)) return Decision.DROPPED_PANEL_TOO_FAR;
            switch (phase) {
                case BEGIN:
                    // 只有起手能取得所有权 / only a grab can acquire the claim
                    return owners.tryClaim(entityId, sender, nowMs, start)
                        ? Decision.GRABBED : Decision.DROPPED_NOT_HOLDER;
                case MOVE:
                    // 只许当前合法持有人续租；无起手 / 被拒过 / 已失效 / 已被接管 → 丢弃，不抢占
                    // Only the current legitimate holder renews; no grab / refused before /
                    // expired / taken over → dropped, never self-claimed.
                    if (!owners.isOwner(entityId, sender, nowMs)) return Decision.DROPPED_NOT_HOLDER;
                    if (target != Verdict.OK) return Decision.DROPPED_BAD_TARGET;
                    owners.touch(entityId, sender, nowMs);
                    return Decision.MOVED;
                case END:
                    return target == Verdict.OK ? Decision.SETTLED : Decision.DROPPED_BAD_TARGET;
                default:
                    return Decision.DROPPED_NOT_HOLDER;
            }
        }
    }

    /** 每面板一位拖动者。 / One dragger per panel. */
    public static final class DragOwners {
        /** 拖动所有权失效率：合法流 100ms 一包、续租 500ms 一包；静默超过此时长即失效。
         *  Drag-claim timeout: a legitimate stream packets every 100 ms and renews every 500 ms;
         *  silence past this expires the claim. */
        public static final long STALE_MS = 1500;

        /** 起手快照与锁一同失效。 / The grab snapshot expires with its claim. */
        public record Claim(UUID player, long lastMs, boolean moved, @Nullable DragPose start) {}

        /** 超时或登出清扫出的一条拖动收口记录。 / One drag-claim record swept by timeout or logout. */
        public record ReleasedClaim(int entityId, UUID player, boolean moved) {}

        private final Map<Integer, Claim> owners = new java.util.HashMap<>();
        /** 维度限定清扫作用域（null = 全局清扫，兼容无头单测；服务端单包处理时限定在当前维度，
         *  防止 decide/isOwner 静默删掉其他维度面板的过期锁而漏掉重判）。
         *  Optional per-level sweep scope (null = sweep all for unit tests; scoped to the active
         *  ServerLevel during packet handling so another level's expired locks are never silently
         *  dropped without settling). */
        private java.util.function.IntPredicate sweepScope;

        private boolean inSweepScope(int entityId) {
            var scope = sweepScope;
            return scope == null || scope.test(entityId);
        }

        /** 在给定维度清扫作用域内执行一次裁定（仅清扫属于本维度的过期锁，绝不跨维度静默删除）。
         *  Run a decision under a level-scoped sweep filter so other levels' expired locks stay
         *  intact until their own level settles them. */
        public <T> T runWithSweepScope(java.util.function.IntPredicate scope,
                                       java.util.function.Supplier<T> action) {
            var prev = this.sweepScope;
            this.sweepScope = scope;
            try {
                return action.get();
            } finally {
                this.sweepScope = prev;
            }
        }

        /** 是否为该面板当前有效的拖动者（仅在清扫作用域内顺手清掉刚好失效的那条）。
         *  Whether the player holds a live claim on the panel (drops it on expiry only within scope). */
        public boolean isOwner(int entityId, UUID player, long nowMs) {
            Claim c = owners.get(entityId);
            if (c == null) return false;
            if (nowMs - c.lastMs() > STALE_MS) {
                if (inSweepScope(entityId)) owners.remove(entityId);
                return false;
            }
            return c.player().equals(player);
        }

        /** 该面板当前是否处于有效拖动期（批 3：拖动中服务端暂停旧 Sable 锚跟随；不跨维度静默删锁）。
         *  Whether the panel is currently under an active drag (never silently deletes out-of-scope locks). */
        public boolean isActivelyDragged(int entityId, long nowMs) {
            Claim c = owners.get(entityId);
            if (c == null) return false;
            if (nowMs - c.lastMs() > STALE_MS) {
                if (inSweepScope(entityId)) owners.remove(entityId);
                return false;
            }
            return true;
        }

        /** 当前有效持有人是否已应用过至少一个合法移动（供被拒 END 收口重判读取）。
         *  Whether the current live holder has applied at least one legal move (for refused-END settle). */
        public boolean hasMoved(int entityId, UUID player, long nowMs) {
            Claim c = owners.get(entityId);
            if (c == null || nowMs - c.lastMs() > STALE_MS) return false;
            return c.player().equals(player) && c.moved();
        }

        /**
         * 申请所有权：无人持有或持有者已失效即成功（自己续期恒成功）；他人有效持有时失败。
         * Claim the drag: succeeds when nobody holds a live claim (renewing one's own always
         * does); fails while another player holds a live claim.
         */
        public boolean tryClaim(int entityId, UUID player, long nowMs) {
            return tryClaim(entityId, player, nowMs, null);
        }

        private boolean tryClaim(int entityId, UUID player, long nowMs, @Nullable DragPose start) {
            // 重复 BEGIN 只能续租，不能覆盖原始位姿或已移动标志。
            // A duplicate BEGIN only renews the claim, preserving the original pose and moved flag.
            if (isOwner(entityId, player, nowMs)) {
                touch(entityId, player, nowMs);
                return true;
            }
            if (owners.containsKey(entityId)) return false;
            owners.put(entityId, new Claim(player, nowMs, false, start));
            return true;
        }

        @Nullable Claim liveClaim(int entityId, UUID player, long nowMs) {
            return isOwner(entityId, player, nowMs) ? owners.get(entityId) : null;
        }

        /** 持有者发来一包有效流：续期（保留已移动标记）。 / The holder sent a valid stream packet: renew. */
        public void touch(int entityId, UUID player, long nowMs) {
            Claim c = owners.get(entityId);
            if (c != null && c.player().equals(player) && nowMs - c.lastMs() <= STALE_MS) {
                owners.put(entityId, new Claim(player, nowMs, c.moved(), c.start()));
            }
        }

        /** 持有者应用了一个合法落位：续期并置已移动标记（批 3 释放 / 超时须重判锚点）。
         *  Record a legal move applied for the holder (triggers anchor re-evaluation on settle). */
        public void markMoved(int entityId, UUID player, long nowMs) {
            Claim c = owners.get(entityId);
            if (c != null && c.player().equals(player) && nowMs - c.lastMs() <= STALE_MS) {
                owners.put(entityId, new Claim(player, nowMs, true, c.start()));
            }
        }

        /**
         * 释放（仅持有者本人生效），返回释放前是否已发生过合法移动。
         * Release (only the holder's own release counts); returns whether a legal move had landed.
         */
        public boolean releaseReturningMoved(int entityId, UUID player) {
            Claim c = owners.get(entityId);
            if (c != null && c.player().equals(player)) {
                owners.remove(entityId);
                return c.moved();
            }
            return false;
        }

        /** 释放（仅持有者本人生效）。 / Release (only the holder's own release counts). */
        public void release(int entityId, UUID player) {
            Claim c = owners.get(entityId);
            if (c != null && c.player().equals(player)) owners.remove(entityId);
        }

        /** 强制撤销某面板的拖动所有权（批 3 重召唤并发保护：旧拖动者后续流包一律被拒）。
         *  Force-cancel any drag claim on this panel (batch-3 re-summon concurrency guard). */
        public void cancel(int entityId) {
            owners.remove(entityId);
        }

        /**
         * 玩家登出时释放该玩家持有的全部面板锁，并把收口记录写入 {@code out}。
         * Release every claim held by a logging-out player, recording each into {@code out}.
         */
        public void releasePlayer(UUID player, java.util.List<ReleasedClaim> out) {
            if (player == null) return;
            Iterator<Map.Entry<Integer, Claim>> it = owners.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, Claim> e = it.next();
                if (e.getValue().player().equals(player)) {
                    if (out != null) out.add(new ReleasedClaim(e.getKey(), player, e.getValue().moved()));
                    it.remove();
                }
            }
        }

        /**
         * 清扫失效的所有权并将超时记录写入 {@code out}（可为 null）：断线 / 卡死的拖动者留下的锁
         * 不常驻，面板随后按当前落点重判锚点或恢复旧锚。
         * Sweep expired claims and optionally collect them into {@code out}.
         *
         * @return 本次清掉的条数 / how many entries were swept
         */
        public int sweep(long nowMs) {
            return sweep(nowMs, null);
        }

        /** 带收口收集的过期清扫。 / Sweep expired claims with optional settlement collection. */
        public int sweep(long nowMs, @org.jetbrains.annotations.Nullable java.util.List<ReleasedClaim> out) {
            return sweepIf(nowMs, this::inSweepScope, out);
        }

        /**
         * 按谓词限定范围清扫过期所有权：每个维度只清扫属于自己的面板，绝不抢先删掉其他维度的锁。
         * Sweep expired claims matching {@code belongsToLevel} only, so one level never strips
         * another level's expired claims before that level can settle its panels.
         */
        public int sweepIf(long nowMs, java.util.function.IntPredicate belongsToLevel,
                           @org.jetbrains.annotations.Nullable java.util.List<ReleasedClaim> out) {
            int swept = 0;
            Iterator<Map.Entry<Integer, Claim>> it = owners.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, Claim> e = it.next();
                if (nowMs - e.getValue().lastMs() > STALE_MS && belongsToLevel.test(e.getKey())) {
                    if (out != null) {
                        out.add(new ReleasedClaim(e.getKey(), e.getValue().player(), e.getValue().moved()));
                    }
                    it.remove();
                    swept++;
                }
            }
            return swept;
        }

        /**
         * 清扫在所有已加载维度都已不存在的超时孤儿锁（全维度 tick 结束后兜底防泄漏）。
         * Purge expired orphan claims whose panel entity no longer exists in any loaded level.
         */
        public int purgeMissing(long nowMs, java.util.function.IntPredicate existsInAnyLevel) {
            return sweepIf(nowMs, id -> !existsInAnyLevel.test(id), null);
        }

        /** 当前占用数（测试观测面）。 / Live claim count (test observation). */
        public int size() { return owners.size(); }

        /** 清空（服务端停机）。 / Clear all (server stopping). */
        public void clear() { owners.clear(); }
    }
}
