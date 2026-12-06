# GZ-5 macOS 捏合真机验收报告（MacBook Pro A1502）/ GZ-5 macOS Pinch Hardware Acceptance（2026-12-07）

> **结论 / Verdict：通过（Pass）。** AppKit 事件层的 `-[NSWindow sendEvent:]` IMP 换装成功，
> 内建触控板的捏合被捕获、按帧攒量并乘进相机；无降级警告、无崩溃。用户主观确认「运行正常」
> （跟手、方向正确、无跳变）。
> 机制口径以 [`graph-editor-gesture-zoom-plan.md`](graph-editor-gesture-zoom-plan.md) 的 GZ-5 节与
> [`high-precision-gesture-zoom-brief.md`](high-precision-gesture-zoom-brief.md) §5.2 为权威；本文只记
> 「在什么机器上、怎么测、测到什么、判读是什么」。

---

## 一、被测对象 / Subject

| 项 | 值 |
| --- | --- |
| 机型 | MacBookPro12,1（MacBook Pro 13" 2015，**A1502**） |
| CPU / 内存 / 磁盘 | i5-5257U / 8 GB / 128 GB SSD（电池 Condition: Replace Now，全程插电） |
| 系统 | **macOS 12.7.4（21H1123）**，x86_64 |
| 文件系统 | APFS（`Macintosh HD` 系统卷 + `Macintosh HD - 数据` 卷 + Preboot/Recovery/VM） |
| 输入设备 | 内建 Force Touch 触控板（**该机无触屏**） |
| 代码基线 | `main` @ `f2e3889f` + 本批未提交改动（含 `MacGestureZoom`） |
| 运行时 | Temurin **21.0.13.1+2**（x64）、Gradle 8.11、NeoForge **21.1.233**、neoForm `1.21.1-20240808.144430` |
| 启动方式 | `./gradlew runClient --no-daemon`，由桌面 `.command` 在 **GUI 会话**内启动 |

> 启动方式的约束来自 macOS 本身：从 SSH 会话启动的进程拿不到窗口服务器，`runClient` 必须
> 在已登录的桌面会话里启动（双击脚本），否则游戏窗口起不来。这条不是代码缺陷。

## 二、前置：这台机器的恢复路径 / Recovery provenance

本机此前因误用安装器导致启动损坏（`launchd` 崩溃循环），经历「内部盘两次抹除 → Internet
Recovery 装回 El Capitan 10.11.6」后完成恢复。本次验收所依赖的最终形态由以下几步构成（记录
下来供复现，细节不再展开）：

1. El Capitan 10.11.6 → **一步直装 macOS Monterey 12.7.4**。安装包的 `PackageInfo` 不含任何
   `os-version` 门槛，安装器 App 自身声明 `LSMinimumSystemVersion = 10.9`，实测可直接升级；
   **不需要**先装 High Sierra 过渡。
2. 升级过程自动完成 **HFS+ → APFS 转换**、重建 **Recovery（1.1 GB）**，并原地保留 `BOOTCAMP`
   分区（分区号由 disk0s4 变为 disk0s3，属正常重排）。
3. 用户数据（约 11 GB 用户目录）从恢复前的外部备份回填到新账户，桌面/文稿/下载三项大小与备份
   逐一核对一致。

> 反例存档（务必避开）：**不要在运行中的系统上执行 `installer -pkg …/OSInstall.mpkg -target /`**
> —— 那正是本机上一次启动损坏的动作；正确的升级入口是完整安装器 App。

## 三、测试方法 / Method

1. 启动客户端，进入世界；
2. 打开图编辑器；
3. 在编辑器内用触控板**两指捏合**（放大与缩小各若干次，含快速连续捏合）；
4. 读取客户端日志中的三类 `[GZ-5]` 行：装钩行、单事件行、5 秒通道计数行。

日志文件：`~/csc/runclient.log`（由启动脚本重定向，等价于 Windows 侧 `runClient` 的控制台输出）。

## 四、实测证据 / Evidence

装钩（成功，且未被其他钩子抢装）：

```
[23:57:13] [Render thread/INFO] [io.gi.y1.cr.cl.ed.MacGestureZoom/]:
[GZ-5] swizzled -[NSWindow sendEvent:] (prev=0x7ff81e73fb92, installedPrev=0x7ff81e73fb92, ours=0x15ced8010)
```

`prev` 与 `installedPrev` 相同，说明换装时没有第三方钩子竞争；`ours` 是 JNA 回调蹦床地址。

单事件（真实的每事件增量，负值即缩小；`pending` 为跨事件累积）：

```
[GZ-5] magnify event: magnification=-0.111236572265625 pending=0.8878819332458079
[GZ-5] magnify event: magnification=-0.3476104736328125 pending=0.6523895263671875
[GZ-5] magnify event: magnification=-0.0359344482421875 pending=0.6289462686982006
[GZ-5] magnify event: magnification=-0.1399688720703125 pending=0.8600311279296875
```

（本次共 5 条单事件行，受「首几条」诊断上限所限；之后由计数行接管。）

5 秒通道计数（事件在每个渲染帧被一次性消化——事件数大于应用数即多事件合帧的证据）：

