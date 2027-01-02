package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.network.GraphEditOpPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphJoinPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphLeavePacket;
import io.github.y15173334444.create_schematic_compute.network.GraphSaveRequestPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * 所有节点图编辑界面的公共基类 / Common base for all node-graph editor screens.
 *
 * <p>持有 BlockPos 与 GraphEditor，管理界面生命周期（加入/离开协作会话、
 * BE 失效自动关闭），并实现 {@link GraphEditor.Host} 的多人协作样板方法。
 * 取代此前 7 个 Screen 各自复制粘贴的 AbstractContainerScreen 样板。</p>
 * <p>Holds BlockPos + GraphEditor, manages the screen lifecycle (join/leave
 * collab session, auto-close when the BE is invalidated), and implements the
 * {@link GraphEditor.Host} boilerplate previously copy-pasted into all 7 screens.</p>
 */
public abstract class AbstractGraphScreen extends Screen implements GraphEditor.Host {

    private static final org.slf4j.Logger LOGGER =
        org.slf4j.LoggerFactory.getLogger(AbstractGraphScreen.class);

    /** 编辑目标方块坐标 / position of the block being edited */
    protected final BlockPos blockPos;
    /** 节点图编辑器 / node graph editor */
    protected final GraphEditor editor;
    private final GraphCloseWait closeWait = new GraphCloseWait();
    private boolean escapeDown;
    private final GraphIdleSession idle = new GraphIdleSession(System.nanoTime());
    private GraphIdleShowcase idleShowcase;
    final TutorialController tutorial = new TutorialController(this);
    private static final TutorialReconnect.Pending interrupted = new TutorialReconnect.Pending();
    private TutorialReconnect.Device joinedDevice;
    private boolean interacted;

    protected AbstractGraphScreen(Component title, BlockPos pos) {
        super(title);
        this.blockPos = pos;
        this.editor = new GraphEditor(this, this);
    }

    /** 子类在构造器中调用，设置节点过滤器（子图等一次性谓词仍走这里）。
     *  Called from subclass constructors; one-off predicates (sub-graph) still use this. */
    protected void setNodeFilter(Predicate<NodeType> filter) {
        editor.setNodeFilter(filter);
    }

    /** 子类在构造器中调用，按分类白名单 + 类内黑名单设置节点准入。
     *  Called from subclass constructors: category allowlist + in-category exclusions. */
    protected void setNodeAllowance(NodeAllowance allowance) {
        editor.setNodeFilter(allowance::allows);
        // D5 名单制（批 D）：宿主键随名单一并下发——菜单 CUSTOM 段与服务端准入门同源。
        // The D5 roster (batch D): the host key rides the allowance — the menu's CUSTOM
        // section and the server gate share one source.
        editor.setCustomRosterHost(allowance.hostKey());
    }

    // ── Screen 生命周期 / lifecycle ──

    /** 编辑器界面不暂停单机游戏：v1.2.4.1 的容器界面（AbstractContainerScreen）默认不暂停，
     *  v1.2.5 迁移到纯 Screen 后继承了「打开即暂停」的默认行为——单机里打开编辑器会冻结
     *  整个世界（方块图全部停 tick）。这里恢复容器界面语义。
     *  Editor screens must not pause the singleplayer game: v1.2.4.1's container screens
     *  (AbstractContainerScreen) don't pause by default; the v1.2.5 migration to plain Screen
     *  inherited the pause-on-open default — freezing the whole world (block graphs stop
     *  ticking) while an editor is open in singleplayer. Restore the container semantics. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void added() {
        super.added();
        // 加入多人协作编辑会话：放在 added()（Minecraft.setScreen 上屏时恰好一次）而不放
        // init()——窗口 resize 会重跑 init（Screen.resize → repositionElements →
        // rebuildWidgets → init），拖拽窗口边缘的连续 resize 事件把 JOIN 灌成洪水：JOIN
        // 预算是限流预算表最低档（突发 6 / 回填 0.5/s），持续被拒约 1 秒即触发服务端限流
        // 断开（C2SPacketRateGuard），且每次重 join 服务端都 flagFullSync 重发整图快照。
        // Join the collaborative editing session in added() — it runs exactly once per
        // display (Minecraft.setScreen, before init()). Not in init(): a window resize
        // re-runs init (Screen.resize → repositionElements → rebuildWidgets → init), so the
        // continuous resize events of dragging the window edge flood JOIN — the lowest budget
        // tier in the rate table (burst 6 / refill 0.5/s) trips the server's sustained
        // rejection disconnect (C2SPacketRateGuard) within about a second, and every re-join
        // also re-sends the whole-graph snapshot server-side via flagFullSync.
        joinSession();
        idle.reset(System.nanoTime());
    }

    /** AR 加入需要指定面板，普通屏仍按方块加入。 / AR joins identify a panel. Other screens join by position. */
    protected void joinSession() {
        PacketDistributor.sendToServer(new GraphJoinPacket(blockPos));
    }

    // 只在服务端确认加入且图已装载后恢复。高延迟下玩家已开始的新操作优先。
    // Wait for the server's join snapshot. Fresh input takes precedence over a late reply.
    @Override public void onGraphJoined(UUID deviceId) {
        if (!usesTempView() || minecraft == null || minecraft.level == null || minecraft.player == null) return;
        var server = minecraft.getCurrentServer();
        if (server == null) return;
        joinedDevice = new TutorialReconnect.Device(server.ip, minecraft.player.getUUID(),
            GlobalPos.of(minecraft.level.dimension(), blockPos), deviceId);
        interrupted.restore(joinedDevice, editor, interacted || tutorial.active() || closeWait.waiting());
    }

