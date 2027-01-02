# 附属节点套件：自绘节点 API 与编辑区组件 规划 / Addon Node Kit Plan

> 日期 / Date：2026-12-06
> 状态 / Status：📝 规划稿（V1 反转已确认；其余决策待拍板）——决策点见 §5，拍板后再动代码。
> 基线 / Base：`main` @ `f2e3889f`（规划工作树 `csc-addon-node-api`，与并发施工面隔离）。
> 口径 / Scope：机制级描述、类名为引用锚；本文覆盖两半——**主仓公开 API 的自绘缝**（§3，体部带 +
> 编辑区组件）与**编辑区组件/工具类**（§4，滚动条与按钮）。
> 关系 / Relation：本文对《1.3.0 公开 API 探索与拍板》**D4（第三方自绘 UI 否决）**做范围收敛后的
> 反转（2026-12-06 用户确认「V1 反转」），理由与边界见 §3.1 与 §5 V1；其余决策不动。**API 版本保持
> 0.1.0**——API 尚未正式发布，公开发布前的全部面同属 0.1.0 experimental，不累计升版（§5 V9）。

---

## 1. 需求与解读 / Requirement reading

### 1.1 原话拆解

> 「另开一个工作树用来规划附属模组自绘节点 API 与调用节点跟工具类的组件」

拆成两件要规划的东西：

1. **附属模组自绘节点 API**：第三方（附属）模组的自定义节点，不再只吃本模组内置的通用外观，
   而是在编辑器里画出自己的节点体，并在编辑区使用可交互控件。
2. **调用节点跟工具类的组件**：用户 2026-12-06 澄清——**就是节点编辑区的滚动条与按钮**（以及
   支撑它们的工具类）。即：编辑区控件层的组件化，不是 Java 函数调用工厂。

### 1.2 采用的解读 / Chosen reading

**解读 A（本稿展开，用户已确认）**：

- 自绘 = 主仓公开 API 增一条**客户端渲染缝**：附属按节点 id 注册「体部带画笔」；
- 编辑区组件 = 引擎绘制的**滚动条与按钮**，附属经 schema 声明使用（参数绑定的步进/循环按钮 +
  自动滚动条），点击走**现成 op 通道**；支撑工具类（布局/命中/拖拽/几何单源）收编为契约。

**被否的解读（留档）**：

- **Java 函数调用工厂**（`CallNodes` + `util` 纯函数）：不是本意；附属逻辑仍在
  `CustomNodeBehavior` 回调里，样板问题另行处理，不在本稿范围。
- **调用共享子图/函数图**（图语言的 function call）：不是本意；内置已有 ENCAPSULATION 内嵌子图，
  按名引用共享子图的调用语义属独立主仓特性，若将来需要另立批。

**术语表**：

| 术语 | 本文含义 |
|---|---|
| 自绘节点 / custom-drawn node | 节点体部带由提供方注册的画笔绘制；标题/引脚/参数/编辑区仍归本模组 |
| 体部带 / body band | 节点引脚行之下、边框之内的矩形区域（与内置调试节点的图表带同槽位） |
| 编辑区组件 / edit-area widget | 引擎绘制的可交互控件：滚动条、按钮（步进/循环/开关/物品槽） |
| 工具类 / utility class | 组件与几何的支撑类：视口、行账本、命中、拖拽状态（单源、可单测） |

---

## 2. 现状事实底座 / Current-state facts

以下每条都是勘察结论，是设计的硬前提。

1. **自定义节点当前只有通用渲染器**：`NodeType.CUSTOM` 的标题、引脚、参数控件全部由
   `NodeRenderer.drawNode` 按 `CustomNodeRegistry` 的 schema 通用绘制；除标题查询外无 per-node
   客户端绘制入口。内置「特殊体部」（AMP/WSHAPE 曲线、DEBUG_SIGNAL_GEN 波形、DEBUG_PROBE 趋势）
   由 `NodeCharts` 以类型分支直调——那正是自绘缝要落的位置。
2. **节点几何是单源**：宽高唯一权威是 `SpatialIndex.nwStatic/nhStatic`，渲染、裁剪、命中索引、
   连线根共用。CUSTOM 的活动高度另有 `SpatialIndex.editHeight` 三方差账（编辑区渲染 / 点击 /
   裁剪），任何新行都必须全链清点（e26bf73 教训）。**体部带与编辑区控件行的尺寸必须进同一账本**，
   否则渲染与命中必然漂移。
3. **客户端读值唯一入口是求值快照**：ADR-0008（客户端只消费 `EvalSnapshot`）。快照按节点 id 携带
   输出引脚值（`outputs`）。**输入引脚值不在客户端快照里**——画笔的数据面只能承诺「参数 + 上一
   tick 输出 + 自己的动画时基」。
4. **分域纪律**：`api` 包签名零图域类型、零 Create/Sable 类型；客户端类不得被服务端加载路径触碰
   （专用服务器启动约束）。现 `api` 只含纯值/接口，没有任何 MC 客户端类型。
5. **D4 原判**：2026-10-31 拍板「声明式 schema + 通用渲染器；**自绘 UI 否决**——第三方代码不进
   客户端渲染路径」。理由：性能与状态卫生不可控、dist 域风险、实验期面越少越好。
6. **编辑区已有控件行但无通用滚动**：CUSTOM 的 NUMBER/TEXT 字段行、BOOL 开关行、ITEM 物品槽行
   依次渲染，行高账本由 `EditAreaGeometry`（18px 行 / 4px 间距）与 `SpatialIndex.editHeight`
   同步；编辑区**只随内容无限增高**，没有视口上限与滚动条（唯一滚动条是公式多行输入框右侧那条）。
   典型 32 参数节点的编辑区会高到接近整屏。
7. **滚轮语义被画布缩放占用**：`GraphEditor.mouseScrolled` 的普通滚轮 = 缩放画布，Ctrl+滚轮 =
   注释文本滚动。编辑区组件若想用滚轮，必须显式处理优先级——这是一个不能踩的既有习惯。
8. **参数面客户端齐全**：数值参数在 `GraphNode.params`、文本在 `customTextParams`、物品在
   `itemParams`，schema 键到存储位的映射已有单一实现（`paramIndex`/`itemSlotIndex` 同源）；
   编辑区组件与画笔都能零新增存储地读写四类参数。
9. **附属仓已有按钮式交互的雏形**：CUSTOM BOOL 行是整行按钮（点击发 `TOGGLE_BOOL`），ITEM 槽是
   选中式按钮（热栏弹窗 + `SET_HOTBAR_ITEM`）。「编辑区按钮」= 把这类交互抽成通用组件，而不是
   从零发明。

---

