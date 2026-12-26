# AR 图面板 · 世界空间弹出图编辑器（方案）

> 🔶 批 2 的单客户端交互和批 3 的 Sable 移动跟随已通过实机验证。联机与其他跟随场景待测。
> 交互决策见 §二 D1–D3，验收进度见 §九。实现入口见[代码架构](code-architecture.md)。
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
  批 1 加了 `Host.canvasWidth()/canvasHeight()` 小缝（默认 = 真实屏幕宽高，24 处机械替换）。
  **批 2 定案（2026-12-26 Mac 854×480 截图后）——两种尺寸只在 AR 边界相接**：
  - **物理尺寸**（离屏 FBO / 复制纹理 / 面板纵横比）= 窗口物理像素，批 0 的 Veil 窗口裁剪定案不变；
  - **逻辑画布**（编辑正交投影、控件布局、scissor、UV 换算、输入）= 窗口像素 ÷ GUI scale，
    与原版 GUI pass 及 `GuiGraphics.applyScissor` 的预期一致。混用两种尺寸即截图症状：scale 2 下
    427×240 的 `Screen.width/height` 渗进 854×480 的画布——图标条落在面板正中、图偏左上、
    裁剪框按 GUI scale 放大错位把右半下半裁掉、缩放锚点漂移 53 px 量级。通用编辑器零改动。
  - **两种取整（奇数窗口）**：1.21.1 `Window.getGuiScaledWidth/Height` 向上取整，鼠标事件坐标与
    `Screen.width/height` 都在这套整数里——指针射线的 NDC 分母与整数布局同用它；FBO 正交投影与
    UV 乘画布用未取整的那份（`GameRenderer` 同式）。1441×813 @3：481×271 对 480.33×271。
- **输入分流**：内容 quad 上的事件交给编辑器；内容 quad 正上方的**头栏带**（含边框的单一矩形
  `ArPanelViewMath.headerRect`，绘制与命中同源）左键拖动 = 移动面板；Alt 拖动转视角。面板拖动
  期间吞掉其余鼠标事件。拖动增量 = 投影后相邻两次画布坐标之差（窗口增量 × 比值是仿射近似，
  透视下会让拖拽锚点漂移）。
- **出界**：只清 hover，不把哨兵 `-1000` 交给编辑器（`mouseMoved` 收到它会让拖动中的节点飞走）；
  编辑器的拖动冻结在最后有效点，松手按最后有效点收尾；Alt 转视角不吞释放。
- **转视角**：按住 Alt 暂握鼠标旋转相机——复用 `ControlSeatInputHandler`
  已导出的 `LocalPlayerMixin.turn()` 原始鼠标增量。
- **拖面板**：抓头栏带 → 相机平面内拖（平面取抓点的法向深度，斜视首帧不跳；抓取偏移不变）；
  拖动中滚轮推拉深度（每格 0.5 格，1–16）。Esc 关交互界面，面板留在世界；关屏 / 撤屏都收口。

## 五、多人与数据面

- **可见**：实体追踪，任何人可见面板与其内容（内容渲染对远端玩家同样跑，非焦点面板降频，§十）。
- **可操作**：任何玩家可右键开 `ArGraphScreen`（无权限模型，与方块编辑一致）；op 进
  `EditSessionRegistry` 既有广播/ACK/REJECT 契约，零改动。JOIN 在 `added()`（resize 洪水教训）。
- **可见即真实图（批 2）**：一板一面——每个面板实体一张独立离屏面（FBO + 复制纹理 + 纹理位），
  不再被追踪即整面释放；有交互屏的面板画编辑器，其余面板画 `ArPanelSpectatorView`（绑定宿主的
  真实图，只读视图：不 JOIN、不发 presence、不建编辑区状态、不消费手势输入）。批 0 测试图案退役。
- **旁观者的 op 通道（批 2）**：编辑 op 只在会话内广播，旁观者 BE 副本原本没有 op 通道。
  `EditSessionRegistry` 的两处广播（ADD_NODE_REQUEST 的真实 ADD_NODE、通用广播含 MOVE_NODE）多走一条
  `ArPanelOpRelay` 只读中继：发给正在追踪绑定该图面板的玩家（编辑者跳过、跨面板去重——每人每条
  op 恰好一次），客户端走既有「UI 未开 → 直接应用到 BE」分支。不进会话、不改权限。
