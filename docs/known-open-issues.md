# 遗留问题登记 / Known Open Issues
> 更新日期 / Updated：2026-12-26
> 版本 / Version：1.3.0（WIP）
> 范围 / Scope：本文件登记**已定性、暂缓修复**的缺陷——每条含症状、机制、触发条件、修复方向与状态。新条目追加在汇总表与正文之后。
> 状态 / Status：共 57 条，含已解决、部分解决、暂缓与接受现状的历史记录。各项以汇总表的状态列为准。
> ⚠️ 引用约定 / Reference convention：引用本册条目一律用**标题**（如「known-open-issues 条目『频道释放依赖快照路径』」），
> **不要用 `#N`** —— GitHub 会把 `#N` 自动链接到仓库的真实 issue（`issue #10/#11/#12/#15/#17` 等才是真链接），
> 本册的 `## 1./## 2.` 只是本地序号。/ Always cite register entries by **title**, never as `#N` —
> GitHub auto-links `#N` to the repository's real issues (`issue #10/#11/#12/#15/#17` are the real
> ones); the `## 1./## 2.` headings here are local numbering only.

---

## 汇总 / Overview

| # | 标题 / Title | 症状一句话 / One-line symptom | 修复建议 / Fix direction | 状态 / Status |
|---|--------------|------------------------------|--------------------------|---------------|
| 1 | temp-id 挂起队列随关屏丢弃 | 加点后立刻输入、一个 RTT 内关界面 → 重开回到默认值 | op 日志回放（另立项） | 待立项 |
| 2 | 频道释放依赖快照路径（含别名死守卫） | 删除/改名的频道释放靠重编译快照兜底，旧图 diff 双守卫恒空转 | 消除别名死守卫 + 收窄释放窗口（撤销/重做语义随做） | ✅ 已实施（2026-11-21：释放统一走不别名键集差集 + 注册即快照 + 撤销恢复原 owner 重注册；`lastEvaluatedGraph` 字段退役；ChannelSnapshotDiffTest 5 锚，1379 绿） |
| 3 | 打字途中面板重建（补全弹窗被吞 · 输入框每击键换血） | 公式脚本框打字时补全候选框闪现即失，每次击键整个输入框被换实例 | 三处一批：指纹剔公式文本 + SET_FORMULA 远端定点刷新 + 草稿策略 | ✅ 已实施（2026-11-21 三处一批：指纹剔公式文本 + SET_FORMULA 定点刷新（草稿策略拍板 = 跳过保草稿）+ 回声抑制；FormulaEchoRefreshTest 4 源码锚先红后绿，1388 绿） |
| 4 | 功放开盖模型越出方块背面 0.75px | `lit=true` 时盖子最外上角到 Z16.75，紧邻方块背面可见穿模 | 铰链前移 1px / 盖子做矮到 8px / 接受现状 | ✅ 已拍板销账（2026-11-21：接受现状，不动模型） |
| 5 | NBS 笔划分组漏掉按下格（一次笔划 = 两条撤销） | 一次涂抹/擦除笔划要撤销两次：拖过格并成一条、按下格独立一条 | beginBatch 提到落点之前 + 一条回归测试 | ✅ 已实施（2026-11-20，开组责任下放 roll/lane 的 mouseDown，首格与拖过格同批；NbsStrokeBatchTest 双视图负例锚，1331 绿） |
| 6 | 像素编辑器配色半收编（static final 捕获 + 硬编码按钮/悬停） | 与 NBS 收编前同款病：panel_bg/panel_border 类加载时捕获、按钮/悬停写死，换主题不跟 | 照 NBS 收编的同款映射一次搬 | ✅ 已实施（2026-10-31，1012 绿；三件套四色映射 insetBg/hover/accent/error + 帧选中/拖拽高亮，画布内容色按口径保持内置，回潮锚 PixelEditorThemeAdoptionTest） |
| 7 | 频道清理残余豁口（ChannelOwner 无图域 + 客户端旗标/镜像清理） | 主图/子图节点 id 撞号时 owner 门失真；syncBusBands/空表 clearBus 靠旗标或镜像语义门控 | ChannelOwner 加图域全链带上 + 两处清理改 owner 门控 | ✅ 已实施（2026-11-21① ChannelOwner 加 ownerNodeId 图域全链带上；② syncBusBands owner 门控经 P1-9 `registerBandsIfNotForeign` 已在位（登记后落地，本批核实保留）；附带 28.2 停机撤向量值；ChannelOwnerGraphDomainTest 5 锚，1384 绿） |
| 8 | 时序/逻辑节点在 SeatInput 档宿主静默空转（op 注入/旧档形态） | Sensor/ControlSeat 的 4 参 evaluate() 对七类时序/状态节点无 case，输出逐拍冻结 | 档位合一或档外显式拒绝（行为变更） | 🔶 待办（2026-10-25 更新：eval 分派化已落地 main，怪癖按决策 §三-4 原样保留并收敛到单一事实源；**2026-10-31 拍板：档位合一**，✅ 已实施（2026-10-31 档位合一批 0e9cc29）） |
| 9 | 节点准入名单仅客户端把守（改包客户端可任意 ADD_NODE） | 服务端 op 链不校验 `BlockNodeAllowances`，改包客户端可把任意类型塞进任意宿主 | 服务端 op 链按准入名单校验，超名单 REJECT（与 K10 服务端化同批） | ✅ 已实施（2026-10-31 准入服务端化批：`graph.NodeAdmission` 准入门 + 装载普查旧档兼容口径，K10 数量上限同批收口；1027 绿） |
| 10 | AST 与 RPN 双前端并行（旧表示退役时间点未定） | 同一份公式有两套可执行表示并存于 FORMULA 求值（`script.ast` 空 → 旧扁平 RPN 循环；非空 → 刀3 解释器），维护面翻倍 | 单批删除旧路径 | 🔶 待办（拓扑 P5 拆分已把两前端物理分离，退役不再受阻；**2026-10-31 拍板：1.3.0 内退役**——无控制流脚本统一升格 AST，旧扁平 RPN 前端随批删除，✅ 已实施（2026-10-31 双前端退役批）） |
| 11 | 反向包边成环（blocks ↔ client.editor / network → blocks） | 包归位把同包互访显形为跨包 import，blocks 与 client.editor 互引成环、network 新增回引 blocks 边，与「blocks 回归世界侧」收口叙事反向 | 依赖倒置解环（Host 查询方法 / markDirty 形参收窄 / 窄接口，E2 `EditAckSink` 手法）或接受现状不立分层规则 | 🔶 待办（2026-10-31 补登记，拓扑批 4 注记⑥ 留痕边清单与根因；**2026-10-31 拍板：解环（依赖倒置）**，✅ 已实施（2026-10-31 解环批）） |
| 12 | 预算兜底未接线（deadline 兑底承诺未兑现） | `deadlineExhausted()` 全仓零调用点，FormulaCompute javadoc 却写着「deadline 仅作兜底（闭式巨脚本的紧急 shed）」——注释替未实现机制背书 | 接线；设置面板新增选项卡 + 两条指令（指令打开设置面板 / 指令直接调整），调整均需 OP，作用域 = 当前世界设置 | ✅ 已实施（2026-10-31，`e8a5ce4` 接线 + `01fcac3` 交互面，1010 绿；shed 语义=保持+升级冻结经追问拍板；审查修正 = 公平计数每 tick 一次 / 编辑清 streak / 控制台可调预算） |
| 13 | validate 双份 parseScript（同一脚本解析两遍） | `FormulaValidator.validate` 内部完整重跑 `parseScript`，校验路径重复解析 | 去重复用解析产物，单独立批（行为批口径） | ✅ 已实施（2026-10-31，1044 绿；validate 增复用预解析产物重载，三调用点接线，每次击键两次解析降为一次） |
| 14 | 显示器/HUD 每帧分配（图像墙 GC 抖动） | 3D 每像素 quad 无缓存、HUD 每不透明像素 `new float[8]`、恒渲染不进视锥剔除——图像墙场景顶点与分配线性叠加（复审 P1-4） | 只修分配（3D 按图代际缓存 mesh + HUD 像素四边形数组复用），**不碰恒渲染语义** | ✅ 已实施（2026-10-31，`d9c745a`，1044 绿；mesh 代际缓存 + 像素版本钩子 + HUD 复用缓冲，恒渲染语义原样） |
| 15 | 1.3.0 公开 API 暴露面（外部模组高精度联动） | 对外联动只有红石兜底 0–15 与动力网邻接两条精路；进程内总线与一批 public static 设施"恰好可达"但无契约 | **两大件**：自定义节点（完全自定义求值 + 可恢复契约与独立预算池 + 名单制准入）+ 宿主套件；节点直连提供者方块，外部频道层砍掉 | ✅ 已实施（波 1 批 A–E 2026-11-01；波 2 宿主套件 2026-11-21，D9/D10 决策记录见探索稿 §8，API 版本独立 0.2.0） |
| 17 | 公开 API 批 D 承接：ITEM 编辑 UI 与 SET_CUSTOM_TEXT 文本帽 | ITEM 控件存储/op/K15 全通但无点击设置 UI；TEXT 写入服务端无显式帽（wire 32KB 全局帽在，但 32 控件×32KB 按节点聚合 + 撤销快照携带不受限） | 批 D：ITEM 编辑 UI 走 REDSTONE 槽位同款交互；TEXT 帽比照批 B blob 32KB 纪律（执行器拒收+节流告警） | ✅ 已实施（2026-11-01 批 D：`d42762a`+`cba36bf`，1108 绿） |
| 18 | TEXT 聚合帽静默无回执 + legacy 多键超帽节点编辑锁死 | 执行器聚合帽拒收无回执（客户端乐观 TEXT 悬至下次代同步才收敛——K15 纵深防御有意形态，但与包层 REJECT 不一致）；旧档节点文本总量已在帽上时任何单键替换都过不了帽（替换记账需先降总）→ TEXT 永久改不动 | 批 E：①「降总也放行」逃生门（新总量 ≤ 旧总量的替换写放行，一行条件）；②回执形态另议（op 层带节点上下文的预检或新回执类型） | 🔶 ① 已实施（`5b97c18` 逃生门）；② 待办（回执形态，发版后按需另批） |
| 16 | ADD_NODE 快照恢复路径不校验内容（K15 钳制可被绕过） | 撤销恢复的 NBT 快照由客户端手工构造且无对账——改包客户端可借合法类型 + 手工快照绕过 op 级钳制 | 恢复路径补同款钳制 + 快照类型与 op.nodeType 一致（2026-10-31 拍板 = 方向①内容卫生 + 深度预扫描） | ✅ 已实施（2026-10-31，1055 绿；三道门 + 常量同源，11 锚 AddNodeSnapshotSanitizeTest；②opLog 对账经勘察否定，见条目实施记录） |
| 19 | 观测面 evaluatorView 交出活求值器 + 探针每 tick 装箱 | `GraphBlockEntity.evaluatorView()` 名为只读视图、实返活 `GraphEvaluator`（public 面含 `evaluate()` 重入与端口注入等改写口，仅 `nodeCostNsView()` 不可变）——宿主套件波后第三方将拿到此接口；探针每节点每 tick 向耗时表 `put` 新 `Long` 装箱（条目 14 同族分配纪律，量级小） | 宿主套件波前：① evaluatorView 收敛为真只读视图类型（只暴露耗时快照与节点标识解析的窄接口，不交出求值器本体）；② 耗时表改原始类型存储（id → long 开放寻址表，随求值器存亡语义不变），消除装箱 | ✅ 已实施（2026-11-21① 收敛 `EvaluatorObservationView` 真只读窄口② 原始类型开放寻址表去装箱；NodePerfProbeTest +3，1374 绿） |
| 20 | 观测面板形态待定（规格「观测面板」现以 `/cscperf` 指令交付） | 探索稿 §9 收尾行写「观测面板（per-node 耗时进 perf/debug 设施）」，批 E 交付的是 OP 指令 `/cscperf`（看向宿主打印 top-20），未做 HUD/面板；耗时数据只在服务端求值器，任何面板形态都要新增服务端→客户端同步包与客户端 UI | 三选一待用户拍板：① 维持指令，§9 措辞收口为「观测面 = /cscperf」；② 设置面板「公式预算」页加本宿主 top-N 列表（编辑器内打开时宿主确定，请求/响应包按需取快照）；③ 编辑器内节点耗时角标（持续同步包 + 渲染 + 开关，回归面最大） | ✅ 已拍板（2026-11-21：独立指令面板形态、后续再合并，实施另批） |
| 21 | 自定义节点引脚类型化（公开 API 开放设计点） | CustomNodeType 引脚仍只有 FLOAT 域；schema 加 pinTypes 的形态未定（API 未冻结，锁早了返工） | 附属开发阶段 API 定型后：schema 引脚声明携带 PinType（缺省 FLOAT），Eval 按声明读写载荷旁路 | 🔶 开放（API 未冻结，附属开发阶段一起定） |
| 22 | ENCAP 子图边界引脚类型化（音频/向量过封装边界） | ENCAP 输入/输出引脚恒 FLOAT，音频与向量载荷过不了封装边界；声明模型与子图载荷穿越都未设计 | ENCAP_INPUT/OUTPUT 子节点加声明类型（同 PRIVATE 单元素口径），EncapEval 按类型穿越载荷；先与条目 21 对齐 | 🔶 另批 |
| 23 | FORMULA 内建向量运算（向量进公式脚本） | 公式语言的 vec3 是标量展开语义，无真正 VEC3 载荷引脚，与向量节点域互操作要靠 JOIN/SPLIT 绕 | FORMULA 输出标签支持 VEC3 声明（如 `@output v:vec3`）；先与条目 21/22 对齐类型声明口径 | 🔶 另批 |
| 24 | 迁移回填不校验连线两端声明类型（混接旧档残留类型非法连线） | V8→V9 迁移按拓扑冻结回填 `bandTypes`（按引脚粒度、任一音频对端→AUDIO）后带段化重写 pinId，但不校验回填后连线两端类型是否严格相等——≤v1.2.6.x 旧档同一频段同时喂音频与浮点消费端时，回填 AUDIO 后留下 `audio:频段`→`float:引脚` 的类型非法连线静默存活 | 迁移尾部（回填+带段化后）对每条连线跑一次端点声明类型严格相等校验，不等按剪线纪律剪除；PinTypeMigrationTest 加混接旧档锚 | ✅ 已实施（2026-11-20，带段化后补端点声明类型严格相等校验，不等按「解析不到即剪」剪除；PinTypeMigrationTest 加混接旧档锚，1328 绿） |
| 25 | 频段手动声明不跨存档（芯片声明=会话内激活器） | 手动声明不接线可放行下游连接，但存档重载后槽位一律回灰、下游线按类型合法性剪除 | 声明来源标记（NBT 旁路一列 + 随声明表同步）——后随类型片只读化拍板整体退役 | ✅ 已拍板（2026-11-08：类型片改只读指示器、手动声明退役，来源标记不再需要） |
| 26 | 协作在场层渲染层级（远端光标/拖线预览盖住 chrome） | 远端光标标签与拖线预览画在渲染尾段，多人协作时压住工具条/顶栏/弹窗与加节点菜单 | `renderPresenceOverlay(g)` 从渲染尾段移到画布层（`renderNodes` 之后、chrome 之前） | ✅ 已实施（2026-11-20，调用移到 `renderNodes` 之后、`renderButtons`/顶栏之前，`sendPresenceIfNeeded` 心跳留尾段；PresenceOverlayLayerTest 源码锚，1332 绿） |
| 27 | C→S 限流批暂缓面（接入守护测试 / 突发丢弃致歧 / 预算未接 Config / 事件未进观测口径） | 限流本体已落地（16 条 C→S 全接、1176 绿），四项随批暂缓，详见条目 | 27.1 源码解析守护测试；27.2 客户端补偿（挂步骤 5 控制台批）；27.3 配置面（对齐「可禁兜底」纪律）；27.4 限流事件计入口径（挂步骤 4 / issue #26） | 🔶 暂缓（2026-11-14 限流批登记） |
| 28 | 维度前缀批暂缓面（AudioBands 同构串值未修 + 停机不清频段向量值） | SignalBus 键空间已按维度隔离（1176 绿），但音频频段五表仍进程级共享、停机也不清频段向量值，详见条目 | 28.1 AudioBands 隔离需独立拍板（其 javadoc 声明跨维度共享是设计性质）；28.2 并入条目 7『频道清理残余豁口』家族或步骤 4 批顺手收口 | 🔶 半收口（28.2 已随条目 7 收口批实施 2026-11-21：停机 owner 门控撤 BUS 频段向量值；28.1 需独立拍板） |
| 29 | 控制台等待提示、滚轮回看、粘贴与 help 本地化 | 缺少超时提示，help 仍为静态双语文本 | 等待 5 秒后提示重试，保留迟到的回复 | 🔶 部分解决（1.3.0 WIP，2026-12-25）。超时提示、滚轮回看和粘贴已完成，help 本地化待定 |
| 30 | 口径 A 采集批暂缓面（闭包面每 Post 现算 / VEC3 未记账 / 全通道布尔门） | 采集本体已落地（1257 绿），三处观测期成本/覆盖项随批暂缓，详见条目 | 30.1 有种子的 Post 每趟现算普查，观测期成本实测后再议缓存；30.2 VEC3 记账按步骤 6 实机需求一行面扩大；30.3 per-channel 过滤按实机日志/内存量加一处面 | 🔶 暂缓（2026-11-14 采集批登记，步骤 6 实机后定夺） |
| 31 | 接线批暂缓面（hosts 求值序号列未实现 / bus 双载体与停机视角 / 音频向量载体不入值列） | 接线批已落地（1281 绿），四处诚实边界随批暂缓，详见条目 | 31.1 求值序需新采集面（tickBody 登记序）；31.2 双载体显示 richer 状态方，同名义 PRIVATE 不可见；31.3 停机宿主持有的频道占用不在 bus 列表；31.4 音频/向量观测要扩 epoch 模型（=条目 30.2 同源） | 🔶 暂缓（2026-11-14 接线批登记，步骤 6 实机后定夺） |
| 32 | 跨 BE 环切边批（§5.3 预案，ring 首跑已报 3 个真实自环） | 步骤 6 实机 `ring` 在遗留世界实测命中 3 个单节点自环（208,81,202 读 CH1344444 / 208,81,207 读 123 / 214,81,207 读 2）——§3.5「无论 ② 如何必须切边」条款命中 | 按 §5.3 切边预案独立排期：SCC 环上剪边/改读快照/环形停更消解；ring 输出即输入数据（`docs/cross-be-step6-verdict.md` §二） | ✅ 已实施（2026-11-15，全局拓扑重排+切边批 `3f4c99ec`+`f137222f`+`7b95b1b8`，1305 绿；§5.2 (A) 求值移 Post 宿主级拓扑序=翻转窗口全局关闭 + **切边纯自动**（自环边优先/全序最小兜底——声明面随拍板拆除，§5.3 注记）；实机验收全过，暂缓面见条目 33） |
| 33 | 全局拓扑/切边批暂缓面（S5 专项锚未加 / 双环实机未排期 / perf 留守） | 拓扑+切边本体已落地（1305 绿，切边收敛为纯自动后 33.3 失去对象关闭），三处随批暂缓，详见条目 | 33.1 挂起中切边读专项锚（同路由分支低风险）；33.2 双环 SCC 实机装置未排期（残余环 HostId 兜底有锚）；33.4 `perf` 命令接线（§4.3 既定未接） | 🔶 暂缓（2026-11-15 拓扑批登记；33.3 已关闭） |
| 34 | 畸形 RPN 过解析与括号诊断重复 | 括号不匹配曾导致每 tick 求值异常，解析预检落地后同一处错误会显示两次 | 解析时拒绝畸形括号，校验时每处只提示一次 | ✅ 已解决（2026-11-20 实施解析预检，1.3.0 WIP，2026-12-25 完成诊断去重） |
| 35 | native 公式后端无强制禁用开关 | 原生库可用时难以单独验证 Java 解释器 | 启动 JVM 时用 `-Dcsc.disableFormulaNative` 跳过原生库加载 | ✅ 已解决（1.3.0 WIP，2026-12-25） |
| 36 | PERF-8 提交收敛：试验-实证-回滚 → **批语义取证改判（PERF-8′ 死 flush 清除）** | 1.21.1 运行时反编译实证（§方案 3.8）：Screen 渲染逐图元自动 flush、绘制序=提交序，「fill 全落再 text 全落」两段式不存在——三处 per-node flush 是空 flush（−2.87ms÷2048≈1.4µs/次），q04 z 序破绽来自试验的「文本层后置」发射序改动，flush 时序无罪；文本后置纯负收益永久弃案 | PERF-8′＝删除三处死 flush + 注释归真（零 z 序风险，收益同试验实测）；不做任何批门控重设计 | ✅ 取证改判 + PERF-8′ 已实施（2026-11-21，`f4279271`，1399 绿；实机视觉回归 2026-11-21 已通过） |
| 37 | 编辑器多次 resize 后的会话级渲染劣化 | 同会话多次窗口 resize 后 1024@0.25 场景 canvas 从约 19.8ms 劣化到约 54.8ms（3× 稳态），干净重启即恢复——会话态累积，非代码回归 | 按 resize → Screen.init → GraphJoinPacket 重发的会话状态累积独立取证；与渲染性能线解耦 | 🔶 暂缓（2026-11-14 渲染性能线登记，原 34.2，独立取证） |
| 38 | CustomNodeEvalTest 梯子测试的墙钟耦合波动（满载翻车一次） | ① 渐进台面 prev=100/budget=5ms 开着破约快车道，「不熔断」靠 spin 200µs<5ms 墙钟假设，满载撑过即提前熔断（expected 21 got 11）；② AudioMixerShapingPerfTest 计时预算断言同族翻车；③ FormulaDedupRideTest 持续注入模拟负载，400 tick 内未收敛 | ① 台面改 prev=1/budget=0.05ms 关闭快车道 + 墙钟膨胀负例锚（保守方案，不动生产）；② 评估后不动（已自校准，放宽削弱牙口）；③ 只在首轮模拟重负载，随后按实际挂起数分配份额 | 🔶 ① 已实施（2026-11-20，1333 绿）；② 暂缓（2026-11-14 登记，负载敏感波动族非产品缺陷）；③ ✅ 已解决（1.3.0 WIP，2026-12-25） |
| 39 | Tok 字节码 16B 布局未收窄（常量池化实测未达门，判定关闭） | Tok 枚举实测 16B，常量池化形态实测未达 +3% 判定门、整体回退，代码零落地 | 同窗抖动分布为唯一可靠判定口径（§五.3）；16B 为当前与可预见形态 | 判定关闭（2026-11-21，csc-rust-perf 线实测；39 号此前漏挂汇总行，本次补记） |
| 40 | 空公式 NBT 往返丢键（全量同步/存档重载把空公式重置回默认 A+B） | save 把空串/0 值当「默认值」跳键（formula、din）——任何 NBT 往返后空公式弹回 "A+B"、face 弹回 2 | FORMULA 节点恒写 formula 键与 din（含空串与 0） | ✅ 已实施（2026-11-21，`dd2b9deb`；FormulaEmptyRoundTripTest 3 锚，1392 绿） |
| 41 | 全量同步图实例替换后 stale EditState 绑定（改名回车提交回弹 + 双端输入框不一致） | 同 id 签名恒等 → 旧 EditState 被保留，输入框/响应器/busNode 挂在旧图老节点对象上——编辑落死对象、提交撞 issue #10 守卫回弹；**批 7 补层：#10 dirty 门不追踪权威名挪动，过期草稿跨端提交乒乓**；**批 8 补层：选中表/拖动起点表（身份键）同被替换孤儿化——副本拖不动/点选即丢** | busNode 提交判定按 id 重取活节点（`liveBusNode` 五路 + commitBusBox）；整图替换保持静默；**busBox 草稿基线门（`draftBaseMoved`）**；**替换后选中/拖动态按 id 续命 + 节点拖拽并入替换守卫（`ca869329`）** | ✅ 已实施（2026-11-21 三层 + 2026-12-05 `ca869329` 选中/拖动面；GraphReplacementQuietTest 3 锚；多层实机验证） |
| 42 | 组合线宿主样板收编（宿主套件批 E 退场留档；合并时自 40 改号） | 三宿主（KineticGauge/CncGearbox/ProgrammableTransmission）各手写约 40 行合约转发样板；套件适配器（`HostGraphAdapter`）已把形态通用化，收编属纯去重但要动现役动力宿主的宿主形态 | 随债务清理线择机另批收编（回归面覆盖 K23 tick 编排、Create `sendData` 互作与读数推送链） | 🔶 暂缓（2026-11-21 波 2 批 E 拍板退场留档） |
| 43 | GraphSidebar 深双向耦合治理（功能面拆分线收账登记） | GraphSidebar 对 GraphEditor 深双向读写（写 gridSnapEnabled、直呼 unfocusNameEdit/renderPinnedNodeMenu/tryAddMenuClick 等），是功能面拆分线之外最后一个深耦合卫星；九个功能面已各有独立落点，但侧栏新板块仍会经旧耦合面把双向状态长回 GraphEditor | 择机按落点守则同款治理：侧栏板块对宿主收窄为能力查询/门面方法的单向依赖，面板状态收进栏自身 | 🔶 暂缓（2026-11-28 功能面拆分线收账登记） |
| 44 | 连线直改绕过 invalidateTopo（topoVersion 键缓存盲区） | `NodeGraph.connections` 是公开可变表，8 处 `connections.removeIf` + 1 处 ACK 临时 id 重映射直改不走 `invalidateTopo()`——`transferWiredPins` 与批量段邻域索引同按 topoVersion 失效，直改后继续端陈旧数据 | 连线增删全部收进 NodeGraph 变更口（封装表或补 bump），使 topoVersion 成为唯一失效信号 | ✅ 已实施（2026-12-05 `bddb1497` 最小形态=直改族补版本信号；封装形态=条目 45 拆分项 2–4 全落 `2b4cf3e3`/`cbdb7d7f`/`e7daf9ab`） |
| 45 | 治本批实机破坏多选拖动与读方徽标（已撤下远程） | 连线表封装 + 改号换对象 + 信号统一（`e5a9b76c`）引入两症状：多选拖动失效、读方类型徽标不随发布方刷新；二分=治本批之前（`330e1b46`）两症状皆无 | 逐项拆分重做（先最小形态：in-place 改端点+显式补信号），复制冲刷补 SET_PIN_TYPE 的独立修复单独带上 | ✅ 已重做收口（2026-12-05 拆分项 1–4 全落并逐项实机过闸 `bddb1497`/`2b4cf3e3`/`cbdb7d7f`/`e7daf9ab`，1634 绿；两症状不复现 + 回归清单全过）；遗留=原批根因未定罪（①②同形态排除、③机制已取证并以「代际逐点等价」规避）、停住栈已删（2026-12-05 用户显式指令，`3690da33` 分支删除、worktree 先前已退役） |
| 46 | 复制冲刷不带频道名（复制件服务端无频道） | Ctrl+D 复制的「裸 ADD_NODE_REQUEST + 数据 op 逐项补」没有一项携带 `signalName`、协议面也无 SET_SIGNAL_NAME——副本频道名只活在客户端，服务端为空、下次全量同步再抹回 | 复制改走 ADD_NODE 快照形（零协议面、随件带 signalName/bandTypes 全量）或补 SET_SIGNAL_NAME op | 🔶 待办（2026-12-05 停住栈草稿收编改号） |
| 47 | 私有读方取到上游标签却连不上（展示面与连接门两源分叉） | 展示面 `effective(本地声明, 频道定义)` 已亮上游标签，连接门只看本地声明表——PRIVATE_IN 无定义收敛，新读方灰槽恒被拒 | 落线时「上游点亮」进本地槽：频道定义（`SignalBusPort` 声明读口，与徽标同源）∨ 同图发布方声明；两源皆空保持灰；发布方声明即刻发布定义；同图读方随上游镜像；跨图改型落线全跟随 + 类型包落地镜像 | ✅ 已修（2026-12-05 五笔 `f6d9eb4d`/`aceb6940`/`716794b2`/`3933fa08`/`e433ba3d`，19 锚；实机复验同图与跨图改型面全过） |
| 48 | 信号探针在无值/拓扑变化时显示「---」 | 退出世界再进入后，恒定信号可能一直没有读数 | 区块包发出后补发当前快照，设备重新启动时发送首次求值结果 | ✅ 已解决，单客户端复测通过（1.3.0 WIP，2026-12-25） |
| 49 | 系统主题收编残余面（方块界面 / 显示器编辑器 / 写死色家族） | 种子主题只收编了设置面板、侧栏、像素、NBS 与图编辑器等值替换；方块界面（便携终端 / 音响 / 功放；雷达已随 2026-12-05 block-visual-settings 线改走主题角色）与显示器编辑器的写死框架色（其居中设置弹窗与自绘顶栏已随 2026-12-12 显示器侧栏线退役，新页走主题角色；余下的是显示画布网格与图层行）、`NodeRenderer.CT/CD` 常量、`§e`/`§7` 等格式码文字（侧栏文件名、像素编辑器、书签面板、GraphEditor）、性能监视器数据可视化色、`EditBox`/`ColorPickerWidget`/`MultiLineEditBox` 自带色仍不随种子 | 按「框架色收，内容色不收」逐面收编；格式码文字要语义化不是换色；数据可视化色显式定调为内容色 | 🔶 暂缓（2026-12-05 抛光线登记） |
| 50 | 侧栏与设置套件两份动效助手 | 170ms 三次缓出曲线各实现一次 | 共用 `EditorSettingsMotion` | ✅ 已解决（1.3.0 WIP，2026-12-25） |
| 51 | lang 里 `gui.create_schematic_compute.back` 键重复定义 | 两种语言的 `back` 和 `perfbench.lod_off` 均有重复 | 保留生效译文，逐键检查唯一性 | ✅ 已解决（1.3.0 WIP，2026-12-25） |
| 52 | `javadoc` 任务在 main 基线上原有 5 处错误 | 旧记录涉及内部类的 HTML 与 record 组件注释，当前任务仅检查公开 API | 单独检查并修正三类注释 | ✅ 已解决（1.3.0 WIP，2026-12-25） |
| 53 | 显示器显示布局周边的零散死代码（原有） | 旧标签页与工具栏退役后残留语言键、常量、字段和导入 | 删除无引用项，保留现行双击处理 | ✅ 已解决（1.3.0 WIP，2026-12-25） |
| 54 | 封装子图建点时节点 ID 映射错误并崩溃 | 新节点与父封装同号时，编辑器可能失去当前子图 | 按建点请求所属图处理回执、复制与撤销 | ✅ 已解决，单客户端复测通过（1.3.0 WIP，2026-12-25） |
| 55 | 子图里的封装输入和输出刚添加就消失 | 服务端套用主图名单，拒绝创建子图接口 | 核实父封装，按目标图判断接口能否添加 | ✅ 已解决，单客户端复测通过（1.3.0 WIP，2026-12-25） |
| 56 | 普通图 GUI 多人协作时远端动作刷新不连贯 | 本地帧率较高时，其他玩家的连续动作仍有跳动感 | 分开控制网络同步和本地绘制，按实际经过时间逐帧插值 | ✅ 已解决，双客户端复测通过（1.3.0 WIP，2026-12-26） |
| 57 | 普通图 GUI 多人协作的远端十字光标更换 | 其他玩家的指针仍显示为彩色十字 | 改用 AR 面板同款无尾圆角三角形，保留玩家姓名和颜色标识 | ✅ 已解决，双客户端复测通过（1.3.0 WIP，2026-12-26） |

