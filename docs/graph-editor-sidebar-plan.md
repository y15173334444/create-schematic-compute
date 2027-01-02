# 图编辑器侧边栏计划 / Graph Editor Sidebar Plan — 已并入 main / Merged into main

> **状态**：第十二轮起在 main 上推进（2026-11-22 由 `csc-gui-sandbox` 合入，起点 7b994f10），
> 主图实际施工轮次以本文件拍板条目为准；起草于 2026-11-20。
> 设计以用户手绘草图 + 逐轮拍板为准；本文只做机制级记录，行号不作锚点。
> ✅ **监视器双页签方案已确认**：现行布局见 §三，测试口径见[渲染性能方案](graph-editor-render-performance-plan.md#36-测量配套工具--measurement-companion-tools) §3.6。
> **Status**: landing on main since round 12 (merged from `csc-gui-sandbox` on 2026-11-22 at
> 7b994f10); the rulings below are the record of what shipped. Drafted 2026-11-20. The design
> follows the user's hand-drawn sketch plus the round-by-round rulings; this note is
> mechanism-level only — line numbers are never anchors here.

---

## 一、目标 / Goal

把图界面散着的工具「东西」全部收进**右缘侧边栏**，画布占满其余空间；
玩家高频三键 **[X] 关闭 · [编译] · [运行/停止]** 留在外面。
Tuck every scattered tool of the graph UI into a **right-edge sidebar**, leaving the
canvas to fill the rest; the three high-frequency buttons **[X] close · [compile] ·
[run/stop]** stay outside.

## 二、用户拍板 / Rulings

1. **收进范围**：除 [X][编译][运行] 三键外，其余工具全部收进侧边栏。
   *Scope*: everything except [X][compile][run] goes into the sidebar.
2. **设置去向**：设置入口进侧边栏，指南/颜色/键位/预算四 tab 面板**保留整屏**。
   *Settings*: the entry moves into the sidebar; the four-tab panel screen stays a
   full screen.
3. **（第二轮）顶栏整条收起**：图名编辑、子图返回、封装模式标识全部收进侧边栏「图」板块；
   [X][编译][运行] 贴左上角留外面（拍板 1 的高频三键口径不变）。
   *(Round 2) The top bar goes away entirely*: the graph-name edit, sub-graph Back and
   the encapsulation-mode indicator move into the sidebar's "Graph" section; the
   [X][compile][run] buttons hug the top-left corner (ruling 1's three-key carve-out
   stands).
4. **（第三轮）工具板块解散**：网格吸附 / 工具栏置底 / 封装导入导出 三选项改为图标条
   **直控图标**（一键切换，不再开面板）；图标条改**自制像素图标**（不用字形/符号），
   最上方常驻**展开/收起按钮**。
   *(Round 3) The Tools section is dissolved*: grid snap / bottom toolbar / encap IO
   become **direct toggle icons on the rail** (one click, no panel); the rail switches
   to **self-drawn pixel icons** (no glyphs or symbols) with a permanent
   **expand/collapse button at the very top**.
5. **（第四轮）展开钮改文字签 + 图标重绘**：最上方按钮换成竖排文字「展开侧栏 / 收起侧栏」；
   全部图标按 16×16 手绘位图重绘（节点库=框+加号、图=两节点连线、书签=绸带、
   网格吸附=三横三纵、工具栏置底=下箭头+底条、封装=文件夹、设置=八齿齿轮）。
   *(Round 4) Text tab for expand + redrawn icons*: the top button becomes a vertical
   text tab "展开侧栏 / 收起侧栏"; every icon is redrawn as a hand-authored 16×16
   bitmap (node library = frame + plus, graph = two linked nodes, bookmark = ribbon,
   grid snap = three-by-three grid, bottom toolbar = down arrow over a bar, encap =
   folder, settings = eight-tooth gear).
6. **（第五轮）封装入口改占位面板**：文件夹图标不再一键弹导入/导出对话框，改为展开
   侧栏「文件」面板（最初叫「封装」，因文件系统扩到图级而改名）：新建图 / 导入 / 导出
   三行按钮 + 撤销、重做并排一行（沿用 `editorkeys.undo/redo` 的词）；五个按钮
   **暂不接行为**，等导入导出文件系统重做后填实。
   *(Round 5) The encap entry becomes a placeholder panel*: the folder icon no longer
   fires the import/export dialog in one click; it opens a sidebar "Files" panel with
   three stacked buttons (new graph / import / export) plus undo and redo side by side
   (reusing the `editorkeys.undo/redo` wording). All five buttons are **inert** for now,
   to be wired once the import/export file system is redone.

7. **（第六轮）点击回弹 + 单浮窗口径**：图标条每一项（含展开文字签）按下时朝画布弹出 4px
   再回位、同时提亮（170ms 正弦曲线）；打开任一板块或书签浮窗前先收起其它浮窗，
   同屏只留一个侧栏浮窗（书签面板原先是独立开关，可与板块同时开着）。
   *(Round 6) Press bounce + one flyout at a time*: every rail item (the expand text tab
   included) pops 4px toward the canvas and settles back while brightening (a 170ms sine
   curve); opening any section or the bookmark flyout first closes the others, so only one
   sidebar flyout is on screen (the bookmark panel used to toggle independently and could
   stay open beside a section).

8. **（第七轮）展开侧栏＝图标条宽度开关**：顶部那行不再开合面板，而是让图标条向左延伸一点，
   让每个图标右侧露出文字；板块仍由各自图标开合。收起态顶部仍是竖排「展开侧栏」，
   展开态变成「chevron + 收起侧栏」一行。
   *(Round 7) "Expand" is the rail's width toggle*: the top row no longer opens panels; it
   widens the rail leftwards so every label shows beside its icon, while sections still
   open from their own icons. Collapsed, the top row stays the stacked "展开侧栏"; expanded,
   it becomes a single "chevron + 收起侧栏" row.

9. **（第八轮）工具栏位置由图标反馈 + 浮窗贴顶**：控制 [X][编译][运行] 三键位置的图标改
   **双态**——条在顶 = 顶部横条 + 上箭头，条在底 = 底部横条 + 下箭头；文字同步报位置
   （工具栏置顶 / 工具栏置底）；不再常亮，高亮只留点击那一下的回弹闪亮。侧栏打开的浮窗
   默认**贴顶**（书签面板原先挂在右下角，改为从顶部排起）。
   *(Round 8) The toolbar icon reports position + flyouts hug the top*: the icon that moves
   the [X][compile][run] cluster is now **two-state** — top bar + up arrow when the cluster
   sits on top, bottom bar + down arrow when it sits at the bottom; the label reports the
   same position (top toolbar / bottom toolbar); it no longer stays lit, the highlight is
   just the click bounce. Sidebar flyouts **hug the top** by default (the
   bookmark panel used to hang off the bottom-right corner).

10. **（第九轮）浮窗弹出动画**：侧栏打开的每个浮窗（图板块、文件面板、钉住的节点库、
    书签面板）打开时**从图标条底下滑出**——起始整窗藏在图标条后（其余部分在屏幕外），
    170ms ease-out 三次曲线滑到就位，与按压回弹同时长；**关闭不动画**（即时消失）。
    偏移量进各浮窗的几何单源（图/文件面板的 `panelRect`、书签的 `panelX`、节点库在
    屏幕钳制**之后**施加的平移参数），渲染、裁剪与命中一起动；四个浮窗共用一口钟。
    *(Round 9) Flyout pop animation*: every sidebar flyout (Graph section, Files panel,
    pinned node library, bookmark panel) now **slides out from under the rail** when
    opened — starting fully hidden behind the rail (the rest off-screen), easing to its
    resting spot over 170ms with an ease-out cubic, the same duration as the press
    bounce; **closing does not animate** (it vanishes instantly). The offset lives in
    each flyout's geometry single source (the graph/files `panelRect`, the bookmarks'
    `panelX`, and the node library's translation parameter applied **after** its screen
    clamp) so drawing, scissoring and hit-testing move together; the four flyouts share
    one clock.