- **面板移动**：C2S `ArPanelMovePacket` 三阶段——起手申请所有权、约 100ms 一包的流（按住不动时
  500ms 续租）、松手/取消的最终落点。**服务端权威**，逐包裁定在 `ArPanelMoveRules.decide`（纯逻辑，
  单测覆盖）：三种包先过同一道门——真实面板、发送者是本图编辑会话成员（未打开者不占锁）、图可达
  （Sable 感知）、**玩家眼睛到面板当前位置的三维距离 ≤16 格**（远处的同图编辑者不能抢锁）。所有权只由
  成功的起手取得；流包只许当前合法持有人续租，没有起手 / 被拒过 / 已失效 / 已被接管的流包一律丢弃，
  绝不自行抢占空闲锁；收口包总是释放自己的所有权，失效锁每包清扫。落点再过：有限坐标与世界边界、
  拖动者 16 格内、**宿主世界坐标 128 格三维近距内**、单包位移 ≤12 格、区块已加载且不在实心方块内。
  - **坐标系**：Sable 子级宿主的 BlockPos 是绘图网格本地坐标，经 `SablePacketHelper.hostWorldCenter`
    （子级逻辑位姿 → Sable 位姿库，含 scale）换算到世界坐标再算距离；Sable 缺席时只有普通方块、原样
    返回；换不出来（位姿不可用）时位置门退化为可达性校验。不做批 3 的持续跟随（每次调用现读位姿）。
  - **边缘回拉**：面板当前位置不设离宿主的门——普通图在 128 格边缘朝外召唤时面板离宿主约 131 格，
    附近的合法编辑者可以一步步把它拖回宿主近距；但每一步的落点都必须回到近距内、步幅照旧受限，
    不开放远程编辑。
  - 不私发传送包（只重置拖动者的原版位移基准会让下一包相对位移重复叠加）。
- **客户端位姿**：原版实体位置只由服务端同步改写；显示位是另一份状态
  （`ArPanelPoseTracker`）：权威位到达时 0.12/帧 smoothstep 追上（收敛时长 > 同步间隔——
  packet-flood 线教训），本地拖动预测期间直写，松手 / 被拒后滑回最新权威位。渲染与点击命中共读
  显示位。
- **图数据源**：
  - 批 1–3：客户端 BE（`level.getBlockEntity(graphPos)`，同全屏）；近距场景（终端扫描 ≤128、
    Sable 结构随船）即通。
  - 批 4 远程图会话：面板侧会话图拷贝（join 直连全量同步载荷，大图走既有 `BlobRegistry`）+
    `GraphRemoteApplier` 应用广播 op + **距离门「面板邻近」替代路径**（`GraphEditOpPacket`
    的 `MAX_EDIT_DIST_SQ` 门加一条：玩家在绑定该图的 `ArPanelEntity` N 格内亦可达）。
    两条同批落地。

## 六、Sable 跟随

- **坐标系区分（Sable 1.2.2 / companion 1.6.0 `javap` 核实）**：`Sable.HELPER.getContaining*`
  只查绘图网格（±20M 块外的 plotyard），绝不对世界坐标调用。世界落点识别走：
  1. 以面板中心世界落点构造小包围盒（半宽 0.05 格），调 `Sable.HELPER.getAllIntersecting(level, box)` 初筛；
  2. 跳过已移除、空 `plot.getBoundingBox()`（`EMPTY` 或 `min > max`）及无效/`scale` 为零的子级；
  3. 用 Sable 位姿库 `completedPose.transformPositionInverse`（含旋转中心与 `scale`）换算到绘图网格局部坐标；
  4. 用共用极小容差（`BOUND_EPS = 1e-6`）的局部三轴 `[min - eps, max + 1 + eps]` 闭区间判定（允许舱内空气、吸收缩放结构表面逆变换的 IEEE 754 舍入误差，排除旋转 OBB 在世界 AABB 角落造成的误判）；
  5. 多个重叠结构同时命中时，按局部落点到局部盒中心距离升序、等距按 UUID 字典序确定性择一；
  6. 召唤、重召唤与合法拖放释放均严格按面板中心世界落点识别，绝不按图宿主盲绑；无命中则世界锚定。
