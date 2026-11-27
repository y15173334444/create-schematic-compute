# ADR-0007 持久化 NBT 格式变更一律升版本并写迁移步骤

- **状态**：Accepted（溯及追认）
- **决策时点**：版本化始于 v0→v1 迁移（`GraphMigration` 首步）；2026-11-27 成文
- **影响面**：`graph/NbtVersions`、`graph/GraphMigration`、`graph/GraphNode`、全部宿主 BE 的 `saveAdditional`/`loadAdditional`

## 背景

图持久化在宿主方块的 NBT 里，而玩家的存档寿命远长于任何单个模组版本——世界不会因为升级模组而重置。这意味着**每一份旧图都必须在未来版本里仍能打开**。

字段增删如果靠「读不到就用默认值」的容错读取，会出现一个静默的语义改写：旧图里**没有**这个字段，新代码按新默认值理解它，玩家看到的图与作者当年画的图不是一张；更糟的是，存档一旦再保存，原始形态就永久消失，事后无法判断是「旧图本来没有」还是「数据坏了」。

## 决策

**任何持久化格式变更都成对出现：`DATA_VERSION` +1，并在 `GraphMigration.STEPS` 追加一步 `vN→vN+1`。**

- 版本号单一真相源 = `NbtVersions.DATA_VERSION`；NBT 键 = `data_version`；缺失视为 `0`（版本化之前的遗产存档），同样走链。
- `GraphMigration.migrate()` 在**加载期**链式执行，直到达到当前版本；迁移的**目标形态是 NBT**，每一步以 tag 为输入输出。唯一的例外是 pinId 派生：V3→V4 与 V8→V9 会先 `GraphNode.load` 出运行期节点、调 `inputPinId`/`outputPinId` 拿 pinId，再写回 tag（`GraphMigration.java:292-307`）——这是刻意的「单一真相源」：pinId 只在一处推导，不在迁移里另写一份解析。除这类复用运行期方法的地方，迁移不依赖对象模型的其余部分。
- 每一步只负责 `N→N+1`，可以很笨（改名、拆字段、折叠旧参数），但必须可独立测试。
- 每条迁移配测试，用 **NBT tag 构造旧形态**（不是构造对象再序列化——那测不到真实的旧存档形态）。
- 破坏性变更与新增字段**同规格**：新增字段也要升版本，因为「缺字段」与「字段为空」的语义必须可区分。

## 现状

- `DATA_VERSION = 9`（v9 = 1.3.0 的类型化 pinId / `bandTypes` 声明表）。
- 迁移链 `v0→v1 … v8→v9` 共 9 步，首步即确立「NodeType 存稳定字符串 id 而非枚举序号」这条铁律（枚举序号一旦重排就是全图错乱）。
- 迁移测试示例（真正调 `GraphMigration.migrate` 的）：`PinTypeMigrationTest`、`EncoderResetPinMigrationTest`、`MusicPlayModesTest`、`PidDeadbandTest`、`AngleUnwrapModeTest`。注意 `NodeAllowanceMigrationTest` **不是** NBT 迁移测试（它测准入名单），别按名字误归。

## 备选方案与被否原因

- **容错读取（missing → default）**：被否——无法区分「旧图没有该字段」与「新图字段为空」，且旧图保存后信息永久丢失。
- **一次性大迁移脚本 / 外部工具**：被否——玩家分散在多个历史版本，模组无法要求他们先跑外部工具；只能是链式按需迁移。
- **只对破坏性变更升版本**：被否——「新增可空字段」在新旧代码间的语义差异同样构成数据歧义，成本只是多一步迁移，收益是版本号始终等于「读取该 tag 的代码形态」。

## 后果

- **格式变更是两步动作**：改读写代码 + bump 版本 + 加一步迁移。只做前者的 PR 应被驳回。
- **迁移只向前、不向后**：`ver >= DATA_VERSION` 时原样透传、不报错。因此**不要用旧版本打开新存档再保存**（新版字段不在旧版读写集合里），回退版本前先备份存档。
- **迁移代码少但长期存在**：`GraphMigration` 会一直增长，这是可接受的；每一步都很小，且被测钉住。
- **与 [ADR-0001](./0001-stable-pinid-connection-binding.md) 的交互**：pinId 迁移就是在加载期一次性完成并回写——同一原则，别把「兼容旧字段」的临时分支留成常规路径。
- **测试形态被约束**：迁移测试必须直接拼 NBT tag，这反过来要求迁移函数保持「只依赖 tag」的形态。

## 验证锚

- `graph/NbtVersions.java`（`DATA_VERSION = 9`、`VERSION_KEY = "data_version"`、缺键返回 0）
- `graph/GraphMigration.java:45-88`（`STEPS` 数组与链式 `migrate`）
- `graph/GraphMigration.java:90-98`（v0→v1 的变更说明，第一条即「NodeType 用稳定字符串 id」）
