package io.github.y15173334444.create_schematic_compute.client;

import com.mojang.math.Axis;
import io.github.y15173334444.create_schematic_compute.client.PortableTerminalScreen.DeviceEntry;
import io.github.y15173334444.create_schematic_compute.client.PortableTerminalScreen.DeviceKey;
import io.github.y15173334444.create_schematic_compute.client.editor.NodeRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 便携终端的 2D 平面视图：相机与交互状态（缩放 / 平移 / 朝向 / 悬停 / 选中）、分层渲染、
 * 鼠标与键盘输入。几何全部取自 {@link TerminalPlane}——渲染与命中共用同一份投影。
 * 状态随屏幕实例存活：从设备编辑器返回（{@code init()} 重建控件）后视图原样接续。
 * 规格见 docs/portable-terminal-plane-plan.md。
 *
 * <p>The portable terminal's 2D plane view: camera and interaction state (zoom / pan / heading /
 * hover / selection), layered rendering, mouse and keyboard input. All geometry comes from
 * {@link TerminalPlane} — rendering and hit-testing share one projection. The state lives as long
 * as the screen instance, so the view resumes untouched after returning from a device editor
 * ({@code init()} rebuilds the widgets). Spec: docs/portable-terminal-plane-plan.md.
 */
final class TerminalPlaneView {

    /** 视图读取的宿主数据面与回调。 / The host data and callbacks the view reads. */
    interface Host {
        /** 设备列表（本地 + Sable 合并，距离升序）。
         *  Devices (local + Sable merged, distance ascending). */
        List<DeviceEntry> devices();
        /** 关键词非空时的命中子集（与 devices 同序）；无关键词为 null。
         *  The matching subset while a query is active (same order as devices); null otherwise. */
        List<DeviceEntry> matches();
        /** 设备列表每重扫一次加一。 / Bumps once per rescan. */
        int devicesVersion();
        /** 关键词每变化一次加一。 / Bumps once per query change. */
        int queryVersion();
        BlockPos playerPos();
        double playerYaw();
        int scanRange();
        Font font();
        /** 打开设备（详情卡「编辑」钮 / 双击 / 回车）。 / Opens a device (card Edit / double-click / Enter). */
        void open(DeviceEntry dev);
        /** AR 弹出该设备的图编辑器（详情卡「AR」钮）。 / AR pop-up of this device's graph editor
         *  (the card's AR button). */
        default void openAr(DeviceEntry dev) {}
    }

    private static final String K = "gui.create_schematic_compute.terminal.";
    private static final String TYPE_KEY_PREFIX = K + "type.";

    /** 扫描区离视口边缘的留白（px）。 / Margin between the scan square and the viewport edge (px). */
    private static final int FIT_MARGIN = 8;
    /** 平面下方保留的高度：详情条 + 图例。 / Height kept under the plane: detail card + legend. */
    private static final int BOTTOM_H = 40;
    private static final int CARD_H = 24, LEGEND_H = 12;
    /** 标题栏兼作输入行时的宽度分配：标题上限与下限、搜索框下限、范围输入框宽。
     *  Width budget of the title bar doubling as the input row: title cap and floor, search floor,
     *  range box. */
    private static final int TITLE_MAX_W = 160, TITLE_MIN_W = 48, SEARCH_MIN_W = 80, RANGE_INPUT_W = 44;
    /** 方块标记半宽（7 px）。 / Half size of the square marker (7 px). */
    private static final int MARKER_HALF = 3;
    /** 菱形标记半宽（9 px）。 / Half size of the diamond marker (9 px). */
    private static final int DIAMOND_HALF = 4;
    /** 高差超过它就算「远处」，标记变暗并带角标（格）。 / Height gap that dims a marker (blocks). */
    private static final int FAR_HEIGHT = 8;
    private static final int DOUBLE_CLICK_MS = 250;
    private static final double DRAG_THRESHOLD = 3;
    /** 滚轮每格的缩放倍率。 / Zoom factor per wheel notch. */
    private static final double WHEEL_STEP = 1.2;
    private static final int MAX_LABEL_W = 180, LABEL_PAD_X = 2, LABEL_H = 10, LABEL_GAP = 2;
    private static final int EDIT_W = 44, EDIT_H = 18;
    /** 「AR」钮宽（高同编辑钮）/ the AR button width (height matches Edit). */
    private static final int AR_W = 28;

    /** Sable 紫描边：内容色，固定不随主题（延续旧列表的紫色 [Sable] 标记）。
     *  The Sable purple ring: a content colour, fixed regardless of theme (carries over the old
     *  list's purple [Sable] tag). */
    static final int SABLE_RING = 0xFFB983F0;
    /** 设备类型的路由键（与 {@code PortableTerminalScreen.ROUTE_KEYS} 同字面）。
     *  Route keys of the device types (same literals as {@code PortableTerminalScreen.ROUTE_KEYS}). */
    static final String[] TYPE_KEYS = {
        "Monitor", "Radar", "Blueprint", "Program", "Transmission",
        "CncGearbox", "ControlSeat", "Sensor", "SpeedProxy", "KineticGauge" };
    /** 类型色：内容色，固定不随主题；下标与 {@link #TYPE_KEYS} 对齐，末位为「其它」。
     *  Type colours: content colours, fixed regardless of theme; indexed like {@link #TYPE_KEYS},
     *  the last slot being "Other". */
    static final int[] TYPE_COLORS = {
        0xFF4DB6E8, 0xFFFFD24A, 0xFF7C6BF0, 0xFFFF8A3D, 0xFFE05A7A,
        0xFFB9F27C, 0xFFF06EE0, 0xFF5FE07A, 0xFF4EF0D0, 0xFFFF5A5A, 0xFFC8C8C8 };

    private static final String[] RECENTER_ICON = {
        "....#....",
        "....#....",
        "..#####..",
        "..#...#..",
        "###.#.###",
        "..#...#..",
        "..#####..",
        "....#....",
        "....#...." };
    /** 四向的世界方向（X, Z）与文案键。 / The cardinal world directions (X, Z) and their text keys. */
    private static final double[][] CARDINALS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    private static final String[] CARDINAL_KEYS = {"dir.north", "dir.east", "dir.south", "dir.west"};

    // ── 布局 / layout ──

    record Rect(int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
        double cx() { return x + w / 2.0; }
        double cy() { return y + h / 2.0; }
    }

