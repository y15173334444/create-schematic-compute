# ADR-0001 连线绑定稳定 pinId，而非整数引脚索引

- **状态**：Accepted（v1.2.4 落地）
- **决策时点**：v1.2.4 施工前，完整方案见 [`../v1.2.4-pin-id-stability-plan.md`](../v1.2.4-pin-id-stability-plan.md)（2026-11-27 补记为 ADR）
- **影响面**：`graph/NodeConnection`、`graph/GraphNode`、`graph/NodeGraph`、`graph/OpExecutor`、`graph/PinId`、`client/editor/NodeRenderer`、`client/editor/GraphEditor`、`network/BusChannelHelper`（计划书写作 `compat/`，该类后已迁至 `network/`）

## 背景

连线原本以「列表位置」为身份：`(fromId, fromPin)` / `(toId, toPin)` 全是 `int` 索引。这在**引脚集合固定的节点**上没问题，但在三类**动态引脚**上全部失效：

| 系统 | 触发 | 症状 |
|---|---|---|
| BUS 频段 | 插入 / 重排 / 删除中间频段 | 连线按位置漂移；`syncBandsFromServer` 干脆清空全部连线 |
| FORMULA 输入 | 公式增删变量（每次按键都可能触发） | 连线消失，或画在错误的 Y 位置 |
| ENCAP I/O | 拖动 I/O 子节点改变排序 | 连线跟错引脚，数据流翻转 |

三者根因相同：引脚被增删重排后，旧索引指向了**另一个**引脚。此前 FORMULA 侧做过临时修复（消除 `inputLabel()` 副作用），但那只是止住渲染层症状，索引即身份的问题没动。

## 决策

**连线身份 = 不可变字符串 `pinId`；整数索引降级为缓存。**

- `NodeConnection` 增 `fromPinId` / `toPinId`（可空，兼容旧图）；`fromPin` / `toPin` 保留但只作渲染缓存，由 `NodeGraph#rebuildInputCache()` 派生。
- `pinId` 取各系统**本来就稳定的语义标识**作为参段，不新造一套编号：
  - FORMULA 输入 = 变量名（`cachedScript.inputVars`）
  - ENCAP I/O = 子节点 `nodeId`
  - BUS 频段 = 频段名（`band_0` / `band_1`）
- 统一存 `String`，避免 int/String 双轨。
- **v1.3.0 起 pinId 带类型段**：形状为 `类型码:参段`（`PinId.format`，如 `f:A`、`bus:band_0`），参段仍是上面的稳定标识；类型段让「同名不同载荷」的引脚可区分，旧无段形态的兼容读取只留在 `GraphMigration`。
- 旧图加载期一次性迁移（`整数索引 → pinId`）并立即回写，不留新旧混存。

## 备选方案与被否原因

- **REWIRE 重编号**（`v1.2.5-plan-resolved.md` 方案 2）：每次重排都要在一条路径上算出新索引并广播。被否：每条重排路径都要维护重编号逻辑，且多端并发重排时还得定序；pinId 让「重排」这件事对连线**不可见**，直接消灭这类代码。
- **按系统各自打补丁**（已做的 FORMULA 临时修复路线的推广）：被否：三个系统三份补丁，根因仍在，且每加一种动态引脚就再补一份。
- **只给动态引脚加身份、固定引脚维持索引**：被否：两套身份判定会让连线判等、去重、序列化都出现分叉，正是双轨漂移的入口。

## 后果

- **重排不再需要任何广播**：ENCAP 拖动 I/O、BUS 重排频段只改变 `pinId → index` 映射，连线身份不变，渲染自动跟随。
- **只有增删引脚改变连线集合**，走既有 connect / disconnect op 即可；删频段只断该频段名上的连线，不再「只删最后一个」或「全清」。
- **改名不丢线**（本条在 v9 类型段落地时被强化）。频段改名由 `NodeGraph.reconcileBands` → `retargetPinId` 原地重绑到新 pinId（`NodeGraph.java:453`、`:508`、`:565`）；仅当对端类型不匹配时才剪线。测试锚 `graph/BusBandRenameRebindTest`。**注意**：这与决策当时「改名 = 断线」的初版语义相反，初版那条已被后续实现取代。
- **引入 `pinId → index` 线性查找**，可接受：FORMULA 输入引脚 ≤26（`GraphNode.java:219`）、BUS 频段 ≤64（`OpExecutor.MAX_BANDS`），必要时按 `bandsDirty` 缓存 map。
- **序列化新增 `fPinId` / `tPinId` 字段**；只读旧字段的第三方实现会看不到新连线语义（本仓无此约束）。
- **迁移在加载期一次完成，随即置脏、随下一次存档写回**（`NodeGraph.java:727-730` 迁移，`GraphHost.java:1253` `markDirty()`）——不是同步落盘，但也不会让旧形态在下一次保存时复活。迁移前若 `dynamicInputCount` 与公式不符，需先 `ensureScriptParsed()` 拿到正确 `inputVars` 顺序。

## 验证锚

- `NodeConnection.java:16-19`（字段与语义注释）、`:44-45`（可选写入 NBT）
- 计划书 §7 的六条验收（FORMULA 增删变量 / ENCAP 拖动 / BUS 中间插入 / 旧图迁移 / 多人同步 / 固定引脚回归）
