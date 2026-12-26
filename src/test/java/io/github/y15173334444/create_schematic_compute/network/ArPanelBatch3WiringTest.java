package io.github.y15173334444.create_schematic_compute.network;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AR 图面板批 3 接线与红线源码扫描（{@code ArPanelBatchWiringTest} 同款手法，自动剥离块/行注释防误报）。
 * Source-scan wiring and invariant tests for AR panel batch 3 (strips block/line comments so
 * javadoc explanations do not trigger false hits).
 */
class ArPanelBatch3WiringTest {

    private static final Path SRC = Path.of("src", "main", "java", "io", "github",
        "y15173334444", "create_schematic_compute");

    private static String read(String rel) throws IOException {
        return Files.readString(SRC.resolve(rel), StandardCharsets.UTF_8);
    }

    /** 剥离 /* ... *\/ 与 // ... 注释，只留实际代码语句 / strip comments so checks inspect code only. */
    private static String stripComments(String src) {
        StringBuilder sb = new StringBuilder(src.length());
        int n = src.length();
        boolean inBlock = false;
        boolean inStr = false;
        for (int i = 0; i < n; i++) {
            char c = src.charAt(i);
            char next = i + 1 < n ? src.charAt(i + 1) : 0;
            if (inBlock) {
                if (c == '*' && next == '/') {
                    inBlock = false;
                    i++;
                }
                continue;
            }
            if (inStr) {
                sb.append(c);
                if (c == '\\' && i + 1 < n) {
                    sb.append(next);
                    i++;
                } else if (c == '"') {
                    inStr = false;
                }
                continue;
            }
            if (c == '"') {
                inStr = true;
                sb.append(c);
            } else if (c == '/' && next == '*') {
                inBlock = true;
                i++;
            } else if (c == '/' && next == '/') {
                while (i < n && src.charAt(i) != '\n') i++;
                if (i < n) sb.append('\n');
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    @Test
    void sableBridgeUsesWorldBoxQuerySharedEpsilonBoundsInterpolatedSlerpAndNeverRenderPose() throws IOException {
        String bridge = stripComments(read("compat/ArPanelSableBridge.java"));
        assertTrue(bridge.contains("Sable.HELPER.getAllIntersecting("),
            "world drop point must pre-filter with getAllIntersecting");
        assertFalse(bridge.contains("getContaining"),
            "must never misuse plot-grid-only getContaining* for world points");
        assertTrue(bridge.contains("plot.getBoundingBox()")
                && bridge.contains("ArPanelSableMath.containsInclusiveBounds("),
            "must share the epsilon-padded local [min, max+1] test (no exact contains miss on scaled faces)");
        assertFalse(bridge.contains("bounds.contains("),
            "must not bypass BOUND_EPS with raw exact bounds.contains");
        assertTrue(bridge.contains("pose.transformPositionInverse(") && bridge.contains("pose.transformPosition("),
            "must delegate forward and inverse transforms to the Sable pose library");
        assertTrue(bridge.contains("sub.lastPose()") && bridge.contains(".slerp("),
            "client follow must interpolate lastPose → logicalPose with orientation slerp");
        assertTrue(bridge.contains("container.getSubLevel("),
            "per-tick lookup must use O(1) UUID table");
        assertFalse(bridge.contains("getAllSubLevels("),
            "panel bridge must never scan all sub-levels");
        assertFalse(bridge.contains("renderPose("),
            "must never use renderPose");
        assertTrue(bridge.contains("SubLevelRemovalReason.REMOVED"),
            "must distinguish REMOVED from UNLOADED");
        assertTrue(bridge.contains("getHoldingChunkMap()") && bridge.contains("getHoldingSubLevel("),
            "must consult holding chunk map to distinguish unloaded sleep from permanent removal");
    }

    @Test
    void entityRendererAndScreenShareFullDisplayBasisAndLogicalPose() throws IOException {
        String entity = stripComments(read("entity/ArPanelEntity.java"));
        String bridge = stripComments(read("compat/ArPanelSableBridge.java"));
        String renderer = stripComments(read("client/renderer/ArPanelRenderer.java"));
        String screen = stripComments(read("client/ArGraphScreen.java"));
        String setup = stripComments(read("client/ClientSetup.java"));

        assertFalse(entity.contains("renderPose("), "entity must never use renderPose");
        assertFalse(renderer.contains("renderPose("), "renderer must never use renderPose");
        assertFalse(screen.contains("renderPose("), "screen must never use renderPose");
        assertFalse(bridge.contains("renderPose("), "bridge must never use renderPose");

        assertTrue(renderer.contains("p.arDisplayBasis()"),
            "renderer must draw with the panel's full display basis (roll included)");
        assertTrue(screen.contains("p.arDisplayBasis()"),
            "hit-testing / header / drag must share the exact same display basis");
        assertTrue(entity.contains("ArPanelSableBridge.resolveInterpolatedLogicalWorldPose("),
            "client follow must sample interpolated lastPose→logicalPose through the bridge");
        assertTrue(entity.contains("ArPanelSableBridge.anchorAtWorldPoint("),
            "server anchoring must evaluate the panel centre's world drop point");
        assertTrue(entity.contains("anchorState.onDragDetachedOldAnchor();"),
            "first legal MOVE detaches old anchor immediately so spectators & dragger are not pulled back");
        assertTrue(setup.contains("event.getPartialTick().getGameTimeDeltaPartialTick(false)"),
            "RenderGuiEvent.Pre must feed real partialTick into panel smoothing");
    }

    @Test
    void summonAndMoveKeepConcurrencyDragPauseCrossDimSweepAndRateLimitDiscipline() throws IOException {
        String summon = stripComments(read("network/ArPanelSummonPacket.java"));
        assertTrue(summon.contains("ArPanelMovePacket.cancelDrag("),
            "re-summoning cancels any concurrent drag lock");
        assertTrue(summon.contains("panel.arApplyWorldPoseAndReanchor("),
            "summoning re-evaluates Sable anchor from the panel's world drop point");

        String move = stripComments(read("network/ArPanelMovePacket.java"));
        assertTrue(move.contains("OWNERS.sweepIf("),
            "expired drag sweep must be scoped to the panel's own ServerLevel");
        assertTrue(move.contains("OWNERS.runWithSweepScope("),
            "decide must run under a per-level sweep scope so other levels' expired locks are never silently dropped");
        assertTrue(move.contains("panel.arApplyWorldPoseAndReanchor("),
            "legal drag release re-evaluates Sable anchor");
        assertTrue(move.contains("panel.arSettleDrag("),
            "refused release / timeout / logout settles moved drags");

        String all = read("network/AllPackets.java");
        assertTrue(all.contains("registrar.playToClient(ArPanelPoseSyncPacket.TYPE, ArPanelPoseSyncPacket.CODEC,"),
            "pose sync packet registered S→C");
        assertFalse(read("network/ArPanelPoseSyncPacket.java").contains("net.minecraft.client."),
            "network packet must never import client classes directly");

        String mod = stripComments(read("SchematicCompute.java"));
        assertTrue(mod.contains("ArPanelEntity.tickServerSableFollow("),
            "server tick drives Sable follow");
        assertTrue(mod.contains("purgeOrphanedDrags("),
            "server tick purges orphaned drag locks after checking all levels");
        assertTrue(mod.contains("PlayerEvent.StartTracking.class") && mod.contains("ArPanelPoseSyncPacket.of("),
            "StartTracking sends authoritative pose to late joiners");
        assertTrue(mod.contains("ArPanelMovePacket") && mod.contains(".onPlayerLoggedOut("),
            "logout releases and settles held drag locks");
        assertTrue(mod.contains("ArPanelSableBridge.clearServerState()"),
            "server stop clears Sable bridge state");
    }
}
