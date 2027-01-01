# 洛星遥独立动作编辑器 / StarryNight Editor v35

在 macOS 双击 [StarryNight Editor.command](StarryNight%20Editor.command)。首次构建完成后也可以直接打开项目内的 `build/starry-night-editor/StarryNight Editor v35.app`。应用自带 Java 运行时，离线工作，无须启动游戏或 Blockbench。若项目换了位置或模型有更新，请重新运行启动脚本。

On macOS, double-click [StarryNight Editor.command](StarryNight%20Editor.command). After the first build you can open `build/starry-night-editor/StarryNight Editor v35.app` directly. The app includes its own Java runtime, runs offline and needs neither Minecraft nor Blockbench. Run the launcher again after moving the checkout or updating the model.

如果项目在「文稿」目录，macOS 首次启动时可能询问是否允许访问，选择允许才能读取该项目的姿势库和动作库。

If your checkout is under Documents, macOS may request access on first launch. Allow access to load both project libraries.

## 直播预览 / Live preview

1. 进入「直播」。想先看效果，点「模拟试演」。右侧会显示模拟数据，摄像头保持关闭。切到「头肩」看表情，切到「展翼」看全翼尖。
2. 使用 Mac 默认摄像头时，点「Mac 相机」，按系统提示授权。只留一人入镜。看到「正在跟踪」后，正对镜头、睁眼并自然闭嘴，点「正脸校准」。校准只对本次连接有效。默认开启镜像，灵敏度范围为 50%–200%。
3. 头部、眨眼、抬眉、张喙和可识别的视线跟随真人。瞳孔短暂不可见时，视线先保持 100 毫秒，再平滑回中。无人或多人入镜时先保持 180 毫秒，再用 320 毫秒回到待机。恢复单人跟踪后，最多 120 毫秒回到真人控制。
4. 翼尾默认自动轮换「安静陪伴」15 秒、「展翼致意」8 秒和「轻快摆尾」7 秒。按 `1`、`2`、`3` 或点底部按钮可单独循环对应动作，按 `0` 恢复轮换。切换翼尾不会打断头脸跟随。

