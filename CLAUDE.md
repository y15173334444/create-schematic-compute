## Agent skills

### Issue tracker

GitHub Issues，外部 PR 也作为 triage 需求来源。见 `docs/agents/issue-tracker.md`。

### Triage labels

使用默认的五个 triage 标签名：`needs-triage`、`needs-info`、`ready-for-agent`、`ready-for-human`、`wontfix`。见 `docs/agents/triage-labels.md`。

### Domain docs

单上下文布局 — 根目录下的 `CONTEXT.md` + `docs/adr/`。见 `docs/agents/domain.md`。

## 项目规范 / Project Conventions

> 从现有代码与提交历史提炼的约定。改动代码 / 提交 / 文档时遵循以下规范。

### 代码规范 / Code Style
- **双语注释**：`graph/`、`blocks/`、`network/` 等核心源码的注释保持中文+英文双语（中文为主）。新增代码必须延续此约定。
- **扁平数据结构**：节点共用 `GraphNode` 单类、不建继承体系，用 `NodeType` 枚举区分类型。
- **服务端权威**：求值只在服务端（`GraphEvaluator`）；客户端只消费 `EvalSnapshot`，不建本地求值器。
- **单一真相源**：FORMULA 引脚解析与求值共用 `node.cachedScript`（`ensureScriptParsed()`），避免双缓存漂移。
- **稳定 pinId**：连线绑定 `fromPinId/toPinId`（v1.2.4+），不要回退到纯整数索引绑定。

### 权威状态与数据面 / Authoritative State & Data Plane
- **单一权威**：跨端共享的状态（图数据、频道/频段定义、冲突标志）只在持有权威的一侧计算（本仓 = **服务端**）。客户端可以补足它**本地能证明**的部分，但**绝不下调它证明不了的部分**。
  （曾出现：客户端把冲突标志重算成「仅同图重名」，抹掉了服务端送来的跨方块冲突。）
- **最小数据面**：权威值变化时只发**与该变化等量**的数据（节点级 op / 针对性数据包），**不要**用整图 NBT 推送代替 —— 那会冲掉正在进行的编辑（`isGraphReplaceBlocked(pendingLocalOps)` 这类守卫正是为它存在的）。
  （曾出现：为了通知一个频段列表的变化而走整图推送，与正在编辑的玩家相互覆盖。）
- **不本端重算权威值**：本端推导（读缓存 / 注册表 / 启发式）只允许作为**一次性初始化**或**可证明的补充**，不得成为每 tick / 每次收包后的常规路径。
  （曾出现：客户端每帧按本地频段表刷新 BUS_IN 频段 —— 各端各自推导导致分叉，并覆盖服务端刚下发的权威值。）
- **权威值必须被持续维护**：不能假设「解析一次就永远正确」。定义变化后**所有**持有该值的实体都要被更新到（含其它方块 / 其它宿主）；**自愈式不变量优于一次性事件推送**。
  （曾出现：只刷新「发起变更的那个方块」，其它方块里的旧值永远过期，且重开界面也无效 —— 因为权威侧自己的副本就是旧的。）
- **命名对齐要检查两端**：把 A 的值对齐给同名的 B 时，**A 与 B 都要过资格检查**（是否持有权威、是否冲突 / 失效）。
  （曾出现：只检查来源、没检查目标，把频道持有者的频段图写进了冲突节点，毁掉它自己的图。）
- **同一规则一处写清、全路径一致**：例如「冲突的 BUS_OUT 不拥有频道」这条同时出现在解析、对齐、求值、上传、推送等多条路径上；新增同类路径时必须带上同样的守卫 —— 也要警惕**条件永假**的「死守卫」（看起来有保护，实际从未生效）。
- **动手前自问三句**：这个值由谁权威决定？我发出去的数据是否刚好等于这个变化？我本端算的东西会不会覆盖别人算的？

### 方块数据保留 / Block Data Retention
- **扳手收回保存 NBT 走模组自有通道**：持久化用户数据（节点图等）的方块必须覆写 `IWrenchable#onSneakWrenched` —— `Block.getDrops` 后对 BlockItem 掉落物调 `be.saveToItem(stack, registryAccess)`（`AmplifierComputerBlock` 模板，全部方块同款）。**不走** Create 的战利品表 `minecraft:copy_components` 路线——那要求 BE 数据组件化（`collectImplicitComponents`），改造大且与既有 9 块不一致。
- **新方块自查两处**：战利品表（掉落本体）+ `onSneakWrenched` 覆写（NBT 随物品）。缺任一即挖掉/搬动丢数据；每个注册方块都要有对应战利品表。
- **双路径是设计意图，不是缺陷**：扳手（潜行+右键）= **搬迁**，NBT 随物品保留；镐挖/爆炸 = **拆除**，掉不带 NBT 的纯物品——对玩家侧合理（拆毁即弃）。不要把后者当 bug 修复。

### 并行会话与 worktree / Concurrent Sessions & Worktrees
- 主工作树可能是**多个并发会话的公共施工面**：长任务 / 独立探索线一律走隔离 worktree（`git worktree add`），不在主仓工作树长驻异支；动别的分支前先问归属。
- 新 worktree 检出后立即 `git config core.autocrlf false` + `git rm -r . && git checkout HEAD -- .` 重检为 LF——否则全树 CRLF 打破多行源码锚测试（`core.autocrlf=true` 环境必踩）。

