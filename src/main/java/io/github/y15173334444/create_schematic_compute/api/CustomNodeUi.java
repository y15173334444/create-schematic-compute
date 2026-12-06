package io.github.y15173334444.create_schematic_compute.api;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 自定义节点的 UI 声明（本模组公开 API 的组成部分）：体部带几何 + 编辑区按钮。
 * 值类型 —— 只含本包值类型，零图域类型、零 Create/Sable 类型。
 *
 * <p><b>收编理由</b>：体部带尺寸与编辑区控件都是节点形态的一部分，随 schema 一次注册；
 * 几何进节点几何单源，控件行进编辑区高度账本（渲染、命中、裁剪三方同源）。</p>
 *
 * <p>组件的参数键必须指向 schema 已声明的 NUMBER 参数、且同一键至多一个组件——跨字段
 * 校验在 {@link CustomNodeType} 的构造期一次完成（本类只负责自身的键唯一性）。</p>
 *
 * <p>The UI declaration for a custom node (part of this mod's public API): body-band
 * geometry plus edit-area buttons. A pure value type — own-package value types only, zero
 * graph-domain and zero Create/Sable types. Grouped because both the band size and the
 * edit-area controls are part of the node's shape and register with the schema once: the
 * geometry into the node geometry ledger, the control rows into the edit-area height
 * ledger (rendering, hit-testing and culling share one source). Widget param keys must
 * point at declared NUMBER params and be unique per key — that cross-field check runs in
 * {@link CustomNodeType}'s construction (this class only guarantees its own key
 * uniqueness).</p>
 *
 * @param body 体部带几何（null 视为 {@link NodeBodySpec#NONE}）/ body-band geometry (null reads as NONE)
 * @param widgets 编辑区按钮（null 视为空；顺序即显示顺序）/ edit-area buttons (null reads as empty; order is display order)
 */
public record CustomNodeUi(NodeBodySpec body, List<CustomWidget> widgets) {

    /** 无 UI 声明（无体部带、无按钮）。/ no UI declaration (no band, no widgets). */
    public static final CustomNodeUi NONE = new CustomNodeUi(NodeBodySpec.NONE, List.of());

    /** 规范化并校验：body 缺省为 {@link NodeBodySpec#NONE}、widgets 缺省为空且做不可变拷贝；
     *  同一个参数键至多一个组件（重复抛 {@link IllegalArgumentException}）。
     *  <p>Normalizes and validates: a null body reads as {@link NodeBodySpec#NONE}, null
     *  widgets as empty with an immutable copy; at most one widget per param key (a
     *  duplicate throws {@link IllegalArgumentException}).</p> */
    public CustomNodeUi {
        body = body == null ? NodeBodySpec.NONE : body;
        widgets = widgets == null ? List.of() : List.copyOf(widgets);
        Set<String> seen = new HashSet<>();
        for (CustomWidget w : widgets)
            if (!seen.add(w.paramKey()))
                throw new IllegalArgumentException("Duplicate CustomWidget paramKey '" + w.paramKey() + "'");
    }

    /** 按钮数量 / the widget count.
     *  @return 按钮列表长度 / the length of the widget list */
    public int widgetCount() {
        return widgets.size();
    }

    /** 是否完全无 UI 声明 / whether nothing is declared.
     *  @return 无体部带且无按钮时为 true / true when there is no band and no widget */
    public boolean isEmpty() {
        return body.isEmpty() && widgets.isEmpty();
    }
}
