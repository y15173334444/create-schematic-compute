package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 读方「上游点亮」的连接门回归锚（2026-12-05 实机缺陷：私有信号输入取到上游标签但
 * 无法连接）：展示面（徽标/引脚文本/线色/编辑面板）取 {@code effective(本地声明,
 * 频道定义)}——上游发布方声明后读方标签已亮；连接门 {@code pinDomainsMatch} 却只看
 * 本地声明表，读方灰槽恒 EMPTY 被拒。修法 = 落线时把「上游点亮」落到本地槽，点亮源
 * 与展示面同源（同图发布方声明 ∨ 频道定义，经 {@link SignalBusPort} 读口）；上游
 * 两源皆空保持灰——暗源拒接是定案（{@code BandAutoDeclareTest}）。
 *
 * <p>Connect-gate regression anchors for the reader-side "upstream lights up"
 * (the 2026-12-05 in-game defect: a private signal input showed the upstream type
 * label yet could not connect out). The display face (badge / pin text / wire tint /
 * edit panel) merges {@code effective(local declaration, channel definition)} — the
 * reader's label lights once the upstream publisher declares; the connect gate
 * {@code pinDomainsMatch} however reads only the local declaration table, so a grey
 * reader slot stayed EMPTY and the wire was refused. The fix lands "upstream lights
 * up" into the local slot at connect time, lit from the same sources the label merges
 * (the same-graph publisher's declaration ∨ the channel definition via the
 * {@link SignalBusPort} read face); with no upstream on either source the pin stays
 * grey — a dark source refuses wires by ruling ({@code BandAutoDeclareTest}).</p>
 */
class PrivateReaderConnectTest {

    /** 全局静态态用完即清（CONTRIBUTING 硬要求）：端口接线与 SignalBus 定义表都复位。
     *  Global static state is cleaned up after use (CONTRIBUTING's hard rule): both the
     *  port wiring and the SignalBus definition table are reset. */
    @AfterEach
    void resetStatics() {
        NodeGraph.setSignalBus(null);
        for (String ch : new String[]{"prc-def-chan", "prc-pub-now", "prc-pub-chip", "prc-pub-conflict"}) {
            io.github.y15173334444.create_schematic_compute.network.SignalBus
                .setPrivateType(ch, PinType.EMPTY);
            io.github.y15173334444.create_schematic_compute.network.SignalBus
                .putVec3(ch, io.github.y15173334444.create_schematic_compute.graph.Vec3f.ZERO);
            io.github.y15173334444.create_schematic_compute.network.SignalBus.put(ch, 0f);
        }
        io.github.y15173334444.create_schematic_compute.network.SignalBus
            .setBandTypes("prc-def-bus", java.util.Map.of());
        FormulaCompute.beginTick();
    }

    private static GraphNode formulaSink(NodeGraph g) {
        var f = g.addNode(NodeType.FORMULA, 200, 0);
        f.formula = "y = a * 2.0\n@output y";
        f.ensureScriptParsed();
        return f;
    }

    @Test
    @DisplayName("a dark (grey) PRIVATE_IN refuses — the downstream gate is a ruling")
    void darkReaderRefuses() {
        var g = new NodeGraph();
        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-dark";
        var f = formulaSink(g);
        assertEquals(PinType.EMPTY, privIn.bandType(0), "a fresh reader is dark");
        assertFalse(g.addConnection(privIn.id, 0, f.id, 0),
            "a dark source refuses wires until the upstream lights it up (BandAutoDeclareTest ruling)");
        assertTrue(g.connections.isEmpty());
    }

    @Test
    @DisplayName("a locally declared PRIVATE_IN connects out")
    void declaredReaderConnects() {
        var g = new NodeGraph();
        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-declared";
        privIn.bandTypes = new java.util.ArrayList<>(List.of(PinType.FLOAT));
        var f = formulaSink(g);
        assertTrue(g.addConnection(privIn.id, 0, f.id, 0), "a declared reader connects out");
    }