---

## 1. temp-id 挂起队列随关屏丢弃（编辑窗口极端形态）

范围 / Scope：`GraphEditor`（统一 op 出口与挂起队列）、`GraphOpHistory`（ACK 重映射）、`GraphEditAckPacket`（ACK 投递约定）

### 症状 / Symptom

新建节点后**立刻**输入参数/连线，并在一个网络往返（RTT）内关闭图编辑器——下次打开编辑器全量同步后，该节点的参数回到默认值，窗口内输入的编辑全部丢失。

### 机制 / Mechanism

背景是 temp-id 窗口守卫：加点 op（`ADD_NODE_REQUEST`）携带客户端本地临时 id，服务端按自己的计数器分配真实 id；两者漂移时，ACK 回来之前发出的编辑 op 引用临时 id，服务端 `findNode` 落空会被静默丢弃。守卫的做法是把引用未 ACK 临时 id 的 op 在统一出口（`GraphEditor.sendOp`）**挂起**，ACK 到达（`remapNodeId`）后改写 id 补发。

遗留的极端窗口在 ACK 的投递约定上：ACK 处理器只对**仍打开**的编辑器做重映射与补发（界面已关则有意丢弃该 ACK，约定下次打开走全量同步）。若编辑器在 ACK 回来之前关闭：

- 挂起队列随编辑器实例一起清空（关屏即丢弃未冲刷的挂起 op）；
- 迟到的 ACK 没有接收者，重映射与补发窗口彻底关闭；
- 但 `ADD_NODE_REQUEST` 本身早已到达服务端——节点创建成功，只是它在窗口内的参数/连线 op 永远没有补发机会。

### 触发条件 / Trigger

「加点 → 立刻输入 → 一个 RTT 内关界面」。高延迟服务器、或玩家快速开关界面时概率上升；正常输入速度（编辑动作间隔超过一个 RTT）不受影响。

### 影响面 / Impact

仅极端时序窗口。损失范围 = 该节点在窗口内的全部编辑内容（重开后呈默认值）；节点本体与图结构不丢。

### 修复方向 / Fix direction

彻底解法是 **op 日志回放**，把补发窗口从编辑器实例的生命周期解耦：

- 挂起队列下移到 BE/会话级（或服务端 `EditSessionRegistry` 既有 opLog 按其重连回放设计消费），迟到 ACK 仍能触发补发；或
- 客户端关屏时把未 ACK 的挂起 op 持久化，重开时**先补发、再全量同步**——顺序不能反，否则全量同步会把补发值再次冲掉。

两条路线都要处理与多人并发、撤销/重做语义的交互，建议另立项。

### 状态 / Status

**待立项。** 当前守卫已覆盖绝大多数窗口（仅「关屏时序」例外）。回归锚点：`EditPanelUploadRoundTripTest` 的「新节点 ACK 未回时输入的参数必须在 ID 重映射后仍到达服务端」（该用例覆盖的是窗口内的正常路径，即 ACK 在编辑器仍打开时到达）。

---

## 2. 频道释放依赖快照路径（含别名死守卫）

范围 / Scope：`GraphHost`（重编译期频道生命周期）、`BusChannelHelper`（`reRegisterChannels` / `syncDeletedBusNames` / 注册内核）、`SignalBus`（`CHANNELS` 引用计数）

> 🔶 机制已于 2026-10-10 按代码核实修正（本条初版的「幽灵占名持续到服务端重启」不成立，见下）；
> 改名一侧已由 `BusChannelHelper.applyBusOutRename` 当场迁移（见 CHANGELOG「BUS_OUT 改名/首次命名丢频道」）。

### 症状 / Symptom

删除（或改名）BUS_OUT 后的短窗口内，同名查询/重建会看到旧状态：同名新建的 BUS_OUT 可能被误标「频道已占用」（`busConflict`）而静默。窗口远小于初版登记的「直到服务端重启」——但窗口的存在与守卫的脆弱性仍值得登记。

### 机制 / Mechanism（修正版 / corrected）

频道生命周期维护实际有四个挂点：宿主首 tick 注册（`registerChannels`）；**每次 graphChanged 重编译**（`recompileEvaluatorFull`/`Light`）按 `name@id` 快照差集释放已删除/已改名的发布者（`unregisterRemovedBusOutNodes`）并做差集重注册（`reRegisterChannels`）；宿主卸载时注销；以及 op 应用时的改名迁移（`applyBusOutRename`，2026-10-10 起）。因此：

- **删除会在下一次重编译（约一 tick）释放**，改名亦然（快照键含名字，旧键消失即按 owner 注销）——初版「幽灵占用持续到服务端重启」的描述**不成立**；
- 真正的残留问题是**别名死守卫**：`reRegisterChannels` 的「旧图 diff」（仅注销被移除节点）与 `syncDeletedBusNames`（删除名的客户端清表推送）拿的 `oldGraph = lastEvaluatedGraph` 与当前 `graph` 是**同一个对象**（图被原地修改），diff 两边恒相等、两守卫在编辑会话中**从不生效**（CLAUDE.md「死守卫」警示的形态）——移除/改名清理实际完全押在 `lastBusOutKeys` 快照路径上，一旦该路径缺席（如首 tick 注册后、首个快照落位前删除节点）即泄漏 `CHANNELS` 条目，且**旧名的客户端 BAND_REGISTRY 残留无人清**（`syncDeletedBusNames` 空转的直接后果）；
- 另有一个一 tick 级窗口：op 落地到下一次重编译之间，查表仍见旧状态（改名侧已由迁移当场关闭）。

### 触发条件 / Trigger

删除/改名 BUS_OUT 后立刻（同一 tick 内）同名查询或重建；或在「首 tick 注册后、首个重编译快照前」的窄窗内删除。跨方块同名占用判定本身是预期行为（issue #12/#14），不在此列。

### 影响面 / Impact

一 tick 级的查表/重建不一致；窄窗删除泄漏的 `CHANNELS` 条目会造成同名重建被误标冲突（需重启或等残留 owner 回收）；客户端 `BAND_REGISTRY` 的旧名残留仅影响编辑器着色/定义显示，不影响求值。

### 修复方向 / Fix direction

让移除/改名清理不依赖单一路径：给 `reRegisterChannels` / `syncDeletedBusNames` 传入**真正的旧图快照**（或改用不别名的键集差集，与 `lastBusOutKeys` 同源），消除死守卫；删除路径顺带补撤销语义（撤销删除恢复节点时频道条目随恢复注册，与 `applyBusOutRename` 同一 owner 纪律与幂等内核）。

### 状态 / Status

🔶 待办。已落地部分：改名迁移（`applyBusOutRename`，服务端/客户端幂等双跑）与 REJECT 化的 op 静默丢弃修复；回归参照 `BusOutRenameChannelTest`。

**✅ 2026-11-21 实施完毕 / Implemented（死守卫根除批）**：释放统一改吃**不别名键集差集**——`GraphHost.unregisterRemovedBusOutNodes` 成为**唯一释放点**，键集 = `lastBusOutKeys`（上次重编译的发布者键快照，独立拷贝、与图对象无别名、diff 恒真）；`reRegisterChannels` 改吃快照键集（新/存量区分也按快照，旧 Step-1 图级 diff 释放随 `lastEvaluatedGraph` 字段退役并入释放点）；`syncDeletedBusNames` 改吃推导的已删名集（`deletedBusNames`：同名仍被另一节点续发时不推送清空，私有键不入列）；`registerBusChannels` **注册即快照**，封掉「首 tick 注册 → 首个重编译快照」的无快照窄窗（窗内删除会因空快照被跳过而泄漏 CHANNELS 条目、旧名客户端残留无人清）；键格式单一事实源迁入 `BusChannelHelper.publisherKey`。**撤销语义随批落地**：删除的撤销恢复经同一条诚实路径以原 owner 重新注册——快删快撤同周期（快照仍含键）走 existing → updateChannel 落空 → registerChannel 兜底；隔轮撤销（快照已无键）走新节点注册；撞上新占主按先注册者胜标冲突、不抢频道。别名根因 `lastEvaluatedGraph` 字段整体退役（源码锚禁复活）。锚 = `ChannelSnapshotDiffTest` 5（不别名差集含改名/已删名推导含空名/撤销恢复重注册含撞占主/主图域同判/GraphHost 接线源码锚）；既有频道族回归（BusOutRenameChannelTest/BusOutConflictRenameRegressionTest 改吃新签名同参仿真）全绿，1379 绿。初版登记的「同名重建被误标占用」症状保留为窄窗形态。

> 🔧 2026-10-11 补注（评审轮）：「确证离开 → 退役定义」规则已统一到 `SignalBus.releaseChannel`
> 一处，覆盖改名 / 删除 / 显式清空三条产生路径（本批补上了删除路径与空上传的 owner 门控，
> 「改名 retire / 删除 unregister」的不对称已消除）；瞬时缺席（宿主卸载 / 区块 unloaded）保持
> 「未定义」语义不动。残留两条：① 已定义为空的 `BAND_REGISTRY` 条目**无终局清理**，退役后
> 名字若永不再用会滞留到停机；② 频段上传路径不 `setChanged`（对比收敛路径显式落盘）——
> 既有现状、非回归。/ Uniform rule "provable departure -> retire the definition" now lives in
> `SignalBus.releaseChannel` across rename / delete / explicit-empty (this batch closed the
> delete-path and empty-upload gaps; the rename-retire/delete-unregister asymmetry is gone);
> transient absence keeps its "undefined" semantics. Two residuals: retired BAND_REGISTRY
> entries have no final cleanup (they linger until shutdown if the name is never reused), and
> the band-upload path does not call setChanged (the convergence path persists explicitly) —
> pre-existing, not a regression.

---

## 3. 打字途中面板重建（补全弹窗被吞 · 输入框每击键换血）

范围 / Scope：`GraphEditor.editStateSignature`（结构指纹）、`GraphEditor.restoreOrRebuildEditStates`（恢复/重建门）、`GraphRemoteApplier`（远端 op 的编辑面板刷新）、`NodeEditStateFactory.create`（控件重建）

### 症状 / Symptom

在公式脚本框打字时，自动补全候选框（`FormulaSuggestPopup`）刚弹出就被吞掉；每次击键整个输入框实例被换掉（视觉行缓存、弹窗状态随之清零）。幽灵选区（删除/输入时部分内容被全选）本体已于 2026-10-11 修复（CHANGELOG 条目「公式编辑区删除/输入时部分内容被全选」），**本条登记的是重建节奏本身的残留**。

### 机制 / Mechanism

打字 → 响应器改 `node.formula` 并发 SET_FORMULA → 图代际变化/远端回声，**两条通道**都重建面板：

1. **指纹通道**：`editStateSignature` 把 `formula.hashCode()` 编进「结构指纹」，公式文本每键变化都被判为结构变化 → `restoreOrRebuildEditStates` 换掉输入框实例。指纹契约的既有例外是「参数**数值**不进指纹」（排除理由正是「值一变就重建会刷掉草稿」）——公式文本是脚本框的「值」，却进了指纹，与该例外自相矛盾。
2. **远端回声通道**：`GraphRemoteApplier` 对 SET_FORMULA（一切非 SET_PARAM op）走「整个 EditState 重建」——本地 op 的服务器回声每击键重建一次。SET_PARAM 有定点刷新（草稿字符串 setValue + 聚焦守卫），SET_FORMULA 没有。

补全弹窗挂在 MLE 实例上，实例被换掉 → 弹窗即失。

### 触发条件 / Trigger

展开 FORMULA 节点并打字（每击键一次）。键入 `@output` 等改变引脚数的内容会经 `inputs()/outputs()` 触发重建——那是真实结构变化，属正常路径。

### 影响面 / Impact

纯 UX 磨损：补全弹窗在打字中基本不可用；每击键重解析公式 + 校验 + 重建控件与视觉行缓存。不再有数据破坏（幽灵选区与双发 SET_FORMULA 已修，锚点成对恢复/选区契约有回归锚点 `MultiLineEditBoxSelectionTest`、`EditStateRebuildSelectionTest` 锁定）。

### 修复方向 / Fix direction

三处一批，**缺一无效**：

- **指纹剔除 `formula.hashCode()`**：文本的结构效应已由 `inputs()/outputs()/bandCount` 覆盖；同步排查依赖指纹刷新的派生显示（错误边框已由响应器实时 `setHasError`，不依赖重建）。
- **`GraphRemoteApplier` 的 SET_FORMULA 改定点刷新**：参照 SET_PARAM 分支（草稿字符串 `setValue` + 聚焦守卫），不再整框重建。
- **草稿策略取舍（动手前先拍板）**：对端 SET_FORMULA 到达时本端正聚焦输入——跳过保草稿（与 SET_PARAM/busBox 同口径）还是强制收敛。

⚠️ 只删指纹那一行是错的做法：远端回声通道照旧每键重建，症状原样复现，且会引入「对端编辑在开着的面板里不显示」的多人新回归。

### 状态 / Status

**🔶 待办。** 幽灵选区本体已修（2026-10-11，v1.2.6 WIP）；本条按「三处一批」另批立项，落地后改 ✅ 并注明版本。

**✅ 2026-11-21 实施完毕 / Implemented（三处一批，缺一无效）**：① 指纹剔除 `formula.hashCode`——公式文本是脚本框的「值」，与「参数数值不进指纹」同款例外入契约注记；结构效应由 `inputs()/outputs()/bandCount` 覆盖（改引脚数仍触发重建），派生显示核实不依赖重建（错误边框走响应器实时 `setHasError`）。② `GraphRemoteApplier` 的 SET_FORMULA 改**定点刷新**——独立分支（先于整框重建 else-if）：非聚焦且文本变化时 `setValue` 收敛远端文本 + 一次 `validate` 刷徽章；本地自己的回声与框内文本一致、`setValue` 跳过（每击键零额外解析，§13 去重不回潮）；整框重建分支对 SET_FORMULA 不再可达。③ 草稿策略拍板（2026-11-21）= **跳过保草稿**（与 SET_PARAM/busBox 同口径）——本端聚焦时不覆盖；定点 `setValue` 抑制 MLE 响应器回声（`suppressEditBoxResponder` 守卫上到公式响应器顶部，面板重建的 setValue 在挂响应器之前、天然不经过守卫），否则远端回声会经响应器回环重发 op。GUI 绘制/焦点语义无法 headless 观测，源码锚 `FormulaEchoRefreshTest` 4 条先红后绿验证非恒真；全量 1388 绿。

