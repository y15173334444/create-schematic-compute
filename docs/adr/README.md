# Architecture Decision Records

本目录记录**已经定案、且代码里看不出来**的架构决策。每个文件一件事，写完不再修改。

## 为什么需要它

代码只记录「是什么」，不记录「为什么不是另一种」。本仓有三类问题反复出现，只有 ADR 能治：

1. **刻意的不一致被当成 bug 抹平** —— 例如扳手搬迁 / 镐拆除的双路径，是设计意图而非缺陷。
2. **已实测否决的杠杆被重新立项** —— 性能线上每条关闭的杠杆都付过测量成本（见 [ADR-0004](./0004-rust-formula-core-ffi.md) 与 `../rust-backend-optimization.md`）。
3. **agent 朝「更通用」方向重构** —— 派发式开发下，agent 默认会抹平不一致；ADR 是它能读到的唯一「禁止推翻」清单。

与 `CONTEXT.md`（术语）和 `docs/*-plan.md`（过程记录）的分工：ADR 只回答**为什么选这个、否了哪些**。

## 规则

- **一次一决策**，一页。标题只写「决策」，不写「探索」。
- **不可变**：`Accepted` 之后只能加新 ADR 并标 `Superseded by ADR-NNNN`，不改历史。
- **编号只增不减**，四位补零（`0001`），文件名 = 编号 + 英文 kebab slug。
- **写一条的门槛**（三条全中才写）：① 当时有争议或付过代价；② 从代码读不出来；③ 重现的代价高。像「用 JUnit 5」这种不写。
- **状态**：`Proposed` → `Accepted` → `Superseded by ADR-NNNN` / `Deprecated`。
- **补记**（代码先落地、后来才有 ADR）在状态行标 `Accepted（溯及追认）`，并注明决策时点——不要假装当时写过。
- 正文中文即可（与 `docs/` 其余文档一致）；术语用 `CONTEXT.md` 的定义，不另造同义词。

## 索引

| 编号 | 决策 | 状态 |
|---|---|---|
| [0001](./0001-stable-pinid-connection-binding.md) | 连线绑定稳定 `pinId` 字符串，而非整数引脚索引 | Accepted（v1.2.4） |
| [0002](./0002-wrench-relocate-vs-pickaxe-demolish.md) | 扳手 = 搬迁（NBT 随物品）/ 镐挖 = 拆除（纯物品），双路径保留 | Accepted（溯及追认） |
| [0003](./0003-server-authoritative-state.md) | 跨端共享状态服务端单一权威，客户端不重算、不下调 | Accepted（溯及追认） |
| [0004](./0004-rust-formula-core-ffi.md) | 公式求值走 Rust FFI，Java 解释器保留为无 native 兜底 | Accepted（2026-11-14） |
| [0005](./0005-flat-graphnode-single-class.md) | `GraphNode` 单类 + `NodeType` 枚举，不建继承体系 | Accepted（溯及追认） |
| [0006](./0006-performance-claim-evidence-gate.md) | 性能主张必须有可信判定门；已关闭的杠杆不重开 | Accepted（2026-11-20） |
| [0007](./0007-nbt-version-bump-with-migration.md) | 持久化 NBT 格式变更一律升版本并写迁移步骤 | Accepted（溯及追认） |
| [0008](./0008-client-consumes-eval-snapshot-only.md) | 客户端不建本地求值器，只消费 `EvalSnapshot` | Accepted（溯及追认） |
| [0009](./0009-node-allowance-by-category.md) | 节点准入 = 分类白名单 + 类内黑名单，且在服务端门上判 | Accepted（2026-09-25） |

## 候选但尚未成文

2026-11-27：原列在此的三条已分别成文为 [0006](./0006-performance-claim-evidence-gate.md)、[0007](./0007-nbt-version-bump-with-migration.md)、[0008](./0008-client-consumes-eval-snapshot-only.md)。当前无候选。

候选先记在这里，等有第二个人（或第二天的自己）需要引用它时再抽成单篇——**不为了让目录整齐而造 ADR**。判断标准仍是上面三条门槛。

## 阅读方式

`docs/agents/domain.md` 要求 agent 在动某区域前读相关 ADR。新增 ADR 后无需改该文件（它按目录读）；但若某条 ADR 改变了工作方式（例如引入新契约），在对应 `docs/code-architecture.md` 小节加一句指针。
