# 洛星遥独立动作编辑器 / StarryNight Editor v33

在 macOS 双击 [StarryNight Editor.command](StarryNight%20Editor.command)。首次构建完成后也可以直接打开项目内的 `build/starry-night-editor/StarryNight Editor v33.app`。应用自带 Java 运行时，离线工作，无须启动游戏或 Blockbench。若项目换了位置或模型有更新，请重新运行启动脚本。

On macOS, double-click [StarryNight Editor.command](StarryNight%20Editor.command). After the first build you can open `build/starry-night-editor/StarryNight Editor v33.app` directly. The app includes its own Java runtime, runs offline and needs neither Minecraft nor Blockbench. Run the launcher again after moving the checkout or updating the model.

如果项目在「文稿」目录，macOS 首次启动时可能询问是否允许访问，选择允许才能读取该项目的姿势库和动作库。

If your checkout is under Documents, macOS may request access on first launch. Allow access to load both project libraries.

## 编排动作 / Animate a sequence

默认打开「时间轴」页。按空格预览 [轻点头回应](../../assets-src/starry_night/motions/gentle-response.json)。示例的五个关键帧位于 0、12、19、28、48 帧。点「头肩」观察眼睑和冠羽。试着把第 19 帧拖到第 22 帧，点头会更慢，回弹会更快。若想保留原示例，点「另存为」。

1. 点「新建动作」，再依次点击左边的「安静倾听」「轻轻点头」「安静倾听」。默认添加到第 0、12 和 24 帧。首键固定在第 0 帧，末键决定动作长度。
2. 拖动底部菱形调整时间，也可以选中菱形后点击「间隔」输入与上一键相隔的帧数。移动不会越过相邻关键帧。整次拖动可以一次撤销。删除首键后，下一键移到第 0 帧，后续间隔保持不变。
3. 点击标尺定位。在左侧选「插入此帧」，再点击姿势。若该帧已有姿势，确认后才会替换。选中菱形可用右侧面板直接调整这一键，原姿势保持不变。
4. 选择两键之间的区段或左端键，设置平滑、线性或保持。平滑在两端放慢，线性匀速推进，保持会等到下一键才切换。各姿势保留底层片段指定的帧。
5. 用「单次 / 循环」控制播放。循环会直接回到开头。为使首尾平滑，请在结尾追加起始姿势。两端姿势完全相同时，循环跳过重复的结束帧。
6. 点「保存动作」，从「动作库」重新打开、改名或删除。姿势和动作各自保留撤销记录，切换页面不会丢失未保存的修改。仅预览或拖动播放头不会改动动作。

The editor opens on 时间轴 (Timeline). Press Space to preview the [gentle nod](../../assets-src/starry_night/motions/gentle-response.json). Drag frame 19 to 22 for a slower nod and a faster recovery. Use Save As to preserve the example.

1. Choose 新建动作 (New Motion) and click poses to append them at 12-frame intervals. The first key starts at zero. The final key sets the duration.
2. Drag a diamond or click 间隔 to edit the gap from its predecessor. Keys cannot cross. Removing the first key rebases the remaining keys without changing their spacing.
3. Scrub the ruler, choose 插入此帧 and click a pose to insert at the playhead. Replacing an occupied key requires confirmation. Select a diamond to adjust the independent copy.
4. Select the segment or its left key. 平滑 eases in and out, 线性 advances linearly and 保持 holds the left pose until the next key. Each key samples a single frame from its source clip.
5. Choose single or loop playback. For a seamless wrap, append the initial pose at the end. Identical endpoints play only once per cycle.
6. 保存动作 saves the whole sequence. Use 动作库 to reopen, rename or delete it. Each tab keeps its own edits and undo history. Playing and scrubbing leave the sequence untouched.

## 试摆一次点头 / Try a nod

先点顶部的「姿势」。 / First switch to the 姿势 (Poses) tab.

1. 从左侧选「轻轻点头」，点顶部「另存为」，取一个新名称。四个项目示例都可以编辑，直接点「保存姿势」会更新当前文件。
2. 切到「头肩」。拖动右侧「点头」滑杆，或点数值输入 `8.8`。正数表示低头。点「对比原动作」查看同一帧的原始姿势，再点「返回手调」。
3. 「跟随」保留原动作。把张喙设成 `0%` 可以闭喙，右击滑杆或点行末复位按钮可恢复原口型。链条图标开启左右联动，仅影响此后的调整。展翼时切到「展翼」视角看全翼尖。
4. 在底部选择动作，播放、拖动标尺或点击帧号定位。点「保存姿势」会记住当前动作、帧号、展收翼路径和手调值。打开姿势时默认暂停。修改一个姿势不会向源动画插入关键帧。

Select 轻轻点头 (gentle nod) and 另存为 (Save As) to keep the editable example intact. Use 头肩 (portrait) and click 点头 (pitch) to enter `8.8` degrees downward. 对比原动作 compares the unmodified frame. 跟随 inherits the source motion. A manual zero closes the beak, while right-clicking its slider restores the original mouth motion. Chain buttons link future edits for paired controls. Use 展翼 for wide framing. Play or scrub the source clip and save with 保存姿势. The editor reopens the pose paused at the saved frame. It does not insert keys into the source animation.