---

## 4. 功放开盖模型越出方块背面 0.75px

范围 / Scope：`models/block/amplifier_computer_on.json`（`PM` 件 +22.5° 旋转）、手稿 `assets-src/amplifier_computer/gf.json`、`AmplifierComputerBlock`（形状口径，已于 2026-10-11 落地）

### 症状 / Symptom

功放电脑进入运行态（`lit=true`，开盖）后，盖子最外侧的上角到达 **Z=16.75**，比方块背面（Z=16）高出 0.75px（≈1/21 格）。紧贴方块背面放置方块时可见穿模；两台功放背靠背摆放时互相插入。

### 机制 / Mechanism

`PM` 件 `[1,4,12]–[15,14,13]` 绕铰链（Y4/Z12）转 +22.5° 后，其 AABB = X 1–15 / Y 3.62–13.24 / Z 12–16.75。越界量 = `盖高·sin22.5° + 盖厚·cos22.5° − (16 − 铰链Z)` = `10×0.3827 + 1×0.9239 − 4 = 0.75`。原版元素旋转角白名单只允许 **0 / ±22.5 / ±45**（`BlockElement.Deserializer.getAngle` 抛 `Invalid rotation`），22.5° 已是最小的合法非零角 —— 「把角度调小一点」这条路在静态模型里不存在。

### 触发条件 / Trigger

`lit=true`（图运行）且方块背面（盖倾方向）或紧邻位置存在其他方块。

### 影响面 / Impact

纯视觉穿模。碰撞箱不受影响 —— 碰撞只取底座（Y0–4、X/Z 满幅，与朝向和开合都无关）；轮廓/瞄准靶为整机包络，不参与物理。

### 修复方向 / Fix direction

三选一，属**建模决定**：

- **铰链前移 1px**：键盘面 Z2–12 → Z1–11、铰链 Z12 → 11（机箱与蓝件不动），开盖最大 Z = 15.75 ✓；
- **盖子做矮到 8px**（Y4–12）：最大 Z = 15.98 ✓，代价是屏面从 14×10 缩到 14×8；
- **接受现状**：0.75px 在 1/16 网格下肉眼几乎不可见，只在紧邻方块时穿模。

### 状态 / Status

**✅ 已拍板销账（2026-11-21：接受现状）。** 0.75px 在 1/16 网格下肉眼几乎不可见、仅紧邻方块背面时穿模，不动模型，本条以拍板销账收口。相关的碰撞箱口径已落地：`AmplifierComputerBlock` 碰撞 = `Block.box(0,0,0,16,4,16)`、轮廓 = 整机包络 `Block.box(0,0,0,16,13.25,16.75)`；`SpeakerBlock` 碰撞与轮廓 = 模型本体 `Block.box(3,0,3,13,14,13)`。

---

## 5. NBS 笔划分组漏掉按下格（一次笔划 = 两条撤销）

范围 / Scope：`NbsEditorScreen`（鼠标按下路由的 `beginBatch` 时序）、`NbsEditorKernel`（笔划分组）

### 症状 / Symptom

卷帘/层列一次拖动涂抹或右键擦除笔划（按下 1 格 + 拖过 N 格）需要**两次撤销**才能清空：拖过的格被并成一条撤销记录，按下那一格是独立一条。内核文档口径「一次笔划的多格落点合并成一条撤销」只兑现了一半。

### 机制 / Mechanism

`mouseClicked` 先调 `roll.mouseDown` / `laneGrid.mouseDown`（其内部已经 `apply` 落下第一格），**之后**才 `kernel.beginBatch()`——首格编辑在批量组开组之前直接入撤销栈，此后拖动的编辑才进组。`mouseReleased` 的 `endBatch` 只收口了拖动部分。

### 触发条件 / Trigger

任何落点笔划（两视图、左右键同病）：撤销次数 = 2 × 笔划数。

### 影响面 / Impact

撤销粒度不齐（连画三笔要按六次撤销），无谱面数据正确性问题；批量组状态本身成对开合，不会泄漏。

### 修复方向 / Fix direction

把 `beginBatch` 提到落点调用之前、未消费即刻 `endBatch`（或把开组责任下放给 `mouseDown`），一处时序调整；配一条回归测试「一次笔划 = 一条撤销」。

### 状态 / Status

✅ 已实施（2026-11-20）。开组责任下放到 `NbsPianoRoll.mouseDown` / `NbsLaneGrid.mouseDown`：命中落点前 `kernel.beginBatch()`，首格与拖过格同批；屏幕层两处事后 `beginBatch` 删除，收口仍由 `mouseReleased` 的 `endBatch`（`isPainting/isErasing` 时）配对。lane 左键单击无拖动笔划，mouseDown 内开合立即收口。批次可重入（与 `toggleCell` 增层时的嵌套开组兼容），空组 `endBatch` 丢弃、单条直入。`NbsStrokeBatchTest` 双视图负例锚（卷帘涂抹 / 层序擦除各「一笔=一撤销」），修复前红、修复后绿；`NbsPianoRollTest` 的直驱用例按新契约补 `endBatch` 收口。全量 1331 绿（headless 离线链路）。

---

## 6. 像素编辑器配色半收编（static final 捕获 + 硬编码按钮/悬停）

范围 / Scope：`PixelEditorScreen` / `PixelEditorToolRail`（client 包）

### 症状 / Symptom

像素编辑器只把 `panel_bg`/`panel_border` 两个色接进了用户颜色配置，且是 `static final` **类加载时捕获**；按钮底/悬停高亮等仍硬编码。换主题/改配色后像素编辑器要么不跟、要么只在游戏重启后才跟。

### 机制 / Mechanism

`private static final int C_BG = NodeRenderer.PBG();` 这类写法把配置色在类初始化时定格；`applyTheme` 的原子数组交换对已捕获的常量无效。其余色值直接写字面量。

### 触发条件 / Trigger

任何运行中的主题/配色切换；或在配色面板保存自定义色后打开像素编辑器。

### 影响面 / Impact

纯视觉一致性：像素编辑器与图/NBS 编辑器在同一主题下观感分叉。无数据/功能影响。

### 修复方向 / Fix direction

照 NBS 编辑器收编同款（2026-10-18 批）：主题相关色改渲染时读 `NodeRenderer` 访问器（复用优先：bg/panel_bg/panel_border/inset_bg/accent/hover/error + CT/CD），内容色（画布像素）保持内置。

### 状态 / Status

**✅ 已实施（2026-10-31，1012 绿 = 1010 + 2 回潮锚，本地待用户游戏内视觉验证后推送）。** static final 捕获半已随 1.3.0 的 EditorTheme 批根除（2026-10-25：三件套——含后来新增的 `PixelEditorFrameStrip`——捕获解冻为 `EditorTheme.get()` 实时取值，`NodeRendererPaletteFacadeTest` 锚死门面委托不回潮）；三硬编码色收编随 2026-10-31 拍板落地：**C_BTN→insetBg**（与设置面板非激活 tab 同源的内凹井色）、**C_HOVER→hover**、**C_SEL→accent**（NBS 收编同款）、**C_DEL→error**（FrameStrip 同名常量一并收），帧条选中帧高亮（原内联 `0xFF3A5A2A`）→accent、拖拽帧高亮（原内联 `0xFF7A4A3A`）→hover（与选中区分）；画布内容色（画布底/格线/透明度滑杆/文本）按条目口径保持内置；回潮由 `PixelEditorThemeAdoptionTest` 源码锚钉死（四旧字面量禁重现 + 三件套仍走 `EditorTheme.get()` 实时取值）。

---

**🎯 2026-10-31 拍板 / Ruling（仅登记，实施待排期）**：复用现有槽位收编——C_BTN/C_HOVER/C_SEL 映射进 EditorTheme 现有槽位（如 panelBg/insetBg、hover、accent 一类搭配），不新增专用槽位（四主题直接带值、配置格式不变）。/ Reuse existing theme slots for C_BTN/C_HOVER/C_SEL; no new dedicated slots.

## 7. 频道清理残余豁口（ChannelOwner 无图域 + 客户端旗标/镜像清理）

范围 / Scope：`ChannelOwner` / `SignalBus`（owner 键空间）、`GraphBusEditor.syncBusBands`（客户端同名对齐 + 定义写入）、`BusBandSyncPacket`（客户端镜像清理）

> 🔶 2026-10-23 随「冲突者改名走人误退役频道」（v1.2.6.1）同批判定：该修复把退役改成候选感知、
> 把删除/BUS_IN 改名收口到 owner 门控 `releaseChannel`，本条登记的是同族的**剩余**豁口，本批不动。

### 症状 / Symptom

同宿主内主图与封装子图各建同名 BUS_OUT 时，频道条目会错挂到「同 id 的另一个图的节点」上；
或在冲突旗标/频段上传/空表同步包的窄窗里，客户端的清理与定义写入互相踩掉存活 owner 的数据。

### 机制 / Mechanism

两块独立的缺口：

1. **`ChannelOwner` 无图域**：owner 键 =（方块坐标, 节点 id），而节点 id 只在单个 `NodeGraph` 内唯一——
   主图与封装子图的 id 计数器各自独立、数值必然撞号（编辑器侧 temp-id 守卫的注释已明示这一点）。
   撞号时：注册被当成「同 owner 重注册」**静默接管**对方的 `internalMap` 引用；改名走人时又按 owner
   **匹配**释放掉对方的条目与定义——owner 门控在撞号面前整体失真。
2. **客户端旗标/镜像清理**：`syncBusBands` 写 `BAND_REGISTRY` 只靠**客户端冲突旗标**门控（旗标随图同步
   有合并延迟，滞后窗口里候选节点的频段会被灌成频道定义）；`BusBandSyncPacket` 收到空表时直接
   `clearBus`（不带 owner 门——过期空包在单机共享静态表上会清掉存活 owner 的定义与值）
   ——✅ 空表一路已修（1.2.6.1 实测二轮：只清无主镜像，存活 owner 的定义与值不碰），`syncBusBands` 一路仍在本条目下。

### 触发条件 / Trigger

同宿主主图 + 子图建同名 BUS_OUT（撞号必现）；或改名/冲突旗标同步与频段上传、空表同步包同帧交错（窄窗）。

### 影响面 / Impact

撞号场景是确定性破坏（频道条目/定义错挂、改名误释放）；旗标/包时序是窄窗级，但同为「频段被一起清理」
症状族。单机（共享静态表）比联机更易显形。

### 修复方向 / Fix direction

`ChannelOwner` 增加图域维度（`ownerNodeId`）并全链带上（注册/释放/快照键同口径）；
`syncBusBands` 的 `registerBands` 改成与 `releaseChannel` 同款的 owner 门控（客户端镜像写入只认 owner）。

### 状态 / Status

**✅ 2026-11-21 实施完毕 / Implemented（① 图域批）**：`ChannelOwner` 增图域 `ownerNodeId`（主图 -1、封装子图 = 承载它的 ENCAP 节点 id——op 既有语义，子图 op 本就携带 `ownerNodeId`；二参兼容构造 = 显式主图域，主图 walk 注册/释放/快照/自愈天然住主图域）。op 改名迁移（服务端 `EditSessionRegistry` 按 `op.ownerNodeId()`）与客户端四写（改名迁移 / 释放旧名 / 频段上传 / 删除释放，按编辑器 `ownerNodeId()`）全链带上；撞号注册改判冲突、不抢 `internalMap`，撞号释放不再误匹配对方条目。② `syncBusBands` 的 owner 门控经 **P1-9 `registerBandsIfNotForeign`** 已在位（本条登记后、本批前落地，类 javadoc 已声明三写收编——本批核实保留，无代码改动）。**残留（不在本批）**：服务端重编译注册/释放 walk 仅覆盖主图——子图发布节点的频道条目只在 op 改名迁移时创建、其服务端删除释放无路径（单人共享静态表由客户端删除释放覆盖；专用服残留到宿主卸载）——随子图频道覆盖面独立拍板另批。锚 = `ChannelOwnerGraphDomainTest` 5（撞号不劫持 internalMap/撞号不误释放/主图域逐位同判/28.2 owner 门撤值/接线源码锚），1384 绿。

**✅ 附带 28.2 收口（同批）**：宿主停机撤 BUS 频段向量值——FLOAT 半边既有 `busInternalMap` 清空，VEC3 半边（`VEC3_VALUES` 下 `channel\0band`）此前残留到频道注销；现 `clearBusVec3Values` 在 owner 门控下（频道条目 owner = 本节点）撤值，冲突者停机不清对端的值；键格式单源 `AudioBands.bandKey`，撤值落在停机路径既有的维度作用域内。

---

## 8. 时序/逻辑节点在 SeatInput 档宿主静默空转（op 注入/旧档形态）

### 症状 / Symptom

Sensor / 控制椅图里若出现 DELAY / LATCH / GATE / T_FLIPFLOP / PULSE_EXTEND / LOOP / FUSE
节点（菜单之外的形态），该节点每 tick 输出冻结（逐拍写回旧值），图"在跑但那几拍是死的"。

### 机制 / Mechanism

求值路径按宿主分档：全状态档（6 参）走 `evalExt`，七类时序/状态节点各有 case；SeatInput 档
（4 参 `evaluate()`，Sensor/ControlSeat 在用）直接进 `eval()`，而这七类在 `eval()` 的分派里
**没有 case**——switch 落空后尾部照常记账（`outputs.put(node.id, o.clone())`），把上一拍/
初始的 `outputValues` 原样写回。GATE 的状态体也在 `evalExt` 档，此路径同样空转。
菜单准入（`BlockNodeAllowances`）对 Sensor/ControlSeat 本就排除 SEQUENTIAL_STATE / LOGIC
类，常规搭建踩不到。

### 触发条件 / Trigger

- 改包客户端经 op 通道 `ADD_NODE` 注入（准入名单仅客户端把守，P2-7 同族进路）；
- 历史/外部存档携带此类节点。

### 影响面 / Impact

无数据破坏；注入/旧档形态下行为**静默错误**（输出冻结而非拒绝或告警）。与音响 writeOutputs
"防御性接线"（op 通道不校验准入、旧档也可能携带 → 写出口径与全宿主一致）的处置口径不一致：
求值侧选择了"静默跳过"。

### 修复方向 / Fix direction

两条路择一，随 eval 档统一 / K23 tick 体收敛拍板：SeatInput 档也接全状态三表（档位合一），
或对档外节点显式拒绝/告警。eval() 分派化后怪癖收敛到单一事实源（`TimingEval.evalState` 七类
/ `FormulaEval` 缺 GATE case 的缺省语义），改动面小。见
[`eval-category-dispatch-decision.md`](eval-category-dispatch-decision.md) §三-4。

### 状态 / Status

**✅ 已修（2026-10-31 档位合一批）。** 2026-10-17 随 eval() 分派化决策文档定性登记；**2026-10-25 eval() 按 NodeCategory 分派化已落地 main**（三批：EvalContext 落位 → Formula/Timing/Motion 抽取 → 其余七处理器 + 分派翻转），本怪癖按决策 §三-4 **原样保留**（搬迁纪律 = 行为零变更，不顺手修）——现在怪癖收敛到单一事实源：`TimingEval.evalState` 承接七类（evalExt 档）、`TimingEval.eval` 只实现 ACCUMULATOR/INTEGRATOR（4 参档缺省 = 静默空转）、`FormulaEval` 无 GATE。修法本身（档位合一 vs 档外显式拒绝）是**行为变更**，待拍板后另批实施。

---

**🎯 2026-10-31 拍板 / Ruling（仅登记，实施待排期）**：档位合一——4 参档与全状态档合一，让七类时序/状态节点在 Sensor/ControlSeat 上真正工作。行为变更，实施须独立批次。/ Unify the 4-arg tier with the full-state tier so the seven timing/state types actually run on Sensor/ControlSeat; behaviour change, own batch.

**✅ 2026-10-31 实施完毕 / Implemented（档位合一批，提交 `0e9cc29`）**：4 参档与全状态档合一——`GraphEvaluator` 的 4 参 `evaluate(..., seat)` 重载收编进全状态路径（随调用弃置三表，无状态循环退役，七类一律经 evalExt 落 `TimingEval.evalState`）；`GraphHost.EvalVariant` 四档并三档（SEAT_STATELESS 常量删除），Sensor/ControlSeat 走 seat + `runtimeState` 三表（七类跨 tick 演进、NBT 随 `runtime` 键持久化，旧档携带此类节点即开始正确工作）；⑬ 触发器差分广播随批补挂（用户拍板随带，编辑区 LATCH/GATE/T_FLIPFLOP 实时状态镜像）。BASIC / EMPTY_TABLE 两档不变。行为锚 `SeatTierUnificationTest` 3 例（LATCH/GATE 4 参即时响应、DELAY 统一调用形态跨 tick 演进）+ 矩阵锚翻转与 SEAT_STATELESS 退役锁，998 绿。/ Implemented: the 4-arg overload now delegates to the full-state path (throwaway tables), EvalVariant collapses to three forms, Sensor/ControlSeat ride seat + runtimeState's three tables with the step-13 diff wired in (user scope call); BASIC/EMPTY_TABLE unchanged, 998 tests green.

## 9. 节点准入名单仅客户端把守（改包客户端可任意 ADD_NODE）

### 症状 / Symptom

改包客户端可绕过节点菜单，把任意 `NodeType` 加进任意宿主的图（如给传感器塞 FORMULA、
给音响塞 REDSTONE_OUT）；菜单准入纪律「方块整类接受或不接受」只对正版客户端生效。

### 机制 / Mechanism

`BlockNodeAllowances` 的准入名单只被客户端 Screen（菜单过滤）引用；服务端 op 链
（ADD_NODE 一类）**零校验**——复审 P2-7 定性为"仅客户端把守点"，与 K10（数量上限仅
客户端）同族。eval() 分派化后越类节点的求值表现依 eval 档而异（部分宿主静默空转，见
条目「时序/逻辑节点在 SeatInput 档宿主静默空转」）。

### 触发条件 / Trigger

任意会话成员用改包客户端发 ADD_NODE op；历史/外部存档携带超名单节点同理可见。

### 影响面 / Impact

无直接数据破坏；越类节点绕过分类边界纪律，在宿主图里产生菜单造不出的形态（求值静默
错误或行为异常），且是 K10 之外的第二个"仅客户端把守点"。

### 修复方向 / Fix direction

服务端 op 链按 `BlockNodeAllowances` 校验节点类型（ADD_NODE 及任何落类型的地方），超名单
按 REJECT 纪律拒绝；与 K10 数量上限的服务端化**同批做**——两个"仅客户端把守点"一次收口。

### 状态 / Status

**✅ 已实施（2026-10-31 准入服务端化批，1027 绿 = 1012 基线 + 15 新锚）。** 2026-10-17 债务对表时发现账面悬空（波次表 / 延期表 / 本册三处皆无），补登记（复审 P2-7）。

**✅ 2026-10-31 实施完毕 / Implemented（准入服务端化批，K10 同批收口）**：服务端 op 链在建点前过准入门 `graph/NodeAdmission`（纯函数 `violation(op, allowance, loadTimeTypes, targetGraph)`，`EditSessionRegistry.applyOp` 在子图解析后、建节点前调用，REJECT 走既有回执）——审 ADD_NODE / ADD_NODE_REQUEST 两个落类型 op，三条判定：① 类型可解码（线上 NodeType 按字符串 id 编码，未知 id 解码为 null 即拒，P2-9 同族口径）；② 类型获准入 = **现行名单 ∪ 装载普查**（旧档兼容口径按拍板取**装载时遗留集**：`GraphHost.loadHostNBT` 图替换点对图树（主图 + 递归封装子图）做一次类型普查，装载时已在场的类型本会话内永远可再进来、不随节点增删变化——撤销恢复（REMOVE_NODE 撤销的 ADD_NODE + 快照）必然放行，合法流零影响）；③ K10 数量上限 = 目标图节点数达 `NodeAdmission.MAX_NODES=1024` 拒（主图与封装子图各自计，与客户端同口径；`GraphEditor.MAX_NODES` 改为权威值别名，两侧永不漂移）。宿主→名单经 `EditSessionTarget` 窄口两问（`nodeAllowance()` 12 宿主各答自己的条目 / `loadTimeNodeTypes()` 转发引擎普查），名单缺席 fail-closed。客户端 REJECT 分发（`GraphRemoteApplier`）补 ADD_NODE 回滚分支——直发加点（撤销恢复 / 子图复制）首次可能被拒（仅 1024 满额边角），本地乐观节点随回执移除，REJECT 契约全路径铺满。回归锚 `NodeAdmissionGateTest`（15 例：门本体行为锚 + applyOp/GraphHost/回滚/委托四个接线源锚）。**节点波（公开 API D5 名单制）在本门上扩展字符串 id 名单**——引擎管事实（普查）、门管政策（算术）的分工即为波 1 预留的缝。

---

**🎯 2026-10-31 拍板 / Ruling（已实施）**：运行时服务端化——注意各版本整理的各个方块的节点筛选有差异，直接静态校验可能会导致有些旧版本的图用不了；服务端化以运行时校验形态做，须带旧档兼容口径（用户原话约束）。实施时遗留集机制经追问拍板 = **装载时遗留集**（装载后算一次「在场类型 − 现行名单」，会话内永久放行；否决了 op 时在场判定——那会在删光后撤销时丢节点）。/ Runtime server-side validation with a load-time legacy census (ruled over op-time live presence, which would lose nodes on undo after deleting the last instance).

## 10. AST 与 RPN 双前端并行（旧表示退役时间点未定）

范围 / Scope：`FormulaParser`（RPN 旧前端本体与模式路由）、`FormulaAstParser`（AST 前端）、
`FormulaEval`（FORMULA case 的双路径分派）、`GraphNode.ensureScriptParsed`（唯一真相源缓存）

### 症状 / Symptom

（非用户可见缺陷，属结构性债。）同一份公式脚本存在两套可执行表示：无控制流/向量语法的脚本
（含旧档单行表达式）编译为扁平 RPN（assignments + outputRpns 的循环求值）；触发 AST 语法的脚本
解析为刀3 语句树（`FormulaInterpreter` 逐语句执行 + carrier 机制）。`FormulaEval` 的 FORMULA case
按 `script.ast != null` 在两套路径间分派，双路径都要随公式语义演进同步维护。

