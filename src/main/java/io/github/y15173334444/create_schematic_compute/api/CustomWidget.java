package io.github.y15173334444.create_schematic_compute.api;

/**
 * 自定义节点编辑区的组件声明（本模组公开 API 的组成部分）。值类型 —— 只含 JDK 标量，
 * 零图域类型。组件是<b>参数绑定</b>的：它不改写协议，只把某个 NUMBER 参数以步进、循环
 * 或滑块的形式呈现，点击/拖动仍然走既有的参数写 op（服务端按既有校验裁定）。
 *
 * <p><b>步进（{@link Kind#STEPPER}）</b>：一行「[-] 数值 [+ ]」，点击左右半区按
 * {@link #step} 增减并钳制。</p>
 *
 * <p><b>循环（{@link Kind#CYCLER}）</b>：一行「参数键: 当前值 ▸」，点击把参数在
 * {@code 0..states-1} 间循环。</p>
 *
 * <p><b>滑块（{@link Kind#SLIDER}）</b>：一行轨道 + 拇指，拖动拇指或点击轨道把参数
 * 映射到 {@code [min, max]}，按 {@link #step} 量化；值写入仍走既有 SET_PARAM op。</p>
 *
 * <p><b>接入只读（{@link #pin}）</b>：组件可绑定一个输入引脚序号（{@code -1} = 不绑定）。
 * 该引脚<b>有连线</b>时组件转为只读反馈：显示连线来的值、吃掉点击/拖动但不发 op——
 * 「未接入 = 手动可调；接入 = 控件只读、显示反馈值」（附属节点套件的统一口径）。
 * 绑定引脚须在 schema 的输入引脚范围内（构造期跨字段校验）。</p>
 *
 * <p><b>行账本</b>：每个组件占一行，紧跟在字段行、BOOL 行、ITEM 行之后，计入节点编辑区
 * 的高度账本（渲染、命中、裁剪三方同源）。声明顺序即显示顺序。</p>
 *
 * <p>An edit-area widget declaration for a custom node (part of this mod's public API).
 * A pure value type — JDK scalars only, zero graph-domain types. Widgets are
 * <b>parameter-bound</b>: they do not change the protocol; they render one NUMBER param as
 * a stepper, cycler or slider, and clicks/drags ride the existing parameter-write op (the
 * server rules with its existing checks). A widget may bind one input pin index
 * ({@code -1} = unbound); once that pin is <b>connected</b> the widget turns read-only:
 * it shows the wire value and swallows clicks/drags without sending an op — the kit's
 * uniform rule "unconnected = manual; connected = read-only feedback". The bound pin must
 * be inside the schema's input range (checked at construction). Each widget occupies one
 * row after the field, BOOL and ITEM rows and counts into the edit-area height ledger
 * (rendering, hit-testing and culling share one source); declaration order is display
 * order.</p>
 *
 * @param paramKey 绑定的 NUMBER 参数键（须在 schema 的 params 中声明）/ the bound NUMBER param key (must be declared in the schema's params)
 * @param kind 组件类型 / the widget kind
 * @param step 步进量（STEPPER 有限非零；SLIDER 有限正数，兼作量化步长；CYCLER 为 0）
 *             / the step (STEPPER: finite non-zero; SLIDER: finite positive, also the quantization step; CYCLER: zero)
 * @param states 循环状态数（仅 CYCLER，2..{@value #MAX_CYCLER_STATES}）/ the cycle state count (CYCLER only, 2..{@value #MAX_CYCLER_STATES})
 * @param min 滑块下限（仅 SLIDER；其余为 0）/ the slider minimum (SLIDER only; 0 otherwise)
 * @param max 滑块上限（仅 SLIDER；其余为 0）/ the slider maximum (SLIDER only; 0 otherwise)
 * @param pin 绑定的输入引脚序号（-1 = 不绑定；接入时组件只读）/ the bound input-pin index (-1 = unbound; the widget is read-only while connected)
 */
