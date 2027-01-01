package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.graph.ChannelCuts;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeCompute;
import io.github.y15173334444.create_schematic_compute.graph.FormulaCompute;
import io.github.y15173334444.create_schematic_compute.graph.FormulaNativeSession;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.TopoStats;
import io.github.y15173334444.create_schematic_compute.network.ConsoleQueryCache;
import io.github.y15173334444.create_schematic_compute.network.HostChannelCensus;
import io.github.y15173334444.create_schematic_compute.network.SignalBus;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code HostEvalPass.runPostPass} 的无头装置（登记册条目 31.1 / 32 / 33.1 的行为回归共用）。
 * <b>走真实的部分</b>：求值遍本体（预算基准 → 按 tick 构图 → 切边规划 → 拓扑序 → 逐宿主
 * 求值段 → 遍末快照）、{@code ConsoleQueryCache.hostGraph} 的按 tick 缓存、
 * {@code HostChannelCensus} 的活普查（生产同款前缀键形态，零复刻）、{@code ChannelCuts.wrap}
 * 的读侧路由与遍末采样。
 * <b>顶替的部分</b>：只有 MC 耦合的求值段本体——{@code GraphHost.evalSegment} 的 ⑧⑩–⑭
 * （红石 I/O / 广播 / 落盘）需要 Level 与真实 BE，假宿主只保留「停机只跑尾段、运行则 ⑨ 求值」
 * 这一分叉与 ⑨ 的端口接线次序（{@code beginEvalContext → wrap → setSignalBus → evaluate}，
 * 与 {@code GraphHost.evalSegment} 同序）。登记（arm）在生产走 {@code tickBody} 前段末尾，
 * 前段同样需要 Level，各用例按同一调用形态直接 arm。
 *
 * <hr>
 * The headless rig for {@code HostEvalPass.runPostPass} (shared by the behaviour regressions of
 * register entries 31.1 / 32 / 33.1). <b>Real</b>: the pass itself (budget baseline → per-tick
 * graph build → cut planning → topological order → per-host evaluation segments → the pass-tail
 * snapshot), the per-tick {@code ConsoleQueryCache.hostGraph} cache, {@code HostChannelCensus}'s
 * live census (the production prefixed-key form, zero replication), and {@code ChannelCuts.wrap}'s
 * read-side routing plus the pass-tail sampling. <b>Stood in for</b>: only the MC-coupled segment
 * body — {@code GraphHost.evalSegment}'s ⑧⑩–⑭ (redstone I/O / broadcast / persistence) need a
 * Level and a real BE, so the fake host keeps only the "stopped = tail only, running = ⑨ evaluate"
 * fork and ⑨'s port-wiring order ({@code beginEvalContext → wrap → setSignalBus → evaluate},
 * the same order as {@code GraphHost.evalSegment}). Arming rides the {@code tickBody} prologue
 * tail in production (which equally needs a Level); every test arms through the same call shape.
 */
final class HostEvalPassRig {

    private HostEvalPassRig() {}

    /** 装置维度 id（键形态由 HostChannelCensus / SignalBus.PORT 现产）。 / The rig's dimension
     *  id (the key form is produced by HostChannelCensus / SignalBus.PORT). */
    static final String DIM = "csc_test:pass_dim";

    /** 装置钩子：除逐宿主必填的 {@code evalVariant()} 外全取默认——求值遍只把它透传给求值段，
     *  假宿主的求值段不读它。
     *  The rig hooks: every default except the per-host-mandatory {@code evalVariant()} — the pass
     *  only hands it to the segment, and the fake host's segment never reads it. */
    static final GraphHost.TickHooks HOOKS = new GraphHost.TickHooks() {
        @Override public GraphHost.EvalVariant evalVariant() { return GraphHost.EvalVariant.BASIC; }
    };

    /** 全局求值段调用日志（跨宿主求值次序的锚）。 / The global segment-call log (the anchor
     *  for the cross-host evaluation order). */
    static final List<String> CALLS = new ArrayList<>();

