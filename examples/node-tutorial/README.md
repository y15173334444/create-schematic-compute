# 平均值节点教程示例 / Average node tutorial example

在蓝图机里，将鼠标停在常驻节点库或画布上的「平均值」节点上，长按 **W**。
教程依次把 4 接到 A、8 接到 B。练习时试试交换输入，两种接法都得到 6。

In the blueprint computer, hover over **Average** in the pinned node library or on the canvas
and hold **W**. The demo connects 4 to A and 8 to B. Swap the inputs in practice and the
average is still 6. Both solutions pass.

## 接入自己的附属 / Use this in your addon

在仓库根目录用 JDK 21 运行 `./gradlew jar tutorialExampleJar`。主模组在 `build/libs`，
示例附属在 `build/examples`。在 Minecraft 1.21.1 的 NeoForge 环境里，两端都安装这两个包及主模组依赖。
示例单独打包，主模组不会自动添加平均值节点。

Run `./gradlew jar tutorialExampleJar` with JDK 21 at the repository root. Install the main mod
from `build/libs`, the addon from `build/examples` and the main mod's dependencies on both sides
of a NeoForge 1.21.1 setup. The Average node ships only in the separate addon.

将 [src/main](src/main) 下的 Java 和资源文件放进自己的附属工程时，请一并调整
[模组声明](src/main/resources/META-INF/neoforge.mods.toml)。编译和运行都要用包含
`CustomNodeTutorials` 的 CSC 构建。实验期的 API 版本号 `0.1.0` 无法区分这些构建。

When copying the Java and resources from [src/main](src/main) into your addon, update the
[mod descriptor](src/main/resources/META-INF/neoforge.mods.toml) too. Use a CSC build containing
`CustomNodeTutorials` at compile time and runtime. Several experimental builds share API version `0.1.0`.

1. [AverageAddon.java](src/main/java/example/tutorial/AverageAddon.java) 在模组构造期注册节点和服务端求值逻辑，再调用 `admitToHost` 让蓝图机允许添加该节点。
   Register the node and its server-side behavior during mod construction. Call `admitToHost` to let players add it to the blueprint computer.
2. [AverageTutorial.java](src/main/java/example/tutorial/client/AverageTutorial.java) 在客户端初始化时调用 `CustomNodeTutorials.register`。在节点所属模组的事件中传入注册节点时的同一个 `AVERAGE` 实例。
   Call `CustomNodeTutorials.register` during the owning mod’s client setup with the same `AVERAGE` instance that registered the node.
3. [zh_cn.json](src/main/resources/assets/csc_tutorial_example/lang/zh_cn.json) 和 [en_us.json](src/main/resources/assets/csc_tutorial_example/lang/en_us.json) 提供节点标题、引脚名、对白和画布提示。改用自己的模组 ID 时，同步修改资源目录与翻译键。
   The language files supply the node title, pin labels, dialogue and captions. When changing the mod ID, update the asset directory and translation keys too.

## 修改课程 / Adapt the lesson

- `mean` 是示例图里的目标节点名，`csc_tutorial_example:average` 是注册的类型 ID。连线按引脚 ID 匹配，输入 A 用 `float:0`，B 用 `float:1`。
  The target key `mean` identifies a node in this example graph. Its registered type ID is `csc_tutorial_example:average`. Wires use pin IDs, with `float:0` for A and `float:1` for B.
- 两个 `Demo` 依次加线。每个 `Scene` 列出当前全部连线和预设读数。演示结束的接法标为 `CORRECT`，交换输入标为 `ALTERNATE`。两根线来自同一个常量时，`RETRY` 提示换掉一根。
  Each `Demo` adds one wire. Each `Scene` lists the complete wiring and a scripted readout. Use `CORRECT` for the final demo wiring and `ALTERNATE` for swapped inputs. When both wires come from one constant, `RETRY` explains how to replace one.
- 客户端只展示预设读数。更改服务端算法后，检查每一幕的读数和对白。只做演示时，将 `practice` 设为 `null`。
  The client displays scripted values. After changing the server calculation, review each scene's readout and dialogue. For a demo without practice, set `practice` to `null`.

## 在仓库根目录验证 / Verify from the repository root

使用 JDK 21 编译示例并运行集成测试。 / Use JDK 21 to compile the example and run its integration test.

```sh
./gradlew testClasses
./gradlew test --tests '*AddonTutorialTest'
```
