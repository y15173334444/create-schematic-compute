package io.github.y15173334444.create_schematic_compute.blocks;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * 数控齿轮箱的输入轴始终跟随上游。离合接合时，输出轴与输入轴等速，
 * 负行程指令使两轴反向。齿轮箱按行程扣减配额，在完成后的下一次求值发出脉冲。
 * The CNC gearbox input follows the upstream network. While engaged, the output
 * matches the input speed in magnitude and reverses for negative travel commands.
 * The gearbox tracks travel against a quota and pulses on the next evaluation after completion.
 *
 * <p>离合器通过 Create 的失源和合并机制断开或接入下游。没有指令且
 * CLUTCH 未请求接合时自动分离。</p>
 * <p>The clutch disconnects and reconnects the downstream shafts through Create's
 * source removal and network merge paths. It disengages automatically when idle
 * unless CLUTCH requests engagement.</p>
 */
public class CncGearboxBlock extends RotatedPillarKineticBlock implements IWrenchable, IBE<CncGearboxBlockEntity> {

    /** 输入面位于轴负方向端（否则为正方向端）。Input face on the axis-negative end. */
    public static final BooleanProperty INPUT_NEGATIVE = BooleanProperty.create("input_negative");
    /** 离合接合：true 时输出面传速（轴面恒在，见 {@link #hasShaftTowards}）。
     *  Clutch engaged: the output face transmits speed (shaft face always present). */
    public static final BooleanProperty ENGAGED = BooleanProperty.create("engaged");
    /** 输出轴相对输入轴反转，持续到负行程指令的最后一个 tick。
     *  The output turns opposite the input through the final tick of a reverse command. */
    public static final BooleanProperty REVERSED = BooleanProperty.create("reversed");
    /** 运行状态灯（材质切换）：IDLE=cnc0 / RUN=cnc1 / COMMAND=cnc2。
     *  Run-state lamp (texture switch): IDLE=cnc0 / RUN=cnc1 / COMMAND=cnc2. */
    public static final EnumProperty<RunState> RUN_STATE = EnumProperty.create("run_state", RunState.class);

    /** 视觉运行档位 / visual run state. */
    public enum RunState implements net.minecraft.util.StringRepresentable {
        /** 初始/分离（贴图 cnc0） idle / disengaged (texture cnc0). */
        IDLE("idle"),
        /** 接合运行、无指令（贴图 cnc1） engaged running, no command (texture cnc1). */
        RUN("run"),
        /** 接合且指令执行中（贴图 cnc2） engaged with a command executing (texture cnc2). */
        COMMAND("command");

        private final String serializedName;

        RunState(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }

    public CncGearboxBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(REVERSED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(INPUT_NEGATIVE, ENGAGED, REVERSED, RUN_STATE);
        super.createBlockStateDefinition(builder);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        // 放置自动感知：哪端邻接传动方块，哪端设为输入面（默认负端）。两侧都有动力
        // 邻居（放进运转中的链条缺口）时，取转速更强的邻居一侧作为输入面。
        // Placement auto-sense: whichever axis-end touches a kinetic neighbour becomes
        // the input face (defaults to the negative end). With kinetic neighbours on
        // BOTH sides (placed into a running chain gap) the stronger-spinning side wins.
        BlockPos pos = context.getClickedPos();
        Direction.Axis axis = state.getValue(AXIS);
        Direction neg = inputNegativeDir(axis);
        Direction pos2 = neg.getOpposite();
        Level level = context.getLevel();
        boolean negHas = level.getBlockEntity(pos.relative(neg)) instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity;
        boolean posHas = level.getBlockEntity(pos.relative(pos2)) instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity;
        if (posHas && !negHas)
            state = state.setValue(INPUT_NEGATIVE, false);
        else if (negHas && posHas)
            state = state.setValue(INPUT_NEGATIVE,
                    Math.abs(neighbourSpeed(level, pos.relative(neg))) >= Math.abs(neighbourSpeed(level, pos.relative(pos2))));
        else
            state = state.setValue(INPUT_NEGATIVE, true);   // 默认负端 / default negative
        return state.setValue(ENGAGED, false).setValue(REVERSED, false).setValue(RUN_STATE, RunState.IDLE);
    }

    /** 轴负方向（X=西 / Z=北 / Y=下）。The axis-negative direction (X=west / Z=north / Y=down). */
    public static Direction inputNegativeDir(Direction.Axis axis) {
        return switch (axis) {
            case X -> Direction.WEST;
            case Z -> Direction.NORTH;
            case Y -> Direction.DOWN;
        };
    }

    /** 邻居实时转速（感知用）。Neighbour's live speed (for auto-sense). */
    private static float neighbourSpeed(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity kbe
                ? kbe.getSpeed() : 0f;
    }