    /**
     * 面板布局：标题栏兼作输入行（标题 · 范围 · 搜索 · 朝向钮 · 回中钮，关闭钮在其右），其下是
     * 平面与详情条。标题让位保搜索框不小于下限；朝向钮宽取两种文案的较宽者，切换时搜索框不跳。
     * 输入行并进标题栏、底部条压薄，都是为了让平面拿到尽可能多的高度——适配缩放跟着高度走，
     * 平面越高，扫描区在屏上越大（2026-12-19 实机反馈「操作窗口占比小」）。渲染与点击共用。
     * <br>Panel layout: the title bar doubles as the input row (title · range · search · heading
     * button · recenter button, the close button to their right), then the plane and the detail
     * card. The title yields so the search box keeps its floor; the heading button is as wide as the
     * longer of its two labels, so the search box does not jump when it toggles. Folding the inputs
     * into the title bar and slimming the bottom strip both hand height to the plane — the fit zoom
     * follows the height, so a taller plane means a larger scan square on screen (live feedback
     * 2026-12-19: the operating area was too small). Shared by rendering and clicks.
     *
     * @param titleW        width the title text may use, 0 = dropped / 标题可用宽度，0 = 不显示
     * @param rangeX        left of the range label / 范围标签左缘
     * @param rangeInputX   left of the range input box / 范围输入框左缘
     * @param searchX       left of the search box / 搜索框左缘
     * @param searchW       width of the search box / 搜索框宽
     * @param headingLabelW width of the heading button's label ({@link #headingLabelW}) /
     *                    朝向钮文案宽
     * @param rangeLabelW   width of the range label / 范围标签宽
     */
    record Layout(int titleW, int rangeX, int rangeInputX, int searchX, int searchW,
                  Rect headingBtn, Rect recenterBtn, Rect plane, Rect card) {}

    static Layout layout(int cx, int cy, int cw, int ch, int headingLabelW, int rangeLabelW) {
        int barY = cy + 5;
        // 回中钮贴着关闭钮（关闭钮占 [cw-18, cw-2]）左侧 / the recenter button hugs the close button
        Rect recenter = new Rect(cx + cw - 40, barY, 16, 14);
        int headW = headingLabelW + 10;
        Rect heading = new Rect(recenter.x - 6 - headW, barY, headW, 14);
        int searchRight = heading.x - 6;
        int rangeW = rangeLabelW + 4 + RANGE_INPUT_W;
        // 标题让位到不足下限就整个不显示，不留几个字的残标题
        // A title squeezed under its floor is dropped whole rather than left as a stub
        int spare = Math.min(TITLE_MAX_W, searchRight - SEARCH_MIN_W - 8 - rangeW - 8 - (cx + 6));
        int titleW = spare < TITLE_MIN_W ? 0 : spare;
        int rangeX = cx + 6 + titleW + (titleW > 0 ? 8 : 0);
        int searchX = rangeX + rangeW + 8;
        Rect plane = new Rect(cx + 4, cy + 24, cw - 8, Math.max(40, ch - 24 - 4 - BOTTOM_H));
        Rect card = new Rect(cx + 4, plane.y + plane.h + 2, cw - 8, CARD_H);
        // 极窄面板上标题已让位、搜索框也保不住下限：剩多少给多少，绝不压到朝向钮
        // On a very narrow panel the title has already yielded and the floor cannot be kept:
        // the box takes what is left and never runs under the heading button
        return new Layout(titleW, rangeX, rangeX + rangeLabelW + 4, searchX,
            Math.max(0, searchRight - searchX), heading, recenter, plane, card);
    }

    /** 朝向钮文案取两种朝向里较宽的一个，切换时按钮不跳宽。 / The heading button is sized by the
     *  longer of its two labels, so it keeps its width when toggled. */
    static int headingLabelW(Font font) {
        return Math.max(font.width(I18n.get(K + "heading_north")), font.width(I18n.get(K + "heading_view")));
    }

