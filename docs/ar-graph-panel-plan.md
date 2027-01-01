# AR 图面板 · 世界空间弹出图编辑器（方案）

> 🔶 批 2 和批 4 已通过 Mac 单客户端实测，批 3 已确认 Sable 移动跟随。批 5 的 AR 方块设置、远程设备操作与性能测试已通过 Mac 单客户端实测。面板内媒体编辑、旁观展开状态、单人操作、纯数据旁观及每秒 24 次网络同步下的逐帧旁观插值已通过双客户端实测。双客户端已确认操作者与旁观者的光标大小合适。准星抓取放置和其他跟随场景仍待实测。
> 交互决策见 §二 D1–D3、D9–D14，验收进度见 §九。实现入口见[代码架构](code-architecture.md)。
> 关联：`client/PortableTerminalScreen`、`client/editor/AbstractGraphScreen`、`client/editor/GraphEditor`、
> `network/EditSessionRegistry`、`network/GraphEditOpPacket`、`compat/SablePoseHelper`、
> `docs/monitor-hud-mode-design.md` §八（FBO 教训）、`docs/code-architecture.md`（AR HUD 锚定字段红线）。

## 一、背景与目标

便携终端 2D 平面选中设备后，目前只能开**全屏**图编辑器（`AbstractGraphScreen` 家族）。
本次新增 **AR 式弹出**形态：把该设备的图编辑器弹成世界里的一块悬浮面板（参考 Apple 头显的空间窗口），
在世界中可见、可拖动、支持一人操作、多人观看，并能锚到 Sable 结构随结构移动旋转。

目标：

1. 终端详情卡新增「AR 弹出」入口，弹出后面板出现在玩家视野前方，自由光标直接点选/拖拽编辑；
2. 面板可拖动放置；锚点落在 Sable 结构内时自动挂到该结构局部坐标系，随结构移动/旋转；
3. 多人同步：同一块面板由一人操作，其他玩家只读观看，由各自客户端重绘。同图的普通全屏编辑与其他面板仍可独立协作。
4. 在面板侧栏修改雷达、全息显示器、功放电脑的设置，运行图编辑器性能测试。
5. 全屏「Edit」入口与行为完全保留。

面板旋转拖柄和历史「AR HUD 锚定」字段族仍在范围之外，见 §十。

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
| D8 | 常规召唤优先复用同图面板。面板空闲时可移到召唤者面前，已被他人操作或预约时提示占用 | 既有同图多面板按实体独立分配操作权 | 把整张图锁给某人，或直接拉走他人正在操作的面板 |
| D9 | 批 4 允许面板离开宿主 128 格。编辑者须在同维度，打开绑定该图的具体面板，眼睛距面板中心 ≤16 格 | 服务端只读已加载的图设备。客户端看不到设备时仍有图，服务端卸载时停编 | 给附近所有玩家放开距离限制，或为面板强载设备区块 |
| D10 | 本机同时显示图内容的面板数可设为 1–16 块，默认 4 块。编辑优先，其余就近 | 超出上限仍显示空屏、边框和头栏，保留交互与图同步 | 服务端限制可创建数量 |
| D11 | 实心墙逐像素遮挡，点击按实际交点判定。保留游戏 HUD | 面板局部被挡时，仍能操作露出的部分 | 根据中心点隐藏整块面板 |
| D12 | 设备设置按 D9 的面板授权范围开放，普通设置权限不变 | 客户端卸载设备仍能编辑，服务端卸载、超距或更换设备即撤权 | 让所有普通设置包绕过设备距离检查 |
| D13 | 在面板内双击音乐、图像或序列帧节点进入对应编辑器，保留游戏 HUD | 复用原会话，退出后继续在原位置编辑图 | 跳转全屏或重新加入会话 |
| D14 | 单块面板单人操作、多人观看。仅有人订阅时同步交互状态，退出后沿用最后的图视角 | 光标、侧栏、媒体编辑与输入草稿各自在本机绘制，语言、主题和分辨率可不同 | 多人分屏、画面流、冻结最后一帧 |

## 三、总体架构

```
终端详情卡「AR 弹出」→ C2S ArPanelSummonPacket（限流；服务端校验可达性=扫描同门）
  → 服务端生成/找回 ArPanelEntity（图身份 = (level, BlockPos)）
       ├─ 世界锚定：pos + yaw/pitch（召唤时面向召唤者）
       └─ Sable 锚定：subLevelUuid + 局部位姿（每 tick 经 logicalPose 变换回世界）
  → 客户端 ArPanelFrame 记录相机矩阵、可见面板和显示内容的面板，ArPanelDepth 保存场景深度
       └─ HUD 前依次更新 ArPanelContentSurface 纹理，ArPanelRenderer 绘制面板与头栏
  → 玩家右键面板（或召唤即打开）→ ArGraphScreen（自由光标）
       ├─ 指针射线 ∩ quad → 遮挡判断 → UV × 逻辑画布尺寸 → handleMouse*（GraphEditor 命中测试）
       ├─ ArPanelJoinPacket → 校验具体面板 → 本次开屏的 ArPanelGraphPacket 和 ArPanelFeedPacket 到齐后可编辑
       └─ 编辑走既有 GraphEditor.sendOp → GraphEditOpPacket → EditSessionRegistry
```

## 四、面板几何与渲染

### 4.1 面板基（右手系红线）

