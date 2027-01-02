# AR 面板节点教程（长按 W）与旁观同步方案

> 状态：✅ 已实施（2027-01-03，全量 3270 测试绿；双客户端实机验收待做，步骤见下）
> 基线：`bc121ddd`（公式教程补全修复之后）
> 相关：[AR 图面板方案](./ar-graph-panel-plan.md)、[协作方案](./collab-plan.md)

## 需求

1. AR 编辑态悬停**有教程的画布节点或常驻节点库条目**时，显示与普通编辑器一致的原提示与长按进度；按住 W 触发同一套可操作教程（课程、宿主过滤、650ms 阈值、取消规则全部复用）。
2. 教程**真实绘制在世界中 AR 面板的内容面上**，随面板位置、角度、尺寸变化（走既有 `ArPanelContentSurface` 离屏画笔，不占本机 HUD）。
3. **旁观者实时看到同一教程与操作者的实际操作**（步骤切换、光标、拖动、连线等练习变化）：走既有 AR 旁观（`ArPanelStreams` presentation）、权限（占用权归操作者）与同步（24 Hz 采样 + 变更去重）机制；旁观只读；中途加入能看到当前进度；退出 / 关闭 / 断连后面板还原为实时图。
4. 练习与真实图、存档、设备输出、旁观者个人教程进度隔离；服务端权威 + 最小数据面（不发整图、不逐帧发包）。
5. 保留搬动面板时的 W 移动、Alt 转视角、文本输入与快捷键；旁观、拖动、子界面、性能测试等场景不得误触；不全局放开其他自定义画布；普通编辑器不回退。

## 现状与缺口

- 教程触发链已存在：`TutorialController.hint()` 逐帧悬停命中（画布节点 + 节点库条目）→ `TutorialHold` 650ms 长按 → `TutorialOverlay` 可操作课程；`GraphKeyRouter` 在输入框与弹层之后调 `beginHold`。教程只接管画面与输入，宿主图、协作会话、回执都不动。
- **AR 被硬排除**：`AbstractGraphScreen.render` 的提示分支带 `!(this instanceof ArGraphScreen)`；教程输入坐标按窗口 GUI 坐标直传，AR 需要「指针射线 ∩ 面板 quad → UV × 逻辑画布」换算。
- 旁观通道现状：操作者每秒 24 次采样 `ArGraphPresentation.capture(editor)`（瞬时 UI 状态 NBT，≤21 KB，状态不变则复用上一版详情），服务端按订阅转发；旁观方 `ArPanelSpectatorView` 把详情套在共享图副本上重绘。教程的练习图是 `NodeGraph.isolatedPreview()` 独立图，不在此通道内。

## 方案

### A. 操作者侧：AR 启用长按 W

- `AbstractGraphScreen.render` 提示分支去掉 AR 排除；失焦 / 性能测试 / 待机等既有守卫不动。
- 新增输入坐标钩子 `tutorialPointer(mx, my)`（默认恒等）：最终输入方法把坐标折算后再喂 `tutorial.*`。`ArGraphScreen` 覆盖为面板命中投影（出界给 OFF_PANEL 哨兵，不进教程）。按下走 `tutorialPress`（滚轮仍走 `tutorialPointer`，不得重新锚定）：画布内按下以当次投影 `tutorialFold.anchor` 并更新悬停，屏外按下 `reset`——残点不泄漏。拖拽 `tutorialDrag`：**位置 = 当次投影**（绝对坐标随鼠标重对齐，接线点得到点得到），增量 = 相邻投影差（倾斜/缩放跟手）、首次与出界重入后归零（平移不跳、偏移不积累）；出界冻结在最后有效点。松手 `tutorialReleasePoint` = 当次有效命中，出界取最后有效点，折算器随松手复位（撤屏亦复位）。教程手势期间悬停由折算层锁定（`tutorialPressing`），逐帧重算不写哨兵——线头冻结而非消失。普通编辑器走恒等折算，行为不变。
- 新增宿主窄钩子 `GraphEditor.Host#tutorialBlocked()`（默认 false）：`ArGraphScreen` 在**搬动面板 / Alt 转视角 / 子界面打开 / 未就绪 / 等待关闭 / 画布按住未松**时返回 true，`TutorialController.eligible()` 一并拒绝——这就是「不全局放开其他自定义画布」的落点。
- W 移动保留：搬动面板时按键由 `ArPanelCarry` 先于 `super.handleKeyPressed` 消费，`beginHold` 根本看不到 W；Alt 转视角、文本输入（聚焦输入框优先于 `beginHold`）、快捷键序列同理不动。
- 教程激活后照旧整体接管输入（含 Esc 退出回原 AR），与普通编辑器同语义。

### B. 旁观侧：教程状态走 presentation 通道

