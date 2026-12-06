package io.github.y15173334444.create_schematic_compute.api;

/**
 * 自定义节点编辑区的按钮声明（本模组公开 API 的组成部分）。值类型 —— 只含 JDK 标量，
 * 零图域类型。按钮是<b>参数绑定</b>的：它不改写协议，只把某个 NUMBER 参数以步进或循环
 * 的形式呈现，点击仍然走既有的参数写 op（服务端按既有校验裁定）。
 *
 * <p><b>步进（{@link Kind#STEPPER}）</b>：一行「[-] 数值 [+ ]」，点击左右半区按
 * {@link #step} 增减并钳制；语义同直接编辑该数值参数。</p>
 *
 * <p><b>循环（{@link Kind#CYCLER}）</b>：一行「参数键: 当前值 ▸」，点击把参数在
 * {@code 0..states-1} 间循环；用于枚举型数值参数。</p>
 *
 * <p><b>行账本</b>：每个组件占一行，紧跟在字段行、BOOL 行、ITEM 行之后，计入节点编辑区
 * 的高度账本（渲染、命中、裁剪三方同源）。声明顺序即显示顺序。</p>
 *
 * <p>An edit-area button declaration for a custom node (part of this mod's public API).
 * A pure value type — JDK scalars only, zero graph-domain types. Buttons are
 * <b>parameter-bound</b>: they do not change the protocol; they render one NUMBER param as
 * a stepper or a cycler, and clicks ride the existing parameter-write op (the server rules
 * with its existing checks). Each widget occupies one row after the field, BOOL and ITEM
 * rows and counts into the edit-area height ledger (rendering, hit-testing and culling share
 * one source); declaration order is display order.</p>
 *
 * @param paramKey 绑定的 NUMBER 参数键（须在 schema 的 params 中声明）/ the bound NUMBER param key (must be declared in the schema's params)
 * @param kind 组件类型 / the widget kind
 * @param step 步进量（仅 STEPPER；有限且非零）/ the step (STEPPER only; finite and non-zero)
 * @param states 循环状态数（仅 CYCLER，2..{@value #MAX_CYCLER_STATES}）/ the cycle state count (CYCLER only, 2..{@value #MAX_CYCLER_STATES})
 */
public record CustomWidget(String paramKey, Kind kind, float step, int states) {

    /** 循环按钮的状态数上限。/ the upper bound on a cycler's state count. */
    public static final int MAX_CYCLER_STATES = 64;

    /** 组件类型。/ the widget kind. */
    public enum Kind {
        /** 数值步进按钮（左右半区 ± step）/ a numeric stepper (left/right halves step by ± step). */
        STEPPER,
        /** 数值循环按钮（0..states-1 循环）/ a numeric cycler (cycles 0..states-1). */
        CYCLER
    }

    /** 校验并规范化：参数键非空、类型非空；STEPPER 的 {@code step} 有限且非零且
     *  {@code states} 为零；CYCLER 的 {@code states} 在 [2, MAX] 内且 {@code step} 为零。
     *  <p>Validates and normalizes: a non-empty param key and a non-null kind; a STEPPER
     *  needs a finite non-zero {@code step} and a zero {@code states}; a CYCLER needs
     *  {@code states} in [2, MAX] and a zero {@code step}.</p> */
    public CustomWidget {
        if (paramKey == null || paramKey.isEmpty())
            throw new IllegalArgumentException("CustomWidget paramKey must not be empty");
        if (kind == null)
            throw new IllegalArgumentException("CustomWidget kind must not be null: " + paramKey);
        switch (kind) {
            case STEPPER -> {
                if (!Float.isFinite(step) || step == 0f)
                    throw new IllegalArgumentException("CustomWidget STEPPER needs a finite non-zero step: " + paramKey);
                if (states != 0)
                    throw new IllegalArgumentException("CustomWidget STEPPER leaves states at 0: " + paramKey);
            }
            case CYCLER -> {
                if (states < 2 || states > MAX_CYCLER_STATES)
                    throw new IllegalArgumentException("CustomWidget CYCLER states must be in [2, "
                        + MAX_CYCLER_STATES + "], got " + states + " for " + paramKey);
                if (step != 0f)
                    throw new IllegalArgumentException("CustomWidget CYCLER leaves step at 0: " + paramKey);
            }
            default -> throw new IllegalArgumentException("Unhandled CustomWidget kind: " + kind);
        }
    }

    /** 步进按钮。/ a stepper widget.
     *  @param paramKey 绑定的 NUMBER 参数键 / the bound NUMBER param key
     *  @param step 步进量（有限非零）/ the step (finite, non-zero)
     *  @return 步进声明 / the stepper declaration */
    public static CustomWidget stepper(String paramKey, float step) {
        return new CustomWidget(paramKey, Kind.STEPPER, step, 0);
    }

    /** 循环按钮。/ a cycler widget.
     *  @param paramKey 绑定的 NUMBER 参数键 / the bound NUMBER param key
     *  @param states 循环状态数（2..64）/ the cycle state count (2..64)
     *  @return 循环声明 / the cycler declaration */
    public static CustomWidget cycler(String paramKey, int states) {
        return new CustomWidget(paramKey, Kind.CYCLER, 0f, states);
    }
}
