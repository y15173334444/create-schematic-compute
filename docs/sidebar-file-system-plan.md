# 侧栏「文件」面板：图文件系统 + 旧封装保存退役

> ✅ **已实施 / Implemented**（2026-11-28 立项并收官；拍板记录见 §2）
> 线：worktree `.worktrees/csc-file-system`，分支 `csc-file-system`（基点 0cf6fe5b）。实施提交：
> `23d4d669` 文档 → `9144e5bb` 格式核心 → `a114924c` 面板接线（新建图/撤销/重做）→ `1eae147c` 导出 → `c4175548` 导入 → `29da8522` 旧封装退役 → `04980719` 导入落地测试锚；1484 测试绿。
> 实机回归（F6 文件面板全扫 + 导入导出往返 + 双人协同导入收敛）待跑。
> ✅ Implemented (opened and closed 2026-11-28; rulings in §2). Manual in-game regression pending.

## 1. 背景与目标

图编辑器右缘侧边栏的「文件」板块（`GraphSidebar` 的 `Section.FILES`，由图标条封装图标打开）目前是**占位**：五个按钮（新建图 / 导入 / 导出 / 撤销 / 重做）只画不接（`fileBtnRect`/`fileBtnLabel`/`renderFilesPanel`，点击只吞不放行）。与此同时还存活着一套**旧封装保存系统**：`GraphPopups` 的 `exportEncapNode`/`importEncapNode`（单封装节点 → `<gameDir>/create_schematic_compute/exports/*.nbt`）与 `GraphEditor.openEncapImportExport`（已是孤儿方法，无调用者）。

本线目标：

1. **新文件系统落地**：把「文件」面板五个按钮接成真行为。文件命名 `<方块类型>+<数据>`；导出 = 默认全图、有选中时只存所选；导入 = 新增节点加入当前图。
2. **旧封装保存系统退役**：`exportEncapImportExport` 一族的封装语义删除；**旧版本（已发布 1.2.x）导出的封装文件保留导入**（该格式存在于已发布 tag，按「已发布形态」对待，导入兼容是本线的明确需求）。

交叉引用：`docs/graph-editor-sidebar-plan.md`（侧栏设计）、`docs/graph-editor-feature-face-split-plan.md`（落点守则：新弹窗→GraphPopups、GraphEditor 不再长功能面）、`docs/code-architecture.md`（服务端权威与数据面规则）。

## 2. 拍板记录（grilling 三问，2026-11-28）

| 分歧 | 拍板 |
|---|---|
| `<数据>` 指什么 | **存入的内容**（用户命名的存档名）；`<方块类型>` = 导入/保存时**验证**的对象 |
| 导入/导出对象粒度 | **导入 = 新增节点加入**（非整图替换）；**导出 = 默认全图，选择时保存所选**；旧封装保存系统**保存部分退役**、导入保留 |
| 方块类型验证口径 | **严格同型才可导**：文件来源类型 ≠ 当前宿主 → 拒绝导入 |

实现层裁量（可否决）：

- 文件格式载荷直接复用 `NodeGraph.save/load`（存档级 round-trip 面，`GraphMigration` 迁移自动生效）；封装级旧文件按单节点片段归一化。
- 导入走**专用 C→S 包 + Blob 分片**而非复制漏斗（`flushCopyGroup`）——后者是有损面（不发 `sig`（BUS_OUT 频道名）/`cid`/`ctp`（自定义节点稳定 id）/`busData`），文件系统要的是「与存盘同保真」。代价 = 导入不做撤销（旧系统同样没有；删除仍可用）。
- 新建图 = **全选 + 既有删除管线**（逐 `REMOVE_NODE` op、批量撤销组），可撤销、服务端权威、带确认弹窗。
- 目录：新格式放 `<gameDir>/create_schematic_compute/graphs/`；导入列表同时扫旧 `exports/`（兼容件）。目录集（根 / nbs / graphs）随客户端启动幂等创建（`ModFolders` 单源，IO 失败不崩启动；exports 退役为兼容扫描目录不再新建）——历史遗留「首次导出前玩家找不到导入落点」随批修复。
- 能力缝改名 `supportsEncapImportExport` → `supportsFileSystem`（语义随面走）。
- **三轮（2026-11-28，用户拍板「与其他侧栏组件一致」）**：拆掉宿主能力门——「文件」面板与其他侧栏组件同权常驻（12 宿主屏 12/12 都经 `setNodeAllowance` 设名单，导入/导出按各宿主类型戳与白名单自治），`supportsFileSystem` 查询整体删除。
- **二轮改版（2026-11-28，用户拍板「面板分视图」）**：新建图/导入/导出改为面板内子视图 + 滚动条，居中弹窗全部退役（详见 §6）。