面板 quad 的局部基 **`right × up = normal`**，否则 det = −1、内容镜像（`AmplifierComputerStatesTest`
同款断言进单测）。JOML `Matrix4f.set` 16 参为**列主序**。默认面板尺寸 2.0×1.2（5:3），
面板宽 2 格，高度按窗口像素纵横比确定。离屏目标和复制纹理与窗口同尺寸，控件按 GUI 逻辑尺寸布局。

### 4.2 内容渲染与遮挡

1. 客户端在 `AFTER_BLOCK_ENTITIES` 推进所有追踪面板的位姿，用相机视锥裁剪含头栏的矩形。
   全部入镜面板参与绘制和拾取，按中心到相机的距离排序，同距按实体 ID 排序。编辑板优先显示图内容，
   剩余名额按距离由近到远分配。图内容的优先级不改变几何绘制顺序。遮挡发生在选择之后。
   在「设置 → 性能」用加减按钮调整同时显示内容的 AR 面板数（1–16 块，默认 4 块）。
   `EditorPerfSettings` 即时保存本机的 `perf.ar_panel_content_limit`，下一帧重新选择。AR 编辑期间保留世界和 HUD 绘制。
2. 有面板入镜时，`ArPanelDepth` 在透明层绘制前复制一次场景深度。若渲染器跳过该阶段，
   改在 `AFTER_LEVEL` 补取。极佳画质下此时取半透明目标深度。没有有效深度时跳过面板绘制。
3. 到 `RenderGuiEvent.Pre`，只有显示图内容的面板使用共享离屏目标。每次画完内容就用
   `glCopyTexSubImage2D` 复制到该板的独立纹理。最多 16 个纹理槽按需分配，移出内容名单立即释放。
   操作者逐帧更新。旁观端在交互状态有效时按本地帧率逐帧插值重绘，空闲面板按 10 FPS 重绘，切换操作者时立即丢弃旧画笔。新面板、编辑与旁观切换、窗口尺寸或 GUI 缩放改变时立即重绘。
4. 将主目标颜色和私有深度副本临时组合，逐块绘制图内容或纯色空屏，再绘制边框和头栏。空屏不采样纹理。
   实心墙按像素挡住画面，
   玩家手持物和 HUD 使用的主深度保持原样。结束或异常时恢复主目标。换世界、离开游戏时清理纹理和画笔。

### 4.3 输入映射

- `ArGraphScreen extends AbstractGraphScreen`：透明 Screen（不压暗世界），继承 JOIN/LEAVE、
  `sendOp`、性能测试输入锁与待机唤醒。离屏画笔每帧调用一次基类渲染，透明屏自身不重复渲染，也不做世界模糊。
- **自由光标**　操作者与旁观者共用 `ArPanelCursor` 的无尾圆角三角形指针，底边内凹。操作者的光标以尖端为原点等比缩至 12 个界面像素高，旁观端保持 14 个界面像素高。操作者按窗口 GUI 坐标绘制，移出面板仍能看到光标。旁观者只在有效内容区按画布坐标绘制，沿用插值、等比缩放和裁剪。箭头尖端对应原点击位置，网络仍只同步指针坐标。
- 操作者的透明屏首次绘制光标时隐藏系统指针。失焦、覆盖层、关闭或换屏时只恢复本屏隐藏的指针。抓取前先交还鼠标，再进入准星模式，放下或取消后恢复自由光标。
- 「设置 → 性能 → 操作 AR 面板时隐藏准星」默认开启。仅在本机打开 `ArGraphScreen` 时跳过原版准星层。移动面板时仍绘制 `ArPanelCarry` 的彩色定位十字，中心射线照常计算。旁观、退出或收回后按原版规则绘制。
- **性能测试**从侧栏「性能监视器」启动，在面板中逐帧推进测试场景、运镜、帧采样和报告。
  完成或按 Esc 取消后恢复用户图与视角。全息显示布局模式下先退出布局再启动。
- 鼠标事件坐标 = 当前指针射线 ∩ 面板 quad 的 UV × 虚拟画布尺寸 → `handleMouse*`
  （`AbstractGraphScreen` 的 `mouseClicked` 等是 final，转发口 `handleMouse*` 可覆盖）。
- `ArPanelFrame` 用同帧投影和视图矩阵反算鼠标射线，包含动态视野、视角摇晃和 Sable 旋转。
  `ArPanelHit` 取相机到内容或头栏交点的射线，用方块视觉形状检测墙面。被挡时不响应点击、悬停或滚轮，
  拖动保持最后有效位置。与绘制使用的逐像素深度相比，自定义材质、非方块实体等可能有差异。
- **世界内右键**　原版命中面板实体盒时，客户端用准星重新检测本帧入镜且在交互范围内的所有面板，包括空屏。
  按画面或头栏交点选最近一块，交点等距时沿用本帧顺序。附近或身后的实体盒不会抢走点击。
  墙体和更近的可交互实体仍会挡住目标。选中面板后再检查占用，前板有人操作时显示姓名，后板保持原状。
- 准星先碰到玻璃、玻璃板或错过实体盒而指向空气时，双手空闲且未潜行的玩家使用同一套拾取规则。
  按住潜行或持物可保留原版交互。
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
- **输入分流**：内容 quad 上的事件交给编辑器。头栏右端是「收回」按钮，其余区域左键抓起面板。
  绘制和命中共用 `ArPanelViewMath.headerRect` 与 `dismissLeft`。自由光标模式下按 Alt 转视角。抓取
  期间暂停向图、布局和媒体编辑器转发输入。画布内拖动增量 = 投影后相邻两次画布坐标之差（窗口增量 × 比值是仿射近似，
  透视下会让拖拽锚点漂移）。
