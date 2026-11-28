# GraphEditor 渲染性能方案 / GraphEditor Render Performance Plan — ✅ 线达标收尾（2026-11-21 复测）/ Line closed at the acceptance target

> **状态 / Status**：✅ **2026-11-21 复测达标——1024@0.25 静止 82.5 FPS / canvas 11.47ms / p95 14.53
> （§3.7 复测表），PERF-5 / PERF-6 永久搁置，线收尾**。本线落地：PERF-2 连线三刀（−49%）、
> PERF-8′ 死 flush 清除（§3.8 取证改判，两段式不存在、文本后置弃案）、PERF-1 文字 LOD（阈值 0.25）、
> 连线批提交 + pose 局部宽（基宽 2 局部像素 + 0.75px 下限）。平移 p95 与视觉回归清单均已过实机（2026-11-21；平移 p95 读数未入档）；
> PERF-3/9/10（尖峰项，随时可做）与 PERF-4（按数据再定，本轮暂缓）不在收尾路径上。
> 起草于 2026-10-24，基线 `718d38b`（`main`）；2026-11-14 复核与实机测量（PERF-7 工具 + jstack，
> 连线 78–83% 为首恶）；2026-11-21 取证新增 §3.8 并复测达标。
> **触发问题 / Trigger**：1024 节点同屏实测约 **30 FPS**（RTX 4060）。该显卡下 GPU 几乎不可能成为瓶颈，
> 指向 **CPU 端每帧顶点 / 文字生成**；复核后补上**每节点强制提交**与**每帧多遍全量遍历**两项。
> **目标 / Goal**：在同一场景下把帧时间压到 16.7ms 以内（≥60 FPS），并建立可长期复用的性能采样手段。
> **约束 / Constraint**：不改变既有交互语义；低缩放下的 LOD 必须视觉可接受；每项优化单独提交、可回滚。
> **前置 / Prerequisite**：`graph-editor-interaction-render-layering-plan.md` 的 P1（渲染副作用外移）——
> 否则 `renderBg` 每帧的手柄轮询 / 相机过渡 / 总线同步会污染计时与归因。
> **交叉引用 / Cross-refs**：
> [`graph-editor-interaction-render-layering-plan.md`](graph-editor-interaction-render-layering-plan.md)（分层重构）、
> [`graph-editor-canvas-jitter-plan.md`](graph-editor-canvas-jitter-plan.md)（视觉抖动）、
> [`gui-decomposition-plan.md`](gui-decomposition-plan.md)（步骤 5–6 的拆分记录）、
> [`graph-editor-sidebar-plan.md`](graph-editor-sidebar-plan.md)（性能监视器现行布局与输入路由）、
> [`code-architecture.md`](code-architecture.md)、[`CLAUDE.md`](../CLAUDE.md)。
>
> **引用约定 / Reference convention**：复核后的条目用方法 / 字段名引用（如 `NodeRenderer.drawNode()`），
> 不再依赖行号——代码一移动行号就失效。原行号引用保留作历史线索，实施前以符号为准。

---

## 一、结论 / Decision

1. **GPU 已经在用**（见 §五）：`GuiGraphics` → `BufferBuilder` → `RenderType` 批处理 → `RenderSystem`。
   「上 GPU 加速」不是本项目缺失的能力。
2. 归因顺序（2026-11-14 复核推测 → 同日实机测量**推翻重排**）：实测为**连线 > 节点体/提交 >
   文字 > 布局/索引**——jstack 采样（1024 场景）中 `NodeWireRenderer.bezier` 占 78–83%，
   `drawNode` 12–17%，文字 ≈0–10%，`SpatialIndex.build` ≈1/24。连线首恶的机制根因见 §3.7：
   `steps` 随屏幕距离线性增长 + 横跨视口的连线完全没有截断。
3. **必须先采样再优化**。当前没有任何渲染计时或计数（`renderBg` 无 `nanoTime`）；
   「Phase 2 渲染缓存」字段 `lastRenderedGen / lastRenderedCamX / lastRenderedCamY /
   lastRenderedZoom` 仍只写不读（`lastRenderedScreenW/H` 已被 `renderGrid` 使用），
   同样说明此前没有真正测过。

---

## 二、每帧成本模型 / Cost Model

按 1024 节点全可见、静态画面估算。数字来自代码静态计数，**不是实测**，用于排序而非结论。

| 项 | 每节点 / 每条 | 1024 节点规模 | 代码依据 |
|---|---|---|---|
| 节点体 | 15 次 `fill` | ~15k 次 | `NodeRenderer.drawNode()` |
| 节点边框 | 8 次 `renderOutline`（每次 4 条边） | ~32k 次 | 同上 |
| pose push/pop | 7 次 | ~7k 次 | 同上 |
| 节点文字 | 约 10 次 `drawString` | **~10k 次/帧** | 同上 |
| I18n 查表 | 约 6 次 `I18n.get` | ~6k 次/帧（每帧重复） | 同上 |
| 文字测量 | 居中 / 宽度用的 `font.width` | 数百~数千次/帧 | `NodeRenderer`、`EditPanel`、`NodeCommentRenderer` |
| 连线 | `steps = max(10, dist*0.15)`，每步 ≥1 次 `fill` | 1000 条线 → **1 万~6 万次** | `NodeWireRenderer.bezier()` |
| 网格 | `width / (GS*zoom)` 量级的 `fill` | ~100 次（zoom 1）；**zoom 减半翻倍** | `NodeRenderer.renderGrid()` |
| **每节点提交** | 结尾 1 次 `g.flush()`（**2026-11-21 §3.8：实为空 flush**，缓冲已被逐图元 auto-flush 清空） | **~1k 次提交/帧**（空转开销） | `NodeRenderer.drawNode()`、`NodeCommentRenderer.drawCommentNode()` |
| **布局重复计算** | 宽高 / 展开高度算 2–3 遍 | ~2–3k 次/帧 | `renderNodes()`、`drawNode()`、`EditPanel.calcRenderHeight()`、`SpatialIndex.build()` |
| **每帧全量遍历** | 排序 / 索引 / 注释 / 连线 / 节点 / 总线刷新 / 脚本解析 | **6+ 遍/帧** | `GraphEditor.renderBg()` 调用链 |
| 排序 | `nodes.stream().sorted(...)` | O(n log n) + stream 分配 | `GraphEditor.sortNodesByB()` |
| 空间索引 | `spatialIndex.build(...)` | 每帧重建 | `GraphEditor.rebuildSpatialIndex()` |
| 每帧分配 | `new HashMap` × 多处 + stream | 每秒数百次 | `renderBg()` 调用链 |
| 选中判定 | `isSelectedById` 遍历选中集 | 全选时 **O(n²) ≈ 100 万次** | `NodeRenderer.isSelectedById()` |

**关键结论**：文字与连线都是 O(节点数 / 连线数) 的 CPU 工作，且**没有任何 LOD**——
缩放到 0.25 倍、文字只有 2–4 像素高时仍然逐字绘制。这是最可疑的部分。

**2026-11-14 复核补充 / Review additions**（原成本模型未覆盖）：

- **每节点一次 `g.flush()`**：`drawNode()` 与 `drawCommentNode()` 每节点强制提交。
  **2026-11-21 口径修正（§3.8）**：1.21.1 `GuiGraphics` 逐图元自动 flush，这两次 flush 是**空 flush**
  （缓冲已空），作用 ≈ 0，纯剩 GL 状态翻转与空 endBatch 开销——清除项（PERF-8′），非「切断跨节点批处理」
  （本端根本不存在攒批）。
- **布局重复计算**：同一节点的宽高、展开高度在裁剪、绘制、编辑区、空间索引里各算一遍，
  应合并为每帧一次（PERF-9）。
