package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.SystemTheme;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * NodeRenderer 调色板门面冻结核查：全部 29 个静态色访问器（公共 + 包级）逐槽等于
 * {@link EditorTheme} 的活动值，且运行时换色后门面**立即**反映新色（P2-23 回归锚——
 * 门面必须是活值委托，绝不允许任何 static final 捕获回潮）。
 * NodeRenderer palette facade freeze check: all 29 static colour accessors (public and
 * package-private) must equal the corresponding live {@link EditorTheme} slot, and a runtime
 * recolour must show through the facade **immediately** (the P2-23 regression anchor — the
 * facade must stay live delegation, never a static-final capture again).
 */
class NodeRendererPaletteFacadeTest {

    @BeforeEach
    @AfterEach
    void resetToFactoryState() {
        // 与 EditorThemeTest 同款复位：测试与真实配置文件状态解耦。
        // Same reset as EditorThemeTest: decouple the tests from the real config file.
        EditorTheme.get().setColors(EditorTheme.DEFAULT_COLORS.clone());
    }

    @Test
    @DisplayName("29 个门面访问器逐槽等于 EditorTheme 活动值 / all 29 facade accessors equal the live EditorTheme slots")
    void facadeAccessorsDelegateToTheLiveTheme() {
        EditorTheme t = EditorTheme.get();
        assertEquals(t.bg(), NodeRenderer.CG());
        assertEquals(t.grid(), NodeRenderer.CGL());
        assertEquals(t.node(), NodeRenderer.CN());
        assertEquals(t.header(), NodeRenderer.CH());
        assertEquals(t.border(), NodeRenderer.CB());
        assertEquals(t.inputPin(), NodeRenderer.CPI());
        assertEquals(t.outputPin(), NodeRenderer.CPO());
        assertEquals(t.wire(), NodeRenderer.CW());
        assertEquals(t.wireAudio(), NodeRenderer.CWA());
        assertEquals(t.pinAudio(), NodeRenderer.CAP());
        assertEquals(t.pinAudioBorder(), NodeRenderer.CAPB());
        assertEquals(t.drag(), NodeRenderer.CWD());
        assertEquals(t.menuText(), NodeRenderer.CMN());
        assertEquals(t.menuHover(), NodeRenderer.CMH());
        assertEquals(t.nodeTitle(), NodeRenderer.CNT());
        assertEquals(t.catText(), NodeRenderer.CCT());
        assertEquals(t.sysBorder(), NodeRenderer.CSB());
        assertEquals(t.inputPinBorder(), NodeRenderer.CPIB());
        assertEquals(t.outputPinBorder(), NodeRenderer.CPOB());
        assertEquals(t.panelBg(), NodeRenderer.PBG());
        assertEquals(t.panelHeader(), NodeRenderer.PHT());
        assertEquals(t.panelBorder(), NodeRenderer.PBR());
        assertEquals(t.insetBg(), NodeRenderer.PINS());
        assertEquals(t.accent(), NodeRenderer.ACC());
        assertEquals(t.error(), NodeRenderer.ERR());
        assertEquals(t.hover(), NodeRenderer.HOV());
        assertEquals(t.wireVec3(), NodeRenderer.CV());
        assertEquals(t.pinVec3(), NodeRenderer.CVP());
        assertEquals(t.pinVec3Border(), NodeRenderer.CVPB());
        assertEquals(t.pinEmpty(), NodeRenderer.CPE());
        assertEquals(t.pinEmptyBorder(), NodeRenderer.CPEB());
    }

    @Test
    @DisplayName("运行时换色穿透门面立即生效（P2-23 回归锚）/ a runtime recolour shows through the facade immediately (P2-23 anchor)")
    void facadeTracksRuntimeRecolor() {
        int[] custom = EditorTheme.DEFAULT_COLORS.clone();
        custom[EditorTheme.SEED_BASE + SystemTheme.BASE] = 0xFF123456; // 底色种子：面板底与它恒等 / the base seed; panel-bg is identity with it
        EditorTheme.get().setColors(custom);
        assertEquals(0xFF123456, NodeRenderer.PBG());
        assertEquals(EditorTheme.get().panelBg(), NodeRenderer.PBG());
        // 换一套预设种子同样穿透 / switching preset seeds shows through too
        int[] deepSea = EditorTheme.DEFAULT_COLORS.clone();
        System.arraycopy(SystemTheme.PRESETS[1].seeds(), 0, deepSea, EditorTheme.SEED_BASE, SystemTheme.NUM_SEEDS);
        EditorTheme.get().setColors(deepSea);
        assertEquals(0xFF141C2A, NodeRenderer.PBG());
    }

    @Test
    @DisplayName("withAlpha 委托一致 / withAlpha delegates consistently")
    void withAlphaDelegates() {
        assertEquals(EditorTheme.withAlpha(0xFF2A2822, 0xEE), NodeRenderer.withAlpha(0xFF2A2822, 0xEE));
        assertEquals(0xEE2A2822, NodeRenderer.withAlpha(0xFF2A2822, 0xEE));
    }

    @Test
    @DisplayName("当前色板快照与主题隔离 / current palette snapshot is independent of the theme")
    void currentColorsReturnsIndependentSnapshot() {
        int[] custom = EditorTheme.DEFAULT_COLORS.clone();
        custom[EditorTheme.SEED_BASE + SystemTheme.ACCENT] = 0xFF00BEEF; // 强调色种子 / the accent seed
        EditorTheme.get().setColors(custom);
        int[] snapshot = NodeRenderer.currentColors();
        assertEquals(0xFF00BEEF, snapshot[EditorTheme.SEED_BASE + SystemTheme.ACCENT]);
        assertEquals(0xFF00BEEF, snapshot[23]); // 派生出的强调色随快照一起走 / the derived accent rides along
        assertEquals(EditorTheme.PALETTE_SIZE, snapshot.length);
        assertEquals(43, NodeRenderer._NUM_COLORS);
        // 改快照不影响主题（隔离不变式）/ mutating the staging copy must not touch the theme
        snapshot[23] = 0xFF010101;
        assertEquals(0xFF00BEEF, EditorTheme.get().accent());
    }
}