- **出界**：只清 hover，不把哨兵 `-1000` 交给编辑器（`mouseMoved` 收到它会让拖动中的节点飞走）；
  编辑器的拖动冻结在最后有效点，松手按最后有效点收尾；Alt 转视角不吞释放。
- **收回面板**　仅当前操作者在图编辑器或显示布局中看到「收回」。编辑媒体或设置时先返回原图。点击后按关屏流程提交编辑，等待期间超时、换屏或撤权会取消收回。按 Esc 退出编辑会保留面板。
- **抓取与放下**　左键单击头栏的抓取区，面板中心移到准星，正面朝向镜头。抓取期间隐藏自由光标，鼠标转身，移动键（默认 WASD）行走。只覆盖当前玩家的方向输入，不改全局按键状态。再点左键按最后有效位姿放下，恢复自由光标。抓取期间按 Esc 取消并留在编辑器，窗口失焦也会取消。正常关屏或换屏时结束抓取。
- **距离与朝向**　滚轮上滚拉近，下滚推远，范围 1–16 格。每格调整 0.5 格，按住 Shift 时为 0.1 格。碰墙时停在墙前，离开遮挡后恢复期望距离。在墙前调距时从实际距离起算。若中心无法落在有效位置，保留最后有效位姿并提示。右键拖动调整相对于镜头的左右角与俯仰角（各 ±75°），松开后保留相对角度。单击右键恢复正对。距离、准星和操作提示只画到操作者本地 HUD。
- **逐帧跟随**　每帧捕获投影后重算准星射线，玩家走动或乘船时无需移动鼠标。第三人称额外检查玩家眼位到面板中心不超过 16 格。放下后世界面板保持固定，Sable 面板继续随结构移动、旋转。

### 4.4 媒体编辑与旁观

- 只有连续两次左键按中同一媒体节点本体才打开编辑器，间隔小于 400 ms。展开箭头、引脚、已占用节点和被遮挡区域不触发。子编辑器接收面板坐标和键盘输入，包括 NBS 用到的 Alt 组合键。Esc 先按子编辑器规则处理弹窗，再返回原图。
- 面板持有原图及操作回执。客户端设备区块卸载时仍可写回，沿用 D9 的服务端权限检查。保存前核对面板、作用域和节点实例。远端替换内容、删除节点或服务端撤权时，放弃失效编辑并停止试听。
- 空闲或没有有效交互状态时按图中的 `expanded` 和字段值显示只读编辑区。有人操作时叠加临时状态，见 §5.2。

## 五、多人与数据面

- **可见**：内容上限只作用于本机。空屏继续接收图变化，在交互距离内右键打开后优先显示图内容。
- **可操作**：召唤时先预约面板，开屏后在 `added()` 发起一次 JOIN。右键已有面板时先申请 JOIN，收到匹配的有效图快照后才开屏，复用已获批的开屏号。服务端检查玩家正在追踪该面板，
  按维度、图坐标、面板实体 ID 与 UUID 核验绑定，并检查 16 格距离。客户端等本次开屏的图快照和面板视角到齐后才绘制编辑器、接受编辑输入。两者顺序不限，收到后一项就立即恢复视角，无需等下一个游戏刻。
  图操作复用 `EditSessionRegistry` 及 ACK/REJECT。关闭、离场、超距、换维度或设备卸载时撤权并释放拖动。
  普通全屏编辑和终端召唤保留原来的 128 格限制。
- **收回权限**　`ArPanelLeavePacket` 末字节的低两位分别表示刷新与收回，旧值 0、1 保持原义。服务端匹配本次开屏并复核操作资格后，先退会、按需校正共享图，再移除对应的面板实体。限流或未知标志只退会。设备、节点图和同图其他面板均保留。
- **内容**：操作者在本地绘制编辑器。旁观者通过 `ArPanelSpectatorView` 将交互状态与最新图副本一同绘制。旁观视图不加入编辑会话，
  不发送在线状态，不消费输入，也不创建会写回节点的控件。
- **旁观者的增量**：`ArPanelOpRelay` 按图查询追踪者，排除已收到会话广播的编辑者，同图多板去重。
  中继新增、移动、改名后的权威频段等操作。带曲目数据的操作先发分片。运行状态、求值结果、触发器、
  频道冲突和频段变更走增量通道。旁观者不加入编辑会话。
- **面板移动**　C2S `ArPanelMovePacket` 起手时申请所有权。位置或朝向变化时每 100 ms 最多发一次，静止时每 500 ms 续租。放下时立即发送最终位置和单位四元数。服务端仍接受旧版仅含位置的包。移动频率独立于旁观交互状态的每秒 24 次同步。
  服务端在 `ArPanelMoveRules` 校验面板、操作会话和图可达性
  （Sable 感知）、**玩家眼睛到面板当前位置的三维距离 ≤16 格**（远处的同图编辑者不能抢锁）。所有权只由
  成功的起手取得；流包只许当前合法持有人续租，没有起手 / 被拒过 / 已失效 / 已被接管的流包一律丢弃，
  绝不自行抢占空闲锁；收口包总是释放自己的所有权，失效锁每包清扫。落点再过：有限坐标与世界边界、
  拖动者 16 格内、单包位移 ≤12 格、区块已加载且不在实心方块内。
  - `CANCEL` 只携带面板 ID 和阶段。服务端使用首次抓取时保存的位置、朝向与结构锚点，优先按原结构当前位姿恢复。结构无法解析时尝试原世界位姿。原位置未加载、越界或被占用时保留最后合法位姿。取消和放下都释放持有者的锁。
  - 只有当前操作者能拖动该面板，且可将其拖离设备 128 格。普通全屏编辑者无权拖动面板。
  - 不私发传送包（只重置拖动者的原版位移基准会让下一包相对位移重复叠加）。
