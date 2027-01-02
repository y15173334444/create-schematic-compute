package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.FormulaParser;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeConnection;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 节点图渲染器 — 处理网格、节点、连线的绘制逻辑
 */
public class NodeRenderer {
    /** 独立 logger：不引用 (root) 包的 @Mod 类——其静态初始化依赖 MC 注册表，
     *  而 LoggerFactory 不依赖注册表，headless/JUnit 下也能安全完成类初始化。日志名为本类 FQCN。
     *  Same-name standalone logger: never references the @Mod class — its static init needs
     *  the Minecraft registries, while LoggerFactory does not, so class init stays safe in
     *  plain JUnit too. The log name is this class's FQCN. */
    private static final Logger LOGGER = LoggerFactory.getLogger(NodeRenderer.class);

    // ── 调色板门面（状态已抽至 client.EditorTheme —— 见 docs/file-topology-split-review-2026-10-11.md §三 P2）──
    //    门面冻结：下列全部静态签名（公共 + 包级）与原版逐字一致，存量引用零改动；实现改为
    //    逐个委托到活动主题实例，颜色**每次实时取值**——修复复审 P2-23 的 static final 固化。
    // ── Palette facade (state extracted to client.EditorTheme — topology review §三 P2) ──
    //    Facade frozen: every static signature below (public + package-private) is verbatim
    //    identical to the original, so existing references stay untouched; each one now delegates
    //    to the active theme instance and colours are fetched **live** — fixing the P2-23
    //    static-final capture.

    /** 槽位总数别名（EditorSettings 屏使用）/ slot-count alias (used by the editor-settings screens). */
    static final int _NUM_COLORS = EditorTheme.NUM_COLORS;

    // Text and dim colors are constant across all themes（跨包共用：client.* 的 NBS/像素编辑器）
    public static final int CT=0xFFFFFFFF, CD=0xFF888888;

    // Inline accessors — 委托到 EditorTheme（语义名映射见 EditorTheme 类头）/ delegate to
    // EditorTheme (the semantic-name mapping table is in EditorTheme's class header)
    public static int CG() { return EditorTheme.get().bg(); }
    public static int CGL() { return EditorTheme.get().grid(); }
    static int CN() { return EditorTheme.get().node(); }
    static int CH() { return EditorTheme.get().header(); }
    public static int CB() { return EditorTheme.get().border(); }   // 包归位放宽：AmplifierComputerScreen 跨包用 / widened after re-homing
    static int CPI() { return EditorTheme.get().inputPin(); }
    static int CPO() { return EditorTheme.get().outputPin(); }
    static int CW() { return EditorTheme.get().wire(); }
    static int CWA() { return EditorTheme.get().wireAudio(); }
    static int CAP() { return EditorTheme.get().pinAudio(); }
    static int CAPB() { return EditorTheme.get().pinAudioBorder(); }
    static int CV() { return EditorTheme.get().wireVec3(); }
    static int CVP() { return EditorTheme.get().pinVec3(); }
    static int CVPB() { return EditorTheme.get().pinVec3Border(); }
    static int CPE() { return EditorTheme.get().pinEmpty(); }
    static int CPEB() { return EditorTheme.get().pinEmptyBorder(); }
    static int CWD() { return EditorTheme.get().drag(); }
    static int CMN() { return EditorTheme.get().menuText(); }
    static int CMH() { return EditorTheme.get().menuHover(); }
    static int CNT() { return EditorTheme.get().nodeTitle(); }
    static int CCT() { return EditorTheme.get().catText(); }
    static int CPIB() { return EditorTheme.get().inputPinBorder(); }
    static int CPOB() { return EditorTheme.get().outputPinBorder(); }
    // GUI-chrome colors (used across editor and peripheral screens; public for
    // cross-package consumers in client.*). CG/CGL join them for the NBS editor's
    // canvas backdrop and grid lines / CG/CGL 同放行：NBS 编辑器画布底与网格线要用。
    public static int CSB() { return EditorTheme.get().sysBorder(); }
    public static int PBG() { return EditorTheme.get().panelBg(); }    // panel_bg    面板底
    public static int PHT() { return EditorTheme.get().panelHeader(); }// panel_header 面板标题带
    public static int PBR() { return EditorTheme.get().panelBorder(); }// panel_border 面板边框
    public static int PINS() { return EditorTheme.get().insetBg(); }   // inset_bg    内凹井底
    public static int ACC() { return EditorTheme.get().accent(); }     // accent      强调色
    public static int ERR() { return EditorTheme.get().error(); }      // error       警示/错误
    public static int HOV() { return EditorTheme.get().hover(); }      // hover       悬停高亮

    /** 连接态暗化系数：编辑区频段引脚连接后填充变暗的明暗变换。
     *  Connected-state darkening factor for edit-panel band-pin fills. */
    static final float CONNECTED_DIM = 0.55f;

