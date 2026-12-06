# 图编辑器高精度手势缩放 / Graph Editor High-Precision Gesture Zoom — 🔶 施工中 / In progress

> **状态 / Status**：GZ-1（连续映射核心）与 GZ-2（捏合直驱，Win32 手势钩子）已落地并
> **实机验收通过**（2026-11-15：1:1 无极捏合、两指中心锚点）；GZ-3（动量）默认关（精度优先，留开关）；
> GZ-4（合成 Ctrl 残留自愈）已落地并**实机验收通过**（2026-12-06，见 GZ-4 节）；
> GZ-5（macOS 捏合，NSEvent magnify）已落地并**实机验收通过**（2026-12-07，MacBook Pro A1502 /
> macOS 12.7.4，见 GZ-5 节与 [`gz5-macos-a1502-acceptance.md`](gz5-macos-a1502-acceptance.md)）。
> **问题 / Problem**：滚轮缩放按「每事件 ±1 刻度 ×1.12」量化（`GraphEditor.mouseScrolled`），
> `sy` 的大小被无视——高精度触摸板/数位板/旋钮/高分辨率滚轮的**分数增量全部被压成整刻度**，
> 手势缩放既不连续也不跟手。
> **目标 / Goal**：缩放随输入的**原始分数增量连续变化**，锚点不动（光标下图点固定），
> 触摸板两指捏合/滚动、数位板触控环、旋钮拨盘、高分辨率滚轮全部走同一条连续映射。
> **约束 / Constraint**：经典滚轮 ±1 刻度的手感不变（=×1.12）；不重绑「滚动=缩放」为平移
> （不动现有肌肉记忆）；缩放范围仍 0.25–4；逐项可回滚。**2026-11-21 拍板修订：范围改 0.125–2**（实测——放大上限 4 深于阅读所需、下限 0.25 装不下大图），钳制收单源 `ScreenTransform.clampZoom`（滚轮/捏合/书签恢复共用）。
> **交叉引用 / Cross-refs**：[`blender-shimmer-free-drawing-brief.md`](blender-shimmer-free-drawing-brief.md)
> （滚轮固定步进 vs 拖拽连续缩放的对照）、[`graph-editor-canvas-jitter-plan.md`](graph-editor-canvas-jitter-plan.md)
> （相位锁定——连续缩放必须继续走 c2s 量化翻译项）、输入协议简报（待落地）。

---

## 一、通道现状 / Input channels today

| 设备 | 产生的输入 | GLFW/GL 能拿到吗 |
|---|---|---|
| 经典滚轮鼠标 | ±1 刻度滚轮 | ✅ `mouseScrolled` 的 `sy=±1`（多刻度一事件=±N） |
| 高分辨率滚轮 / 旋钮拨盘 | 分数刻度滚轮 | ✅ `sy` 为分数（当前被无视） |
| 触摸板两指滚动（含 Apple Magic Trackpad 2 走 Windows 精密触摸板） | 高频分数滚轮增量 | ✅ `sy` 为分数（当前被量化） |
| 触摸板两指捏合 | Windows 精密触摸板=WM_GESTURE(GID_ZOOM) | ❓待简报确证（GLFW 不转发手势；系统是否合成 Ctrl+滚轮未定） |
| 触屏捏合 | WM_GESTURE / WM_POINTER | ❓同上（预期拿不到） |
| 数位板触控环/笔按钮 | 通常映射为滚轮/键 | ✅ 走滚轮即连续 |

核心判断：**设备无关的连续化（GZ-1）用现有 `sy` 通道就能覆盖滚轮/触摸板滚动/旋钮/数位板四类**；
捏合（GZ-2）取决于协议简报对投递通道的裁定。

## 二、方案 / Fix plan

### GZ-1 · 连续指数映射（核心，本批落地）

- `zoom' = clamp(zoom · 1.12^sy, 0.25, 4)`——每 1.0 增量 = 12%，**经典 ±1 刻度手感逐像素不变**，
  分数增量连续跟手（sy=0.25 → +2.7%，sy=3 → 三刻度等价 1.405×）。