- **每帧 6+ 遍全量遍历**：排序、索引、注释、连线、节点、总线频段刷新、脚本解析彼此独立，
  合并后可少扫 3–4 遍（PERF-3 / PERF-9）。
- **渲染路径里的网络副作用**：`renderTopBar()` 每帧调用 `presence.sendPresenceIfNeeded()`，
  属分层方案 P1 的「渲染副作用外移」；不计入渲染预算，但会污染计时与归因。
- **网格成本随缩放反向增长**：步长是 `GS*zoom`，缩到 0.25 时线条约 4 倍（PERF-10）。
- **文字重复查表 / 测量**：`I18n.get` 与部分 `font.width` 每帧重复，与 LOD 一起做收益更明显（PERF-4）。

**2026-11-14 实机测量修正 / Measurement corrections**（全表见 §3.7）——静态估算与实测的偏差方向：

- **连线被低估**：估算未覆盖「横跨视口的连线无截断」——行转移长线（跨全图 ~3200px）以
  `steps = dist×0.15 ≈ 480` 全量绘制，单条数百次 `fill`；这是 zoom 1.0 下画布成本的主项。
- **文字被高估**：估算按每节点 ~10 次 `drawString`；实测 480p/1080p 视口下文字占比 ≈0–10%
  （PERF-1 的「2–4×」预期不成立，收益上限约 10%）。
- **布局/索引接近零**：`SpatialIndex.build` 在 24 样本中仅 1 次——PERF-3/9 保留「消除卡顿
  尖峰」定位，不是帧时间主项。
- **空场景基线**：frame avg ≈8.5ms、canvas ≈0.7ms（854×480）——非画布开销（世界渲染 +
  chrome + 引擎）恒定 ≈7.8ms，画布优化的全部空间在 canvas 项内。

---

## 三、采样方法 / Measurement

### 3.1 为什么 F3 不行

F3 debug overlay 属于 HUD 层，`Screen` 打开时不绘制；调试键也只在无界面时处理。
需要在 `Screen.render` 内自己计时。

### 3.2 屏幕内自绘（首选）

插入点：`AbstractGraphScreen.render`（`AbstractGraphScreen.java:110`）。
该方法是每个 GUI 帧的入口，`renderGraphCanvas` 即 `GraphEditor.renderBg`。

```java
private long lastFrameNs;
private final long[] frameNs = new long[240];
private int frameIdx;
private static boolean statsOn = false;   // F9 切换

@Override
public void render(GuiGraphics g, int mx, int my, float pt) {
    long now = System.nanoTime();
    if (lastFrameNs != 0) frameNs[frameIdx++ % frameNs.length] = now - lastFrameNs;
    lastFrameNs = now;

    this.renderBackground(g, mx, my, pt);
    long t0 = System.nanoTime();
    renderGraphCanvas(g, mx, my, pt);
    long canvasNs = System.nanoTime() - t0;
    for (var r : this.renderables) r.render(g, mx, my, pt);

    if (statsOn) drawStats(g, canvasNs);
}
```

叠加层显示：`FPS / frame avg / p95 / max / canvas 耗时 / 节点数 / 连线数`。

- **帧间隔在 `render` 入口测**，才是真实帧率；只看平均会漏掉尖峰，必须同时看 p95 和 max。
- `canvasNs` 单独统计，用于区分「GUI 慢」与「世界渲染 / 其他 mod 慢」。
- 默认关闭，F9 切换；`keyPressed` 中要在 `editor.keyPressed` 之前拦截。

### 3.3 分层计时（P1 之后）

`renderBg` 内按层插入 `nanoTime`：grid / comments / wires / nodes / overlays / chrome。
并把仍只写不读的 `lastRenderedGen / lastRenderedCamX / lastRenderedCamY / lastRenderedZoom`
删掉或真正接线（`lastRenderedScreenW/H` 已在使用）。

### 3.4 外部采样（归因）

| 工具 | 用法 | 说明 |
|---|---|---|
| async-profiler | `jps -l` 找 pid → `asprof -d 30 -e cpu -f gui.html <pid>` | 最优；过滤 Render thread 看热点栈 |
| JFR | `jcmd <pid> JFR.start duration=30s filename=gui.jfr` | JDK 自带，JMC 分析 |
| Spark | 界面打开时 `/spark profiler --timeout 30` | 装 mod 即用 |
| jstack | 连打 20 次，grep `Render thread` | 零依赖穷人版 |

`runClient` 是独立 JVM，`jps -l` 中类似 `net.minecraft.client.main.Main`；以上工具都是 attach，无需改 `build.gradle`。

### 3.5 测试协议

> **注（2026-11-27，运镜版）**：第 3–5 条的**静态矩阵与每景 10 秒稳态读数已被运镜版自动测试
> 取代**（§3.6：4 段连续运镜，每段 1.2s 预热 + 8s 测量 + 0.6s 过渡，约 40 秒；相机持续平移
> + 缩放推拉，除段间 0.6s 黑场过渡外无静止画面）；人工只需保证第 1–2 条的环境前置条件，以下
> 6 条保留为历史记录，不再手工逐景跑。

1. **关 VSync、最大帧率设为无限**。60Hz 屏上 30 FPS 很可能是 vsync 半速量化，真实帧时间可能远小于 33ms。
2. 超平坦 / 虚空世界，渲染距离 2，减少幕后世界渲染干扰。
3. 固定相机与缩放，鼠标不动。
4. 场景矩阵：节点数 **0 / 256 / 512 / 1024** × 缩放 **0.25 / 0.5 / 1.0**。
5. 每场景 10 秒，记录 **平均 / p95 / max**；优化前后用同一场景对比。
6. 若在服务器上测，注意单人暂停不影响渲染；世界仍会在 Screen 后面渲染。

---

### 3.6 测量配套工具 / Measurement companion tools

随 PERF-7 落地的两个测量入口（F9 拦在 `AbstractGraphScreen.keyPressed` 的
`editor.keyPressed` 之前——调试键不进编辑器键位序列（也不受终端输入行聚焦影响，F9 不是可
输入字符）；性能测试住侧栏面板，不按键位）：

#### 性能监视器双页签（现行设计）

> ✅ 已确认；本轮只调整侧栏呈现和输入路由，不改测试协议、运镜或运行 HUD。

- 面板顶部固定同宽的「实时监控 / 测试报告」两页签；面板宽取 **280 GUI px** 与图标轨左侧
  **可用宽度的 60%** 中较小者，仅用于性能监视器。实时页展示大号 FPS、帧率走势和内存，
  开测按钮固定在底部。
- 报告页在无完成结果时显示空态，测试完成后自动切入；两个页签可往返切换而不重跑。评级、
  汇总优先展示，章节和图表在裁剪到视口的滚动区，底部固定「复制结果（TSV）」和「重测」。
- 报告使用最近一次完成的快照（含当次环境和图表）；重测取消时提示已取消，不用未完成数据
  覆盖快照。没有已完成快照时仍显示空态。TSV 字段和指标口径沿用下文记录。
