# ADR-0008 客户端不建本地求值器，只消费 EvalSnapshot

- **状态**：Accepted（溯及追认；由一次失败架构确立）
- **决策时点**：`EvalSnapshot` 引入时（其 javadoc 记录了被替代的旧架构）；2026-11-27 成文
- **影响面**：`graph/EvalSnapshot`、`network/ClientboundGraphEvalPacket`、`client/` 全部渲染与 HUD、`blocks/` 宿主 BE

## 背景

最早的架构里，客户端每帧 `new GraphEvaluator(...)` 并调用 `evaluate()` 来画图。它从静态 `SignalBus` 读输入——而 `SignalBus` 在客户端**始终为空**。结果是 `PRIVATE_IN` 与 `BUS_IN` 恒为 0：图能画出来，但所有需要跨方块信号的节点在客户端永远显示零。

这不是实现 bug，而是**能力缺失**：客户端根本不持有服务端的信号面（其它方块、总线、seat 输入、本体 tick 状态）。任何「客户端本地补算」的方案都会撞上同一堵墙，差别只是撞在哪一天。

## 决策

**求值只发生在服务端；客户端唯一的读取形态是不可变的 `EvalSnapshot`。**

- `GraphEvaluator` 只在服务端构建：主求值器在 `GraphHost`（`GraphHost.java:738`、`:809`），封装子图的求值器在 `EncapEval.java:80`；每个 tick 求值后生成 `EvalSnapshot`，经 `ClientboundGraphEvalPacket` 广播给追踪客户端（内容相同则跳过重发，`GraphHost.java:957`）。
- 客户端渲染、HUD、显示方块、监视器全部读快照；「预览」与「权威显示」是同一份数据。
- 客户端**可以**引用 `GraphEvaluator` 内的常量契约（例如 `SeatInputState.JOYSTICK_SCALE` 的缩放口径），但**不得持有实例、不得调用 `evaluate()`**。
- 哨兵：`SyncedGraphBlockEntity` 不得自建求值器，两路 recompile 必须转发到 `GraphHost`——由测试源锚钉住（`NodeAdmissionGateTest`）。

## 备选方案与被否原因

- **客户端本地求值以消除延迟**：被否——见背景，客户端缺输入面；即使把输入也一并同步，那也只是把服务端求值复制一遍，得不偿失。
- **「客户端求值但只作预览」**：被否——用户无法区分预览值与权威值；而且要维护 113 种节点类型 + 自定义节点的第二套实现，等于永久双份语义。
- **只对「纯函数子集」本地求值**：被否——子集边界会随节点类型演化而腐化（先是算术，然后有人想加 clamp，再加内置函数），最终等价于第二套求值器，且分叉是静默的。
- **发送完整 `EvalSnapshot` 之外再发原始输入让客户端算**：被否——正是 ADR-0003 禁止的「本端重算权威值」。

## 后果

- **接受表现滞后**：客户端显示跟随服务端 tick 广播，不追求零延迟；这是换取单一语义的代价。
- **新增节点类型只实现一次**（服务端求值），客户端只写渲染——这让「新增节点」的成本显著低于双实现架构。
- **自定义节点的求值回调也只在服务端执行**（`api.CustomNodeContext`），第三方不能假设回调在客户端跑。
- **架构由测试守卫，而非靠记忆**：`NodeAdmissionGateTest` 直接扫源码断言「不许 `new GraphEvaluator`」。这类源锚比文档有效——它会在违规的**下一次构建**失败。新增类似边界时优先写源锚。
- **若将来确需零延迟交互**（如拖拽时的即时反馈），正确路径是**预测 + 回滚**（客户端先假定一条本地结果，权威快照到达后纠正），而不是让客户端获得求值权。真要做，需要新 ADR。

## 与 ADR-0003 的关系

[ADR-0003](./0003-server-authoritative-state.md) 是广义原则（跨端共享状态服务端单一权威）；本篇是它在**求值**这一处的可执行版本：它回答的是具体的「客户端能不能有一个自己的 `GraphEvaluator`」，并给了可被测试执行的形式。若两者冲突，以 0003 的原则为准，不得用本篇的措辞去推导「其它权威值也可以在客户端算」。

## 验证锚

- `graph/EvalSnapshot.java:7-24`（javadoc 记录了被替代的旧架构与失败原因）
- `graph/EvalSnapshot.java:26`（不可变 record；`EMPTY` 常量在 `:31`）
- `src/test/java/.../graph/NodeAdmissionGateTest.java:287-296`（源锚：继承线零自建求值器）
- `client/` 包内 `new GraphEvaluator` 零命中（2026-11-27）