## 3. 自绘节点 API 设计 / Custom-drawn node API

### 3.1 边界：体部带自绘 + 编辑区组件化 / Band painter plus componentized edit area

- **开放**：
  1. 节点体部带（引脚行之下、边框之内）的像素绘制——画笔自由画；
  2. 编辑区**组件化控件**——滚动条与按钮由引擎绘制与命中，附属经 schema 声明使用（§4）。
- **不开放**：标题栏、引脚、连线、编辑区**任意绘制/任意交互接管**、命中语义、op 协议。
  画笔不能改变节点语义，不能画到带外；按钮的写入仍走既有 op 通道并由执行器校验。
- D4 反转的理由：节点视觉表达与编辑区交互是附属的真实需求（仪表/波形/状态图/参数步进）；
  「不进客户端渲染路径」的原意是**不可控的渲染接管**，体部带 + 窄画布 + 组件化编辑区可以在
  不接管渲染路径的前提下满足需求。
- 实验期（0.x）内形态可变；若实践证否，回收成本 = 删一个客户端子包与几处分支，不触持久化。

### 3.2 包位置与 dist 纪律 / Package location and dist discipline

- 新客户端子包 `api.client`（`io.github.y15173334444.create_schematic_compute.api.client`），
  只含画笔契约与注册门面；**任何 common/服务端类不得引用它**。
- `api.client` 的类可以引用 MC 客户端类型（字体、绘制上下文包装），但**公开签名不出现图域类型**
  （延续约束 10 的值级口径）。
- 注册只发生在客户端初始化（NeoForge `FMLClientSetupEvent` / `@EventBusSubscriber(Dist.CLIENT)`
  一类）；专用服务器永不加载该包。测试面加一条**引用守卫**（common 包到 `api.client` 的引用为零），
  沿网络包边纪律守卫的既有做法。
- 编辑区组件**不需要客户端子包**：schema 声明是 common 值类型，绘制全在本模组内部。

### 3.3 schema 扩展：一个 `ui` 组件收编几何与控件 / One `ui` component

体部带尺寸是**节点形状**，组件是**控件声明**，二者都是节点形态的一部分，进 `CustomNodeType`：

```java
/** 节点 UI 声明（值类型，零图域）：体部带尺寸 + 编辑区控件。 */
public record CustomNodeUi(NodeBodySpec body, List<CustomWidget> widgets) {
    public static final CustomNodeUi NONE = new CustomNodeUi(NodeBodySpec.NONE, List.of());
}

/** 体部带声明：在通用体（标题行 + 引脚行）之下追加的绘制带。 */
public record NodeBodySpec(int extraWidth, int extraHeight) {
    public static final NodeBodySpec NONE = new NodeBodySpec(0, 0);
}

/** 编辑区按钮声明（参数绑定）：步进或循环，写入经既有 SET_PARAM op。 */
public record CustomWidget(String paramKey, WidgetKind kind, float step, int states) {
    public enum WidgetKind { STEPPER, CYCLER }
}
```

- `CustomNodeType` 追加第 6 个组件 `ui`；**保留 5 参兼容构造**（`ui = NONE`）——record 加字段用
  兼容构造收编，附属旧源码不改也能编。
- 附属可用 `new CustomNodeType.CustomParam("gain", CustomNodeType.CustomParam.ParamKind.NUMBER, true, 1f)`
  让新节点的增益从 1 开始。第四个参数必须是有限数，只有 `NUMBER` 可以声明非零初值。
  两参和三参构造仍以零为初值。加载、复制和撤销删除时保留原值，包括用户设定的零。
- 校验（构造期启动即炸，与 `MAX_SCHEMA_PARAMS` 同款）：
  - `extraWidth ∈ [0, 320]`、`extraHeight ∈ [0, 400]`；
  - widget 的 `paramKey` 必须指向 schema 中已声明的 NUMBER 参数（否则抛）；
  - `STEPPER.step` 有限且非零；`CYCLER.states ∈ [2, 64]`；
  - 同一 paramKey 至多一个 widget。
- `SpatialIndex.nwStatic/nhStatic` 对 CUSTOM 读 schema 的 body：宽 = 默认宽 + extraWidth，
  高 = 通用体高 + extraHeight。渲染、裁剪、命中、连线根因此**自动同步**。
- 提供方缺席（schema 未解析）→ 回退默认几何（占位壳）；提供方回归后节点变大——实验期接受，
  CHANGELOG 明示。

### 3.4 画笔契约类型族 / The painter contract family

```java
// api.client

/** 节点体部带画笔：每帧每可见节点至多一次，渲染线程调用。 */
public interface CustomNodePainter {
    void paint(CustomNodePaintContext ctx);
}

/** 一次绘制交付的只读上下文（实现侧持有、跨帧复用，只读）。 */
public interface CustomNodePaintContext {
    String nodeId();
    int bandWidth();               // 体部带宽（节点局部像素）
    int bandHeight();              // 体部带高
    float zoom();                  // 当前画布缩放
    boolean detail();              // LOD 判定（与内置次要文字同口径；false 时跳过细字/密线）
    long millis();                 // 仅供动画相位（墙钟，非游戏刻）

    float numberParam(String key); // 四类参数按 schema 键读取（与求值侧同源映射）
    String textParam(String key);
    boolean boolParam(String key);
    ItemStack itemParam(String key);   // 未设置 = ItemStack.EMPTY；键无效 = null

    int outputCount();
    float output(int index);       // 上一求值 tick 的输出值；无快照 = 0

    NodeCanvas canvas();           // 窄画布
}

/** 窄画布：局部坐标、已按 zoom 缩放；只画，不改变状态。 */
public interface NodeCanvas {
    void fill(int x0, int y0, int x1, int y1, int argb);
    void outline(int x0, int y0, int x1, int y1, int argb);
    void line(int x0, int y0, int x1, int y1, int argb);
    void text(String text, int x, int y, int argb);
}

/** 注册门面：客户端初始化期调用。 */
public final class CustomNodePainters {
    public static void register(String nodeId, CustomNodePainter painter);
}
```

设计取舍（可否决，见 §5）：

- **不交出 `GuiGraphics`**：窄画布挡住批次/姿态/裁剪状态被第三方改写；四个原语覆盖仪表、波形、
  状态图、图标（图标走 `text` 字形或后续 `sprite` 扩展）。需要更强表达时再按需求扩原语。
- **数据面只含参数 + 输出**：输入值不在客户端快照（事实 3），不承诺；要展示输入可在图里接派生
  节点（或后续把输入值补进快照，那是图域契约变更，另议）。
