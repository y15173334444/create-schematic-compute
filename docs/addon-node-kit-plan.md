# 附属节点套件：自绘节点 API 与调用节点/工具类组件 规划 / Addon Node Kit Plan

> 日期 / Date：2026-12-06
> 状态 / Status：📝 规划稿（未拍板）——决策点见 §5，拍板后再动代码。
> 基线 / Base：`main` @ `f2e3889f`（规划工作树 `csc-addon-node-api`，与并发施工面隔离）。
> 口径 / Scope：机制级描述、类名为引用锚；本文覆盖两半——**主仓公开 API 的自绘缝**（§3）与
> **附属仓的调用节点/工具类组件**（§4）。
> 关系 / Relation：本文对《1.3.0 公开 API 探索与拍板》**D4（第三方自绘 UI 否决）**提出范围收敛后的
> 反转，理由与替代约束见 §3.1 与 §5 V1；其余决策不动。API 版本按 D9 纪律以「新增向后兼容面」升
> 0.3.0（§6）。

---

## 1. 需求与解读 / Requirement reading

### 1.1 原话拆解

> 「另开一个工作树用来规划附属模组自绘节点 API 与调用节点跟工具类的组件」

拆成两件要规划的东西：

1. **附属模组自绘节点 API**：第三方（附属）模组的自定义节点，不再只吃本模组内置的通用外观，
   而是在编辑器里画出自己的节点体（图标、仪表、波形、状态图等）。
2. **调用节点跟工具类的组件**：附属仓的组织形态——节点是「调用方」，逻辑住在「工具类」里；
   规划这套组件的分层、契约与样板。

### 1.2 采用的解读与备选 / Chosen reading and alternatives

**采用解读 A（本稿展开）**：

- 自绘 = 主仓公开 API 增一条**客户端渲染缝**，附属按节点 id 注册「体部带画笔」；
- 调用节点 = 附属仓里**薄适配节点**（schema + 行为 = 读参数/输入 → 调工具类纯函数 → 写输出），
  工具类 = 不依赖图域类型的纯函数工具（寻址解析、钳制、单位换算、检查点打包等）。

**备选解读 B**：主仓完全不开渲染缝，只在附属仓内做「好看的节点」——不可能：节点体由
`NodeRenderer` 统一绘制，附属代码没有任何绘制入口，此解读等于不做事，不满足需求。

**备选解读 C**：调用节点 = 图内「调用共享子图/函数图」的节点（图语言的 function call），
工具类 = 可复用的「工具图」。这与本稿的 Java 工具类不同域，属独立主仓特性（内置已有
ENCAPSULATION 内嵌子图，但无「按名引用共享子图」的调用语义）。**本稿不展开**，若用户本意是 C，
需另立批；§9 风险表列了识别信号（V10）。

**术语表**：

| 术语 | 本文含义 |
|---|---|
| 自绘节点 / custom-drawn node | 节点体部带由提供方注册的画笔绘制，标题/引脚/参数/编辑区仍归本模组 |
| 体部带 / body band | 节点引脚行之下、边框之内的矩形区域（与内置调试节点的图表带同槽位） |
| 调用节点 / call node | 附属仓的薄节点：schema 声明 + 把求值委托给工具类函数 |
| 工具类 / utility class | 附属仓的纯函数工具类：无图域类型、fail-closed、可无头测试 |

---

## 2. 现状事实底座 / Current-state facts

以下每条都是勘察结论，是设计的硬前提。

1. **自定义节点当前只有通用渲染器**：`NodeType.CUSTOM` 的标题、引脚、参数控件全部由
   `NodeRenderer.drawNode` 按 `CustomNodeRegistry` 的 schema 通用绘制；除标题查询外无 per-node
   客户端绘制入口。内置「特殊体部」（AMP/WSHAPE 曲线、DEBUG_SIGNAL_GEN 波形、DEBUG_PROBE 趋势）
   由 `NodeCharts` 以类型分支直调——那正是自绘缝要落的位置。
