# Create: Schematic Compute

<p align="center">
  <b>🎮 12 Programmable Blocks · 111 Built-in Node Types · Formula Syntax Highlighting & Autocomplete · Multiplayer Collaboration</b><br>
  <b>十二种可编程方块 · 111 种内置节点 · 公式语法高亮与自动补全 · 多人实时协作</b><br>
  <i>Drag, connect, and build logic — just like Unreal Engine Blueprints!</i><br>
  <i>拖拽连接，构建逻辑 — 像虚幻引擎蓝图一样直观！</i><br>
  <i>Created by <b>StarryNight_Luo</b> (y15173334444)</i>
</p>

<p align="center">
  <a href="https://github.com/y15173334444/create-schematic-compute"><img src="https://img.shields.io/badge/GitHub-y15173334444/create--schematic--compute-blue?style=flat-square&logo=github" alt="GitHub"></a>
  <a href="https://github.com/y15173334444/create-schematic-compute/blob/main/LICENSE"><img src="https://img.shields.io/badge/Code-MIT-green?style=flat-square" alt="Code licensed under MIT"></a>
  <a href="assets-src/starry_night/LICENSE"><img src="https://img.shields.io/badge/StarryNight-ARR-orange?style=flat-square" alt="StarryNight model assets — All Rights Reserved"></a>
  <a href="https://github.com/y15173334444/create-schematic-compute/releases"><img src="https://img.shields.io/badge/Version-1.3.0-blue?style=flat-square" alt="Version"></a>
  <a href="https://neoforged.net/"><img src="https://img.shields.io/badge/NeoForge-21.1.233-orange?style=flat-square" alt="NeoForge"></a>
  <a href="https://modrinth.com/mod/create"><img src="https://img.shields.io/badge/Create-6.0.10-brightgreen?style=flat-square" alt="Create"></a>
  <a href="https://www.minecraft.net/"><img src="https://img.shields.io/badge/Minecraft-1.21.1-8B4513?style=flat-square" alt="MC"></a>
</p>

---

<a id="table-of-contents"></a>
## Table of Contents / 目录

