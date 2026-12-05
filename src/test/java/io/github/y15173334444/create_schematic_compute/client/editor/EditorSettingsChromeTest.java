package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 键帽标签缩放的纯函数契约：定尺寸键帽的标签按宽高缩放而不是截断——截断曾把窄屏屏幕键盘上的
 * 字母整排变成空串（6px 字塞不下就返回空），只留下窄字形与「…」。
 * The pure contract of the keycap label scale: a fixed-size keycap scales its label instead of
 * cutting it — truncation used to blank whole rows of letters on the narrow on-screen keyboard
 * (a 6px glyph that didn't fit came back as an empty string), leaving only narrow glyphs and "…".
 */
class EditorSettingsChromeTest {

    @Test
    void wideEnoughCapsRenderAtFullSize() {
        assertEquals(1f, EditorSettingsChrome.keycapLabelScale(6, 20, 14));
        assertEquals(1f, EditorSettingsChrome.keycapLabelScale(30, 32, 14));
        // 帽宽 8 的字母键（屏幕键盘最小档）也回到全尺寸 / an 8px letter cap (the on-screen keyboard's
        // smallest notch) is back to full size too
        assertEquals(1f, EditorSettingsChrome.keycapLabelScale(6, 8, 14));
    }

    @Test
    void tightCapsShrinkInsteadOfBlanking() {
        // 帽宽 6、文字 6：旧版 fit() 返回空串，现在缩到 2/3 仍可见 / a 6px cap over a 6px glyph used
        // to come back blank from fit(); it now scales to 2/3 and stays visible
        float scale = EditorSettingsChrome.keycapLabelScale(6, 6, 14);
        assertTrue(scale > 0f && scale < 1f);
        assertEquals(2f / 3f, scale, 1e-6);
        // 长名缩放而不是截断成「B…」 / a long name scales instead of being cut to "B…"
        float longName = EditorSettingsChrome.keycapLabelScale(24, 20, 14);
        assertTrue(longName > 0f && longName < 1f);
    }

    @Test
    void heightIsTheTighterDimensionWhenTheCapIsShort() {
        // 8px 字塞进 10px 帽高 / an 8px text cell in a 10px cap
        assertEquals(1f, EditorSettingsChrome.keycapLabelScale(2, 40, 10));
        assertEquals(0.5f, EditorSettingsChrome.keycapLabelScale(2, 40, 6), 1e-6);
    }

    @Test
    void nothingDrawsWhenThereIsNoRoom() {
        assertEquals(0f, EditorSettingsChrome.keycapLabelScale(0, 20, 14));
        assertEquals(0f, EditorSettingsChrome.keycapLabelScale(6, 2, 14));
        assertEquals(0f, EditorSettingsChrome.keycapLabelScale(6, 20, 2));
    }
}
