# 图编辑器功能面拆分计划 / GraphEditor Feature-Face Split Plan — 已完成 / Completed

> **状态**：✅ **已完成（2026-11-28）**。九刀全部落地：`GraphHitTester` / `EditAreaGeometry` /
> `GraphSelectionOps` / `GraphActionExecutor` / `GraphKeyRouter` / `GraphPopups` /
> `GraphChartEditor` / `GraphCommentOps` / `GraphEditAreaClicks`；`GraphEditor` 5,891 → **2,939 行**
> 收敛为字段中枢 + 分发表 + 生命周期。G1–G5 五道实机门全过（G5 = F1–F8 全扫收官），1459 headless 绿；
> 途中修复热栏弹窗缩放（随 v1.2.1 发布的旧缺陷，CHANGELOG 已记）。起草于 2026-11-27，基线 `7feea28e`（main），
> 施工面 `csc-editor-split` 分支（隔离 worktree）。本文即 [`gui-decomposition-plan.md`](gui-decomposition-plan.md)
> 收束时所指的「另立文档」，接续 [`file-topology-split-review-2026-10-11.md`](file-topology-split-review-2026-10-11.md) 的 P4。
> **方法**：机制级描述；**方法名是锚点，行号不作锚点**。
> **Status**: ✅ **completed (2026-11-28).** All nine cuts landed (GraphHitTester /
> EditAreaGeometry / GraphSelectionOps / GraphActionExecutor / GraphKeyRouter / GraphPopups /
> GraphChartEditor / GraphCommentOps / GraphEditAreaClicks); GraphEditor converges to the
> field hub + dispatch + lifecycle (5,891 → **2,939 lines**). Gates G1–G5 all passed (G5 =
> the F1–F8 full sweep), 1459 headless green; the hot-bar popup zoom fix rode along
> (a v1.2.1-era defect, CHANGELOG updated). Drafted 2026-11-27 against `7feea28e` (main),
> landing on the `csc-editor-split` branch (isolated worktree). This is the "open a new
> document" successor named in [`gui-decomposition-plan.md`](gui-decomposition-plan.md)'s
> closure, continuing P4 of [`file-topology-split-review-2026-10-11.md`](file-topology-split-review-2026-10-11.md).
> **Method**: mechanism-level descriptions; **method names are the anchors, line numbers never are**.

---

## 一、背景与目标 / Background & goal

`GraphEditor` 是全仓最大文件（约 5.9k 行）。两轮拆分的产物全部存活且稳定，但主对象两次被
功能开发回填——第二轮收束时已警告「拆分腾出的空间会被填回」，收束后 69 次提交使其超过拆分前基线。
用户拍板第三轮按**功能面**切，目标两个：
**高可维护性** + **功能开发承受坚固性**（新功能长进新家，不再回填老类）。
`GraphEditor` is the largest file in the repo (~5.9k lines). Both earlier split rounds left
stable products behind, yet the main object was refilled by feature work twice — the second
round's closure warned this would happen, and 69 commits since pushed it past the pre-split
baseline. The ruling for round three: cut by **feature face**, with two goals —
**high maintainability** and **robustness against feature development** (new features grow
into their own homes and stop refilling the old class).

「功能面」的含义：一个完整交互面（点击路由、键盘路由、弹窗、曲线编辑、注释交互、命中测试）
整簇迁出，含其 render/click/key 三个入口，而不是按旧方法逐个搬。
A *feature face* means one whole interaction surface (click routing, key routing, popups,
chart editing, comment interaction, hit-testing) migrates as a cluster — its render/click/key
entries together — not method-by-method along the old layout.

## 二、既有卫星件范式 / The established satellite pattern

拆分沿用仓内已验证的卫星件范式（前两轮六刀的实操沉淀）：
The split reuses the repo's proven satellite pattern (hard-won across six cuts in the earlier rounds):

1. **构造收整个 `GraphEditor ed`**，同包 `final class`，行为**逐字搬迁**（只改可见性/归属，不改写）；
   *Constructor takes the whole `GraphEditor ed`*; same-package `final class`; behavior moves
   **verbatim** (only visibility/attribution changes, never rewrites).