    /** 只在真正离开世界时调用，常规切屏不记录。
     *  Called only on world logout, never on ordinary screen transitions. */
    public static void onWorldLogout(Screen current) {
        interrupted.clear();
        if (current instanceof AbstractGraphScreen screen && screen.tutorial.active() && screen.joinedDevice != null)
            interrupted.save(screen.joinedDevice, screen.editor);
    }

    /** 与加入同源的退出。 / Leave through the same channel used to join. */
    protected void leaveSession() {
        PacketDistributor.sendToServer(new GraphLeavePacket(blockPos));
    }

    @Override
    protected void init() {
        super.init();
        // JOIN 不在这里：init() 会被窗口 resize 重跑，会话加入已上移至 added()（见其注）。
        // No JOIN here: init() re-runs on window resize; the session join moved up to
        // added() (see its comment).
    }

    @Override
    public void tick() {
        // BE 失效（方块被破坏 / 被卸载）时自动关闭，与迁移前 containerTick 行为一致
        // auto-close when the BE is gone (block broken / chunk unloaded) — same as pre-migration containerTick
        if (!isBlockEntityValid()) {
            closeInvalidated();
            return;
        }
        // 回执可能又触发子图建点或整组复制，等本次处理全部结束再退出。
        // A receipt can trigger child adds or a whole duplicate batch. Let the handler finish first.
        if (closeWait.shouldFinish(editor.hasUnsentEdits(), closeTimeNs())) {
            // 建点被拒也会结束等待，关屏时将尚未看见的提示交给操作栏。
            // A rejected add can finish the wait before the notice is drawn. Keep it visible after closing.
            if (minecraft != null && editor.corrections.showNotice(System.nanoTime()))
                editor.showActionBarError("gui.create_schematic_compute.editor.edit_rejected");
            finishClose();
            return;
        }
        if (closeWait.waiting()) return;
        editor.clientTick();
    }

    @Override
    public void onClose() {
        requestClose(isBlockEntityValid());
    }

    /** 面板或宿主失效时不能再等待回执。 / An invalidated host or panel can no longer wait for replies. */
    protected final void closeInvalidated() { requestClose(false); }

    protected final boolean waitingToClose() { return closeWait.waiting(); }

    long closeTimeNs() { return System.nanoTime(); }

    private void requestClose(boolean valid) {
        if (!closeWait.waiting()) {
            if (!editor.hasUnsentEdits()) closeWait.reset();
            // 先恢复用户图，再把输入框和布局草稿变成操作。它们可能刚好引用尚未确认的节点。
            // Restore the user graph first. Field and layout commits may themselves need pending IDs.
            cancelPerfTestIfRunning();
            if (valid) {
                editor.commitPendingDragsForClose();
                editor.commitPendingEditsForClose();
            }
            preClose();
        }
        if (!valid || closeWait.request(editor.hasUnsentEdits(), closeTimeNs())) finishClose();
    }