    /** 连接态暗化：对配置色做明暗变换（RGB × {@link #CONNECTED_DIM}，alpha 与色相不动）——
     *  主题自适应；旧硬编码暗橄榄（0xFF666644）退役，自定义配色不再脱节。
     *  Connected-state darken: scale the configured colour's brightness (RGB only), hue and
     *  alpha kept — theme-adaptive; the old hardcoded khaki is retired. */
    static int dimColor(int argb) {
        int r = (int) (((argb >> 16) & 0xFF) * CONNECTED_DIM);
        int g = (int) (((argb >> 8) & 0xFF) * CONNECTED_DIM);
        int b = (int) ((argb & 0xFF) * CONNECTED_DIM);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /** 主题色的半透明变体（实现移至 {@link EditorTheme#withAlpha}，签名冻结）。
     *  Theme colour with a given alpha (implementation moved to {@link EditorTheme#withAlpha};
     *  signature frozen). */
    public static int withAlpha(int color, int alpha) {
        return EditorTheme.withAlpha(color, alpha);
    }

    /** 出厂默认色板别名（EditorSettings 屏使用）/ factory-default palette alias (used by the editor-settings screens). */
    static final int[] DEFAULT_COLORS = EditorTheme.DEFAULT_COLORS;

    /** 槽位语义名别名（颜色设置页 i18n 键用）/ slot-key alias (used by the colours settings tab). */
    static final String[] COLOR_KEYS = EditorTheme.COLOR_KEYS;

    static void setColors(int[] c) {
        EditorTheme.get().setColors(c);
    }

    /** 当前色板快照（委托）/ snapshot of the live palette (delegates). */
    static int[] currentColors() { return EditorTheme.get().snapshot(); }

    /** 从配置文件加载颜色（委托）/ load colours from the config file (delegates). */
    static void loadColorConfig() { EditorTheme.loadColorConfig(); }

    /** 保存颜色到配置文件（委托）/ save colours to the config file (delegates). */
    static boolean saveColorConfig() { return EditorTheme.trySaveColorConfig(); }

    /** 保存网格吸附状态（保留已有颜色属性） */
    static void saveGridSnap(boolean on) {
        try {
            var path = java.nio.file.Path.of("config", "create_schematic_compute-client.properties");
            var props = new java.util.Properties();
            if (java.nio.file.Files.exists(path))
                try (var is = java.nio.file.Files.newInputStream(path)) { props.load(is); }
            props.setProperty("grid_snap", String.valueOf(on));
            try (var os = java.nio.file.Files.newOutputStream(path)) { props.store(os, null); }
        } catch (Exception e) { LOGGER.error("Failed to save grid snap setting", e); }
    }

    /** 加载网格吸附状态 */
    static boolean loadGridSnap() {
        try {
            var path = java.nio.file.Path.of("config", "create_schematic_compute-client.properties");
            if (java.nio.file.Files.exists(path)) {
                var props = new java.util.Properties();
                try (var is = java.nio.file.Files.newInputStream(path)) { props.load(is); }
                return Boolean.parseBoolean(props.getProperty("grid_snap", "true"));
            }
        } catch (Exception e) { LOGGER.error("Failed to load grid snap setting", e); }
        return true;
    }

    /** 工具栏位置持久化 */
    private static Boolean toolbarBottom;
    public static boolean isToolbarBottom() {
        if (toolbarBottom == null) toolbarBottom = loadToolbarBottom();
        return toolbarBottom;
    }
    // 旁观时按该面板的工具栏位置排版，静态偏好只供本机交互屏使用。
    // The panel has its own toolbar placement. Never change the local preference during replay.
    Boolean panelToolbarBottom;
    boolean toolbarAtBottom() { return panelToolbarBottom != null ? panelToolbarBottom : isToolbarBottom(); }
    /** 工具栏按钮行 Y（渲染与命中单源）。/ Toolbar button-row Y (single source for render + hit). */
    public static int toolbarBtnY(int height) { return toolbarBtnY(height, isToolbarBottom()); }
    static int toolbarBtnY(int height, boolean bottom) { return bottom ? height - 22 : 2; }

    public static void toggleToolbarBottom() { toolbarBottom = !isToolbarBottom(); saveToolbarBottom(); }

    static void saveToolbarBottom() {
        try {
            var path = java.nio.file.Path.of("config", "create_schematic_compute-client.properties");
            var props = new java.util.Properties();
            if (java.nio.file.Files.exists(path))
                try (var is = java.nio.file.Files.newInputStream(path)) { props.load(is); }
            props.setProperty("toolbar_bottom", String.valueOf(toolbarBottom));
            java.nio.file.Files.createDirectories(path.getParent());
            try (var os = java.nio.file.Files.newOutputStream(path)) { props.store(os, null); }
        } catch (Exception e) { LOGGER.error("Failed to save toolbar position", e); }
    }

    static boolean loadToolbarBottom() {
        try {
            var path = java.nio.file.Path.of("config", "create_schematic_compute-client.properties");
            if (java.nio.file.Files.exists(path)) {
                var props = new java.util.Properties();
                try (var is = java.nio.file.Files.newInputStream(path)) { props.load(is); }
                return Boolean.parseBoolean(props.getProperty("toolbar_bottom", "false"));
            }
        } catch (Exception e) { LOGGER.error("Failed to load toolbar position", e); }
        return false;
    }

    // 尺寸常量
    public static final int NW=140, WIDE_NW=240, HH=18, PH=16, PR=4, GS=30;
    /** Dynamic node width: FORMULA gets 240px for long expressions, COMMENT uses its own width */
    public static int nw(GraphNode n) {
        if (n == null) return NW;
        // 委托到 SpatialIndex.nwStatic（节点几何唯一权威）——渲染与命中索引天然同步。
        // Delegate to SpatialIndex.nwStatic (the single geometry source) so rendering and
        // the hit index can never drift apart.
        return Math.round(SpatialIndex.nwStatic(n));
    }
    /** Node body height in graph-space pixels (excluding edit panel expansion). */
    public static float nh(GraphNode n) {
        if (n == null) return HH + PH * 2;
        return SpatialIndex.nhStatic(n);
    }

    // 收起节点绘制与设置预览命中共用的局部几何。 / Local geometry shared by collapsed drawing and settings hit-testing.
    static final int FRAME_INSET = 2, TITLE_X = 4, TITLE_Y = 4, PIN_BORDER = 1;

    static int collapsedLocalHeight(GraphNode node, float zoom) {
        return Math.round(nh(node) + 4f / zoom);
    }

    static int pinRowY(int row) {
        return HH + PH * row + PH / 2;
    }

    static boolean drawsOutputPins(GraphNode node) {
        return node.type != NodeType.SPEED_CTRL && node.type != NodeType.DEBUG_PROBE;
    }

    static String nodeTitle(GraphNode node) {
        if (node.isPlaceholder()) return I18n.get("gui.create_schematic_compute.missing_node", node.placeholderTypeId());
        if (node.type == NodeType.CUSTOM) {
            var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(node.customId);
            if (spec != null) return CustomNodeText.title(spec);
        }
        return I18n.get(node.type.getTitle());
    }

    // 坐标转换接口
    public interface CoordMapper { float apply(float coord); }
    private final CoordMapper c2sX, c2sY;
    final CustomNodeHints customHints = new CustomNodeHints();
    private final net.minecraft.client.gui.screens.Screen screen;


    /** 添加节点菜单（已拆至 NodeAddMenu，docs/gui-decomposition-plan.md 步骤 5；本类保留门面）。
     *  Add-node menu (extracted to NodeAddMenu, roadmap step 5; this class keeps the facade). */
    final NodeAddMenu addMenu;

    /** 门面：本帧添加菜单悬停的自定义节点 id（CUSTOM 哨兵选中时非 null）。
     *  Facade: this frame's add-menu hovered custom node id (non-null when the CUSTOM
     *  sentinel is the selection). */
    public String lastCustomMenuId() { return addMenu.lastCustomMenuId(); }

    /** D5 名单宿主键下发（菜单 CUSTOM 段按宿主名单过滤；见 NodeAddMenu.setRosterHost）。
     *  Hand the D5 roster host key down (the menu's CUSTOM section filters by the host
     *  roster; see NodeAddMenu.setRosterHost). */
    public void setRosterHost(String hostKey) { addMenu.setRosterHost(hostKey); }
    /** 注释节点渲染器（已拆至 NodeCommentRenderer，同批第二刀）。 / Comment-node renderer (extracted, second cut). */
    private final NodeCommentRenderer commentRenderer;
    /** 连线渲染器（已拆至 NodeWireRenderer，同批第三刀）。 / Wire renderer (extracted, third cut). */
    private final NodeWireRenderer wireRenderer;
    private boolean spectator;

    void setSpectatorView(boolean on) {
        spectator = addMenu.spectator = commentRenderer.spectator = on;
        panelToolbarBottom = on ? Boolean.FALSE : null;
    }

    public NodeRenderer(CoordMapper c2sX, CoordMapper c2sY, net.minecraft.client.gui.screens.Screen screen) {
        this.c2sX = c2sX; this.c2sY = c2sY;
        this.screen = screen;
        this.addMenu = new NodeAddMenu(screen);
        this.commentRenderer = new NodeCommentRenderer(c2sX, c2sY, screen);
        this.wireRenderer = new NodeWireRenderer(c2sX, c2sY, screen);
    }

    // ══════════════ 连线门面（实现已拆至 NodeWireRenderer，docs/gui-decomposition-plan.md 步骤 5）══════════════
    // ══════════════ Wire facade (the implementation lives in NodeWireRenderer) ══════════════

    public void renderConnections(GuiGraphics g, NodeGraph graph, float camX, float camY, float zoom) {
        wireRenderer.renderConnections(g, graph, camX, camY, zoom);
    }

    public void renderDraggingWire(GuiGraphics g, NodeGraph graph, int wireFromNode, int wireFromPin,
                                    float wireEndX, float wireEndY, float camX, float camY, float zoom) {
        wireRenderer.renderDraggingWire(g, graph, wireFromNode, wireFromPin, wireEndX, wireEndY, camX, camY, zoom);
    }

    public void renderGrid(GuiGraphics g, float camX, float camY, float zoom, int width, int height) {
        g.fill(-10,-10,width+10,height+10,CG());
        // 抖动治理 JIT-2：原点吸附一次、各线由原点 + round(k·GS·zoom) 推出——平移时整格
        // 刚性平移（此前每条线各自 Math.round 真实位置，相机滑过 .5 相位时逐线跳格呼吸）。
        // 格线原点走 c2s 的 0 点（量化平移项）——网格与节点/连线严格同相位（治理批 1）。
        // Jitter fix JIT-2: snap the origin once and derive each line as origin +
        // round(k·GS·zoom) — the lattice translates rigidly during pans. The origin is
        // c2s of world 0 (the quantized translation), so the grid shares the exact phase
        // of nodes and wires (jitter batch 1).
        float spacing = GS * zoom;
        // 线宽恒等于 zoom 像素、按覆盖率画：GUI 只有整像素，亚像素宽度用不透明度折算——
        // 缩小侧 1px 线变淡（0.5x 半透明、0.125x 一成多，不再相对小格子显得过粗），放大侧
        // 实线核心 + 小数部分尾线连续加粗。整数档（1.5 处一跳）实机判突兀，已弃；
        // 核心线仍钉在整数格上，尾线只向右/下探 1px——位置仍是 JIT-2 整数格，刚性平移不受扰。
        // The width equals zoom px, painted as coverage: the GUI has whole pixels only, so a
        // sub-pixel width becomes opacity — zoomed out the 1px line fades (half-opacity at 0.5x,
        // barely a tenth at 0.125x, no longer heavy against the small cells), zoomed in a solid
        // core plus a fractional tail thickens continuously. The integer-step version popped at
        // 1.5 and was ruled abrupt live; the core stays on the integer lattice and the tail
        // reaches 1px right/down — positions remain JIT-2 integer cells, so the rigid lattice
        // is untouched.
        int theme = CGL();
        int themeAlpha = theme >>> 24;
        int coreAlpha = ScreenTransform.gridLineCoreAlpha(zoom, themeAlpha);
        int core = (coreAlpha << 24) | (theme & 0xFFFFFF);
        int tailAlpha = ScreenTransform.gridLineTailAlpha(zoom, themeAlpha);
        int tail = (tailAlpha << 24) | (theme & 0xFFFFFF);
        for (int ix : ScreenTransform.gridLattice(c2sX.apply(0), spacing, width)) {
            if (coreAlpha > 0) g.fill(ix, 0, ix+1, height, core);
            if (tailAlpha > 0) g.fill(ix+1, 0, ix+2, height, tail);
        }
        for (int iy : ScreenTransform.gridLattice(c2sY.apply(0), spacing, height)) {
            if (coreAlpha > 0) g.fill(0, iy, width, iy+1, core);
            if (tailAlpha > 0) g.fill(0, iy+1, width, iy+2, tail);
        }
    }

    // 编辑区高度（像素，本地坐标空间）
    public java.util.Set<Integer> expandedNodeIds = java.util.Collections.emptySet();
    public java.util.Map<Integer, io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.EditState> nodeEditStatesById = java.util.Collections.emptyMap();
    /** 本帧在建节点的落点姿态（倍率 + 缩放轴心；节点库落点动画，GraphEditor 每帧写入）。
     *  This frame's drop poses per spawning node (scale + pivot; the library drop animation,
     *  written by GraphEditor every frame). */
    public java.util.Map<Integer, NodeLibraryDrag.SpawnPose> spawnPoses = java.util.Collections.emptyMap();
    public EvalSnapshot evalSnapshot = EvalSnapshot.EMPTY;
    /** 每帧按当前画布取一次快照视图，供仅接收本地节点编号的控件使用。
     *  Scope the snapshot once per frame for widgets that only see local node IDs. */
    private EvalSnapshot localSnapshot = EvalSnapshot.EMPTY;
    /** 当前渲染的封装子图节点 ID（-1 = 主图）。用于从 EvalSnapshot 读取子图 debugTime。
     *  Current encap node ID being rendered (-1 = main graph). Used to read sub-graph debugTime from EvalSnapshot. */
    public int currentEncapId = -1;
    /** 停机后缓存仍可能非空。 / A stopped graph can retain a cached snapshot. */
    boolean graphRunning;
    /** 封装占用者表（encapId → "Player1, Player2"）。主图中哪些封装节点内有玩家在编辑。
     *  Encapsulation occupant map (encapId → "Player1, Player2"). Which encap nodes have players editing inside. */
    public java.util.Map<Integer, String> encapOccupants = java.util.Collections.emptyMap();

    /** 某个节点是否在选中集里（**按 id** 判定）。
     *  历史上这里用对象相等（selectedNodes.contains(n)），一旦整图同步/重载替换了节点实例，
     *  旧实例就再也匹配不上 → 高亮框消失、下一个 op 又回弹（用户实测）。按 id 判定与
     *  GraphNode.id 的既有语义一致，且不依赖实例存活。
     *  Whether a node is selected, matched **by id**. This used to be object identity: a
     *  whole-graph sync or reload replaced the node instances, the old instances never matched
     *  again and the highlight vanished (then bounced back on the next op). Id matching is
     *  stable across instance replacement and matches how the rest of the code keys nodes. */
    static boolean isSelectedById(java.util.Set<GraphNode> selectedNodes, GraphNode n) {
        if (selectedNodes == null || selectedNodes.isEmpty()) return false;
        for (var sn : selectedNodes) {
            if (sn != null && sn.id == n.id) return true;
        }
        return false;
    }

    /** 主选中节点判定（**按 id**）。 / Primary-selection test, matched by id. */
    static boolean isPrimaryById(GraphNode primaryNode, GraphNode n) {
        return primaryNode != null && primaryNode.id == n.id;
    }

    /** A=1: Render complete COMMENT nodes (background, border, text, handles) behind connections.
     *  Comment nodes act as container mats — everything renders at A=1, sorted by B.
     *  实现已拆至 NodeCommentRenderer（docs/gui-decomposition-plan.md 步骤 5），本方法保留门面。
     *  The implementation lives in NodeCommentRenderer (roadmap step 5); this method is the facade. */
    public void renderCommentNodes(GuiGraphics g, List<GraphNode> nodes, Set<GraphNode> selectedNodes,
                                    GraphNode primaryNode, java.util.Set<Integer> editNodeIds,
                                    java.util.Map<Integer, io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.EditState> editStates,
                                    float camX, float camY, float zoom, int mx, int my,
                                    Map<Integer, Boolean> flipflopStates,
                                    Map<Integer, String> lockedNodes) {
        commentRenderer.renderCommentNodes(g, nodes, selectedNodes, primaryNode, editNodeIds, editStates,
            camX, camY, zoom, mx, my, flipflopStates, lockedNodes);
    }

    public void renderNodes(GuiGraphics g, NodeGraph graph, List<GraphNode> nodes, Set<GraphNode> selectedNodes,
                             GraphNode primaryNode, java.util.Set<Integer> editNodeIds,
                             java.util.Map<Integer, io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.EditState> editStates,
                             float camX, float camY, float zoom, int mx, int my,
                             Map<Integer, Boolean> flipflopStates,
                             Map<Integer, String> lockedNodes) {
        customHints.beginFrame();
        localSnapshot = evalSnapshot == null ? EvalSnapshot.EMPTY : evalSnapshot.forOwner(currentEncapId);
        expandedNodeIds = editNodeIds != null ? editNodeIds : java.util.Collections.emptySet();
        nodeEditStatesById = editStates != null ? editStates : java.util.Collections.emptyMap();
        int w = screen.width, h = screen.height;
        float margin = 50;
        for(var n : nodes) {
            if (n.type == NodeType.COMMENT) continue; // rendered at A=1 by renderCommentNodes
            float sx = c2sX.apply(n.x), sy = c2sY.apply(n.y);
            float sw = nw(n)*zoom;
            float bodyH = NodeRenderer.nh(n)*zoom+4;
            float editH = 0;
            boolean expanded = expandedNodeIds.contains(n.id) && n.type != NodeType.COMMENT;
            if (expanded) {
                // 与 drawNode 同源的保守高度（含 EditState 动态行），体/编辑区分别判交
                // Conservative height shared with drawNode; body and edit panel each tested.
                editH = EditPanel.expandedEditHeight(n, nodeEditStatesById.get(n.id)) * zoom;
            }
            if (!EditPanel.isOnScreen(sx, sy, sw, bodyH, editH, w, h, margin))
                continue;
            // 落点动画：绕**抓取点**缩放（抓取点 = 松手时光标下的节点局部点，随相机平移）。
            // 首帧节点框恰好回到拖动虚影的位置；之后节点绕光标长大，不会相对光标往右下跑。
            // 整段绘制连同引脚/文字一起缩放；缺省 = 常规路径。
            // Drop animation: scale about the **grabbed point** (the node-local point under
            // the cursor at release, carried by the camera). Frame 0 lands exactly on the
            // drag ghost; the node then grows around the cursor instead of drifting away
            // from it. Pins/text scale with the body; a missing pose is the normal path.
            var pose = spawnPoses.get(n.id);
            if (pose != null && Math.abs(pose.scale() - 1f) > 0.001f) {
                // 轴心与 drawNode 同源（快照原点取整），再加上抓取点的局部偏移。
                // The pivot shares drawNode's source (the snapped origin) plus the grabbed
                // point's local offset.
                float pivotX = ScreenTransform.nodeX(c2sX, n) + pose.localX() * zoom;
                float pivotY = ScreenTransform.nodeY(c2sY, n) + pose.localY() * zoom;
                float spawn = pose.scale();
                var spawnPose = g.pose();
                spawnPose.pushPose();
                spawnPose.translate(pivotX, pivotY, 0);
                spawnPose.scale(spawn, spawn, 1);
                spawnPose.translate(-pivotX, -pivotY, 0);
                drawNode(g, n, graph, isSelectedById(selectedNodes, n), isPrimaryById(primaryNode, n), expanded, camX, camY, zoom, mx, my, flipflopStates, lockedNodes);
                spawnPose.popPose();
            } else {
                drawNode(g, n, graph, isSelectedById(selectedNodes, n), isPrimaryById(primaryNode, n), expanded, camX, camY, zoom, mx, my, flipflopStates, lockedNodes);
            }
        }
    }

    /** 设置页复用节点绘制，不接入图、编辑态或鼠标。 / Reuse the node pass in settings, with no
     *  graph, edit state or mouse. */
    static void renderPreviewNodes(GuiGraphics g, CoordMapper c2sX, CoordMapper c2sY, float zoom,
                                   List<GraphNode> nodes, GraphNode selected) {
        renderPreviewNodes(g, c2sX, c2sY, zoom, nodes, selected, Map.of());
    }

    /** 同上；带只读编辑态的节点展开编辑区（节点指南样例用：EditState 由 {@link
     *  NodeEditStateFactory#createIdlePreview} 构造，无输入 / 提交 / 网络）。
     *  Same, expanding the edit area for nodes with a read-only edit state (the node-guide sample;
     *  states come from {@link NodeEditStateFactory#createIdlePreview}: no input, commit or network). */
    static void renderPreviewNodes(GuiGraphics g, CoordMapper c2sX, CoordMapper c2sY, float zoom,
                                   List<GraphNode> nodes, GraphNode selected,
                                   Map<Integer, io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.EditState> editStates) {
        renderPreviewNodes(g, c2sX, c2sY, zoom, nodes, selected, editStates, false);
    }

    static void renderPreviewNodes(GuiGraphics g, CoordMapper c2sX, CoordMapper c2sY, float zoom,
                                   List<GraphNode> nodes, GraphNode selected,
                                   Map<Integer, GraphEditor.EditState> editStates, boolean spectator) {
        // 只调用 drawNode 与注释门面；屏幕尺寸及交互组件仅属于常规编辑器入口。COMMENT 在
        // drawNode 里整体早退（编辑器走 A=1 的 renderCommentNodes），预览必须走同一门面才画得出来。
        // Call only drawNode and the comment facade; screen dimensions and interactive components
        // belong to the editor entry points. COMMENT returns early from drawNode (the editor draws
        // it at A=1 via renderCommentNodes), so previews must ride the same facade to show at all.
        var renderer = new NodeRenderer(c2sX, c2sY, null);
        renderer.setSpectatorView(spectator);
        renderer.nodeEditStatesById = editStates != null ? editStates : Map.of();
        for (var node : nodes) {
            if (node.type == NodeType.COMMENT) {
                // COMMENT 在 drawNode 里整体早退（编辑器走 A=1 的注释门面）；预览必须走同一门面。
                // COMMENT returns early from drawNode (the editor draws it at A=1 via the comment
                // facade); previews must ride the same facade to show at all.
                renderer.renderCommentNodes(g, List.of(node), java.util.Set.of(), null,
                    java.util.Set.of(), java.util.Map.of(), 0, 0, zoom,
                    Integer.MIN_VALUE, Integer.MIN_VALUE, Map.of(), Map.of());
                continue;
            }
            boolean expanded = renderer.nodeEditStatesById.containsKey(node.id);
            renderer.drawNode(g, node, null, node == selected, node == selected, expanded,
                0, 0, zoom, Integer.MIN_VALUE, Integer.MIN_VALUE, Map.of(), Map.of());
        }
    }

    /** 渲染 ▶/▼ 展开指示器的「无参数面板」类型表（拓扑 P2 表驱动化）：这些类型没有
     *  paramNames 却仍有展开面板；与 {@link #hasExpandIndicator(NodeType)} 的 paramNames>0
     *  兜底共同构成**单一来源**——GraphEditor 的同名命中判定委托此处（此前是两份手工同步
     *  的逐字 OR 链）。改动此表即同时改绘制与命中，勿在别处再抄一份。
     *  Types without param panels that still render the ▶/▼ expand indicator (topology-P2
     *  table-driven): they have no paramNames yet own an expand panel; together with the
     *  paramNames>0 catch-all in {@link #hasExpandIndicator(NodeType)} this is the
     *  **single source** — GraphEditor's same-named hit predicate delegates here (it used
     *  to be a hand-synced verbatim copy of the OR chain). Editing the table moves the
     *  drawing and the hit-test together; never duplicate it elsewhere. */
    private static final Set<NodeType> EXPAND_INDICATOR_TYPES = Set.of(
        NodeType.FORMULA, NodeType.REDSTONE_IN, NodeType.REDSTONE_OUT,
        NodeType.PRIVATE_IN, NodeType.PRIVATE_OUT,
        NodeType.IMAGE, NodeType.IMAGE_SEQUENCE,
        NodeType.TEXT, NodeType.DATA,
        NodeType.ENCAPSULATION, NodeType.ENCAP_INPUT, NodeType.ENCAP_OUTPUT,
        NodeType.COMMENT,
        NodeType.BUS_IN, NodeType.BUS_OUT,
        // 公开 API 自绘套件：自定义节点有编辑区（字段/BOOL/ITEM/组件/面板），必须可展开。
        // The public-API kit: custom nodes own an edit area (fields/BOOL/ITEM/widgets/pads)
        // and must be expandable.
        NodeType.CUSTOM);

    /** 该类型是否渲染 ▶/▼ 展开指示器：paramNames>0 兜底（有参数面板的类型）加上
     *  无参数面板类型表。 / Whether this type renders the ▶/▼ expand indicator:
     *  the paramNames>0 catch-all (types with param panels) plus the table above. */
    public static boolean hasExpandIndicator(NodeType type) {
        return type.paramNames.length > 0 || EXPAND_INDICATOR_TYPES.contains(type);
    }

    static boolean hasExpandIndicator(GraphNode node) {
        return !node.isPlaceholder() && hasExpandIndicator(node.type);
    }

    /** PERF-1 文字 LOD 判定（纯逻辑面，headless 锚测）：zoom 达阈值或该节点展开编辑中
     *  才画「次要文字」（引脚标签 / encap 摘要）——阈值下 9px 标签渲染过小不可读，
     *  跳过即省逐 pin 的 I18n 查表与 {@code font.width} 测量。标题 / 警告 / 锁名 /
     *  在场者行恒画；展开节点不降档（编辑面需要引脚名）。
     *  阈值 **0.25**（2026-11-21 实测拍板：初值 0.5 过早——「0.5 时节点还清晰可见」，
     *  标签必须跟到节点仍可读的缩放段；缩放范围下限同日扩到 0.125，0.25 = 下限 2 倍、
     *  恰为「节点已不可读」的边界）。拍板调整改这里一处。
     *  PERF-1 text-LOD decision (the pure, headless-testable face): secondary text
     *  (pin labels / encap summary) draws only at or above the zoom threshold, or when the
     *  node is expanded for editing. Titles / warnings / lock names / occupant lines always
     *  draw; an expanded node never degrades. Threshold **0.25** (live-ruled 2026-11-21:
     *  the initial 0.5 fired too early — "nodes are still clearly visible at 0.5", so labels
     *  must survive until nodes actually become unreadable; the zoom floor moved to 0.125
     *  the same day, making 0.25 = 2× the floor, exactly the unreadable boundary). One
     *  constant to re-rule. */
    static boolean detailText(float zoom, boolean editing) {
        return zoom >= 0.25f || editing;
    }

    /** 体部带画笔的上下文（跨帧复用；画笔不得持有它）。/ the band painter's context
     *  (reused across frames; painters must not hold it). */
    private final CustomNodePaintContextImpl customPaintCtx = new CustomNodePaintContextImpl();

    /** 画笔异常每 id 每会话只记一次。/ painter errors log once per id per session. */
    private final java.util.Set<String> paintErrorsWarned = new java.util.HashSet<>();

    /**
     * 画自定义节点的体部带（公开 API 自绘缝）：背景 → 画笔（裁剪到带内）→ 边框/引脚随后
     * 覆盖其上。无画笔 / 提供方缺席 / 性能开关关闭 → 只画背景（带是 schema 声明的形状，
     * 不因绘制缺席而塌陷）。画笔异常只让本帧回退背景，不把渲染线程带崩。
     * Paints a custom node's body band (the public-API drawing seam): background → painter
     * (clipped to the band) → the frame/pins draw over it afterwards. No painter / missing
     * provider / perf toggle off → background only (the band is schema-declared shape and
     * must not collapse when painting is absent). A painter exception reverts to the
     * background for this frame and never takes the render thread down.
     */
    private void paintCustomBand(GuiGraphics g, GraphNode n, io.github.y15173334444.create_schematic_compute.graph.NodeGraph graph,
                                 int nodeW, int sx, int sy, float zoom,
                                 boolean detail) {
        if (!spectator && !EditorPerfSettings.customPainters()) return;
        var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(n.customId);
        if (spec == null) return;
        int bandH = spec.ui().body().extraHeight();
        if (bandH <= 0) return;
        int base = HH + PH * (n.functionalInputs() + n.outputs());
        int bx0 = 2, by0 = base, bx1 = nodeW - 2, by1 = base + bandH;
        g.fill(bx0, by0, bx1, by1, PINS());
        // 旁观方保留画带背景，不执行第三方绘制回调（含菜单缩略图和拖动预览）。
        // Leave the band neutral and skip addon callbacks, including menu thumbnails and drags.
        if (spectator) return;
        var painter = CustomNodePainterRegistry.painter(n.customId);
        if (painter == null) return;
        // 屏幕矩形（scissor 用）：低缩放退化为零面积时不付裁剪/调用成本。
        // Screen rect (for the scissor): a zero-area band at low zoom skips clipping and
        // the painter call entirely.
        int x0 = Math.round(sx + bx0 * zoom), y0 = Math.round(sy + by0 * zoom);
        int x1 = Math.round(sx + bx1 * zoom), y1 = Math.round(sy + by1 * zoom);
        if (x1 <= x0 || y1 <= y0) return;
        g.enableScissor(x0, y0, x1, y1);
        try {
            var bandPose = g.pose();
            bandPose.pushPose();
            bandPose.translate(0, by0, 0); // 带原点 = 引脚行之下（局部坐标）
            customPaintCtx.bind(n, spec, graph, g, bx1 - bx0, bandH, zoom, detail, localSnapshot,
                System.currentTimeMillis());
            long start = System.nanoTime();
            try {
                painter.paint(customPaintCtx);
            } catch (Exception e) {
                if (paintErrorsWarned.add(n.customId))
                    LOGGER.error("Custom node painter '{}' threw; the band falls back to its "
                        + "background for this frame", n.customId, e);
            } finally {
                CustomNodePainterRegistry.notePaint(System.nanoTime() - start, n.customId);
                bandPose.popPose();
            }
        } finally {
            g.disableScissor();
        }
    }

    // 图刚同步时可能没有脚本缓存。旁观端只缓存当前文本的显示名和错误，不重置共享图的运行态。
    // A fresh graph may lack parsed scripts. Cache labels and diagnostics without resetting the graph runtime.
    private Map<GraphNode, PanelFormula> panelFormulas;
    record PanelFormula(String source, List<String> inputs, List<String> outputs, List<FormulaParser.FormulaIssue> issues) {}

    PanelFormula panelFormula(GraphNode node) {
        if (panelFormulas == null) panelFormulas = new java.util.WeakHashMap<>();
        var previous = panelFormulas.get(node);
        if (previous != null && previous.source.equals(node.formula)) return previous;
        var script = node.cachedScript;
        if (script == null || !script.sourceFormula.equals(node.formula)) script = FormulaParser.parseScript(node.formula);
        var result = new PanelFormula(node.formula, script.inputVars, script.outputLabels,
            FormulaParser.validate(node.formula, script));
        panelFormulas.put(node, result);
        return result;
    }

    private void drawNode(GuiGraphics g, GraphNode n, NodeGraph graph, boolean selected, boolean isPrimary, boolean editing,
                           float camX, float camY, float zoom, int mx, int my,
                           Map<Integer, Boolean> flipflopStates,
                           Map<Integer, String> lockedNodes) {
        // COMMENT nodes are rendered entirely at A=1 via renderCommentNodes
        if (n.type == NodeType.COMMENT) return;
        // 设置页「性能」tab 的文字 LOD 开关：关 = 次要文字任何缩放都画（判定仍走纯函数）。
        // The Performance tab's text-LOD switch: off = secondary text draws at any zoom
        // (the decision itself stays in the pure function).
        boolean detailText = detailText(zoom, editing) || !EditorPerfSettings.textLod();
        String lockedBy = lockedNodes != null ? lockedNodes.get(n.id) : null;
        // 抖动治理 JIT-1（docs/graph-editor-canvas-jitter-plan.md）：每帧吸附一次节点原点，
        // 框/内容 pose/引脚/连线根共用；框尺寸一次取整后两缘共用——拖动时框与内容不再互相爬。
        // Jitter fix JIT-1: snap the node origin once per frame, shared by the frame, the
        // content pose, the pins and the wire roots; round the frame size once for both edges
        // — the frame and the contents stop crawling against each other during drags.
        int sx = ScreenTransform.nodeX(c2sX, n), sy = ScreenTransform.nodeY(c2sY, n);
        int nodeW = nw(n);
        float sw = nodeW*zoom;
        float contentH = nh(n)*zoom+4;
        // 编辑区局部几何一次算清：框体底缘 = 编辑区底缘（同口径）。
        // Edit-area local geometry computed once: the frame's bottom edge is the edit
        // area's bottom edge, same source.
        var editSt = editing ? nodeEditStatesById.get(n.id) : null;
        int editLocalY = EditAreaGeometry.editAreaTopWithChart(n, zoom); // nh(n) 含图表区域高度，编辑区在图表之后
        int editLocalH = editing ? io.github.y15173334444.create_schematic_compute.client.editor.EditPanel.calcRenderHeight(n, zoom, editSt) : 0;
        int localH = editing ? editLocalY + editLocalH : collapsedLocalHeight(n, zoom);
        // 编辑模式：各节点独立计算高度
        float extraH = editing ? editLocalH * zoom : 0;
        float nh = contentH + extraH;
        // 框两缘共用的取整尺寸（装饰件/羽化肩部用；框体本体走 pose 局部、随 zoom 等比）。
        // The rounded frame size shared by both edges (for decorations and feather
        // shoulders; the frame body itself is pose-local and scales with zoom).
        int iw = ScreenTransform.px(sw), ih = ScreenTransform.px(nh);
        if (my >= sy && my < sy + ih && mx >= sx - (PR + PIN_BORDER) * zoom
                && mx <= sx + iw + (PR + PIN_BORDER) * zoom) {
            customHints.consider(n, (int) Math.floor((mx - sx) / zoom), (int) ((my - sy) / zoom),
                nodeW, editLocalY, editSt, sx, sx + iw);
        }
        // 发布频道冲突警告（BUS_OUT / PRIVATE_OUT 同徽章）— 在节点上方渲染
        if ((n.type == NodeType.BUS_OUT || n.type == NodeType.PRIVATE_OUT) && n.busConflict) {
            String warn = net.minecraft.client.resources.language.I18n.get("gui.create_schematic_compute.bus_conflict");
            int warnW = Minecraft.getInstance().font.width(warn) + 20;
            int warnH = 14;
            int wx = (int)(sx + (sw - warnW * zoom) / 2);
            int wy = (int)(sy - warnH * zoom - 2);
            g.fill(wx, wy, (int)(wx + warnW * zoom), (int)(wy + warnH * zoom), 0xCC660000);
            g.renderOutline(wx, wy, (int)(warnW * zoom), (int)(warnH * zoom), ERR());
            var warnPose = g.pose();
            warnPose.pushPose();
            warnPose.translate(wx + 4 * zoom, wy + 1 * zoom, 0);
            warnPose.scale(zoom, zoom, 1);
            drawStr(g, "§c⚠ " + warn, 0, 0, ERR());
            warnPose.popPose();
        }
        // ENCAPSULATION 节点数量超出警告 — 在节点上方渲染
        if (n.type == NodeType.ENCAPSULATION && n.subGraph != null && n.subGraph.nodes.size() > GraphEditor.MAX_NODES) {
            String warn = I18n.get("gui.create_schematic_compute.encap_node_limit");
            int warnW = Minecraft.getInstance().font.width(warn) + 20;
            int warnH = 14;
            // 避开已有的发布频道冲突警告（如果同时存在则移到更上方）
            int yOff = ((n.type == NodeType.BUS_OUT || n.type == NodeType.PRIVATE_OUT) && n.busConflict) ? -(warnH + 6) : 0;
            int wx = (int)(sx + (sw - warnW * zoom) / 2);
            int wy = (int)(sy + yOff * zoom - warnH * zoom - 2);
            g.fill(wx, wy, (int)(wx + warnW * zoom), (int)(wy + warnH * zoom), 0xCC330000);
            g.renderOutline(wx, wy, (int)(warnW * zoom), (int)(warnH * zoom), ERR());
            var warnPose = g.pose();
            warnPose.pushPose();
            warnPose.translate(wx + 4 * zoom, wy + 1 * zoom, 0);
            warnPose.scale(zoom, zoom, 1);
            drawStr(g, "§c" + warn, 0, 0, ERR());
            warnPose.popPose();
        }
        // 不做 per-node flush：1.21.1 GuiGraphics 逐图元自动 flush（Screen 全程 unmanaged，
        // 绘制序=提交序，docs/graph-editor-render-performance-plan.md §3.8）——此处缓冲恒空，
        // flush 只剩空 endBatch + GL 状态翻转的纯开销。旧「两段式落盘」依据已随取证注销。
        // No per-node flush: 1.21.1 GuiGraphics flushes per primitive (screens never run
        // managed; draw order = emission order, plan §3.8) — the buffer is empty here and a
        // flush would be a bare endBatch + GL state churn. The old two-pass rationale is retired.
        var pose = g.pose();
        pose.pushPose();
        pose.translate(sx,sy,0);
        pose.scale(zoom,zoom,1);
        // C=0/C=1/C=4 全走 pose 局部——与编辑区分割线同口径：1 局部像素线随 zoom 等比
        // （低缩放自然变细、缩放连续不跳档，此前屏幕空间整数环有 1px 下限和整数跳档）；
        // zoom=1 与旧版逐像素一致。
        // C=0/C=1/C=4 all pose-local — the edit-area divider's own rule: 1px local lines
        // scale with zoom (thin naturally when zoomed out, continuous through zoom sweeps;
        // the screen-space integer rings had a 1px floor and integer pops). zoom 1 is
        // pixel-identical to the old look.
        // C=0: 节点体背景（暖钢色）
        g.fill(0, 0, nodeW, localH, CN());
        // C=1: 节点头部（内缩 2 局部像素 = 边框总厚）
        g.fill(FRAME_INSET, FRAME_INSET, nodeW - FRAME_INSET, HH, CH());
        if (n.isPlaceholder()) {
            String title = EditorSettingsChrome.fit(Minecraft.getInstance().font, nodeTitle(n), nodeW - 2 * TITLE_X);
            drawStr(g, title, TITLE_X, TITLE_Y, ERR());
        } else {
            drawStr(g, nodeTitle(n), TITLE_X, TITLE_Y, CNT());
        }
        // 刀5:FORMULA spread 进度条(无数值,只有进度)/ knife 5: spread progress bar (no value shown)
        if (n.type == NodeType.FORMULA) {
            float prog = localSnapshot.getFormulaSpread(n.id);
            if (prog != 0f) {
                int barX = 4, barY = HH + 3, barW = nodeW - 8, barH = 3;
                g.fill(barX, barY, barX + barW, barY + barH, 0xFF333340);
                if (prog > 0f) {
                    int w = (int)(barW * Math.min(1f, prog));
                    g.fill(barX, barY, barX + Math.max(1, w), barY + barH, 0xFF6FC3FF);
                } else {
                    // 不定(while 循环):呼吸式填充 / indeterminate (while loop): breathing fill
                    double phase = (System.currentTimeMillis() % 2000) / 2000.0 * Math.PI * 2;
                    int w = (int)(barW * (0.35 + 0.3 * Math.sin(phase)));
                    g.fill(barX, barY, barX + Math.max(1, w), barY + barH, 0xFF6FC3FF);
                }
            }
        }
        // FORMULA error badge: red ⚠ in the title bar.
        // Prefer cached issues set by the edit-panel responder; validate only on
        // first frame after NBT reload (when formulaIssues is null).
        // FORMULA 错误徽章：标题栏红色 ⚠。优先使用编辑面板 responder 设置的
        // 缓存问题列表；仅在 NBT 重载后首帧（formulaIssues 为 null 时）重新校验。
        List<FormulaParser.FormulaIssue> formulaIssuesLive = null;
        PanelFormula panelFormula = null;
        if (n.type == NodeType.FORMULA && !n.formula.isEmpty()) {
            if (spectator) panelFormula = panelFormula(n);
            formulaIssuesLive = spectator ? panelFormula.issues : n.formulaIssues;
            if (formulaIssuesLive == null) {
                // §13 去重：节点缓存里的解析产物同文本时直接喂给校验，省一次完整解析。
                // §13 dedup: when the node's cached parse matches the text, feed it to the
                // validator instead of re-parsing in full.
                var cached = n.cachedScript;
                formulaIssuesLive = cached != null && cached.sourceFormula.equals(n.formula)
                    ? io.github.y15173334444.create_schematic_compute.graph.FormulaParser.validate(n.formula, cached)
                    : io.github.y15173334444.create_schematic_compute.graph.FormulaParser.validate(n.formula);
                if (!spectator) n.formulaIssues = formulaIssuesLive; // cache until next NBT reload or edit
            }
        }
        boolean formulaHasIssues = formulaIssuesLive != null && !formulaIssuesLive.isEmpty();
        if (formulaHasIssues) {
            drawStr(g, "§c⚠", nodeW - 30, 4, ERR());
        }
        // C=2: 展开指示器
        if (hasExpandIndicator(n)) {
            drawStr(g, editing ? (n.type == NodeType.ENCAPSULATION ? "§b▶▶" : "§6▼") : (n.type == NodeType.ENCAPSULATION ? "§b▶" : "§7▶"), nodeW - 18, 4, CT);
        }
        // C=2: 封装节点体部摘要（detailText 门控：MessageFormat.format 每帧分配，低缩放不可读）
        // C=2: encap body summary (detailText gate — MessageFormat.format allocates per frame,
        // and the line is unreadable at low zoom anyway)
        if (n.type == NodeType.ENCAPSULATION && !editing && detailText) {
            String summary = java.text.MessageFormat.format(I18n.get("gui.create_schematic_compute.encap_summary"), n.functionalInputs(), n.outputs());
            drawStr(g, "§8" + summary, 4, HH + PH * Math.max(n.functionalInputs(), n.outputs()) + 4, CD);
        }
        // C=3: 编辑区（editLocalY/editLocalH/editSt 已在框体段同源算出）
        // C=3: edit area (editLocalY/editLocalH/editSt computed at the frame section)
        if (editing) {
            g.fill(2, editLocalY - 2, nodeW - 2, editLocalY, CB());
            g.fill(2, editLocalY, nodeW - 2, editLocalY + editLocalH, 0xFF2A2822);
            if (editSt != null) {
                // 每帧对齐当前图实例：BE 数据同步会整体替换客户端图（音响每 tick setChanged +
                // sendBlockUpdated），EditState 创建时捕获的 st.graph 会变成孤儿快照——编辑区
                // 里依赖图的判定（频段引脚着色/已连接）必须查当前图，否则要重开编辑器才更新。
                // Re-point the edit state at the live graph every frame: BE data syncs replace
                // the client graph wholesale (the speaker ticks setChanged + sendBlockUpdated),
                // so the snapshot captured at EditState creation goes stale and edit-area
                // graph queries (band-pin tint / connected) lag until the editor reopens.
                editSt.graph = graph;
                // 鼠标先换算到节点局部系再传面板：renderAt 的悬停矩形全是局部坐标，与点击侧的
                // (mx-nsx)/zoom 同口径。此前误传屏幕坐标——悬停高亮在「屏幕上数值等于局部矩形」
                // 的空白区点亮（节点不在屏幕左上角时感知位置全错，时序状态批后显形）。
                // Transform the mouse into the node-local frame before handing it to the panel:
                // renderAt's hover rects are all local, the same convention as the click side's
                // (mx-nsx)/zoom. Raw screen coords were passed before — the hover outline lit up
                // wherever the screen position numerically matched the local rect (perceived
                // position wrong for any node not near the screen's top-left; surfaced by the
                // sequential-state batch).
                int lmx = (int) ((mx - sx) / zoom), lmy = (int) ((my - sy) / zoom);
                // CUSTOM 溢出编辑区：裁剪到视口（行内容随滚动偏移上移，带外不可见）。
                // Custom overflowing edit area: clip to the viewport (rows move with the scroll
                // offset; nothing paints outside).
                var editSpec = n.type == NodeType.CUSTOM
                    ? io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(n.customId)
                    : null;
                boolean clipped = editSpec != null
                    && io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditOverflows(editSpec);
                if (clipped) {
                    int viewH = io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditViewHeight(editSpec);
                    g.enableScissor(sx, Math.round(sy + (editLocalY + 4) * zoom),
                        Math.round(sx + nodeW * zoom), Math.round(sy + (editLocalY + viewH) * zoom));
                }
                try {
                    io.github.y15173334444.create_schematic_compute.client.editor.EditPanel.renderAt(g, 0, editLocalY, nodeW, n, editSt, zoom, lmx, lmy, flipflopStates, localSnapshot);
                } finally {
                    if (clipped) g.disableScissor();
                }
            }
        }
        // C=3.5: 调试节点图表区域（graph space，坐标相对于节点左上角）——实现已拆至 NodeCharts
        // （docs/file-topology-split-review-2026-10-11.md §三 P2），此处直呼转发。
        // C=3.5: debug-node chart area (graph space, coords relative to node top-left) — the
        // implementation lives in NodeCharts (topology review §三 P2); these call straight through.
        java.util.List<float[]> debugCtrlPoints = null;
        if (n.isCurveNode()) {
            debugCtrlPoints = (n.type == NodeType.DEBUG_SIGNAL_GEN)
                ? NodeCharts.renderDebugSignalGenChart(g, n, nodeW, evalSnapshot, currentEncapId)
                : NodeCharts.renderCurveChart(g, n, nodeW);
        } else if (n.type == NodeType.DEBUG_PROBE) {
            NodeCharts.renderDebugProbeChart(g, n, nodeW,
                GraphChartEditor.probeReading(n, evalSnapshot, currentEncapId, graphRunning));
        }
        // C=3.7: 自定义节点体部带（公开 API 自绘缝，见 docs/addon-node-kit-plan.md §3）
        // C=3.7: custom-node body band (the public-API drawing seam, plan §3)
        if (n.type == NodeType.CUSTOM && !n.isPlaceholder()) {
            paintCustomBand(g, n, graph, nodeW, sx, sy, zoom, detailText);
        }
        // C=4: 边框（pose 局部 1px：外框 + 内暗线）——屏幕宽度 = zoom 像素，与编辑区分割线
        // 同比例（用户对照口径 2026-11-14）；缩放过程连续，低缩放自然变细。
        // C=4: frame (1px pose-local: outer border + inner dark line) — the screen width is
        // zoom pixels, scaling exactly like the edit-area divider (the user's reference,
        // 2026-11-14); continuous through zoom sweeps, thin when zoomed out.
        int borderColor = isPrimary ? ACC() : selected ? ACC() : CB();
        g.renderOutline(0, 0, nodeW, localH, borderColor);
        g.renderOutline(1, 1, nodeW - 2, localH - 2, 0xFF2A2822);
        pose.popPose();
        // C=4.3: 手动曲线控制点（边框上方，屏幕空间）/ manual curve control points (above border, screen space)
        if (debugCtrlPoints != null) {
            for (float[] cp : debugCtrlPoints) {
                float csx = sx + cp[0] * zoom;
                float csy = sy + cp[1] * zoom;
                g.fill((int)(csx - 2 * zoom), (int)(csy - 2 * zoom), (int)(csx + 3 * zoom), (int)(csy + 3 * zoom), 0xFFFBBF24);
            }
        }
        // C=4.5: 封装节点占用高亮（有玩家在内部编辑时显示金色外框 + 玩家名）
        if (n.type == NodeType.ENCAPSULATION && !encapOccupants.isEmpty()) {
            String occupants = encapOccupants.get(n.id);
            if (occupants != null) {
                // 金色外框 / gold outer border
                g.renderOutline(sx-2, sy-2, iw+4, ih+4, 0xFFFFD700);
                g.renderOutline(sx-1, sy-1, iw+2, ih+2, 0xFFB8960F);
                // 玩家名文本 / player names text
                var occPose = g.pose();
                occPose.pushPose();
                occPose.translate(sx, sy, 0);
                occPose.scale(zoom, zoom, 1);
                int occY = HH + (int)(PH * Math.max(n.functionalInputs(), n.outputs())) + 4 + 12;
                drawStr(g, "§6👤 " + occupants, 4, occY, 0xFFFFD700);
                occPose.popPose();
            }
        }
        // C=5: 引脚（在边框之上，始终可见）
        var pinPose = g.pose();
        pinPose.pushPose();
        pinPose.translate(sx,sy,0);
        pinPose.scale(zoom,zoom,1);
        int funcInputs = n.functionalInputs();
        // 频段节点（BUS/PRIVATE）引脚按**声明类型**着色——发布侧（BUS_OUT/PRIVATE_OUT）在
        // 下方输入循环直读声明，读取侧（BUS_IN/PRIVATE_IN）在输出循环按定义同步值合并。
        // Band (BUS/PRIVATE) pins tint by their **declared type** — publishers
        // (BUS_OUT/PRIVATE_OUT) read the declaration in the input loop below, readers
        // (BUS_IN/PRIVATE_IN) merge the definition-synced value in the output loop.
        boolean bandIn = n.type == NodeType.BUS_OUT || n.type == NodeType.PRIVATE_OUT;
        boolean bandOut = n.type == NodeType.BUS_IN || n.type == NodeType.PRIVATE_IN;
        for(int i=0; i<funcInputs; i++) {
            int py = pinRowY(i);
            int r = PR;
            // 引脚色只按声明载荷类型（音频/向量/浮点三态）——不随连接状态变：传输灰已退役
            // （作者口径 2026-10-03：连接变色蔓延到普通引脚，读作 bug；类型识别由连线着色承担）。
            // Pin colour follows the declared payload type only (audio/vector/float ternary) —
            // never the connection state: the transfer tint is retired (it read as a bug
            // spreading onto ordinary pins; payload types are told apart by the wire colour).
            PinType inType = n.inputType(i);
            g.fill(-r - PIN_BORDER, py - r - PIN_BORDER, r + PIN_BORDER, py + r + PIN_BORDER,
                inType == PinType.AUDIO ? CAPB() : inType == PinType.VEC3 ? CVPB()
                    : inType == PinType.EMPTY ? CPEB() : CPIB());
            g.fill(-r, py - r, r, py + r,
                inType == PinType.AUDIO ? CAP() : inType == PinType.VEC3 ? CVP()
                    : inType == PinType.EMPTY ? CPE() : CPI());
            // 引脚标签属「次要文字」（PERF-1）：低缩放跳过标签计算 + 绘制（I18n 查表 /
            // privateBandPinLabel 分配一并省掉），引脚圆本体照画。/ Pin labels are
            // secondary text (PERF-1): skipped below the zoom threshold (label computation
            // included — the I18n lookup and privateBandPinLabel allocation go with it);
            // the pin circle itself always draws.
            if (detailText) {
                String inlbl = panelFormula != null && i < panelFormula.inputs.size()
                    ? panelFormula.inputs.get(i) : n.inputLabel(i);
                // 私有信号输出：输入引脚文本随声明类型切换（判定与上方着色同源 inType）——
                // 音频显「音频」、向量显「向量」、浮点维持「值」。BUS_OUT 不经此（其文本 = 频段名）。
                // Private signal output: the input pin text switches with the declared type
                // (same source as the tint above, inType) — audio shows Audio, vector shows Vec,
                // float keeps Val. BUS_OUT never goes through here (its text = the band name).
                if (n.type == NodeType.PRIVATE_OUT)
                    inlbl = privateBandPinLabel(inlbl, inType);
                String label = switch (n.type) {
                    case CUSTOM -> CustomNodeText.pin(n.customId, true, inlbl);
                    case BUS_OUT, FORMULA, ENCAPSULATION -> inlbl;
                    default -> I18n.get(inlbl);
                };
                drawStr(g, label, 10, py-3, n.type == NodeType.CUSTOM ? EditorTheme.get().text() : CD);
            }
        }
        for(int i=0; i<n.outputs() && drawsOutputPins(n); i++) {
            int py = pinRowY(funcInputs + i);
            int r = PR;
            // 读取侧频段引脚（BUS_IN/PRIVATE_IN）= 声明类型（定义同步来的跟频道/频段走，
            // 优先 AUDIO > VEC3 > 本地声明）。发布侧（BUS_OUT/PRIVATE_OUT）在输入循环
            // 按声明类型判定。/ Read-side band pins (BUS_IN/PRIVATE_IN) follow the declared
            // type (the definition-synced value rides the channel/band; AUDIO > VEC3 >
            // local declaration). Publishers judge by declaration in the input loop.
            PinType outType = n.outputType(i);
            if (bandOut) {
                PinType synced = (n.type == NodeType.BUS_IN && n.signalBands != null
                        && i < n.signalBands.size())
                    ? io.github.y15173334444.create_schematic_compute.network.SignalBus
                        .bandType(n.signalName, n.signalBands.get(i))
                    : (n.type == NodeType.PRIVATE_IN
                        ? io.github.y15173334444.create_schematic_compute.network.SignalBus
                            .privateType(n.signalName)
                        : PinType.FLOAT);
                outType = PinType.effective(outType, synced);
            }
            g.fill(nodeW - r - PIN_BORDER, py - r - PIN_BORDER, nodeW + r + PIN_BORDER, py + r + PIN_BORDER,
                outType == PinType.AUDIO ? CAPB() : outType == PinType.VEC3 ? CVPB()
                    : outType == PinType.EMPTY ? CPEB() : CPOB());
            g.fill(nodeW - r, py - r, nodeW + r, py + r,
                outType == PinType.AUDIO ? CAP() : outType == PinType.VEC3 ? CVP()
                    : outType == PinType.EMPTY ? CPE() : CPO());
            // 引脚标签属「次要文字」（PERF-1）：低缩放跳过——输出侧连 font.width 右对齐
            // 测量一并省掉。/ Pin labels are secondary text (PERF-1): skipped below the
            // zoom threshold — the output side also skips its font.width right-align measure.
            if (detailText) {
                String rawOutLbl = panelFormula != null && i < panelFormula.outputs.size() && !panelFormula.outputs.get(i).isEmpty()
                    ? panelFormula.outputs.get(i) : n.outputLabel(i);
                // 私有信号输入：引脚文本随声明类型切换（判定与上方着色同源）——音频显「音频」、
                // 向量显「向量」、浮点维持「值」。BUS_IN 不经此（其文本 = 频段名，有信息量）。
                // Private signal input: the pin text switches with the declared type (same
                // source as the tint above) — audio shows Audio, vector shows Vec, float keeps
                // Val. BUS_IN never goes through here (its text = the band name).
                if (n.type == NodeType.PRIVATE_IN)
                    rawOutLbl = privateBandPinLabel(rawOutLbl, outType);
                String outlbl = switch (n.type) {
                    case CUSTOM -> CustomNodeText.pin(n.customId, false, rawOutLbl);
                    case BUS_IN, ENCAPSULATION -> rawOutLbl;
                    default -> I18n.get(rawOutLbl);
                };
                int olw = Minecraft.getInstance().font.width(outlbl);
                drawStr(g, outlbl, nodeW - olw - 6, py-3, n.type == NodeType.CUSTOM ? EditorTheme.get().text() : CD);
            }
        }
        pinPose.popPose();
        // Soft lock: colored border + name label (no overlay)
        if (lockedBy != null) {
            int h = lockedBy.hashCode();
            int lockColor = 0xFF000000 | (((h >> 16) & 0xFF) << 16) | (((h >> 8) & 0xFF) << 8) | (h & 0xFF) | 0xFF000000;
            // Thick outer border in player color
            g.renderOutline(sx - 3, sy - 3, iw + 6, ih + 6, lockColor);
            g.renderOutline(sx - 2, sy - 2, iw + 4, ih + 4, lockColor);
            // Name label above node
            int lw = Minecraft.getInstance().font.width(lockedBy);
            int lx = (int)(sx + (sw - lw * zoom) / 2);
            int ly = (int)(sy - 22 * zoom);
            g.fill(lx - 4, ly - 2, (int)(lx + lw * zoom + 4), (int)(ly + 12 * zoom), 0xCC222222);
            var lockPose = g.pose();
            lockPose.pushPose();
            lockPose.translate(lx, ly, 0);
            lockPose.scale(zoom, zoom, 1);
            drawStr(g, "§e" + lockedBy, 0, 0, 0xFFFFAA44);
            lockPose.popPose();
        }
        // C=5.5: Autocomplete popup — rendered in screen space with zoom-aware scaling.
        // The MLE stores anchorX/Y (MLE-relative caret bottom) during renderWidget.
        // C=5.5: 自动补全候选框 — 屏幕空间渲染，支持缩放感知。
        // MLE 在 renderWidget 中存储 anchorX/Y（MLE 相对光标底部位置）。
        if (editing) {
            // editSt / editLocalY 已在框体段同源算出 / computed at the frame section
            if (editSt != null) {
                for (var f : editSt.fields) {
                    if (f instanceof io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox mle) {
                        var popup = mle.getSuggestPopup();
                        if (popup.isVisible()) {
                            int screenX = (int)(sx + (28 + popup.anchorX) * zoom);
                            int screenY = (int)(sy + (editLocalY + 4 + popup.anchorY + 18) * zoom);
                            int maxW = Math.min(200, nodeW - 36); // unscaled, pose will scale it

                            // Estimate popup height (unscaled) to flip above if it doesn't fit below
                            int estH = Math.min(popup.getCandidates().size(), 8) * 14 + 6;
                            int screenEstH = (int)(estH * zoom);
                            int panelBottom = (int)(sy + (editLocalY + io.github.y15173334444.create_schematic_compute.client.editor.EditPanel.calcRenderHeight(n, zoom, editSt)) * zoom);
                            if (screenY + screenEstH > panelBottom) {
                                // Flip above caret
                                screenY = (int)(sy + (editLocalY + 4 + popup.anchorY) * zoom) - (int)(Minecraft.getInstance().font.lineHeight * zoom) - screenEstH;
                                if (screenY < sy) screenY = sy;
                            }
                            // Horizontal clamp
                            int screenW = (int)((nodeW - 36) * zoom);
                            if (screenX + screenW > sx + iw) screenX = sx + iw - screenW;
                            if (screenX < sx) screenX = sx;

                            var popPose = g.pose();
                            popPose.pushPose();
                            popPose.translate(screenX, screenY, 0);
                            popPose.scale(zoom, zoom, 1);
                            popup.render(g, Minecraft.getInstance().font, 0, 0, maxW);
                            popPose.popPose();

                            // Convert rendered bounds (pose-local) back to screen space for click detection
                            popup.renderedX = screenX;
                            popup.renderedY = screenY;
                            popup.renderedW = (int)(popup.renderedW * zoom);
                            popup.renderedH = (int)(popup.renderedH * zoom);
                        }
                        break;
                    }
                }
            }
        }
        // C=5.5: FORMULA error tooltip (after pins, above all — screen space)
        if (formulaHasIssues) {
            int badgeX = (int)(sx + (nodeW - 30) * zoom);
            int badgeY = (int)(sy + 4 * zoom);
            int badgeW = (int)(14 * zoom);
            int badgeH = (int)(14 * zoom);
            if (mx >= badgeX && mx <= badgeX + badgeW && my >= badgeY && my <= badgeY + badgeH) {
                var lines = new java.util.ArrayList<String>();
                for (var iss : formulaIssuesLive) {
                    String sev = iss.severity() == io.github.y15173334444.create_schematic_compute.graph.FormulaParser.Severity.ERROR ? "§c" : "§e";
                    lines.add(sev + "L" + (iss.line() + 1) + ":" + (iss.col() + 1) + " " + iss.message());
                }
                int maxW = 0;
                for (String l : lines) maxW = Math.max(maxW, Minecraft.getInstance().font.width(l));
                int tw = Math.min(maxW + 10, 260);
                int rows = lines.size();
                int rowH = 11;
                int th = rows * rowH + 4;
                int tx = mx, ty = my + 8;
                if (tx + tw > Minecraft.getInstance().getWindow().getGuiScaledWidth()) tx = Minecraft.getInstance().getWindow().getGuiScaledWidth() - tw;
                if (tx < 0) tx = 0;
                // 存入延迟覆盖层:节点循环内不直接绘制——本节点先画、z 序更高的节点后画会盖住报告框
                // （这是绘制序问题，与批语义无关：1.21.1 逐图元落盘，后画者恒在上）。
                // Store into the deferred overlay: don't draw inside the node loop — nodes drawn later
                // (higher z) would cover the report box. That is a draw-order fact, not batch
                // semantics: in 1.21.1 every primitive lands immediately, so later draws are always on top.
                pendingOverlayLines = lines;
                pendingOverlayX = tx; pendingOverlayY = ty; pendingOverlayW = tw; pendingOverlayH = th;
                pendingOverlayBg = 0xDD1A0000; pendingOverlayBorder = ERR(); pendingOverlayText = ERR();
            }
        }
        // 不做 per-node flush：同 drawNode 开头（1.21.1 逐图元自动 flush，缓冲恒空，
        // flush 只剩空 endBatch 开销；方案 §3.8）。报告框的遮挡正确性由 A=5 层级保证。
        // No per-node flush: same as the top of drawNode (per-primitive auto-flush in 1.21.1,
        // buffer always empty; plan §3.8). Report-box occlusion is guaranteed by the A=5 tier.
    }

    // ── A=5 工具提示层:延迟渲染覆盖层(报告框等)/ A=5 tooltip tier: deferred overlay (report box etc.) ──

    /** 待绘制覆盖层(公式报错报告框)。悬停状态在节点绘制循环(A=3)内计算并收集于此;
     *  GraphEditor 在 A=5 工具提示层调用 {@link #flushPendingOverlay} 统一绘制,
     *  与 A/B/C 分层一致——任何节点体(A=3)或覆盖层(A=4)都无法遮挡。
     *  Pending overlay (formula error report box). Hover state is computed during the node pass (A=3)
     *  and collected here; GraphEditor calls {@link #flushPendingOverlay} at the A=5 tooltip tier —
     *  consistent with the A/B/C layering, no node body (A=3) or overlay (A=4) can cover it. */
    private java.util.List<String> pendingOverlayLines = null;
    private int pendingOverlayX, pendingOverlayY, pendingOverlayW, pendingOverlayH;
    private int pendingOverlayBg, pendingOverlayBorder, pendingOverlayText;

    /** A=5 层绘制延迟覆盖层并清空。 / Draw the deferred overlay at the A=5 tier and clear it. */
    public void flushPendingOverlay(GuiGraphics g) {
        if (pendingOverlayLines == null) return;
        g.fill(pendingOverlayX, pendingOverlayY, pendingOverlayX + pendingOverlayW, pendingOverlayY + pendingOverlayH, pendingOverlayBg);
        g.renderOutline(pendingOverlayX, pendingOverlayY, pendingOverlayW, pendingOverlayH, pendingOverlayBorder);
        for (int i = 0; i < pendingOverlayLines.size(); i++) {
            g.drawString(Minecraft.getInstance().font, pendingOverlayLines.get(i),
                pendingOverlayX + 4, pendingOverlayY + 2 + i * 11, pendingOverlayText, false);
        }
        pendingOverlayLines = null;
    }

    /** 私有系统引脚文本（PRIVATE_IN 输出 / PRIVATE_OUT 输入共用）：随声明类型切换——
     *  音频显「音频」、向量显「向量」、浮点维持节点自带标签（「值」）。判定（outType / inType）
     *  与引脚着色同源，见引脚循环。
     *  Private-system pin text (shared by PRIVATE_IN's output and PRIVATE_OUT's input):
     *  switches with the declared type — audio shows Audio, vector shows Vec, float keeps
     *  the node's own label (Val). The type shares its source with the pin tint; see the
     *  pin loops. */
    static String privateBandPinLabel(String base, PinType type) {
        if (type == PinType.AUDIO) return "pin.create_schematic_compute.audio";
        if (type == PinType.VEC3) return "pin.create_schematic_compute.vec";
        return base;
    }


    /** Bresenham 逐像素画线（GuiGraphics 无直接画线 API）。 */


    // ══════════════ 添加节点菜单门面（实现已拆至 NodeAddMenu，docs/gui-decomposition-plan.md 步骤 5）══════════════
    // ══════════════ Add-node menu facade (the implementation lives in NodeAddMenu) ══════════════

    public NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my) {
        return addMenu.renderAddNodeMenu(g, menuX, menuY, mx, my);
    }
    public NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my, java.util.function.Predicate<NodeType> filter) {
        return addMenu.renderAddNodeMenu(g, menuX, menuY, mx, my, filter);
    }
    /** 带弹出动画偏移的渲染（visualDx 在屏幕钳制之后施加，画、裁剪、命中一起动）。
     *  Render with a pop-animation offset (visualDx is applied after the screen clamp;
     *  draw, scissor and hit-testing move together). */
    public NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my, java.util.function.Predicate<NodeType> filter, float visualDx) {
        return addMenu.renderAddNodeMenu(g, menuX, menuY, mx, my, filter, visualDx);
    }
    /** 带呈现模式的渲染（previews = 侧栏节点库的预览磁贴；false = 浮动菜单的紧凑列表）。
     *  Render with an explicit presentation (previews = the sidebar library's tiles;
     *  false = the floating menu's compact list). */
    public NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my,
                                      java.util.function.Predicate<NodeType> filter, boolean previews) {
        return addMenu.renderAddNodeMenu(g, menuX, menuY, mx, my, filter, 0f, previews);
    }
    public NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my,
                                      java.util.function.Predicate<NodeType> filter, float visualDx, boolean previews) {
        return addMenu.renderAddNodeMenu(g, menuX, menuY, mx, my, filter, visualDx, previews);
    }
    /** 拖拽起手命中：按下的磁贴（类型 + 预览缩放 + 预览框屏幕原点）。
     *  Drag-start hit: the tile under the press (type + preview zoom + preview screen origin). */
    public NodeAddMenu.LibraryHit hitNodeLibrary(double mx, double my) { return addMenu.libraryHit(mx, my); }
    /** Handle category expand/collapse click + search box focus. Returns true if consumed. */
    public boolean handleCategoryClick(int mx, int my) { return addMenu.handleCategoryClick(mx, my); }
    /** 点击是否落在添加节点菜单面板内 / whether the click is on the add-node menu panel */
    public boolean isMenuHit(double mx, double my) { return addMenu.containsClick(mx, my); }
    /** 切换添加节点菜单的双列布局（搜索列表同步跟随）。 / Toggle the add-node menu's two-column layout. */
    public void toggleMenuColumns() { addMenu.toggleMenuColumns(); }
    /** @return 双列布局是否开启 / whether two-column layout is on */
    public boolean isMenuTwoColumns() { return addMenu.isMenuTwoColumns(); }
    public void scrollMenu(float delta) { addMenu.scrollMenu(delta); }
    /** 菜单是否有滚动条。 / Whether the menu has a scrollbar. */
    public boolean menuHasScrollbar() { return addMenu.menuHasScrollbar(); }
    /** 滚动条轨道区（屏幕坐标）。 / Scrollbar track area (screen coords). */
    public int[] menuScrollbarTrack() { return addMenu.menuScrollbarTrack(); }
    /** 按当前 scrollOff 计算 thumb Y 与高度。 */
    public int[] menuScrollbarThumb() { return addMenu.menuScrollbarThumb(); }
    public int menuScrollOff() { return addMenu.menuScrollOff(); }
    public int menuMaxScrollOff() { return addMenu.menuMaxScrollOff(); }
    public void setMenuScrollOff(int off) { addMenu.setMenuScrollOff(off); }
    public void appendMenuSearch(char c) { addMenu.appendMenuSearch(c); }
    public void menuSearchBackspace() { addMenu.menuSearchBackspace(); }
    public void resetMenuSearch() { addMenu.resetMenuSearch(); }
    public boolean isMenuSearchFocused() { return addMenu.isMenuSearchFocused(); }
    public void setMenuSearchFocused(boolean f) { addMenu.setMenuSearchFocused(f); }
    public void setMenuSearchText(String t) { addMenu.setMenuSearchText(t); }
    /** 菜单当前宽（侧边栏钉住锚点用；首帧未渲染时为 0，调用方回退估值）。
     *  Current menu width (sidebar pin anchor; 0 before the first render — callers fall back). */
    public int menuWidth() { return addMenu.menuWidth(); }

    public void renderButtons(GuiGraphics g, boolean compiled, boolean running, String cycleWarning,
                               long saveFeedbackUntil, int width, int height) {
        long now = System.currentTimeMillis();
        boolean fb = now < saveFeedbackUntil;
        int btnH = 18;
        // 工具栏位置：顶部(默认，贴左上角)或底部。顶栏退役后三键直接贴 y=2。
        // Toolbar position: top (default, hugging the corner) or bottom. The top bar is
        // retired, so the three buttons sit at y=2 directly.
        int btnY = toolbarBtnY(height, toolbarAtBottom());
        // 关闭按钮（最左）
        int cX = 4, cW = 18;
        g.fill(cX, btnY, cX+cW, btnY+btnH, 0xFF4A3028);
        g.renderOutline(cX, btnY, cW, btnH, 0xFF8B5333);
        g.renderOutline(cX+1, btnY+1, cW-2, btnH-2, PBG());
        drawStr(g, "§cX", cX+4, btnY+4, CT);
        // Compile 按钮
        int cX2 = 26, cW2 = 52;
        g.fill(cX2, btnY, cX2+cW2, btnY+btnH, fb ? 0xFF3A5A2A : 0xFF3A3832);
        g.renderOutline(cX2, btnY, cW2, btnH, CSB());
        g.renderOutline(cX2+1, btnY+1, cW2-2, btnH-2, PBG());
        drawStr(g, fb ? "§a" + I18n.get("gui.create_schematic_compute.compiled") : "§e" + I18n.get("gui.create_schematic_compute.compile"), cX2+4, btnY+4, CT);
        // Run/Stop 按钮
        int cX3 = 82, cW3 = 48;
        g.fill(cX3, btnY, cX3+cW3, btnY+btnH, running ? 0xFF3A5A2A : 0xFF3A3832);
        g.renderOutline(cX3, btnY, cW3, btnH, CSB());
        g.renderOutline(cX3+1, btnY+1, cW3-2, btnH-2, PBG());
        drawStr(g, running ? "§a" + I18n.get("gui.create_schematic_compute.stop") : "§e" + I18n.get("gui.create_schematic_compute.run"), cX3+4, btnY+4, CT);
        // 网格吸附 / 书签 / 工具栏位置 三键已迁往右缘侧边栏（docs/graph-editor-sidebar-plan.md）。
        // Grid-snap / bookmark / toolbar-position moved into the right-edge sidebar
        // (docs/graph-editor-sidebar-plan.md).

        // 环警告
        int warnY = toolbarAtBottom() ? btnY - 24 : btnY + btnH + 6;
        if(cycleWarning != null) {
            int ww = Minecraft.getInstance().font.width(cycleWarning)+20;
            int cx = width/2;
            g.fill(cx-ww/2, warnY, cx+ww/2, warnY+22, 0xCC4A2820);
            g.renderOutline(cx-ww/2, warnY, ww, 22, 0xFFFF5533);
            drawStr(g, "§c" + cycleWarning, cx-ww/2+10, warnY+4, EditorTheme.get().textBright());
        }
    }

    void drawStr(GuiGraphics g, String t, float x, float y, int c) {
        g.drawString(Minecraft.getInstance().font, t, (int)x, (int)y, c, false);
    }
}