2. **门面冻结**：对外签名零改动，保留一行委托（如 `isNodeLocked → presence.isNodeLocked`），
   **调用方零改动**是可核验信号；
   *Facade frozen*: external signatures unchanged, one-line delegates kept (`isNodeLocked →
   presence.isNodeLocked`); **zero caller changes** is the verifiable signal.
3. **内部调用点改 `satellite.method(...)`**（包字段直呼，如 `bus.commitBusBox(st)`）；
   *Internal call sites switch to `satellite.method(...)`* (package fields, e.g. `bus.commitBusBox(st)`).
4. **成员按需放宽**到包级（如 `lastMouseX/Y` 先例）；
   *Members widen to package level as needed* (precedent: `lastMouseX/Y`).
5. 参照刀：`NodeEditStateFactory` / `GraphOpHistory` / `GraphBusEditor` / `GraphPresenceTracker`。
   反面参照：`GraphSidebar`（深双向读写宿主字段）——**本线新类不得走这条路**。
   Reference cuts: `NodeEditStateFactory` / `GraphOpHistory` / `GraphBusEditor` / `GraphPresenceTracker`.
   Anti-pattern: `GraphSidebar` (deep two-way reach into host fields) — **new classes in this
   line must not follow it**.

## 三、切割面 / The cuts

九刀实施 + 一刀收账。每刀一个 `refactor:` 提交，均在 `client/editor/`。
Nine implementation cuts plus one closing cut. One `refactor:` commit each, all in `client/editor/`.

### 刀 1 · `GraphHitTester` — 命中测试纯读半边 / read-only hit-testing half
迁出：`hitNode`、`hitConn`、`compareHitOrder`、`isOccluderInHitOrder`、`coveredByNodeBody`、
`closestOnSegment`、`hitExpandIndicator`、`hasExpandIndicator`。
Moves: the named hit-test methods. 这些只读相机/展开态/空间索引，是各簇共同的地基。
These only read camera/expanded state/spatial index — the shared foundation every cluster uses.
缝 / seam: 纯读、无 op 发射；`closestOnSegment` 等静态纯函数补单测。

### 刀 2 · `EditAreaGeometry` — 几何单源 / geometry single-source
**治本刀**：把「EditPanel 绘制 ↔ GraphEditor 点击算术 ↔ `SpatialIndex.editHeight`」三方同一账本
收归一处（编辑区行高、展开高度、按钮/插槽/引脚矩形的取数公式）。
*The root-cause cut*: the three-way ledger (EditPanel draw ↔ GraphEditor click math ↔
`SpatialIndex.editHeight`) gets one owner (edit-area row heights, expanded height, button/slot/pin
rect math).
随刀清理（**单列小提交，纯搬迁与清理不混批**）：`EditState.bandPinY` 字段（渲染端填、命中端
不用——命中端走静态重算）、`freqSlotX/Y` 等无读者死状态、`bandTypeBtn` 死命中态。
Follow-up cleanup (**its own small commit — moves and cleanups never share a batch**):
`EditState.bandPinY` (render fills it, hit code never reads it — hit code recomputes via the
static), `freqSlotX/Y` and other readerless dead state, `bandTypeBtn` dead hit state.
守则 / rule: **一个几何不得拆成两个**——绘制与命中同调用同一函数。

### 刀 3 · `GraphSelectionOps` — 删除/复制管线 / delete & duplicate pipelines
迁出：`deleteHoveredNode`、`deleteHoveredWire`、`deleteSelectedNodes`、`duplicateSelection`、
`removeAndRecordDoomedConnections`，含 `pendingCopyGroups` temp-id 协议（两相服务端 ID 复制）。
Moves: the delete/duplicate pipelines including the `pendingCopyGroups` temp-id protocol
(two-phase server-ID duplication).
契约 / contract: temp-id 漏斗（`sendOp` 暂挂队列 + `remapNodeId` 改写 + `flushDeferredOpsFor`）行为不变。