### 机制 / Mechanism

`FormulaParser.parseScript` 的模式检测决定产物形态：AST 触发词（控制流关键字/大括号/swizzle/
向量函数）走 `FormulaAstParser`，其余走逐行 RPN 前端；AST 模式下语句树的表达式叶子本身也是 RPN
（共享同一 Value 栈机求值），因此「旧前端」特指 parseScript 的逐行解析 + compile 直连形态及其
求值循环。拓扑审查 §三 P5（2026-10-25 落地，提交 `c1c742b`）已把两前端物理分家，删除旧路径的
改动面收窄到 FormulaParser 本体与 FormulaEval 的 else 分支，但删除本身是**行为变更**（存量
脚本的求值路径切换），须单独立项拍板，不在清理线自主范围。

### 修复方向 / Fix direction

先拍板退役时间点与迁移口径：是否把无控制流脚本统一升格 AST（或保持 legacy 快路径到某版本）、
旧扁平 RPN 前端保留到哪个版本、`isLegacy` 标记与旧档兼容如何退场；随后单批删除旧路径（物理
分离后删除面已收窄）。

### 状态 / Status

**🔶 待办。** 2026-10-25 拓扑 P5 拆分落地时按暂缓备忘记补登记：拆分解耦了退役决策（先物理
分离、决策后删一期即可），本条目只登记决策欠账，不阻塞任何在途批次。

**✅ 2026-10-31 实施完毕 / Implemented（双前端退役批）**：旧扁平 RPN 前端单批删除——`parseScript` 的模式路由/旧单行表达式模式/逐行赋值输出解析全部退役，统一走 `parseScriptAst`（表达式叶子仍是共享 Value 栈机 RPN，`compile`/`evaluateValue` 等栈机入口留守服务叶子与 DEBUG 信号）；`FormulaEval` 的 RPN 求值循环删除（`ast==null` 仅剩深度守卫降级形态 = 输出恒 0 + ERROR 徽章 + 去重照记）；`Assignment`/`assignments`/`isLegacy`/`extractVariables`（连测试）随批退场，`ScriptParseResult` 收缩。**旧档兼容口径设计**：① 持久化只存 formula 源文本 + 引脚计数（无编译产物入档），旧档加载（含 GraphMigration 世界加载）即经统一前端重编译，零存档迁移；② 值与引脚面等价——AST 前端设计即对齐旧规则（默认输出=顶层末行独立表达式、赋值序执行、输出后算、inputVars=引用−赋名，parseScriptAst 内两处「与旧模式一致」注记），`FormulaUnifiedFrontendTest` 7 锚钉住旧单行/多行赋值/@output/多输出形态的逐值等价与 extractVariables 引脚面口径（sin(PI)/裸 PI/E=引脚、(PI)/(E)=字面量）；③ 连线按 pinId 名绑定（v1.2.4），变量顺序差异不改连线语义；④ 旧版额外引脚（dynamicInputCount>inputVars 的数字名引脚）口径不动；⑤ 校验口径变化（设计内接受）：原旧路径脚本现在会过类型感知校验（编辑器徽章面，运行时仍 lenient）；⑥ 逐语句错误隔离随旧前端退役（设计内接受）：旧前端逐行 catch（坏赋值→该变量=0、坏输出→该输出=0、其余照常）不再有——升格后坏叶子 RPN 逃到 eval 分支 catch → 整节点输出清零 + 编辑器 ERROR 徽章（原 AST 控制流脚本本就此语义）；影响面仅旧档里**本来就坏的**非控制流脚本，行为从「局部 0 其余工作」变「整节点 0 + 徽章」——坏脚本本就该修，徽章面反而更醒目。1001 绿（1000+7 新锚−6 退役旧锚）。/ Implemented: the flat-RPN frontends are deleted in one batch; legacy-save compatibility = source-text persistence with zero save migration, value/pin-face equivalence pinned by FormulaUnifiedFrontendTest, name-bound connections, legacy extra-pin shapes untouched; former legacy-path scripts now get type-aware validation (editor badges only, by design), and per-statement error isolation retires with the old frontend (a broken leaf now zeroes the whole node with an ERROR badge instead of zeroing one statement — affects only already-broken legacy scripts, by design).

**🎯 2026-10-31 拍板 / Ruling（仅登记，实施待排期）**：1.3.0 内退役——无控制流脚本统一升格 AST，旧扁平 RPN 前端单批删除（P5 物理分离后删除面已收窄）。实施含旧档兼容口径设计。/ Retire within 1.3.0: unify all non-control-flow scripts onto the AST frontend and delete the legacy flat-RPN path in one batch.

## 11. 反向包边成环（blocks ↔ client.editor / network → blocks）

范围 / Scope：`client.editor/GraphEditor`（三处 `host instanceof BlueprintScreen`、一处 `be instanceof GraphBlockEntity`）、
`network/EditSessionRegistry`（`markDirty`/`getBlockEntity` 对 `GraphBlockEntity`、一处 `instanceof MonitorBlockEntity`）；
根因与边清单见拓扑评审 §五批 4 注记⑥（2026-10-31 登记）。

### 症状 / Symptom

（非用户可见缺陷，属结构性债。）拓扑批 4 包归位（`e831c94`/`5122149`）把编辑器家族迁入 `client.editor/`、
`EditSessionRegistry` 迁入 `network/` 后，包图上出现反向边：`client.editor → blocks`（GraphEditor 回引
BlueprintScreen/GraphBlockEntity）与既有的 `blocks → client.editor`（宿主屏继承 AbstractGraphScreen、调用编辑器）
互为镜像，blocks ↔ client.editor **成环**；`network → blocks` 亦为新增边。方向与「blocks 回归世界侧」的收口叙事相反，
将来若立「client 不得回引 blocks」类分层规则，此环是第一个违规点。

### 机制 / Mechanism

耦合不是搬包新造的，是搬包**显形**的：搬迁前这些全是 blocks 包内裸名互访（零 import、零包边），搬后成为跨包 import。
四处实义耦合各有语义理由——
① 编辑器按宿主屏具体类型分叉布局（蓝图机顶栏 326px 与按钮命中区异于常规 250px）；
② GraphEditor 经 `GraphBlockEntity` 接口读封装子图 flipflop 状态渲染徽标；
③ `EditSessionRegistry.markDirty` 落盘要 BE——但形参 `GraphBlockEntity` 纯属名义（方法体第一行即上转
`BlockEntity` 调 `setChanged()`）；④ 显示拖拽流 20Hz op 的限流全量同步要认出 `MonitorBlockEntity`。
环两侧各自都有留守的正当理由：宿主屏按「不给每个宿主立子包（纵切片同包内聚优先）」必须留 blocks，
编辑器又必须知道宿主几何与宿主 BE 类型——除非宿主屏一并迁走（撕裂纵切片内聚），否则环在包图层面不可消。

### 修复方向 / Fix direction

依赖倒置（同 E2 `EditAckSink` 的缝-实现分离手法）：① 三处 `instanceof BlueprintScreen` 改为问
`GraphEditor.Host` 接口查询方法（如 `toolbarWidth()`——该缝现成，宿主屏本就实现 Host）；② `markDirty` 形参
收窄为 `BlockEntity`（一行事，类型本就多余）；③ `MonitorBlockEntity` 那处收成「请求全量同步」窄接口。
或接受现状——但「client 不得回引 blocks」类分层规则随之不可立。两条路均为代码/结构变更，
按红线单独立项，不在清理线自主范围。**待拍板**：解环 vs 接受现状（含是否立分层规则）。

### 状态 / Status

**✅ 已修（2026-10-31 解环批）。** 2026-10-31 批 4 收账时按暂缓备忘记补登记：拓扑批 4 注记⑥已留痕边清单与根因，
本条目登记决策欠账，不阻塞任何在途批次。

**🎯 2026-10-31 拍板 / Ruling（仅登记，实施待排期）**：解环（依赖倒置）——按 E2 EditAckSink 手法：GraphEditor.Host 查询方法（缝现成）/ markDirty 形参收窄为 BlockEntity / MonitorBlockEntity 窄接口。解环后「client 不得回引 blocks」类分层规则可立。/ Break the cycle via dependency inversion (the E2 EditAckSink playbook).

**✅ 2026-10-31 实施完毕 / Implemented（解环批）**：四缝全量倒置——① `GraphEditor.Host` 增能力查询（`toolbarWidth` 默认 250/蓝图 326、`supportsEncapImportExport`、`peekSubStateFlipflops`），GraphEditor 三处 `instanceof BlueprintScreen` 与子图徽标的 level 查找全部换查询（子图徽标改宿主屏答自其 BE）；② `AbstractGraphScreen.getBE()` 收窄为 `EditStateView` 窄视图、`GraphRemoteApplier` 的 `instanceof` 同换（pending-ops 记账面）；③ Monitor 四面板（DisplayEditor/SettingsPanel/LayerPanel/Canvas）经 `MonitorBeView` 窄视图（几何/图/求值快照/HUD 模式/运行态）；④ `EditSessionRegistry` 经 `EditSessionTarget` 窄口（图访问/applyCurrentState/requestFullSync/setChanged）+ `markDirty` 形参收窄（直调 `setChanged()`）+ `CoalescedFullSync` 窄口（Monitor 限流全量同步，`instanceof` 具体类型退役）。**范围注记**：条目 scope 只点名 GraphEditor/EditSessionRegistry 七处，但环要真消须 client.editor 全线回引归零——`AbstractGraphScreen`/`GraphRemoteApplier`/Monitor 面板的存量边同批倒置（同手法自然延伸），机制段「环在包图层面不可消」的悲观结论由此推翻。**跨类加载器约束发现**：窄口签名含图域类型（NodeGraph/EvalSnapshot）者（`EditSessionTarget`/`MonitorBeView`）须住 `graph/` 复制域——与 `blocks.GraphBlockEntity` 同处 Sable 子优先复制域；住共享包会让共享接口签名跨加载器域引用被复制类型，触发 JVM loader constraint（SableDeviceNameCrossLoaderTest 首爆，修法=窄口随复制域）。`EditStateView`/`CoalescedFullSync` 签名全为共享类型，住消费方包无碍。client/editor 与 EditSessionRegistry 回引 blocks **全归零**，`PackageEdgeDirectionTest` 方向锁钉住；「client.editor 不得回引 blocks」分层规则已立（锁测试即规则）。1000 绿（998+2 锁）。/ Implemented: all four seams inverted via host capability queries, EditStateView/MonitorBeView/EditSessionTarget/CoalescedFullSync narrow ports and the markDirty param narrowing; the scope extended to the four residual editor files so the cycle genuinely breaks; graph-domain ports stay in the Sable duplication domain (loader-constraint finding, surfaced by SableDeviceNameCrossLoaderTest); zero reverse edges with a direction-lock test; 1000 tests green.

## 12. 预算兜底未接线（deadline 兑底承诺未兑现）

范围 / Scope：`graph/FormulaCompute`（`deadlineExhausted()` 定义处，全仓零调用点）、公式求值预算链路；
源头 cross-be 债务审计 9.2-1「预算兜底未接线」。

### 症状 / Symptom

`deadlineExhausted()` 全仓零调用点——预算 deadline 只设定不消费；但 `FormulaCompute` 的 javadoc 写着
「deadline 仅作兜底（闭式巨脚本的紧急 shed）」，代码注释在替未实现机制背书，「文档承诺 > 实现」从 docs
蔓延到了源码注释。

### 机制 / Mechanism

刀 1/3/5 的公式预算机制里，deadline 在 tick 期初复位、但求值循环边界从不查询——闭式巨脚本（单表达式
巨量展开、无循环边界可 yield）没有紧急 shed 兜底，只有协作式 slice yield 一条路。javadoc 的承诺路径
（超预算紧急 shed）物理上不存在。

### 修复方向 / Fix direction（2026-10-31 拍板，用户原话约束）

**接线**（不走文档降级）。交互面与权限约束：
① 设置面板新增**选项卡**；
② **调用指令**两条——一条指令打开设置面板、一条指令直接调整；
③ 调整**均需 OP**；
④ 作用域 = **当前世界设置**（非全局）。

### 状态 / Status

**✅ 已实施（2026-10-31，`e8a5ce4` 接线 + `01fcac3` 交互面，1010 绿 = 1001 基线 + 9 新锚，本地待
用户游戏内验证后推送）。** 实施记录：采样 = 表达式栈机**调用内局部计数**每 256 ops（共享计数器
形态曾让测试类间静态状态泄漏误伤——BallisticSolverTest/FormulaParserSyntaxTest 首爆——故取局部口径，
微小表达式 ≤256 ops 永不采样）；shed 语义经追问拍板 = **保持 + 升级冻结**（解释器转 fromDeadline
挂起：carrier 保住、输出保持 lastGood、不计 yield；公平规则 = 仅节点自身超份额才计连续超时，20 tick
冻结走 MAX_ITER 同款告警一次；**冻结与冻结时的预算值绑定——预算调大下一 tick 自动解冻重试（装不下
再重新冻结并记录新值；MAX_ITER 冻结按迭代数裁定、不参与解冻）**；聚合压力受害者只保持）；FORMULA 输出阶段撞限保持该输出并作废 done
全量重试；DEBUG 试算/曲线瞬态豁免。交互面四约束全数落地：设置面板「公式预算」选项卡（OP 步进
±0.5ms/应用/恢复默认，非 OP 只读）+ `/cscsettings`（打开面板直达预算 tab）+ `/cscbudget <ms>`（直接
调整）均需 OP + 作用域 = 当前世界 SERVER 配置（登录同步 + 运行期广播刷新）。
审查修正（2026-10-31 会话内复审，`f17e01a` 拆分 + `4e591f8` 修 + 本笔文档账）：公平规则处置在
输出阶段**每 tick 恰计一次**（逐输出累加会让 N 输出节点 ⌈20/N⌉ tick 冻结，偏离「连续 20 tick」拍板，
双巨输出锚钉住）；编辑公式随其余挂起态一并清 `formulaDeadlineStreak`（编辑是冻结的补救之一）；
`/cscbudget` 放开控制台（拍板只要求 OP 未要求限玩家，`requires` 按权限等级把门）；
二轮实测口径（2026-10-31）：`/cscsettings` **放开全员**、默认第一选项卡（开面板是查看面，调整仍
各自把关），输入框与按钮同高对齐、回车后框内文本吸附钳制值、说明文本标注 0.5~20 ms 范围；解冻批
（原 a8bf462，按「文档与代码分开」拆为 `f17e01a` 代码 + `6f76b33` 台账）。

## 13. validate 双份 parseScript（同一脚本解析两遍）

范围 / Scope：`graph/FormulaValidator.validate`、`graph/FormulaParser.parseScript`；复审 P3 定性，
拓扑 P5 拆分时按「行为/结构不同批」红线未顺路修。

### 症状 / Symptom

`validate` 内部完整重跑一遍 `parseScript`——同一脚本在校验路径解析两遍，解析成本翻倍。

### 机制 / Mechanism

校验入口与解析入口各自完整解析：validate 先自己跑 parseScript 拿产物做启发式检查，调用方随后再解析
一次拿可用产物。P5 拆分后两者已物理分家（FormulaValidator / FormulaAstParser），去重的改动面已清晰，
但去重本身是**行为批**口径，须单独立批。

### 修复方向 / Fix direction（2026-10-31 拍板）

去重复用解析产物，**单独立批**（行为批口径，不与其他变更混批）。

### 状态 / Status

**✅ 已实施（2026-10-31 去重批，`68ef4a3`，1044 绿）。** 实施记录：validate 增**复用预解析产物**的重载
（门面增量重载、签名零破坏）——产物 `sourceFormula` 与 sanitize 后源一致时组 13 直接复用、不完整重跑；
不匹配/缺席回退内部解析，两形行为等价（parseScript 确定性）。三调用点接线：击键响应器（第 478 行解析
产物直喂校验）、面板初始化路径、徽章渲染路径（复用节点 `cachedScript` 同文本缓存）——每次击键由两次
完整解析降为一次。等价锚 `FormulaValidateDedupTest`（干净/坏/控制流三形态徽章面逐条相同 + 陈旧产物
回退 + 接线源锚）。

## 14. 显示器/HUD 每帧分配（图像墙 GC 抖动）

范围 / Scope：`client/renderer/MonitorBlockEntityRenderer#render`、`client/renderer/HudRenderer#renderHud`；
复审 P1-4（2026-10-25 安全与性能审查，二次核验通过）。

### 症状 / Symptom

3D 模式每图像每帧对非透明像素逐个 `addVertex×4`（32×32 ≈ 1024 quad/帧/显示器），内容不变也重发；
HUD 模式每不透明像素 `new float[8]` + 6 顶点三角形扇；叠加 `shouldRenderOffScreen()=true`（显示器恒渲染、
不进视锥剔除）——图像墙场景（N 显示器 × M 图像）顶点数与分配线性叠加，HUD 模式每帧数万 float[8] 造成
GC 抖动。

### 机制 / Mechanism

3D 路径几何只依赖 BE 参数 + 快照值，可按代际缓存 mesh；HUD 路径的每像素四边形数组可复用；
恒渲染语义是否必要属另一议题（本条不碰）。

### 修复方向 / Fix direction（2026-10-31 拍板）

**只修分配**：3D 路径按图代际缓存 mesh + HUD 路径像素四边形数组复用（消灭每像素 `new float[8]`）。
**不碰恒渲染语义**（`shouldRenderOffScreen` 行为保持原样，视锥剔除复核不在本批）。

### 状态 / Status

**✅ 已实施（2026-10-31 分配治理批，`d9c745a`，1044 绿）。** 实施记录：3D 半边 = 逐像素顶点流按
**图代际 ∨ 像素引用 ∨ 像素版本 ∨ 画布尺寸 ∨ 显示缩放** 缓存（纯函数 `MonitorClipMath.buildImageMesh`
一次性烘焙，绕序/颜色/发射顺序与原逐帧扫描逐字节一致；WeakHashMap 按 BE 持有、卸载随 GC 无泄漏），
逐帧仅发射缓存顶点、信号偏移/旋转/位置仍在矩阵里——**恒渲染语义原样**。**像素版本钩子**：
`GraphNode.imagePixelsVersion`（transient）——原位绘画路径（PixelEditorKernel 的 paintBrush/floodFill，
绘画既不 bump 图代际也不换数组引用）必须递增，否则缓存在画画时显示陈旧内容；换引用路径（op 应用/
undo/redo/切帧）由引用比较覆盖。HUD 半边 = 遮罩 4 边形与像素 quad 两块 renderHud 局部缓冲逐图/逐像素
重填复用（每不透明像素一个 `float[8]` 的主项消灭；两个裁剪函数均只读输入、返回新数组，复用安全）。
同族遗留：`emitTextGlyph` 的每字形 float[8] 量级小一个数量级、未随批（登记留痕）。锚
`MonitorImageMeshTest`（烘焙行为/退化输入 + 版本钩子 + 接线源锚）。

## 15. 1.3.0 公开 API 暴露面（外部模组高精度联动）

范围 / Scope：新增 `api` 包（`io.github.y15173334444.create_schematic_compute.api`）与
`network/SignalBus` 的外部 owner 扩展；**不引入任何图域类型签名**（跨加载器窄口教训的结构性要求）。

### 症状 / Symptom

其他模组与本模组联动今天只有两条精路：Create 红石兜底（整数 0–15）与动力网邻接；进程内总线
（float32 主力通道）与一批 public static 内部设施"恰好可达"，但无契约、无稳定性承诺——即
`cross-be-latency-observation.md` §7.8 定性的"对世界耦合面窄"，其正面解法在 §十一开放问题 15 悬置。

### 机制 / Mechanism

`docs/1.3.0-public-api-exploration.md`（2026-10-31 探索稿）已核实：候选暴露面五层
（L1 总线级信号桥 / L2 节点级第三方 I/O / L3 执行传感接口 / L4 图编辑 / L5 静态点官方化）、
运行时硬约束十条、语义承诺草案与八个决策点（D1–D8）。建议第一刀 = **L1**：外部频道发布/订阅，
复用 `SignalBus` 的 owner 门控、频段注册、BUS_IN 订阅与频段同步全套机制，编辑器零改动。

### 修复方向 / Fix direction（2026-10-31 拍板）

**两大件**（决策记录见探索稿 §8）：**自定义节点**（完全自定义求值逻辑；动态注册表与 `NodeType`
枚举共存；可恢复契约 + 独立重节点预算池——与 FORMULA `reportYield()` 机制同构；声明式 schema +
通用渲染器；名单制准入与 P2-7 服务端化合流）+ **宿主套件**（第三方 BE 接入 `GraphHost` 骨架 +
本模组编辑器）。值交换主路径 = 节点直连提供者自己的方块（时序归本模组求值循环）；总线/私有保持
玩家面，**外部频道层（原探索稿 L1）砍掉**。API 签名零图域类型（跨加载器教训）。

### 状态 / Status

**🔶 待办（2026-10-31 探索稿完成 + D1–D8 拍板落定）。** 实施按探索稿 §9 波次：先清 4 个独立
小批（K6/像素三色/validate/HUD）→ 自定义节点波（含 P2-7 合流）→ 宿主套件波；21 条回归发布前统一跑。

## 16. ADD_NODE 快照恢复路径不校验内容（K15 钳制可被绕过）

范围 / Scope：`graph/OpExecutor`（ADD_NODE case 的 `restoreNodeFromNbt` 通路）、K15 钳制族
（`GraphEditOpPacket.opBoundsViolation` 预检）

### 症状 / Symptom

（非用户可见缺陷，属安全加固缺口。）改包客户端可发一条 ADD_NODE op，stringValue 以 `{` 开头
即被当作 REMOVE_NODE 撤销的恢复快照，执行器直接 parseTag 并 `restoreNodeFromNbt`——全程
不校验快照内容；K15 预检只覆盖 SET_HOTBAR_ITEM / SET_IMAGE_PIXELS / SET_CTRL_POINTS 三个
op 类型，快照恢复路径绕过全部 op 级钳制。

### 机制 / Mechanism

撤销恢复协议：客户端撤销 REMOVE_NODE 时重发 ADD_NODE（targetNodeId=原 id）+
stringValue=NBT 快照，服务端从快照恢复完整节点数据。快照由客户端构造、协议无签名无对账，
而 op 级预检对 ADD_NODE 家族无内容检查——超大控制点表 / 超限帧列表 / 越界热栏槽位等可经
快照直达执行器。P2-7 准入门（2026-10-31 已落地）管**类型准入**，管不了快照**内容**：快照里
的类型是合法类型时，超限内容照常夹带。

### 触发条件 / Trigger

