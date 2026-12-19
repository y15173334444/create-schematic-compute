package io.github.y15173334444.create_schematic_compute.api;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 自定义节点的 UI 声明（本模组公开 API 的组成部分）：体部带几何 + 编辑区组件 + 二维面板。
 * 值类型 —— 只含本包值类型，零图域类型、零 Create/Sable 类型。
 *
 * <p><b>收编理由</b>：体部带尺寸与编辑区控件都是节点形态的一部分，随 schema 一次注册；
 * 几何进节点几何单源，控件的行/方块进编辑区高度账本（渲染、命中、裁剪三方同源）。</p>
 *
 * <p>组件的参数键必须指向 schema 已声明的 NUMBER 参数、且同一键至多一个组件（widget 与
 * pad 合计）——跨字段校验在 {@link CustomNodeType} 的构造期一次完成（本类只负责自身的键
 * 唯一性）。</p>
 *
 * <p>The UI declaration for a custom node (part of this mod's public API): body-band
 * geometry plus edit-area widgets and two-dimensional pads. A pure value type — own-package
 * value types only, zero graph-domain and zero Create/Sable types. Grouped because the band
 * size and the edit-area controls are part of the node's shape and register with the schema
 * once: the geometry into the node geometry ledger, the control rows/blocks into the
 * edit-area height ledger (rendering, hit-testing and culling share one source). Widget and
 * pad param keys must point at declared NUMBER params and be unique per key across both
 * lists — that cross-field check runs in {@link CustomNodeType}'s construction (this class
 * only guarantees its own key uniqueness).</p>
 *
 * @param body 体部带几何（null 视为 {@link NodeBodySpec#NONE}）/ body-band geometry (null reads as NONE)
 * @param widgets 编辑区按钮（null 视为空；顺序即显示顺序）/ edit-area widgets (null reads as empty; order is display order)
 * @param pads 编辑区二维面板（null 视为空；渲染在 widget 行之前；顺序即显示顺序）/ edit-area
 *             two-dimensional pads (null reads as empty; drawn before the widget rows; order
 *             is display order)
 */
public record CustomNodeUi(NodeBodySpec body, List<CustomWidget> widgets, List<CustomPad> pads) {

    /** 无 UI 声明（无体部带、无组件）。/ no UI declaration (no band, no widgets).
     */
    public static final CustomNodeUi NONE = new CustomNodeUi(NodeBodySpec.NONE, List.of(), List.of());

    /** 兼容构造（无二维面板）：附属旧源码不改也能编。/ Compatibility constructor (no pads):
     *  earlier provider sources keep compiling unchanged.
     *  @param body 体部带 / the body band
     *  @param widgets 组件列表 / the widgets */
    public CustomNodeUi(NodeBodySpec body, List<CustomWidget> widgets) {
        this(body, widgets, List.of());
    }

    /** 规范化并校验：body 缺省为 {@link NodeBodySpec#NONE}、列表缺省为空且做不可变拷贝；
     *  同一个参数键至多一个组件（widget 与 pad 合计，重复抛 {@link IllegalArgumentException}）。
     *  <p>Normalizes and validates: a null body reads as {@link NodeBodySpec#NONE}, null
     *  lists as empty with immutable copies; at most one widget/pad per param key across
     *  both lists (a duplicate throws {@link IllegalArgumentException}).</p> */
    public CustomNodeUi {
        body = body == null ? NodeBodySpec.NONE : body;
        widgets = widgets == null ? List.of() : List.copyOf(widgets);
        pads = pads == null ? List.of() : List.copyOf(pads);
        Set<String> seen = new HashSet<>();
        for (CustomWidget w : widgets)
            if (!seen.add(w.paramKey()))
                throw new IllegalArgumentException("Duplicate CustomWidget paramKey '" + w.paramKey() + "'");
        for (CustomPad p : pads) {
            if (!seen.add(p.xParamKey()))
                throw new IllegalArgumentException("Duplicate CustomPad x param key '" + p.xParamKey() + "'");
            if (!seen.add(p.yParamKey()))
                throw new IllegalArgumentException("Duplicate CustomPad y param key '" + p.yParamKey() + "'");
        }
    }

    /** 组件数量 / the widget count.
     *  @return 按钮列表长度 / the length of the widget list */
    public int widgetCount() {
        return widgets.size();
    }

    /** 二维面板数量 / the pad count.
     *  @return 面板列表长度 / the length of the pad list */
    public int padCount() {
        return pads.size();
    }

    /** 是否完全无 UI 声明 / whether nothing is declared.
     *  @return 无体部带且无组件/面板时为 true / true when there is no band, widget or pad */
    public boolean isEmpty() {
        return body.isEmpty() && widgets.isEmpty() && pads.isEmpty();
    }
}