2. **节点几何是单源**：宽高唯一权威是 `SpatialIndex.nwStatic/nhStatic`，渲染、裁剪、命中索引、
   连线根共用。CUSTOM 现落默认宽 140、高 = 标题行 + 引脚行；**体部带需要几何声明进入同一处**，
   否则渲染与命中必然漂移（登记册同族教训：几何手抄第二份 = 漂移源）。
3. **客户端读值唯一入口是求值快照**：ADR-0008（客户端只消费 `EvalSnapshot`）。快照按节点 id 携带
   输出引脚值（`outputs`）。**输入引脚值不在客户端快照里**——画笔的数据面只能承诺「参数 + 上一
   tick 输出 + 自己的动画时基」。
4. **分域纪律**：`api` 包签名零图域类型、零 Create/Sable 类型；客户端类不得被服务端加载路径触碰
   （专用服务器启动约束）。现 `api` 只含纯值/接口，没有任何 MC 客户端类型。
5. **D4 原判**：2026-10-31 拍板「声明式 schema + 通用渲染器；**自绘 UI 否决**——第三方代码不进
   客户端渲染路径」。理由：性能与状态卫生不可控、dist 域风险、实验期面越少越好。
6. **附属仓已有「调用节点 + 工具类」的雏形**：电推仓的 `ElectricPushNodes`（schema + 行为）+
   `NodeInputs`（`parsePos`/`resolveTarget`/`clampRatio` 纯函数）；示例仓把 `parsePos` 复制了一份
   （`ExampleNodes` 私有方法）。形态已被两个附属实证，缺的是统一契约与样板收编。
7. **参数面客户端齐全**：数值参数在 `GraphNode.params`、文本在 `customTextParams`、物品在
   `itemParams`，schema 键到存储位的映射已有单一实现（`paramIndex`/`itemSlotIndex` 同源）；
   画笔上下文可以零新增存储地读到四类参数。

---

## 3. 自绘节点 API 设计 / Custom-drawn node API

### 3.1 边界：只开「体部带」，不开整节点 / Band-only, never the whole node

- 开放对象 = 节点体部带（引脚行之下、边框之内）的**像素绘制**；标题栏、引脚、连线、参数控件、
  编辑区、命中与交互**全部仍归本模组**。画笔不能改变节点语义、不能接管点击、不能画到带外。
- D4 反转的理由：节点视觉表达是附属的**真实需求**（仪表/波形/状态图是图计算的可观测面），而
  通用渲染器把第三方节点压成同款色块；「不进客户端渲染路径」的原意是**不可控的渲染接管**，
  体部带 + 窄画布 + 故障隔离可以在不接管渲染路径的前提下满足需求。
- 实验期（0.x）内形态可变；若实践证否，回收成本 = 删一个客户端子包与一处分支，不触持久化。

### 3.2 包位置与 dist 纪律 / Package location and dist discipline

- 新客户端子包 `api.client`（`io.github.y15173334444.create_schematic_compute.api.client`），
  只含画笔契约与注册门面；**任何 common/服务端类不得引用它**。
- `api.client` 的类可以引用 MC 客户端类型（`GuiGraphics` 的包装、`Minecraft` 字体等），但
  **公开签名不出现图域类型**（延续约束 10 的值级口径）。
- 注册只发生在客户端初始化（NeoForge `FMLClientSetupEvent` / `@EventBusSubscriber(Dist.CLIENT)`
  一类）；专用服务器永不加载该包。测试面加一条**引用守卫**（common 包到 `api.client` 的引用为零），
  沿网络包边纪律守卫的既有做法。

### 3.3 几何声明：进 schema，不进画笔 / Geometry declared in the schema

体部带尺寸是**节点形状**的一部分，不是绘制细节，所以进 `CustomNodeType`：

```java
/** 体部带声明（值类型，零图域）：在通用体（标题行 + 引脚行）之下追加的绘制带。
 *  extraWidth 加在整节点宽度上；extraHeight 加在节点高度上。 */
public record NodeBodySpec(int extraWidth, int extraHeight) {
    public static final NodeBodySpec NONE = new NodeBodySpec(0, 0);
}
```

