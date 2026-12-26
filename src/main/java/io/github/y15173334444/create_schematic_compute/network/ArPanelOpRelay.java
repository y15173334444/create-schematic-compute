package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * AR 图面板的 op 只读中继（批 2）：已应用的广播 op 额外发给「正在追踪绑定该图面板」的玩家。
 * Read-only op relay for AR panels (batch 2): an applied broadcast op also goes to the players
 * tracking a panel bound to that graph.
 *
 * <p>编辑 op 只在会话内广播，旁观者的 BE 副本没有 op 通道——面板上的真实图会停在进入追踪
 * 范围那一刻，直到下次整图同步。本中继把同一条 {@link GraphEditOpSyncPacket} 复制给面板的
 * 追踪者（已是编辑者的跳过），客户端沿用既有「UI 未开 → 直接应用到 BE」分支：不进会话、不发
 * JOIN、不碰权限。新增（ADD_NODE）与移动（MOVE_NODE）各在中继范围内，且每个玩家每条 op 只收
 * 一次：编辑者走编辑者广播、其余人走中继，跨面板去重。</p>
 * <p>Edit ops only broadcast inside a session, so a bystander's BE copy has no op channel — the
 * real graph on the panel would freeze at the moment they entered tracking range until the next
 * whole-graph sync. This relay copies the same {@link GraphEditOpSyncPacket} to the panel's
 * trackers (editors are skipped); the client takes its existing "UI closed → apply straight to
 * the BE" branch: no session, no JOIN, no permission change. Adds (ADD_NODE) and moves
 * (MOVE_NODE) are both covered, and each player receives each op exactly once: editors through
 * the editor broadcast, everyone else through the relay, de-duplicated across panels.</p>
 */
final class ArPanelOpRelay {

    private ArPanelOpRelay() {}

    /**
     * 这条 op 是否可中继：SET_SONG 依赖 Blob 分片先行，分片只走编辑者通道——旁观者副本不带它
     * （整图同步兜底）；REJECT 是发给特定收件人的回执，不是已应用的 op。其余已应用的广播 op
     * （含 ADD_NODE / MOVE_NODE）都可中继。
     * Whether the op can be relayed: SET_SONG needs its Blob chunks first and chunks only ride
     * the editor channel — the spectator copy skips it (the whole-graph sync covers it); REJECT
     * is a receipt addressed to one player, not an applied op. Every other applied broadcast op
     * (ADD_NODE / MOVE_NODE included) can be relayed.
     */
    static boolean relayable(OpType type) {
        return type != OpType.SET_SONG && type != OpType.REJECT;
    }

    /**
     * 中继的收件人（纯逻辑）：各面板追踪者去掉编辑者（已走编辑者广播）、跨面板去重，保持首见顺序。
     * The relay's recipients (pure logic): the panels' trackers minus the editors (already served
     * by the editor broadcast), de-duplicated across panels, first-seen order kept.
     *
     * @param editors             会话内编辑者 / the session's editors
     * @param trackersPerPanel    每块同图面板的追踪者 / the trackers of each panel bound to the graph
     * @return 每人至多出现一次的收件人 / recipients, each at most once
     */
    static List<UUID> selectViewers(Set<UUID> editors, List<List<UUID>> trackersPerPanel) {
        List<UUID> out = new ArrayList<>();
        Set<UUID> seen = new HashSet<>(editors);
        for (List<UUID> trackers : trackersPerPanel) {
            for (UUID id : trackers) {
                if (seen.add(id)) out.add(id);
            }
        }
        return out;
    }

    /**
     * 中继一条广播 op。 / Relay one broadcast op.
     *
     * @param level    图宿主所在维度 / the graph host's level
     * @param graphPos 图宿主坐标 / the graph host position
     * @param editors  已在会话内的玩家（已走编辑者广播，跳过）/ players already in the session
     *                 (served by the editor broadcast; skipped)
     * @param pkt      广播包 / the broadcast packet
     */
    static void relay(ServerLevel level, BlockPos graphPos, Set<UUID> editors, GraphEditOpSyncPacket pkt) {
        if (!relayable(pkt.op().type())) return;
        List<List<UUID>> trackersPerPanel = new ArrayList<>();
        for (ArPanelEntity panel : ArPanelEntity.livePanels()) {
            if (panel.level() != level || !panel.getGraphPos().equals(graphPos)) continue;
            List<UUID> ids = new ArrayList<>();
            for (ServerPlayer viewer : level.getChunkSource().chunkMap.getPlayersWatching(panel)) {
                ids.add(viewer.getUUID());
            }
            trackersPerPanel.add(ids);
        }
        if (trackersPerPanel.isEmpty()) return;
        for (UUID id : selectViewers(editors, trackersPerPanel)) {
            ServerPlayer viewer = level.getServer().getPlayerList().getPlayer(id);
            if (viewer != null) PacketDistributor.sendToPlayer(viewer, pkt);
        }
    }
}
