package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.CncGearboxBlockEntity;
import io.github.y15173334444.create_schematic_compute.blocks.ProgrammableTransmissionBlockEntity;
import io.github.y15173334444.create_schematic_compute.blocks.RadarBlockEntity;
import io.github.y15173334444.create_schematic_compute.entity.ControlSeatEntity;
import io.github.y15173334444.create_schematic_compute.items.PortableTerminalItem;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelLiveSync;
import io.github.y15173334444.create_schematic_compute.network.ScanSableResponsePacket;
import net.minecraft.client.Minecraft;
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
            // AR 图面板内容面的离屏入口：显式挂游戏总线（仓内 ServerStopping/LoggingOut 同款
            // 范式）——@EventBusSubscriber 默认总线存疑，2026-12-20 实机零触发实证后改走这里。
            // The offscreen entry for the AR panel content surface: explicit game-bus
            // registration (the repo's ServerStopping/LoggingOut playbook) — the
            // @EventBusSubscriber default bus proved unreliable (zero invocations
            // in-game on 2026-12-20), so the hook lives here.
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                net.neoforged.neoforge.client.event.RenderGuiEvent.Pre.class,
                ClientSetup::onRenderGuiPre);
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
        RadarBlockEntity.clearClientRadars();
        // AR 图面板：逐面板离屏面与挂起的开屏随世界一起释放（防跨世界残留串图）
        // AR graph panels: the per-panel offscreen surfaces and any pending open go with the
        // world (nothing survives into the next world to mix graphs).
        io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface
            .releaseAll(Minecraft.getInstance());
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

    /**
     * AR 图面板内容面的离屏绘制入口（GUI 阶段，世界管线收工之后——方案 D7 与
     * {@code monitor-hud-mode-design.md} §八的区分点）。仅在世界中时跑；主菜单不跑。
     * 注册走 clientSetup 里的 {@code NeoForge.EVENT_BUS.addListener}（游戏总线显式挂）。
     * Offscreen entry for the AR panel content surface (GUI stage, after the world
     * pipeline is done — the plan's D7 distinction from {@code monitor-hud-mode-design.md}
     * §8). Runs only in-world; never on the main menu. Registered on the game bus via
     * {@code NeoForge.EVENT_BUS.addListener} in clientSetup.
     */
    public static void onRenderGuiPre(net.neoforged.neoforge.client.event.RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!renderGuiHookSeen) {
            renderGuiHookSeen = true;
            SchematicCompute.LOGGER.info("[ardiag] RenderGuiEvent.Pre hook fired (once)");
        }
        // 本客户端追踪到的面板：每帧按 RenderGuiEvent.Pre 的 partialTick 推进显示位（Sable 锚定直出
        // lastPose→logicalPose 插值、无二次低通；世界锚定保留批 2 平滑），渲染与点击命中共用同一基和位置。
        // Tracked panels: advance display pose with RenderGuiEvent.Pre's partialTick (direct
        // lastPose→logicalPose interpolation for Sable-anchored panels; batch-2 smoothstep for
        // world-anchored panels), shared by rendering and hit-testing.
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var panels = io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelRenderer
            .trackedPanels(mc);
        for (var p : panels) p.arAdvanceSmoothing(partialTick);
        io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface
            .renderAll(mc, panels);
        // 顺序：先写离屏内容面，再在 HUD 阶段画面板四边形（ArPanelRenderer.drawAllAtHudStage）。
        // Order: paint the offscreen content surface first, then draw the panel quads at the
        // HUD stage (ArPanelRenderer.drawAllAtHudStage).
        io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelRenderer
            .drawAllAtHudStage(mc, panels);
    }

    private static boolean renderGuiHookSeen;

    /** 不渲染任何东西的实体渲染器 */
    public static class NoRenderEntityRenderer extends EntityRenderer<ControlSeatEntity> {
        public NoRenderEntityRenderer(EntityRendererProvider.Context ctx) { super(ctx); }
        @Override public ResourceLocation getTextureLocation(ControlSeatEntity entity) { return ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "textures/entity/control_seat.png"); }
        @Override
        public void render(ControlSeatEntity entity, float yaw, float partialTick, com.mojang.blaze3d.vertex.PoseStack poseStack, net.minecraft.client.renderer.MultiBufferSource buffer, int light) {}
    }
}
