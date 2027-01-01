# 洛星遥 v31 控制骨架

> ✅ 2026-12-31 已完成 17 条控制通道、分部位联动、离线采样和模拟面捕输入。<br>
> ✅ 继续使用 [v30 模型和动画](node-tutorial-progress.md#动画索引)，角色资产沿用[单独的 ARR 声明](../assets-src/starry_night/LICENSE)。<br>
> ✅ [v32 独立编辑器](../tools/starry-night-editor/README.md)已接入，可手调并保存项目姿势。<br>
> ✅ [v33 时间轴](../tools/starry-night-editor/README.md)已支持跨片段姿势补间与独立动作文件。<br>
> ✅ [v34 分部位时序](#分部位时序)可在相邻关键帧间独立调整九组部位的动作节奏。<br>
> 🔶 [v35 直播面捕](#直播面捕)已接入 macOS 独立编辑器，已用安卓 USB 前摄做[真人跟随测试](node-tutorial-progress.md#验收与后续)。

## 如何摆一个姿势

从一个已有动作和时刻开始，只给想改变的部位赋值。手动指定的轴以倾听首帧为参考，其他轴继续播放原片。省略张喙通道可保留当前口型，显式填 0 会闭喙。每次 `setPose` 替换整份手调姿势，`Pose.EMPTY` 撤去手调层。

下面的例子复用游戏导出的 SN1 数据。使用 Java 21、完整构建的模组 JAR 和 JOML。调用方在播放线程持有一个 [StarryNightSampler](../src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/StarryNightSampler.java)，可将结果送到独立编辑器的视口。

```java
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightSampler;
import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;
import org.joml.Matrix4f;
import java.io.IOException;
import java.io.InputStream;

class Preview {
    static void nod(InputStream sn1) throws IOException {
        var player = new StarryNightSampler(sn1);
        var pose = Pose.builder().set(HEAD_PITCH, 8.8f).blink(0.8f).set(CREST, 0.25f).build();
        player.controls().setPose(pose);
        player.sample("dialogue.listen", 0);
        var matrix = new Matrix4f();
        for (int i = 0; i < player.boneCount(); i++) {
            player.transform(i, matrix);
            System.out.println(player.name(i) + " " + matrix);
        }
    }
}
```

完整 JAR 内的数据位于 `assets/create_schematic_compute/tutorial/starry_night.bin`。输入流由调用方关闭。按 `name(i)`、`parent(i)` 获取骨名和父索引，根的父索引为 −1。`transform` 拷贝**模型空间**矩阵，已经包含父骨变换。对模型原始顶点应用一次即可。每个预览窗口单独创建采样器，拖动时间轴只调用 `sample(片段名, 秒)`，不推进面捕时钟。重新定位时不会混入前一次选中的动作。编辑器读取 `frames(片段名)` 和 `loop(片段名)` 决定可定位的末帧。24 fps 循环片段使用 0 到时长减一，单次片段保留结束帧。

## 时间轴采样

[v33 时间轴](../tools/starry-night-editor/src/MotionSequence.java)用动作帧 `at` 计算段内进度。平滑为 `t²(3−2t)`，线性为 `t`，保持在右端前始终取左键。将缓动后的权重和左右两个姿势的底层片段、原片帧号、手调值交给 `StarryNightSampler.sampleBetween`。它使用独立的离线缓冲，不改变单片播放或面捕输入。

每端分别解算局部姿态，包含下颌。缺省通道继承各自的原片。一般骨骼的位移线性插值，旋转用四元数球面插值，最后按父子顺序合成矩阵。两翼单独插值展收进度，再从原始登场动画采样各自的翼腕和羽片。选中准确键位时直接复现原姿势。[离线补间测试](../tools/starry-night-editor/test/BlendTest.java)会逐骨核对端点和展收轨迹。

### 分部位时序

在独立编辑器右侧的「分部位时序」拖动时间条两端，分别指定开始和到位时间。九组部位是视线、眨眼（含眉羽和下睑）、喙、头颈、冠羽、身体（含双腿）、左翼、右翼和尾巴。可套用「眼神先行」或「自然跟随」，也可重置时序或对比原节奏。关键帧上的姿势保持不变。

[PartTiming](../tools/starry-night-editor/src/PartTiming.java) 按段长的百分比记录区间，满足 `0 ≤ 开始 < 到位 ≤ 100`。改变两键间隔时，区间随之缩放。每组在区间内沿用本段的平滑或线性曲线，区间前后分别保持左、右键的局部姿势。「保持」段冻结整个左键姿势，直到下一键才切换。

[TimedPose](../tools/starry-night-editor/src/TimedPose.java) 为每个不同的补间权重调用一次 `StarryNightSampler.sampleBetween`。当父骨和子骨分属两组时，先移除同次采样的父骨变换，再接入已合成的父骨变换，即 `新子骨矩阵 = 新父骨矩阵 × 采样父骨矩阵⁻¹ × 采样子骨矩阵`。这样视线提前到位后，眼睛仍随头颈移动。每侧翼从翼根到羽片共用同一进度，沿原展收路径运动。此层只用于离线预览，游戏内动作与相机保持不变。

## 控制面板绑定

用 [Channel](../src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/StarryNightControls.java) 的枚举名标识轨道，范围读 `min` 和 `max`。有限数值自动限幅，非有限值拒绝。左右均以角色自身为准。旋转正负号采用游戏采样后的模型坐标，导出器已处理 Blockbench 的轴向差异。

| 控制项 | 通道与范围 | 自动联动 |
| --- | --- | --- |
| 点头 | `HEAD_PITCH` −16° 至 18°，正值低头 | 颈根、颈弓和头部分担 10%、16%、74% |
| 转头 | `HEAD_YAW` ±28°，正值绕 Y 正转 | 三段分担 15%、20%、65% |
| 偏头 | `HEAD_ROLL` ±22°，正值绕 Z 正转 | 三段分担 25%、10%、65% |
| 看向目标 | `LOOK_X`、`LOOK_Y` 各 ±1，正向对应右、下 | 双侧虹膜沿眼球斜面移动，与教程追视按轴交接 |
| 眨眼 | `BLINK_LEFT`、`BLINK_RIGHT` 各 0–1 | 每侧的眉羽和下眼睑共同闭合，1 对应接对动作第 12 帧 |
| 抬眉 | `BROW_LEFT`、`BROW_RIGHT` 各 0–1 | 取好奇动作第 21 帧作上限，最后合成闭眼，防止抬眉撑开眼睛 |
| 张喙 | `JAW_OPEN` 0–1 | 下颌张开 0–21°，有控制权时覆盖逐字口型 |
| 展冠 | `CREST` 0–1 | 三根冠羽从倾听到好奇各自插值，保留左右差异 |
| 展翼 | `WING_LEFT`、`WING_RIGHT` 各 0–1 | 两边独立，整棵翼子树同步采样，包含位移和旋转 |
| 摆尾 | `TAIL_YAW` ±24°、`TAIL_PITCH` −10° 至 12° | 尾根到尾端按 1∶2∶3∶4 分配，正俯仰抬尾，尾刃继承末节姿态 |
| 呼吸 | `BREATH` ±1，正值吸气 | 胸部围绕髋部转动最多 0.6°，骨盆反向补偿，保留原脚位 |
| 重心 | `WEIGHT_SHIFT` ±1，负值下沉，正值上抬 | 站姿髋部目标带动胸腹和两条后腿。两脚错步，分别解算膝、跗和脚掌，保持脚爪落地 |

### 展收翼的时间含义

`wings(u)` 同时调两翼，之后仍可覆盖一侧。0 为收拢，1 为完全展开。展开时沿 `entrance.full` 第 0–84 帧前进。到达顶点后设置 `folding(true)`，再将数值从 1 降到 0，沿第 84–156 帧收回。路径选择作用于两翼。中途反向时沿原路径回退，可避免跳到另一条轨迹。这个数值表示动作进度，翼展宽度随原稿的节奏变化。

## 直播面捕

macOS 独立编辑器的「直播」页仅供本机预览。进入页面和「模拟试演」都不会开启摄像头。「Mac 相机」与「重连相机」使用系统默认摄像头。首次使用时由用户本人确认系统授权。视频在 Mac 本地处理，不录制、不上传云端。关闭摄像头、改用模拟试演、切到其他页或关闭窗口都会停止采集并清除本次校准。

[安卓 USB 直连](../tools/starry-night-editor/README.md#安卓-usb-直连--android-over-usb)使用手机浏览器的前摄。只有用户在手机上点「开启前摄」才会请求拍摄。页面最多每秒发送 24 帧，同时只处理一帧。手机切到后台后释放摄像头，Mac 端保持 USB 连接。离开直播页关闭连接，重连需要刷新手机页面。

单人入镜后，正对镜头、睁眼并自然闭嘴，点「正脸校准」。[FaceMapper](../tools/starry-night-editor/src/FaceMapper.java) 从最近 300 毫秒内选出姿态和表情接近的样本取均值。先减去两侧各自的基准，再应用镜像和灵敏度（50%–200%）。头部、眉羽、视线和喙在小幅变化时加强平滑，明显动作快速跟随。眨眼独立处理。短暂看不到瞳孔时保持原方向 100 毫秒，再平滑回中。无人或多人入镜时暂停跟踪，恢复单人后自动继续。

视线用瞳孔相对两眼各自眼角中点的偏移估计，眼睑用于估计开合及检查瞳孔位置。头部俯仰较大时扩大纵向视线的中性区，减弱误动。两侧眉毛共用双眼中心间距换算的尺度与竖直方向，按偏航角余弦补偿转头时的投影缩短，补偿角度限制在 45°。直播采样时在父骨局部空间修正左眼虹膜的横向位移，让正面双眼向同一方向移动。这项修正仅在直播控制权重生效时应用，不改变时间轴、原稿或游戏采样。

在手机点[跟随测试](../tools/starry-night-editor/README.md#跟随测试--guided-check)后，每个提示持续约 2.5 秒。两次校准均取提示后 1.5 秒保持期内的合格样本。第一步正视用于头部测试，抬头后另设一步回正，用于视线及表情测试。普通动作忽略切换后的第一秒，两次眨眼分别提示，按两段内双眼闭合再睁开的完整次数统计，抬眉还要和最后回中时的眉位比较。汇总固定按镜像、100% 灵敏度测量映射输出。回中抖动为相邻帧转头和点头角变化量的均方根，受采样帧率及真人微动影响。耗时分别在手机和 Mac 用各自的单调时钟计量，不能据此推算光学或显示延迟。

[LivePresets](../tools/starry-night-editor/src/LivePresets.java) 只控制双翼和尾巴。默认按「安静陪伴」（15 秒）、「展翼致意」（8 秒）、「轻快摆尾」（7 秒）依次轮换。按 `1`、`2`、`3` 分别循环其中一段，按 `0` 恢复轮换。切换预设时从当前姿势接续，头脸跟踪和 `idle.daily` 待机继续播放。直播输入不写入姿势或动作文件。

### 直播与手调如何共存

1. 采集端构造不可变的 `Pose` 快照，在播放线程调用 `controls.capture(pose, sourceMillis, confidence)`。输入使用同一单调时钟，重复、乱序、无面部通道或置信度不在 0.5–1 的样本会被拒绝。上游负责设备校准、转轴转换和过时数据清理。
2. 真人优先。完整快照接管全部 `tracked` 头脸通道，缺项回中。面捕不能写入冠羽、翼、尾、呼吸和重心。直播期间触发的手调预设只能通过这七条龙身通道生效。
3. 每个播放帧调用一次 `controls.tick(deltaMillis)`。教程近景已代为推进，回看记录时暂停。缺帧先保持 180 毫秒，再用 320 毫秒平滑交回当前基础动画、追视和对白。恢复后最长 120 毫秒重新接管。丢帧期间手调头脸仍被屏蔽。直播使用待机片段作为底层时，失跟会自然回到待机。
4. 明确退出时调用 `stopCapture()`，立即交回手调并允许新设备重新计时。若要无缝退出，可先对齐最后的真人姿态与目标姿势。`reset()` 同时撤销两种控制。

## 验收

- [控制通道测试](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRigControlsTest.java)核对限幅、显式零、优先级、乱序、超时和恢复。
- [姿态测试](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialDragonTest.java)覆盖原动画混合、局部控制、口型与追视冲突、单眼闭合、近景边界和跨片段定位。
- [身体测试](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRigBodyTest.java)对照左右翼子树、两条展收轨迹、呼吸、重心、足爪和尾刃。
- 开发客户端使用脚本输入录制 504 帧，验证点头、眉眼、开喙、模拟面捕、错开展收双翼和摆尾。该录制仅验证姿势控制与渲染。
- [直播投影测试](../tools/starry-night-editor/test/LiveProjectionTest.java)核对正面双眼同向、镜像和失跟淡出。[引导测试](../tools/starry-night-editor/test/FollowCheckTest.java)检查方向反转、缺瞳、漏眨、眉羽残留、过期帧及校准不足。真人结果和测量范围见[验收记录](node-tutorial-progress.md#验收与后续)。