    /** 无头僵尸 BE（Unsafe 免构造实例，HostGraphSuiteTest 同款 idiom）：GraphHost 构造只经
     *  RedstoneLinkHelper 持引用，装置内不触宿主回调。
     *  A headless zombie BE (the Unsafe no-constructor instance, the HostGraphSuiteTest idiom):
     *  the GraphHost constructor only holds the reference via RedstoneLinkHelper; nothing in the
     *  rig touches host callbacks. */
    private static final class ZombieBe extends BlockEntity {
        // 仅满足编译；实例经 Unsafe 免构造创建，此构造器永不执行。
        // Compile-satisfaction only; instances are created via Unsafe, this never runs.
        ZombieBe() { super(null, BlockPos.ZERO, null); }
    }

    private static BlockEntity zombieBe() {
        try {
            var f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            return (BlockEntity) ((sun.misc.Unsafe) f.get(null)).allocateInstance(ZombieBe.class);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("zombie BlockEntity unavailable", e);
        }
    }

    private static GraphBlockEntity zombieOwner() {
        BlockEntity be = zombieBe();
        return new StubSableDevice() {
            @Override public BlockEntity asBlockEntity() { return be; }
        };
    }

    /** 假宿主：求值段按 {@code GraphHost.evalSegment} 的 running 分叉顶替（见类注）。
     *  The fake host: the segment stands in following {@code GraphHost.evalSegment}'s running
     *  fork (see the class doc). */
    static final class FakeHost extends GraphHost {
        final TopoStats.HostId id;
        /** 本宿主的求值段记录：每 tick 一项——{@code tail}（停机：只跑尾段）或 {@code eval}
         *  （⑧–⑬ + 尾段）。 / This host's segment record, one entry per tick: {@code tail}
         *  (stopped: tail only) or {@code eval} (⑧–⑬ + tail). */
        final List<String> segments = new ArrayList<>();

        FakeHost(TopoStats.HostId id) {
            super(zombieOwner());
            this.id = id;
        }

        @Override public void evalSegment(GraphHost.TickHooks h, String dimensionId) {
            SignalBus.runInDimension(dimensionId, () -> {
                String kind = running ? "eval" : "tail";
                segments.add(kind);
                CALLS.add(id.x() + ":" + kind);
                if (!running) return;
                // ⑨ 与 GraphHost.evalSegment 同序的端口接线 / ⑨ port wiring in the same order
                TopoStats.HostId prev = TopoStats.beginEvalContext(id);
                try {
                    evaluator.setSignalBus(ChannelCuts.wrap(SignalBus.PORT));
                    evaluator.evaluate(List.of(), runtimeState.pidState, 0.05f,
                        new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
                } finally {
                    TopoStats.endEvalContext(prev);
                }
            });
        }
    }

    /** 一张宿主图：可选 {@code CONST(v) → PRIVATE_OUT(out)}，外加若干 {@code PRIVATE_IN}。
     *  A host graph: an optional {@code CONST(v) → PRIVATE_OUT(out)} plus some
     *  {@code PRIVATE_IN} nodes. */
    record HostGraph(NodeGraph g, GraphNode k, Map<String, GraphNode> ins) {}

    /** 建 PRIVATE 载体宿主图（out = null 表示不写通道）。
     *  Build a PRIVATE-carrier host graph (out = null writes no channel). */
    static HostGraph privateGraph(String out, float v, String... ins) {
        var g = new NodeGraph();
        GraphNode k = null;
        if (out != null) {
            k = g.addNode(NodeType.CONST, 0, 0);
            k.params[0] = v;
            var o = g.addNode(NodeType.PRIVATE_OUT, 100, 0);
            o.signalName = out;
            g.addConnection(k.id, 0, o.id, 0);
        }
        var reads = new LinkedHashMap<String, GraphNode>();
        int x = 200;
        for (String in : ins) {
            var n = g.addNode(NodeType.PRIVATE_IN, x, 0);
            n.signalName = in;
            reads.put(in, n);
            x += 100;
        }
        return new HostGraph(g, k, reads);
    }

    /** 建宿主并登记进拓扑注册表；普查供给器与 {@code GraphHost.topoCensus} 同口径
     *  （停机或空图 → 空普查，运行 → 活图枚举）。
     *  Build a host and register it; the census provider mirrors {@code GraphHost.topoCensus}
     *  (stopped or empty graph → the empty census, running → live enumeration). */
    static FakeHost host(int x, boolean running) {
        var id = new TopoStats.HostId(DIM, x, 2, 3);
        var host = new FakeHost(id);
        host.running = running;
        TopoStats.hostLoaded(id, () -> host.running && !host.graph.nodes.isEmpty()
            ? HostChannelCensus.census(host.graph, DIM) : TopoStats.ChannelCensus.EMPTY);
        return host;
    }