- 锚点沿用增量式 `cam += (mouse − 屏中)·(1/zoom' − 1/zoom)`：任意连续缩放序列下光标下图点不动。
- **锚点与相位**：缩放后平移翻译项仍走整像素量化（抖动治理批 1 的 `transX/transY`）——
  缩放不引入新的相位漂移；`sy=0` 事件退化为 no-op（顺带修正旧代码 sy=0 反向缩小的边角病）。

### GZ-2 · 捏合/触屏通道（已定案并验收：Win32 手势钩子，双通道）

- **实测语义（Win11 build 26300，与经典文档有出入）**：WM_GESTURE 的 wParam=手势 ID（GID_*）、
  lParam=HGESTUREINFO；GESTUREINFO 56B 但**距离字段在偏移 40**（@32 恒 0）；ptsLocation=质心
  屏幕坐标。锚点 = pts − 窗口原点（GetWindowRect 算术，**窗口查询必须用真 HWND**——
  `Window.getWindow()` 返回 GLFW 指针不是 HWND，拿它查窗恒 false，此前一切锚点怪相皆此根因）。
  **2026-11-15 实机验收通过**：1:1 无极捏合、两指中心锚点；诊断轨迹有界（每会话首几条 + 5s
  通道计数），发布前可裁。

- **实测裁定（2026-11-15 两轮探针 + 输入协议简报）**：Windows 把捏合**降级成滚轮刻度**投给
  不处理手势的窗口——简报确证机制：未处理的 WM_GESTURE 冒泡到 DefWindowProc 后由系统映射成
  **WM_MOUSEWHEEL + MK_CONTROL**（官方 Legacy Support 表），另有驱动层直接注入滚轮、不走
  WM_GESTURE 的路径；钩子单通道实测仍滚轮级（GetGestureInfo 失败会 fallthrough 到合成路径，
  或消息根本没到钩子）。
- **实现（v2 双通道）**：
  ① **主通道**：JNA 钩 WndProc + `SetGestureConfig` 申领 GID_ZOOM，相邻手势帧的**手指间距比**
  1:1 直驱（`ScreenTransform.pinchStep`）；GID_PAN 不申领，两指平移继续走滚轮合成给 GZ-1；
  申领失败时不消化手势流（防吞两指平移）。GESTUREINFO 读取按 cbSize 候选表探测
  （56/64/52/48/72/80，读通即缓存——cbSize 与系统 sizeof 不匹配时 API 直接 FALSE 且不写缓冲，
  实测 100% 读不出即此因）。
  ② **稳健回退**：捏合合成滚轮的认定 = **消息级 MK_CONTROL**（官方 Legacy 形态）**或**
  手势流后 400ms 内的滚轮（实测合成滚轮不带 MK_CONTROL——按关联性认定；GID_PAN 未申领，
  两指平移不产生 WM_GESTURE，真滚动不误吞），物理 Ctrl 未按时按细刻度连续映射
  （`ScreenTransform.wheelNotchFactor`，1.05/整刻度）。
  两通道 300ms 去重（手势优先）。锚点 = 捏合中心（桌面坐标 → ScreenToClient → MC GUI 缩放
  坐标，口径同 `MouseHandler.onScroll`）；窗口句柄变化（全屏切换重建窗口）自动重挂；
  非 Windows / 缺 JNA 静默停用，钩子内任何失败不碰渲染线；诊断计数（安装结果/通道计数/
  GetGestureInfo 失败）每 5s 进日志。
- **依赖注记**：LWJGL 3.3.3 的 User32 绑定**没有手势三件套**（GetGestureInfo /
  SetGestureConfig / GESTUREINFO 结构体），「lwjgl-windows」构件并不存在（Windows 绑定住在
  lwjgl core 里）——raw Win32 调用走 **JNA**（`net.java.dev.jna:jna:5.14.0`，单 jar 自带
  natives）。**JNA 由游戏自带，发布件不要再嵌**：MC 1.21.1 的原版库清单里就有
  `net/java/dev/jna/jna/5.14.0/jna-5.14.0.jar`（`Automatic-Module-Name: com.sun.jna`），
  再用 jarJar 嵌一份会在模块层出现两个同名模块，启动即
  `ResolutionException: Module com.sun.jna reads another module named com.sun.jna`
  （2026-12-07 正式安装环境实测）。所以 `build.gradle` 只保留 `compileOnly` + `runtimeOnly`；
  与 Sable/Flywheel 的外置 mod 依赖不同，JNA 无 mod 身份、也不能走 mods.toml。