- **客户端位姿**：原版实体位置只由服务端同步改写；显示位是另一份状态
  （`ArPanelPoseTracker`）。抓取期间本地逐帧预测，放置后最多保留 500 ms 等待服务端确认，避免原版实体位置晚到产生回弹。被拒或超时后按最新权威位姿纠正。渲染与点击共用显示位姿。
- **图数据源（批 4）**：开始追踪、打开编辑或导入整图时，服务端向对应玩家直发压缩图快照。
  图数据包含节点与连线、宿主节点许可、运行状态和触发器。大图按 30 KiB 分片，最多 64 片，解压按 8 MiB 计量。
  面板分片按传输编号、面板 UUID、开屏序号隔离。开屏序号 0 表示旁观。
  - 客户端在当前世界内按图坐标共享 `ArPanelGraph`。本地设备区块卸载时保留面板副本。收到增量时按
    对象身份避免重复应用。有操作等待确认或正在拖动节点、显示元素或图层时，延后整图替换，空闲时重新请求最新图。
  - 服务端通过 `getChunkNow` 读取设备。设备卸载后停止编辑并显示“图设备未加载”，不申请区块票。
    每 10 tick 检查被追踪图的设备和图对象，加载恢复后重新同步旁观图。玩家需再次打开面板才能编辑。
  - **自动回收**　服务端检查所有已加载的面板。原坐标所在区块已加载且连续 100 tick（正常约 5 秒）没有可绑定的图设备时，只移除面板实体。设备恢复、区块卸载或重新绑定会清零计时。空节点图、无人观看和 Sable 解锚不触发回收。
    缺少有效图坐标的面板也按 100 tick 回收。`/cscarspike` 未瞄准图设备时不再指向世界原点。旧存档中明确保存的 `(0, 0, 0)` 仍按真实坐标检查。

### 5.1 设备专属侧栏

- 右键开屏并通过 D9 校验后，服务端单独发送设备设置和预览朝向。雷达同步扫描与视觉两组，全息显示器同步屏幕几何和 HUD 状态，功放电脑同步监听目标。其他设备保留通用图名和已注册的附属入口。
- 更新使用 `ArPanelDevicePacket`，绑定图坐标、面板实体 ID、UUID 和开屏序号。服务端逐包检查玩家仍是编辑成员、面板仍受追踪且在同维度 16 格内、设备已加载且仍是加入时的实例，并按设备类型限定允许的设置操作。普通设备设置包保留 128 格距离检查。
- `ArPanelDeviceSyncPacket` 只向当前编辑者下发相应的设置组，其他编辑者在下一 tick 获得变化。过期会话回包丢弃。客户端无需加载设备区块，变更不会替换整图。
- `MonitorDisplayTools` 为普通屏和 AR 屏共用的布局入口。图层操作走原图编辑协议，指针沿用 AR 画布投影，离开画面时在最后有效位置结束。第三方扩展仍自行处理其设置和权限。

### 5.2 操作权与旁观数据同步