    /** 会话到此才结束。等待期间保留计数、临时 ID 与回执路由。
     *  End the session only here. Keep the ledger, temporary IDs and receipt routing alive while waiting. */
    protected void finishClose() {
        closeWait.reset();
        var be = getBE();
        if (be != null) be.setPendingLocalOps(0);   // 复位本地编辑 op 守卫（对应 5892caa 的 pendingLocalOps 修复）/ reset pending-op guard
        editor.onClose();                         // 保存临时视角书签 / save temporary view bookmark
        editor.clearRemotePresences();
        // 独立媒体页切换只触发 removed()。真正关闭时才离开会话。
        // Media transfers only call removed(). Leave when the original editor actually closes.
        leaveSession();
        super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        // PERF-7 帧采样：帧间隔在 render 入口测才是真实帧率（方案 §3.2）；开关关闭时
        // 只有两次长整型赋值。/ PERF-7 frame sampling: the delta is measured at render()
        // entry — that is the real frame rate (plan §3.2); while off, the cost is two longs.
        long perfNow = System.nanoTime();
        // 侧栏性能测试的帧样本也要「真实帧率」：先算帧间隔再更新上一帧时刻。
        // The sidebar performance test wants the real frame rate too: compute the delta
        // before overwriting the previous frame's timestamp.
        long frameDelta = perfLastFrameNs == 0 ? 0L : perfNow - perfLastFrameNs;
        if (perfLastFrameNs != 0)
            perfFrameNs[perfFrameIdx++ % perfFrameNs.length] = frameDelta;
        perfLastFrameNs = perfNow;
        // 渲染前驱动性能测试（需要建景时在这里换临时图并设定相机 / 缩放）。
        // Drive the perf test before rendering (a pending scene swaps in the temporary
        // graph and sets the camera/zoom here).
        editor.perfBench.beforeRender(perfNow);
        boolean bench = editor.perfBench.isRunning();
        // 教程不替换宿主图，也不离开多人会话。 / Keep the live graph and collaboration session in place.
        if (tutorial.active() && !bench && !closeWait.waiting()) {
            idle.activity(perfNow);
            editor.sendPresenceIfNeeded();
            editor.drainGestureZoom(mx, my);
            tutorial.render(g, font, width, height, mx, my, perfNow);
            return;
        }
        // 运行中用哨兵鼠标坐标冻结悬停：悬停态每帧变化会给测量引入噪声（渲染与命中都不
        // 该在测试期间响应真实光标）。/ While running, sentinel mouse coords freeze hover:
        // per-frame hover churn injects noise into the measurement (neither render nor hit
        // testing should react to the real cursor during a run).
        int rmx = bench ? PERF_SENTINEL_MOUSE : mx;
        int rmy = bench ? PERF_SENTINEL_MOUSE : my;
        // 待机只替换渲染，不切屏、不搬动编辑视角。显示布局不是节点图，继续正常显示；
        // 运镜测试期间按不合格处理——每帧记一次活动，测试结束时待机计时从最后一帧重算。
        // Idle replaces rendering only; no screen switch or editor camera changes. Display
        // layout stays visible. During a perf run the demo is ineligible — one activity mark
        // per frame keeps the idle clock restarting from the last bench frame afterwards.
        double idleSeconds = idle.frame(perfNow, allowsIdleMode() && !bench);
        if (idleSeconds >= 0) {
            tutorial.cancelHold();
            // 待机跳过画布绘制，仍需维持临场状态。 / Keep presence alive when idle skips the canvas.
            editor.sendPresenceIfNeeded();
            if (idleShowcase == null) idleShowcase = new GraphIdleShowcase(this);
            idleShowcase.render(g, font, width, height, idleSeconds, perfStatsOn);
            return;
        }
        // 唤醒淡出 phase A：黑罩渐压、演示仍在罩下走；phase B 揭开黑罩露出编辑器
        // （运镜测试期间无淡出——画面归测试 HUD）。
        // Wake fade phase A: the overlay dips while the showcase still plays beneath;
        // phase B reveals the editor as the overlay clears (no fade during a perf run —
        // the frame belongs to the test HUD).
        var wake = bench ? null : idle.wakeFade(perfNow);
        if (wake != null && wake.overShowcase()) {
            tutorial.cancelHold();
            editor.sendPresenceIfNeeded();
            if (idleShowcase == null) idleShowcase = new GraphIdleShowcase(this);
            idleShowcase.render(g, font, width, height, wake.showcaseSeconds(), perfStatsOn);
            drawWakeOverlay(g, width, height, wake);
            return;
        }
        this.renderBackground(g, mx, my, pt);     // 背景层 / background layer
        // 性能测试期间 canvas 段必须计时（frame 样本需要 canvas 耗时）。
        // The canvas segment must be timed during a perf run (frame samples carry canvas cost).
        long perfT0 = (perfStatsOn || bench) ? System.nanoTime() : 0L;
        renderGraphCanvas(g, rmx, rmy, pt);       // 节点画布 / graph canvas
        long perfCanvasNs = (perfStatsOn || bench) ? System.nanoTime() - perfT0 : 0L;
        for (var r : this.renderables)            // EditBox 等 widget 在画布之上（复刻 AbstractContainerScreen 契约）/ widgets above the canvas
            r.render(g, rmx, rmy, pt);
        if (perfStatsOn) drawPerfStats(g, perfCanvasNs); // 采样 HUD：widget 之上（侧栏里的终端是普通面板，不再是叠加层）/ HUD above widgets (the sidebar terminal is a normal panel now, not an overlay)
        // 运镜 HUD（顶部条 / 镜头字幕 / 黑场过渡 / Esc 提示）：画在 canvas 计时结束之后（canvasNs
        // 已在 renderGraphCanvas 后取，HUD 成本不进 canvas 样本），且在 afterRender 之前——收尾
        // 帧（afterRender 会把本轮置为 finished / 恢复）也能画出最后一眼；黑场在 HUD 内部铺底。
        // The cinematic HUD (top bar / shot caption / black fade / Esc hint): drawn after the
        // canvas timer closed (canvasNs was taken right after renderGraphCanvas, so the HUD cost
        // never enters the canvas samples) and before afterRender — so the closing frame (where
        // afterRender finishes the round and restores) still draws the last look; the black fade
        // is laid down inside the HUD.
        if (bench) editor.perfBench.renderHud(g, this.width, this.height);
        // 渲染后喂样本：整轮完成时恢复用户图 / 相机 / 缩放（无论完成还是取消都恢复）。
        // Feed the sample after rendering: a finished round restores the user graph / camera
        // / zoom (restore happens on finish and on cancel alike).
        if (bench) editor.perfBench.afterRender(perfNow, frameDelta, perfCanvasNs);
        drawWakeOverlay(g, width, height, bench ? null : wake);
        if (closeWait.waiting()) drawEditNotice(g, "close_waiting", true);
        else if (closeWait.timedOut()) drawEditNotice(g, "close_timeout", false);
        else if (editor.corrections.showNotice(System.nanoTime())) drawEditNotice(g, "edit_rejected", false);
        else if (editor.showSettingsWait()) drawEditNotice(g, "close_waiting", true);
        // 教程提示对普通编辑器与 AR 面板同源：AR 传入的悬停坐标已是面板内容画布空间，
        // 模态手势（搬动面板 / 转视角 / 子界面）经 Host#tutorialBlocked 挂起长按。
        // One hint path for the normal editor and AR panels alike: AR hover coords already
        // live in panel-canvas space, and modal host gestures (panel carry, look-around,
        // child screens) suspend the hold through Host#tutorialBlocked.
        else if (!bench && wake == null && minecraft != null && minecraft.isWindowActive() && minecraft.screen == this)
            tutorial.hint(g, font, editor, width, height, mx, my, perfNow);
        else tutorial.cancelHold();
        // tooltip 由 GraphEditor/NodeRenderer 自行绘制（AbstractContainerScreen.renderTooltip 仅画槽位提示，无槽位界面下为空操作）
        // tooltips are drawn by GraphEditor/NodeRenderer themselves; AbstractContainerScreen.renderTooltip only draws slot tips (no-op without slots)
    }

