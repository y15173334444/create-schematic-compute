package io.github.y15173334444.create_schematic_compute.graph;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 旧音频输出只保留存档身份和失效连线。 / Retain the old publisher's save data and inactive wires. */
class RetiredAudioOutTest {
    private static CompoundTag node(int id, String type) {
        var node = new CompoundTag();
        node.putInt("id", id);
        node.putString("type", type);
        return node;
    }

    private static CompoundTag graph(int version, String source) {
        var raw = new CompoundTag();
        raw.putInt(NbtVersions.VERSION_KEY, version);
        raw.putInt("nextId", 3);
        var nodes = new ListTag();
        var reader = node(1, source);
        reader.putString("sig", "source");
        boolean bus = source.equals("bus_in");
        if (bus) {
            var bands = new ListTag();
            bands.add(StringTag.valueOf("speed"));
            bands.add(StringTag.valueOf("lead:L"));
            reader.put("bands", bands);
        }
        if (version >= 9) {
            var types = new ListTag();
            if (bus) types.add(StringTag.valueOf("float"));
            types.add(StringTag.valueOf("audio"));
            reader.put("bandTypes", types);
        }
        nodes.add(reader);
        var retired = node(2, "audio_out");
        retired.putString("sig", "hall");
        retired.putFloat("x", 101.5f);
        retired.putByteArray("extra", new byte[]{3, 5});
        nodes.add(retired);
        raw.put("nodes", nodes);
        var wires = new ListTag();
        String prefix = version >= 9 ? "audio:" : "";
        wires.add(new NodeConnection(1, prefix + (bus ? "lead:L" : "0"), bus ? 1 : 0,
            2, prefix + "0", 0).save());
        raw.put("conns", wires);
        return raw;
    }

    private static void assertInert(NodeGraph graph, CompoundTag original, String sourcePin) {
        var retired = graph.findNode(2);
        assertTrue(retired.isPlaceholder());
        assertEquals("audio_out", retired.placeholderTypeId());
        assertEquals(original, retired.save(null));
        assertTrue(graph.connections.isEmpty());
        assertFalse(graph.hasInputConnection(2, 0));
        assertTrue(graph.hasInactiveInput(2, 0));
        assertEquals(1, graph.storedConnections().size());
        var wire = graph.storedConnections().getFirst();
        assertEquals(sourcePin, wire.fromPinId);
        assertEquals("audio:0", wire.toPinId);
        assertEquals(PinType.AUDIO, graph.findNode(1).outputType(wire.fromPin));
        assertFalse(graph.addConnectionWithPinIds(1, sourcePin, 2, "audio:0"));
    }

    @Test
    void namedReaderPinsRecoverAudioFromV6ThroughV8() {
        for (int version = 6; version <= 8; version++) {
            for (String source : List.of("bus_in", "private_in")) {
                var raw = graph(version, source);
                // 用过期的缓存序号验证引脚名优先。 / A stale cached index must not override the pin name.
                boolean bus = source.equals("bus_in");
                raw.getList("conns", Tag.TAG_COMPOUND).getCompound(0).putInt("fPin", bus ? 0 : 1);
                var original = raw.getList("nodes", Tag.TAG_COMPOUND).getCompound(1).copy();
                var loaded = NodeGraph.load(raw, null);
                String pin = bus ? "audio:lead:L" : "audio:0";
                if (bus) assertEquals(PinType.FLOAT, loaded.findNode(1).outputType(0));
                assertInert(loaded, original, pin);
                assertInert(NodeGraph.load(loaded.save(null), null), original, pin);
            }
        }
    }

    @Test
    void indexedAudioInputSurvivesInsideOldEncapsulation() {
        var child = graph(6, "amp");
        var original = child.getList("nodes", Tag.TAG_COMPOUND).getCompound(1).copy();
        var wire = child.getList("conns", Tag.TAG_COMPOUND).getCompound(0);
        wire.remove("fPinId");
        wire.remove("tPinId");
        var parent = new CompoundTag();
        parent.putInt(NbtVersions.VERSION_KEY, 6);
        var nodes = new ListTag();
        var box = node(3, "encapsulation");
        box.put("subGraph", child);
        nodes.add(box);
        parent.put("nodes", nodes);
        var loaded = NodeGraph.load(parent, null);
        assertInert(loaded.findNode(3).subGraph, original, "audio:0");
        assertInert(NodeGraph.load(loaded.save(null), null).findNode(3).subGraph, original, "audio:0");
    }

    @Test
    void invalidLegacyPinOrFloatSourceCannotInventAnAudioWire() {
        var raw = graph(8, "private_in");
        var wire = raw.getList("conns", Tag.TAG_COMPOUND).getCompound(0);
        wire.putString("tPinId", "1");
        var invalid = NodeGraph.load(raw, null);
        assertTrue(invalid.storedConnections().isEmpty());
        assertEquals(PinType.FLOAT, invalid.findNode(1).outputType(0));
        wire.remove("tPinId");
        wire.remove("tPin");
        assertTrue(NodeGraph.load(raw, null).storedConnections().isEmpty());
        wire.putInt("tPin", 0);
        wire.remove("fPin");
        wire.remove("fPinId");
        var noSource = NodeGraph.load(raw, null);
        assertTrue(noSource.storedConnections().isEmpty());
        assertEquals(PinType.FLOAT, noSource.findNode(1).outputType(0));
        assertTrue(NodeGraph.load(graph(8, "const"), null).storedConnections().isEmpty());
    }

    @Test
    void typedWiresFromV9AndV10StayInactiveWithALiveAudioSource() {
        for (int version : List.of(9, 10)) {
            var raw = graph(version, "private_in");
            var original = raw.getList("nodes", Tag.TAG_COMPOUND).getCompound(1).copy();
            var loaded = NodeGraph.load(raw, null);
            assertInert(loaded, original, "audio:0");
            var reloaded = NodeGraph.load(loaded.save(null), null);
            assertInert(reloaded, original, "audio:0");
            var evaluator = new GraphEvaluator(reloaded);
            evaluator.setAudioHostPos(BlockPos.ZERO);
            evaluator.setAudioTickStamp(15);
            evaluator.setAudioBands(new AudioBandsPort() {
                @Override public String bandKey(String channel, String band) { return channel + "\0" + band; }
                @Override public boolean publish(String band, AudioRef ref, long tick, String owner) {
                    return fail("retired publisher wrote " + band);
                }
                @Override public AudioRef get(String consumer, String band, long tick) { return AudioRef.STOP; }
            });
            evaluator.evaluate(List.of(), Map.of(), 0.05f);
            assertSame(AudioRef.STOP, evaluator.audioOut(1, 0));
            assertFalse(evaluator.nodeCostNsView().containsKey(2));
        }
    }

    @Test
    void loadingTheOldTypeDoesNotAuthorizeCreationOrImport() {
        var loaded = NodeGraph.load(graph(10, "private_in"), null);
        var type = NodeType.BY_ID.get("audio_out");
        assertNull(type);
        var census = NodeAdmission.census(loaded);
        assertEquals(Set.of(NodeType.PRIVATE_IN), census);
        var request = GraphOp.addNodeRequest(BlockPos.ZERO, -1, -2, type, 0, 0, UUID.randomUUID());
        var host = BlockNodeAllowances.AMPLIFIER;
        assertNotNull(NodeAdmission.violation(request, host, census, loaded));
        assertNotNull(GraphFileFormat.validateFragmentAdmission(loaded, t -> true, host.hostKey(), false, Set.of()));
    }
}