改包客户端发一条带手工构造快照的 ADD_NODE op。正常客户端的快照由 GraphNode.save 产生，
内容本就经过 op 级纪律，不受影响。

### 影响面 / Impact

无直接崩溃路径（NBT 解析失败静默跳过、节点空壳）；成功注入时绕过 K15 钳制造成超大结构
（内存 / tick 压力）与未预期节点内容。

### 修复方向 / Fix direction

两条路择一：① 恢复路径补与 op 级同值的钳制（控制点 ≤64 / 帧 ≤64 / 热栏槽 0..8 等）+ 快照
类型必须与 op.nodeType 一致（内容卫生，简单）；② opLog 对账——快照仅在对得上会话日志中
对应 REMOVE_NODE 记录时接受（最严，但耦合 opLog 上界轮转与跨会话撤销不可用性）。

### 状态 / Status

✅ 已实施（2026-10-31，提交 `60ded8d`，1055 绿）。

**拍板记录**：处置方案 = **修复方向①（executor 侧内容卫生）+ 深度预扫描**（2026-10-31 本
会话拍板）。方向②（opLog 对账）经实施前勘察**否定**，勘误存档防复发：opLog（P2-10b，200
条 FIFO、零读取方）里的 REMOVE_NODE 记录**不含快照**（快照只存在于客户端撤销时重发的
ADD_NODE 上），「对得上」只能比 targetNodeId 等弱字段——改包客户端先真删一个自己刚建的
节点（opLog 合法记账）再拿伪造快照撤销它，对账照样通过，**②按原文写法是无效防线**；要真
防住必须升级为「服务端在 REMOVE_NODE 时自存权威快照」（协议重做批：每条删除账本内存翻倍、
撤销深度跨端契约、opLog 内存态重启清空 → 跨会话撤销报废），成本与收益严重倒挂，不采。

**落地内容**（`OpExecutor` ADD_NODE case 自审三道门，任一门不过即跳过恢复留空壳，与 NBT
解析失败同口径）：① NBT 深度预扫描 `snapshotNbtDepthExceeds`（引号感知——字符串值内的
花括号是内容不是结构，误计会错杀含字面花括号的合法注释/公式快照；上限
`MAX_SNAPSHOT_DEPTH=64`，防 32KB 深链直达 TagParser 打出 catch (Exception) 接不住的
StackOverflowError）；② 类型一致门（快照必须含 `type` 键且与 op.nodeType 一致——
GraphNode.save 必写 type，合法客户端零成本通过）；③ 内容钳制（控制点对 ≤
`GraphOp.MAX_CTRL_POINTS`、帧 ≤ `MAX_SEQUENCE_FRAMES`、频段条数 ≤ 新常量
`OpExecutor.MAX_BANDS`——线缆解码侧的字面量 64 同步收编为该常量，两侧同源防漂移）。
顺带修：控制点恢复循环原以 dcx.length 为界直取 dcy[i]，两数组长度不对称的畸形快照会
AIOOBE 落入外层 catch——现按对数取 min。同源结构锁与三道门行为锚 = `AddNodeSnapshotSanitizeTest`
（11 锚：逐门行为 + 合法快照 round-trip 零损 + 解码/恢复同源锁）。

## 17. 公开 API 批 D 承接：ITEM 编辑 UI 与 SET_CUSTOM_TEXT 文本帽

范围 / Scope：`client/editor`（物品槽交互）、`graph/OpExecutor`（TEXT 帽）

### 症状 / Symptom

（非用户可见缺陷，属分期追踪。）① ITEM 控件：存储面（构造期 itemParams 预分配）、op 面
（SET_HOTBAR_ITEM CUSTOM 形态）与 K15 静态界（MAX_SCHEMA_PARAMS）均已随批 C 落地，但编辑器
没有点击设置物品的 UI——玩家无法给自定义节点的 ITEM 控件赋值（验收①闭环不依赖：示例模组
schema 不用 ITEM）。② TEXT 写入：服务端无显式文本帽——wire 层 readUtf 的全局 32KB 帽在，
但 32 控件 × 32KB 按节点聚合无界，且撤销快照携带不受限，与批 B 状态 blob 的 32KB 帽纪律
不对称（审查批 (a)2）。

### 修复方向 / Fix direction

批 D 一并承接：① ITEM 编辑 UI 走 REDSTONE 频率槽同款交互（选中槽位 → 热栏点击赋值）；
② TEXT 帽比照批 B blob 纪律——执行器按 SNBT 长度拒收 + 节流告警（fail-closed，不写入）。

### 状态 / Status

✅ 已实施（2026-11-01，批 D：代码 `d42762a` + `cba36bf`，1108 绿）。

**落地内容**：① ITEM 编辑 UI = REDSTONE 频率槽同款交互——EditPanel 每个 ITEM 控件一行
18px 槽位（标签 + 槽框，选中高亮 ACC、物品渲染深度屏蔽同 REDSTONE 纪律），GraphEditor
点击段选中（`freqSlotSelected` = itemParams 序位）+ 热栏弹窗赋值（既有 `SET_HOTBAR_ITEM`
通路，服务端按批 C 落地的 CUSTOM itemParams 界校验）；三方几何账本（EditPanel 绘制 /
点击段 / `SpatialIndex.editHeight`）同行进 `items * 18`（e26bf73 全链清点纪律）；热栏弹窗
矩形收敛单源 `hotbarPopupRect()`（渲染与点击各算一份 = 559202d 几何漂移同族陷阱；CUSTOM
弹窗落位走 expandedEditHeight 实测口径）。② TEXT 帽双层：包层 per-control
`api.CustomNodeType.MAX_TEXT_PARAM_LENGTH`(32768) 走 K15 预检 REJECT（客户端回滚，不再
依赖线缆 readUtf 静默截断出「写进去了但被剪」的错文本）+ 60s 墙钟节流 WARN（P2-11/K21
纪律）；执行器 per-node 聚合帽 `OpExecutor.MAX_TEXT_TOTAL_PER_NODE`(32768/节点，比照批 B
状态 blob 纪律) 替换记账拒收——聚合只能住执行器（包层预检看不到节点现有文本），超帽客户端
写入静默不生效（K15 纵深防御同口径）。锚 = `CustomNodeEditorFaceTest` +2（⑧菜单名单同源
+ 宿主键注入链；⑨ITEM 槽三方账本 + 弹窗单源）+ `CustomNodeTextCapTest` 3 条（per-control
边界 / 聚合替换记账 / 接线源锚）。

## 18. TEXT 聚合帽静默无回执 + legacy 多键超帽节点编辑锁死

范围 / Scope：`graph/OpExecutor`（SET_CUSTOM_TEXT 聚合帽）、`network/GraphEditOpPacket`（回执形态）

### 症状 / Symptom

（非用户可见缺陷，属批 D 审查 (b) 登记的两笔残留。）① 执行器聚合帽
（`OpExecutor.MAX_TEXT_TOTAL_PER_NODE`）拒收**无回执**——客户端乐观 TEXT 悬至下次代同步
才收敛（K15 纵深防御的有意形态，但与包层 per-control 帽的 REJECT 回执不一致）。②
**legacy 锁死**：旧档节点文本总量已在帽上（32KB）时，任何单键替换都要先过「新总量 = 总量
− 旧值 + 新值 ≤ 帽」——总量已在帽上意味着新值必须 ≤ 旧值才放行，但「换短一点」以外的
等长/变长编辑全部被拒 → 该节点的 TEXT 永久改不动。

### 修复方向 / Fix direction

批 E 承接：①「降总也放行」逃生门——新总量 ≤ 旧总量的替换写放行（一行条件：替换记账的
拒收分支加 `&& total - oldLen + next.length() > total`）；②回执形态另议（op 层带节点
上下文的预检 = 预检需图访问，破坏 opBoundsViolation 的纯函数形态；或新回执类型——协议
面变更）。逃生门先行，回执后议。

### 状态 / Status

🔶 半收口（2026-11-01 批 E）：**① 逃生门已实施**（`5b97c18`，1109 绿——拒收分支加「且在增总」
条件：新总量 ≤ 旧总量的替换写一律放行；锚 = CustomNodeTextCapTest.escapeHatchForLegacy
OverCapNode 三段：增长拒/降总落/等总落（后两段对修复前「超帽即拒」规则红）；CHANGELOG 随批）；**② 回执形态仍待办**（op 层带
节点上下文的预检会破坏 opBoundsViolation 纯函数形态、新回执类型 = 协议面变更——随发版后
按需另批，无 game 内可见缺陷）。

## 19. 观测面 evaluatorView 交出活求值器 + 探针每 tick 装箱

范围 / Scope：`blocks/GraphBlockEntity`（evaluatorView 接口面）、`graph/GraphEvaluator`（耗时表存储）、`SchematicComputeCommands`（消费方）

### 症状 / Symptom

（非用户可见缺陷，属批 E 审查登记的两笔残留。）① `GraphBlockEntity.evaluatorView()` 的
javadoc 称只读视图，实际返回活 `GraphEvaluator` 引用——其 public 面含 `evaluate()` 重入与
`setCustomLevel`/`setSignalBus` 等端口注入改写口，「只读」仅是消费约定。`/cscperf` 自身只读
耗时表，当前无害；但宿主套件波（第三方宿主接口）落地后此接口对第三方可见，约定不足以把守。
② 探针每节点每 tick 向 `HashMap<Integer, Long>` 耗时表 `put` 一个新的 `Long` 装箱对象
（EMA 纳秒值远超 Long 缓存区间；节点 id 超 127 时键同样装箱）——与条目 14 的每帧分配教训
同族，量级小（每节点每 tick 一个短命对象）。

### 修复方向 / Fix direction

宿主套件波前承接：① evaluatorView 收敛为真只读视图类型——只暴露耗时只读快照与节点标识
解析的窄接口，不交出求值器本体；② 耗时表改原始类型存储（节点 id → long 的开放寻址表，
「随求值器存亡、图编辑整表换血」的语义不变），消除每 tick 装箱。

### 状态 / Status

**✅ 2026-11-21 实施完毕 / Implemented（①② 同批）**：① `GraphBlockEntity.evaluatorView()` 收敛为真只读窄口 **`EvaluatorObservationView`**（`graph/` 复制域，跨加载器教训同款）——恰两成员：`nodeCostNsView()`（按需物化的只读快照）+ `nodeLabel(int)`（节点标识解析：CUSTOM = customId、内建 = 类型 id、陈旧键 = "?"，与旧 formatPerfSummary 标签口径逐字一致）；求值器实现该接口，四个宿主 BE 覆写返回类型随收窄，`/cscperf` 格式化吃窄口不再持图反查。② 耗时表改**原始类型开放寻址表**（线性探查、乘法混合散布、装载 ≤1/2、无删除——陈旧键随求值器整表换血语义原样；节点 id 自 1 起，0 为空槽哨兵）——每节点每 tick 的 `Long` 装箱归零，装箱只在快照物化时发生（指令/UI 频率）。锚 = `NodePerfProbeTest` +3（窄口两成员 + evaluatorView 返回类型反射收敛 + 标签解析含陈旧键；原始表大 id/rehash/快照物化；源码锚禁装箱回潮），1374 绿。

## 20. 观测面板形态待定（规格「观测面板」现以 `/cscperf` 指令交付）

范围 / Scope：`client/editor`（面板 UI，若做）、`network`（耗时快照同步包，若做）、`docs/1.3.0-public-api-exploration.md` §9（规格措辞，若收口）

### 症状 / Symptom

（非缺陷，属规格与交付形态的差异。）探索稿 §9 收尾行写「观测面板（per-node 耗时进 perf/debug
设施）」；批 E 交付的是 OP 指令 `/cscperf`——看向宿主（6 格）打印逐节点 EMA 耗时 top-20，
自定义节点带 modid+节点 id。验收②（超片日志带 modid+节点 id、第三方耗时可辨）已由日志与该
指令满足；HUD/面板形态未做。耗时数据只存在于服务端求值器，任何面板形态都需要新增服务端→
客户端同步包与客户端 UI。

### 修复方向 / Fix direction

三选一，待用户拍板：① 维持指令，把 §9 措辞收口为「观测面 = /cscperf 指令」并销账（零新代码）；
② 设置面板「公式预算」页加本宿主 top-N 列表——从编辑器打开时宿主确定，客户端按需请求一次
快照（新增请求/响应包 + 列表 UI，中等规模）；③ 编辑器内给节点标耗时角标（持续同步包 + 角标
渲染 + 开关 + 测试，规模与回归面最大）。

### 状态 / Status

**✅ 已拍板（2026-11-21）。** 形态 = **独立指令面板**——观测数据先以独立面板形态承载（入口保持指令唤起），后续再并入统一面板体系；实施另批。2026-11-01 批 E 收尾登记的「拍板前不动代码与规格措辞」口径随拍板解除，本批仅落拍板记录。

**🎯 2026-11-21 拍板 / Ruling（仅登记，实施待排期）**：独立指令面板，后续再合并——不做设置面板内嵌（②）、不做节点角标（③），先做独立的指令唤起面板承载 per-node 耗时观测，面板体系的合并随后续批次统一规划。/ Standalone command-invoked panel first, merged into the unified panel system later; neither the settings-page embedding nor the per-node badges.

## 21. 自定义节点引脚类型化（公开 API 开放设计点）

范围 / Scope：`api/CustomNodeType`（schema 引脚面）、`graph/CustomNodeEval`、`graph/GraphNode`（CUSTOM 引脚类型解析）

### 症状 / Symptom

（非缺陷，属开放设计点。）pinId 类型参数段已为自定义节点留位（CUSTOM 引脚参段=索引、类型码=float），
但 `CustomNodeType` 的引脚仍只有 FLOAT 域。**公开 API 未冻结**——附属开发阶段可能调整，schema 加
pinTypes 的形态未定（逐引脚类型列表？标签与类型成对？），锁早了会返工。

### 修复方向 / Fix direction

待附属开发阶段 API 调整定型后落地：schema 引脚声明携带 `PinType`（缺省 FLOAT 向后省心），
`CustomNodeEval` 按声明类型读写载荷旁路（向量/音频回调值），准入与编辑面板随之显示类型。
按未发版纪律不写兼容（旧 schema 无类型键 = 全 FLOAT 由构造缺省兜住即可）。

### 状态 / Status

🔶 开放（2026-11-08 pinId 类型段收尾登记；API 未冻结，附属开发阶段一起定）。

## 22. ENCAP 子图边界引脚类型化（音频/向量过封装边界）

范围 / Scope：`graph/EncapEval`、`graph/GraphNode`（ENCAP I/O 类型）、子图载荷穿越

### 症状 / Symptom

（非缺陷，属能力缺口。）ENCAP 输入/输出引脚恒 FLOAT——音频与向量载荷过不了封装边界，
子图内想做音频/向量处理只能整个搬出封装。pinId 类型段已能表达 ENCAP 引脚类型，但声明模型
（ENCAP_INPUT/OUTPUT 子节点的类型从哪来、怎么改）与子图载荷穿越（payloadRefs 跨求值器边界）
都未设计。

### 修复方向 / Fix direction

方向：ENCAP_INPUT/OUTPUT 子节点加声明类型（同 PRIVATE 单元素口径），EncapEval 按类型穿越
载荷（payloadRefs 键带子图路径或子求值器共享载荷表）；封装体引脚的 pinId 类型段随之换段
（迁移或 reconcile 重绑）。做前先与 API 开放设计点（条目 21）对齐——第三方重节点的载荷面一并考虑。

### 状态 / Status

🔶 另批（2026-11-08 pinId 类型段收尾登记）。

## 23. FORMULA 内建向量运算（向量进公式脚本）

范围 / Scope：`graph/FormulaParser`/`FormulaCompute`（vec3 值语义）、FORMULA 引脚类型

### 症状 / Symptom

（非缺陷，属能力缺口。）公式语言已有 vec3 表达式（vec3() 构造、swizzle 展开输出），但那是
标量展开语义（v.x/v.y/v.z 拆成三个浮点输出脚）——没有真正的 VEC3 载荷引脚，公式节点的引脚
恒 FLOAT，与新向量节点域互操作要靠 JOIN/SPLIT 绕。

### 修复方向 / Fix direction

方向：FORMULA 输出标签支持 VEC3 声明（如 `@output v:vec3`），引脚类型段随之 `vec3:`；
输入侧同理（变量绑定向量载荷）。涉及公式脚本的类型推断与 swizzle 兼容语义，规模中等；
先与条目 21/22 对齐类型声明口径再动。

### 状态 / Status

🔶 另批（2026-11-08 pinId 类型段收尾登记）。

## 24. 迁移回填不校验连线两端声明类型（混接旧档残留类型非法连线）

范围 / Scope：`graph/GraphMigration`（migrateV8toV9 的 bandTypes 拓扑回填与连线 pinId 带段化）

### 症状 / Symptom

≤v1.2.6.x 旧档里同一频段同时接音频消费端（AMP.audio）与浮点消费端（ADD 等）时：迁移按拓扑
证据回填该频段声明 AUDIO（按引脚粒度、任一音频对端→AUDIO），随后连线 pinId 带段化重写——
但全程不校验回填后连线两端的声明类型是否严格相等。结果留下 `audio:频段` → `float:引脚` 的
类型非法连线静默存活：求值各按声明载体读（音频频段不写浮点输出数组，浮点消费端读 0），连线
合法性只在新建连线时校验，存量非法线永不清理。

### 修复方向 / Fix direction

迁移尾部（bandTypes 回填 + pinId 带段化都完成后）对每条连线跑一次端点声明类型严格相等校验，
不等则按「解析不到即剪」同款纪律剪除；`PinTypeMigrationTest` 加混接旧档锚（同频段同时接
AMP.audio 与浮点消费端，断言浮点线被剪、音频线保留）。

### 状态 / Status

✅ 已实施（2026-11-20）。`migrateV8toV9` 在 ② 带段化改写后补一条端点声明类型严格相等校验（带段 pinId 的类型段即声明类型，直取 `PinId.typeOf` 比对），不等按「解析不到即剪」同款剪除；`PinTypeMigrationTest.mixedBandPrunesIllegalTypedWire` 锚混接旧档（→AMP 的 audio 线保留、→ADD 的 float 线剪除），该锚在修复前红、修复后绿。全量 1328 绿（headless 离线链路）。

## 25. 频段手动声明不跨存档（芯片声明=会话内激活器）

范围 / Scope：`graph/NodeGraph`（loadCurrent 存档自愈）、`client/editor`（频段类型片）

### 现状 / Current behaviour

「未连接 ⟺ 灰」按存档自愈强约束执行：加载时没有入线的 BUS_OUT 频段槽位一律回灰（清空
声明）。芯片手动声明因此是**会话内激活器**——不接线也能放行下游连接，但存档重载后回灰
（下游线随之按「类型合法性优先于保线」契约剪除）。2026-11-08 推送前复审定为可接受口径
（贴「一律回灰」拍板）。
/ The unwired-⟹-grey rule is enforced hard at save load: an unwired BUS_OUT band slot
always greys on load, so a manual chip declaration is an in-session activator — it opens
downstream connects without a wire but greys again after a save round-trip.

### 备选设计 / Alternative

若需「手动声明跨存档保留」：给槽位加**声明来源标记**（连线派生 / 芯片手动，NBT 旁路一列 +
随声明表同步），存档自愈只清「连线派生」槽位。代价：多一列持久化与同步面。
/ To keep manual declarations across saves: a declaration-provenance marker (wire-derived
vs chip-manual) persisted alongside the declaration table; the save self-heal then clears
only wire-derived slots. Cost: one more persisted and synced column.

### 状态 / Status

✅ 已拍板（2026-11-08）：类型片改为**只读类型指示器**、手动声明整体退役——类型定义只来自
连线（落线即声明、摘线即回灰），来源标记不再需要；PRIVATE_OUT 同口径收编线驱动。

## 26. 协作在场层渲染层级（远端光标/拖线预览盖住 chrome）

范围 / Scope：`client/editor/GraphEditor`（render 尾段的 `renderPresenceOverlay` 调用位置）

### 症状 / Symptom

协作在场层（远端玩家光标标签、对方拖线预览）画在渲染**尾段**——位于工具条、顶栏、
弹窗与加节点菜单**之上**，多人协作时标签/线会压在 chrome 上（2026-11-08 实测截图）。

### 修复方向 / Fix direction

把 `renderPresenceOverlay(g)` 从渲染尾段移到画布层（`renderNodes` 之后、
`renderButtons`/顶栏/弹窗/菜单之前）：远端光标可见于节点之上、chrome 之下。

### 状态 / Status

✅ 已实施（2026-11-20）。`GraphEditor.render` 把 `renderPresenceOverlay(g)` 从尾段（`sendPresenceIfNeeded` 之后、顶栏/菜单/框选之后）移到 `renderer.renderNodes` 之后、`renderButtons`/顶栏之前——远端光标可见于节点之上、chrome 之下；数据面心跳 `sendPresenceIfNeeded()` 留尾段不动。GUI 绘制顺序无法 headless 观测，按项目 GUI 源码锚惯例加 `PresenceOverlayLayerTest`：钉住裸调用（区别于方法体内委托）须在 `renderNodes` 之后、`renderTopBar`/`renderAddNodeMenu`/`renderBoxSelectRect` 之前；临时还原旧顺序验证该锚确实红、正确顺序绿（非恒真断言）。全量 1332 绿（headless 离线链路）。

## 27. C→S 限流批暂缓面（接入守护测试 / 突发丢弃致歧 / 预算未接 Config / 事件未进观测口径）

范围 / Scope：`network/AllPackets`、`network/C2SPacketRateGuard`（批 `4a73455b`，合并 `a42d2203`，issue #24）

限流语义本体已全量落地（16 条 C→S 全接、1176 绿）；以下四项随批暂缓，各自另批：

### 27.1 接入完整性无 headless 防回归

- 机制：16 条 C→S 接线靠「`grep -c "rateLimited(" AllPackets.java` = `playToServer` 注册数」纪律 + 评审把守；注册面运行期才可观测（NeoForge NetworkRegistry 依赖游戏引导），headless 反射不了。
- 修复方向：需要时做一个解析 `AllPackets.java` 源码的守护测试（文本级即可挡漏接）。
/ The wiring-completeness rule has no headless regression guard: registration is only observable at runtime; a source-parsing guard test would suffice when needed.

### 27.2 被拒 op 的客户端致歧边界

- 机制：拒绝 = 直接丢弃（不排队不重试）。极端合法形态（1100+ 节点多选拖拽 op 洪峰 + 紧接编辑）在桶回填前被丢 → 服务端图短暂落后于客户端本地视图；既有 `pendingLocalOps` 未 ACK 守卫恰好兜住「整图替换回退」这条边，但无主动重同步。
- 修复方向：客户端侧补偿（如拒绝后请求全量重同步）——步骤 5 / 控制台批候选。
/ Rejected ops are dropped: an extreme legitimate burst can briefly leave the server graph behind the client's local view (the pendingLocalOps guard covers the graph-replacement edge, but nothing actively resyncs). Client-side compensation is a step-5/console-batch candidate.

