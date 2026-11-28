package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

/**
 * 侧栏性能测试的场景生成器：协议矩阵里每个 {@code (节点数, zoom)} 场景由它产出一张
 * **独立的临时图**（不碰编辑器当前图、不碰服务端权威图，用户图零影响）；场景矩阵与
 * 预热/测量协议见 {@code docs/graph-editor-render-performance-plan.md} §3.6。
 *
 * <p>生成规则：{@code count} 个节点按近方形网格排布（{@code (i%cols)*200, (i/cols)*140}），
 * 类型 ADD / PID 交替（PID 带参数面板，作中重量代表），并按存储序链式连线（前一节点
 * 输出 0 → 当前节点输入 0；{@code addConnection} 的占用 / 自环 / 载荷域校验按构造天然
 * 满足）。相机取 {@link #center(int)} 的相反数即可让场景中心落在屏幕中央。</p>
 *
 * <p>Scene generator for the sidebar performance test: every {@code (nodes, zoom)} scene of
 * the protocol matrix gets a <b>standalone temporary graph</b> (it never touches the editor's
 * current graph or the server-authoritative graph — the user's graph is unaffected); the
 * matrix and the warmup/measure protocol live in
 * {@code docs/graph-editor-render-performance-plan.md} §3.6.</p>
 *
 * <p>Generation: {@code count} nodes on a near-square grid ({@code (i%cols)*200, (i/cols)*140}),
 * ADD / PID alternating (PID carries a parameter panel and stands for the mid-weight
 * representative), chained in storage order (previous output 0 → current input 0;
 * {@code addConnection}'s occupancy / self-loop / payload-domain checks hold by
 * construction). Negating {@link #center(int)} puts the scene centre on screen.</p>
 *
 * <p><b>约束 / Constraint</b>：场景节点类型必须保持**不触发出站数据面**——只用 ADD / PID
 * 这类无出站路径的节点。若将来有人往矩阵里加 BUS_IN/OUT、KEYBOARD、GAMEPAD_BUTTON 等会
 * 走总线提交 / 手柄轮询等旁路的类型，那些路径会在测试中尝试发图 op（图 op 出口的运行期
 * 硬守卫会拒绝并记错误，但样本已被污染）。 / The scene node types must stay <b>free of
 * outbound data-plane paths</b> — ADD / PID only. Adding BUS_IN/OUT, KEYBOARD,
 * GAMEPAD_BUTTON or similar types would let bus-commit / gamepad-polling bypass paths try to
 * emit graph ops during a test (the graph-op outlet's runtime hard guard refuses and logs,
 * but the samples are already polluted).</p>
 */
final class GraphPerfScene {

    private GraphPerfScene() {}

    /** 网格列数：近方形排布；count ≤ 0 时按 1 列兜底（不参与几何）。
     *  Grid column count: near-square; falls back to 1 for count ≤ 0 (no geometry used). */
    private static int cols(int count) {
        return Math.max(1, (int) Math.ceil(Math.sqrt(count)));
    }

    /** 网格行数（向上取整；count ≤ 0 → 0）。/ Grid row count (ceiling; count ≤ 0 → 0). */
    private static int rows(int count) {
        if (count <= 0) return 0;
        return (count + cols(count) - 1) / cols(count);
    }

    /**
     * 生成 {@code count} 个节点的独立临时图（全新实例，与任何编辑器图无关；调用两次
     * 得到两张互不共享的图）。{@code count <= 0} 返回空图。
     * Builds a standalone temporary graph of {@code count} nodes (a fresh instance unrelated
     * to any editor graph; two calls yield two independent graphs). {@code count <= 0}
     * returns an empty graph.
     *
     * @param count 节点数（≤0 → 空图） / node count (≤0 → empty graph)
     * @return 全新的独立图 / a brand-new standalone graph
     */
    static NodeGraph build(int count) {
        NodeGraph graph = new NodeGraph();
        if (count <= 0) return graph;
        int c = cols(count);
        GraphNode prev = null;
        for (int i = 0; i < count; i++) {
            GraphNode node = graph.addNode(i % 2 == 0 ? NodeType.ADD : NodeType.PID,
                (i % c) * 200f, (i / c) * 140f);
            // 链式连线：前一节点输出 0 → 当前输入 0（pinId 由 addConnection 自行解析）。
            // Chained wire: previous output 0 → current input 0 (addConnection resolves the pinId).
            if (prev != null) graph.addConnection(prev.id, 0, node.id, 0);
            prev = node;
        }
        return graph;
    }

    /**
     * 场景几何中心（图空间）；相机取 {@code -center} 即对准场景中央。数学与旧 F10 相机
     * 一致：{@code cx = cols*200/2}、{@code cy = rows*140/2}；{@code count <= 0} 特例
     * {@code {0, 0}}。
     * Geometric centre of the scene (graph space); the camera negates it to look at the
     * centre. Same maths as the old F10 camera: {@code cx = cols*200/2},
     * {@code cy = rows*140/2}; {@code count <= 0} is the special case {@code {0, 0}}.
     *
     * @param count 节点数（≤0 → {0,0}） / node count (≤0 → {0,0})
     * @return {@code {cx, cy}} / {@code {cx, cy}}
     */
    static float[] center(int count) {
        if (count <= 0) return new float[]{0f, 0f};
        return new float[]{cols(count) * 200f / 2f, rows(count) * 140f / 2f};
    }
}