11. **（第十轮）性能监视器进侧栏**：图标条新增**监视器图标**（心电脉冲线，文件面板之后、
    设置沉底之前），打开**只读全高面板**：帧率（FPS · 帧间隔 ms）、帧率走势（250ms 一格、
    46 格 ≈ 11.5 秒的像素条状图，最新一格全亮；满格**动态封顶**——随窗口峰值上浮，向上取到
    常见刷新率阶梯 30/60/75/90/120/144/165/240/…，封顶值显示在走势行右侧）、内存（MB 数值 +
    占用条）、当前图节点数 / 连线数 / 缩放百分比。面板打开期间才采样；弹出动画与单浮窗口径
    同其余板块。
    *(Round 10) A performance monitor joins the sidebar*: the rail gains a **monitor icon**
    (an ECG pulse line, after the files panel and before the docked settings) opening a
    **read-only full-height panel**: FPS (with frame-time ms), an FPS trend as pixel bars
    (one 250ms bucket each, 46 buckets ≈ 11.5s, the latest bucket fully lit; the full
    scale is **dynamically capped** — it floats with the window's peak, rounded up to the
    common refresh-rate ladder 30/60/75/90/120/144/165/240/…, the cap shown right of the
    trend label), memory (MB value + usage bar), and the current graph's node / wire
    counts plus the zoom percentage. Sampling accrues only while the panel is open; the
    pop animation and the one-flyout discipline match the other sections.

