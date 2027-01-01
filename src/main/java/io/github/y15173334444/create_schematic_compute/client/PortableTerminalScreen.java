package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.blocks.*;
import io.github.y15173334444.create_schematic_compute.network.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.github.y15173334444.create_schematic_compute.client.editor.AbstractGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.HostGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.HostGraphView;
import io.github.y15173334444.create_schematic_compute.client.editor.NodeRenderer;

/**
 * Portable Terminal Screen — a handheld-device GUI that scans for nearby
 * compatible block entities (radar, monitor, blueprint, program-computer,
 * control-seat, sensor, speed-proxy, kinetic-gauge) and allows the player to remotely open
 * their configuration UIs.
 *
 * <p>Supports two discovery modes:
 * <ul>
 *   <li><b>Local scan</b> — iterates loaded chunks within the configured
 *       range, matches {@link GraphBlockEntity} instances by class.</li>
 *   <li><b>Sable scan</b> — sends a {@link ScanSablePacket} to the server
 *       which responds with wireless (cross-dimension) devices discovered
 *       via the Sable network.</li>
 * </ul>
 *
 * <p>The screen is position-aware: it re-scans automatically when the player
 * moves more than {@value #MOVE_THRESHOLD} blocks since the last scan.
 *
 * <p>Editing a device opens its native screen wrapped in a
 * {@link TerminalWrapper} so that closing the inner screen returns the
 * player to this terminal rather than to the game world.
 *
 * 便携终端界面 — 显示一个手持设备的 GUI，扫描周围兼容的方块实体（雷达、监视器、
 * 蓝图、编程计算机、控制座椅、传感器、速度代理），并允许玩家远程打开它们的配置界面。
 *
 * <p>支持两种发现模式：
 * <ul>
 *   <li><b>本地扫描</b> — 在配置范围内遍历已加载区块，按类匹配
 *       {@link GraphBlockEntity} 实例。</li>
 *   <li><b>Sable 扫描</b> — 向服务器发送 {@link ScanSablePacket}，
 *       服务器通过 Sable 网络响应发现的无线（跨维度）设备。</li>
 * </ul>
 *
 * <p>Devices are shown on a 2D top-down plane centred on the player
 * ({@link TerminalPlaneView}, geometry in {@link TerminalPlane}): each device is a marker
 * at its world position. Clicking selects, double-click or Enter opens; the search box
 * highlights the matches and dims the rest.
 *
 * <p>此界面具有位置感知能力：当玩家移动超过 {@value #MOVE_THRESHOLD} 格后，
 * 会自动重新扫描。
 *
 * <p>设备显示在以玩家为中心的 2D 俯视平面上（{@link TerminalPlaneView}，几何在
 * {@link TerminalPlane}）：每台设备是落在其世界坐标上的标记。单击选中，双击或回车打开；
 * 搜索框高亮命中、其余变暗。
 *
 * <p>编辑设备时会打开其原生界面，包裹在 {@link TerminalWrapper} 中，
 * 这样关闭内部界面后玩家会回到此终端界面而非游戏世界。
 */
public class PortableTerminalScreen extends Screen implements TerminalPlaneView.Host {
    /** 独立 logger：不引用 (root) 包的 @Mod 类——其静态初始化依赖 MC 注册表，
     *  而 LoggerFactory 不依赖注册表，headless/JUnit 下也能安全完成类初始化。日志名为本类 FQCN。
     *  Same-name standalone logger: never references the @Mod class — its static init needs
     *  the Minecraft registries, while LoggerFactory does not, so class init stays safe in
     *  plain JUnit too. The log name is this class's FQCN. */
    private static final Logger LOGGER = LoggerFactory.getLogger(PortableTerminalScreen.class);

    /** Marker interface — wrapper screens that delegate to a GraphEditor.Host inner screen.
     *  Used by {@link io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor#getActiveHost()}
     *  to unwrap the portable terminal's editor wrapper.
     *
     *  标记接口 — 将操作委托给内部 GraphEditor.Host 的包装屏幕。
     *  由 {@link io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor#getActiveHost()}
     *  用于解包便携终端的编辑器包装层，以获取真正的宿主界面。 */
    public interface HostWrapper {
        /** 获取被包装的内部屏幕 / Get the wrapped inner screen. */
        Screen getInnerScreen();
    }

    /** Currently active instance of this screen, used by network packet handlers
     *  to deliver async scan results. Only one terminal screen is open at a time.
     *
     *  此屏幕的当前活动实例，供网络包处理器在异步扫描结果到达时使用。
     *  同一时间只有一个终端屏幕处于打开状态。 */
    private static PortableTerminalScreen activeInstance;

    /** Called by ScanSableResponsePacket on the client thread.
     *  Merges wireless (Sable) device results into the terminal's device list.
     *
     *  由 ScanSableResponsePacket 在客户端线程调用。
     *  将无线（Sable）设备扫描结果合并到终端的设备列表中。 */
    public static void onSableScanResult(List<SablePacketHelper.SableDeviceEntry> results) {
        if (activeInstance != null) activeInstance.mergeSableResults(results);
    }
    /** No-op: settings editing via native UI.
     *  Settings are edited through the device-specific screens opened by
     *  {@link #openBlockUI()}, not through this terminal directly.
     *
     *  空操作：设置通过原生界面编辑。
     *  设置编辑是通过 {@link #openBlockUI()} 打开的各设备专属界面进行的，
     *  而非直接通过本终端。 */
    public static void onSettingsResponse(BlockPos pos, byte[] nbt) {}

    // ── State ──
    // ── 状态字段 ──

    /** The player who opened this terminal / 打开此终端的玩家 */
    private final Player player;
    /** Minecraft client instance for rendering and screen management /
     *  Minecraft 客户端实例，用于渲染和屏幕管理 */
    private final Minecraft mc = Minecraft.getInstance();

