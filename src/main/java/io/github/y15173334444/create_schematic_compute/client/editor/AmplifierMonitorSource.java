package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.List;

/**
 * 功放电脑侧栏「监听音频」页的数据缝（与 {@link RadarSettingsSource} 同构）：页只读候选与
 * 当前目标、经 pick 提交，自己不碰方块实体、不发网络包。
 * <p>The amplifier computer's Monitor Audio sidebar page's data seam (same shape as
 * {@link RadarSettingsSource}): the page only reads candidates and the current target and
 * submits through pick — it never touches the block entity or ships packets itself.</p>
 */
public interface AmplifierMonitorSource {

    /** 一行候选：MUSIC 节点 id 与曲名。 / One candidate row: the MUSIC node id and song name.
     *  @param nodeId 节点 id / the node id
     *  @param label 行显示名 / the row label */
    record Candidate(int nodeId, String label) {}

    /** 监听候选（图内 MUSIC 节点，y 升序、id 决胜）；列表顺序即「自动」的目标顺序。
     *  The candidates (MUSIC nodes, y ascending with an id tie-break); the list order is the
     *  auto target's order.
     *  @return 候选 / the candidates */
    List<Candidate> candidates();

    /** 设置里记着的监听目标（自动 = 负数，具体值见实现；悬空编号也原样给出）。
     *  The target the setting holds (auto = negative, see the implementation; dangling ids
     *  come through as-is).
     *  @return 设置值 / the setting */
    int monitoredNode();

    /** 实际生效的节点 id（自动或悬空回落的解析结果）；没有 MUSIC 节点时 &lt; 0。
     *  The effectively monitored node id (auto or the dangling fallback); &lt; 0 with no
     *  MUSIC node.
     *  @return 生效 id / the effective id */
    int effectiveNodeId();

    /** 选「自动（图最上方）」。 / Picks auto (the graph's topmost node). */
    void pickAuto();

    /** 指定一个 MUSIC 节点。 / Pins a MUSIC node.
     *  @param nodeId 节点 id / the node id */
    void pick(int nodeId);
}
