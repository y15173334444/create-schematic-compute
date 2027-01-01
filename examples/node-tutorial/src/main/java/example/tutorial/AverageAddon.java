package example.tutorial;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeResult;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import net.neoforged.fml.common.Mod;

import java.util.List;

/** 两端共用节点声明，服务端负责求值。 / Both sides register the node. The server evaluates it. */
@Mod(AverageAddon.MOD_ID)
public final class AverageAddon {
    public static final String MOD_ID = "csc_tutorial_example";
    public static final CustomNodeType AVERAGE = new CustomNodeType(
        MOD_ID + ":average", "Average", List.of("A", "B"), List.of("mean"));

    public AverageAddon() {
        CustomNodes.register(AVERAGE, ctx -> {
            float[] inputs = ctx.inputs();
            return CustomNodeResult.done(inputs[0] * 0.5f + inputs[1] * 0.5f);
        });
        CustomNodes.admitToHost(AVERAGE.id(), CustomNodes.HOST_BLUEPRINT);
    }
}
