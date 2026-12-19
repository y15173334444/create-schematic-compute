package io.github.y15173334444.create_schematic_compute.client;

/**
 * 便携终端 2D 平面的纯内核：投影、相机钳制、拾取与标签避让的几何和规则。全部是无状态的
 * 静态函数，不碰任何 MC 类（无头可测）。{@link TerminalPlaneView} 的渲染与命中只调用这里，
 * 两处不可能各算一套几何。坐标与相机约定见 docs/portable-terminal-plane-plan.md §三。
 *
 * <p>Pure kernel of the portable terminal's 2D plane: the geometry and rules for projection,
 * camera clamping, picking and label decluttering. All stateless static functions, touching
 * no Minecraft class (headless-testable). {@link TerminalPlaneView} renders AND hit-tests through
 * these functions only, so the two can never drift apart. Coordinates and camera:
 * docs/portable-terminal-plane-plan.md §3.
 *
 * <p>相机：屏幕点 = 视口中心 + R(φ)·(rel − cam)·zoom。rel 是设备相对玩家的 (X, Z)（格），
 * cam 是视图中心相对玩家的偏移（格），zoom 是每格像素。φ = 0 为北朝上（右 = 东，下 = 南）；
 * φ = π − yaw 为朝向朝上。
 * <br>Camera: screen = viewport centre + R(φ)·(rel − cam)·zoom. rel is the device's (X, Z)
 * relative to the player (blocks), cam the view centre's offset from the player (blocks), zoom
 * the pixels per block. φ = 0 is north-up (right = east, down = south); φ = π − yaw is heading-up.
 */
final class TerminalPlane {

    private TerminalPlane() {}

    /** 缩放上限（px/格）。 / Zoom ceiling (px per block). */
    static final double MAX_ZOOM = 32;
    /** 网格间距的屏幕下限（px）：在 1,2,4,… 格里取让屏幕间距不小于它的最小者。
     *  On-screen lower bound for the grid spacing (px): the smallest of 1,2,4,… blocks whose
     *  on-screen spacing reaches it. */
    static final int GRID_MIN_PX = 32;
    /** 网格间距上限（格）。 / Largest grid spacing (blocks). */
    static final int GRID_MAX_BLOCKS = 64;
    /** 标记命中半径（px）。 / Marker pick radius (px). */
    static final double PICK_RADIUS = 7;
    /** 平移时留在视口里的最小露出量（px）：扫描区再怎么拖也留一条边，拖得回来。
     *  The minimum sliver of the scan square kept in view while panning (px): however far the pan
     *  goes, an edge remains visible to drag back from. */
    static final int PAN_SLIVER_PX = 24;
    /** 北朝上的转角。 / The north-up rotation. */
    static final double NORTH_PHI = 0;

    // ── 朝向 / orientation ──

    /** 朝向朝上的平面转角 φ = π − yaw（弧度）。yaw 为玩家视角 yaw（度）。
     *  Heading-up plane rotation φ = π − yaw (radians), from the player's view yaw (degrees). */
    static double headingPhi(double yawDeg) {
        return Math.PI - Math.toRadians(yawDeg);
    }

    /** 玩家箭头的姿态转角（度，绕 Z 轴正向旋转）。朝向朝上恒为 0（箭头恒指上）；北朝上
     *  为 180° + yaw，箭头指向玩家视线在平面上的投影。
     *  Pose rotation of the player arrow (degrees about +Z). Heading-up is always 0 (the arrow
     *  points up); north-up is 180° + yaw, so the arrow points along the view's planar heading. */
    static double arrowRotationDeg(double yawDeg, boolean headingUp) {
        return headingUp ? 0 : 180 + yawDeg;
    }

    // ── 投影 / projection ──

    /** 玩家相对坐标（格）→ 屏幕 X。参数同 {@link #project}。
     *  Player-relative blocks → screen X; parameters as in {@link #project}. */
    static double screenX(double relX, double relZ, double camX, double camZ, double zoom,
                          double c, double s, double cx) {
        double dx = (relX - camX) * zoom, dy = (relZ - camZ) * zoom;
        return cx + dx * c - dy * s;
    }

    /** 玩家相对坐标（格）→ 屏幕 Y。参数同 {@link #project}。
     *  Player-relative blocks → screen Y; parameters as in {@link #project}. */
    static double screenY(double relX, double relZ, double camX, double camZ, double zoom,
                          double c, double s, double cy) {
        double dx = (relX - camX) * zoom, dy = (relZ - camZ) * zoom;
        return cy + dx * s + dy * c;
    }