12. **（第十一轮）终端控制台进侧栏**：图标条新增**终端图标**（窗框 + 提示符，监视器之后、
    设置沉底之前），打开**加宽全高面板**（300px，比其余板块宽——输出行要宽度）：输出区镜像
    客户端收到的**聊天与系统消息**（命令反馈、加入/退出提示都在内，`ClientChatReceivedEvent`
    一并接住，环形缓冲 200 行全局共享），新行沉底、滚轮翻历史、超宽截断；底部**输入行**
    （EditBox，夺焦时其余编辑框让位）：Enter 提交走原版语义（`sendChat`——`/` 开头即命令，
    命令反馈经系统消息回流到输出区；无 `/` 的文本作为聊天发出），Esc 失焦，点画布失焦。
    弹出动画与单浮窗口径同其余板块。
    *(Round 11) A terminal console joins the sidebar*: the rail gains a **terminal icon**
    (window frame + prompt, after the monitor and before the docked settings) opening a
    **wider full-height panel** (300px — wider than the other sections; output lines want
    width): the output area mirrors the **chat and system messages** the client receives
    (command feedback and join/leave notices included, all caught by the single
    `ClientChatReceivedEvent`, a 200-line ring buffer shared globally), newest at the
    bottom, wheel through history, overlong lines truncated; the **input row** at the
    bottom (an EditBox; on focus all other edit boxes yield): Enter submits with vanilla
    semantics (`sendChat` — a "/" prefix sends a command whose feedback flows back as
    system messages, text without "/" goes out as chat), Esc blurs, clicking the canvas
    blurs. The pop animation and the one-flyout discipline match the other sections.

