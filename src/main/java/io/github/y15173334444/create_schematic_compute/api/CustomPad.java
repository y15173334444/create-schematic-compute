package io.github.y15173334444.create_schematic_compute.api;

/**
 * 自定义节点编辑区的二维面板声明（本模组公开 API 的组成部分）。值类型 —— 只含 JDK
 * 标量，零图域类型。一个面板绑定<b>两个</b> NUMBER 参数（x/y 两轴），在编辑区占一个
 * 方块区域：拖动光标把两轴同时映射到各自范围，写入仍走既有的参数写 op。
 *
 * <p><b>接入只读</b>：两轴各可绑定一个输入引脚序号（{@code -1} = 不绑定）。某一轴的
 * 引脚<b>有连线</b>时，该轴转为只读反馈（显示连线来的值、拖动不改它）；两轴都接入时
 * 整个面板只读。绑定引脚须在 schema 的输入引脚范围内（构造期跨字段校验）。</p>
 *
 * <p><b>几何</b>：面板占 {@value #PAD_ROWS} 行高（与编辑区行账本同源），宽度 = 内容宽；
 * x 轴右增、y 轴上增（屏幕上向北为正）。</p>
 *
 * <p>A two-dimensional pad declaration for a custom node's edit area (part of this mod's
 * public API). A pure value type — JDK scalars only, zero graph-domain types. One pad
 * binds <b>two</b> NUMBER params (the x/y axes) and occupies a square block in the edit
 * area: dragging the cursor maps both axes into their ranges at once, and writes ride the
 * existing parameter-write op. Each axis may bind an input pin ({@code -1} = unbound);
 * once an axis's pin is <b>connected</b> that axis turns read-only feedback (shows the wire
 * value, dragging never moves it), and with both axes connected the whole pad is
 * read-only. Bound pins must be inside the schema's input range (checked at construction).
 * The pad occupies {@value #PAD_ROWS} ledger rows; x grows right, y grows up (north on
 * screen is positive).</p>
 *
 * @param xParamKey 绑定的 x 轴 NUMBER 参数键 / the bound x-axis NUMBER param key
 * @param yParamKey 绑定的 y 轴 NUMBER 参数键 / the bound y-axis NUMBER param key
 * @param xPin x 轴绑定的输入引脚序号（-1 = 不绑定）/ the x-axis input-pin index (-1 = unbound)
 * @param yPin y 轴绑定的输入引脚序号（-1 = 不绑定）/ the y-axis input-pin index (-1 = unbound)
 * @param minX x 轴下限 / the x-axis minimum
 * @param maxX x 轴上限 / the x-axis maximum
 * @param minY y 轴下限 / the y-axis minimum
 * @param maxY y 轴上限 / the y-axis maximum
 */
public record CustomPad(String xParamKey, String yParamKey, int xPin, int yPin,
                        float minX, float maxX, float minY, float maxY) {

    /** 面板占用的行账本行数（4 行 = 72px，与 18px 行账本同源）。/ ledger rows a pad
     *  occupies (4 rows = 72px, the same 18px row ledger). */
    public static final int PAD_ROWS = 4;

    /** 兼容构造：-1..1 双轴，不绑引脚。/ Compatibility constructor: -1..1 on both axes,
     *  no pin binding.
     *  @param xParamKey x 参数键 / the x param key
     *  @param yParamKey y 参数键 / the y param key */
    public CustomPad(String xParamKey, String yParamKey) {
        this(xParamKey, yParamKey, -1, -1, -1f, 1f, -1f, 1f);
    }

    /** 构造：-1..1 双轴，带引脚绑定。/ Constructor: -1..1 on both axes with pin binding.
     *  @param xParamKey x 参数键 / the x param key
     *  @param yParamKey y 参数键 / the y param key
     *  @param xPin x 轴引脚 / the x-axis pin
     *  @param yPin y 轴引脚 / the y-axis pin */
    public CustomPad(String xParamKey, String yParamKey, int xPin, int yPin) {
        this(xParamKey, yParamKey, xPin, yPin, -1f, 1f, -1f, 1f);
    }

    /** 校验并规范化：两键非空且互异、引脚序号 ≥ -1、两轴范围有限且 min &lt; max。
     *  <p>Validates and normalizes: both keys non-empty and distinct, pin indexes ≥ -1,
     *  and both axis ranges finite with min &lt; max.</p> */
    public CustomPad {
        if (xParamKey == null || xParamKey.isEmpty() || yParamKey == null || yParamKey.isEmpty())
            throw new IllegalArgumentException("CustomPad param keys must not be empty");
        if (xParamKey.equals(yParamKey))
            throw new IllegalArgumentException("CustomPad needs two distinct param keys, both are '"
                + xParamKey + "'");
        if (xPin < -1 || yPin < -1)
            throw new IllegalArgumentException("CustomPad pins must be -1 or a pin index: "
                + xPin + "/" + yPin);
        if (!Float.isFinite(minX) || !Float.isFinite(maxX) || !(minX < maxX))
            throw new IllegalArgumentException("CustomPad x range must be finite min < max: "
                + minX + ".." + maxX);
        if (!Float.isFinite(minY) || !Float.isFinite(maxY) || !(minY < maxY))
            throw new IllegalArgumentException("CustomPad y range must be finite min < max: "
                + minY + ".." + maxY);
    }
}