- `CustomNodeType` 追加第 6 个组件 `body`；**保留 5 参兼容构造**（record 加字段用兼容构造收编，
  附属旧源码不改也能编）。
- 校验：`extraWidth ∈ [0, 320]`、`extraHeight ∈ [0, 400]`，超限抛 `IllegalArgumentException`
  （与 `MAX_SCHEMA_PARAMS` 同款启动即炸）。
- `SpatialIndex.nwStatic/nhStatic` 对 CUSTOM 读注册表 schema 的 body：宽 = 默认宽 + extraWidth，
  高 = 通用体高 + extraHeight。渲染、裁剪、命中、连线根因此**自动同步**。
- 提供方缺席（schema 未解析）→ 回退默认几何（占位壳）；提供方回归后节点变大——实验期接受，
  CHANGELOG 明示。
- 体部带局部矩形（节点局部坐标）：`x ∈ [2, nodeW-2]`，`y ∈ [HH + PH*rows, HH + PH*rows + extraHeight]`。

### 3.4 契约类型族 / The contract family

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
    boolean detail();              // LOD 判定（与内置次要文字同口径；false 时画笔应跳过细字/密线）
    long millis();                 // 仅供动画相位（墙钟，非游戏刻；不承诺与服务端 tick 对齐）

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

/** 注册门面。 */
public final class CustomNodePainters {
    public static void register(String nodeId, CustomNodePainter painter);
}
```

设计取舍（可否决，见 §5）：

- **不交出 `GuiGraphics`**：窄画布挡住批次/姿态/裁剪状态被第三方改写；四个原语覆盖仪表、波形、
  状态图、图标（图标走 `text` 的字形或后续 `sprite` 扩展）。需要更强表达时再按需求扩原语。
- **数据面只含参数 + 输出**：输入值不在客户端快照（事实 3），不承诺；提供方要展示输入可在图里
  接一个派生节点（或后续把输入值补进快照，那是图域契约变更，另议）。
- **`millis()` 而非游戏刻**：画笔不能读世界（渲染线程），动画相位只承诺墙钟；与游戏逻辑无关。
- **物品参数**：客户端节点副本已有 `itemParams` 与键映射（事实 7），一并开放，免得画笔为展示
  物品再自建通道。

### 3.5 注册与生命周期 / Registration and lifecycle

- **只许客户端初始化期注册**；重复 id 抛 `IllegalStateException`（与 `CustomNodes.register` 同款）。
- **不在注册时强校验 id 已在注册表**：跨模组初始化顺序不受控（节点类型常在 common 构造期注册，
  画笔在 client setup 期注册），强校验会依赖偶然顺序。改为**首帧校验**：id 未注册时 WARN 一次
  （带 modid + id），该画笔自然永不生效。
- 画笔随提供方模组卸载/重载不需要注销钩子：节点 id 的 schema 缺席时画笔不会被找到。
- **缺席回退**：无画笔 / 提供方缺席 → 通用外观（与今天完全一致）；已保存的体部带几何按 schema
  声明走（§3.3），因此提供方缺席时节点回落到默认尺寸。

### 3.6 绘制序、裁剪与命中原语 / Draw order, clipping, hit-testing

- 绘制序：标题 → 引脚标签 → 体部带 → 边框 → 引脚（引脚永远在带之上）→ 选中高亮。体部带与内置
  图表带**同槽位同层级**，因此与调试节点观感一致。
- **裁剪**：引擎在调用画笔前把裁剪矩形设为体部带的屏幕矩形（scissor），返回后恢复——画笔越界
  绘制不可见，第三方也不能污染带外。只有带画笔的节点付这份状态切换成本。
- **命中与交互不变**：体部带不产生任何交互原语（不可点击、不可展开）；命中测试仍按节点整体矩形
  走既有 `GraphHitTester`，与几何单源一致。
- **低缩放**：`detail()` 为 false 时建议画笔退化为色块/几何；引擎不替画笔决定。整节点在画布外
  （裁剪剔除）时画笔根本不被调用。

### 3.7 故障隔离与性能纪律 / Isolation and performance

- **异常隔离**：画笔抛异常 → 该节点本帧回退通用外观，日志按 `modid:node_id` 每会话只记一次；
  绝不让第三方代码把渲染线程带崩（信任模型不变的护栏）。
- **调用预算**：每可见节点每帧一次；开销进性能监视器的独立桶（`customPaint` ms），超阈值
  （建议单节点 0.5ms/帧）WARN 一次并带 id。不给画笔开线程、不允许它触发世界访问。
- **全局开关**：性能设置页新增「自定义节点绘制」开关（默认开），关闭后画笔零调用（计数可断言）；
  与文字 LOD 开关同款落盘机制。
- **无跨帧持有**：上下文与画布对象跨帧复用（池化）；画笔**不得**缓存上下文引用（契约明文，
  不做防御性复制）。

### 3.8 不做清单 / Non-goals

- 不做第三方**整节点**呈现（标题栏/引脚/编辑区不可换）；
- 不做第三方**交互**（点击/拖拽/弹窗）；
- 不做服务端侧绘制或数据推送（画笔只读客户端快照）；
- 不开放 `GuiGraphics`/RenderSystem 直通；
- 不改求值、准入、持久化语义（体部带纯表现）。

---

## 4. 调用节点与工具类组件 / Call nodes and utility-class components

### 4.1 分层与包布局 / Layering and package layout

附属仓（示例仓先行，电推仓随后迁移）统一三包：

```
<addon>/node/    调用节点声明（schema + 行为，薄）
<addon>/util/    工具类（纯函数，无图域类型，可无头测试）
<addon>/render/  自绘画笔（仅 client 包，实现 api.client 契约）
```

规则：

- 节点类**只做三件事**：声明 schema、读参数/输入、调 `util` 并把返回值包成 `CustomNodeResult`；
  出现分支/换算/解析逻辑即下沉 `util`。
- `util` 不 import 图域类型；要读写世界时签名显式带 `（ServerLevel, BlockPos）`，由节点从
  `ctx.level()/ctx.hostPos()` 传入；纯函数不得持有静态可变状态。
- 所有入口 fail-closed：畸形输入返回安全值/NULL，不抛异常（与既有 `NodeInputs` 口径一致）。

### 4.2 调用节点契约 / The call-node contract

样板收编为一个工厂（位于示例仓 `node/CallNodes`，先作**可复制参考实现**）：

```java
public final class CallNodes {
    /** 同步调用：fn 返回输出数组；抛异常 = 本次空转（框架捕获并空转，不熔断升级）。 */
    public static CustomNodeType register(String id, String title, Spec spec);