只有手动点「Mac 相机」或「重连相机」才会连接系统默认摄像头。若未获授权，可在系统设置的「隐私与安全性 → 相机」中检查权限。点「关闭相机」、改用模拟试演、切到其他编辑页或关闭窗口都会停止采集。最小化窗口仍停留在直播页。视频只在本机处理，不存储、不上传。此页不连接游戏或推流服务。详见[直播面捕](../../docs/starry-night-control-rig.md#直播面捕)。

1. Open 直播 (Live) and choose 模拟试演 (Simulate) for a camera-free rehearsal. Watch the face in 头肩 (Portrait) or use 展翼 (Wide) to see both wingtips.
2. To use the default camera, click Mac 相机 (Mac Camera) and respond to the macOS prompt. Keep one person in frame. Once tracking starts, face the camera with eyes open and mouth relaxed and closed, then click 正脸校准 (Calibrate). Calibration lasts for this connection. Mirroring starts on. Sensitivity ranges from 50% to 200%.
3. The head, eyelids, brows, beak and estimated gaze follow the performer. If pupil tracking drops out, the eyes hold for 100 ms before easing to center. With zero or multiple faces, the rig holds for 180 ms and eases to idle over 320 ms. Tracking resumes over at most 120 ms when one face returns.
4. Wings and tail cycle through Quiet (15 s), Greeting (8 s) and Sway (7 s). Click a preset or press `1`, `2` or `3` to loop it. Press `0` to restore automatic cycling. These changes leave facial tracking uninterrupted.

Only Mac Camera and Reconnect Camera request the default camera. If access is denied, check System Settings → Privacy & Security → Camera. Stop Camera, Simulate, changing tabs or closing the window ends capture. Minimizing leaves the tab active. Video is processed locally and never saved or uploaded. The preview has no game or streaming connection.

### 安卓 USB 直连 / Android over USB

手机没有系统摄像头模式也能使用。编辑器通过 [ADB 的 USB 端口转发](https://developer.android.com/develop/ui/views/layout/webapps/access-local-server)提供本地网页。手机无需安装专用 App，无需登录小米账号。

1. 在 Mac 准备支持 `transport-id` 的 [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools)。编辑器会查找常见 Android SDK、Homebrew、项目的 `build/starry-night-editor/platform-tools/adb` 和 PATH。自定义位置可把环境变量 `ADB` 设为可执行文件的绝对路径。应用包不内置 ADB。
2. 只接一台手机，使用支持数据的 USB 线。按 [Android 开发者文档](https://developer.android.com/tools/adb#Enabling)开启 USB 调试，并在解锁的手机上确认这台 Mac。调试授权还允许执行其他设备命令，只授权可信电脑，用完可关闭调试或撤销授权。
3. 点「直播 → 安卓 USB」。看到「等待手机开启前摄」后，用**手机**的 Edge 或 Chrome 打开 `http://127.0.0.1:17351/`。Mac 显示「手机页面已就绪」后，自己点「开启前摄」并允许相机访问。在 Mac 上看到「正在跟踪」后点「正脸校准」。使用期间保持手机页面在前台。
4. 手机上的「停止面捕」会释放前摄，USB 通道仍可复用。手机切到后台也会停止，返回后须再次点按。点 Mac 上的「断开 USB」、切换来源、离开直播页或关闭窗口会关闭本地服务并撤回本次映射。换线或重连后刷新手机网页。若提示端口冲突，检查是否有另一份编辑器正在直连。

预览在手机上镜像显示。正向画面经 USB 送到 Mac 上的 Vision 识别，应用不采集麦克风、不录制、不上传云端。Mac 上的「镜像」独立调整角色动作方向。命令行参数 `--live` 只打开直播页，`--live-usb` 还会建立 USB 通道。两者都不会启动摄像头。

The editor serves a local page through [ADB reverse forwarding](https://developer.android.com/develop/ui/views/layout/webapps/access-local-server). No native webcam mode, dedicated phone app or Xiaomi account is needed.

1. Install recent [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools) with `transport-id` support on the Mac. The editor checks standard Android SDK and Homebrew locations, the project's `build/starry-night-editor/platform-tools/adb` and PATH. For a custom location, set `ADB` to the absolute executable path. ADB is separate from the app bundle.
2. Connect one phone with a data cable. Enable [USB debugging](https://developer.android.com/tools/adb#Enabling) and authorize this Mac on the unlocked phone. Debugging also allows other device commands. Use a trusted computer and turn off debugging or revoke authorization when finished.
3. Choose 直播 → 安卓 USB. When prompted, open `http://127.0.0.1:17351/` in Edge or Chrome **on the phone**. Tap 开启前摄 (Start Front Camera), grant camera access and keep the page visible. Once tracking starts, click 正脸校准 on the Mac.
4. Stop Tracking or background the phone page to release the camera. Tap again to resume. Disconnect USB, change sources, leave the Live tab or close the editor to close the local endpoint and release its mapping. Reload the phone page after reconnecting. A second editor may be using the same phone port.

The phone mirrors only the preview. Upright frames travel over USB to Vision on the Mac. The app does not use the microphone, record frames or upload them to a cloud service. Mirroring on the Mac changes the character's motion independently. The `--live` launch option opens Live, and `--live-usb` also establishes the USB connection. Neither opens a camera.

### 跟随测试 / Guided check

将手机固定在眼睛高度，保持单人入镜。看到「正在跟踪」后，在手机点「跟随测试」。按自己的左右做 15 步动作，约需 38 秒。第一次正视和抬头后的回正会自动校准。两次校准和最后回中时都保持眉毛放松、睁眼闭嘴。测试视线时只转眼球，两次慢眨眼之间要完全睁眼。完成后前摄自动关闭。「取消测试」保留直播，想停止采集请点「停止面捕」。

在 Mac 直播视口上方点「测试结果」查看最近一次汇总。测试统一按镜像和 100% 灵敏度判断方向与幅度，预览仍使用你的设置。耗时按中位数和第 95 百分位显示。手机往返从画布取帧计到收到 Mac 响应，包含编码、传输和识别，未覆盖摄像头曝光及桌面绘制。离开直播页即清除汇总。视线为表情估计，不能确定你在屏幕上注视的具体位置。

Mount the phone at eye level with one person in frame. Once tracking starts, tap 跟随测试 (Guided Check). Follow the 15 prompts for about 38 seconds, using your own left and right. The check calibrates at the start and again when you return to center after tilting your head up. Relax your brows, keep your eyes open and close your mouth for both calibrations and the final return. Move only your eyes during gaze checks and reopen them fully between the two slow blinks. Finishing releases the camera. Cancel keeps tracking active. Tap Stop Tracking to release the camera early.

Click 测试结果 (Results) above the Mac viewport to see the latest summary. The check uses mirrored directions and 100% sensitivity while the preview keeps your settings. Median and 95th-percentile phone times cover drawing the frame through receiving the response, including encoding, transfer and recognition. Camera exposure and desktop drawing fall outside that interval. Leaving Live clears the summary. Gaze estimates express direction without identifying a specific screen location.

## 编排动作 / Animate a sequence

默认打开「时间轴」页。按空格预览 [轻点头回应 · 自然跟随](../../assets-src/starry_night/motions/gentle-response-timed.json)。示例的五个关键帧位于 0、12、19、28、48 帧。点「头肩」观察眼睑和冠羽。试着把第 19 帧拖到第 22 帧，点头会更慢，回弹会更快。若想保留原示例，点「另存为」。

1. 点「新建动作」，再依次点击左边的「安静倾听」「轻轻点头」「安静倾听」。默认添加到第 0、12 和 24 帧。首键固定在第 0 帧，末键决定动作长度。
2. 拖动底部菱形调整时间，也可以选中菱形后点击「间隔」输入与上一键相隔的帧数。移动不会越过相邻关键帧。整次拖动可以一次撤销。删除首键后，下一键移到第 0 帧，后续间隔保持不变。
3. 点击标尺定位。在左侧选「插入此帧」，再点击姿势。若该帧已有姿势，确认后才会替换。选中菱形后，点右侧「关键帧控制」调整这一键，原姿势保持不变。
4. 选择两键之间的区段或左端键，设置平滑、线性或保持。平滑在两端放慢，线性匀速推进，保持会等到下一键才切换。各姿势保留底层片段指定的帧。
5. 用「单次 / 循环」控制播放。循环会直接回到开头。为使首尾平滑，请在结尾追加起始姿势。两端姿势完全相同时，循环跳过重复的结束帧。
6. 点「保存动作」，从「动作库」重新打开、改名或删除。姿势和动作各自保留撤销记录，切换页面不会丢失未保存的修改。仅预览或拖动播放头不会改动动作。

The editor opens on 时间轴 (Timeline). Press Space to preview [Gentle nod · Natural follow](../../assets-src/starry_night/motions/gentle-response-timed.json). Drag frame 19 to 22 for a slower nod and a faster recovery. Use Save As to preserve the example.

1. Choose 新建动作 (New Motion) and click poses to append them at 12-frame intervals. The first key starts at zero. The final key sets the duration.
2. Drag a diamond or click 间隔 to edit the gap from its predecessor. Keys cannot cross. Removing the first key rebases the remaining keys without changing their spacing.
3. Scrub the ruler, choose 插入此帧 and click a pose to insert at the playhead. Replacing an occupied key requires confirmation. Select a diamond and click 关键帧控制 (Key Pose) to adjust the independent copy.
4. Select the segment or its left key. 平滑 eases in and out, 线性 advances linearly and 保持 holds the left pose until the next key. Each key samples a single frame from its source clip.
5. Choose single or loop playback. For a seamless wrap, append the initial pose at the end. Identical endpoints play only once per cycle.
6. 保存动作 saves the whole sequence. Use 动作库 to reopen, rename or delete it. Each tab keeps its own edits and undo history. Playing and scrubbing leave the sequence untouched.

## 调整分部位时序 / Adjust part timing

先点「头肩」，在底部标尺点第 15 帧。右侧「分部位时序」显示第 12–19 帧的点头过程。此时视线已接近目标，头颈正在下压，冠羽刚开始移动。点「对比原节奏」可暂时关闭整份动作的分部位时序。点「返回分部位」继续编辑。对比只影响预览，原版 [轻点头回应](../../assets-src/starry_night/motions/gentle-response.json) 也可从「动作库」独立打开。

- 选中两键之间或左端键。拖时间条左端调整开始时间，右端调整到位时间。点右侧数值输入整数百分比，右击一行恢复该部位的整段补间。黄色竖线表示段内时间。若从左端键开始调整，播放头会移到段中方便预览。
- 「眼神先行」让视线先动，随后眨眼、转头。「自然跟随」让身体、双翼、冠羽和尾巴也错开节奏。预设覆盖当前段的全部九组设置。「重置」让这一段重新同步。一次拖动或应用预设可一次撤销。
- 改变段长时比例不变。段内插入姿势会让两段继承相同的比例。保持段会暂时忽略时序。仅隔一帧时没有中间画面，拉开两个键再调节。末键没有后续区段。
- 应用时序后，两键之间会显示两道错开的短线。选中菱形仍能在「关键帧控制」调整完整姿势。眨眼包含眉羽和下睑，身体包含双腿，左右翼独立。

Choose 头肩 (Portrait) and click frame 15 on the ruler. 分部位时序 (Part Timing) shows the nod from frames 12 to 19. The gaze is nearly settled, the head is dipping and the crest is starting to move. 对比原节奏 (Compare) temporarily bypasses part timing across the entire motion. 返回分部位 returns to editing. The [original gentle nod](../../assets-src/starry_night/motions/gentle-response.json) remains in the motion library.

- Select a segment or its left key. Drag the two handles to change the start and finish. Click the numbers to enter integer percentages. Right-click a row to restore the full range. The yellow marker shows segment time. Starting an edit on a key moves the playhead to the middle for preview.
- 眼神先行 (Eyes First) leads with the gaze before blinking and turning. 自然跟随 (Natural Follow) also staggers the body, wings, crest and tail. Each preset replaces all nine ranges for the segment. 重置 (Reset) restores synchronized timing. Each drag or preset is one undo step.
- Retiming the segment preserves percentages. Inserting a pose copies the ranges to both new segments. Hold temporarily bypasses the ranges. Lengthen one-frame segments to see intermediate poses. The last key has no outgoing segment.
- Staggered marks identify timed segments. Select a diamond and open 关键帧控制 (Key Pose) to edit the entire pose. Blinks include brows and lower lids, the body includes both legs and each wing has its own timing.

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

`version` 为文件格式版本，当前为 1。`name` 是显示名。`clip` 和 `frame` 在 24 fps 的原片中定位。循环片段不重复结束帧。`folding` 为真时，两翼使用收拢路径。`channels` 仅包含手调的 [v31 枚举通道](../../docs/starry-night-control-rig.md)，角度用度，百分比按比例存储。直播输入不会写入姿势文件。

Format version 1 uses `name` for display, `clip` and zero-based `frame` for 24 fps source time, and `folding` for the return wing path. Loops omit the duplicate end frame. Only manual [v31 controls](../../docs/starry-night-control-rig.md) appear in `channels`, in degrees or ratios. Live measurements are never saved in pose files.

[动作目录](../../assets-src/starry_night/motions/)使用独立的 JSON 格式。两个版本的 `fps` 均为 24，`loop` 控制重复播放。`keys` 按 `at` 严格递增，`ease` 定义到下一键的补间。每键复制姿势名、原片名、原片帧号、展收路径和稀疏通道。动作不依赖来源姿势文件，仍需相应的角色模型和底层片段。最多 4096 个键，末键不超过 86400 帧，文件上限 8 MiB。

The [motion directory](../../assets-src/starry_night/motions/) uses a separate JSON format with `fps` set to 24 and a `loop` flag. Each entry in `keys` has a strictly increasing timeline position `at` and an outgoing `ease`. It embeds the pose name, source clip, source frame, folding flag and sparse channels. Motions require the character model and clips but remain independent of the original pose files. Limits are 4096 keys, a last frame of 86400 and 8 MiB per motion file.

没有自定义时序时，动作仍保存为版本 1。设置时序后，版本 2 在左端键增加 `timing`，只写入偏离 [0, 100] 的部位。旧版编辑器只能读取版本 1。若需兼容旧版，先另存一份，再逐段重置时序并保存。详见[动作库说明](../../assets-src/starry_night/motions/README.md)。

Motions without custom timing save as version 1. Version 2 adds `timing` to outgoing keys, listing only ranges that differ from [0, 100]. For use in v33, make a copy, reset timing on every segment and save it. See the [motion format](../../assets-src/starry_night/motions/README.md).

## 构建与检查 / Build and checks

从完整工作树根目录执行。打包和面捕需要 macOS 13 或更新版本。构建需要 Xcode 命令行工具（含 Swift 编译器）、JDK 21、本地 JOML 1.10.5 与 Gson 2.10.1。脚本优先使用本机缓存，支持通过 `JDK21_HOME`、`JOML_JAR` 和 `GSON_JAR` 指定路径。如果还没有模型导出和模组编译缓存，先用项目的 Gradle 环境运行 `./gradlew exportTutorialDragon compileJava --no-daemon`。脚本自身只使用离线依赖。

Run at the root of a full clone. Packaging and face tracking require macOS 13 or later. The build uses Xcode Command Line Tools with Swift, JDK 21, JOML 1.10.5 and Gson 2.10.1. Override local cache discovery with `JDK21_HOME`, `JOML_JAR` and `GSON_JAR`. For a fresh checkout, prepare the model and compile inputs with `./gradlew exportTutorialDragon compileJava --no-daemon` in the project's Gradle environment. The launcher itself only uses offline dependencies.

```bash
tools/starry-night-editor/editor.sh compile
tools/starry-night-editor/editor.sh test
tools/starry-night-editor/editor.sh test --window
tools/starry-night-editor/editor.sh package
```

`--window` 打开临时测试窗口，测试写入临时库。面捕测试使用合成输入和空白图像，不启动摄像头或请求权限。编辑器单独编译，两个库和工具均不进入模组 JAR。应用包含导出的 SN1、贴图和[单独的 ARR 声明](../../assets-src/starry_night/LICENSE)。原始工程保留在项目中。

`--window` opens temporary test windows. Tests write only to scratch libraries. Face tests use synthetic inputs and a blank image, without opening a camera or requesting permission. The desktop tool and both libraries stay outside the mod JAR. The app bundles the exported SN1 data, texture and [separate ARR notice](../../assets-src/starry_night/LICENSE). The source model stays in the project.