### 刀 4 · `GraphActionExecutor` — 统一动作分发 / unified action dispatch
合并 `dispatchActionByMouse` 与 `tryKeySequenceActions` 两条近似重复的动作链为**单一
`EditorKeys.Action` → 执行器**映射；键、鼠、手柄三路共用。
Merges the near-duplicate `dispatchActionByMouse` and `tryKeySequenceActions` chains into a
single `EditorKeys.Action` → executor mapping shared by key, mouse and gamepad paths.
**新动作只加一处**——这是「承受坚固性」的核心阀门之一。
**New actions get added in exactly one place** — a core robustness valve.

### 刀 5 · `GraphKeyRouter` — 键盘/手柄路由 / key & gamepad routing
迁出：`keyPressed`、`keyReleased`、`charTyped`、`tryMenuKey`、`tryEscClosePanels`、
`tryCommitFocusedOnEnter`、`trySuggestPopupKey`、`tryKeyBindingCapture`、`topBarNameKey`、
`tryStartKeyPan`、`tryCreateCommentWrapper`、`pollGamepadBindings`。
Moves: the key/char routing methods and the gamepad poll. 旧 6f 后半（`keyPressed` 拆解）由本刀吸收。
Cut 6f part 2 of the old plan (`keyPressed`) is absorbed here.

### 刀 6 · `GraphPopups` — 弹窗/对话框 / popups & dialogs
迁出：`renderExportDialog`、`renderImportDialog`、`renderImportFeedback`、`renderHotbarPopup`、
`renderCommentColorPopup`、`tryImportDialogClick`、`tryExportDialogClick`、`tryHotbarPopupClick`、
`tryCommentColorPopupClick`、`openColorPickerForComment`、`closeCommentColorPopup`、
`exportDialogKey`、`tryImportDialogKey`、`colorPickerKey`，含其状态字段
（`showExportDialog`/`showImportDialog`/`exportNameEdit`/`importFiles`/`hotbarNode`/`commentButtons` 等）。
Moves: dialogs and popups with their render/click/key entries **and their state fields** —
the whole face, so future popups land here.
**新弹窗落这里**——render/click/key 三口同居，不再在 `GraphEditor` 三处各长一段。
New popups land here: render/click/key entries live together, no more three-way scatter in `GraphEditor`.

### 刀 7 · `GraphChartEditor` — 曲线编辑 / chart & curve editing
迁出：`hitControlPoint`、`updateControlPoint`、`addControlPoint`、`removeControlPoint`、
`hitXMarker`、`updateXMarkerX`、`isInChartArea`、`yScale`、`screenYToValue`、`valueToScreenY`、
`insertFloat`、`removeFloat`、`tryDebugChartClick`，含拖拽态字段（`draggingCtrlNode` 等）。
Moves: the curve control-point / x-marker editing face with its drag state.
缝 / seam: `insertFloat`/`removeFloat`/`yScale` 映射为纯函数，补单测。

### 刀 8 · `GraphCommentOps` — 注释交互 / comment-note interaction
迁出：`tryCommentClick`、`tryCommentScrollbarThumbPress`、`beginCommentResize`、
`openCommentColorEditor`、`beginCommentDrag`、`handleCommentResize`、`handleCommentScrollbarDrag`、
`handleCommentParentMove`、`collectContainedNodes`、`collectContainedNodesDepth`、
`moveContainedNodes`、`pushAsideNodes`、`finishCommentResize`。
Moves: the comment drag/resize/scroll/contain/push face.
契约 / contract: 拖动期只发 dragStream 临场流、松手才提交 op 的语义不变。

### 刀 9 · `GraphEditAreaClicks` — 编辑区点击路由 / edit-area click routing（收官刀 / closing cut）
迁出：`tryExpandedEditAreaClicks`、`tryEditAreaToggleButtons`、`tryAudioPanelClicks`、
`tryBusBandButtons`、`tryEditAreaFieldClicks`、`applyPinType`、`maybeAutoDeclareBandType`、
`replaceOccupiedBandTarget`。
Moves: the edit-area click router — the **hottest growth face** (audio panel, type chips and
bus bands all landed here in recent rounds).
**新节点编辑面落这里**。依赖刀 1–4 的缝就绪后收官。
New node edit faces land here. It closes the line once cuts 1–4 provide its seams.

