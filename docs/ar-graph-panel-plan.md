# AR 图面板 · 世界空间弹出图编辑器（方案）

> 状态：🚧 施工中（批 0 起）。交互形态经维护者三项拍板（§二 D1–D3）；
> 落地状态随批次更新到 §九。
> 关联：`client/PortableTerminalScreen`、`client/editor/AbstractGraphScreen`、`client/editor/GraphEditor`、
> `network/EditSessionRegistry`、`network/GraphEditOpPacket`、`compat/SablePoseHelper`、
> `docs/monitor-hud-mode-design.md` §八（FBO 教训）、`docs/code-architecture.md`（AR HUD 锚定字段红线）。

## 一、背景与目标

便携终端 2D 平面选中设备后，目前只能开**全屏**图编辑器（`AbstractGraphScreen` 家族）。
本次新增 **AR 式弹出**形态：把该设备的图编辑器弹成世界里的一块悬浮面板（参考 Apple 头显的空间窗口），
在世界中可见、可拖动、可多人同见同操作，并能锚到 Sable 结构随结构移动旋转。

目标：

1. 终端详情卡新增「AR 弹出」入口，弹出后面板出现在玩家视野前方，自由光标直接点选/拖拽编辑；
2. 面板可拖动放置；锚点落在 Sable 结构内时自动挂到该结构局部坐标系，随结构移动/旋转；
3. 多人同步：其他玩家可见该面板、可打开并操作同一张图（编辑链路复用既有 op 会话）；
4. 全屏「Edit」入口与行为完全保留。

不在范围（§十）：设备专属侧栏页（显示器布局/雷达设置等）进 AR 面板；面板旋转拖柄；历史
「AR HUD 锚定」`am/ay/ap` 字段族（`docs/code-architecture.md` 明令不复活）。

## 二、决策记录

| # | 决策 | 理由 | 未采纳的备选 |
|---|------|------|--------------|
| D1 | 交互 = **自由鼠标光标**：面板打开时鼠标解锁，指针落在面板上即点按/拖拽；转视角按住修饰键暂握鼠标 | 头显点按语义最贴合；MC 里 Screen 打开即解锁光标，实现最顺（维护者拍板） | 准星瞄准点按；双模式可切换 |
| D2 | 入口 = 终端详情卡**新增「AR 弹出」**，与全屏「Edit」并存 | 不动现有流程，风险最低（维护者拍板） | 选图后默认 AR 弹出 |
| D3 | Sable 跟随 = **锚到结构随结构走**：锚点落于结构内/面上即挂局部坐标系，随结构移动旋转 | 结构开走面板跟着走是本模组的硬场景（维护者拍板） | 跟随玩家视角；两者结合 |
| D4 | 面板 = `ArPanelEntity` 实体 | 多人可见/追踪/存档/交互免费拿到原版实体机制；拖拽走自有限流 C2S | 区块 BE（不可悬空）；纯包同步注册表 |
| D5 | 图身份 = `(level, BlockPos)` + `ownerNodeId`，与 `GraphOp` 一致；面板只是视图 | op/协作/全量同步链路零改动复用 | 面板自带图副本（挪到批 4 远程会话才引入） |
| D6 | 编辑器内容上世界四边形走 **GUI 阶段离屏渲染 → 世界 quad 采样**，刀尖批实机定案降级链 | GraphEditor 是 GuiGraphics 立即模式 + EditBox 真控件，无法 BER 直绘重写 | FBO（有过 §八 教训，见 D7）；BER 直绘全量重写 |
| D7 | 与 `monitor-hud-mode-design.md` §八 FBO 弃用案**显式区分**：该案是「世界阶段写 FBO + 批处理 BER 采样渲染目标纹理」两坑；本场景 FBO 写入放 **GUI 阶段**（避开视口重置），采样坑用降级链兜底，**批 0 必须实机验证** | 不能把别处的实证结论原样背过来，也不能无视它 | 无视教训直接全量铺 FBO |
| D8 | 同 `(level, graphPos)` 只保留一面板；重复召唤 = 移到召唤者面前并聚焦 | 多面板同图易乱；召唤即找回 | 允许同图多面板 |
| D9 | 远距编辑（面板拖离宿主方块 128 格门）收进**批 4 远程图会话**，与距离门「面板邻近」豁免**同批落地** | 只放开门不给图源 = 静默编辑空图，比拒绝更糟 | 一开始就做全量远程会话（刀尖过重） |

## 三、总体架构