    /**
     * 玩家相对坐标（格）→ 屏幕点 {x, y}。cam = 视图中心相对玩家的偏移（格），zoom = px/格，
     * (c, s) = cos φ / sin φ，(cx, cy) = 视口中心。
     * <br>Player-relative blocks → screen point {x, y}. cam = view centre's offset from the player
     * (blocks), zoom = px per block, (c, s) = cos φ / sin φ, (cx, cy) = viewport centre.
     *
     * @return {屏幕 X, 屏幕 Y / screen X, screen Y}
     */
    static double[] project(double relX, double relZ, double camX, double camZ, double zoom,
                            double c, double s, double cx, double cy) {
        return new double[]{screenX(relX, relZ, camX, camZ, zoom, c, s, cx),
                            screenY(relX, relZ, camX, camZ, zoom, c, s, cy)};
    }

    /**
     * {@link #project} 的逆：屏幕点 → 玩家相对坐标 {x, z}（格）。R(φ) 的逆是 R(−φ)。
     * <br>Inverse of {@link #project}: screen point → player-relative {x, z} (blocks); R(φ)⁻¹ = R(−φ).
     */
    static double[] unproject(double sx, double sy, double camX, double camZ, double zoom,
                              double c, double s, double cx, double cy) {
        double ex = (sx - cx) / zoom, ey = (sy - cy) / zoom;
        return new double[]{ex * c + ey * s + camX, -ex * s + ey * c + camZ};
    }