### 提交规范 / Commit Convention
- Conventional Commits 风格，英文 subject：`fix:` / `feat:` / `perf:` / `docs:` / `test:` / `refactor:` / `revert:` / `test+fix:`。
- 需要版本标注时可加 `vX.Y.Z: ...` 前缀。
- 一次提交聚焦一件事；文档与代码改动分开提交。
- **禁用 `git add -A`**：逐文件 / 逐路径 add——防 CRLF 化混入源码锚文件、防未跟踪下载物误入库（`tools/sable-compat/jars/` 有 .gitignore 挡着，但下载物类目录一律别扫）。

### 文档规范 / Docs Convention
- `CHANGELOG.md` 是**权威变更日志索引**：每版本一文件在 `changelog/`（WIP = `changelog/unreleased.md`，发版时转正为版本文件、另起新 WIP），发布前更新；README 的 Changelog 小节只保留链接。**已发布版本文件不改写。**
- `docs/` 规划/分析/计划类文档**中文即可**（2026-11-08 拍板：中文 token 高密度，不写双语正文），带状态横幅（✅ 已解决 / 🔶 待办）与交叉引用；面向用户的文档（README/CONTRIBUTING/runbook）与 API javadoc 保持双语。
- 架构文档见 `docs/code-architecture.md`；改动架构时同步更新。

### 版本管理 / Versioning
- 升版本需同步两处：`gradle.properties` 的 `mod_version`（**单一真相源**；`build.gradle` 的 `version = mod_version` 自动派生，勿再手写双开——历史上双写漂移过）+ `CHANGELOG.md`（`changelog/` 版本文件与索引行；README 的 Changelog 版本表在版本标题变化时同步补行）。
- NBT 数据格式变更：提升 `NbtVersions.DATA_VERSION`，在 `GraphMigration` 添加迁移步骤并保持向后兼容。

### 测试规范 / Testing
- JUnit 5，运行 `./gradlew test`。
- `graph/` 核心逻辑（FormulaParser、GraphMigration、pinId 解析、OpExecutor）改动应配单元测试（`src/test/`）。
- **不进行查询日志轮询等待**：测试、构建、客户端/服务端运行一律**后台执行**，不在前台流式读日志或 sleep 轮询等待（占上下文、降效率）——等完成通知后只取一次最终结果（退出码/测试报告/关键输出）。

### 构建与运行 / Build & Run
- 客户端 `./gradlew runClient --no-daemon`，服务端 `./gradlew runServer`。**runClient 必须 `--no-daemon`**：daemon 起会在 early-display 字体初始化崩（unionfs NPE），HeadlessException 是噪声盖真因。
- 多人联调：`./gradlew runClient -Pusername=Player1` + `./gradlew runClient2 -Pusername2=Player2`。

### 正确关闭服务端 / 客户端 / Graceful Shutdown
> **切勿强杀**运行中的服务端/客户端 JVM（`kill -9`、`taskkill /F`、任务管理器「结束任务」）。强杀会跳过 Minecraft 的存档保存（`level.dat`、节点图 NBT 等），导致数据损坏——这是强杀的**预期后果**，**不是模组 bug**。排查 bug 前先确认损坏是否由强杀引起。

- **服务端（`runServer`）**：在控制台输入 `save-all`（先刷盘）→ `stop` 优雅退出（`stop` 本身也会先保存）。后台/无人值守运行时，通过 stdin 发送 `stop\n`，或用 tmux/screen 向窗口发送按键。等待日志出现 `Stopping server` → `Server stopped` 后再进行其他操作。
- **Headless 服务端（无窗口、stdin 为管道，如后台 `runServer`）**：控制台命令与 `taskkill`（无 `/F`）均不可达，**必须用 RCON**。已配置：`runs/server/server.properties` 中 `enable-rcon=true`、`rcon.port=25575`、`server-ip=127.0.0.1`（仅本机可连）。**重启服务端后生效**，之后运行 `powershell -ExecutionPolicy Bypass -File rcon-stop.ps1` 即可发送 `save-all` + `stop` 优雅关闭。
- **客户端（`runClient`）**：正常关闭游戏窗口（ESC → 退出 / 关闭窗口），Minecraft 会自动保存。不要强杀窗口进程。
- **Windows 环境**：确需终止进程时优先 `taskkill /PID <pid>`（发送窗口消息的优雅退出），**不要加 `/F`**。注意 `./gradlew --stop` 只停 Gradle daemon，不会保存游戏。
- **损坏判定标准**：只有**优雅停止后仍出现**的存档损坏 / 数据异常才可作为潜在 bug 上报；强杀后的损坏先恢复备份或重新生成世界再验证。

## 追问规则

当我提出任何方案、设计、架构决策、或实现方案——任何涉及在动手前需要在多个选择之间做取舍的情况——**主动调用 `grilling` 技能**进行压力测试。触发场景包括但不限于：
- "我要做 X"
- "我们应该用 Y"
- "方案是 Z"
- 任何架构或设计提案
- 任何非平凡的实现决策
- "A 还是 B？"

追问引擎会逐个质询设计的每个分支，在写代码之前解决决策依赖。能在代码库里验证的问题先查代码库，剩下的再追问我。

技能本体随仓（`grilling` / `grill-me` / `grill-with-docs` / `domain-modeling`，vendored 自 mattpocock/skills，MIT）——见 `.agents/skills/README.md`；用户全局同名副本须与仓库版保持同版。