- **完整姿态与跟随**：锚定存 `subLevelUuid` + 双精度局部位置 + 含滚转局部朝向四元数（`ArPanelEntity`
  以 `SynchedEntityData` 的 `OPTIONAL_UUID` + 双精度 `CompoundTag` 同步，避免 ±20M plotgrid 坐标的
  float32 量化漂移）。服务端每 tick 在 `ServerTickEvent.Pre` 按 `container.getSubLevel(UUID)`
  O(1) 查表（绝不扫全场）读 `logicalPose()`，位置经 Sable 位姿库 `transformPosition`（含旋转中心与
  `scale`）、朝向按 `q_sub * localOrient` 复合更新；客户端在 `RenderGuiEvent.Pre` 读取
  `partialTick`，按 O(1) UUID 查表读 `sub.lastPose()` 到 `sub.logicalPose()`（禁 `renderPose`、
  不改写借用的位姿对象），对 `position` / `rotationPoint` / `scale` 做线性 `lerp`、对 `orientation`
  做球面 `slerp` 后经 Sable 位姿库变换局部锚直出到 `ArPanelPoseTracker`（**不做二次低通滤波**，
  消除多帧率相对船体漂移）。渲染、点击、头栏与拖动四处共用 `arDisplayBasis()` 与
  `arDisplayX/Y/Z()` 同一基和位置；世界锚定面板保留批 2 smoothstep 平滑。
- **小量同步与持久化**：`ArPanelPoseSyncPacket`（S→C，含 `snap` 与 `anchored` 位）在
  `StartTracking`（支持后来者与重进世界）、召唤/重召唤、首个合法拖动解旧锚、拖放释放及解锚回落时
  发送；船体持续运动不每 tick 发包。NBT 新增可选 `AnchorSubLevel` / `AnchorLocalPos` /
  `AnchorLocalOrient` / `WorldOrient`（编解码下沉至纯 `ArPanelAnchorCodec`），旧存档（仅含
  `GraphPos`）兼容为世界锚定，坏数据安全降级。
- **拖动暂停、并发、跨维度清扫、卸载与真实移除**：
  - 拖动期间（`DragOwners` 持有有效锁）服务端暂停旧锚跟随；**首个合法 `MOVE` 即解除旧锚并广播
    `anchored=false`**（避免旁观客户端继续按旧锚跟随、也避免拖动者松手被旧锚拉回）；拖动预测保留
    按下时完整朝向。`END` / 被拒收口 / 超时 / 登出时，只要本次拖动应用过合法移动（含原来无锚拖进
    船体的情况），即按最后合法世界落点重判锚定并广播；无合法移动不改原锚。重召唤先 `cancelDrag`
    撤销并发旧锁再重判。
  - `DragOwners` 按面板所属 `ServerLevel` 维度限定清扫（`sweepIf` + `runWithSweepScope`），
    `decide`/`isOwner` 绝不跨维度静默删锁，全维度遍历后以 `purgeOrphanedDrags` 回收孤儿锁。
  - 通过 `SubLevelObserver.onSubLevelRemoved(sub, reason)` 区分真实销毁与暂时卸载：
    `SubLevelRemovalReason.REMOVED` 立即解锚回落为世界锚定（保留最后世界位姿与含滚转朝向）；
    `UNLOADED` 或 holding 存储命中（`holdingChunkMap.getHoldingSubLevel(uuid) != null`）保留锚定
    停在最后世界位姿等待同 UUID 重载；同时给加载时序（100 tick）与无 holding 证据的卸载态（200 tick）
    设置有界宽限，超时回落世界位姿防永久卡死。
- **可选依赖隔离**：`ArPanelSableBridge` 外层零 `dev.ryanhcode.*` 引用，全部 Sable 1.2.2 调用收进
  延迟加载的私有静态内部类 `SableImpl`，`ModList` 短路 + `Throwable` 兜底（`SableAbsenceTest`
  无 Sable 类加载器验证）。

## 七、结构与落点