- **x64 ABI**：GESTUREINFO 按 Win32 自然对齐手写（56 字节）；32 位客户端不支持（无人跑）。
- **MC 辅助功能陷阱**：`discreteMouseScroll`（辅助功能→鼠标滚轮离散化）开着时，MC 在
  MouseHandler 里把一切滚轮增量 `signum` 成 ±1 再投给界面——触摸板的连续性会被它吃掉，
  GZ-1 拿到的已经是刻度。连续手势缩放要求该选项**关闭**。

### GZ-3 · 动量/惯性（默认关）

- 苹果协议的手势相位含动量段（惯性衰减），但**精度编辑器默认不加**（松手继续缩放=不跟手）；
- 若实测想要：连续源（分数增量）尾部接一段指数衰减续算，常量一键关。

### GZ-4 · 合成 Ctrl 残留自愈（2026-12-06）

- **现象 / Symptom**：捏合缩放用过之后切出客户端，Ctrl 呈「按住」状态（其他应用也按 Ctrl 在按的
  语义响应：滚动变缩放、点击变多选），用户实际没按该键，**补按一次物理 Ctrl 才复原**。
- **根因 / Root cause**：Windows 把捏合模拟成**真 Ctrl 按下 + 滚轮流 + 真 Ctrl 抬起**（键消息级，
  不是仅 MK_CONTROL 标志；winit #3705 实测日志同形）。焦点切换（切出/切回）或本钩子接管手势流
  （申领 GID_ZOOM / 消化合成滚轮）时抬起消息可能丢失，系统级 Ctrl 一直按住。GLFW 只对
  Shift / Super 做「系统没发 KEYUP」的轮询自愈，**Ctrl 不在名单里**，所以只有真按一次 Ctrl
  才能重新同步。
- **实现 / Fix**：`Win32GestureZoom` 的 WndProc 只**观察** Ctrl 键消息（不消费，GLFW 照常收）；
  按「消息带注入 cookie（0xFF515700 / 0xFFC3D44F 族）**或** 紧贴缩放手势流前缘（≤150ms 前 /
  ≤500ms 后）」认定合成按下。keyup 未配对时，在**焦点丢失**或**手势流空闲 1.5s** 补发一次
  keyup（`keybd_event(VK_CONTROL, KEYEVENTF_KEYUP)`，等价用户手动补按），同时清掉 GLFW 侧
  可能滞留的键态；物理长按有本窗口 keydown 记账，不会被误清。焦点丢失时另有一条兜底：
  系统没投任何键消息但手势刚结束而 Ctrl 仍报按下（驱动/手势栈直接置位）→ 同样补发。
- **日志 / Diagnostics**：`[GZ-2] healed orphaned synthetic Ctrl (why): osDown=…` 与 5s 计数
  `ctrlHeals=`；前几条 Ctrl 键消息带 `injected=` 标记，用于实机确认本机走哪条注入路。
- **验收 / Acceptance**：捏合 → 切出客户端，其他应用不再把 Ctrl 当按住；物理 Ctrl+滚轮
  （注释文本滚动）不受影响；空闲后日志出现一次 healed（无残留时不出现）。**2026-12-06 用户实机确认通过。**

### GZ-5 · macOS 捏合通道（NSEvent magnify，2026-12-06）

- **目标 / Goal**：macOS 触控板与（2026-11 起的 MacBook Pro PROLED XDR）触屏的捏合直驱
  缩放，语义与 GZ-2 对齐：手指比例 1:1、按帧消化、复用 `applyGestureZoom`。
- **投递现状 / Delivery**：GLFW 3.4 cocoa 后端只处理 `scrollWheel`，`magnify` 直接丢弃
  （简报 §3.1）；macOS 27 起触屏在不装手势识别器的应用里被 AppKit 模拟成 `magnify` +
  `rotate`（简报 §5.2.1），因此**一条 magnify 通道同时覆盖触控板与触屏**。