    /** 超时提示保留到回执到齐或用户再次关闭。 / Keep the warning until the replies arrive or the player closes again. */
    private void drawEditNotice(GuiGraphics g, String key, boolean waiting) {
        int w = canvasWidth(), h = canvasHeight();
        var message = Component.translatable("gui." + SchematicCompute.MOD_ID + ".editor." + key);
        var lines = font.split(message, Math.max(1, w - 24));
        int y = h - 12 - lines.size() * font.lineHeight;
        g.pose().pushPose();
        g.pose().translate(0, 0, 500);
        g.fill(0, y - 4, w, h - 8, 0xE0101010);
        for (var line : lines) {
            g.drawCenteredString(font, line, w / 2, y, waiting ? 0xFFFFFFFF : 0xFFFFCB62);
            y += font.lineHeight;
        }
        g.pose().popPose();
    }

    /** 唤醒淡出的黑罩：纯黑、无深度测试，phase A 罩演示、phase B 罩编辑器。
     *  The wake fade's black overlay: pure black, no depth test; phase A covers the
     *  showcase, phase B covers the editor. */
    static void drawWakeOverlay(GuiGraphics g, int width, int height, GraphIdleSession.WakeFade wake) {
        if (wake == null) return;
        int alpha = (int) Math.round(wake.alpha() * 255);
        if (alpha > 0) g.fill(RenderType.guiOverlay(), 0, 0, width, height, alpha << 24);
    }

    /** 性能测试运行期间的哨兵鼠标坐标：屏幕外，任何悬停命中都不成立。
     *  Sentinel mouse coords while a perf test runs: off-screen, so every hover hit fails. */
    private static final int PERF_SENTINEL_MOUSE = -10000;

    /**
     * 节点画布渲染钩子。默认委托给 {@link GraphEditor#renderBg}；
     * 子类可覆盖以叠加自定义绘制（如 RadarScreen 的工具栏、MonitorScreen 的显示模式画布）。
     * Canvas rendering hook. Defaults to {@link GraphEditor#renderBg};
     * subclasses may override to layer custom drawing on top (radar toolbar, monitor display mode).
     */
    protected void renderGraphCanvas(GuiGraphics g, int mx, int my, float pt) {
        editor.renderBg(g, mx, my);
    }

