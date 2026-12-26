package io.github.y15173334444.create_schematic_compute.compat;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.storage.holding.SubLevelHoldingChunkMap;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.CandidateHit;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.LocalAnchor;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.WorldPose;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * AR 图面板的 Sable 1.2.2 / companion 1.6.0 编译期直连桥（{@code ModList} 隔离 + 内部类延迟加载 +
 * {@code Throwable} 回落）。
 * Compile-time direct Sable 1.2.2 / companion 1.6.0 bridge for AR graph panels
 * ({@code ModList}-isolated + nested holder for lazy class loading + {@code Throwable} fallback).
 *
 * <p><b>防类加载与专用服务器安全</b>：外层类不引用任何 {@code dev.ryanhcode.*} 类型，所有 Sable
 * 交互收敛在私有静态内部类 {@link SableImpl} 中，仅在 {@code ModList.get().isLoaded("sable")}
 * 通过后才加载；容器访问只解析 {@code SubLevelContainer.getContainer(Level)} 重载，绝不触碰
 * {@code ClientLevel} 重载（同 {@link SableAccess} 纪律）。</p>
 *
 * <p><b>世界坐标 vs 绘图网格</b>：世界落点绝不传给 {@code Sable.HELPER.getContaining*}（它只查
 * plotyard 绘图网格）；改用小世界包围盒调 {@code Sable.HELPER.getAllIntersecting} 初筛，再经
 * {@code Pose3dc.transformPositionInverse} 逆变换到局部空间后共用
 * {@link ArPanelSableMath#containsInclusiveBounds}（带 {@value ArPanelSableMath#BOUND_EPS} 极小
 * 容差的局部三轴 {@code [min, max + 1]} 闭区间，允许舱内空气、吸收缩放表面浮点误差、排除旋转
 * OBB 角落误判）。每 tick / 每帧跟随只走 {@code container.getSubLevel(UUID)} O(1) 查表，绝不
 * 遍历全场子级；客户端只读 {@code lastPose()} 与 {@code logicalPose()} 插值，绝不调用
 * {@code renderPose} 或改写借用的位姿对象。</p>
 */
public final class ArPanelSableBridge {

    /** 独立 logger：不引用根包 @Mod 类，headless/JUnit 类初始化安全。
     *  Standalone logger (no root @Mod reference; safe for headless class init). */
    private static final Logger LOGGER = LoggerFactory.getLogger(ArPanelSableBridge.class);

    /** Sable 异常节流日志间隔（毫秒）/ throttle window for Sable fallback warnings (ms). */
    private static final long WARN_INTERVAL_MS = 30_000L;
    private static volatile long lastWarnMs;

    /** 服务端移除回调注入点（由 ArPanelEntity 静态块注册，避免 compat → entity 反向强耦合）。
     *  Server removal sink injected by entity wiring (keeps compat decoupled from entity). */
    private static volatile BiConsumer<UUID, Boolean> removalSink;

    /** 服务端 UUID 查表结果。 / Server-side O(1) UUID lookup status. */
    public enum LookupStatus {
        SABLE_ABSENT,
        PRESENT,
        IN_HOLDING,
        MISSING
    }

    private ArPanelSableBridge() {}

    /** 注入子级移除回调：{@code (subLevelUuid, realRemoval)}。 / Install the removal callback. */
    public static void setRemovalSink(BiConsumer<UUID, Boolean> sink) {
        removalSink = sink;
    }

    /** 停服清空已登记容器集合（无 Sable 时不触碰内部类）。 / Clear observed containers on server stop. */
    public static void clearServerState() {
        if (!sableLoaded()) return;
        try {
            SableImpl.clearObserved();
        } catch (Throwable t) {
            warnThrottled("clearServerState", t);
        }
    }

    private static boolean sableLoaded() {
        var ml = net.neoforged.fml.ModList.get();
        return ml != null && ml.isLoaded("sable");
    }

    /**
     * 幂等为本服务端世界的 {@code SubLevelContainer} 挂载 {@code SubLevelObserver}，
     * 区分 {@code REMOVED}（真实销毁）与 {@code UNLOADED}（暂时卸载）。
     * Idempotently attach a {@code SubLevelObserver} to the server level's container.
     */
    public static void ensureObserverRegistered(ServerLevel sw) {
        if (sw == null || sw.isClientSide() || !sableLoaded()) return;
        try {
            SableImpl.ensureObserver(sw);
        } catch (Throwable t) {
            warnThrottled("ensureObserverRegistered", t);
        }
    }

    /**
     * 以面板中心世界落点识别所属 Sable 结构（用于召唤、重召唤与合法拖放释放重判）。
     * Identify the Sable sub-level containing the panel centre's world drop point.
     */
    public static Optional<LocalAnchor> anchorAtWorldPoint(Level level, WorldPose worldPose) {
        if (level == null || level.isClientSide() || worldPose == null || !worldPose.isValid()) {
            return Optional.empty();
        }
        if (!sableLoaded()) return Optional.empty();
        try {
            return SableImpl.anchorAtWorldPoint(level, worldPose);
        } catch (Throwable t) {
            warnThrottled("anchorAtWorldPoint", t);
            return Optional.empty();
        }
    }

    /**
     * 服务端按 UUID O(1) 查表读取结构 {@code logicalPose()} 并换算面板当前世界位姿。
     * Server O(1) UUID lookup + {@code logicalPose()} transform into world space.
     */
    public static Optional<WorldPose> resolveLogicalWorldPose(Level level, LocalAnchor anchor) {
        if (level == null || anchor == null || !anchor.isValid()) return Optional.empty();
        if (!sableLoaded()) return Optional.empty();
        try {
            return SableImpl.resolveLogicalWorldPose(level, anchor);
        } catch (Throwable t) {
            warnThrottled("resolveLogicalWorldPose", t);
            return Optional.empty();
        }
    }

    /**
     * 客户端按 UUID O(1) 查表，用 {@code partialTick} 对 {@code sub.lastPose() → sub.logicalPose()}
     * 的 position / rotationPoint / scale 做线性 {@code lerp}、对 orientation 做球面 {@code slerp}，
     * 再经 Sable 位姿库变换局部锚点到世界空间（绝不调用 {@code renderPose}，绝不改写借用的位姿）。
     * Client O(1) UUID lookup: interpolates {@code sub.lastPose() → sub.logicalPose()} by
     * {@code partialTick} (position / rotationPoint / scale linear {@code lerp}, orientation
     * spherical {@code slerp}) into a fresh temporary pose and transforms the local anchor into
     * world space (never calls {@code renderPose}, never mutates borrowed poses).
     */
    public static Optional<WorldPose> resolveInterpolatedLogicalWorldPose(
            Level level, LocalAnchor anchor, float partialTick) {
        if (level == null || anchor == null || !anchor.isValid() || !Float.isFinite(partialTick)) {
            return Optional.empty();
        }
        if (!sableLoaded()) return Optional.empty();
        try {
            return SableImpl.resolveInterpolatedLogicalWorldPose(level, anchor, partialTick);
        } catch (Throwable t) {
            warnThrottled("resolveInterpolatedLogicalWorldPose", t);
            return Optional.empty();
        }
    }

    /**
     * 服务端 O(1) 查询某 UUID 结构的在场状态（区分活跃、holding 休眠与缺席，不扫全场）。
     * Server O(1) probe of a sub-level UUID's status (live vs holding vs missing, no full scan).
     */
    public static LookupStatus probeSubLevelStatus(ServerLevel sw, UUID subLevelUuid) {
        if (sw == null || sw.isClientSide() || subLevelUuid == null) return LookupStatus.MISSING;
        if (!sableLoaded()) return LookupStatus.SABLE_ABSENT;
        try {
            return SableImpl.probeSubLevelStatus(sw, subLevelUuid);
        } catch (Throwable t) {
            warnThrottled("probeSubLevelStatus", t);
            return LookupStatus.MISSING;
        }
    }

    private static void warnThrottled(String op, Throwable t) {
        long now = System.currentTimeMillis();
        if (now - lastWarnMs >= WARN_INTERVAL_MS) {
            lastWarnMs = now;
            LOGGER.warn("ArPanelSableBridge.{} failed (falling back): {}", op, t.toString());
        }
    }

    /**
     * 延迟加载的 Sable 1.2.2 直连实现：仅在 {@code ModList.isLoaded("sable")} 为真后由 JVM 载入，
     * 保证无 Sable 环境下外层 {@link ArPanelSableBridge} 加载与初始化绝不触碰任何 Sable 类。
     * Lazily loaded Sable 1.2.2 implementation: never loaded unless Sable is present.
     */
    private static final class SableImpl {
        /** 世界落点初筛小包围盒半宽（方块）：仅覆盖数值边界误差，避免大盒扫入无关结构。
         *  Half-extent of the coarse world query AABB (blocks). */
        private static final double QUERY_HALF_EXTENT = 0.05;

        private static final Set<SubLevelContainer> OBSERVED_CONTAINERS =
            Collections.newSetFromMap(new java.util.WeakHashMap<>());

        static void clearObserved() {
            synchronized (OBSERVED_CONTAINERS) {
                OBSERVED_CONTAINERS.clear();
            }
        }

        static void ensureObserver(ServerLevel sw) {
            SubLevelContainer container = SubLevelContainer.getContainer(sw);
            if (container == null) return;
            synchronized (OBSERVED_CONTAINERS) {
                if (!OBSERVED_CONTAINERS.add(container)) return;
            }
            container.addObserver(new SubLevelObserver() {
                @Override
                public void onSubLevelRemoved(SubLevel subLevel, SubLevelRemovalReason reason) {
                    if (subLevel == null || reason == null) return;
                    UUID uid = subLevel.getUniqueId();
                    BiConsumer<UUID, Boolean> sink = removalSink;
                    if (uid != null && sink != null) {
                        sink.accept(uid, reason == SubLevelRemovalReason.REMOVED);
                    }
                }
            });
        }

        static Optional<LocalAnchor> anchorAtWorldPoint(Level level, WorldPose worldPose) {
            double x = worldPose.x(), y = worldPose.y(), z = worldPose.z();
            BoundingBox3d queryBox = new BoundingBox3d(
                x - QUERY_HALF_EXTENT, y - QUERY_HALF_EXTENT, z - QUERY_HALF_EXTENT,
                x + QUERY_HALF_EXTENT, y + QUERY_HALF_EXTENT, z + QUERY_HALF_EXTENT);
            // 使用世界小包围盒经 getAllIntersecting 初筛（绝不对世界点误用 getContaining*）
            // Coarse filter via getAllIntersecting with a small world AABB (never getContaining*).
            Iterable<SubLevel> candidates = Sable.HELPER.getAllIntersecting(level, queryBox);
            if (candidates == null) return Optional.empty();

            List<CandidateHit> hits = new ArrayList<>(2);
            Vector3d worldVec = new Vector3d(x, y, z);
            Vector3d localVec = new Vector3d();
            for (SubLevel sub : candidates) {
                if (sub == null || sub.isRemoved()) continue;
                UUID uid = sub.getUniqueId();
                if (uid == null) continue;
                LevelPlot plot = sub.getPlot();
                if (plot == null) continue;
                BoundingBox3ic bounds = plot.getBoundingBox();
                if (bounds == null || bounds.equals(BoundingBox3i.EMPTY)) continue;
                Pose3dc pose = completedPose(sub.logicalPose());
                if (pose == null) continue;
                // 使用 Sable 位姿库逆变换（含旋转中心与 scale）
                // Inverse transform via the Sable pose library (rotation point and scale included).
                pose.transformPositionInverse(worldVec, localVec);
                if (!(Double.isFinite(localVec.x) && Double.isFinite(localVec.y) && Double.isFinite(localVec.z))) {
                    continue;
                }
                // 共用带 BOUND_EPS 极小容差的局部三轴 [min, max + 1] 闭区间判定
                // Shared epsilon-padded local 3-axis [min, max + 1] closed-interval test.
                if (!ArPanelSableMath.containsInclusiveBounds(
                        bounds.minX(), bounds.minY(), bounds.minZ(),
                        bounds.maxX(), bounds.maxY(), bounds.maxZ(),
                        localVec.x, localVec.y, localVec.z)) {
                    continue;
                }

                Quaterniondc subOrient = pose.orientation();
                Quaternionf localOrient = ArPanelSableMath.localOrientationFromWorld(subOrient, worldPose.orientation());
                double cx = (bounds.minX() + bounds.maxX() + 1.0) * 0.5;
                double cy = (bounds.minY() + bounds.maxY() + 1.0) * 0.5;
                double cz = (bounds.minZ() + bounds.maxZ() + 1.0) * 0.5;
                double dx = localVec.x - cx, dy = localVec.y - cy, dz = localVec.z - cz;
                hits.add(new CandidateHit(uid, localVec.x, localVec.y, localVec.z, localOrient,
                    dx * dx + dy * dy + dz * dz));
            }
            return Optional.ofNullable(ArPanelSableMath.pickDeterministicHit(hits));
        }

        static Optional<WorldPose> resolveLogicalWorldPose(Level level, LocalAnchor anchor) {
            // 只解析 Level 重载（专用服务器安全）/ Level overload only (dedicated-server safe).
            SubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container == null) return Optional.empty();
            // O(1) UUID 查表，绝不遍历全场子级 / O(1) UUID map lookup, never scans all sub-levels.
            SubLevel sub = container.getSubLevel(anchor.subLevelUuid());
            if (sub == null || sub.isRemoved()) return Optional.empty();
            Pose3dc pose = completedPose(sub.logicalPose());
            if (pose == null) return Optional.empty();

            // 使用 Sable 位姿库正变换（含旋转中心与 scale）
            // Forward transform via the Sable pose library (rotation point and scale included).
            Vector3d world = pose.transformPosition(new Vector3d(anchor.lx(), anchor.ly(), anchor.lz()));
            if (!(Double.isFinite(world.x) && Double.isFinite(world.y) && Double.isFinite(world.z))) {
                return Optional.empty();
            }
            Quaternionf worldOrient = ArPanelSableMath.worldOrientationFromLocal(
                pose.orientation(), anchor.localOrient());
            return Optional.of(new WorldPose(world.x, world.y, world.z, worldOrient));
        }

        static Optional<WorldPose> resolveInterpolatedLogicalWorldPose(
                Level level, LocalAnchor anchor, float partialTick) {
            SubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container == null) return Optional.empty();
            SubLevel sub = container.getSubLevel(anchor.subLevelUuid());
            if (sub == null || sub.isRemoved()) return Optional.empty();
            Pose3dc logical = completedPose(sub.logicalPose());
            if (logical == null) return Optional.empty();
            Pose3dc last = completedPose(sub.lastPose());
            if (last == null) last = logical;

            double t = Math.max(0.0, Math.min(1.0, partialTick));
            // 构造独立暂存 Pose3d，绝不改写借用的 lastPose() / logicalPose() 对象
            // Construct a fresh scratch Pose3d; never mutate borrowed lastPose() / logicalPose().
            Vector3d interpPos = new Vector3d(last.position()).lerp(logical.position(), t);
            Vector3d interpPivot = new Vector3d(last.rotationPoint()).lerp(logical.rotationPoint(), t);
            Vector3d interpScale = new Vector3d(last.scale()).lerp(logical.scale(), t);
            Quaterniond interpOrient = new Quaterniond(last.orientation()).slerp(logical.orientation(), t);
            if (!ArPanelSableMath.isFiniteUnitQuaternion(interpOrient)) {
                interpOrient.set(logical.orientation());
            }
            Pose3dc interp = new Pose3d(interpPos, interpOrient, interpPivot, interpScale);
            Vector3d world = interp.transformPosition(new Vector3d(anchor.lx(), anchor.ly(), anchor.lz()));
            if (!(Double.isFinite(world.x) && Double.isFinite(world.y) && Double.isFinite(world.z))) {
                return Optional.empty();
            }
            Quaternionf worldOrient = ArPanelSableMath.worldOrientationFromLocal(
                interp.orientation(), anchor.localOrient());
            return Optional.of(new WorldPose(world.x, world.y, world.z, worldOrient));
        }

        static LookupStatus probeSubLevelStatus(ServerLevel sw, UUID subLevelUuid) {
            SubLevelContainer raw = SubLevelContainer.getContainer(sw);
            if (raw == null) return LookupStatus.MISSING;
            SubLevel sub = raw.getSubLevel(subLevelUuid);
            if (sub != null && !sub.isRemoved()) return LookupStatus.PRESENT;
            if (raw instanceof ServerSubLevelContainer serverContainer) {
                SubLevelHoldingChunkMap holding = serverContainer.getHoldingChunkMap();
                if (holding != null && holding.getHoldingSubLevel(subLevelUuid) != null) {
                    return LookupStatus.IN_HOLDING;
                }
            }
            return LookupStatus.MISSING;
        }

        private static Pose3dc completedPose(Pose3dc pose) {
            if (pose == null) return null;
            Vector3dc p = pose.position();
            Quaterniondc o = pose.orientation();
            if (!ArPanelSableMath.isFiniteVector(p) || !ArPanelSableMath.isFiniteUnitQuaternion(o)) {
                return null;
            }
            Vector3dc rp = pose.rotationPoint();
            Vector3dc sc = pose.scale();
            Vector3dc effRp = rp != null ? rp : new Vector3d(0, 0, 0);
            Vector3dc effSc = sc != null ? sc : new Vector3d(1, 1, 1);
            if (!ArPanelSableMath.isFiniteVector(effRp) || !ArPanelSableMath.isFiniteVector(effSc)) {
                return null;
            }
            if (Math.abs(effSc.x()) <= ArPanelSableMath.EPS
                || Math.abs(effSc.y()) <= ArPanelSableMath.EPS
                || Math.abs(effSc.z()) <= ArPanelSableMath.EPS) {
                return null;
            }
            if (rp != null && sc != null) return pose;
            return new Pose3d(
                new Vector3d(p), new Quaterniond(o),
                new Vector3d(effRp), new Vector3d(effSc));
        }
    }
}