    // Scan configuration / 扫描配置
    /** Current scan range in blocks (1–128) / 当前扫描范围（格，1–128） */
    private int scanRange;
    /** Text field widget for entering the scan range / 输入扫描范围的文本框控件 */
    private EditBox rangeInput;
    /** 设备搜索框：按自定义名 / 类型名 / 坐标过滤设备（不区分大小写）；平面上命中高亮、其余变暗。
     *  Device search box: filters by custom name / type name / coordinates (case-insensitive);
     *  on the plane the matches are highlighted and the rest dimmed. */
    private EditBox searchInput;
    /** Persisted scan range across screen open/close cycles / 跨屏幕开关周期持久化的扫描范围 */
    private static int savedScanRange = 16;
    /** 面板占屏幕的比例（宽高同值）。适配缩放跟着平面高度走，面板越大扫描区在屏上越大。
     *  The panel's share of the screen (width and height alike). The fit zoom follows the plane's
     *  height, so a larger panel means a larger scan square on screen. */
    static final double PANEL_SHARE = 0.92;

    private static int panelSize(int screenPx) { return (int)(screenPx * PANEL_SHARE); }

    /** 面板宽封顶在「面板高 + 40」：适配缩放跟着平面高度走，再宽也只是在扫描区两侧留空白，
     *  反而稀释操作区的占比（2026-12-19 实机反馈「操作窗口占比小」）；留 40px 给标题栏里的输入行。
     *  The panel width is capped at "panel height + 40": the fit zoom follows the plane's height,
     *  so extra width only leaves dead space beside the scan square and dilutes the operating area's
     *  share (live feedback 2026-12-19); the 40px host the input row in the title bar.
     *  @param w screen width / 屏幕宽
     *  @param h screen height / 屏幕高 */
    static int panelWidth(int w, int h) { return Math.min(panelSize(w), panelSize(h) + 40); }

    /** The 2D plane view: camera, selection, rendering and input of the plane area. Its state
     *  lives with this screen, so the view resumes after returning from a device editor.
     *  2D 平面视图：平面区域的相机、选中、渲染与输入。状态随本屏幕存活，
     *  从设备编辑器返回后原样接续。 */
    private final TerminalPlaneView plane = new TerminalPlaneView();
    /** Bumps once per rescan (local scan or Sable merge): cache key of the derived plane data.
     *  每重扫一次（本地扫描或 Sable 合并）加一：平面派生数据的缓存键。 */
    private int devicesVersion;
    /** Bumps once per search-box text change: cache key of the filter and the search coupling.
     *  搜索框文本每变化一次加一：过滤缓存与搜索联动的版本号。 */
    private int queryVersion;
    private String lastSearchText = "";
    private String queryCache = "";
    /** Filter cache: rebuilt only when the query or the device list changes (the old list
     *  re-filtered — toLowerCase plus coordinate strings for every device — every frame).
     *  过滤缓存：只在关键词或设备列表变化时重算（旧列表每帧对全部设备 toLowerCase + 拼坐标串）。 */
    private int filterDevicesVersion = -1, filterQueryVersion = -1;
    private List<DeviceEntry> filterCache = new ArrayList<>();

    /** Discovered devices (local + Sable merged) / 已发现的设备（本地 + Sable 合并） */
    private List<DeviceEntry> devices = new ArrayList<>();
    /** Whether a re-scan is needed (triggered by movement or range change) /
     *  是否需要重新扫描（由移动或范围变化触发） */
    private boolean needsRescan = true;
    private boolean pendingSableScan;
    // 跨多次打开终端共用额度，给网络抖动预留一个突发名额。服务端限流仍独立生效。
    // Share the budget across terminal openings, reserving one burst slot for jitter. The server still enforces its limit.
    private static final ScanBudget SCAN_BUDGET = new ScanBudget();

    static final class ScanBudget {
        private static final C2SPacketRateGuard.Policy POLICY = C2SPacketRateGuard.SCAN_SABLE;
        private static final int CAPACITY = Math.max(1, POLICY.burstTokens() - 1);
        private double tokens = CAPACITY;
        private long lastNanos;

        boolean tryAcquire(long now) {
            double elapsed = Math.max(0L, now - lastNanos) / 1_000_000_000.0;
            lastNanos = now;
            tokens = Math.min(CAPACITY, tokens + elapsed * POLICY.refillPerSecond());
            if (tokens < 1.0) return false;
            tokens--;
            return true;
        }
    }

    /** Player's position at the last scan, used to detect movement /
     *  上次扫描时玩家的位置，用于检测移动 */
    private double lastScanX, lastScanY, lastScanZ;
    /** Manhattan-distance-like threshold in blocks before auto-rescan triggers.
     *  Uses sum of absolute deltas (dx+dy+dz) rather than Euclidean distance
     *  for cheaper per-tick computation.
     *
     *  触发自动重新扫描的类曼哈顿距离阈值（格）。
     *  使用绝对差值之和（dx+dy+dz）而非欧几里得距离，以降低每 tick 的计算开销。 */
    private static final double MOVE_THRESHOLD = 3.0;

    // Editing state — populated when the player clicks "Edit" on a device /
    // 编辑状态 — 当玩家点击设备上的"编辑"时填充
    /** Position of the block entity currently being edited /
     *  当前正在编辑的方块实体的位置 */
    private BlockPos editingPos;
    /** Whether the device being edited is a Sable (wireless) device /
     *  正在编辑的设备是否为 Sable（无线）设备 */
    private boolean editingSable = false;
    /** The BlockEntity class of the device being edited /
     *  正在编辑的设备的 BlockEntity 类 */
    private Class<?> editingBeClass;

