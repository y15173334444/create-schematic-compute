# ADR-0004 公式求值走 Rust FFI，Java 解释器保留为无 native 兜底

- **状态**：Accepted（2026-11-14 拍板；R1–R4 全落地）
- **决策时点**：`docs/rust-backend-exploration.md` §六「拍板记录」；性能线的后续判定见 [`../rust-backend-optimization.md`](../rust-backend-optimization.md)
- **影响面**：`native/formula-core`（含 `src/ffi.rs`、`src/bridge.rs`、`src/fdlibm.rs`）、`graph/FormulaEval`、`graph/FormulaBatchCoordinator`、`graph/FormulaNative*`、`build.gradle`（`buildNative`）

## 背景

FORMULA 节点的求值原本由 Java 解释器承担。实测（弹道反解真脚本，生产形态，含 env 重建与逐输出求值）：

- 时间：**15.2–15.5 ms/eval**
- 分配：**52 MB/eval**

20 ms 预算下只够 **1.3 evals/tick**。分配压力来自每语句就地初始化表达式栈缓冲，不是「Java 慢」这种笼统原因——这一点决定了优化方向必须是换执行体，而不是调 JVM 参数。

## 决策

**求值走 Rust 原生库，Java 解释器完整保留。**

- `native/formula-core`：无原生库链接、离线可构建；依赖只有两个 crate —— `libm 0.2`（运行时数学）与 `jni 0.21`（只用于 `ffi.rs` 的导出面，JVM 符号由加载方提供）。Java 侧负责 AST/RPN → 定宽 `Tok` 字节码，Rust 侧解码执行。
- **FFI 用手写 JNI**，不用 Panama FFM。
- **数学函数双轨**：`sin`/`cos`/`log`/`log10` 用仓内 `src/fdlibm.rs`（逐行对译 Java `StrictMath` 的 fdlibm 5.3 实现，因为 `libm` crate 属 musl 血统、在这四个函数上有 ~1 ulp 偏差，会在弹道类迭代里放大）；其余函数（`asin`/`acos`/`atan2`/`exp`/`sinh`/`cosh`/`pow`/`tan`）直接用 `libm` crate。两者共同保证全逐位对拍且跨平台确定。
- **Java 解释器不删**：加载失败 / ABI 版本不匹配 / 平台无原生库 → `FormulaNative.AVAILABLE=false`，自动降级回 Java 路径，功能不损。两条路径由对拍测试网锁定**同一语义（逐位）**。

## 备选方案与被否原因

- **Panama FFM**（初选，经事实核查推翻）：Java 21 的 FFM 仍是 **preview**（JEP 442，final 在 Java 22/JEP 454）。`--enable-preview` 必须由玩家加 JVM 参数，模组无法从内部注入；而 preview 编译的类文件标记会污染整个 jar，导致其余用户直接 `UnsupportedClassVersionError`。「普遍装了 Java 21」≠「FFM 可用」。JNI 零用户侧要求，且在每 tick 数次 downcall 的粒度下两者开销差异可忽略。
- **继续优化 Java 解释器**：分配热点与解释器派发是结构性的，压不动到 3× 量级；且 JIT 决定了收益上限不可控。
- **全量替换、删掉 Java 解释器**：被否——无 cargo 的构建机、陌生 CPU 架构、原生库被安全软件拦截都会让模组直接不可用。降级路径是可用性底线。
- **用系统 libm / msvcrt**：被否——与 `StrictMath` 不逐位一致（弱归约差异），会破坏「两条路径语义相同」这一验收面。

## 后果（契约）

- **未发版形态不写兼容**：wire format v3、ABI 2、错误码表不动；优化只动 native 内存形态与求值策略。
- **逐位语义不变是唯一验收面**：`cargo test --test parity`（`native/formula-core/tests/parity.rs`，无 `cargo parity` 别名）+ gradle 对拍网全绿是每批门槛；不改浮点运算顺序、不做可能改舍入的代数变换（含 pow→mul）。
- **绝不 panic 跨 FFI**：release profile `panic = "abort"`，panic 即 JNI 调用内进程崩溃，视同崩溃级缺陷；非法输入一律负错误码（-1 会话 / -2 程序 id / -3 缓冲尺寸 / -4 carrier 解码 / -5 字节码解码）。
- **`unsafe` 纪律**：仅限认证后的栈/槽位访问，逐处注明认证依据；认证函数本身零 unsafe。
- **构建必须降级而非失败**：cargo 不在 PATH 时 `buildNative` warn 跳过、绝不 fail 构建；原生库按 `natives/<os>-<arch>/` 打进 jar，运行时从 classpath 提取到 tmpdir（尺寸 + CRC32 校验后复用）。
- **会话生命周期**：懒建 + `ServerStoppingEvent` 销毁；程序缓存按脚本文本去重、不做引用计数（MB 级上界，实测不可见；重评触发条件 = 实机出现 native 端内存压力）。
- **收益**：收口后 5.27–5.32 ms/eval（≈3× Java），分配 52 MB → ~0.5–0.8 KB/eval（读数出处：`../rust-backend-exploration.md` §R4 性能验收 / `../rust-backend-optimization.md` §一）。**这些是 2026-11 的读数，引用前按 ADR-0006 的口径复测。**

## 已实测否决的杠杆（不重开）

| 杠杆 | 结论 |
|---|---|
| `target-cpu=x86-64-v3`（AVX2） | 劣化，保持默认基线 |
| 常量折叠 / 外提 | 上限 3.2%，不立项 |
| Tok 16B→8B 常量池化（L2） | 同窗交错实测未达 +3%，全退 |
| PGO | 本机工具链无 `profiler_builtins`，关闭 |
| direct ByteBuffer | 时间增益 ~3%，读数重叠，不切 |
| 程序缓存引用计数 | 节省在 MB 级上界下不可见 |

**判定口径同样重要**：跨二进制 A/B 被布局噪声淹没（±25%），跨时段先后对比被负载漂移伪造（±30%）——可靠口径只有**同一 binary、同一时间窗、交错采样**。详见 `../rust-backend-optimization.md` §五.0。

## 验证锚

- `native/formula-core/src/ffi.rs`（**10** 个 JNI 导出：`sessionCreate`/`sessionDestroy`/`programUpload`/`programRelease`/`exec`/`tickBatch`/`allocNodeSlot`/`clearNodeSlot`/`nodeSlotFirstLoopK`/`abiVersion`）、`src/bridge.rs`（格式契约 = 模块头注释）、`src/fdlibm.rs`（StrictMath 逐位对齐的四函数移植）
- `bench/java/FormulaFaceBench`（JNI 四面基准，脱离 gradle 直跑）
- `docs/rust-backend-exploration.md` §六 拍板记录、§四 桥接契约
