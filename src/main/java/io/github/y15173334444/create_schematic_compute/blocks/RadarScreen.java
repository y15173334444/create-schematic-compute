package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.editor.AbstractGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.RadarSettingsSource;
import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.network.BlueprintTogglePacket;
import io.github.y15173334444.create_schematic_compute.network.RadarSettingsPacket;
import io.github.y15173334444.create_schematic_compute.network.RadarVisualSettingsPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

public class RadarScreen extends AbstractGraphScreen {
    /** 侧栏「方块」页与两个设置页的数据缝：读方块实体，直控与提交都走配置包。
     *  The data seam for the sidebar's Block page and its two settings pages: reads the block
     *  entity; direct toggles and submissions both go through the settings packets. */
    private final RadarSettingsSource radarSource = new RadarSettingsSource() {
        @Override public int displayStyle() {
            RadarBlockEntity be = getBE(); return be != null ? be.displayStyle : 0;
        }
        @Override public int displayScale() {
            RadarBlockEntity be = getBE(); return be != null ? be.displayScale : 4;
        }
        @Override public float displayX() {
            RadarBlockEntity be = getBE(); return be != null ? be.displayX : 0f;
        }
        @Override public float displayY() {
            RadarBlockEntity be = getBE(); return be != null ? be.displayY : 0f;
        }
        @Override public float displayZ() {
            RadarBlockEntity be = getBE(); return be != null ? be.displayZ : 0f;
        }

        @Override public void applyVisual(Integer style, Integer scale, Float x, Float y, Float z) {
            RadarBlockEntity be = getBE();
            if (be == null) return;
            if (style == null && scale == null && x == null && y == null && z == null) return;
            if (style != null) be.displayStyle = Math.clamp(style, 0, 1);
            if (scale != null) be.displayScale = Math.clamp(scale, 1, 32);
            if (x != null) be.displayX = x;
            if (y != null) be.displayY = y;
            if (z != null) be.displayZ = z;
            PacketDistributor.sendToServer(new RadarVisualSettingsPacket(
                be.getBlockPos(), style, scale, x, y, z));
        }

        @Override public int scanRange() {
            RadarBlockEntity be = getBE(); return be != null ? be.scanRange : 32;
        }
        @Override public float lockDistance() {
            RadarBlockEntity be = getBE(); return be != null ? be.lockDistance : 0f;
        }

        @Override public void applyScan(int range, float lockDistance) {
            RadarBlockEntity be = getBE();
            if (be == null) return;
            be.scanRange = Math.clamp(range, 1, 128);
            be.lockDistance = Float.isFinite(lockDistance) ? Math.max(0f, lockDistance) : 0f;
            sendScanSettings(be);
        }

        @Override public int scanMode() {
            RadarBlockEntity be = getBE(); return be != null ? be.scanMode : 0;
        }
        @Override public int lockMode() {
            RadarBlockEntity be = getBE(); return be != null ? be.lockMode : 0;
        }
        @Override public boolean showPlayers() {
            RadarBlockEntity be = getBE(); return be != null && be.showPlayers;
        }
        @Override public boolean showMobs() {
            RadarBlockEntity be = getBE(); return be != null && be.showMobs;
        }
        @Override public boolean showSable() {
            RadarBlockEntity be = getBE(); return be != null && be.showSable;
        }

        @Override public void toggleScanMode() {
            RadarBlockEntity be = getBE();
            if (be == null) return;
            be.scanMode ^= 1;
            sendScanSettings(be);
        }
        @Override public void toggleLockMode() {
            RadarBlockEntity be = getBE();
            if (be == null) return;
            be.lockMode ^= 1;
            sendScanSettings(be);
        }
        @Override public void toggleShowPlayers() {
            RadarBlockEntity be = getBE();
            if (be == null) return;
            be.showPlayers = !be.showPlayers;
            sendScanSettings(be);
        }
        @Override public void toggleShowMobs() {
            RadarBlockEntity be = getBE();
            if (be == null) return;
            be.showMobs = !be.showMobs;
            sendScanSettings(be);
        }
        @Override public void toggleShowSable() {
            RadarBlockEntity be = getBE();
            if (be == null) return;
            be.showSable = !be.showSable;
            sendScanSettings(be);
        }

        @Override public BlockState previewState() {
            RadarBlockEntity be = getBE();
            return be != null ? be.getBlockState() : null;
        }
    };

    public RadarScreen(BlockPos pos) {
        super(Component.translatable("container." + SchematicCompute.MOD_ID + ".radar"), pos);
        setNodeAllowance(BlockNodeAllowances.RADAR);
    }

    @Override protected RadarBlockEntity getBE() {
        if (minecraft != null && minecraft.level != null) {
            if (minecraft.level.getBlockEntity(blockPos) instanceof RadarBlockEntity be) return be;
        }
        return null;
    }
    @Override protected boolean isBlockEntityValid() {
        return minecraft != null && minecraft.level != null
            && minecraft.level.getBlockEntity(blockPos) instanceof RadarBlockEntity;
    }

    @Override public NodeGraph getGraph() { RadarBlockEntity be = getBE(); return be != null ? be.getNodeGraph() : new NodeGraph(); }
    @Override public boolean isRunning() { RadarBlockEntity be = getBE(); return be != null && be.isRunning(); }
    @Override public EvalSnapshot getCachedEvalSnapshot() {
        RadarBlockEntity be = getBE();
        return be != null ? be.getCachedEvalSnapshot() : null;
    }
    @Override public void toggleRunning(boolean start) {
        RadarBlockEntity be = getBE();
        if (be != null) { be.setRunning(start); PacketDistributor.sendToServer(new BlueprintTogglePacket(be.getBlockPos(), start)); }
    }

    /** 右侧栏「方块」页：图名下方是五个直控行与两个设置页入口。 / The sidebar Block page:
     *  the five direct toggles and the two settings-page rows sit under the graph name. */
    @Override public boolean supportsRadarSettings() { return true; }

    @Override public RadarSettingsSource radarSettingsSource() { return radarSource; }

    @Override protected void renderGraphCanvas(GuiGraphics g, int mx, int my, float pt) {
        editor.renderBg(g, mx, my);
    }

    private void sendScanSettings(RadarBlockEntity be) {
        PacketDistributor.sendToServer(new RadarSettingsPacket(be.getBlockPos(), be.scanRange, be.scanMode,
            be.showPlayers, be.showMobs, be.showSable, be.lockMode, be.excludeHost, be.lockDistance));
    }
}