| 新增 | 职责 |
|------|------|
| `entity/ArPanelEntity` | 面板实体：graphPos、锚定模式、位姿、NBT、交互入口 |
| `client/renderer/ArPanelRenderer` | 世界 quad + 边框；内容纹理采样 |
| `client/ar/ArPanelContentRenderer` | 离屏渲染 GraphEditor → 纹理；降级链 |
| `client/ArGraphScreen` | 透明交互 Screen：射线→画布坐标、look-hold、拖面板 |
| `network/ArPanelSummonPacket` 等 | 召唤/移动/状态同步（全部经 `AllPackets.rateLimited`） |
| `client/ArPanelDrag`（批 2） | 头栏拖动控制器（纯数学）：抓取偏移、相机平面、滚轮调深、流包节流与续租 |
| `client/renderer/ArPanelViewMath`（批 2） | 视口换算（纯数学）：两种尺寸与取整、指针射线、scissor、头栏矩形、出界释放点 |
| `client/renderer/ArPanelPoseTracker` + `ArPanelSmoother`（批 2） | 显示位姿与平滑（纯数学），实体位置不被显示逻辑改写 |
| `client/ArPanelSpectatorView`（批 2） | 旁观画笔：只读视图画绑定宿主的真实图 |
| `client/ArPanelClientState`（批 2） | 开屏包先于追踪包到达时的挂起重试 |
| `network/ArPanelMovePacket` + `ArPanelMoveRules`（批 2） | C2S 移动包；校验规则与拖动所有权（纯 JDK） |
| `network/ArPanelOpRelay`（批 2） | 广播 op 的面板旁观只读中继 |
| `network/ArPanelPoseSyncPacket`（批 3） | S→C 权威完整位姿同步包（含滚转，支持后来者 / 拖放回落 / 解锚） |
| `compat/ArPanelSableMath`（批 3） | 纯数学内核：含旋转中心与 scale 的正逆变换、含滚转四元数、局部三轴 `[min, max+1]` 判定与重叠确定性择一 |
| `compat/ArPanelAnchorCodec`（批 3） | 纯 NBT 双精度编解码器（零 `Entity` 依赖，防 ±20M plotgrid 坐标 float32 量化漂移） |
| `compat/ArPanelAnchorStateMachine`（批 3） | 锚定生命周期状态机：拖动暂停、加载宽限、卸载休眠与真实移除解锚 |
| `compat/ArPanelSableBridge`（批 3） | Sable 1.2.2 / companion 1.6.0 延迟加载直连桥（`ModList` + `Throwable` 隔离） |
| `docs/ar-graph-panel-plan.md` | 本文件 |

复用不改：`GraphEditor`/`AbstractGraphScreen` 生命周期、`EditSessionRegistry`、`GraphOp` 契约、
`SablePoseHelper`/`SablePacketHelper`、`ControlSeatInputHandler` 鼠标增量、`TerminalRoutingTest` 族。

命名红线：不用 `am/ay/ap`（AR HUD 锚定历史字段）；统一 `ArPanel*` / 「AR 图面板」。

## 八、测试

- 无头：面板基右手系断言（`AmplifierComputerStatesTest` 式）；锚定位姿纯数学（含 scale 的
  `transformPosition` 对照、解锚回落）；UV↔画布坐标映射；`TerminalRoutingTest` 扩展（AR 入口）；
  `AllPackets` 限流注册纪律（`rateLimited(` 计数 = `playToServer` 计数）；REJECT/挂起契约不回退。
  批 2 新增：`ArPanelViewMathTest`（scale 1/2/3 右下角可见可点、scissor 落在 FBO 内、奇数窗口
  1441×813@3 向上取整、头栏矩形含边框、出界释放点）、`ArLogicalCanvasAnchorTest`（混用尺寸复现
  漂移、统一后只剩取整差）、`ArPanelDragTest`（抓取偏移、斜视首帧不跳、滚轮调深、节流、续租）、
  `ArPanelSmootherTest`、`ArPanelPoseTrackerTest`（预测位姿与权威位分开、释放滑回）、
  `ArPanelContentSurfaceIsolationTest`（一板一面、离场释放、按引用撤销）、`ArPanelMoveRulesTest`
  （逐包裁定：无效输入 / 越权距离 / 瞬移 / 远处抢锁 / 无起手的流包 / 失效·换手 / 边缘回拉 /
  无宿主坐标系）、`ArPanelOpRelayTest`（新增与移动不丢、每人一次）、`ArPanelBatchWiringTest`
  （接线源扫）。
  批 3 新增：`ArPanelSableMathTest`（与真实 `Pose3d` 正逆变换含旋转中心/`scale` 对照、局部三轴
  `[min, max+1]` 允许舱内空气、旋转 OBB 角落误判排除、重叠确定性择一、含滚转右手系与头栏射线
  命中同源、最短弧 nlerp）、`ArPanelAnchorStateMachineTest`（拖动暂停、移动/未移动收口、加载宽限、
  `UNLOADED`/holding 休眠保留与重载恢复、`REMOVED` 与永久缺席回落、超时/登出/并发取消清扫）、
  `ArPanelSyncAndPersistenceTest`（`ArPanelPoseSyncPacket` 编解码、±20M plotgrid 双精度无漂移、
  NBT 往返与旧存档/坏数据兼容、客户端 `logicalPose` 连续平滑与解锚 `snap`）、`ArPanelBatch3WiringTest`
  （世界盒初筛、禁 `getContaining*`/禁 `renderPose`、UUID 查表、拖动并发与事件接线）、
  `SableAbsenceTest`（扩展覆盖批 3 桥与纯数学在无 Sable 类加载器下安全回退）。
