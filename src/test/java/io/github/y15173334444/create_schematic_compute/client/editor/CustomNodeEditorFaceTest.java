package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 公开 API 波 1 批 C 客户端面的源码锚（GUI 面走源码锚——PixelEditorThemeAdoptionTest
 * 同款手法；行为面已由 CustomNodeFoundationTest/CustomItemSlotK15Test 覆盖）。钉住七处
 * 接线，防回潮：
 * ① NodeRenderer CUSTOM 标题走 schema；② 工厂 CUSTOM 面板（NUMBER/TEXT 控件、不入
 * fieldParamIndices）；③ EditPanel 字段标签、开关及轮选状态；④ GraphEditor 点击段
 * （TOGGLE_BOOL 带 paramIndex、ADD 发射带 customNodeId）；⑤ NodeAddMenu 注册表展开
 * （visibleCount/两类条目循环/hoveredCustomId）；⑥ 撤销（SET_CUSTOM_TEXT 逆 op +
 * REMOVE_NODE 逆 op 携 cid）；⑦ SpatialIndex.editHeight CUSTOM 行账 + BLUEPRINT 收编
 * CUSTOM 类。
 * Source anchors for the wave-1 batch-C client face (GUI surfaces anchor on source —
 * the PixelEditorThemeAdoptionTest pattern; the behavioural faces are covered by the
 * foundation/K15 tests). Seven wirings pinned against regression.
 */
class CustomNodeEditorFaceTest {

    private static String read(String rel) throws Exception {
        return Files.readString(Path.of(rel));
    }

    private static final String EDITOR = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/GraphEditor.java";
    private static final String RENDERER = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/NodeRenderer.java";
    private static final String FACTORY = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/NodeEditStateFactory.java";
    private static final String PANEL = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/EditPanel.java";
    private static final String MENU = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/NodeAddMenu.java";
    private static final String HISTORY = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/GraphOpHistory.java";
    private static final String SPATIAL = "src/main/java/io/github/y15173334444/create_schematic_compute/graph/SpatialIndex.java";
    private static final String POPUPS = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/GraphPopups.java";
    private static final String EDITAREA = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/GraphEditAreaClicks.java";
    private static final String ALLOWANCES = "src/main/java/io/github/y15173334444/create_schematic_compute/graph/BlockNodeAllowances.java";

    @Test
    @DisplayName("① 渲染器通过 CustomNodeText 读取附属节点标题")
    void rendererTitleFromSchema() throws Exception {
        String t = read(RENDERER);
        assertTrue(t.contains("CustomNodeText.title(spec)"), "CUSTOM 标题查当前语言，缺译时回退到 schema");
        assertTrue(t.contains("lastCustomMenuId()"), "菜单 customId 门面经渲染器委托");
    }

    @Test
    @DisplayName("② 工厂：CUSTOM 分支在前（自带 mc）、NUMBER/TEXT 控件、不入 fieldParamIndices")
    void factoryCustomPanel() throws Exception {
        String t = read(FACTORY);
        assertTrue(t.contains("NodeType.CUSTOM) {"), "CUSTOM 早分支存在");
        assertTrue(t.indexOf("NodeType.CUSTOM) {") < t.indexOf("s.paramKeys = node.type.paramNames.clone();"),
            "CUSTOM 分支必须先于通用 paramKeys 段");
        assertTrue(t.contains("SET_CUSTOM_TEXT"), "TEXT 控件走 SET_CUSTOM_TEXT");
        assertTrue(t.contains("CUSTOM 参数是控件不产引脚"), "不入 fieldParamIndices 的语义锚在");
    }

    @Test
    @DisplayName("③ EditPanel 按字段顺序取键，绘制本地化标签、占位文字和开关状态")
    void panelRowsAndLabels() throws Exception {
        String t = read(PANEL);
        assertTrue(t.contains("st.fieldLabels.get(i)"), "CUSTOM 标签走字段序平行表（审查 (c)3）");
        assertTrue(t.contains("CustomNodeText.param(node.customId, customKey)"));
        assertTrue(t.contains("CustomNodeText.placeholder(node.customId, customKey)"));
        assertTrue(t.contains("CustomNodeText.option(node.customId, key, on ? 1 : 0)"));
    }