    @Test
    @DisplayName("a PRIVATE_IN whose channel definition is published lights up and connects out")
    void readerLightsFromChannelDefinitionAndConnects() {
        // 「获取了上游标签但无法连接」的实机状态：发布方声明已进频道定义（徽标亮），
        // 读方本地槽仍灰——连接必须点亮并放行。
        // The in-game state of "label acquired but cannot connect": the publisher's
        // declaration has landed in the channel definition (the badge shows it) while the
        // reader's local slot is still grey — the connect must light the slot and admit.
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        assertTrue(io.github.y15173334444.create_schematic_compute.network.SignalBus
            .setPrivateType("prc-def-chan", PinType.AUDIO), "the upstream declaration lands");

        var g = new NodeGraph();
        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-def-chan";
        var sink = g.addNode(NodeType.SPEAKER_PLAY, 200, 0);
        assertEquals(PinType.EMPTY, privIn.bandType(0), "the reader's local slot starts grey");
        assertTrue(g.addConnection(privIn.id, 0, sink.id, 0),
            "a definition-lit reader connects out (the label and the gate share one source)");
        assertEquals(PinType.AUDIO, privIn.bandType(0), "the reader's slot lights from the definition");
    }

    @Test
    @DisplayName("a PRIVATE_IN lights up from its same-graph publisher and connects out")
    void readerLightsFromSameGraphPublisherAndConnects() {
        var g = new NodeGraph();
        var src = g.addNode(NodeType.CONST, -200, 0);
        src.params[0] = 5f;
        var privOut = g.addNode(NodeType.PRIVATE_OUT, 0, 100);
        privOut.signalName = "prc-same-graph";
        privOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        assertTrue(g.addConnection(src.id, 0, privOut.id, 0), "publisher wire lands (auto-declares)");
        assertEquals(PinType.FLOAT, privOut.bandType(0), "the publisher's slot declares from the wire");

        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-same-graph";
        var f = formulaSink(g);
        assertTrue(g.addConnection(privIn.id, 0, f.id, 0),
            "the reader lights up from its same-graph publisher and connects out");
        assertEquals(PinType.FLOAT, privIn.bandType(0), "the reader's slot follows the publisher");
    }

    @Test
    @DisplayName("a BUS_IN band with an explicit definition entry lights up and connects out")
    void busBandLightsFromExplicitDefinitionAndConnects() {
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        assertTrue(io.github.y15173334444.create_schematic_compute.network.SignalBus
            .setBandTypes("prc-def-bus", java.util.Map.of("ba", PinType.VEC3)),
            "the upstream band declaration lands");

        var g = new NodeGraph();
        var busIn = g.addNode(NodeType.BUS_IN, 0, 0);
        busIn.signalName = "prc-def-bus";
        busIn.signalBands = new java.util.ArrayList<>(List.of("ba"));
        busIn.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        var sink = g.addNode(NodeType.VEC3_SPLIT, 200, 0);
        assertTrue(g.addConnection(busIn.id, 0, sink.id, 0),
            "a definition-lit band pin connects out");
        assertEquals(PinType.VEC3, busIn.bandType(0), "the band slot lights from the definition");
    }

    @Test
    @DisplayName("an undeclared BUS band stays dark — the FLOAT default is not a declaration")
    void busBandWithoutDeclarationStaysDark() {
        // 频段无声明条目（bandType 的 FLOAT 缺省）不许点亮——「暗源拒接」定案的 BUS 面：
        // 缺省值是读取侧的降级，不是声明。
        // A band with no declaration entry (bandType's FLOAT default) must not light — the
        // BUS face of the dark-source ruling: the read-side default is no declaration.
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);