## 3. 文件格式

### 3.1 新格式（`<方块类型>+<数据>.nbt`，未发版形态、不写兼容）

压缩 NBT（`NbtIo.writeCompressed`），根标签：

| 键 | 类型 | 语义 |
|---|---|---|
| `FormatVersion` | int | 文件格式版本，当前 1 |
| `SourceBlockType` | string | 来源宿主方块短 id（`blueprint`/`program_computer`/…），导入验证依据 |
| `Graph` | CompoundTag | `NodeGraph.save` 产物（含 `data_version`/`nodes`/`conns`/`customName`/`bookmarks`） |

- `<方块类型>` 取 `host.nodeAllowance().hostKey()` 去掉 `csc:` 前缀（与 `BlockNodeAllowances` 单源）。
- 文件名 = `<短方块类型>+<数据名>.nbt`；`<数据名>` 经 `sanitizeFileName` 清洗，重名自动 `_2.._999`（沿旧导出口径）。
- **文件名前缀只是列表过滤的快路径**；导入时以文件内 `SourceBlockType` 为权威验证（用户改文件名不绕过验证）。

### 3.2 旧版兼容（已发布 1.2.x 的封装导出文件）

识别 = 根标签**无** `FormatVersion` 且**无** `Graph` 键 → `GraphNode.load` 载入单节点（含 `subGraph`）→ 归一化为「单节点片段」走同一条导入管线。旧文件无来源类型戳 → **不参与严格同型验证**，任何宿主可导（节点级准入仍由服务端白名单把门）。

### 3.3 文件名解析

`<type>+<rest>.nbt` 按第一个 `+` 切分：左侧 ∈ 已知宿主短 id 集合 → 新格式文件（列表按类型过滤）；左侧未知或无 `+` → 兼容件（任何宿主可见）。`<rest>` 允许含 `+`（不再二次切分）。

## 4. 导出语义（纯客户端）

- **节点集**：进入导出视图时冻结（`beginExport()`）——当前作用域图（`ed.getGraph()`）有选中 → 选中节点集；无选中 → 全部节点；视图存续期间选择变化不影响导出意图。**剔除调试节点**（`type.isDebug()`，沿旧封装导出口径），端点出集的连线自然剪除。
- **片段构建**：新建临时 `NodeGraph`，逐节点 `adoptNode` 原样收编（保真：`subGraph`/`song`/`itemParams`/`cid`/`ctp`/`sig` 全随 `GraphNode.save` 走），连线按「两端都在集内」复制（带稳定 pinId，无 pinId 旧线按索引）。
- **封装与书签**：片段文件携带片段图的 `customName`/`bookmarks`（round-trip 完整），但**导入只物化节点与连线**（见 §5）。
- 写 `graphs/<type>+<name>.nbt`；成功反馈带文件名（动作栏，沿 `saveFeedbackText` 机制）。

## 5. 导入语义（新增节点加入，服务端权威）

### 5.1 客户端