13. **（第十二轮）`/` 控制台整体搬进终端面板、`/` 开台键退役**：终端面板＝CSC 控制台——
    输出区只显示 CSC 命令回执（本地回显 `> cmd` + 服务端响应行，400 行环、滚轮翻历史、
    超宽截断），输入行 trim 后**原样**发服务端（`ConsoleQueryPacket`，客户端零文法；
    `help`/`stale`/`topo`/`ring`/`bus`/`hosts`）；原聊天/系统消息镜像（`SidebarConsoleFeed`）
    与原版 `sendChat` 玩家输入一并退役。原以 `/` 开台的独立模态叠加层退役：面板只从图标条
    终端图标开，开面板即聚焦输入行（点面板任意位置也聚焦），Esc / 点画布失焦；聚焦态吞掉
    全部按键（聚焦输入框优先，含拦住 Screen 的 ESC 关屏），失焦态一律放行；首次聚焦出一次
    `help` 提示，提交后等待标记照旧。
    *(Round 12) The "/" console moves wholly into the terminal panel; the "/" opener retires*:
    the terminal panel **is** the CSC console — the output area shows CSC command replies only
    (local echo `> cmd` + server response lines, a 400-line ring, wheel through history,
    overlong lines truncated), and the input row sends the trimmed text **verbatim** to the
    server (`ConsoleQueryPacket`, zero grammar client-side; `help`/`stale`/`topo`/`ring`/`bus`/
    `hosts`). The chat/system mirror (`SidebarConsoleFeed`) and the vanilla `sendChat` player
    input both retire. The modal "/"-opened overlay retires too: the panel opens only from the
    rail's terminal icon, opening it focuses the input row (any click inside the panel focuses
    it as well), Esc / a canvas click blurs; while focused every key is swallowed (a focused
    input beats the rest of the guard chain, Screen's ESC close included) and while blurred
    everything passes; the first focus prints the `help` hint once and the awaiting marker
    stays as before.

14. **（第十三轮）性能监视器内建「性能测试」运镜版自动测试（F10 退役）**：性能监视器面板底部
    新增「性能测试」按钮——点击进入约 **40 秒**的「游戏内置 benchmark」式一轮：4 段连续运镜，
    每段 **1.2s 预热 + 8s 测量 + 0.6s 过渡**（淡出 → 黑场换场 → 淡入；末段测完即结束，不播
    收尾过渡）。镜头顺序：近景巡航 256 @ 1.0→0.5、中景穿行 512 @ 0.5→1.0、全景俯瞰
    1024 @ 1.0→0.25、回航收尾 1024 @ 0.25→1.0；相机沿节点海**持续平移**（三角波、恒定速度，
    每段 2 个横向往返 + 纵向斜向漂移），缩放按 **smoothstep** 连续推拉——除段间 0.6s 黑场
    过渡（相机冻结）外无静止画面；换场在黑场中点完成，换场后立即按新章起点相机应用（淡入帧与
    WARMUP 首帧共用同一相机，唯一跳变在 alpha≈1 的换场帧）。
    **面向观看 / 录屏**：运行中**隐藏右侧侧栏、[X]/编译/运行 三键与各宿主屏自带工具栏/面板**，
    只留屏幕顶部 HUD 条（3 行：标题 / 第几段 / 镜头名 / 节点与缩放 / 进度条 / 剩余时间 /
    实时 FPS / 实时读数（FPS + **1% low** + 帧时间均值·峰值））与**左下角独立的帧率走势小窗**
    （约 172×80，自带背板 + 描边 + 标题/满格刻度；监视器同款**细高**条形图：46 格 × 250ms
    ≈ 11.5 秒、**56px 高细条**、**格间连续无暗缝**、历史格暗 / 最新一格全亮，并**叠加 1% low
    蓝条**（当前 1% low FPS 横贯走势区的蓝色细条 + 蓝色数值标签），满格动态阶梯
    30/60/75/90/120/144/165/240/320/480/640/960）；每段开始时屏幕中央出约 1.2s 的大字镜头
    字幕，段间黑场过渡；HUD、走势小窗与黑场都在 canvas 计时之后绘制、不计入 canvas（走势图
    每帧 ~46 次 fill 与监视器同价，只进帧时间样本）。结束后侧栏监视器面板显示**评分卡**：4 行章节结果（段 / FPS / **1%低** /
    avg / p95 / 画布，6 列、段列收窄到约 34px）+ 汇总卡（两列三行：平均 FPS / **1% low**；
    p95 / 最差段；canvas 平均 / 帧样本）+ 环境行 +「复制结果（TSV）」（**12 列**：shot /
    nodes / zoom_start / zoom_end / frames / fps / **low1_fps** / avg_ms / p95_ms / max_ms /
    canvas_avg_ms / canvas_p95_ms）+「返回监视」；同一份同时落 `[PerfBench]` 日志（环境行 +
    汇总行含 `low1=` + 表头 + 4 行 TSV）。**1% low = 最差 1% 帧的平均帧耗时取倒数**（不是第
    99 百分位单帧）。场景建在
    **独立临时图**上：不修改用户的客户端图、不发任何**图编辑 op**（在场心跳等非图数据包照旧；
    图 op 出口另有运行期硬守卫，拦下的 op 在恢复后重放），服务端权威图完全不受影响；测试结束
    （或取消）恢复相机与缩放并切回用户图（开测前落定未提交草稿、清理临时 UI）。测试中锁输入
    （含各宿主屏子类的工具栏 / 面板覆盖路径、Win32 捏合手势），点击全部吞掉——**Esc 是唯一
    取消入口**（侧栏隐藏期间面板按钮不可达）；窗口 resize / 屏被移出显示栈 / 关屏自动取消。
    开测前面板给出前置条件警告行（VSync 关、帧率设无限；两条同时成立合并成一行）；失焦提示
    不在该行，改为跑完后评分卡第二行 + 日志 warn。原 F10 手工场景生成器与其键位退役，F9 采样
    叠加层保留。
    canvas 口径：运行期无侧栏、HUD 不计入，比上一版（面板打开观测）更接近 F9「面板关闭」口径，
    但与 F10 时代静态 10s 读数不可直接对比（运镜本身有平移 / 推拉开销）——**同版本内 A/B 对比
    才有效**。
    *(Round 13) The monitor panel gains a built-in cinematic "Performance Test" auto-runner
    (retiring F10)*: a button at the bottom of the performance monitor panel starts a
    game-benchmark-style round of roughly **40 seconds** — four shots in a row, each **1.2s
    warm-up + 8s measurement + 0.6s transition** (fade out → black swap → fade in; the last
    shot ends right after its measurement). Shot order: near cruise 256 @ 1.0→0.5, mid cruise
    512 @ 0.5→1.0, overview 1024 @ 1.0→0.25, pull-back 1024 @ 0.25→1.0; the camera **keeps
    panning** across the node field (a constant-speed triangular wave with two horizontal round
    trips and a diagonal vertical drift per shot) while zoom pushes continuously via
    **smoothstep** — no frame is static outside the 0.6s inter-shot black fade (camera frozen);
    the swap completes at the fade midpoint and the next shot's start camera applies right
    after, so the fade-in and the WARMUP first frame share one camera and the only jump is at
    the alpha≈1 swap frame. **Built for watching / recording**: the right sidebar, the
    [X]/compile/run trio and every host screen's own toolbar/settings panel are hidden while
    running, leaving a top HUD bar (three rows: title / shot i of n / shot name / nodes and zoom /
    progress bar / time left / live FPS / live readout with FPS + **1% low** + frame-time
    mean·peak) plus a **standalone bottom-left FPS-trend window** (~172×80, own backdrop +
    outline + title/cap): the monitor's **tall/narrow** chart — 46 × 250ms ≈ 11.5s,
    **56px-tall narrow bars**, contiguous (no seams), older buckets dim and the newest fully lit,
    overlaid with the **blue 1% low bar** (a blue strip at the current 1% low FPS across the chart
    plus a blue value label), the dynamic
    30/60/75/90/120/144/165/240/320/480/640/960 full-scale ladder — visually a second window,
    not a row inside the top bar; a large shot title
    appears at the centre of each shot for ~1.2s and black fades cover the inter-shot swaps;
    neither the HUD, the trend window nor the fade is counted towards canvas (all are drawn
    after the canvas timer), and the chart's ~46 fills per frame are the monitor's own cost —
    frame-time samples only. Afterwards the monitor panel shows a **scorecard**: four chapter rows
    (shot / FPS / **1% low** / avg / p95 / canvas, six columns, the shot column narrowed to
    ~34px) plus a summary card (three two-column rows: average FPS / **1% low**; p95 / worst
    shot; average canvas / frame samples), an environment row and a "copy results (TSV)"
    button (**12 columns**: shot / nodes / zoom_start / zoom_end / frames / fps / low1_fps /
    avg_ms / p95_ms / max_ms / canvas_avg_ms / canvas_p95_ms) with a "back to monitor" button;
    the same table goes to the `[PerfBench]` log (environment row + summary row carrying
    low1= + header + four TSV rows). **1% low** = the reciprocal of the mean frame time of the
    worst 1% of frames (not the 99th-percentile single frame). Scenes are built on a
    **separate temporary graph**:
    the user's client graph is untouched, **no graph-edit op** leaves the client (presence
    heartbeats and other non-graph packets are unchanged; the graph-op outlet also has a
    runtime hard guard, and ops stopped there are replayed after restore) and the
    server-authoritative graph is unaffected; finishing or cancelling restores the camera and
    zoom and switches back to the user graph (pending drafts are committed and transient UI
    cleared first). Input is locked while testing (subclass host screens' toolbar/panel
    override paths and the Win32 pinch gesture included) and every click is swallowed — **Esc
    is the only cancel entry** (the sidebar is hidden during the run, so its panel button is
    unreachable); a window resize, the screen being removed from the display stack or closing
    the screen cancels automatically. The idle precondition warning row covers VSync off and
    unlimited frame rate, merging into one line when both hold; the lost-focus note is not in
    that row — it appears in the scorecard's second warning row and as a log warning. The old
    F10 manual scene generator and its keybinding retire (the F9 sampling HUD stays). Canvas
    caliber: no sidebar during the run and the HUD is not counted — closer to F9's
    panel-closed caliber than the previous version, but not directly comparable with the
    F10-era static 10s readings (the cinematic itself adds pan/push cost); only same-version
    A/B comparisons are valid.

