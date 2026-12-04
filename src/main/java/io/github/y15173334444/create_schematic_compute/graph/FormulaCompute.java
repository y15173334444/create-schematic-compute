package io.github.y15173334444.create_schematic_compute.graph;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * FORMULA 求值预算门面(刀 1)—— 服务端每 tick 单点复位的预算状态 + 纯函数去重缓存。
 * FORMULA evaluation budget facade (knife 1) — per-tick budget state with a single reset
 * point + pure-function dedup cache.
 *
 * 预算语义(权威决策见 docs/formula-budget-syntax-decisions.md §三):
 * - 节点入口永远准入(保底),不查 deadline;循环边界的协作超时(slice yield)在刀 3/5 接入;
 * - slice = 预算 / max(1, N_heavy_prev),N_heavy = 上一 tick 实际 yield 的重节点数;
 * - deadline 仅作兜底(闭式巨脚本的紧急 shed)——K6(2026-10-31)已兑现:表达式栈机每
 *   256 ops 采样,超 deadline 抛 {@link FormulaParser.DeadlineShedException},解释器转
 *   fromDeadline 挂起(carrier 保住,输出保持 lastGood),连续超自身份额 20 tick 冻结。
 */
public final class FormulaCompute {

    /** 本 tick 预算硬 deadline(纳秒,墙钟)。兜底用途。 / Hard budget deadline for this tick (ns, wall clock). Backstop only. */
    private static long budgetDeadlineNs = 0;
    /** 本 tick 内发生 yield 的重节点计数(刀 3 解释器接入后非零)。 / Heavy-node yield count within this tick (non-zero once knife 3 lands). */
    private static int heavyYieldCount = 0;
    /** 上一 tick 的 yield 计数 → slice = 预算 / max(1, prev)。 / Last tick's yield count → slice = budget / max(1, prev). */
    private static int heavyYieldCountPrev = 0;
    /** tick 级去重缓存(纯函数安全),beginTick 清空。 / Per-tick dedup cache (safe for pure functions), cleared by beginTick. */
    private static final Map<DedupKey, DedupEntry> DEDUP_CACHE = new HashMap<>();
    /** 本 tick 去重命中/未命中计数(观测/调试面板用)。 / This tick's dedup hit/miss counts (observability / debug panel). */
    private static int dedupHits = 0;
    private static int dedupMisses = 0;

    private FormulaCompute() {}

    /**
     * 每个服务端 tick 开始调用一次(ServerTickEvent.Pre):
     * 复位 deadline、轮转 yield 计数、清空去重表。
     * Called once at the start of each server tick (ServerTickEvent.Pre):
     * resets the deadline, rotates the yield counter, clears the dedup cache.
     */
    public static void beginTick() {
        budgetDeadlineNs = System.nanoTime() + budgetNs();
        heavyYieldCountPrev = heavyYieldCount;
        heavyYieldCount = 0;
        dedupHits = 0;
        dedupMisses = 0;
        DEDUP_CACHE.clear();
    }

    /** 服务端停止时清理(防跨世界污染,与 SignalBus 等既有清理同模式)。 / Cleanup on server stop (prevent cross-world pollution). */
    public static void clearAll() {
        budgetDeadlineNs = 0;
        heavyYieldCount = 0;
        heavyYieldCountPrev = 0;
        dedupHits = 0;
        dedupMisses = 0;
        DEDUP_CACHE.clear();
    }

    /**
     * 预算总量(纳秒)。预算毫秒数由宿主注入（{@link #setBudgetMsSource}——根包把
     * Config.formulaBudgetMs 接进来）；未注入时(单元测试环境)回退默认 3.0ms。
     * Total budget (ns). The budget in ms arrives via {@link #setBudgetMsSource} (the root
     * wires Config.formulaBudgetMs in); falls back to the 3.0ms default when not wired
     * (unit tests).
     */
    private static java.util.function.DoubleSupplier budgetMsSource = () -> 3.0;

    /** 注入预算毫秒来源（根包在配置就绪时接线；读取保持实时）。 / inject the budget-ms
     *  source (the root wires it once config is ready; reads stay live). */
    public static void setBudgetMsSource(java.util.function.DoubleSupplier source) {
        budgetMsSource = source != null ? source : () -> 3.0;
    }

    public static long budgetNs() {
        return (long) (budgetMsSource.getAsDouble() * 1_000_000L);
    }

    /** 预算毫秒数(K6 解冻检查用:deadline 冻结与该值绑定,调大即解冻)。
     *  The budget in ms (used by the K6 thaw check: deadline freezes bind to this value and
     *  thaw once it is raised). */
    public static double budgetMs() {
        return budgetMsSource.getAsDouble();
    }

    /** 单节点 slice(纳秒)= 预算 / max(1, 上一 tick yield 的重节点数)。 / Per-node slice (ns) = budget / max(1, last tick's heavy yield count). */
    public static long sliceNs() {
        return budgetNs() / Math.max(1, heavyYieldCountPrev);
    }

    /** 解释器循环边界 yield 时上报(刀 3 接入)。 / Reported by the interpreter when yielding at a loop boundary (knife 3). */
    public static void reportYield() {
        heavyYieldCount++;
    }

    /** 上一 tick 实际 yield 的重节点数(调试面板/观测用)。 / Last tick's heavy yield count (for debug panels / observability). */
    public static int heavyYieldCountPrev() {
        return heavyYieldCountPrev;
    }