    @Test
    @DisplayName("轮选状态名遵循二态阈值，多态保留非整数或越界反馈")
    void optionIndexForWireFeedback() {
        assertEquals(0, EditPanel.customOptionIndex(0.5f, 2));
        assertEquals(1, EditPanel.customOptionIndex(Math.nextUp(0.5f), 2));
        assertEquals(1, EditPanel.customOptionIndex(15f, 2));
        assertEquals(0, EditPanel.customOptionIndex(Float.POSITIVE_INFINITY, 2));
        assertEquals(0, EditPanel.customOptionIndex(Float.NaN, 2));
        assertEquals(2, EditPanel.customOptionIndex(2f, 3));
        assertEquals(-1, EditPanel.customOptionIndex(1.5f, 3));
        assertEquals(-1, EditPanel.customOptionIndex(-1f, 3));
        assertEquals(-1, EditPanel.customOptionIndex(3f, 3));
    }

    @Test
    @DisplayName("④ 点击段：TOGGLE_BOOL 带 paramIndex、ADD 发射带 customNodeId（两形态）")
    void clickSegmentsCarrySlots() throws Exception {
        String t = read(EDITOR);
        assertTrue(read(EDITAREA).contains("TOGGLE_BOOL,\n                            ed.host.getBlockPos(), ed.ownerNodeId(), en.id,\n                            0, null, 0f, 0f, 0, 0, 0, 0, bi, 0f, null,"),
            "CUSTOM BOOL 点击的 op 必须携带 paramIndex=bi");
        // 节点库拖动建点批：建点唯一落点收进 addNodeAtScreen（类型/customId 由磁贴命中
        // 携带，坐标是虚影左上角的 s2c）。锚点钉语义：CUSTOM 形态的本地建点与 op 都带 id。
        // Library drag-to-create batch: the single landing is addNodeAtScreen (type/customId
        // ride the tile hit; the coords are the ghost top-left through s2c). The anchors pin
        // the semantics: the CUSTOM shape carries the id in both the local add and the op.
        assertTrue(t.contains("host.getBlockPos(), ownerNodeId(), added.id,\n                type, customId, s2cX(screenX), s2cY(screenY), host.getPlayerUUID()"),
            "CUSTOM 建点 op 必须携带 customId");
        assertTrue(t.contains("graph.addNode(type, customId, s2cX(screenX), s2cY(screenY))"),
            "本地建点走带 id 重载（落点 = 拖放虚影左上角）");
    }

    @Test
    @DisplayName("⑤ 菜单：注册表展开（宿主名单 + 两种视图共用命中条目）")
    void menuExpandsRegistry() throws Exception {
        String t = read(MENU);
        assertTrue(t.contains("cat == NodeCategory.CUSTOM"), "条目循环的 CUSTOM 分支在");
        // 预览磁贴批：浏览/搜索共用一条磁贴循环，CUSTOM 条目在循环内回填 id。
        // Preview-tile batch: browse/search share one tile loop; a CUSTOM entry backfills its id there.
        assertTrue(t.contains("hoveredCustomId = pe.customId();"), "磁贴循环回填 hoveredCustomId");
        assertTrue(t.contains("CustomNodeRegistry.get(id)"), "条目源 = 注册表");
    }

    @Test
    @DisplayName("⑤b 审查 (c)1：哨兵绝不进搜索内置集合；自定义段标题过滤+独立游标消除")
    void menuSearchSentinelExcluded() throws Exception {
        String t = read(MENU);
        assertTrue(t.contains("if (cat == NodeCategory.CUSTOM) continue;"),
            "搜索收集循环必须跳过 CUSTOM 类（哨兵混入 = customIds 游标越界）");
        assertTrue(t.contains("searchCustomEntries(rawFilter)"), "自定义段走原始 filter 门（非 combined）");
        assertFalse(t.contains("customCursor"), "游标复用形态退役（两段独立循环）");
        // 预览磁贴批：内置命中与自定义命中追加进同一 items 列表（布局单源 = 同一索引空间）。
        // Preview-tile batch: built-in and custom hits append into the same items list
        // (one layout source = one index space).
        assertTrue(t.contains("items.addAll(searchCustomEntries(rawFilter))"), "两段共享同一布局条目表");
    }