15. **（第十四轮）评分卡升级为全面报告页**：跑完后的结果页从「评分卡」升级为「全面报告页」
    ——**单页可滚动**：内容超出视口（动作区上方）时滚轮 ±30px 翻阅 + 右缘 2px 细滚动条，
    动作区（复制 TSV + 警告）钉在面板底缘不随滚动；旧「矮窗回退紧凑布局」路径删除，任何
    窗口高度都能读全版（报告内容无命中面、滚动只平移渲染；几何仍是渲染与命中同源）。
    自上而下：**评级行**（全局 1% low 分档：≥144
    极佳 / ≥120 优秀 / ≥60 流畅 / ≥30 吃力 / <30 卡顿——1% low 决定手感，评级锚它；彩色 ★ 词，
    放得下时右侧带「最差段 X」）→ **帧时间分布直方图**（全局样本 16 桶线性 0→maxMs、34px 高
    纵向条形，中位 / p99 两条竖刻度 + 底行数值；空样本只画轴）→ **章节表两行化**（数字行 =
    段 / FPS / 1%低 / avg / p95 / 画布 6 列不变；走势条行 = FPS 比例彩条（满格 =
    fpsHistogramCap(各段峰值)，≥120 绿 / ≥60 浅绿 / ≥30 黄 / <30 红）+ 1% low 蓝刻度（与
    走势窗同色））→ **每段走势**（`min(24, frames)` 等计数字桶迷你条形、行内峰值归一、历史
    桶暗最新桶亮）→ **汇总卡 5 行**（平均 FPS / 1% low；p50 / p99；抖动 σ / 卡顿帧；canvas
    平均 / canvas p95；最差段 FPS / 帧样本）→ 复制 TSV（**16 列** = 原 12 列 + `p50_ms`
    `p99_ms` `jitter_ms` `hitches`）+ 双警告行（全版下动作区钉在面板底缘）。**新指标口径**：
    p50 / p99 = 最近秩（与 p95 同族）；抖动 σ = 帧耗时总体标准差；卡顿帧 = 帧耗时 > 2×中位
    （机器自适应阈值）；走势桶 = 按帧序等计数切桶、桶内平均帧耗时取倒数。`summary()` 加脏
    标记缓存（按样本数失效），完成态每帧读汇总不再重排全样本；日志汇总行同步追加
    `p50=/p99=/jitter=/hitches=/canvasP95=/rating=`。
    *(Round 14) The scorecard becomes a full report page*: the finished page upgrades from the
    plain scorecard to a **single scrollable full report** — when the content overflows the
    viewport (above the action block) the wheel reviews it in ±30px steps plus a thin 2px
    right-edge scrollbar, and the action block (TSV copy + warnings) stays pinned to the panel
    bottom; the legacy compact-fallback path is gone and every window height reads the whole
    report (the report content has no hit faces, scrolling only translates the render; the
    geometry is still render+hit single-source). Top-down: a
    **rating row** (global 1% low banded ≥144 excellent / ≥120 great / ≥60 good / ≥30 strained /
    <30 stuttering — the rating anchors the 1% low because it is the feel metric; a coloured ★
    word with "worst shot X" on the right when it fits) → a **frame-time histogram** (global
    samples, 16 linear buckets 0→maxMs, 34px-tall bars, median / p99 tick lines plus a value
    row; axis only with no samples) → the **chapter table in two-line rows** (numeric line =
    shot / FPS / 1% low / avg / p95 / canvas unchanged; bar line = an FPS proportional colour
    bar (full scale = fpsHistogramCap(peak chapter FPS), ≥120 green / ≥60 light green / ≥30
    yellow / <30 red) with the 1% low blue tick, same colour as the trend window) → **per-shot
    trend strips** (`min(24, frames)` equal-count buckets, peak-normalised per row, older dim /
    newest bright) → a **five-row summary card** (avg FPS / 1% low; p50 / p99; jitter σ /
    hitches; canvas mean / canvas p95; worst-shot FPS / frame samples) → copy TSV (**16
    columns** = the 12 plus `p50_ms` `p99_ms` `jitter_ms` `hitches`) + the two warning rows
    (in the full layout the action block pins to the panel bottom). **Metric calibers**: p50 /
    p99 = nearest rank (the p95 family); jitter σ = the population stddev of frame durations;
    hitches = frames over **2× the median** (machine-adaptive); trend buckets = equal-count
    slices in frame order, each the reciprocal of its mean frame duration. `summary()` gained
    a dirty-flag cache (invalidated by sample count) so per-frame finished-state reads stop
    re-sorting; the log summary line appends `p50=/p99=/jitter=/hitches=/canvasP95=/rating=`.

