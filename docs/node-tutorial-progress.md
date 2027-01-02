# 视觉小说式节点教程 · 洛星遥（StarryNight）

> 🔶 2027-01-01 [v35 直播面捕](starry-night-control-rig.md#直播面捕)已用安卓 USB 前摄做真人跟随测试，仅供 macOS 独立编辑器本机预览。<br>
> ✅ 2027-01-01 [v34 分部位时序](starry-night-control-rig.md#分部位时序)可在独立编辑器中错开九组部位的动作，保留原关键帧姿势。<br>
> ✅ 2027-01-01 [v33 时间轴](../tools/starry-night-editor/README.md)已支持从姿势库编排、补间、预览和保存独立动作。<br>
> ✅ 2027-01-01 [v32 独立动作编辑器](../tools/starry-night-editor/README.md)可离线预览和保存项目姿势。<br>
> ✅ 2026-12-31 [v31 控制骨架](starry-night-control-rig.md)已接入。17 条控制通道复用 v30 美术定稿，支持离线采样和模拟面捕。<br>
> ✅ 2026-12-31 定稿已更新至 v30。新增跟线、点头和纠错动作，精修倾听与好奇，保留六条对话转场。[实机验收](#练习动作与实机验收)已通过。<br>
> ✅ [游戏内交互设计](node-tutorial-design.md)已定稿，涵盖首次登场、右侧教程栏、临时示例图和练习反馈。<br>
> ✅ 开发版本内置 111 课，覆盖[节点指南第 1–111 项](node-guide.md#1-常量--constant)，支持[附属为自有节点注册教程](addon-node-kit-plan.md#14-附属节点教程)。在普通节点图编辑器中悬停画布节点或常驻库磁贴，长按 `W` 进入。<br>
> 🔶 2027-01-02 [公式课自动补全](#公式课补全验证)已通过自动化测试，待实机验收。<br>
> ✅ 2027-01-02 [闸门、私有信号与总线指南](#闸门私有信号与总线指南校对)已校对，111 项中英文标题和正文均与游戏内资源一致。<br>
> 🔶 2027-01-02 [十门向量课](#向量节点自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [常量、红石输入和红石输出三课](#常量与红石输入输出自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [与门课](#与门自动化验证)和 A、B 输入标签已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [播放课](#播放自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [声道拆分课](#声道拆分自动化验证)已通过自动化测试，待客户端验收。<br>
> ✅ 2027-01-02 [移除旧「音频输出」](#旧音频输出移除验证)，其后指南条目顺序递补。<br>
> 🔶 2027-01-02 [波形整形课](#波形整形自动化验证)与普通编辑器音频引脚标签已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [功放课](#功放自动化验证)与普通编辑器增益接线修复已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [曲目课](#曲目自动化验证)已通过自动化测试，待客户端验收。[循环设置差异](#曲目循环设置差异)单独跟进。<br>
> 🔶 2027-01-02 [应力状态与转速两课](#应力状态与转速自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [注释课](#注释自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [继电器 A 与继电器 B 两课](#继电器-a-与继电器-b-自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [信号发生器与信号探针两课](#信号发生器与信号探针自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [数控齿轮箱五课](#数控齿轮箱自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 可编程变速器的[目标转速课](#目标转速自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 雷达的[目标输出课](#目标输出自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 2027-01-02 [封装与输入输出 3 课](#封装与输入输出自动化验证)已通过自动化测试，待客户端验收。<br>
> 🔶 [运算与比较 12 课](#运算和比较课自动化验证)、[控制与逻辑 8 课](#控制与逻辑课自动化验证)、[私有信号与总线 4 课](#私有信号与总线课自动化验证)、[时序 6 课](#时序课自动化验证)、[数学与角度 18 课](#数学与角度课自动化验证)、[世界坐标到姿态换算 5 课](#世界坐标到姿态换算自动化验证)、[控制座椅输入 7 课](#键盘按键到手柄扳机自动化验证)、[视角与运动 5 课](#世界视角到速度自动化验证)和[分割与显示器 6 课](#分割和显示器自动化验证)已通过自动化测试，待客户端验收。[四则运算课](#四则运算课验收)已完成实机验收。<br>
> ✅ 2027-01-01 [航空附属的两课](#附属教程验收)已用 Minecraft 1.21.1 客户端验收。<br>
> 🔶 AR 面板尚未接入教程。

洛星遥的英文名由创作者定为 **StarryNight**。资源目录、文件主名和模型标识（`model_identifier`）统一使用 `starry_night`。

教程设计中，洛星遥以成年白羽龙的形态担任导师。登场时她会展翼。日常对话采用右侧收翼的头肩近景，让左侧的节点和连线保持可见。观察接线时，她先看向目标引脚，再转动头颈。

## 查看定稿

要直接摆姿势，在 macOS 上双击 [StarryNight Editor.command](../tools/starry-night-editor/StarryNight%20Editor.command)。姿势单独保存在 [poses](../assets-src/starry_night/poses/)，不改 Blockbench 原稿。

在 Blockbench 中打开 `assets-src/starry_night/starry_night.bbmodel`，切到「动画」模式。先播放 `entrance.full` 看全身，再播放 `showcase.dialogue` 看表情。后者从 **11.75 秒**开始是好奇反应。

工程采用自由模型格式，包含 1,231 个方块、246 个分组和一张 512 × 512 贴图。内嵌贴图与同目录的 `starry_night.png` 一致。仓库只维护一份定稿，编号草稿留在本地。模型、骨架、动画、姿势和贴图均[单独保留所有权利](../assets-src/starry_night/LICENSE)，不适用项目的 MIT 许可证。`git archive` 会省略工程、贴图、姿势库和动作库，完整克隆保留这些资源。

## 游戏接入

首次打开教程时可观看或跳过登场。本机在不同存档间共享已看状态。「设置 → 节点指南 → 重播登场」可以再次观看。右侧的「对话记录」只显示本次课程已出现的台词。

本体与附属共用课程播放逻辑。[航空附属](https://github.com/y15173334444/csc-aviation)在客户端为「周期变距」和「物理轴承」注册课程。两课随航空附属分发，需要包含 [`CustomNodeTutorials.register` 和 `NodeTutorial.Panel`](addon-node-kit-plan.md#14-附属节点教程) 的新版 CSC。主仓的平均值节点和对白仅保留在 `src/test` 中，用于验证多步演示、九种接线状态和替代解。

[四则运算课](node-tutorial-design.md#减法乘法与除法)使用独立的临时图，和待机动画一样由[编辑器渲染器](code-architecture.md)绘制节点与连线。两个常量展开只读参数框，算式显示在运算节点下方，保留原生引脚标签。每课为两个输入的九种接线组合分别预设读数和反馈。客户端只按连线匹配，不运行求值器。

加法课中，常量 3 先接入 B，玩家可照演示把 5 接到 A，也可对调两个输入，或断开原线后让同一个 5 接到 A 和 B。三种接法均通过。按 `Esc` 或点右上角 × 即可返回原编辑器。

完整克隆构建时，[导出任务](../gradle/tutorial-dragon.gradle)从 v30 定稿提取几何、骨架、贴图和 14 段动画。模组 JAR 在 `assets/create_schematic_compute/tutorial/starry_night.bin` 和 `assets/create_schematic_compute/textures/gui/starry_night.png` 中提供运行时数据，在 `META-INF/LICENSE-StarryNight.txt` 中保留 ARR 原文。模组 JAR 不含 Blockbench 工程，源码 JAR 不含角色资产。仅从 `git archive` 构建时缺少美术源文件，教程可以显示文字和示例图，无法显示角色。

游戏中的 `entrance.full` 播到第 156 帧（6.5 秒）收翼，随后由当前课程接管动作。工程中最后 5 秒的旧倾听仅用于原始登场预览。

对话切换时，洛星遥从上一帧实际显示的姿势开始，用 0.25 秒过渡到正在播放的新片段。混合占用片段开头的 6 帧时间，六条转场仍保持原时长。例如在好奇的偏头动作中途切换到讲解时，头颈会从当前角度逐渐转回。打开对话记录会暂停动作，返回后从原进度继续。

### 闸门、私有信号与总线指南校对

2027-01-02，按实际求值和收发代码修订[第 26 项](node-guide.md#26-闸门--gate)和[第 28–31 项](node-guide.md#28-私有信号输入--private-signal-input)，同步游戏内指南、文档和 README。保留原有求值、传输和教程流程。

- ✅ [双语校对](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/NodeGuideConsistencyTest.java)在旧版中检出这 5 项共 10 处正文差异。修订后，运行包里的 111 项中英文标题与正文均和文档一致。只改指南文档也会触发 Gradle 复查。
- ✅ [闸门测试](../src/test/java/io/github/y15173334444/create_schematic_compute/graph/FlipflopStateSeedTest.java)验证 0.5 算低、首拍高不翻转、开启优先于关闭、关闭优先于切换。被覆盖的上升沿不会延后触发。动力传感器主图保留开关值，但不保留切换引脚的上一拍电平。
- ✅ [音频求值测试](../src/test/java/io/github/y15173334444/create_schematic_compute/graph/AudioNodesEvalTest.java)验证引脚类型和频段表按维度隔离，音频重名可跨维度冲突。私有音频按频道名匹配，总线音频按频道名和频段名匹配。冲突时其他频段仍可用。同一维度内，后注册的同名总线输出停写，重名的私有音频仍会参与音频冲突判定。
- ✅ 相关测试 643 项全部通过。全量 3,248 项，3,223 项通过，0 项失败，含 809 项教程测试。本机缺少 Cargo，跳过 25 项原生公式测试。运行包、源码包和 Javadoc 构建完成。
- ✅ [总线输出](node-guide.md#31-总线输出bus_out--bus-output)编辑器与[服务端](../src/main/java/io/github/y15173334444/create_schematic_compute/network/BusBandUploadPacket.java)共用 64 行上限。满额时加号变灰，旁边显示 `64/64`，减号仍可用。若已有超限列表，编辑器保留原行，删回上限后恢复频段表同步。
- ✅ [频段按钮与上传测试](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/GraphBandUploadTest.java)在无窗口环境绘制面板并点击按钮。覆盖第 64 行、连续点击加号、删行后再加、已命名和未命名频道、等待服务端分配节点 ID 时的改名草稿，以及已有超限列表。相关测试 301 项全部通过。修复后全量 3,252 项，3,227 项通过，0 项失败，因缺少 Cargo 跳过 25 项原生公式测试。
- 🔶 未启动客户端，待实机检查中英文指南换行、滚动和满额按钮的显示。

### 向量节点自动化验证

2027-01-02，[指南第 102–111 项](node-guide.md#102-向量常数--vec3-constant)新增中英文说明、演示和可选练习。[十课操作](node-tutorial-design.md#向量节点)从手填向量分量开始，依次练习合成、拆分、加、减、缩放、点积、叉积、长度和归一化。111 种内置节点均有指南和教程。附属节点仍由提供方自行注册。

- ✅ [123 个接线场景](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/VectorTutorialTest.java)逐项核对演示、练习判定、稳定引脚和读数。测试复制临时图，调用服务端求值器检查向量、数值和五拍探针记录。向量合成覆盖三行留空或选择 3、4、12 的 64 种组合。
- ✅ [画布操作](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/VectorTutorialInteractionTest.java)覆盖 320×240、854×480 和 1280×720。检查手填改错、覆盖后删线、合成的六种接线顺序、拆分预接线保护和缩放误接拒绝。另在最小窗口交换 A、B，确认加法和点积允许交换，减法与叉积须纠正方向。零向量与空线读数相同，反馈不同。
- ✅ [教程入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)检查 12 种设备及附属辅助节点限制。[原图隔离](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)覆盖蓝图计算机、编程计算机和数控齿轮箱的主图与封装子图。原图连线、参数、选中状态、视角、撤销历史均保持不变，未发送编辑操作。
- ✅ 相关测试 1,030 项全部通过。全量 3,243 项，3,218 项通过，0 项失败，含 809 项通过的教程测试。本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。
- ✅ 中英文各新增 10 条指南和 208 个教程译键，各有 2,818 个教程译键。新指南的标题与正文已和语言文件逐条核对，111 门课与指南编号顺序一致。
- 🔶 未启动客户端。待实机检查双语排版、小窗口分量标签、连线高亮、探针曲线和向量读数。

### 常量与红石输入输出自动化验证

2027-01-02，[指南第 1–3 项](node-guide.md#1-常量--constant)补齐中英文讲解、演示和可选练习。[三课操作](node-tutorial-design.md#常量与红石输入输出)覆盖手填值、接线覆盖、配频和信号收发。教程运行时只显示示例读数，自动化测试在图副本上调用求值器复核。

- ✅ [常量](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/ConstantTutorialTest.java)在 320×240 和 854×480 下从默认值 1 开始，输入 7.5 后按回车，先接 −3、删线恢复 7.5、再接 12。检查辅助常量不能作为接线目标。
- ✅ [配频面板](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialFrequencyPanelTest.java)覆盖两门红石课的演示、重播、跳过、任意选槽顺序、左金右铁纠错、空格清槽、缩放和取消。示例快捷栏不读取玩家背包。
- ✅ [红石收发](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/RedstoneTutorialTest.java)用铁锭、金锭的真实频率键核对 0、4、8、15、0 五拍探针记录。发送端分别核对 −3 → 0、7.5 → 8、18 → 15，以及比 7.5 小一个浮点间隔的数取整为 7。同序接收得到 8，只有反序信号时读到 0。测试直接传递求值器的收发记录，不访问世界。
- ✅ [入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)核对 12 种设备的画布和常驻库、主图和封装子图的限制。旧图中的缺失节点和类型字段缺失时的常量回退都不会触发教程。[屏幕操作](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)检查双击「我来试试」不会误跳过，调整窗口后松手不会提交旧位置的物品。练习不发送编辑操作，原图的物品、连线和选中节点保持不变。
- ✅ 相关测试 794 项全部通过。全量 3,111 项，3,086 项通过，0 项失败，其中教程测试 677 项全部通过。本机缺少 Cargo，跳过 25 项原生公式测试。运行包、源码包和 Javadoc 构建完成。中英文各新增 79 个教程译键，各有 2,610 个。101 门课的注册顺序和指南逐项一致。
- 🔶 未启动客户端。待实机核对双语排版、物品图标与高亮、参数框显隐、五拍曲线和强度读数。

### 与门自动化验证

2027-01-02，为[指南第 101 项](node-guide.md#101-与门--and-gate)加入中英文讲解、接线演示和可选练习。[与门课](node-tutorial-design.md#与门)沿用或门课的 0.5 和 1。两个输入在普通编辑器和教程中都显示为 A、B，原有引脚 ID、存档和求值规则保持不变。

- ✅ [接线验证](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/ControlTutorialTest.java)在 320×240 窗口穷举两端留空、接 0.5、接 1 的九种组合，逐项对照服务端首拍。只有两端都接 1 才通过。检查分步演示、重播、跳过、指明错误的一端，以及删线时保留另一根线。
- ✅ [边界验证](../src/test/java/io/github/y15173334444/create_schematic_compute/graph/GraphEvaluatorTest.java)固定一端为 1，另一端依次输入 0、0.5、NaN 和比 0.5 大的下一个浮点数。两端互换后结果相同，只有最后一次输出 1。
- ✅ [入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)覆盖 12 种宿主的画布、常驻库和空过滤器。[退出恢复](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)核对五种允许与门的宿主，主图和封装子图的原有连线、选中节点与视角保持不变。
- ✅ 全量 3,093 项，3,068 项通过，0 项失败，含 659 项通过的教程测试。本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包与 Javadoc 构建完成。每种语言新增 23 个教程译键和 1 个指南译键，共有 2,531 个教程译键。指南 101 项均有中英文说明。
- 🔶 未启动客户端。待实机复核双语排版、A/B 引脚、同源接线与纠错提示。

### 播放自动化验证

2027-01-02，为[指南第 100 项](node-guide.md#100-播放--speaker-play)加入中英文讲解、静音演示和可选接线练习。[播放课](node-tutorial-design.md#播放)只在音响上开放。中英文指南已同步更正，选声道由上游「声道拆分」负责。音量增益、可听半径和静音由音响控制，课堂不操作真实设置。

- ✅ [接线手势](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/SpeakerPlayTutorialInteractionTest.java)覆盖 320×240 和 854×480 窗口、缩放、重播和跳过演示。数值 `rpm` 无法接入。接 `left` 显示一枚音符，输入被占用时可删线重接。接 `sound` 显示两枚音符并通过。
- ✅ [音频求值](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/SpeakerPlayTutorialTest.java)在临时图副本和经「封装输入」接收音频的子图中记录音响接口调用。核对上游拆分后的音符、增益和波形曲线。断线和空输入无调用，纯停止只撤销旧队列，同拍收到停止标记与新音符时先停后播。
- ✅ [课程入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)检查 12 种宿主的画布与常驻库。[退出恢复](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)核对主图、封装子图的音频线和视角。[频道隔离](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/IsolatedPreviewGraphTest.java)确认同名 `drive` 频道中三个频段的实际类型与版本戳保持不变。
- ✅ 全量 3,082 项，3,057 项通过，0 项失败，含 648 项通过的教程测试。本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包与 Javadoc 构建完成。中英文各新增 24 个教程译键，各有 2,508 个。97 课的注册顺序与指南第 4–100 项一致。
- 🔶 未启动客户端。待实机复核中英文排版、频段拖线和课堂静音效果。记录音响接口调用的测试未覆盖实际发包、红石静音和听感。

### 声道拆分自动化验证

2027-01-02，为[指南第 99 项](node-guide.md#99-声道拆分--channel-split)加入中英文讲解、静音演示与两段可选练习。[声道拆分课](node-tutorial-design.md#声道拆分)使用声像居中、键位 45 的竖琴音符。立体声下左右权重各约 0.707。换成 5.1 后，中置权重为 1，其余五路为 0。

- ✅ [面板操作](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/ChannelSplitTutorialPanelTest.java)与[接线手势](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/ChannelSplitTutorialInteractionTest.java)覆盖 320×240、854×480 两种窗口。检查五档按钮、按钮间隙、动态输出、重播、跳过、预接线保护、缩放、六路试接和删线重接。
- ✅ [求值验证](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/ChannelSplitTutorialTest.java)用主图和封装子图副本对照六个声道。默认波形整形原样传递所选声道，保留上游增益、停止标记和曲线链。四声道切到 5.1 时左环绕线跟随 `audio:ls` 移位，切回立体声时断开。
- ✅ [入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)检查 12 种宿主的画布和常驻库。[退出恢复](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)确认功放电脑、音响主图和子图中的原有 7.1 布局与右侧环绕连线不变。[同名频道隔离](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/IsolatedPreviewGraphTest.java)确认示例音频不改写实图中的向量声明。
- ✅ 641 项教程测试全部通过。全量共 3,075 项，3,050 项通过，0 项失败。本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各新增 37 个教程译键，各有 2,484 个。96 课的注册顺序与指南第 4–99 项一致。
- 🔶 未启动客户端。待实机复核中英文小窗口下的布局按钮、声道名、接线提示和静音效果。

### 旧音频输出移除验证

2027-01-02，移除只发布音频的旧节点 `AUDIO_OUT` 及其指南条目。后续依次为[第 99 项「声道拆分」](node-guide.md#99-声道拆分--channel-split)、[第 100 项「播放」](node-guide.md#100-播放--speaker-play)、[第 101 项「与门」](node-guide.md#101-与门--and-gate)。本轮未增加课程，未启动客户端。

- ✅ [旧图回归](../src/test/java/io/github/y15173334444/create_schematic_compute/graph/RetiredAudioOutTest.java)覆盖 V6–V10，检查主图与封装内的占位节点、原始数据、停用连线和保存重载。数据不会转为总线输出，也不参与求值和发布。删除占位节点或剪断、替换其虚线无法撤销。
- ✅ [音频求值](../src/test/java/io/github/y15173334444/create_schematic_compute/graph/AudioNodesEvalTest.java)与[拓扑顺序](../src/test/java/io/github/y15173334444/create_schematic_compute/network/AudioCensusOrderTest.java)改用总线和私有信号验证发布、接收及音响播放。[AR 指南](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/ArSettingsGuideKeysTest.java)跳过已删除的旧序号，不改变后续节点的身份。
- ✅ 全量 3,062 项，3,037 项通过，0 项失败，含 628 项教程测试。本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各移除旧节点名与指南说明两个译键，原有 2,447 个教程译键保持不变。95 课的注册顺序与指南第 4–98 项一致。
- ✅ [播放课](#播放自动化验证)已校对中英文指南。
- ✅ [与门课](#与门自动化验证)已补齐游戏内中英文 `gui.create_schematic_compute.guide.AND` 说明。

### 波形整形自动化验证

2027-01-02，[指南第 98 项](node-guide.md#98-波形整形--wave-shaper)加入中英文讲解、静音演示和可选练习。[波形整形课](node-tutorial-design.md#波形整形)从恒等曲线开始，双击图表中心 `(0.5, 1)` 加点，再拖到 `(0.5, 1.5)`。接线时使用独立的三点曲线，把 `drive` 频道的 `sound` 频段接到左侧「音频」口。普通编辑器中，输入和输出都标为「音频」，各自仍使用 `audio:0`。

- ✅ [主图与封装子图求值](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/WaveShaperTutorialTest.java)核对了无输入、恒等曲线旁路、上游曲线先执行和音频输出。主图与经封装输入接收音频的子图结果一致。内存混音验证了正负采样的整形和插值顺序，音符、力度、增益与停止标记保持不变。
- ✅ [教学操作](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/WaveShaperTutorialInteractionTest.java)在 320×240 和 854×480 下检查了双击加点、拖动与松手判定、右键删除、取消拖动、缩放、重播和跳过。常量 0.5 不能接到音频口，改接 `sound` 后显示 `±0.5 → ±1.5`。
- ✅ [普通编辑器](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/GraphChartEditorTest.java)两端都有「音频」标签，仍用 `audio:0`。同样在目标附近松手，教程吸附到目标，普通编辑器保留实际落点。[屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)验证拖动普通图表时无法进入教程，练习保留主图和子图的曲线、连线、选中状态和视角。
- ✅ [课程入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)核对了 12 种设备的画布和常驻库入口，功放电脑和音响可以进入。[频道隔离](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/IsolatedPreviewGraphTest.java)验证同名真实频段声明为向量时，临时图仍可接入音频，真实声明不受影响。
- ✅ 628 项教程测试全部通过。全量共 3,054 项，3,029 项通过，0 项失败。本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各新增 35 个教程译键，各有 2,447 个。95 课的注册顺序与指南第 4–98 项一致。
- 🔶 未启动客户端。待在中英文小窗口下复核图表操作和接线提示。确认全程静音，退出后原图曲线和连线保持不变。普通编辑器两端应显示「音频」，拖点时没有教程的目标吸附。

### 功放自动化验证

2027-01-02，[指南第 97 项](node-guide.md#97-功放增益--amplifier-gain)加入中英文讲解、静音演示和可选练习。[功放课](node-tutorial-design.md#功放)可先手填增益 0.5。接线练习没有预接线，先把 `drive` 频道的 `sound` 频段接到音频口，再把常量 2 接到图表下方的增益引脚。同步修复普通编辑器中增益线的命中位置和端点偏移。

- ✅ [普通编辑器接线](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/AmplifierWiringTest.java)在 0.75、1、1.25 和 2 倍缩放下检查了增益引脚、连线端点和主体音频口。在曲线图内原先偏高 84 像素的位置松手不再接通增益。
- ✅ [主图与封装子图求值](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/AmplifierTutorialTest.java)用模拟音频频段供给主图功放和封装输入。`GraphEvaluator` 在两图中得到相同的音符力度与累计增益。上游增益为 1 时，手填 0.5、接入 2 和接入 6 的示例结果依次为 0.125、0.5 和 1。另测了负值、本级限幅、上游增益叠乘和删线恢复。
- ✅ [教学操作](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/AmplifierTutorialInteractionTest.java)在 320×240 和 854×480 下检查了回车确认、跳过与重播、先接音频的顺序、类型误接、试接 6 和删线重试。主体音频口与曲线下方的增益口分别命中，曲线内的旧位置不能过关。
- ✅ [课程入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)核对了 12 种设备的画布与常驻库入口，只有功放电脑和音响能进入。[屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)确认主图和封装子图保留原有增益、曲线、连线与视角。[频道隔离](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/IsolatedPreviewGraphTest.java)验证同名真实频段声明为向量时，示例仍用音频且不改动真实声明。
- ✅ 618 项教程测试全部通过。全量共 3,042 项，3,017 项通过，0 项失败。本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各新增 34 个教程译键，各有 2,412 个。94 课的注册顺序与指南第 4–97 项一致。
- 🔶 未启动客户端。待在中英文小窗口下复核数字框和两种引脚的位置，确认练习全程静音、退出后原图的曲线和接线不变。在普通编辑器中复核增益线能在图表下方接通且端点与引脚对齐。

### 曲目自动化验证

2027-01-02，[指南第 96 项](node-guide.md#96-曲目--music)加入双语讲解、静音演示和可选练习。先选「高电平持续播放」，保留「继续播放」，再把「完成」接到信号探针。[五拍样本](node-tutorial-design.md#曲目)对照第 2 拍暂停和第 4 拍自然结束。

- ✅ [逐拍求值](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/MusicTutorialTest.java)用 `GraphEvaluator` 逐拍核对主图和封装子图副本的四路输出、对照表与探针历史。测试副本用静音层标记曲长，两张图的音频事件列表始终为空。
- ✅ [操作练习](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/MusicTutorialInteractionTest.java)在 320×240 和 854×480 下检查模式选择、四路试接、删线重试、音频误接提示和重播。[对照表](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialProbeTableTest.java)检查五拍布局和落线前后的引脚位置。
- ✅ [课程入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)核对 12 种设备的画布和常驻库入口，只有功放电脑能进入，附属课仍不能用曲目作为辅助节点。[屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)确认手调不会改动原节点，主图和封装子图的接线练习保留原曲目、连线、探针历史、冻结状态和视角。
- ✅ 610 项教程测试全部通过。全量共 3,029 项，3,004 项通过，0 项失败。本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各新增 36 个教程译键，各有 2,378 个。93 课的注册顺序与指南第 4–96 项一致。
- 🔶 未启动客户端。待在中英文小窗口下复核按钮位置、探针接线、读数和提示，确认全程静音，退出后原图与曲目保持不变。

### 曲目循环设置差异

🔶 **独立待办。** 普通编辑区的「循环」按钮由 [EditPanel](../src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/EditPanel.java) 读取 `params[0]`。[GraphEditAreaClicks](../src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/GraphEditAreaClicks.java) 点击后发送 `SET_PARAM`，[OpExecutor](../src/main/java/io/github/y15173334444/create_schematic_compute/graph/OpExecutor.java) 只改该参数。实际播放到曲尾时，[MusicTransport.advance](../src/main/java/io/github/y15173334444/create_schematic_compute/graph/MusicTransport.java) 依据 NBS 曲目的 `song.loop` 决定是否回绕。两者可能不一致。本课只使用非循环样本，不改动实际播放逻辑。

### 应力状态与转速自动化验证

2027-01-02，[指南第 94、95 项](node-guide.md#94-应力状态--stress-status)加入中英文讲解、演示和可选接线练习。[五拍样本](node-tutorial-design.md#应力状态与转速)对照满载、过载和恢复反转。同步修订指南与 README 中的设备准入、剩余应力和实际转速说明。

- ✅ [逐拍求值](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/KineticTutorialTest.java)用 `GraphEvaluator` 对主图和封装子图副本逐拍求值，核对四路应力、带符号转速、对照表和探针历史。另查容量为 0 时四路应力归零，转速保留宿主读数。
- ✅ [拖线与重播](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/KineticTutorialInteractionTest.java)在 320×240 和 854×480 下检查四路试接、探针占用、删线重试和重播。[表格布局](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialProbeTableTest.java)检查五拍列宽和显示对照表前后的引脚位置。
- ✅ [课程入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)检查 12 种设备的画布和常驻库入口，确认只有动力传感器和可编程变速器可进入，附属课不能把这两个节点用于辅助演示。
- ✅ [屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)从两种设备的主图和封装子图分别练习，检查原图连线、探针历史与冻结状态、选区及视角。
- ✅ 601 项教程测试全部通过。全量共 3,020 项，2,995 项通过，0 项失败。因本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各新增 35 个教程译键，各有 2,342 个。已核对指南第 4–95 项与课程的注册顺序。
- 🔶 未启动客户端。待在中英文小窗口下复核四路引脚、五拍对照表、高亮与反转读数。

### 注释自动化验证

2027-01-02，[指南第 93 项](node-guide.md#93-注释--comment)加入中英文讲解、三步演示和[可选练习](node-tutorial-design.md#注释)。玩家在临时注释中写至少两行自己的说明，再拖动右下角盖住虚线框。同步修订指南和 README 中的编辑、移动与调色说明。

- ✅ [文字与尺寸](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/CommentTutorialTest.java)在 320×240 和 854×480 两种窗口下检查演示与重播、双击编辑、回车换行、自动折行、非空行数、草稿保留和缩放后的拖动判定。跳过练习时显示示例，完成后保留玩家的便签供回顾。
- ✅ [课程入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)检查 12 种设备的画布和常驻库入口，以及附属课程不能用注释作辅助节点的限制。
- ✅ [屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)从主图和封装子图进入练习，检查退出后原注释的内容、尺寸、颜色和滚动位置，以及原图的选区、视角、撤销记录与发包情况。
- ✅ 591 项教程测试全部通过。全量共 3,010 项，2,985 项通过，0 项失败。因本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各新增 31 个教程译键，各有 2,307 个。已核对指南第 4–93 项与课程的注册顺序。
- 🔶 未启动客户端。待在中英文小窗口下复核双击编辑、换行、重试、虚线框和右下角拖动。

### 继电器 A 与继电器 B 自动化验证

2027-01-02，[指南第 91、92 项](node-guide.md#91-继电器a--relay-a)加入中英文讲解、演示和可选接线练习。[两课](node-tutorial-design.md#继电器-a-与继电器-b)固定 A = 8、B = −3。继电器 A 用触点 1 演示两路输出切换，继电器 B 用触点 0.5 演示阈值处仍选 A。同步修订指南和 README。

- ✅ [读数与反馈](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/RelayTutorialTest.java)用 `GraphEvaluator` 对示例图副本求值，核对每课五种触点接法、跨过阈值再切回的读数，以及所选输入留空时输出 0。
- ✅ [接线与重播](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/RelayTutorialInteractionTest.java)在 320×240 和 854×480 下检查预接线保护、触点占用、删线重接和重播，核对读数相同但接线不同的反馈。
- ✅ [课程入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRegistryTest.java)检查 12 种设备的画布和常驻库入口，以及附属课程的辅助节点限制。
- ✅ [屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)从主图和封装子图分别练习两课，检查退出后的原图、选区与视角。
- ✅ 584 项教程测试全部通过。全量共 3,003 项，2,978 项通过，0 项失败。因本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各新增 36 个教程译键，各有 2,276 个。已核对指南第 4–92 项与课程的注册顺序。
- 🔶 未启动客户端。待在中英文小窗口下复核输出标签、固定连线提示、触点换线和重播。

### 信号发生器与信号探针自动化验证

2027-01-02，[指南第 89、90 项](node-guide.md#89-信号发生器--signal-generator)加入中英文讲解、数字框演示和可选的手调与接线练习。[五拍对照表](node-tutorial-design.md#信号发生器与信号探针)沿用同一条三角波，分别讲解采样顺序和探针历史。同步修订指南与 README 中的窗口、冻结和图文件导出说明。

- ✅ [手调与入口](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/DebugPanelTutorialTest.java)检查 12 种设备的画布与常驻库入口、附属脚本权限、模式按钮下方两个数字框的位置，以及回车确认、改错、跳过和重播。用无头界面测试核对输入草稿和数字框的点击位置。手调图与接线图分别保存曲线和参数。
- ✅ [接线与读数](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/DebugSignalTutorialTest.java)在 320×240 和 854×480 下检查拖线、占用、删线重试、探针历史与高亮行。用示例图副本逐拍求值，核对第 4 拍 x 回到 0、第 5 拍输出 2，以及常量和三角波在第 3 拍的差异。
- ✅ [屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)从主图与封装子图分别练习两课，检查退出后的曲线、连线、窗口设置、选区与视角。探针的历史和冻结状态不写入存档，测试单独核对这两项。
- ✅ 578 项教程测试全部通过。全量共 2,997 项，2,972 项通过，0 项失败。因本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。两种语言各新增 59 个教程译键，共 2,240 个。已核对指南第 4–90 项与课程的注册顺序。
- 🔶 未启动客户端。待在中英文小窗口下复核数字框、探针波形和对照表，检查退出后原图的控制点与冻结状态。

### 数控齿轮箱自动化验证

2027-01-02，[指南第 84–88 项](node-guide.md#84-移动--move)加入中英文讲解、演示和可选练习。[五课示例](node-tutorial-design.md#数控齿轮箱)使用预设读数，不向实际齿轮箱下发指令。同步修订指南中的入队与完成时序、离合保持条件和编码器复位说明。

- ✅ [移动、转动和等待](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/GearboxCommandTutorialTest.java)在 320×240 和 854×480 下切换常高与循环接线。在临时图副本上运行 GraphEvaluator，配合 MotionQuota 和模拟的先进先出队列、等待计时器核对八拍表。接循环时，移动在第 4、6 拍输出完成信号，转动和等待在第 5、8 拍输出。接常高时三课都只触发一次。
- ✅ [离合与编码器](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/GearboxFeedbackTutorialTest.java)区分编辑区「接合」和节点体「复位」的引脚位置，比较未接线、接 0.5 和接 1 的读数。模拟输出轴以 64 RPM 正转四刻，再连续两拍复位，两种位置保持为零，转速仍为 64 RPM。
- ✅ [课程入口与手调](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/GearboxTutorialTest.java)和[屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)检查设备准入、数字框与反转按钮的操作，以及退出后主图和封装子图的参数、连线、选区与视角。练习不发包，也不新增撤销记录。
- ✅ 本轮 570 项教程测试全部通过。全量共 2,984 项，2,959 项通过，0 项失败。因本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各有 2,181 个教程译键，五课新增的 125 个键逐一对应。
- 🔶 未启动客户端。待在数控齿轮箱图中复核中英文小窗口的引脚、八拍表、编辑区按钮和三路读数，检查删线重试及退出后的原图。

**反转末拍回归。** 2027-01-02，[齿轮箱方块实体](../src/main/java/io/github/y15173334444/create_schematic_compute/blocks/CncGearboxBlockEntity.java)已保留最后一刻的执行方向。[回归测试](../src/test/java/io/github/y15173334444/create_schematic_compute/blocks/GearboxOutputTest.java)运行真实指令队列、求值器和编码器钩子，用测试替身记录方块更新与动力网断开、重接。第 85 课的单次反转从 0° 开始，旧逻辑读到 330°，修复后依次读到 330°、300°、270°，下一次求值收到完成信号，转速读到 −100 RPM。65 项相关测试通过。仍需在游戏中复核下游传动与两套输出轴动画。

### 目标转速自动化验证

2027-01-02，[指南第 83 项](node-guide.md#83-目标转速--target-speed)加入中英文讲解、正反转演示和可选练习。[两组反转示例](node-tutorial-design.md#目标转速)分别展示取整和限幅。接线图只显示预设读数，不驱动真实变速器。

- ✅ [目标转速课](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TargetSpeedTutorialTest.java)检查画布和常驻库的设备限制、切换反转、重播与跳过。在 320×240 和 854×480 下测试误接、占用、删线重接，并用求值器核对临时图副本的输入和输出。
- ✅ [变速器目标](../src/test/java/io/github/y15173334444/create_schematic_compute/blocks/TransmissionTargetTest.java)对照右侧引脚和实际目标计算。上限为 256 RPM 时，−64.75 取整为 −65，−300 限制为 −256。另测 32 RPM 上限、取整中点、非有限值、值盒文字和断开输入。
- ✅ [屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)通过编辑器的按键和鼠标事件检查手调与接线，核对变速器主图和封装子图中的原参数、连线与选区。
- ✅ 本轮 549 项教程测试全部通过。全量共 2,963 项，2,938 项通过，0 项失败。因本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各有 2,056 个教程译键。
- 🔶 未启动客户端。待实机检查中英文小窗口下的正反转按钮、引脚与目标读数、限幅提示、删线重试及退出后的原图。

### 目标输出自动化验证

2027-01-02，[指南第 82 项](node-guide.md#82-目标输出--target-output)加入中英文讲解、接线演示和可选练习。[五拍对照表](node-tutorial-design.md#目标输出)列出世界坐标 X、Y、Z、目标 ID 和距离。同步修正指南中的 Sable 结构 ID 来源、最小锁定距离和跨图分配顺序。

- ✅ [目标输出接线](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TargetOutputTutorialTest.java)在 320×240 和 854×480 下检查演示、重播、误接、占用与删线重试。五种接法分别用服务端分配和求值结果核对探针历史与对照表。第 3 拍未分配目标，五路均为 0。第 5 拍结构到达扫描中心，距离为 0，ID 仍为 −8。
- ✅ [服务端分配规则](../src/test/java/io/github/y15173334444/create_schematic_compute/radar/TargetAssignmentTest.java)覆盖主图和封装子图的分配次序、最小锁定距离、手动锁定和单目标共享。
- ✅ [屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)从雷达主图和封装子图进入练习，验证退出后保留原图的 ID 连线、探针历史、选区和视角，未新增撤销记录或发包。
- ✅ 本轮 545 项教程测试全部通过。全量共 2,957 项，2,932 项通过，0 项失败。因本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各有 2,028 个教程译键。
- 🔶 未启动客户端。待在雷达图中复核中英文小窗口排版、探针波形、五行高亮、删线重接和退出时原工程的视角。

### 封装与输入输出自动化验证

2027-01-02，[指南第 79–81 项](node-tutorial-design.md#封装与输入输出)加入中英文讲解、演示和可选练习。示例使用[封装 I/O 规则](encapsulation-io-pin-types.md#玩家如何接线)中的浮点、向量和音频三种类型。

- ✅ [封装开场](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialEncapSetupTest.java)检查 ▶ 入口、临时子图里的 V 和 L、跳过与重播。
- ✅ [三课接线](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/EncapTutorialTest.java)在 320×240 下用反序接线走完 16 种状态。另在三种窗口尺寸测试拖线、跳过和重播。用服务端求值器核对向量 (3, 4, 0) 的长度 5、出口改名和重排后的读数、换源前后的探针读数及音频事件传递。
- ✅ [屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)检查从子图进入教程后按 `Esc` 的退出顺序，确认练习不改动玩家工程。
- ✅ [临时图隔离](../src/test/java/io/github/y15173334444/create_schematic_compute/graph/EncapPreviewIsolationTest.java)检查复制后的子图仍然隔离，换源不会影响真实工程中的同名频道。
- ✅ 本轮 537 项教程测试全部通过。全量共 2,949 项，2,924 项通过，0 项失败。因本机缺少 Cargo，25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成。中英文各有 2,006 个教程译键。
- 🔶 未启动客户端。待在蓝图计算机和功放电脑检查中英文小窗口、父子图端口名称、接线颜色与高亮、静音换源和退出时的原图视角。

### 分割和显示器自动化验证

2027-01-01，[指南第 73–78 项](node-tutorial-design.md#分割和显示器)完成中英文讲解、演示和可选练习。文本无引脚，其余五课均可练习接线。

- ✅ [分割](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/SplitTutorialTest.java)用服务端求值器复核发生器、分割和探针的五拍结果。检查上游保护、错误接线、删线重试和小窗口引脚标签。
- ✅ [显示器课程](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/DisplayTutorialTest.java)在 320×240 布局下走完 25 种接线场景，对照服务端求值器检查小屏输入与俯仰梯透传。验证两种满格解法、反序接线、误接反馈和重播复位。
- ✅ [文本与颜色](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialDisplayPanelTest.java)、[图像和刻度](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialMonitorControlsTest.java)、[小屏](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialMonitorPreviewTest.java)与[屏幕输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)覆盖编辑、跳过、控件边界和临时图隔离。
- ✅ 本轮 503 项教程测试全部通过。全量测试 2,803 项通过，0 项失败。本机没有 Cargo，另有 25 项原生公式测试跳过。运行包、源码包和 Javadoc 构建完成，运行包包含洛星遥渲染资源、独立 ARR 声明及中英文课程。
- 🔶 未启动客户端。待在蓝图计算机、控制座椅、传感器与显示器上检查入口、双语小窗口排版、图像和 HUD 预览。

### 世界视角到速度自动化验证

2027-01-01，[指南第 68–72 项](node-tutorial-design.md#世界视角到速度)完成五门中英文课程。覆盖世界视角、姿态、前方朝向、加速度和速度，共 12 路输出。每课支持演示、重播和可选接线练习。

- ✅ [五拍读数](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/InputTutorialTest.java)验证画布和节点库的设备限制、错误接线、占用、删线重接及正确反馈。测试用服务端求值器复核每拍输出及探针读数。用同一组旋转检查方向和姿态，用同一组原始速度检查三轴差分与速度倍率。
- ✅ [对照表](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialProbeTableTest.java)核对 320×240 和 854×480 的列宽、引脚位置和手势边界，检查狭小画布回退、重播清空和内置脚本权限。同步修订中英文节点指南。
- 🔶 未启动客户端，待实机检查控制座椅与姿态传感器入口、双语对照表、波形和缩放效果。

### 键盘按键到手柄扳机自动化验证

2027-01-01，[指南第 61–67 项](node-tutorial-design.md#键盘按键到手柄扳机)完成七门中英文课程。每课都能观看演示和练习接线，三课提供可跳过的手调。测试使用模拟数据，未连接真实设备。

- ✅ [输入与探针](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/InputTutorialTest.java)核对画布和节点库的宿主限制。用 320×240 布局逐路拖线，覆盖 14 个输出、错误反馈、输入占用、删线重试与重播。对每路用服务端求值器核对五拍输出、探针历史、末值和变化点，并对照相同鼠标增量在两种模式下的结果。
- ✅ [模拟按键](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialBindingPanelTest.java)验证先点框再选键、误选重试、拖出取消、缩放和平移、跳过及重播。[屏幕事件](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialScreenTest.java)验证回看时取消待选绑定，改绑与鼠标摇杆切换均不提交原图操作、不写撤销记录。
- 🔶 本轮未启动客户端。待实机检查中英文小窗口、控制座椅入口、模拟按键高亮和探针波形。

### 公式课补全验证

2027-01-02，[第 59 课](node-tutorial-design.md#世界坐标到姿态换算)复用普通编辑器的候选列表。示范和练习都可以输入 `@`、按 `Tab`、输入 `ga`、再按 `Tab`，得到 `@output gap`。手写仍按原来的脚本结构检查。

- ✅ [多行框与教程交互](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/FormulaTutorialTest.java)核对两次候选显示和接受、重播、跳至结果、上下键、滚轮、鼠标选词、折行后定位、检查时保留未补完的文字，以及 `Esc` 先收起列表再退出。覆盖 320×240、854×480 和 1280×720 三档布局。
- ✅ 全量测试 3,233 项通过，含 815 项教程测试。缺少 Cargo，25 项原生公式相关测试跳过。主包、源码包和 API 文档构建完成，主包中的中英文提示已核对。
- 🔶 待实机确认两次候选的可读性、点选位置和退出后返回原编辑器的行为。

### 世界坐标到姿态换算自动化验证

2027-01-01，[指南第 56–60 项](node-tutorial-design.md#世界坐标到姿态换算)完成五门中英文课程。五课共 58 种接线状态，客户端只显示预设结果。

- ✅ [世界坐标与姿态换算](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/SpatialTutorialTest.java)核对 9 种偏移接法和 4 种滚转接法。检查固定示例宿主、手填值恢复、俯仰与偏航预接线保护和双语近似读数。
- ✅ [逐拍求值](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TimingTutorialTraceTest.java)核对累计器 9 种和连续积分器 27 种接线，各运行 8 拍。涵盖负数、同时触发、持续高、非采样拍清零和重置后的采样间隔。
- ✅ [手写公式](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/FormulaTutorialTest.java)用原生多行框验证换行、全角符号、选区替换、错误重试、检查快捷键、回看时冻结和跳过错误草稿。[公式接线](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/FormulaTutorialWiringTest.java)核对 9 种接法的输入、命名输出和读数。
- 🔶 本轮未启动客户端。待实机检查控制椅和传感器入口、三输入时序表、公式编辑光标和中英文小窗口。

### 数学与角度课自动化验证

2027-01-01，[指南第 38–55 项](node-tutorial-design.md#保留-n-位小数到向量转角度)完成 18 门中英文课程。每课都有演示和接线练习，保留 N 位小数、角度比对与向量转角度还可单独练习编辑区。

- ✅ [接线与读数](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/AdvancedMathTutorialTest.java)覆盖 74 种状态，核对单输入、多解、空脚、接反和同源分线。用真实求值器检查数值、近似精度和保护输出，客户端只使用预设读数。
- ✅ 反正切 2 的上方 Y、下方 X 标签与参数顺序一致。测试核对 Y 为正负零时的角度，以及角度比对在正负 180° 和正负 540° 时的两档结果。
- ✅ [原生控件测试](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/NativeTutorialPanelControlsTest.java)覆盖数字框改错、角度按钮重复点击和中间空隙。向量转角度在 320 × 240、854 × 480、1280 × 720 三种布局下核对坐标接线和误接保护。
- 🔶 本轮未启动客户端。待实机复核中英文小窗口读数、角度分段按钮、坐标引脚高亮和退出后的现场恢复。

### 时序课自动化验证

2027-01-01，[指南第 32–37 项](node-tutorial-design.md#延时到保险)完成中英文脚本。六课都包含编辑区演示、可选手调、接线演示和可选接线练习。临时图中用常量 1 启动上游循环，保留常高和短脉冲两种来源。

- ✅ `TimingTutorialTraceTest` 对 24 种接法使用独立图副本，保留延时队列、状态和计时器，逐拍核对 192 拍。包括 6 种主节点未接线的初始状态和 18 种可回放的接法。
- ✅ `TimingTutorialInteractionTest` 在 320 × 240、854 × 480、1280 × 720 三种布局中按实际引脚坐标拖线，覆盖固定线保护、错误接法、删线重试、锁存器两种接线顺序与时序表点击。
- ✅ `NativeTutorialPanelControlsTest`、`TutorialTimingStripTest`、`TutorialTimingPlaybackTest` 核对数字确认、状态按钮、表格边界、自动停播、暂停、逐拍定位、两种重播与回看记录冻结。
- 🔶 本轮未启动客户端。仍需实机复核两种语言的小窗口布局、上游脉冲与右侧输出的可读性、回看记录和退出后的原图恢复。

### 私有信号与总线课自动化验证

2027-01-01，[指南第 28–31 项](node-tutorial-design.md#私有信号与总线)完成中英文脚本。4 课各有数值、向量和音频三段演示，共 12 段可选接线练习。频道和频段命名只演示。

- ✅ `TutorialSignalSetupTest` 覆盖展开、频道匹配、总线输出逐行新增、输入端只读、跳过和重播。
- ✅ `SignalTutorialTest` 在测试中用独立频道和求值器核对数值、向量的结果。音频只核对曲目与播放节点对应的引脚和线路，未加载或播放声音。
- ✅ `SignalTutorialInteractionTest` 在 320 × 240、854 × 480、1280 × 720 三种布局中按引脚位置模拟拖线。覆盖预接线保护、选错频段、数值接反、删线重试、跳过练习和跨段记录。
- ✅ `IsolatedPreviewGraphTest` 核对示例及副本在接线和删线时均与同名共享频道隔离。
- 🔶 本轮未启动客户端。仍需实机检查中英文布局、频段引脚与线色、对话切段和退出后的原图恢复。

### 控制与逻辑课自动化验证

2027-01-01，[指南第 20–27 项](node-tutorial-design.md#pid-到或门)完成中英文脚本。7 课先演示编辑区，或门直接从接线开始。手调与接线练习均可跳过。

- ✅ [接线与读数](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/ControlTutorialTest.java)覆盖 79 种组合。普通 PID 和动力 PID 分别 9、27 种，限制和映射范围各 3 种，转速控制 9 种，布尔 3 种，闸门 16 种，或门 9 种。测试按每种接法重建临时图，用服务端求值器从初始状态取 0.05 秒的第一拍，核对读数、缺线、错线、重试和替代解。另测闸门从低到高的跨拍切换。
- ✅ [手调输入](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/NativeTutorialPanelControlsTest.java)覆盖小窗口控件定位、回车提交、未完成的数字、超范围数值、负小数、退格、开关、重播和回看时的输入隔离。转速控制另核对宿主准入和隐藏输出。
- ✅ 24 课的中英文对白、字幕和练习反馈均有对应译键。教程运行时只匹配脚本，不求值或操作设备。
- 🔶 未启动新客户端。仍需实机复核中英文数字框与高亮位置、长面板的缩放、转速代理入口和练习结束后的原图恢复。

### 运算和比较课自动化验证

2027-01-01，[新增 12 课](node-tutorial-design.md#模运算到小于等于)沿用洛星遥讲解、接线演示和可选练习。以下结果来自 [JUnit 回归测试](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/MathAndComparisonTutorialTest.java)，客户端实机验收另行进行。

| 课程 | 接线状态数 | 核对内容 |
| --- | ---: | --- |
| 模运算、次幂、次方根 | 27 | 负余数、底数取绝对值、负指数、零指数与根指数为 0 时的行为 |
| 绝对值、向上取整、向下取整 | 9 | 单输入的两种常量及空引脚，负小数向两个方向取整 |
| 比较路由 | 9 | 同时核对 A、B 两个输出，包含相等、上大下小和下大上小 |
| 大于、小于、大于等于、小于等于 | 36 | 相等时是否输出 1，符合目标的其他接法能否通过 |
| 等于 | 16 | 区分空引脚和已接常量 0，验证差值为 0.005 和 0.01 的边界 |

- ✅ 97 种状态均在临时画布上通过引脚坐标接线，测试将预写读数与服务端求值器输出逐项比较。接错后可删线重试。
- ✅ 画布和常驻库解析到同一课，重播和跳过保留相同的演示结果，在练习邀请处可直接退出。另检查了 16 课的中英文译键。
- 🔶 仍需在客户端核对 12 课的实际长按入口、标题和小数显示、双输出布局、对白换行及操作手感。

### 四则运算课验收

2027-01-01，在 Minecraft 1.21.1、NeoForge 21.1.233 开发客户端使用自动输入和受控时钟验证[四则运算课](node-tutorial-design.md#减法乘法与除法)。在 854 × 480 窗口分别使用简体中文（GUI 缩放 2）和英语（缩放 1），另以 1280 × 720、简体中文、缩放 2 复测。测试驱动使用临时编辑器，原图中有一个值为 93 的常量、一根线和一个已选中的运算节点。未加载玩家存档。

- ✅ 在画布和常驻库分别长按 `W` 进入同一课。短按或移出目标后取消。点击对白和按空格均能推进。演示结束后等待，重播回到初始接线，跳过后结果一致。
- ✅ 减法反接显示 `3 - 8 = -5`，除法反接显示 `2 ÷ 8 = 0.25`。两课都可按默认的 `Tab → 左键` 删线，先接 B 再接 A，分别得到 5 和 4 并通过。除法的 B 悬空时显示 `B = 0 → 0`。
- ✅ 乘法分两步演示，第一步显示 `4 × 0 = 0`。把 4 同时接到两端得到 16，删掉 A 上的线再接 3，洛星遥认可 `3 × 4 = 12`。从节点库进入后按演示接出 `4 × 3 = 12` 也通过。
- ✅ 三课都验证了从输入端起线会提示重试。减法、除法中把另一根线接到已占用的 A，原线保持不变。退出时分别用右上角 × 和 `Esc`，比对原图 NBT、选区、平移和缩放，节点库入口还检查了侧栏保留。
- ✅ 在 1280 × 720 窗口复测加法。两端接 3 提示重试，两端接 5 得到 10，和示例的 8 一样通过。四课都可以在邀请练习时选择「结束教程」，原图、选区和视角保持不变。
- ✅ [自动化测试](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/ArithmeticTutorialTest.java)用服务端求值器逐一核对三门新课的 27 种接线状态，检查读数、通过规则、纠错和双语译键。

### 附属教程验收

2027-01-01，Minecraft 1.21.1 开发客户端加载航空附属 JAR。自动输入驱动临时编辑器和教程时钟，使用真实方块实体完成宿主准入。手调和接线联合验收使用 854 × 480 窗口，简体中文采用 2 倍 GUI 缩放，英语采用 1 倍。未进入玩家存档。

- ✅ 周期变距手调演示共 12 步。已核对驱动方式、正反转、转速与油门、基础桨距与变距幅度、摇杆双轴和两项共轴差动。练习时在油门零位松手会提示重试，调整至 0.25 后切到摇杆，右推到底通过。
- ✅ 物理轴承依次演示转速、切换模式、目标角度和舵机限速。演示将限速调至 60 RPM，练习从默认的 30 RPM 开始。切到舵机后先试 0°，确认提示纠错，再调至 90° 通过。
- ✅ 已测试点击 ▶ 展开、空格推进、跳至结果、重播、练习中查看记录、跳过手调和跳过练习。进入接线后恢复独立示例的默认参数。小窗口内短节点展示完整，长节点跟随当前控件。
- ✅ 在单旋翼、共轴反桨核心和物理轴承的对应宿主中，画布节点与常驻库搜索结果都能长按 `W` 打开对应课程。两步接线自动播放后等待，重播、跳过和进入练习均正常。
- ✅ 周期变距演示 0.25 → 油门/转速，10 → 基础桨距。练习误接 0.25 → 基础桨距会提示纠正。改为先接桨距再接油门，通过并显示目标 128 RPM、10°。
- ✅ 物理轴承演示 1 → 工作模式，90 → 目标角度，沿用默认限速 30 RPM。误接 90 → 目标转速会提示纠正。标准接法通过，同一个 90 接到模式和角度也通过，洛星遥给出好奇反馈。
- ✅ 点击结束或按 `Esc` 返回后，原图节点数和连线保持不变，没有发出编辑操作。读数取自附属的课程脚本，未驱动实际设备。本轮未重跑多人联机测试。
- ✅ 加载航空附属后仍能切回本体加法，完成 `5 + 3 = 8` 的演示和练习。此前的入口测试还验证过从附属磁贴移到画布加法节点时取消长按。

### 口型与逐字对白

首次问候、指南重播和课程对白都从本地化文本生成显示时间与开合节奏。每个汉字、数字和单独的 A、B 约占 92 毫秒，普通拉丁字母约占 36 毫秒。逗号停 145 毫秒，句末停 280 毫秒，省略号停 380 毫秒。连续标点取最长停顿。自动演示每根线至少 2.4 秒，台词较长时延至本地化口型时间轴结束后 120 毫秒。玩家点击补全时立即显示完整台词，下喙在 90 毫秒内收回。

对白层覆盖 `Mandible` 的局部开合角，最大开度为 21°。头颈、冠羽、呼吸和眨眼仍由各自的轨道驱动。口型按文字节奏生成，当前没有配音或音素识别。单独播放 Blockbench 工程时能看到片段自带的开合喙。

### 练习动作与实机验收

洛星遥在最后一拍合喙后停 0.5 秒，转为倾听，再等 5 秒进入待机。接线演示会保持讲解姿态直到落线。新操作直接打断旧动作，跟线时一直保持关注。回看记录会冻结视线、动作、口型和演示。

| 练习时机 | 角色反应 |
| --- | --- |
| 拉起一根线 | 立即从待机或上一句转为跟看。眼睛先动，头颈随后跟上。线头和视线共用画布坐标，吸附时看向引脚。 |
| 接到已占用或无效的引脚、两个输入都接 3 | 看向出错位置，略微前探、抬眉。两次错误间隔不足 1.6 秒时继续看向新位置，省去重复的大动作。 |
| 5 接 A、3 接 B | 轻抬头后点头一次，随动作眨眼，冠羽稍后回落。 |
| 对调两个输入，或两端都接 5 | 允许通过，偏头并舒展冠羽。好奇片段的前半段加快，保留 5 秒总长及首尾姿态。 |

2026-12-31 在 Minecraft 1.21.1 开发客户端以自动输入和受控时钟复测「加法」。录像为 1280 × 720、GUI 缩放 2、每秒 24 帧，共 756 帧。片中略去部分等待及第二次进入练习的操作。以下帧号从 0 起算。

- 演示第 102 帧开始，第 159 帧进入结果。首轮第 149–158 帧提前切去倾听，修正后全程保持讲解。第 205–230 帧的角色区域逐像素相同，关闭记录后第 231 帧继续动作。
- 第 320 帧已待机，第 352 帧拉线当帧切到跟看。第 392、424 帧两次接到已占用的 B，只触发一次前探。第 468 帧接对，第 480 帧喙尖下移约 17.5 像素，第 498 帧回到倾听。
- 第二轮练习中把同一个 5 接到两个输入，第 636 帧开始好奇转场，通过并显示 10。三根冠羽分开，冠羽最高点上移约 64 像素。像素位移仅对应本次录像的窗口尺寸。
- 自动测试另覆盖 24、60、144、240 帧下的时钟、快速打断、四角追视和张喙时的近景边界。头颈追视额外转角合计限制在左右 6°、上下 5°。

## 进度

| 阶段 | 已完成 | 复核重点 |
| --- | --- | --- |
| 造型与贴图（至 v22） | 按概念稿调整长颈、收翼肩线、后腿与长尾。统一雪白主羽、灰蓝羽尖和冰蓝眼睛，保留三根冠羽、银白钩喙与翼爪。 | 伸直全长按 12 米、翼展按 22 米设计。站姿以侧影为准。背羽经尾根逐层收拢，骨白尾刃朝地的一侧最薄。 |
| 登场（v23–v24） | 翼根先抬，翼腕外送，飞羽最后展开。后腿屈伸承重，胸腹起伏，长尾与冠羽延迟跟随。 | 完整登场第 84 帧展翼到位，第 156 帧收翼，随后进入对话。 |
| 待机（v25） | 呼吸、眨眼、视线游移、冠羽微动和尾尖摆动。 | 收翼站稳，循环边界无停顿。 |
| 讲解（v26） | 两段话之间闭喙换气，点头与目光依次落在输出、输入引脚。 | 讲解段从完整对话第 138 帧开始。 |
| 好奇（v27） | 视线跟随第二根线，两侧眉羽错开 4 帧抬起，三根冠羽舒展，偏头前探后眨眼回望。 | v27 时单段第 61 帧侧倾约 29°，完整对话第 282–402 帧与单段同步。 |
| 倾听（v28） | 观察连线，停顿后轻轻点头回应。 | `dialogue.listen` 保留 5 秒循环，已同步到完整对话。 |
| 对话转场（v29） | 眼神先转，头颈跟上，冠羽随后回落。 | 六条转场的起止姿态与对应对白的首帧对齐。 |
| 练习反馈（v30） | 新增跟线、接对、纠错三段。收小日常倾听的点头幅度，提前好奇反应，同步完整对话。 | 三段新动作首尾均衔接倾听首帧。完整对话的 427 个采样点与各段一致。 |
| 控制骨架（v31） | 头颈分摊转角，眨眼联动眉羽和下睑，左右翼分控，四节尾椎带动尾刃。呼吸与重心变化保持脚爪落地。 | 不增加原始关键帧。独立采样器可按绝对时间取姿势，模拟面捕优先控制头脸。 |
| 独立编辑器（v32） | 在中文面板调整 17 个通道，支持五个预设视角、播放、按帧定位、原片对比、撤销和重做。 | 四个可编辑示例。JSON 保存底层动作、帧号、展收轨迹和手调通道，不随模组打包。 |
| 姿势时间轴（v33） | 插入、拖动和调整独立关键帧，每段可选平滑、线性或保持。 | [轻点头回应](../assets-src/starry_night/motions/gentle-response.json)共 5 键，0–48 帧。项目动作库单独保存，不随游戏打包。 |
| 分部位时序（v34） | 拖动时间条两端调整各部位的开始和到位时间，或套用「眼神先行」「自然跟随」预设。 | [轻点头回应 · 自然跟随](../assets-src/starry_night/motions/gentle-response-timed.json)沿用原示例的 5 个关键帧。点「对比原节奏」查看同一段的变化。 |
| 直播面捕（v35） | 可选「模拟试演」「Mac 相机」或「安卓 USB」，驱动头颈、视线、眨眼、抬眉和张喙。 | 按 `0` 自动轮换翼尾预设，按 `1`–`3` 单段循环。离开「直播」页即停止采集，游戏内教程不受影响。 |

## 动画索引

工程共 22 段。下表中的登场、待机、对话和练习动作按每秒 24 帧制作，帧号从 0 起算。

| 用途 | Blockbench 动画名 | 时长及播放方式 |
| --- | --- | --- |
| 造型参考 | `pose.measure`、`pose.spread`、`pose.listen`、`pose.explain`、`pose.curious` | 各 1 秒，保持姿态 |
| 登场 | `entrance.spread`、`entrance.fold`、`entrance.full` | 展翼 3.5 秒、收翼 3 秒、工程内完整登场 11.5 秒，游戏中播放至 6.5 秒 |
| 待机 | `idle.daily` | 15 秒循环 |
| 对话 | `dialogue.listen`、`dialogue.explain`、`dialogue.curious` | 各 5 秒循环 |
| 跟线 | `reaction.follow` | 4 秒循环，游戏中叠加实时追视 |
| 接对 | `reaction.correct` | 1.25 秒单次，第 13 帧点头到位 |
| 纠错 | `reaction.retry` | 1 秒单次，抬眉后前探 |
| 转场 | `transition.<起始动作>_to_<目标动作>` | 倾听、讲解、好奇两两双向，共 6 段，各 18–24 帧 |
| 完整对话 | `showcase.dialogue` | 17.75 秒循环，倾听 → 讲解 → 好奇 → 倾听 |

## 验收与后续

- ✅ v35 的模拟输入验证覆盖镜像、校准、翼尾轮换与手动切换、跟踪中断与恢复、切页释放及小窗口布局。初测时 Mac 未检测到本机摄像头，这部分验证未请求相机权限。
- ✅ 使用 Redmi K70 至尊版（Android 14、澎湃 OS 1.0）和 macOS 打包版，通过 USB 线读取页面、回传纯色 JPEG，收到「未检测到人脸」。停止、切页后确认本次端口映射已释放。浏览器授权流程、后台停采与超时另用模拟视频源验证。
- ✅ v35 安卓 USB 已通过 12 组编辑器测试、Swift 自检和 macOS 应用签名验证。新增直播正面双眼同向投影、两次正脸校准、动作漏检及回中残留的回归测试。手机页面用离线模拟验证 15 步引导、停止与取消、切到后台和重新连接。
- ✅ 在同一台红米手机上用 Edge 实测。前两轮采用相同的 13 步动作顺序。优化后处理帧率由 12.0 升至 22.2 帧/秒。手机取帧到收到响应的中位耗时从 84 降至 36 毫秒，第 95 百分位从 92 降至 43 毫秒。该时间包含编码、传输和 Mac 识别，不含曝光和桌面绘制。机位、环境和动作也会影响结果。
- ✅ 第三轮改用 [15 步跟随测试](../tools/starry-night-editor/README.md#跟随测试--guided-check)，增加回正校准，两次眨眼分别提示。847 帧均有效，处理帧率为 22.4 帧/秒，手机取帧到收到响应的中位耗时为 37 毫秒，第 95 百分位为 46 毫秒。头部四向、左右视线、向上看、两次眨眼、抬眉、张喙和回中都有对应响应。完成测试后前摄自动关闭，断开 USB 后端口已释放。
- 🔶 向下看仍可能偏上，大角度转头会带动眉羽。已在直播中按头部俯仰扩大弱纵向信号的中性区，并补偿转头造成的双眼投影间距缩短。两项修正均有合成测试，仍待真人复核。不同光照、机位及真人重新入镜后的恢复也待核对。
- ✅ v34 用两个版本的桌面应用渲染原版点头动作。五个视角的第 0–48 帧共 245 张画面逐像素一致。新版「自然跟随」的 5 个关键帧与原版逐骨一致，其余 44 帧有节奏变化。切换「对比原节奏」后，49 帧骨骼矩阵均与原版一致。临时库验证拖动、数值输入、复位、预设、撤销、重做和两种格式的保存重开。
- ✅ v33 使用临时库验证新增、插入、替换、修改间隔、循环和撤销。删除临时来源姿势后重新打开已保存动作，0–24 帧视口画面逐帧一致。校验跨片段补间端点、下喙、眼睑和两侧展收翼路径。
- ✅ v32 在 1380 × 890 和 1080 × 670 窗口复核全身、头肩与展翼构图。临时姿势库验证拖动、撤销、重做、保存和重新打开。覆盖 14 个片段的末帧规则与 17 个手调通道，区分显式零值和跟随原片。
- ✅ v31 在无控制输入下与 v30 对照。14 段动画含首尾共 1,170 个整帧，另覆盖六条转场、182 组有向切换、追视和口型。共采样 11,920 次，2,932,320 个骨骼矩阵逐位一致。开发客户端以 1280 × 720、每秒 24 帧录制 21 秒控制演示。该阶段使用脚本模拟面捕输入，安卓 USB 真人校准见上方 v35 记录。
- ✅ v27 阶段对静姿和 19 段动画共采样 1,848 次，未发现部件脱离。站姿脚爪保持接地，伸直量尺姿势 `pose.measure` 按自身首帧检查脚爪漂移。屈腿时膝羽和跗部鳞片仍有局部搭接。
- ✅ 好奇循环及其四条进出转场已核对。离线试演中，常量 5 先连到加法节点的 A 引脚，B 的初值为 3，结果为 8。玩家把同一输出也连到 B，结果变为 10。洛星遥对这种有效但出乎意料的接法表现出兴趣。连线与数值按时间预排，工程内只有角色动作。
- ✅ 已在 1.21.1 开发客户端检查展翼、头肩近景、接线演示和练习反馈。示例输出按固定课程预排，判定检查连线来源。实时求值仍使用[服务端快照](adr/0008-client-consumes-eval-snapshot-only.md)。
- ✅ v30 导出的 14 段动画共 69,240 个关键帧，已逐条核对源文件。v29 时在开发客户端以每秒 40 帧录制六条转场，逐次比较切换前一帧与切换首帧，六次角色区域的像素均未变化。另有自动测试覆盖混合途中再次切换、空轨道归位和待机唤醒。
- ✅ 已对比叠加口型前后的骨骼变换。下喙以外的 245 根骨骼保持一致。中英文接线指令都能在 2.4 秒的演示内显示完毕。开发客户端已验证标点闭喙、补全、快速翻句和回看暂停。
- ✅ 已在 1.21.1 开发客户端检查中英文排版，覆盖 GUI 缩放 1–4 档和下表的 10 种逻辑尺寸。每种尺寸均检查 19 条课程对白和 20 项操作与提示文字。最小窗口内对白最多占三行，练习目标与删线键分行显示。较大窗口会加宽近景，空间足够时对白和记录使用双倍字号。
- ✅ 自动测试覆盖展翼 0–84 帧、头部近景和六条转场。窗口缩小后示例倍率最低为 0.4。滚轮与捏合共用锚点，拖线时镜头保持不动。测试向 Windows 和 macOS 两个手势通道注入待处理倍率，确认退出后原图视角保持不变。
- ✅ [多人联机验收](#多人联机验收)通过。观看教程期间，协作者对原图的修改持续同步，退出后保留最新数据和原编辑视角。
- ✅ [高延迟与断线重连](#高延迟与断线重连)通过。断线后用同一客户端重开原设备，按服务端最新图恢复视角和有效选区，撤销历史从新会话开始。
- ✅ [随机丢包与网络抖动](#随机丢包与网络抖动)通过。两轮共 64 笔协作编辑在教程内按序到达，4 次重连均恢复原编辑视图。
- 🔶 实体触控板手势仍需实机复核。见[验收清单](node-tutorial-design.md#6-接入约束与验收)和[节点指南](node-guide.md)。

### 界面缩放验收

表中尺寸取自开发客户端的渲染目标与 GUI 坐标。测试使用游戏自带字体，未加载第三方字体包。

| 渲染分辨率 | GUI 缩放 | 教程逻辑尺寸 |
| --- | --- | --- |
| 1280×960 | 1、2、3、4 | 1280×960、640×480、427×320、320×240 |
| 1280×720 | 3 | 427×240 |
| 1366×768 | 3 | 456×256 |
| 1920×1080 | 1、2、3 | 1920×1080、960×540、640×360 |
| 1920×640 | 2 | 960×320 |

### 多人联机验收

2026-12-31，在本机启动一个 1.21.1 独立服务端和两个开发客户端，用新存档中的同一台编程计算机验收「加法」课。A 观看教程，B 编辑原工程。最终复测中，测试驱动 7 次模拟长按 `W`，3 次直接调用教程入口，以重复检查登场和待确认操作。双方通过游戏的协作通道收发编辑。主图与封装子图故意使用相同的节点编号。

| A 退出时的阶段 | 按 `Esc` | 点击 × |
| --- | --- | --- |
| 首次展翼 | 主图 ✅ | 主图 ✅ |
| 讲解对白 | 主图 ✅ | 主图 ✅ |
| 自动接线 | 主图 ✅ | 子图 ✅ |
| 练习拖线，尚未松手 | 子图 ✅ | 子图 ✅ |
| 回看对话记录 | 子图 ✅ | 子图 ✅ |

| 核对项 | 验收结果 |
| --- | --- |
| 教程内同步 | B 改参和移动节点各 10 次，增删节点各 2 次，接线和断线各 4 次。A 在教程内收到全部 32 笔修改和两次保存触发的整图同步。每次退出前，A 后台的原图、B 已获确认的图和服务端图的节点、坐标、参数和连线一致。主图和子图的同编号节点各自收到正确的服务端求值结果。 |
| 编辑现场 | 10 次退出后编辑器都保持打开，计算机持续运行。图层级、平移、缩放、侧栏、节点库搜索词和滚动位置均与进入前一致。B 删除多选中的一个节点后，A 保留其余选中项。 |
| 操作历史 | A 在进入教程前发出的子图改参在教程内收到确认。教程期间 A 未发送原图编辑，撤销栈深度不变。退出后撤销、重做该次改参，两个客户端和服务端均保留了 B 的修改。 |
| 存档 | 正常保存并关服后读取区块，主图和子图的全部字段均与关服前的服务端数据一致，未写入临时练习节点或连线。 |

联调中发现整图同步后，复用的数值框仍可能写入旧节点。修复后改用当前图中的目标节点，远端常量更新也会同步下一次撤销的起点。复测时，A 退出后把 B 刚设为 39 的子图常量改为 40，等 B 收到后再撤销。两端的输入框和服务端图都回到 39，主图同编号常量一直保持 34。

常规联机验收使用本机直连。额外的网络条件见[高延迟与断线重连](#高延迟与断线重连)。

### 高延迟与断线重连

2026-12-31，沿用同一套双客户端验收流程。观看端 A 的上行和下行各增加 300 毫秒固定延迟，协作者 B 直连独立服务端。A 在教程内收到 B 的全部 32 笔编辑和 2 次整图同步。上述 10 种退出场景都保留了原编辑现场。

随后在主图讲解和子图练习拖线时分别切断 A 的连接。每次确认 A 已离线后，B 改参数、移动节点、接线、删除一个已选节点并新增一个节点。A 用原客户端重连，测试驱动模拟玩家重新打开原设备。修复前，两次都能取回最新工程，但都回到主图原点、100% 缩放，选区和侧栏状态丢失。

| 断线时机 | 修复后恢复的原图与视角 | 节点库滚动位置 | B 设置的常量值（A 离线时 → A 重开后） |
| --- | --- | --- | --- |
| 主图讲解 | 主图，(-54, 10)，85% | 28 | 常量 #2：61 → 81 |
| 子图练习拖线 | 封装 #5 的子图，(-59, 11)，89% | 32 | 常量 #2：62 → 82 |

两次重开均保留节点 #1 和节点库搜索词 `/`，剔除被删除的选中项。B 的 10 笔离线期间编辑全部保留，重开后的两次改值也都同步到 A。两端显示与服务端求值一致。子图断线时，服务端已把 A 的常量 #1 改为 17，回执尚未送达。重开后仍为 17，A 没有重发。旧会话的撤销、重做和待确认队列均已清空，临时练习随断线结束。

正常保存关服后读取区块，主图、子图和连线与服务端最终数据一致。练习数据和设备临时标识均未写入存档。恢复条件和失效规则见[联机时意外断线](node-tutorial-design.md#联机时意外断线)。

### 随机丢包与网络抖动

2026-12-31，在本机独立服务端和两个 1.21.1 开发客户端上复测「加法」课。A 的连接经过两个隔离的 lwIP TCP/IP 协议栈，B 直连。从首次打开编辑器到两次重连结束，上下行对每个 IPv4 包独立随机丢弃或施加均匀分布的延迟，包含 TCP 确认包。每轮另主动切断 A 的连接两次。

下表只统计每轮 [10 组观课](#多人联机验收)期间的流量。同步耗时从 B 发送编辑算到 A 在教程内收到该笔操作。重传次数包含因延迟和乱序触发的重传。

| 设定丢包率 | 单向延迟 | 随机种子 | 实际丢包 / 总包数 | TCP 数据包重传 | 32 笔编辑的中位耗时 | 最慢一笔 |
| --- | --- | --- | --- | --- | --- | --- |
| 5% | 100–240 ms | 73129 | 38 / 774 | 90 | 217 ms | 771 ms |
| 10% | 100–300 ms | 98232 | 36 / 325 | 28 | 727 ms | 1,546 ms |

- **观课与退出**　逐笔核对操作类型、图层级和顺序，64 笔编辑均在退出前到达，无漏收或重复应用。每轮另收到 2 次整图同步。20 次退出后，双方的原图与服务端一致，输入框和求值均为最新值。正常退出仍可撤销、重做自己的操作。
- **断线与重开**　两轮都在主图讲解、子图练习拖线时断线。B 在 A 离线期间完成的 20 笔编辑全部保留。A 用同一客户端重新打开原设备，4 次均恢复[固定延迟测试](#高延迟与断线重连)中记录的主图或子图视角、有效选区和节点库状态。打开设备后约 0.31–1.45 秒收到服务端图并恢复视图，不含登录和加载世界的时间。B 在重开后的 4 笔修改全部同步。
- **待确认操作与存档**　两次子图断线都发生在服务端提交常量值 17 后、A 收到确认前。重开时仍为 17，旧操作未重发。旧撤销、重做和待确认队列均为空，临时练习已结束。两轮保存关服后逐项核对了区块内的主图和子图，均与服务端最后一次读取结果一致。

本次只对观看端施加独立随机丢包与抖动，未覆盖真实公网、连续突发丢包、双端同时受扰或两人同时修改同一参数。