### 刀 10 · 收账 / closing
[`file-topology-split-review-2026-10-11.md`](file-topology-split-review-2026-10-11.md) P4 处注记
「已由本文档接续实施」；[`known-open-issues.md`](known-open-issues.md) 补登记 `GraphSidebar`
深双向耦合治理暂缓条目；本文状态行更新。
Annotate P4 in the topology review ("continued by this document"); register a deferred entry for
`GraphSidebar` deep two-way coupling governance in the known-issues ledger; update this doc's status line.

## 四、落点守则 / Growth routing rules

**这是本线「功能开发承受坚固性」的交付物。** 新功能按下表落点，`GraphEditor` 只收
字段中枢 + 分发表 + 生命周期 + `Host` 门面，不再长功能面：
**This is the robustness deliverable.** New features route by the table below; `GraphEditor`
keeps only the field hub + dispatch + lifecycle + `Host` facade, and never grows feature faces again:

| 新功能 / new feature | 落点 / lands in |
|---|---|
| 新节点编辑面（面板/按钮/字段） | `GraphEditAreaClicks` |
| 新弹窗/对话框 | `GraphPopups` |
| 新键鼠/手柄动作 | `GraphActionExecutor` + `EditorKeys` |
| 新图表行为 | `GraphChartEditor` |
| 新注释行为 | `GraphCommentOps` |
| 新命中/几何 | `GraphHitTester` / `EditAreaGeometry` / `NodeRenderer` 静态单源 |
| 新选择/删除语义 | `GraphSelectionOps` |

## 五、行为契约清单 / Behavior contracts

每刀逐项核对，任何一项变化 = 行为变更，须回滚重做：
Verify item by item on every cut; any drift is a behavior change and must be rolled back:

1. `mouseClicked` 模态顺序（菜单 → 侧栏 → 书签 → 弹窗 → chrome → 序列引擎鼠标步 → 画布交互管线）不变；
   the `mouseClicked` modal order is unchanged;
2. EditState 活绑定纪律：图身份变更后按 id 重取（`liveBusNode` 重取语义）；
   EditState live-binding discipline: re-resolve by id after graph identity changes;
3. `editStateSignature` 重建语义（含指纹排除与公式点刷）不变；
   `editStateSignature` rebuild semantics (fingerprint exclusion + formula point-refresh) unchanged;
4. temp-id 漏斗（`sendOp` 暂挂 + `remapNodeId` + `pendingCopyGroups`）不变；
   the temp-id funnel unchanged;
5. 几何单源：一个几何只有**一个**取数函数，绘制/命中/拖拽同源；
   geometry single-source: one formula per geometry, shared by draw/hit/drag;
6. presence 覆盖层渲染顺序（节点之上、chrome 之下）不变（`PresenceOverlayLayerTest` 锚）；
   presence overlay layer order unchanged (pinned by `PresenceOverlayLayerTest`);
7. `Host` 能力查询缝不破：无 `instanceof` 具体屏幕（`PackageEdgeDirectionTest` 锁）。
   the `Host` capability-query seam holds: no `instanceof` concrete screens (locked by `PackageEdgeDirectionTest`).

## 六、施工纪律与验证 / Discipline & verification

1. **一刀 = 一提交**（`refactor:` 前缀）；纯搬迁不混改写，清理单列提交；文档与代码分提交；
   one cut = one commit (`refactor:` prefix); moves never mixed with rewrites; cleanups in
   their own commits; docs and code in separate commits;
