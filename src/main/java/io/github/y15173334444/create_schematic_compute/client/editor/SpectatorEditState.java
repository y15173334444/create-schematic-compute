package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.DebugSignals;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * AR 旁观编辑区。每块面板独享控件，只从图取值，不持有交互编辑器、草稿或提交动作。
 * AR spectator edit area. Each panel owns its widgets and reads values from the graph, with
 * no link to an interactive editor, pending drafts or commit actions.
 */
final class SpectatorEditState extends GraphEditor.EditState {
    private final GraphNode source;
    private final NodeType type;
    private final float[] params;
    private final String signalName, displayText, formula, customId;
    private final List<String> bands;
    private final Map<String, String> customText;
    private final int commentTextColor;

    SpectatorEditState(NodeGraph graph, GraphNode node) {
        this.graph = graph;
        source = node;
        type = node.type;
        params = node.params.clone();
        signalName = node.signalName;
        displayText = node.displayText;
        formula = node.formula;
        customId = node.customId;
        bands = node.signalBands == null ? null : List.copyOf(node.signalBands);
        customText = node.customTextParams == null ? null : Map.copyOf(node.customTextParams);
        commentTextColor = node.commentTextColor;

        var mc = Minecraft.getInstance();
        if (type != NodeType.CUSTOM) NodeEditStateFactory.addPreviewFields(this, node, mc);
        switch (type) {
            case PRIVATE_IN, PRIVATE_OUT -> text(signalName, 32);
            case BUS_IN, BUS_OUT -> {
                text(signalName, 32);
                fieldParamIndices.add(-1);
                for (int i = 0; i < node.bandCount(); i++) {
                    text(bands.get(i), 16);
                    fieldParamIndices.add(i);
                }
            }
            case TEXT -> {
                paramKeys = new String[]{"text", "color"};
                text(displayText, 256);
            }
            case DATA -> paramKeys = new String[]{"color"};
            case ENCAP_INPUT, ENCAP_OUTPUT -> {
                paramKeys = new String[]{"name"};
                text(displayText, 32);
            }
            case IMAGE, IMAGE_SEQUENCE -> {
                paramKeys = new String[]{"moveX", "moveY", "rotScl"};
                for (int i = 0; i < 3; i++) text(value(i, i == 2 ? 1f : 0.01f), 8);
            }
            case COMMENT -> {
                var comment = NodeEditStateFactory.createCommentField(mc, node);
                comment.setEditable(false);
                fields.add(comment);
            }
            case DEBUG_SIGNAL_GEN -> {
                int mode = params.length > 0 ? (int) params[0] : 0;
                int output = params.length > 1 ? (int) params[1] : 0;
                if (mode == DebugSignals.SET_FORMULA) text(formula, 256);
                if (mode == DebugSignals.SET_MANUAL) {
                    if (output == DebugSignals.OUT_FREQ) text(value(2, 1f / 20f), 12);
                    text(value(3, 1f), 12);
                }
            }
            case CUSTOM -> customFields();
            default -> { }
        }
    }

    /** 同 ID 可跨子图复用。比较快照而非引用，捕捉原地改值、等长频段改名。
     *  IDs can repeat across subgraphs. Value snapshots catch in-place updates and band renames. */
    boolean matches(NodeGraph graph, GraphNode node) {
        return this.graph == graph && source == node && type == node.type
            && Arrays.equals(params, node.params) && Objects.equals(bands, node.signalBands)
            && Objects.equals(signalName, node.signalName) && Objects.equals(displayText, node.displayText)
            && Objects.equals(formula, node.formula) && commentTextColor == node.commentTextColor
            && Objects.equals(customId, node.customId) && Objects.equals(customText, node.customTextParams);
    }

    private void customFields() {
        var spec = CustomNodeRegistry.get(customId);
        var schema = spec == null ? List.<CustomParam>of() : spec.params();
        paramKeys = schema.stream().map(CustomParam::key).toArray(String[]::new);
        for (int i = 0; i < schema.size(); i++) {
            var param = schema.get(i);
            if (param.kind() == CustomParam.ParamKind.NUMBER && param.fieldRow()) text(value(i, 0f), 12);
            else if (param.kind() == CustomParam.ParamKind.TEXT)
                text(customText == null ? "" : customText.getOrDefault(param.key(), ""), 64);
            else continue;
            fieldLabels.add(param.key());
        }
    }

    private String value(int index, float fallback) {
        return GraphEditor.ff3Faithful(index < params.length ? params[index] : fallback);
    }

    private void text(String value, int limit) {
        var box = new EditBox(Minecraft.getInstance().font, 0, 0, 60, 16, Component.empty());
        box.setMaxLength(limit);
        box.setValue(value);
        box.setEditable(false);
        fields.add(box);
    }
}