    /**
     * 两端轴面恒在（官方 SplitShaft / AbstractEncasedShaftBlock 同款，只看轴向）。
     * 分离不再靠「抽掉输出轴面」——那会连带关掉放置吸附与邻居耦合，贴上去的传动轴
     * 接不上。离合隔离改由 {@link CncGearboxBlockEntity#getRotationSpeedModifier}
     * （输出面：分离 0 / 负行程 -1 / 否则 1）+ 既有的 detach/attachKinetics 负责。
     * Both axis ends always carry a shaft face (official SplitShaft /
     * AbstractEncasedShaftBlock — axis-only). Isolation no longer removes the output
     * face (that also killed placement snap and neighbour coupling, so shafts placed
     * against the block would not attach); the clutch is enforced by
     * {@link CncGearboxBlockEntity#getRotationSpeedModifier} (output face: 0
     * disengaged, -1 reverse travel, else 1) plus the existing detach/attachKinetics.
     */
    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return face.getAxis() == state.getValue(AXIS);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(AXIS);
    }

    /** 输出面方向（输入面的对面）。 Output face = opposite of the input face. */
    public static Direction outputFace(BlockState state, BlockPos pos) {
        return inputFace(state, pos).getOpposite();
    }

    /** 输入面方向（由方块状态推导）。 Input face direction derived from state. */
    public static Direction inputFace(BlockState state, BlockPos pos) {
        Direction.Axis axis = state.getValue(AXIS);
        boolean neg = state.getValue(INPUT_NEGATIVE);
        return switch (axis) {
            case X -> neg ? Direction.WEST : Direction.EAST;
            case Z -> neg ? Direction.NORTH : Direction.SOUTH;
            case Y -> neg ? Direction.DOWN : Direction.UP;
        };
    }

    // 扳手不再翻输入端：输入/输出面由放置感知 + autoSenseInputFace 自动识别（官方
    // 从动件同款）。端面/侧面扳手都走 IWrenchable 默认旋转（换轴重建动力网）。
    // Wrench no longer flips the input end — the input/output faces are auto-sensed
    // (placement + autoSenseInputFace), like a vanilla driven member. Wrenching any
    // face is the official IWrenchable rotate (axis swap + kinetic rebuild).

    @Override
    public Class<CncGearboxBlockEntity> getBlockEntityClass() {
        return CncGearboxBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CncGearboxBlockEntity> getBlockEntityType() {
        return SchematicCompute.CNC_GEARBOX_BE.get();
    }

    /** 右键交互（Create ElevatorContactBlock 同款三方分流）：
     *  手持扳手 → 放行物品路径（IWrenchable 官方旋转）；
     *  点在轴面（两端出轴面）→ 放行物品路径（贴面放置轴/齿轮连接传动，不开 UI）；
     *  点在侧面 → 打开图编辑器。
     *  Right-click interaction (Create's ElevatorContactBlock pattern, three-way):
     *  wrench in hand → pass to the item path (official IWrenchable rotate);
     *  click on a shaft face (either axis end) → pass to the item path
     *  (place shafts/cogs against the face to connect the drive — no UI); click on
     *  a side face → open the graph editor. */
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(
            net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hitResult) {
        // 扳手永远让路：物品路径的 onWrenched 需要先于方块 UI。
        // The wrench always yields: the item path's onWrenched must preempt the UI.
        if (stack.getItem() instanceof com.simibubi.create.content.equipment.wrench.WrenchItem)
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        // 轴面点击放行（传动连接面）——点击方向沿旋转轴即两端出轴面。
        // Shaft-face clicks pass through (drive connection faces) — the click
        // direction lies along the rotation axis.
        if (hitResult.getDirection().getAxis() == state.getValue(AXIS))
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide()) {
            if (level.getBlockEntity(pos) instanceof CncGearboxBlockEntity)
                openScreen(pos);
            return net.minecraft.world.ItemInteractionResult.SUCCESS;
        }
        return net.minecraft.world.ItemInteractionResult.CONSUME;
    }

    @net.neoforged.api.distmarker.OnlyIn(net.neoforged.api.distmarker.Dist.CLIENT)
    private static void openScreen(BlockPos pos) {
        Minecraft.getInstance().setScreen(new CncGearboxScreen(pos));
    }

    /** 扳手潜行收回 = 搬迁：掉落物携带 BE NBT（节点图等随物品保留）；镐挖/爆炸 = 拆除，掉不带数据的纯物品 / sneak-wrench moves the block with its BE NBT; pickaxe/explosion dismantles to a plain item */
    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.SUCCESS;
        BlockEntity be = level.getBlockEntity(pos);
        List<ItemStack> drops = Block.getDrops(state, serverLevel, pos, be, player, context.getItemInHand());
        if (be != null) {
            for (ItemStack stack : drops) {
                if (!stack.isEmpty() && stack.getItem() instanceof BlockItem) {
                    be.saveToItem(stack, level.registryAccess());
                    break;
                }
            }
        }
        for (ItemStack stack : drops) {
            if (!stack.isEmpty()) {
                if (player != null) player.getInventory().placeItemBackInInventory(stack);
                else Block.popResource(level, pos, stack);
            }
        }
        state.spawnAfterBreak(serverLevel, pos, ItemStack.EMPTY, true);
        level.destroyBlock(pos, false);
        IWrenchable.playRemoveSound(level, pos);
        return InteractionResult.SUCCESS;
    }
}
