package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 系统界面框架色收编的回潮锁（docs/settings-panel-polish-plan.md §3.6）：侧栏等界面里原本写死的框架色
 * （图标三态、提示框底、各级文字、内凹轨道与描边）改为实时读取系统主题的角色，换种子才跟得上。
 * 本测试用源码锚钉死两件事：已退役的框架色字面量不再出现在对应文件里；每个文件都经
 * {@code EditorTheme.get()} 实时取值。内容色与数据可视化色不在收编之列，其字面量不受本测试约束。
 * Regression lock for the system-chrome adoption (docs/settings-panel-polish-plan.md §3.6): the
 * chrome colours the sidebar and friends used to hard-code (the three icon states, the tooltip
 * background, the text tiers, inset tracks and outlines) now read the system theme's roles live, so
 * they follow a seed change. Two things are pinned with source anchors: the retired chrome literals
 * do not reappear in the files that dropped them, and every such file fetches live through
 * {@code EditorTheme.get()}. Content colours and data-visualisation colours are out of scope and
 * are not constrained here.
 */
class SystemChromeAdoptionTest {

    private static final String ROOT = "src/main/java/io/github/y15173334444/create_schematic_compute/client/";

    /** 文件 → 该文件已退役的框架色字面量。 / File → the chrome literals it retired. */
    private static final Map<String, List<String>> RETIRED = Map.ofEntries(
        Map.entry("editor/GraphSidebar.java", List.of(
            "0xF01A1814", // 提示框底 / tooltip background
            "0xFFFFCC66", // 点亮的图标 / lit icons
            "0xFF777777", // 禁用态文字与图标 / disabled text and icons
            "0xFF2A2822", // 文件列表滚动条轨道 / the file list's scroll track
            "0xFF1A1814", // 控制台输入行底 / the console input row background
            "0xFF5A4D3A")), // 控制台输入行描边 / the console input row outline
        Map.entry("PixelEditorScreen.java", List.of(
            "0xF02A2822", // 操作指南弹窗的底 / the operation-guide popup background
            "0xFFD0D0D0")), // 顶栏文字 / the top bar text
        Map.entry("PixelEditorToolRail.java", List.of(
            "0xFFD8D8D8", // 工具图标的主体 / the tool icons' body
            "0xFF8A8A8A")), // 工具图标的描边 / the tool icons' outline
        Map.entry("PixelEditorFrameStrip.java", List.of(
            "0xFF8A7A5A")), // 缩略图条滚动条滑块 / the thumbnail strip's scroll thumb
        Map.entry("NbsEditorScreen.java", List.of(
            "0x30FFFFFF", // 框选橡皮筋 / the marquee rubber band
            "0xF0101010")), // 提示框底 / the tooltip background
        Map.entry("NbsLaneGrid.java", List.of(
            "0x14FFFFFF")), // 当前行高亮 / the current-row highlight
        // 下面五个文件只收编了与角色出厂值完全相等的字面量。
        // The five files below only adopted literals equal to their role's factory value.
        Map.entry("editor/EditPanel.java", List.of( // 文字 / 内凹 / 悬停 / text, inset, hover
            "0xFF888888", "0xFFFFFFFF", "0xFF1A1814", "0xFF3A3428", "0xFFCCCCCC")),
        Map.entry("editor/GraphViewBookmarks.java", List.of("0xFFCCCCCC", "0xFF888888", "0xFFFFFFFF")),
        Map.entry("editor/NodeAddMenu.java", List.of("0xFF1A1814", "0xFF5A4D3A", "0xFF777777", "0xFF2A2822")),
        Map.entry("editor/GraphPopups.java", List.of("0xFFFFFFFF", "0xFF2A2822", "0xFF1A1814", "0xFFCCCCCC")),
        Map.entry("editor/GraphEditor.java", List.of("0xFFFF4444", "0xFFCCCCCC", "0xFF888888")));

    @Test
    @DisplayName("退役的框架色字面量不得回潮 / retired chrome literals must not reappear")
    void retiredLiteralsStayRetired() throws Exception {
        for (var entry : RETIRED.entrySet()) {
            String src = Files.readString(Path.of(ROOT + entry.getKey()));
            for (String literal : entry.getValue()) {
                assertFalse(src.contains(literal), entry.getKey() + " brought back the retired chrome literal " + literal
                    + " / 重新出现已退役的框架色——框架色必须读 EditorTheme 的角色，换主题才跟");
            }
        }
    }

    @Test
    @DisplayName("收编过的文件都实时读取主题 / every adopted file fetches the live theme")
    void adoptedFilesReadTheLiveTheme() throws Exception {
        for (String file : RETIRED.keySet()) {
            assertTrue(Files.readString(Path.of(ROOT + file)).contains("EditorTheme.get()"),
                file + " must fetch its chrome colours through EditorTheme.get() / 必须经 EditorTheme.get() 实时取色");
        }
    }

    @Test
    @DisplayName("方块设置页的输入框有效文字与滑块标题随主题 / block setting number text and slider titles follow the theme")
    void blockSettingControlsReadTheBrightText() throws Exception {
        String src = Files.readString(Path.of(ROOT + "editor/BlockSettingsControls.java"));
        // 数字输入框：有效文字每帧读主题亮文字，无效仍走 ERR（登记册条目 49：月光主题下不再是写死白字）。
        // Number field: valid text reads the theme's bright text per frame; invalid input keeps ERR.
        assertTrue(src.contains("setTextColor(valid ? EditorTheme.get().textBright() : NodeRenderer.ERR())"),
            "BlockSettingsControls.java must theme the number field's valid text and keep ERR / "
                + "数字输入框有效文字须经 EditorTheme.get().textBright() 取色、无效保留 ERR");
        // 滑块标题：每帧读主题亮文字。
        // Slider title: reads the theme's bright text per frame.
        assertTrue(src.contains("getMessage(), x + w / 2, y + 3, EditorTheme.get().textBright())"),
            "BlockSettingsControls.java must theme the slider title / 滑块标题须经 EditorTheme.get().textBright() 取色");
    }
}