```
[23:57:18] [GZ-5] channels(5s): magnifyEvents=19 applied=14
[23:57:30] [GZ-5] channels(5s): magnifyEvents=53 applied=43
[23:57:55] [GZ-5] channels(5s): magnifyEvents=4  applied=3
[23:58:00] [GZ-5] channels(5s): magnifyEvents=80 applied=64
```

全文检索 `macOS gesture hook disabled` **无命中**，即没有走「静默停用」的降级分支。

## 五、逐项判读 / Verdict

| 验收项 | 判据 | 结果 |
| --- | --- | --- |
| 钩子装挂 | 出现 `swizzled -[NSWindow sendEvent:]` 且 `installedPrev == prev` | ✅ |
| 失败降级路径 | 无 `macOS gesture hook disabled`、无 warn | ✅ |
| 事件捕获 | `magnify event` 的 `magnification` 为真实每事件增量（±0.03～0.35 量级） | ✅ |
| 增量 → 比例 | 比例 = 1 + magnification，`pending` 随之乘算 | ✅ |
| 按帧消化 | 计数行 `magnifyEvents > applied`（多事件合成一帧） | ✅（80/64） |
| 与 Win32 通道同下游 | `drain` 复用 `applyGestureZoom`，缩放范围仍 0.25→0.125–2 的单源钳制 | ✅（代码路径未改） |
| 手感（主观） | 跟手、方向正确、无跳变 | ✅ 用户确认 |
| 稳定性 | 连续捏合期间无异常、无崩溃；退出正常 | ✅ |

## 六、未覆盖项 / Not covered

- **触屏 `directTouch` 路径**：本机无触屏硬件（macOS 27 起触屏捏合由 AppKit 模拟成 magnify+rotate，
  若将来在触屏 Mac 上验证，同一通道应当照旧命中，但未实测）。
- **`momentumPhase` 惯性段**：代码默认丢弃，本次没有专门构造「松手后的惯性流」来验证丢弃是否彻底。
- **`rotate` 事件**：按设计忽略，未做专项验证。
- **锚点精确性**：v1 以「本帧光标」为锚点（macOS 无官方捏合中心语义，读触点质心需 struct 返回），
  未做质心锚点对照。

## 七、复现命令 / Repro

```bash
# 前置：本机对 maven.neoforged.net 存在 DNS 污染（解析到非官方地址），
# 构建期经本机代理拉依赖；依赖缓存完成后启动不再需要。
# 启动必须在桌面 GUI 会话中进行：
#   双击 ~/Desktop/run-gz5.command
#   或终端执行：
cd ~/csc
export JAVA_HOME=~/jdk/jdk-21.0.13.1+2/Contents/Home
./gradlew runClient --no-daemon

# 读取证据：
grep -a "\[GZ-5\]" ~/csc/runclient.log
```

## 八、正式安装环境复核 / Production-install check

前面的验收跑在开发态（`runClient`，模组由源码挂载）。2026-12-07 追加了一次**正式安装环境**
复核：用 NeoForge 官方安装器装出 1.21.1 客户端，把**发布 jar**（`./gradlew jar` 的产物，不是
`-all`）连同 Create/Flywheel/Ponder/Sable 一起丢进 `mods/`，用 `BootstrapLauncher` 直启。

结果与开发态一致：

```
[GZ-5] swizzled -[NSWindow sendEvent:] (prev=0x7ff81e73fb92, installedPrev=0x7ff81e73fb92, ours=0x15d31e010)
[GZ-5] magnify event: magnification=-0.2509002685546875 pending=0.748356758384034
[GZ-5] channels(5s): magnifyEvents=27 applied=17
```

`macOS gesture hook disabled` 无命中，资源管理器列表里出现 `mod/create_schematic_compute`。

这次复核定下两件事：

1. **JNA 不要嵌进发布件。** MC 1.21.1 的原版库清单里已有
   `net/java/dev/jna/jna/5.14.0/jna-5.14.0.jar`（`Automatic-Module-Name: com.sun.jna`）。
   曾试过用 jarJar 再嵌一份，结果是模块层出现两个 `com.sun.jna`，启动即
   `ModuleLayerHandler: Error while resolving modules. java.lang.module.ResolutionException:
   Module com.sun.jna reads another module named com.sun.jna`，游戏在模组加载前退出。
   故 `build.gradle` 保持 `compileOnly` + `runtimeOnly`。
2. **NeoForge 安装器的 `--installClient` 只装 NeoForge 侧依赖**（按 `inheritsFrom` 认为原版库
   已由启动器装好）。在没有既有启动器安装的机器上手动直启时，需要补下原版库（本文一次补了
   85 个，LWJGL 全族在内），并给 JVM 加 macOS 必需的 `-XstartOnFirstThread`。

## 九、结论 / Conclusion

GZ-5 的 macOS 捏合通道在本机（A1502 / Monterey 12.7.4 / 内建触控板）**通过真机验收**：装钩、
事件捕获、攒量与按帧应用、与既有下游的复用均按设计工作，且失败路径保持静默降级。开发态
（`runClient`）与**正式安装环境**（发布 jar + `mods/`）各验一次，结果一致。结合
`ScreenTransformTest`（纯函数）与 `MacGesturePlumbingTest`（绑定层契约，CI `macos-latest` 执行），
三层验收闭环。剩余未覆盖项均为「需要另一台硬件或另一条输入路径」才能触达的边界，不影响本项交付。