- **`millis()` 而非游戏刻**：画笔不能读世界（渲染线程），动画相位只承诺墙钟。
- **物品参数**：客户端节点副本已有 `itemParams` 与键映射（事实 8），一并开放。

### 3.5 注册与生命周期 / Registration and lifecycle

- **只许客户端初始化期注册**；重复 id 抛 `IllegalStateException`（与 `CustomNodes.register` 同款）。
- **不在注册时强校验 id 已在注册表**：跨模组初始化顺序不受控；改为**首帧校验**：id 未注册时
  WARN 一次（带 modid + id），该画笔自然永不生效。
- 画笔随提供方模组卸载/重载不需要注销钩子：节点 id 的 schema 缺席时画笔不会被找到。
- **缺席回退**：无画笔 / 提供方缺席 → 通用外观（与今天完全一致）；几何按 schema 声明走（§3.3）。

### 3.6 绘制序、裁剪与命中 / Draw order, clipping, hit-testing

- 绘制序：标题 → 引脚标签 → 体部带 → 边框 → 引脚（引脚永远在带之上）→ 选中高亮。体部带与内置
  图表带**同槽位同层级**。
- **裁剪**：引擎调用画笔前把裁剪矩形设为体部带的屏幕矩形（scissor），返回后恢复——画笔越界绘制
  不可见。只有带画笔的节点付这份状态切换成本。
- **命中与交互不变**：体部带不产生任何交互原语；命中测试仍按节点整体矩形走既有 `GraphHitTester`。
- **低缩放**：`detail()` 为 false 时建议画笔退化为色块/几何；引擎不替画笔决定。整节点在画布外
  （裁剪剔除）时画笔根本不被调用。

### 3.7 故障隔离与性能纪律 / Isolation and performance

- **异常隔离**：画笔抛异常 → 该节点本帧回退通用外观，日志按 `modid:node_id` 每会话只记一次；
  绝不让第三方代码把渲染线程带崩（信任模型不变的护栏）。
- **调用预算**：每可见节点每帧一次；开销进性能监视器的独立桶（`customPaint` ms），超阈值
  （建议单节点 0.5ms/帧）WARN 一次并带 id。不给画笔开线程、不允许世界访问。
- **全局开关**：性能设置页新增「自定义节点绘制」开关（默认开），关闭后画笔零调用（计数可断言）；
  与文字 LOD 开关同款落盘机制。
- **无跨帧持有**：上下文与画布对象跨帧复用（池化）；画笔**不得**缓存上下文引用（契约明文）。

### 3.8 不做清单 / Non-goals

- 不做第三方**整节点**呈现（标题栏/引脚/编辑区不可换肤）；
- 不做第三方**任意交互**（只能使用 §4 的组件集；不能自定义命中/弹窗）；
- 不做服务端侧绘制或数据推送（画笔只读客户端快照）；
- 不开放 `GuiGraphics`/RenderSystem 直通；
- 不改求值、准入、持久化语义（体部带纯表现）。

---

## 4. 编辑区组件与工具类 / Edit-area components and utilities

### 4.1 组件集 / The component set

| 组件 | 形态 | 写入通道 | 备注 |
|---|---|---|---|
| 滚动条 | 编辑区右缘 10px 竖条（与公式多行框同宽），仅在内容超高时出现 | 无（纯视口，客户端瞬态） | 拖拇指/点轨道翻页；**不抢滚轮** |
| 步进按钮 | 一行「[-] 数值 [+ ]」，左右半区点击 | 既有 `SET_PARAM` op（paramIndex = schema 序位） | `CustomWidget.STEPPER`，步长声明在 schema |
| 循环按钮 | 一行「参数名: 当前标签 ▸」，点击循环 | 既有 `SET_PARAM` op | `CustomWidget.CYCLER`，状态数声明在 schema |
| 开关按钮 | 整行开关（已有） | 既有 `TOGGLE_BOOL` op | 继续作为 BOOL 参数的标准呈现 |
| 物品槽按钮 | 槽位 + 热栏弹窗（已有） | 既有 `SET_HOTBAR_ITEM` op | 继续作为 ITEM 参数的标准呈现 |

要点：

- **不新增 op 类型、不新增服务端校验面**——步进/循环只是 NUMBER 参数的另一种呈现，执行器按
  现有 `SET_PARAM` 校验（序位/有限性）即可；撤销、协作、回执语义全部自动继承。
- **滚动条是引擎组件**，不注册、不声明；触发条件是 CUSTOM 编辑区内容高度超过视口上限
  （建议 `MAX_CUSTOM_EDIT_VIEW_H = 216`，≈12 行）。内置节点不受影响（范围锁在 CUSTOM）。
- **滚轮不抢**：滚轮仍是画布缩放（事实 7）；滚动只走拇指拖动与轨道点击。若将来要滚轮滚动，
  需单独拍板优先级（§5 V8）。

### 4.2 声明面与行账本 / Declaration and the row ledger

- 行序固定：字段行（NUMBER/TEXT）→ BOOL 行 → ITEM 行 → widget 行（按 schema 声明序）。
- 高度账本三处同源：`EditPanel` 绘制、`GraphEditor` 点击段、`SpatialIndex.editHeight`。
  widget 行计入总行数；**超视口时 `editHeight` 收口到视口上限 + 滚动条内边距**（节点不再无限
  增高），滚动只改变内容偏移，不改变节点尺寸。
- 视口状态：`nodeId → scrollOffset` 的客户端瞬态表（打开编辑器时建、关闭时清），**不持久化、
  不参与协作同步**——滚动是观察行为，不是图数据。