- [Overview / 简介](#overview--简介)
- [Repository Index / 主仓与附属索引](#repository-index)
- [Blocks / 方块](#blocks--方块)
- [Multiplayer Collaboration / 多人协作](#multiplayer-collaboration--多人协作v124)
- [Formula Script Node / 公式脚本节点](#formula-script-node--公式脚本节点)
- [BUS System / BUS 总线系统](#bus-system--bus-总线系统)
- [Node Reference / 节点参考](#node-reference--节点参考)
- [Controls / 操作指南](#controls--操作指南)
- [Sable Physics Integration / Sable 物理集成](#sable-physics-integration--sable-物理集成)
- [Schematic Support / 蓝图兼容](#schematic-support--蓝图兼容)
- [Recipes / 合成配方](#recipes--合成配方)
- [Block Properties / 方块属性](#block-properties--方块属性)
- [Technical Highlights / 技术亮点](#technical-highlights--技术亮点)
- [Changelog / 更新日志](#changelog--更新日志)
- [FAQ / 常见问题](#faq--常见问题)
- [Installation / 安装](#installation--安装)
- [Links / 链接](#links--链接)

---

<a id="overview--简介"></a>
## 📖 Overview / 简介

**🇬🇧** Create: Schematic Compute is a **Create mod addon** that introduces **12 programmable blocks + 1 portable terminal** with a **visual node-based programming system**. Instead of writing complex redstone circuits, simply drag and connect nodes to build logic — just like Unreal Engine Blueprints or Blender Geometry Nodes. Each computer runs at **20Hz (every game tick)** for real-time control. **All 12 blocks support real-time multiplayer collaborative editing** with live cursor tracking and node lock protection. The **FORMULA script editor** features syntax highlighting (9 token colours), intelligent autocomplete (functions, variables, `@output`), real-time validation with error badges, and named constants `(PI)`/`(E)`.

**🇨🇳** **机械动力：蓝图计算机** 是一个机械动力附属模组，添加了**十二种可编程方块和一个便携终端**，采用**可视化节点图编程系统**。无需搭建复杂红石电路，只需拖拽连接节点即可构建逻辑——就像虚幻引擎的蓝图系统或 Blender 的几何节点一样直观。每台设备拥有独立的节点图，以 **20Hz（每游戏刻）** 的频率运行，适合实时控制应用。**全部 12 种方块支持多人实时协作编辑**，带实时光标追踪和节点锁定保护。**FORMULA 公式脚本编辑器** 支持语法高亮（9 种词法颜色）、智能自动补全（函数、变量、`@output`）、实时校验与错误徽章、以及命名常量 `(PI)`/`(E)`。

---

<a id="repository-index"></a>
## 🗂️ Repository Index / 主仓与附属索引

| 仓库 / Repository | 定位 / Role | 内容 / Features |
| --- | --- | --- |
| [create-schematic-compute](https://github.com/y15173334444/create-schematic-compute) | 主仓 / Core | 蓝图计算机、节点图编辑器与附属开发 API / Programmable computers, node graph editor and public addon API |
| [csc-aviation](https://github.com/y15173334444/csc-aviation)（航空） | **主力附属 / Flagship addon** | 周期变距旋翼、共轴反桨核心与物理轴承 / Cyclic-pitch rotors, coaxial hubs and physics bearings |
| [csc-electric-push](https://github.com/y15173334444/csc-electric-push)（电推） | **实战示例 / Practical example** | 用「推进比例」节点和「最大推力」滑块控制 Sable 推进器 / Control a Sable thruster with the Push Ratio node and the Max thrust slider |

**🇨🇳** 打开创造物品栏的「机械动力：蓝图计算机」页，兼容附属的物品会列在各自的横幅下。悬停可播放横幅动画。开发者可查阅[分区 API](docs/code-architecture.md#creative-tab-sections)。

**🇬🇧** Open the Create: Schematic Compute creative tab to find compatible addons under their own banners. Hover over a banner to play its animation. See the [section API](docs/code-architecture.md#creative-tab-sections) for addon development.

---

<a id="blocks--方块"></a>
## 🖥️ Blocks / 方块

### 🖥️ Holographic Monitor / 全息显示器
**3D floating display / 3D 悬浮显示方块**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 🖼️ Display Nodes / 显示节点 | TEXT, DATA, IMAGE, IMAGE_SEQUENCE / 文本、数值、图片、动画 |
| 🎨 16×16 Pixel Editor / 16×16像素编辑器 | Multi-frame animation + undo/redo / 多帧动画+撤销重做 |
| 📋 Layer Panel / 图层面板 | Drag-drop reorder + 24×24 thumbnails / 拖拽排序+缩略图预览 |
| 🎯 3D Positioning / 3D定位 | X/Y/Z + Roll/Pitch/Yaw freely adjustable / 自由调整位置和旋转 |
| 📡 Signal-Driven / 信号驱动 | IMAGE position/rotation via input signals / 通过输入信号驱位置旋转 |
| 📡 Redstone Input / 红石输入 | Read Redstone Link signals / 从红石链接网络读取信号 |

---

### 🖥️ Blueprint Computer / 蓝图计算机
**Redstone Link controller / 红石链接控制器**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 📡 Redstone I/O / 红石I/O | Read/Write Redstone Link network / 读写红石链接网络 |
| 🔗 Private Signal / 私有信号 | Named channel cross-computer communication / 命名通道跨计算机通信 |
| 🚌 Bus System / 总线系统 | BUS_IN/BUS_OUT multi-band data sharing / 多频段数据共享 |
| 📦 Encapsulation I/O / 封装导入导出 | File browser import/export .nbt files / 文件浏览器导入导出 |

---

### ⚡ Speed Proxy / 转速代理控制器
**Speed Controller direct control / 转速直控**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 🔄 Speed Control / 转速控制 | Set adjacent Speed Controller RPM (-256~256) / 设置相邻转速控制器RPM |
| 🔗 Private Signal / 私有信号输入 | Named channel cross-computer coordination / 命名通道跨计算机联动 |

---

### ⚙️ Programmable Transmission / 可编程变速器
**In-line programmable gearbox / 轴上可编程变速**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 🎚️ Target RPM / 目标转速 | A running graph with a Target Speed node takes control, even at zero. Otherwise the scroll wheel sets the target. / 图运行且有目标转速节点时由节点接管，目标为 0 也一样。其余情况使用滚轮设定值。 |
| 🔀 Face-Relative Direction / 面相对转向 | Output CW/CCW follows the placed face, creative-motor style / 输出逆/顺随放置面（创造马达同款语义） |
| ↕️ 3-Axis Placement / 三向放置 | Horizontal or vertical in-line placement; wrench on side face rotates the axis / 水平/竖直线上放置，扳手点侧面换轴 |
| ⚙️ Bearing Visuals / 轴承动画 | Two independent shaft stubs: input follows network, output follows target / 两端独立轴头动画：输入随网络、输出随目标 |
| 🤝 Stress Network Member / 应力网络成员 | First-class driven member — no input power, no output / 官方应力网络一等成员，无输入动力则无输出 |

---

### 🔧 CNC Gearbox / 数控齿轮箱
**Driven clutch + motion quota / 从动离合器 + 运动配额**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 🔌 Clutch / 离合器 | Stays engaged during commands. A Clutch node can keep it engaged while idle. / 执行指令时保持接合。空闲时可由离合节点维持接合。 |
| 📜 Command Queue / 指令队列 | Runs Move, Rotate and Wait in arrival order. / 按入队顺序逐条执行移动、转动和等待。 |
| 🎯 Motion Quota / 运动配额 | Tracks travel from shaft speed. The done pin pulses on the tick after completion. / 按轴速累计行程，完成后的下一刻输出单拍脉冲。 |
| 🔄 Encoder / 编码器 | Reports angle, distance and signed output RPM. Reset clears both positions. / 读取角度、线性位置和输出轴的带符号转速。复位清零两种位置。 |
| ↕️ 3-Axis + Wrench / 三向 + 扳手 | Wrench on end face flips the input, side face rotates the axis / 扳手点端面翻转输入端、点侧面换轴 |

---

### 🔌 Program Computer / 编程计算机
**Sequential logic / 时序逻辑专用机**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 📡 Redstone I/O / 红石I/O | Redstone Link network communication / 红石链接网络通信 |
| 🔗 Private Signal / 私有信号 | PRIVATE_IN/PRIVATE_OUT named channel I/O / 命名通道I/O |
| ⏱️ Sequential Nodes / 时序节点 | Delay/Latch/T Flip-Flop/Gate/Pulse Extend/Loop/Fuse/Accumulator/Integrator / 延时/锁存器/T触发器/闸门/脉冲延长/循环/保险/累计器/连续积分器 |

---

### 🪑 Control Seat / 控制座椅
**Sit-able controller / 可乘坐控制器**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| ⌨️ 58 Key Bindings / 58键绑定 | Click-to-bind UI / 点击绑定 |
| 🖱️ Dual Mode / 双模式 | Joystick (mouse delta) / View Angle (rotation difference) / 摇杆/视角差 |
| 🎮 Gamepad / 手柄 | Dual stick + 15 buttons + analog triggers LT/RT / 双摇杆+15键+模拟扳机 |
| 🔄 Sable Compatible / Sable兼容 | Two camera modes (FIXED / VIEW_DIFFERENCE), world-orientation tracking via quaternion / 双相机模式，四元数世界朝向追踪 |
| 🚪 Controls / 操作 | Right-click sit / `Shift`+Right-click editor / `~` dismount / `TAB` mode / `ESC` release |

---

### 📐 Attitude Sensor / 姿态传感器
**Physics structure orientation / 物理结构姿态读取**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 📐 ATTITUDE / 姿态 | Block world-space pitch and roll (facing × sub-level rotation) / 方块自身世界姿态俯仰与横滚（朝向 × 子世界旋转） |
| 🧭 FORWARD / 前方朝向 | World-space forward yaw/pitch / 结构世界空间朝向 |
| ⚡ ACCELERATION / 加速度 | Block-local X/Y/Z acceleration (structure motion in block axes) / 方块本地加速度（结构运动按方块朝向分解） |
| 🚀 VELOCITY / 速度 | Block-local velocity ×2 m/s (structure motion in block axes) / 方块本地速度（结构运动按方块朝向分解） |
| 🔄 POSE_CONVERT / 姿态换算 | Coordinate conversion / 坐标系转换 |

---

### 📡 3D Holographic Radar / 3D全息显示雷达
**Real-time scanner / 实时实体扫描器**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 📡 Scan Range / 扫描范围 | 1-128 blocks configurable / 1-128格可配置 |
| 🎯 Target Lock / 目标锁定 | Manual right-click + auto closest / 手动右键锁定+自动最近 |
| 🖥️ Display Style / 显示风格 | Classic XYZ axes / Holographic (white cube + blue plane) / 经典/全息 |
| 📊 TARGET_OUT | Output X/Y/Z/entity ID/distance / 输出坐标/实体ID/距离 |
| 🔍 Filters / 过滤 | Show/hide players, mobs, Sable structures / 独立显示玩家/生物/Sable |

---

### 📱 Portable Terminal / 便携终端
**Handheld remote editor / 手持远程编辑器**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 📡 Device Scan / 设备扫描 | Scan 1-128 blocks for programmable blocks / 扫描1-128格可编程方块 |
| 🗺️ 2D Plane / 2D平面 | Top-down plane centred on the player: every device is a marker at its world position, coloured by type with a legend; wheel zooms, drag pans, north-up ⇄ heading-up toggle / 以玩家为中心的俯视平面：每台设备按世界坐标落点，按类型着色并带图例；滚轮缩放、拖动平移，北朝上 ⇄ 朝向朝上可切换 |
| 🔍 Search / 搜索 | Search by custom name, block type or coordinates: matches stay lit with name labels, the rest dim; ↑/↓ cycle, Enter opens / 按自定义名、类型名或坐标搜索：命中保持高亮并显示名称标签，其余变暗；↑/↓ 切换、回车打开 |
| ✏️ Select & Edit / 选中即编 | Click a marker to select, double-click or Enter to open the native GUI / 单击标记选中，双击或回车打开原生GUI |
| 📦 All 12 Blocks / 全12方块 | Monitor, Blueprint, Program, Radar, Seat, Sensor, SpeedProxy, Transmission, CNC Gearbox, Kinetic Gauge, Amplifier, Speaker |
| 🔄 Sable Compatible / Sable兼容 | Devices on Sable structures are scanned and plotted at their world position (rotation and scale corrected) / Sable 结构上的设备经扫描按世界坐标落点（含旋转与缩放修正） |

---

### 🎛️ Kinetic Gauge / 动力传感器
**In-line kinetic readout + graph host / 轴上传动读数 + 节点图宿主**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 📊 Built-in Readout / 内置读数 | Speed digits + stress bar (green→yellow→red, overload blink) + percentage, painted on the panel / 转速数字 + 应力条（绿→黄→红，超载闪烁）+ 百分比，直接画在面板上 |
| 🖥️ Graph Display / 图形接管 | DATA/TEXT nodes in its graph take over the panel (server-authoritative eval snapshot) / 图里的 DATA/TEXT 节点接管面板（服务端求值快照权威） |
| 📈 STRESS / 应力状态 | Reports the load ratio, stress used in SU, unused fraction and remaining SU. The ratio reaches 1 at full load and exceeds 1 under overload. / 输出占比、已用应力（SU）、未用比例和剩余应力（SU）。满载时占比为 1，过载时大于 1。 |
| ⚡ RPM / 转速 | Reads signed network speed. [Compare full load and overload over five ticks](docs/node-tutorial-design.md#应力状态与转速). / 读取带符号的网络转速。[用五拍读数对比满载与过载](docs/node-tutorial-design.md#应力状态与转速)。 |
| 🔄 3-Axis Placement / 三轴放置 | Floor/ceiling placement points the display at the player (all 4 yaws, vertical state placeable directly); wall placement uses the clicked face; auto-aligns to a shaft-bearing face / 贴地贴顶正对玩家（四向可选，竖置可直接放出）；贴墙用点击面；贴轴自动对齐 |
| 🔧 Wrench / 扳手 | Shaft end: roll 90° through the four same-shaft poses (shaft fixed); top/bottom: yaw 90° keeping the current tilt; other faces: Create's IWrenchable default / 轴端面：同轴四态滚转 90°（轴不动）；点上/下：保持当前俯仰偏航 90°；其余面：Create 官方默认 |
| ⚙️ Shaft Pass-Through / 贯通传轴 | Passes rotation along its own axis and reads the network it sits in / 自身沿旋转轴贯通传轴，并读取所在动力网络的转速与应力 |
| 🧩 Two Model Variants / 双模型变体 | Lectern panel for horizontal shafts, flat panel for vertical shafts; text always upright / 水平轴用讲台面板，竖直轴用平板屏，文字永远直立 |

---

### 🎛️ Amplifier Computer / 功放计算机

**Audio graph host with program-computer timing / 音频图宿主 + 编程计算机时序**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 🎵 Audio Nodes / 音频节点 | MUSIC · AMP · WSHAPE · CHANNEL · SPEAKER_PLAY / 曲目 · 功放 · 波形整形 · 声道拆分 · 播放 |
| 🎚️ Dynamics Curve / 力度曲线 | XY curve on the AMP node: note loudness → output level, chain gain applies after / AMP 节点 XY 曲线：音符力度→输出力度，链上增益随后叠加 |
| 🌊 Wave Shaper / 波形整形 | Per-sample shaping curve, identity curve = true bypass / 逐采样整形曲线，恒等曲线 = 真旁路 |
| 📡 Band Publish / 频段发布 | Send audio over a bus band or private signal. Connect the matching input to Speaker Play on the speaker. / 用总线频段或私有信号传输音频，在音响上把对应的输入接到「播放」。 |
| ⏱️ Timing / 时序 | Program-computer capability for play/stop triggers and delay staging / 编程计算机能力，供起停触发与延时编排 |
| 📻 Spectrum Monitor / 频谱监听 | Lid spectrum plays one monitored source: the graph's topmost MUSIC node by default (encapsulation-IO ordering), pinnable to any MUSIC node in the editor's monitor panel / 盖子频谱单源监听：默认图最上方 MUSIC 节点（封装 IO 同款排序），编辑器监听面板可指定任一 MUSIC 节点 |

---

### 🔊 Speaker / 音响

**Band-subscribed playback terminal / 频段订阅式播放终端**

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 🔉 Dumb Terminal / 哑终端 | Player-authored graph `BUS_IN --audio wire--> SPEAKER_PLAY` passes through identically; channel splitting belongs to the upstream CHANNEL / 图由玩家自己摆放（典型 `BUS_IN --音频线--> SPEAKER_PLAY`）恒等直通，声道拆分归上游 CHANNEL |
| 🔊 World Playback / 世界发声 | Plays the subscribed band at its own position / 在自身坐标播放订阅频段 |
| ⚙️ Playback Settings / 播放设置 | Gain (0-4) · audible radius (1-4096, default 48) · mute, in the editor panel / 编辑器面板设增益（0-4）、可听半径（1-4096，默认 48）、静音 |
| 🔴 Redstone Mute / 红石静音 | Redstone high silences the speaker / 红石高电平静音 |

---

<a id="multiplayer-collaboration--多人协作v124"></a>
## 👥 Multiplayer Collaboration / 多人协作（v1.2.4+）

Real-time collaborative graph editing for all 12 block types. Multiple players can edit the same graph simultaneously.
全部 12 种方块支持多人实时协作编辑同一节点图。

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 🖱️ Live Cursor Tracking / 实时光标 | Colored crosshairs with player names / 彩色十字准星+玩家名 |
| 📦 Remote Drag / 远程拖拽 | Smooth animated node movement / 平滑动画节点移动 |
| 🔗 Wire Preview / 连线预览 | Live bezier curve while dragging / 实时贝塞尔曲线预览 |
| 👤 Player List / 玩家列表 | Right-side vertical list, host highlighted / 右侧竖向列表，房主高亮 |
| 🔒 Node Lock / 节点锁定 | IMAGE nodes protected during pixel edit / 像素编辑时锁定IMAGE节点 |
| 🚪 Auto-Close / 自动关闭 | UI closes when block destroyed / 方块破坏时自动关闭 |
| ⚡ Join/Leave / 加入离开 | Appear immediately on open, disappear on close / 打开即现，关闭即消 |

---

<a id="formula-script-node--公式脚本节点"></a>
## 📝 Formula Script Node / 公式脚本节点

Multi-line script editor (v1.2.0+) — assignments, control flow, vec3, named outputs, comments, line continuation.
多行脚本编辑器 — 支持赋值、控制流、vec3、命名输出、注释、续行。完整语法见 [`docs/formula-syntax-manual.md`](https://github.com/y15173334444/create-schematic-compute/blob/main/docs/formula-syntax-manual.md)。

### 🧮 Syntax Overview / 语法速览

**赋值与输入引脚 / Assignments & input pins** — any name assigned anywhere is an internal variable; every other name that is read becomes an input pin. 任何处被赋值的名字是内部变量，其余被读取的名字成为输入引脚：
```
x = a + 1        -- x 内部变量 / internal; a 成为输入引脚 / input pin
@output x
```
→ 1 input pin + 1 output / 1 输入 + 1 输出

**控制流 / Control flow** — `repeat` / `while` / `if` / `else` / `break` / `continue`：
```
acc = 0
repeat 100 { acc = acc + 1 }
if (acc > 50) { acc = 0 } else { acc = 1 }
@output acc
```

**比较与逻辑 / Comparison & logic** — `< > <= >=` are exact; `==`/`!=` use a 1e-6 tolerance; `&&` `||` `!` judge truthiness as `!=0`. `< > <= >=` 精确；`==`/`!=` 1e-6 容差；`&&` `||` `!` 以 `!=0` 判真。

**vec3 与向量函数 / vec3 & vector functions**：
```
v = vec3(3, 4, 0)
@output length(v)     -- 5
@output yaw(v)        -- 角度制,与 DIRECTION 节点一致 / degrees, mirrors DIRECTION
@output v             -- vec3 自动展开为 v.x/v.y/v.z 三个输出引脚 / expands into 3 scalar pins
```
Vector functions: `vec3 length normalize dot cross dist yaw pitch`; component access `v.x/y/z`. 向量函数：`vec3 length normalize dot cross dist yaw pitch`；分量访问 `v.x/y/z`。

**函数表 / Functions**（角度均按度 / trig in degrees）：
**15 个标量函数 / 15 scalar functions** — `sin` `cos` `tan` `asin` `acos` `atan2` `sinh` `cosh` `sqrt` `ln` `log` `exp` `sec` `csc` `cot`
**7 个向量函数 / 7 vector functions** — `vec3` `length` `normalize` `dot` `cross` `dist` `yaw` `pitch`

**中文输入即转 / CJK input converts live** — `（）→()`、`×→*`、`≥→>=`，full-width letters/digits/spaces convert to half-width as you type. `（）→()`、`×→*`、`≥→>=`、全角字母/数字/空格即输即转半角。

**预算池 / Budget pool** — loop-heavy scripts spread across ticks: a thin progress bar below the node shows solve progress; outputs freeze during the spread and update only on completion (emit-on-done); the `warm` edit-panel toggle controls whether an input change keeps iterating or strictly freezes. 循环重负载脚本跨 tick 分摊：节点下方进度条显示解算进度，spread 期间输出冻结、完成才更新（emit-on-done）；`warm` 编辑区开关控制输入变更时继续迭代还是严格冻结。典型应用见下方火控弹道解算示例。

### 🎯 火控弹道解算示例 / Fire-Control Ballistic Solver Example

Segment-collision aim solver aligned with the CreateBigCannons 5.11.x ballistic model (semi-implicit Euler dt=1/20, linear drag, per-tick segment hit test matching the in-game raycast), validated against the CBC tick-model golden reference — landing error ≤ 0.24 blocks across five scenarios.
弹道反解火控，对齐 CreateBigCannons 5.11.x 弹道模型（半隐式欧拉 dt=1/20、线性阻力、逐 tick 线段碰撞判定，与游戏内 raycast 同语义），对照 CBC tick 模型金标准五组场景对拍通过（落点误差 ≤ 0.24 格）。
Full paste-ready script: [`docs/examples/ballistic_solver.formula`](https://github.com/y15173334444/create-schematic-compute/blob/main/docs/examples/ballistic_solver.formula) — ~2.5k–9k interpreter steps per solve (~65–250× leaner than the v1 600 000-step Newton solver), spread across ticks by the budget pool with a progress bar. Parameters baked in for a size-7 barrel · 8 charges · HE/AP shell (v0=160 b/s, g=20 b/s², fd=0.2); the script header table shows how to re-derive them for other charges or shell types.
完整可粘贴脚本：[`docs/examples/ballistic_solver.formula`](https://github.com/y15173334444/create-schematic-compute/blob/main/docs/examples/ballistic_solver.formula)（每次解算约 2.5k–9k 步，较 v1 的 60 万步牛顿法精简 65–250 倍，由预算池跨 tick 分摊、带进度条）。参数已内化：7 系炮管 · 8 装药 · HE/AP 弹（v0=160、g=20、fd=0.2），脚本头部表格给出换装药/弹种的换算方法。

```
-- 输入:mx,my,mz 炮口 / tx,ty,tz 目标(参数已内化,见脚本头部参数表)
-- inputs: mx,my,mz muzzle / tx,ty,tz target (ballistic params baked in, see the header table)
-- 输出:ay 射向角[0,360) / ap 射角 / hit 可达 / vx0,vy0,vz0 初速向量
-- outputs: ay aim yaw [0,360) / ap aim pitch / hit reachable / vx0,vy0,vz0 velocity vector
ay = atan2(tx - mx, 0 - (tz - mz))
if (ay < 0) ay = ay + 360
cy = cos(ay)
sy = sin(ay)
-- 俯仰粗扫描(46 点 × 4°,记录低伸首谷+全局最优谷)+ 线段碰撞弹道模拟(半隐式欧拉 dt=1/20,距离持续增大 20 步提前终止)
-- pitch coarse scan (46 pts × 4°, flat-first + best valleys) + segment-collision simulation (semi-implicit Euler dt=1/20, early exit after 20 steps of increasing distance)
p = -89.899
bestwd = 1000000
repeat 46 {
  vx = v0 * cos(p) * sy
  vy = v0 * sin(p)
  vz = v0 * cos(p) * (0 - cy)
  -- ... 400 步线段碰撞模拟(完整脚本见上方链接) ... / 400-step segment simulation (full script linked above)
  p = p + 4
}
-- 细扫(0.5° × 17 点)+ 割线精化(≤10 轮),先低伸解、失败回退高抛解
-- fine scan (0.5° × 17 pts) + secant refinement (≤10 rounds), flat-first with high-arc fallback
@output ay
@output ap
@output hit
```
→ **6 inputs + 6 outputs / 6输入 + 6输出**

### 🎨 Syntax Highlighting / 语法高亮
Real-time colour-coded editing with 9 token categories.
9 种词法分类的实时彩色标注。

| Token Type / 词法类型 | Colour / 颜色 | Examples / 示例 |
|----------------------|-------------|-----------------|
| Functions / 函数 | 🟡 Yellow / 黄色 | `sin`, `cos`, `sqrt`, `exp` |
| Constants / 常量 | 🩷 Pink / 粉色 | `(PI)`, `(E)` — 仅分组括号内视为字面量 |
| Identifiers / 标识符 | 🩵 Light Cyan / 浅青 | `x`, `speed`, `myVar` |
| Numbers / 数字 | 🟠 Orange / 橙色 | `3.14`, `42`, `0.5` |
| Operators / 运算符 | ⬜ Grey / 灰色 | `+`, `-`, `*`, `/`, `^`, `%` |
| Parens / 括号 | ⬜ Grey / 灰色 | `(`, `)` |
| Comments / 注释 | 🟢 Green / 绿色 | `-- this is a comment` |
| @output / 输出 | 🟣 Purple / 紫色 | `@output` |
| Assignment / 赋值 | 🟣 Purple / 紫色 | `=` |
| Unknown / 未知 | 🔴 Red / 红色 | Invalid characters / 非法字符 |

### 🔍 Autocomplete / 自动补全
Type to trigger suggestions near the caret, rendered above all pins.
输入即触发，候选框显示在光标下方、所有引脚上方。

| Trigger / 触发方式 | Behaviour / 行为 |
|-------------------|-----------------|
| Type identifier char / 输入标识符字符 | Filtered dropdown: functions, constants, current variables / 过滤候选：函数、常量、当前变量 |
| Type `@` / 输入 `@` | Immediately suggests `@output` / 立即建议 `@output` |
| `Tab` / `Enter` | Accept selected candidate / 接受选中候选项 |
| `↑` `↓` | Navigate candidates / 导航候选项 |
| `Esc` / any other key | Close popup / 关闭候选框 |
| Click candidate / 点击候选项 | Accept and insert / 接受并插入 |
| Zoom-aware / 缩放感知 | Popup scales with graph zoom level / 候选框随图缩放 |

### ✅ Real-Time Validation / 实时校验
Issues shown as red ⚠ badge on the node title bar. Hover the badge to see details.
错误以红色 ⚠ 徽章显示在节点标题栏，悬停查看详情。

| Check / 校验项 | Type / 类型 |
|---------------|-----------|
| Bracket matching / 括号匹配 | Error / 错误 |
| Unknown function / 未知函数 | Error / 错误 |
| Function arity / 函数参数数量不符 | Error / 错误 |
| Invalid assignment / 无效赋值 | Error / 错误 |
| Duplicate output names / 重复输出名 | Warning / 警告 |
| @output invalid start / @output 起始非法 | Warning / 警告（表达式输出合法，如 `@output length(v)`） |
| Red border on MLE / 输入框红色边框 | Visual feedback / 视觉反馈 |

### 📐 Named Constants / 命名常量
`(PI)` and `(E)` in grouping parentheses are literal constants (π ≈ 3.14159, e ≈ 2.71828).
Bare `PI` / `E` or `PI` / `E` inside function calls like `sin(PI)` are treated as variable references (create input pins).
`(PI)` 和 `(E)` 在分组括号内视为字面常量。裸 `PI`/`E` 或函数调用内的 `sin(PI)` 视为变量（创建输入引脚）。

```
-- (PI) = literal π, not a variable / 字面量π，不是变量
-- sin(PI) = PI is a variable input / PI 是变量输入
result = (PI) + sin(PI)
@output result
```
→ 1 input pin (PI) + 1 output / 1 输入引脚 + 1 输出

---

<a id="bus-system--bus-总线系统"></a>
## 🚌 BUS System / BUS 总线系统

Use a [private channel](docs/node-guide.md#28-私有信号输入--private-signal-input) for one signal or a [bus](docs/node-guide.md#30-总线输入bus_in--bus-input) for several. Match the channel name in the same dimension. Pin types, band lists, numbers and vectors stay in that dimension.<br>
用[私有频道](docs/node-guide.md#28-私有信号输入--private-signal-input)传一路信号，或用[总线](docs/node-guide.md#30-总线输入bus_in--bus-input)同时传多路。在同一维度内给收发两端填入相同的频道名。引脚类型、频段表、数值和向量只在本维度同步。

| Feature / 功能 | Description / 说明 |
|----------------|-------------------|
| 🚌 BUS_OUT / 总线输出 | Add up to 64 bands. Wire the left pin of each row to set its type. / 最多添加 64 个频段。给每行左侧引脚接线，确定该行的类型。 |
| 🚌 BUS_IN / 总线输入 | Read the sender’s band list and wire each row on the right. / 频段表由发送端定义，从每行右侧引脚拉线。 |
| 🔢 Ref Counting / 引用计数 | Auto-cleanup when no BUS_OUT references / 无引用时自动清理 |
| ⚠️ Channel names / 频道名 | The first Bus Output to register a name in a dimension owns that bus. Use another name for the next Bus Output. / 同一维度内，先注册频道名的总线输出持有这条总线。请为其他总线输出另取频道名。 |
| 🎵 Audio / 音频 | Audio names span dimensions. A conflict mutes the affected private channel or bus band. Give each source a unique private channel or a unique combination of bus and band names. / 音频名称跨维度共享，冲突时对应的私有频道或总线频段会静音。请为每个音源单独取私有频道名，或让总线频道名和频段名的组合各不相同。 |

---

<a id="node-reference--节点参考"></a>
## 🧩 Node Reference / 节点参考

The [node guide](docs/node-guide.md) covers [all 111 built-in types](docs/code-architecture.md#nodetype-enum), including the [10 vector nodes](docs/node-guide.md#102-向量常数--vec3-constant).<br>
[节点指南](docs/node-guide.md)已覆盖[全部 111 种内置节点](docs/code-architecture.md#nodetype-enum)，含[第 102–111 项向量节点](docs/node-guide.md#102-向量常数--vec3-constant)。

<details>
<summary><b>📦 Values / 数值</b></summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Constant / 常量 | Outputs constant value / 输出常量值 |
| Redstone Input / 红石输入 | Reads from Redstone Link / 从红石链接网络读取 |
| Private Signal Input / 私有信号输入 | Reads a number, vector or audio signal from a named channel / 从命名频道读取数值、向量或音频信号 |
| Bus Input / 总线输入 | One output per band, with types set by Bus Output / 每个频段一路输出，类型由总线输出端的接线决定 |

</details>

<details>
<summary><b>📊 Kinetic Readings / 动力读数</b> (Kinetic Gauge + Programmable Transmission / 动力传感器·可编程变速器)</summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Stress Status / 应力状态 | Divide used stress (SU) by capacity to get the ratio. The unused fraction and remaining SU never drop below 0. All four pins read 0 without a network or at zero capacity. / 已用应力（SU）除以容量得到占比。未用比例和剩余应力（SU）最低为 0。无网络或容量为 0 时四路都输出 0。 |
| Speed (RPM) / 转速 | Reads actual speed, including the sign. Reverse rotation gives a negative value. No power or overload gives 0. On a transmission, this reads the input network. / 读取实际转速。反转时为负，无动力或过载时为 0。在可编程变速器上读取输入侧网络的转速。 |

[Try both readings with a Signal Probe](docs/node-tutorial-design.md#应力状态与转速) in the main graph or an encapsulation subgraph. Existing nodes in CNC Gearbox graphs still report readings, but you cannot add these nodes or open their lessons there. / 可在主图或封装子图中[把两种读数接到信号探针上练习](docs/node-tutorial-design.md#应力状态与转速)。数控齿轮箱旧图中的节点仍可读数，但不能新建这两种节点或打开对应课程。

</details>

<details>
<summary><b>⚙️ Transmission & Gearbox / 变速器·齿轮箱</b> (Programmable Transmission + CNC Gearbox / 可编程变速器·数控齿轮箱)</summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Target Speed / 目标转速 | Reverse negates the input. The output pin keeps the signed decimal RPM. [See how the transmission rounds and limits its target](docs/node-tutorial-design.md#目标转速). / 反转时输入取相反数，右侧引脚保留符号和小数。[在教程中对照变速器取整、限幅后的目标](docs/node-tutorial-design.md#目标转速)。 |
| Move / 移动 | A rising edge records the distance in meters. [Compare two pulses with a steady input](docs/node-tutorial-design.md#数控齿轮箱). / 上升沿记录米数。[在数控齿轮箱课对照两次脉冲和持续高电平](docs/node-tutorial-design.md#数控齿轮箱)。 |
| Rotate / 转动 | A rising edge records the angle in degrees. Reverse negates the recorded value. / 上升沿记录角度，选择反转会对记录值取相反数。 |
| Wait / 等待 | A rising edge queues a timed wait. The clutch stays engaged and the timer advances even at 0 RPM. / 上升沿将等待指令入队。等待期间保持接合，转速为 0 也照常计时。 |
| Clutch / 离合 | An Engaged value above 0.5 requests engagement even when idle. / 「接合」大于 0.5 时，空闲也保持接合。 |
| Encoder / 编码器 | Reads angle, linear position and signed output RPM. Holding reset above 0.5 clears both positions every tick and leaves speed unchanged. / 读取角度、线性位置和输出轴带符号转速。「复位」持续大于 0.5 时每刻清零两种位置，转速不变。 |

</details>

<details>
<summary><b>🔢 Basic Math / 基础运算</b></summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Add / 加法 | A + B |
| Subtract / 减法 | A - B |
| Multiply / 乘法 | A × B |
| Divide / 除法 | A ÷ B (0 if B=0) |
| Modulo / 模运算 | A % B (0 if B = 0 / B 为 0 时输出 0) |
| Power / 次幂 | \|A\| ^ B |
| Root / 次方根 | B-th root of A (0 if A < 0 or B = 0) / A 的 B 次方根（A < 0 或 B = 0 时输出 0） |
| Absolute Value / 绝对值 | \|input\| |
| Ceil / 向上取整 | Round up |
| Floor / 向下取整 | Round down |

</details>

<details>
<summary><b>📐 Advanced Math / 高级运算</b></summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Formula / 公式 | Multi-line script editor / 多行脚本编辑器 |
| Round / 保留N位小数 | Round to N decimals, taking the greater value on exact ties / 保留 N 位小数，恰好居中时取较大的值 |
| Comparison Router / 比较路由 | \|A-B\| smart routing / 智能信号分流 |
| Pose Convert / 姿态换算 | Pitch/Yaw/Roll coordinate conversion / 姿态角转换 |
| Split / 分割 | Positive/negative signal split / 正负信号分离 |
| Angle Compare (A-B) / 角度比对 | Fold A − B into [−180°, 180°] or [0°, 360°) / 将 A − B 折入 [−180°, 180°] 或 [0°, 360°) |
| Direction / 向量转角度 | Six coordinate inputs for A and B, with yaw, pitch and distance outputs / A、B 两点共六个坐标输入，输出偏航、俯仰与距离 |

**Degree inputs / 角度输入（度）**　Sine · Cosine · Tangent · Secant · Cosecant · Cotangent

**Degree outputs / 角度输出（度）**　Arc Sine · Arc Cosine · Arc Tangent 2 (Y, X)

**Scalar functions / 标量函数**　Hyperbolic Sine · Hyperbolic Cosine · Square Root · Natural Log · Base-10 Log · Exponential

</details>

<details>
<summary><b>🧠 Logic / 逻辑</b></summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Greater Than / 大于 | A > B |
| Less Than / 小于 | A < B |
| Greater or Equal / 大于等于 | A ≥ B |
| Less or Equal / 小于等于 | A ≤ B |
| Equals / 等于 | \|A − B\| < 0.01 |
| AND Gate / 与门 | Outputs 1 only when both inputs exceed 0.5. [Try wiring both inputs](docs/node-tutorial-design.md#与门) / A、B 都大于 0.5 才输出 1。[接线练习](docs/node-tutorial-design.md#与门) |
| OR Gate / 或门 | A > 0.5 or B > 0.5 |
| Bool / 布尔 | Boolean with invert toggle / 布尔（可反转） |
| [Gate / 闸门](docs/node-guide.md#26-闸门--gate) | Passes val when open and outputs 0 when closed. Open takes priority over Close, then the rising edge of Tog. / 开启时原样传递值，关闭时输出 0。开启优先于关闭，关闭优先于切换的上升沿。 |
| Relay A / 继电器A | Two outputs. The selected input passes through to its matching output. The other reads 0. / 两路输出。选中的输入从对应引脚原样输出，另一路输出 0。 |
| Relay B / 继电器B | One output carries the selected input unchanged. / 单路输出，原样传递选中的输入。 |

[Both relays](docs/node-tutorial-design.md#继电器-a-与继电器-b) select B only when Contact is above 0.5. An unwired Contact reads 0, so it selects A, just like 0.5. Neither relay remembers the previous selection. / [两种继电器](docs/node-tutorial-design.md#继电器-a-与继电器-b)都只在触点值大于 0.5 时选 B，否则选 A。触点留空按 0 算，和接 0.5 一样选 A。两者都不会记住上次的选择。

You can use either relay in the Blueprint Computer, Program Computer, CNC Gearbox, Kinetic Gauge and Amplifier Computer, and inside encapsulations. / 两种继电器都可用于蓝图计算机、编程计算机、数控齿轮箱、动力传感器和功放电脑，也可放进封装。

</details>

<details>
<summary><b>🎛️ Control / 控制</b></summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| PID Controller / PID控制器 | SP/PV PID (scalable output, anti-windup) / SP/PV 双输入 PID（输出可缩放，抗积分饱和） |
| Power PID / 动力PID | PID with base power input / 带基础动力PID |
| Clamp / 限制 | Min/Max clamp / 限幅 |
| Map Range / 映射范围 | Range mapping / 范围映射 |

</details>

<details>
<summary><b>📤 Output / 输出</b></summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Redstone Output / 红石输出 | Write to Redstone Link (0~15) / 写入红石链接 |
| Private Signal Output / 私有信号输出 | Sends one number, vector or audio signal. Use a distinct private channel for each sender. / 发送一路数值、向量或音频。每个发送端使用不同的私有频道名。 |
| Bus Output / 总线输出 | Sends numbers, vectors and audio on separate bands of one channel / 用同一频道的不同频段传数值、向量和音频 |
| Speed Control / 转速控制 | Speed Controller RPM (-256~256) / 转速控制 |

</details>

<details>
<summary><b>⏱️ Sequential / 时序</b></summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Delay / 延时 | Pass values through N ticks later once the queue fills / 队列填满后将输入原样延后 N 拍 |
| Latch / 锁存器 | S sets, R resets, S takes priority. Click to change the current state. / S 置位，R 复位，S 优先。可手动切换当前状态。 |
| T Flip-Flop / T触发器 | Toggle on each rising edge after the first sample / 首拍记录电平，此后每次上升沿翻转一次 |
| Pulse Extender / 脉冲延长 | Extend input pulse N ticks / 脉冲延长N tick |
| Loop / 循环 | Fire pulse every interval, repeat count times / 循环脉冲 |
| Safety Timer / 保险 | Two-tick pulse with cooldown starting on the second tick. A held high repeats every `cooldown + 1` ticks. / 输出两拍脉冲，第二拍开始冷却。持续高电平每隔 `cooldown + 1` 拍触发一次。 |
| Accumulator / 累计器 | Rising-edge step counter / 累计器 |
| Continuous Integrator / 连续积分器 | Continuous integration, configurable limit / 连续积分器 |

</details>

<details>
<summary><b>🎮 Input / 输入</b> (Control Seat + Attitude Sensor / 控制座椅+姿态传感器)</summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Keyboard Key / 键盘按键 | 58 bindable keys / 58键绑定 |
| Mouse Joystick / 鼠标摇杆 | Dual mode: incremental (mouse delta) / absolute (stick with memory). Toggle in edit panel. / 双模式：增量/绝对值，编辑区切换 |
| View Angle / 视角差 | View angle delta / 视角差 |
| Mouse Button / 鼠标按键 | Left/Right mouse buttons / 鼠标按键 |
| Gamepad Joystick / 手柄摇杆 | Dual stick LX/LY/RX/RY / 双摇杆 |
| Gamepad Button / 手柄按键 | 15 buttons / 15按键 |
| Gamepad Trigger / 手柄扳机 | Analog triggers LT/RT (0~1) / 模拟扳机 |
| World View / 世界视角 | Player absolute world view direction / 玩家绝对视角 |
| Attitude / 姿态 | Block world-space pitch and roll (facing × sub-level rotation) / 方块自身世界姿态俯仰与横滚（朝向 × 子世界旋转） |
| Forward / 前方朝向 | World-space forward yaw/pitch / 结构朝向 |
| Acceleration / 加速度 | Block-local X/Y/Z acceleration (structure motion in block axes) / 方块本地加速度（结构运动按方块朝向分解） |
| Velocity / 速度 | Block-local velocity ×2 m/s (structure motion in block axes) / 方块本地速度（结构运动按方块朝向分解） |
| World Position / 世界坐标 | World position with offset / 世界坐标（可偏移） |
| Target Output / 目标输出 | Radar target X, Y, Z, ID and distance. [Compare two zero distances](docs/node-tutorial-design.md#目标输出) with a Signal Probe. / 雷达目标的世界坐标 X、Y、Z、ID 和距离。[用信号探针对照两次零距离](docs/node-tutorial-design.md#目标输出)，区分未分到目标和目标到达扫描中心。 |

</details>

<details>
<summary><b>🖼️ Display / 显示</b> (Monitor + Control Seat HUD / 全息显示器+控制座椅抬头显示)</summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Text / 文本 | Text display with color / 文字显示 |
| Data Display / 数值显示 | Float value display / 数值显示 |
| Image / 图像 | 16×16 pixel image, signal-driven position / 像素图片 |
| Image Sequence / 图像序列 | Multi-frame animation, signal-driven frame / 多帧动画 |
| Pitch Ladder / 俯仰梯 | AR HUD pitch ladder (Control Seat), range & interval params / AR HUD 俯仰梯（控制座椅），range/interval 参数 |

</details>

<details>
<summary><b>🎵 Audio / 音频</b> (Amplifier Computer + Speaker / 功放计算机·音响)</summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Music / 曲目 | On an Amplifier Computer, double-click Music to edit an NBS track. [Try the silent lesson](docs/node-tutorial-design.md#曲目) to see when “done” pulses. / 在功放电脑上双击「曲目」可编辑 NBS 曲目。在[静音练习](docs/node-tutorial-design.md#曲目)中观察「完成」何时发出脉冲。 |
| Amplifier / 功放 | Shape each note with the dynamics curve, then apply gain (0–4). [Try the silent lesson](docs/node-tutorial-design.md#功放) on an Amplifier Computer or Speaker. / 先用力度曲线调整每个音符的力度，再应用增益（0–4）。可在功放电脑或音响上[静音练习](docs/node-tutorial-design.md#功放)。 |
| Wave Shaper / 波形整形 | Shape each audio sample while keeping its sign. [Try the silent lesson](docs/node-tutorial-design.md#波形整形) to see how one control point affects both positive and negative samples. / 逐个调整音频采样的幅度，保留正负号。在[静音练习](docs/node-tutorial-design.md#波形整形)中拖动一个控制点，看看正负采样值如何变化。 |
| Channel Split / 声道拆分 | [Try the silent lesson](docs/node-tutorial-design.md#声道拆分) to compare a centered note in stereo and 5.1, then wire the center channel to Wave Shaper. / 在[静音练习](docs/node-tutorial-design.md#声道拆分)中对比同一音符在立体声和 5.1 中的分配，再把「中置」接到「波形整形」。 |
| Speaker Play / 播放 | Connect audio to Speaker Play’s single input. Select channels upstream with Channel Split. [Silent lesson](docs/node-tutorial-design.md#播放) / 「播放」把收到的音符交给音响。选声道请在上游用「声道拆分」。[静音练习](docs/node-tutorial-design.md#播放) |

</details>

<details>
<summary><b>📦 Structure / 结构</b></summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Encapsulation / 封装 | Nest sub-graphs inside a node / 嵌套子图 |
| ENCAP_INPUT / 封装输入 | External input pin / 外部输入引脚 |
| ENCAP_OUTPUT / 封装输出 | External output pin / 外部输出引脚 |

</details>

<details>
<summary><b>🔧 Debug / 调试</b> (All blocks / 全部方块)</summary>

| Node / 节点 | Description / 说明 |
|-------------|-------------------|
| Comment / 注释 | A multiline note with no pins. It leaves graph results unchanged. Resize it from 80 to 8,000 wide and 40 to 6,000 high. / 多行注释框，没有引脚，不影响求值。宽度可调至 80–8,000，高度可调至 40–6,000。 |
| Signal Generator / 信号发生器 | Sends a test signal from a manual curve or a formula. The chart shows the curve before the amplitude multiplier. / 由手动曲线或公式生成测试信号。图表显示乘以幅值之前的曲线。 |
| Signal Probe / 信号探针 | Shows the latest input and a local history. The editor provides no output pin for wiring. / 显示输入读数和本机采样历史。编辑器不提供可接线的输出引脚。 |

[Practice editing a comment](docs/node-tutorial-design.md#注释). Double-click the body and write at least two lines of your own, pressing Enter between them. Double-click again, then drag the bottom-right corner to cover the dashed outline. / [练习编辑注释](docs/node-tutorial-design.md#注释)。双击正文，按回车换行，写至少两行自己的说明。再次双击收起编辑框，再拖动右下角盖住虚线框。

In the regular editor, select nodes and press `C` to draw a comment box around them. Drag the header to move the box and its contents together. Click the top-left corner to change the background, border and text colors. / 在普通编辑器里，选中节点后按 `C` 加上注释框。拖动顶栏可带着框内节点一起移动。点击左上角可调整背景、边框和文字颜色。

**Signal Generator modes / 信号发生器模式**

| Mode / 模式 | Description / 说明 |
|-------------|-------------------|
| 🎯 Manual / 手动曲线 | Double-click empty chart space to add a point. Drag to move it or right-click to remove it. Keep at least two points. The output is the interpolated value multiplied by Amp. / 双击图表空白处添加控制点，拖动可移动，右键点击可删除。至少保留两点。输出值等于线性插值结果乘以幅值。 |
| 📐 f(x) / 自定义公式 | Enter a formula in `x` from 0 to 1. Trigonometric functions use degrees. Amplitude is fixed at 1. / 输入关于 `x` 的公式，`x` 在 0 到 1 之间。三角函数用度，幅值固定为 1。 |
| 🔄 Frequency / 频率发生 | Each tick advances `x` before sampling. At 1 the cycle wraps to 0. Manual mode lets you edit Speed, initially 0.05. Formulas always advance by 0.05. / 每刻先推进 `x` 再采样，达到 1 时回到 0。手动曲线的速度默认 0.05，可调整。公式模式每刻固定推进 0.05。 |
| 🎯 Input / 指定模式 | Drag the blue marker on the chart to set `x`. / 拖动图上的蓝色标记线指定 `x`。 |

**Signal Probe controls / 信号探针操作**

- The probe stores up to 100 samples locally. Window shows the latest 50 by default and can display 2 to 100. / 本机最多保留 100 个样本。「窗口」默认显示最近 50 个，可调至 2 到 100 个。
- AutoScale uses the 1st and 99th percentiles of the visible samples. Turn it off for a fixed vertical range of −10 to 10. / 自动缩放参考窗口内样本的第 1 和第 99 百分位数。关闭后纵轴固定为 −10 到 10。
- Double-click the probe to freeze the local reading and chart. Double-click again to resume sampling. The graph keeps running. / 双击探针冻结本机读数和波形，再次双击恢复采样。图仍照常运行。
- When the graph stops, the probe retains the last reading or shows “No samples” if none is available. / 图停止时，探针保留上次读数。没有读数时显示「暂无采样」。

[Practice with five samples of a triangle wave](docs/node-tutorial-design.md#信号发生器与信号探针). The lessons let you change the numbers and wire the nodes. Return to the regular editor to edit the curve or freeze the probe. Graph file exports keep selected comments but omit generators, probes and their wires at the current level. / [用三角波的五个样本练习](docs/node-tutorial-design.md#信号发生器与信号探针)。课堂里可以改数字、接线。编辑曲线或冻结探针时，请回到普通编辑器。导出图文件时会保留选中的注释，略去当前层的信号发生器、信号探针及其连线。

</details>

<details>
<summary><b>📐 Vectors / 向量</b> (Blueprint Computer, Program Computer, CNC Gearbox / 蓝图计算机、编程计算机、数控齿轮箱)</summary>

A single vector wire carries X, Y and Z together. Use [Vec3 Join and Vec3 Split](docs/node-guide.md#103-向量合成--vec3-join) to switch between a vector and three numbers.<br>
一根向量线同时传递 X、Y、Z。用[向量合成和向量拆分](docs/node-guide.md#103-向量合成--vec3-join)在一个向量和三路数值之间转换。

| Node / 节点 | Description / 说明 |
|---|---|
| Vec3 Constant / 向量常数 | Enter three components. A wire overrides only its own field. / 手填三个分量，接线只覆盖对应分量。 |
| Vec3 Join / 向量合成 | Combine three numbers in X, Y, Z order. / 按 X、Y、Z 顺序合成一个向量。 |
| Vec3 Split / 向量拆分 | Read X, Y and Z separately. / 分别读取 X、Y、Z。 |
| Vec3 Add / 向量加 | Add an offset to a position. / 给位置加上位移。 |
| Vec3 Sub / 向量减 | Subtract B from A to get the displacement from B to A. / 用 A 减 B，求从 B 到 A 的位移。 |
| Vec3 Scale / 向量缩放 | Multiply each component by k. A negative k reverses direction. / 每个分量都乘以 k，负数使方向反转。 |
| Vec3 Dot / 点积 | Get one number. Perpendicular vectors give 0. / 输出一个数，垂直的两个向量点积为 0。 |
| Vec3 Cross / 叉积 | Compute A × B. Swapping the inputs reverses a nonzero result. / 求 A × B，交换两端会让非零结果反向。 |
| Vec3 Length / 向量长度 | Measure the straight-line distance of a displacement. / 求位移对应的直线距离。 |
| Vec3 Normalize / 向量归一化 | Keep the direction and set the length to 1. Zero stays zero. / 保持方向，把长度变成 1。零向量仍为零向量。 |

[Practice with all ten nodes](docs/node-tutorial-design.md#向量节点). Try X × Y and Y × X to see how the direction changes. / [练习十种向量节点](docs/node-tutorial-design.md#向量节点)。试试 X × Y 和 Y × X，观察结果的方向变化。

</details>

---

<a id="controls--操作指南"></a>
## 🎮 Controls / 操作指南

| Action / 操作 | Input / 按键 |
|---------------|-------------|
| Add node menu / 添加节点 | Right-click empty / 右键空白 |
| [Node tutorials / 节点教程](docs/node-tutorial-design.md) | In the standard editor, hover over a node on the canvas or in the pinned library and hold `W`. Choose from 111 built-in lessons ([Node Guide entries 1–111](docs/node-guide.md#1-常量--constant)) or lessons supplied by addons. Click the dialogue or press Space to advance. Try overriding a Constant or tuning a Redstone Link with a sample hotbar. Control Seat and Sensor lessons use simulated inputs. Wire a Signal Probe to compare five ticks without a gamepad or a moving structure. In Monitor lessons, a preview shows how labels, colors, image frames and HUD settings change. Start [Encapsulation](docs/node-tutorial-design.md#封装与输入输出) in the main graph. Open a subgraph for the Input and Output lessons. Press Enter to confirm a number. In Formula, Enter starts a new line and Ctrl/⌘ + Enter checks the script. Press Esc to return. / 在普通编辑器的画布或常驻节点库中悬停节点，长按 `W` 开始。支持 111 门内置课程（[节点指南第 1–111 项](docs/node-guide.md#1-常量--constant)）和附属提供的课程。点击对白或按空格推进。可以练习接线覆盖常量，或用示例快捷栏给红石输入和输出配频。控制座椅和传感器输入课使用模拟样本。接上信号探针就能对照五拍读数，无需手柄或运动结构。显示器课下方的小屏可预览文字、颜色、图像帧和 HUD 刻度。在主图学习[封装](docs/node-tutorial-design.md#封装与输入输出)，进入子图后可学习封装输入和封装输出。手调数字后按回车确认。手写公式时，回车换行，Ctrl/⌘ + 回车检查脚本。按 Esc 返回。 |
| **Two-column layout / 双列布局** | Click the state-label button on the menu title row (`1 Col`/`2 Col`), gold = two columns on / 点击菜单标题行右侧状态文字按钮（`单列`/`双列`），金色=双列开启 |
| Edit params / 编辑参数 | Left-click → ▶ / 左键→▶ |
| Connect / 连接 | Drag output pin → input pin / 拖拽输出→输入 |
| Delete node / 删除节点 | Hover + `X` / 悬停+`X` |
| Delete connection / 删除连线 | `TAB` + Left-click / `TAB`+左键点击 |
| Delete selected / 删除选中 | `Delete` |
| Box select / 框选 | `TAB` + drag / `TAB`+拖拽 |
| Duplicate / 复制 | `Ctrl + D` |
| Undo / 撤回 | `Ctrl + Z` |
| Redo / 重做 | `Ctrl + Y` |
| Wrap in Comment / 注释包裹 | Select nodes + `C` / 选中节点+`C` |
| Edit Comment text / 编辑注释文本 | Double-click the body to start or finish editing. Press Enter for a new line. / 双击正文开始或结束编辑，按回车换行。 |
| Resize Comment / 调整注释大小 | Drag bottom-right corner / 拖动右下角 |
| Scroll Comment / 滚动注释 | `Ctrl` + Scroll / `Ctrl`+滚轮 |
| Zoom / 缩放 | Scroll wheel / 滚轮 |
| Pan / 平移 | Left-drag blank canvas (drag on a node = move it) / 左键拖拽空白处（节点上拖拽=移动节点） |
| Open editor (most blocks) / 打开编辑器 | Right-click / 右键 |
| **Speaker — Playback settings (gain/radius/mute) / 播放设置（音量/半径/静音）** | Second-row button in the speaker editor / 音响编辑器第二行按钮 |
| **Control Seat — Sit / 乘坐** | Right-click (empty hand) / 右键（空手） |
| **Control Seat/Radar — Editor / 编辑器** | `Shift` + Right-click / `Shift`+右键 |
| **Control Seat — Dismount / 下马** | `~` |
| **Control Seat — Switch mode / 切换模式** | `TAB` |
| **Control Seat — Release mouse / 释放鼠标** | `ESC` |
| **Signal Gen — Add control point / 添加控制点** | Double-click empty space on the manual curve chart / 双击手动曲线图的空白处 |
| **Signal Gen — Delete control point / 删除控制点** | Right-click a point when more than two remain / 多于两个点时，右键点击要删除的点 |
| **Signal Gen — Drag control point / 拖拽控制点** | Left-drag within the chart and between neighboring points / 在图表内左键拖动，横向受相邻点限制 |
| **Signal Gen — Drag X marker / 拖拽X标记** | Left-drag sky-blue line (input mode) / 左键拖拽天蓝色线 |
| **Signal Gen — Switch mode / 切换模式** | Click toggle button (confirm with second click) / 点击切换按钮（二次点击确认） |
| **Probe — Freeze/Unfreeze / 冻结解冻** | Double-click probe node / 双击探针节点 |
| **Bookmark — Open panel / 打开书签面板** | Click ★ bottom-right / 点击右下角★ |
| **Bookmark — Add / 添加书签** | `[+]` in panel or `Ctrl+M` / 面板内`[+]`或`Ctrl+M` |
| **Bookmark — Rename / 重命名** | Click ✎ on bookmark row / 点击书签行✎ |
| **Bookmark — Delete / 删除** | Click × on bookmark row / 点击书签行× |
| **Bookmark — Jump / 跳转** | Click → or name / 点击→或名称 |
| **Bookmark — Reorder / 拖拽排序** | Drag name area to new position / 拖拽名称区域到新位置 |
| **Bookmark — Reset view / 重置视角** | `[↺]` in panel or `Home` key / 面板`[↺]`或`Home`键 |

> Configure shortcuts in editor settings → **Keys**. Binding an editor action to plain `W` takes priority over tutorials. / 在编辑器设置的「键位」页调整快捷键。若给图编辑操作绑定单独的 `W`，该操作优先于教程。

---

<a id="sable-physics-integration--sable-物理集成"></a>
## 🔄 Sable Physics Integration / Sable 物理集成

Deep integration with Sable physics engine for rotating structures. / 与Sable物理引擎深度集成，支持旋转结构。

| Block / 方块 | Feature / 功能 |
|-------------|---------------|
| Control Seat / 控制座椅 | Entity yaw tracks sub-level rotation / 实体yaw追踪子世界 |
| Attitude Sensor / 姿态传感器 | Read `logicalPose()` quaternion / 读取姿态四元数 |

> **Thread safe / 线程安全**: Shared fields `volatile`. **Without Sable / 无Sable**: Control Seat fully functional, Sensor outputs 0 / 控制座椅完全可用，传感器输出0

---

<a id="schematic-support--蓝图兼容"></a>
## 💾 Schematic Support / 蓝图兼容

All 12 blocks support **Create's Schematicannon** — graphs and state fully preserved. / 全部十二种方块支持**蓝图大炮**，图与状态完整保留。

Uses Create's `IMergeableBE` + `SafeNbtWriter` / 采用 Create 官方接口

---

<a id="recipes--合成配方"></a>
## 📦 Recipes / 合成配方

| Block / 方块 | Materials / 材料 |
|-------------|-----------------|
| 🖥️ Monitor / 全息显示器 | Redstone Link×2 + Precision Mechanism + Glass Pane×2 + Brass Casing + Glowstone Dust×2 |
| 🖥️ Blueprint / 蓝图计算机 | Redstone Link×2 + Precision Mechanism + Glass Pane×2 + Repeater + Comparator + Brass Casing×2 |
| ⚡ Speed Proxy / 转速代理 | Brass Ingot×4 + Cogwheel + Glass Pane×2 + Comparator + Andesite Casing |
| 🔌 Program / 编程计算机 | Andesite Casing×4 + Repeater + Glass Pane×2 + Comparator + Andesite Alloy |
| 🪑 Control Seat / 控制座椅 | Heavy Weighted Pressure Plate + Iron Ingot×2 + Brass Casing + Redstone + Redstone Link×4 |
| 📐 Attitude Sensor / 姿态传感器 | Iron Ingot×6 + Repeater + Comparator + Brass Casing×2 |
| 📡 Radar / 雷达 | Monitor×2 + Iron Ingot×4 + Brass Casing + Redstone Block×2 |
| 📱 Portable Terminal / 便携终端 | Redstone Link×4 + Blueprint Computer + Glass Pane×4 |
| 🎛️ Kinetic Gauge / 动力传感器 | Iron Ingot×4 + Shaft×4 + Brass Casing |

---

<a id="block-properties--方块属性"></a>
## ⚙️ Block Properties / 方块属性

| Property / 属性 | Value / 值 |
|-----------------|-----------|
| Hardness / 硬度 | 1.0 (hand breakable / 空手可破坏) |
| Hand break / 空手破坏 | Drops without NBT / 掉落无NBT |
| Wrench right-click / 扳手右键 | Rotate FACING / 旋转方向 |
| Wrench Shift+right-click / 扳手Shift+右键 | Pick up with full NBT / 收回保留NBT |
| 🎛️ Kinetic Gauge wrench / 动力传感器扳手 | Shaft end: roll through the 4 same-shaft poses (shaft fixed); top/bottom: tilt-preserving yaw; others: Create's default / 轴端面：同轴四态滚转（轴不动）；点上/下：保倾偏航；其余面：官方默认 |

---

<a id="technical-highlights--技术亮点"></a>
## 🔧 Technical Highlights / 技术亮点

| Feature / 特性 | Description / 说明 |
|----------------|-------------------|
| 👥 Multiplayer Collaboration / 多人协作 | Real-time editing, cursor tracking, node lock / 实时编辑、光标追踪、节点锁 |
| [Addon tutorial API / 附属教程 API](docs/addon-node-kit-plan.md#14-附属节点教程) | Call `CustomNodeTutorials.register` at client setup to teach your own nodes. See Cyclic Pitch and Physics Bearing in the matching [CSC Aviation](https://github.com/y15173334444/csc-aviation) sources. Both use `NodeTutorial.Panel` for guided controls practice before wiring. / 在客户端初始化时调用 `CustomNodeTutorials.register` 为自有节点编写教程。可参考[航空附属](https://github.com/y15173334444/csc-aviation)配套源码中的「周期变距」和「物理轴承」。两课通过新版 CSC 的 `NodeTutorial.Panel` 先教编辑区手调，再教接线。 |
| ⚡ Server-Authoritative Eval / 服务端权威评估 | Client receives `EvalSnapshot` — no local evaluator / 客户端接收快照，无本地评估器 |
| ⚡ Topological Sort Eval / 拓扑排序求值 | O(1) input query cache / O(1) 输入查询缓存 |
| 🚀 GC-Friendly / GC友好 | Reused evaluator instances / 重用求值器 |
| 🔄 Signal Bus / 信号总线 | Named channels with typed bands / 按名称匹配频道，每个频段有独立的信号类型 |
| 🧹 PID Anti-Windup / PID抗饱和 | Integral capping / 积分上限钳制 |
| 🛡️ Cycle Detection / 环检测 | Compile-time circular dependency check / 编译时循环引用检测 |
| 🎮 GLFW Raw Input / GLFW原始输入 | Bypass Minecraft keybinding system / 绕过MC键位系统 |
| 🔄 Sable Integration / Sable集成 | `BlockEntitySubLevelActor` sub-level pose reading / 子世界姿态读取 |

---

<a id="changelog--更新日志"></a>
## 📜 Changelog / 更新日志

完整变更日志：**[`CHANGELOG.md`](https://github.com/y15173334444/create-schematic-compute/blob/main/CHANGELOG.md)**（索引）+ [`changelog/`](https://github.com/y15173334444/create-schematic-compute/blob/main/changelog/)（每版本一文件）。
The full changelog: **[`CHANGELOG.md`](https://github.com/y15173334444/create-schematic-compute/blob/main/CHANGELOG.md)** (the index) + [`changelog/`](https://github.com/y15173334444/create-schematic-compute/blob/main/changelog/) (one file per release).

| Version | 标题 / Title |
|---------|--------------|
| [v1.2.6.2](https://github.com/y15173334444/create-schematic-compute/blob/main/changelog/v1.2.6.2.md) | 修复：NBS 编辑器播放间歇延迟 · Sable 结构内音响无声 · 音频拆分节点编辑区未刷新时连线回退 · 功放菜单隐藏音频输出节点 / Fix: NBS editor playback was sometimes delayed · speaker inside a Sable structure went silent · audio-split node wires reverted when the edit panel wasn't re-selected · amplifier menu hides the audio-output nodes |
| [v1.2.6.1](https://github.com/y15173334444/create-schematic-compute/blob/main/changelog/v1.2.6.1.md) | 修复：同名冲突者改名走人误退役频道致 BUS_IN 频段图被清（活候选值守退役）· 删除路径与 BUS_IN 改名的跨 owner 误清 / Fix: renaming a conflicted same-name BUS_OUT away wrongly retired the channel and pruned BUS_IN band graphs (claimant-aware retirement) · cross-owner wipes on the delete path and BUS_IN renames · 总线自愈挂点与收敛守卫实测二轮：自愈排在每 tick 收敛之前（图停止也跑），未定义＝空不可证明、跳过保线 · bus self-heal and convergence guard, second in-game round: self-heal runs before the per-tick convergence (even while the graph is stopped) and an undefined channel is no longer proven-empty (skip pruning, keep the wires) · 角度解绕更名「角度比对」：双角度差比对 + 折返区间两模式 · angle unwrap renamed Angle Compare (A-B): two-angle delta compare with two fold-range modes · 音乐节点播放编辑区：输入激活 × 起播策略两模式 · music node playback edit panel: input activation and start-policy modes · 删除连线命中几何与画线同源（遮挡 / z 序门控） · delete-wire hit geometry shares the drawn curve with occlusion / z-order gating · 功放电脑监听音频节点（盖子频谱单源，默认图最上方，可指定） · amplifier monitor node (single-source lid spectrum, graph-topmost by default, pinnable) · 音响/雷达设置面板点击与滚轮穿透封口 · 键位配置重启不加载（v1.2.6 起） · 设置面板点外自动收回 · 私有信号引脚文本随承载类型切换 · 子编辑器（NBS/像素）占用锁跨屏幕保活 + 入口软锁 · speaker &amp; radar settings panels seal their click &amp; wheel leak · keybinding config fails to load at boot (since v1.2.6) · settings panels collapse on outside click · private pin text follows the carried audio/float type · sub-editor occupancy-lock keep-alive + entry soft-lock check · NBS 顶栏导入/导出并成文件钮（新建/导入/导出下拉） · NBS top bar merges import & export into a file button (new / import / export dropdown) · 层行音频钮随静音态换字形（扬声器±声波） · lane-row audio button swaps glyphs with the mute state (speaker with/without waves) · NBS 顶栏曲名点击行内改名（功放监听按曲名显示） · inline song-name rename on the NBS top bar (the monitor list labels by song name) · 功放/齿轮箱节点菜单按功能面收敛（齿轮箱 70→59 去高级运算并隐藏控制/累计/动力读数，功放 69→34 音频+编排控制面） · amplifier &amp; gearbox node menus curated by functional surface (gearbox 70→59 drops math_advanced and hides control/accumulator/kinetic, amplifier 69→34 audio + orchestration plane) |
| [v1.2.6](https://github.com/y15173334444/create-schematic-compute/blob/main/changelog/v1.2.6.md) | 功放电脑 + 音响 + NBS 钢琴卷帘编辑器（双视图 · 选择/剪贴板 · 拖移搬移 · 逐音符力度/声像/细音高 · 层面板与重排 · 静音 · 配色收编）· 与门节点 · 曲线双节点（AMP 力度曲线 + WSHAPE）· 闸门/T 触发器/锁存器当前态手动切换 / Amplifier Computer + Speaker + NBS Piano Roll Editor (dual views, selection &amp; clipboard, drag-to-move, per-note velocity/panning/pitch, layer panel &amp; reorder, mute, themed palette) · AND gate node · curve duo (AMP dynamics curve + WSHAPE) · manual current-state toggle on Gate / T Flip-Flop / Latch |
| [v1.2.5.2](https://github.com/y15173334444/create-schematic-compute/blob/main/changelog/v1.2.5.2.md) | 修复：动力传感器扳手旋转（同轴滚转 · 点上/下保倾偏航）· 贴地放置修正 · 倒置朝下时屏幕读数翻正 · 行走时视角摇晃导致 HUD 虚像晃动 · 切换游戏语言后 HUD 文字变乱线 · 节点分类重构 · 视口裁剪 / 菜单命中 · 数控齿轮箱轴面常在 / 扳手回归官方 · 变速器过载后输出恢复 · 输出指令正反转与负行程 · 编码器清零改节点体引脚 · PID/PID_POWER 积分死区 · 频道名旧草稿回写（#10）· 去掉整图保存覆盖（#17）· 封装子图节点数据同步 · 封装子图展开状态跨玩家同步 · 参数输入框实时同步 · 封装子图顶栏合并 · 占用封装禁删 · 键位系统扩容（删除连线 + 像素编辑器动作）· 统一键鼠序列绑定 · 旧键位配置迁移 · 删节点撤销/重做恢复连线（pinId + 占用检测）· 变速器代理态显示（值盒「(代理)」+ 滚轮拒收） / Fix: Kinetic Gauge Wrench Rotation (Shaft Roll · Tilt-Preserving Yaw) · Floor Placement · Inverted Mount Text Upright · View Bobbing Wobble &amp; Garbled HUD Text After a Language Switch · Node Category Refactor · Viewport Cull / Menu Hit · CNC Gearbox Shaft Faces Always Present / Wrench Back to Official · Transmission Output Recovers After Overload · Output-Command Forward-Reverse &amp; Negative Travel · Encoder Reset on the Node Body · PID/PID_POWER Integral Deadband · channel-name stale-draft write-back (#10) · drop whole-graph save overwrite (#17) · sub-graph node data sync · sub-graph expansion state sync across players · live param-box sync · sub-graph top-bar merge · occupied-encapsulation delete guard · display-mode top-bar merge · display lock follows selection · smooth remote display-layout drags · key-binding system gains delete-wire and pixel-editor actions · unified sequence bindings (legacy key-binding configs migrate) · undo/redo node-delete restores wires (pinId + occupancy check) · transmission proxy display (value-box "(proxy)" + wheel refused while node-driven) |
| [v1.2.5.1](https://github.com/y15173334444/create-schematic-compute/blob/main/changelog/v1.2.5.1.md) | 动力传感器（kinetic_gauge，Create 表同款 3 轴放置 · STRESS/RPM 节点 · 蓝屏显示）· 编辑器输入焦点与选中高亮修复 · GUI 巨型文件拆分（HUD 裁剪数学 / 显示编辑器 / 设置界面 tab）|
| [v1.2.5](https://github.com/y15173334444/create-schematic-compute/blob/main/changelog/v1.2.5.md) | 公式语言升级：控制流 + vec3 + 预算池 / GUI 架构迁移 / 像素编辑器 / 可编程变速箱 |
| [v1.2.4.1](https://github.com/y15173334444/create-schematic-compute/blob/main/changelog/v1.2.4.1.md) | 回归审计 · 总线系统 · 封装状态 · 公式一致性 · Sable 加固 |
| [v1.2.4](https://github.com/y15173334444/create-schematic-compute/blob/main/changelog/v1.2.4.md) | 多人协作 + 调试工具链 + 公式编辑器体验 |

更早版本（v1.2.3 及以前）见 [`CHANGELOG.md`](https://github.com/y15173334444/create-schematic-compute/blob/main/CHANGELOG.md)。
Older releases (v1.2.3 and earlier): see [`CHANGELOG.md`](https://github.com/y15173334444/create-schematic-compute/blob/main/CHANGELOG.md).

---

<a id="faq--常见问题"></a>
## ❓ FAQ / 常见问题

<details>
<summary><b>Node editor laggy? / 节点编辑器卡顿？</b></summary>
Editor drawing is viewport-culled (v1.2.5.2): only on-screen nodes cost render time. 1024 nodes on screen runs fine — node count and PID count are no longer practical limits. / v1.2.5.2 起编辑器绘制做了视口裁剪（只画屏内节点）：同屏 1024 个节点也无压力，节点数量与 PID 数量不再是实际限制。
</details>

<details>
<summary><b>Speed Proxy not working? / 转速代理不工作？</b></summary>
Place directly adjacent to a Speed Controller. / 放置在转速控制器相邻面。
</details>

<details>
<summary><b>State lost after schematic? / 蓝图放置后状态丢失？</b></summary>
Use Create 6.0.10+. Full NBT interfaces registered. / 确保使用Create 6.0.10+。
</details>

<details>
<summary><b>Can computers communicate? / 计算机可以通信吗？</b></summary>
Yes — Private Signal I/O (named channels) or BUS_IN/BUS_OUT (banded). / 可以——私有信号I/O或BUS总线。
</details>

---

<a id="installation--安装"></a>
## 📥 Installation / 安装

| Dependency / 依赖 | Version / 版本 |
|------------------|---------------|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.233+ |
| Create | 6.0.10+ |

*Sable is optional / Sable 为可选*

1. Install NeoForge + Create / 安装 NeoForge + Create
2. Place `.jar` in `mods` folder / 将 `.jar` 放入 `mods`
3. Launch! / 启动！

---

<a id="links--链接"></a>
## 🌐 Links / 链接

- **GitHub**: [github.com/y15173334444/create-schematic-compute](https://github.com/y15173334444/create-schematic-compute)
- [Repository Index / 主仓与附属索引](#repository-index)
- **Modrinth**: [modrinth.com/mod/create-schematic-compute](https://modrinth.com/mod/create-schematic-compute)
- **Code / 项目代码** · [MIT](LICENSE) © 2026 StarryNight_Luo
- **StarryNight / 洛星遥** · [All Rights Reserved (ARR) / 保留所有权利](assets-src/starry_night/LICENSE)<br>
  The StarryNight model, rig, animations and textures, including the runtime assets in the mod JAR, are covered by the separate notice in `META-INF/LICENSE-StarryNight.txt`.<br>
  洛星遥的模型、骨架、动画和贴图（含模组 JAR 中的运行时资源）单独保留所有权利，许可声明见包内 `META-INF/LICENSE-StarryNight.txt`。

<p align="center">
  <b>⭐ If you enjoy this mod, star us on GitHub! / 喜欢请在GitHub点⭐！</b><br>
  <i>Unleash Create's potential with visual programming! / 用可视化编程释放机械动力的潜力！🚀</i>
</p>
