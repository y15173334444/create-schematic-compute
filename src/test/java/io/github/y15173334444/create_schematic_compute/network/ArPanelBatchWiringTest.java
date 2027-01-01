package io.github.y15173334444.create_schematic_compute.network;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 图面板批 2 的接线纪律（源码扫描，仓内 DedicatedServerClientRefTest 同款手法）。
 * Wiring discipline for AR panel batch 2 (source scans, the repo's DedicatedServerClientRefTest
 * playbook).
 *
 * <ol>
 *   <li>每个 C→S 注册都经 {@code rateLimited(} 包装（{@code AllPackets} 注册纪律），移动包在内；</li>
 *   <li>召唤先定位再生成实体；</li>
 *   <li>已应用的广播 op 多走一条面板旁观中继（ADD_NODE、通用广播和权威 SET_BANDS），收件人去重；</li>
 *   <li>旁观画笔零出站：不 JOIN、不发 presence、不 sendToServer；编辑器标只读视图，不建编辑区
 *       状态、不跑可能上传的 BUS 频段刷新；非编辑者的 op 应用分支走 GraphBlockEntities.resolve；</li>
 *   <li>移动包：核本图编辑会话、宿主三维距离；不私发传送包；</li>
 *   <li>交互屏：出界只清 hover、释放走 {@code releasePoint}（不被 Alt 吞掉），关屏 / 撤屏都收口面板
 *       拖动，按住不动续租；</li>
 *   <li>内容面：clear 之后重绑本板 FBO；HUD 顺序与红屏修复（NO_OVERLAY）不被本批改动。</li>
 * </ol>
 * <ol>
 *   <li>every C→S registration is wrapped by {@code rateLimited(} (the {@code AllPackets}
 *       discipline), the move packet included;</li>
 *   <li>summoning positions the entity before spawning it;</li>
 *   <li>applied broadcast ops take one extra spectator relay (ADD_NODE, general and authoritative SET_BANDS)
 *       with de-duplicated recipients;</li>
 *   <li>the spectator painter has zero outbound traffic: no JOIN, no presence, no sendToServer;
 *       its editor is flagged read-only, builds no edit state and skips the possibly-uploading
 *       BUS band refresh; the non-editor op branch resolves through GraphBlockEntities.resolve;</li>
 *   <li>the move packet rules every phase through the pure decision — edit-session membership,
 *       graph reach, the player-to-panel 3-D distance — and sends no private teleport packet; a
 *       MOVE never self-claims a free lock and stale locks are swept;</li>
 *   <li>the interaction screen only clears the hover off-panel, releases through
 *       {@code releasePoint} (never swallowed by Alt), wraps the panel drag up on close and
 *       removal, and renews the lease while held still;</li>
 *   <li>the content surface re-binds its own FBO after clear; the HUD order and the red-screen
 *       fix (NO_OVERLAY) survive this batch.</li>
 * </ol>
 */
class ArPanelBatchWiringTest {

    private static final Path SRC = Path.of("src", "main", "java", "io", "github",
        "y15173334444", "create_schematic_compute");

    private static String read(String rel) throws IOException {
        return Files.readString(SRC.resolve(rel), StandardCharsets.UTF_8);
    }

    private static String eol(String s) {
        return s.contains("\r\n") ? "\r\n" : "\n";
    }

    private static int count(String src, String needle) {
        int n = 0;
        for (int at = src.indexOf(needle); at >= 0; at = src.indexOf(needle, at + 1)) n++;
        return n;
    }

    @Test
    void everyClientToServerRegistrationIsRateLimited() throws IOException {
        String all = read("network/AllPackets.java");
        int registrations = 0;
        List<String> unwrapped = new ArrayList<>();
        int from = 0;
        while (true) {
            int at = all.indexOf("registrar.playToServer(", from);
            if (at < 0) break;
            registrations++;
            int next = all.indexOf("registrar.playTo", at + 1);
            String block = all.substring(at, next < 0 ? all.length() : next);
            if (!block.contains("rateLimited(")) {
                unwrapped.add(block.lines().findFirst().orElse(block));
            }
            from = at + 1;
        }
        assertTrue(registrations >= 19, "C→S registrations found: " + registrations);
        assertTrue(unwrapped.isEmpty(), "C→S registrations missing the rateLimited wrapper: " + unwrapped);
        assertTrue(all.contains("rateLimited(ArPanelMovePacket.TYPE, C2SPacketRateGuard.AR_PANEL_MOVE,"),
            "the AR panel move packet is registered through rateLimited with its own policy");
        assertTrue(all.contains("registrar.playToClient(ArPanelOpenPacket.TYPE,"),
            "the summon reply keeps its S→C registration");
    }

    @Test
    void directAndSupplementalClicksUseTheSameSurfacePicker() throws IOException {
        String state = read("client/ArPanelClientState.java");
        String clicks = state.substring(state.indexOf("public static void onUseItem("),
            state.indexOf("private static void openPickedPanel("));
        assertEquals(2, count(clicks, "tryOpenAtCrosshair(mc)"),
            "both a vanilla entity hit and a glass/miss click must re-pick the drawn screens");
        assertEquals(1, count(clicks, "openPickedPanel(mc,"),
            "the entity whose box caught the click must never bypass the shared picker");
        assertTrue(clicks.contains("ArPanelHit.nearest(ArPanelFrame.panels(),"),
            "include every visible screen, even without a content texture");
        assertTrue(clicks.contains("!(e instanceof ArPanelEntity)"),
            "other panels' boxes must not occlude the selected screen");
    }

    @Test
    void rightClicksKeepSpectatingUntilTheRequestedGraphIsInstalled() throws IOException {
        String state = read("client/ArPanelClientState.java");
        String click = state.substring(state.indexOf("private static void openPickedPanel("),
            state.indexOf("private static void unavailable("));
        int join = click.indexOf("PacketDistributor.sendToServer(pendingJoin)");
        assertTrue(join > 0 && click.substring(0, join).contains("pendingJoin != null"));
        assertTrue(click.substring(0, join).contains("if (ArPanelStreams.showOccupant(panel)) return;"));
        assertFalse(click.contains("setScreen("), "even a lost reply must leave the spectator in place");

        String reply = state.substring(state.indexOf("static void receive("), state.indexOf("public static void syncRunning("));
        int match = reply.indexOf("ArPanelGraph.matchesOpening(");
        int install = reply.indexOf("graph.install(");
        int open = reply.indexOf("mc.setScreen(screen)");
        assertTrue(match > 0 && install > match && open > install);
        assertTrue(reply.substring(install, open).contains("if (requested) {"));
        assertTrue(read("client/ArGraphScreen.java").contains("if (!approved) PacketDistributor.sendToServer(new ArPanelJoinPacket"),
            "adding the approved screen must not send another JOIN");
    }

    @Test
    void summonPositionsThePanelBeforeItSpawns() throws IOException {
        String summon = read("network/ArPanelSummonPacket.java");
        int place = summon.indexOf("placeInView(panel, sp);");
        int spawn = summon.indexOf("sw.addFreshEntity(panel)");
        assertTrue(place > 0 && spawn > place, "position first, then spawn (no origin-then-jump)");
    }

    @Test
    void appliedOpsAlsoReachPanelSpectatorsExactlyOnce() throws IOException {
        String reg = read("network/EditSessionRegistry.java");
        // 真实 ADD_NODE、通用广播与 BUS_IN 改名后权威频段都要中继。
        // Relay real ADD_NODEs, general edits and authoritative bands following a BUS_IN rename.
        assertEquals(3, count(reg, "ArPanelOpRelay.relay("));
        assertTrue(reg.contains("ArPanelOpRelay.relay(level, pos, editors, syncPkt)"));
        assertTrue(reg.contains("ArPanelOpRelay.relay(level, pos, editorsOuter, syncPkt, songBytes)"));
        assertTrue(reg.contains("ArPanelOpRelay.relay(level, pos, editorsOuter, bandPkt)"));
        String relaySrc = read("network/ArPanelOpRelay.java");
        assertTrue(relaySrc.contains("if (!relayable(pkt.op().type(), songBytes)) return;"), "the op kind is gated first");
        assertTrue(relaySrc.contains("selectViewers(editors, trackers)"), "recipients are de-duplicated");
        assertFalse(relaySrc.contains("EditSessionRegistry.join"), "the relay never joins a session");
    }

    @Test
    void spectatorPainterHasNoOutboundPathAndBuildsOnlyReadOnlyEditState() throws IOException {
        String view = read("client/ArPanelSpectatorView.java");
        assertFalse(view.contains("GraphJoinPacket"), "no JOIN");
        assertFalse(view.contains("GraphPresencePacket"), "no presence");
        assertFalse(view.contains("sendToServer"), "no packets at all");
        assertFalse(view.contains("PacketDistributor"), "no distributor");
        assertTrue(view.contains("editor.setSpectatorView(true)"), "its editor is flagged read-only");

        String editor = read("client/editor/GraphEditor.java");
        String nl = eol(editor);
        // 尾段的 presence 心跳与手柄轮询都在只读守卫之后
        // The tail's presence heartbeat and gamepad poll both sit behind the read-only guard.
        int guard = editor.indexOf("if (!spectatorView) {" + nl + "            // GAMEPAD_BUTTON binding capture");
        int presence = editor.indexOf("sendPresenceIfNeeded(); // periodic keep-alive even without mouse movement");
        assertTrue(guard > 0 && presence > guard, "the presence heartbeat is behind the spectator guard");
        int guardEnd = editor.indexOf(nl + "        }" + nl + "    }", guard);
        assertTrue(guardEnd > presence, "the heartbeat is inside the guard block");
        // 旧输入框回写 BUS 的两条路对旁观者关闭
        // The two paths where stale edit boxes write back into BUS are closed to spectators.
        assertTrue(editor.contains("if (!spectatorView) restoreOrRebuildEditStates();"),
            "no interactive edit-state factory for spectators (BUS write-back)");
        assertTrue(editor.contains("else syncSpectatorEditStates(graph);"),
            "read-only fields follow the shared graph's expanded nodes");
        assertTrue(editor.contains("if (!spectatorView) refreshBusBandEditStates(graph);"),
            "no band refresh (it can upload SET_BANDS) for spectators");
        assertEquals(1, count(editor, "restoreOrRebuildEditStates();"), "the only call site is the guarded one");
        assertEquals(1, count(editor, "refreshBusBandEditStates(graph);"), "the only call site is the guarded one");
    }

    @Test
    void nonEditorOpBranchResolvesThroughTheAdapter() throws IOException {
        String sync = read("network/GraphEditOpSyncPacket.java");
        assertTrue(sync.contains("GraphBlockEntities" + eol(sync)
                + "                        .resolve(level.getBlockEntity(pkt.op().graphPos()))"),
            "the non-focused branch resolves via GraphBlockEntities.resolve");
        assertFalse(sync.contains("instanceof io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntity gbe"),
            "no bare GraphBlockEntity instanceof (composition hosts were missed)");
    }

    @Test
    void movePacketRulesThroughThePureDecisionAndSendsNoPrivateTeleport() throws IOException {
        String move = read("network/ArPanelMovePacket.java");
        assertFalse(move.contains("ClientboundTeleportEntityPacket"),
            "a private teleport only resets the dragger's position codec base — the next relative "
                + "tracking packet would stack twice and desync dragger and spectators");
        assertTrue(move.contains("MoveRules.decide(kind,"), "every packet is ruled by the pure decision");
        assertTrue(move.contains("EditSessionRegistry.getEditors(sw, host).contains(who)"),
            "only a member of this graph's edit session can hold the drag lock");
        assertTrue(move.contains("bound && ArPanelSessions.canReach(sp, host)"),
            "only this panel's operator may drag it, even near the graph host");
        assertTrue(move.contains("boolean bound = ArPanelSessions.sessionId(sp, panel) > 0;"));
        assertFalse(move.contains("ArPanelSessions.isPanelEditor("), "no ordinary editor fallback");
        assertTrue(read("network/ArPanelSessions.java").contains("SablePacketHelper.isWithinReachableRange("),
            "ordinary editors retain Sable reach");
        assertTrue(move.contains("MoveRules.distSq(panel.getX(), panel.getY(), panel.getZ(), eye.x, eye.y, eye.z)"),
            "the 3-D player-eye-to-panel distance feeds the every-phase gate");
        assertTrue(move.contains("eye.x, eye.y, eye.z, null)"), "the operator can move a panel far from its host");
        assertFalse(move.contains("currentNearHost("),
            "no host gate on the panel's current position (an edge-summoned panel must be draggable back)");
        assertFalse(move.contains("OWNERS.tryClaim"), "claims happen only inside the pure decision (BEGIN)");
        assertFalse(move.contains("OWNERS.tryClaim(entityId, who, now)) return;"),
            "a MOVE never self-claims a free lock");
        assertTrue(move.contains("if (d == Decision.GRABBED) return;"), "a grab moves nothing");
        assertTrue(move.contains("return sw.getBlockState(bp).getCollisionShape(sw, bp).isEmpty();"),
            "a target inside a solid block is illegal");

        String rules = read("network/ArPanelMoveRules.java");
        assertTrue(rules.contains("if (!owners.isOwner(entityId, sender, nowMs)) return Decision.DROPPED_NOT_HOLDER;"),
            "MOVE continues only for the current legitimate holder");
        assertTrue(rules.contains("if (!(eyeToPanelSq <= MAX_REACH * MAX_REACH)) return Decision.DROPPED_PANEL_TOO_FAR;"),
            "the player-to-panel reach is checked before any phase logic");
        assertTrue(rules.contains("owners.sweep(nowMs);"), "stale locks are swept on every packet");
        assertFalse(rules.contains("heldBy("), "no last-holder bypass for expired claims");
    }

    @Test
    void entityKeepsTheVanillaPositionAndPredictsOnADisplayPose() throws IOException {
        String entity = read("entity/ArPanelEntity.java");
        assertTrue(entity.contains("super.lerpTo(x, y, z, yRot, xRot, steps);"),
            "vanilla sync lands on the entity position as usual");
        assertFalse(entity.contains("setPos("), "the display never rewrites the entity position");
        assertTrue(entity.contains("pose.predict(x, y, z);") && entity.contains("pose.endPrediction(getX(), getY(), getZ());"),
            "prediction lives on the display pose and ends back on the latest authority");
        String renderer = read("client/renderer/ArPanelRenderer.java");
        assertTrue(renderer.contains("p.arDisplayX() - frame.eye.x") && renderer.contains("p.arDisplayY() - frame.eye.y")
            && renderer.contains("p.arDisplayZ() - frame.eye.z"),
            "rendering reads the display pose");
        String screen = read("client/ArGraphScreen.java");
        assertTrue(screen.contains("displayCenter(p)"), "hit testing reads the same display pose");
    }

    @Test
    void interactionScreenFreezesOffPanelAndNeverSwallowsARelease() throws IOException {
        String screen = read("client/ArGraphScreen.java");
        assertTrue(screen.contains("ArPanelViewMath.releasePoint("), "release routes through releasePoint");
        // 出界只清 hover：-1000 不再交给编辑器的 mouseMoved / mouseReleased
        // Off-panel only clears the hover: -1000 never reaches mouseMoved / mouseReleased.
        assertFalse(screen.contains("handleMouseMoved(-1000"), "no sentinel mouseMoved (a dragged node would fly)");
        assertFalse(screen.contains("handleMouseMoved(ArPanelViewMath.OFF_PANEL"), "no sentinel mouseMoved");
        assertFalse(screen.contains("handleMouseReleased(-1000"), "no raw sentinel release");
        int moved = screen.indexOf("public void handleMouseMoved(");
        int clicked = screen.indexOf("public boolean handleMouseClicked(", moved);
        assertTrue(moved > 0 && clicked > moved);
        String movedBody = screen.substring(moved, clicked);
        assertEquals(1, count(movedBody, "super.handleMouseMoved("), "mouseMoved forwards only on content");
        assertTrue(movedBody.indexOf("clearHover();") < movedBody.indexOf("super.handleMouseMoved("),
            "the off-panel branch clears the hover without forwarding");

        // Alt 转视角不可吞掉未收口的释放
        // Alt look-around must not swallow an unreleased release.
        int rel = screen.indexOf("public boolean handleMouseReleased(");
        int relEnd = screen.indexOf("super.handleMouseReleased(", rel);
        assertTrue(rel > 0 && relEnd > rel);
        assertFalse(screen.substring(rel, relEnd).contains("looking"), "the release path ignores look mode");

        // 点击头栏后松开仍抓取，下一次点击放下。 / Keep carrying after release and place on the next click.
        String press = screen.substring(clicked, rel);
        assertTrue(press.contains("if (btn == 0) finishPanelDrag();"));
        assertFalse(screen.substring(rel, relEnd).contains("finishPanelDrag();"));
        assertTrue(screen.contains("ArPanelMovePacket.cancel(panelId)"));
        assertTrue(screen.contains("p.arAwaitPlacement()"));
        assertEquals(3, count(screen, "finishPanelDrag();"), "second click, close and removal settle the panel");
        assertTrue(screen.contains("ArPanelMovePacket.end(panelId"), "the final target is sent unthrottled");
        assertTrue(screen.contains("ArPanelMovePacket.begin(panelId)"), "the grab claims ownership first");
        assertTrue(screen.contains("panelDrag.leaseDue(System.currentTimeMillis())"), "lease renewed while held still");
        assertTrue(screen.contains("ArPanelViewMath.projectedDelta("), "drag deltas are projected-position differences");
        assertTrue(screen.contains("ArPanelContentSurface.layoutW()") && screen.contains("ArPanelContentSurface.layoutH()"),
            "integer layout = Screen.width/height (rounded up)");
    }

    @Test
    void contentSurfaceRebindsItsFboAfterClearAndSplitsTheTwoSizes() throws IOException {
        String surface = read("client/renderer/ArPanelContentSurface.java");
        int clear = surface.indexOf("target.clear(Minecraft.ON_OSX);");
        int rebind = surface.indexOf("target.bindWrite(false);", clear);
        int paint = surface.indexOf("painter.paint(g, mc, iw, ih);");
        assertTrue(clear > 0 && rebind > clear && paint > rebind,
            "vanilla RenderTarget.clear ends with unbindWrite — re-bind this panel's FBO before painting");
        int copy = surface.indexOf("glCopyTexSubImage2D(");
        assertTrue(copy > rebind, "the copy reads the re-bound FBO");
        assertTrue(surface.contains("final int iw = layoutW(), ih = layoutH();"), "painter layout uses the rounded-up set");
        assertTrue(surface.contains("final float vw = (float) viewW(), vh = (float) viewH();"),
            "the ortho projection uses the unrounded size");
    }

    @Test
    void hudOrderAndOverlayFixStayIntact() throws IOException {
        // 批 1 红屏修复的落点不得被本批改动：内容 quad 写 NO_OVERLAY，HUD 阶段先内容面后四边形。
        // The batch-1 red-screen fix must survive this batch: the content quad writes NO_OVERLAY,
        // and the HUD stage paints the content surface before the quads.
        String renderer = read("client/renderer/ArPanelRenderer.java");
        assertTrue(renderer.contains(".setOverlay(OverlayTexture.NO_OVERLAY)"), "NO_OVERLAY on the content quad");
        assertFalse(renderer.contains(".setUv1(0, 0)"), "no hurt-overlay UV1");
        assertTrue(renderer.contains("ArPanelViewMath.headerRect(hw, hh)"), "the header band is drawn from the hit-test rectangle");
        String setup = read("client/ClientSetup.java");
        int surfaces = setup.indexOf("ArPanelContentSurface.renderAll(mc, ArPanelFrame.contentPanels());");
        int quads = setup.indexOf(".drawAllAtHudStage(mc, ArPanelFrame.panels());");
        assertTrue(surfaces > 0 && quads > surfaces, "content surface first, panel quads second");
        // 20 TPS 只能作后备，常规采样读取本帧画好的光标和视角。
        // The 20 Hz tick is a fallback. Normal sampling sees the cursor and camera of the rendered frame.
        assertTrue(setup.indexOf("ArPanelStreams.afterRender(mc);") > quads, "publish after the HUD panel pass");
        assertTrue(renderer.contains("emitFlatQuad(border, m, c,"), "blank screens keep their background");
        int pose = setup.indexOf("p.arAdvanceSmoothing(partialTick);");
        int camera = setup.indexOf("ArPanelFrame.capture(mc, event, tracked);");
        assertTrue(pose > 0 && camera > pose && surfaces > camera,
            "update display poses before selecting panels and painting their surfaces");
        assertTrue(setup.contains("RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES"),
            "capture depth after solid blocks and before translucent glass");
        assertTrue(setup.contains("ArPanelClientState::onUseItem"), "supplemental glass picking registered");
        assertTrue(renderer.contains("ArPanelFrame.draw(mc,"), "panel quads use the captured depth");
        assertFalse(renderer.contains("entitiesForRendering()"), "only the client panel index is visited");
    }
}
