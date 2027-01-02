package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.network.AudioBands;
import io.github.y15173334444.create_schematic_compute.network.SignalBus;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 音频节点求值测试：MUSIC→AMP→BUS_OUT 发布音频，CHANNEL 拆分声道，SPEAKER_PLAY 直通播放。
 * Audio-node evaluation tests. MUSIC→AMP→BUS_OUT publishes audio, CHANNEL splits channels,
 * and SPEAKER_PLAY forwards the input to the sink.
 */
class AudioNodesEvalTest {

    private static final float DT = 0.1f; // tempo 1000 (10 t/s) ⇒ delta 1.0 NBS tick
    private static final String MIX_KEY = AudioBands.bandKey("B", "mix");

    @AfterEach void cleanup() { AudioBands.clear(); SignalBus.clear(); }

    private record Fixture(NodeGraph graph, GraphEvaluator ev, GraphNode music, GraphNode amp,
                           GraphNode busOut, Map<Long, MusicTransport> transports) {}

    private static GraphNode audioBus(NodeGraph g, int x, String channel, String... bands) {
        GraphNode out = g.addNode(NodeType.BUS_OUT, x, 0);
        out.signalName = channel;
        g.reconcileBands(out, List.of(bands), Collections.nCopies(bands.length, PinType.AUDIO));
        return out;
    }

    /** 发布到频道 B 的 mix 频段。 / Publish to the mix band of channel B. */
    private Fixture build(NbsSong song, float gain) {
        NodeGraph g = new NodeGraph();
        GraphNode constPlay = g.addNode(NodeType.CONST, 0, 0);
        constPlay.params[0] = 1f;
        GraphNode music = g.addNode(NodeType.MUSIC, 100, 0);
        music.song = song;
        GraphNode amp = g.addNode(NodeType.AMP, 200, 0);
        amp.params[0] = gain;
        GraphNode busOut = audioBus(g, 300, "B", "mix");

        assertTrue(g.addConnection(constPlay.id, 0, music.id, 0));
        assertTrue(g.addConnection(music.id, 0, amp.id, 0));
        assertTrue(g.addConnection(amp.id, 0, busOut.id, 0));

        Map<Long, MusicTransport> transports = new HashMap<>();
        GraphEvaluator ev = new GraphEvaluator(g);
        ev.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev.restoreSubState(new RuntimeState());
        ev.setAudioTransports(transports);
        ev.setAudioHostPos(new BlockPos(0, 0, 0));
        return new Fixture(g, ev, music, amp, busOut, transports);
    }

    private static NbsSong song(int... keys) {
        NbsSong s = new NbsSong();
        s.tempo = 1000;
        int tick = 0;
        for (int k : keys) s.putNote(tick++, 0, 2, k, 100, 100, 0);
        return s;
    }

    @Test
    @DisplayName("链路发布：MUSIC 展开 → AMP 增益 → 频段音源 / chain publishes a gain-scaled source")
    void chainPublishes() {
        Fixture f = build(song(45), 2f);
        f.ev().evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        assertEquals(PinType.AUDIO, SignalBus.bandType("B", "mix"));
        assertSame(AudioRef.EMPTY, AudioBands.get(AudioBands.bandKey("B", "B"), 0L),
            "only the configured mix band should receive the audio");
        var events = AudioBands.get(MIX_KEY, 0L).events();
        assertEquals(1, events.size());
        assertEquals(45, events.get(0).key());
        assertEquals(2f, AudioBands.get(MIX_KEY, 0L).gain(), 1e-6, "AMP gain applied to the source chain");
    }

