# ADR-0009 节点准入 = 分类白名单 + 类内黑名单，且是服务端权威门

- **状态**：Accepted（2026-09-25 实施；2026-10-24 按功能面复核）
- **决策时点**：`docs/node-category-allowance-plan.md`（已实施）；2026-11-27 成文
- **影响面**：`graph/NodeCategory`、`graph/NodeAllowance`、`graph/BlockNodeAllowances`、`client/editor/NodeAddMenu`、`blocks/*Screen`（`setNodeAllowance`）、`graph/NodeAdmission`（服务端加点门）、`api/CustomNodes`

## 背景

准入名单原本是**逐节点枚举**：决策当时 9 个宿主各写一份（`v1.2.6` 起为 12 个），数控齿轮箱 46 项、程序计算机 39 项……新增一个节点要同步改 10 处。

它不是「可能会漂移」，而是**已经漏了**：

- 齿轮箱与程序计算机**能做 `SIN`/`LOG`，却不能做 `ADD`，也不能比较大小**——缺的正是 `math_basic` 与 `GT/LT/GE/LE/EQ`。
- 蓝图走黑名单（默认放行），`STRESS`/`RPM` 与文档「仅动力宿主图」冲突，实际可放。

漏项的根因是结构性的：**同一份知识（某节点属于哪个功能面）被抄了 N 遍**，而每遍都靠人记得同步。

## 决策

1. **名单粒度 = 分类**。`NodeCategory` 定义 24 个类，覆盖全部 `NodeType` 且**仅覆盖一次**（`NodeCategory.of(t)` 非空是测试断言）。
2. **每个方块 = 宿主键 + 分类白名单 + 类内黑名单**（`NodeAllowance(hostKey, categories, exclusions)`）；`allows()` = 不在黑名单且其分类在白名单里。新增节点落进已允许的分类即自动可用。
3. **分类边界原则：一个分类要么被某个方块整类接受、要么整类不接受**；做不到就**拆类**，不加例外。为此 `sequential` 拆成 `sequential_acc` / `sequential_state`，`input` 拆成 `input_ctrl` / `input_view` / `input_motion`，并新开 `transmission` / `speed` / `radar` / `input_pose`。
4. **例外是稀缺预算，不是常规手段**。12 个宿主里 8 个**零例外**；`Blueprint` 2 项、`ControlSeat` 1 项、`Amplifier` 2 项（`SPEAKER_PLAY` + `AUDIO_OUT`），`Speaker` 2 项（`MUSIC` + `AUDIO_OUT`）。新增一处例外必须能说明为什么不能靠拆类解决。
5. **准入门在服务端，不在菜单**。加点 op（`ADD_NODE_REQUEST`）在应用之前过同一份名单，改包客户端无法绕过；客户端菜单只是同一名单的呈现。同一道门还承载每图节点上限（K10，1024）。
6. **CUSTOM 三重放行**：分类 `CUSTOM` 放行 + 服务端注册表 id 校验 + 宿主名单（`hostKey` 派生自名单常量本身，与 `api.CustomNodes.HOST_*` 别名同源，测试钉住「不许出现漂移字面量」）。
7. **旧档靠装载普查**：装载时把在场节点记入 census，在场即放行——名单收紧只约束**新建**，不会让已存在的图失效。

## 备选方案与被否原因

- **继续逐节点枚举**：被否——已实证漏项（见背景），且漏项是静默的，玩家只会觉得"这个机器做不了加法"。
- **在旧分类上给每个方块挂一串例外**：被否——`SPEED_CTRL` 被当时**全部 10 个方块**排除、`TX_OUT` 只有变速器要、`TARGET_OUT` 只有雷达要；这样做出来的例外清单会等于原来的清单，**等于没简化**。所以必须先切分类边界，再换机制。
- **进一步拆 `compare` / `math_func` / `vector` 三类来消除齿轮箱的例外**：2026-10-24 评估后否决——共享分类体系不动，改用「按功能面整类指派」表达。
- **只在客户端菜单过滤**：被否——改包客户端可直接发加点包；必须在服务端同一个门里判（与 ADR-0003 的权威原则一致）。

## 后果

- **新增节点只需决定归属分类**（一处），不再改 12 份名单——这是机制存在的全部理由。
- **分类归属错了是静默故障**：节点会从本该有它的宿主菜单里消失，且旧图不受影响，所以没人会报错。改 `NodeCategory` 必须当成跨宿主变更来审。
- **「刻意的缺失」必须写进名单注释**：`KineticGauge` 刻意不含 math/control/sequential、`Amplifier` 刻意不给数学/三角/脚本/控制，注释里都写了「想要时加类即可」。这些注释是防「顺手补齐」的唯一屏障——尤其对 agent：看到缺项时的默认动作是补上，而这里缺项是设计。
- **允许集变更有固定口径**：`NodeAllowanceMigrationTest` 把迁移前允许集固化为基线，断言「差异恰好等于已声明的变更」。改名单时先写声明，再让测试通过。
- **玩家可感知**：分类拆分与名单收紧改变菜单分组，需进 CHANGELOG。
- **ENCAP 过滤是两处、职责不同，都要看**：蓝图把 `ENCAP_INPUT` / `ENCAP_OUTPUT` 列为主图的类内黑名单（`BlockNodeAllowances.java:39`）；子图另有 `GraphEditor` 的子图过滤器只放行这两个类型。改其中一处时漏看另一处，就会出现「主图能放子图接口」或「子图放不进接口」。
- **旧档普查是装载时快照**：「删光节点后仍放行」是该口径的结果，不是 bug；撤销/回滚逻辑依赖它。

## 验证锚

- `graph/NodeAllowance.java:26-49`（hostKey 非空约束、`allows`）
- `graph/BlockNodeAllowances.java`（12 个宿主常量，每处带功能面注释）
- `graph/NodeCategory.java`（24 类）
- `NodeAllowanceMigrationTest:132-141`（每个 NodeType 有且只有一个分类）、`:145-148`（覆盖总数断言）、`:152-165`（例外钉子：只钉 Blueprint 2 / ControlSeat 1 / Amplifier 2 与 8 个零例外；**Speaker 的 2 项例外不在名单里，是测试缺口**）、`:167+`（允许集差异 = 已声明变更）
- `NodeAdmissionGateTest`（超名单加点拒绝、旧档普查放行、K10 上限 1024、D5「已注册 id 须名单登记」、`HOST_BLUEPRINT` 与 `BLUEPRINT.hostKey()` 同源）
- 计划书与复核：[`../node-category-allowance-plan.md`](../node-category-allowance-plan.md) §3 表、§7 功能面指派