- `STEPPER` 和 `CYCLER` 与字段行共用[参数译名](#12-附属节点本地化)，缺省显示参数键。
  步进按钮按行矩形均分左右点击区。

### 4.3 工具类 / Utility classes

| 类（`client/editor`） | 职责 |
|---|---|
| `EditAreaViewport` | 内容高/视口高/偏移的纯几何：钳制、翻页、`visibleRange()` |
| `EditWidgetGeometry` | 行账本之上的矩形推导：widget 行、步进左右半区、滚动条拇指/轨道（唯一拼写） |
| `EditWidgetHit` | 命中测试唯一实现：绘制与点击共用，防「画的地方点不到」 |
| `EditAreaGeometry`（已有） | 行账本常量与行 Y；本批只加 widget 行序号推导，不改既有行距 |

纪律：矩形推导**只许**在 `EditWidgetGeometry` 出现一次（渲染与点击各算一份是几何漂移同族陷阱）；
滚动条拇指尺寸 = 视口/内容比例 × 轨道长，带最小拇指长（可拖）。

### 4.4 交互流水 / Interaction flow

1. **点击**：`GraphEditAreaClicks` 的 CUSTOM 段先问 `EditWidgetHit`——命中按钮 → 本地乐观更新
   + 发 op（沿 BOOL 行既有路径）；命中滚动条拇指 → 进入拖拽；命中轨道 → 翻一页。
2. **拖拽**：`GraphEditor` 的鼠标拖动分派新增「编辑区滚动」优先于节点拖动（仅当起点是拇指）；
   拖拽只改瞬态偏移，不发 op、不写 NBT。
3. **滚轮**：不进编辑区组件（保持缩放）；`Ctrl+滚轮` 仍归注释文本。
4. **失焦/关闭**：偏移表随编辑器销毁清空；重开回顶。
5. **协作**：他人对参数的写入经既有图同步替换节点数据，按钮显示随即更新；滚动偏移不跨玩家同步。

### 4.5 边界 / Bounds

- v1 不做「动作按钮」（点击调用提供方服务端回调）：那需要新 op + 提供方回调契约 + 撤销/准入
  语义，按真实需求另批（§5 V11）。
- 不做编辑区任意绘制/任意控件（只此五类）。
- 不改内置节点的编辑区行为（滚动范围锁在 CUSTOM）。
- 不做滚轮滚动（V8）。

### 4.6 侧栏「方块」设置页 API（2026-12-06 追加）

用户追加需求：**侧栏「方块」分类也开放 API**，附属能在其中放置自己的调整参数区域。

- **API（`api.client`，客户端专用）**：`BlockSettingsPanels.register(blockId, panel)`；
  `BlockSettingsPanel` 提供 `title()`、`build(BlockSettingsContext, BlockSettingsUi)` 和可选的
  `revision(context)`，上下文给出宿主坐标与客户端方块实体。数据版本变化后，页面在拖动和文本输入结束时刷新。
  `BlockSettingsUi` 提供滑块（min/max/step）、开关、数值输入、文本输入、整行按钮、留白和自绘行。
  `widget(height, factory)` 让附属按页面分配的坐标与尺寸创建 `AbstractWidget`，滚动后按控件当前坐标绘制与命中。
- **归属**：按**方块注册名**（`modid:block`）匹配当前打开编辑器所处方块；一个方块可登记
  多个面板（同 id 标题唯一，重复启动即炸），「方块」板块按登记序列出入口行，点击打开
  侧栏内页（与雷达设置页同款页框/滚动/返回）。
- **值域归附属**：控件是客户端 UI——引擎不持久化、不同步；回调里由附属写自己的配置、发
  自己的网络包或只影响本端视觉。需要服务端权威的参数走附属自己的协议（与 V7「零协议
  新增」同一口径）。
- **交互**：滚动条拖动/轨道翻页、滚轮在面板内滚动（不缩放画布）、输入框焦点与键盘路由、
  底部返回键 + Esc 回「方块」页；控件沿用 `BlockSettingsControls` 的编辑器皮肤。
- **方块 id 来源**：`GraphEditor.Host.blockId()` 默认 null（不参与匹配），
  `AbstractGraphScreen` 从当前方块状态解析注册名——CSC 自有宿主与泛用屏自动生效。
- **边界**：自绘控件按行布局，复用页面的视口裁剪和鼠标路由。API 不提供面板内自定义弹窗或服务端面板。

---

## 5. 决策记录（可否决）/ Decisions (vetoable)

| # | 决策 | 建议 | 理由 / 代价 |
|---|---|---|---|
| V1 | 是否反转 D4 | **是，范围收敛到体部带 + 编辑区组件**（2026-12-06 用户确认反转） | 需求真实；边界=组件化、不接管渲染/交互/协议 |
| V2 | 几何归属 | **进 schema（`CustomNodeUi`/`NodeBodySpec`，一个 `ui` 组件）**，不进画笔 | 几何单源是硬约束；画笔自报会漂移 |
| V3 | 画布形态 | **窄画布四原语**，不交 `GuiGraphics` | 状态卫生与跨版本稳定；表达力按需扩原语 |
| V4 | 画笔数据面 | **参数 + 上一 tick 输出 + zoom/detail + millis** | 客户端快照只有输出（ADR-0008）；输入值不承诺 |
| V5 | 注册时机/校验 | **客户端初始化注册；首帧校验 id** | 跨模组 init 顺序不可控 |
| V6 | 故障与性能 | **逐节点异常隔离 + 性能页全局开关 + 独立耗时桶** | 第三方代码在渲染线程，必须可关、可观测 |
| V7 | 编辑区组件集 | **五类**：滚动条、步进、循环、开关、物品槽；按钮全部参数绑定、走既有 op | 零协议新增；撤销/协作/回执自动继承 |
| V8 | 滚动条范围与手势 | **CUSTOM 专属、内容超 216px 自动出现、拇指拖拽 + 轨道翻页、不抢滚轮**；偏移瞬态不持久化 | 不破坏滚轮=缩放的既有习惯；内置节点零变化 |
| V9 | API 版本 | **保持 0.1.0，不升版**（2026-12-06 用户口径） | API 尚未正式发布；公开发布前全部面同属 0.1.0 experimental，不累计升版。0.2.0 的波 2 升版同步回退；电推仓的 `isAtLeast(0,2,0)` 门需在其仓另行下调 |
| V10 | 「调用节点跟工具类」词义 | **已澄清 = 编辑区滚动条与按钮**（closed） | 原 Java 调用工厂/共享子图两读均被否（§1.2） |
| V11 | 动作按钮（服务端回调） | **v1 不做**，按真实需求另批 | 需新 op + 提供方回调 + 撤销/准入语义，超出「组件化」范围 |
| V12 | 侧栏方块设置页 API | **客户端控件集 + 按方块 id 注册 + 值域归附属**（2026-12-06 追加） | 六类内置行和自绘行，零协议新增，面板按当前方块匹配 |

---

## 6. 实施波次 / Waves

> 当前附属见[主仓与附属索引](../README.md#repository-index)。波 2 需要专用测试节点，波 3 可用电推实测。

| 波 | 内容 | 触及面 | 交付判据 |
|---|---|---|---|
| 0 | 本稿定稿 + 决策拍板 | `docs/` | 拍板记录回写本文件 |
| 1 | **主仓自绘缝**：`CustomNodeUi`/`NodeBodySpec`/`CustomWidget` + `api.client` 四件 + `NodeRenderer` 画笔接线 + `SpatialIndex` 几何 + **编辑区组件**（滚动条/步进/循环 + 工具类 + 三方差账）+ 性能开关/耗时桶 + dist 守卫 | `api/`、`api/client/`、`client/editor/`（NodeRenderer、EditPanel、GraphEditor、GraphEditAreaClicks、EditorPerfSettings、GraphPerfScene）、`graph/SpatialIndex` | 通用节点外观与交互零变化；无画笔时逐帧零调用；专用服务器可启动；单测绿；API 保持 0.1.0 |
| 2 | **自绘与编辑组件** | 专用测试节点（待准备） | 显示实时信号条，20 个以上参数可滚动，步进和循环按钮可操作 |
| 3 | **电推接入** | [csc-electric-push](https://github.com/y15173334444/csc-electric-push) | 验证「最大推力」设置页和「推进比例」节点的读写闭环 |
| 4（可选） | 动作按钮（V11）与更丰富原语（sprite 等），按真实需求另批 | `api/` | 另立批 |

### 波 1 实施注记（2026-12-06，工作树 `csc-addon-node-api`）

- **批 A（schema）**：`NodeBodySpec`（上限 320/400）、`CustomWidget`（STEPPER/CYCLER，工厂 +
  拒绝面）、`CustomNodeUi`（body + widgets，同键唯一）；`CustomNodeType` 追加第 6 组件 `ui`，
  保留 5 参与 4 参兼容构造，跨字段校验「按钮只绑已声明的 NUMBER 参数」。
- **批 B（几何）**：`SpatialIndex.nwStatic/nhStatic` 读 schema 体部带（提供方缺席回退默认）；
  `customRowCounts` 单源（字段/BOOL/ITEM），`customEditContentHeight/ViewHeight/Overflows`
  同源；CUSTOM `editHeight` 收口到视口上限 `CUSTOM_EDIT_VIEW_MAX_H = 216`。
- **批 C（画笔）**：`api.client` 四件（Painter/Context/Canvas/Painters）+ 实现侧
  `CustomNodePainterRegistry`/`CustomNodePaintContextImpl`；`NodeRenderer` 在图表带槽位画体部带
  （scissor 裁剪、逐节点异常隔离、耗时告警）；性能页新增「自定义节点绘制」开关（默认开，
  `perf.custom_painters`）；`ApiClientDistGuardTest` 钉死 common 零引用。异常/耗时日志与注册表
  计数可测（上下文数据面在无 GUI 下可单测）。
- **批 D（编辑区组件）**：`EditWidgetGeometry` 几何单源（轨道/拇指/内容右缘/widget 行/值推进）；
  滚动条 = 拖拇指 + 轨道翻页，**不抢滚轮**，偏移住 `EditState.customScroll`（瞬态）；
  `EditPanel` 行内容随偏移上移并由 `NodeRenderer` 包裹 `renderAt` 做视口裁剪；步进/循环按钮
  点击走既有 `SET_PARAM`；滚动条只在 CUSTOM 溢出时出现，内置节点零变化。
- **批 E（侧栏方块设置页，2026-12-06 追加）**：`api.client` 三件
  `BlockSettingsPanels`/`BlockSettingsPanel`/`BlockSettingsUi` + 注册表（按方块 id、标题唯一）；
  `BlockSettingsPage` 引擎页（可滚动内置控件及自绘行、底部返回、滚轮不缩放画布）；侧栏新增
  `Section.BLOCK_PANEL` 与「方块」板块入口行（所有宿主可见）；`Host.blockId()` 由
  `AbstractGraphScreen` 从方块状态解析。键盘/拖动/滚轮/点击全部沿雷达页的既有路由扩展。
- **首个真实消费者（另一仓，2026-12-06）**：电推仓的「电推 · 最大推力」页——滑块
  0–500 N，写端走电推自己的服务端权威包（带 64 格距离门），值随 BE NBT 存读（旧档按满
  推力），客户端滑块乐观回显。
- **落地口径偏差**：滚动条宽 8px（右缘留白 4px）、步进按钮左右半区点击、视口上限 216px；
  文档 §4 的「10px」按实现为准。
- **测试**：1742 绿（新增 schema/几何/画笔/上下文/组件几何/侧栏注册表/dist 守卫七组锚；
  旧账本字符串锚随 `customRowCounts` 单源改写）。
- **未做**：附属示范与实机验收（波 2）；`sprite` 原语与动作按钮（V11）按需另批。

---

## 7. 验收与测试 / Acceptance and tests

**自绘缝（主仓）**

1. **几何同步**：带体部带的自定义节点，渲染宽高 ≡ `SpatialIndex.nwStatic/nhStatic` ≡ 命中矩形
   （纯函数锚，沿既有几何单源测试口径）。
2. **绘制越界不可见**：画笔涂出带外，像素断言只落在带内（或 scissor 状态断言）。
3. **异常隔离**：抛异常画笔 → 本帧通用外观、后续帧不崩、日志只一次。
4. **缺席语义**：无画笔 / 无提供方 → 与今天逐像素一致。
5. **dist 守卫**：common/服务端包对 `api.client` 的引用为零；专用服务器启动冒烟。
6. **开关**：性能页关掉后画笔调用计数为零；开着时计数 = 可见带画笔节点数。
7. **javadoc/doclint**：api 与 api.client 双语 javadoc，`gradle javadoc` 零告警。

**编辑区组件（主仓）**

8. **账本三方一致**：widget 行/滚动视口下，`EditPanel` 行矩形 ≡ `GraphEditAreaClicks` 命中矩形
   ≡ `SpatialIndex.editHeight` 推导（含超视口收口）。
9. **滚动条触发**：内容 ≤ 上限不出现；超限出现且节点高度被收口；拇指拖拽/轨道翻页只改瞬态偏移
   （无 op、无 NBT 变化）；关闭编辑器后偏移清零。
10. **按钮写入**：步进/循环点击发出 `SET_PARAM`（序位与钳制正确），撤销/协作路径与 BOOL 行同款；
    连续点击不产生额外协议面。
11. **滚轮回归**：编辑区上滚轮仍是缩放（锚死既有习惯）；`Ctrl+滚轮` 仍是注释滚动。
12. **内置零变化**：非 CUSTOM 节点的编辑区行为逐像素/逐交互不变（回归）。

**侧栏方块设置页（主仓）**

13. **注册与归属**：按方块 id 查表；同 id 标题重复启动即炸；打开 A 方块的编辑器看不到 B 方块
    的面板；无面板的方块不出现任何行。
14. **入口与页面**：入口行在「方块」板块（有/无雷达机制两种布局都正确）；点击开页、Esc/返回回
    「方块」；页内滚动、滚轮不缩放画布、输入框焦点与 Enter 结束输入可用。
15. **值域归附属**：控件回调只到附属（无新 op、无 NBT 写入）；关页/重开重建控件树。

**附属接入**

16. 在同一个测试节点上验证自绘画笔、步进和循环按钮及滚动条。电推的「推进比例」节点只提供坐标文本框。
17. 打开电推的「方块 → 最大推力」页，调整滑块后重开，确认设置保留。开关和按钮另用测试面板验证。
18. 按[回归清单 H5](1.3.0-game-regression-checklist.md#h5) 在存档副本验证附属缺席与重装，分别记录节点、参数和连线。

---

## 8. 风险与未决 / Risks and open questions

| 风险 | 影响 | 处置 |
|---|---|---|
| 自绘/组件变成「半个 GUI 框架」 | 范围膨胀、跨版本维护 | §3.1/§4.5 边界锁死；新原语按真实需求逐条批 |
| 渲染线程被画笔拖慢 | 帧率 | 全局开关 + 耗时桶 + 单节点阈值告警；必要时自动降级 |
| 专用服务器误加载客户端类 | 启动崩溃 | 包纪律 + 引用守卫 + 服务器冒烟（测试 5） |
| 行账本/命中漂移 | 点不到、画错位 | 矩形推导单源（`EditWidgetGeometry`）+ 三方差账测试（测试 8） |
| 滚轮优先级被误改 | 缩放习惯被破坏 | V8 明示不抢滚轮；测试 11 锚死 |
| 滚动偏移状态泄漏 | 重开位置错乱/内存 | 瞬态表随编辑器销毁；不持久化、不同步 |
| 视口收口改变旧节点高度 | 观感变化 | 只对超限 CUSTOM 生效；CHANGELOG 明示 |
| 动作按钮呼声 | 需求外溢 | V11 暂缓，收集真实用例后另批 |

**未决问题**：自绘是否需要 `sprite`（纹理）原语？体部带是否需要「折叠时也绘制」开关？
画笔是否给「本节点是否被选中/悬停」标志（v1 建议不给，保持纯数据面）？滚动条是否允许
「轨道双击跳顶/底」（v1 不做）？

---

## 9. 交叉引用 / Cross references

- `docs/1.3.0-public-api-exploration.md`：§5 语义承诺、§6.1 分域纪律、D4/D9 决策记录、§9 波次。
- `docs/code-architecture.md`：GraphEditor/NodeRenderer 渲染分层与几何单源。
- `docs/known-open-issues.md`：观测面板/性能面相关条目（画笔耗时桶沿既有观测设施）。
- `docs/adr/0008-client-consumes-eval-snapshot-only.md`：客户端读值唯一入口。
- `docs/file-topology-split-review-2026-10-11.md`：NodeCharts/EditPanel 切口（本稿的接线位置）。
- [主仓与附属索引](../README.md#repository-index)
  - 主力附属 [csc-aviation](https://github.com/y15173334444/csc-aviation) 提供「周期变距」和「物理轴承」的节点教程。
  - 实战示例 [csc-electric-push](https://github.com/y15173334444/csc-electric-push) 展示如何接入「推进比例」节点和「最大推力」设置页。

---

## 10. 扩展批：滑块 / 二维面板 / 接入只读 / 字段行（2026-12-07）

首个真实航空附属（`csc-aviation`，周期变距）暴露出三处表达能力缺口，按「API 仍 0.1.0、
实验期面可变」的口径就地扩展（用户 2026-12-07 拍板）：

1. **滑块（`CustomWidget.Kind.SLIDER`）**：`min`/`max`/`step` 三个新字段（`step` 兼作量化步长），
   拖动拇指/点轨道经既有 `SET_PARAM` 写入；拖拽 80ms 节流、松手补齐。
2. **二维面板（`api.CustomPad`）**：双轴各绑定一个 NUMBER 参数；占 4 行账本（72px），
   x 右增、y 上增；`CustomNodeUi` 增 `pads` 列表（2 参兼容构造保留）。
3. **接入只读（`pin` 绑定）**：组件可绑定输入引脚；该引脚有连线时组件只读并显示反馈值。
   服务端 `CustomNodeContext.inputConnected(pin)`（默认 false）供求值分流；客户端反馈值由
   「上游输出 + 当前图连线」解析（`EditState.graph` + `EvalSnapshot`），与求值同源、不重算。
   画笔上下文同批开放 `input(pin)` / `inputConnected(pin)`。
4. **字段行收编（`CustomParam.fieldRow`）**：控件已完整呈现的 NUMBER 参数可置 false，
   编辑区不再重复渲染原始 EditBox；false 必须被某个 widget/pad 呈现（构造期跨字段校验）。

几何单源仍在 `EditWidgetGeometry`：`sliderTrackX0/X1`、`sliderValueAt`、`sliderKnobX`、
`padRow`、`padBlockH`、`padAxisValue`、`padAxisCoord`、`quantize`；行序号 `padRow`（pad 在
字段/BOOL/ITEM 行之后、widget 行之前）与 `widgetRowWithPads` 同时被 `EditPanel` 绘制、
`GraphEditAreaClicks` 命中、`GraphEditor` 拖拽三处引用。锚：`WidgetKitExtensionTest`
（声明面/拒绝面/跨字段）、`WidgetKitGeometryTest`（账本/映射/互逆/量化守卫）。

## 11. 附属节点菜单分类

在模组构造期用 `CustomNodes.register` 注册节点后，调用
`CustomNodes.registerCategory(String categoryId, String translationKey, String... nodeIds)`
一次声明一个分类的全部成员。分类 ID 采用小写 `modid:path`，至少传入一个同命名空间的节点 ID。
一个附属可声明多个分类，每个节点最多加入一类。

航空附属在构造期将两个已注册节点归入「航空」。各自的方块实体通过 `HostGraphs.bind` 声明宿主后，
再将对应节点加入本机的准入名单。

```java
CustomNodes.registerCategory("csc_aviation:aviation", "category.csc_aviation.aviation",
    "csc_aviation:cyclic_pitch", "csc_aviation:physics_bearing");

// 旋翼核心完成宿主绑定后
CustomNodes.admitToHost("csc_aviation:cyclic_pitch", "csc_aviation:cyclic_rotor");

// 物理轴承完成宿主绑定后
CustomNodes.admitToHost("csc_aviation:physics_bearing", "csc_aviation:physics_bearing");
```

在附属的 `assets/csc_aviation/lang/` 下为 `category.csc_aviation.aviation` 提供译名，
`zh_cn.json` 用「航空」，`en_us.json` 用 “Aviation”。右键菜单和侧栏节点库只显示当前宿主允许的节点，
自动隐藏空分类，搜索仍按节点标题匹配。

旧附属无需改动，未分组节点仍在「自定义」中。使用此接口的新版航空附属在编译和运行时都需要
包含 `registerCategory`、`registerLegacyParameters` 和[节点教程 API](#14-附属节点教程) 的 CSC 构建。
实验期 API 版本仍为 `0.1.0`。

## 12. 附属节点本地化

附属可在 `assets/<namespace>/lang/` 的语言文件中逐项提供译文。标题键格式为 `node.<namespace>.<path>`。
CSC 客户端将节点 ID 中的冒号换成点，保留路径内的斜杠。例如 `planes:rotor/pitch` 的标题键为
`node.planes.rotor/pitch`。右键菜单和侧栏节点库都能用原始标题或译名搜索。

| 在标题键后追加的内容 | 显示位置 |
|---|---|
| `.input.<原始标签>`、`.output.<原始标签>` | 输入、输出引脚 |
| `.param.<key>` | 编辑区控件，使用声明中的原始参数键 |
| `.pad.<xKey>.<yKey>` | 二维面板，按横轴、纵轴顺序填写参数键 |

标题键和表中各项都可再加 `.hint` 提供悬停说明。参数还支持以下后缀。

- `.param.<key>.unit` 原样追加单位。需要空格时写在译文中，如 `" rpm"`。
- `.param.<key>.placeholder` 在文本框为空时显示，提示文字不会写入参数。
- `.param.<key>.value.<序号>` 提供完整状态文字。`BOOL` 用 `0`、`1` 表示关、开，
  `CYCLER` 从 `0` 开始编号。例如开关的两种状态可分别写为「已关闭自动调节」和「已开启自动调节」。

缺少翻译键的项目沿用原显示。译文只影响客户端界面，接线、存档和服务端求值保持不变。

## 13. 兼容旧版参数顺序

自定义节点的 `pcount` 记录全部参数的数量，包括文本和物品槽。数值和开关按下标保存在 `p0`、`p1` 等键中。
删除中间的参数会使后面的值错位。附属可以在 `CustomNodes.register` 之后登记旧版的完整键序列。

```java
// 当前顺序为 x、y、yaw。旧版将一个文本字段放在 yaw 之前。
CustomNodes.registerLegacyParameters("planes:control", "x", "y", "target", "yaw");
```

读取存档、导入图或撤销删除时，CSC 按节点 ID 和旧参数总数选择声明。示例中，原先的 `p3` 会
填入当前 `yaw` 对应的 `p2`。已删除的键会跳过，旧图缺少的值补零。文本本身按键读写，
只恢复仍声明为文本的字段。引脚与物品槽须分别保持原顺序。

每个旧版本的参数数量必须在 1 至 32 之间。同一节点每个长度只能登记一次，且不能与当前长度相同。
更新时避免复用已登记的旧长度，否则启动时会拒绝登记。未匹配到任何旧声明时按原下标读取。
重新保存时使用当前参数顺序，文件格式保持不变。

## 14. 附属节点教程

> ✅ CSC 内置 111 课，覆盖[节点指南第 1–111 项](node-guide.md#1-常量--constant)。[航空附属](https://github.com/y15173334444/csc-aviation)的配套源码在
> `client/AviationTutorials.java` 注册「周期变距」与「物理轴承」两课。玩家操作见[节点教程](node-tutorial-design.md)。

航空附属编译和运行时都需要带 `api.client.CustomNodeTutorials` 和 `NodeTutorial.Panel` 的新版 CSC。
多个实验期构建共用 API 版本号 `0.1.0`，请核对依赖包中是否包含这两个类。CSC 本身可独立使用。

### 在接线前教手调

附属在 `NodeTutorial` 构造器末尾传入可选的 `Panel`。保留原来的八参数构造器，省略面板时直接进入原先的讲解。
演示与练习各从主讲节点的默认值开始，不带连线。玩家在开场或邀请时可点「进入接线」，练习途中也能跳过。
进入接线段时使用原有的 `nodes` 和 `initial`，手调值不会带过去。

| 教学项 | 脚本设置 | 播放与判定 |
| --- | --- | --- |
| 展开 | `open` | 高亮右上角 ▶。点击三角或推进对白进入演示，练习时由玩家点击 ▶。 |
| 分步演示 | `Adjustment(key, value, line)` | 按参数键指向真实控件。滑杆与摇杆沿途显示量化读数，按钮切换档位，后一步保留前一步的值。 |
| 总结 | `result` | 等待玩家重播或继续。跳至结果会补齐剩余设置，跳过的对白不进入记录。 |
| 手调练习 | `invite`、`Goal(key, value, tolerance, task, retry)`、`success` | 每次只操作高亮控件，松手后按绝对误差判定。摇杆会同时更新两轴，只检查声明的那一轴。 |
| 仅演示 | `goals = List.of()` | `invite` 和 `success` 均传 `null`，总结后直接进入接线段。 |

参数键来自 `CustomNodeType.params()`。开关用 0 和 1，循环按钮从 0 编号。步进按钮从默认值按步长增减。
注册时会核对键、控件类型、范围与量化，并用真实轨道的逻辑像素检查练习目标能否选中。文本框和物品槽不能作为手调步骤。
同一个键可在不同步骤重复出现。请给细滑杆留下合理容差，例如油门 0.25 允许 ±0.03，角度 90° 允许 ±3°。

### 航空课程的接线

| 节点 | 第一步 | 第二步 | 课程使用的设置 |
| --- | --- | --- | --- |
| 周期变距 `csc_aviation:cyclic_pitch` | 0.25 → 油门/转速 `float:4` | 10 → 基础桨距 `float:3` | 默认油门模式，目标转速 128 RPM |
| 物理轴承 `csc_aviation:physics_bearing` | 1 → 工作模式 `float:0` | 90 → 目标角度 `float:2` | 默认舵机限速 30 RPM |

在对应方块的编辑器中，将鼠标停在常驻节点库或画布的节点上，长按 `W`。练习时可调换接线顺序。
转速和角度是示例的目标值，临时图不会控制世界中的设备。

### 给自己的节点注册课程

1. 在模组构造期调用 `CustomNodes.register` 并保留传入的 `CustomNodeType` 实例。节点的宿主准入仍由
   [`CustomNodes.admitToHost`](#11-附属节点菜单分类) 管理。
2. 仅在本模组的客户端初始化事件 `FMLClientSetupEvent` 中注册课程。当前模组 ID 必须与节点命名空间一致，
   `owner` 必须是第一步的原实例。每个自有节点限一课。
3. 在 `assets/<modid>/lang/zh_cn.json` 和 `en_us.json` 中填写对白、画布提示和反馈。下例用
   `line("drive")` 配对 `tutorial.csc_aviation.cyclic_pitch.drive` 和
   `tutorial.csc_aviation.cyclic_pitch.drive.caption`，分别提供对白和画布下方的「0.25 → 油门/转速」提示。

下面用周期变距的实际参数和引脚演示手调油门、右推摇杆，再接油门和基础桨距。将类放入附属的客户端包，在上述事件中调用
`event.enqueueWork(() -> PitchLesson.register(CyclicPitchNodes.schema()))`。
改写到自己的附属时，替换节点声明、引脚 ID 和译键。完整航空课程已注册该节点，避免重复调用。

```java
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.client.CustomNodeTutorials;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import java.util.List;

final class PitchLesson {
    private static final String KEY = "tutorial.csc_aviation.cyclic_pitch.";

    private static Line line(String step) {
        return new Line(KEY + step, KEY + step + ".caption");
    }

    static void register(CustomNodeType owner) {
        var nodes = List.of(Node.constant("pitch", 0, 10), Node.constant("throttle", 0, 0.25f),
            new Node("rotor", owner.id(), 1));
        var drive = new Wire("throttle", "float:0", "rotor", "float:4");
        var pitch = new Wire("pitch", "float:0", "rotor", "float:3");
        var demo = List.of(new Demo(drive, line("drive")), new Demo(pitch, line("pitch")));
        var practice = new Practice(line("invite"), line("task"),
            "tutorial.csc_aviation.invalid", "tutorial.csc_aviation.occupied");
        var solved = new Scene(List.of(drive, pitch), KEY + "readout.target", Feedback.CORRECT, KEY + "correct");
        var panel = new Panel(line("panel.open"),
            List.of(new Adjustment("throttle", 0.25f, line("panel.throttle")),
                new Adjustment("x", 1, line("panel.right"))),
            line("panel.result"), line("panel.invite"),
            List.of(new Goal("throttle", 0.25f, 0.03f, line("panel.task.throttle"), KEY + "panel.task.throttle.retry"),
                new Goal("x", 1, 0.1f, line("panel.task.x"), KEY + "panel.task.x.retry")),
            line("panel.success"));
        CustomNodeTutorials.register(owner, new NodeTutorial("rotor", nodes, List.of(),
            List.of(line("intro")), demo, line("result"), practice, List.of(solved), panel));
    }
}
```

- **摆放节点。** `rotor` 是主讲节点在本图内的局部键，`owner.id()` 是自有节点的注册类型 ID。列号从左向右递增，同列按声明顺序自上而下排列。
  连线端点使用局部键与稳定引脚 ID。输入和输出各自从 `float:0` 开始编号。
- **选择辅助节点。** 可搭配同命名空间已注册的自定义节点、常量 `const` 和以下 16 种内置节点。
  主讲节点仍限附属自有节点。
  - 四则与其他运算用 `add`、`sub`、`mul`、`div`、`mod`、`pow`、`root`、`abs`、`ceil`、`floor`。
  - 比较路由用 `interp`，两个 `in` 输入从上到下分别是 `float:0` 和 `float:1`。
  - 比较用 `gt`、`lt`、`eq`、`ge`、`le`。
- **区分内置课与附属课。** [常量课](node-tutorial-design.md#常量与红石输入输出)只开放主讲节点的「值」参数引脚。附属示例里的常量仍为只读，红石输入和输出也未加入辅助节点名单。[向量十课](node-tutorial-design.md#向量节点)使用内置示例向量，附属课程可用的辅助节点范围保持不变。[与门课](node-tutorial-design.md#与门)使用两个常量演示接线，`and` 仍不在附属可用的辅助节点名单中。信号课的向量和音频节点、时序课的上游循环、两门坐标课的参数接线、公式课的脚本练习、[键鼠和手柄课](node-tutorial-design.md#键盘按键到手柄扳机)的模拟按键，以及[视角与运动课](node-tutorial-design.md#世界视角到速度)所用的信号探针和五拍对照表均只在对应内置课中使用。[分割和显示器课](node-tutorial-design.md#分割和显示器)中的发生器、像素样例、练习色板和小屏也仅供本体课程使用。
  [封装课](node-tutorial-design.md#封装与输入输出)的临时子图、动态端口、直接换源和[目标输出课](node-tutorial-design.md#目标输出)的雷达样本均仅供本体演示与练习。附属脚本中每个输入仍只能接一个来源。[目标转速课](node-tutorial-design.md#目标转速)的变速器节点和[数控齿轮箱五课](node-tutorial-design.md#数控齿轮箱)的移动、转动、等待、离合、编码器也不能用作附属课的辅助节点。
  [信号发生器与信号探针](node-tutorial-design.md#信号发生器与信号探针)现可分别作为内置课的主讲节点。附属仍不能把这两个节点加入示例图，也不能通过复用局部键取得内置曲线、探针历史或对照表。
  [继电器 A 与继电器 B](node-tutorial-design.md#继电器-a-与继电器-b)、[注释](node-tutorial-design.md#注释)和[应力状态与转速](node-tutorial-design.md#应力状态与转速)只在内置课中使用。附属示例图不能添加 `relay_a`、`relay_b`、`comment`、`stress` 或 `rpm` 作为辅助节点。
  [曲目课](node-tutorial-design.md#曲目)的播放模式按钮、五拍样本和音频误接提示仅供本体使用。[功放课](node-tutorial-design.md#功放)的示例频道和预设力度曲线同样仅供本体使用。[波形整形课](node-tutorial-design.md#波形整形)的曲线练习和目标吸附也只在本课生效。[声道拆分课](node-tutorial-design.md#声道拆分)的五档布局和六路接线使用本体专用的静音示例。[播放课](node-tutorial-design.md#播放)在临时图里声明的三个示例频段也只供本体使用。附属示例图不能添加 `music`、`amp`、`wshape`、`channel`、`speaker_play` 或 `bus_in` 作为辅助节点。
- **安排节奏。** `intro` 至少一句，`initial` 是开始、重播和练习时已有的连线。
  每个 `Demo` 追加一根线，最后显示 `result`。纯讲解可将 `demo` 留空，跳过练习则将 `practice` 设为 `null`。
- **设置反馈。** 每个 `Scene` 列出当前全部连线，顺序不限。有练习时，初始接线必须尚未通过，演示终点须对应
  `CORRECT`。其他有效解用 `ALTERNATE`，下一步提示用 `HINT`，纠错用 `RETRY`。
  未匹配的组合隐藏读数，玩家仍可调整。轴承课允许 90 同接模式和角度。该接法满足模式输入大于 0.5、目标角度为 90° 两个条件，使用 `ALTERNATE`。
- **核对读数。** `Scene.readout` 接受译键、数字算式或空串。客户端使用预设读数，教程不会调用服务端求值行为。
  自定义画笔没有服务端快照，节点下方的读数不会回填到画笔的引脚值。调整算法后请一并复核读数和对白。
