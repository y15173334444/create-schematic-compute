package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsBudgetTab.fmt;
import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsBudgetTab.parse;
import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsSlider.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 公式预算页的纯逻辑契约：输入解析与格式化、滑杆的值 ↔ 位置换算（每一档都能原样往返）。
 * The formula-budget page's pure-logic contract: input parsing and formatting, and the slider's
 * value ↔ position mapping (every stop round-trips).
 */
class EditorSettingsBudgetTest {

    @Test
    void parsingIsCommaTolerantClampedToOneDecimal() {
        assertEquals(3.0, parse("3"), 0.0);
        assertEquals(3.5, parse("3,5"), 0.0);
        assertEquals(3.3, parse("3.25"), 0.0);   // 一位小数 / one decimal
        assertEquals(20.0, parse(" 50 "), 0.0);  // 钳到上限 / clamped to the ceiling
        assertEquals(0.5, parse("0"), 0.0);      // 钳到下限 / clamped to the floor
        assertEquals(12.0, parse("12.0"), 0.0);
        assertTrue(Double.isNaN(parse("abc")));
        assertTrue(Double.isNaN(parse("")));
        assertTrue(Double.isNaN(parse("1e999")));
    }

    @Test
    void formattingAlwaysShowsOneDecimal() {
        assertEquals("3.0", fmt(3.0));
        assertEquals("3.5", fmt(3.5));
        assertEquals("20.0", fmt(20.0));
        assertEquals("0.5", fmt(0.5));
        assertEquals("2.5", fmt(2.46));
    }

    @Test
    void theRangeHasFortyHalfMillisecondStops() {
        assertEquals(40, STEPS);
        assertEquals(3.0, snap(3.2), 0.0);   // 就近的档 / the nearest stop
        assertEquals(3.5, snap(3.3), 0.0);
        assertEquals(0.5, snap(0.1), 0.0);
        assertEquals(20.0, snap(25.0), 0.0);
    }

    @Test
    void everyStopRoundTripsThroughTheSlider() {
        for (int trackW : new int[]{300, 173, 97}) {
            for (int i = 0; i < STEPS; i++) {
                double value = MIN + i * STEP;
                int pos = valueToPos(value, trackW);
                assertTrue(pos >= 0 && pos <= trackW, value + " -> " + pos);
                assertEquals(value, posToValue(pos, trackW), 0.0, "track " + trackW + " value " + value);
            }
        }
    }

    @Test
    void sliderClampsAtBothEnds() {
        assertEquals(0, valueToPos(MIN, 200));
        assertEquals(200, valueToPos(MAX, 200));
        assertEquals(0, valueToPos(-3, 200));
        assertEquals(200, valueToPos(99, 200));
        assertEquals(MIN, posToValue(-50, 200), 0.0);
        assertEquals(MAX, posToValue(999, 200), 0.0);
        assertEquals(0, valueToPos(3.0, 0));
        assertEquals(MIN, posToValue(120, 0), 0.0);
    }

    @Test
    void theSliderIsMonotonicAcrossTheTrack() {
        int trackW = 200;
        double previous = MIN;
        for (int pos = 0; pos <= trackW; pos++) {
            double value = posToValue(pos, trackW);
            assertTrue(value >= previous, "pos " + pos);
            previous = value;
        }
        assertEquals(MAX, previous, 0.0);
    }
}
