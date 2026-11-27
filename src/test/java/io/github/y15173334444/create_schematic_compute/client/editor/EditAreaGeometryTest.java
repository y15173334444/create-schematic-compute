package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 编辑区几何单源的账本回归：行 Y / 频率行 Y / 编辑区顶部 / 频段引脚 Y 的取数公式
 * 只有 EditAreaGeometry 一处拼写，本测试把该拼写钉成锚。
 * Ledger regression for the edit-area geometry single source: the row-Y / frequency-row-Y
 * / edit-area-top / band-pin-Y formulas are spelled only in EditAreaGeometry; this test
 * pins that spelling down.
 */
class EditAreaGeometryTest {

    private static GraphNode node(NodeType type) {
        return new GraphNode(1, type, 0, 0);
    }

    @Test
    void rowLedger() {
        assertEquals(4, EditAreaGeometry.rowY(0, 0));
        assertEquals(104, EditAreaGeometry.rowY(100, 0));
        assertEquals(158, EditAreaGeometry.rowY(100, 3));
        assertEquals(62, EditAreaGeometry.freqRowY(0, 3));
        assertEquals(144, EditAreaGeometry.freqRowY(100, 2));
    }

    @Test
    void editAreaTopMatchesFormula() {
        var n = node(NodeType.ADD);
        int insOuts = n.functionalInputs() + n.outputs();
        assertEquals((int)(NodeRenderer.HH + NodeRenderer.PH * insOuts + 4 / 1f),
            EditAreaGeometry.editAreaTop(n, 1f));
        assertEquals((int)(NodeRenderer.HH + NodeRenderer.PH * insOuts + 4 / 0.5),
            EditAreaGeometry.editAreaTop(n, 0.5));
    }

    @Test
    void bandPinYIsTopPlusThirtyPlusRow() {
        var n = node(NodeType.BUS_IN);
        int top = EditAreaGeometry.editAreaTop(n, 1.0);
        assertEquals(top + 30, EditAreaGeometry.bandPinY(n, 0, 1.0));
        assertEquals(top + 30 + 2 * 18, EditAreaGeometry.bandPinY(n, 2, 1.0));
    }
}