    /** 类型路由键 → 图例文案键（驼峰转下划线小写）。 / Type route key → legend text key (camel → snake). */
    static String typeLangKey(String typeKey) {
        StringBuilder sb = new StringBuilder(TYPE_KEY_PREFIX);
        for (char ch : typeKey.toCharArray()) {
            if (Character.isUpperCase(ch)) {
                if (sb.length() > TYPE_KEY_PREFIX.length()) sb.append('_');
                sb.append(Character.toLowerCase(ch));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static String t(String key, Object... args) {
        return I18n.get(K + key, args);
    }

    // ── 状态 / state ──

    /** 朝向选择跨屏幕开关记住（与 savedScanRange 同款，只在本次游戏内）。 / The heading choice
     *  survives screen open/close cycles within the session (like savedScanRange). */
    private static boolean savedHeadingUp = false;

    private boolean headingUp = savedHeadingUp;
    /** 缩放（px/格）；NaN = 尚未初始化，首次同步时取适配缩放。 / Zoom (px per block); NaN = not yet
     *  initialised, the first sync takes the fit zoom. */
    private double zoom = Double.NaN;
    /** 视图中心相对玩家的偏移（格）。 / View-centre offset from the player (blocks). */
    private double camX, camZ;
    /** 选中的设备键；重扫后靠它重新对上。 / The selected device key; re-resolved after rescans. */
    private DeviceKey selected;
    private int hoverIdx = -1;

    private boolean pressOnEmpty, dragging;
    private double pressX, pressY, pressCamX, pressCamZ;
    private long lastClickTime;
    private int lastClickIdx = -1;

    /** 上一帧的布局、平面与相机，输入事件在两帧之间到达时沿用。 / Last frame's layout, plane and
     *  camera, reused by input arriving between frames. */
    private Layout lastLayout;
    private Rect plane, editBtn, arBtn;
    private double phi, c, s, minZoom;
    private int count;
    private boolean anyVisible;
    private double[] mxs = new double[0], mys = new double[0];
    private boolean[] visible = new boolean[0], isMatch = new boolean[0];
    /** 本帧末尾要画的按钮提示。 / The button tip to draw at the end of the frame. */
    private String tipText;
    private int tipX, tipY;

    /** 按版本缓存的逐设备派生量，只在设备列表、关键词或平面宽度变化时重算。 / Per-device derived
     *  data, rebuilt only when the device list, the query or the plane width changes. */
    private int cachedDevicesVersion = Integer.MIN_VALUE, cachedQueryVersion = Integer.MIN_VALUE, cachedPlaneW = -1;
    private String[] labelText = new String[0];
    private int[] labelW = new int[0], typeIdx = new int[0];

    // ── 相机 / camera ──

    /** 按当前朝向与视口校准缩放下限并钳制平移。 / Re-derives the zoom floor for the current heading
     *  and viewport, then bounds the pan. */
    private void syncCamera(Host h) {
        if (plane == null) return;
        phi = headingUp ? TerminalPlane.headingPhi(h.playerYaw()) : TerminalPlane.NORTH_PHI;
        c = Math.cos(phi);
        s = Math.sin(phi);
        minZoom = TerminalPlane.fitZoom(h.scanRange(), plane.w(), plane.h(), c, s, FIT_MARGIN);
        // NaN 与低于下限一并抬到下限 / NaN or under the floor → the floor
        if (!(zoom >= minZoom)) zoom = minZoom;
        if (zoom > TerminalPlane.MAX_ZOOM) zoom = TerminalPlane.MAX_ZOOM;
        clampCamera(h);
    }

    private void clampCamera(Host h) {
        camX = TerminalPlane.clampPan(camX, TerminalPlane.panLimit(h.scanRange(), zoom, plane.w(), c, s));
        camZ = TerminalPlane.clampPan(camZ, TerminalPlane.panLimit(h.scanRange(), zoom, plane.h(), c, s));
    }

    private double screenXof(Host h, BlockPos wp) {
        BlockPos pp = h.playerPos();
        return TerminalPlane.screenX(wp.getX() - pp.getX(), wp.getZ() - pp.getZ(), camX, camZ, zoom, c, s, plane.cx());
    }

    private double screenYof(Host h, BlockPos wp) {
        BlockPos pp = h.playerPos();
        return TerminalPlane.screenY(wp.getX() - pp.getX(), wp.getZ() - pp.getZ(), camX, camZ, zoom, c, s, plane.cy());
    }

    /** 设备落在视口外或贴边时，最小平移把它带进来。 / Pans just enough to bring a device that is
     *  off-viewport or hugging the edge back inside. */
    private void ensureVisible(Host h, DeviceEntry d) {
        if (plane == null) return;
        double sx = screenXof(h, d.worldPos()), sy = screenYof(h, d.worldPos());
        int m = 14;
        double tx = Mth.clamp(sx, plane.x() + m, plane.x() + plane.w() - m);
        double ty = Mth.clamp(sy, plane.y() + m, plane.y() + plane.h() - m);
        if (tx == sx && ty == sy) return;
        double dx = (tx - sx) / zoom, dy = (ty - sy) / zoom;
        camX -= dx * c + dy * s;
        camZ -= -dx * s + dy * c;
        clampCamera(h);
    }

    // ── 派生量与搜索联动 / derived data and search coupling ──

    /**
     * 设备列表 / 关键词 / 平面宽度变化时重算派生量，并执行搜索联动：关键词变了而当前选中不再命中，
     * 就改选最近的命中（设备列表因重扫变化时不动选中——Sable 响应晚到一拍，选中靠键重新对上）。
     * Rebuilds the derived data when the device list / query / plane width changes, and couples the
     * search: if the query changed and the selection no longer matches, the nearest match is selected
     * instead (a rescan alone never moves the selection — the Sable response arrives a beat later and
     * the selection re-resolves by key).
     */
    private void refreshDerived(Host h, List<DeviceEntry> devs, List<DeviceEntry> matches, int planeW) {
        boolean queryEdited = h.queryVersion() != cachedQueryVersion;
        boolean listChanged = h.devicesVersion() != cachedDevicesVersion;
        boolean relabel = listChanged || planeW != cachedPlaneW || labelText.length != devs.size();
        cachedQueryVersion = h.queryVersion();
        cachedDevicesVersion = h.devicesVersion();
        cachedPlaneW = planeW;
        if (relabel) {
            int n = devs.size();
            labelText = new String[n];
            labelW = new int[n];
            typeIdx = new int[n];
            int maxW = Math.min(MAX_LABEL_W, Math.max(40, planeW - 16));
            for (int i = 0; i < n; i++) {
                labelText[i] = h.font().plainSubstrByWidth(devs.get(i).name(), maxW);
                labelW[i] = h.font().width(labelText[i]);
                typeIdx[i] = typeIndexOf(devs.get(i));
            }
        }
        if (queryEdited || listChanged || isMatch.length != devs.size()) {
            // 命中是 devices 的有序子集：双指针标记 / matches is an ordered subset of devices: two-pointer marking
            isMatch = new boolean[devs.size()];
            if (matches != null) {
                int m = 0;
                for (int i = 0; i < devs.size() && m < matches.size(); i++)
                    if (devs.get(i).equals(matches.get(m))) { isMatch[i] = true; m++; }
            }
        }
        if (!queryEdited || matches == null) return;
        int sel = indexOfSelected(devs);
        if (sel >= 0 && isMatch[sel]) return;      // 仍命中：保持 / still a match: keep it
        if (matches.isEmpty()) return;
        DeviceEntry first = matches.get(0);
        selected = first.key();
        ensureVisible(h, first);
    }

    private static int typeIndexOf(DeviceEntry d) {
        String key = PortableTerminalScreen.routeKey(d.beClass().getSimpleName());
        for (int t = 0; t < TYPE_KEYS.length; t++) if (TYPE_KEYS[t].equals(key)) return t;
        return TYPE_KEYS.length;
    }

    private int indexOfSelected(List<DeviceEntry> devs) {
        if (selected == null) return -1;
        for (int i = 0; i < devs.size(); i++) if (devs.get(i).key().equals(selected)) return i;
        return -1;
    }

    private DeviceEntry selectedDevice(Host h) {
        int i = indexOfSelected(h.devices());
        return i < 0 ? null : h.devices().get(i);
    }

    private void project(Host h, List<DeviceEntry> devs) {
        BlockPos pp = h.playerPos();
        count = devs.size();
        if (mxs.length < count) {
            mxs = new double[count];
            mys = new double[count];
            visible = new boolean[count];
        }
        anyVisible = false;
        for (int i = 0; i < count; i++) {
            BlockPos wp = devs.get(i).worldPos();
            double rx = wp.getX() - pp.getX(), rz = wp.getZ() - pp.getZ();
            mxs[i] = TerminalPlane.screenX(rx, rz, camX, camZ, zoom, c, s, plane.cx());
            mys[i] = TerminalPlane.screenY(rx, rz, camX, camZ, zoom, c, s, plane.cy());
            visible[i] = TerminalPlane.inRect(mxs[i], mys[i], plane.x(), plane.y(), plane.w(), plane.h());
            anyVisible |= visible[i];
        }
    }

    /** 按级别稳定排序（计数排序）：返回按 rank 升序、同级保持序号升序的索引。
     *  Stable counting sort by rank: indices in ascending rank, ties keep ascending index. */
    private static int[] sortByRank(int[] rank, int n, int levels) {
        int[] at = new int[levels + 1];
        for (int i = 0; i < n; i++) at[rank[i] + 1]++;
        for (int r = 0; r < levels; r++) at[r + 1] += at[r];
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[at[rank[i]]++] = i;
        return out;
    }

    // ── 渲染 / rendering ──

    void render(GuiGraphics g, int mx, int my, Host h, Layout L, int screenW, int screenH) {
        Font font = h.font();
        EditorTheme th = EditorTheme.get();
        plane = L.plane();
        lastLayout = L;
        tipText = null;
        syncCamera(h);
        List<DeviceEntry> devs = h.devices();
        List<DeviceEntry> matches = h.matches();
        refreshDerived(h, devs, matches, plane.w());
        project(h, devs);
        hoverIdx = plane.contains(mx, my) && !dragging
            ? TerminalPlane.pick(mx, my, mxs, mys, visible, count, TerminalPlane.PICK_RADIUS) : -1;
        int selIdx = indexOfSelected(devs);

        g.fill(plane.x(), plane.y(), plane.x() + plane.w(), plane.y() + plane.h(), NodeRenderer.PINS());
        g.enableScissor(plane.x(), plane.y(), plane.x() + plane.w(), plane.y() + plane.h());
        drawGrid(g, h, font);
        drawCardinals(g, font);
        drawMarkers(g, font, h, devs, selIdx);
        drawLabels(g, font, selIdx);
        drawPlayer(g, h);
        drawEmptyState(g, font, devs, matches);
        g.disableScissor();
        g.renderOutline(plane.x(), plane.y(), plane.w(), plane.h(), th.border());

        drawBottom(g, mx, my, h, devs, matches, L, selIdx);
        drawButtons(g, mx, my, font, L);

        // 悬停提示最后画：裁剪区外、压在最上层 / tips last: outside the clip, on top of everything
        if (hoverIdx >= 0) drawTip(g, font, hoverLines(h, devs, hoverIdx), (int) mx + 12, (int) my + 14, screenW, screenH);
        if (tipText != null) drawTip(g, font, List.of(tipText), tipX, tipY, screenW, screenH);
    }

    /** 世界对齐网格 + 扫描边界。北朝上画正放线并带坐标刻度；朝向朝上以玩家的屏幕位置为轴
     *  随视角旋转（同一套网格，只是不再正放）。
     *  World-aligned grid plus the scan boundary. North-up draws axis-aligned lines with coordinate
     *  ticks; heading-up rotates the same grid about the player's screen position. */
    private void drawGrid(GuiGraphics g, Host h, Font font) {
        int spacing = TerminalPlane.gridSpacing(zoom);
        EditorTheme th = EditorTheme.get();
        int gridColor = th.grid();
        int range = h.scanRange();
        double rx0 = camX - plane.w() / 2.0 / zoom, rx1 = camX + plane.w() / 2.0 / zoom;
        double rz0 = camZ - plane.h() / 2.0 / zoom, rz1 = camZ + plane.h() / 2.0 / zoom;
        if (!headingUp) {
            for (long k = (long) Math.ceil(rx0 / spacing); k * spacing <= rx1; k++) {
                int x = (int) Math.round(plane.cx() + (k * spacing - camX) * zoom);
                g.fill(x, plane.y(), x + 1, plane.y() + plane.h(), gridColor);
            }
            for (long k = (long) Math.ceil(rz0 / spacing); k * spacing <= rz1; k++) {
                int y = (int) Math.round(plane.cy() + (k * spacing - camZ) * zoom);
                g.fill(plane.x(), y, plane.x() + plane.w(), y + 1, gridColor);
            }
            int x0 = (int) Math.round(TerminalPlane.screenX(-range, -range, camX, camZ, zoom, c, s, plane.cx()));
            int y0 = (int) Math.round(TerminalPlane.screenY(-range, -range, camX, camZ, zoom, c, s, plane.cy()));
            int x1 = (int) Math.round(TerminalPlane.screenX(range, range, camX, camZ, zoom, c, s, plane.cx()));
            int y1 = (int) Math.round(TerminalPlane.screenY(range, range, camX, camZ, zoom, c, s, plane.cy()));
            g.renderOutline(x0, y0, x1 - x0, y1 - y0, th.sysBorder());
            drawCoordTicks(g, h, font, spacing, rx0, rx1, rz0, rz1);
            return;
        }
        double pxs = screenXof(h, h.playerPos()), pys = screenYof(h, h.playerPos());
        // 覆盖范围：玩家到视口最远角的距离 + 当前平移量
        // Reach: the player-to-farthest-corner distance plus the current pan
        int kMax = (int) Math.min(2048, Math.ceil((Math.hypot(camX, camZ) + Math.hypot(plane.w(), plane.h()) / zoom) / spacing) + 1);
        int span = plane.w() + plane.h();
        int half = (int) Math.round(range * zoom);
        g.pose().pushPose();
        g.pose().translate((float) pxs, (float) pys, 0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees((float) Math.toDegrees(phi)));
        for (int k = -kMax; k <= kMax; k++) {
            int off = (int) Math.round(k * (double) spacing * zoom);
            g.fill(off, -span, off + 1, span, gridColor);
            g.fill(-span, off, span, off + 1, gridColor);
        }
        g.renderOutline(-half, -half, 2 * half, 2 * half, th.sysBorder());
        g.pose().popPose();
    }

    /** 坐标刻度（仅北朝上）：顶边标世界 X、左缘标世界 Z，隔几条线标一次以免拥挤。
     *  Coordinate ticks (north-up only): world X along the top, world Z down the left, every few
     *  lines so they do not crowd. */
    private void drawCoordTicks(GuiGraphics g, Host h, Font font, int spacing,
                                double rx0, double rx1, double rz0, double rz1) {
        BlockPos pp = h.playerPos();
        int color = NodeRenderer.withAlpha(EditorTheme.get().textMuted(), 0xB0);
        int stride = Math.max(1, (int) Math.ceil(48.0 / (spacing * zoom)));
        for (long k = (long) Math.ceil(rx0 / spacing); k * spacing <= rx1; k++) {
            if (Math.floorMod(k, stride) != 0) continue;
            int x = (int) Math.round(plane.cx() + (k * spacing - camX) * zoom);
            if (x < plane.x() + 36) continue;       // 左缘留给 Z 刻度 / the left edge belongs to the Z ticks
            g.drawString(font, String.valueOf(pp.getX() + k * spacing), x + 2, plane.y() + 2, color, false);
        }
        for (long k = (long) Math.ceil(rz0 / spacing); k * spacing <= rz1; k++) {
            if (Math.floorMod(k, stride) != 0) continue;
            int y = (int) Math.round(plane.cy() + (k * spacing - camZ) * zoom);
            if (y > plane.y() + plane.h() - 12) continue;
            g.drawString(font, String.valueOf(pp.getZ() + k * spacing), plane.x() + 2, y + 2, color, false);
        }
    }

    /** 四向字母贴在平面边缘，文字保持正立。 / Cardinal letters ride the plane's rim, staying upright. */
    private void drawCardinals(GuiGraphics g, Font font) {
        int color = NodeRenderer.withAlpha(EditorTheme.get().textMuted(), 0xD0);
        for (int k = 0; k < CARDINALS.length; k++) {
            double dx = CARDINALS[k][0], dy = CARDINALS[k][1];
            double[] p = TerminalPlane.rimPoint(dx * c - dy * s, dx * s + dy * c,
                plane.x(), plane.y(), plane.w(), plane.h(), 12);
            String label = t(CARDINAL_KEYS[k]);
            g.drawString(font, label, (int) Math.round(p[0] - font.width(label) / 2.0),
                (int) Math.round(p[1]) - 4, color, false);
        }
    }

    /** 标记按「变暗 → 正常 → 命中 → 悬停 → 选中」的顺序画，置后者盖前者。
     *  Markers draw dim → normal → match → hover → selected, later ones on top. */
    private void drawMarkers(GuiGraphics g, Font font, Host h, List<DeviceEntry> devs, int selIdx) {
        EditorTheme th = EditorTheme.get();
        boolean query = h.matches() != null;
        BlockPos pp = h.playerPos();
        int[] rank = new int[count];
        for (int i = 0; i < count; i++) {
            boolean dim = (query && !isMatch[i]) || isFar(devs.get(i), pp);
            rank[i] = i == selIdx ? 4 : i == hoverIdx ? 3 : isMatch[i] ? 2 : dim ? 0 : 1;
        }
        for (int i : sortByRank(rank, count, 5)) {
            if (!visible[i]) continue;
            DeviceEntry d = devs.get(i);
            int x = (int) Math.round(mxs[i]), y = (int) Math.round(mys[i]);
            boolean far = isFar(d, pp);
            boolean focus = i == selIdx || i == hoverIdx;
            // 变暗：高差远的约 55%，搜索未命中约 28%，叠加取更低者；悬停 / 选中恢复实色
            // Dimming: far height ≈55%, search miss ≈28%, the lower of the two; hover / selection stay solid
            int alpha = focus ? 0xFF : Math.min(far ? 0x8C : 0xFF, query && !isMatch[i] ? 0x47 : 0xFF);
            if (isMatch[i]) g.renderOutline(x - 6, y - 6, 13, 13, NodeRenderer.withAlpha(NodeRenderer.ACC(), 0xB4));
            drawShape(g, x, y, NodeRenderer.withAlpha(TYPE_COLORS[typeIdx[i]], alpha), d.sable());
            if (i == hoverIdx && i != selIdx) g.renderOutline(x - 7, y - 7, 15, 15, th.hoverOutline());
            if (i == selIdx) g.renderOutline(x - 7, y - 7, 15, 15, th.accentBright());
            if (far) chevron(g, x, y, d.worldPos().getY() > pp.getY(), NodeRenderer.withAlpha(th.textMuted(), 0xC0));
            int stack = TerminalPlane.stackSize(i, mxs, mys, visible, count, TerminalPlane.PICK_RADIUS);
            if (stack >= 2) drawBadge(g, font, x, y, String.valueOf(stack));
        }
    }

    private static boolean isFar(DeviceEntry d, BlockPos pp) {
        return Math.abs(d.worldPos().getY() - pp.getY()) > FAR_HEIGHT;
    }

    /** 本地 = 7px 方块；Sable = 9px 菱形，外套 1px 紫描边。
     *  Local = a 7 px square; Sable = a 9 px diamond with a 1 px purple ring. */
    private static void drawShape(GuiGraphics g, int x, int y, int color, boolean sable) {
        if (!sable) {
            g.fill(x - MARKER_HALF, y - MARKER_HALF, x + MARKER_HALF + 1, y + MARKER_HALF + 1, color);
            return;
        }
        diamond(g, x, y, DIAMOND_HALF, SABLE_RING);
        diamond(g, x, y, DIAMOND_HALF - 1, color);
    }

    /** 逐行横线拼出的像素菱形（奇数边长，无旋转、边缘干净）。
     *  A pixel diamond assembled from horizontal runs (odd size, no rotation, clean edges). */
    private static void diamond(GuiGraphics g, int x, int y, int half, int color) {
        for (int r = -half; r <= half; r++) {
            int run = half - Math.abs(r);
            g.fill(x - run, y + r, x + run + 1, y + r + 1, color);
        }
    }

    /** 高差角标：标记左侧的小三角，上 ▲ 下 ▼。 / Height chevron: a small triangle left of the marker. */
    private static void chevron(GuiGraphics g, int x, int y, boolean above, int color) {
        if (above) {
            g.fill(x - 8, y - 10, x - 7, y - 9, color);
            g.fill(x - 9, y - 9, x - 6, y - 8, color);
            g.fill(x - 10, y - 8, x - 5, y - 7, color);
        } else {
            g.fill(x - 10, y + 7, x - 5, y + 8, color);
            g.fill(x - 9, y + 8, x - 6, y + 9, color);
            g.fill(x - 8, y + 9, x - 7, y + 10, color);
        }
    }

    /** 重叠角标：标记右上角的数字。 / Stack badge: the count at the marker's top-right. */
    private static void drawBadge(GuiGraphics g, Font font, int x, int y, String text) {
        int w = font.width(text);
        int bx = x + 6, by = y - 15;
        g.fill(bx - 1, by, bx + w + 1, by + 10, NodeRenderer.withAlpha(EditorTheme.get().insetBg(), 0xD0));
        g.renderOutline(bx - 1, by, w + 2, 10, NodeRenderer.withAlpha(EditorTheme.get().sysBorder(), 0xA0));
        g.drawString(font, text, bx, by + 1, EditorTheme.get().textBright(), false);
    }

    /** 名称标签：选中 > 悬停 > 命中 > 其余，全放得下才全显。
     *  Name labels: selected > hovered > match > the rest; all show only when everything fits. */
    private void drawLabels(GuiGraphics g, Font font, int selIdx) {
        int[] vidx = new int[count], vrank = new int[count];
        int n = 0;
        for (int i = 0; i < count; i++) {
            if (!visible[i]) continue;
            vidx[n] = i;
            vrank[n] = i == selIdx ? 0 : i == hoverIdx ? 1 : isMatch[i] ? 2 : 3;
            n++;
        }
        if (n == 0) return;
        int[] lx = new int[count], ly = new int[count], lw = new int[count], lh = new int[count];
        boolean[] priority = new boolean[count];
        for (int k = 0; k < n; k++) {
            int i = vidx[k];
            // 悬停 / 选中的标记外有一圈 15px 的环，标签让开环再放
            // A hovered / selected marker wears a 15 px ring: its label clears the ring
            int half = i == selIdx || i == hoverIdx ? MARKER_HALF + 4 : MARKER_HALF;
            int[] box = TerminalPlane.labelBox(mxs[i], mys[i], labelW[i] + LABEL_PAD_X, LABEL_H, half, LABEL_GAP,
                plane.x(), plane.y(), plane.w(), plane.h());
            lx[i] = box[0]; ly[i] = box[1]; lw[i] = box[2]; lh[i] = box[3];
            priority[i] = vrank[k] < 3;
        }
        int[] sorted = sortByRank(vrank, n, 4);
        int[] order = new int[n];
        for (int k = 0; k < n; k++) order[k] = vidx[sorted[k]];
        boolean[] show = TerminalPlane.planLabels(order, lx, ly, lw, lh, mxs, mys, count, priority, MARKER_HALF);
        EditorTheme th = EditorTheme.get();
        for (int i = 0; i < count; i++) {
            if (!show[i]) continue;
            g.fill(lx[i], ly[i], lx[i] + lw[i], ly[i] + lh[i], NodeRenderer.withAlpha(th.insetBg(), 0xC8));
            g.drawString(font, labelText[i], lx[i] + 1, ly[i] + 1,
                i == selIdx || i == hoverIdx ? th.textBright() : th.text(), false);
        }
    }

    /** 玩家处的朝向箭头：先画一圈底色描边再画本体，压在标记上也看得清。
     *  The heading arrow at the player: a bg-colour outline under the arrow so it reads over markers. */
    private void drawPlayer(GuiGraphics g, Host h) {
        BlockPos pp = h.playerPos();
        double pxs = screenXof(h, pp), pys = screenYof(h, pp);
        if (!TerminalPlane.inRect(pxs, pys, plane.x() - 8, plane.y() - 8, plane.w() + 16, plane.h() + 16)) return;
        EditorTheme th = EditorTheme.get();
        g.pose().pushPose();
        g.pose().translate((float) pxs, (float) pys, 0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees((float) TerminalPlane.arrowRotationDeg(h.playerYaw(), headingUp)));
        arrow(g, 1, th.bg());
        arrow(g, 0, th.textBright());
        g.pose().popPose();
    }

    /** 朝上的像素箭头（三角头 + 轴），{@code grow} 为描边外扩量。 / An up-pointing pixel arrow
     *  (triangle head + shaft); {@code grow} widens it for the outline pass. */
    private static void arrow(GuiGraphics g, int grow, int color) {
        g.fill(0 - grow, -6 - grow, 1 + grow, -5 + grow, color);
        g.fill(-1 - grow, -5 - grow, 2 + grow, -4 + grow, color);
        g.fill(-2 - grow, -4 - grow, 3 + grow, -3 + grow, color);
        g.fill(-3 - grow, -3 - grow, 4 + grow, -2 + grow, color);
        g.fill(-1 - grow, -2 - grow, 2 + grow, 6 + grow, color);
    }

    /** 空状态：无设备 / 无命中 / 视野内无设备。 / Empty states: no devices, no match, none in view. */
    private void drawEmptyState(GuiGraphics g, Font font, List<DeviceEntry> devs, List<DeviceEntry> matches) {
        int color = EditorTheme.get().textMuted();
        String centre = null;
        if (devs.isEmpty()) centre = t("no_devices");
        else if (matches != null && matches.isEmpty()) centre = t("no_match");
        if (centre != null) {
            g.drawString(font, centre, (int) Math.round(plane.cx() - font.width(centre) / 2.0),
                (int) Math.round(plane.cy()) - 4, color, false);
        } else if (!anyVisible) {
            String msg = t("offscreen");
            g.drawString(font, msg, (int) Math.round(plane.cx() - font.width(msg) / 2.0), plane.y() + 20, color, false);
        }
    }

    /** 平面下方：详情卡（或操作提示 + 计数）与图例。 / Under the plane: the detail card (or the hint
     *  plus a count) and the legend. */
    private void drawBottom(GuiGraphics g, int mx, int my, Host h, List<DeviceEntry> devs,
                            List<DeviceEntry> matches, Layout L, int selIdx) {
        Font font = h.font();
        EditorTheme th = EditorTheme.get();
        Rect card = L.card();
        int right = card.x() + card.w(), bottom = card.y() + card.h();
        editBtn = null;
        arBtn = null;
        g.fill(card.x(), card.y() - 1, right, card.y(), NodeRenderer.withAlpha(th.sysBorder(), 0x70));

        String countText = t(matches != null ? "match_count" : "device_count",
            matches != null ? matches.size() : devs.size(), devs.size());
        int countW = font.width(countText);

        DeviceEntry sel = selIdx >= 0 ? devs.get(selIdx) : null;
        // 计数恒在卡片首行右端；有「编辑」钮时让到钮的左侧
        // The count always sits at the card's top right, left of the Edit button when there is one
        int countX = right - 6 - countW - (sel != null ? EDIT_W + AR_W + 9 : 0);
        if (sel == null) {
            String hint = font.plainSubstrByWidth(t("hint"), Math.max(40, countX - card.x() - 12));
            g.drawString(font, hint, card.x() + 6, card.y() + 13, th.textMuted(), false);
        } else {
            g.fill(card.x(), card.y(), right, bottom, NodeRenderer.withAlpha(th.hover(), 0x40));
            g.renderOutline(card.x(), card.y(), card.w(), card.h(), th.hoverOutline());
            drawShape(g, card.x() + 9, card.y() + 8, TYPE_COLORS[typeIdx[selIdx]], sel.sable());
            String name = font.plainSubstrByWidth(sel.name(), Math.max(40, countX - (card.x() + 18) - 8));
            g.drawString(font, name, card.x() + 18, card.y() + 3, th.textBright(), false);
            String info = font.plainSubstrByWidth(infoLine(h, sel, selIdx, true), Math.max(40, card.w() - EDIT_W - AR_W - 38));
            g.drawString(font, info, card.x() + 18, card.y() + 13, th.textMuted(), false);

            editBtn = new Rect(right - EDIT_W - 5, card.y() + 3, EDIT_W, EDIT_H);
            arBtn = new Rect(editBtn.x() - AR_W - 4, card.y() + 3, AR_W, EDIT_H);
            boolean hover = editBtn.contains(mx, my);
            g.fill(editBtn.x(), editBtn.y(), editBtn.x() + EDIT_W, editBtn.y() + EDIT_H,
                NodeRenderer.withAlpha(NodeRenderer.ACC(), hover ? 0x66 : 0x38));
            g.renderOutline(editBtn.x(), editBtn.y(), EDIT_W, EDIT_H, hover ? th.accentBright() : NodeRenderer.ACC());
            String label = t("edit");
            g.drawString(font, label, editBtn.x() + (EDIT_W - font.width(label)) / 2, editBtn.y() + 5,
                hover ? th.textBright() : th.text(), false);
            // 「AR」钮：AR 弹出该设备的图编辑器（全屏「编辑」旁新增入口，方案 D2）
            // The AR button: AR pop-up of this device's graph editor (the new entry beside
            // the full-screen Edit, plan D2).
            boolean arHover = arBtn.contains(mx, my);
            g.fill(arBtn.x(), arBtn.y(), arBtn.x() + AR_W, arBtn.y() + EDIT_H,
                NodeRenderer.withAlpha(NodeRenderer.ACC(), arHover ? 0x66 : 0x38));
            g.renderOutline(arBtn.x(), arBtn.y(), AR_W, EDIT_H, arHover ? th.accentBright() : NodeRenderer.ACC());
            String arLabel = t("ar");
            g.drawString(font, arLabel, arBtn.x() + (AR_W - font.width(arLabel)) / 2, arBtn.y() + 5,
                arHover ? th.textBright() : th.text(), false);
        }
        g.drawString(font, countText, countX, card.y() + 3, th.textMuted(), false);
        drawLegend(g, font, devs, card.x(), bottom + 2, card.w());
    }

    /** 信息行：坐标 · 距离 · 高差 · Sable · 同叠位次。 / Info line: coords · distance · height gap · Sable · stack rank. */
    private String infoLine(Host h, DeviceEntry d, int idx, boolean withStackPos) {
        BlockPos wp = d.worldPos(), pp = h.playerPos();
        StringBuilder sb = new StringBuilder(96);
        sb.append(wp.getX()).append(", ").append(wp.getY()).append(", ").append(wp.getZ());
        double dist = d.sable() ? d.sableDistance() : Math.sqrt(d.pos().distSqr(pp));
        sb.append(" \u00b7 ").append(t("distance", (int) Math.round(dist)));
        int dy = wp.getY() - pp.getY();
        if (dy > 0) sb.append(" \u00b7 ").append(t("above", dy));
        else if (dy < 0) sb.append(" \u00b7 ").append(t("below", -dy));
        if (d.sable()) sb.append(" \u00b7 ").append(t("sable"));
        if (withStackPos) {
            int stack = TerminalPlane.stackSize(idx, mxs, mys, visible, count, TerminalPlane.PICK_RADIUS);
            if (stack >= 2) sb.append(" \u00b7 ").append(t("stack_pos", stackRank(idx), stack));
        }
        return sb.toString();
    }

    /** 该设备在「命中优先、近→远」的叠序里排第几（从 1 起）。 / The device's 1-based rank in its stack,
     *  ordered "matches first, near → far". */
    private int stackRank(int idx) {
        boolean m = isMatch[idx];
        int rank = 1;
        for (int j = 0; j < count; j++) {
            if (j == idx || !visible[j]) continue;
            if (!(Math.abs(mxs[j] - mxs[idx]) < TerminalPlane.PICK_RADIUS
                && Math.abs(mys[j] - mys[idx]) < TerminalPlane.PICK_RADIUS)) continue;
            if (isMatch[j] && !m) rank++;
            else if (isMatch[j] == m && j < idx) rank++;
        }
        return rank;
    }

    /** 图例：只列当前出现的类型；有 Sable 设备时补一枚紫菱形；右端是网格间距。
     *  Legend: only the types present, a purple diamond when Sable devices exist, the grid spacing at the right. */
    private void drawLegend(GuiGraphics g, Font font, List<DeviceEntry> devs, int x, int y, int w) {
        EditorTheme th = EditorTheme.get();
        boolean[] present = new boolean[TYPE_COLORS.length];
        boolean anySable = false;
        for (int i = 0; i < count; i++) {
            present[typeIdx[i]] = true;
            anySable |= devs.get(i).sable();
        }
        String gridText = t("grid", TerminalPlane.gridSpacing(zoom));
        int gridW = font.width(gridText);
        int right = x + w - 4;
        g.enableScissor(x, y - 1, right - gridW - 16, y + LEGEND_H + 1);
        int at = x + 4;
        for (int k = 0; k < TYPE_COLORS.length; k++) {
            if (!present[k]) continue;
            String label = t("type." + typeSuffix(k < TYPE_KEYS.length ? TYPE_KEYS[k] : "Other"));
            g.fill(at, y + 3, at + 7, y + 10, TYPE_COLORS[k]);
            g.drawString(font, label, at + 10, y + 2, th.textMuted(), false);
            at += 10 + font.width(label) + 12;
        }
        if (anySable) {
            // 空心紫菱形：外圈紫、内芯回填面板底色 / hollow purple diamond: purple ring over the panel colour
            diamond(g, at + 4, y + 6, DIAMOND_HALF, SABLE_RING);
            diamond(g, at + 4, y + 6, DIAMOND_HALF - 1, th.panelBg());
            g.drawString(font, t("sable"), at + 12, y + 2, th.textMuted(), false);
        }
        g.disableScissor();
        g.drawString(font, gridText, right - gridW, y + 2, th.textMuted(), false);
    }

    private static String typeSuffix(String typeKey) {
        return typeLangKey(typeKey).substring(TYPE_KEY_PREFIX.length());
    }

    /** 顶行两钮：朝向切换（点亮 = 朝向朝上）与「回到玩家」。 / The top row's two buttons: the heading
     *  toggle (lit = heading-up) and "back to player". */
    private void drawButtons(GuiGraphics g, int mx, int my, Font font, Layout L) {
        EditorTheme th = EditorTheme.get();
        Rect hb = L.headingBtn();
        boolean headHover = hb.contains(mx, my);
        g.fill(hb.x(), hb.y(), hb.x() + hb.w(), hb.y() + hb.h(),
            headHover ? NodeRenderer.HOV() : NodeRenderer.withAlpha(NodeRenderer.ACC(), headingUp ? 0x38 : 0x1C));
        g.renderOutline(hb.x(), hb.y(), hb.w(), hb.h(), th.sysBorder());
        if (headingUp) g.fill(hb.x(), hb.y(), hb.x() + 2, hb.y() + hb.h(), NodeRenderer.ACC());
        String label = t(headingUp ? "heading_view" : "heading_north");
        g.drawString(font, label, hb.x() + (hb.w() - font.width(label)) / 2, hb.y() + 3,
            headHover ? th.textBright() : th.text(), false);
        if (headHover) setTip(t("heading_toggle"), hb.x(), hb.y() + hb.h() + 4);

        Rect rb = L.recenterBtn();
        boolean rcHover = rb.contains(mx, my);
        g.fill(rb.x(), rb.y(), rb.x() + rb.w(), rb.y() + rb.h(),
            rcHover ? NodeRenderer.HOV() : NodeRenderer.withAlpha(NodeRenderer.PINS(), 0xC0));
        g.renderOutline(rb.x(), rb.y(), rb.w(), rb.h(), th.sysBorder());
        int iconColor = rcHover ? th.textBright() : th.iconIdle();
        for (int r = 0; r < RECENTER_ICON.length; r++)
            for (int col = 0; col < RECENTER_ICON[r].length(); col++)
                if (RECENTER_ICON[r].charAt(col) == '#')
                    g.fill(rb.x() + 3 + col, rb.y() + 2 + r, rb.x() + 4 + col, rb.y() + 3 + r, iconColor);
        if (rcHover) setTip(t("recenter"), rb.x() + rb.w() - 60, rb.y() + rb.h() + 4);
    }

    private void setTip(String text, int x, int y) {
        tipText = text;
        tipX = x;
        tipY = y;
    }

    private List<String> hoverLines(Host h, List<DeviceEntry> devs, int i) {
        DeviceEntry d = devs.get(i);
        List<String> lines = new ArrayList<>(3);
        lines.add(d.name());
        lines.add(infoLine(h, d, i, false));
        int stack = TerminalPlane.stackSize(i, mxs, mys, visible, count, TerminalPlane.PICK_RADIUS);
        if (stack >= 2) lines.add(t("stack_hint", stack));
        return lines;
    }

    /** 自绘多行提示：小底框 + 文字，贴边内收。 / Self-drawn multi-line tip: a small box plus text,
     *  pulled inside the screen edges. */
    private static void drawTip(GuiGraphics g, Font font, List<String> lines, int x, int y, int screenW, int screenH) {
        int w = 0;
        for (String line : lines) w = Math.max(w, font.width(line));
        int h = lines.size() * 11 + 3;
        int bx = Math.max(2, Math.min(x, screenW - w - 8));
        int by = Math.max(2, Math.min(y, screenH - h - 4));
        EditorTheme th = EditorTheme.get();
        g.fill(bx, by, bx + w + 6, by + h, th.tooltipBg());
        g.renderOutline(bx, by, w + 6, h, NodeRenderer.CSB());
        for (int i = 0; i < lines.size(); i++)
            g.drawString(font, lines.get(i), bx + 3, by + 3 + i * 11, i == 0 ? th.textBright() : th.text(), false);
    }

    // ── 输入 / input ──

    /** @return 平面区域（含顶行两钮与「编辑」钮）是否吃掉了这次点击 / whether the plane area
     *  (the two top-row buttons and the Edit button included) consumed the click */
    boolean mouseClicked(double mx, double my, int btn, Host h) {
        if (btn != 0 || plane == null || lastLayout == null) return false;
        Rect hb = lastLayout.headingBtn(), rb = lastLayout.recenterBtn();
        if (rb.contains(mx, my)) {          // 回到玩家：相机归零、缩放回到下限 / back to player
            zoom = Double.NaN;
            camX = 0;
            camZ = 0;
            syncCamera(h);
            return true;
        }
        if (hb.contains(mx, my)) {
            headingUp = !headingUp;
            savedHeadingUp = headingUp;
            syncCamera(h);
            return true;
        }
        if (editBtn != null && editBtn.contains(mx, my)) {
            DeviceEntry d = selectedDevice(h);
            if (d != null) h.open(d);
            return true;
        }
        if (arBtn != null && arBtn.contains(mx, my)) {
            DeviceEntry d = selectedDevice(h);
            if (d != null) h.openAr(d);
            return true;
        }
        if (!plane.contains(mx, my)) return false;
        int hit = TerminalPlane.pick(mx, my, mxs, mys, visible, count, TerminalPlane.PICK_RADIUS);
        if (hit < 0) {
            // 空白处：记下按下点，拖过阈值才平移；原地点击（抬起时）取消选中
            // Empty space: remember the press; pan only past the threshold, a click in place clears the selection
            pressOnEmpty = true;
            dragging = false;
            pressX = mx;
            pressY = my;
            pressCamX = camX;
            pressCamZ = camZ;
            return true;
        }
        long now = System.currentTimeMillis();
        if (hit == lastClickIdx && now - lastClickTime < DOUBLE_CLICK_MS) {
            // 同一标记快速二连击 = 打开当前选中 / a quick second click on the same marker opens the selection
            lastClickIdx = -1;
            DeviceEntry d = selectedDevice(h);
            if (d != null) h.open(d);
            return true;
        }
        boolean[] matchFlags = h.matches() != null ? isMatch : null;
        int target = TerminalPlane.cyclePick(mx, my, mxs, mys, visible, matchFlags, count,
            TerminalPlane.PICK_RADIUS, indexOfSelected(h.devices()));
        if (target >= 0) selected = h.devices().get(target).key();
        lastClickIdx = hit;
        lastClickTime = now;
        return true;
    }

    boolean mouseDragged(double mx, double my, Host h) {
        if (!pressOnEmpty) return false;
        if (!dragging && Math.hypot(mx - pressX, my - pressY) >= DRAG_THRESHOLD) dragging = true;
        if (dragging) {
            // 内容跟着手走 = 相机反向移动；屏幕增量经 R⁻¹ 回到世界
            // The content follows the hand, so the camera moves the other way; screen deltas go back through R⁻¹
            double dx = (mx - pressX) / zoom, dy = (my - pressY) / zoom;
            camX = pressCamX - (dx * c + dy * s);
            camZ = pressCamZ - (-dx * s + dy * c);
            clampCamera(h);
        }
        return true;
    }

    boolean mouseReleased() {
        if (!pressOnEmpty) return false;
        pressOnEmpty = false;
        if (!dragging) selected = null;    // 空白处单击：取消选中 / a click on empty space deselects
        dragging = false;
        return true;
    }

    /** 平面内滚轮 = 以光标为锚缩放；平面外不处理。 / The wheel over the plane zooms about the cursor;
     *  elsewhere it is left alone. */
    boolean mouseScrolled(double mx, double my, double sy, Host h) {
        if (plane == null || !plane.contains(mx, my)) return false;
        double next = Math.max(minZoom, Math.min(TerminalPlane.MAX_ZOOM, zoom * Math.pow(WHEEL_STEP, Mth.clamp(sy, -10, 10))));
        if (next != zoom) {
            double[] cam = TerminalPlane.zoomAnchored(camX, camZ, zoom, next, c, s, mx - plane.cx(), my - plane.cy());
            zoom = next;
            camX = cam[0];
            camZ = cam[1];
            clampCamera(h);
        }
        return true;
    }

    /** ↑/↓ 在命中（有关键词）或全部设备间切换选中；回车打开选中。
     *  ↑/↓ cycle the selection through the matches (with a query) or all devices; Enter opens it. */
    boolean keyPressed(int key, Host h) {
        if (key == GLFW.GLFW_KEY_DOWN) { cycle(h, 1); return true; }
        if (key == GLFW.GLFW_KEY_UP) { cycle(h, -1); return true; }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            DeviceEntry d = selectedDevice(h);
            if (d != null) h.open(d);
            return true;
        }
        return false;
    }

    private void cycle(Host h, int dir) {
        List<DeviceEntry> list = h.matches() != null ? h.matches() : h.devices();
        if (list.isEmpty()) return;
        int cur = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).key().equals(selected)) { cur = i; break; }
        }
        // 无选中（或选中不在表内）时两个方向都从最近的开始 / with no selection both directions start at the nearest
        DeviceEntry d = list.get(cur < 0 ? 0 : Math.floorMod(cur + dir, list.size()));
        selected = d.key();
        ensureVisible(h, d);
    }
}