- 实机（维护者验收）：`runServer` + `runClient --no-daemon` + `runClient2` 三端；清单 =
  召唤/编辑落账重开不回滚、拖面板、双人同见同编（REJECT 回执不闩死）、Sable 结构随船跟随、
  Sable 缺席回退、远距拖动编辑（批 4 后）。
- 存档纪律：worktree 起客户端时测试存档落在 worktree `runs/`，退役前先复制回主仓
  `runs/client/saves/`。

## 九、落地状态

| 批 | 内容 | 状态 |
|----|------|------|
| 0 | 本设计文档 + 渲染管脚刀尖（实体 + 世界 quad + 离屏测试内容 + 右手系单测） | ✅ 实机收口（2026-12-25）：L/R、色阶满幅、棋盘、四角、标题全亮；采样=glCopyTexSubImage2D 复制回退（§4.2 ②），画布=窗口物理像素（Veil 重编 shader 窗口尺寸裁剪定案） |
| 1 | 终端「AR 弹出」、自由光标编辑与图操作同步 | ✅ 已实现（`a5020b36`）。面板保留 HUD 绘制时机，四个顶点使用 `NO_OVERLAY`。2026-12-26 实机确认红屏已修复。 |
| 2 | 面板拖动 + 多人可见/可操作（含显示修复：逻辑画布统一 GUI 尺寸） | 🔶 **单客户端已验收**（2026-12-26 Mac 单端无问题；多人联调待实机）。见下方「批 2 落地注记」 |
| 3 | Sable 锚定跟随 | 🔶 **已实测确认面板随结构移动**（2026-12-26，Mac 单客户端，Sable 1.2.2）。仍需实测转弯与倾斜时的朝向和点击、拖出与换船、重召唤、存档重载、结构拆解和双人旁观。 |
| 4 | 远程图会话（会话图拷贝 + join 直连同步 + 距离门豁免） | ⬜ |
| 5 | 收尾（性能/上限/CHANGELOG/文档注记/全量回归） | ⬜ |

### 批 2 落地注记（维护者补充核查项）

| 核查项 | 结论 |
|--------|------|
| 多图共享一张静态纹理、关屏退回棋盘 | 已修：批 1 的单一静态画笔让全部面板共用一张纹理、关屏回落批 0 测试图案。改为一板一面（`ArPanelContentSurface` 逐面板 FBO / 复制纹理 / 纹理位，离场即释放、按引用撤销登记）；测试图案与 `setContentPainter/resetContentPainter` 退役 |
| 非编辑者 BE 对 ADD_NODE / MOVE_NODE 的实时更新 | 已修：广播 op 只到会话编辑者。加 `ArPanelOpRelay` 只读中继（两处广播站点），非焦点分支的 BE 解析接 `GraphBlockEntities.resolve` 适配器（此前只认 `GraphBlockEntity` 实例，组合式宿主漏掉） |
| 实体先定位再生成、开屏包与追踪包到达顺序 | 已修：`ArPanelSummonPacket` 先 `placeInView` 再 `addFreshEntity`；开屏包可能早于实体的追踪包到达，客户端 `ArPanelClientState` 挂起、每 tick 重试、3s 超时 |
| `removed()` 与 `onClose()` 的清理 | 已修：两条路径都收口面板拖动（发最终落点）并按引用撤销画笔登记；面板实体离场自动关屏；离开世界释放全部离屏面 |
| 旁观不走会主动上报 / 消费输入的编辑器路径 | 已落实：`ArPanelSpectatorView` 从不 JOIN / tick / 收输入，Host 的 `sendOp/saveGraph/toggleRunning` 为空实现；编辑器加只读守卫——`renderBg` 尾段不发 presence 心跳、不消化捏合手势 / 手柄输入，不建编辑区状态（`NodeEditStateFactory` 旧输入框回写 BUS 的路关闭）、不跑可能上传的 `refreshBusBandEditStates` |
| 原版 `RenderTarget.clear` 末尾 `unbindWrite()` | 已核实并修：清屏后重绑本板 FBO 再画与复制（此前画笔与复制落在默认帧缓冲） |
| 残留（留后续） | 旁观者的 op 中继在「进入追踪范围那一刻」与 BE 初始同步之间有竞态窗口（既有非编辑者副本同款），开屏 JOIN 的全量同步会纠正；`/cscarspike` 可造出同图重复面板（中继已去重，D8 唯一性未在该命令上强制）；非焦点面板的降频 / 数量上限留批 5 |