    /**
     * 剔除世界生效时的背板接管：不透明主题底替代 vanilla 的「世界模糊后处理 + in-world
     * 菜单渐变」——renderLevel 已被 mixin 整段取消（GameRendererMixin），模糊再处理陈旧帧
     * 只是纯开销且残影可见，这里一并跳过。主题色强制不透明（透明底是「看世界」的口径，
     * 与剔除世界互斥）。
     * The backdrop takeover while world-culling is active: an opaque theme base replaces the
     * vanilla "blurred world + in-world menu gradient" — renderLevel is already cancelled by
     * the mixin (GameRendererMixin), so re-processing the stale frame is pure cost with a
     * visible ghost; the blur is skipped here too. The theme colour is forced opaque (the
     * transparent backdrop is the "watch the world" stance and is mutually exclusive with
     * world culling).
     */
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        if (EditorPerfSettings.cullWorldActive()) {
            g.fill(0, 0, this.width, this.height, NodeRenderer.PBG() | 0xFF000000);
            return;
        }
        super.renderBackground(g, mx, my, pt);
    }

    // ── PERF-7 渲染采样叠加层（docs/graph-editor-render-performance-plan.md §3.2）──
    //    只读测量 + 自绘 HUD：不改渲染路径、不在此做优化决策。F9 保留为 HUD 开关；
    //    场景生成 / 完整协议测试已迁到侧栏「性能监视器」面板的性能测试区块（PerfBenchDriver
    //    + PerfBenchmark），旧的 F10 循环档位退役。
    // ── PERF-7 render sampling overlay (plan doc §3.2) ──
    //    Read-only measurement + self-drawn HUD: the render path is untouched and no
    //    optimization decision is made here. F9 stays as the HUD toggle; scene generation
    //    and the full protocol run moved to the sidebar monitor panel's performance-test
    //    block (PerfBenchDriver + PerfBenchmark) — the old F10 size cycler is retired.
    /** F9 调试开关 / F9 debug toggle. */
    private static boolean perfStatsOn = false;
    /** F9 采样叠加层是否开启（性能测试的日志取证面；测试期间它照旧逐帧绘制、成本计入
     *  帧样本，所以必须记录）。 / Whether the F9 sampling HUD is on (perf-test log evidence;
     *  it keeps drawing during a test and its cost lands in the frame samples). */
    static boolean perfHudOn() { return perfStatsOn; }
    private long perfLastFrameNs;
    private final long[] perfFrameNs = new long[240];
    private int perfFrameIdx;

    /** 叠加层：FPS / 帧时间 avg·p95·max（240 帧环）/ canvas 耗时 / 节点·连线数 / 缩放。
     *  落点 24：让开左上角三键簇（2–20）。
     *  Overlay: FPS / frame avg·p95·max (240-frame ring) / canvas cost / node·wire counts /
     *  zoom. Placed at 24: clears the corner button cluster (2–20). */
    private void drawPerfStats(GuiGraphics g, long canvasNs) {
        int n = Math.min(perfFrameIdx, perfFrameNs.length);
        if (n == 0) return;
        long[] s = new long[n];
        long sum = 0, max = 0;
        for (int i = 0; i < n; i++) {
            long v = perfFrameNs[i];
            s[i] = v; sum += v; if (v > max) max = v;
        }
        java.util.Arrays.sort(s);
        // 就近秩法 p95（环形数组乱序无碍——统计量与顺序无关）。/ Nearest-rank p95 (ring
        // order is irrelevant — the statistic is order-independent).
        long p95 = s[(int) Math.min(n - 1, (long) Math.ceil(n * 0.95) - 1)];
        double avgMs = sum / (double) n / 1e6;
        var font = Minecraft.getInstance().font;
        var graph = editor.getGraph();
        String l1 = String.format(java.util.Locale.ROOT,
            "[CSC Perf] FPS %.1f | frame avg %.2f p95 %.2f max %.2f ms",
            avgMs > 0 ? 1000.0 / avgMs : 0.0, avgMs, p95 / 1e6, max / 1e6);
        String l2 = String.format(java.util.Locale.ROOT,
            "canvas %.2f ms | nodes %d | wires %d | zoom %.2f",
            canvasNs / 1e6, graph.nodes.size(), graph.connections.size(), editor.zoom);
        int bw = Math.max(font.width(l1), font.width(l2)) + 8;
        int by = 24;
        g.fill(0, by, bw, by + 22, 0x90000000);
        g.drawString(font, l1, 4, by + 3, 0xFFFFFF00, false);
        g.drawString(font, l2, 4, by + 13, 0xFFFFFF00, false);
    }

    // ── 输入事件委托（所有子类共享）/ input delegation shared by all subclasses ──
    // 性能测试运行中锁住全部输入（鼠标 / 键盘 / 滚轮 / 字符）：测量期间的用户输入会
    // 改动图或相机、污染样本。Esc 是唯一例外——它只取消测试，绝不关屏。
    // While a perf test runs every input is locked (mouse / keyboard / wheel / chars):
    // user input would mutate the graph or the camera and poison the samples. Esc is the
    // one exception — it cancels the test and never closes the screen.
    // ── 测试锁与唤醒都先于 handle*：宿主只覆盖 handle*，输入不越过这两道守卫。
    // ── Test lock and wake first: hosts override handle*; their input never runs ahead of
    //    either guard.
    /** 操作期间可禁用待机及其快捷键。 / Let modal gestures suppress idle mode and its shortcuts. */
    protected boolean allowsIdleMode() { return getPresenceMode() == 0; }

    /** 演示盖住画布时跳过草稿采集。 / Omit drafts while the showcase covers the canvas. */
    protected final boolean captureIdle(CompoundTag state, long now) {
        return ArPanelIdleView.capture(idle, state, now);
    }

    @Override public final boolean mouseClicked(double mx, double my, int btn) {
        interacted = true;
        // 按下走 tutorialPress（锚定折算起点），滚轮仍走 tutorialPointer——滚轮不得重新锚定。
        // Presses go through tutorialPress (which anchors the fold); the wheel keeps
        // tutorialPointer — scrolling must never re-anchor.
        double[] pointer = tutorial.active() ? tutorialPress(mx, my) : new double[] {mx, my};
        if (tutorial.click(pointer[0], pointer[1], btn, width, height)) return true;
        // 运镜录制期间**所有点击都吞掉**（含侧栏隐藏后那块区域）：唯一取消入口是 Esc，
        // 避免观众/录制者点窗口聚焦时误触而被提前结束。
        // During the cinematic run every click is swallowed (including the hidden sidebar):
        // Esc is the only cancel action, so clicking to focus the window cannot end the run.
        if (closeWait.waiting() || editor.perfBench.isRunning()) return true;
        // 切换绑定在模组自有键位表（EditorKeys.IDLE_TOGGLE），不占原版键位。
        // The toggle binds in the mod's own key table (EditorKeys.IDLE_TOGGLE), not vanilla's.
        boolean toggle = !isPixelEditorOpen() && allowsIdleMode() && EditorKeys.matchesIdleToggleClick(btn);
        return idle.mousePressed(btn, System.nanoTime(), toggle) || handleMouseClicked(mx, my, btn);
    }
    @Override public final boolean mouseReleased(double mx, double my, int btn) {
        if (tutorial.active()) {
            // 松手点走折算（出界 = 最后转发点，安全松手）；哨兵只留给「从未上过画布」。
            // The release folds too (off-canvas = the last forwarded point — a safe release);
            // the sentinel only covers the established "never pressed on canvas" case.
            double[] point = tutorialReleasePoint(mx, my);
            tutorial.release(point[0], point[1], btn);
            return true;
        }
        if (tutorial.release(mx, my, btn)) return true;
        // 启动测试的按键已被待机时钟记为按下。即使编辑器锁定也要清除这条记录。
        // The idle clock saw the click that started the run. Clear its hold even while input is locked.
        boolean consumed = idle.mouseReleased(btn, System.nanoTime());
        return closeWait.waiting() || editor.perfBench.isRunning() || consumed || handleMouseReleased(mx, my, btn);
    }
    @Override public final void mouseMoved(double mx, double my) {
        if (tutorial.active()) return;
        if (closeWait.waiting() || editor.perfBench.isRunning()) return; // 运行中不更新悬停 / no hover tracking while running
        if (!idle.mouseMoved(System.nanoTime())) handleMouseMoved(mx, my);
    }
    @Override public final boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (tutorial.active()) {
            // 教程拖拽折算成画布局部坐标（位置 + 增量，见 tutorialDrag）：出界冻结不转发，
            // 重入零增量重锚（不跳变），哨兵绝不进编辑坐标。
            // Tutorial drags fold into canvas-local coordinates (position and delta, see
            // tutorialDrag): off-canvas freezes without forwarding, re-entry re-anchors with
            // zero delta (no jump), and the sentinel never becomes an edit coordinate.
            double[] folded = tutorialDrag(mx, my, dx, dy);
            if (folded != null) tutorial.drag(folded[0], folded[1], btn, folded[2], folded[3]);
            return true;
        }
        // 教程已关但按钮还登记在册：迟到的拖动继续被吞，不还给编辑器。
        // The tutorial closed mid-gesture: a late drag stays consumed and never reaches the editor.
        if (tutorial.drag(mx, my, btn, dx, dy)) return true;
        if (closeWait.waiting() || editor.perfBench.isRunning()) return true;
        return idle.mouseDragged(btn, System.nanoTime()) || handleMouseDragged(mx, my, btn, dx, dy);
    }
    @Override public final boolean mouseScrolled(double mx, double my, double sx, double sy) {
        interacted = true;
        double[] pointer = tutorial.active() ? tutorialPointer(mx, my) : new double[] {mx, my};
        if (tutorial.scroll(pointer[0], pointer[1], sy)) return true;
        if (closeWait.waiting() || editor.perfBench.isRunning()) return true;
        return idle.activity(System.nanoTime()) || handleMouseScrolled(mx, my, sx, sy);
    }
    @Override public final boolean keyPressed(int key, int sc, int mod) {
        interacted = true;
        if (key == 256) {
            // 一次按下只退一层，也不能越过关屏超时确认。 / One press backs out one level, never past a discard prompt.
            if (escapeDown) return true;
            escapeDown = true;
        }
        if (tutorial.key(key, mod)) return true;
        if (closeWait.waiting()) return true;
        // 性能测试运行中吞掉全部键盘：Esc（256）只取消测试，不关屏；F9 在测试期间也失效。
        // While a perf test runs every key is swallowed: Esc (256) only cancels the test and
        // never closes the screen; F9 is inert for the duration too.
        if (editor.perfBench.isRunning()) {
            if (key == 256) editor.perfBench.cancel(); // GLFW_KEY_ESCAPE
            return true;
        }
        boolean toggle = key != 256 && !isPixelEditorOpen() && allowsIdleMode() && EditorKeys.matchesIdleToggle(key, editorMods());
        return idle.keyPressed(key, System.nanoTime(), toggle) || handleKeyPressed(key, sc, mod);
    }
    @Override public final boolean keyReleased(int key, int sc, int mod) {
        if (key == 256) escapeDown = false;
        if (tutorial.keyUp(key)) return true;
        if (closeWait.waiting() || editor.perfBench.isRunning()) return true; // 与 keyPressed 同一把输入锁 / same input lock
        return idle.keyReleased(key, System.nanoTime()) || handleKeyReleased(key, sc, mod);
    }
    @Override public final boolean charTyped(char ch, int mod) {
        if (tutorial.typed(ch)) return true;
        if (closeWait.waiting() || editor.perfBench.isRunning()) return true;
        return idle.charTyped(System.nanoTime()) || handleCharTyped(ch, mod);
    }

    /** GLFW 修饰位（Shift=1/Ctrl=2/Alt=4）折算 EditorKeys 掩码（Ctrl=1/Shift=2/Alt=4），
     *  与 GraphKeyRouter 的 Screen.has*Down 折算同语义。 / Folds GLFW modifier bits into
     *  the EditorKeys mask, the same folding as GraphKeyRouter's Screen.has*Down. */
    private static int editorMods() {
        return (Screen.hasControlDown() ? EditorKeys.MOD_CTRL : 0)
             | (Screen.hasShiftDown() ? EditorKeys.MOD_SHIFT : 0)
             | (Screen.hasAltDown() ? EditorKeys.MOD_ALT : 0);
    }

    // ── 编辑器默认输入处理 / Default editor input handlers ──

    protected boolean handleMouseClicked(double mx, double my, int btn) { return editor.mouseClicked(mx, my, btn) || super.mouseClicked(mx, my, btn); }
    protected boolean handleMouseReleased(double mx, double my, int btn) { editor.mouseReleased(mx, my, btn); return super.mouseReleased(mx, my, btn); }
    protected void handleMouseMoved(double mx, double my) { editor.mouseMoved(mx, my); }
    protected boolean handleMouseDragged(double mx, double my, int btn, double dx, double dy) { return editor.mouseDragged(mx, my, btn, dx, dy) || super.mouseDragged(mx, my, btn, dx, dy); }
    protected boolean handleMouseScrolled(double mx, double my, double sx, double sy) { return editor.mouseScrolled(mx, my, sx, sy); }
    protected boolean handleKeyPressed(int key, int sc, int mod) {
        // PERF-7 调试键拦在 editor.keyPressed 之前（方案 §3.2：编辑器守卫链先吞键，调试键
        // 不进 EditorKeys 序列引擎）。终端输入行聚焦时也照旧——F9 不是可输入字符。
        // PERF-7 debug keys intercepted BEFORE editor.keyPressed (plan §3.2: the editor guard
        // chain consumes keys first; debug keys must not enter the EditorKeys sequence
        // engine). They keep working while the terminal input row has focus — F9 is not a
        // typable character.
        if (key == 298) { perfStatsOn = !perfStatsOn; return true; }   // GLFW_KEY_F9
        if (editor.keyPressed(key, sc, mod)) return true;
        if (key == 256) { onClose(); return true; } // ESC
        if (key >= 32 && key <= 96) return true;     // 可打印字符交给 charTyped / printable keys go to charTyped
        return super.keyPressed(key, sc, mod);
    }
    protected boolean handleKeyReleased(int key, int sc, int mod) { return editor.keyReleased(key, sc, mod) || super.keyReleased(key, sc, mod); }
    protected boolean handleCharTyped(char ch, int mod) { return editor.charTyped(ch, mod) || super.charTyped(ch, mod); }

    /** 性能测试是否运行中：编辑器内的测试状态是包内可见的，这是给**子类屏**与**外层包装屏**
     *  的窄面（子类输入锁 / 包装屏 resize 用），避免为跨包访问把运行器成员整体公开。
     *  Whether a perf test is running: the editor-side test state is package-private, so this is
     *  the narrow face for <b>subclass screens</b> and <b>wrapper screens</b> (subclass input
     *  locks / wrapper resize), instead of widening the runner members for cross-package access. */
    protected boolean isPerfTestRunning() { return editor.perfBench.isRunning(); }

    /** 作废进行中的性能测试（外层包装屏窗口 resize 用；取消 = 恢复用户图 / 相机 / 缩放）。
     *  Cancels a running perf test (used by wrapper screens on a window resize; cancel restores
     *  the user graph / camera / zoom). */
    public void cancelPerfTestIfRunning() {
        if (editor.perfBench.isRunning()) editor.perfBench.cancel();
    }

    /** 屏幕被移出显示栈（外部 setScreen / 断开 / 世界切换，不经过 {@link #onClose()}）：
     *  先把进行中的性能测试作废（恢复用户图 / 相机 / 缩放），再走父类。临时图挂在被丢弃的
     *  编辑器上本无持久化路径，但显式收敛比依赖「没人会存它」更稳。
     *  The screen is being removed from the display stack (external setScreen / disconnect /
     *  world switch — this path does not go through {@link #onClose()}): invalidate a running
     *  perf test first (restoring the user graph / camera / zoom), then defer to the parent.
     *  A dangling temporary graph on a discarded editor has no persistence path, but an
     *  explicit convergence beats relying on "nobody will save it". */
    @Override
    public void removed() {
        tutorial.reset();
        escapeDown = false;
        closeWait.reset();
        cancelPerfTestIfRunning();
        super.removed();
    }

    /** 窗口尺寸变化会换掉整套测量几何 —— 运行中一律作废本轮。取消（= 恢复用户图 / 相机 /
     *  缩放）必须放在 {@code super.resize} **之前**：后者内部重跑 {@code init()}，子类 init
     *  不能在临时图 / 测试相机状态下建控件。
     *  A window resize swaps the whole measurement geometry — invalidate a running round.
     *  The cancel (= restore the user graph / camera / zoom) must run <b>before</b>
     *  {@code super.resize}: that call re-runs {@code init()}, and subclass init code must not
     *  build widgets against the temporary graph / test camera. */
    @Override
    public void resize(Minecraft mc, int w, int h) {
        cancelPerfTestIfRunning();
        super.resize(mc, w, h);
    }

    // ── GraphEditor.Host 多人协作 / multiplayer collaboration ──

    @Override public BlockPos getBlockPos() { return blockPos; }
    @Override public EditStateView editState() { return getBE(); }

    /** 宿主方块注册名（侧栏第三方设置页按它匹配；客户端未上屏时 null）。
     *  The host block's registry name (sidebar third-party settings pages match on it; null
     *  before the client screen attaches).
     *  @return {@code "modid:block"} 或 null / "modid:block" or null */
    @Override public String blockId() {
        if (minecraft == null || minecraft.level == null) return null;
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK
            .getKey(minecraft.level.getBlockState(blockPos).getBlock()).toString();
    }
    @Override public java.util.Map<Integer, Boolean> peekSubStateFlipflops(int encapNodeId) {
        // 反向包边解环 2026-10-31：编辑器经 Host 查询取子图触发器徽标状态，本类答自
        // getBE() 窄视图（blocks.GraphBlockEntity 实现同名方法）。 / Reverse package-edge
        // cycle break: the editor queries the host; we answer via the getBE() narrow view.
        var be = getBE();
        return be != null ? be.peekSubStateFlipflops(encapNodeId) : null;
    }
    @Override public UUID getPlayerUUID() {
        return Minecraft.getInstance().player != null
            ? Minecraft.getInstance().player.getUUID() : UUID.randomUUID();
    }
    @Override public GraphEditor getEditor() { return editor; }
    @Override public String getPlayerName() {
        return Minecraft.getInstance().player != null
            ? Minecraft.getInstance().player.getName().getString() : "";
    }
    @Override public Screen asScreen() { return this; }
    /** 图编辑 op 出口的硬守卫：性能测试期间**不允许**任何图 op 离开客户端，但也不能直接丢
     *  ——开测前 {@code <1 RTT} 内刚 ADD_NODE / 复制的用户编辑，其 ACK 补发（deferred ops）可能正好
     *  在测试中到达，丢弃会让服务端节点停在默认值。这里把它们交给运行器暂存，restore 后
     *  （临时图已摘、用户图已回）经统一出口重放；服务端权威在测试期间零污染。
     *  Hard guard on the graph-op outlet: <b>no graph op may leave the client</b> during a
     *  perf test, but they must not be dropped either — an ACK flush for user edits made {@code <1 RTT}
     *  before starting can arrive mid-test, and dropping it would leave the server node at its
     *  defaults. The runner queues them and replays them through the unified outlet after
     *  restore (temporary graph detached, user graph back); the server authority stays
     *  untouched during the test. */
    @Override public void sendOp(GraphOp op) {
        if (editor.perfBench.isRunning()) {
            editor.perfBench.refuseOp(op);
            LOGGER.warn("[PerfBench] queued a graph op until the performance test ends (type={})",
                op == null ? "null" : op.type());
            return;
        }
        var be = getBE();
        if (be != null) be.setPendingLocalOps(be.getPendingLocalOps() + 1);     // 本地编辑 op 计数（回弹保护）/ count local edit op
        PacketDistributor.sendToServer(new GraphEditOpPacket(editor.corrections.track(op)));
    }
    @Override public void onRemoteOp(GraphOp op) { editor.onRemoteOp(op); }

    /** 旧会话的 REJECT（含有值与无值）必须先于任何界面副作用丢弃；非 REJECT 一律放行。
     *  A REJECT from an earlier session, valued or not, is dropped before any UI side effect; other ops always pass. */
    protected final boolean isEarlierSessionReceipt(GraphOp op) {
        return op.type() == OpType.REJECT && editor.corrections.fromEarlierSession(op);
    }

    /**
     * 保存/编译：只向服务端发**保存请求**，由服务端在自己的权威图上落盘（环检测 +
     * 全量同步；时序状态完全持久——旧「编译复位触发器」语义已随 1.3.0 退役）。
     * 不再上传客户端整图快照 —— 那会在客户端副本过期时把服务端回退（issue #17）。
     * Save/compile: send a save <b>request</b> only; the server persists on its own
     * authoritative graph (cycle check + full sync; sequential state is fully persistent —
     * the old "compile resets flip-flops" semantics retired in 1.3.0). No client
     * full-graph upload — that rolled the server back whenever the client copy was
     * stale (issue #17).
     */
    @Override
    public void saveGraph() {
        var be = getBE();
        if (be == null) return;
        PacketDistributor.sendToServer(new GraphSaveRequestPacket(be.getBlockPos()));
        editor.saveFeedbackUntil = System.currentTimeMillis() + 1500;
    }

    // ── 子类覆盖点 / subclass hooks ──

    /**
     * BE 失效检查（方块被破坏 / 卸载时为 false），供 {@link #tick()} 自动关界面。
     * Validity check used by {@link #tick()} to auto-close; false once the block is gone.
     */
    protected abstract boolean isBlockEntityValid();

    /**
     * 返回当前客户端 BlockEntity 的编辑窄视图，供 sendOp / onClose 访问 pendingLocalOps 守卫。
     * 子类返回各自具体类型（协变返回即可；宿主 BE 均实现 {@link EditStateView}）。托管线
     * 为 {@code blocks.GraphBlockEntity}（含组合式 Kinetic 系方块实体 ProgrammableTransmission /
     * CncGearbox 等），经窄视图消费（反向包边解环 2026-10-31，E2 EditAckSink 手法）。
     * Current client-side BlockEntity edit view for the pendingLocalOps guard; subclasses
     * return their concrete type (covariant — every host BE implements {@link EditStateView}).
     * The hosting line is {@code blocks.GraphBlockEntity} (composition-based kinetic BEs
     * included), consumed through the narrow view (reverse package-edge cycle break,
     * 2026-10-31, the E2 EditAckSink playbook).
     */
    protected abstract EditStateView getBE();

    /**
     * 关界面前钩子：子类可在此把 EditBox 输入写回 BE（如 RadarScreen 的 applyInputs + hideInputs）。
     * 默认空实现。 / Pre-close hook; default no-op.
     */
    protected void preClose() {}

    /** 教程输入的坐标折算：默认恒等。AR 把窗口 GUI 坐标投影到面板内容画布（出界给 OFF_PANEL 哨兵，
     *  教程内不产生命中）。 / Tutorial input coordinate folding: identity by default. AR projects
     *  window-GUI coords onto the panel content canvas (an OFF_PANEL sentinel off-panel — no
     *  tutorial hit there). */
    protected double[] tutorialPointer(double mx, double my) { return new double[] {mx, my}; }

    /** 教程按下折算 [x, y]：画布内按下在此锚定拖拽折算并更新悬停；屏外按下作废旧锚点（上一手势
     *  的残点不得泄漏）。滚轮不走此钩子（不得重新锚定）。默认恒等。 / Tutorial press folding
     *  [x, y]: an on-canvas press anchors the drag fold and updates hover here; an off-canvas
     *  press voids the old anchor (the previous gesture's stale point must not leak). The wheel
     *  never comes through here (it must not re-anchor). Identity by default. */
    protected double[] tutorialPress(double mx, double my) { return new double[] {mx, my}; }

    /** 教程拖拽折算 [x, y, dx, dy]：位置与增量都归画布局部坐标（增量 = 相邻投影差）；null =
     *  出界冻结（本次不转发）。普通编辑器恒等——窗口坐标即画布坐标。 / Tutorial drag folding
     *  [x, y, dx, dy] in canvas-local coordinates (delta = difference of consecutive
     *  projections); null = frozen off-canvas (nothing forwarded). Identity for the normal
     *  editor, whose window coordinates already are canvas coordinates. */
    protected double[] tutorialDrag(double mx, double my, double dx, double dy) {
        return new double[] {mx, my, dx, dy};
    }

    /** 教程松手点折算 [x, y]：出界用最后转发点（安全松手），哨兵只留给从未上过画布。
     *  Tutorial release folding [x, y]: off-canvas finishes at the last forwarded point (a safe
     *  release); the sentinel only covers a pointer that never reached the canvas. */
    protected double[] tutorialReleasePoint(double mx, double my) {
        return new double[] {mx, my};
    }

    /** 旁观快照里的教程详情；未开教程时 null。 / Tutorial details for the spectator snapshot; null when idle. */
    protected final CompoundTag captureTutorialState() { return ArTutorialPresentation.capture(tutorial); }

    /** 教程手势进行中（有按下的按钮被捕获）：AR 折算层用它锁住悬停。 / Whether a tutorial gesture
     *  holds a captured button — the AR folding layer latches hover while true. */
    protected final boolean tutorialPressing() { return tutorial.pressing(); }
}