    /** 点是否落在矩形 [x, x+w) × [y, y+h) 内。
     *  Whether a point lies inside the rect [x, x+w) × [y, y+h). */
    static boolean inRect(double px, double py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    // ── 相机 / camera ──

    /** 扫描正方形（半边长 range）转 φ 后在屏幕上的轴对齐半宽（格）。正方形两个方向相同。
     *  Axis-aligned on-screen half-extent (blocks) of the scan square (half side range) rotated by φ;
     *  the same along both axes for a square. */
    static double squareHalfExtent(int range, double c, double s) {
        return range * (Math.abs(c) + Math.abs(s));
    }

    /**
     * 适配缩放：让整个扫描正方形（连同 {@code marginPx} 的边距）刚好铺满视口的缩放下限（px/格）。
     * 随朝向变化——朝向朝上时正方形是斜的，包围盒更大。
     * <br>Fit zoom: the floor (px per block) at which the whole scan square plus a {@code marginPx}
     * border just fills the viewport. Depends on the orientation — heading-up the square is tilted
     * and its bounding box is larger.
     */
    static double fitZoom(int range, int viewW, int viewH, double c, double s, int marginPx) {
        double usable = Math.max(1, Math.min(viewW, viewH) - 2 * marginPx);
        return usable / (2 * squareHalfExtent(range, c, s));
    }

    /**
     * 视图中心的平移上限（格）：扫描正方形的包围盒在视口里至少还留 {@value #PAN_SLIVER_PX} px。
     * <br>The pan ceiling of the view centre (blocks): at least {@value #PAN_SLIVER_PX} px of the
     * scan square's bounding box stays inside the viewport.
     *
     * <p>旧口径是「视图中心不出扫描正方形」。平面视口宽而矮（约 2:1），适配缩放由高度决定，
     * 于是缩放不高时横向的可动范围恰为 0 而竖向已有余量——斜着拖只动竖轴（2026-12-19 实机反馈）。
     * 现在两个轴在任何缩放下都跟手，拖得再远扫描区也留一条边在视口里，拖得回来。
     * <br>The old rule kept the view centre inside the scan square. The plane viewport is wide and
     * short (about 2:1) and the fit zoom follows the height, so until well above it the horizontal
     * range was exactly zero while the vertical one had room — a diagonal drag moved only the
     * vertical axis (live feedback, 2026-12-19). Both axes now follow the hand at any zoom, and
     * however far the pan goes an edge of the scan square stays in view to drag back from.
     */
    static double panLimit(int range, double zoom, int viewPx, double c, double s) {
        return squareHalfExtent(range, c, s) + (viewPx / 2.0 - PAN_SLIVER_PX) / zoom;
    }

    /** 把一个平移分量钳到 ±limit。 / Clamps one pan component into ±limit. */
    static double clampPan(double cam, double limit) {
        if (limit < 0) limit = 0;
        return Math.max(-limit, Math.min(limit, cam));
    }

    /**
     * 锚点缩放：缩放前后，屏幕偏移 (anchorDx, anchorDy)（相对视口中心，px）处的世界点不动。
     * 返回新的相机 {camX, camZ}（未钳制，调用方按 {@link #panLimit} 收口）。
     * <br>Anchored zoom: the world point under the screen offset (anchorDx, anchorDy) (from the
     * viewport centre, px) stays put across the zoom. Returns the new camera {camX, camZ}
     * (unclamped — the caller bounds it by {@link #panLimit}).
     */
    static double[] zoomAnchored(double camX, double camZ, double zoom, double newZoom,
                                 double c, double s, double anchorDx, double anchorDy) {
        double[] world = unproject(anchorDx, anchorDy, camX, camZ, zoom, c, s, 0, 0);
        // 让该世界点落回同一屏幕偏移：cam' = world − R⁻¹·(anchor / newZoom)
        // Put that world point back on the same screen offset: cam' = world − R⁻¹·(anchor / newZoom)
        double ex = anchorDx / newZoom, ey = anchorDy / newZoom;
        return new double[]{world[0] - (ex * c + ey * s), world[1] - (-ex * s + ey * c)};
    }

    /**
     * 网格间距（格）：1,2,4,… 里屏幕间距首次达到 {@link #GRID_MIN_PX} 的最小者，封顶
     * {@link #GRID_MAX_BLOCKS}。
     * <br>Grid spacing (blocks): the smallest of 1,2,4,… whose on-screen spacing first reaches
     * {@link #GRID_MIN_PX}, capped at {@link #GRID_MAX_BLOCKS}.
     */
    static int gridSpacing(double zoom) {
        int spacing = 1;
        while (spacing < GRID_MAX_BLOCKS && spacing * zoom < GRID_MIN_PX) spacing *= 2;
        return spacing;
    }

    // ── 拾取 / picking ──

    /**
     * 光标半径内离光标最近的标记；并列取序号小者，无命中返回 -1。{@code enabled} 非 null 时
     * 只看其中的（例如只在视口内的标记可点）。
     * <br>Nearest marker to the cursor within the radius; ties go to the lower index, -1 on a miss.
     * With a non-null {@code enabled} only enabled markers count (e.g. only on-viewport markers).
     */
    static int pick(double mx, double my, double[] xs, double[] ys, boolean[] enabled, int count, double radius) {
        int best = -1;
        double bestD = radius * radius;
        for (int i = 0; i < count; i++) {
            if (enabled != null && !enabled[i]) continue;
            double dx = xs[i] - mx, dy = ys[i] - my, d2 = dx * dx + dy * dy;
            if (d2 <= bestD && (best < 0 || d2 < bestD)) { best = i; bestD = d2; }
        }
        return best;
    }

    /**
     * 点击落选。光标半径内的候选按「命中优先，其余按列表序（列表已按距离升序 = 近→远）」排好；
     * 当前选中在候选里就取它的下一个（到尾循环回首），否则取首个。无候选返回 -1。
     * <br>Click selection. Candidates within the cursor radius are ordered "matches first, the rest
     * in list order (the list is distance-sorted = near → far)"; when the current selection is
     * among them the next one is taken (wrapping to the first), otherwise the first. -1 with no
     * candidates.
     *
     * @param enabled  可点的标记，null = 全部 / pickable markers, null = all
     * @param match    搜索命中标记，无关键词时传 null / match flags, or null without a query
     * @param selected 当前选中的序号，无选中传 -1 / current selection index, or -1
     */
    static int cyclePick(double mx, double my, double[] xs, double[] ys, boolean[] enabled, boolean[] match,
                         int count, double radius, int selected) {
        double r2 = radius * radius;
        int[] matched = new int[count], plain = new int[count];
        int nm = 0, np = 0;
        for (int i = 0; i < count; i++) {
            if (enabled != null && !enabled[i]) continue;
            double dx = xs[i] - mx, dy = ys[i] - my;
            if (dx * dx + dy * dy > r2) continue;
            if (match != null && match[i]) matched[nm++] = i; else plain[np++] = i;
        }
        int n = nm + np;
        if (n == 0) return -1;
        // 选中项在「命中段 ++ 非命中段」里的位置 / the selection's position in "match run ++ plain run"
        int at = -1;
        for (int k = 0; k < n && at < 0; k++) {
            int idx = k < nm ? matched[k] : plain[k - nm];
            if (idx == selected) at = k;
        }
        int next = at < 0 ? 0 : (at + 1) % n;
        return next < nm ? matched[next] : plain[next - nm];
    }

    /**
     * 与第 i 个标记重叠的标记数（含自身）。重叠 = 两轴中心距都小于 touch；{@code shown} 非 null
     * 时只数显示中的。
     * <br>How many markers overlap marker i (itself included). Overlap = both centre deltas below
     * touch; with a non-null {@code shown} only shown markers count.
     */
    static int stackSize(int i, double[] xs, double[] ys, boolean[] shown, int count, double touch) {
        int n = 0;
        for (int j = 0; j < count; j++) {
            if (shown != null && !shown[j]) continue;
            if (Math.abs(xs[j] - xs[i]) < touch && Math.abs(ys[j] - ys[i]) < touch) n++;
        }
        return n;
    }

    // ── 标签 / labels ──

    /**
     * 标签左上角：默认在标记右侧、垂直居中；右边放不下翻到左侧；再按视口四边内收。
     * 返回 {x, y, w, h}。
     * <br>Label top-left: right of the marker, vertically centred; flips to the left when it would
     * overrun the right edge; then pulled inside the viewport. Returns {x, y, w, h}.
     */
    static int[] labelBox(double mx, double my, int textW, int textH, int markerHalf, int gap,
                          int x, int y, int w, int h) {
        int sx = (int) Math.round(mx), sy = (int) Math.round(my);
        int lx = sx + markerHalf + gap;
        int ly = sy - textH / 2;
        if (lx + textW > x + w - 1) lx = sx - markerHalf - gap - textW;
        lx = Math.max(x, Math.min(lx, x + w - textW));
        ly = Math.max(y, Math.min(ly, y + h - textH));
        return new int[]{lx, ly, textW, textH};
    }

    /** 两个矩形是否重叠（边相贴不算）。 / Whether two rects overlap (touching edges do not count). */
    static boolean rectsOverlap(int ax, int ay, int aw, int ah, int bx, int by, int bw, int bh) {
        return ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by;
    }

    /**
     * 标签避让。按 {@code order}（优先级从高到低）贪心放置：与已放好的标签、或别人的标记
     * （同一叠的兄弟不算）重叠就放弃。全部放得下 → 全显；否则只保留 {@code priority} 标记的
     * 标签（它们排在前面，已经放好）。返回每个标签是否显示。
     * <br>Label decluttering. Greedy placement in {@code order} (highest priority first): a label is
     * dropped when it overlaps a placed label or someone else's marker (stack siblings do not
     * count). Every label fitting → all show; otherwise only the {@code priority} labels stay (they
     * were placed first). Returns which labels to draw.
     *
     * @param markers 只看前这么多个标记（调用方的数组按容量分配，尾部可能是残留坐标） /
     *                only the first so many markers count (the caller's arrays are capacity-sized
     *                and may hold stale points past the end)
     */
    static boolean[] planLabels(int[] order, int[] lx, int[] ly, int[] lw, int[] lh,
                                double[] mxs, double[] mys, int markers, boolean[] priority, int markerHalf) {
        int n = order.length;
        boolean[] show = new boolean[lx.length];
        int[] px = new int[n], py = new int[n], pw = new int[n], ph = new int[n];
        int placed = 0;
        boolean all = true;
        for (int k = 0; k < n; k++) {
            int i = order[k];
            boolean free = true;
            for (int p = 0; p < placed && free; p++)
                free = !rectsOverlap(lx[i], ly[i], lw[i], lh[i], px[p], py[p], pw[p], ph[p]);
            for (int j = 0; j < markers && free; j++) {
                // 同一叠的兄弟标记与自身重叠是必然的，不算遮挡
                // Stack siblings necessarily sit on this marker — not an obstruction
                if (Math.abs(mxs[j] - mxs[i]) < 2 && Math.abs(mys[j] - mys[i]) < 2) continue;
                free = !rectsOverlap(lx[i], ly[i], lw[i], lh[i],
                    (int) Math.floor(mxs[j]) - markerHalf, (int) Math.floor(mys[j]) - markerHalf,
                    2 * markerHalf, 2 * markerHalf);
            }
            if (free) {
                show[i] = true;
                px[placed] = lx[i]; py[placed] = ly[i]; pw[placed] = lw[i]; ph[placed] = lh[i];
                placed++;
            } else {
                all = false;
            }
        }
        // 全放得下才全显；否则只留优先标签 / all show only when everything fits; else priority only
        if (!all) for (int i = 0; i < show.length; i++)
            if (show[i] && (priority == null || !priority[i])) show[i] = false;
        return show;
    }

    // ── 四向字母 / rim letters ──

    /**
     * 从矩形中心沿屏幕方向 (dx, dy) 的射线打到边框的位置，再向内缩 {@code inset} px。
     * 返回 {x, y}。四向字母用它贴在平面边缘、文字保持正立。
     * <br>Where the ray from the rect centre along the screen direction (dx, dy) meets the border,
     * pulled {@code inset} px back inside. Returns {x, y}. The cardinal letters ride the plane's rim
     * through this, staying upright.
     */
    static double[] rimPoint(double dx, double dy, int x, int y, int w, int h, int inset) {
        double cx = x + w / 2.0, cy = y + h / 2.0;
        double hw = w / 2.0 - inset, hh = h / 2.0 - inset;
        double t = Math.min(hw / Math.max(Math.abs(dx), 1e-9), hh / Math.max(Math.abs(dy), 1e-9));
        return new double[]{cx + dx * t, cy + dy * t};
    }
}