    @Test
    @DisplayName("边沿去重：play 保持高电平不重播 / a held-high play does not restart each tick")
    void edgeDedupNoRestart() {
        Fixture f = build(song(40, 50), 1f);
        var seat = new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0);
        f.ev().evaluate(List.of(), Map.of(), DT, seat);
        var evs = AudioBands.get(MIX_KEY, 0L).events();
        assertEquals(2, evs.size(), "ticks 0-1 both fire within the pre-roll window");
        assertEquals(40, evs.get(0).key(), "tick 0 first");
        assertEquals(50, evs.get(1).key(), "tick 1 pre-rolled with its target time");
        f.ev().evaluate(List.of(), Map.of(), DT, seat);
        assertTrue(AudioBands.get(MIX_KEY, 0L).events().isEmpty(),
            "held-high play neither restarts nor re-fires pre-rolled ticks");
    }

    @Test
    @DisplayName("seek 值变化即当帧快照跳转（含首次给值）/ a seek value change snapshots a jump that frame")
    void seekValueChangeJumps() {
        Fixture f = build(song(40, 50), 1f);
        f.music().song = new NbsSong();
        f.music().song.tempo = 1000;
        f.music().song.putNote(0, 0, 2, 40, 100, 100, 0);
        f.music().song.putNote(5, 0, 2, 50, 100, 100, 0);
        GraphNode seek = f.graph().addNode(NodeType.CONST, -100, 100);
        seek.params[0] = 5f;
        assertTrue(f.graph().addConnection(seek.id, 0, f.music().id, 2)); // seek 引脚

        var seat = new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0);
        f.ev().evaluate(List.of(), Map.of(), DT, seat);
        var events = AudioBands.get(MIX_KEY, 0L).events();
        assertEquals(1, events.size(), "only the tick-5 note fires (tick 0 skipped by the seek)");
        assertEquals(50, events.get(0).key());
        // seek 值保持不变 → 不再跳转，正常前进到 tick 6（无音符 → 空事件）
        f.ev().evaluate(List.of(), Map.of(), DT, seat);
        assertTrue(AudioBands.get(MIX_KEY, 0L).events().isEmpty(), "held seek value must not re-jump");
    }

    @Test
    @DisplayName("BUS_IN 分支门控：频段声明类型决定读哪个载体 / the BUS_IN branch follows the band's declared type")
    void busInAudioBranchGating() {
        NodeGraph g = new NodeGraph();
        // 频段声明 AUDIO → 只能接音频脚（严格类型匹配）/ declared AUDIO wires only to audio pins
        GraphNode busIn = g.addNode(NodeType.BUS_IN, 0, 0);
        busIn.signalName = "B";
        busIn.signalBands = new ArrayList<>(List.of("ba"));
        busIn.bandTypes = new ArrayList<>(List.of(PinType.AUDIO));
        GraphNode amp = g.addNode(NodeType.AMP, 100, 0);       // AMP 音频入 = AUDIO
        assertTrue(g.addConnection(busIn.id, 0, amp.id, 0), "declared AUDIO band wires to an audio pin");

        // 频段声明 FLOAT → 只能接浮点脚 / declared FLOAT wires only to float pins
        GraphNode busIn2 = g.addNode(NodeType.BUS_IN, 0, 100);
        busIn2.signalName = "B";
        busIn2.signalBands = new ArrayList<>(List.of("bb"));
        GraphNode add = g.addNode(NodeType.ADD, 200, 0);       // ADD 输入 = FLOAT
        assertTrue(g.addConnection(busIn2.id, 0, add.id, 0), "declared FLOAT band wires to a float pin");

        // 严格匹配：类型不合的接线拒绝（对端音频脚空闲，拒绝只能来自类型）/ strict matching:
        // mismatched types are refused (the audio pin is free, so only the type can refuse)
        GraphNode amp2 = g.addNode(NodeType.AMP, 300, 0);
        assertFalse(g.addConnection(busIn2.id, 0, amp2.id, 0), "a FLOAT band must not wire into an audio pin");
        GraphNode busIn3 = g.addNode(NodeType.BUS_IN, 0, 200);
        busIn3.signalName = "B";
        busIn3.signalBands = new ArrayList<>(List.of("bc"));
        busIn3.bandTypes = new ArrayList<>(List.of(PinType.AUDIO));
        assertFalse(g.addConnection(busIn3.id, 0, add.id, 1), "an AUDIO band must not wire into a float pin");
    }

    @Test
    @DisplayName("增益钳 0..4 / gain is clamped to 0..4")
    void gainClamped() {
        Fixture f = build(song(45), 10f);
        f.ev().evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        assertEquals(4f, AudioBands.get(MIX_KEY, 0L).gain(), 1e-6);
    }

    @Test
    @DisplayName("MUSIC 输出：playing/tick/done / MUSIC outputs playing/tick/done")
    void musicOutputs() {
        Fixture f = build(song(40, 50, 60), 1f);
        f.ev().evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        assertEquals(1f, f.ev().getNodeOutput(f.music().id, 1), 0.001f, "playing=1 (mid-song)");
        assertEquals(0f, f.ev().getNodeOutput(f.music().id, 4), 0.001f, "no done pulse mid-song");
    }

    @Test
    @DisplayName("SPEAKER_PLAY 恒等直通：不二次选路（拆分归上游 CHANNEL）/ SPEAKER_PLAY passes through identically - no consumer-side re-picking")
    void speakerPlayPassthrough() {
        NbsSong s = new NbsSong();
        s.tempo = 1000;
        s.putNote(0, 0, 2, 40, 100, 0, 0);     // 全左
        s.putNote(0, 1, 2, 50, 100, 150, 0);   // 偏右
        Fixture f = build(s, 1f);
        GraphNode play = f.graph().addNode(NodeType.SPEAKER_PLAY, 400, 0);
        assertTrue(f.graph().addConnection(f.amp().id, 0, play.id, 0));

        List<NoteEvent> got = new ArrayList<>();
        f.ev().setSpeakerSink((events, gain) -> got.addAll(events));
        f.ev().evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        // 直通：全部事件原样到达 sink（声道拆分是上游 CHANNEL 的职责，发布方拆好后
        // 每路一个频道；音响图哑终端 playback）。
        // Passthrough: every event reaches the sink untouched (splitting is the upstream
        // CHANNEL's job - one band per channel; the speaker graph is a dumb terminal).
        assertEquals(2, got.size());
        assertEquals(40, got.get(0).key());
        assertEquals(50, got.get(1).key());
        assertEquals(1f, got.get(0).gain(), 1e-6);
        assertEquals(1f, got.get(1).gain(), 1e-6, "no channel weighting at the sink");
    }

    @Test
    @DisplayName("AMP 力度曲线：按力度塑形（x=实例音量），链上标量后叠加 / AMP dynamics curve shapes by loudness (x = instance volume); the chain scalar applies after")
    void ampDynamicsCurve() {
        NbsSong s = new NbsSong();
        s.tempo = 1000;
        s.putNote(0, 0, 2, 45, 100, 0, 0);  // 力度 100 → 实例音量 1.0
        s.putNote(1, 0, 2, 47, 50, 0, 0);   // 力度 50 → 实例音量 0.5
        Fixture f = build(s, 2f);             // AMP 标量 2（曲线后叠加）
        f.amp().curveX = new float[]{0f, 0.5f, 1f};
        f.amp().curveY = new float[]{0f, 0.2f, 0.9f}; // 非比例曲线：0.5→0.2、1.0→0.9
        f.ev().evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        var ref = AudioBands.get(MIX_KEY, 0L);
        assertEquals(2, ref.events().size());
        assertEquals(0.9f, ref.events().get(0).instanceVolume(), 1e-6, "curve(1.0) = 0.9");
        assertEquals(0.2f, ref.events().get(1).instanceVolume(), 1e-6,
            "curve(0.5) = 0.2 —— 曲线看到的是音符力度而非常数增益（x 取 instanceVolume）");
        assertEquals(2f, ref.gain(), 1e-6, "the chain scalar rides the ref, applied after the curve");
    }

    @Test
    @DisplayName("WSHAPE：曲线入整形链随引用流动，事件原样 / WSHAPE: the curve joins the ref's chain, events pass untouched")
    void wshapePassthrough() {
        Fixture f = build(song(45), 1f);
        GraphNode ws = f.graph().addNode(NodeType.WSHAPE, 350, 0);
        ws.curveX = new float[]{0f, 1f};
        ws.curveY = new float[]{0f, 2f};   // y=2x：客户端逐样本应用，服务端事件不动
        f.graph().removeConnectionsIf(c -> c.toId == f.busOut().id);
        assertTrue(f.graph().addConnection(f.amp().id, 0, ws.id, 0));
        assertTrue(f.graph().addConnection(ws.id, 0, f.busOut().id, 0));
        f.ev().evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        var ref = AudioBands.get(MIX_KEY, 0L);
        assertEquals(1, ref.events().size());
        assertEquals(1f, ref.events().get(0).gain(), 1e-6,
            "shaping is client-side; events pass through untouched");
        assertEquals(1f, ref.gain(), 1e-6);
        assertEquals(1, ref.waveCurves().size(), "the curve rides the ref into the band table");
        var c = ref.waveCurves().get(0);
        assertArrayEquals(new float[]{0f, 1f}, c.xs(), 1e-6f);
        assertArrayEquals(new float[]{0f, 2f}, c.ys(), 1e-6f, "the points carry the curve (y=2x)");
    }

    @Test
    @DisplayName("WSHAPE 恒等曲线 = 真旁路（链上无整形）/ WSHAPE identity curve is a true bypass")
    void wshapeIdentityBypass() {
        Fixture f = build(song(45), 1f);
        GraphNode ws = f.graph().addNode(NodeType.WSHAPE, 350, 0);
        ws.curveX = new float[]{0f, 1f};
        ws.curveY = new float[]{0f, 1f};   // 恒等（新建默认即此）：不入链、不进包
        f.graph().removeConnectionsIf(c -> c.toId == f.busOut().id);
        assertTrue(f.graph().addConnection(f.amp().id, 0, ws.id, 0));
        assertTrue(f.graph().addConnection(ws.id, 0, f.busOut().id, 0));
        f.ev().evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        var ref = AudioBands.get(MIX_KEY, 0L);
        assertEquals(1, ref.events().size());
        assertTrue(ref.waveCurves().isEmpty(),
            "identity = bypass: nothing rides the ref, identical to not having the node");
    }

    @Test
    @DisplayName("WSHAPE → CHANNEL：曲线链穿过拆分节点不丢失 / WSHAPE through CHANNEL: the chain survives the split")
    void wshapeCurveSurvivesChannel() {
        NbsSong s = new NbsSong();
        s.tempo = 1000;
        s.putNote(0, 0, 2, 45, 100, 100, 0);
        Fixture f = build(s, 1f);
        GraphNode ws = f.graph().addNode(NodeType.WSHAPE, 350, 0);
        ws.curveX = new float[]{0f, 1f};
        ws.curveY = new float[]{0f, 2f};
        GraphNode ch = f.graph().addNode(NodeType.CHANNEL, 400, 0); // 默认 STEREO → l/r
        ch.ensureChannelBands();             // 派生布局引脚表 / derive the layout pin table
        // 增益后加入整形和左声道拆分。 / Insert WSHAPE and the left CHANNEL output after AMP.
        f.graph().removeConnectionsIf(c -> c.toId == f.busOut().id);
        assertTrue(f.graph().addConnection(f.amp().id, 0, ws.id, 0));
        assertTrue(f.graph().addConnection(ws.id, 0, ch.id, 0));
        assertTrue(f.graph().addConnection(ch.id, 0, f.busOut().id, 0));
        f.ev().evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        var ref = AudioBands.get(MIX_KEY, 0L);
        assertEquals(1, ref.events().size(), "only the l-channel notes reach the mix band");
        assertEquals(1, ref.waveCurves().size(), "the chain survives CHANNEL's per-channel re-wrap");
        assertEquals(2f, ref.waveCurves().get(0).ys()[1], 1e-6);
    }

    @Test
    @DisplayName("私有频段音频：声明 AUDIO 后发布 → 读取 / private band audio: declare AUDIO, publish, read")
    void privateBandAudio() {
        // 图 1：MUSIC→AMP→PRIVATE_OUT("px")——频道声明 AUDIO 后音频线才可接入
        NodeGraph g1 = new NodeGraph();
        GraphNode constPlay1 = g1.addNode(NodeType.CONST, 0, 0);
        constPlay1.params[0] = 1f;
        GraphNode music = g1.addNode(NodeType.MUSIC, 100, 0);
        music.song = song(45);
        GraphNode amp = g1.addNode(NodeType.AMP, 200, 0);
        amp.params[0] = 1f;
        GraphNode pout = g1.addNode(NodeType.PRIVATE_OUT, 300, 0);
        pout.signalName = "px";
        pout.bandTypes = new ArrayList<>(List.of(PinType.AUDIO));
        assertTrue(g1.addConnection(constPlay1.id, 0, music.id, 0));
        assertTrue(g1.addConnection(music.id, 0, amp.id, 0));
        assertTrue(g1.addConnection(amp.id, 0, pout.id, 0), "audio wire into an AUDIO-declared PRIVATE_OUT");

        GraphEvaluator ev1 = new GraphEvaluator(g1);
        ev1.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev1.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev1.restoreSubState(new RuntimeState());
        ev1.setAudioTransports(new HashMap<>());
        ev1.setAudioHostPos(new BlockPos(0, 0, 0));
        ev1.evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        // 图 2 通过私有频道游标读取 px，再发到 rx 的 monitor 频段。
        // Graph 2 reads px via the private consumer cursor and republishes on rx's monitor band.
        NodeGraph g2 = new NodeGraph();
        GraphNode pin = g2.addNode(NodeType.PRIVATE_IN, 0, 0);
        pin.signalName = "px";
        pin.bandTypes = new ArrayList<>(List.of(PinType.AUDIO));
        GraphNode out = audioBus(g2, 100, "rx", "monitor");
        assertTrue(g2.addConnection(pin.id, 0, out.id, 0), "AUDIO-declared PRIVATE_IN wire into an audio pin");

        GraphEvaluator ev2 = new GraphEvaluator(g2);
        ev2.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev2.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev2.restoreSubState(new RuntimeState());
        ev2.setAudioTransports(new HashMap<>());
        ev2.setAudioHostPos(new BlockPos(0, 0, 0));
        ev2.evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        var events = AudioBands.get(AudioBands.bandKey("rx", "monitor"), 0L).events();
        assertEquals(1, events.size(), "the note crosses the private band end to end");
        assertEquals(45, events.get(0).key());
    }

    @Test
    @DisplayName("频段声明类型：BUS_OUT 把声明写入 SignalBus / band declared types: BUS_OUT pushes its declarations")
    void bandAudioFlagsPublished() {
        NodeGraph g = new NodeGraph();
        GraphNode constPlay = g.addNode(NodeType.CONST, 0, 0);
        constPlay.params[0] = 1f;
        GraphNode music = g.addNode(NodeType.MUSIC, 100, 0);
        music.song = song(45);
        GraphNode busOut = g.addNode(NodeType.BUS_OUT, 200, 0);
        busOut.signalName = "fb";
        busOut.signalBands = new ArrayList<>(List.of("ba", "bb"));
        busOut.bandTypes = new ArrayList<>(List.of(PinType.AUDIO, PinType.FLOAT));
        assertTrue(g.addConnection(constPlay.id, 0, music.id, 0));
        assertTrue(g.addConnection(music.id, 0, busOut.id, 0), "MUSIC feeds band ba (declared audio)");

        GraphEvaluator ev = new GraphEvaluator(g);
        ev.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev.restoreSubState(new RuntimeState());
        ev.setAudioTransports(new HashMap<>());
        ev.setAudioHostPos(new BlockPos(0, 0, 0));
        ev.evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        assertEquals(PinType.AUDIO, SignalBus.bandType("fb", "ba"), "band ba is declared audio");
        assertEquals(PinType.FLOAT, SignalBus.bandType("fb", "bb"), "band bb is declared float");
        int stamp = SignalBus.bandTypeStamp("fb");

        // 改声明（ba → FLOAT）后再求值：类型翻转、版本自增（宿主推送据此重发）
        // Re-declare (ba → FLOAT) and re-evaluate: the type flips and the version moves.
        g.reconcileBands(busOut, List.of("ba", "bb"), List.of(PinType.FLOAT, PinType.FLOAT));
        ev.evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        assertEquals(PinType.FLOAT, SignalBus.bandType("fb", "ba"), "the declaration rules");
        assertTrue(SignalBus.bandTypeStamp("fb") > stamp,
            "the definition version moved so hosts push the new definition");
    }

    @Test
    @DisplayName("频段隔离：BUS_IN 按频段读各自的音频键 / per-band isolation: BUS_IN reads each band's own key")
    void busInPerBandIsolation() {
        // 发布方：MUSIC→BUS_OUT("fb") 的 ba（声明音频）；bb 声明浮点
        NodeGraph g1 = new NodeGraph();
        GraphNode constPlay = g1.addNode(NodeType.CONST, 0, 0);
        constPlay.params[0] = 1f;
        GraphNode music = g1.addNode(NodeType.MUSIC, 100, 0);
        music.song = song(45);
        GraphNode busOut = g1.addNode(NodeType.BUS_OUT, 200, 0);
        busOut.signalName = "fb";
        busOut.signalBands = new ArrayList<>(List.of("ba", "bb"));
        busOut.bandTypes = new ArrayList<>(List.of(PinType.AUDIO, PinType.FLOAT));
        assertTrue(g1.addConnection(constPlay.id, 0, music.id, 0));
        assertTrue(g1.addConnection(music.id, 0, busOut.id, 0));

        GraphEvaluator ev1 = new GraphEvaluator(g1);
        ev1.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev1.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev1.restoreSubState(new RuntimeState());
        ev1.setAudioTransports(new HashMap<>());
        ev1.setAudioHostPos(new BlockPos(0, 0, 0));
        ev1.evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        // 订阅方只转发 ba 的音频，bb 不接。 / Forward only ba's audio and leave bb unwired.
        NodeGraph g2 = new NodeGraph();
        GraphNode busIn = g2.addNode(NodeType.BUS_IN, 0, 0);
        busIn.signalName = "fb";
        busIn.signalBands = new ArrayList<>(List.of("ba", "bb"));
        busIn.bandTypes = new ArrayList<>(List.of(PinType.AUDIO, PinType.FLOAT));
        GraphNode rx = audioBus(g2, 100, "rx", "monitor");
        assertTrue(g2.addConnection(busIn.id, 0, rx.id, 0), "band ba wired to an audio consumer");

        GraphEvaluator ev2 = new GraphEvaluator(g2);
        ev2.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev2.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev2.restoreSubState(new RuntimeState());
        ev2.setAudioTransports(new HashMap<>());
        ev2.setAudioHostPos(new BlockPos(0, 0, 0));
        ev2.evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        var events = AudioBands.get(AudioBands.bandKey("rx", "monitor"), 0L).events();
        assertEquals(1, events.size(), "band ba's note arrives through the subscriber");
        assertEquals(45, events.get(0).key());
    }

    @Test
    @DisplayName("5.1 布局求值：六个声道各走各的频段 / 5.1 evaluation: six channels route to their own bands")
    void surround51Routing() {
        NbsSong s = new NbsSong();
        s.tempo = 1000;
        s.putNote(0, 0, 0, 45, 100, 0, 0);     // 极左 harp
        s.putNote(0, 1, 0, 46, 100, 100, 0);   // 中心 harp
        s.putNote(0, 2, 0, 47, 100, 200, 0);   // 极右 harp
        s.putNote(0, 3, 1, 48, 100, 100, 0);   // bass 乐器
        s.putNote(0, 4, 0, 20, 100, 100, 0);   // 低键 harp（key<24）

        NodeGraph g = new NodeGraph();
        GraphNode constPlay = g.addNode(NodeType.CONST, 0, 0);
        constPlay.params[0] = 1f;
        GraphNode music = g.addNode(NodeType.MUSIC, 100, 0);
        music.song = s;
        GraphNode ch = g.addNode(NodeType.CHANNEL, 200, 0);
        ch.params[0] = (float) ChannelLayout.SURROUND_5_1;
        ch.ensureChannelBands();
        String[] pinNames = ch.signalBands.toArray(new String[0]);
        assertArrayEquals(new String[]{"l", "r", "c", "sub", "ls", "rs"}, pinNames);

        GraphNode out = audioBus(g, 300, "surround", pinNames);
        assertTrue(g.addConnection(constPlay.id, 0, music.id, 0));
        assertTrue(g.addConnection(music.id, 0, ch.id, 0));
        for (int i = 0; i < pinNames.length; i++) {
            assertTrue(g.addConnection(ch.id, i, out.id, i));
            assertEquals(PinId.format(PinType.AUDIO, pinNames[i]), out.inputPinId(i));
        }

        GraphEvaluator ev = new GraphEvaluator(g);
        ev.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev.restoreSubState(new RuntimeState());
        ev.setAudioTransports(new HashMap<>());
        ev.setAudioHostPos(new BlockPos(0, 0, 0));
        ev.evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));

        // l：极左全增益；中心/右侧在 LCR 下权重 0 不进
        var l = AudioBands.get(AudioBands.bandKey("surround", "l"), 0L).events();
        assertEquals(1, l.size()); assertEquals(45, l.get(0).key()); assertEquals(1f, l.get(0).gain(), 1e-6);
        // r：极右全增益
        var r = AudioBands.get(AudioBands.bandKey("surround", "r"), 0L).events();
        assertEquals(1, r.size()); assertEquals(47, r.get(0).key()); assertEquals(1f, r.get(0).gain(), 1e-6);
        // 中置接收三个声像居中的音符，含低音。 / The center band includes all three centered notes, including bass.
        var c = AudioBands.get(AudioBands.bandKey("surround", "c"), 0L).events();
        assertEquals(3, c.size());
        // sub：bass 乐器 + 低键，与 pan 无关
        var sub = AudioBands.get(AudioBands.bandKey("surround", "sub"), 0L).events();
        assertEquals(2, sub.size());
        // 左右环绕各只收到对应一侧的音符。 / Each surround band receives only its own side's note.
        var ls = AudioBands.get(AudioBands.bandKey("surround", "ls"), 0L).events();
        var rs = AudioBands.get(AudioBands.bandKey("surround", "rs"), 0L).events();
        assertEquals(1, ls.size());
        assertEquals(45, ls.get(0).key());
        assertEquals(1, rs.size());
        assertEquals(47, rs.get(0).key());
    }

    @Test
    @DisplayName("私有频道定义：声明类型即频道属性（引脚类型变换的属性源）/ the channel definition follows the declared type")
    void privateChannelDefinitionFollowsPeerDomain() {
        // 声明 AUDIO：MUSIC→AMP→PRIVATE_OUT("pd") → 频道定义为音频
        NodeGraph g1 = new NodeGraph();
        GraphNode constPlay = g1.addNode(NodeType.CONST, 0, 0);
        constPlay.params[0] = 1f;
        GraphNode music = g1.addNode(NodeType.MUSIC, 100, 0);
        music.song = song(45);
        GraphNode amp = g1.addNode(NodeType.AMP, 200, 0);
        amp.params[0] = 1f;
        GraphNode pout = g1.addNode(NodeType.PRIVATE_OUT, 300, 0);
        pout.signalName = "pd";
        pout.bandTypes = new ArrayList<>(List.of(PinType.AUDIO));
        assertTrue(g1.addConnection(constPlay.id, 0, music.id, 0));
        assertTrue(g1.addConnection(music.id, 0, amp.id, 0));
        assertTrue(g1.addConnection(amp.id, 0, pout.id, 0));
        GraphEvaluator ev1 = new GraphEvaluator(g1);
        ev1.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev1.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev1.restoreSubState(new RuntimeState());
        ev1.setAudioTransports(new HashMap<>());
        ev1.setAudioHostPos(new BlockPos(0, 0, 0));
        ev1.evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        assertEquals(PinType.AUDIO, SignalBus.privateType("pd"), "the declaration defines the channel as audio");

        // 声明 FLOAT（缺省）：CONST→PRIVATE_OUT("pf") → 频道定义为浮点
        NodeGraph g2 = new NodeGraph();
        GraphNode c = g2.addNode(NodeType.CONST, 0, 0);
        c.params[0] = 5f;
        GraphNode pout2 = g2.addNode(NodeType.PRIVATE_OUT, 100, 0);
        pout2.signalName = "pf";
        assertTrue(g2.addConnection(c.id, 0, pout2.id, 0));
        GraphEvaluator ev2 = new GraphEvaluator(g2);
        ev2.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev2.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev2.restoreSubState(new RuntimeState());
        ev2.setAudioTransports(new HashMap<>());
        ev2.setAudioHostPos(new BlockPos(0, 0, 0));
        ev2.evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        assertEquals(PinType.FLOAT, SignalBus.privateType("pf"), "the declaration defines the channel as float");
        assertEquals(5f, SignalBus.get("pf"), 1e-6);
    }

    @Test
    @DisplayName("频道定义按维度隔离，私有和总线音频可跨维度冲突 / Audio conflicts span dimensions, declarations do not")
    void audioConflictsAcrossDimensionsUseThePrivateNameOrTheFullBandKey() {
        var first = build(song(45), 1f);
        var second = build(song(50), 1f);
        second.ev().setAudioHostPos(new BlockPos(1, 0, 0));
        // 两台设备只在 mix 上重名。 / Only mix is shared by both buses.
        first.graph().reconcileBands(first.busOut(), List.of("mix", "solo"), List.of(PinType.AUDIO, PinType.AUDIO));
        assertTrue(first.graph().addConnectionWithPinIds(first.amp().id, first.amp().outputPinId(0),
            first.busOut().id, first.busOut().inputPinId(1)));
        var privateOut = addPrivateOutput(first);
        var otherPrivate = addPrivateOutput(second);

        SignalBus.runInDimension("test:a", () -> {
            first.ev().evaluate(List.of(), Map.of(), DT);
            assertEquals(PinType.AUDIO, SignalBus.privateType("B"));
            assertEquals(List.of("mix", "solo"), SignalBus.getBands("B"));
            assertFalse(privateOut.audioConflict);
            assertFalse(first.busOut().audioConflict);
        });
        SignalBus.runInDimension("test:b", () -> {
            assertEquals(PinType.EMPTY, SignalBus.privateType("B"));
            assertNull(SignalBus.getBands("B"));
            assertEquals(45, AudioBands.get("B", 0L).events().getFirst().key());
            assertEquals(45, AudioBands.get(MIX_KEY, 0L).events().getFirst().key());
            second.ev().evaluate(List.of(), Map.of(), DT);
            assertTrue(otherPrivate.audioConflict);
            assertTrue(second.busOut().audioConflict);
            assertSame(AudioRef.EMPTY, AudioBands.get("B", 0L));
            assertSame(AudioRef.EMPTY, AudioBands.get(MIX_KEY, 0L));
            assertEquals(45, AudioBands.get(AudioBands.bandKey("B", "solo"), 0L).events().getFirst().key());
        });
    }

    private GraphNode addPrivateOutput(Fixture fixture) {
        var out = fixture.graph().addNode(NodeType.PRIVATE_OUT, 300, 100);
        out.signalName = "B";
        var amp = fixture.amp();
        assertTrue(fixture.graph().addConnectionWithPinIds(amp.id, amp.outputPinId(0), out.id, out.inputPinId(0)));
        assertEquals(PinType.AUDIO, out.inputType(0));
        return out;
    }

    @Test
    @DisplayName("同维度重名时总线停写，私有音频仍参与冲突判定 / Only private audio still enters arbitration")
    void localDuplicateBlocksTheBusButPrivateAudioCanStillConflict() {
        var owner = build(song(45), 1f);
        addPrivateOutput(owner);
        var duplicate = build(song(50), 1f);
        duplicate.ev().setAudioHostPos(new BlockPos(1, 0, 0));
        var out = addPrivateOutput(duplicate);
        out.busConflict = true;
        duplicate.busOut().busConflict = true;
        owner.ev().evaluate(List.of(), Map.of(), DT);
        duplicate.ev().evaluate(List.of(), Map.of(), DT);
        assertTrue(out.audioConflict);
        assertSame(AudioRef.EMPTY, AudioBands.get("B", 0L));
        assertEquals(45, AudioBands.get(MIX_KEY, 0L).events().getFirst().key());
    }

    @Test
    @DisplayName("冲突的数值型私有输出不写值和定义 / A conflicted numeric PRIVATE_OUT writes no value or type")
    void conflictedPrivateOutIsInert() {
        NodeGraph g = new NodeGraph();
        GraphNode c = g.addNode(NodeType.CONST, 0, 0);
        c.params[0] = 5f;
        GraphNode pout = g.addNode(NodeType.PRIVATE_OUT, 100, 0);
        pout.signalName = "pc";
        assertTrue(g.addConnection(c.id, 0, pout.id, 0));
        GraphEvaluator ev = new GraphEvaluator(g);
        ev.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev.restoreSubState(new RuntimeState());
        ev.setAudioTransports(new HashMap<>());
        ev.setAudioHostPos(new BlockPos(0, 0, 0));
        pout.busConflict = true; // 名被其他 owner 占用（注册路径置位）/ the name is held by another owner
        ev.evaluate(List.of(), Map.of(), DT, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        assertEquals(0f, SignalBus.get("pc"), "a conflicted writer never lands");
        assertEquals(0, SignalBus.privateTypeStamp("pc"), "a conflicted node defines nothing");
    }

    @Test
    @DisplayName("停止沿：一次性停止标记随音频引用到达 sink / a stop edge ships a one-shot stop marker to the sink")
    void stopEdgeShipsOneShotMarker() {
        // 功放同时接总线和播放节点。 / AMP feeds both BUS_OUT and SPEAKER_PLAY.
        NodeGraph g = new NodeGraph();
        GraphNode constPlay = g.addNode(NodeType.CONST, 0, 0);
        GraphNode constStop = g.addNode(NodeType.CONST, 30, 0);
        GraphNode music = g.addNode(NodeType.MUSIC, 100, 0);
        music.song = song(45);
        GraphNode amp = g.addNode(NodeType.AMP, 200, 0);
        GraphNode busOut = audioBus(g, 300, "B", "mix");
        GraphNode play = g.addNode(NodeType.SPEAKER_PLAY, 400, 0);
        assertTrue(g.addConnection(constPlay.id, 0, music.id, 0));
        assertTrue(g.addConnection(constStop.id, 0, music.id, 1));
        assertTrue(g.addConnection(music.id, 0, amp.id, 0));
        assertTrue(g.addConnection(amp.id, 0, busOut.id, 0));
        assertTrue(g.addConnection(amp.id, 0, play.id, 0));

        Map<Long, MusicTransport> transports = new HashMap<>();
        GraphEvaluator ev = new GraphEvaluator(g);
        ev.setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);
        ev.setAudioBands(io.github.y15173334444.create_schematic_compute.network.AudioBands.PORT);
        ev.restoreSubState(new RuntimeState());
        ev.setAudioTransports(transports);
        ev.setAudioHostPos(new BlockPos(0, 0, 0));
        List<NoteEvent> played = new ArrayList<>();
        List<Boolean> stops = new ArrayList<>();
        ev.setSpeakerSink(new SpeakerSink() {
            @Override public void play(List<NoteEvent> events, float gain) { played.addAll(events); }
            @Override public void stopPlayback() { stops.add(Boolean.TRUE); }
        });
        var seat = new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0);

        constPlay.params[0] = 1f; constStop.params[0] = 0f;
        ev.evaluate(List.of(), Map.of(), DT, seat);
        assertTrue(stops.isEmpty(), "playing: no stop marker");
        assertEquals(1, played.size());

        // play 撤 + stop 升 → 停止沿：恰好一条标记到达 sink，本 tick 不再发音符
        constPlay.params[0] = 0f; constStop.params[0] = 1f;
        ev.evaluate(List.of(), Map.of(), DT, seat);
        assertEquals(1, stops.size(), "the stop edge ships exactly one stop marker");
        assertTrue(AudioBands.get(MIX_KEY, 0L).stopSignal(), "the same marker reaches the bus band");

        // 标记一次性：电平保持/撤除都不再发
        constStop.params[0] = 0f;
        ev.evaluate(List.of(), Map.of(), DT, seat);
        assertEquals(1, stops.size(), "the marker is one-shot, not level-held");
        assertFalse(AudioBands.get(MIX_KEY, 0L).stopSignal(), "the bus marker also clears");

        // 同 tick play+stop 双沿：既有代码序 = play 先、stop 后 → stop 赢，标记照发
        //（传输保持停止、无新音符）。吞标记的活路径是 seek/stop 后未续播。
        constPlay.params[0] = 1f; constStop.params[0] = 1f;
        ev.evaluate(List.of(), Map.of(), DT, seat);
        assertEquals(2, stops.size(), "stop wins the same-tick play+stop race (existing edge order)");
        assertEquals(1, played.size(), "the transport ends up stopped: no new notes");
    }

    @Test
    @DisplayName("从头播放重激活（播放中）：停止标记+新音符同引用到达 sink（先撤后发），旧队列不再夹带")
    void fromHeadRestartWhilePlayingShipsMarkerThenFreshNotes() {
        // 实测 2026-11-21：上升沿激活 + 从头播放，不给停止信号，下一个上升沿的播放夹带上一轮
        // 已下发的预播——重激活经 seek(0) 置硬脉冲（播放中），标记与新音符同引用共存，sink
        // 先撤后发，旧位置的队列整批撤销。
        // Measured 2026-11-21: rising-edge activation + from-head, no stop signal — the next
        // rising edge's playback carried the previous round's dispatched preroll. The
        // re-activation rides seek(0) which sets the hard pulse while playing; the marker and
        // the fresh notes share one ref, and the sink cancels first, plays second — the old
        // position's queue is cancelled wholesale.
        NodeGraph g = new NodeGraph();
        GraphNode constPlay = g.addNode(NodeType.CONST, 0, 0);
        GraphNode music = g.addNode(NodeType.MUSIC, 100, 0);
        music.song = song(60, 62, 64, 65, 67, 69, 71, 72, 74, 76);   // 长曲:重激活落在播放中
        music.params[1] = 0f;   // level=0：上升沿激活（拉低不停，传输继续）
        music.params[2] = 1f;   // fromHead=1：每次激活回曲首
        GraphNode amp = g.addNode(NodeType.AMP, 200, 0);
        amp.params[0] = 1f;
        GraphNode busOut = audioBus(g, 300, "B", "mix");
        GraphNode play = g.addNode(NodeType.SPEAKER_PLAY, 400, 0);
        assertTrue(g.addConnection(constPlay.id, 0, music.id, 0));
        assertTrue(g.addConnection(music.id, 0, amp.id, 0));
        assertTrue(g.addConnection(amp.id, 0, busOut.id, 0));
        assertTrue(g.addConnection(amp.id, 0, play.id, 0));

        Map<Long, MusicTransport> transports = new HashMap<>();
        GraphEvaluator ev = new GraphEvaluator(g);
        ev.setSignalBus(SignalBus.PORT);
        ev.setAudioBands(AudioBands.PORT);
        ev.restoreSubState(new RuntimeState());
        ev.setAudioTransports(transports);
        ev.setAudioHostPos(new BlockPos(0, 0, 0));
        List<String> journal = new ArrayList<>();
        List<NoteEvent> played = new ArrayList<>();
        ev.setSpeakerSink(new SpeakerSink() {
            @Override public void play(List<NoteEvent> events, float gain) {
                played.addAll(events);
                journal.add("play:" + events.size());
            }
            @Override public void stopPlayback() { journal.add("stop"); }
        });
        var seat = new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0);

        // 第一次激活：上升沿起播，音符到 sink，无标记
        constPlay.params[0] = 1f;
        ev.evaluate(List.of(), Map.of(), DT, seat);
        assertTrue(played.size() > 0, "the first batch reaches the sink");
        assertFalse(journal.contains("stop"), "first activation: no cancel");

        // 拉低（level=0 不停，传输继续推进）→ 再上升沿：重激活回曲首
        constPlay.params[0] = 0f;
        ev.evaluate(List.of(), Map.of(), DT, seat);
        constPlay.params[0] = 1f;
        ev.evaluate(List.of(), Map.of(), DT, seat);

        long cancels = journal.stream().filter("stop"::equals).count();
        assertEquals(1, cancels, "exactly one cancel on the mid-song re-activation");
        var restarted = AudioBands.get(MIX_KEY, 0L);
        assertTrue(restarted.stopSignal(), "the bus carries the cancel alongside the fresh notes");
        assertFalse(restarted.events().isEmpty(), "the restarted batch reaches the same band");
        assertEquals("stop", journal.get(journal.size() - 2), "the cancel precedes the fresh dispatch");
        assertTrue(journal.get(journal.size() - 1).startsWith("play:"),
            "the restarted batch dispatches after the cancel");
    }
}