### 27.3 逐包预算硬编码未接 Config

- 机制：全部逐包预算表硬编码在 `C2SPacketRateGuard` 常量。
- 修复方向：若将来要服主可调，需加配置面——动工前先与「多层 API 兜底层须可禁」纪律对齐。
/ Budgets are compile-time constants; a config surface (aligned with the disableable-fallback discipline) only if operators ever need to tune.

### 27.4 限流事件未进观测口径

- 机制：断开留痕只有一条 WARN；拒绝 / 断开计数未进任何统计面。
- 修复方向：步骤 4 采集批（issue #26）可顺带把限流事件计入口径。
/ Disconnects leave one WARN; reject/disconnect counters belong in the step-4 collection surface.

### 状态 / Status

🔶 暂缓（2026-11-14 限流批登记；27.4 挂步骤 4、27.2 挂步骤 5，其余择机另批）。

## 28. 维度前缀批暂缓面（AudioBands 同构串值未修 + 停机不清频段向量值）

范围 / Scope：`graph/AudioBands`、`blocks/GraphHost`（停机路径）（批 `15d021d2`，issue #23）

SignalBus 键空间已按维度隔离（`<维度id>\u0001<逻辑名>`，1176 绿）；以下两项是本批识别出的同族残留，随批暂缓：

### 28.1 AudioBands 的同构串值未修

- 机制：BANDS / STAMPS / CONSUMED / OWNERS / CONFLICTS 五表以 `channel\0band` 为键，同样进程级共享、无维度作用域——但其类 javadoc **明文声明**「跨维度共享是既有信号设计的性质」，且新鲜窗自愈不依赖清理。维度前缀批的授权面只收编 SignalBus 键空间。
- 修复方向：若要同构隔离，AudioBands 键空间需**独立拍板**（动的是频段定义 / 新鲜窗 / 冲突语义的跨维度行为，不是纯清理）。
/ AudioBands' five tables share the same process-wide `channel\0band` keys without a dimension scope — but its javadoc declares cross-dimension sharing as a design property of the audio signal system, so scoping it is an independent semantic decision, not a cleanup.

### 28.2 停机不清 BUS 频段向量值

- 机制：宿主停机清 `busInternalMap`（标量）但 `VEC3_VALUES` 下 `channel\0band` 的向量值残留至频道注销——维度前缀批规格只授权私有信号撤值；与条目 7『频道清理残余豁口』家族同源。
- 修复方向：并入条目 7 的收口批，或步骤 4 采集批顺手收。
/ A host stop clears the BUS internal map (scalars) but the `channel\0band` vectors in VEC3_VALUES linger until the channel unregisters — the step-2 spec only authorized private-signal withdrawal; same family as entry 7.

### 状态 / Status

🔶 半收口（2026-11-14 维度前缀批登记；**28.2 已随条目 7 收口批实施（2026-11-21）**：宿主停机在 owner 门控下撤 `VEC3_VALUES` 的 `channel\0band` 向量值（`clearBusVec3Values`，冲突者停机不清对端的值）——28.2 关闭；28.1 需独立拍板）。

## 29. 控制台壳批暂缓面（等待响应无超时提示 / 输出区无滚轮与粘贴 / help 未走 I18n）

范围 / Scope：`client/GraphConsole`（批 `e84d3f6f`，issue #27）

控制台壳已全量落地（1237 绿）；以下三处体验项随批暂缓：

### 29.1 等待响应标记无超时提示

✅ 已解决（1.3.0 WIP，2026-12-25）。提交非空命令后等待 5 秒仍无回执，侧栏提示「暂未收到回复，请重试」。计时使用单调时钟，超时不自动重发，也不改动草稿和输出。协议没有请求编号，提示以最近一次提交为准，任何回复（含迟到回复）都会清除提示。回归测试见 `GraphConsoleCoreTest`。

### 29.2 输出区无滚轮滚动与粘贴

✅ 已解决（1.3.0 WIP，2026-12-25）。控制台迁入侧栏时已支持滚轮回看。此次修正了多行回复倒序和横向滚动误翻页，回看时新回复不会挤走仍在缓冲区的内容。提交命令后回到最新输出。
输入行聚焦时用 Ctrl+V（macOS 为 ⌘V）在光标处插入剪贴板首行，沿用 256 个 UTF-16 码元的长度上限，按回车才发送。回归测试见 `GraphConsoleCoreTest`。
/ The sidebar already supported scrolling. Replies now read in chronological order. Horizontal scrolling keeps the current view, and new replies preserve the scroll position while the lines remain available. Paste inserts the first line at the caret. Enter submits and returns to the latest output.

### 29.3 help 表未走 I18n lang 键

- 机制：help 表为英文 + 中文静态双语文本，未走客户端 lang 体系——服务端文法与客户端 lang 的关系（服务端发 lang 键还是成品文案）待接线批统一。
- 修复方向：接线批统一口径（若发键，响应协议要带语言协商；若发成品文案，现状即终态）。
/ The help table ships static bilingual text, not client lang keys — the grammar/lang relationship settles with the wiring batch.

### 状态 / Status

🔶 部分解决（1.3.0 WIP，2026-12-25）。超时提示、滚轮回看和粘贴已解决，help 本地化仍待定。

## 30. 口径 A 采集批暂缓面（闭包面每 Post 现算 / VEC3 未记账 / 全通道布尔门）

范围 / Scope：`graph/TopoStats`（第 4 节）、`graph/BusEval`（批 `8750fc71`，issue #26）

采集本体已全量落地（1257 绿、求值逐位一致锚）；以下三项随批暂缓，**均待步骤 6 实机观测的成本/需求证据再定夺**：

### 30.1 受影响闭包每趟现算普查

- 机制：`postCollectSummary` 的闭包面在每个有种子的 Post 现算全注册表普查（活枚举、无缓存失效面）——多宿主大图 + 持续 ① 时即每 tick 一次普查。
- 修复方向：观测期实测成本后再议缓存（按 tick 失效或按图代际）。
/ The closure face runs a full registry census on every seeded Post pass; cache only if the live run shows real cost.

### 30.2 VEC3 载体不记账

- 机制：epoch 记账在浮点模型内（② 的值比较要浮点可比），VEC3 last-write-wins 状态语义不进——向量平面暂无陈旧观测。
- 修复方向：步骤 6 实机若显示向量平面需要追，扩大记账是一行面（键同源 `channelKey`）。
/ Vector carriers stay unaccounted; widening is a one-line face if the live run shows the vector plane needs tracing.

### 30.3 采集门为全通道布尔

- 机制：`csc.topoCollect` 是全通道布尔，无 per-channel 过滤——大图观测期日志/内存量可能过大。
- 修复方向：实机量过大再加通道过滤（一处面）。
/ The gate is a single boolean; a per-channel filter is one more face if volume demands it.

### 状态 / Status

🔶 暂缓（2026-11-14 采集批登记；三项都以步骤 6 实机证据为定夺前置）。

## 31. 接线批暂缓面（hosts 求值序号列未实现 / bus 双载体与停机视角 / 音频向量载体不入值列）

范围 / Scope：`network/ConsoleDataPlane`、`network/ConsoleQueryCache`（批 `a7428fc3`，issue #29）

五条数据命令已接线（1281 绿）；以下四处是**诚实边界**（缺真值处显式缺省、绝不伪造），随批暂缓：

### 31.1 `hosts` 的「本 tick 求值序号」列未实现

- 机制：设施无此真值——求值顺序由 vanilla BE tick 顺序决定、模组未登记，采集快照也无此字段；现以确定性清单序号代替。
- 修复方向：若判读需要，须在 `GraphHost.tickBody` 求值窗口登记 per-tick 评估序（**新采集面**，非补列）。
/ The hosts command's evaluation-ordinal column stands in with a deterministic list ordinal; a real one means a new per-tick collection face.

### 31.2 bus 的同名双载体并存只显 BUS 载体

- 机制：普查集不区分 BUS_IN/PRIVATE_IN；同名义下 BUS+PRIVATE 并存时显示 richer 状态方，PRIVATE 载体不可见。
- 修复方向：需要时按载体类型分行（一行面）。
/ Same-name dual carriers render the richer one; splitting rows by carrier is a one-line face.

### 31.3 bus 停机宿主视角不列频道占用

- 机制：§3.2 口径下停机宿主普查为空 → 无通道行；宿主仍持有的频道占用（停机 = 撤值不撤频道）不在 bus 列表中。
- 修复方向：若判读「谁占着名」需要，占用面单独一行来源（占用表直读，非普查）。
/ A stopped host's occupancy (kept by design) does not appear; reading the occupancy table directly would be the source if needed.

### 31.4 音频/向量载体值不入 bus 值列

- 机制：§3.1 epoch 模型按浮点记账（同采集批边界，条目 30.2 同源）；AUDIO 走 AudioBands 游标门控、VEC3 无浮点可比。
- 修复方向：随条目 30.2 一并定夺。
/ Same family as entry 30.2; settles together.

### 状态 / Status

🔶 暂缓（2026-11-14 接线批登记；31.4 与条目 30.2 同源一并定夺，其余步骤 6 实机后按判读需求定）。

> **31.1 关闭补记（2026-11-15）**：全局拓扑批（条目 32）的 Post 求值遍按序登记逐宿主求值序号，`hosts` 列接线真实序号（遍内未求值者诚实显示「—」）——「新采集面」即该遍的序号登记，无额外面。

## 33. 全局拓扑/切边批暂缓面（S5 专项锚未加 / 双环实机未排期 / 编辑区行高未目检 / perf 留守）

范围 / Scope：`graph/HostEvalOrder`、`graph/CutEdgePlanner`、`graph/ChannelCuts`、`blocks/HostEvalPass`（批 `3f4c99ec`+`f137222f`，登记册条目 32）

全局拓扑重排 + 环切边本体已全量落地（1308 绿、S1–S6 对账在提交正文）；以下四项随批暂缓：

### 33.1 S5 挂起延续的专项锚未新增

- 机制：FORMULA 挂起中（emit-on-done）的切边读走同一路由分支，由既有 FormulaEval/预算锚 + 包装读时无状态性覆盖；未单独加「挂起中切边读」锚。
- 修复方向：低风险；若实机出现挂起交互问题再补专项锚。
/ The suspended-evaluator cut-read rides the same routing branch; a dedicated anchor only if live evidence demands.

### 33.2 双环 SCC 的实机验证未排期

- 机制：残余环 HostId 兜底有 headless 锚；现世界 3 个自环均可被切边完整消解，多环装置（两环共享宿主）未排期。
- 修复方向：需要时搭双环装置实机验证兜底路径。
/ The residual-cycle fallback has headless anchors; a two-ring live rig is unscheduled.

### 33.3 编辑区行高账本的实机目检

- 机制：~~BUS_OUT/PRIVATE_OUT 开关行高 +18~~ **已失去对象**——纯自动拍板后开关行随声明面整体拆除、行高账本逐字回退原值（`git show f137222f^` 对照）。
- 状态：**关闭（2026-11-15）**——无目检对象。
/ Moot: the toggle row was removed wholesale with the pure-auto ruling; the ledger reverted verbatim.

### 33.4 `perf` 命令仍留守

- 机制：§4.3 既定的未接命令（`/cscperf` 为替代形态）；本批未触碰。
- 修复方向：维持既有暂缓口径（条目 29 同族）。
/ Unchanged standing deferral.

### 状态 / Status

🔶 暂缓（2026-11-15 拓扑批登记；33.3 随纯自动拍板失去对象已关闭；**36/37 于 2026-11-14 渲染性能线登记**，36 已于 2026-11-21 批语义取证改判（PERF-8′ 死 flush 清除已实施，`f4279271`）、37 独立取证；**38 于 2026-11-14 渲染性能线登记**，负载敏感测试波动待去墙钟）。

---

## 34. 畸形 RPN 过解析（括号不闭合 → exec 每 tick 抛异常兜底）

### 症状 / Symptom

`1 + (2` 这类括号不闭合脚本**解析通过**（issues 空），编辑器无任何报错；FORMULA 每 tick 求值在 RPN 求值时抛 `NoSuchElementException`，被 eval 的 catch(Exception) 兜住（输出保持）——节点静默失效、输出恒不动，玩家无从得知脚本有错。
/ Unclosed-paren scripts parse clean (no issues) and every tick's exec throws NoSuchElementException, swallowed by the eval catch — the node silently dead-ends with no editor feedback.

### 机制 / Mechanism