1. 读文件 → 分类（新格式 / 兼容件）→ 片段 `NodeGraph`（兼容件 = 单节点片段）。
2. **预验证**（UX 快速反馈，服务端仍是权威）：`SourceBlockType` == 当前宿主短 id（严格同型）；逐节点过 `nodeAllowance().allows(t)`；`ENCAP_INPUT`/`ENCAP_OUTPUT` 仅子图作用域（`ownerNodeId >= 0`）可导入；压缩字节 ≤ Blob 上限（64×30KB）。任一不过 → 动作栏拒绝反馈，不发包。
3. 片段 NBT 压缩字节经 `BlobDataPacket` 分片先行上传（`SongSync.uploadBytes` 同款顺序契约），随后发 `GraphImportPacket(pos, ownerNodeId, anchorX, anchorY, blobId)`。
4. 本地**不做乐观插入**（无 pending op，无需回滚记账）；服务端落地后随全量同步收敛（编辑器开着时 `loadHostNBT` 替换本地图，`isGraphReplaceBlocked` 因无未 ACK op 而放行——标准路径）。

### 5.2 服务端（`GraphImportPacket` handler）

守卫链沿 `GraphSaveRequestPacket` 口径：ServerPlayer/ServerLevel → 可达范围 → `EditSessionRegistry.getEditors` 成员校验 → `GraphBlockEntities.resolve`。随后：

1. `BlobRegistry` 取回字节（归属作用域与 `SET_SONG` 同款）→ 解压（`NbtAccounter` 上限 8MB）→ 解析分类。
2. **目标图**：`ownerNodeId >= 0` → 对应封装节点的 `subGraph`（缺席拒绝）；否则主图。
3. **准入**（全有或全无，拒绝整包）：来源类型戳 == 本 BE 短 id（服务端权威验证，兼容件免检）；逐节点 `nodeAllowance().allows(t)`（子图作用域放行 `ENCAP_INPUT`/`ENCAP_OUTPUT`）；`customNodeId` 卫生（仅 CUSTOM 携带）；`NodeAdmission.MAX_NODES` 容量。
4. **落图**（`GraphFileFormat.insertFragment` 纯函数）：片段节点换发服务端新 id（`nextNodeId` 分配）、连线端点重映射 + `wouldCreateCycle` 逐条校验（与 `ADD_CONN` 准入同判据，任一成环 → 整包拒绝）、锚点偏移落位。
5. `markDirtyAndSyncGraph()`（落盘 + 全量同步全体编辑者）+ 给导入者动作栏回执；失败路径给原因回执。

**导入不做撤销**：批量新增不进 op 流（无逐节点 op、无 undo 栈记账）；导入后 Ctrl+Z 不可撤销导入本身，删除管线照常可用。旧系统同样无撤销，非行为回退。

## 6. 面板分视图（2026-11-28 二轮改版：居中弹窗退役）

「文件」面板 = **主视图 + 三个子视图**（状态机 `GraphSidebar.FilesView`：MAIN/IMPORT/EXPORT/NEW_GRAPH；离开面板复位主视图），全部交互面板内完成，**居中弹窗全部退役**（GraphPopups 的导入/导出/新建确认三弹窗与三口调用位删除，相关模态门禁同步收窄）。

| 视图 | 内容与行为 |
|---|---|
| 主视图 | 四行动作项：新建图 / 导入 / 导出（自绘像素图标行，`mainRowRect` 单源）+ 撤销 / 重做（沉底并排窄钮，与 UNDO/REDO 动作同口径，先 `commitFocusedEditBox()`） |
| 导入视图 | 「◀ 返回」行 + **全高文件列表**（§3.3 分类结果：同类型新格式件 + 兼容件；滚轮翻页 + 右缘滚动条拖拽，`importListRect`/`importMaxScroll` 单源）；点文件行 → §5.1 管线，发包即回主视图（反馈走动作栏） |
| 导出视图 | 名字 EditBox（预填 = `beginExport()` 冻结节点集并返回默认名：单封装选中取 `displayText`、否则图名、兜底 "export"）+ 确定 / 返回半宽行；Enter = 确定、Esc = 返回 |
| 新建确认视图 | 警示两行 + 确认清空 / 返回；确认 = 当前作用域全选 → 既有删除管线（`deleteSelectedNodes`）：逐 `REMOVE_NODE` op、占用封装/软锁守卫照常、`beginUndoBatch` 批量组 → **Ctrl+Z 可整批恢复** |