```
终端详情卡「AR 弹出」→ C2S ArPanelSummonPacket（限流；服务端校验可达性=扫描同门）
  → 服务端生成/找回 ArPanelEntity（图身份 = (level, BlockPos)）
       ├─ 世界锚定：pos + yaw/pitch（召唤时面向召唤者）
       └─ Sable 锚定：subLevelUuid + 局部位姿（每 tick 经 logicalPose 变换回世界）
  → 客户端 ArPanelRenderer：面板世界四边形 + 边框
       └─ ArPanelContentRenderer：GUI 阶段离屏画 GraphEditor → 纹理 → 世界 quad
  → 玩家右键面板（或召唤即打开）→ ArGraphScreen（自由光标）
       └─ 指针射线 ∩ quad → UV × 虚拟画布尺寸 → handleMouse*（GraphEditor 命中测试）
       └─ 编辑走既有 GraphEditor.sendOp → GraphEditOpPacket → EditSessionRegistry
```

## 四、面板几何与渲染

### 4.1 面板基（右手系红线）

面板 quad 的局部基 **`right × up = normal`**，否则 det = −1、内容镜像（`AmplifierComputerStatesTest`
同款断言进单测）。JOML `Matrix4f.set` 16 参为**列主序**。默认面板尺寸 2.0×1.2（5:3），
虚拟画布 **1280×768**（恰 5:3，同 §八 正例）；FBO 与 quad 宽高比必须一致。

### 4.2 内容渲染管线（刀尖批 0 实机定案）

写入侧（GUI 阶段）：绑定离屏 `RenderTarget` → 构造 `GuiGraphics` → `GraphEditor.renderBg`
（图层 A0–A5）+ 控件层 → 解绑回主目标。
读出侧（世界阶段）：`ArPanelRenderer`（实体渲染器）或 `RenderLevelStageEvent` 立即模式画 quad。

降级链（每级失败换下一级，落地注记写明走到了哪级）：

1. **直接采样**离屏纹理画 quad（写入在 GUI 阶段，避开 §八 的世界阶段视口重置坑）；
2. **复制到普通纹理**再采样（§八.1 的 glCopyTexSubImage2D 手段；此处仅少量面板可接受，
   例外理由写进落地注记）；
3. **BER 直绘简化投影**（节点/连线/标题按显示器同款 `PoseStack + drawInBatch` 投影，
   仅可看不可精修）——功能降级必须明示维护者，不硬扛。

### 4.3 输入映射

- `ArGraphScreen extends AbstractGraphScreen`：透明 Screen（不压暗世界），继承 JOIN/LEAVE、
  `sendOp`、perf 锁、idle 唤醒等既有生命周期；图能力面取 `HostGraphScreen` 同款（通用图编辑）。
- 鼠标事件坐标 = 当前指针射线 ∩ 面板 quad 的 UV × 虚拟画布尺寸 → `handleMouse*`
  （`AbstractGraphScreen` 的 `mouseClicked` 等是 final，转发口 `handleMouse*` 可覆盖）。
- 虚拟画布尺寸：GraphEditor 变换读 `host.asScreen().width/height`（编辑包内 24 处）。
  **已定案（批 1）**：加 `Host.canvasWidth()/canvasHeight()` 小缝（默认 = 真实屏幕宽高，
  24 处机械替换）；`ArGraphScreen` 覆盖为 1280×768。选缝不选「对尺寸说真话」的原因：
  面板宽高比要固定 5:3（多人同看不能随各自窗口比例变形），EditBox/侧栏几何跟着
  `c2sX/s2cY` 走、零改动可用。
- **转视角**：按住修饰键（拟 RMB/Alt）暂握鼠标旋转相机——复用 `ControlSeatInputHandler`
  已导出的 `LocalPlayerMixin.turn()` 原始鼠标增量。
- **拖面板**：抓面板头栏 → 相机平面内拖；拖动中滚轮推拉深度。Esc 关交互界面，面板留在世界。

## 五、多人与数据面

- **可见**：实体追踪，任何人可见面板与其内容（内容渲染对远端玩家同样跑，非焦点面板降频，§十）。
- **可操作**：任何玩家可右键开 `ArGraphScreen`（无权限模型，与方块编辑一致）；op 进
  `EditSessionRegistry` 既有广播/ACK/REJECT 契约，零改动。JOIN 在 `added()`（resize 洪水教训）。
- **面板移动**：拖拽期间 C2S 移动包（沿 `GraphDragStreamTracker` 同款 100ms 节流 + 松手收口），
  服务端权威，客户端平滑（0.12/帧 smoothstep，收敛时长 > 同步间隔——packet-flood 线教训）。
- **图数据源**：
  - 批 1–3：客户端 BE（`level.getBlockEntity(graphPos)`，同全屏）；近距场景（终端扫描 ≤128、
    Sable 结构随船）即通。
  - 批 4 远程图会话：面板侧会话图拷贝（join 直连全量同步载荷，大图走既有 `BlobRegistry`）+
    `GraphRemoteApplier` 应用广播 op + **距离门「面板邻近」替代路径**（`GraphEditOpPacket`
    的 `MAX_EDIT_DIST_SQ` 门加一条：玩家在绑定该图的 `ArPanelEntity` N 格内亦可达）。
    两条同批落地。

