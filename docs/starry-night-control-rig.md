# 洛星遥 v31 控制骨架

> ✅ 2026-12-31 已完成 17 条控制通道、分部位联动、离线采样和模拟面捕输入。<br>
> ✅ 继续使用 [v30 模型和动画](node-tutorial-progress.md#动画索引)，角色资产沿用[单独的 ARR 声明](../assets-src/starry_night/LICENSE)。<br>
> ✅ [v32 独立编辑器](../tools/starry-night-editor/README.md)已接入，可手调并保存项目姿势。<br>
> ✅ [v33 时间轴](../tools/starry-night-editor/README.md)已支持跨片段姿势补间与独立动作文件。<br>
> 🔶 后续接入真实摄像头采集。本版不打开摄像头，不采集或传输人脸数据。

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

### 直播与手调如何共存

1. 采集端构造不可变的 `Pose` 快照，在播放线程调用 `controls.capture(pose, sourceMillis, confidence)`。输入使用同一单调时钟，重复、乱序、无面部通道或置信度不在 0.5–1 的样本会被拒绝。上游负责设备校准、转轴转换和过时数据清理。
2. 真人优先。完整快照接管全部 `tracked` 头脸通道，缺项回中。面捕不能写入冠羽、翼、尾、呼吸和重心。直播期间触发的手调预设只能通过这七条龙身通道生效。
3. 每个播放帧调用一次 `controls.tick(deltaMillis)`。教程近景已代为推进，回看记录时暂停。缺帧先保持 180 毫秒，再用 320 毫秒平滑交回当前基础动画、追视和对白。恢复后最长 120 毫秒重新接管。丢帧期间手调头脸仍被屏蔽。直播使用待机片段作为底层时，失跟会自然回到待机。
4. 明确退出时调用 `stopCapture()`，立即交回手调并允许新设备重新计时。若要无缝退出，可先对齐最后的真人姿态与目标姿势。`reset()` 同时撤销两种控制。

## 验收

- [控制通道测试](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRigControlsTest.java)核对限幅、显式零、优先级、乱序、超时和恢复。
- [姿态测试](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialDragonTest.java)覆盖原动画混合、局部控制、口型与追视冲突、单眼闭合、近景边界和跨片段定位。
- [身体测试](../src/test/java/io/github/y15173334444/create_schematic_compute/client/editor/TutorialRigBodyTest.java)对照左右翼子树、两条展收轨迹、呼吸、重心、足爪和尾刃。
- 开发客户端使用脚本输入录制 504 帧，验证点头、眉眼、开喙、模拟面捕、错开展收双翼和摆尾。仅验证姿势控制与渲染，尚未测量真实采集延迟。