- **实现 / Implementation**：`MacGestureZoom` 在 AppKit 事件层把 `-[NSWindow sendEvent:]`
  的 IMP 换成 JNA 回调（不走 block 版本地监视器，规避 block ABI）：只观察「所属窗口 /
  事件类型 / 惯性相位」，随后原样转交原 IMP，输入语义零改动。`NSEvent.magnification` 是
  **每事件增量** → 每事件比例 = 1 + magnification（`ScreenTransform.magnificationFactor`，
  含非法值/单帧野值过滤与边界 ε）；事件按帧攒进 `pendingScale`，`drain` 在渲染线程乘进
  相机。惯性段（`momentumPhase != None`）默认丢弃（GZ-3 精度优先），`rotate` 忽略；不在
  图编辑器族界面时把攒下的比例丢弃（防下次打开跳变）。
- **已知限制 / Known limits**：锚点用本帧光标——macOS 捏合没有「光标下不动点」的官方语义，
  读 `event.locationInWindow` 需要 struct 返回（v1 不引入该 ABI 风险）；仅 macOS，非 macOS
  静默停用；钩子/回调内任何失败只吞不炸。
- **验收 / Acceptance（三层）**：
  1. **纯函数**：`ScreenTransformTest`（1+magnification、零/非法/野值、边界 ε、事件链乘法）；
  2. **绑定层**：`MacGesturePlumbingTest`（libobjc 加载、选择器注册、`sendEvent:` 的
     Method/IMP 解析与 Function 包装）——非 macOS 自动跳过，CI 的 `macos-latest` job
     （`pr-test.yml`）真正执行；这是无 Mac 硬件时能自动覆盖的最大面；
  3. **真机手感**：任意**带触控板的 Mac** 即可（触屏不是必需——触屏走同一条 AppKit
     模拟 magnify 通道）；远程桌面/云 Mac 通常不转发捏合，只能验启动与日志。
     **2026-12-07 已在 MacBook Pro A1502 / macOS 12.7.4 / 内建触控板通过**（证据与判读见
     [`gz5-macos-a1502-acceptance.md`](gz5-macos-a1502-acceptance.md)）。
- **无 Mac 时的策略**：编译、纯函数、绑定层全自动；运行时失败模式被设计成「只打 warn 并
  停用」——换 IMP 前先建好原实现转发包装，任何失败都发生在装钩之前或立即回滚，不会崩、
  不会吞事件，因此未验收路径默认开也是安全的。手感项（锚点/惯性）已在 MacBook Pro A1502
  （Monterey 12.7.4）上冒烟通过：`[GZ-5] magnify event` / 5s `channels(5s): magnifyEvents=… applied=…`。

## 三、验收 / Acceptance

| 项 | 方法 |
|---|---|
| 经典手感不变 | sy=±1 与旧版 zoom 结果在 1e-6 容差内一致（×1.12 / ÷1.12） |
| 分数连续 | sy=0.25/0.5/1/2/3 的映射单调连续，无刻度跳变 |
| 锚点不动 | 缩放前后光标下图点偏差 <0.5px（含连续多步序列） |
| 边界 | 0.125/2 钳制（2026-11-21 拍板修订，原 0.25/4）；sy=0 为 no-op |
| macOS 捏合 | 真机：触控板捏合 1:1、触屏捏合走同一路（macOS 27 模拟 magnify）；日志 `[GZ-5]` 计数。**2026-12-07 A1502 / Monterey 12.7.4 通过**（见 [`gz5-macos-a1502-acceptance.md`](gz5-macos-a1502-acceptance.md)） |
| 自动化 | `ScreenTransform.zoomStep/anchorPan*/magnificationFactor` 纯函数锚；全量测试保持绿 |

## 四、不做的事 / Non-goals

- 不把滚动改绑为画布平移（触摸板用户两指滚动=平移的平台惯例**不动现有绑定**——要用另议）。
- 不做触屏原生多点追踪（GLFW 无通道时不自建输入栈）。
- 不动注释文本的 Ctrl+滚轮绑定（悬停拦截语义照旧）。