    @Test
    @DisplayName("⑧ 菜单从编辑器获得宿主键，浏览和搜索共用准入过滤")
    void menuRosterSingleSource() throws Exception {
        String m = read(MENU);
        assertTrue(m.contains("CustomNodeRoster.forHost(rosterHost)"), "名单源 = CustomNodeRoster.forHost(宿主键)");
        assertTrue(m.contains("public void setRosterHost(String hostKey)"), "宿主键注入口在");
        // 两种菜单的实际条目和类别隔离由 NodeAddMenuCategoryTest 验证。
        // NodeAddMenuCategoryTest verifies the actual entries and category isolation in both views.
        assertFalse(m.contains("registeredIds()"), "菜单不能绕过宿主名单直接枚举全体注册节点");
        String e = read(EDITOR);
        assertTrue(e.contains("renderer.setRosterHost(hostKey)"), "编辑器经渲染器门面下发宿主键");
        String scr = read("src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/AbstractGraphScreen.java");
        assertTrue(scr.contains("editor.setCustomRosterHost(allowance.hostKey())"), "宿主键单一来源 = allowance.hostKey()");
    }

    @Test
    @DisplayName("⑨ 批 D ITEM 槽 UI：三方账本（EditPanel 绘制 / 点击段 / editHeight）+ 弹窗单源")
    void itemSlotUiLedger() throws Exception {
        String pn = read(PANEL);
        assertTrue(pn.contains("CUSTOM ITEM 控件行"), "ITEM 槽行绘制在");
        assertTrue(pn.contains("g.renderItem(node.itemParams[itemIdx], ibx + 1, iby + 1);"),
            "槽内物品渲染走槽位坐标");
        String ed = read(EDITOR);
        String ea = read(EDITAREA);
        assertTrue(ea.contains("CUSTOM ITEM 槽位点击"), "ITEM 槽点击段在");
        assertTrue(pn.contains("customItemLabel(node.customId") && ea.contains("EditPanel.customItemLabel(en.customId"),
            "槽位的绘制和点击须使用相同的本地化标签宽度");
        assertTrue(ea.contains("st.freqSlotSelected = itemIdx;"), "选中态 = itemParams 序位（CUSTOM 语义）");
        String pu = read(POPUPS);
        assertTrue(pu.contains("int[] r = hotbarPopupRect();") && pu.contains("int[] r2 = hotbarPopupRect();"),
            "弹窗矩形渲染与点击共用单源 helper（两处各算一份 = 几何漂移陷阱）");
        String si = read(SPATIAL);
        assertTrue(si.contains("rows[2] * 18"), "editHeight CUSTOM 账本含 ITEM 槽行（三方同账本）");
    }

    @Test
    @DisplayName("⑥ 撤销：SET_CUSTOM_TEXT 逆 op（oldStr）；REMOVE_NODE 逆 op 携快照 cid")
    void undoCarriesSlots() throws Exception {
        String t = read(HISTORY);
        assertTrue(t.contains("case SET_CUSTOM_TEXT ->"), "TEXT 逆 op 在");
        assertTrue(t.contains("tag.getString(\"cid\")"), "REMOVE_NODE 逆 op 解析快照 cid");
    }

    @Test
    @DisplayName("⑦ 几何账本 + 名单：editHeight CUSTOM 行账；BLUEPRINT 收编 CUSTOM 类")
    void geometryAndAllowance() throws Exception {
        String t = read(SPATIAL);
        // 批 D 起账本含 ITEM 槽行；自绘套件起字段/BOOL/ITEM 计数单源（customRowCounts），
        // widget 行进同一账本并由视口收口。
        // From batch D the ledger carries the ITEM slot rows too; from the drawing kit the
        // field/BOOL/ITEM counts are single-sourced (customRowCounts), widget rows join the
        // same ledger and the viewport caps it.
        assertTrue(t.contains("rows[0] * 18 + rows[1] * 18 + rows[2] * 18"), "CUSTOM 行距应与绘制的 18px 一致");
        assertTrue(t.contains("spec.ui().widgetCount() * 18"), "widget 行进同一账本");
        assertTrue(t.contains("h = customEditViewHeight(spec);"), "超视口收口走单源");
        String a = read(ALLOWANCES);
        assertTrue(a.contains("NodeCategory.CUSTOM"), "BLUEPRINT 收编 CUSTOM 类（验收①宿主）");
    }

    @Test
    @DisplayName("前提自检：锚定文件存在（防路径漂移——包归位批的 2 处改硬编码先例）")
    void anchoredFilesExist() {
        for (String rel : List.of(EDITOR, RENDERER, FACTORY, PANEL, MENU, HISTORY, SPATIAL, ALLOWANCES))
            assertTrue(Files.exists(Path.of(rel)), rel);
    }
}