| 操作 / Action | macOS |
| --- | --- |
| 旋转、平移、缩放 / Orbit, pan, zoom | 拖动、Shift + 拖动、滚轮 / Drag, Shift-drag, wheel |
| 恢复视角 / Reset view | 双击视口 / Double-click viewport |
| 播放、暂停、前后逐帧 / Play, pause, step | Space · ← · → |
| 前后关键帧、删除选中键 / Adjacent key, delete selected key | ⇧← · ⇧→ · ⌫ |
| 缩放、平移时间轴 / Zoom, pan timeline | 滚轮、Shift + 拖动 / Wheel, Shift-drag |
| 撤销、重做 / Undo, redo | ⌘Z · ⇧⌘Z |
| 新建、保存、另存 / New, save, save as | ⌘N · ⌘S · ⇧⌘S |

## 项目文件 / Project files

[姿势目录](../../assets-src/starry_night/poses/)中每个 UTF-8 JSON 文件保存一份姿势。外部修改后点左侧刷新按钮。保存或删除前会检查磁盘内容，发现变化时请先另存再刷新。改名保留原文件路径。删除会直接移除该 JSON，不能通过姿势撤销恢复。不要让多个进程同时写同一文件。

Each UTF-8 JSON file in the [pose directory](../../assets-src/starry_night/poses/) holds one pose. Refresh the shelf after external edits. If an existing file changed, save your work under a different name before refreshing. Renaming preserves the path. Deletion removes the file and cannot be undone through pose history. Avoid concurrent writers.

`version` 为文件格式版本，当前为 1。`name` 是显示名。`clip` 和 `frame` 在 24 fps 的原片中定位。循环片段不重复结束帧。`folding` 为真时，两翼使用收拢路径。`channels` 仅包含手调的 [v31 枚举通道](../../docs/starry-night-control-rig.md)，角度用度，百分比按比例存储。摄像头采集尚未接入。

Format version 1 uses `name` for display, `clip` and zero-based `frame` for 24 fps source time, and `folding` for the return wing path. Loops omit the duplicate end frame. Only manual [v31 controls](../../docs/starry-night-control-rig.md) appear in `channels`, in degrees or ratios. Camera capture remains future work.

[动作目录](../../assets-src/starry_night/motions/)使用独立的 JSON 格式。版本 1 的 `fps` 为 24，`loop` 控制重复播放。`keys` 按 `at` 严格递增，`ease` 定义到下一键的补间。每键复制姿势名、原片名、原片帧号、展收路径和稀疏通道。动作不依赖来源姿势文件，仍需相应的角色模型和底层片段。最多 4096 个键，末键不超过 86400 帧，文件上限 8 MiB。

The [motion directory](../../assets-src/starry_night/motions/) uses a separate version 1 JSON format with `fps` set to 24 and a `loop` flag. Each entry in `keys` has a strictly increasing timeline position `at` and an outgoing `ease`. It embeds the pose name, source clip, source frame, folding flag and sparse channels. Motions require the character model and clips but remain independent of the original pose files. Limits are 4096 keys, a last frame of 86400 and 8 MiB per motion file.

## 构建与检查 / Build and checks

从完整工作树根目录执行。构建需要 JDK 21、本地 JOML 1.10.5 与 Gson 2.10.1。脚本优先使用本机缓存，支持通过 `JDK21_HOME`、`JOML_JAR` 和 `GSON_JAR` 指定路径。如果还没有模型导出和模组编译缓存，先用项目的 Gradle 环境运行 `./gradlew exportTutorialDragon compileJava --no-daemon`。脚本自身只使用离线依赖。

Run at the root of a full clone. The build uses JDK 21, JOML 1.10.5 and Gson 2.10.1. Override local cache discovery with `JDK21_HOME`, `JOML_JAR` and `GSON_JAR`. For a fresh checkout, prepare the model and compile inputs with `./gradlew exportTutorialDragon compileJava --no-daemon` in the project's Gradle environment. The launcher itself only uses offline dependencies.

```bash
tools/starry-night-editor/editor.sh compile
tools/starry-night-editor/editor.sh test
tools/starry-night-editor/editor.sh test --window
tools/starry-night-editor/editor.sh package
```

`--window` 打开临时测试窗口，所有测试写入均使用临时姿势库。编辑器单独编译，两个库和工具均不进入模组 JAR。应用包含导出的 SN1、贴图和[单独的 ARR 声明](../../assets-src/starry_night/LICENSE)。原始工程保留在项目中。

`--window` opens temporary test windows. Tests write only to scratch libraries. The desktop tool and both libraries stay outside the mod JAR. The app bundles the exported SN1 data, texture and [separate ARR notice](../../assets-src/starry_night/LICENSE). The source model stays in the project.