    /**
     * 预算兜底 deadline 是否已过(K6 接线:表达式栈机本地计数每 256 ops 采样本方法)。
     * {@code budgetDeadlineNs == 0}(未接线/单测环境)视为未过期——0 是 {@code clearAll()}
     * 的复位值,不加守卫会在该形态下恒真。
     * Whether the backstop deadline has passed (K6 wiring: the expression machine samples this
     * every 256 ops via a call-local counter). {@code budgetDeadlineNs == 0} (unwired / unit-test
     * env) reads as NOT exhausted — zero is clearAll()'s reset value, and without this guard the
     * check would read permanently true in that shape.
     */
    public static boolean deadlineExhausted() {
        return budgetDeadlineNs > 0 && System.nanoTime() >= budgetDeadlineNs;
    }

    /**
     * 本 tick 预算剩余纳秒（R3 native 路径供给，§4.7-4）：native exec 的
     * deadlineInNanos 参数取此值，与 {@link #deadlineExhausted()} 同一判定基准。
     * 口径：未接线（budgetDeadlineNs == 0）→ 0 = native 不限；已过期 → -1 哨兵
     * （native 侧译为「首个 256-op 采样即命中」，与 deadlineExhausted() 恒真形态
     * 同语义）；在限 → 真实剩余（可为负到哨兵截断前的微小负值 → 归 -1）。
     * This tick's remaining budget in ns (the R3 native-path supply, §4.7-4): the
     * native exec's deadlineInNanos takes this value, judged on the same basis as
     * {@link #deadlineExhausted()}. Unwired → 0 (native unlimited); expired → the -1
     * sentinel (native reads it as "the first 256-op sample fires", matching the
     * permanently-true deadlineExhausted shape); in-budget → the real remainder.
     */
    public static long deadlineRemainingNs() {
        if (budgetDeadlineNs <= 0) {
            return 0;
        }
        long remaining = budgetDeadlineNs - System.nanoTime();
        return remaining > 0 ? remaining : -1L;
    }

    // ─────────────────── 去重缓存 / Dedup cache ───────────────────

    /**
     * 去重条目:缓存结果 + done 位(2026-12-04 修订,决策 §十一)。done = 存入方本 tick
     * 已算完且值是键输入的完整解;命中 done 条目时命中方应装 done 态(见 FormulaEval),
     * 同键后到者随 leader 同 tick 收敛、不再各自冷启动重 spread。挂起/冻结来源的条目
     * done=false(半程解不冒充终解,命中只拷值镜像)。
     * Dedup entry: cached result + a done bit (2026-12-04 amendment, decision §十一).
     * done = the storing side finished this tick and the value is the complete solution
     * for the key's inputs; a done hit installs done state on the hitter so same-key
     * latecomers converge with the leader in the same tick instead of re-spreading from
     * k=0. Suspend/frozen-sourced entries carry done=false (a partial solution never
     * impersonates the final one — hits just mirror the values).
     */
    public record DedupEntry(float[] values, boolean done) {}

    /**
     * 查去重缓存:同脚本 + 同输入本 tick 内命中返回已算结果。
     * 返回的是缓存内部数组,只读——调用方必须自行复制,不得原地修改。
     * Lookup: same script + same inputs within this tick returns the cached result.
     * The returned array is the cache-internal one and read-only — callers must copy it, never mutate in place.
     */
    public static DedupEntry lookupDedup(String formula, float[] inputs) {
        DedupEntry hit = DEDUP_CACHE.get(new DedupKey(formula, inputs));
        if (hit != null) dedupHits++; else dedupMisses++;
        return hit;
    }

    /** 本 tick 去重命中次数(观测/调试面板用)。 / This tick's dedup hit count (observability / debug panel). */
    public static int dedupHits() { return dedupHits; }

    /** 本 tick 去重未命中次数(观测/调试面板用)。 / This tick's dedup miss count (observability / debug panel). */
    public static int dedupMisses() { return dedupMisses; }

    /**
     * 存入去重缓存。缓存内部再克隆一次,与调用方后续的数组修改完全隔离。
     * {@code done} = 该结果是键输入的完整解(存入方本 tick 算完);挂起/冻结/中途解传 false。
     * Store into the dedup cache. The cache clones internally — fully isolated from later
     * caller-side mutation. {@code done} = the result is the complete solution for the
     * key's inputs (the storing side finished this tick); suspend/frozen/partial results pass false.
     */
    public static void storeDedup(String formula, float[] inputs, float[] result, boolean done) {
        DEDUP_CACHE.put(new DedupKey(formula, inputs), new DedupEntry(result.clone(), done));
    }

    /** 去重键:脚本源码 + 输入值内容(按值比较,非数组引用)。批量段协调器的骑行判定同用此键
     *  ——骑行判定键 = 冲刷侧缓存键,单源防漂移。键持输入数组引用、按值比较,与调用方约定
     *  同全局缓存一致:入段后数组按值不可变(逐节点 gather 数组,只读)。
     *  Dedup key: script source + input values (by value, not by array identity). The batch
     *  coordinator's riding test uses the same key — the riding key is the post-flush cache
     *  key, single-sourced so they cannot drift. Keys hold the input array by reference and
     *  compare by value; the caller contract matches the global cache: arrays are immutable
     *  values after staging (per-node gather arrays, read-only). */
    record DedupKey(String formula, float[] inputs) {
        @Override
        public int hashCode() {
            return 31 * formula.hashCode() + Arrays.hashCode(inputs);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof DedupKey k
                && formula.equals(k.formula)
                && Arrays.equals(inputs, k.inputs);
        }
    }
}
