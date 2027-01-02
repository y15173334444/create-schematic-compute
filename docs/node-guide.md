# 节点指南（全节点参考）— Node Guide Reference

> 状态：审阅稿（内容同时写入 `en_us.json` / `zh_cn.json` 的 `gui.create_schematic_compute.guide.<TYPE>` 键，设置 → 节点指南面板读取同一份文案）。
> 本文由 `.workbuddy/guide-build` 流水线从 lang 键生成；节点名、引脚/参数数量来自 `graph/NodeType.java`。中英双语，中文为主。

## 通用约定 / Conventions

- 求值仅发生在服务端，每个游戏 tick（20 Hz）一次；所有数值为 32 位浮点，未连线输入按 0。 / Evaluation runs only on the server, once per game tick (20 Hz); all values are 32-bit floats and unwired inputs read 0.
- 布尔真值约定：除 BOOL（阈值 >0）外，一律 `> 0.5` 判高。 / Boolean truth: every node judges high at `> 0.5`, except BOOL which uses `> 0`.
- 一根向量线传递 X、Y、Z 三个分量。未接线的向量输入按零向量处理。用[向量合成与拆分](#103-向量合成--vec3-join)在向量和三路数值之间转换。 / One vector wire carries X, Y and Z. An unwired vector input reads as the zero vector. Use [Vec3 Join and Split](#103-向量合成--vec3-join) to convert between a vector and three numbers.
- 展开节点可编辑数值参数。多数数值参数还带有输入引脚，接线时以线上的值为准。 / Expand a node to edit its numeric parameters. Most have an input pin where a wire can override the manual value.
- 角度单位：全模组统一为「度」。 / Angles: degrees throughout.
- 引脚的 i18n 标签与节点名分别来自 `pin.*` / `node.*` lang 键；`guide.*` 键只承载本说明。 / Pin labels and node names come from the `pin.*` / `node.*` lang keys; `guide.*` keys carry only this copy.

## 审校注意 / Review notes

> 以下条目由代码调研标出，撰写文案时已按代码口径处理，仍有待人工复核或后续修复：
> - BOOL 真值阈值为「>0」与 README 旧表述「>0.5」不符，以代码为准；其它布尔判定一律 >0.5。
> - FUSE 输出两拍脉冲，第二拍开始冷却。持续高电平下的触发间隔为 `cooldown + 1` 拍。
> - ENCODER 生产侧宿主此前漏接 setEncoderView 导致实机恒输出 0——已修复（齿轮箱构造器现注入编码器视图）。2026-09-13 复核发现仍有第二处漏洞：子图求值器不继承宿主注入，**封装内**的 ENCODER 依旧恒 0、运动指令静默丢失——已修复（子图求值器创建时继承 encoderView/commandSink/radarPos，`GearboxNodesEvalTest` 有回归用例）。
> - POSE_CONVERT 的旋转正方向 / A、B 坐标轴系对应未在代码中注释，文案只描述其数学变换。
> - ACCELERATION / VELOCITY 的分量正方向与量纲（blocks/tick 系 vs m/s）代码口径不一，以实机为准。
> - English: BOOL truth is `> 0` in code despite older README wording; FUSE re-fire interval measures cooldown+1; ENCODER previously read 0 in game because the gearbox never injected the encoder view — fixed by wiring `setEncoderView` in the constructor; a 2026-09-13 re-check found a second hole (sub-graph evaluators never inherited host injections, so encapsulated ENCODERs stayed at 0 and motion enqueues were silently dropped) — fixed by propagating encoderView/commandSink/radarPos into sub-evaluators with a regression test; POSE_CONVERT axis conventions are uncommented; ACCELERATION/VELOCITY units follow the build.

---

## 1. 常量 / Constant

- **枚举名 / Type**: `CONST` · 稳定 id: `const`
- **接口 / Interface**: 0 入 in → 1 出 out · 参数 params: `value`

**说明（中文）**

常量默认输出 1。展开后在「值」里输入数字，按回车确认。给「值」旁的小方块接线，数字框会隐藏，输出改用线上的数。删线后恢复手填值。例如手填 7.5，接入 12 时输出 12，删线后又输出 7.5。

**Description (English)**

A constant starts at 1. Expand it, type a number in Value and press Enter. Wiring the square beside Value hides the field and overrides the saved number. For example, set Value to 7.5 and wire in 12 to output 12. Remove the wire to get 7.5 back.

---

## 2. 红石输入 / Redstone Input

- **枚举名 / Type**: `REDSTONE_IN` · 稳定 id: `redstone_in`
- **接口 / Interface**: 0 入 in → 1 出 out

**说明（中文）**

红石输入从 Create 的红石链接网络读取同频信号，把 0 到 15 的强度送入图中。展开节点，依次点频率槽和快捷栏物品，选空格可清槽。物品不会消耗。两端的物品和左右顺序都要一致。把「信号」接到探针就能查看强度变化。

**Description (English)**

Redstone Input reads signal strength (0 to 15) from Create’s Redstone Link network. Expand the node, click a frequency slot and pick a hotbar item. This copies the item without consuming it. Pick an empty cell to clear the slot. Match both items in the same order at both ends. Connect signal to a probe to see changes over time.

---

## 3. 红石输出 / Redstone Output

- **枚举名 / Type**: `REDSTONE_OUT` · 稳定 id: `redstone_out`
- **接口 / Interface**: 1 入 in → 0 出 out

**说明（中文）**

红石输出把图中的数发往 Create 的红石链接网络，右侧没有输出引脚。输入先四舍五入，再限制在 0 到 15。接入 7.5 发出 8，接入 −3 和 18 分别发出 0 和 15。展开后点频率槽，从快捷栏选物品，选空格可清槽。两端的物品和左右顺序都要一致。

**Description (English)**

Redstone Output sends a graph value to Create’s Redstone Link network and has no output pin. It rounds the input, then limits the strength to 0 through 15. For example, 7.5 sends 8, −3 sends 0 and 18 sends 15. Expand the node, click a frequency slot and pick a hotbar item or an empty cell to clear it. Match both items in the same order at both ends.

---

## 4. 加法 / Add

- **枚举名 / Type**: `ADD` · 稳定 id: `add`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

加法：输出 A+B。任一输入非有限（NaN/+/-∞）时整体输出 0；结果溢出不再复查。适合信号叠加与偏置。

**Description (English)**

Addition: outputs A+B. If either input is non-finite (NaN/+/-∞) the whole result is 0; overflow of the sum is not re-checked. Use for summing or offsetting signals.

---

## 5. 减法 / Subtract

- **枚举名 / Type**: `SUB` · 稳定 id: `sub`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

减法：输出 A-B；任一输入非有限时输出 0。适合求差值与误差，如目标值减去当前值。

**Description (English)**

Subtraction: outputs A-B; non-finite inputs yield 0. Use for differences and error terms, e.g. target minus current.

---

## 6. 乘法 / Multiply

- **枚举名 / Type**: `MUL` · 稳定 id: `mul`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

乘法：输出 A*B；输入非有限时输出 0。适合增益与缩放系数——注意未接线的输入按 0 读取，缩放时别留空悬端口（*0 恒为 0）。

**Description (English)**

Multiplication: outputs A*B; non-finite inputs yield 0. Use for gain and scaling — note an unwired input reads 0, so never leave a port dangling when scaling.

---

## 7. 除法 / Divide

- **枚举名 / Type**: `DIV` · 稳定 id: `div`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

除法：输出 A÷B。除数为 0 或任一输入非有限时输出 0（不会产生 +/-∞/NaN）；极小但非零的除数仍可能令结果溢出。适合归一化与比例换算。

**Description (English)**

Division: outputs A÷B. A zero divisor or any non-finite input yields 0 (never +/-∞/NaN), though a tiny-but-finite divisor can still overflow the result. Use for normalising and ratios.

---

## 8. 模运算 / Modulo

- **枚举名 / Type**: `MOD` · 稳定 id: `mod`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

浮点取模：输出 A%B。除数为 0 或输入非有限时输出 0。结果的符号跟随被除数 A（如 -5 % 3 = -2），不是恒非负的数学模。适合做循环/环绕量或余数判断。

**Description (English)**

Floating-point modulo: outputs A%B; a zero divisor or non-finite inputs yield 0. The sign follows the dividend A (-5 % 3 = -2), so it is a remainder, not a true modulo. Use for wrapping or remainder checks.

---

## 9. 次幂/POW / Power (A^B)

- **枚举名 / Type**: `POW` · 稳定 id: `pow`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

幂运算：输出 |A|^B。底数先取绝对值，负底数开分数次幂不会产生 NaN；指数可为负（等价取倒数）。结果非有限时输出 0。适合多项式与反比类曲线。

**Description (English)**

Power: outputs |A|^B. The base is abs-ed first, so negative bases never produce NaN; a negative exponent means the reciprocal. Non-finite results collapse to 0. Polynomials and inverse curves.

---

## 10. 次方根/ROOT / Root (B-th Root of A)

- **枚举名 / Type**: `ROOT` · 稳定 id: `root`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

方根：输出 A 的 B 次方根，即 A^(1/B)。被开方数 A<0 或 B=0 时输出 0；B 可为负或小数。SQRT 是它 B=2 的特例节点。

**Description (English)**

Root: outputs the B-th root of A, i.e. A^(1/B). A negative radicand or B = 0 yields 0; B may be negative or fractional. SQRT is the B = 2 special case.

---

## 11. 绝对值/ABS / Absolute Value

- **枚举名 / Type**: `ABS` · 稳定 id: `abs`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

绝对值：输出输入的 |值|。无有限性预检，NaN 会原样传出。适合取幅度，或作为 SPLIT 的前级。

**Description (English)**

Absolute value: outputs |input| with no finiteness guard, so NaN passes through unchanged. Take magnitudes, e.g. ahead of SPLIT.

---

## 12. 比较路由/INTERP / Comparison Router (|A-B|)

- **枚举名 / Type**: `INTERP` · 稳定 id: `interp`
- **接口 / Interface**: 2 入 in → 2 出 out

**说明（中文）**

比较路由：把 |A-B| 只送给输入较大的一侧输出，另一侧输出 0——等价于 max(0, A-B) 与 max(0, B-A)。名字带 INTERP 但与「插值」无关。适合双向差值检测，如比较双引擎转速时超量只出现在偏高的一侧。

**Description (English)**

Comparison router: sends |A-B| to the output of whichever input is larger and 0 to the other — equivalent to max(0, A-B) and max(0, B-A). Despite the name it does not interpolate. Two-sided mismatch detection: the excess appears only on the higher side (e.g. comparing twin engine speeds).

---

## 13. 向上取整/CEIL / Ceil

- **枚举名 / Type**: `CEIL` · 稳定 id: `ceil`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

向上取整：输出不小于输入的最小整数，负数向正无穷（ceil(-1.2) = -1）。值存于浮点容器但恒为整数值。适合把刻数/格数向上取整。

**Description (English)**

Ceiling: outputs the smallest integer not below the input; negatives go toward +∞ (ceil(-1.2) = -1). Stored as float but always integral. Round ticks or cells up.

---

## 14. 向下取整/FLOOR / Floor

- **枚举名 / Type**: `FLOOR` · 稳定 id: `floor`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

向下取整：输出不大于输入的最大整数，负数向负无穷（floor(-1.2) = -2）。适合把数量向下取整。

**Description (English)**

Floor: outputs the largest integer not above the input; negatives go toward -∞ (floor(-1.2) = -2). Round quantities down.

---

## 15. 大于 / Greater Than

- **枚举名 / Type**: `GT` · 稳定 id: `gt`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

大于：A>B 时输出 1，否则 0。精确比较、无容差，半开区间（A=B → 0）；NaN 参与时恒判假。适合阈值触发。

**Description (English)**

Greater-than: outputs 1 when A>B, else 0. Exact, no tolerance, half-open (A=B → 0); NaN never compares true. Threshold triggers.

---

## 16. 小于 / Less Than

- **枚举名 / Type**: `LT` · 稳定 id: `lt`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

小于：A<B 时输出 1，否则 0。规则与大于相同（无容差）。适合下限触发。

**Description (English)**

Less-than: outputs 1 when A<B, else 0, with the same exact semantics as greater-than. Lower-bound triggers.

---

## 17. 等于 / Equals

- **枚举名 / Type**: `EQ` · 稳定 id: `eq`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

等于：|A-B| < 0.01 时输出 1，否则 0——带 +/-0.01 的绝对容差。注意 FORMULA 语言内 `==` 的容差是 1e-6，与本节点不同。适合状态判定与对齐检测。

**Description (English)**

Equal: outputs 1 when |A-B| < 0.01 — an absolute +/-0.01 tolerance. Note FORMULA's `==` uses a 1e-6 tolerance instead. State checks and alignment detection.

---

## 18. 大于等于 / Greater Than or Equal

- **枚举名 / Type**: `GE` · 稳定 id: `ge`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

大于等于：A>=B 时输出 1，闭区间（A=B → 1）。适合含边界的阈值判断。

**Description (English)**

Greater-or-equal: outputs 1 when A>=B; closed, so A=B → 1. Thresholds that include the bound.

---

## 19. 小于等于 / Less Than or Equal

- **枚举名 / Type**: `LE` · 稳定 id: `le`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

小于等于：A<=B 时输出 1，闭区间（A=B → 1）。适合含边界的下限判断。

**Description (English)**

Less-or-equal: outputs 1 when A<=B; closed, so A=B → 1. Bounds that include the edge.

---

## 20. PID 控制器/PID / PID Controller

- **枚举名 / Type**: `PID` · 稳定 id: `pid`
- **接口 / Interface**: 2 入 in → 1 出 out · 参数 params: `kp, ki, kd, scale, ilimit, deadband`

**说明（中文）**

闭环 PID 控制器：sp 为目标值、pv 为当前值，输出控制量 ctrl = (kp*err + 积分项 + kd*微分项)*scale。积分死区 deadband（默认 0.001）：|err|<=deadband 时积分保持（不增长也不清除），|err|>deadband 时正常积分；积分贡献钳在 +/-ilimit（抗饱和），输出本身不限幅。kp/ki/kd/scale/ilimit/deadband 均可展开编辑或连线覆盖，默认 1/0.1/0.05/1/3/0.001。性能参考（2026-09 实测）：稳态求值为 O(节点数)，巨量普通节点同跑每 tick 仍 <1ms，8 路 PID 同跑属舒适区——无需刻意压缩 PID 数量。

**Description (English)**

Closed-loop PID controller: sp is the setpoint and pv the measured value, producing ctrl = (kp*err + integral + kd*derivative)*scale. Integral deadband (default 0.001): when |err| <= deadband the integral holds (neither grows nor clears); outside it integrates normally. The integral contribution is clamped to +/-ilimit (anti-windup); the output itself is not clamped. kp/ki/kd/scale/ilimit/deadband are editable and wire-overridable (defaults 1/0.1/0.05/1/3/0.001). Performance note (measured 2026-09): steady-state evaluation is O(node count); graphs with huge numbers of plain nodes still stay under 1 ms per tick and 8 simultaneous PIDs are comfortably within budget — there is no need to ration PIDs.

---

## 21. 动力 PID/PID_POWER / Power PID

- **枚举名 / Type**: `PID_POWER` · 稳定 id: `pid_power`
- **接口 / Interface**: 3 入 in → 1 出 out · 参数 params: `kp, ki, kd, ilimit, deadband`

**说明（中文）**

带基准功率的动力 PID：输出 power = base + kp*err + 积分项 + kd*微分项——base 作为前馈直加，不经增益也不限幅。无 scale 参数；sp/pv/base 任一非有限按 0 处理。积分死区 deadband（默认 0.001）：|err|<=deadband 时积分保持（不增长也不清除）。kp/ki/kd/ilimit/deadband 可编辑或连线覆盖，默认 2/0.05/3/3/0.001。适合直接生成动力类指令。

**Description (English)**

PID with a base-power feed-forward: power = base + kp*err + integral + kd*derivative, where base adds directly with no gain or limiting. There is no scale parameter; a non-finite sp/pv/base is treated as 0. Integral deadband (default 0.001): when |err| <= deadband the integral holds (neither grows nor clears). kp/ki/kd/ilimit/deadband are editable/wire-overridable (defaults 2/0.05/3/3/0.001). Drive-level power commands.

---

## 22. 限制/CLAMP / Clamp

- **枚举名 / Type**: `CLAMP` · 稳定 id: `clamp`
- **接口 / Interface**: 1 入 in → 1 出 out · 参数 params: `min, max`

**说明（中文）**

限幅：把输入限制到 [min, max]。min/max 默认 0，展开节点后可编辑或从上游接线覆盖。仅输入有 NaN 防护；若 min>max 结果会恒为 min，需自行保证 min<=max。适合给输出做安全限幅。

**Description (English)**

Clamp: bounds the input to [min, max]. Both bounds default to 0 and can be edited or wire-overridden after expanding the node. Only the value is NaN-guarded — if min > max the result sticks at min, so keep min <= max. Safety limiting of outputs.

---

## 23. 映射范围/MAP / Map Range

- **枚举名 / Type**: `MAP` · 稳定 id: `map`
- **接口 / Interface**: 1 入 in → 1 出 out · 参数 params: `in_min, in_max, out_min, out_max`

**说明（中文）**

范围映射：把 [in_min, in_max] 线性映射到 [out_min, out_max]。五路任一非有限 → 输出 0；输入区间等宽时直接输出 out_min；超出输入区间的值会线性外推，需要饱和请前置 CLAMP。适合传感器量程重映射。

**Description (English)**

Map: linearly remaps [in_min, in_max] onto [out_min, out_max]. A non-finite value on any of the five ports yields 0; a zero-width input range outputs out_min directly; out-of-range inputs extrapolate linearly (prepend CLAMP to saturate). Sensor range scaling.

---

## 24. 转速控制 / Speed Control

- **枚举名 / Type**: `SPEED_CTRL` · 稳定 id: `speed_ctrl`
- **接口 / Interface**: 2 入 in → 1 出 out · 参数 params: `rev`

**说明（中文）**

转速控制：Speed Proxy（转速代理控制器）图专用，把目标转速直接写到相邻的 Create 转速控制器。speed 为目标转速；dir 大于 0.5 时反转（对 speed 取反号），未接线的 dir 视为正转。编辑区「正转/反转」按钮与 dir 同号才反（两个都开 = 恢复正向）。其声明输出在编辑器中不渲染、不可连线——宿主每 tick 直接读取，并把转速钳制在 +/-256，只作用于相邻 6 面的控制器。

**Description (English)**

Speed control: available only inside a Speed Proxy graph; writes a target RPM straight to an adjacent Create Speed Controller. speed is the target; dir > 0.5 reverses the sign (an unwired dir reads forward). The Forward/Reverse button XORs with dir (both on = forward again). Its declared output is not rendered or wireable — the host reads it each tick, clamps to +/-256, and applies it to controllers on the six neighbouring faces.

---

## 25. 布尔 / Bool (Toggle)

- **枚举名 / Type**: `BOOL` · 稳定 id: `bool`
- **接口 / Interface**: 1 入 in → 1 出 out · 参数 params: `inverted`

**说明（中文）**

布尔规整：输入严格大于 0 时输出 1，否则 0——把任意浮点规整为 0/1 布尔流，负数判假。inverted 是整行开关（无连线引脚），开启后输出取反，可当「非门」用。

**Description (English)**

Boolean: quantises any float to 1/0 — truth is strictly > 0, so negative values read false. The inverted toggle is a row switch (no pin) that flips the output, handy as a NOT gate.

---

## 26. 闸门 / Gate

- **枚举名 / Type**: `GATE` · 稳定 id: `gate`
- **接口 / Interface**: 4 入 in → 1 出 out · 「当前状态」按钮 / Current button · `default` 仅用于兼容旧存档 / `default` is a legacy save field

**说明（中文）**

闸门默认关闭，输出 0。开启时原样传递值（val）。点击「当前状态」立即切换，停机时也能修改。重新运行或编译后保留开关状态，撤销删除会恢复节点快照中的状态。每拍按「开启」「关闭」「切换」的顺序检查，只执行第一个有效的控制，否则保持原状态。大于 0.5 才算高。「开启」和「关闭」在高电平时生效。「切换」只在由低变高时翻转，首拍就高或持续为高都不会触发。动力传感器主图不记录上一拍电平，请用「开启」和「关闭」。

**Description (English)**

A new gate is closed and outputs 0. When open, it passes val through unchanged. Click Current to switch it immediately, even while stopped. The state survives restarts and recompiles. Undoing a deletion restores the state in the node snapshot. Each tick checks Open, Close and Tog in order. The first active control wins. Otherwise the state holds. Open and Close act while high (above 0.5). Tog flips the gate only on a low-to-high transition. An initial or sustained high on Tog has no effect. Use Open and Close in the Kinetic Gauge’s main graph, which does not remember the previous Tog level.

---

## 27. 或门 / OR Gate

- **枚举名 / Type**: `OR` · 稳定 id: `or`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

或门：A 或 B 大于 0.5 时输出 1，否则 0。BOOL/比较节点的 1/0 输出可直接级联；NaN 判假。

**Description (English)**

OR: outputs 1 when either A or B exceeds 0.5, else 0. The 1/0 outputs of BOOL and comparisons cascade directly; NaN reads false.

---

## 28. 私有信号输入 / Private Signal Input

- **枚举名 / Type**: `PRIVATE_IN` · 稳定 id: `private_in`
- **接口 / Interface**: 0 入 in → 1 出 out

**说明（中文）**

展开节点，填入同一维度内「私有信号输出」的频道名（1–32 个字符），从右侧引脚接到下游。多个输入可以一起读同一频道。默认配色下，数值为金色，向量为品红色，音频为青色。灰色表示类型未定，需先在发送端接线。引脚类型、数值和向量只在本维度同步。音频按频道名跨维度共享，同名音源冲突时会静音。

**Description (English)**

Expand the node and enter the channel name (1–32 characters) of a Private Signal Output in this dimension. Wire the right pin to the next node. Several inputs can share a channel. By default, numbers are gold, vectors magenta and audio teal. If the pin is gray, wire the sender first to set the type. Pin types, numbers and vectors stay within one dimension. Audio uses the channel name across dimensions, so conflicting audio sources mute the channel.

---

## 29. 私有信号输出 / Private Signal Output

- **枚举名 / Type**: `PRIVATE_OUT` · 稳定 id: `private_out`
- **接口 / Interface**: 1 入 in → 0 出 out

**说明（中文）**

展开节点，填写频道名（1–32 个字符），留空不发送。把数值、向量或音频接到左侧引脚，接线决定类型。每个私有频道只传一路信号。同一维度内，只有先注册的同名私有信号输出能指定类型、写入数值或向量。音频按频道名跨维度共享。多个音源同时发往同名私有频道可能使这一路静音，请给每个音源取不同的频道名。

**Description (English)**

Expand the node and name the channel (1–32 characters). A blank name sends nothing. Connect a number, vector or audio source to the left pin. The wire sets the type. Each private channel carries one signal. Within a dimension, only the first Private Signal Output to register a name can set the type and write numbers or vectors. Audio uses the same channel names across dimensions. Two audio sources sending on the same private channel can mute it. Give each source a distinct channel name.

---

## 30. 总线输入/BUS_IN / Bus Input

- **枚举名 / Type**: `BUS_IN` · 稳定 id: `bus_in`
- **接口 / Interface**: 无固定引脚，每个频段 1 出 / No fixed pins, one output per band

**说明（中文）**

展开节点，填写同一维度内「总线输出」的频道名（1–32 个字符）。频段表由发送端定义，这里只读。从每行右侧引脚拉线，灰色行要等发送端接线后才能用。例如在 drive 频道，rpm 传转速，temp 传温度，axis 传向量，sound 传音频。频段表、数值和向量只在本维度同步。缺值时，数值读作 0，向量读作零向量。音频按频道名和频段名跨维度共享，冲突时只有对应频段静音。

**Description (English)**

Expand the node and enter the channel name (1–32 characters) of a Bus Output in this dimension. The sender defines the read-only band list. Wire from the right pin of each row. A gray row needs a wire at the sender first. On drive, for example, use rpm for speed, temp for temperature, axis for a vector and sound for audio. Band lists, numbers and vectors stay within one dimension. Missing numbers read as 0 and missing vectors as (0, 0, 0). Audio uses both channel and band names across dimensions. A conflict mutes only the affected audio band.

---

## 31. 总线输出/BUS_OUT / Bus Output

- **枚举名 / Type**: `BUS_OUT` · 稳定 id: `bus_out`
- **接口 / Interface**: 无固定引脚，每个频段 1 入 / No fixed pins, one input per band

**说明（中文）**

展开节点，填写频道名（1–32 个字符）。点 + 添加频段，每行起一个不同的名字（最多 16 个字符），每个频道最多 64 行。把信号源接到各行左侧，接线决定类型。同一条总线可以同时传数值、向量和音频。点 − 会删除末行及其连线。同一维度内，只有先注册的同名总线输出能定义频段和发送信号。两个音源若同时使用相同的频道名和频段名，即使分处不同维度，也可能使该频段静音。

**Description (English)**

Expand the node and name the channel (1–32 characters). Click + to add up to 64 bands. Give each a distinct name of up to 16 characters. Wire each source to the left pin of its row to set the type. One bus can carry numbers, vectors and audio together. Click − to remove the last row and its wires. In each dimension, only the first Bus Output to register a name can define its bands and transmit. If two audio sources use the same channel and band names, that band can fall silent even across dimensions.

---

## 32. 延时 / Delay

- **枚举名 / Type**: `DELAY` · 稳定 id: `delay`
- **接口 / Interface** 1 入 `in` → 1 出 `out` · 参数 / Parameter `ticks`

**说明（中文）**

每拍先输出队首的值，再存入本拍输入。新建时队列为空，首拍输出 0，随后连续输出第一个输入值，持续指定的拍数。填满后，输入原样延后指定拍数输出，包括负数和单拍脉冲。刻数 ticks 默认 10，可手填或接线覆盖，舍去小数后最少为 1。设为 3 时，依次输入 7、−2、5、0、0，得到 0、7、7、7、−2。

**Description (English)**

Each tick outputs the oldest value before storing the new input. An empty queue outputs 0 on the first tick, then outputs the first input for the specified number of ticks. Once full, it delays every value unchanged, including negatives and single-tick pulses. The Ticks setting defaults to 10. A wire overrides the manual setting. The value is truncated to an integer with a minimum of 1. At 3 ticks, inputs 7, −2, 5, 0, 0 produce 0, 7, 7, 7, −2.

---

## 33. 锁存器 / Latch

- **枚举名 / Type**: `LATCH` · 稳定 id: `latch`
- **接口 / Interface** 2 入 `S`, `R` → 1 出 `out` · 无参数引脚 / No parameter pins

**说明（中文）**

新建时处于复位状态。每拍检查 S 和 R，大于 0.5 算高。S 高时置位，输出 1。仅 R 高时复位，输出 0。两者都高时 S 优先，都低时保持原值。点击「当前状态」可手动切换，下一拍仍按 S 和 R 决定输出。停机时的选择会保留到下次运行。编辑、重新编译或撤销删除都会保留状态。default 仅为兼容旧存档保留，不能接线。

**Description (English)**

A new latch starts at 0. Each tick, inputs above 0.5 count as high. A high S sets the output to 1. A high R resets it to 0 when S is low. S wins if both are high. If both are low, the output stays unchanged. Click Current to toggle the state by hand. S and R take effect again on the next tick. Changes made while stopped carry over to the next run. The state survives edits, recompiles and undoing a deletion. The default slot is for old saves only and has no pin.

---

## 34. T 触发器 / T Flip-Flop

- **枚举名 / Type**: `T_FLIPFLOP` · 稳定 id: `t_flipflop`
- **接口 / Interface** 1 入 `in` → 1 出 `tog` · 无参数引脚 / No parameter pins

**说明（中文）**

新建时输出 0。首拍只记录输入电平，即使输入已高也不翻转。此后每次输入从 0.5 或以下升到大于 0.5，输出就在 0 和 1 之间切换一次。持续高电平不会重复触发。点击「当前状态」可手动切换，下次上升沿会再次翻转。停机时的选择会保留到下次运行。编辑、重新编译或撤销删除都会保留状态。default 仅为兼容旧存档保留，不能接线。

**Description (English)**

A new flip-flop starts at 0. Its first tick records the input level without toggling, even if the input is high. After that, each rise from 0.5 or less to more than 0.5 toggles the output between 0 and 1. Holding high causes no further toggles. Click Current to toggle by hand. The next rising edge toggles it again. Changes made while stopped carry over to the next run. The state survives edits, recompiles and undoing a deletion. The default slot is for old saves only and has no pin.

---

## 35. 脉冲延长 / Pulse Extender

- **枚举名 / Type**: `PULSE_EXTEND` · 稳定 id: `pulse_extend`
- **接口 / Interface** 1 入 `in` → 1 出 `pulse` · 参数 / Parameter `ticks`

**说明（中文）**

每当输入大于 0.5，本拍立即输出 1 并重新计时。保持时长包含最后一次输入为高的那一拍，计时结束后输出 0。刻数 ticks 默认 10，可手填或接线覆盖，舍去小数后最少为 1。设为 3 时，依次输入 1、0、1、0、0、0，得到 1、1、1、1、1、0。

**Description (English)**

Every tick with input above 0.5 sets the output to 1 and restarts the timer. The last high tick counts as the first tick of the hold. The output returns to 0 when the timer expires. The Ticks setting defaults to 10. A wire overrides the manual setting. The value is truncated to an integer with a minimum of 1. At 3 ticks, inputs 1, 0, 1, 0, 0, 0 produce 1, 1, 1, 1, 1, 0.

---

## 36. 循环 / Loop

- **枚举名 / Type**: `LOOP` · 稳定 id: `loop`
- **接口 / Interface** 1 入 `in` → 1 出 `clk` · 参数 / Parameters `count`, `interval`

**说明（中文）**

空闲时，输入从低变高就启动一轮循环。大于 0.5 算高，新建时首拍为高也会启动。每隔指定拍数，clk 输出一拍 1，达到指定次数后停止。触发拍计入第一个间隔。次数 count 设为 2、间隔 interval 设为 3 时，只有第 3、6 拍输出 1，其余拍输出 0。中途拉低不会打断循环，新的上升沿会被忽略。持续高电平不会启动下一轮。次数和间隔默认分别为 5 和 10，可手填或接线覆盖，舍去小数后最少为 1。

**Description (English)**

An idle loop starts on a rising edge. Inputs above 0.5 are high, and a new node also starts if its first input is high. Each interval ends with a one-tick pulse on clk until the pulse count is reached. The trigger tick counts toward the first interval. With Count 2 and Interval 3, clk outputs 1 on ticks 3 and 6 and 0 otherwise. A running loop ignores new edges and completes even if the input falls. Holding high does not start another run. Count defaults to 5 and Interval to 10. Wires override manual settings. Both values are truncated to integers with a minimum of 1.

---

## 37. 保险 / Safety Timer

- **枚举名 / Type**: `FUSE` · 稳定 id: `fuse`
- **接口 / Interface** 1 入 `in` → 1 出 `pulse` · 参数 / Parameter `cooldown`

**说明（中文）**

空闲时输入大于 0.5，立即连续输出两拍 1，即使输入随即变低也会发完。从脉冲的第二拍开始冷却，冷却期间忽略新触发。持续高电平每隔 cooldown + 1 拍自动触发一次。持续输入 1、冷却设为 5 时，第 1、2 拍输出 1，第 3 至 6 拍输出 0，第 7 拍再触发。冷却默认 40 拍，可手填或接线覆盖，舍去小数后最少为 1。

**Description (English)**

When the timer is idle, an input above 0.5 immediately starts a two-tick pulse. The pulse finishes even if the input drops. Cooldown starts on the second tick of the pulse and blocks new triggers. With the input held high, the period is cooldown + 1 ticks. With Cooldown set to 5, the output is 1 on ticks 1 and 2, then 0 on ticks 3 through 6. It fires again on tick 7. Cooldown defaults to 40 ticks. A wire overrides the manual setting. The value is truncated to an integer with a minimum of 1.

---

## 38. 保留N位小数/ROUND / Round (N Decimals)

- **枚举名 / Type**: `ROUND` · 稳定 id: `round`
- **接口 / Interface**: 1 入 in → 1 出 out · 参数 params: `decimals`

**说明（中文）**

将输入舍入到指定的小数位数。小数位 decimals 默认 2，可手填或接线覆盖。位数舍去小数部分，最少为 0。恰好居中时取较大的数，例如保留 0 位时，1.5 得到 2，−1.5 得到 −1。位数过大时结果可能失真，甚至变为 0。

**Description (English)**

Rounds the input to the specified number of decimal places. Decimals defaults to 2. A wire overrides the manual setting. The count is truncated to an integer with a minimum of 0. Ties go to the larger value. With 0 decimal places, 1.5 rounds to 2 and −1.5 rounds to −1. Very large counts can give inaccurate results or even 0.

---

## 39. 正弦/SIN / Sine

- **枚举名 / Type**: `SIN` · 稳定 id: `sin`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

正弦：输入角度（单位度），输出 [-1,1] 区间内的正弦值。非有限输入 → 0。

**Description (English)**

Sine: sine of the input angle in degrees, in [-1,1]. Non-finite inputs give 0.

---

## 40. 余弦/COS / Cosine

- **枚举名 / Type**: `COS` · 稳定 id: `cos`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

余弦：输入角度（度）→ 余弦值，约定与正弦相同。

**Description (English)**

Cosine: cosine of the input angle in degrees. Same convention as sine.

---

## 41. 正切/TAN / Tangent

- **枚举名 / Type**: `TAN` · 稳定 id: `tan`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

正切：输入角度（度）。+/-90度 等奇点附近没有保护，可能得到很大的值或 +/-∞（取决于 Java 双精度对该角度的表示）。非有限输入 → 0。

**Description (English)**

Tangent: tangent of the input angle in degrees. There is no guard near +/-90 degrees singularities — expect very large or +/-∞ values there; non-finite inputs give 0.

---

## 42. 反正弦/ASIN / Arc Sine

- **枚举名 / Type**: `ASIN` · 稳定 id: `asin`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

反正弦：输入比例值（须在 [-1,1] 内），输出角度，范围 [-90,90] 度。越界或非有限输入 → 0。

**Description (English)**

Arcsine: input a ratio within [-1,1] and get an angle in [-90,90] degrees. Out-of-range or non-finite inputs give 0.

---

## 43. 反余弦/ACOS / Arc Cosine

- **枚举名 / Type**: `ACOS` · 稳定 id: `acos`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

反余弦：输入 [-1,1] 内的比例值，输出 [0,180] 度的角度。越界或非有限输入 → 0。

**Description (English)**

Arccosine: input a ratio within [-1,1] and get an angle in [0,180] degrees. Otherwise 0.

---

## 44. 反正切2/ATAN2 / Arc Tangent 2

- **枚举名 / Type**: `ATAN2` · 稳定 id: `atan2`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

上方接 Y 分量，下方接 X 分量。方向角以 X 轴正方向为 0°，逆时针为正，范围为 [−180°, 180°]。Y 接 1、X 接 −1 时输出 135°，两根线对调后输出 −45°。任一输入为非有限数时输出 0。

**Description (English)**

Connect Y to the top input and X to the bottom. The angle ranges from −180° to 180° inclusive. It starts at 0° on the positive X axis and increases counterclockwise. Y = 1 and X = −1 give 135°. Swapping the wires gives −45°. If either input is non-finite, the output is 0.

---

## 45. 双曲正弦/SINH / Hyperbolic Sine

- **枚举名 / Type**: `SINH` · 稳定 id: `sinh`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

双曲正弦：输入输出均为原值——双曲函数没有周期，不做度→弧度换算。超大输入会溢出为 +/-∞。

**Description (English)**

Hyperbolic sine: raw value in, raw value out — hyperbolic functions are not periodic, so no degree conversion happens. Huge inputs can overflow to +/-∞.

---

## 46. 双曲余弦/COSH / Hyperbolic Cosine

- **枚举名 / Type**: `COSH` · 稳定 id: `cosh`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

双曲余弦：原值输入输出；有限输入的结果 >=1。超大输入可溢出为 ∞。

**Description (English)**

Hyperbolic cosine: raw in and out; results are >=1 while finite. Huge inputs can overflow to ∞.

---

## 47. 平方根/SQRT / Square Root

- **枚举名 / Type**: `SQRT` · 稳定 id: `sqrt`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

平方根：对 >=0 的输入输出 √x；负数或非有限输入 → 0。

**Description (English)**

Square root: √x for x >= 0; negative or non-finite inputs give 0.

---

## 48. 自然对数/LN / Natural Log

- **枚举名 / Type**: `LN` · 稳定 id: `ln`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

自然对数 ln：输入须 >0 才有值；<=0 或非有限输入 → 0。

**Description (English)**

Natural logarithm: defined only for x > 0; non-positive or non-finite inputs give 0.

---

## 49. 常用对数/LOG / Base-10 Log

- **枚举名 / Type**: `LOG` · 稳定 id: `log`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

常用对数（以 10 为底）：输入须 >0 才有值；<=0 或非有限输入 → 0。

**Description (English)**

Base-10 logarithm: defined only for x > 0; non-positive or non-finite inputs give 0.

---

## 50. 指数/EXP / Exponential

- **枚举名 / Type**: `EXP` · 稳定 id: `exp`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

指数函数 eˣ：非有限输入 → 0；较大的有限输入（约 >88.7）会溢出为 ∞（不钳制）。

**Description (English)**

Exponential eˣ: non-finite inputs give 0; large finite inputs (≳88.7) overflow to ∞, unclamped.

---

## 51. 正割/SEC / Secant

- **枚举名 / Type**: `SEC` · 稳定 id: `sec`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

正割（= 1/cos）：输入角度（度）。cos 接近 0 的奇点（+/-90度+/-k*180度，判定阈值 1e-12）或非有限输入 → 0。

**Description (English)**

Secant (1/cos): input in degrees. Near cos ~ 0 singularities (+/-90 degrees +/- k*180 degrees, threshold 1e-12) or non-finite inputs give 0.

---

## 52. 余割/CSC / Cosecant

- **枚举名 / Type**: `CSC` · 稳定 id: `csc`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

余割（= 1/sin）：输入角度（度）。sin 接近 0 的奇点（0度+/-k*180度，阈值 1e-12）或非有限输入 → 0。

**Description (English)**

Cosecant (1/sin): input in degrees. Near sin ~ 0 singularities (0 degrees +/- k*180 degrees, threshold 1e-12) or non-finite inputs give 0.

---

## 53. 余切/COT / Cotangent

- **枚举名 / Type**: `COT` · 稳定 id: `cot`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

余切（= 1/tan）：输入角度（度）。tan 接近 0 的奇点（0度+/-k*180度，阈值 1e-12）或非有限输入 → 0。

**Description (English)**

Cotangent (1/tan): input in degrees. Near tan ~ 0 singularities (0 degrees +/- k*180 degrees, threshold 1e-12) or non-finite inputs give 0.

---

## 54. 角度比对/A_DIFF / Angle Compare (A-B)

- **枚举名 / Type**: `ANGLE_UNWRAP` · 稳定 id: `angle_unwrap`
- **接口 / Interface**: 2 入 in → 1 出 out · 参数 params: `mode`

**说明（中文）**

每拍计算 A − B 的角度差，不累加。可在编辑区切换范围。默认的 +/-180 模式输出 [−180°, 180°] 内的最短有符号角差，正负 180° 都保留原符号。0~360 模式输出 [0°, 360°) 内的正向角差。A 接 359°、B 接 1° 时，两种模式分别输出 −2° 和 358°。

**Description (English)**

Computes A − B in degrees each tick without accumulating. Choose the range in the edit panel. The default +/-180 mode gives the shortest signed difference in [−180°, 180°], preserving the sign at either endpoint. The 0~360 mode gives the forward difference in [0°, 360°). With A = 359° and B = 1°, the two modes give −2° and 358° respectively.

---

## 55. 向量转角度/DIRECTION / Direction

- **枚举名 / Type**: `DIRECTION` · 稳定 id: `direction`
- **接口 / Interface**: 0 入 in → 3 出 out · 参数 params: `ax, ay, az, bx, by, bz`

**说明（中文）**

向量转角度：由 A→B 的世界空间差向量求 yaw/pitch/distance。A、B 两点共 6 个可编辑参数（展开后可用连线覆盖）。yaw = 0 指向 -Z、90 指向 +X，规范到 [0,360)；pitch 与相机符号一致（目标在上方为负）；distance 为三维欧氏距离。两点重合时输出全 0。求指向/瞄准角时使用，约定与 FORMULA 内建 yaw()/pitch() 一致。

**Description (English)**

Direction: from the world-space difference A→B it outputs yaw/pitch/distance. A and B are six editable parameters (wire-overridable once expanded). yaw = 0 points toward -Z and 90 toward +X, normalised to [0,360); pitch follows the camera sign convention (a target above reads negative); distance is 3-D Euclidean. Identical points output all zeros. Aiming/heading math, consistent with FORMULA's built-in yaw()/pitch().

---

## 56. 世界坐标/POSITION / World Position

- **枚举名 / Type**: `POSITION` · 稳定 id: `position`
- **接口 / Interface**: 0 入 in → 3 出 out · 参数 params: `offsetX, offsetY, offsetZ`

**说明（中文）**

世界坐标输出宿主方块中心的 X、Y、Z，单位为格。在 Sable 结构上，中心点先换算为世界坐标。展开节点可手填 offsetX、offsetY、offsetZ，也可给对应行接线。Y 偏移直接加到高度上，水平偏移随宿主的水平朝向变化。朝向为 0° 时，offsetX 加到 X 上，offsetZ 从 Z 中减去。

**Description (English)**

World Position reports the host block centre in blocks along X, Y and Z. On a Sable structure, the centre is converted to world coordinates first. Expand the node to set offsetX, offsetY and offsetZ by hand or wire each field. The Y offset adds directly to height. Horizontal offsets follow the host's heading. At 0°, add offsetX to X and subtract offsetZ from Z.

---

## 57. 累计器 / Accumulator

- **枚举名 / Type**: `ACCUMULATOR` · 稳定 id: `accumulator`
- **接口 / Interface**: 2 入 in → 1 出 out · 参数 params: `step`

**说明（中文）**

累计器：plus / minus 各自出现上升沿时，把累计值 +/-step（默认 1，可编辑或连线覆盖）；持续高只计一次，同 tick 双沿先加后减。累计值不钳制，可为负，float 累积需留意溢出。输出 val。适合事件计数。

**Description (English)**

Accumulator: each rising edge on plus/minus adds/subtracts step (default 1, editable/wire-overridable). A sustained high counts once; simultaneous edges in one tick net to zero. The value is unclamped — it can go negative and float accumulation can overflow. Outputs val. Event counting.

---

## 58. 连续积分器 / Continuous Integrator

- **枚举名 / Type**: `INTEGRATOR` · 稳定 id: `integrator`
- **接口 / Interface**: 3 入 in → 1 出 out · 参数 params: `step, interval, limit`

**说明（中文）**

连续积分器：每 interval 个 tick 采样一次电平——仅 plus 高则 +step、仅 minus 高则 -step、同高或同低则保持；clear 电平随时清零并重置节拍。累计值钳在 [0, limit]（step/interval/limit 默认 1/1/1000，均可编辑或连线覆盖）。把电平状态积成位置类量。

**Description (English)**

Integrator: samples the levels every interval ticks — plus alone adds step, minus alone subtracts, both-high or both-low holds; a high clear zeroes the value and resets the beat immediately. The value clamps to [0, limit] (defaults step=1, interval=1, limit=1000; all editable/wire-overridable). Integrate levels into a position-like quantity.

---

## 59. 公式/FORMULA / Formula

- **枚举名 / Type**: `FORMULA` · 稳定 id: `formula`
- **接口 / Interface**: 动态引脚，默认 `A+B` 为 2 入 1 出 / Dynamic pins, 2 in → 1 out for the default `A+B` · 参数 params: `warm`

**说明（中文）**

公式节点支持赋值、注释、if/while/repeat 和 vec3 向量。脚本中读取过、且没有在脚本内赋值的名字会生成输入引脚，最多 26 个。用 @output 声明输出，vec3 输出会拆为 .x、.y、.z，合计最多 16 个引脚。没有 @output 时，最后一条独立表达式提供默认输出，只有赋值时输出 0。warm 按钮控制长循环跨刻运行时是否刷新输入。内置 15 个标量函数和 vec3、length、normalize、dot、cross、dist、yaw、pitch。三角函数使用角度，双曲函数直接使用原值。比较 `==` 和 `!=` 的容差为 1e-6。详见 docs/formula-syntax-manual.md。

**Description (English)**

Formula supports assignments, comments, if/while/repeat and vec3 vectors. A name read but never assigned in the script becomes an input pin, up to 26 pins. Declare outputs with @output. Vector outputs split into .x, .y and .z. The node supports up to 16 output pins in total. Without @output, the last standalone expression supplies the result. Assignments alone return 0. The warm button controls input refresh during loops that span ticks. Built-ins include 15 scalar functions plus vec3, length, normalize, dot, cross, dist, yaw and pitch. Trig functions use degrees and hyperbolic functions take raw values. The tolerance for `==` and `!=` is 1e-6. See docs/formula-syntax-manual.md.

---

## 60. 姿态换算 / Pose Convert

- **枚举名 / Type**: `POSE_CONVERT` · 稳定 id: `pose_convert`
- **接口 / Interface**: 3 入 in → 2 出 out

**说明（中文）**

姿态换算以度为单位，将俯仰和偏航换算成两路输出。pitch_b = sin(roll) × pitch_a + cos(roll) × yaw_a，yaw_b = cos(roll) × pitch_a − sin(roll) × yaw_a。滚转为 0° 时两路交换，90° 时保留俯仰、偏航变号。输出不归一化。

**Description (English)**

Pose Convert uses degrees. The two outputs are pitch_b = sin(roll) × pitch_a + cos(roll) × yaw_a and yaw_b = cos(roll) × pitch_a − sin(roll) × yaw_a. At 0° roll, pitch and yaw swap. At 90°, pitch stays the same and yaw changes sign. Outputs are not normalised.

---

## 61. 键盘按键 / Keyboard Key

- **枚举名 / Type**: `KEYBOARD` · 稳定 id: `keyboard`
- **接口 / Interface**: 0 入 in → 1 出 out · 参数 params: `key`

**说明（中文）**

键盘按键：输出座位上玩家是否正按住所绑定按键，恒 0/1。点开绑定区后按下物理键即可重绑（key 索引覆盖 A-Z、0-9、Space、Shift/Ctrl/Alt、Enter 等 58 个键）。仅玩家骑乘控制椅时才有值，空座输出 0。仅控制椅编辑器的图内可用。

**Description (English)**

Keyboard key: outputs 1 while the seated player holds the bound key (strict 0/1). Click the bind zone and press a physical key to rebind (58 keys: A-Z, 0-9, Space, Shift/Ctrl/Alt, Enter, etc.). Values appear only while a player rides the Control Seat; empty seat reads 0. Control Seat graphs only.

---

## 62. 鼠标摇杆 / Mouse Joystick

- **枚举名 / Type**: `MOUSE_JOYSTICK` · 稳定 id: `mouse_joystick`
- **接口 / Interface**: 0 入 in → 2 出 out · 参数 params: `abs`

**说明（中文）**

鼠标摇杆把鼠标位移转换成水平 X 和竖直 Y。骑乘控制座椅时，使用固定视角（FIXED）并关闭界面才采样。默认「增量」直接输出本拍位移，每轴约 3° 达到满偏，范围为 −1 到 1。「绝对值」（abs=1）每拍累加该轴增量的一半，位置限制在 −1 到 1。切到视角差（VIEW_DIFFERENCE）后，增量为 0，已累积的绝对位置保持不变。仅控制座椅可用。

**Description (English)**

Mouse Joystick converts mouse movement into horizontal X and vertical Y. It samples movement while riding a Control Seat in FIXED view with the UI closed. Incremental mode reports the current delta, clamped to −1 through 1, with full deflection at about 3° per tick. Absolute mode (abs=1) adds half that delta to the previous position each tick and clamps each axis to the same range. VIEW_DIFFERENCE supplies zero delta, so Absolute holds its position. Control Seat only.

---

## 63. 视角差 / View Angle

- **枚举名 / Type**: `VIEW_ANGLE` · 稳定 id: `view_angle`
- **接口 / Interface**: 0 入 in → 2 出 out

**说明（中文）**

视角差：玩家视线相对座椅世界前方的俯仰/偏航差，单位度。TAB 切到 VIEW_DIFFERENCE 模式才有真实值（yaw 规范到 +/-180，pitch 为原生差值）；FIXED 模式输出 0。无 Sable 也能用（座椅朝向回落实体 yaw）。仅控制椅。

**Description (English)**

View difference: how far the player's view is from the seat's world-forward, in degrees (pitch/yaw). Real values appear only in VIEW_DIFFERENCE mode (TAB); yaw normalises to +/-180, pitch is the raw difference. FIXED mode outputs 0. Works without Sable (the seat falls back to the entity yaw). Control Seat only.

---

## 64. 鼠标按键 / Mouse Button

- **枚举名 / Type**: `MOUSE_BUTTON` · 稳定 id: `mouse_button`
- **接口 / Interface**: 0 入 in → 2 出 out

**说明（中文）**

鼠标按键读取骑乘者的左键和右键。按住时对应引脚持续输出 1，松开时输出 0。即使游戏拦截了点击动作，节点也能读取 GLFW 的原始按键状态。中键也会被采集，但没有输出引脚。仅控制座椅可用。

**Description (English)**

Mouse Button reads the rider’s left and right buttons. Each pin stays at 1 while held and reads 0 on release. Raw GLFW button states still register when the game suppresses the click action. The middle button is sampled but has no output pin. Control Seat only.

---

## 65. 手柄摇杆 / Gamepad Joystick

- **枚举名 / Type**: `GAMEPAD_JOYSTICK` · 稳定 id: `gamepad_joystick`
- **接口 / Interface**: 0 入 in → 4 出 out

**说明（中文）**

手柄摇杆按 LX、LY、RX、RY 的顺序输出 1 号手柄左右摇杆的四个轴。范围为 −1 到 1，沿用 GLFW 的方向，向左或向上为负，向右或向下为正。骑乘者未连接手柄时，新采样的四轴读数均为 0。仅控制座椅可用。

**Description (English)**

Gamepad Joystick reports the left and right sticks of gamepad 1 in LX, LY, RX, RY order. The axes use the native GLFW range of −1 to 1. Left and up are negative, right and down positive. If the rider has no gamepad, new samples report zero on all four axes. Control Seat only.

---

## 66. 手柄按键 / Gamepad Button

- **枚举名 / Type**: `GAMEPAD_BUTTON` · 稳定 id: `gamepad_button`
- **接口 / Interface**: 0 入 in → 1 出 out · 参数 params: `button`

**说明（中文）**

手柄按键：输出所选手柄按键的 0/1。button 默认 A（索引 0），点开绑定区后按实际手柄键即可重绑；序列表为 A/B/X/Y、LB/RB、Back/Start/Guide、L3/R3、方向键。仅控制椅。

**Description (English)**

Gamepad button: outputs 1 while the chosen button is held. Defaults to A (index 0); click the bind zone and press the real button to rebind. Order: A/B/X/Y, LB/RB, Back/Start/Guide, L3/R3, D-pad. Control Seat only.

---

## 67. 手柄扳机 / Gamepad Trigger

- **枚举名 / Type**: `GAMEPAD_TRIGGER` · 稳定 id: `gamepad_trigger`
- **接口 / Interface**: 0 入 in → 2 出 out

**说明（中文）**

手柄扳机：左右模拟扳机量 lt/rt，范围 0..1（负数半段按 0 截断）。仅控制椅。

**Description (English)**

Gamepad triggers: left/right analogue trigger amounts (lt/rt) in 0..1 — negative samples clamp to 0. Control Seat only.

---

## 68. 世界视角 / World View

- **枚举名 / Type**: `WORLD_VIEW` · 稳定 id: `world_view`
- **接口 / Interface**: 0 入 in → 2 出 out

**说明（中文）**

世界视角仅在控制座椅图中可用，依次输出偏航和俯仰（度），与「视角差」的引脚顺序相反。切到视角差模式（Tab）且找到座椅实体后，偏航为座椅实体偏航加偏航差，再折回 −180° 到 180°。俯仰直接采用收到的俯仰差，座椅倾斜时要留意这一点。普通座椅也能更新。初值为 0，切回固定视角会保留上次读数。

**Description (English)**

World View is available on the Control Seat. It outputs yaw then pitch in degrees, reversing the pin order of View Angle. In view difference mode (Tab), when the seat entity is found, its yaw plus the yaw difference wraps to −180° through 180°. Pitch passes through the received pitch difference, which matters on a tilted seat. This also works without Sable. Readings start at zero and hold their last values in fixed view.

---

## 69. 姿态 / Attitude

- **枚举名 / Type**: `ATTITUDE` · 稳定 id: `attitude`
- **接口 / Interface**: 0 入 in → 2 出 out

**说明（中文）**

姿态依次输出俯仰和滚转（度）。控制座椅读取 Sable 子世界的姿态角。姿态传感器还会考虑方块自身的朝向，俯仰是前方的仰角，抬头为正，滚转是绕前向轴的侧倾角。水平静置时两路均为 0。要读传感器的偏航，请用「前方朝向」。

**Description (English)**

Attitude outputs pitch then roll in degrees. A Control Seat reads the orientation of its Sable sub-level. An Attitude Sensor accounts for its own facing as well. Its pitch is forward elevation, positive upward, and roll is the bank about its forward axis. Both read zero on a level, unrotated structure. Use Forward for sensor yaw.

---

## 70. 前方朝向 / Forward (World XY)

- **枚举名 / Type**: `FORWARD` · 稳定 id: `forward`
- **接口 / Interface**: 0 入 in → 2 出 out

**说明（中文）**

前方朝向在姿态传感器图中可添加。第一路是方块前方的世界偏航（−180° 到 180°），第二路是俯仰，抬头为正。即使没有 Sable，平放的传感器也会按方块朝向给出偏航，例如朝南为 0°、朝西为 90°，此时俯仰为 0°。控制座椅图不提供此节点的新增入口。

**Description (English)**

Forward is available in Sensor graphs. Its first pin gives the block’s world yaw from −180° to 180°. The second gives pitch, positive upward. A level sensor reports its facing even without Sable. South gives 0° yaw and west gives 90°, both with zero pitch. Control Seat graphs do not offer this node for placement.

---

## 71. 加速度 / Acceleration

- **枚举名 / Type**: `ACCELERATION` · 稳定 id: `acceleration`
- **接口 / Interface**: 0 入 in → 3 出 out

**说明（中文）**

加速度在控制座椅和姿态传感器图中可用。X 表示前后、Y 上下、Z 左右，均相对于方块自身。宿主首次采样时记录原始速度，此后用当前与上次的原始速度之差除以 0.05 秒。原始速度来自 Sable 物理采样。某轴速度保持不变时，该轴加速度为 0。计算时用原始值，速度节点的两倍输出不参与差分。

**Description (English)**

Acceleration uses the block’s local axes on a Control Seat or Sensor. X runs front to back, Y up and down, and Z side to side. The first raw Sable velocity sample sets the baseline. Subsequent readings use the change in raw velocity divided by 0.05 seconds. A constant component gives zero acceleration on that axis. The Velocity node’s factor of two does not apply to this calculation.

---

## 72. 速度 / Velocity

- **枚举名 / Type**: `VELOCITY` · 稳定 id: `velocity`
- **接口 / Interface**: 0 入 in → 3 出 out

**说明（中文）**

速度在控制座椅和姿态传感器图中可用。X 表示前后、Y 上下、Z 左右，均是带符号的本地分量。每路输出为 Sable 原始速度分量的两倍，初始未采样时为 0。例如原始 X 为 0.25，节点就输出 0.5。若下一拍 X 不变，速度仍为 0.5，加速度为 0。

**Description (English)**

Velocity is available on a Control Seat or Sensor. Its signed local components are X for front and back, Y for up and down, and Z for left and right. Each output is twice the corresponding raw Sable velocity component and starts at zero before sampling. A raw X of 0.25 gives 0.5. If X holds steady on the next tick, velocity stays at 0.5 and acceleration is zero.

---

## 73. 分割 / Split

- **枚举名 / Type**: `SPLIT` · 稳定 id: `split`
- **接口 / Interface**: 1 入 in → 2 出 out

**说明（中文）**

分割：把有符号输入拆成正部/负部两路（均 >=0）——正部 = max(0, v)，负部 = max(0, -v)，且恒有「正部 - 负部 = v」。分离正负信号时使用。

**Description (English)**

Split: separates a signed value into its positive and negative parts (both >= 0) — plus = max(0, v), minus = max(0, -v), and plus - minus always equals v. Positive/negative signal separation.

---

## 74. 文本 / Text

- **枚举名 / Type**: `TEXT` · 稳定 id: `text`
- **接口 / Interface**: 0 入 in → 0 出 out

**说明（中文）**

文本在显示器上显示固定标签。展开节点可输入最多 256 个字符并设置文字颜色。显示布局可以调整位置、缩放、旋转和层级。文本没有引脚，图停机时仍能显示。

**Description (English)**

Text puts a fixed label on a Monitor. Expand the node to type up to 256 characters and choose a color. Use the display layout to position, scale, rotate and layer the label. Text has no pins and stays visible when the graph is off.

---

## 75. 数据显示 / Data Display

- **枚举名 / Type**: `DATA` · 稳定 id: `data`
- **接口 / Interface**: 1 入 in → 0 出 out

**说明（中文）**

数据显示把「值」输入画成保留一位小数的文字，例如 12.34 显示为 12.3。默认绿色，展开节点可改色。运行快照存在但输入未接线时显示 0.0，图未运行或快照缺失时留空。仅用于显示器。

**Description (English)**

Data Display draws the value input on a Monitor with one decimal place, so 12.34 appears as 12.3. Expand the node to change the default green. A running snapshot with no wire shows 0.0. Without a running snapshot the readout is blank.

---

## 76. 图像 / Image

- **枚举名 / Type**: `IMAGE` · 稳定 id: `image`
- **接口 / Interface**: 3 入 in → 0 出 out · 参数 params: `moveScaleX, moveScaleY, rotationScale, invertX, invertY`

**说明（中文）**

图像在显示器上显示像素图。双击节点打开像素编辑器，宽高可设为 1 到 32，默认 16×16。X 和 Y 分别控制水平和竖直位移，默认每单位移动屏宽或屏高的百分之一。展开节点可调位移系数和方向。旋转输入乘以旋转系数后加到图层原角度上。图未运行时各输入按 0 处理。

**Description (English)**

Image draws pixel art on a Monitor. Double-click to edit the pixels. Width and height each range from 1 to 32 and default to 16. X and Y shift the image by one percent of the screen width and height per unit by default. Expand the node to adjust or invert each axis. Rotation adds its input times the rotation scale to the base angle. Inputs count as zero while the graph is off.

---

## 77. 图像序列 / Image Sequence

- **枚举名 / Type**: `IMAGE_SEQUENCE` · 稳定 id: `image_sequence`
- **接口 / Interface**: 4 入 in → 0 出 out · 参数 params: `moveScaleX, moveScaleY, rotationScale, invertX, invertY`

**说明（中文）**

图像序列在显示器上显示多帧像素图。四个输入依次控制 X、Y、帧号和旋转。帧条从 1 开始计数，输入索引从 0 开始。信号先四舍五入，再限制在首尾帧之间。图未运行时显示第一帧。双击节点可在像素编辑器底部增删或拖动帧。改尺寸会同步所有帧，删除最后一帧会把它清成透明。

**Description (English)**

Image Sequence displays pixel frames on a Monitor. Its inputs are X, Y, frame and rotation, in that order. The frame strip counts from 1, but the input index starts at 0. The input rounds to the nearest integer and stops at the first or last frame if out of range. A stopped graph shows the first frame. Double-click to add, delete or reorder frames on the bottom strip. Resizing affects every frame. Deleting the last frame clears its pixels.

---

## 78. 俯仰梯 / Pitch Ladder

- **枚举名 / Type**: `HUD_PITCH_LADDER` · 稳定 id: `hud_pitch_ladder`
- **接口 / Interface**: 2 入 in → 2 出 out · 参数 params: `range, interval`

**说明（中文）**

俯仰梯在显示器的 HUD 模式下有运行快照时显示。俯仰让白色地平线和绿色档线上下移动，滚转让它们绕固定准星旋转。默认范围为 ±90°，每 5° 一档，在 10° 的整数倍处标数。编辑区可调范围和间隔。两路输出原样传递俯仰和滚转。

**Description (English)**

Pitch Ladder appears in Monitor HUD mode with a running snapshot. Pitch shifts the white horizon and green bars vertically. Roll turns them around the fixed center sight. The default range is ±90° with a bar every 5° and labels at multiples of 10°. Adjust range and interval in the node. Both outputs pass pitch and roll through unchanged.

---

## 79. 封装 / Encapsulation

- **枚举名 / Type**: `ENCAPSULATION` · 稳定 id: `encapsulation`
- **接口 / Interface** 由子图输入、输出节点决定 / Dynamic inputs and outputs defined by child ports

**说明（中文）**

点击封装节点上的 ▶ 进入子图。点击工具栏的「← 主图」或按 Esc 返回主图。所有可编辑宿主默认支持一层封装。先接内线，父图引脚会自动显示浮点、向量或音频类型。灰色引脚暂时不能从外部接线。子图通过封装输入和输出通信，频道和红石节点留在主图。导出 .nbt 时会剔除调试节点。

**Description (English)**

Click ▶ on the encapsulation node to enter the subgraph. Click the toolbar’s back arrow or press Esc to return to the main graph. Editable hosts support one level of encapsulation by default. Wire the inside first to set each pin to float, vector or audio. Grey pins cannot accept outside wires. Use encapsulation ports to communicate and keep channels and redstone in the main graph. Exporting to .nbt strips debug nodes.

---

## 80. 封装输入 / Input

- **枚举名 / Type**: `ENCAP_INPUT` · 稳定 id: `encap_input`
- **接口 / Interface**: 0 入 in → 1 出 out · 参数 params: `name`

**说明（中文）**

在子图中，将封装输入接到需要信号的节点。第一个有明确类型的接收端决定类型，可同时接多个同型接收端。只直连封装输出时默认浮点，再接向量或音频接收端时直通线一起切换。输入名称会显示在父图上。

**Description (English)**

Connect this input to one or more internal consumers of the same type. The first typed consumer sets the type. A direct connection to an encapsulation output defaults to float and follows any typed consumer you add. The input name labels the parent pin.

---

## 81. 封装输出 / Output

- **枚举名 / Type**: `ENCAP_OUTPUT` · 稳定 id: `encap_output`
- **接口 / Interface**: 1 入 in → 0 出 out · 参数 params: `name`

**说明（中文）**

封装输出跟随唯一的内部来源。把新线拖到已接线的输出上可直接换源。改名、重排和同型换源都保留外线。类型改变或断开来源时，会剪掉该口的外线，撤销时一起恢复。

**Description (English)**

The output follows one internal source. Drag another wire onto it to replace the source. Renaming, reordering and same-type replacements keep outside wires. Changing the type or disconnecting the source cuts those wires. Undo restores them.

---

## 82. 目标输出 / Target Output

- **枚举名 / Type**: `TARGET_OUT` · 稳定 id: `target_out`
- **接口 / Interface**: 0 入 in → 5 出 out

**说明（中文）**

仅用于雷达图。五路输出依次为世界坐标 X、Y、Z，目标 ID 和到扫描中心的直线距离（格）。实体使用网络 ID，Sable 结构使用由结构身份生成的负 ID，移动时不变。雷达会跳过距离小于最小锁定距离的目标。其余目标在自动模式下都可分配，手动模式下只分配已锁定的目标。单目标模式下，所有目标输出节点共享最近的合格目标。多目标模式按距离从近到远逐个分配，先主图，再按封装存储顺序遍历子图，每张图内按节点 ID 升序分配。未分到目标时五路全为 0。目标在扫描中心时距离也为 0，可查看 ID 区分。

**Description (English)**

Radar graphs only. The outputs give world X, Y, Z, target ID and straight-line distance from the scan center in blocks. Entities use network IDs. Each Sable structure keeps its identity-based negative ID as it moves. The radar skips targets closer than the minimum lock distance. Auto mode considers all remaining targets, manual mode only those you locked. In single-target mode, all Target Output nodes share the nearest eligible target. Multi-target mode assigns targets nearest first, starting with the main graph and then visiting subgraphs in encapsulation storage order. Each graph uses ascending local node IDs. An unassigned node outputs five zeros. A target at the scan center also has zero distance, so check its ID.

---

## 83. 目标转速 / Target Speed

- **枚举名 / Type**: `TX_OUT` · 稳定 id: `tx_out`
- **接口 / Interface**: 1 入 in → 1 出 out · 参数 params: `rev`

**说明（中文）**

仅用于可编程变速器。正转时原样传递输入转速，反转时取相反数。右侧引脚可继续接线，保留带符号的浮点转速。图运行时，变速器按存储顺序选取首个目标转速节点，先查主图，再依次查各封装子图。变速器取最接近该输出的整数（等距时取较大者），再按服务器最大转速限幅。选中的节点即使输入未接线也会接管，目标为 0。接管时滚轮不可调，值盒显示已应用目标的绝对值。图停止或没有目标转速节点时使用滚轮设定值。

**Description (English)**

Programmable Transmission only. Forward passes RPM through and Reverse negates it. The right pin carries signed floating-point RPM to other nodes. While the graph runs, the transmission selects the first Target Speed node in storage order, searching the main graph first, then the subgraphs. It rounds the selected output to the nearest integer (ties toward positive infinity), then clamps it to the server speed limit. The selected node controls the target even with an unwired input, which gives zero. During graph control, the wheel is disabled and the value box shows the magnitude of the applied target. Stopping the graph or removing all Target Speed nodes restores the wheel setting.

---

## 84. 移动 / Move

- **枚举名 / Type**: `MOVE` · 稳定 id: `move`
- **接口 / Interface**: 1 入 in → 1 出 out · 参数 params: `meters, rev`

**说明（中文）**

仅用于数控齿轮箱。「触发」从 0.5 或更低升到超过 0.5 时，齿轮箱记下当时的米数，按入队顺序逐条执行。持续高电平只触发一次。米数默认 0，接线后以线上的值为准。「反转」在入队时对该值取相反数，保留数字框原值。负值让输出轴相对输入轴反转。行程取绝对值，每刻扣减的米数为转速绝对值除以 512。失去动力时暂停，恢复后继续。移动结束后的下一刻，「完成」输出 1，持续一刻。

**Description (English)**

CNC Gearbox only. When Trig rises from 0.5 or below to above 0.5, the gearbox records the distance in metres and queues the command. Commands run in arrival order. Holding Trig high queues just one move. Distance defaults to 0 and a wire overrides the field. Reverse negates the recorded value without changing the field. A negative value reverses the output relative to the input shaft. The gearbox counts down from the absolute distance. Metres travelled per tick equal the absolute RPM divided by 512. Travel pauses without power and resumes when power returns. The done pin outputs 1 for a single tick on the next graph evaluation after completion.

---

## 85. 转动 / Rotate

- **枚举名 / Type**: `ROTATE` · 稳定 id: `rotate`
- **接口 / Interface**: 1 入 in → 1 出 out · 参数 params: `degrees, rev`

**说明（中文）**

仅用于数控齿轮箱。「触发」从 0.5 或更低升到超过 0.5 时，齿轮箱记下当时的角度，按入队顺序逐条执行。持续高电平只触发一次。角度默认 0°，接线后以线上的值为准。「反转」在入队时对该值取相反数，保留数字框原值。负值让输出轴相对输入轴反转。执行时离合保持接合，行程取角度的绝对值，每刻扣减的度数为转速绝对值乘以 0.3。转动结束后的下一刻，「完成」输出 1，持续一刻。

**Description (English)**

CNC Gearbox only. When Trig rises from 0.5 or below to above 0.5, the gearbox records the angle and queues the command. Commands run in arrival order. Holding Trig high queues just one turn. The angle defaults to 0° and a wire overrides the field. Reverse negates the recorded value without changing the field. A negative value reverses the output relative to the input shaft. The clutch stays engaged during the turn. The gearbox counts down from the absolute angle. Degrees travelled per tick equal the absolute RPM multiplied by 0.3. The done pin outputs 1 for a single tick on the next graph evaluation after completion.

---

## 86. 等待 / Wait

- **枚举名 / Type**: `WAIT` · 稳定 id: `wait`
- **接口 / Interface**: 1 入 in → 1 出 out · 参数 params: `ticks`

**说明（中文）**

仅用于数控齿轮箱。「触发」从 0.5 或更低升到超过 0.5 时，齿轮箱记下当时的等待刻数，按入队顺序逐条执行。持续高电平只触发一次。刻数默认 0，接线后以线上的值为准。轮到本指令时就计入第一刻，刻数取最近的整数，至少占用一刻。等待期间离合保持接合，即使转速为 0 也照常计时。等待结束后的下一刻，「完成」输出 1，持续一刻。

**Description (English)**

CNC Gearbox only. When Trig rises from 0.5 or below to above 0.5, the gearbox records the duration and queues the command. Commands run in arrival order. Holding Trig high queues just one wait. The duration defaults to 0 ticks and a wire overrides the field. The first tick of execution counts toward the wait. The duration rounds to the nearest integer and takes at least one tick. The clutch stays engaged and the timer advances even at 0 RPM. The done pin outputs 1 for a single tick on the next graph evaluation after completion.

---

## 87. 离合 / Clutch

- **枚举名 / Type**: `CLUTCH` · 稳定 id: `clutch`
- **接口 / Interface**: 0 入 in → 1 出 out · 参数 params: `engaged`

**说明（中文）**

仅用于数控齿轮箱。编辑区的「接合」默认 0，接线后以线上的值为准。只有大于 0.5 的有限值才使节点输出 1，恰好为 0.5 时输出 0。任一离合节点输出 1 都能让齿轮箱在空闲时保持接合。移动、转动或等待指令执行期间，即使所有离合节点都输出 0，离合也保持接合。节点只请求接合，转速由输入轴决定。

**Description (English)**

CNC Gearbox only. Engaged defaults to 0 and a wire overrides the field. The node outputs 1 for a finite value above 0.5 and 0 otherwise, including at exactly 0.5. A 1 from any Clutch node keeps the gearbox engaged while idle. During Move, Rotate or Wait, the clutch stays engaged even if all Clutch nodes output 0. This node requests engagement. The input shaft sets the speed.

---

## 88. 编码器 / Encoder

- **枚举名 / Type**: `ENCODER` · 稳定 id: `encoder`
- **接口 / Interface**: 1 入 in → 3 出 out

**说明（中文）**

仅用于数控齿轮箱。三路输出依次为角度（0° 到不足 360°）、线性位置（米）和输出轴的带符号转速（RPM）。接合时根据转速累计位置，打滑或外力转动会造成误差。分离时位置保持，转速读 0。无动力或过载时转速也为 0。节点体上的「复位」未接线时为 0。输入大于 0.5 时，两种位置在读出前同时清零，持续拉高就会每刻清零。复位不改变转速。

**Description (English)**

CNC Gearbox only. The three outputs give the angle from 0° up to but excluding 360°, linear position in metres and signed output shaft speed in RPM. While engaged, the gearbox estimates both positions from speed. Slip or external motion can cause drift. Disengaging holds both positions and reads 0 RPM. Speed also reads 0 without power or under overload. The reset pin on the node body defaults to 0. A value above 0.5 clears both positions before the node reads them, every tick while held high. Reset leaves speed unchanged.

---

## 89. 信号发生器 / Signal Generator

- **枚举名 / Type**: `DEBUG_SIGNAL_GEN` · 稳定 id: `debug_signal_gen`
- **接口 / Interface**: 0 入 in → 1 出 out · 参数 params: `setMode, outMode, speed, amplitude, inputX`

**说明（中文）**

用手动曲线或公式 f(x) 生成测试信号。手动曲线在相邻控制点之间做线性插值，输出为曲线值乘以幅值。选择「频率发生」时，x 从 0 开始，每刻先加上「速度」设定值，保留小数部分，再读取曲线。速度为 0.25 时，前四次采样的 x 依次为 0.25、0.5、0.75、0。选择「指定模式」时，拖动图上的蓝色标记线设置 x。公式模式的三角函数用度，幅值固定为 1，自动推进时每刻前进 0.05。导出图文件时会略去当前层的调试节点及其连线。

**Description (English)**

Generate a test signal from a manual curve or a formula f(x). Manual mode interpolates linearly between control points and multiplies the result by Amp. In Frequency mode, x starts at 0. Each tick adds Speed, wraps x into the interval [0, 1), then samples the curve. At Speed 0.25, the first four samples use x values of 0.25, 0.5, 0.75 and 0. In Input mode, drag the blue marker to set x. Formula mode uses degrees for trigonometry, a fixed amplitude of 1 and a step of 0.05 in Frequency mode. Graph file exports omit debug nodes and their wires at the current level.

---

## 90. 信号探针 / Signal Probe

- **枚举名 / Type**: `DEBUG_PROBE` · 稳定 id: `debug_probe`
- **接口 / Interface**: 1 入 in → 1 出 out · 参数 params: `windowSize, autoScale`

**说明（中文）**

将信号接到「输入」，查看当前值和最近的波形。窗口默认显示 50 个样本，可在 2 到 100 之间调整。自动缩放默认开启，关闭后纵轴固定为 −10 到 10。普通编辑器中，双击探针可冻结本机的读数和波形，再次双击恢复采样。冻结不影响图的运行或其他玩家。求值器把输入原值传给客户端显示，编辑器不提供可接线的输出引脚。导出图文件时会略去当前层的调试节点及其连线。

**Description (English)**

Connect a signal to the input to see its current value and recent waveform. The chart shows 50 samples by default. Set Window to display between 2 and 100 samples. AutoScale is on by default. Turning it off fixes the vertical axis at −10 to 10. In the regular editor, double-click the probe to freeze the local reading and waveform. Double-click again to resume sampling. The graph keeps running and other players are unaffected. The evaluator forwards the input value to the display. The editor offers no output pin for wiring. Graph file exports omit debug nodes and their wires at the current level.

---

## 91. 继电器A / Relay A

- **枚举名 / Type**: `RELAY_A` · 稳定 id: `relay_a`
- **接口 / Interface**: 3 入 in → 2 出 out

**说明（中文）**

触点值大于 0.5 时选 B，否则选 A。触点留空按 0 算，恰好为 0.5 时也选 A。选中的输入从对应引脚原样输出，另一路输出 0。例如 A 接 8、B 接 -3，触点从留空改接 1 时，两路输出从 (8, 0) 变为 (0, -3)。继电器不会记住上次的选择。可用于蓝图计算机、编程计算机、数控齿轮箱、动力传感器和功放电脑，也可放进封装。

**Description (English)**

Relay A selects B when Contact is above 0.5 and A otherwise. An unwired Contact reads 0, and exactly 0.5 still selects A. The matching output carries the selected value and the other reads 0. With A wired to 8 and B to -3, connecting 1 to Contact changes A Out from 8 to 0 and B Out from 0 to -3. The relay has no memory. You can use it in the Blueprint Computer, Program Computer, CNC Gearbox, Kinetic Gauge and Amplifier Computer, and inside encapsulations.

---

## 92. 继电器B / Relay B

- **枚举名 / Type**: `RELAY_B` · 稳定 id: `relay_b`
- **接口 / Interface**: 3 入 in → 1 出 out

**说明（中文）**

触点值大于 0.5 时选 B，否则选 A。选中的输入从唯一的输出引脚原样输出。触点留空按 0 算。例如 A 接 8、B 接 -3，触点从留空改接 0.5 时，输出仍为 8，改接 1 则输出 -3。继电器不会记住上次的选择。可用于蓝图计算机、编程计算机、数控齿轮箱、动力传感器和功放电脑，也可放进封装。

**Description (English)**

Relay B selects B when Contact is above 0.5 and A otherwise. Its single output carries the selected input unchanged. An unwired Contact reads 0. With A wired to 8 and B to -3, the output stays at 8 when you connect 0.5 to Contact. Connect 1 and it switches to -3. The relay has no memory. You can use it in the Blueprint Computer, Program Computer, CNC Gearbox, Kinetic Gauge and Amplifier Computer, and inside encapsulations.

---

## 93. 注释 / Comment

- **枚举名 / Type**: `COMMENT` · 稳定 id: `comment`
- **接口 / Interface**: 0 入 in → 0 出 out

**说明（中文）**

双击注释正文开始编辑，按回车换行，再次双击正文收起编辑框。拖动右下角调整大小，拖动顶栏可带着框内的节点一起移动。点击左上角可调整背景、边框和文字颜色。选中节点后按 C，可在它们周围加上注释框。注释没有引脚，不参与求值，也不会显示在显示器方块上。全部 12 种内置设备的节点图和封装子图都支持注释。

**Description (English)**

Double-click the body of a comment to edit it. Press Enter for a new line and double-click again to finish editing. Drag the bottom-right corner to resize the box or the header to move it along with the nodes inside. Click the top-left corner to change the background, border and text colors. Select nodes and press C to draw a comment box around them. Comments have no pins, do not affect evaluation and never appear on the Monitor block. All 12 built-in devices support comments in their graphs, as do encapsulation subgraphs.

---

## 94. 应力状态 / Stress Status

- **枚举名 / Type**: `STRESS` · 稳定 id: `stress`
- **接口 / Interface**: 0 入 in → 4 出 out

**说明（中文）**

读取当前动力网络的应力。「已用」以 SU 计，「占比」等于已用除以容量。满载时占比为 1，过载时大于 1。「未用」是 1 减去占比，「剩余」是容量减去已用，单位为 SU。两者最低为 0。未接入动力网络或容量为 0 时，四路都输出 0。动力传感器和可编程变速器的主图与封装子图都支持新建和长按 W 学习。数控齿轮箱旧图中的节点仍可读数，但不能新建或打开本课。

**Description (English)**

Reads stress on this block’s kinetic network. The “used” pin reports stress in SU. The ratio is used stress divided by capacity. It reaches 1 at full load and exceeds 1 under overload. The “unused” pin gives 1 minus the ratio. The “left” pin gives capacity minus used stress in SU. Both have a minimum of 0. All four pins read 0 without a network or when capacity is zero. You can add the node or hold W for the lesson in Kinetic Gauge and Programmable Transmission graphs, including encapsulation subgraphs. Existing nodes still work in CNC Gearbox graphs, but you cannot add new ones or open the lesson there.

---

## 95. 转速/RPM / Speed (RPM)

- **枚举名 / Type**: `RPM` · 稳定 id: `rpm`
- **接口 / Interface**: 0 入 in → 1 出 out

**说明（中文）**

读取当前方块的实际转速，单位为 RPM。负值表示反转，无动力或过载时读 0。在可编程变速器上，读数来自输入侧动力网络。「目标转速」设定变速器的输出目标，数控齿轮箱的「编码器」则测量输出轴转速。动力传感器和可编程变速器的主图与封装子图都支持新建和长按 W 学习。数控齿轮箱旧图中的节点仍可读数，但不能新建或打开本课。

**Description (English)**

Reads this block’s actual speed in RPM. Negative values indicate reverse rotation. The reading drops to 0 without power or under overload. On a Programmable Transmission, the reading comes from the input network. Target Speed sets the desired output speed, while the CNC Gearbox’s Encoder reports output shaft speed. You can add the node or hold W for the lesson in Kinetic Gauge and Programmable Transmission graphs, including encapsulation subgraphs. Existing nodes still work in CNC Gearbox graphs, but you cannot add new ones or open the lesson there.

---

## 96. 曲目 / Music

- **枚举名 / Type**: `MUSIC` · 稳定 id: `music`
- **接口 / Interface**: 3 入 in → 5 出 out · 参数 params: `loop, level, fromHead`

**说明（中文）**

双击功放电脑中的「曲目」打开 NBS 钢琴卷帘。默认使用「上升沿开始播放」，拉低「播放」输入不会中断播放。选「高电平持续播放」后，拉低即停并保留位置。再次拉高时，默认「继续播放」从当前位置续播，已到曲尾则回到曲首。「从头播放」每次都从曲首开始。「停止」上升沿即停。「跳转」按 NBS 刻四舍五入，取整结果变化时才跳转。除音频外，还输出「播放中」、当前位置的「刻」和「秒」。非循环播放到曲尾时，「完成」只输出一拍 1。长按 W 可静音练习。

**Description (English)**

Double-click Music on an Amplifier Computer to open the NBS piano roll. With Edge Start (default), playback starts when play rises and continues when it falls. Level Play stops on a falling edge and keeps the position. When play rises again, Resume (default) continues from there or starts over if the track has ended. From Start always rewinds. A rising edge on stop halts playback. The node rounds “seek” to the nearest NBS tick and jumps only when the rounded value changes. Outputs include audio, playback status (“playing”) and position (“tick” and “seconds”). When a non-looping track ends, “done” reads 1 for one game tick. Hold W for a silent lesson.

---

## 97. 功放（增益） / Amplifier (Gain)

- **枚举名 / Type**: `AMP` · 稳定 id: `amp`
- **接口 / Interface**: 1 入 in → 1 出 out · 参数 params: `gain`

**说明（中文）**

在功放电脑或音响中，把音频接到功放主体的「音频」口。力度曲线先映射每个音符的力度，再乘以沿途各级增益。新节点的曲线保持原力度，增益默认为 1。展开节点，在图表下方手填「增益」或接入数值信号。接线会覆盖手填值，删线后恢复。本级增益限于 0 到 4。长按 W 可静音练习。示例中上游增益为 1，曲线把力度 0.5 映射到 0.25。手填 0.5 时，0.25 × 0.5 = 0.125。接入 2 时，0.25 × 2 = 0.5。接入 6 时按 4 计算，0.25 × 4 = 1。算式只说明力度与增益的关系，不能用来判断听起来有多响。输出仍是音频。

**Description (English)**

On an Amplifier Computer or Speaker, connect audio to the audio input on the node body. The dynamics curve maps each note’s level before the gains along the chain multiply it. A new node preserves the original level and defaults to a gain of 1. Expand the node to enter Gain below the chart or wire in a number. Removing the wire restores the manual value. This stage limits gain to 0–4. Hold W for a silent lesson. With upstream gain at 1, the example curve maps 0.5 to 0.25. A manual gain of 0.5 gives 0.25 × 0.5 = 0.125. Wiring in 2 gives 0.25 × 2 = 0.5. Wiring in 6 hits the limit, so 0.25 × 4 = 1. These examples illustrate gain and do not measure perceived loudness. The output is audio.

---

## 98. 波形整形 / Wave Shaper

- **枚举名 / Type**: `WSHAPE` · 稳定 id: `wshape`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

在功放电脑或音响中，把音频接到「波形整形」左侧的「音频」口，右侧仍输出音频。横轴是输入采样值的绝对值（0 到 1），纵轴是输出幅度（0 到 2）。默认的恒等曲线直接放行音频。长按 W 可静音练习。双击图表中心 (0.5, 1) 加点，再向上拖一格到 (0.5, 1.5)。整形保留正负号，+0.5 变为 +1.5，−0.5 变为 −1.5。这是单个采样值，不能据此判断最终响度。音符、力度和增益保持不变。控制点坐标以浮点数传输，客户端查表并在相邻表项间做线性插值。

**Description (English)**

On an Amplifier Computer or Speaker, connect audio to Wave Shaper’s left pin. The right pin outputs audio. The horizontal axis shows the absolute value of each input sample (0 to 1). The vertical axis shows the output magnitude (0 to 2). The default identity curve passes audio through unchanged. Hold W for a silent lesson. Double-click the center of the chart at (0.5, 1) to add a point, then drag it up to the next grid line at (0.5, 1.5). Each sample keeps its sign, so +0.5 becomes +1.5 and −0.5 becomes −1.5. A single sample cannot tell you how loud the result will sound. Notes, note velocities and gain stay the same. The client receives the control point coordinates as floating-point values and interpolates linearly between lookup table entries.

---

## 99. 声道拆分 / Channel Split

- **枚举名 / Type**: `CHANNEL` · 稳定 id: `channel`
- **接口 / Interface**: 1 入 in → 1 / 2 / 4 / 6 / 8 出 out · 参数 params: `layout`

**说明（中文）**

在功放电脑或音响上，声道拆分按布局和音符声像分配音频。聚合原样通过。立体声把居中音符等功率分给左、右两路，权重各约 0.707。四声道增加左右环绕。5.1 增加中置和低音，7.1 再加左右侧环绕。切换布局时，同名声道保留连线，消失的声道会断线。长按 W 可静音练习。切到 5.1，把「中置」接到「波形整形」的「音频」口。示例竖琴音符的声像居中、键位为 45，中置权重为 1，其余五路为 0。各输出口传递的都是音频。

**Description (English)**

On an Amplifier Computer or Speaker, Channel Split routes audio by layout and note panning. Mix passes the input through. Stereo gives a centered note equal left and right weights of about 0.707. Quad adds left and right surround. 5.1 adds center and sub-bass. 7.1 adds two side channels. Wires stay on matching channels. Removing a channel removes its wire. Hold W for a silent lesson. Switch to 5.1 and wire center to Wave Shaper’s audio input. For the centered harp note at key 45, center has weight 1 and the other five channels have weight 0. All outputs carry audio.

---

## 100. 播放 / Speaker Play

- **枚举名 / Type**: `SPEAKER_PLAY` · 稳定 id: `speaker_play`
- **接口 / Interface**: 1 入 in → 0 出 out

**说明（中文）**

「播放」只在音响上使用。它有一个音频输入，没有输出口，会把接入的音符交给这只音响。要单独播放某个声道，先在上游用「声道拆分」选出那一路。音响工具栏的「播放设置」可调音量增益、可听半径和静音。红石高电平也会阻止新音符播放，静音开关保持原值。长按 W 进入静音练习，把「总线输入」的 sound 接到「播放」。示例中 sound 带两枚音符，left 只带左声道的一枚，rpm 传的是转速数值。

**Description (English)**

Speaker Play is available only on a Speaker. It has one audio input and no outputs. It forwards every incoming note to that speaker. To play just one channel, select it upstream with Channel Split. Open Playback Settings on the speaker toolbar to adjust gain, audible radius and mute. Redstone power also blocks new notes without changing the mute setting. Hold W for a silent exercise. Wire sound from Bus Input to Speaker Play. In this example, sound carries both notes, left carries only the left channel’s note, and rpm carries a speed value.

---

## 101. 与门 / AND Gate

- **枚举名 / Type**: `AND` · 稳定 id: `and`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

只有 A 和 B 都大于 0.5 时，与门才输出 1，否则输出 0。空着的输入按 0 算，恰好等于 0.5 或为 NaN 都判假。例如 A 接 1、B 接 0.5，与门输出 0，或门输出 1。可以直接接入布尔或比较节点的输出。要检查更多条件，可以串联与门或使用公式节点。长按 W 进入练习，从同一个常量 1 分别拉线到 A 和 B。

**Description (English)**

AND outputs 1 only when A and B are both greater than 0.5. Otherwise it outputs 0. An unwired input reads 0. Exactly 0.5 and NaN both count as false. With A at 1 and B at 0.5, AND outputs 0 while OR outputs 1. You can feed in the outputs of Bool or comparison nodes. For more conditions, chain AND gates or use Formula. Hold W to practice wiring the same constant 1 to both A and B.

---

## 102. 向量常数 / Vec3 Constant

- **枚举名 / Type**: `VEC3_CONST` · 稳定 id: `vec3_const`
- **接口 / Interface**: 0 入 in → 1 出 out · 参数 params: `x, y, z`

**说明（中文）**

用一根向量线传递一组坐标。X、Y、Z 默认都是 0。展开节点，填入 X = 3、Y = 4，右侧「向量」输出 (3, 4, 0)。把常量 12 接到 Z 旁的小方块，只覆盖 Z，输出变为 (3, 4, 12)。删线后 Z 恢复手填值 0。蓝图计算机、编程计算机和数控齿轮箱都支持这十种向量节点。

**Description (English)**

Send three coordinates along one vector wire. X, Y and Z all start at 0. Expand the node and enter X = 3 and Y = 4. The Vec pin outputs (3, 4, 0). Wire a Constant set to 12 to the square beside Z. This overrides only Z, giving (3, 4, 12). Remove the wire to restore the manual Z value of 0. All ten vector nodes are available on the Blueprint Computer, Program Computer and CNC Gearbox.

---

## 103. 向量合成 / Vec3 Join

- **枚举名 / Type**: `VEC3_JOIN` · 稳定 id: `vec3_join`
- **接口 / Interface**: 3 入 in → 1 出 out

**说明（中文）**

把三路独立变化的数值合成一个向量。左侧从上到下是 X、Y、Z，分别接入 3、4、12，右侧就输出 (3, 4, 12)。哪一行留空，那个分量就取 0。例如只接 X 和 Z，可以让位移保持水平。

**Description (English)**

Combine three independent numbers into one vector. The inputs are X, Y and Z from top to bottom. Wire in 3, 4 and 12 respectively to get (3, 4, 12). Each unwired component defaults to 0. For horizontal movement, connect just X and Z.

---

## 104. 向量拆分 / Vec3 Split

- **枚举名 / Type**: `VEC3_SPLIT` · 稳定 id: `vec3_split`
- **接口 / Interface**: 1 入 in → 3 出 out

**说明（中文）**

把一个向量拆成三路数值。右侧从上到下是 X、Y、Z。练习中已接好 (3, 4, 12)。要查看高度，把中间的 Y 接到「信号探针」，读数为 4。改接 X 会读到 3，改接 Z 会读到 12。向量输入留空时，三路都输出 0。

**Description (English)**

Split a vector into three numbers. The outputs are X, Y and Z from top to bottom. The exercise starts with (3, 4, 12) connected. To check the height, wire the middle output, Y, to Signal Probe. It reads 4. Try X for 3 or Z for 12. With no vector connected, all three outputs read 0.

---

## 105. 向量加 / Vec3 Add

- **枚举名 / Type**: `VEC3_ADD` · 稳定 id: `vec3_add`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

把位置接到 A，偏移量接到 B，得到移动后的位置。节点把两个向量的对应分量相加。例如 (3, 4, 0) 加 (1, 2, 3) 得到 (4, 6, 3)。交换 A、B，结果不变。只接一路时，输出就是接入的向量。

**Description (English)**

Connect a position to A and an offset to B to get the new position. The node adds matching components of the two vectors. For example, (3, 4, 0) plus (1, 2, 3) gives (4, 6, 3). Swapping A and B gives the same result. With only one input connected, that vector passes through unchanged.

---

## 106. 向量减 / Vec3 Sub

- **枚举名 / Type**: `VEC3_SUB` · 稳定 id: `vec3_sub`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

求从起点到终点的位移时，把终点接到 A，起点接到 B。节点按分量计算 A − B。A 接 (3, 4, 0)、B 接 (1, 2, 3)，输出 (2, 2, −3)。交换两根线，位移反向，变为 (−2, −2, 3)。两点重合时输出零向量。

**Description (English)**

To find the displacement from a starting point to a destination, connect the destination to A and the start to B. The node computes A − B component by component. With (3, 4, 0) on A and (1, 2, 3) on B, the output is (2, 2, −3). Swapping the wires reverses the displacement to (−2, −2, 3). Identical points give the zero vector.

---

## 107. 向量缩放 / Vec3 Scale

- **枚举名 / Type**: `VEC3_SCALE` · 稳定 id: `vec3_scale`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

把位移向量接到上方的「向量」，把一个数接到下方的 k。每个分量都乘以 k。输入 (3, 4, 0) 时，k 接 −2 会反向移动两倍距离，输出 (−6, −8, 0)。换成 0.5，沿原方向移动一半距离，输出 (1.5, 2, 0)。k 留空按 0 算，输出零向量。

**Description (English)**

Connect a displacement vector to the upper Vec pin and a number to the lower k pin. Each component is multiplied by k. With (3, 4, 0) and k = −2, the result is (−6, −8, 0), twice as far in the opposite direction. Set k to 0.5 for half the distance in the original direction, (1.5, 2, 0). An unwired k defaults to 0, giving the zero vector.

---

## 108. 点积 / Vec3 Dot

- **枚举名 / Type**: `VEC3_DOT` · 稳定 id: `vec3_dot`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

要判断目标是否在前方，把朝向向量接到 A，从自身指向目标的位移接到 B。对应分量相乘再求和，得到一个浮点数。正数表示前方，负数表示后方。X 轴单位向量 (1, 0, 0) 与 Y 轴单位向量 (0, 1, 0) 互相垂直，点积为 0。任一路是零向量时也输出 0。

**Description (English)**

To check whether a target is ahead, connect your forward vector to A and the displacement from you to the target to B. The node multiplies matching components and adds the products to give one number. Positive means ahead and negative means behind. The unit X vector (1, 0, 0) and unit Y vector (0, 1, 0) are perpendicular, so their dot product is 0. A zero vector on either input also gives 0.

---

## 109. 叉积 / Vec3 Cross

- **枚举名 / Type**: `VEC3_CROSS` · 稳定 id: `vec3_cross`
- **接口 / Interface**: 2 入 in → 1 出 out

**说明（中文）**

用两个不平行的方向求垂直于它们所在平面的向量。叉积 A × B 的方向遵循右手定则。A 接 (1, 0, 0)、B 接 (0, 1, 0)，输出 (0, 0, 1)，指向正 Z。交换 A、B，输出 (0, 0, −1)，指向负 Z。两个向量平行、反向或有一个为零时，输出零向量。

**Description (English)**

Use two nonparallel directions to find a vector perpendicular to their plane. The cross product A × B follows the right-hand rule. Connect (1, 0, 0) to A and (0, 1, 0) to B to get (0, 0, 1), pointing along positive Z. Swap A and B to get (0, 0, −1), pointing along negative Z. Parallel or opposite vectors give the zero vector, as does a zero vector on either input.

---

## 110. 向量长度 / Vec3 Length

- **枚举名 / Type**: `VEC3_LENGTH` · 稳定 id: `vec3_length`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

把「向量减」算出的位移接进来，就能得到两点间的直线距离。节点将 X、Y、Z 的平方相加再开平方，输出一个非负浮点数。例如 (3, 4, 0) 的长度是 5。接入零向量或留空时，长度为 0。

**Description (English)**

Connect the displacement from Vec3 Sub to measure the straight-line distance between two points. The node squares X, Y and Z, adds the squares and takes the square root. The output is one nonnegative number. For example, (3, 4, 0) has length 5. A zero vector or an unwired input gives 0.

---

## 111. 向量归一化 / Vec3 Normalize

- **枚举名 / Type**: `VEC3_NORMALIZE` · 稳定 id: `vec3_normalize`
- **接口 / Interface**: 1 入 in → 1 出 out

**说明（中文）**

要沿目标方向前进固定距离，先把位移向量归一化，再用「向量缩放」设定距离。归一化把各分量除以向量长度，保留方向，让长度变为 1。例如 (3, 4, 0) 的长度是 5，归一化后得到 (0.6, 0.8, 0)。输入为零向量或留空时，输出仍是零向量。

**Description (English)**

To move a fixed distance toward a target, normalize the displacement and then set the distance with Vec3 Scale. Dividing each component by the vector’s length preserves its direction and gives it length 1. For example, (3, 4, 0) has length 5 and becomes (0.6, 0.8, 0). A zero vector or an unwired input gives the zero vector.

---