2. **每刀自证**：编译通过 + 残留已搬符号 grep=0（断言每个被搬行——编译通过 ≠ 没丢逻辑）+
   `./gradlew test` 全绿 + 测试种子三式（纯静态单测 / 无头 `new GraphEditor(host, null)` + StubHost /
   源码锚，沿 `PresenceOverlayLayerTest` 惯例——`mouseClicked` 模态顺序上锚）；
   per-cut proof: compiles + residual moved-symbol grep=0 (assert every moved line — compiling
   is not the same as not losing logic) + `./gradlew test` green + the three test-seed idioms
   (pure-static unit tests / headless `new GraphEditor(host, null)` + StubHost / source-anchor
   tests in the `PresenceOverlayLayerTest` idiom — pinning the `mouseClicked` modal order);
3. GUI 层无头兜底有限，**手动回归门**（用户实机，见 §七）通过后才进下一批；
   GUI coverage headless is limited — advance past a batch only after the **manual regression
   gate** (user in-game, §七) passes;
4. 提交前 `rev-parse` 核分支（施工面 `csc-editor-split`）；**不推送**——本地提交 + 报告待推，
   推送/合入等用户确认；
   verify the branch (`csc-editor-split`) before each commit; **no push** — local commits plus a
   pending-push report; pushing/merging waits for user confirmation;
5. 不写未发版形态兼容；不动模组自身版本号。
   no compat shims for unreleased shapes; the mod's own version number stays untouched.

## 七、手动回归门 / Manual regression gates

对照 [`1.3.0-game-regression-checklist.md`](1.3.0-game-regression-checklist.md) 的 F 面：
against the F-face scenarios of the checklist:

| 门 / gate | 刀 / after cuts | 场景 / scenarios |
|---|---|---|
| G1 | 刀 2+3 | F1 点击全路径、F4 撤销重做 |
| G2 | 刀 5 | F4 键盘序列 |
| G3 | 刀 6 | F6 设置/弹窗面 |
| G4 | 刀 8 | F3 注释节点 |
| G5 | 刀 9 | **F1–F8 全扫** / full sweep |

客户端启动/重启归用户（`runClient --no-daemon`）。
Client launch/restart stays with the user (`runClient --no-daemon`).

## 八、开放项 / Open items

1. `GraphSidebar` 深双向耦合治理：暂缓，刀 10 登记 [`known-open-issues.md`](known-open-issues.md)；
   `GraphSidebar` deep two-way coupling governance: deferred, registered at cut 10;
2. `renderBg` 自身的渲染调度段不单独成刀，随各功能面迁出（弹窗段→`GraphPopups` 渲染方法）；
   `renderBg`'s render scheduling is not cut on its own — it shrinks as each face migrates
   (popup segment → `GraphPopups` render methods);
3. 行数只是度量不是目标；预期 `GraphEditor` 收敛为字段中枢 + 分发表 + 生命周期的量级。
   line counts are measurements, not targets; `GraphEditor` is expected to converge to the
   field hub + dispatch + lifecycle order of magnitude.

## 九、审查裁定（2026-11-28，收账轮）/ Review rulings (closing round)

- `fix:` 提交携 CHANGELOG 行：**保留**——CHANGELOG 行记录的正是该修复本身，历史先例同款（`bd9831cc`）。
  A `fix:` commit carrying its CHANGELOG row: **kept** — the row records that very fix, matching precedent.
- 热栏弹窗修复属计划外：**追认**——G3 门用户报障即修（症状即修复形态），独立 `fix:` 提交、CHANGELOG 有 🐛 行。
  The hot-bar popup fix was out of plan: **ratified** — reported at the G3 gate (symptom complaints are fix
  requests), shipped as its own `fix:` commit with a CHANGELOG row.
- `commentScrollOffsets` 死态清理（`0b3434dc`）不在刀 2b 授权清单：**追认**——与 2b 同类（零读者死态），
  并入 2b 口径。The dead-map cleanup: **ratified** — same class as the 2b cleanup (readerless dead state).
- `GraphPopups.openColorPickerForComment` 全英文 javadoc：**保留**——逐字搬迁纪律产物（原文即英文）。
  The all-English javadoc: **kept** — the verbatim-move discipline preserves the original text as-is.