        var g = new NodeGraph();
        var busIn = g.addNode(NodeType.BUS_IN, 0, 0);
        busIn.signalName = "prc-dark-bus";
        busIn.signalBands = new java.util.ArrayList<>(List.of("ba"));
        busIn.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        var f = formulaSink(g);
        assertFalse(g.addConnection(busIn.id, 0, f.id, 0),
            "no declaration anywhere = dark source (BandAutoDeclareTest ruling)");
        assertEquals(PinType.EMPTY, busIn.bandType(0), "the slot stays grey");
    }

    // ── 发布方声明即刻发布频道定义（徽标不等首次连线）──
    // The publisher's declaration publishes the channel definition at once (the badge
    // never waits for a first connect).

    /** 徽标合并面（NodeRenderer/NodeWireRenderer/EditPanel 同源）：effective(本地声明, 频道定义)。
     *  The badge merge face (one source with NodeRenderer/NodeWireRenderer/EditPanel):
     *  effective(local declaration, channel definition). */
    private static PinType badgeTypeOf(GraphNode reader) {
        return PinType.effective(reader.bandType(0),
            io.github.y15173334444.create_schematic_compute.network.SignalBus
                .privateType(reader.signalName));
    }

    @Test
    @DisplayName("a publisher declaration publishes the channel definition immediately (no eval needed)")
    void publisherDeclarationPublishesTheChannelDefinition() {
        // 实机缺陷（2026-12-05 复验）：PRIVATE_IN 徽标要等首次连线判定才变——声明只落在
        // 发布方槽位与求值时的 BusEval 写入，编辑期（未求值）徽标恒灰；BUS 面没这问题，
        // 因为手势层的 syncBusBands 会乐观写 setBandTypes。
        // In-game defect (2026-12-05 re-verification): the PRIVATE_IN badge waited for the
        // first connect — the declaration only landed in the publisher's slot and in
        // BusEval's eval-time write, so the badge stayed grey while editing (no eval);
        // the BUS face never had this problem because syncBusBands optimistically writes
        // setBandTypes at gesture time.
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        var g = new NodeGraph();
        var src = g.addNode(NodeType.CONST, -200, 0);
        src.params[0] = 5f;
        var privOut = g.addNode(NodeType.PRIVATE_OUT, 0, 100);
        privOut.signalName = "prc-pub-now";
        privOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-pub-now";

        assertTrue(g.addConnection(src.id, 0, privOut.id, 0), "publisher wire lands (auto-declares)");
        assertEquals(PinType.FLOAT, privOut.bandType(0), "the publisher's slot declares from the wire");
        assertEquals(PinType.FLOAT,
            io.github.y15173334444.create_schematic_compute.network.SignalBus.privateType("prc-pub-now"),
            "the declaration publishes the channel definition at once");
        assertEquals(PinType.FLOAT, badgeTypeOf(privIn),
            "the reader's badge lights from the definition without any connect");
    }

    @Test
    @DisplayName("a publisher disconnect greys the channel definition (unconnected ⟺ grey)")
    void publisherDisconnectClearsTheChannelDefinition() {
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        var g = new NodeGraph();
        var src = g.addNode(NodeType.CONST, -200, 0);
        src.params[0] = 5f;
        var privOut = g.addNode(NodeType.PRIVATE_OUT, 0, 100);
        privOut.signalName = "prc-pub-now";
        privOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        assertTrue(g.addConnection(src.id, 0, privOut.id, 0));
        assertEquals(PinType.FLOAT,
            io.github.y15173334444.create_schematic_compute.network.SignalBus.privateType("prc-pub-now"));

        g.removeConnection(src.id, 0, privOut.id, 0);
        assertEquals(PinType.EMPTY,
            io.github.y15173334444.create_schematic_compute.network.SignalBus.privateType("prc-pub-now"),
            "the disconnect greys the definition too (upstream unconnected ⟺ grey)");
    }

    @Test
    @DisplayName("a manual chip declaration on a publisher publishes the definition too")
    void chipDeclarationPublishesTheDefinition() {
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        var g = new NodeGraph();
        var privOut = g.addNode(NodeType.PRIVATE_OUT, 0, 100);
        privOut.signalName = "prc-pub-chip";
        privOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));

        g.setPrivatePinType(privOut, PinType.AUDIO);
        assertEquals(PinType.AUDIO,
            io.github.y15173334444.create_schematic_compute.network.SignalBus.privateType("prc-pub-chip"),
            "the chip declaration is the channel definition — published at once");
    }

    @Test
    @DisplayName("a conflicted publisher defines nothing")
    void conflictedPublisherDefinesNothing() {
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        var g = new NodeGraph();
        var src = g.addNode(NodeType.CONST, -200, 0);
        src.params[0] = 5f;
        var privOut = g.addNode(NodeType.PRIVATE_OUT, 0, 100);
        privOut.signalName = "prc-pub-conflict";
        privOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        privOut.busConflict = true;

        assertTrue(g.addConnection(src.id, 0, privOut.id, 0), "the wire lands on the conflicted node's own slot");
        assertEquals(PinType.EMPTY,
            io.github.y15173334444.create_schematic_compute.network.SignalBus.privateType("prc-pub-conflict"),
            "a conflicted node writes nothing and defines nothing");
    }

    // ── 读方槽位随上游镜像（声明亮 / 断开灰，「手动声明同样清」同款纪律）──
    // The reader's slot mirrors the upstream (lights on declare / greys on dark — the
    // same "manual declarations clear too" discipline as the publisher side).

    @Test
    @DisplayName("the reader's slot mirrors the publisher's declaration at once (no connect needed)")
    void publisherDeclareMirrorsToSameGraphReader() {
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        var g = new NodeGraph();
        var src = g.addNode(NodeType.CONST, -200, 0);
        src.params[0] = 5f;
        var privOut = g.addNode(NodeType.PRIVATE_OUT, 0, 100);
        privOut.signalName = "prc-pub-now";
        privOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-pub-now";

        assertTrue(g.addConnection(src.id, 0, privOut.id, 0), "publisher wire lands");
        assertEquals(PinType.FLOAT, privIn.bandType(0),
            "the reader's slot mirrors the declaration at once (the badge needs no connect)");
    }

    @Test
    @DisplayName("a publisher disconnect greys the same-graph readers too (manual declarations clear alike)")
    void publisherDisconnectGreysSameGraphReaders() {
        // 实机缺陷（2026-12-05）：PRIVATE_OUT 声明改空后 PRIVATE_IN 徽标停在 f32 且还能
        // 连出——读方槽位不随上游回灰。「上游断开一律回灰（手动声明同样清）」延伸到读方。
        // In-game defect (2026-12-05): after the PRIVATE_OUT declaration went empty the
        // PRIVATE_IN badge stayed f32 and still connected out — the reader's slot did not
        // follow the upstream back to grey. "Upstream disconnect always greys (manual
        // declarations clear alike)" extends to readers.
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        var g = new NodeGraph();
        var src = g.addNode(NodeType.CONST, -200, 0);
        src.params[0] = 5f;
        var privOut = g.addNode(NodeType.PRIVATE_OUT, 0, 100);
        privOut.signalName = "prc-pub-now";
        privOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-pub-now";
        var f = formulaSink(g);
        assertTrue(g.addConnection(src.id, 0, privOut.id, 0), "publisher wire lands");
        assertEquals(PinType.FLOAT, privIn.bandType(0), "the reader mirrors the declaration");

        g.removeConnection(src.id, 0, privOut.id, 0);
        assertEquals(PinType.EMPTY, privIn.bandType(0),
            "the reader greys with its upstream (manual declarations clear alike)");
        assertEquals(PinType.EMPTY, badgeTypeOf(privIn), "the badge falls back to grey, not f32");
        assertFalse(g.addConnection(privIn.id, 0, f.id, 0),
            "a reader whose upstream went dark refuses wires (the dark-source ruling)");
    }

    @Test
    @DisplayName("removing the publisher node greys the same-graph readers too")
    void publisherRemovalGreysSameGraphReaders() {
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        var g = new NodeGraph();
        var src = g.addNode(NodeType.CONST, -200, 0);
        src.params[0] = 5f;
        var privOut = g.addNode(NodeType.PRIVATE_OUT, 0, 100);
        privOut.signalName = "prc-pub-now";
        privOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-pub-now";
        var f = formulaSink(g);
        assertTrue(g.addConnection(src.id, 0, privOut.id, 0));
        assertEquals(PinType.FLOAT, privIn.bandType(0));

        g.removeNode(privOut.id);
        assertEquals(PinType.EMPTY, privIn.bandType(0),
            "deleting the publisher greys its readers (departure ⟺ dark)");
        assertFalse(g.addConnection(privIn.id, 0, f.id, 0), "and the reader refuses wires");
    }

    // ── 跨图读方随定义更新（条目 47 残余收口）──
    // Cross-graph readers follow definition updates (entry 47's residual closed).

    @Test
    @DisplayName("a reader's slot follows upstream retypes at connect (cross-graph face)")
    void readerFollowsDefinitionRetypesAtConnect() {
        // 实机（2026-12-05）：跨方块读方首次获取类型后不再随上游改型——点亮只补 EMPTY
        // 槽，改型无路径。落线时上游为实即**跟随改写**（属性跟频道走）。
        // In-game (2026-12-05): a cross-block reader stopped following upstream retypes
        // after its first acquisition — the lighting only filled EMPTY slots, leaving no
        // path for retypes. At connect time a real upstream now rewrites the slot
        // (the property rides the channel).
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        var g = new NodeGraph();
        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-pub-now";
        var sink1 = g.addNode(NodeType.SPEAKER_PLAY, 200, 0);
        var sink2 = g.addNode(NodeType.VEC3_SPLIT, 200, 100);

        assertTrue(io.github.y15173334444.create_schematic_compute.network.SignalBus
            .setPrivateType("prc-pub-now", PinType.AUDIO));
        assertTrue(g.addConnection(privIn.id, 0, sink1.id, 0), "first connect lights AUDIO");
        assertEquals(PinType.AUDIO, privIn.bandType(0));

        assertTrue(io.github.y15173334444.create_schematic_compute.network.SignalBus
            .setPrivateType("prc-pub-now", PinType.VEC3), "the upstream retypes to VEC3");
        assertTrue(g.addConnection(privIn.id, 0, sink2.id, 0),
            "the retype follows at connect (not stuck on the first type)");
        assertEquals(PinType.VEC3, privIn.bandType(0), "the slot tracks the upstream retype");
    }

    @Test
    @DisplayName("lightReadersOfChannel mirrors definition events into the readers")
    void definitionEventsMirrorIntoReaders() {
        // 定义事件面（私有类型包落地）：改型改写、变空回灰——跨图读方的连续镜像入口。
        // The definition-event face (the private-type packet landing): a retype rewrites,
        // an empty greys — the continuous mirror entry for cross-graph readers.
        var g = new NodeGraph();
        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-pub-now";
        privIn.bandTypes = new java.util.ArrayList<>(List.of(PinType.FLOAT));

        g.lightReadersOfChannel("prc-pub-now", PinType.AUDIO);
        assertEquals(PinType.AUDIO, privIn.bandType(0), "a definition event rewrites the slot");
        g.lightReadersOfChannel("prc-pub-now", PinType.EMPTY);
        assertEquals(PinType.EMPTY, privIn.bandType(0), "an empty definition greys the reader");
    }

    @Test
    @DisplayName("clientTick follows definition stamps into the current graph (source lock)")
    void clientTickFollowsDefinitionStamps() throws Exception {
        // 实机（2026-12-05）：跨方块「连过线的不随上游改型」——类型包镜像只扫当时开着的
        // 编辑器；戳跟随落在 clientTick（与开哪个编辑器解耦、无事件不动手动声明）。
        // In-game (2026-12-05): cross-block "connected ones don't follow retypes" — the
        // type-packet mirror only swept the then-open editor; the stamp follow lives in
        // clientTick (decoupled from the open editor; no event never touches manual chips).
        var src = java.nio.file.Path.of(
            "src", "main", "java", "io", "github", "y15173334444", "create_schematic_compute",
            "client", "editor", "GraphEditor.java");
        String t = java.nio.file.Files.readString(src);
        assertTrue(t.contains("followUpstreamTypeChanges();"),
            "clientTick drives the upstream follow");
        assertTrue(t.contains("privateTypeStamp(n.signalName)"),
            "the follow is stamp-delta gated");
    }

    @Test
    @DisplayName("a reader slot retype cuts mismatched wires (type legality wins)")
    void readerRetypeCutsMismatchedWires() {
        // 实机（2026-12-05）：私有改型后不裁线也不清值（总线无此问题）——总线的改型走
        // reconcileBands 的「类型换段重绑 + 对端不匹配剪除」，私有镜像只写槽。裁线后
        // 下游读默认值 = 清值（同总线可观测行为）。
        // In-game (2026-12-05): a private retype neither cut wires nor cleared values
        // (BUS has no such problem) — the BUS retype rides reconcileBands' type-segment
        // rebind + mismatched-peer prune, while the private mirror only wrote the slot.
        // After the cut the downstream reads defaults = the value clears (the BUS-visible
        // behaviour).
        var g = new NodeGraph();
        var privIn = g.addNode(NodeType.PRIVATE_IN, 0, 0);
        privIn.signalName = "prc-pub-now";
        privIn.bandTypes = new java.util.ArrayList<>(List.of(PinType.FLOAT));
        var f = formulaSink(g);
        assertTrue(g.addConnection(privIn.id, 0, f.id, 0), "the FLOAT wire lands");
        assertEquals(1, g.connections.size());

        g.lightReadersOfChannel("prc-pub-now", PinType.AUDIO);
        assertEquals(PinType.AUDIO, privIn.bandType(0), "the slot follows the retype");
        assertEquals(0, g.connections.size(),
            "the FLOAT sink's wire is cut (type legality wins over keeping wires)");
    }

    @Test
    @DisplayName("type-leave clears the stale carrier (the v3 probe residue)")
    void typeChangeClearsStaleCarriers() {
        // 实机（2026-12-05）：跨方块把 v3 改空后探针残留 32，f32 无残余——putVec3 侧道在
        // 型走后无人再写也无人清；浮点载体每 tick 被重写所以干净。「型走值清」。
        // In-game (2026-12-05): a cross-block v3→empty left probe residue 32 while f32
        // left none — the putVec3 side channel is never rewritten after the type leaves
        // and never cleared; the float carrier is rewritten every tick. "Clear on
        // type-leave".
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        var g = new NodeGraph();
        var src = g.addNode(NodeType.CONST, -200, 0);
        src.params[0] = 5f;
        var privOut = g.addNode(NodeType.PRIVATE_OUT, 0, 100);
        privOut.signalName = "prc-pub-now";
        privOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        // 残留：上个型时代留下的 v3 值与浮点值。
        // Residue: the v3 and float values left over from an earlier type era.
        io.github.y15173334444.create_schematic_compute.network.SignalBus
            .putVec3("prc-pub-now", new io.github.y15173334444.create_schematic_compute.graph.Vec3f(0f, 32f, 0f));
        io.github.y15173334444.create_schematic_compute.network.SignalBus.put("prc-pub-now", 5f);

        // 声明 FLOAT：v3 载体（非当前型）应被清，浮点载体（当前型）保留。
        // Declaring FLOAT clears the v3 carrier (not the current type) and keeps the float.
        assertTrue(g.addConnection(src.id, 0, privOut.id, 0), "the publisher wire lands (declares FLOAT)");
        var v = io.github.y15173334444.create_schematic_compute.network.SignalBus.getVec3("prc-pub-now");
        assertTrue(v == null || (v.x() == 0f && v.y() == 0f && v.z() == 0f),
            "the stale v3 value is cleared on type-leave");
        assertEquals(5f, io.github.y15173334444.create_schematic_compute.network.SignalBus.get("prc-pub-now"),
            "the current carrier's value is untouched");

        // 改型 VEC3：浮点载体清、v3 保留（下一拍求值照常写新值）。
        // Retyping to VEC3 clears the float carrier and keeps the v3 one.
        io.github.y15173334444.create_schematic_compute.network.SignalBus
            .putVec3("prc-pub-now", new io.github.y15173334444.create_schematic_compute.graph.Vec3f(1f, 2f, 3f));
        g.setPrivatePinType(privOut, PinType.VEC3);
        assertEquals(0f, io.github.y15173334444.create_schematic_compute.network.SignalBus.get("prc-pub-now"),
            "the stale float is cleared when the type leaves FLOAT");
        var kept = io.github.y15173334444.create_schematic_compute.network.SignalBus.getVec3("prc-pub-now");
        assertTrue(kept != null && kept.x() == 1f && kept.y() == 2f && kept.z() == 3f,
            "the current carrier's value survives the retype");
    }

    @Test
    @DisplayName("the eval write side clears the stale carrier (the in-scope face)")
    void evalWriteClearsStaleCarriers() {
        // 实机二进（2026-12-05）：事件面清值落在**无作用域**键空间，求值读写走维度作用域
        // 键空间——清值够不着读的那一份，残值依旧。清值随求值写侧每拍幂等落地。
        // Second in-game round (2026-12-05): the event-face clear landed in the
        // **unscoped** keyspace while the eval reads and writes the dimension-scoped one —
        // the clear never reached the keyspace being read and the residue stayed. The clear
        // now lands idempotently with the eval's write side every tick.
        var sb = io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT;
        NodeGraph.setSignalBus(sb);
        var g = new NodeGraph();
        var src = g.addNode(NodeType.CONST, -200, 0);
        src.params[0] = 5f;
        var privOut = g.addNode(NodeType.PRIVATE_OUT, 0, 100);
        privOut.signalName = "prc-pub-now";
        privOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY));
        assertTrue(g.addConnection(src.id, 0, privOut.id, 0), "declares FLOAT");
        io.github.y15173334444.create_schematic_compute.network.SignalBus
            .putVec3("prc-pub-now", new io.github.y15173334444.create_schematic_compute.graph.Vec3f(0f, 32f, 0f));

        var ev = new GraphEvaluator(g);
        ev.setSignalBus(sb); // 求值器端口也要接线（EvalContext 缺省 NOOP）/ wire the evaluator's port too
        FormulaCompute.beginTick();
        ev.evaluate(List.of(), java.util.Map.of(), 0.05f, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        var v = io.github.y15173334444.create_schematic_compute.network.SignalBus.getVec3("prc-pub-now");
        assertTrue(v == null || (v.x() == 0f && v.y() == 0f && v.z() == 0f),
            "the eval's write side zeroes the carrier the type left");
        assertEquals(5f, io.github.y15173334444.create_schematic_compute.network.SignalBus.get("prc-pub-now"),
            "the current carrier carries the evaluated value");
    }
}