键盘（沿终端输入行先例，`GraphKeyRouter` 紧随终端聚焦检查之后）：EXPORT 改名框聚焦时按键全归框（Esc=返回、Enter=确定）；子视图 Esc 回主视图；NEW_GRAPH 的 Enter = 确认清空；主视图放行（Esc 走常规面板关闭路径）。

功能落点守则：文件动作（列举/`beginExport`/`performExport`/`importFile`/`confirmNewGraph`/撤销重做）住 `GraphFileActions`（构造收 `GraphEditor`，包级 final）；子视图状态机与全部几何住 `GraphSidebar`（渲染与命中同一套 row 单源）；`GraphEditor` 不再长功能面。

## 7. 旧封装保存系统退役清单

| 退役对象 | 处置 |
|---|---|
| `GraphPopups.exportEncapNode` / `importEncapNode` / `getExportPath` | 删除（能力由 `GraphFileActions` 承接） |
| `GraphEditor.openEncapImportExport`（孤儿方法） | 删除 |
| 导入/导出/新建确认三弹窗（字段 + render/click/key/scroll 口 + 模态门禁） | **随面板分视图整体退役**（能力由 `GraphSidebar.FilesView` 承接；二轮改版批删除） |
| `GraphEditor.Host.supportsEncapImportExport` | 改名 `supportsFileSystem`（`BlueprintScreen` 覆写点同步） |
| lang `encap_export`/`encap_import`/`encap_exported`/`encap_import_failed`/`encap_import_failed`/`encap_export_failed` | 删除，换 `files_*` 新键（双语） |

兼容注记：旧封装**文件格式**存在于已发布 1.2.x tag（用户明确要求保留导入）；新文件格式为未发版形态，**不写兼容**（发版前一切中间形态只活在 dev 存档）。

## 8. 测试计划

- `GraphFileFormatTest`（无头纯类）：wrapper 往返；文件名三态解析（已知类型 / 未知类型 / 数据段含 `+`）；片段构建（连线端点过滤、调试节点剔除、`adoptNode` 保真字段）；片段插入（id 重映射、连线重映射、锚点偏移、成环整包拒绝）；准入校验（allowance、作用域 ENCAP_INPUT/OUTPUT、customNodeId 卫生）。
- 往返样例沿 `GraphCustomNameTest`/`UndoRestoreNodeDataTest` 口径（`save(null)` 无头可行；含 `itemParams` 的用例标注需 registries）。
- UI 接线补源码锚（沿 `PresenceOverlayLayerTest` 惯例）按需最小化。
- 全量 `./gradlew test` 绿后收尾。

## 9. 提交切分

1. `docs:` 本设计文档。
2. `feat:` 文件格式核心纯类 + 测试（`graph/GraphFileFormat`）。
3. `feat:` 面板接线一批：新建图（确认弹窗）+ 撤销/重做。
4. `feat:` 导出路径（片段构建 + 导出对话框改挂新语义）。
5. `feat:` 导入路径（`GraphImportPacket` + 服务端准入落图 + Blob 上传 + 导入对话框 + 旧版兼容导入）。
6. `refactor:` 旧封装保存系统退役（删旧 IO、能力缝改名、lang 清理）。
7. `docs:` code-architecture / CHANGELOG 收尾。

纪律：提交前 rev-parse 核分支；文档与代码分提交；禁 `git add -A`；不改模组版本号；**不推送**（本地提交 + 报告待推，等用户确认）。