public record CustomWidget(String paramKey, Kind kind, float step, int states,
                           float min, float max, int pin) {

    /** 循环按钮的状态数上限。/ the upper bound on a cycler's state count. */
    public static final int MAX_CYCLER_STATES = 64;

    /** 组件类型。/ the widget kind. */
    public enum Kind {
        /** 数值步进按钮（左右半区 ± step）/ a numeric stepper (left/right halves step by ± step). */
        STEPPER,
        /** 数值循环按钮（0..states-1 循环）/ a numeric cycler (cycles 0..states-1). */
        CYCLER,
        /** 数值滑块（拖动/点击轨道，映射到 [min,max] 并按 step 量化）/ a numeric slider
         *  (drag or rail-click, mapped to [min,max] and quantized by step). */
        SLIDER
    }

    /** 兼容构造（无范围、不绑引脚）：附属旧源码不改也能编（min=max=0，pin=-1）。
     *  Compatibility constructor (no range, no pin binding): earlier provider sources keep
     *  compiling unchanged (min=max=0, pin=-1).
     *  @param paramKey 参数键 / the param key
     *  @param kind 类型 / the kind
     *  @param step 步进量 / the step
     *  @param states 循环状态数 / the cycle state count */
    public CustomWidget(String paramKey, Kind kind, float step, int states) {
        this(paramKey, kind, step, states, 0f, 0f, -1);
    }

    /** 校验并规范化：参数键非空、类型非空、引脚序号 ≥ -1；STEPPER 的 {@code step} 有限且非零、
     *  SLIDER 的 {@code min < max} 且 {@code step > 0}、CYCLER 的 {@code states} 在 [2, MAX] 内。
     *  <p>Validates and normalizes: a non-empty param key, a non-null kind and a pin index
     *  ≥ -1; a STEPPER needs a finite non-zero step, a SLIDER a finite range with
     *  {@code min < max} and {@code step > 0}, a CYCLER a state count in [2, MAX].</p> */
    public CustomWidget {
        if (paramKey == null || paramKey.isEmpty())
            throw new IllegalArgumentException("CustomWidget paramKey must not be empty");
        if (kind == null)
            throw new IllegalArgumentException("CustomWidget kind must not be null: " + paramKey);
        if (pin < -1)
            throw new IllegalArgumentException("CustomWidget pin must be -1 or a pin index: " + pin);
        switch (kind) {
            case STEPPER -> {
                if (!Float.isFinite(step) || step == 0f)
                    throw new IllegalArgumentException("CustomWidget STEPPER needs a finite non-zero step: " + paramKey);
                if (states != 0)
                    throw new IllegalArgumentException("CustomWidget STEPPER leaves states at 0: " + paramKey);
                if (min != 0f || max != 0f)
                    throw new IllegalArgumentException("CustomWidget STEPPER leaves min/max at 0: " + paramKey);
            }
            case CYCLER -> {
                if (states < 2 || states > MAX_CYCLER_STATES)
                    throw new IllegalArgumentException("CustomWidget CYCLER states must be in [2, "
                        + MAX_CYCLER_STATES + "], got " + states + " for " + paramKey);
                if (step != 0f)
                    throw new IllegalArgumentException("CustomWidget CYCLER leaves step at 0: " + paramKey);
                if (min != 0f || max != 0f)
                    throw new IllegalArgumentException("CustomWidget CYCLER leaves min/max at 0: " + paramKey);
            }
            case SLIDER -> {
                if (!Float.isFinite(step) || step <= 0f)
                    throw new IllegalArgumentException("CustomWidget SLIDER needs a finite positive step: " + paramKey);
                if (!Float.isFinite(min) || !Float.isFinite(max) || !(min < max))
                    throw new IllegalArgumentException("CustomWidget SLIDER needs a finite min < max: "
                        + min + ".." + max + " for " + paramKey);
                if (states != 0)
                    throw new IllegalArgumentException("CustomWidget SLIDER leaves states at 0: " + paramKey);
            }
            default -> throw new IllegalArgumentException("Unhandled CustomWidget kind: " + kind);
        }
    }

    /** 步进按钮（不绑引脚）。/ a stepper widget (no pin).
     *  @param paramKey 绑定的 NUMBER 参数键 / the bound NUMBER param key
     *  @param step 步进量（有限非零）/ the step (finite, non-zero)
     *  @return 步进声明 / the stepper declaration */
    public static CustomWidget stepper(String paramKey, float step) {
        return new CustomWidget(paramKey, Kind.STEPPER, step, 0);
    }

    /** 步进按钮（绑定输入引脚，接入只读）。/ a stepper widget bound to an input pin
     *  (read-only while connected).
     *  @param paramKey 参数键 / the param key
     *  @param step 步进量 / the step
     *  @param pin 输入引脚序号 / the input-pin index
     *  @return 步进声明 / the stepper declaration */
    public static CustomWidget stepper(String paramKey, float step, int pin) {
        return new CustomWidget(paramKey, Kind.STEPPER, step, 0, 0f, 0f, pin);
    }

    /** 循环按钮（不绑引脚）。/ a cycler widget (no pin).
     *  @param paramKey 绑定的 NUMBER 参数键 / the bound NUMBER param key
     *  @param states 循环状态数（2..64）/ the cycle state count (2..64)
     *  @return 循环声明 / the cycler declaration */
    public static CustomWidget cycler(String paramKey, int states) {
        return new CustomWidget(paramKey, Kind.CYCLER, 0f, states);
    }

    /** 循环按钮（绑定输入引脚，接入只读）。/ a cycler widget bound to an input pin
     *  (read-only while connected).
     *  @param paramKey 参数键 / the param key
     *  @param states 状态数 / the state count
     *  @param pin 输入引脚序号 / the input-pin index
     *  @return 循环声明 / the cycler declaration */
    public static CustomWidget cycler(String paramKey, int states, int pin) {
        return new CustomWidget(paramKey, Kind.CYCLER, 0f, states, 0f, 0f, pin);
    }

    /** 滑块（不绑引脚）。/ a slider widget (no pin).
     *  @param paramKey 绑定的 NUMBER 参数键 / the bound NUMBER param key
     *  @param min 下限 / the minimum
     *  @param max 上限 / the maximum
     *  @param step 量化步长（&gt; 0）/ the quantization step (&gt; 0)
     *  @return 滑块声明 / the slider declaration */
    public static CustomWidget slider(String paramKey, float min, float max, float step) {
        return new CustomWidget(paramKey, Kind.SLIDER, step, 0, min, max, -1);
    }

    /** 滑块（绑定输入引脚，接入只读）。/ a slider widget bound to an input pin
     *  (read-only while connected).
     *  @param paramKey 参数键 / the param key
     *  @param min 下限 / the minimum
     *  @param max 上限 / the maximum
     *  @param step 量化步长 / the quantization step
     *  @param pin 输入引脚序号 / the input-pin index
     *  @return 滑块声明 / the slider declaration */
    public static CustomWidget slider(String paramKey, float min, float max, float step, int pin) {
        return new CustomWidget(paramKey, Kind.SLIDER, step, 0, min, max, pin);
    }
}