## 六、Sable 跟随

- **识别**：召唤/拖放落点过 `Sable.HELPER.getContaining*`；命中则存 `subLevelUuid` +
  局部位姿（`pose.transformPositionInverse`；正向用 `SablePacketHelper.completedPose` +
  `transformPosition`——**含 scale 分量，勿手算 JOML**）。
- **跟随**：服务端每 tick 重算实体世界位姿（`logicalPose()`）；客户端渲染侧同样用
  `logicalPose()`（禁 `renderPose`）+ 平滑插值。位姿读取纪律同 `ControlSeatBlockEntitySable`。
- **回落**：`SubLevelObserver.onSubLevelRemoved` / UUID 查不到 → 解锚为世界锚定（停在最后
  世界位姿）；Sable 缺席走 `ModList` 门 + Throwable 回落（`SableAbsenceTest` 纪律，防类加载）。

## 七、结构与落点

| 新增 | 职责 |
|------|------|
| `entity/ArPanelEntity` | 面板实体：graphPos、锚定模式、位姿、NBT、交互入口 |
| `client/renderer/ArPanelRenderer` | 世界 quad + 边框；内容纹理采样 |
| `client/ar/ArPanelContentRenderer` | 离屏渲染 GraphEditor → 纹理；降级链 |
| `client/ArGraphScreen` | 透明交互 Screen：射线→画布坐标、look-hold、拖面板 |
| `network/ArPanelSummonPacket` 等 | 召唤/移动/状态同步（全部经 `AllPackets.rateLimited`） |
| `docs/ar-graph-panel-plan.md` | 本文件 |

复用不改：`GraphEditor`/`AbstractGraphScreen` 生命周期、`EditSessionRegistry`、`GraphOp` 契约、
`SablePoseHelper`/`SablePacketHelper`、`ControlSeatInputHandler` 鼠标增量、`TerminalRoutingTest` 族。

命名红线：不用 `am/ay/ap`（AR HUD 锚定历史字段）；统一 `ArPanel*` / 「AR 图面板」。

## 八、测试

- 无头：面板基右手系断言（`AmplifierComputerStatesTest` 式）；锚定位姿纯数学（含 scale 的
  `transformPosition` 对照、解锚回落）；UV↔画布坐标映射；`TerminalRoutingTest` 扩展（AR 入口）；
  `AllPackets` 限流注册纪律（`rateLimited(` 计数 = `playToServer` 计数）；REJECT/挂起契约不回退。
- 实机（维护者验收）：`runServer` + `runClient --no-daemon` + `runClient2` 三端；清单 =
  召唤/编辑落账重开不回滚、拖面板、双人同见同编（REJECT 回执不闩死）、Sable 结构随船跟随、
  Sable 缺席回退、远距拖动编辑（批 4 后）。
- 存档纪律：worktree 起客户端时测试存档落在 worktree `runs/`，退役前先复制回主仓
  `runs/client/saves/`。

## 九、落地状态

| 批 | 内容 | 状态 |
|----|------|------|
| 0 | 本设计文档 + 渲染管脚刀尖（实体 + 世界 quad + 离屏测试内容 + 右手系单测） | ✅ 实机收口（2026-12-25）：L/R、色阶满幅、棋盘、四角、标题全亮；采样=glCopyTexSubImage2D 复制回退（§4.2 ②），画布=窗口物理像素（Veil 重编 shader 窗口尺寸裁剪定案） |
| 1 | 终端「AR 弹出」+ GraphEditor 渲染 + 自由光标输入 + op 落账 | 🚧 代码已落（a5020b36），待实机：AR 钮/召唤/点选编辑/Alt 转视角 |
| 2 | 面板拖动 + 多人可见/可操作 | ⬜ |
| 3 | Sable 锚定跟随 | ⬜ |
| 4 | 远程图会话（会话图拷贝 + join 直连同步 + 距离门豁免） | ⬜ |
| 5 | 收尾（性能/上限/CHANGELOG/文档注记/全量回归） | ⬜ |

## 十、明确不做 / 后续

- 设备专属侧栏页（显示器布局、雷达视觉等）进 AR 面板——后续按需求另立项；
- 面板旋转拖柄/任意角摆放（v1 召唤时面向召唤者，Sable 锚定继承结构姿态）；
- 非焦点面板的 FBO 降频/距离剔除的细粒度调优（批 5 只做基础上限）；
- 历史「AR HUD 锚定」字段族不复活。