### 批 3 落地注记（Sable 跟随）

| 核查项 | 结论 |
|--------|------|
| 世界坐标 vs 绘图网格与表面浮点容差 | 已核实 Sable 1.2.2 / companion 1.6.0：`getContaining*` 仅查 plotyard 绘图网格；`ArPanelSableBridge.anchorAtWorldPoint` 用小世界包围盒调 `Sable.HELPER.getAllIntersecting` 初筛 → `Pose3dc.transformPositionInverse` 逆变换 → 共用 `ArPanelSableMath.containsInclusiveBounds`（`BOUND_EPS = 1e-6` 局部三轴 `[min, max+1]`，允许舱内空气、修复缩放表面如 `scaleY=0.2, y=64.2` 的 IEEE 754 舍入漏挂、排除旋转 OBB 角落误判、重叠按局部中心距+UUID 确定性择一） |
| plotyard ±20M 双精度同步 | `SynchedEntityData` 局部锚定载荷采用 `COMPOUND_TAG`（7 个 double，编解码在纯 `ArPanelAnchorCodec`），规避 `Vector3f`（float32）在 ±20,480,000 坐标处约 2 方块的量化漂移 |
| 完整朝向（含滚转）与零漂移插值跟随 | `ArPanelBasis.fromQuaternion` 支持含滚转单位四元数（`det = +1` 恒右手系）；`ArPanelRenderer` 与 `ArGraphScreen` 共用 `p.arDisplayBasis()` 与 `arDisplayX/Y/Z()`；客户端 `RenderGuiEvent.Pre` 读 `partialTick`，按 `sub.lastPose() → logicalPose()` 做 position/rotationPoint/scale lerp + orientation slerp 后直出（无二次低通、禁 `renderPose`、不改写借用位姿），拖动预测优先且保留按下时朝向，世界面板保留批 2 smoothstep |
| 拖动暂停、首个 MOVE 解旧锚与跨维度清扫 | 拖动期间暂停旧锚，**首个合法 MOVE 即解除旧锚并广播 `anchored=false`**；END / 被拒收口 / 超时 / 登出只要有过合法移动（含原无锚拖进船体）即按最后合法落点重判，无移动不改原锚；`DragOwners` 按面板所属 `ServerLevel` 维度限定清扫（`sweepIf` + `runWithSweepScope`），防跨维度漏结清；重召唤先 `cancelDrag` 撤销旧锁 |
| 加载时序 / 卸载 vs 真实移除（防永久卡死） | `SubLevelObserver.onSubLevelRemoved` 区分 `REMOVED`（立即解锚保留最后世界位姿）与 `UNLOADED`（保留锚定停泊）；holding 存储命中持续保活，加载宽限 100 tick、无 holding 证据的卸载宽限 200 tick，超时回落防永久卡死 |
| 兼容性与限制 | 按 [Sable 兼容性测试说明](sable-compat-testing.md) 检查了 1.2.2 和 2.0.3，两版均通过全部 51 项链接点检查。2.0.3 尚未实机验收。非均匀缩放影响锚点位置，面板朝向仍按 `q_sub * localOrient` 计算。 |

## 十、明确不做 / 后续

- 设备专属侧栏页（显示器布局、雷达视觉等）进 AR 面板——后续按需求另立项；
- 面板旋转拖柄/任意角摆放（v1 召唤时面向召唤者，Sable 锚定继承结构姿态）；
- 非焦点面板的 FBO 降频/距离剔除的细粒度调优（批 5 只做基础上限）；
- 历史「AR HUD 锚定」字段族不复活。
