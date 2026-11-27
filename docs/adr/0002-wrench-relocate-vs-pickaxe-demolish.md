# ADR-0002 扳手 = 搬迁（NBT 随物品）/ 镐挖 = 拆除（纯物品），双路径保留

- **状态**：Accepted（溯及追认）
- **决策时点**：v1.0 系列方块定型期，逐块复制 `AmplifierComputerBlock` 模板形成；2026-11-27 补记为 ADR。方块数随时间增长，历史锚点：`v1.2.4` 7 个注册方块 → `v1.2.5` 9 个 → 现 12 个（2026-11-27：12 个注册方块 / 12 处 `onSneakWrenched` 覆写 / 12 张战利品表，一一对应）
- **影响面**：`blocks/` 下全部持有节点图的方块、`src/main/resources/data/*/loot_table/blocks/`

## 背景

持有节点图的方块里存的是**用户数据**（整张图、频道/频段、显示配置），不是可从方块状态重建的东西。破坏方块有两条现实路径：

- Create 生态的**扳手**（潜行 + 右键）：玩家用它搬动方块，语义是「把这块挪走」。
- **镐挖 / 爆炸**：语义是「拆掉」。

标准 Minecraft 掉落只带 `BlockState` + 方块实体数据组件，而 BE 未组件化时，掉落物是**白板物品**——挖掉再放回去，图就没了。

## 决策

**两条路径语义分开，各走各的实现，不统一。**

- 扳手（搬迁）：覆写 `IWrenchable#onSneakWrenched` → 先 `Block.getDrops` 拿本体掉落物，再对 BlockItem 掉落物调 `be.saveToItem(stack, registryAccess)`，NBT 随物品走。模板 = `AmplifierComputerBlock#onSneakWrenched`，全部方块同款。
- 镐挖 / 爆炸（拆除）：走普通战利品表，掉**不带 NBT** 的纯物品。
- 每个注册方块都必须有对应战利品表；新方块自查两处（战利品表管「掉不掉本体」，`onSneakWrenched` 管「NBT 跟不跟物品」），缺任一即实际丢数据。

## 备选方案与被否原因

- **Create 战利品表的 `minecraft:copy_components` 路线**：让掉落物通过数据组件携带 BE 数据。被否——要求 BE 数据组件化（`collectImplicitComponents` 等），改造范围覆盖全部持有图的方块（决策当时 9 块，现 12 块），且会与既有实现形成两套并行机制；收益不足以抵消改造面。
- **统一成一条路径（挖掉也带 NBT）**：被否——「拆毁即弃」对玩家是合理预期，而且会让爆炸/铲平变成无损操作，等于取消「拆方块」这个动作的风险。
- **只用扳手搬迁、镐挖也带 NBT**：同上，且会让「拆除」失去意义。

## 后果

- **代码里存在刻意的双实现**，任何「统一一下」的重构都必须先读完本 ADR。
- 容易漏：新方块只写战利品表、忘覆写 `onSneakWrenched` → 扳手搬走会丢图（不报错，静默丢数据）。这是本项目历史上最容易重犯的一类缺陷。
- 模板复制是**有意的**，不是重复代码待抽象——各方块的 `saveToItem` 调用点需要与自己 BE 类型绑定，抽公共基类会把类型参数带进公共面，收益为负。
- 与 NBT 数据格式变更正交：本决策只管「数据跟不跟物品」，格式版本仍按 `NbtVersions.DATA_VERSION` 走迁移。

## 验证锚

- `blocks/AmplifierComputerBlock.java:96` 起的 `onSneakWrenched`（模板；`:102` `getDrops`、`:106` `saveToItem`）
- 每个注册方块的战利品表：`src/main/resources/data/create_schematic_compute/loot_table/blocks/*.json`
- 一一对应关系：`SchematicCompute.java:43-132` 的 12 处 `BLOCKS.register("…")` ↔ 12 张 `loot_table/blocks/*.json` ↔ 12 处 `onSneakWrenched` 覆写（2026-11-27）
- 自检清单见 `CLAUDE.md`「方块数据保留」