- 直接右键和隔玻璃右键共用同一入口。客户端已知该面板由他人操作时显示操作者姓名，继续旁观，即使画面过期或面板未分到内容名额也不重复申请。其余情况只允许一项待处理申请。服务端判定占用时返回 `BUSY`，限流时只向申请人返回带本次开屏号的空回执。两种情况均保留同图旁观缓存。
- 等待期间打开其他界面、丢失面板追踪、超距或超过 10 秒时撤回本次申请。迟到回执不能重新打开面板。操作者退出后，旁观者需再次右键接手。
- 接手时优先保留同一面板的只读图，清除上一位操作者的临时草稿。开屏时缺图或缺视角、旁观时缺视角均显示「正在同步图设备…」。旁观者收到视角却没有图副本时仍显示设备未加载提示。新面板收到的默认视角（主图原点、1 倍缩放）有效，视角未到时不能用默认值代替。面板与全屏编辑器的临时视角互不读写。
- 服务端在 JOIN 时按维度、图坐标、实体 ID 和 UUID 检查操作权。召唤后为发起人预约最多 60 tick 等待实体到达，预约本身不给编辑权限。第二人打开或召回时会看到操作者名字。本人重同步允许更新开屏号。关闭、离开追踪、死亡、断线、跨维度、超距和设备失效都能释放操作权。
- `ArPanelFeedPacket` 通知占用、开始共享、停传或空闲。旁观者只为本机选中绘制内容的面板发送 `ArPanelWatchPacket`，每秒续订，名单变化时最短 200 ms 更新一次。服务端核对实际追踪关系，60 tick 未续订则回收。首位旁观者订阅时提醒操作者面板内的设置和输入内容可见，最后一位退订后停止采集并清空中继缓存。
- 有人开始观看时，操作者会在面板内看到设置和输入内容可见的提醒。旁观者右键占用中的面板时，只有自己能看到操作者姓名。消息在面板顶部居中显示 3 秒，最后 400 毫秒淡出，重复点击只延长显示时间。提示跟随面板并受墙体遮挡，不拦截输入、不占内容名额、不写入旁观数据。便携终端召回失败时，面板可能不在视野内，仍在操作栏提示。
- `ArGraphScreen` 只采集当前界面的交互状态。图模式同步视角、子图、选区、拖动、菜单、侧栏及正在输入的内容。显示布局同步选中图层、位置和重排提示。性能测试按章在旁观端重建相同场景，使用操作者的运镜、进度和帧率，旁观端不跑测试。
- 操作者在节点图中闲置 2 分钟或按已绑定的待机快捷键时，旁观者跟看 22 秒节点演示和 14 秒取色器演示。沿用图模式，`idle` 记录本轮毫秒进度。有人观看时约每 200 毫秒更新一次，旁观端从收到这版详情的时刻起按本机帧率续播。中途加入从最近进度开始，光标包不会重置时钟。镜头在原画布中运算后等比适配窗口，字幕使用本机语言，帧率角标仅操作者可见。
- 唤醒时 `wake` 记录唤醒后经过的毫秒数。前 250 毫秒画面逐渐变黑，演示继续播放，仍不传图和设备草稿。后 300 毫秒露出真实编辑器，画面内容未变时复用详情。演示始终保留图视角和原有光标规则，退出或失去旁观状态时停止播放，恢复只读图。
- 点击齿轮时，`ArGraphScreen` 将原画布和投影输入交给 `EditorSettingsScreen`，保持会话、图回执和视角。Esc 先退出录入、详情或重播，返回时沿用配色草稿的保存确认。外部撤屏时丢弃未保存配色。普通编辑器与 `/cscsettings` 保留全屏入口。
- 设置沿用 `GRAPH` 详情，`settings` 取代背后的图、设备和侧栏数据。只发送当前页。配色页在绘制期间使用独立主题，键位页显示可见绑定或录入预览，指南页按操作者的筛选结果显示本地化名称，重播时只发送页码和进度。预算页仅展示操作者看到的权限与草稿，实际调整仍由服务端校验。性能页发送五个开关和面板上限，适配各语言换行差异。旁观控件不接收输入，不修改本机配置。
- NBS 同步可见音符、输入草稿和播放头。超出包预算时优先保留鼠标附近的音符。图像编辑器同步当前作品帧、笔划和调色状态，其余缩略图取自对应作用域的图。接收端使用独立临时节点，不触发保存、上传、试听或文件访问。游戏主画面、HUD、聊天、桌面和音频均不采集。
- `ArPanelPublishPacket` 上行携带开屏号，`ArPanelViewPacket` 下行携带面板身份、操作代号、图视角、逻辑尺寸、归一化光标、界面类型和详情版本。变化中的界面按每秒 24 次采样，单次详情最多 28 KiB。详情变化时发送完整状态，光标移动、视角变化和每秒一次的保活只引用同版详情。接收端限制 NBT 内存和嵌套深度。服务端给每位观众的转发总量上限为 1 MiB/秒。
- 在 HUD 的面板绘制结束后采集指针和相机，独立于每秒 20 次的游戏逻辑更新。调度器保留不足一帧的时间余量，60 FPS 窗口交替间隔两帧和三帧。超过 100 ms 没有渲染回调时由游戏逻辑更新接手，两条路径共用一个时钟。停顿后只发送最新状态。服务端按实际经过时间补充额度，每块板每秒 24 次，最多容纳 6 次集中到达。低帧率、网络拥塞或触及带宽上限时实际频率会降低。
- 旁观端每个本地渲染帧都按实际经过时间计算光标、图视角、节点拖动、连线、选框、注释尺寸和同一图层位置的插值。收到更新时以当前显示位置为起点，约 41.7 ms 内到达目标。例如在 120 FPS 下，两次间隔均匀的更新之间可显示 4 个中间帧，无需额外发包。缩放保持指针下的锚点。文字、音符、图像笔划、指针显隐与界面切换直接使用新状态。换人、切换子图、改变画布尺寸或状态过期时清除旧的插值，接管时使用最后上报的真实视角。
- 服务端逐包核对操作者、开屏号、实体和会话代号。只在有人观看时保留最新可用状态。新订阅者收到完整详情，缺少基准版本时请求补发。旁观端按本地分辨率、语言和主题绘制，控件、裁剪和指针一起等比居中。不同客户端允许外观有差异。
- 退订、换人、关屏或切换世界时清除临时状态。2.5 秒未收到有效更新时回退到只读图。退出前单独上报最后视角，旁观者和下一任操作者沿用平移、缩放和子图位置，子图不存在时回主图。视角随面板实体本次生命周期保留，不写入存档或普通编辑器书签。原有图操作和运行数据增量独立更新。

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
    `anchored=false`**（避免旁观客户端继续按旧锚跟随、也避免拖动者松手被旧锚拉回）；抓取时每帧预测完整位置与朝向。`END` / 被拒收口 / 超时 / 登出时，只要本次拖动应用过合法移动（含原来无锚拖进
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
| `client/renderer/ArPanelContentSurface` | 共享离屏目标、独立纹理槽和旁观内容刷新 |
| `client/renderer/ArPanelFrame` | 本帧相机、视野裁剪、内容优先级和光标反投影 |
| `client/renderer/ArPanelDepth` | 世界深度快照与 HUD 画面合成 |
| `client/ArPanelHit` | 内容、头栏和指针交点的遮挡检测 |
| `client/ArGraphScreen` | 透明交互 Screen：射线→画布坐标、look-hold、拖面板 |
| `network/ArPanelBroadcast` / `network/ArPanelCamera` | 维护当前面板订阅、最新详情、传输限额和视角 |
| `network/ArPanelViewPacket` / `ArPanelPublishPacket` | 交互状态和仅含视角的退出上报 |
| `client/ArPanelStreams` / `ArPanelViewState` / `ArPanelPresentation` | 按会话管理订阅、状态版本、详情复用与失效 |
| `client/ArPanelCadence` / `client/ArPanelMotion` | 调度网络采样和空闲重绘，旁观活动面板时逐帧插值连续动作 |
| `client/editor/ArGraphPresentation` / `client/ArPanelMediaView` / `client/editor/ArPanelBenchmarkView` | 采集可见内容，由只读画笔重建图编辑器、媒体编辑器与测试场景 |
| `client/ArPanelMedia` | 判断连续双击、节点归属和冲突操作 |
| `client/editor/SpectatorEditState` | 读取展开节点的字段，按图、节点实例和显示值复用只读控件 |
| `client/ArPanelDevices` / `client/editor/MonitorDisplayTools` | 提供本次开屏的设备设置和显示布局工具 |
| `network/ArPanelDevicePacket` / `network/ArPanelDeviceSyncPacket` | 限定设备类型和开屏身份，按组同步已应用的设置 |
| `network/ArPanelSummonPacket` 等 | 召唤/移动/状态同步（上行请求经 `AllPackets.rateLimited`） |
| `client/ArPanelDrag`（批 2） | 准星放置、相对朝向、滚轮调距、流包节流与续租 |
| `client/ArPanelCarry` | 抓取期间的鼠标、移动键与本地 HUD |
| `client/renderer/ArPanelViewMath`（批 2） | 视口换算（纯数学）：两种尺寸与取整、指针射线、scissor、头栏矩形、出界释放点 |
| `client/renderer/ArPanelPoseTracker` + `ArPanelSmoother`（批 2） | 显示位姿与平滑（纯数学），实体位置不被显示逻辑改写 |
| `client/ArPanelSpectatorView`（批 2） | 旁观画笔：只读视图画绑定宿主的真实图 |
| `client/ArPanelClientState`（批 2） | 开屏包先于追踪包到达时的挂起重试 |
| `network/ArPanelMovePacket` + `ArPanelMoveRules`（批 2） | C2S 移动包；校验规则、拖动所有权与原位姿快照 |
| `network/ArPanelOpRelay`（批 2） | 广播 op 的面板旁观只读中继 |
| `network/ArPanelPoseSyncPacket`（批 3） | S→C 权威完整位姿同步包（含滚转，支持后来者 / 拖放回落 / 解锚） |
| `compat/ArPanelSableMath`（批 3） | 纯数学内核：含旋转中心与 scale 的正逆变换、含滚转四元数、局部三轴 `[min, max+1]` 判定与重叠确定性择一 |
| `compat/ArPanelAnchorCodec`（批 3） | 纯 NBT 双精度编解码器（零 `Entity` 依赖，防 ±20M plotgrid 坐标 float32 量化漂移） |
| `compat/ArPanelAnchorStateMachine`（批 3） | 锚定生命周期状态机：拖动暂停、加载宽限、卸载休眠与真实移除解锚 |
| `compat/ArPanelSableBridge`（批 3） | Sable 1.2.2 / companion 1.6.0 延迟加载直连桥（`ModList` + `Throwable` 隔离） |
| `network/ArPanelSessions`、`ArPanelJoinPacket`、`ArPanelLeavePacket` | 面板追踪、会话绑定、逐包校验及撤权 |
| `network/ArPanelGraphPacket`、`ArPanelGraphSnapshot` | 服务端图快照、分片和失效通知 |
| `network/ArPanelLiveSync`、`ArPanelStatePacket` | 运行状态、频道冲突与既有增量包的收件人去重 |
| `client/ArPanelGraph`、`ArPanelClientState` | 同图面板共用的客户端视图、开屏确认及离场清理 |
| `docs/ar-graph-panel-plan.md` | 本文件 |