    /**
     * Immutable record holding metadata about a discovered device.
     *
     * 不可变记录，保存已发现设备的元数据。
     *
     * @param pos          for a local device its world position; for a Sable device the position
     *                    in the sub-level's own coordinate space (what the device screens take)
     *                    本地设备为世界坐标；Sable 设备为子层级本地坐标（打开设备界面用）
     * @param name         display name (localized) / 显示名称（已本地化）
     * @param beClass      built-in BE class or HostGraphView for addons / 内置方块实体类或附属的 HostGraphView
     * @param sable        whether discovered via Sable network (wireless) /
     *                     是否通过 Sable 网络（无线）发现
     * @param sableDistance distance in meters if Sable, -1 otherwise /
     *                      Sable 设备时表示距离（米），否则为 -1
     * @param subLevelId   sub-level ID for Sable devices (0 = not Sable) /
     *                     Sable 设备的子关卡 ID（0 表示非 Sable）
     * @param worldPos     the device's world position, where the plane plots it (equals
     *                    {@code pos} for local devices)
     *                    设备的世界坐标，平面据此落点（本地设备等于 {@code pos}）
     */
    record DeviceEntry(BlockPos pos, String name, Class<?> beClass, boolean sable, float sableDistance, long subLevelId,
                       BlockPos worldPos) {
        /** Convenience constructor for local (non-Sable) devices.
         *  本地（非 Sable）设备的便捷构造器。 */
        DeviceEntry(BlockPos pos, String name, Class<?> beClass) {
            this(pos, name, beClass, false, -1, 0, pos);
        }

        /** Identity that survives a rescan: two scans of the same device yield the same key.
         *  重扫后不变的身份：同一设备两次扫描得到同一个键。 */
        DeviceKey key() { return new DeviceKey(pos, subLevelId); }

        /** Match on the display name or the world coordinates, in either the "x y z" or the
         *  displayed "x, y, z" form ({@code lowerQuery} is already lower-cased).
         *  按显示名或世界坐标匹配；坐标支持 "x y z" 与界面显示的 "x, y, z" 两种写法。 */
        boolean matches(String lowerQuery) {
            if (name.toLowerCase(Locale.ROOT).contains(lowerQuery)) return true;
            return (worldPos.getX() + " " + worldPos.getY() + " " + worldPos.getZ()).contains(lowerQuery)
                || (worldPos.getX() + ", " + worldPos.getY() + ", " + worldPos.getZ()).contains(lowerQuery);
        }
    }

    /** 设备的身份键：位置 + 子关卡 ID。 / A device's identity: position plus sub-level ID. */
    record DeviceKey(BlockPos pos, long subLevelId) {}

    /**
     * Constructs a new Portable Terminal screen.
     *
     * 构造一个新的便携终端界面。
     *
     * @param player the player who opened the terminal / 打开终端的玩家
     */
    public PortableTerminalScreen(Player player) {
        super(Component.translatable("gui.create_schematic_compute.terminal.title"));
        this.player = player;
        scanRange = savedScanRange;
        // Capture initial position so movement detection works from frame 0
        // 捕获初始位置，使移动检测从第一帧起生效
        lastScanX = player.getX(); lastScanY = player.getY(); lastScanZ = player.getZ();
    }

    /**
     * Initializes the screen: creates the range input widget, registers this
     * instance as the active terminal, and triggers the initial scan if needed.
     *
     * 初始化界面：创建范围输入控件，将自身注册为活动终端实例，并在需要时触发初次扫描。
     */
    @Override protected void init() {
        super.init();
        activeInstance = this;
        rangeInput = new EditBox(mc.font, 0, 0, 36, 14, Component.literal("R"));
        rangeInput.setValue(String.valueOf(scanRange));
        // Only allow up to 3 digits to keep the value in a valid range (1–128)
        // 只允许最多 3 位数字，使值保持在有效范围（1–128）内
        rangeInput.setFilter(s -> s.matches("\\d{0,3}"));
        addRenderableWidget(rangeInput);
        if (searchInput == null) {
            searchInput = new EditBox(mc.font, 0, 0, 120, 14, Component.literal(""));
            searchInput.setMaxLength(32);
        }
        // rebuildWidgets（设备返回 / 窗口 resize）会清空 children：仅守卫创建会让旧实例
        // 留在事件分发树外——渲染路径仍手动绘制它（看似正常）而点击/键盘永不可达，
        // 所以保留实例（跨重建保住已输入文本）之外必须无条件重挂。
        // rebuildWidgets (returning from a device editor, window resize) clears children:
        // guarding creation alone leaves the old instance outside the dispatch tree - still
        // drawn every frame (the render path renders it manually) yet never clickable.
        // Keep the instance (typed text survives rebuilds) but re-add it unconditionally.
        addRenderableWidget(searchInput);
        if (needsRescan) scanNearbyBlocks();
    }

    /**
     * Called when the screen is closed. Persists the current scan range and
     * clears the active instance reference so network handlers don't deliver
     * stale results.
     *
     * 界面关闭时调用。持久化当前扫描范围并清除活动实例引用，
     * 防止网络处理器向已关闭的界面投递过期的结果。
     */
    @Override public void onClose() {
        savedScanRange = scanRange;
        activeInstance = null;
        super.onClose();
    }

    /**
     * Called every client tick. Checks whether the player has moved far enough
     * to warrant a re-scan.
     *
     * 每客户端 tick 调用。检查玩家是否移动了足够远的距离以触发重新扫描。
     */
    @Override public void tick() {
        syncQueryVersion();
        // Use Manhattan-like sum of deltas for cheap per-tick movement detection
        // 使用曼哈顿式的差值之和，以较低开销进行每 tick 移动检测
        double dx = Math.abs(player.getX() - lastScanX);
        double dy = Math.abs(player.getY() - lastScanY);
        double dz = Math.abs(player.getZ() - lastScanZ);
        if (dx + dy + dz > MOVE_THRESHOLD) needsRescan = true;
        if (needsRescan) scanNearbyBlocks();
        // 移动、改范围和返回编辑器可能连续触发重扫，只发最新一次。
        // Coalesce movement, range edits and returning from the editor into the latest request.
        if (pendingSableScan && SCAN_BUDGET.tryAcquire(System.nanoTime())) {
            PacketDistributor.sendToServer(new ScanSablePacket(player.blockPosition(), scanRange));
            pendingSableScan = false;
        }
    }

    // ── Scanning ──
    // ── 扫描逻辑 ──

