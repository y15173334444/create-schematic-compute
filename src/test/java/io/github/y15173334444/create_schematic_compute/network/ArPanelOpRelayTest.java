package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.OpType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 图面板 op 只读中继的收件人逻辑（批 2）：新增 / 移动不丢、每人每条 op 不重复。
 * Recipient logic of the AR panel's read-only op relay (batch 2): adds and moves are never
 * lost, and each player receives each op at most once.
 *
 * <p>一条已应用的 op 走两条互斥的通道：会话编辑者收编辑者广播，其余正在追踪面板的玩家收中继。
 * 两条通道的并集必须恰好覆盖所有该收的人，交集为空。</p>
 * <p>One applied op rides two exclusive channels: session editors get the editor broadcast,
 * everyone else tracking a panel gets the relay. The union of the two must cover exactly who
 * should receive it, and their intersection must be empty.</p>
 */
class ArPanelOpRelayTest {

    private static UUID id(int n) {
        return new UUID(0, n);
    }

    private static List<UUID> list(int... ns) {
        List<UUID> out = new ArrayList<>();
        for (int n : ns) out.add(id(n));
        return out;
    }

    private static Set<UUID> trackers(List<List<UUID>> panels) {
        var watch = new ArPanelSessions.Watch();
        for (int i = 0; i < panels.size(); i++) {
            for (UUID player : panels.get(i)) watch.track(player, i);
        }
        return watch.viewers();
    }

    @Test
    void addsAndMovesAreRelayable() {
        assertTrue(ArPanelOpRelay.relayable(OpType.ADD_NODE, null), "a node added by another editor");
        assertTrue(ArPanelOpRelay.relayable(OpType.MOVE_NODE, null), "a node moved by another editor");
        assertTrue(ArPanelOpRelay.relayable(OpType.ADD_CONN, null));
        assertTrue(ArPanelOpRelay.relayable(OpType.REMOVE_NODE, null));
        assertFalse(ArPanelOpRelay.relayable(OpType.SET_SONG, null), "needs Blob chunks off the editor channel");
        assertTrue(ArPanelOpRelay.relayable(OpType.SET_SONG, new byte[] { 1 }), "data accompanies the relay");
        assertFalse(ArPanelOpRelay.relayable(OpType.REJECT, null), "a reject receipt is private to its addressee");
    }

    @Test
    void bystandersTrackingThePanelReceiveWhatEditorsAlreadyGot() {
        // 编辑者 {A, B}（含发起者 A），面板追踪者 {A, B, C, D}：中继只发给 C、D
        // Editors {A, B} (A is the actor); the panel's trackers {A, B, C, D}: the relay serves
        // C and D only.
        Set<UUID> editors = Set.of(id(1), id(2));
        List<UUID> viewers = ArPanelOpRelay.selectViewers(editors, trackers(List.of(list(1, 2, 3, 4))));
        assertEquals(Set.of(id(3), id(4)), Set.copyOf(viewers), "non-editors only");
    }

    @Test
    void aPlayerTrackingTwoPanelsOfOneGraphReceivesItOnce() {
        // 同图两块面板（/cscarspike 可造出重复）：同时追踪两块的人不得收两份 ADD_NODE
        // Two panels for one graph (/cscarspike can create the duplicate): someone tracking
        // both must not receive the ADD_NODE twice.
        List<UUID> viewers = ArPanelOpRelay.selectViewers(Set.of(id(1)), trackers(List.of(list(2, 3), list(3, 4))));
        assertEquals(Set.of(id(2), id(3), id(4)), Set.copyOf(viewers), "de-duplicated across panels");
    }

    @Test
    void editorsAndRelayViewersAreDisjointAndTogetherCoverEveryTracker() {
        // 行为断言：并集 = 全部追踪者 ∪ 编辑者（每人恰好一次——不丢、不重复），交集为空。
        // 没追踪面板的编辑者（5）照旧只收编辑者广播。
        // Behaviour: the union equals every tracker ∪ every editor (each exactly once — nothing
        // lost, nothing duplicated) and the intersection is empty. An editor tracking no panel
        // (5) keeps receiving only the editor broadcast.
        Set<UUID> editors = Set.of(id(1), id(2), id(5));
        List<List<UUID>> panels = List.of(list(1, 2, 3, 6), list(2, 4, 6), list(7));
        List<UUID> relayed = ArPanelOpRelay.selectViewers(editors, trackers(panels));

        Set<UUID> everyone = new java.util.HashSet<>(editors);
        for (List<UUID> p : panels) everyone.addAll(p);
        Set<UUID> union = new java.util.HashSet<>(editors);
        int duplicates = 0;
        for (UUID v : relayed) {
            if (!union.add(v)) duplicates++;
        }
        assertEquals(0, duplicates, "a relayed viewer is never an editor");
        assertEquals(everyone, union, "every tracker and every editor is served by exactly one channel");
        assertEquals(relayed.size(), new java.util.HashSet<>(relayed).size(), "the relay itself never repeats a player");
        assertEquals(Set.of(id(3), id(6), id(4), id(7)), Set.copyOf(relayed), "trackers minus editors");
    }

    @Test
    void noPanelMeansNoRecipients() {
        assertTrue(ArPanelOpRelay.selectViewers(Set.of(id(1)), Set.of()).isEmpty());
    }
}
