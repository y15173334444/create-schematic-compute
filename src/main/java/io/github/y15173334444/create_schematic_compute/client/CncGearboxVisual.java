package io.github.y15173334444.create_schematic_compute.client;

import java.util.function.Consumer;

import com.simibubi.create.content.kinetics.base.KineticBlockEntityVisual;
import com.simibubi.create.content.kinetics.base.RotatingInstance;
import com.simibubi.create.foundation.render.AllInstanceTypes;

import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.AbstractInstance;
import dev.engine_room.flywheel.lib.instance.FlatLit;
import dev.engine_room.flywheel.lib.model.Models;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.CncGearboxBlock;
import io.github.y15173334444.create_schematic_compute.blocks.CncGearboxBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/**
 * 数控齿轮箱的两端轴头独立运动。输入轴跟随网络，输出轴读取编码器的带符号转速，
 * 反转时反向、分离时静止。Flywheel 使用 RotatingInstance.setup 提供的 Create 轴相位。
 * The CNC gearbox shafts move independently. The input follows the network and
 * the output uses the signed encoder speed, reversing for negative travel and
 * stopping when disengaged. RotatingInstance.setup supplies Create's shaft phase.
 */
public class CncGearboxVisual extends KineticBlockEntityVisual<CncGearboxBlockEntity> {

    public static final PartialModel FRONT_SHAFT = PartialModel.of(rl("block/cnc_shaft_front"));
    public static final PartialModel REAR_SHAFT = PartialModel.of(rl("block/cnc_shaft_rear"));

    private final RotatingInstance front;
    private final RotatingInstance rear;

    public CncGearboxVisual(VisualizationContext ctx, CncGearboxBlockEntity be, float partialTick) {
        super(ctx, be, partialTick);
        Direction dir = Direction.get(Direction.AxisDirection.POSITIVE, rotationAxis());
        front = createShaft(FRONT_SHAFT, dir, shaftSpeed(be, true));
        rear = createShaft(REAR_SHAFT, dir, shaftSpeed(be, false));
    }

    private RotatingInstance createShaft(PartialModel model, Direction dir, float speed) {
        RotatingInstance instance = instancerProvider().instancer(AllInstanceTypes.ROTATING, Models.partial(model))
            .createInstance()
            .setup(blockEntity, speed)            // 官方相位（rotationOffset）在此应用
            .setPosition(getVisualPosition())
            .rotateToFace(Direction.SOUTH, dir);  // 模型沿 Z（SOUTH）源方向，对齐实际旋转轴
        instance.setChanged();
        return instance;
    }

    @Override
    public void update(float pt) {
        front.setup(blockEntity, shaftSpeed(blockEntity, true)).setChanged();
        rear.setup(blockEntity, shaftSpeed(blockEntity, false)).setChanged();
    }

    private static float shaftSpeed(CncGearboxBlockEntity be, boolean front) {
        boolean isInput = front == be.getBlockState().getValue(CncGearboxBlock.INPUT_NEGATIVE);
        return isInput ? be.getSpeed() : be.encoderVelocity();
    }

    @Override
    public void updateLight(float partialTick) {
        relight(front, rear);
    }

    @Override
    protected void _delete() {
        front.delete();
        rear.delete();
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        consumer.accept(front);
        consumer.accept(rear);
    }

    private static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, path);
    }
}
