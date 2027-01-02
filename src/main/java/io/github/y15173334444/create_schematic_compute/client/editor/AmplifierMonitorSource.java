package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.MusicMonitorTargets;
import net.minecraft.client.resources.language.I18n;

import java.util.List;

/**
 * 功放电脑侧栏「监听音频」页的数据缝（与 {@link RadarSettingsSource} 同构）：页只读候选与
 * 当前目标、经 pick 提交，自己不碰方块实体、不发网络包。
 * <p>The amplifier computer's Monitor Audio sidebar page's data seam (same shape as
 * {@link RadarSettingsSource}): the page only reads candidates and the current target and
 * submits through pick — it never touches the block entity or ships packets itself.</p>
 */
public interface AmplifierMonitorSource {

    /** 作用域键区分同号曲目。 / The scoped key distinguishes equal local IDs. */
    record Candidate(long key, String label) {}

    GraphEditor.Host host();

    /** 普通屏和 AR 共用标题。 / Shared by the regular screen and AR. */
    static String songLabel(int owner, String name) {
        return owner == -1 ? name : "[" + I18n.get("node.create_schematic_compute.encapsulation")
            + " #" + owner + "] " + name;
    }

    /** 设置包不经过图操作队列。等封装和曲目都有正式编号才允许点选。
     *  Settings bypass the graph op queue. Offer a row only once both IDs are confirmed. */
    default List<Candidate> candidates() {
        var editor = host().getEditor();
        return MusicMonitorTargets.musicCandidates(host().getGraph()).stream()
            .filter(s -> editor == null || (!editor.awaitingNodeId(-1, s.ownerNodeId())
                && !editor.awaitingNodeId(s.ownerNodeId(), s.node().id)))
            .map(s -> {
                String name = s.node().song == null ? "" : s.node().song.songName;
                if (name.isBlank()) name = I18n.get("gui.create_schematic_compute.amplifier.monitor_untitled");
                return new Candidate(s.key(), songLabel(s.ownerNodeId(), name));
            }).toList();
    }

    /** 原设置，悬空时也保留。 / Keep the saved pin even when dangling. */
    long monitoredKey();

    /** 实际监听的键，-1 表示无曲目。 / Effective key, or -1 if there is no song. */
    default long effectiveKey() {
        var node = MusicMonitorTargets.resolve(host().getGraph(), monitoredKey(), -1);
        return node == null ? -1 : node.key();
    }

    /** 选「自动（图最上方）」。 / Picks auto (the graph's topmost node). */
    default void pickAuto() { pick(-1); }

    /** 指定一首曲目。 / Pin one song. */
    void pick(long nodeKey);
}
