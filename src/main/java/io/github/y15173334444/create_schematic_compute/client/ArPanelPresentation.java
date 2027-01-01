package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.Kind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Objects;

/**
 * 单次旁观快照。仅编码编辑器显式选择的字段，不能把反序列化结果当成图操作执行。
 * A snapshot of explicitly selected editor fields. Never interpret this data as graph operations.
 */
record ArPanelPresentation(Kind kind, CompoundTag state) {
    // 每 200ms 给中途加入者更新播放位置。揭黑期间只在可见内容变化时重传图详情。
    // Refresh playback every 200 ms for late viewers. During reveal, resend details only on visible edits.
    boolean reuses(CompoundTag previous, long ageNs) {
        if (kind == Kind.GRAPH && state.contains("idle") && previous.contains("idle"))
            return state.contains("wake") == previous.contains("wake") && ageNs < 200_000_000L;
        if ((kind == Kind.GRAPH || kind == Kind.DISPLAY) && state.contains("wake") && previous.contains("wake")
                && !state.contains("idle") && !previous.contains("idle")) {
            return state.getAllKeys().equals(previous.getAllKeys()) && state.getAllKeys().stream()
                .allMatch(k -> k.equals("wake") || Objects.equals(state.get(k), previous.get(k)));
        }
        return state.equals(previous);
    }

    byte @Nullable [] encode() {
        var bytes = new ByteArrayOutputStream();
        try {
            NbtIo.write(state, new DataOutputStream(bytes));
            return bytes.size() <= ArPanelViewPacket.MAX_BYTES ? bytes.toByteArray() : null;
        } catch (IOException invalid) {
            return null;
        }
    }

    static @Nullable CompoundTag decode(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > ArPanelViewPacket.MAX_BYTES) return null;
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            // 同时限制集合分配和递归深度。 / Bound both collection allocations and nesting.
            var tag = NbtIo.read(in, new NbtAccounter(192 * 1024L, 16));
            return in.available() == 0 ? tag : null;
        } catch (IOException | RuntimeException malformed) {
            return null;
        }
    }
}