复用既有契约：`GraphEditor`/`AbstractGraphScreen` 生命周期、`EditSessionRegistry`、`GraphOp` 契约、
`SablePoseHelper`/`SablePacketHelper`、`ControlSeatInputHandler` 鼠标增量、`TerminalRoutingTest` 族。

命名红线：不用 `am/ay/ap`（AR HUD 锚定历史字段）；统一 `ArPanel*` / 「AR 图面板」。

## 八、测试

- 无头：面板基右手系断言（`AmplifierComputerStatesTest` 式）；锚定位姿纯数学（含 scale 的
  `transformPosition` 对照、解锚回落）；UV↔画布坐标映射；`TerminalRoutingTest` 扩展（AR 入口）；
  `AllPackets` 限流注册纪律（`rateLimited(` 计数 = `playToServer` 计数）；REJECT/挂起契约不回退。
  批 2 新增：`ArPanelViewMathTest`（scale 1/2/3 右下角可见可点、scissor 落在 FBO 内、奇数窗口
  1441×813@3 向上取整、头栏矩形含边框、出界释放点）、`ArLogicalCanvasAnchorTest`（混用尺寸复现
  漂移、统一后只剩取整差）、`ArPanelDragTest`（准星跟随、调角、两档调距、遮挡恢复、节流、续租）、
  `ArPanelSmootherTest`、`ArPanelPoseTrackerTest`（确认前持位、拒绝回退、原位转动）、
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
- 批 4 自动化覆盖图快照与分片、面板和会话隔离、超距与错绑、拖动边界、旁观去重、嵌套图增量和运行状态。
- 批 5 自动化覆盖 `ArPanelFrameTest`（编辑优先、近板排序、含头栏的裁剪、反投影）、
  `ArPanelContentSurfaceIsolationTest`（16 个纹理槽的回收、复用与降频）、
  `EditorPerfSettingsTest`（默认值、上下限、配置保存、按钮命中与 AR 剔除豁免）及 `ArPanelHitTest`（半墙、远坐标和拖放）。