括号配对只在遇到 `)` 弹栈时检查，EOF 处不校验开放 `(` 计数。未闭合的分组 `(` 留在 RPN 内（与探索稿 §5.1「逗号把 `(` 弹进输出」同族形态），求值时 `(` 吃两项而栈上操作数不足 → 栈下溢异常。每 tick 重抛重捕：无日志刷屏，但白烧一次受控异常的构造分配。
/ Paren pairing is only checked when `)` pops; EOF never validates the open-paren count. The dangling group-`(` survives into the RPN (same family as §5.1's comma-pop quirk) and underflows the eval stack once per tick.

### 触发条件 / Trigger

手写脚本漏闭合括号（高频输入错误，当前无防呆）。
/ A hand-written script missing a closing paren — a common typo with no guard today.

### 影响面 / Impact

FORMULA 节点静默失效（无 ERROR 锚点）；每 tick 一次受控异常分配开销。
/ Silent node failure plus a per-tick controlled-exception allocation.

### 修复方向 / Fix direction

解析期收编：parseScript 收尾校验括号配对（开放计数 > 0 → ERROR issue「括号不闭合」），与向量非法组合的校验期拒绝同模式（P1-6 同族）；编辑器即时显示、节点不进求值。回归锚 = 畸形脚本 issues 非空。
/ Reject at parse time: an EOF open-paren check emitting an ERROR issue, matching the vector-combo validation precedent; editor shows it immediately, the node never evaluates.

### 状态 / Status

✅ 已实施（2026-11-20）。`FormulaValidator` 的括号配对检查（含 EOF 栈余量）抽为共享 helper `parenIssues(s, tokens)`，validate 组 1 与 `FormulaParser.parseScript` 预检共用（单一真相源，无重复实现）。`parseScript` 在逐行预处理前对整源 token 流跑该检查，有未闭合/多余括号即按深度守卫（P1-6）同款降级：恒 0 输出 + ERROR issue；求值/op/世界加载三路径都经 parseScript，一处兜住。`FormulaParserSyntaxTest.unclosedParenDegradesParse` 锚未闭合降级 + 闭合同类脚本不降级（负例对照），修复前红、修复后绿。全量 1329 绿（headless 离线链路）。

> 实施注记：条目登记于"RPN 前端"时代；实际落地时双前端已退役（条目 10，2026-10-31），表达式叶子仍是共享 Value 栈机 RPN，故裸 `(` 留进 RPN 的机制逐字成立，修复点从"旧 RPN parseScript 收尾"平移到"统一前端门面 parseScript 预检"。

✅ 诊断去重已完成（1.3.0 WIP，2026-12-25）。括号预检失败时，解析器只返回同一批括号错误。校验器继续完成其他独立检查，再跳过重复合并。`FormulaValidateDedupTest` 覆盖直接校验和复用解析结果两条路径，同一处只提示一次，不同位置和其他语法错误各自保留。

---

## 35. native 公式后端无强制禁用开关（AVAILABLE 进程级静态）

### 机制 / Mechanism

原生库在 `FormulaNative` 类初始化时探测一次。此前，加载成功后要单独验证 Java 解释器，需移除原生库或重新构建。

### 影响面 / Impact

2026-11-14 在 Rust 后端合并前登记。开发者和服主需要在同一套安装环境下验证 Java 兜底路径、排查原生库问题。开关作用于整个进程，不能按世界热切换。

### 状态 / Status

✅ 已解决（1.3.0 WIP，2026-12-25）。给实际运行游戏或服务端的 JVM 添加 `-Dcsc.disableFormulaNative` 或 `-Dcsc.disableFormulaNative=true`，重启后该进程直接使用 Java 解释器。移除参数或设为 `false` / `0` 并重启可恢复自动探测。`FormulaNativeDisableTest` 用独立类加载器验证禁用时连原生库资源都不会查找。

---

## 36. PERF-8 提交收敛：试验-实证-回滚 → 批语义取证改判（PERF-8′ 死 flush 清除）

- 机制（**2026-11-21 取证改判**，证据链见 `graph-editor-render-performance-plan.md` §3.8）：对 NeoForge 21.1.233（MC 1.21.1）**运行时 jar** 反编译实证——Screen 渲染的 `GuiGraphics` 为**逐图元自动 flush**（`fill`/`drawString` 末端 `flushIfUnmanaged()`，Screen 全程 `managed=false`，fixed 表无 font 类型），**绘制序=提交序，「fill 全落再 text 全落」的两段式不存在**（那是逐图元 flush 引入前的旧语义，per-node flush 注释正属旧口径）。由此三点改判：① 三处 per-node `g.flush()` 是**空 flush**（缓冲已空），成本签名 ≈1.4µs/次，FlushGate 实测 −2.87ms÷2048 次与其吻合——**收益全部来自删空 flush**；② 逐图元语义下 flush 时序对 z 序零影响，q04 破绽来自试验并行的「文本层后置」**发射序改动**（延迟文本统一画，低层节点文字浮上高层节点体）——原怀疑的 remote-lerp 判定/提交时序错位与「批语义帧级窗口」均不成立，**不存在窗口**；③ 文本后置不减少 flush 次数、只损失遮挡序，纯负收益。
- 修复方向：**PERF-8′＝删除 `drawNode()`/`drawCommentNode()` 三处空 flush + 注释归真**（绘制序=提交序可证，零 z 序风险，收益同试验实测）；`pendingOverlay`（A=5 报告框）保留——那是绘制序层级设计而非批语义；不做任何批门控/文本后置重设计，`FlushGate` 不复活。
- 状态：✅ **取证改判 + PERF-8′ 已实施（2026-11-21，`f4279271`）**——三处死 flush 删除 + 注释归真，1399 绿；实机视觉回归（拖拽重叠 / 拖拽连线 / 编辑区 / 悬停报告框 / 锁定徽章）2026-11-21 实机全过（原 2026-11-14 试验回滚记录见 §方案 3.7）。
/ Audit re-judgment plus PERF-8' landed (f4279271): the three dead flushes are gone with comments corrected (1399 green); the live visual regression (drag overlap / report box / edit area) rides the display-performance line's batch 4.

## 37. 编辑器多次 resize 后的会话级渲染劣化

- 机制：同一次会话内多次窗口 resize（MoveWindow/全屏切换路径）后，1024@0.25 场景 canvas 从 ~19.8ms 劣化到 ~54.8ms（3×，稳态、非尖峰；jstack 显示 fill 调用内每次 gui/font 切换都 endBatch）。干净重启即恢复——会话态劣化，非本批代码回归；zoom 还会随 resize 被插值回书签值（测量环境怪癖）。
- 修复方向：独立缺陷，按 init 重跑（resize → `Screen.init` → `GraphJoinPacket` 重发 → 全量同步/焦点重建）的会话状态累积取证；与渲染性能线解耦。
/ Session-level render degradation after repeated in-session resizes (3× canvas, steady); clean restart recovers. Independent of the perf line; audit the resize→init→re-join state accumulation.
- **2026-11-28 关联修复（csc-resize-kick 线）**：机制链里「resize → init → GraphJoinPacket 重发」这一半已修——JOIN 从 `init()` 上移 `added()`（上屏恰好一次，resize 不再重 join、不再重发全量快照），连带堵掉「开编辑器拖窗口边缘调分辨率 → JOIN 灌穿限流桶被踢」；本条的渲染劣化是否随重 join 消失待实机复测后再销案。
/ Related fix (2026-11-28, csc-resize-kick): the resize→init→re-join half of the mechanism chain is fixed — the JOIN moved up to `added()` (once per display; resize no longer re-joins or re-sends the full snapshot), which also seals the "open editor, drag the window edge → JOIN floods the rate bucket → kicked" path; whether this entry's render degradation itself disappears rides a live re-test before closing.

## 38. CustomNodeEvalTest 梯子测试的墙钟耦合波动（满载翻车一次）

- 机制（**2026-11-20 代码核实修正**）：登记初版「豁免窗按真实时间到期、梯子提前冻结」**不成立**——首调豁免是 `if (run.measuredCalls++ == 0) return;`，按调用计数，非墙钟。真因是 `gradualLadderStage` 的台面 `budget=5ms/prev=100` 让**破约快车道开着**（prev≥2 且 elapsed≥budget → 立即熔断），「不熔断」全靠 `spinOverSlice` 忙等 200µs 的墙钟耗时 <5ms 这条假设；满载抢占把 elapsed 撑过 5ms 就提前熔断、调用计数冻结在 11（期望 21）。单跑与两次全量复跑均绿，仅 2026-11-14 深夜满载一次翻车；纯 graph/eval 域，与渲染改动零交集。
- 修复方向（原登记）：预算/豁免窗去墙钟（注入 Clock 或按 tick 计数），断言与机器负载解耦。**实际采纳保守方案**：只改测试台面，不动生产热路径。
- **第二实例（2026-11-15）**：`AudioMixerShapingPerfTest` 整形内环成本断言（渲染耗时 ≤35% 实时时长）满载翻车一次（30.9ms/80ms 超限），单跑与全量复跑均绿——同族（计时预算断言 × 客户端同机负载），修复方向同上。
- 状态：🔶 **① 已实施（2026-11-20，保守方案）；② 暂缓（评估后不动）**。① `gradualLadderStage` 台面从 `budget=5ms/prev=100` 改为 `budget=0.05ms/prev=1`：slice 仍 50µs、渐进阈值 75µs 不变，但 prev≤1 域**无破约快车道**——elapsed 再大也只记渐进超份额、不跳熔断，彻底移除「spin 墙钟 <5ms」假设。破约快车道与首调豁免各有独立锚（本测试不再隐含测它们）。新增 `gradualStageIgnoresWallClockInflation`：第二次调用忙等 6ms 模拟满载抢占，断言不熔断、只记一次渐进超份额；旧台面下该锚红、新台面绿（负例对照）。全量 1333 绿（headless 离线链路）。② `AudioMixerShapingPerfTest` 已是 `Math.max(80×0.35, plain×2.0)` 自校准 + 比值帽 + 三轮交错中位，再放宽会削弱 3× 回归信号牙口（测试自身注释「钉子变空气」警告），评估后不动。
/ Status: (1) implemented 2026-11-20 (conservative): gradualLadderStage stage moved from budget=5ms/prev=100 to budget=0.05ms/prev=1 — slice stays 50µs / 75µs gradual threshold, but the prev<=1 domain has no breach fast lane, so any elapsed only feeds the gradual streak. The "spin wall clock <5ms" assumption is gone. Fast lane and first-call exemption each keep their own anchors. New gradualStageIgnoresWallClockInflation anchor busy-spins 6ms on the 2nd call to simulate a loaded runner: red on the old stage, green on the new. (2) deferred after review: AudioMixerShapingPerfTest already self-calibrates via max(80*0.35, plain*2.0) + ratio pin + interleaved median; loosening further would blunt the 3x regression teeth.
- **第三实例（2026-12-05，1.3.0 WIP 于 2026-12-25 修复）**：`FormulaDedupRideTest` 两例在 400 tick 内未收敛，原始 main（`c35e35a4`）上也复现过。复查发现每个 tick 都额外上报 200 次挂起，导致每轮只有约 15µs 的份额。短表达式达不到每次调用 256 个 token 的硬超时检查点。测试现仅在首轮模拟重负载，后续按真实挂起数分配份额。仍检查 10 万次迭代、400 tick 上限、同 tick 完成和输出一致，另断言首轮确有挂起、只有一个节点上报挂起、其余节点全部命中去重缓存。生产预算逻辑不变。
/ The formula deduplication test now simulates load for the first tick only. It checks that just one node yields, every sibling reuses its result, and all finish together within the original 400 ticks. Production scheduling is unchanged.

## 39. Tok 字节码 16B 布局未收窄（常量池化实测未达门,判定关闭）

- 机制：`Tok` 枚举实测 **16B**（`Const(f64)` 撑大整枚举;tok.rs 模块头「8B 定宽」宣称从未兑现）——token 流缓存足迹两倍于设计意图。常量池化形态（`Const(u32 索引)` + Rpn 级常量池,wire format 不动,解码器边解边入池）已实施实测、未达门回退（见状态行）。
- 测量约束：本负载跨二进制 A/B 有 ±25% 布局噪声（见 `rust-backend-optimization.md` §五.0「测量方法学的重要发现」——同二进制探针是唯一可靠口径）,收益判定必须用该口径,单次 A/B 不可归因;**2026-11-21 补强:跨测量窗的序列 A/B 同样不可归因（负载漂移可伪造全线 ±30%）,判定以同窗交错对照为准（§五.3）**。
- 状态：**判定关闭**（2026-11-21 csc-rust-perf 线实测:同窗抖动分布 7 线无一达 +3% 判定门、3 线中位回退 >3%（弹道 full −11.5%）,池化整体回退、代码零落地;实施形态与两轮分布见 `rust-backend-optimization.md` §五.3。tok.rs 模块头注释已改真实描述——16B 是当前与可预见形态,8B 宣称注销）。
/ Tok is 16B in memory (the module header's 8B claim never materialized; Const(f64) inflates the enum). Const-pooling (u32 index + an Rpn-level pool, wire format unchanged) was implemented and measured on 2026-11-21, missed its 3% gate and was reverted whole — judged closed (0/7 lines reached the gate, 3 regressed beyond 3%, worst ballistic/full −11.5%; same-window jitter distribution, see rust-backend-optimization.md §5.3). The measurement also strengthened §5.0: sequential cross-window A/B is as unattributable as cross-binary (load drift faked a uniform +20-34% win in the first pass). The tok.rs module header now describes the true 16B shape; the 8B claim is retired.

## 40. 空公式 NBT 往返丢键（全量同步/存档重载把空公式重置回默认 A+B）

- 机制：`GraphNode.save` 按 `!formula.isEmpty()` 跳写 formula 键、`din` 按 `>0` 跳写——**空串与 0 值都被当成「默认值」丢键**；load 侧 `contains(...)` 不命中 → 回构造默认（formula="A+B"、din=2）。实测形态：空公式节点在**任何 NBT 往返**后文本弹回 "A+B"、face 弹回 2，与如实落盘的 dout=1 错位。触发链 = 存档重载或**全量同步**（改名迁移的冲突旗标变化会 `requestFullSync`，实测正是这条链把重置带出来的；症状表现为「动其他节点的输入框后被重置」，实为同图上的改名批测试触发了全量同步）。2026-11-21 双人实机测出。
- 修复方向：FORMULA 节点**恒写** formula 键（含空串）与 din（含 0）；dout 无需同款（缺省 1 = FORMULA 合法最小值 1，跳过即还原）；非公式节点保持原守卫。
- 状态：✅ 已实施（2026-11-21，`dd2b9deb`）。`FormulaEmptyRoundTripTest` 3 锚（空公式往返保持 ""/非空往返形状不变/非公式节点不写键）。全量 1392 绿（headless 离线链路）。
/ The formula key (and din=0) were skipped as "defaults" on save, so any NBT round-trip — save reload or a full sync, which a rename's conflict-flag change requests — restored the constructor default "A+B" with the face snapping back to 2. FORMULA nodes now always write the formula key and din. Anchors in FormulaEmptyRoundTripTest (3); 1392 green.

## 41. 全量同步图实例替换后 stale EditState 绑定（改名回车提交回弹 + 双端输入框不一致）

- 机制：全量同步整体替换图实例后，`renderBg` 的重建走签名比对——同 id 的签名值恒等（指纹不编码对象身份）→ 旧 EditState 被**保留**，其输入框/响应器/`st.busNode` 全部挂在**旧图的老节点对象**上。后果链：后续编辑落在死对象上（本地看不见、op 按 id 仍能到服务端）→ 显示与服务端权威态分歧；改名批测试里高频回车的提交在重建后的盒子上带着「保留草稿 + 非敲键」形态撞上 issue #10 守卫 → **回弹 + 「已丢弃未确认的频道名草稿」提示刷屏 + 双端输入框显示不一致**。2026-11-21 双人实机测出（与条目 40 同会话：改名触发全量同步是共同触发链）。
- 修复方向：图实例替换分支（`lastInitGraph != graph`）清 `editStateSignatures` 强制全部展开节点重建——**只清指纹不清 state**：`createEditState` 以旧 state 为 `oldStRef`，草稿/焦点保留路径照常工作，新 state 以新图节点为绑定。
- 状态：✅ 已实施（2026-11-21，`dd2b9deb`；**实施形态当日被 `85c71210` 取代，见下**）。源码锚 `GraphInstanceReplacementResetTest`（已随之退役）。
/ After a wholesale graph-instance replacement, same-id signatures compared equal, keeping EditStates bound to the OLD graph's node objects — later edits landed on dead objects and Enter commits bounced back with both editors disagreeing. First landed as a fingerprint clear on replacement; superseded the same day (see below).

**↻ 实施形态取代（2026-11-21，`85c71210`，双探针实测定性）**：清指纹形态在双人实机上把「静默换壳」变成「每次替换全面板齐闪」——全量同步按 **40 tick 合并窗周期性到达**（SET_BANDS/改名路径的 `requestFullSync`，实测恰 2.0s 一轮，探针日志「sig null → X」三连铁证），每次都整体替换图实例，清指纹 = 每轮三面板齐闪。撤销清指纹（内容相同的替换走签名快速路径、零重建），stale 绑定改为**源头修**：`busNode` 的五处提交判定（差异检测/频段待同步/频段写回/防抖/失焦提交）+ `commitBusBox` 本体一律按 id 从当前图重取活节点（`liveBusNode` 助手，图节点响应器同款纪律），旧对象上的闭合写随 op 回声自愈。锚 = `GraphReplacementQuietTest`（替换分支双不清 + 五路重取 + commitBusBox findNode）。全量 1393 绿。附带定性：2.0s 全量同步循环本身是 SET_BANDS/改名送非编辑者的**设计形态**（40 tick 合并），非缺陷。
/ Superseded the same day (dual-probe verdict): the fingerprint clear turned the silent wholesale replacement into an all-panel flash per wave — full syncs arrive on the 40-tick coalescing window (exactly 2.0s measured, the "sig null → X" triples being the proof). The clear is reverted (content-identical replacements ride the signature fast path silently) and stale bindings are fixed at the source: all five busNode commit faces plus commitBusBox re-fetch the live node by id (the liveBusNode helper). Anchors in GraphReplacementQuietTest; 1393 green. The 2.0s full-sync loop itself is the designed coalesced delivery to non-editors, not a defect.

**✚ 选中/拖动面续命（2026-12-05，`ca869329`，实机 2026-12-05）**：同一替换孤儿化类的**选中面**——选中表/拖动起点表（HashSet/HashMap 身份键）挂着替换后的旧对象，`selectedNodes.contains(hit)` 失配 → 复制副本拖不动、点选即丢（实机：含 BUS_IN 的多选复制后副本拖不动，直选拖动正常）。触发链 = 复制冲刷的显示类 op（`SET_DISPLAY_LAYOUT` 无条件发；BUS 节点频道名骑 `SET_DISPLAY_TEXT` 还误入服务端 BUS_IN 改名处理——放大器归条目 46）→ `requestFullSync` → 2.0s 后替换落地，而 `isGraphReplaceBlocked` 只挡像素编辑/显示区拖拽、不挡节点拖拽与选中。修 = 替换后 `rebindUiAfterGraphReplace` 按 id 续命（选中表/selectedNode/multiClickedNode/draggingNode/resizingComment/multiDragOrigins/pushedDragNodes，消失 id 剔除）+ 节点拖拽并入替换守卫（`isNodeDragInProgress`，显示区先例同款）。锚 = `GraphReplacementQuietTest` +1。
/ The same orphaning class on the selection face (in-game 2026-12-05): identity-keyed selection/drag-origin maps kept the dead post-replacement objects, so selectedNodes.contains(hit) missed — copies of a BUS_IN-containing selection became undraggable (plain selection+drag was fine). Trigger chain = the copy flush's display-class ops (SET_DISPLAY_LAYOUT unconditionally; a bus node's channel name riding SET_DISPLAY_TEXT also misfired the server's BUS_IN rename handler — amplifier under entry 46) → requestFullSync → the replacement landed 2.0s later while isGraphReplaceBlocked guarded only pixel editing and display drags. Fix = rebindUiAfterGraphReplace re-fetches by id after the replacement (selection / selectedNode / multiClickedNode / draggingNode / resizingComment / multiDragOrigins / pushedDragNodes — vanished ids drop out) and node drags join the replace guard (isNodeDragInProgress, the display-drag precedent).

**✚ 回弹乒乓闭环补层（2026-11-21，`1fe9dd7c`，三探针实测定性，双人实机验证通过）**：batch-6 后回弹仍复现——服务端 op 轨迹显示旧名被当作新 op 反复提交（'111111'→'111'→'11'→'1' 轮转，初始频段 [band_0, band_1] 随旧名一起回来），client 提交日志实锤 `COMMIT box='11' live='111111'`——**#10 的 dirty 标记只回答「用户敲过键没有」，不追踪权威名在草稿存活期间被挪动没有**；op 回声/收敛/另一端提交挪走权威名后，本端过期草稿照常过门提交，两端 busBox 打乒乓（懒刷新闪帧即此乒乓驱动的面板震荡）。修法 = **草稿基线门**：`EditState.busNameDraftBase` 在面板创建时播种权威名，提交判定（`GraphBusEditor.draftBaseMoved`）在 #10 dirty 之外还要求权威名未挪动——挪动即静默重载权威名并复位基线，绝不提交；基线随提交/拒绝/对齐/门重载四路径刷新。锚 = `GraphBusNameDraftGuardTest`（裁决判定 + 布线源码锚）。全量 1395 绿；双人实机复测回弹/⚠ 刷屏消失，用户确认无问题。

> **条目 7 实测修正（2026-11-21，双人实机）**：封装子图的节点菜单只有 ENCAP_INPUT/OUTPUT——正常玩法在子图里**造不出** BUS_OUT/PRIVATE_OUT，撞号场景菜单不可达。图域修法的现实价值 = **op 注入面加固**：准入门对子图目标按宿主方块的名单作答（BUS_OUT 仍在名单内），改包客户端仍可把发布节点注入子图——owner 键带图域后这条注入路径不再劫持主图同号节点。

## 42. 组合线宿主样板收编（宿主套件批 E 退场留档；合并时自 40 改号）

范围 / Scope：`blocks/KineticGaugeBlockEntity`、`blocks/CncGearboxBlockEntity`、
`blocks/ProgrammableTransmissionBlockEntity`（组合线三宿主的契约转发样板）

### 机制 / Mechanism

波 2 适配器（`blocks/HostGraphAdapter`）把组合线先例的形态通用化了——契约转发、
生命周期三转发、NBT 门控、`nodeAllowance()` 答名单。三宿主各自仍手写约 40 行同款
样板；收编 = 把它们从「原生 `GraphBlockEntity` 实现」改绑「套件适配器宿主」
（BE 本体不再实现图契约，识别走 resolver 登记表）。

### 拍板 / Ruling

退场（2026-11-21 宿主套件波批 E）：收编属纯去重（~40 行/宿主），但要动现役动力
宿主的宿主形态——回归面覆盖 K23 tick 编排、Create `sendData` 互作与读数推送链，
且套件形态本就逐行提炼自该先例（批 G 电推迁移已证套件对附属形态成立）。随债务
清理线择机另批，不挡波 2 收口。

### 状态 / Status

🔶 暂缓（2026-11-21 波 2 批 E 拍板退场留档）。

## 44. 连线直改绕过 invalidateTopo（topoVersion 键缓存盲区：transferWiredPins + 批量段邻域索引）

范围 / Scope：`NodeGraph.connections` 的域外直改点（`GraphBusEditor`、`GraphEditAreaClicks`、
`OpExecutor`、`NodeEditStateFactory`、`BusChannelHelper` 共 8 处 `removeIf`；`GraphOpHistory` 的 ACK 临时 id 重映射 1 处 in-place 改端点并给节点改号），以及两个
topoVersion 键缓存的消费者（`NodeGraph.isTransferWired`/`transferWiredPins`、
`FormulaBatchCoordinator` 的批量段邻域索引）。

### 症状 / Symptom

`topoVersion` 是这两个缓存的唯一失效信号，但它的递增只挂在 `NodeGraph` 自己的增删口上；
域外直改连线表不经过该口，版本号不走、缓存重建不触发，缓存端陈旧数据。

### 机制 / Mechanism

`NodeGraph.connections` 是公开可变表。`invalidateTopo()` 的职责是「清拓扑序 + 递增
topoVersion + 重建 inputCache」，只有 `addNode`/`removeNode`/`addConnection`/
`removeConnection*` 等封装口会调它。8 处 `connections.removeIf(...)` 直改表内容，其中
`BusChannelHelper` 直改后只补 `rebuildNodeMap()`/`rebuildInputCache()`（inputCache 刷了，
版本号没走）。两个缓存的失配条件都是「缓存键 != topoVersion」，版本号不动 ⇒ 重建永不触发。
现役 `removeIf` 直改全是删边，删边不破坏既有拓扑序的合法性（顶点序只会有冗余先后），故
这批本身没把 `topoOrder` 弄错；但 `GraphOpHistory` 的重映射更进一步——连接端点**原地改写**、
`node.id` 同时改号，缓存的 `topoOrder` 里留着已死的旧 id。若缓存已在改号前建过（改号与上一次
求值之间跑过 evaluate），求值遍按死 id 查不到节点会把该节点整段跳过，直到某次封装口增删把
版本号推走才恢复。两类直改共用同一个「图变更信号不统一」缺口；域外**增**边则会让 topoOrder
直接失真，同属此缺口。

### 触发条件 / Trigger

任一域外直改点执行之后、且期间没有任何封装口增删节点/连线（封装口的 bump 会顺带掩盖）：
编辑器删频段/删引脚的连线清理（`GraphBusEditor`、`GraphEditAreaClicks`、
`NodeEditStateFactory`）、op 应用侧清理失效 pinId 的连线（`OpExecutor`）、频段数收缩裁剪
越界连线（`BusChannelHelper` 两处）、ACK 临时 id 落号重映射（`GraphOpHistory`：节点改号 +
连接端点原地改写）。

### 影响面 / Impact

- `transferWiredPins`（编辑器传输引脚着色）：直改后引脚着色端陈旧数据，直到某次封装口增删
  把版本号顺带推走——纯视觉面，但失效时机不确定。
- `FormulaBatchCoordinator` 邻域索引（2026-12-05 批量段查表优化引入）：实例逐 evaluate 新建、
  首次查询惰建（初值 -1 必失配），**跨 evaluate 不可能陈旧**；只有「单次 evaluate 途中直改
  连线」才会暴露。现役 8 处直改全在编辑/op/频段路径、不在求值遍内，当前实际暴露面为零，
  但不变量无人强制（表是公开的）。
- 求值遍按 id 查空跳过（id 重映射专属，重于缓存陈旧）：改号后缓存 `topoOrder` 持死 id，
  `findNode` 返回 null 的节点整拍不求值——「改号与上次求值之间跑过 evaluate」时新节点一拍
  不跑，下次编辑推走版本号才恢复。
- 同族风险面（不并入本条，仅交叉引用）：安全审查 P2-1（`docs/security-performance-review-2026-10-25.md`）
  的每 tick 全表扫热点，其反例范式正是这两个版本化缓存——若按 P2-1 扩缓存消费者，本盲区
  的暴露面同步放大。

### 修复方向 / Fix direction

把连线增删全部收进 `NodeGraph` 变更口：封装表（对外只读视图 + 增删方法）治本——新增直改点
不可能再漏；逐点补 `invalidateTopo()` 是止血。顺带把 `rebuildInputCache`/`rebuildNodeMap`
与版本号收成一个「图变更信号」出口，消除「只刷一半」的同类缺口。

### 状态 / Status

✅ 已实施（2026-12-05 `bddb1497`，**最小形态**=两个直改族收尾显式补
`invalidateTopo() + bumpGeneration()`——ACK 改号 1 处 + 域外 `connections.removeIf` 7 处
（登记的第 8 处由拆分项 2 的变更口封装闭合，非本笔遗漏）；
`invalidateTopo` 公开为版本信号拓扑半边，内含输入缓存重建）。回归锚
`GraphChangeSignalTest` 4 例（改号复现正/负对照 + 直改族与改号两把源码锁）。
封装形态已随条目 45 的拆分项 2–4 全部落地：只读视图 + 变更口（`2b4cf3e3`）、端点 final +
改号换对象（`cbdb7d7f`）、图变更信号单一出口 `signalGraphChange()`（`e7daf9ab`——「只刷
一半」的半补同批收敛，源码锁禁绝复活；`rebuildInputCache`/`rebuildNodeMap` 收成包内
可见，跨包半补编译期封死）。

**取证已证实（2026-12-05 无头复现锚）**：复刻 ACK 重映射三步（nodeMap 换键 + `node.id` 改写 +
连接端点原地改写）与其只补 `rebuildInputCache` 的收尾，三段对照——改号前 topoOrder=[1,2]、
节点产出 20；改号后 topoOrder 仍 [1,2]（`findNode(死 id)`=null）且该 tick `ctx.outputs` 无落表
（`getNodeOutput` 读该表，0 = 未产出）；随后一次 `addNode`（封装口 bump）活 id 进序、按新输入
算出 30。「整拍不求值」与「下次编辑才恢复」两条均坐实。

## 45. 治本批（连线表封装 + 改号换对象 + 信号统一）实机破坏多选拖动与读方徽标——已撤下远程待重做

范围 / Scope：治本批 `e5a9b76c`（`NodeGraph.connections` 只读视图 + `adoptConnection` /
`removeConnectionsIf` / `remapNodeId` 变更口 + `signalGraphChange()` 统一信号 +
`NodeConnection.fromId/toId` final + ACK 改号换连接对象）及其上叠的两轮修复尝试。

### 症状 / Symptom

实机两症状：①**多选拖动失效**——多选节点后拖不动（TAB 多选拖与普通拖动都受影响）；
②**读方类型徽标陈旧**——BUS_IN/PRIVATE_IN 的引脚类型徽标不随发布方声明刷新。

### 机制 / Mechanism

症状根因未定——嫌疑①②已由重做线的拆分项 2/3 同形态过闸排除，嫌疑③机制已取证（见下
补记）。二分已锁定归属：**治本批之前（`330e1b46`）两症状皆无**，治本批与其上
两轮修复引入。批内三项嫌疑（按可疑度）：
- `remapNodeId` 换**新连接对象**（`fromId/toId` final 后只能换对象）——持有连接引用的
  命中测试（`hitConn`）等可能拿到孤儿对象；
- `connections` 只读视图（`unmodifiableList` 活包装）——某处按结构改写的旧路径改抛异常
  或静默不生效；
- `signalGraphChange()` 统一出口（失效/重建频率变化）——命中/渲染缓存的失效时序变了。

**嫌疑③机制补记（2026-12-05 重做线取证）**：代际（`graphGeneration`）是重编译与编辑态
重建的触发键——服务端无条件 bump 会让 op 重编译求值器（`runtimeState.clear()` 清
DELAY/触发器/PID），客户端代际一变整批重建编辑态（拖动/选中/徽标面板同锅）。统一出口
若在原先只发半边的点上多发或少发渲染半边，失效时序就此漂移。拆分项 4 因此按「代际
逐点等价」收口（任何调用点的无条件代际增量不增不减，`rebuildInputCache` 内部条件增量
随重建原样走）。

### 触发条件 / Trigger

带节点编辑（复制/改号/连线）后做多选拖动或看读方徽标。

### 影响面 / Impact

多选拖动与引脚类型徽标两个编辑器主交互面；求值/连线正确性面未见回归（全量测试绿）。

### 修复方向 / Fix direction

重做时**逐项拆分验证**（一次只带一项、实机过再叠）：先「in-place 改写端点 + 显式补
信号」的最小形态（无 final、无换对象、无只读视图），确认两症状不复现，再逐项加封装。
**独立保留**：一轮的「复制冲刷补 `SET_PIN_TYPE`」修的是治本批**之前就存在**的断线缺陷
（pinId 类型段由声明生成、服务端缺省 FLOAT 解析不到 → ADD_CONN 静默丢线），与治本批
无关、重做时应单独带上——**已落**（2026-12-05 `e618d80c`：SET_PIN_TYPE 随频段同步 +
落线索引回落，锚 `GraphCopyAndConnectTest`；同批 `f6d9eb4d` 另修「私有读方取标签连不
上」，定因与残余见条目 47）。另注：停住栈里那条「复制冲刷不带 signalName」的登记草稿
已收编为条目 46。

### 状态 / Status

✅ 已重做收口（2026-12-05）：拆分项 1–4 全落并**逐项实机过闸**——1（最小形态
`bddb1497`）、2（只读视图 + 变更口 `2b4cf3e3`）、3（final + 换对象 `cbdb7d7f`）、
4（信号统一 `e7daf9ab`）；全量 1634 绿；实机清单全过（两症状不复现 + 私有往复链/复制
带线/含 BUS_IN 复制/跨方块跟随/改型裁线清值/v3 改空归零/频段删与公式剪脚的形状尾）。
独立保留两项（`f6d9eb4d` 读方点亮 + `e618d80c` 复制冲刷）同批在场。
**遗留注记**：① 原批两症状的根因最终未定罪——嫌疑①（换对象孤儿化 hitConn）与②（只读
视图）已由拆分项 3/2 的同形态实机排除，嫌疑③（信号统一的失效/重建频率）机制已取证
（见「机制」节补记）并由拆分项 4 的「代际逐点等价」收口规避；若两症状日后复现，从
嫌疑③的残余面（rebuildInputCache 条件增量随重建的时序；以及 removeConnectionsIf
「真摘除才发」与形状尾同手势的条件叠发面——拆分项 2 引入、实机已验）继续查。② 停住栈
`csc-remap-rework-poc`@`3690da33` 已按用户显式指令删除（2026-12-05：分支删除、
worktree 已退役），治本批与两轮修复尝试的取证以本条「机制」节与 bisect 记录留档。

## 46. 复制冲刷不带频道名（复制件服务端无频道）

范围 / Scope：`GraphSelectionOps.flushCopyGroup`（Ctrl+D 复制的 ACK 冲刷）与
`duplicateSelection` 的本地复制。

### 症状 / Symptom

复制一个 BUS_IN / PRIVATE_IN / PRIVATE_OUT 节点后，本地副本带着频道名，服务端副本的
频道名是空的——节点读/写错频道；下次全量同步还会把频道名抹回空。

### 机制 / Mechanism

复制流程是「裸 ADD_NODE_REQUEST + 数据 op 逐项补」。数据 op 覆盖 params / formula /
displayText / textColor / hotbar / signalBands / 声明类型 / comment / image / song /
ctrlPoints / displayLayout / zOrder / expanded——**没有一项携带 `signalName`**，协议面
也没有 SET_SIGNAL_NAME 这类 op（频道名的正常同步走包面：`BusBandUploadPacket` /
`PrivateChannelTypePacket`）。复制件的频道名因此只活在客户端，服务端是空。

**放大器（2026-12-05 实机）**：全量同步会让 `displayText == signalName`（服务端的
SET_DISPLAY_TEXT 应用把两字段一起写），此后复制冲刷的 `SET_DISPLAY_TEXT` 就**意外
捎带了频道名**——服务端按「BUS_IN 改名」处理（`EditSessionRegistry` 6b：权威
SET_BANDS 广播 + `requestFullSync`），既是「复制后副本拖不动」（条目 41 选中面）的
放大器，也让复制件在服务端短暂挂上名不副实的改名语义。根治随本条修复（随件带
signalName 后不再借道 displayText）。
/ Amplifier (in-game 2026-12-05): a full sync converges displayText == signalName (the
server's SET_DISPLAY_TEXT apply writes both fields), after which the copy flush's
SET_DISPLAY_TEXT accidentally carries the channel name — the server treats it as a
BUS_IN rename (EditSessionRegistry 6b: authoritative SET_BANDS broadcast +
requestFullSync), amplifying "copies undraggable" (entry 41's selection face) and
momentarily giving the copy spurious rename semantics. Cured by this entry's fix
(copies carrying signalName stop borrowing displayText).

### 触发条件 / Trigger

Ctrl+D 复制任一带频道名的 BUS_IN / PRIVATE_IN / PRIVATE_OUT 节点。

### 影响面 / Impact

- 服务端副本读/写空频道（订阅不到、发布进幽灵频道）；
- 下次全量同步把频道名抹回空，客户端副本也丢；
- 与条目 44 同族（复制面的同步完整性），但不在「连线断」症状内——断线的根因是 pinId
  **类型段**（声明未同步），已修（见 CHANGELOG 的复制断线行）。

### 修复方向 / Fix direction

复制改走 ADD_NODE 的**快照形**（undo 恢复同款：快照随件携带 signalName / bandTypes
全量），或补一个 SET_SIGNAL_NAME op 进数据 op 清单。前者零协议面、顺带把逐槽
SET_PIN_TYPE 也收编进快照一体，推荐。

### 状态 / Status

🔶 待办（2026-12-05 复制冲刷修复时顺带发现；停住栈草稿收编改号 46。不影响断线症状，
可随下个复制面批次收）。

## 47. 私有读方取到上游标签却连不上（展示面与连接门两源分叉）——已修

范围 / Scope：读方（BUS_IN / PRIVATE_IN）出脚的取型两源——展示面（`NodeRenderer` /
`NodeWireRenderer` / `EditPanel` 的 `PinType.effective`）与连接门
（`NodeGraph.pinDomainsMatch`）；`SignalBusPort` 声明读口。

### 症状 / Symptom

私有信号输入（PRIVATE_IN）的引脚已显示上游发布方的类型标签（徽标/引脚文本随声明切换，
即「取到上游标签」），从它拖线连出却被拒（落线无声消失，即「无法连接」）。同图与跨图
发布方皆可复现；BUS_IN 面同机制（其灰槽由宿主 tick 频段收敛点亮，窗口更小）。

### 机制 / Mechanism

展示面取 `effective(本地声明, SignalBus 频道定义)`——上游发布方的声明经
`setPrivateType` / `setBandTypes` 进定义表（私有频道再经 `PrivateChannelTypePacket`
同步客户端），标签随定义亮起；连接门 `pinDomainsMatch` 只看 `outputType()`（本地
`bandTypes` 声明表），新读方本地槽恒 EMPTY → `f != EMPTY` 拒线。同族既有面：BUS_IN
的宿主 tick 频段收敛（`convergeBusInBands`）会把定义写进读方槽位，**PRIVATE_IN 没有
对应收敛**——「标签亮、门拒」的分叉由此常驻。停住栈一轮修复（`be9099e2`）只补了
**同图发布方**点亮，跨图（定义经包面回灌、发布方不在本图）不覆盖。

### 修复（2026-12-05，`f6d9eb4d`）/ Fix

落线时把「上游点亮」落进本地槽（`NodeGraph.lightReaderFromUpstream`，先于连接门与
连接即声明）：① **频道定义**（`SignalBusPort` 新增 `privateType` / `bandType` 声明读口
——与徽标同源，按线程作用域读各自键空间：客户端读包同步的本地定义、服务端读求值器
写入的权威定义；频段读口**不套 FLOAT 缺省**——缺省是读取侧降级不是声明，暗源拒接
定案以「无声明」为准）；② **同图发布方声明**（定义未回灌窗口的补充）。两源皆空保持
灰、照旧拒接（`BandAutoDeclareTest` 定案原样）。标签与连接门从此读同一份声明——
「标签 ⟺ 可连接」按构造成立。锚 `PrivateReaderConnectTest` 6 例（暗源拒 / 已声明连 /
定义点亮连出 / 同图发布方点亮 / 显式频段条目点亮 / 未声明频段保持灰）。

**第二症状与修复（2026-12-05 实机复验，`aceb6940`）**：PRIVATE_IN 徽标要等首次连线
判定才变（BUS 面无此症）——病灶在**定义发布面不对称**：BUS 声明经手势层
`syncBusBands` 乐观写 `setBandTypes` 即刻进客户端定义表，私有声明只挂 `BusEval`
**求值写**，编辑期（未求值）与重载后读方徽标恒灰。修 = 发布方声明落地即刻发布频道
定义（「本端声明就是频道定义」）：连接即声明（`autoDeclareChannelSlot`）、手动改型
（`setPrivatePinType`）、摘线回灰（`disconnectChannelSlot`，「无线即空」随定义走）、
注册（`BusChannelHelper` 私有分支「注册即定义」，与 BUS 前科同款）四处经端口写；
客户端镜像落客户端键空间（徽标即刻亮）、服务端落权威键空间随版本戳广播；冲突节点
不算定义。展示/门代码零改动。锚 +4（声明即刻发布且徽标亮 / 摘线清定义 / 芯片改型
同发布 / 冲突不定义）。

### 残余 / Residual

- ~~跨图读方不随扫~~ → **已收**（2026-12-05 `3933fa08` + `e433ba3d` + `f9cb92b3`）：
  落线全跟随 + clientTick 戳增量镜像 + **改型重绑剪线**（`applyReaderSlotType`——「类型
  合法性优先于保线」，裁线后下游读默认值即清值；实机报出「改型不裁线不清值」后收口）
  + **服务端 `convergePrivateInTypes`**（条目 47 一直挂着的「对应收敛」落地，两侧同内核）。
  余留：BUS 面逐频段类型随 `BusBandSyncPacket` 收敛（未单测本口）。
- BUS 面展示缺省（无声明条目时徽标按 FLOAT 显）与门（拒）的分叉仍在展示侧——展示面
  整改另议，暗源定案不动。

### 状态 / Status

✅ 已修（2026-12-05 五笔：`f6d9eb4d` 连接面 + `aceb6940` 定义发布面 + `716794b2` 读方
镜像 + `3933fa08`/`e433ba3d` 跨图跟随（落线全跟随 + 戳增量镜像）；PrivateReaderConnectTest 19 锚 + BandAutoDeclareTest 21 锚
原样，全量 1634 绿）。实机复验：同图往复链**全过**；跨图改型面**已过**（同轮实机闸：跨方块跟随/改型裁线清值/v3 改空归零）。

## 48. 信号探针在无值/拓扑变化时显示「---」（展示困惑，不影响求值）

范围 / Scope：`NodeCharts.renderDebugProbeChart`（DEBUG_PROBE 读数/趋势图）、
`GraphEditor.clientTick` 的探针采样、`GraphHost.broadcastEvalSnapshot` 的差分门、
`SchematicCompute` 的 ChunkWatch 首帧兜底。

### 症状 / Symptom

2026-12-05 首次登记，2026-12-25 实机确认复现步骤。让「常量 → 信号探针」持续运行，保存并退出世界，再进入同一世界。保持输入和接线不变，探针可能一直显示「---」（更新显示文案后为「暂无采样」），直到输入变化。只关闭再打开编辑器会保留客户端区块缓存，不能覆盖这个场景。

### 机制 / Mechanism

NeoForge 的 `ChunkWatchEvent.Watch` 只表示区块已排队。此时补发快照，客户端可能还找不到方块实体，`ClientboundGraphEvalPacket` 会丢弃该包。如果首次求值发生在区块排队期间，常规广播也会跳过正在等待区块的玩家。之后 `sameContent` 判定恒定值未变，客户端就一直缺少首次读数。服务端求值和实际输出不受影响。

### 触发条件 / Trigger

- 运行中重进世界，区块发送前服务端已经产生了快照，之后信号保持不变。
- 停机时进入区块，再启动设备。若首次求值结果与停机前相同，沿用旧广播记录会跳过首次发送。
- 整图替换会清空节点上的临时采样历史，旧界面在下一次采样前显示「---」。
- 如果当前快照缺少节点、封装子图或引脚，原先的 `get` / `getSub` 会返回默认值 0，导致趋势图多出并不存在的零值。
- 停机后客户端可能仍持有上次快照，继续采样会把旧值画成实时曲线。

### 状态 / Status

✅ 展示问题已解决（1.3.0 WIP，2026-12-25）。主图与封装子图只采集实际存在的输出，真实零值照常记录。停机或快照缺项时暂停采样，有可用读数则标注「上次采样」，没有则显示「暂无采样」。整图替换后，首个 tick 前可直接显示缓存值，双击冻结会保留该读数。回归测试见 `GraphChartEditorTest`。

✅ 首次读数同步已修复，单客户端复测通过（2026-12-25）。在 `ChunkWatchEvent.Sent` 中紧随区块包，只向该玩家补发运行中宿主的有效快照。若此时还没有快照，由首次求值广播。设备停机后重新启动时，服务端清除旧的广播记录，首个结果即使同值也会发送一次。后续仍只广播变化，不增加定时重发或整图同步。回归测试见 `HostTickOrchestrationTest` 和 `HostGraphSuiteTest`。

**实机复测**：分别用常量 10 和 0，保持设备运行并保存退出，重新进入同一世界。直接打开图，确认探针自行显示 `10.000` 或 `0.000`，无需改值或重连。另测停机时重进世界，再启动设备，确认同值恢复。停机且没有历史时显示「暂无采样」符合预期。历史曲线不跨存档保留。

> **编号说明（2026-12-05 合并对账）**：44/45 = 公式检查线登记、治本批重做线收口；46–48 = 治本批重做线登记（复制冲刷 / 私有读方 / 探针）；49–52 = 设置面板抛光线登记（原 46–49，合并 `csc-remap-redo` 时避让重号改号，提交历史里的旧号按此映射读）。汇总表 43 号「GraphSidebar 深双向耦合治理」是既有形态——只有汇总行、无正文段。
> Numbering note (2026-12-05 merge reconciliation): 44/45 are the formula-check line's
> registrations, closed out by the 治本批 redo line; 46–48 are the redo line's; 49–52 are the
> settings-polish line's former 46–49, renumbered on this merge to dodge the collision — read
> historical commits through this mapping. Summary row 43 has no body section (pre-existing).

## 49. 系统主题收编残余面（方块界面 / 显示器编辑器 / 写死色家族）

- 机制：2026-12-05 抛光线的收编批（侧栏 / 像素 / NBS / 图编辑器其余界面）按「框架色收，内容色不收」
  落地，未动的面有五族：① 方块界面（便携终端 / 音响 / 功放）与显示器编辑器的写死框架色（雷达已随 2026-12-05 block-visual-settings 线收编：新面板全走 `EditorTheme` 角色，旧画布工具栏同时退役；其世界渲染色属内容色）
  （它们读界面色槽的部分已自动跟种子，写死的部分不跟）；② `NodeRenderer.CT/CD` 常量；③ `§e` / `§7`
  等格式码文字（侧栏文件名、像素编辑器、书签面板、GraphEditor）——这是文字语义不是配色，收编要换成
  语义化标记而非调色；④ 性能监视器数据可视化色（柱条、帧率阶梯）——按内容色口径不随种子，缺的是显式
  定调；⑤ `EditBox` / `ColorPickerWidget` / `MultiLineEditBox` 控件自带的写死颜色。
- 2026-12-12 更新：显示器侧栏线退役了显示器编辑器的居中设置弹窗与自绘顶栏，新增的工具页与屏幕设置页
  全走 `EditorTheme` 角色；本条对显示器编辑器余下的面是显示画布网格与图层行的写死色（偏内容色，收编时
  逐面判）。
- 修复方向：逐面按同款回潮锁收编（退役字面量 + 实时取色源码锚）；格式码文字单独一批做语义化；
  数据可视化色只补「显式内容色」声明，不进种子派生。
- 状态：🔶 暂缓（2026-12-05 抛光线登记；默认外观不受影响，换种子时这些面保持原色）。
/ Deferred: five families stay outside the seed theme — block screens (radar chrome now uses theme roles since 2026-12-05) & the monitor editor's
  hard-coded chrome, NodeRenderer's CT/CD constants, format-code text (a semantics problem, not a
  palette one), the perf monitor's data-visualisation colours (content by the established rule), and
  the EditBox / ColorPickerWidget / MultiLineEditBox built-ins. Monitor update 2026-12-12: the monitor editor's centred settings popup and self-drawn top bar
  are retired and the new sidebar pages use theme roles; what remains there is the display
  canvas grid and the layer rows.

## 50. 侧栏与设置套件两份动效助手

✅ 已解决（1.3.0 WIP，2026-12-25）。`GraphSidebar` 与设置面板共用 `EditorSettingsMotion` 的 170ms 三次缓出曲线。系统时钟回拨时，侧栏浮窗仍直接就位。回归测试见 `EditorSettingsMotionTest`。
/ Sidebar flyouts and settings now share one 170 ms cubic ease-out curve. Flyouts still settle immediately if the clock rolls back.

## 51. lang 里 `gui.create_schematic_compute.back` 键重复定义

✅ 已解决（1.3.0 WIP，2026-12-25）。`en_us.json` 与 `zh_cn.json` 中的 `back` 和 `perfbench.lod_off` 各保留一份，生效译文不变。`LangKeyUniquenessTest` 在解析时逐键检查，防止重复定义被覆盖而漏检。
/ Both languages keep one entry each for `back` and `perfbench.lod_off`, preserving the original translations. A streaming test detects duplicate keys before they can overwrite each other.

## 52. `javadoc` 任务在 main 基线上原有 5 处错误

✅ 已解决（1.3.0 WIP，2026-12-25）。原登记来自全树检查。自 `36b66000` 起，Gradle 的 `javadoc` 任务只覆盖 `api/**`。用 JDK 21 单独复查这三类的注释，发现 `AbstractGraphScreen.sendOp` 中两处 `<1 RTT` 被误读为 HTML，已用 `{@code ...}` 包裹。同时为 `FormulaAst` 与 `FormulaParser` 的公共 record 补齐 21 个 `@param` 说明。未调整构建范围。
/ The Gradle task already targets only the public API. A separate JDK 21 check identified two malformed HTML fragments in `AbstractGraphScreen` and 21 missing record parameter descriptions in the formula classes. Both were corrected.

## 53. 显示器显示布局周边的零散死代码（原有）

✅ 已解决（1.3.0 WIP，2026-12-25）。移除两种语言的旧标签页键 `monitor.block_screen`、`monitor.hud`，删除 `GeometryConstants.MONITOR_TOOLBAR_H`、`MonitorDisplayEditor` 的两个闲置双击字段和两类中的无用导入。`MonitorScreen` 仍负责双击打开像素编辑器。`MonitorSidebarWiringTest` 检查旧键不会再次出现。
/ Removed two obsolete monitor translations per language, the old toolbar height, two unused fields and unused imports. Double-click handling remains in `MonitorScreen`.

## 54. 封装子图建点时节点 ID 映射错误并崩溃

**症状与触发条件**　在蓝图编辑器中进入封装子图，新建或从节点库拖入节点。父封装和子节点分别在两张图中编号，两者都可以是 `1`。当服务端给子节点分配另一个 ID 时，客户端可能在下一帧崩溃。

**原因**　编辑器按当前画布和裸 ID 处理建点回执，错误地将同号父封装替换成了普通子节点。普通节点没有子图，`GraphEditor.renderBg` 读取空图的 `graphGeneration` 时抛出异常。快速切图时，迟到的回执还可能改到另一张图的同号节点。

**修复与验证**　✅ 已解决，单客户端复测通过（2026-12-25）。客户端记录每次请求所属的图和本地编号。若目标编号仍被下一个临时节点占用，先等它释放。复制、延迟发送的参数和连线、撤销与重做都沿用原图。整图同步后重新查找父封装，若父封装已删除则退出该层。连续撤销父封装和子节点后再重做时，会恢复子图并保留已分配的编号。此场景由自动化测试覆盖。用例见 `SubGraphNodeAckTest`、`GraphCopyAckTest` 和 `EncapSubGraphExpandSyncTest`。

**实机复测**　在封装子图内连续拖入常量和信号探针，修改常量并连线。切回主图后撤销、重做，再进入子图，确认父封装仍在，节点、参数和连线都在原图。重进世界后读数的复测步骤见「信号探针在无值/拓扑变化时显示『---』」。

/ A child can share its parent's numeric ID. The editor now applies add replies, copies and history to the original graph and keeps the parent bound to the live encapsulation. Automated checks cover rapid drops and delayed replies. Single-client retesting passed.

## 55. 子图里的封装输入和输出刚添加就消失

**复现**　在之前没有封装接口的蓝图计算机中创建封装，进入子图，分别放入封装输入和输出。节点短暂出现，收到服务端拒绝回执后消失。日志中可见 `nodeType=encap_input not admitted` 或 `nodeType=encap_output not admitted`。

**原因**　菜单允许在子图放置接口，服务端建点和文件导入却仍按主图名单检查。旧存档中已有同类接口时，装载普查可能让这类节点通过检查，掩盖问题。被拒绝的请求没有写入服务端图，更新后需重新放置。

**修复与验证**　✅ 已解决，单客户端复测通过（2026-12-25）。服务端核实父节点是封装后，允许在子图新建、复制、恢复和导入两种接口。主图仍禁止这两种节点。接口顺序改变时，外部连线按稳定引脚 ID 更新。测试见 `SubGraphNodeAckTest`、`GraphCopyAckTest`、`NodeAdmissionGateTest` 和 `GraphImportLandingTest`。

**实机复测**　在新蓝图的空封装里添加一对输入和输出并连线。返回主图，确认两侧各有一个引脚。保存退出并重进世界，确认两个节点和连线仍在。

## 56. 普通图 GUI 多人协作时远端动作刷新不连贯

**症状与复测场景**　两名玩家通过普通图编辑器打开同一张图。一人连续移动光标、拖出连线，另一人在 60 和 120 FPS 下观察远端光标和连线端点是否跳动或脱节。

**原因**　旧版约每 120 ms 上报一次光标，拖动预览约每 100 ms 一次。光标按固定帧数插值，拖线端点直接使用最新包，节点和显示组件的平滑时长也随帧率变化。

**修复与状态**　✅ 已解决，双客户端复测通过（1.3.0 WIP，2026-12-26）。普通图与显示布局在输入处理后采样，每秒最多 24 次。光标和拖线端点共用同一个插值位置，节点、批注移动与缩放、显示组件拖动按经过时间逐帧绘制。选区、软锁和拖线结束立即更新，松手后的坐标以服务端为准。大选区按[拖动临场流的预算](packet-flood-rate-limit-plan.md)降频与轮转。参见[多人协作设计](collab-plan.md)。

**复测**　两人打开同一张图，接收端分别用 60 和 120 FPS。连续拖线并松手，移动单节点和批注、调整批注大小，再拖动显示组件。按住停顿一秒后继续，观察是否回弹。检查切换子图或显示布局时指针不会跨画布滑动，两个模式的选区互不误锁。超过 512 个节点的选区应分批跟上，松手后对齐最终位置。

## 57. 普通图 GUI 多人协作的远端十字光标更换

**原有表现**　普通图和显示布局分别用两条色线绘制队友的十字光标。

**修复与状态**　✅ 已解决，双客户端复测通过（1.3.0 WIP，2026-12-26）。两种模式共用 `ArPanelCursor.drawPeer`，箭头沿用 AR 旁观端的 14 像素无尾圆角三角形，底边内凹。玩家姓名沿用原配色，箭头尖端对准原十字中心。本机系统鼠标保持不变。

**复测**　与「普通图 GUI 多人协作时远端动作刷新不连贯」一同复测。检查不同 GUI 缩放下箭头尖端与拖线端点是否对齐，切换显示布局后玩家标识是否清晰，光标是否仍在工具栏和弹窗下方。
