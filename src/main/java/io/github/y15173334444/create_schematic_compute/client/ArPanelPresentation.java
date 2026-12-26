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

/**
 * 单次旁观快照。仅编码编辑器显式选择的字段，不能把反序列化结果当成图操作执行。
 * A snapshot of explicitly selected editor fields. Never interpret this data as graph operations.
 */
record ArPanelPresentation(Kind kind, CompoundTag state) {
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