16. **（第十五轮）监视器改为固定双页签**：第十三、十四轮保留为迭代记录；「返回监视」由
    「实时监控 / 测试报告」两个常驻页签替代。切页不触发测试；开测和重测仍是显式动作。
    现行布局、完成态与取消语义见 §三，运镜和测试口径不变。

17. **[封装导航](encapsulation-io-pin-types.md#进入和退出封装)** 更新第 1、3 条。进入子图时导航替换主图的三个按钮，侧栏保持原状。「方块」面板的返回按钮仍可用。

## 三、布局机制 / Layout mechanics

- **图标条（常驻）**：右缘竖条，宽约 22px，**自制像素图标**（16×16 手绘位图 +
  悬停提示，不用字形/符号）。自上而下：展开/收起文字签、节点库、方块、书签、
  网格吸附、工具栏置底、文件面板、性能监视器、终端，设置沉底。
  *Icon rail (permanent)*: a vertical strip on the right edge, ~22px wide, with
  **self-drawn pixel icons** (hand-authored 16×16 bitmaps + hover tips; no glyphs or
  symbols). Top to bottom: expand/collapse text tab, node library, Block, bookmarks,
  grid snap, bottom toolbar, files panel, performance monitor, terminal; settings docked at the bottom.
- **图标条翻页**：高度不足时，功能图标按可用高度分页，左右箭头位于设置上方，首尾页禁用对应方向；
  高度足够时隐藏箭头。展开/收起与设置不参与翻页，已打开的面板不受影响。
  *Rail pagination*: when the icons do not fit vertically, arrows above Settings page through
  them. The arrows disappear when all icons fit; the width toggle, Settings, and open panel stay put.
- **展开侧栏**：最上方那一行是**图标条本身的宽度开关**，不是板块开关——收起态 22px 纯图标、
  那一行显示竖排「展开侧栏」；展开态图标条向左延伸（图标 16 + 间距 + 当前语言最长标签 +
  留白，实测宽度），每个图标右侧露出文字，那一行变成「chevron + 收起侧栏」。点击只换宽度。
  *Expand the rail*: the top row is the **rail's own width toggle**, not a section toggle —
  collapsed it is a 22px icon-only strip whose top row reads the stacked "展开侧栏";
  expanded the rail grows leftwards (icon 16 + gap + the widest label in the current
  language + padding, measured live) so every label shows beside its icon, and the top
  row becomes "chevron + 收起侧栏". Clicking only swaps the width.
- **板块面板**：节点库 / 图 / 文件各自由图标开合，面板自图标条左侧展开（宽 200px），
  同屏只开一个板块；再点同一图标或换开别的即替换。面板打开时图标条宽度不随之变化。
  *Section panels*: node library / graph / files each open from their own icon; the panel
  unfolds leftwards from the rail (200px wide), one section at a time — clicking the same
  icon again or another icon replaces it. Opening a panel does not change the rail width.
- **性能监视器**：全高面板顶部常驻同宽的「实时监控 / 测试报告」页签。面板宽取 **280 GUI px**
  与**图标轨左侧可用宽度的 60%** 中较小者；这是监视器专用规则，不改变其他面板宽度。
  - **实时监控**：大号 FPS 读数、帧率走势、内存；开测按钮固定在底部。
  - **测试报告**：没有完成结果时显示空态；测试完成自动切到本页，两页可随时切换而不重跑。
    评级、汇总优先展示；章节和图表位于裁剪到视口的滚动区，底部固定「复制结果（TSV）」与「重测」。
  - **取消**：重测取消时提示已取消，保留上次完整报告快照（含当次环境和图表）；没有完成快照时
    报告仍为空态。约 40 秒的四段运镜、运行 HUD、输入锁及既有取消入口不变，完成或取消均恢复
    相机、缩放与用户图。
- **直控图标**：网格吸附、工具栏置底直接在图标条上切换。网格吸附用点亮表示开关；
  工具栏位置改由图标双态（条在顶 / 条在底）表达，不留常亮。
  *Direct icons*: grid snap and the toolbar position toggle straight from the rail.
  Grid snap lights up while on; the toolbar position is carried by the icon's two states
  (bar on top / bar at the bottom) with no steady highlight.
- **工具栏**在主图显示 [X][编译][运行]，在子图显示「← 主图」、封装编号和节点数量。两者共用左上角或左下角的位置设置。
  *Toolbar* shows [X][compile][run] in the main graph. In a subgraph it shows a back button, the encapsulation ID and the node count. Both use the same top-left or bottom-left setting.
- **顶栏**已整条退役，侧栏「方块」面板保留图名编辑、子图返回和模式标识，22px 高度归还画布。
  `TOP_BAR_H` 常量保留给仍按顶条高度定位工具栏的宿主屏（功放电脑 / 音响），图编辑器自身不再引用它排版；
  最后一个自带顶条的表面——全息显示器显示布局模式——已于 2026-12-12 随显示器侧栏线退役。
  Retiring the full-width top bar returns 22px to the canvas. The Block panel retains
  the name field, back button and mode indicator. The `TOP_BAR_H` constant stays
  for host screens that still offset their toolbar by the strip (amplifier computer / speaker);
  the graph editor no longer lays itself out against it. The last surface with a top strip of
  its own — the monitor's display-layout mode — retired on 2026-12-12 with the monitor sidebar line.

## 四、板块 / Sections

| 板块 Section | 内容 Contents | 来源 Source |
|---|---|---|
| 节点库 Node library | 节点预览磁贴 + 分类列表 + 搜索 + 双列 + 滚动（在面板体内渲染） | `NodeAddMenu`（预览磁贴；锚点改面板矩形）；拖动建点 = `NodeLibraryDrag` |
| 方块 Block | 主图可编辑图名，子图显示模式标识和返回按钮。进入子图时保持原有面板状态。 | 原顶栏整条 |
| 书签 Bookmarks | 视角书签面板（图标条单动作，面板体沿用自身几何） | `GraphViewBookmarks` |
| 设置 Settings | 单动作：打开设置整屏 | 原顶栏设置按钮 |
| 文件（占位）Files | 新建图 / 导入 / 导出 / 撤销 / 重做；按钮暂不接行为 | 原封装导入导出动作 |
| 直控 Rail toggles | 网格吸附、工具栏置底——原「工具」板块解散 | 原工具栏/右下角逐个搬入 |

- 添加节点的右键弹出路径**保留**（CONTEXT_MENU 弹窗照旧）；侧边栏只是常驻新家。
  The right-click add-menu popup stays as-is; the sidebar is its new permanent home.
- 侧栏节点库条目是**节点预览磁贴**（缩小版本体 + 名称标签）；右键/画布召唤的浮动添加菜单
  仍是紧凑文字列表（同一套搜索/分类/滚动，两种呈现由 `NodeAddMenu` 的 `previews` 开关选择）。
  从磁贴**拖到画布**落点，节点绕
  **光标下的抓取点**从预览尺寸缩放到画布尺寸（首帧与虚影重合，抓取点留在光标下），并带一圈
  放大淡出的虚影；拖回侧栏取消。磁贴上单击（不拖）仍落**可见画布中心**（浮窗左侧空档的中点、
  半高）；浮动菜单的点击落点仍是鼠标处，拖出同样可用。节点库展开时面板外点击归还画布，
  拖动/框选照常。
  The sidebar library's entries are **node preview tiles** (a small body plus a name label);
  the right-click / canvas-summoned floating add menu stays a compact text list (the same
  search/categories/scroll; the `previews` switch on `NodeAddMenu` picks the presentation).
  Dragging a tile onto the canvas drops the node, which scales about the
  **grabbed point under the cursor** from
  the preview size to the canvas size (frame 0 coincides with the ghost, the grabbed point stays
  under the cursor) with an expanding, fading puff; dropping back on the sidebar cancels. A click
  (no drag) on a tile still lands at the **centre of the visible canvas** (midway of the free gap
  left of the flyout, half height); the floating menu's click point stays the cursor, and dragging
  out of it works the same. While the library is open, outside-panel clicks fall through to the
  canvas, so node drags and box-select keep working.
- 热栏选物品、颜色拾取等**上下文弹层**不是「东西」，本轮不动（`/` 控制台已搬进侧栏终端
  面板，见第十二轮）。
  Context popups (the per-node hotbar picker, colour picker) are not "things" — untouched
  this round (the `/` console already moved into the sidebar terminal panel, round 12).

## 五、几何与路由约束 / Geometry & routing constraints

- 图标条与面板的矩形**单一来源**计算，渲染与点击命中同用（命中几何漂移教训）。
  The rail and panel rects come from **one** geometry source used by both render and
  hit-testing (the wire-hit geometry-drift lesson).
- 侧边栏命中优先于画布/节点点击；展开面板打开时不吃画布拖拽。
  Sidebar hits beat canvas/node clicks; while the panel is open it does not leak
  canvas drags.
- 指针在性能监视器面板内时，滚轮由面板消费（报告内容可滚时用于翻阅，即使不能滚也不穿透画布）；
  面板外按原路径处理。
- 主题色继续走 `EditorTheme`/`NodeRenderer` 色板单源。
  Theme colours stay on the `EditorTheme`/`NodeRenderer` single source.

## 六、本轮不做 / Out of scope this round

- 面板拖宽、多板块并排、悬停自动展开/收起。
  Drag-resize, side-by-side sections, hover-to-expand.
- 设置四 tab 内容入栏；监视器图层/设置面板、雷达工具栏等宿主专属面板入栏。
  Settings tabs into the rail; host-specific panels (monitor layers/settings, radar
  toolbar) into the rail.

## 七、开放项 / Open items

- 书签面板体并入侧栏面板（本轮先接入口，面板体沿用自身几何）。
  Folding the bookmark panel body into the sidebar panel (this round wires the entry
  only; the body keeps its own geometry).
- 板块名竖排字样（草图里「节点库 / 图」的竖排文字）：本轮图标条仍是图标 + 悬停提示，
  只有最上方展开签是文字；是否给板块也加竖排小字待定。
  Vertical section lettering (the sketch's stacked "节点库 / 图"): the rail still uses
  icons + hover tips this round — only the top expand tab is text; whether sections
  also get vertical captions is still open.
- 「文件」面板五个按钮待接线：文件系统施工线暂存在分支 `csc-gui-filesys-wip`（导出 = 选区优先、
  空选整图；导入 = 整文件并入当前图，与 Ctrl+D 同一 ACK 流程、一次撤销批次），本分支只留占位。
  「新建图」口径仍待拍板（清空当前图 / 另开一张 / 走宿主方块重建）。
  The five "Files" panel buttons are unwired: the file-system work is parked on branch
  `csc-gui-filesys-wip` (export = selection first, whole graph when empty; import = merge
  a whole file in through the same ACK flow as Ctrl+D, one undo batch); this branch keeps
  the placeholder only. The "new graph" semantics are still open (clear the current graph /
  open a fresh one / rebuild through the host block).
