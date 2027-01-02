package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** 源码接线断言：AR 的按下/拖拽/松手折算必须真的接到生产入口。面板投影无头跑不了，曾经
 *  漏接 anchor（生产链无人调用）导致接线偏移——这里把「接上了」钉成回归。
 *  Source wiring assertions: the AR press/drag/release folds must be wired into the production
 *  entries. The panel projection cannot run headless, and a missing anchor call once skewed
 *  every wire drop — these checks pin the wiring as a regression. */
class ArTutorialWiringTest {

    private static final String BASE =
        "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/AbstractGraphScreen.java";
    private static final String AR =
        "src/main/java/io/github/y15173334444/create_schematic_compute/client/ArGraphScreen.java";

    private static String read(String rel) throws IOException {
        return Files.readString(Path.of(rel));
    }

    @Test
    void productionPressPathAnchorsTheFold() throws IOException {
        String ar = read(AR);
        assertTrue(ar.contains("tutorialFold.anchor("),
            "ArGraphScreen.tutorialPress must anchor the fold at the press projection");
        assertTrue(ar.contains("tutorialFold.reset()"),
            "off-canvas presses and teardown must void the old anchor");
        assertTrue(ar.contains("tutorialFold.release("),
            "releases must go through the fold");
        assertTrue(ar.contains("tutorialFold.drag("),
            "drags must go through the fold");
    }

    @Test
    void clicksAnchorWhileScrollsStayStateless() throws IOException {
        String base = read(BASE);
        int click = base.indexOf("boolean mouseClicked(");
        int drag = base.indexOf("boolean mouseDragged(");
        int scroll = base.indexOf("boolean mouseScrolled(");
        assertTrue(click >= 0 && drag > click && scroll > drag, "input entries must exist");
        String clickBlock = base.substring(click, drag);
        String scrollBlock = base.substring(scroll, Math.min(base.length(), scroll + 500));
        assertTrue(clickBlock.contains("tutorialPress("),
            "mouseClicked must fold through tutorialPress (the anchoring entry)");
        assertFalse(scrollBlock.contains("tutorialPress"),
            "the wheel must never re-anchor the fold");
        assertTrue(scrollBlock.contains("tutorialPointer("));
    }
}