- `ArPanelCursorTest` 检查箭头资源、尺寸与热点。双客户端复测图、NBS、图像编辑器内的箭头，检查板外移动、头栏抓放、Esc、失焦、返回设置和退出。切换不同比例的窗口后检查旁观端箭头与操作位置对齐。
- `ArPanelMovePacketTest` 覆盖新旧包、非法四元数、撤销权限与 Sable 锚点恢复。实机以两个客户端检查抓起、边走边转、两档调距、右键调角与回正、Esc 取消、失焦和正常放置。检查编辑器输入恢复、旁观位置与朝向、结构随动和重进世界。
- 批 5 显示与交互回归清单包括五板同屏时右键打开空屏、调低与调高内容上限、重启后保留设置、半墙两侧点击、玻璃后空手右键、抓取受阻后放下、窗口缩放、Sable 运动与重进世界。
- ✅ 多面板右键修复已在双客户端测试环境中通过实测。自动回归见 `ArPanelHitTest` 和 `ArPanelBatchWiringTest`。后续复测时检查身后紧贴一块面板、附近面板低于准星、两板斜向重叠三种摆法。直接右键和隔玻璃空手右键都应选中准星下最近的画面或头栏。
- `ArPanelCadenceTest`、`ArPanelContentSurfaceIsolationTest`、`ArPanelMotionTest` 和 `ArPanelFeedPacketTest` 覆盖每秒 24 次网络采样、30–240 FPS 旁观逐帧重绘、包间插值、空闲 10 FPS、活动与空闲切换、缩放锚点、乱序拖动节点、短时积压和带宽上限。
- 双客户端检查同板互斥。甲操作面板时乙连续右键至少 12 次，再隔玻璃重试。乙应在面板内看到甲的姓名且始终能旁观，甲只收到自己的观看提醒。检查两条消息均淡出、不会叠加，不影响图编辑和媒体操作。甲退出后乙再次右键，应直接打开有内容的编辑器。另检查同图其他面板可以单独打开。
- 旁观数据由 `ArPanelSessionsTest`、`ArPanelFeedPacketTest`、`ArPanelCameraTest`、`ArPanelViewStateTest`、`ArGraphPresentationTest` 和 `ArPanelMediaViewTest` 覆盖。
  双客户端复测时使用不同窗口比例、语言和主题。连续平移、缩放、拖动节点后快速换图和退出，确认动作顺滑、停手不漂移、交接不拖影。检查光标与裁剪对齐、侧栏、临时文字、音符、笔划、接管视角、离开或超距释放、召回保护和无人时停传。确认旁观者不能提交修改，交接后无残留草稿。
- `ArPanelSettingsTest` 和 `ArSettings*Test` 覆盖设置开关、只读绘制、草稿隔离及操作权限。双客户端复测时，甲切换五页、调色后放弃、录入键位、搜索并重播指南、拖动预算、切换性能选项。乙检查中途加入、退出与原图视角，并确认自己的设置保持不变。
- 媒体和旁观回归由 `ArPanelMediaTest`、`ArMediaEditorSessionTest`、`ArPanelSpectatorEditTest` 覆盖。
  实机需检查 NBS 输入、试听与保存，图像笔划和序列帧切换，以及退出编辑和再次打开后节点展开、收起与改值是否一致。
- 侧栏回归由 `ArPanelDevicesTest`、`ArPanelDevicePacketTest` 和 `ArPanelPerfBenchTest` 覆盖。
  2026-12-26，维护者确认本轮 Mac 单客户端测试无问题。双人联机时还需检查设备端和远端面板之间的设置同步。
- 实机（维护者验收）：`runServer` + `runClient --no-daemon` + `runClient2` 三端；清单 =
  召唤/编辑落账重开不回滚、拖面板、同板拒绝抢占、交接、全屏协作和同图异板隔离、Sable 结构随船跟随、
  Sable 缺席回退、远距拖动编辑。远距时分别验证客户端看不到设备但服务端加载、玩家离板超过 16 格、
  服务端设备区块卸载和恢复、同图两板间切换。
- 存档纪律：worktree 起客户端时测试存档落在 worktree `runs/`，退役前先复制回主仓
  `runs/client/saves/`。

## 九、落地状态

