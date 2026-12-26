package io.github.y15173334444.create_schematic_compute.network;

import io.netty.buffer.ByteBuf;

/**
 * 一块面板的图视角，主图用 -1。平移量为图坐标，画布中心对应 (-camX, -camY)。
 * One panel's graph view, with -1 for the root. The canvas center is (-camX, -camY)
 * in graph units, independent of the player's window and GUI scale.
 */
public record ArPanelCamera(int ownerNodeId, float camX, float camY, float zoom) {
    public static final ArPanelCamera DEFAULT = new ArPanelCamera(-1, 0f, 0f, 1f);

    // 最高 2 倍缩放时仍能分辨每个像素，避免超大平移量溢出网格的整数坐标。
    // Keep individual pixels representable at 2x and avoid overflowing integer grid coordinates.
    private static final float MAX_OFFSET = 1 << 23;

    /** 两端拒绝非有限值和编辑器范围外的缩放。 / Reject non-finite and out-of-range values on both ends. */
    public boolean valid() {
        return ownerNodeId >= -1 && Math.abs(camX) <= MAX_OFFSET && Math.abs(camY) <= MAX_OFFSET
            && zoom >= 0.125f && zoom <= 2f;
    }

    public static ArPanelCamera read(ByteBuf b) {
        return new ArPanelCamera(b.readInt(), b.readFloat(), b.readFloat(), b.readFloat());
    }

    public void write(ByteBuf b) {
        b.writeInt(ownerNodeId).writeFloat(camX).writeFloat(camY).writeFloat(zoom);
    }
}