    public record Spec(
        List<String> inputLabels,
        List<String> outputLabels,
        List<CustomNodeType.CustomParam> params,
        Function fn) {}

    @FunctionalInterface public interface Function { float[] eval(Args a); }

    public interface Args {
        float in(int i);
        float number(String key); String text(String key); boolean bool(String key);
        CompoundTag state();
        ServerLevel level(); BlockPos hostPos(); long tick();
        boolean sliceExpired();
    }

    /** 可恢复调用：工具类以「步进器」形式暴露，框架负责检查点打包/挂起/完成。 */
    public static CustomNodeType registerResumable(String id, String title, Spec spec, Stepper step);
}
```

- 同步形态覆盖绝大多数调用节点（示例的 signal、电推的 push_ratio）；
- 可恢复形态把「循环边界检查 `sliceExpired()` → 打包检查点 → `suspended`」的样板收进框架，
  工具类只写「推进一段」的步进函数（示例 heavy 节点迁到此形态）；
- 工厂内部仍走官方 `CustomNodeBehavior` 契约，**不新增主仓 API**（见 §5 V8）。

### 4.3 工具类契约 / Utility-class contract

示例工具集（示例仓 `util/` 起步，电推仓按需复制/依赖）：

| 工具类 | 职责 | 备注 |
|---|---|---|
| `NodeInputs` | `parsePos` / `resolveTarget` / `clamp01` / `finiteOr` | 收编电推仓已有的同名实现与示例仓的私有副本 |
| `NodeMath` | RPM↔rad/s、tick↔秒、安全除法、死区、线性插值 | 纯函数，无 MC 类型 |
| `Checkpoints` | `CompoundTag` 游标读写（缺键默认值） | 只做样板，不藏状态 |

纪律：工具类的每个函数应能**无头单测**（不启动 MC）；涉及 `ServerLevel` 的函数用接口/显式参数
隔离，节点层负责 null 检查与降级（与公开 API 的 `ctx.level()` 约定同款）。

### 4.4 示例与真实附属的迁移 / Migration of the examples

1. 示例仓：`signal` → `CallNodes.register` + `NodeInputs`；`heavy` → `registerResumable`；
   新增一个自绘示例（signal 节点的体部带画实时信号条）。
2. 电推仓：`pushRatioSchema/Behavior` → `CallNodes.register`，`NodeInputs` 换用同一份契约
   （复制或后续抽出共享小库——先不建发布物，见 V8）。
3. 两仓各写一条「同一工具类在两边行为一致」的测试，证明契约不是示例仓专属。

### 4.5 边界 / Bounds

- **显式注册**，不做反射/注解扫描：schema 必须可读、初始化期即定，扫描会引入类加载顺序与
  dist 风险（v1 不做，v2 再议）。
- 调用节点不改变准入/预算语义：普通节点仍受 µs 义务与处置梯子，重调用仍走可恢复契约。
- 工具类不得越过公开 API 摸主仓内部类（那会回到「靠 internal 面存活」的老路）。

---

## 5. 决策记录（可否决）/ Decisions (vetoable)

| # | 决策 | 建议 | 理由 / 代价 |
|---|---|---|---|
| V1 | 是否反转 D4 | **是，范围收敛到体部带** | 需求真实（可视观测面）；边界=不带交互、不开整节点、窄画布 + 故障隔离；实验期可回收 |
| V2 | 几何归属 | **进 schema（`NodeBodySpec`）**，不进画笔 | 几何单源（渲染/裁剪/命中/连线）是硬约束；画笔自报会漂移 |
| V3 | 画布形态 | **窄画布四原语**，不交 `GuiGraphics` | 状态卫生与跨版本稳定；表达力靠按需扩原语 |
| V4 | 数据面 | **参数 + 上一 tick 输出 + zoom/detail + millis** | 客户端快照只有输出（ADR-0008）；输入值不承诺 |
| V5 | 注册时机/校验 | **客户端初始化注册；首帧校验 id，不强依赖注册顺序** | 跨模组 init 顺序不可控 |
| V6 | 故障与性能 | **逐节点异常隔离 + 性能页全局开关 + 独立耗时桶** | 第三方代码在渲染线程，必须可关、可观测 |
| V7 | 调用节点工厂归属 | **先落示例仓作参考实现**，电推仓迁移验证 | 不新增主仓 API；第二消费者实证后再收编（沿「组合线样板收编暂缓」先例） |
| V8 | 是否抽共享发布物 | **v1 不抽**（复制参考实现），两仓稳定后再说 | 避免为两个仓维护第三个 artifact；与「不另拆 artifact」口径一致 |
| V9 | API 版本 | **0.2.0 → 0.3.0**（y = 新功能） | D9 纪律；0.x 实验期签名可变 |
| V10 | 「调用节点」词义 | **按 Java 工具类调用解读**；若本意是「调用共享子图」则本稿 §4 不适用 | 见 §1.2 备选 C；识别信号=用户提到「函数图/共享子图/复用图」 |

---

## 6. 实施波次 / Waves

| 波 | 内容 | 触及面 | 交付判据 |
|---|---|---|---|
| 0 | 本稿定稿 + 决策拍板 | `docs/` | 拍板记录回写本文件 |
| 1 | **主仓自绘缝**：`NodeBodySpec` + `api.client` 四件（Painters/Painter/Context/Canvas）+ `NodeRenderer` 接线 + `SpatialIndex` 几何 + 性能开关/耗时桶 + dist 守卫 | `api/`、`api/client/`、`client/editor/`（NodeRenderer、EditorPerfSettings、GraphPerfScene）、`graph/SpatialIndex` | 通用节点外观零变化；无画笔时逐帧零调用；专用服务器可启动；单测绿；API 0.3.0 |
| 2 | **附属示范**：示例仓自绘画笔 + `CallNodes`/`util` 收编 + 两节点迁移 + README | `csc-example-addon` | 实机闭环：signal 节点带实时信号条，heavy 走可恢复工厂 |
| 3 | **真实附属迁移**：电推仓换用同一契约；两仓一致性测试 | `csc-electric-push` | 实机：电推节点行为不变，代码量下降 |
| 4（可选） | 主仓收编：若第二消费者证明样板稳定，将 `CallNodes`/工具类提炼进公开 API | `api/` | 另立批，按新功能升版本 |

---

## 7. 验收与测试 / Acceptance and tests

**自绘缝（主仓）**

1. **几何同步**：对带体部带的自定义节点，渲染宽高 ≡ `SpatialIndex.nwStatic/nhStatic` ≡ 命中
   矩形（纯函数锚，同既有多处几何单源测试口径）。
2. **绘制越界不可见**：测试画笔画满带外，截图/像素断言只落在带内（或 scissor 状态断言）。
3. **异常隔离**：抛异常画笔 → 本帧通用外观、后续帧仍不崩、日志只一次。
4. **缺席语义**：无画笔 / 无提供方 → 与今天逐像素一致（回归截图或几何断言）。
5. **dist 守卫**：common/服务端包对 `api.client` 的引用为零；专用服务器启动冒烟。
6. **开关**：性能页关掉后画笔调用计数为零；开着时计数 = 可见带画笔节点数。
7. **javadoc/doclint**：api 与 api.client 双语 javadoc，`gradle javadoc` 零告警。

**调用节点/工具类（附属仓）**

8. 工具类无头单测（寻址/钳制/换算/检查点）全绿。
9. 同步调用节点的异常输入 fail-closed（不抛、输出安全值）。
10. 可恢复调用节点跨 tick 推进、`/cscperf` 可见耗时、与 FORMULA 池互不挤压（沿波 1 验收②）。
11. 两仓同契约行为一致（同一组输入 → 同一输出）。

---

## 8. 风险与未决 / Risks and open questions

| 风险 | 影响 | 处置 |
|---|---|---|
| 自绘变成「半个 GUI 框架」 | 范围膨胀、跨版本维护 | V1 边界锁死；新原语按真实需求逐条批 |
| 渲染线程被画笔拖慢 | 帧率 | 全局开关 + 耗时桶 + 单节点阈值告警；必要时升级为「按绘制耗时自动降级」 |
| 专用服务器误加载客户端类 | 启动崩溃 | 包纪律 + 引用守卫 + 服务器冒烟（测试 5） |
| 体部带改变存档观感 | 旧图节点变宽/变高 | 实验期接受，CHANGELOG 明示；几何只在 schema 提供时生效 |
| 注册顺序竞态 | 画笔静默不生效 | 首帧 WARN + 文档写明从 client setup 注册 |
| 画笔想展示输入值 | 表达受限 | V4 明示不承诺；后续把输入值补进快照是图域契约变更，另议 |
| 「调用节点」词义分歧 | §4 整体方向错 | V10 识别信号；确认后若为共享子图则本文 §4 撤下另立批 |

**未决问题**：自绘是否需要 `sprite`（纹理）原语？体部带是否需要「折叠时也绘制」的开关？
画笔是否需要只读的「本节点是否被选中/悬停」标志（v1 建议不给，保持纯数据面）？

---

## 9. 交叉引用 / Cross references

- `docs/1.3.0-public-api-exploration.md`：§5 语义承诺、§6.1 分域纪律、D4/D9 决策记录、§9 波次。
- `docs/code-architecture.md`：GraphEditor/NodeRenderer 渲染分层与几何单源。
- `docs/known-open-issues.md`：观测面板/性能面相关条目（画笔耗时桶沿既有观测设施）。
- `docs/adr/0008-client-consumes-eval-snapshot-only.md`：客户端读值唯一入口。
- 附属仓 README：`csc-example-addon`（示例/路线）、`csc-electric-push`（真实接入参照）。
