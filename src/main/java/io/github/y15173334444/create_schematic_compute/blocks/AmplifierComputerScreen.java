package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.ArPanelMedia;
import io.github.y15173334444.create_schematic_compute.client.editor.AbstractGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.AmplifierMonitorSource;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.network.AmplifierSettingsPacket;
import io.github.y15173334444.create_schematic_compute.network.BlueprintTogglePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;

/**
 * 功放电脑图编辑器屏幕（ProgramComputer 同款，节点准入 = AMPLIFIER：含 AUDIO 类 + 时序）。
 * <p>双击 MUSIC 节点打开 NBS 钢琴卷帘编辑器（像素编辑器同款管线：转移期间跳过离开协作会话，
 * 关闭后恢复图编辑器或便携终端包装）。</p>
 * <p>「监听音频节点」设置住在右缘侧栏（docs/amplifier-monitor-sidebar-plan.md）：「方块」页的
 * 入口行打开监听音频页——盖子频谱的监听目标，默认自动（图最上方 MUSIC 节点），可指定任一
 * MUSIC 节点；选择即时生效（随点随发）。本屏只给出数据缝，不再在画布上自绘按钮与浮层。
 * Double-click a MUSIC node to open the NBS piano-roll editor (pixel-editor pipeline: the
 * collab session survives the transfer; closing returns to the graph editor or the
 * portable-terminal wrapper). The Monitor Audio setting lives in the right-edge sidebar
 * (docs/amplifier-monitor-sidebar-plan.md): the Block page's entry row opens the page — the
 * lid spectrum's monitored source, auto (graph-topmost MUSIC node) by default or pinned to
 * any MUSIC node; picks apply immediately. This screen only supplies the data seam; the
 * canvas no longer draws its own button or panel.</p>
 */
public class AmplifierComputerScreen extends AbstractGraphScreen {

    private final ArPanelMedia mediaClick = new ArPanelMedia();

    /** 侧栏「监听音频」页的数据缝（页只读候选与目标；提交经设置包）。
     *  The Monitor Audio sidebar page's data seam (the page reads candidates and the target;
     *  submissions ride the settings packet). */
    private final AmplifierMonitorSource amplifierSource = new AmplifierMonitorSource() {
        @Override public GraphEditor.Host host() { return AmplifierComputerScreen.this; }

        @Override public long monitoredKey() {
            var be = getBE();
            return be != null ? be.monitoredNode : AmplifierComputerBlockEntity.AUTO_MONITOR;
        }

        @Override public void pick(long nodeKey) {
            var be = getBE();
            if (be == null) return;
            // 即时预览，服务端设置包回推校正。 / Preview immediately, reconcile with the server's settings packet.
            be.monitoredNode = nodeKey;
            PacketDistributor.sendToServer(new AmplifierSettingsPacket(be.getBlockPos(), nodeKey));
        }
    };

    public AmplifierComputerScreen(BlockPos pos) {
        super(Component.translatable("container." + SchematicCompute.MOD_ID + ".amplifier_computer"), pos);
        setNodeAllowance(BlockNodeAllowances.AMPLIFIER);
    }

    @Override protected AmplifierComputerBlockEntity getBE() {
        if (minecraft != null && minecraft.level != null) {
            if (minecraft.level.getBlockEntity(blockPos) instanceof AmplifierComputerBlockEntity be) return be;
        }
        return null;
    }
    @Override protected boolean isBlockEntityValid() {
        return minecraft != null && minecraft.level != null
            && minecraft.level.getBlockEntity(blockPos) instanceof AmplifierComputerBlockEntity;
    }
    @Override public NodeGraph getGraph() { AmplifierComputerBlockEntity be = getBE(); return be != null ? be.getNodeGraph() : new NodeGraph(); }
    @Override public boolean isRunning() { AmplifierComputerBlockEntity be = getBE(); return be != null && be.isRunning(); }
    @Override public Map<Integer, Boolean> getFlipflopStates() { AmplifierComputerBlockEntity be = getBE(); return be != null ? be.getFlipflopStates() : null; }
    @Override public EvalSnapshot getCachedEvalSnapshot() {
        AmplifierComputerBlockEntity be = getBE();
        return be != null ? be.getCachedEvalSnapshot() : null;
    }

    @Override
    public void toggleRunning(boolean start) {
        AmplifierComputerBlockEntity be = getBE();
        if (be != null) { be.setRunning(start); PacketDistributor.sendToServer(new BlueprintTogglePacket(be.getBlockPos(), start)); }
    }

    /** 右侧栏「方块」页：图名下是一行「监听音频节点」入口。 / The sidebar Block page: one
     *  Monitor Audio entry below the graph name. */
    @Override public boolean supportsAmplifierMonitor() { return true; }

    @Override public AmplifierMonitorSource amplifierMonitorSource() { return amplifierSource; }

    @Override
    protected boolean handleMouseClicked(double mx, double my, int btn) {
        mediaClick.beginPress();
        return super.handleMouseClicked(mx, my, btn);
    }

    /** 复用编辑器的当前画布命中、遮挡与软锁判定，跨图同号不构成双击。
     *  Hit testing, occlusion and soft locks use the active canvas. Matching IDs across graphs never pair. */
    @Override public boolean onNodeBodyClick(GraphNode node) {
        if (isPerfTestRunning() || node.type != NodeType.MUSIC || !mediaClick.hit(node, System.nanoTime())) return false;
        openNbsEditor(node);
        return true;
    }

    /** NBS 与原屏共享编辑会话。 / Keep the same editor session while the piano roll is open. */
    @net.neoforged.api.distmarker.OnlyIn(net.neoforged.api.distmarker.Dist.CLIENT)
    private void openNbsEditor(GraphNode node) {
        var mc = Minecraft.getInstance();
        mc.setScreen(new io.github.y15173334444.create_schematic_compute.client.NbsEditorScreen(
            blockPos, node, mc.screen, editor.ownerNodeId()));
    }
}