    /**
     * Performs a local block scan within the configured range, then queues a
     * {@link ScanSablePacket} to the server to discover wireless devices.
     *
     * <p>The local scan enumerates the loaded chunks overlapping the scan
     * cube and walks each chunk's block-entity map, filtering entries to the
     * cube — O(chunks + block entities), not O(r^3) per-block probing.
     * Results are sorted with Sable devices first (by distance), then local
     * devices by squared distance.
     *
     * 在配置范围内执行本地方块扫描，然后排队发送
     * {@link ScanSablePacket} 以发现无线设备。
     *
     * <p>本地扫描枚举与扫描立方体相交的已加载区块并遍历其方块实体表，
     * 逐轴过滤到立方体内——成本为 O(区块数 + BE 数)，而非 O(r^3) 的逐格探测。
     * 结果按 Sable 设备优先（按距离排序），然后按本地设备的距离平方排序。
     */
    private void scanNearbyBlocks() {
        // init 与首个 tick 共用一次扫描。结构结果由新回包整批替换，等待期间保留上次命中。
        // Share one scan between init and the first tick. Keep Sable hits until the new response replaces them.
        needsRescan = false;
        lastScanX = player.getX(); lastScanY = player.getY(); lastScanZ = player.getZ();
        pendingSableScan = true;
        devices.removeIf(d -> !d.sable);
        Level level = player.level();
        BlockPos playerPos = player.blockPosition();
        int r = scanRange;
        // 按已加载区块枚举，而非逐格探测：旧实现遍历 (2r+1)³ 立方体逐格调 getBlockEntity，
        // r=128 时 ≈1697 万次同步调用占满渲染线程一整帧（开屏卡帧）。方块实体只存在于
        // 已加载区块，从区块 BE 表反向枚举结果集相同而成本为区块数级（r=128 约 289 次查找）。
        // Enumerate loaded chunks instead of probing every position: the old triple loop
        // issued (2r+1)^3 getBlockEntity calls (≈17M at r=128), stalling one whole frame
        // on open. Block entities only exist in loaded chunks, so walking each chunk's BE
        // map yields the identical result set at chunk-count cost (~289 lookups at r=128).
        int minCX = (playerPos.getX() - r) >> 4, maxCX = (playerPos.getX() + r) >> 4;
        int minCZ = (playerPos.getZ() - r) >> 4, maxCZ = (playerPos.getZ() + r) >> 4;
        for (int cx = minCX; cx <= maxCX; cx++)
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var e : chunk.getBlockEntities().entrySet()) {
                    BlockPos p = e.getKey();
                    // 区块可能只与扫描立方体部分相交，BE 仍需逐轴过滤
                    // A chunk may only partially overlap the cube, so filter per axis
                    if (Math.abs(p.getX() - playerPos.getX()) > r
                        || Math.abs(p.getY() - playerPos.getY()) > r
                        || Math.abs(p.getZ() - playerPos.getZ()) > r) continue;
                    BlockEntity be = e.getValue();
                    var gbe = GraphBlockEntities.resolve(be);
                    if (gbe != null) {
                        // 类型名恒显示（其他玩家据此知道设备原本是什么方块），
                        // 自定义名（编辑器顶栏设置）跟在后面；类型名去掉格式化代码（§.）。
                        // 格式必须与服务端 Sable 扫描（SablePacketHelper.deviceDisplayName）一致。
                        // The block type name always shows (other players can tell what the
                        // device originally was), with the custom name (editor top bar)
                        // following; formatting codes (§.) stripped from the type name.
                        // Must mirror the server Sable scan (SablePacketHelper.deviceDisplayName).
                        String custom = gbe.getCustomName();
                        String type = I18n.get(be.getBlockState().getBlock().getDescriptionId()).replaceAll("§.", "");
                        String name = SablePacketHelper.formatDeviceDisplay(type, custom);
                        // 附属的类名可能含 Sensor 等内置路由关键字。
                        // An addon's class name may contain a built-in route key such as Sensor.
                        devices.add(new DeviceEntry(p.immutable(), name, gbe == be ? be.getClass() : HostGraphView.class));
                    }
                }
            }
        // Sort: Sable devices first (by distance), local devices by squared distance.
        // Sable distances are synthesized by the server and may be -1 for local entries.
        // 排序：Sable 设备优先（按距离），本地设备按距离平方排序。
        // Sable 距离由服务器合成，本地条目的 sableDistance 为 -1。
        devices.sort(Comparator.comparingDouble(d ->
            d.sable ? d.sableDistance * d.sableDistance : d.pos.distSqr(playerPos)));
        devicesVersion++;
    }

    /** 搜索框的关键词（已去空白、转小写）；搜索框尚未创建时为空串。随 {@link #syncQueryVersion}
     *  更新，渲染每帧读取不产生新字符串。
     *  The search-box query (trimmed, lower-cased); empty while the box does not exist yet.
     *  Updated by {@link #syncQueryVersion}, so the per-frame read allocates nothing. */
    private String queryText() { return queryCache; }

    /** 关键词版本号：搜索框文本与上次看到的不同就加一，同时刷新关键词缓存（渲染与 tick 都会查）。
     *  Query version: bumps whenever the search-box text differs from the last one seen and
     *  refreshes the query cache (checked from both render and tick). */
    private void syncQueryVersion() {
        String text = searchInput == null ? "" : searchInput.getValue();
        if (!text.equals(lastSearchText)) {
            lastSearchText = text;
            queryCache = text.trim().toLowerCase(Locale.ROOT);
            queryVersion++;
        }
    }

    /** 按搜索框内容过滤设备列表（自定义名 / 类型名 / 坐标，不区分大小写；空查询返回全部）。
     *  结果按「关键词版本 + 设备列表版本」缓存，只在两者变化时重算——平面的渲染、搜索联动与
     *  键盘切换都读这同一份缓存。
     *  Filter the device list by the search box (custom name / type name / coordinates,
     *  case-insensitive; an empty query returns everything). Cached by "query version +
     *  device-list version" and recomputed only when either changes — the plane's rendering,
     *  search coupling and keyboard cycling all read this one cache. */
    private List<DeviceEntry> filteredDevices() {
        String q = queryText();
        if (filterDevicesVersion != devicesVersion || filterQueryVersion != queryVersion) {
            List<DeviceEntry> out = new ArrayList<>();
            if (!q.isEmpty()) for (var d : devices) if (d.matches(q)) out.add(d);
            filterCache = out;
            filterDevicesVersion = devicesVersion;
            filterQueryVersion = queryVersion;
        }
        return q.isEmpty() ? devices : filterCache;
    }

    /**
     * Merges Sable network scan results into the device list.
     * Removes all previously known Sable entries, then inserts the fresh results.
     *
     * 将 Sable 网络扫描结果合并到设备列表中。
     * 移除所有之前已知的 Sable 条目，然后插入新的结果。
     *
     * @param results list of Sable device entries from the server /
     *                来自服务器的 Sable 设备条目列表
     */
    private void mergeSableResults(List<SablePacketHelper.SableDeviceEntry> results) {
        // Remove all old Sable entries before inserting fresh ones —
        // the server always sends the complete set, not a delta.
        // 在插入新条目前移除所有旧的 Sable 条目 —
        // 服务器总是发送完整集合，而非增量更新。
        devices.removeIf(d -> d.sable);
        for (var se : results) {
            DeviceEntry device = fromSable(se, pos -> {
                var be = player.level().getBlockEntity(pos);
                return be != null && be.getClass().getSimpleName().equals(se.beClassName())
                    && !(be instanceof GraphBlockEntity) && GraphBlockEntities.resolve(be) != null;
            });
            if (device != null) {
                devices.add(device);
            } else {
                // 未识别的设备类不得静默丢弃 —— 服务端明明扫到了，列表却没有，排查成本极高
                // （变速器/齿轮箱就因此从结构列表里消失了很久）。
                // Never silently drop unrecognized device classes — the server scanned them,
                // yet they vanish from the list with no trace (the transmission/gearbox were
                // missing from structure lists for a long time because of this).
                LOGGER.warn("PortableTerminal: unknown Sable device class '{}' at {} skipped",
                    se.beClassName(), se.localPos());
            }
        }
        BlockPos playerPos = player.blockPosition();
        devices.sort(Comparator.comparingDouble(d ->
            d.sable ? d.sableDistance * d.sableDistance : d.pos.distSqr(playerPos)));
        devicesVersion++;
    }

    /** 按结构坐标识别设备，按世界坐标定位。 / Resolve devices in the plot, place them in the world. */
    static DeviceEntry fromSable(SablePacketHelper.SableDeviceEntry se, Predicate<BlockPos> boundHost) {
        String name = se.name();
        String hostType = se.hostDescriptionId();
        Class<?> cls;
        if (hostType != null) {
            // 服务端已确认绑定，不必等待结构区块到达。编辑时仍按实际方块复核。
            // The server verified the binding. List it before plot chunks arrive and recheck on edit.
            cls = HostGraphView.class;
            name = SablePacketHelper.formatDeviceDisplay(I18n.get(hostType).replaceAll("§.", ""), name);
        } else {
            cls = resolveBeClass(se.beClassName());
            // 仅有类名的回包须能在结构坐标找到已绑定宿主，绝不按包内类名加载类。
            // Class-only replies need a bound host at the plot address. Never load a class by packet name.
            if (cls == null && boundHost.test(se.localPos())) cls = HostGraphView.class;
            if (cls == null) return null;
        }
        return new DeviceEntry(se.localPos(), name, cls, true, se.distance(), se.subLevelId(), se.worldPos());
    }

    /**
     * Resolves a BlockEntity class name (as sent over the network) to its
     * concrete {@link Class} reference.
     *
     * <p>Sable-specific class names end with "Sable" to distinguish wireless
     * variants; the suffix is stripped before matching.
     *
     * 将通过网络发送的 BlockEntity 类名解析为具体的 {@link Class} 引用。
     *
     * <p>Sable 特定的类名以 "Sable" 结尾以区分无线变体；
     * 匹配前会先去掉此后缀。
     *
     * @param name the class name from the packet / 来自数据包的类名
     * @return the resolved class, or null if unrecognized / 解析后的类，无法识别则返回 null
     */
    /** 包内可见供回归测试锁定覆盖（新设备漏配会导致结构列表静默丢设备）。
     *  Package-visible so a regression test can lock coverage (a missing entry makes
     *  new devices silently vanish from structure lists). */
    static Class<?> resolveBeClass(String name) {
        // null 防护：包/存档里缺类名时不能 NPE（String 操作与 switch 都会炸）。
        // Null guard: a missing class name must not NPE (both the String ops and the switch would).
        if (name == null || name.isEmpty()) return null;
        // Strip "Sable" suffix for wireless variants so they map to the same BE class
        // 去掉无线变体的 "Sable" 后缀，使其映射到相同的 BE 类
        if (name.endsWith("Sable")) name = name.substring(0, name.length() - 5);
        return switch (name) {
            case "BlueprintBlockEntity"       -> BlueprintBlockEntity.class;
            case "ProgramComputerBlockEntity" -> ProgramComputerBlockEntity.class;
            case "SpeedProxyBlockEntity"      -> SpeedProxyBlockEntity.class;
            case "SensorBlockEntity"          -> SensorBlockEntity.class;
            case "ControlSeatBlockEntity"     -> ControlSeatBlockEntity.class;
            case "MonitorBlockEntity"         -> MonitorBlockEntity.class;
            case "RadarBlockEntity"           -> RadarBlockEntity.class;
            case "ProgrammableTransmissionBlockEntity" -> ProgrammableTransmissionBlockEntity.class;
            case "CncGearboxBlockEntity"      -> CncGearboxBlockEntity.class;
            case "KineticGaugeBlockEntity"    -> KineticGaugeBlockEntity.class;
            default -> null;
        };
    }

    // ── Rendering ──
    // ── 渲染逻辑 ──

    /**
     * Main render entry point: the panel (title bar doubling as the input row, close button) and
     * the two text boxes, then the 2D plane area through {@link TerminalPlaneView}.
     *
     * 主渲染入口：面板（标题栏兼作输入行、关闭钮）与两个文本框，然后平面区域交给
     * {@link TerminalPlaneView}。
     *
     * @param g  the GuiGraphics context / GuiGraphics 绘图上下文
     * @param mx mouse X in screen coordinates / 屏幕坐标下的鼠标 X
     * @param my mouse Y in screen coordinates / 屏幕坐标下的鼠标 Y
     * @param pt partial tick delta for smooth animations / 部分 tick 增量，用于平滑动画
     */
    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        int w = width, h = height;
        int cw = panelWidth(w, h), ch = panelSize(h);
        int cx = (w - cw) / 2, cy = (h - ch) / 2;
        TerminalPlaneView.Layout layout = TerminalPlaneView.layout(cx, cy, cw, ch,
            TerminalPlaneView.headingLabelW(mc.font), mc.font.width(I18n.get("gui.create_schematic_compute.terminal.range")));

        // Semi-transparent backdrop dims the world behind the panel
        // 半透明背景遮罩将面板背后的世界变暗
        g.fill(0, 0, w, h, 0xAA000000);
        // Panel body — dark warm brown / 面板主体 — 深暖棕色
        g.fill(cx, cy, cx + cw, cy + ch, NodeRenderer.PBG());
        // Panel border — gold-brown outline / 面板边框 — 金棕色轮廓
        g.renderOutline(cx, cy, cw, ch, NodeRenderer.CSB());

        // Title bar — slightly lighter warm tone; it doubles as the input row
        // 标题栏 — 稍亮的暖色调；同时充当输入行
        g.fill(cx + 2, cy + 2, cx + cw - 2, cy + 20, NodeRenderer.PHT());
        // Title text — gold bold, taking only the width the layout spares (dropped on a narrow bar)
        // 标题文字 — 金色粗体，只用布局让出的宽度（窄栏下不显示）
        if (layout.titleW() > 0)
            g.drawString(mc.font, mc.font.plainSubstrByWidth("§6§l" + title.getString(), layout.titleW()), cx + 6, cy + 7, 0xFFFFFFFF);

        // Close button (X) — top-right corner of the panel / 关闭按钮 (X) — 面板右上角
        int closeX = cx + cw - 18, closeY = cy + 2;
        g.fill(closeX, closeY, closeX + 16, closeY + 16, 0xFF4A3028);
        g.renderOutline(closeX, closeY, 16, 16, 0xFF8B5333);
        g.drawString(mc.font, "§cX", closeX + 5, closeY + 4, 0xFFFFFFFF);

        // Range input — in the title bar, right of the title / 范围输入 — 在标题栏内、标题右侧
        g.drawString(mc.font, "§7" + I18n.get("gui.create_schematic_compute.terminal.range") + ":", layout.rangeX(), cy + 7, 0xFFCCCCCC);
        rangeInput.setX(layout.rangeInputX()); rangeInput.setY(cy + 5); rangeInput.setWidth(44);
        rangeInput.render(g, mx, my, pt);
        // Parse the text field value each frame — cheap for a 3-char string.
        // If valid and changed, update scanRange and flag a rescan.
        // 每帧解析文本框的值 — 3 个字符的字符串开销很小。
        // 如果有效且已更改，则更新 scanRange 并标记需要重新扫描。
        try { int v = Integer.parseInt(rangeInput.getValue()); if (v >= 1 && v <= 128 && v != scanRange) { scanRange = v; needsRescan = true; } } catch (NumberFormatException ignored) {}

        // Search input — in the title bar too, left of the heading / recenter buttons. The plane
        // view owns their shared geometry, so the box never runs under the buttons.
        // 搜索框 — 同在标题栏内，朝向钮与「回到玩家」钮的左侧。几何由平面视图统一给出，不会压到按钮。
        syncQueryVersion();
        searchInput.setX(layout.searchX()); searchInput.setY(cy + 5); searchInput.setWidth(layout.searchW());
        searchInput.render(g, mx, my, pt);

        // The plane area: grid, markers, labels, detail card, legend and the two buttons.
        // 平面区域：网格、标记、标签、详情卡、图例与两枚按钮。
        plane.render(g, mx, my, this, layout, w, h);
    }

    // ── Input ──
    // ── 输入处理 ──

    /**
     * Handles a left-click: the close button first, then the plane area (its buttons, markers,
     * a pan start); anything else goes to the text boxes.
     *
     * 处理左键点击：先关闭按钮，再平面区域（按钮、标记、平移起点）；其余交给文本框。
     *
     * @param mx  mouse X in screen coordinates / 屏幕坐标下的鼠标 X
     * @param my  mouse Y in screen coordinates / 屏幕坐标下的鼠标 Y
     * @param btn mouse button index (0 = left) / 鼠标按键索引（0 = 左键）
     * @return true if the click was consumed / 点击被消费则返回 true
     */
    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        // Only handle left-clicks; pass other buttons to super
        // 只处理左键点击；其他按键传递给父类
        if (btn != 0) return super.mouseClicked(mx, my, btn);
        int cw = panelWidth(width, height), ch = panelSize(height);
        int cx = (width - cw) / 2, cy = (height - ch) / 2;

        // Close button hit test / 关闭按钮命中测试
        if (mx >= cx + cw - 18 && mx <= cx + cw - 2 && my >= cy + 2 && my <= cy + 18) {
            onClose(); return true;
        }
        if (plane.mouseClicked(mx, my, btn, this)) return true;
        return super.mouseClicked(mx, my, btn);
    }

    /**
     * Plane panning (a press on empty space that moved past the threshold); otherwise the text
     * boxes' own drag handling.
     *
     * 平面平移（空白处按下并拖过阈值）；否则交给文本框自己的拖拽处理。
     */
    @Override
    public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (plane.mouseDragged(mx, my, this)) return true;
        return super.mouseDragged(mx, my, btn, dx, dy);
    }

    /**
     * Ends a plane pan; a click in place on empty space clears the selection.
     *
     * 结束平面平移；空白处原地点击则取消选中。
     */
    @Override
    public boolean mouseReleased(double mx, double my, int btn) {
        if (plane.mouseReleased()) return true;
        return super.mouseReleased(mx, my, btn);
    }

    /**
     * The wheel over the plane zooms it about the cursor; elsewhere it is left alone.
     *
     * 平面内滚轮以光标为锚缩放；平面外不处理。
     *
     * @param sx horizontal scroll amount (unused) / 水平滚动量（未使用）
     * @param sy vertical scroll amount — positive = up (zoom in) / 垂直滚动量 — 正 = 上滚（放大）
     * @return true if the wheel was consumed / 滚轮被消费则返回 true
     */
    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (plane.mouseScrolled(mx, my, sy, this)) return true;
        return super.mouseScrolled(mx, my, sx, sy);
    }

    /**
     * Handles key presses. ESC closes the screen (unfocusing a focused search box first).
     * ↑/↓ and Enter belong to the plane view (cycling the selection, opening it) and are taken
     * before the text boxes, so they work while the search box is focused.
     *
     * 处理按键。ESC 关闭界面（搜索框聚焦时先失焦）。↑/↓ 与回车归平面视图（切换选中、打开），
     * 先于文本框取用——搜索框聚焦时同样有效。
     *
     * @param key the GLFW key code / GLFW 按键码
     * @return true if the key was handled / 按键被处理则返回 true
     */
    @Override
    public boolean keyPressed(int key, int sc, int mod) {
        // 搜索框聚焦时 ESC 只失焦不关屏 / while the search box is focused, ESC
        // unfocuses it instead of closing the screen
        if (searchInput != null && searchInput.isFocused() && key == 256) {
            searchInput.setFocused(false); return true;
        }
        if (key == 256) { onClose(); return true; }
        if (plane.keyPressed(key, this)) return true;
        return super.keyPressed(key, sc, mod);
    }

    // ── Plane view host / 平面视图宿主 ──

    @Override public List<DeviceEntry> devices() { return devices; }
    /** 关键词非空时返回命中子集，否则 null（视图据此区分「有关键词」与「无关键词」）。
     *  The matching subset while a query is active, else null (how the view tells "query" from
     *  "no query"). */
    @Override public List<DeviceEntry> matches() { return queryText().isEmpty() ? null : filteredDevices(); }
    @Override public int devicesVersion() { return devicesVersion; }
    @Override public int queryVersion() { return queryVersion; }
    @Override public BlockPos playerPos() { return player.blockPosition(); }
    @Override public double playerYaw() { return player.getYRot(); }
    @Override public int scanRange() { return scanRange; }
    @Override public Font font() { return mc.font; }
    @Override public void open(DeviceEntry dev) { requestEdit(dev); }
    /** AR 弹出：服务端召唤/找回面板后回 {@code ArPanelOpenPacket} 开交互屏（方案 D2）。
     *  AR pop-up: the server summons or re-finds the panel, then {@code ArPanelOpenPacket}
     *  opens the interaction screen (plan D2). */
    @Override public void openAr(DeviceEntry dev) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
            new io.github.y15173334444.create_schematic_compute.network.ArPanelSummonPacket(dev.pos));
    }


    // ── Native UI ──
    // ── 原生界面打开逻辑 ──

    /**
     * Records which device the player wants to edit, then opens its native UI.
     *
     * 记录玩家想要编辑的设备，然后打开其原生界面。
     *
     * @param dev the device entry selected by the player / 玩家选择的设备条目
     */
    private void requestEdit(DeviceEntry dev) {
        editingPos = dev.pos;
        editingSable = dev.sable;
        editingBeClass = dev.beClass();
        openBlockUI();
    }

    /**
     * Instantiates the appropriate screen for the selected BlockEntity type
     * and wraps it in a {@link TerminalWrapper} so that closing the inner
     * screen returns the player to this terminal.
     *
     * <p>Each device type has its own screen and menu pair. The simple class
     * name is matched via substring containment so that Sable variants
     * (whose names end with "Sable") still route correctly.
     *
     * 为选中的 BlockEntity 类型实例化对应的界面，
     * 并将其包裹在 {@link TerminalWrapper} 中，
     * 使关闭内部界面后玩家回到此终端。
     *
     * <p>每种设备类型有各自的屏幕/菜单对。通过子串包含来匹配简类名，
     * 使 Sable 变体（类名以 "Sable" 结尾）也能正确路由。
     */
    /** 终端「编辑」按钮的路由表：BE 简单类名 → 命中子串（顺序敏感，先专后泛）。
     *  为什么顺序敏感："ProgrammableTransmissionBlockEntity" 同时包含 "Transmission" 与
     *  "Program" —— 历史上它被 "Program" 抢先命中而错路由到程序计算机界面，齿轮箱则
     *  完全无命中而静默不打开；两分支已补齐，判定收敛到本表并由单测锁定覆盖与歧义。
     *  Terminal edit-button routing table: BE simple name → matched substring
     *  (order-sensitive, specific before generic). "ProgrammableTransmissionBlockEntity"
     *  contains BOTH "Transmission" and "Program" — it used to be captured by "Program"
     *  and mis-routed to the program-computer screen, while the CNC gearbox matched
     *  nothing and silently failed to open. Both branches are now present; the decision
     *  lives in this table, locked by a unit test for coverage and ambiguity. */
    static final String[] ROUTE_KEYS = {
        "Monitor", "Radar", "Blueprint", "Transmission", "Program",
        "CncGearbox", "ControlSeat", "Sensor", "SpeedProxy", "KineticGauge" };

    /** 返回设备类名应命中的路由键；无命中返回 null（openBlockUI 静默放弃）。
     *  Returns the route key for a device class name, or null when nothing matches. */
    static String routeKey(String beSimpleName) {
        for (var k : ROUTE_KEYS) if (beSimpleName.contains(k)) return k;
        return null;
    }

    private void openBlockUI() {
        if (editingBeClass == null || editingPos == null) return;
        // **先判 null 再 switch**：Java 对 String 做 switch 时，选择子为 null 会直接 NPE，
        // `default -> null` 分支根本来不及执行（2026-09-13 实测崩溃：便携终端里点动力传感器，
        // 它实现了 GraphBlockEntity 因而出现在列表里，却当时还没进路由表）。
        // Null-check BEFORE the switch: a String switch on a null selector throws NPE and the
        // `default` branch never runs (crash report 2026-09-13 — clicking the kinetic gauge in the
        // terminal: it implements GraphBlockEntity so it is listed, but had no route key yet).
        String key = routeKey(editingBeClass.getSimpleName());
        Screen inner = null;
        if (key != null) {
        inner = switch (key) {
            case "Monitor"    -> new MonitorScreen(editingPos);
            case "Radar"      -> new RadarScreen(editingPos);
            case "Blueprint"  -> new BlueprintScreen(editingPos);
            case "Transmission" -> new TransmissionScreen(editingPos);
            case "Program"    -> new ProgramComputerScreen(editingPos);
            case "CncGearbox" -> new CncGearboxScreen(editingPos);
            case "ControlSeat" -> new ControlSeatScreen(editingPos);
            case "Sensor"     -> new SensorScreen(editingPos);
            case "SpeedProxy" -> new SpeedProxyScreen(editingPos);
            case "KineticGauge" -> new KineticGaugeScreen(editingPos);
            default -> null;
        };
        } else {
            // 宿主套件（波 2）默认路由：未进路由表、但经 resolver 解析到套件适配器的
            // 第三方宿主 → 泛用图屏。封掉「列表在、点开静默无效」事故族（2026-09-13
            // 动力传感器 NPE 同族）；判定 = BE 本体不是 GraphBlockEntity 而解析命中
            // 适配器（本模组自有宿主全在路由表内，命中不了路由键的自有宿主维持静默
            // 放弃——先专后泛不变）。
            // Host-suite (wave 2) default route: a third-party host with no route-key
            // entry that still resolves to a suite adapter opens the generic graph
            // screen. This seals the "listed but silently does nothing" accident family
            // (the 2026-09-13 kinetic-gauge NPE family); the discriminator is a raw BE
            // that is NOT a GraphBlockEntity yet resolves to an adapter (this mod's own
            // hosts all have routes; an unrouteable own host keeps the silent give-up —
            // specific before generic, unchanged).
            var raw = mc.level != null && editingPos != null
                ? mc.level.getBlockEntity(editingPos) : null;
            if (raw != null && !(raw instanceof GraphBlockEntity)
                && GraphBlockEntities.resolve(raw) != null) {
                inner = new HostGraphScreen(editingPos);
            }
        }
        if (inner == null) return;

        // Store reference for re-opening terminal after the inner screen closes
        // 保存引用，以便内部界面关闭后重新打开终端
        final Screen terminalScreen = this;
        final Screen innerScreen = inner;

        mc.setScreen(new TerminalWrapper(inner, terminalScreen));
    }

    /** Wrapper screen that delegates to an inner GraphEditor.Host.
     *  Implements HostWrapper so {@link io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor#getActiveHost()}
     *  can find the inner host for collaboration features.
     *
     *  <p>When the player presses ESC or the inner screen closes naturally,
     *  this wrapper restores the terminal screen rather than returning to
     *  the game world.
     *
     *  包装屏幕，将操作委托给内部的 GraphEditor.Host。
     *  实现 HostWrapper 使 {@link io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor#getActiveHost()}
     *  能够找到内部宿主以支持协作功能。
     *
     *  <p>当玩家按 ESC 或内部界面自然关闭时，此包装器恢复终端界面而非返回游戏世界。 */
    private class TerminalWrapper extends Screen implements HostWrapper {
        /** The device-specific screen being wrapped / 被包装的设备专属界面 */
        private final Screen inner;
        /** Reference back to the terminal screen for restoration / 反向引用终端界面以用于恢复 */
        private final Screen terminal;

        /**
         * @param inner    the device-specific screen to delegate to / 要委托给的设备专属界面
         * @param terminal the terminal screen to restore on close / 关闭时要恢复的终端界面
         */
        TerminalWrapper(Screen inner, Screen terminal) {
            super(inner.getTitle());
            this.inner = inner;
            this.terminal = terminal;
            this.minecraft = mc;
        }
        // 内屏只有上屏时加入一次。窗口 resize 只重跑 init。
        // Join once on display. A window resize only repeats init.
        @Override public void added() { super.added(); inner.added(); }
        @Override protected void init() { inner.init(minecraft, width, height); }
        @Override public void tick() { inner.tick(); }
        @Override public void render(GuiGraphics g, int mx, int my, float pt) { inner.render(g, mx, my, pt); }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { inner.renderBackground(g, mx, my, pt); }
        @Override public boolean mouseClicked(double mx, double my, int btn) { return inner.mouseClicked(mx, my, btn) || super.mouseClicked(mx, my, btn); }
        @Override public boolean mouseReleased(double mx, double my, int btn) { return inner.mouseReleased(mx, my, btn); }
        @Override public void mouseMoved(double mx, double my) { inner.mouseMoved(mx, my); }
        @Override public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) { return inner.mouseDragged(mx, my, btn, dx, dy); }
        @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) { return inner.mouseScrolled(mx, my, sx, sy); }
        /** 窗口尺寸变化：内层图编辑器屏正在跑性能测试时先作废（否则测量几何被换掉而
         *  本轮继续跑）；取消 = 恢复内层用户图 / 相机 / 缩放。
         *  On a window resize, first void a running perf test of the inner graph-editor
         *  screen (otherwise the measurement geometry is swapped while the round keeps
         *  running); cancel restores the inner user graph / camera / zoom. */
        @Override public void resize(Minecraft mc, int w, int h) {
            if (inner instanceof AbstractGraphScreen ags) ags.cancelPerfTestIfRunning();
            super.resize(mc, w, h);
        }
        @Override public boolean keyPressed(int key, int sc, int mod) {
            // ESC — try inner screen first; if it doesn't handle it, close the wrapper
            // ESC — 先尝试内部界面；如果它不处理，则关闭包装器
            if (key == 256 && inner.keyPressed(key, sc, mod)) return true;
            if (key == 256) { onClose(); return true; }
            return inner.keyPressed(key, sc, mod);
        }
        @Override public boolean keyReleased(int key, int sc, int mod) { return inner.keyReleased(key, sc, mod); }
        @Override public boolean charTyped(char ch, int mod) { return inner.charTyped(ch, mod); }
        /**
         * When the inner screen closes, restore the terminal screen and flag a
         * rescan so the device list reflects any changes made.
         *
         * 当内部界面关闭时，恢复终端界面并标记需要重新扫描，
         * 使设备列表反映出所做的任何更改。
         */
        @Override public void onClose() {
            inner.onClose();
            // 等待回执时保持包装屏，内屏真正关闭后由 removed() 恢复终端。
            // Keep routing receipts to the inner screen. Its eventual close restores the terminal via removed().
            if (mc.screen == this) return;
            if (activeInstance != null) {
                needsRescan = true;
                mc.setScreen(terminal);
            }
        }
        /**
         * Called when the screen is removed from the display stack (e.g. window
         * resize triggers a screen rebuild). Restores the terminal screen on the
         * next tick, preserving mouse position.
         *
         * 当屏幕从显示栈中移除时调用（例如窗口大小调整触发了屏幕重建）。
         * 在下一 tick 恢复终端界面，同时保留鼠标位置。
         */
        @Override public void removed() {
            inner.removed();
            if (activeInstance != null) {
                needsRescan = true;
                double mx = mc.mouseHandler.xpos();
                double my = mc.mouseHandler.ypos();
                // Defer screen restoration by one tick — setting screen during
                // removed() can conflict with Minecraft's screen lifecycle.
                // 延迟一 tick 恢复界面 — 在 removed() 中设置屏幕可能与
                // Minecraft 的屏幕生命周期冲突。
                mc.tell(() -> {
                    if (mc.screen == null) {
                        mc.setScreen(activeInstance);
                        // Restore cursor position so mouse doesn't jump
                        // 恢复光标位置，避免鼠标跳动
                        org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), mx, my);
                    }
                });
            }
        }
        /** Terminal wrapper does not pause the game / 终端包装器不暂停游戏 */
        @Override public boolean isPauseScreen() { return false; }
        /** Returns the inner screen for GraphEditor unwrapping /
         *  返回内部界面供 GraphEditor 解包 */
        @Override public Screen getInnerScreen() { return inner; }
    }
}