    /** 给宿主装图并重建求值器（= 宿主重编译面）。 / Fit a graph and rebuild the evaluator
     *  (= the host's recompile face). */
    static void install(FakeHost host, NodeGraph g) {
        host.graph = g;
        host.evaluator = new GraphEvaluator(g);
    }

    /** 登记（= tickBody 前段末尾的 HostEvalPass.arm）。 / Arm (= the tickBody prologue tail's
     *  HostEvalPass.arm). */
    static void arm(FakeHost host) {
        HostEvalPass.arm(host.id, host, HOOKS, DIM);
    }

    /** 一个服务端 tick 的 Post 求值遍：先推进 ConsoleQueryCache 的 tick 戳（生产 = Pre 钩子，
     *  使本 tick 的图重算），再跑真实 runPostPass。
     *  One server tick's Post pass: advance ConsoleQueryCache's tick stamp first (production =
     *  the Pre hook, forcing this tick's graph rebuild), then the real runPostPass. */
    static void postPass() {
        ConsoleQueryCache.advanceTick();
        HostEvalPass.runPostPass();
    }

    /** 某节点输出。 / One node's output. */
    static float out(FakeHost host, GraphNode n) { return host.evaluator.getNodeOutput(n.id, 0); }

    /** 装置维度内的通道实时值。 / A channel's live value inside the rig dimension. */
    static float live(String logical) {
        return SignalBus.runInDimension(DIM, () -> SignalBus.get(logical));
    }

    /** 实时负哨兵。 / The negative live sentinel. */
    static final float POISON = -99f;

    /** 遍前把某通道的实时值拨成负哨兵。A ↔ B 环切掉 (chA, A, B) 后只剩 (chB, B, A)——被切读者 B 在
     *  拓扑序上<b>先于</b> A 求值（HostEvalOrdinalTest 锁定），它读时 chA 的实时值恰等于上一遍末提交值，
     *  被切读走快照还是走实时在数值上分不开；拨负之后两者分叉：走快照得正的上遍值，走实时得负哨兵。
     *  下一遍 A 照常在 B 之后写入，遍末快照仍是 A 的正值。
     *  Dials a channel's live value to the negative sentinel before the pass. Once (chA, A, B)
     *  is cut from the A ↔ B ring only (chB, B, A) remains — the cut reader B evaluates <b>ahead
     *  of</b> A (pinned by HostEvalOrdinalTest) — so when it reads, chA's live value equals the
     *  previous pass's committed value and a snapshot read is numerically indistinguishable from
     *  a live read; the negative sentinel splits them: the snapshot read yields the positive
     *  previous value, a live read yields the sentinel. A still writes after B in the same pass,
     *  so the pass-tail snapshot stays A's positive value. */
    static void poisonLive(String logical) {
        SignalBus.runInDimension(DIM, () -> SignalBus.put(logical, POISON));
    }

    /** 复位全部进程级静态面（装置、切边两面、注册表/采集、总线、两个预算池与 native 会话）。
     *  Reset every process-level static face (the rig, both cut faces, registry/collection,
     *  the bus, both budget pools and the native session). */
    static void reset() {
        HostEvalPass.clearServerState();
        ChannelCuts.clearServerState();
        CALLS.clear();
        TopoStats.clearRegistry();
        // 注册表清空后推进 tick 戳，让上一用例 tick 的缓存依赖图失效（ConsoleQueryCache 按 tick 缓存；
        // postPass 自身也推进，这里让复位自洽）。/ Advance the tick stamp after clearing the registry
        // so the previous test's tick-cached dependency graph is void (ConsoleQueryCache caches per
        // tick; postPass advances too — this keeps the reset self-contained).
        ConsoleQueryCache.advanceTick();
        TopoStats.clearCollection();
        SignalBus.clear();
        FormulaCompute.clearAll();
        // 与生产停服面成对（SchematicCompute 的 ServerStoppingEvent 在 clearAll 之外还撤 native 会话
        // 与程序缓存）：无头下同样成对回落。/ Paired with the production server-stop face
        // (SchematicCompute's ServerStoppingEvent withdraws the native session and program cache
        // besides clearAll): the headless reset falls back in the same pair.
        FormulaNativeSession.clear();
        CustomNodeCompute.clearAll();
    }
}
