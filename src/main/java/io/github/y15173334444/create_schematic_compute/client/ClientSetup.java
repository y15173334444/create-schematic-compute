package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.CncGearboxBlockEntity;
import io.github.y15173334444.create_schematic_compute.blocks.ProgrammableTransmissionBlockEntity;
import io.github.y15173334444.create_schematic_compute.blocks.RadarBlockEntity;
import io.github.y15173334444.create_schematic_compute.entity.ControlSeatEntity;
import io.github.y15173334444.create_schematic_compute.items.PortableTerminalItem;
import io.github.y15173334444.create_schematic_compute.network.ArPanelDeviceSyncPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelFeedPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelLiveSync;
import io.github.y15173334444.create_schematic_compute.network.ScanSableResponsePacket;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorPerfSettings;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelFrame;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelRenderer;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.minecraft.client.resources.model.ModelResourceLocation;

@EventBusSubscriber(modid = SchematicCompute.MOD_ID, value = Dist.CLIENT)
public class ClientSetup {
    public static final ModelResourceLocation SCANNER_MODEL = ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "block/radar_scanner"));

    @net.neoforged.bus.api.SubscribeEvent
    public static void onAtlasStitched(TextureAtlasStitchedEvent event) {
        CreativeTabBanner.onAtlasStitched(event.getAtlas());
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void registerModels(ModelEvent.RegisterAdditional event) {
        event.register(SCANNER_MODEL);
        event.register(ModelResourceLocation.standalone(CncGearboxVisual.FRONT_SHAFT.modelLocation()));
        event.register(ModelResourceLocation.standalone(CncGearboxVisual.REAR_SHAFT.modelLocation()));
        event.register(ModelResourceLocation.standalone(TransmissionVisual.FRONT_SHAFT.modelLocation()));
        event.register(ModelResourceLocation.standalone(TransmissionVisual.REAR_SHAFT.modelLocation()));
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            // 数据文件夹随启动落地（nbs / graphs）——此前只在首次导出时惰性出现，玩家
            // 想放文件进来时没有可寻的落点（历史遗留）；IO 失败只记日志不崩启动。
            // Data folders land at startup (nbs / graphs) — they used to appear lazily on
            // the first export, leaving no discoverable drop point; IO failures log only.
            ModFolders.ensureCreated();
            // E2：注册客户端 ACK 汇点 —— GraphEditAckPacket（network）→ GraphEditor（UI）
            // 的解耦路由，网络层不再 import 编辑器。
            // E2: register the client ACK sink — the decoupled route from
            // GraphEditAckPacket (network) to GraphEditor (UI); the network layer no
            // longer imports the editor.
            io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket
                .setClientSink(new GraphAckRouter());
            ScanSableResponsePacket.clientHandler = PortableTerminalScreen::onSableScanResult;
            // C 阶段步骤 5：控制台响应汇点 —— ConsoleResponsePacket(network) → 打开的图编辑器
            // 控制台（client）的解耦路由，网络层不 import 编辑器（与上方 ACK 汇点同款手法）。
            // Phase-C step 5: the console response sink — the decoupled route from
            // ConsoleResponsePacket (network) to the open graph editor's console (client);
            // the network layer never imports the editor (the same playbook as the ACK sink above).
            io.github.y15173334444.create_schematic_compute.network.ConsoleResponsePacket.clientHandler =
                GraphConsole::deliverToOpenEditor;
            PortableTerminalItem.screenOpener = p -> Minecraft.getInstance().setScreen(new PortableTerminalScreen(p));
            // 在透明层之前保存相机和深度，实际绘制仍在本帧 HUD 前。
            // Snapshot the camera and depth before translucency. Paint before the HUD in this same frame.
            NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, ClientSetup::onLevelStage);
            NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.RenderGuiEvent.Pre.class,
                ClientSetup::onRenderGuiPre);
            NeoForge.EVENT_BUS.addListener(RenderGuiLayerEvent.Pre.class, ClientSetup::onRenderGuiLayerPre);
            NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.MovementInputUpdateEvent.class, movement -> {
                var mc = Minecraft.getInstance();
                if (mc.screen instanceof ArGraphScreen ar && movement.getEntity() == mc.player)
                    ar.applyMovement(movement.getInput());
            });
            NeoForge.EVENT_BUS.addListener(ArPanelClientState::onUseItem);
            NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, unload -> {
                if (unload.getLevel().isClientSide() && unload.getLevel() == Minecraft.getInstance().level)
                    releasePanels();
            });
            // AR 图面板：开屏包可能早于实体追踪包到达——每 tick 重试挂起的开屏（ArPanelClientState）
            // AR graph panel: the open packet can beat the entity's tracking packet — retry a
            // deferred open each tick (ArPanelClientState).
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                net.neoforged.neoforge.client.event.ClientTickEvent.Post.class,
                tick -> ArPanelClientState.clientTick());
            // AR 图面板：实体右键/召唤回包都开 AR 交互屏（common 类只持钩子，不 import client）
            // AR graph panel: entity right-click and the summon reply both open the AR
            // interaction screen (the common class holds the hook only, never imports client).
            io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity.screenOpener =
                ArPanelClientState::interact;
            io.github.y15173334444.create_schematic_compute.network.ArPanelOpenPacket.clientHandler =
                ArPanelClientState::requestOpen;
            // 面板图的初始快照与增量互相独立。 / Initial panel snapshots and live deltas travel separately.
            ArPanelGraphPacket.clientHandler = ArPanelClientState::receive;
            ArPanelFeedPacket.clientHandler = ArPanelStreams::receive;
            ArPanelViewPacket.clientHandler = ArPanelStreams::receive;
            ArPanelDeviceSyncPacket.clientHandler = packet -> {
                if (Minecraft.getInstance().screen instanceof ArGraphScreen screen) screen.receiveDevice(packet);
            };
            ArPanelLiveSync.graphAt = ArPanelClientState::graphAt;
            ArPanelLiveSync.running = ArPanelClientState::syncRunning;
            ArPanelLiveSync.eval = ArPanelClientState::syncEval;
            ArPanelLiveSync.flipflops = ArPanelClientState::syncFlipflops;
            ArPanelLiveSync.busBands = ArPanelClientState::syncBusBands;
            // AR 图面板批 3：服务端权威完整位姿同步汇点（含滚转；支持后来者 / 拖放回落 / 解锚）
            // AR panel batch 3: authoritative full-pose sync sink (roll included).
            io.github.y15173334444.create_schematic_compute.network.ArPanelPoseSyncPacket.clientHandler =
                pkt -> {
                    Minecraft m = Minecraft.getInstance();
                    if (m.level != null
                        && m.level.getEntity(pkt.entityId()) instanceof io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity panel) {
                        panel.arOnAuthorityPose(pkt.x(), pkt.y(), pkt.z(), pkt.orientation(), pkt.snap(), pkt.anchored());
                    }
                };
            // 宿主套件（波 2）：把泛用屏开启实现注册进 api 门面的 client-only 钩子
            // （专用服务器上钩子恒空，openEditor 在服务端抛 ISE）——api 包不 import
            // client 类件的纪律由这条委托边维持。
            // Host suite (wave 2): register the generic-screen opener into the api
            // facade's client-only hook (empty on dedicated servers, openEditor throws
            // there); the api-never-imports-client discipline rides this delegate edge.
            io.github.y15173334444.create_schematic_compute.api.HostGraphs.registerEditorOpener(
                io.github.y15173334444.create_schematic_compute.client.editor.HostGraphScreens::open);
            // CNC 齿轮箱 Flywheel 视觉（两端独立旋转体）；Flywheel 不可用时 vanilla renderer 兜底
            dev.engine_room.flywheel.api.visualization.VisualizerRegistry.setVisualizer(
                SchematicCompute.CNC_GEARBOX_BE.get(),
                new dev.engine_room.flywheel.api.visualization.BlockEntityVisualizer<>() {
                    @Override
                    public dev.engine_room.flywheel.api.visual.BlockEntityVisual<? super CncGearboxBlockEntity>
                    createVisual(dev.engine_room.flywheel.api.visualization.VisualizationContext ctx,
                                 CncGearboxBlockEntity be, float partialTick) {
                        return new CncGearboxVisual(ctx, be, partialTick);
                    }

                    @Override
                    public boolean skipVanillaRender(CncGearboxBlockEntity be) {
                        return be.getLevel() != null
                            && dev.engine_room.flywheel.api.visualization.VisualizationManager
                                .supportsVisualization(be.getLevel());
                    }
                });
            // 可编程变速器 Flywheel 视觉（CNC 同款轴承效果：两端独立旋转体，输入端随
            // 网络、输出端随程序目标转速）；Flywheel 不可用时 vanilla renderer 兜底
            dev.engine_room.flywheel.api.visualization.VisualizerRegistry.setVisualizer(
                SchematicCompute.TRANSMISSION_BE.get(),
                new dev.engine_room.flywheel.api.visualization.BlockEntityVisualizer<>() {
                    @Override
                    public dev.engine_room.flywheel.api.visual.BlockEntityVisual<? super ProgrammableTransmissionBlockEntity>
                    createVisual(dev.engine_room.flywheel.api.visualization.VisualizationContext ctx,
                                 ProgrammableTransmissionBlockEntity be, float partialTick) {
                        return new TransmissionVisual(ctx, be, partialTick);
                    }

                    @Override
                    public boolean skipVanillaRender(ProgrammableTransmissionBlockEntity be) {
                        return be.getLevel() != null
                            && dev.engine_room.flywheel.api.visualization.VisualizationManager
                                .supportsVisualization(be.getLevel());
                    }
                });
        });
    }
    /**
     * 客户端退世界：清空客户端雷达注册表（P2-15）。与 SchematicCompute 里
     * {@code GraphEditor.clearTempView()} 的 LoggingOut 清理同事件——区块卸载钩子之外的
     * 兜底，防止换服务器/换世界残留指向已释放 Level 的死雷达供锁定 UI 遍历。
     * Client leaves the world: clear the client radar registry (P2-15). Same
     * {@code LoggingOut} event as SchematicCompute's {@code GraphEditor.clearTempView()}
     * cleanup — a backstop beyond the chunk-unload hook so switching servers/worlds never
     * leaves dead radars pointing at a released Level for the lock UI to iterate.
     */
    @net.neoforged.bus.api.SubscribeEvent
    public static void onClientLoggingOut(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        // 开始重连时还会触发一次空登出，不要清掉上一局的断线现场。
        // Starting a reconnect also fires an empty logout. Keep the preceding disconnect's view.
        if (event.getPlayer() != null)
            io.github.y15173334444.create_schematic_compute.client.editor.AbstractGraphScreen.onWorldLogout(Minecraft.getInstance().screen);
        RadarBlockEntity.clearClientRadars();
        releasePanels();
    }

    private static void releasePanels() {
        capturedBeforeTranslucency = false;
        ArPanelEntity.clearClientPanels();
        ArPanelFrame.reset();
        ArPanelContentSurface.releaseAll(Minecraft.getInstance());
        ArPanelClientState.reset();
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SchematicCompute.CONTROL_SEAT_ENTITY.get(), NoRenderEntityRenderer::new);
        event.registerEntityRenderer(SchematicCompute.AR_PANEL_ENTITY.get(),
            io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelRenderer::new);
        event.registerBlockEntityRenderer(SchematicCompute.CNC_GEARBOX_BE.get(), CncGearboxRenderer::new);
        event.registerBlockEntityRenderer(SchematicCompute.TRANSMISSION_BE.get(), TransmissionRenderer::new);
    }

    private static boolean capturedBeforeTranslucency;

    private static void onLevelStage(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES
                && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || event.getCamera() != mc.gameRenderer.getMainCamera()) return;
        // 透明层可能写深度，包括染色玻璃。优先在方块实体之后取样。
        // 若替代渲染器跳过中间阶段，才在世界末尾取样，避免同帧推进两次。
        // Glass can write depth. Sample before translucency, falling back to the final stage
        // only if a replacement renderer omitted the earlier event.
        if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            boolean skip = capturedBeforeTranslucency;
            capturedBeforeTranslucency = false;
            if (skip) return;
        } else {
            capturedBeforeTranslucency = true;
        }
        var tracked = ArPanelEntity.clientPanels();
        if (tracked.isEmpty()) {
            ArPanelFrame.reset();
            return;
        }
        // 所有追踪面板都推进显示位，重新入镜不会从旧位置跳回。
        // Advance every tracked pose so resuming a culled panel never replays old motion.
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var p : tracked) p.arAdvanceSmoothing(partialTick);
        ArPanelFrame.capture(mc, event, tracked);
        if (mc.screen instanceof ArGraphScreen ar) ar.updatePanelDrag(0);
    }

    /** 只跳过操作者的原版准星层。彩色放置标记由面板单独绘制。
     *  Skip only the operator's vanilla crosshair layer. The panel draws its own placement reticle. */
    public static void onRenderGuiLayerPre(RenderGuiLayerEvent.Pre event) {
        if (VanillaGuiLayers.CROSSHAIR.equals(event.getName())
                && Minecraft.getInstance().screen instanceof ArGraphScreen && EditorPerfSettings.hideArCrosshair()) {
            event.setCanceled(true);
        }
    }

    public static void onRenderGuiPre(net.neoforged.neoforge.client.event.RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        // 先回收超额纹理，再画全部面板。 / Retire excess textures before drawing every visible panel.
        ArPanelContentSurface.renderAll(mc, ArPanelFrame.contentPanels());
        ArPanelRenderer.drawAllAtHudStage(mc, ArPanelFrame.panels());
        if (mc.screen instanceof ArGraphScreen ar) ar.drawPlacement(event.getGuiGraphics());
        // 画布提交后，指针与运镜都已更新。 / The canvas pass has updated both pointer and camera.
        ArPanelStreams.afterRender(mc);
    }

    /** 不渲染任何东西的实体渲染器 */
    public static class NoRenderEntityRenderer extends EntityRenderer<ControlSeatEntity> {
        public NoRenderEntityRenderer(EntityRendererProvider.Context ctx) { super(ctx); }
        @Override public ResourceLocation getTextureLocation(ControlSeatEntity entity) { return ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "textures/entity/control_seat.png"); }
        @Override
        public void render(ControlSeatEntity entity, float yaw, float partialTick, com.mojang.blaze3d.vertex.PoseStack poseStack, net.minecraft.client.renderer.MultiBufferSource buffer, int light) {}
    }
}
