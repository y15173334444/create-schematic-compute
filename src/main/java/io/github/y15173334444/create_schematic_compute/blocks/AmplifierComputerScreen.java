package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.editor.AbstractGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.AmplifierMonitorSource;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.MusicMonitorTargets;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.network.AmplifierSettingsPacket;
import io.github.y15173334444.create_schematic_compute.network.BlueprintTogglePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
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

    // ── Double-click tracking ──
    private long lastClickTime = 0;
    private int lastClickNodeId = -1;
    /** NBS 编辑器转移时置位：本次 onClose 跳过离开协作会话。 */
    private boolean transferToNbsEditor = false;

    /** 侧栏「监听音频」页的数据缝（页只读候选与目标；提交经设置包）。
     *  The Monitor Audio sidebar page's data seam (the page reads candidates and the target;
     *  submissions ride the settings packet). */
    private final AmplifierMonitorSource amplifierSource = new AmplifierMonitorSource() {
        @Override public List<Candidate> candidates() {
            var list = new ArrayList<Candidate>();
            for (var n : MusicMonitorTargets.musicCandidates(getGraph()))
                list.add(new Candidate(n.id, songLabel(n)));
            return list;
        }

        @Override public int monitoredNode() {
            var be = getBE();
            return be != null ? be.monitoredNode : AmplifierComputerBlockEntity.AUTO_MONITOR;
        }

        @Override public int effectiveNodeId() {
            var be = getBE();
            int pinned = be != null ? be.monitoredNode : AmplifierComputerBlockEntity.AUTO_MONITOR;
            GraphNode eff = AmplifierComputerBlockEntity.resolveMonitoredNode(getGraph(), pinned);
            return eff != null ? eff.id : AmplifierComputerBlockEntity.AUTO_MONITOR;
        }

        @Override public void pickAuto() { pick(AmplifierComputerBlockEntity.AUTO_MONITOR); }

        @Override public void pick(int nodeId) {
            var be = getBE();
            if (be == null) return;
            // 客户端字段即时反馈，权威值随块更新回推（静音钮同款随点随发）。
            // The client field updates at once, the authoritative value rides the block
            // update back (same apply-on-click contract as the mute switch).
            be.monitoredNode = nodeId;
            PacketDistributor.sendToServer(new AmplifierSettingsPacket(be.getBlockPos(), nodeId));
        }
    };

    public AmplifierComputerScreen(BlockPos pos) {
        super(Component.translatable("container." + SchematicCompute.MOD_ID + ".amplifier_computer"), pos);
        setNodeAllowance(BlockNodeAllowances.AMPLIFIER);
    }

    /** 关闭时是否跳过离开协作会话（NBS 编辑器转移用；消费一次即复位）。 */
    @Override protected boolean skipLeaveOnClose() {
        boolean t = transferToNbsEditor;
        transferToNbsEditor = false;
        return t;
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

    /** 行显示名：曲名（NBS 元数据），空则「未命名曲目」。 / row label: the song name (NBS metadata), or "untitled". */
    private static String songLabel(GraphNode n) {
        String s = n.song != null ? n.song.songName : "";
        return s.isBlank() ? I18n.get("gui.create_schematic_compute.amplifier.monitor_untitled") : s;
    }

    // ── 双击 MUSIC 节点 → NBS 编辑器 / double-click a MUSIC node → the NBS editor ──

    @Override
    protected boolean handleMouseClicked(double mx, double my, int btn) {
        // 性能测试运行中：输入锁统一走基类（Esc=取消、其余吞掉），双击进 NBS 编辑器不得绕锁
        // （否则测中切屏，测量直接作废）。
        // While a perf test runs the base class owns the input lock (Esc cancels, everything
        // else is swallowed); double-click-to-NBS-editor must not bypass it (a mid-test screen
        // switch would void the measurement).
        if (isPerfTestRunning()) return super.mouseClicked(mx, my, btn);
        if (btn == 0 && getBE() != null) {
            long now = System.currentTimeMillis();
            GraphNode clicked = null;
            float hitSx = 0, hitSy = 0;
            for (var n : getBE().getNodeGraph().nodes) {
                if (n.type != NodeType.MUSIC) continue;
                float sx = editor.c2sX(n.x), sy = editor.c2sY(n.y);
                float sw = GraphEditor.NW * editor.zoom;
                float nh = (GraphEditor.HH + GraphEditor.PH * (n.inputs() + n.outputs())) * editor.zoom + 4;
                if (mx >= sx && mx <= sx + sw && my >= sy && my <= sy + nh) {
                    clicked = n; hitSx = sx; hitSy = sy; break;
                }
            }
            if (clicked != null) {
                // 展开指示器区域让给展开切换（与 MonitorScreen 同口径）
                float ix = hitSx + (GraphEditor.NW - 22) * editor.zoom;
                float iy = hitSy + 2 * editor.zoom;
                float is = 12 * editor.zoom;
                boolean onExpand = mx >= ix && mx <= ix + is && my >= iy && my <= iy + is;
                if (!onExpand && clicked.id == lastClickNodeId && now - lastClickTime < 400) {
                    openNbsEditor(clicked);
                    lastClickNodeId = -1;
                    return true;
                }
                if (!onExpand) { lastClickTime = now; lastClickNodeId = clicked.id; }
                else { lastClickNodeId = -1; }
            } else {
                lastClickNodeId = -1;
            }
        }
        return super.handleMouseClicked(mx, my, btn);
    }

    /** 打开 NBS 钢琴卷帘编辑器（转移前标记跳过离开协作会话）。
     *  @OnlyIn(CLIENT)：new NbsEditorScreen 是客户端类引用，专用服务器上由 dist cleaner 剥离。 */
    @net.neoforged.api.distmarker.OnlyIn(net.neoforged.api.distmarker.Dist.CLIENT)
    private void openNbsEditor(GraphNode node) {
        if (node.type != NodeType.MUSIC) return;
        // 入口软锁：被他人选中/编辑（占用框在显示）即拒绝打开——双击检测不经 GraphEditor
        // 的命中拒绝路径，必须在入口自拦。
        // Entry soft lock: refuse when another player has the node selected/edited (the lock
        // frame is showing) — the double-click detection bypasses GraphEditor's hit-rejection
        // path, so the entry must gate itself.
        if (editor.isNodeLockedByOther(node.id, editor.ownerNodeId())) return;
        transferToNbsEditor = true;
        Minecraft.getInstance().setScreen(new io.github.y15173334444.create_schematic_compute.client.NbsEditorScreen(
            blockPos, node, computeNbsEditorReturn(), editor.ownerNodeId()));
    }

    /** NBS 编辑器关闭后要恢复的界面：便携终端包装内 → 重建包装；否则新的本屏（重 join 会话，幂等）。 */
    private Screen computeNbsEditorReturn() {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof io.github.y15173334444.create_schematic_compute.client.PortableTerminalScreen.HostWrapper w
            && w.getInnerScreen() == this
            && w.getTerminalScreen() instanceof io.github.y15173334444.create_schematic_compute.client.PortableTerminalScreen pts) {
            return pts.wrapForEditing(new AmplifierComputerScreen(blockPos));
        }
        return new AmplifierComputerScreen(blockPos);
    }
}