| 批 | 内容 | 状态 |
|----|------|------|
| 0 | 本设计文档 + 渲染管脚刀尖（实体 + 世界 quad + 离屏测试内容 + 右手系单测） | ✅ 实机收口（2026-12-25）：L/R、色阶满幅、棋盘、四角、标题全亮；采样=glCopyTexSubImage2D 复制回退（§4.2 ②），画布=窗口物理像素（Veil 重编 shader 窗口尺寸裁剪定案） |
| 1 | 终端「AR 弹出」、自由光标编辑与图操作同步 | ✅ 已实现（`a5020b36`）。面板保留 HUD 绘制时机，四个顶点使用 `NO_OVERLAY`。2026-12-26 实机确认红屏已修复。 |
| 2 | 面板拖动 + 多人可见/可操作（含显示修复：逻辑画布统一 GUI 尺寸） | 🔶 **单客户端已验收**（2026-12-26 Mac 单端无问题；多人联调待实机）。见下方「批 2 落地注记」 |
| 3 | Sable 锚定跟随 | 🔶 **已实测确认面板随结构移动**（2026-12-26，Mac 单客户端，Sable 1.2.2）。仍需实测转弯与倾斜时的朝向和点击、拖出与换船、重召唤、存档重载、结构拆解和双人旁观。 |
| 4 | 远程图会话和面板邻近校验 | 🔶 **单客户端已验收**（2026-12-26，Mac，Sable 1.2.2）。已确认面板离设备超过 128 格后可编辑、玩家离面板超过 16 格后撤权，以及设备卸载后停编、重载后恢复旁观。双人联机待测，见 §五。 |
| 5 | 可调内容上限、空屏交互、旁观降频、墙面遮挡、设备设置和性能测试 | 🔶 **侧栏修复已通过单客户端验收**（2026-12-26，Mac，Sable 1.2.2）。AR 方块设置、远程设备操作和性能测试未发现问题。双人联机待测。见 §四、§五、§八。 |
| 5 后续 | 单面板操作权、纯数据旁观和退出后的图视角 | ✅ 维护者已确认双客户端测试无问题。见 §5.2。 |
| 5 后续 | 编辑和旁观首帧视角 | 🔶 待实测。重开、接手和开始旁观时检查首帧无视角跳变，交接时无前任草稿。见 §5.2。 |
| 5 后续 | AR 设置多人预览 | ✅ 自动化测试通过，维护者已确认双客户端实测无问题。见 §5.2。 |
| 5 后续 | AR 待机演示同步 | ✅ 维护者已确认双客户端实测通过。自动回归覆盖中途加入、播放进度、窗口适配和唤醒渐变。见 §5.2。 |
| 5 后续 | 每秒 24 次网络同步与旁观端逐帧插值 | ✅ 2026-12-26 双客户端实测通过。见 §5.2。 |
| 5 后续 | 无尾圆角光标与两端独立尺寸 | ✅ 2026-12-26 双客户端实测通过。操作者 12 个界面像素高，旁观者保持 14 个界面像素高。见 §4.3。 |
| 5 后续 | 准星抓取放置、行走、距离与朝向控制 | 🔶 已实现，双客户端实测待确认。见 §4、§5。 |
| 5 后续 | 右上角「收回」按钮与操作时自动隐藏原版准星 | ✅ 已通过游戏内实测。见 §四、§五。 |

### 批 2 落地注记（历史记录，绘制以 §四 为准，远程会话以 §五 为准）

| 核查项 | 结论 |
|--------|------|
| 多图共享一张静态纹理、关屏退回棋盘 | 已修：批 1 的单一静态画笔让全部面板共用一张纹理、关屏回落批 0 测试图案。改为一板一面（`ArPanelContentSurface` 逐面板 FBO / 复制纹理 / 纹理位，离场即释放、按引用撤销登记）；测试图案与 `setContentPainter/resetContentPainter` 退役 |
| 非编辑者 BE 对 ADD_NODE / MOVE_NODE 的实时更新 | 已修：广播 op 只到会话编辑者。加 `ArPanelOpRelay` 只读中继（两处广播站点），非焦点分支的 BE 解析接 `GraphBlockEntities.resolve` 适配器（此前只认 `GraphBlockEntity` 实例，组合式宿主漏掉） |
| 实体先定位再生成、开屏包与追踪包到达顺序 | 已修：`ArPanelSummonPacket` 先 `placeInView` 再 `addFreshEntity`；开屏包可能早于实体的追踪包到达，客户端 `ArPanelClientState` 挂起、每 tick 重试、3s 超时 |
| `removed()` 与 `onClose()` 的清理 | 已修：两条路径都收口面板拖动（发最终落点）并按引用撤销画笔登记；面板实体离场自动关屏；离开世界释放全部离屏面 |
| 旁观不走会主动上报 / 消费输入的编辑器路径 | 已落实：`ArPanelSpectatorView` 从不 JOIN / tick / 收输入，Host 的 `sendOp/saveGraph/toggleRunning` 为空实现；编辑器加只读守卫——`renderBg` 尾段不发 presence 心跳、不消化捏合手势 / 手柄输入，只为展开节点创建无写回的 `SpectatorEditState`、不跑可能上传的 `refreshBusBandEditStates` |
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

- 面板旋转拖柄/任意角摆放（v1 召唤时面向召唤者，Sable 锚定继承结构姿态）；
- 按设备性能自动调整渲染名额和刷新率（批 5 支持手动调整内容上限，活动面板按旁观端本地帧率、空闲面板按 10 FPS 重绘）；
- 历史「AR HUD 锚定」字段族不复活。
