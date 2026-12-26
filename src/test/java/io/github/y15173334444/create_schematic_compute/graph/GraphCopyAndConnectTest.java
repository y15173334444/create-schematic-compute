package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 复制带连线的回归锚（2026-12-05 实机缺陷：多选带连线复制后断线）：复制冲刷曾漏发
 * 引脚声明（连接 pinId 的类型段由声明生成，服务端槽位缺省 FLOAT 生成 "float:a"，
 * ADD_CONN 解析不到按「不整数回落」纪律静默丢线），且复制侧落线无视返回值。
 *
 * <p>Regression anchors for the copy-with-wires defect (in-game 2026-12-05: duplicating a
 * selection with wires dropped them): the copy flush never synced the pin declarations —
 * a connection pinId's type segment is generated from the declaration, the server's default
 * FLOAT slot generated "float:a", ADD_CONN failed to resolve and silently dropped the wire
 * under the "no integer fallback" discipline — and the local landing ignored its result.</p>
 */
class GraphCopyAndConnectTest {

    /** 全局静态态用完即清（CONTRIBUTING 硬要求；FormulaBatchTest 同款）。
     *  Global static state is cleaned up after use (CONTRIBUTING's hard rule; same as FormulaBatchTest). */
    @AfterEach
    void resetTickState() {
        FormulaCompute.beginTick();
    }

    private static int countWires(NodeGraph g) {
        return g.connections.size();
    }

    /** duplicateSelection 本地复制同型（含 pinId 回落索引的落线纪律）。
     *  Mirror of duplicateSelection's local copy (including the pinId-miss → index-fallback
     *  landing discipline). */
    private static void duplicateLocalWires(NodeGraph g, List<GraphNode> selection) {
        var idMap = new java.util.HashMap<Integer, Integer>();
        for (GraphNode n : selection) {
            int tempId = g.nextNodeId++;
            var dup = n.shallowCopyWithNewId(tempId);
            dup.x += 30;
            dup.y += 30;
            if (dup.type == NodeType.BUS_OUT) {
                dup.signalName = "";
                dup.displayText = "";
            }
            g.adoptNode(dup);
            idMap.put(n.id, dup.id);
        }
        for (var conn : List.copyOf(g.connections)) {
            if (idMap.containsKey(conn.fromId) && idMap.containsKey(conn.toId)) {
                int fromNew = idMap.get(conn.fromId);
                int toNew = idMap.get(conn.toId);
                boolean ok = (conn.fromPinId != null && conn.toPinId != null)
                    && g.addConnectionWithPinIds(fromNew, conn.fromPinId, toNew, conn.toPinId);
                if (!ok) ok = g.addConnection(fromNew, conn.fromPin, toNew, conn.toPin);
                assertTrue(ok, "every copied wire must land (a silent drop = the broken-wires bug)"
                    + " fromPinId=" + conn.fromPinId + " toPinId=" + conn.toPinId);
            }
        }
    }

    @Test
    @DisplayName("duplicate keeps every copied wire (BUS_OUT band pin included)")
    void duplicateKeepsWires() {
        var g = new NodeGraph();
        var c = g.addNode(NodeType.CONST, 0, 0);
        c.params[0] = 7f;
        var busOut = g.addNode(NodeType.BUS_OUT, 200, 0);
        busOut.signalName = "chan";
        busOut.signalBands = new java.util.ArrayList<>(List.of("a"));
        busOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.FLOAT));
        assertTrue(g.addConnection(c.id, 0, busOut.id, 0), "publisher wire lands");
        int before = countWires(g);

        duplicateLocalWires(g, List.of(c, busOut));
        assertEquals(before * 2, countWires(g), "original + duplicate wires all present");
    }

    @Test
    @DisplayName("duplicate keeps a FORMULA -> BUS_OUT wire (un-parsed script shape included)")
    void duplicateKeepsFormulaWires() {
        var g = new NodeGraph();
        var f = g.addNode(NodeType.FORMULA, 0, 0);
        f.formula = "y = a + 1.0\n@output y";
        f.ensureScriptParsed();
        var busOut = g.addNode(NodeType.BUS_OUT, 200, 0);
        busOut.signalName = "chan";
        busOut.signalBands = new java.util.ArrayList<>(List.of("a"));
        busOut.bandTypes = new java.util.ArrayList<>(List.of(PinType.AUDIO));
        assertTrue(g.addConnection(f.id, 0, busOut.id, 0), "formula -> band wire lands");
        int before = countWires(g);

        duplicateLocalWires(g, List.of(f, busOut));
        assertEquals(before * 2, countWires(g), "original + duplicate FORMULA wires all present");
    }
}
