package io.github.y15173334444.create_schematic_compute;

import io.github.y15173334444.create_schematic_compute.blocks.*;
import io.github.y15173334444.create_schematic_compute.creative.CreativeSectionRegistry;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.entity.ControlSeatEntity;
import io.github.y15173334444.create_schematic_compute.items.PortableTerminalItem;
import com.simibubi.create.api.schematic.nbt.SafeNbtWriterRegistry;
import com.simibubi.create.api.schematic.nbt.SafeNbtWriterRegistry.SafeNbtWriter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.network.ArPanelSessions;

@Mod(SchematicCompute.MOD_ID)
public class SchematicCompute {
    public static final String MOD_ID = "create_schematic_compute";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public static final DeferredHolder<Block, BlueprintBlock> BLUEPRINT_BLOCK =
            BLOCKS.register("blueprint", () -> new BlueprintBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> BLUEPRINT_ITEM =
            ITEMS.register("blueprint", () -> new BlockItem(BLUEPRINT_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BlueprintBlockEntity>> BLUEPRINT_BE =
            BLOCK_ENTITIES.register("blueprint", () -> BlockEntityType.Builder.of(BlueprintBlockEntity::new, BLUEPRINT_BLOCK.get()).build(null));

    // 转速代理控制器
    public static final DeferredHolder<Block, SpeedProxyBlock> SPEED_PROXY_BLOCK =
            BLOCKS.register("speed_proxy", () -> new SpeedProxyBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> SPEED_PROXY_ITEM =
            ITEMS.register("speed_proxy", () -> new BlockItem(SPEED_PROXY_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SpeedProxyBlockEntity>> SPEED_PROXY_BE =
            BLOCK_ENTITIES.register("speed_proxy", () -> BlockEntityType.Builder.of(SpeedProxyBlockEntity::new, SPEED_PROXY_BLOCK.get()).build(null));

    // 数控齿轮箱（Kinetic 线 + 组合式图托管）
    public static final DeferredHolder<Block, ProgrammableTransmissionBlock> TRANSMISSION_BLOCK =
            BLOCKS.register("programmable_transmission", () -> new ProgrammableTransmissionBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> TRANSMISSION_ITEM =
            ITEMS.register("programmable_transmission", () -> new BlockItem(TRANSMISSION_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ProgrammableTransmissionBlockEntity>> TRANSMISSION_BE =
            BLOCK_ENTITIES.register("programmable_transmission", () -> BlockEntityType.Builder.of(ProgrammableTransmissionBlockEntity::new, TRANSMISSION_BLOCK.get()).build(null));
    public static final DeferredHolder<Block, CncGearboxBlock> CNC_GEARBOX_BLOCK =
            BLOCKS.register("cnc_gearbox", () -> new CncGearboxBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> CNC_GEARBOX_ITEM =
            ITEMS.register("cnc_gearbox", () -> new BlockItem(CNC_GEARBOX_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CncGearboxBlockEntity>> CNC_GEARBOX_BE =
            BLOCK_ENTITIES.register("cnc_gearbox", () -> BlockEntityType.Builder.of(CncGearboxBlockEntity::new, CNC_GEARBOX_BLOCK.get()).build(null));

    // 编程计算机
    public static final DeferredHolder<Block, ProgramComputerBlock> PROGRAM_BLOCK =
            BLOCKS.register("program_computer", () -> new ProgramComputerBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> PROGRAM_ITEM =
            ITEMS.register("program_computer", () -> new BlockItem(PROGRAM_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ProgramComputerBlockEntity>> PROGRAM_BE =
            BLOCK_ENTITIES.register("program_computer", () -> BlockEntityType.Builder.of(ProgramComputerBlockEntity::new, PROGRAM_BLOCK.get()).build(null));

    // 姿态传感器
    public static final DeferredHolder<Block, SensorBlock> SENSOR_BLOCK =
            BLOCKS.register("sensor", () -> new SensorBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> SENSOR_ITEM =
            ITEMS.register("sensor", () -> new BlockItem(SENSOR_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SensorBlockEntity>> SENSOR_BE =
            BLOCK_ENTITIES.register("sensor", () -> BlockEntityType.Builder.of(SensorBlockEntity::create, SENSOR_BLOCK.get()).build(null));

    // 控制座椅
    public static final DeferredHolder<Block, ControlSeatBlock> CONTROL_SEAT_BLOCK =
            BLOCKS.register("control_seat", () -> new ControlSeatBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> CONTROL_SEAT_ITEM =
            ITEMS.register("control_seat", () -> new BlockItem(CONTROL_SEAT_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ControlSeatBlockEntity>> CONTROL_SEAT_BE =
            BLOCK_ENTITIES.register("control_seat", () -> BlockEntityType.Builder.of(ControlSeatBlockEntity::create, CONTROL_SEAT_BLOCK.get()).build(null));
    public static final DeferredHolder<EntityType<?>, EntityType<ControlSeatEntity>> CONTROL_SEAT_ENTITY =
            ENTITIES.register("control_seat", () -> EntityType.Builder.of(ControlSeatEntity::new, MobCategory.MISC)
                    .sized(0.001f, 0.001f).noSummon().noSave().build("control_seat"));

    // AR 图面板（世界悬浮图编辑窗口，单人操作、多人观看；持久化，见 ArPanelEntity）
    // The AR graph panel (floating graph editor, one operator with multiple viewers; persistent,
    // see ArPanelEntity).
    public static final DeferredHolder<EntityType<?>, EntityType<ArPanelEntity>> AR_PANEL_ENTITY =
            ENTITIES.register("ar_panel", () -> EntityType.Builder.of(ArPanelEntity::new, MobCategory.MISC)
                    .sized(ArPanelEntity.PANEL_WIDTH, ArPanelEntity.PANEL_HEIGHT)
                    .noSummon().clientTrackingRange(128).updateInterval(2).build("ar_panel"));

    // 显示器
    public static final DeferredHolder<Block, MonitorBlock> MONITOR_BLOCK =
            BLOCKS.register("monitor", () -> new MonitorBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> MONITOR_ITEM =
            ITEMS.register("monitor", () -> new BlockItem(MONITOR_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MonitorBlockEntity>> MONITOR_BE =
            BLOCK_ENTITIES.register("monitor", () -> BlockEntityType.Builder.of(MonitorBlockEntity::create, MONITOR_BLOCK.get()).build(null));

    // 雷达方块
    public static final DeferredHolder<Block, RadarBlock> RADAR_BLOCK =
            BLOCKS.register("radar", () -> new RadarBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> RADAR_ITEM =
            ITEMS.register("radar", () -> new BlockItem(RADAR_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RadarBlockEntity>> RADAR_BE =
            BLOCK_ENTITIES.register("radar", () -> BlockEntityType.Builder.of(RadarBlockEntity::create, RADAR_BLOCK.get()).build(null));

    // 动力仪表（Create 官方表同款 3 轴放置 + 动力网络读数 + 图宿主）
    public static final DeferredHolder<Block, KineticGaugeBlock> KINETIC_GAUGE_BLOCK =
            BLOCKS.register("kinetic_gauge", () -> new KineticGaugeBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> KINETIC_GAUGE_ITEM =
            ITEMS.register("kinetic_gauge", () -> new BlockItem(KINETIC_GAUGE_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<KineticGaugeBlockEntity>> KINETIC_GAUGE_BE =
            BLOCK_ENTITIES.register("kinetic_gauge", () -> BlockEntityType.Builder.of(KineticGaugeBlockEntity::new, KINETIC_GAUGE_BLOCK.get()).build(null));

    // v1.2.6: 功放电脑（图宿主 + NBS 编辑器 + 音频频道发布）
    public static final DeferredHolder<Block, AmplifierComputerBlock> AMPLIFIER_COMPUTER_BLOCK =
            BLOCKS.register("amplifier_computer", () -> new AmplifierComputerBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> AMPLIFIER_COMPUTER_ITEM =
            ITEMS.register("amplifier_computer", () -> new BlockItem(AMPLIFIER_COMPUTER_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AmplifierComputerBlockEntity>> AMPLIFIER_COMPUTER_BE =
            BLOCK_ENTITIES.register("amplifier_computer", () -> BlockEntityType.Builder.of(AmplifierComputerBlockEntity::new, AMPLIFIER_COMPUTER_BLOCK.get()).build(null));

    // v1.2.6: 音响（哑端点，绑定频道在自身坐标发声）
    public static final DeferredHolder<Block, SpeakerBlock> SPEAKER_BLOCK =
            BLOCKS.register("speaker", () -> new SpeakerBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> SPEAKER_ITEM =
            ITEMS.register("speaker", () -> new BlockItem(SPEAKER_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SpeakerBlockEntity>> SPEAKER_BE =
            BLOCK_ENTITIES.register("speaker", () -> BlockEntityType.Builder.of(SpeakerBlockEntity::new, SPEAKER_BLOCK.get()).build(null));

    // v1.2.2: 便携终端物品
    public static final DeferredHolder<Item, PortableTerminalItem> PORTABLE_TERMINAL =
            ITEMS.register("portable_terminal", () -> new PortableTerminalItem(new Item.Properties()));

    /** 创造栏主 tab；CreativeTabBanner 靠它做「当前 tab 是否自家」的身份判定。
     *  放在全部物品 holder 之后：字段初始化器按文本顺序引用，垫前的简单名前向引用是非法的。
     *  The main creative tab; CreativeTabBanner identity-checks against it. Kept after all
     *  item holders: field initializers reference by simple name in textual order, so a
     *  forward reference before them is illegal. */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB_MAIN =
            TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + MOD_ID))
                    .icon(() -> new ItemStack(BLUEPRINT_ITEM.get()))
                    .displayItems((params, output) -> {
                        output.accept(BLUEPRINT_ITEM.get());
                        output.accept(SPEED_PROXY_ITEM.get());
                        output.accept(TRANSMISSION_ITEM.get());
                        output.accept(CNC_GEARBOX_ITEM.get());
                        output.accept(KINETIC_GAUGE_ITEM.get());
                        output.accept(PROGRAM_ITEM.get());
                        output.accept(CONTROL_SEAT_ITEM.get());
                        output.accept(SENSOR_ITEM.get());
                        output.accept(MONITOR_ITEM.get());
                        output.accept(RADAR_ITEM.get());
                        output.accept(AMPLIFIER_COMPUTER_ITEM.get());
                        output.accept(SPEAKER_ITEM.get());
                        output.accept(PORTABLE_TERMINAL.get());

                        // 只把真实物品交给原版和搜索，横幅空行由客户端排版。
                        // Only real items enter the tab and search. Banner rows belong to the client.
                        for (var section : CreativeSectionRegistry.INSTANCE.sections()) {
                            for (var id : section.items()) {
                                BuiltInRegistries.ITEM.getOptional(id).ifPresent(output::accept);
                            }
                        }
                    }).build());

    public SchematicCompute(IEventBus modEventBus, ModContainer container) {
        LOGGER.info("{} initializing...", MOD_ID);
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        ENTITIES.register(modEventBus);
        TABS.register(modEventBus);

        // 服务器配置注册(SERVER 类型自动同步客户端;后续设置/调试面板的基建)
        // Server config registration (SERVER config auto-syncs to clients; foundation for settings/debug panels)
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);

        // 读方「上游点亮」的频道定义读口接线（graph 侧不直连 SignalBus，接口下沉同款）：
        // 连接门按线程作用域读各自键空间——客户端读包同步的本地定义（徽标同源），服务端读
        // 求值器写入的权威定义。
        // Reader-side "upstream lights up" channel-definition wiring (graph never reaches
        // SignalBus — the same interface-sinking discipline): the connect gate reads each
        // thread's own keyspace — the client sees the packet-synced local definitions (one
        // source with the badge), the server sees the evaluator-written authoritative ones.
        io.github.y15173334444.create_schematic_compute.graph.NodeGraph
            .setSignalBus(io.github.y15173334444.create_schematic_compute.network.SignalBus.PORT);

        // FORMULA 预算接线：graph 侧不直连 Config（接口下沉），根包把预算毫秒接进求值预算门面。
        // 配置未加载窗口（注册后、SERVER 配置装载前）get() 抛 IllegalStateException，与旧实现一致回退 3.0ms。
        // FORMULA budget wiring: graph does not reach into Config (interface sinking); the
        // root feeds the budget-ms source into the eval budget facade. In the pre-load window
        // get() throws IllegalStateException — fall back to 3.0ms, matching the old reader.
        io.github.y15173334444.create_schematic_compute.graph.FormulaCompute
            .setBudgetMsSource(() -> {
                try {
                    return Config.FORMULA_BUDGET_MS.get().doubleValue();
                } catch (IllegalStateException e) {
                    return 3.0; // ModConfigSpec 未加载时 get() 抛 IllegalStateException / ModConfigSpec throws before load
                }
            });
        // 自定义节点独立预算池同款接线（独立配置键 customNodeBudgetMs，与 FORMULA 池互不挤压）。
        // Same wiring for the custom-node independent pool (its own customNodeBudgetMs key;
        // never squeezes the FORMULA pool).
        io.github.y15173334444.create_schematic_compute.graph.CustomNodeCompute
            .setBudgetMsSource(() -> {
                try {
                    return Config.CUSTOM_NODE_BUDGET_MS.get().doubleValue();
                } catch (IllegalStateException e) {
                    return 3.0; // ModConfigSpec 未加载时 get() 抛 IllegalStateException / ModConfigSpec throws before load
                }
            });
        // SET_SONG 的 blob 字节同理接线（graph 不直连 BlobRegistry）。
        // Same sinking for SET_SONG's blob bytes (graph never touches BlobRegistry).
        io.github.y15173334444.create_schematic_compute.graph.OpExecutor
            .setBlobStore(io.github.y15173334444.create_schematic_compute.network.BlobRegistry::poll);

        // 在注册事件完成后再注册 SafeNbtWriter
        modEventBus.addListener(net.neoforged.neoforge.registries.RegisterEvent.class, event -> {
            if (event.getRegistryKey().equals(Registries.BLOCK_ENTITY_TYPE)) {
                registerSafeNbtWriters();
            }
        });

        // 注册方块实体渲染器 (仅客户端)
        modEventBus.addListener(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent.class, event -> {
            event.enqueueWork(() -> {
                net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(
                    MONITOR_BE.get(),
                    io.github.y15173334444.create_schematic_compute.client.renderer.MonitorBlockEntityRenderer::new
                );
                net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(
                    RADAR_BE.get(),
                    io.github.y15173334444.create_schematic_compute.client.renderer.RadarBlockEntityRenderer::new
                );
                net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(
                    KINETIC_GAUGE_BE.get(),
                    io.github.y15173334444.create_schematic_compute.client.renderer.KineticGaugeRenderer::new
                );
                // 功放电脑屏幕：开盖时在盖子内侧画频谱柱（数据由 BE 每刻下发）
                net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(
                    AMPLIFIER_COMPUTER_BE.get(),
                    io.github.y15173334444.create_schematic_compute.client.renderer.AmplifierComputerRenderer::new
                );
            });
        });

        // 服务器停止时清理全局状态（防止跨世界污染）
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.event.server.ServerStoppingEvent.class, event -> {
                ControlSeatBlockEntity.clearAllInputs();
                io.github.y15173334444.create_schematic_compute.radar.TargetAssignment.clearAll();
                io.github.y15173334444.create_schematic_compute.network.SignalBus.clear();
                io.github.y15173334444.create_schematic_compute.network.AudioBands.clear();
                io.github.y15173334444.create_schematic_compute.network.EditSessionRegistry.clearAll();
                ArPanelSessions.clear();
                io.github.y15173334444.create_schematic_compute.network.ArPanelMovePacket.clearServerState();
                io.github.y15173334444.create_schematic_compute.network.AllPackets.clearServerState();
                io.github.y15173334444.create_schematic_compute.compat.ArPanelSableBridge.clearServerState();
                io.github.y15173334444.create_schematic_compute.graph.FormulaCompute.clearAll();
                // R3 native 会话（§4.7-4）：世界级生命周期在停服撤柄——native 会话与程序
                // 缓存随世界回收，跨世界零残留（下次使用方懒建新会话）。
                // The R3 native session (§4.7-4): the world-scoped lifecycle withdraws the
                // handle at server stop — session + program cache recycle with the world,
                // nothing ghosts across worlds (the next user lazily creates a fresh one).
                io.github.y15173334444.create_schematic_compute.graph.FormulaNativeSession.clear();
                io.github.y15173334444.create_schematic_compute.graph.CustomNodeCompute.clearAll();
                // 跨 BE 观测设施（issue #25/#26）：生命周期注册表与口径 A 采集态一起撤 ——
                // 注册表是生命周期态（宿主条目跨存档不得留幽灵），采集态是 tick 态（epoch 表 /
                // 待判定记录 / 累计计数），两态与上方 SignalBus 等同属跨存档防污染面。
                // The cross-BE observation facility (issue #25/#26): the lifecycle registry and
                // the criterion-A collection state withdraw together — the registry is
                // lifecycle state (host entries must never ghost across worlds), the collection
                // state is tick state (epoch table / pending records / cumulative tallies);
                // both faces join SignalBus et al. above on the cross-world pollution guard.
                io.github.y15173334444.create_schematic_compute.graph.TopoStats.clearRegistry();
                io.github.y15173334444.create_schematic_compute.graph.TopoStats.clearCollection();
                // 求值遍的跨遍态同属跨存档防污染面：切边计划 + 上一 tick 末快照（ChannelCuts）与
                // hosts 求值序号（HostEvalPass）都是 tick 态，停服随世界一并撤——同 JVM 再进世界
                // 不得读到上一世界的旧快照 / 旧序号。
                // The evaluation pass's cross-pass state joins the cross-world pollution guard: the
                // cut plan + the last-tick snapshot (ChannelCuts) and the hosts eval ordinals
                // (HostEvalPass) are tick state and withdraw with the world at server stop —
                // re-entering a world in the same JVM must never read the previous world's stale
                // snapshot / ordinals.
                io.github.y15173334444.create_schematic_compute.graph.ChannelCuts.clearServerState();
                io.github.y15173334444.create_schematic_compute.blocks.HostEvalPass.clearServerState();
                LOGGER.info("{} cleared static state for server shutdown", MOD_ID);
            });
        // 玩家断开时清理其残留输入、协作会话与进行中的面板拖动锁（防止下次重连时泄漏/幽灵编辑者）
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent.class, event -> {
                var uuid = event.getEntity().getUUID();
                ControlSeatBlockEntity.clearPlayerInput(uuid);
                if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) {
                    ArPanelSessions.disconnect(sp, null);
                    io.github.y15173334444.create_schematic_compute.network.ArPanelMovePacket
                        .onPlayerLoggedOut(uuid, sp.server.getAllLevels());
                }
                io.github.y15173334444.create_schematic_compute.network.EditSessionRegistry.leaveAll(uuid);
            });
        // 清掉旧维度的面板授权和追踪索引。 / Drop panel grants and tracker entries in the previous dimension.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent.class, event -> {
                if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) {
                    ArPanelSessions.disconnect(sp, event.getFrom());
                }
            });
        // AR 图面板批 3：新玩家开始追踪面板实体（后来者 / 重进世界）时立即同步权威完整位姿（含滚转）
        // AR panel batch 3: send the authoritative full pose (roll included) when a player starts
        // tracking a panel (late joiners / world reload).
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.event.entity.player.PlayerEvent.StartTracking.class, event -> {
                if (event.getTarget() instanceof ArPanelEntity panel
                    && event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) {
                    var q = panel.arWorldOrientation();
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp,
                        io.github.y15173334444.create_schematic_compute.network.ArPanelPoseSyncPacket.of(
                            panel.getId(), true, panel.arAnchorSubLevelUuid() != null,
                            panel.getX(), panel.getY(), panel.getZ(), q));
                    ArPanelSessions.startTracking(sp, panel);
                }
            });
        // 不再追踪时撤销本面板的订阅和编辑授权。 / Untracking ends this panel's view and edit grant.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.event.entity.player.PlayerEvent.StopTracking.class, event -> {
                if (event.getTarget() instanceof ArPanelEntity panel
                    && event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) {
                    ArPanelSessions.stopTracking(sp, panel);
                }
            });
        // K6 交互面:模组指令注册(RegisterCommandsEvent 是游戏总线裸 Event)。
        // The K6 interaction surface: command registration (RegisterCommandsEvent is a plain game-bus event).
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.event.RegisterCommandsEvent.class,
            event -> SchematicComputeCommands.register(event.getDispatcher()));
        // K6:登录即下发公式预算权威值与该玩家的调整权限——面板显示不等第一次运行期修改。
        // K6: push the authoritative budget and the player's can-adjust ruling on login — the
        // panel never waits for the first runtime change.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent.class, event -> {
                if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp)
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp,
                        new io.github.y15173334444.create_schematic_compute.network.BudgetSyncPacket(
                            Config.formulaBudgetMsSafe(), sp.hasPermissions(2)));
            });
        // 客户端断开时清除临时视角（防止跨存档污染） / clear temp view on client disconnect (prevent cross-world pollution)
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut.class, event -> {
                io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.clearTempView();
            });

        // Watch 仅将区块排队，快照先到会因客户端尚无方块实体而丢失，恒定值也不会触发后续广播。
        // 在 Sent 时紧随区块包向该玩家补发运行中宿主的最新快照。尚未求值的宿主由首次广播覆盖。
        // Watch only queues the chunk. An early snapshot can arrive before its block entity,
        // and constant signals never trigger a resend. On Sent, follow the chunk packet with
        // each running host's latest snapshot. Hosts without one will broadcast on first evaluation.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.event.level.ChunkWatchEvent.Sent.class, event -> {
                for (var be : event.getChunk().getBlockEntities().values()) {
                    var gbe = GraphBlockEntities.resolve(be);
                    if (gbe == null || !gbe.isRunning()) continue;
                    var snap = gbe.getCachedEvalSnapshot();
                    if (snap == null || snap == io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot.EMPTY)
                        continue;
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(event.getPlayer(),
                        new io.github.y15173334444.create_schematic_compute.network.ClientboundGraphEvalPacket(
                            be.getBlockPos(), snap.outputs(), snap.debugTimes(),
                            snap.subOutputs(), snap.subDebugTimes(), snap.formulaSpreads()));
                }
            });

        // 每 tick 戳推进 — Pre 保持纯时间轴面（全局拓扑重排 §5.2 A 后：求值移 Post，
        // 预算池的「去重清空 + deadline 建立」随求值遍起点走（§5.5 强制连带），Pre 不再复位。
        // Per-tick stamp advances — Pre stays a pure time-axis face (after the global
        // topology reordering §5.2 A: evaluation moved to Post, and the budget pools'
        // "dedup clear + deadline establishment" ride the head of the evaluation pass
        // (§5.5's mandatory relocation); Pre no longer resets them.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.event.tick.ServerTickEvent.Pre.class, event -> {
                io.github.y15173334444.create_schematic_compute.network.BusTrace.tick();
                // AR 图面板批 3：每 tick 按结构 logicalPose 跟随锚定面板（O(面板数) UUID 查表，不扫全场），
                // 遍历完全部维度后兜底清理已不存在于任何维度的超时孤儿锁。
                // AR panel batch 3: follow Sable-anchored panels each tick via O(1) UUID lookup,
                // then purge expired orphan locks whose entity no longer exists in any level.
                for (var sw : event.getServer().getAllLevels()) {
                    ArPanelEntity.tickServerSableFollow(sw);
                }
                // 以跟随后的面板世界坐标校验。 / Validate against the panel's updated world position.
                ArPanelSessions.tick(event.getServer());
                long nowMs = System.currentTimeMillis();
                io.github.y15173334444.create_schematic_compute.network.ArPanelMovePacket.purgeOrphanedDrags(
                    id -> panelExistsInAnyLevel(event.getServer(), id), nowMs);
                // 口径 A 采集的时间轴（issue #26）：tick 戳推进（门控关 = 一次布尔读）。
                // The criterion-A collection's time axis (issue #26): the tick stamp advance
                // (one boolean read while gated off).
                io.github.y15173334444.create_schematic_compute.graph.TopoStats.beginCollectTick();
                // 控制台全局查询的按 tick 脏缓存时间轴（issue #29，§4.4 第 2 层）：tick 推进
                // 使缓存图失效——每 tick 至多重算一次 O(hosts+边) 构图，查询放大系数消解。
                // The per-tick dirty-cache time axis of the console's global queries (issue #29,
                // §4.4 layer 2): the advance invalidates the cached graph — at most one
                // O(hosts+edges) build per tick, dissolving the query amplification factor.
                io.github.y15173334444.create_schematic_compute.network.ConsoleQueryCache.advanceTick();
            });

        // Periodic BlobRegistry cleanup — expire stale incomplete blobs every 20 ticks
        final int[] blobCleanupTick = {0};
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            net.neoforged.neoforge.event.tick.ServerTickEvent.Post.class, event -> {
                // 宿主级拓扑序求值遍（§5.2 A 全局拓扑重排）：求值段从 BE tick 体移到这里，
                // 按 TopoStats.buildHostGraph 的拓扑序逐宿主求值——无环通道边全部同 tick 收敛
                // （S2 不动点），0/1 tick 翻转窗口全局关闭。§5.5 强制连带随遍起点走（预算池
                // deadline/去重复位在 HostEvalPass.runPostPass 开头）。观测设施零破坏的关键
                // 顺序：求值遍在前、Post 汇总在后——本 tick 记录与本 tick 写入的比对才成立。
                // The host-level topological evaluation pass (§5.2 A's global topology
                // reordering): the evaluation segment moved here out of the BE tick bodies,
                // run per host in the TopoStats.buildHostGraph topological order — every
                // acyclic channel edge converges same-tick (the S2 fixpoint) and the 0/1-tick
                // flip window closes globally. The §5.5 mandatory relocation rides the head of
                // the pass (the pools' deadline/dedup reset inside HostEvalPass.runPostPass).
                // The order that keeps the observation facility intact: the evaluation pass
                // first, the Post summary second — only then does this tick's record-vs-write
                // compare hold.
                io.github.y15173334444.create_schematic_compute.blocks.HostEvalPass.runPostPass();
                // 口径 A 的 Post 汇总（§3.4，issue #26）：epoch 对比 + 统计落点 + 受影响闭包
                // 发布 —— 只读采集态 + 引用换发，不改变求值时序（门控关 = 一次布尔读）。
                // 排在求值遍之后（§3.4 语义在重排后的正确时点）。
                // The criterion-A Post summary (§3.4, issue #26): epoch compare + statistics
                // landing + affected-closure publication — reads the collection state and swaps
                // the published reference, never touching the evaluation timeline (one boolean
                // read while gated off). Ordered after the evaluation pass (the correct
                // post-reordering moment for §3.4's semantics).
                io.github.y15173334444.create_schematic_compute.graph.TopoStats.postCollectSummary();
                blobCleanupTick[0]++;
                if (blobCleanupTick[0] >= 20) {
                    blobCleanupTick[0] = 0;
                    io.github.y15173334444.create_schematic_compute.network.BlobRegistry.cleanup();
                }
            });

        LOGGER.info("{} loaded!", MOD_ID);
    }

    private static boolean panelExistsInAnyLevel(net.minecraft.server.MinecraftServer server, int entityId) {
        for (var sw : server.getAllLevels()) {
            if (sw.getEntity(entityId) instanceof ArPanelEntity) return true;
        }
        return false;
    }

    /** 注册 SafeNbtWriter — 让 Create 蓝图系统能保存我们的方块实体 NBT */
    private static void registerSafeNbtWriters() {
        SafeNbtWriter writer = (be, tag, registries) -> {
            var full = be.saveWithFullMetadata(registries);
            for (var key : full.getAllKeys()) {
                if (!key.equals("id") && !key.equals("x") && !key.equals("y") && !key.equals("z")) {
                    tag.put(key, full.get(key));
                }
            }
        };
        SafeNbtWriterRegistry.REGISTRY.register(BLUEPRINT_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(SPEED_PROXY_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(TRANSMISSION_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(CNC_GEARBOX_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(PROGRAM_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(CONTROL_SEAT_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(SENSOR_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(MONITOR_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(RADAR_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(KINETIC_GAUGE_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(AMPLIFIER_COMPUTER_BE.get(), writer);
        SafeNbtWriterRegistry.REGISTRY.register(SPEAKER_BE.get(), writer);
        LOGGER.info("Registered SafeNbtWriters for all computers");
    }
}