- `capturePresentation` 在 `tutorial.active()` 时改为只发 `{tutorial: …}` 详情（Kind 仍 GRAPH）；旧客户端解不出教程时自然回退到共享实时图（降级安全）。教程不激活时照旧发 `{graph: …}`，旁观即还原实时面板——退出 / 关闭 / 断连（stale 2.5s）都落回这条路径。
- 新增 `ArTutorialPresentation`（`client.editor`）：
  - **capture**：课程键 + 课堂状态（phase/step/narration/cue/wiringRound、demoMs/durationMs、对白行键与历史、motion/caption/label、接线表 Port 对）+ 时序回放态（index/elapsed/playing）+ 练习画布（camX/camY/zoom、拖线 pending、误接 attempted、panButton）+ 手调面板（展开、面板相机、草稿节点字段、数字框半截输入）+ **回看滚动（history/historyOffset）** + **首次登场相对时钟（entranceMs，`TutorialEntrance#seek` 语义）**。
  - **watch 副本**：旁观方用同一套 `TutorialOverlay`/`TutorialCanvas`/`TutorialLesson` 渲染，只喂 `applyRemote`，不接任何输入方法。首次登场随快照展示与跳过：`seek` 进 preview 钉住操作者的时钟，动画停在末帧也**绝不自动揭幕**（只有快照撤掉登场才揭示）；揭幕/跳过/回看都随快照走。`TutorialPreferences` 全程不写（旁观者个人进度隔离）。
  - **按包套用**：`adopt` 只在快照对象变化时 `applyRemote`（同一对象 = 未变化跳过），逐帧渲染不会把本地平滑推进（演示时钟、拖线、回看滚动）反复覆盖回上一包的值；换课或 `reset` 后强制重放。
- 课程键 = `类型 id[+自定义 id][#链序]`：内置按 `TutorialRegistry.builtIn` + `SignalTutorials.next` 链枚举建 IdentityHashMap，自定义走注册表。旁观方解析不出课程（附属缺失）时回退实时图。
- 时钟语义：课堂演示时钟由快照拨准，副本本地只做平滑推进、**不自动翻步骤**（`TutorialLesson` 加 remote 标志：`tick` 不落线不换幕、`fitNarration` 不改 durationMs——各客户端按各自语言渲染对白打字）。这样旁观不会因语言差异的台词时长跑偏。
- 最小数据面：详情随既有 24 Hz 采样、状态不变则 `reuses` 去重（练习静止时零流量）；演示动画期间详情约 1 KB 级、24 Hz，有界；**真实整图从不进这条通道**。练习图本身只有课程的几个节点。
- 光标 / 拖线线头沿用既有 u/v 同步 + `ArPanelMotion` 逐帧插值；进出教程时指针瞬移（与 idle/settings 进出同款 `sameScope` 规则）。

### C. 隔离与清理

- 练习只在 `NodeGraph.isolatedPreview()` 上进行，`sendOp` 出口零调用；设备输出（服务端求值）看不到练习图；存档不含练习。
- 清理三出口：教程关闭（Esc/完成）→ capture 回落图状态；操作者关屏 / `removed` → `tutorial.reset()`；旁观方 `reset()`（换人 / 换 epoch / 退出分享）→ 丢弃 watch 副本。

## 测试

- 课堂/画布/面板 capture→apply 往返、课程键（内置 + 链 + 自定义）解析。
- remote 时钟不自动翻步骤；未知课程键回退；教程消失后 watch 清理、图状态回落。
- `ArPanelViewState` 详情变更去重（教程状态变化才升版）。
- 长按资格：`tutorialBlocked()` / 输入框聚焦 / W 已被图动作占用时不触发；W 按住期间字符与重复键被吞。
- 隔离：练习操作不发 `GraphOp`、不写 `TutorialPreferences`、不动宿主图。
- 拖拽折算（`TutorialDragFoldTest` / `TutorialDragRoutingTest` / `ArTutorialWiringTest`）：按下锚定、增量 = 相邻投影差、出界冻结、重入重对齐且增量归零、松手取有效点并复位；**真实入口链**（mouseClicked→tutorialPress→mouseDragged→mouseReleased）非零起点拖线落实际目标、连拖两次与重入不偏移、滚轮不重新锚定、屏外按下作残点；源码接线断言钉住 AR 的 anchor/reset/release 真实调用；折算值进画布、冻结不转发但吞手势、普通编辑器保持窗口增量原样。
- 登场与回看同步：`entranceMs`/`historyOffset` 随快照往返、揭幕/跳过随快照走、副本不写旁观者偏好；同一快照逐帧重放不覆盖本地平滑推进（按包套用）。

## 双客户端验收（实机）

1. `gradlew runClient -Pusername=Player1` + `runClient2 -Pusername2=Player2`，同图放两块 AR 面板宿主；P1 打开面板编辑态，悬停教程节点见提示与长按进度，按住 W 进教程。
2. P2 看同一面板：应看到同一课程画面与 P1 的光标、拖线、接线、步骤切换；P2 全程只读、自身教程进度（config 属性）不变。
3. P1 Esc 退出教程：双方面板同时回到实时图；P1 关屏 / 断线：P2 面板在 stale 窗口后还原实时图。
4. P2 中途进图：最迟 1 秒内看到当前教程进度。
5. 回归：搬动面板 W 移动、Alt 转视角、文本输入、快捷键、子界面（NBS/像素）、性能测试期间无教程误触；普通编辑器长按 W 教程不受影响。