- 指针在监视器面板内时，滚轮由面板消费，即使当前页无内容可滚也不缩放画布；面板外照旧。
  布局与输入路由见[侧栏方案](graph-editor-sidebar-plan.md#三布局机制--layout-mechanics)。

#### 测试协议与报告迭代记录 / Protocol and report history

下文保留第十四轮全面报告页的布局记录；单页顺序与「返回监视」按钮已由上文的双页签设计替代。
测试协议、指标与日志口径不变。

- **F9 — 采样叠加层**：FPS / 帧时间 avg·p95·max（240 帧环）+ `canvasNs` +
  节点 / 连线数 + 缩放，画在顶栏与工具栏下方左上角；widget 之后绘制（侧栏终端已是普通
  面板，不再是叠加层）。开关位 static，跨界面重建存活；关闭态开销 = 两次长整型赋值。
- **侧栏「性能测试」— 运镜版自动测试**（性能监视器面板内；`PerfBenchmark` 状态机 +
  `PerfCameraPath` 相机路径，约 **40 秒 / 4 段连续运镜**）：点击后按「游戏内置 benchmark」
  风格自动跑完一轮——每段 **1.2s 预热 + 8s 测量 + 0.6s 过渡**（过渡 = 淡出 → 黑场换场 →
  淡入），**末段测完即结束**（不播收尾过渡），整轮约 **40 秒**。协议如下表（顺序即播放
  顺序，`PerfBenchmark.protocolChapters()`）：

  | 段 | 镜头（`Shot`） | 节点 | 缩放 | 每段时长 |
  |---|---|---|---|---|
  | 0 | 近景巡航 `CRUISE_NEAR` | 256 | 1.0 → 0.5 | 1.2s 预热 + 8s 测量 + 0.6s 过渡 |
  | 1 | 中景穿行 `CRUISE_MID` | 512 | 0.5 → 1.0 | 同上 |
  | 2 | 全景俯瞰 `OVERVIEW` | 1024 | 1.0 → 0.25 | 同上 |
  | 3 | 回航收尾 `PULL_BACK` | 1024 | 0.25 → 1.0 | 1.2s + 8s（末段无过渡） |

  - **运镜**（`PerfCameraPath`）：相机沿节点海**持续平移**——归一化三角波、恒定速度（不是
    正弦，避免长时间零速度），每段 2 个横向往返 + 纵向斜向漂移（相位错开、幅度 0.72，段间
    再加相位偏移做变化）；缩放按 **smoothstep** 连续推拉（3p²−2p³，不是线性）。除段间
    0.6s 黑场过渡（相机冻结）外画面持续运动；换场在黑场中点完成，**换场后立即按新章起点
    相机**应用，因此淡入帧与 WARMUP 首帧共用同一相机，唯一跳变发生在 alpha≈1 的换场帧。
    平移/推拉开销本身计入帧时间。
  - **面向观看 / 录屏**：运行中**隐藏右侧侧栏**（`GraphEditor.renderBg` 在
    `perfBench.isRunning()` 时跳过 `sidebar.render`，画面整块让给运镜），同时隐藏
    [X]/编译/运行 三键与各宿主屏自带的工具栏/设置面板，只留屏幕顶部 HUD 条（3 行，约 46px
    高）与**左下角独立的帧率走势小窗**（约 172×80）：
    顶部条 = 测试标题 / 第几段 / 镜头名 / 节点数与缩放 / 整轮进度条 / 剩余时间 / 实时 FPS /
    实时读数（FPS + **1% low** + 帧时间均值·峰值，1% low 取自最近 480 帧环）。
    **帧率走势小窗**（与性能监视器面板同款、**细高**）——自带背板 + 描边 + 「帧率走势」标题
    与右侧「满格 %s FPS」动态刻度，视觉上与顶部 HUD 条是两个窗口：46 格 × 250ms ≈ 11.5 秒
    滚动窗口、**56px 高的细条**（条宽约 2–3px、**格间连续无暗缝**）、历史格暗、最新一格全亮，
    并**叠加 1% low 蓝条**（当前 1% low FPS 位置横贯走势区的蓝色细条 + 蓝色数值标签，与顶部
    读数行同源）；满格**动态阶梯**
    30/60/75/90/120/144/165/240/320/480/640/960（取首个 ≥ 窗口峰值的档、超出按 30 向上取整）。
    每段开始时屏幕中央出现约 **1.2s 的大字镜头字幕**（大标题 + 「节点 ·
    缩放 a→b」小字，自带渐入渐出），段间黑场淡出淡入（`fadeAlpha`）。HUD、走势小窗与黑场都在
    canvas 计时之后绘制，**不计入 canvas**；走势图每帧约 46 次 `fill` 与文字一样只进帧时间
    样本、不进 canvas（与监视器面板同口径）。
  - **指标**：每段记录帧时间 avg / p95 / max、**1% low**、canvas 耗时 avg / p95、FPS 与采样
    帧数；整轮另算汇总（全局平均 FPS / **全局 1% low** / 全局 p95 / **最差段 FPS** / canvas
    平均 / 总帧数）。**1% low 的口径**：样本里最差 1% 帧（`max(1, ceil(n × 1%))` 帧）的
    **平均帧耗时取倒数**——不是第 99 百分位单帧；每段取本段 MEASURE 样本、汇总取全局样本、
    HUD 实时读数取最近 480 帧环（含预热/过渡帧，跑满后滚动；样本 <2 时为 0）。
  - **结果评分卡 → 全面报告页**：结束后侧栏监视器面板显示结果报告——**单页可滚动**：
    内容超出视口（动作区上方的可滚区）时滚轮 ±30px 翻阅 + 右缘 2px 细滚动条（轨道/滑块），
    动作区（复制 TSV + 两行警告）**钉在面板底缘不随滚动**（任何窗口高度都能读全版；
    旧「矮窗回退紧凑版」路径删除——240 逻辑高的小窗靠滚动看全页，报告内容无命中面、
    滚动只平移渲染）。自上而下：
    **评级行**——全局 1% low 分档（≥144 极佳 / ≥120 优秀 / ≥60 流畅 / ≥30 吃力 / <30 卡顿），
    彩色 ★ 词 + 放得下时右侧「最差段 X」（1% low 决定手感档位，评级锚它而不是平均 FPS）；
    **帧时间分布直方图**——全局 MEASURE 样本 16 桶线性 0→maxMs 纵向条形图（34px 高），中位 /
    p99 两条竖刻度线 + 底行数值，空样本只画轴；**章节表两行化**——数字行（段 / FPS / **1%低**
    / avg / p95 / 画布 6 列不变）+ 走势条行（FPS 比例彩条：满格 = fpsHistogramCap(各段峰值)，
    ≥120 绿 / ≥60 浅绿 / ≥30 黄 / <30 红，**1% low 蓝刻度**标在条上、与走势窗同色）；
    **每段走势**——`min(24, frames)` 个等计数字桶的迷你条形（行内峰值归一、历史桶暗最新桶亮；
    只读形状，数字在表内）；**汇总卡 5 行**（平均 FPS / **1% low**；p50 / p99；抖动 σ /
    卡顿帧（计数 + **占帧比**，`329 (17.3%)` 形态——2×中位是相对阈值，裸计数脱离帧数分母
    会误读成可感知卡顿）；canvas 平均 / canvas p95；最差段 FPS / 帧样本）+ 环境行（窗口
    尺寸、文字 LOD 等）+
    「复制结果（TSV）」（**16 列**：原 12 列 + `p50_ms` `p99_ms` `jitter_ms` `hitches`）+
    「返回监视」；同一份同时写 `[PerfBench]` 日志（环境行 + 汇总行（`low1=` 追加 `p50=` `p99=`
    `jitter=` `hitches=` `canvasP95=` `rating=`）+ 表头 + 4 行 TSV，便于无 GUI 取证），环境行
    与侧栏前置条件警告共用同一判定器。**新指标口径**：p50 / p99 = 最近秩（升序
    `sorted[ceil(n·q)−1]`，与 p95 同族）；**抖动 σ** = 帧耗时总体标准差；**卡顿帧** = 帧耗时
    &gt; 2×中位的帧数（机器自适应阈值：慢机不会按绝对 25ms 把整段误判成卡顿；快机 2×4.2ms
    = 8.4ms 照样抓尖刺）；**走势桶** = 按帧序等计数切桶、桶内平均帧耗时取倒数（与 250ms 走势
    窗的「平均取倒数」同族，但按样本数等分、与帧率无关）。`Result` 每段新增
    `p50Ms/p99Ms/jitterMs/hitches/sparkFps`，`Summary` 全局新增
    `p50Ms/p99Ms/jitterMs/hitches/canvasP95Ms`（全局 canvas 此前只留和值，现补样本列表）；
    `summary()` 加脏标记缓存（按样本数失效）——完成态评分卡每帧读汇总不再重排全样本。
  - **隔离**：场景建在**独立临时图**上（`GraphPerfScene.build` 返回全新 `NodeGraph`，
    `GraphEditor.getGraph()` 在测试期覆盖到它）——不修改用户的客户端图、不发任何**图编辑
    op**，服务端权威图完全不受影响（在场心跳等非图数据包照旧；图 op 出口另有运行期硬守卫：
    测试中被拦下的 op 入队，结束/取消恢复后经统一出口重放——不丢用户编辑、测试期零污染）。
    每段换场重建临时图并按 `GraphPerfScene.center` 对准中心；测试结束（或取消）恢复相机与
    缩放、切回用户图（开测前先落定未提交草稿并清理临时 UI，恢复后重取选中）。
    多人语义未专门隔离（在场光标/锁叠加按 node id 命中，撞号只影响观感）——测量请单人。
  - **锁与取消**：测试中锁输入（含各宿主屏子类的工具栏/面板覆盖路径、Win32 捏合手势），
    点击全部吞掉；**Esc 是唯一取消入口**（运镜期间侧栏隐藏，面板按钮不可达）。窗口 resize /
    屏被移出显示栈（removed）/ 关屏自动取消（同样复原）。
  - **前置条件**：开测前（空闲态）面板内警告行提示 VSync 关、帧率设无限（§3.5 第 1 条）——
    两条同时成立时合并成一行（240px 高的小窗只有一行位置，不能静默丢警告）。**失焦**不在此行
    提示：跑完后评分卡第二行给出「测中失焦」警告，日志同时落 warn。说明文案在空间足够时显示
    （警告优先占行）。
  - **canvas 口径**：运行期侧栏隐藏，`canvasNs` 只包 `renderGraphCanvas`（编辑器画布；
    侧栏已不画，HUD 在其后绘制、不计入），比上一版（面板打开观测）更接近 F9「面板关闭」
    口径；但与 F10 时代**静态场景**读数仍**不可直接对比**——运镜本身带来平移/推拉开销，且
    采样从 10s 稳态改为 8s 动态窗口。**同版本内 A/B 对比才有效**（见 §3.7 口径注）。
- **F10 — 测量场景生成器（已退役）**：`GraphPerfScene.cycle`、F10（299）键位与
  `AbstractGraphScreen.keyPressed` 的键分支一并删除；协议执行 / 计时 / 读数误差改由
  侧栏运镜版自动测试执行，§3.7 表内历史数据仍是 F10 手工时代口径（见该节开头的口径注）。

/ PERF-7's companion tools: the F9 sampling HUD is unchanged (still intercepted ahead of
`editor.keyPressed` — debug keys never enter the editor's key-binding sequence, and focus in
the terminal input row does not affect F9, which is not a typable character). The F10 scene
generator is retired and replaced by the sidebar monitor panel's **cinematic "Performance
Test" auto-runner** (the pure state machine is `PerfBenchmark`, the camera path
`PerfCameraPath`): one click runs a game-benchmark-style round of four shots in order, each
**1.2s warm-up + 8s measurement + 0.6s transition** (fade out → black swap → fade in), the
last shot ending right after its measurement — roughly **40 seconds** in total. The protocol
(`PerfBenchmark.protocolChapters()`): near cruise 256 @ 1.0→0.5, mid cruise 512 @ 0.5→1.0,
overview 1024 @ 1.0→0.25, pull-back 1024 @ 0.25→1.0. The camera **keeps panning** across the
node field — a constant-speed normalized triangular wave with two horizontal round trips and
a diagonal vertical drift per shot (phase-offset between shots), never a sine so it is never
slow for long — while zoom pushes continuously via smoothstep (3p²−2p³), so no frame is
static outside the 0.6s inter-shot black fade (camera frozen) and the pan/push cost itself
lands in the frame time; the swap completes at the fade midpoint and the next shot's start
camera applies immediately afterwards, so the fade-in and the WARMUP first frame share one
camera and the only jump happens at the alpha≈1 swap frame. Built for watching / recording:
the **right sidebar is hidden while running** (`GraphEditor.renderBg` skips `sidebar.render`
under `perfBench.isRunning()`, giving the whole frame to the camera), and the [X]/compile/run
trio plus every host screen's own toolbar/settings panel are hidden as well, leaving only a
top HUD bar (three rows, ~46px tall) and a **standalone bottom-left FPS-trend window**
(~172×80): the top bar carries title / shot i of n / shot name / nodes and zoom / overall
progress bar / time left / live FPS / a live readout (FPS + **1% low** + frame-time mean·peak,
the 1% low from the last 480-frame ring); the **trend window** draws the same chart the
performance monitor panel draws but as its own window (own backdrop + outline + "FPS trend"
title and the dynamic "full scale %s FPS" cap on the right): 46 × 250ms buckets ≈ an 11.5s
rolling window with **56px-tall narrow bars** (~2–3px wide, **contiguous — no seams**), older
buckets dim and the newest fully lit, overlaid with the **blue 1% low bar** (a blue strip at the
current 1% low FPS across the chart plus a blue value label, same source as the top readout);
the full scale floating up the dynamic
30/60/75/90/120/144/165/240/320/480/640/960 refresh-rate ladder (first step ≥ the window
peak, beyond it rounded up by 30) — visually a second window, not a row inside the top bar.
A ~1.2s large shot title fades in at the centre of each shot's start and a black fade covers
the inter-shot swap; the HUD, the trend window and the fade are drawn after the canvas timer
and never counted, and the chart's ~46 fills per frame are the monitor panel's own cost — they
land in the frame-time samples, not in canvas.
Each shot records frame-time avg/p95/max, **1% low**, canvas avg/p95, FPS and the sampled
frame count; the round adds a summary (global average FPS, **global 1% low**, global p95,
worst-shot FPS, average canvas, total frames). **1% low caliber**: the reciprocal of the mean
frame time of the worst 1% of frames (`max(1, ceil(n × 1%))` frames) — not the 99th-percentile
single frame; per shot it uses that shot's MEASURE samples, the summary uses the global
samples and the HUD readout uses the last 480-frame ring (warm-up/transition frames included,
rolling once full; 0 with fewer than 2 samples). At the
end the monitor panel shows a **full report page** — **a single scrollable page**: when the
content overflows the viewport (the scrollable area above the action block) the wheel reviews
it in ±30px steps plus a thin 2px right-edge scrollbar (track/thumb), and the action block
(TSV copy + two warning rows) **stays pinned to the panel bottom, never scrolling** (every
window height reads the whole report; the legacy "compact fallback" path is gone — a 240
logical-px window scrolls through the full page, the report content has no hit faces and
scrolling only translates the render): top-down — a **rating row** (the global 1% low banded: ≥144 excellent / ≥120 great /
≥60 good / ≥30 strained / <30 stuttering, a coloured ★ word plus the "worst shot X" on the
right when it fits — the rating anchors the 1% low, not the mean FPS, because the 1% low is
the feel); a **frame-time histogram** (all global MEASURE samples in 16 linear buckets
0→maxMs, 34px-tall vertical bars, median / p99 vertical tick lines with a value row beneath,
axis only when there are no samples); the **chapter table in two-line rows** (a numeric line —
shot / FPS / **1% low** / avg / p95 / canvas, the same six columns — over an FPS bar line:
a proportional colour bar (full scale = `fpsHistogramCap(peak chapter FPS)`, ≥120 green /
≥60 light green / ≥30 yellow / <30 red) with the **1% low blue tick** on it, same colour as
the trend window); **per-shot trend strips** (`min(24, frames)` equal-count buckets as mini
bars, peak-normalised per row, older buckets dim and the newest bright — shape only, the
numbers live in the table); a **five-row summary card** (average FPS / **1% low**; p50 / p99;
jitter σ / hitches (the count plus its <b>frame share</b>, `329 (17.3%)` — the 2×median
threshold is relative, so a bare count without the frame-count denominator reads as perceptible
stutter); canvas mean / canvas p95; worst-shot FPS / frame samples), an environment
row and a "copy results (TSV)" button (**16 columns**: the previous 12 plus `p50_ms` `p99_ms`
`jitter_ms` `hitches`) with a "back to monitor" button; the same table goes to the
`[PerfBench]` log (environment row + a summary row carrying `low1=` now with `p50=` `p99=`
`jitter=` `hitches=` `canvasP95=` `rating=` appended + header + four TSV rows) for GUI-less
evidence, and the environment row shares its predicate with the sidebar precondition warning.
**New metric calibers**: p50 / p99 = nearest rank (ascending `sorted[ceil(n·q)−1]`, same
family as p95); **jitter σ** = the population standard deviation of frame durations;
**hitches** = frames whose duration exceeds **2× the median** (a machine-adaptive threshold:
a slow machine does not get every frame condemned by an absolute 25 ms rule, a fast one still
catches spikes at 2×4.2 = 8.4 ms); **trend buckets** = equal-count slices in frame order, each
the reciprocal of the bucket's mean frame duration (same family as the 250 ms trend window's
"mean inverted", but split by sample count so it is framerate-independent). `Result` gains
`p50Ms/p99Ms/jitterMs/hitches/sparkFps` per chapter and `Summary` gains
`p50Ms/p99Ms/jitterMs/hitches/canvasP95Ms` globally (global canvas previously kept only the
sum — it now keeps the sample list); `summary()` gained a dirty-flag cache (invalidated by
sample count) so the finished scorecard's per-frame reads stop re-sorting every sample.
Scenes live on a
**separate temporary graph** (`GraphPerfScene.build` returns a fresh `NodeGraph`;
`GraphEditor.getGraph()` overlays it for the duration): the user's client graph is never
modified, **no graph-edit op** leaves the client (presence heartbeats and other non-graph
packets are unchanged; ops stopped by the graph-op outlet are queued and replayed through
the unified outlet after restore — no user edit is lost and nothing pollutes the server
during the test), and the server-authoritative graph is unaffected; each shot rebuilds the
temporary graph and centres it via `GraphPerfScene.center`, and camera / zoom are restored
with the user graph switched back on finish or cancel (pending drafts are committed and
transient UI cleared before the run; selection is re-taken after). Multiplayer semantics are
not specially isolated (presence cursors / lock overlays hit by node id, so collisions are
cosmetic only) — measure alone. Input is locked during the run (subclass host screens'
toolbar/panel override paths and the Win32 pinch gesture included) and every click is
swallowed; **Esc is the only cancel entry** (the sidebar is hidden during the run, so its
panel button is unreachable). A window resize, the screen being removed from the display
stack or closing the screen cancels too (same restore). The idle precondition warning row
covers VSync-off and unlimited frame rate, merging into one line when both hold (a 240-px-tall
window has room for exactly one row, so no warning may vanish silently); a lost-focus note is
**not** in that row — it appears in the scorecard's second warning row after the run and as a
log warning. Canvas caliber: the sidebar is not drawn during the run, so
`canvasNs` wraps only `renderGraphCanvas` (the editor canvas; the HUD is drawn afterwards
and never counted) — closer to F9's panel-closed caliber than the previous panel-open
version, but still **not directly comparable** with the F10-era **static** readings (the
cinematic itself adds pan/push cost, and the window moved from a 10s steady state to an 8s
dynamic one); only same-version A/B comparisons are valid (see §3.7's caliber note).
`GraphPerfScene.cycle`, the F10 (299) binding and its
`AbstractGraphScreen.keyPressed` branch are removed; the §3.7 numbers remain F10-era
readings.

### 3.7 实测结果（2026-11-14）/ Measured results

**条件**：RTX 4060；VSync 关、帧率无限；超平坦+和平静、渲染距离 2；静止画面与鼠标；
HUD（§3.2）10 秒稳态读数；`F10` 场景生成器（历史手工工具，§3.6 已记退役；ADD/PID 交替
网格 + 链式连线）；
小窗 854×480 + 大窗 1904×1021 复测（GDI 截不到硬件全屏，用 MoveWindow 等效大视口）。

**历史口径注 / Historical-caliber note**：本节全部数字是 **F10 手工时代**测得——场景由 F10
生成器铺开、读数取 F9 HUD 的 10 秒稳态值；场景几何（ADD/PID 交替网格 + 链式连线、相机对准
场景中心）与自动测试的场景生成器一致。**但与运镜版自动测试（§3.6）的读数不可直接对比**：
新版每段是 1.2s 预热 + 8s 测量的**动态负载**——相机持续平移 + 缩放推拉，平移/推拉开销本身
计入帧时间；canvas 口径也是「运行期侧栏隐藏、HUD 不计入」，与本节静态 10s 稳态 + 监视面板
打开/关闭的读数并非同一件事。故帧时间（avg / p95 / max / FPS / **1% low**）与 canvas 都只
适用于**同版本内的 A/B 对比**（优化前后、机器间回归），不拿旧静态数字对数。**1% low 另有
一层窗口坑**：动态负载本身就在改变帧时间样本，且「最近（HUD 480 帧环）/ 本段 / 全局」三种
窗口的最差 1% 集合各不相同——跨版本比 1% low 没有意义，只能同版本、同窗口长度内比。
表内历史数字**不按新口径改写**。

**运镜版首轮实测（2026-11-28，同版本 A/B 基线）**：评分卡「复制结果（TSV）」原样 16 列
（机器环境以当轮 `[PerfBench]` 日志环境行为准；此轮=运行期报告页实机首验，全面报告版
（第十四轮）随本轮一并验收）：

```tsv
shot	nodes	zoom_start	zoom_end	frames	fps	low1_fps	avg_ms	p50_ms	p95_ms	p99_ms	max_ms	jitter_ms	hitches	canvas_avg_ms	canvas_p95_ms
CRUISE_NEAR	256	1.00	0.50	2831	353.9	116.6	2.83	2.48	5.06	6.82	23.58	1.27	150	2.13	3.85
CRUISE_MID	512	0.50	1.00	2850	356.3	126.5	2.81	2.46	4.67	6.06	26.86	1.10	116	2.04	3.40
OVERVIEW	1024	1.00	0.25	1897	237.3	52.5	4.21	2.97	11.13	15.86	30.88	3.16	329	3.40	10.20
PULL_BACK	1024	0.25	1.00	2391	298.9	75.0	3.35	2.58	7.53	11.70	25.89	2.08	306	2.57	6.59
```

判读（基线备忘，供后续优化前后 A/B）：
- **近/中景巡航**（256/512）：avg 2.8ms、σ ≈ 1.1–1.3ms，运镜开销已在内——机身高帧段很干净；
  1% low 116.6 / 126.5。
- **全景俯瞰是短板**：1024 @ 1.0→0.25 段 avg 4.21ms、p95 11.13、1% low 52.5、canvas p95
  10.20——canvas 占帧时间 ~81%（3.40/4.21），短板在画布段；评级由本段尾巴决定。
- **卡顿帧口径的读法**：2×中位是**相对阈值**——高帧段（中位 ~2.5ms）的门槛只有 ~5ms，
  NEAR/MID 的 150/116 帧（~4–5%）≈ p95 以上帧的固有占比，是「相对尖刺检测」的基线地板，
  不等于可感知卡顿；OVERVIEW 329（17.3%）/ PULL_BACK 306（12.8%）才是真重尾信号。
  汇总卡的卡顿帧格**自带占帧比**（`329 (17.3%)` 形态，2026-11-28 实机首验后加），
  无需再手工除 frames。

**帧时间矩阵**（frame avg / p95 / canvas，ms）：

| 场景 | FPS | avg | p95 | canvas |
|---|---|---|---|---|
| 0 节点（基线） | 117.8 | 8.49 | 10.29 | 0.73 |
| 256 @ zoom 1.0 | 58.3 | 17.17 | 21.40 | 12.35 |
| 256 @ 0.5 | 50.8 | 19.63 | 23.46 | 18.73 |
| **256 @ 0.25** | **29.1** | 34.36 | 40.62 | 33.99 |
| 512 @ 1.0 | 46.9 | 21.31 | 25.84 | 20.06 |
| 512 @ 0.5 | 41.6 | 24.05 | 30.27 | 21.90 |
| 512 @ 0.25 | 26.0 | 38.50 | 46.04 | 40.93 |
| 1024 @ 1.0 | 36.5 | 27.35 | 32.37 | 25.29 |
| 1024 @ 0.5 | 35.0 | 28.61 | 33.72 | 30.17 |
| **1024 @ 0.25**（小窗） | **23.3** | 42.95 | 53.40 | 42.54 |
| **1024 @ 0.25**（大窗） | **25.7** | 38.91 | 46.53 | 43.81 |
| 1024 @ 1.0（大窗） | 42.9 | 23.28 | 29.28 | 22.31 |

**jstack 归因**（Render thread；24 样本 @1024/zoom 1.0、18 样本 @1024/zoom 0.25）：
`NodeWireRenderer.bezier` **20/24 = 83%、14/18 = 78%**；`drawNode` 2/24、3/18；
`drawString` 0–2；`SpatialIndex.build` 1/24。256@0.25 时节点/连线对半开（drawNode 12/24、
bezier 9/24）——规模小则节点贵，规模大则连线压倒。

**三条直接推论**：

1. **横跨视口的连线不裁剪是首恶**：`NodeWireRenderer.renderConnections` 的旧裁剪只查
   「两端同侧越界」，行转移长线（跨全图）永远全量绘制且 `steps ∝ 屏幕距离` → 单条 ~480 步。
   **PERF-2 升第一优先**，扩充为「bbox 裁剪 + 视口内分段截取 + steps 上限」三刀。
2. **256 全可见即过线**（29 FPS < 60）——目标场景不是 1024 专属，低缩放全可见本身就超载。
3. **canvas ≈ 帧时间 − 8ms**：canvas 占比随规模升至 ~80%，非画布开销恒定；验收线
   （1024@0.25 canvas < 16.7ms）需削减画布 ~60%，连线三刀的 3–5× 即为此设。

**PERF-2 复测（2026-11-14，同日同场景）**：三刀（bbox 裁剪 + 视口内分段截取 + steps 6..48）
落地后——

| 场景 | 前 canvas | 后 canvas | 前 FPS | 后 FPS |
|---|---|---|---|---|
| 1024@0.25 小窗（854×480） | 42.54 | **21.87（−49%）** | 23.3 | 49.6 |
| 1024@0.25 大窗（1904×1021） | 43.81 | **22.46（−49%）** | 25.7 | 40.4 |
| 1024@1.0 大窗 | 22.31 | **3.68（−83%）** | 42.9 | 116.2 |

zoom 1.0 下长线截取收益全额兑现（canvas 近清零）；低缩放全可见场景 canvas 减半但**仍未达
验收线**——剩余大头转为节点层绘制（`drawNode` + 每节点双 `g.flush()` + 文字），按 §六流程
进入 PERF-8（提交收敛）决策点。视觉回归：截取后曲线平滑、无断线/缺线（验收截图 rig r03–r05）。

**PERF-8 试验与回滚（2026-11-14，同日）**：重叠门控（`FlushGate`）在干净态达成 canvas 19.0ms（小窗）/
20.8ms（大窗，frame −16%），但拖拽重叠实机捕获单帧 z 序破绽（下层引脚标签浮在上层节点体上，rig q04；
吸附后稳态正确，q05）——机制未吃透，**已回滚**并登记（known-open-issues 36）；另发现多次 resize 后的
会话级渲染劣化（37，独立缺陷）。60 线在本方案约束内（不换渲染后端）判定为**不可达**——剩余为纯
几何/文字量，进一步需 PERF-6（离屏纹理 POC）或接受极端压力场景 <60 FPS。
**2026-11-21 取证改判**：q04 破绽与 flush 时序无关、来自试验并行的「文本层后置」发射序改动；
干净态收益（−2.87ms）全部来自删掉 2048 次空 flush——证据链见 §3.8。

**本线复测（2026-11-21，显示性能线，F9 同口径小窗 854×480）**：构建 = PERF-8′ 死 flush 清除 +
PERF-1 文字 LOD（阈值 0.25）+ 连线批提交（单 gui 批一次 endBatch）+ pose 局部宽（基宽 2 局部像素 +
0.75px 屏幕下限，宽度经两轮实机拍板）。用户实机读数：

| 场景 | PERF-2 后基线 canvas / FPS | 本线复测 canvas / FPS | frame avg / p95 / max |
|---|---|---|---|
| 256 @ 0.25 | （PERF-2 前 33.99 / 29.1） | **11.07 / 83.8** | 11.94 / 14.76 / 34.06* |
| 512 @ 0.25 | — | 11.63 / 70.4（中间宽度构建读数） | 14.20 / 17.83 / 30.22* |
| **1024 @ 0.25（验收场景）** | **21.87 / 49.6** | **11.47 / 82.5** | 12.12 / 14.53 / 17.95 |

\* max 含 F10 生成帧尖峰，稳态看 avg/p95。

**验收线判定（§四参考线）**：1024@0.25 静止 **82.5 FPS ≥ 60 ✓**、canvas **11.47 < 16.7 ✓**、
p95 **14.53 ≤ 16.7 ✓**（静止）、平移 p95 **通过 16.7 线 ✓**（2026-11-21 实机，读数未入档）——**达标 → PERF-5 / PERF-6 永久搁置**
（PERF-6 此前已判退），按 §六线收尾。本线合计 canvas **−48%**（21.87→11.47；对 PERF-2 前基线 −73%）。
三档 canvas 几乎与场景规模无关（11.0–11.6ms）：视口裁剪后可见集同量级，剩余大头为节点体逐 fill 段
与帧固定开销——达标后不再追。

### 3.8 BufferSource 批语义取证（2026-11-21）/ BufferSource batch-semantics audit

> 口径：NeoForge 21.1.233（MC 1.21.1）**运行时 jar** Vineflower 反编译（`MultiBufferSource` /
> `GuiGraphics` / `RenderType` / `RenderBuffers` / `GameRenderer` / `Gui`），非凭记忆口径；
> userdev 补丁清单核实 GuiGraphics 补丁仅含 float 重载 / item decorator / tooltip 扩展，**不触 flush 语义**。

**事实链 / Chain of facts**：

1. Screen 渲染的 `GuiGraphics` 由 `GameRenderer.render` 构造，bufferSource = `RenderBuffers.bufferSource()`；
   全程 `managed=false`——vanilla 只在记分板与物品激活动画两处用 `drawManaged` 包裹。
2. `fill` 五参→七参链与 `drawString` **每个图元末尾**调 `flushIfUnmanaged()`；unmanaged 下即
   `flush()` = `bufferSource.endBatch()` + depth test 关/开。`renderOutline` 是 4 次 `fill`。
3. `BufferSource.getBuffer`：同类型 QUADS（`canConsolidateConsecutiveGeometry()=true`）可续攒，
   **但攒批存活窗口只在连续两个同类型图元之间，而每图元后必 flush——窗口恒空**；
   共享↔共享类型切换才 endBatch 上一共享批；切 fixed 类型不清共享批。
4. `RenderBuffers.bufferSource()` 的 fixed 表只含方块/实体/glint/destroy 类型，**无 font**——
   字体走共享缓冲。
5. **净结论：Screen 渲染中绘制序 = 提交序，逐图元落盘，不存在「fill 全落再 text 全落」的两段式。**
   两段式是逐图元 flush 引入之前的旧语义；per-node flush 注释里的「two-pass buffer flush」正属旧口径。

**对既有机制的三点改判 / Three verdicts**：

1. **per-node `g.flush()` 是空 flush**：缓冲已被上一图元的 auto-flush 清空，每次成本 ≈ 2 次真实
   GL depth-test 翻转 + 空 endBatch + fixed 表扫描。FlushGate 实测 −2.87ms ÷ 2048 次 ≈ 1.4µs/次，
   与该成本签名吻合——**试验收益全部来自删空 flush，与门控、批序、时序零关系**。
2. **flush 时序对 z 序零影响**（逐图元语义下序只由发射序决定）→ q04 破绽不可能由门控时序产生，
   必来自试验并行的发射序改动——方案 PERF-8 行明载「文本层后置」：延迟文本统一画，低层节点的
   文字自然浮上高层节点体。登记册 36 原怀疑（remote-lerp 判定/提交时序错位、批语义帧级窗口）
   **均不成立——不存在窗口**。
3. **「文本层后置」在逐图元语义下纯负收益**：延迟不减少 flush 次数（每字符串照样逐个落盘），
   只损失遮挡序 → **永久弃案**，FlushGate 门控不再重设计。

**新形态 PERF-8′（死 flush 清除）**：删除 `drawNode()` / `drawCommentNode()` 三处空 `g.flush()`
并把注释归真——零 z 序风险（绘制序=提交序可证），收益即试验实测的 −2.87ms。
`pendingOverlay`（A=5 报告框）**保留**：报告框必须后画于全部节点，这是 A/B/C 层级的**绘制序**
设计而非批语义，逐图元时代理由照旧成立（若在节点循环内就地画，后画的更高 B 层节点体会盖住它）。

方法论注：登记册 36 原记「headless 锚测覆盖不了批序」——本次取证表明批序根本不需要测：语义可证。
实机视觉回归只对「删除后画面无变化」做一次确认。

/ The audit read the runtime jar (NeoForge 21.1.233) instead of trusting memory: in 1.21.1 the
Screen-side `GuiGraphics` flushes per primitive (every `fill`/`drawString` ends in
`flushIfUnmanaged()`; screens never run managed; the fixed-buffer table has no font types), so
draw order equals emission order and the old "two-pass flush" never happens. Verdicts: the three
per-node `g.flush()` calls are empty flushes (~1.4µs each — the entire −2.87 ms FlushGate win came
from deleting them); flush timing cannot affect z-order, so the q04 break came from the trial's
text-last component; text-last batching is a pure loss now and is permanently shelved. PERF-8′ =
delete the three dead flushes (provably zero ordering risk); the A=5 pending-overlay deferral stays
(it is draw-order layering, not batch semantics).

---

## 四、优化清单 / Optimization Backlog

> 下表按 **2026-11-14 实测（§3.7）重排**：连线 ≫ 节点层 > 文字 > 缓存/布局；预期收益一栏
> 同步按实测修正（原静态估算的偏差见 §二）。

| ID | 改动 | 预期收益 | 风险 | 备注 |
|---|---|---|---|---|
| **PERF-2** | **连线三刀（实测第一优先）**：bbox 裁剪 + 视口内分段截取（单调贝塞尔二分反解 t）+ `steps = clamp(可见弦长×0.15, 6, 48)`；进一步可自定义 `RenderType` 批提交 | 连线 fill 3–5×+ | 中（外观简化已拍板，§八 Q3） | **2026-11-14 前三刀已落地**（`NodeWireRenderer.bezier` 重写 + `crossT` 锚测）；**2026-11-21 后手落地（§3.8 取证后可行）**：①批提交——A=2 全段攒同一 `RenderType.gui()` 批、段末一次 endBatch（公共 `bufferSource()` 直用，同类型 QUADS 连续请求续攒；免逐 fill 自动 endBatch 万级次/帧），无需注册自定义 RenderType；②pose 局部宽 + 屏幕下限——线宽 = max(2 局部像素 × zoom, 0.75 屏幕像素)（基宽 2 局部像素为 2026-11-21 实测**二轮拍板「整体变宽」**：非低缩放专项、全缩放段等比；0.75px 下限防低缩放亚像素断续），发射从逐行 DDA 改旋转四边形（亚像素宽唯一形态），两端外扩半宽防接头豁口、scratch 复用零分配（条目 14 纪律）；③三条画线路径统一（连接 / 本地拖拽 / 远端临场预览）。命中侧 `WireGeometry` 不受影响；锚 `WireBatchGeometryTest` 6 条 |
| **PERF-7** | 调试统计（§3.2） | —（使能项） | 低 | **已落地**（F9 HUD + 侧栏运镜版自动性能测试，§3.6） |
| **PERF-8** | ~~提交收敛~~ **死 flush 清除（PERF-8′，2026-11-21 取证后改判，§3.8）**：删除 `drawNode()` / `drawCommentNode()` 三处空 `g.flush()`（1.21.1 逐图元语义下零作用）；注释归真 | 同试验实测 −2.87ms（其全部来源即删空 flush，§3.8 改判 ①） | 低——绘制序=提交序可证，零 z 序风险 | ~~按层提交 / 文本层后置~~ **永久弃案**：q04 破绽根因即文本后置（§3.8 改判 ②③），FlushGate 不再重设计 |
| **PERF-1** | 文字 LOD：`zoom < 0.25` 跳过次要文字（引脚标签 + encap 摘要，标签计算一并省——I18n 查表 / `privateBandPinLabel` 分配 / 输出侧 `font.width` 测量）；标题 / 警告 / 锁名 / 在场者行恒画；展开编辑节点不降档 | 上限 ~10%（实测修正，非 2–4×） | 低（视觉） | **2026-11-21 已落地并实机拍板**（`NodeRenderer.detailText` 纯逻辑 + `NodeRendererTextLodTest` 锚）：初值 0.5 实测过早——「0.5 时节点还清晰可见」，**拍板 0.25**（同日缩放下限扩到 0.125，0.25 = 下限 2 倍恰为节点不可读边界）；注释节点正文（内容而非 chrome）不降档 |
| **PERF-4** | 文字缓存：`I18n.get` / `FormattedCharSequence` / `EvalSnapshot` 代际 | 与 PERF-1 合计 ~15% | 低 | 维持原序「排在连线批复测之后」——PERF-1 落地后低缩放场景的文字查表已大头消减，剩余形态与「语言切换失效」风险（§七）值不值，**按复测数据再定** |
| **PERF-3** | 每帧派生数据缓存（排序/索引/锁表/选中集按 `graphGeneration` 失效） | 消除卡顿尖峰（非帧时主项，实测 1/24） | 低 | 维持；不改变画面 |
| **PERF-9** | 布局单遍化（宽高/展开高度/引脚坐标每帧一次） | 尖峰项（原 10–20% 系高估） | 低-中 | 维持「与命中侧同源」约束 |
| **PERF-10** | 网格 LOD | 小（实测 0 节点 canvas 0.61→0.73ms @0.25，480p 可忽略） | 低 | 大分辨率再评估 |
| PERF-5 | 连线几何缓存 | 连线批后大概率不再需要 | 中 | **实测后搁置**：截取+封顶可能已够 |
| PERF-6 | 离屏纹理缓存（`RenderTarget`） | 待测 | 中高 | 维持「低于验收线前不做」 |

**参考验收线**：1024 节点、`zoom ≤ 0.5`、静止画面 ≥60 FPS（RTX 4060），
平移时 p95 帧时间 ≤16.7ms。低于此线前不做 PERF-6。

---

## 五、GPU 可行性 / GPU Acceleration

### 5.1 前提

Minecraft GUI **已经在 GPU 上**：`GuiGraphics.fill` / `drawString` 把顶点写进 `BufferBuilder`，
按 `RenderType` 批量提交，帧末由 `RenderSystem` 刷到 OpenGL。全仓只有两处直接碰
`RenderSystem`（`EditPanel.java:636`、`GraphEditor.java:1623` 的 `depthMask`）。
不存在「从 CPU 切到 GPU」的开关。

### 5.2 可选方案

| 方案 | 做法 | 改动面 | 风险 | 收益 | 建议 |
|---|---|---|---|---|---|
| 离屏纹理缓存 | 图内容渲染到 `RenderTarget`，平移/缩放只 blit | 中高 | 文字缩放糊、失效管理、显存、flush 顺序 | 平移大图时中高 | POC 后再定 |
| 自定义 RenderType / shader | 贝塞尔线在 GPU 细分 | 高 | 需注册；Iris/光影兼容不确定 | 仅大量连线时 | 不做 |
| 实例化四边形 | 一 draw call 画所有节点 | 高 | 1.21.1 GUI 管线不支持 instancing | 低 | 不做 |
| 每帧工作缓存 | 排序/索引/布局按代际缓存 | 低 | 低 | 中高 | **先做（PERF-3 + PERF-9）** |
| 文字 LOD | 缩放过小时跳过文字 | 低 | 低 | 中高 | **先做（PERF-1）** |

### 5.3 结论

- 性能优化先走 **PERF-2（连线三刀，实测第一优先）**，不碰渲染后端；PERF-3/9/1/4 按连线批复测的剩余占比再排。
- 只有在测量证明「每帧顶点生成」仍占大头时，才评估 `RenderTarget` POC；
  该项应另立文档，不并入本计划。

### 5.4 外部参照：Blender 节点编辑器 / External reference: Blender's node editor

2026-11-14 对 Blender 主分支做了稀疏浅克隆、只读复核（未摘抄代码），结论：

- **批处理**：所有连线每 256 条一批实例化；插槽每节点最多 32 个一批；同类控件合成一次调用。
- **GPU 几何**：曲线、箭头、虚线、圆角、描边由 shader 从参数生成，CPU 不逐段采样。
- **LOD**：缩放低于约 0.2 时整类跳过插槽 / 标签 / 分组细节，只留轮廓与标题。
- **缓存**：每棵树一份拓扑缓存（链接 / 插槽数组、邻接、拓扑序），节点声明按类型缓存；
  布局结果每帧算一次后供渲染、命中、滚动共同复用。
- **异步**：节点预览走后台任务，只算可见输出，最大边 128 px；绘制线程不等待。
- **裁剪**：节点 AABB 与视口求交；连线按 x 范围快速剔除。

可借鉴：LOD、拓扑 / 布局缓存、预览异步。（~~提交收敛、文本后置~~ 2026-11-21 弃案：Blender 可批是因为它自己
攒顶点；1.21.1 `GuiGraphics` 逐图元自动 flush（§3.8），本端不存在可收敛的批。）
不可借鉴：实例化与自定义 shader（1.21.1 GUI 管线不支持）、事件驱动零重绘（MC `Screen` 每帧重画）、
离屏纹理（待测，见 PERF-6）。

---

## 六、实施顺序 / Order

```
PERF-7（采样）＋ 实机测量（§3.7）                          ← 2026-11-14 完成
   ↓
PERF-2（连线三刀：bbox 裁剪 + 分段截取 + 步数封顶）          ← 2026-11-14 落地
   ↓
（同一场景复测）
   ├─ 达标（≥60 FPS @1024@0.25）→ PERF-5 / PERF-6 永久搁置，线收尾
   └─ 未达标 → PERF-8′（死 flush 清除，§3.8）→ PERF-1（文字 LOD，初值 0.5 → 实机拍板 0.25）
                → 连线批提交 + pose 局部宽（基宽 2 局部像素 + 0.75px 下限，2026-11-21）
                → PERF-4（文字缓存）按复测再定（本轮暂缓）
   实际路径：未达标分支走完，**2026-11-21 复测达标（82.5 FPS / canvas 11.47 @1024@0.25，§3.7）**
   → PERF-5 / PERF-6 永久搁置，线收尾（平移 p95 与视觉回归清单均已过实机）。
```

每步验收：`./gradlew test` 绿 + 同一场景 p95 帧时间不劣化 + 手动视觉回归。
构建与测试遵循 `CLAUDE.md`：后台执行，完成通知后取一次最终结果。

---

## 七、风险 / Risks

| 风险 | 缓解 |
|---|---|
| 测量受 VSync / 限帧污染 | 先关 VSync、无限帧率，再记录数据 |
| 世界渲染混入 GUI 帧时间 | 虚空世界 + 单独统计 `canvasNs` |
| LOD 被玩家视为「功能消失」 | 阈值可配置；只隐藏不可读尺寸的文字；保留标题 |
| 缓存失效错误（图整替换、子图切换、语言切换） | 缓存键包含 `graphGeneration` / encapId / 语言版本；配单测 |
| ~~提交收敛破坏图层顺序~~ **已随取证关闭（§3.8）**：逐图元语义下 flush 时序不影响序，q04 根因是文本后置而非 flush；PERF-8′（删空 flush）绘制序=提交序可证。视觉回归清单仍保留：重叠节点、拖拽连线、编辑区、悬停报告框、锁定徽章（2026-11-21 实机全过） |
| 与功能开发冲突（近 60 天 60 次提交） | 功能冻结窗口；每项小提交 |
| 优化了错的地方 | PERF-7 先行；没有数据不做 PERF-5/6 |

---

## 八、开放问题 / Open Questions

1. 1024 节点全可见是否是**要支持的目标场景**，还是极端压力测试？影响是否值得做 PERF-6。
2. ~~低缩放隐藏引脚名的阈值（0.5 / 0.75）是否接受？~~ **已拍板（2026-11-21 实测）：0.25**——
   0.5 时节点还清晰可见，标签必须跟到节点不可读为止；见 §四 PERF-1 行。
3. ~~是否允许 `wire` 外观在极端情况下简化~~ **已拍板（2026-11-14）**：接受——`steps` 封顶
   48，1px 线宽下折线感可接受（随 PERF-2 落地）。
4. 是否需要把统计做成常驻调试 HUD（而非 F9 临时开关）？
5. 性能目标是否只针对 RTX 4060，还是要覆盖核显 / 低端卡？
6. ~~文本统一后置在极端重叠场景是否可接受？~~ **已弃案（2026-11-21 §3.8）**：逐图元语义下文本
   后置纯负收益（flush 次数不减、遮挡序受损，q04 根因），不再设计。
7. 布局单遍化是否允许把宽高 / 引脚坐标写回节点字段（需与命中、空间索引强制同源）？

---

## 九、不做的事 / Non-goals

- 不更换 `GuiGraphics` 后端，不引入 GL 直绘 / 实例化。
- 不为 GUI 单独开渲染线程。
- 不改变 MC `Screen` 每帧重画的模型：靠缓存把「每帧重算」变成「每帧读缓存」，不引入脏区域跳过帧。
- 不改 `GraphOp` / 求值 / 网络路径——本文件只处理渲染成本。
- 不把「视觉抖动」混进来：见 [`graph-editor-canvas-jitter-plan.md`](graph-editor-canvas-jitter-plan.md)。
