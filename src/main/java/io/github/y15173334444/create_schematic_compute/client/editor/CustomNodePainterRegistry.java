package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.CustomNodePainter;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 体部带画笔的客户端注册表（实现侧；公开门面是 {@code api.client.CustomNodePainters}）。
 * 只在客户端初始化期写、渲染期读：ConcurrentHashMap 保证发布安全。重复 id 抛
 * {@link IllegalStateException}（与 schema 注册同款启动即炸纪律）。
 *
 * <p><b>首用校验</b>：注册时不强校验节点 id 已存在（跨模组 init 顺序不受控）；第一次真正
 * 取画笔时若 schema 仍缺席，告警一次（modid + id）并让画笔保持不生效。</p>
 *
 * <p>Renderer-side registry for body-band painters (the public facade is
 * {@code api.client.CustomNodePainters}). Written at client setup, read while rendering;
 * ConcurrentHashMap for safe publication. A duplicate id throws (the same fail-fast
 * discipline as schema registration). First-use validation: registration does not require
 * the node id to exist yet (cross-mod init order is not controlled); on the first real
 * lookup, a still-missing schema warns once (modid + id) and the painter stays inert.</p>
 */
public final class CustomNodePainterRegistry {

    private static final Logger LOGGER = LoggerFactory.getLogger("CSC-CustomNodePainters");

    /** 单节点每帧绘制耗时告警阈值（0.5ms）。/ the per-node-per-frame paint-time warn threshold (0.5ms). */
    static final long SLOW_PAINT_NANOS = 500_000L;

    private static final Map<String, CustomNodePainter> PAINTERS = new ConcurrentHashMap<>();
    private static final Set<String> WARNED_UNKNOWN = ConcurrentHashMap.newKeySet();
    private static final Set<String> WARNED_SLOW = ConcurrentHashMap.newKeySet();
    private static final AtomicLong PAINT_CALLS = new AtomicLong();

    private CustomNodePainterRegistry() {}

    /** 登记画笔（公开门面的实现边）。/ Registers a painter (the public facade's implementation edge).
     *  @param nodeId 节点 id / the node id
     *  @param painter 画笔 / the painter */
    public static void register(String nodeId, CustomNodePainter painter) {
        if (nodeId == null || nodeId.isEmpty())
            throw new IllegalArgumentException("CustomNodePainters.register: nodeId must not be empty");
        if (painter == null)
            throw new IllegalArgumentException("CustomNodePainters.register: painter must not be null for " + nodeId);
        if (PAINTERS.putIfAbsent(nodeId, painter) != null)
            throw new IllegalStateException("Duplicate custom node painter id: " + nodeId);
    }

    /** 取画笔；schema 缺席时告警一次并返回 null（节点降级为通用外观）。
     *  <p>Looks up a painter; a missing schema warns once and returns null (the node keeps
     *  the generic look).</p>
     *  @param nodeId 节点 id / the node id
     *  @return 画笔；无画笔或 schema 缺席时为 null / the painter; null when absent or the schema is missing */
    static CustomNodePainter painter(String nodeId) {
        CustomNodePainter painter = nodeId == null ? null : PAINTERS.get(nodeId);
        if (painter != null && CustomNodeRegistry.get(nodeId) == null && WARNED_UNKNOWN.add(nodeId)) {
            LOGGER.warn("Custom node painter registered for unregistered node id '{}' (modid '{}'): "
                    + "the painter stays inert until the schema registers",
                nodeId, nodeId.substring(0, Math.max(0, nodeId.indexOf(':'))));
        }
        return painter;
    }

    /** 记录一次绘制：计数 + 超阈值告警（每 id 每会话一次）。
     *  Records one paint: a call count plus an over-threshold warning (once per id per session).
     *  @param nanos 本次绘制耗时 / this paint's duration
     *  @param nodeId 节点 id / the node id */
    static void notePaint(long nanos, String nodeId) {
        PAINT_CALLS.incrementAndGet();
        if (nanos > SLOW_PAINT_NANOS && WARNED_SLOW.add(nodeId)) {
            LOGGER.warn("Custom node painter '{}' took {} us in one frame (threshold {} us); "
                    + "painters should stay cheap or offer the perf toggle",
                nodeId, nanos / 1_000, SLOW_PAINT_NANOS / 1_000);
        }
    }

    /** 画笔被实际调用的累计次数（测试/观测用）。/ total painter invocations (tests/observability).
     *  @return 调用计数 / the call count */
    public static long paintCalls() {
        return PAINT_CALLS.get();
    }

    /** 已登记画笔数（测试/观测用）。/ the registered painter count (tests/observability).
     *  @return 画笔数 / the painter count */
    public static int size() {
        return PAINTERS.size();
    }

    /** 测试专用：清空登记与告警/计数（生产路径不调用）。/ tests only: clear registrations,
     *  warnings and counters (production never calls this). */
    static void resetForTests() {
        PAINTERS.clear();
        WARNED_UNKNOWN.clear();
        WARNED_SLOW.clear();
        PAINT_CALLS.set(0);
    }
}
