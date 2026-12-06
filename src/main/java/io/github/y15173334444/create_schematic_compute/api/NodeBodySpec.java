package io.github.y15173334444.create_schematic_compute.api;

/**
 * 自定义节点的体部带几何声明（本模组公开 API 的组成部分）。值类型 —— 只含 JDK 标量，
 * 零图域类型、零 Create/Sable 类型。体部带 = 节点引脚行之下、边框之内的绘制区域，
 * 与内置调试节点的图表带同槽位；第三方画笔（{@code api.client}）在其中自绘内容。
 *
 * <p><b>为什么在 schema 里声明</b>：宽高是节点形状的一部分，唯一权威是节点的几何单源
 * （渲染、裁剪、命中索引、连线根共用）。画笔自报尺寸会让绘制与命中漂移，因此几何随
 * schema 注册、由本模组内部统一读取。</p>
 *
 * <p><b>缺席语义</b>：未声明（{@link #NONE}）时节点保持通用外观与默认尺寸；提供方缺席时
 * schema 未解析，节点回退默认几何（占位壳）。</p>
 *
 * <p>The body-band geometry declaration for a custom node (part of this mod's public API).
 * A pure value type — JDK scalars only, zero graph-domain and zero Create/Sable types.
 * The body band is the drawing area below the pin rows and inside the frame, the same slot
 * as the built-in debug nodes' chart bands; the third-party painter ({@code api.client})
 * draws inside it.</p>
 *
 * <p>Why the schema carries it: width and height are part of the node's shape, whose single
 * source of truth is the geometry ledger shared by rendering, culling, hit-testing and wire
 * roots. A painter-reported size would let drawing and hit-testing drift apart, so the
 * geometry registers with the schema and is read by this mod internally.</p>
 *
 * @param extraWidth 追加在节点总宽上的宽度（0 = 默认宽）/ width added to the node's total width (0 = default width)
 * @param extraHeight 追加在通用体（标题行 + 引脚行）之下的体部带高度（0 = 无体部带）/ the band height added below the generic body (0 = no band)
 */
public record NodeBodySpec(int extraWidth, int extraHeight) {

    /** 体部带追加宽度的上限（防荒诞形状；构造期校验）。/ cap on the added width (guards against absurd shapes; checked at construction). */
    public static final int MAX_EXTRA_WIDTH = 320;

    /** 体部带追加高度的上限（防荒诞形状；构造期校验）。/ cap on the band height (guards against absurd shapes; checked at construction). */
    public static final int MAX_EXTRA_HEIGHT = 400;

    /** 无体部带（通用外观）/ no body band (the generic look). */
    public static final NodeBodySpec NONE = new NodeBodySpec(0, 0);

    /** 校验范围：两值均须在 [0, MAX] 内；越界抛 {@link IllegalArgumentException}（提供方 bug，
     *  启动即炸——与 schema 其它声明的失败口径一致）。
     *  <p>Validates the ranges: both values must lie in [0, MAX]; out of range throws
     *  {@link IllegalArgumentException} (a provider bug, fail-fast at startup — the same
     *  failure stance as the rest of the schema).</p> */
    public NodeBodySpec {
        if (extraWidth < 0 || extraWidth > MAX_EXTRA_WIDTH)
            throw new IllegalArgumentException("NodeBodySpec extraWidth must be in [0, "
                + MAX_EXTRA_WIDTH + "], got " + extraWidth);
        if (extraHeight < 0 || extraHeight > MAX_EXTRA_HEIGHT)
            throw new IllegalArgumentException("NodeBodySpec extraHeight must be in [0, "
                + MAX_EXTRA_HEIGHT + "], got " + extraHeight);
    }

    /** 是否未声明体部带。/ whether no body band is declared.
     *  @return 两值均为 0 时为 true / true when both values are zero */
    public boolean isEmpty() {
        return extraWidth == 0 && extraHeight == 0;
    }
}
