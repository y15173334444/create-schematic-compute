package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code NodeRenderer.renderPreviewNodes} 的 COMMENT 路由回归锚：drawNode 对 COMMENT 整体早退
 * （编辑器走 A=1 的注释门面），预览若只调 drawNode，注释样例必然空白——节点指南页曾实机复现。
 * 无法 headless 观测绘制，按项目惯例用源码锚钉住「预览走注释门面」这一分支。
 * Regression anchor for the COMMENT routing in {@code NodeRenderer.renderPreviewNodes}: drawNode
 * returns early for COMMENT (the editor draws it at A=1 through the comment facade), so a preview
 * that only calls drawNode shows a blank sample — reproduced live on the node guide page. Drawing is
 * not headless-observable, so a source anchor pins the branch that rides the comment facade.
 */
class NodePreviewCommentRoutingTest {

    private static final String RENDERER = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/NodeRenderer.java";

    @Test
    @DisplayName("预览入口把 COMMENT 路由到注释门面 / the preview entry routes COMMENT to the comment facade")
    void previewRoutesCommentThroughTheCommentFacade() throws Exception {
        String src = Files.readString(Path.of(RENDERER));
        int preview = src.indexOf("static void renderPreviewNodes");
        assertTrue(preview >= 0, "renderPreviewNodes is gone?");
        int end = src.indexOf("EXPAND_INDICATOR_TYPES", preview); // 两个重载都在这段里 / both overloads live in this slice
        String body = src.substring(preview, end);
        assertTrue(body.contains("NodeType.COMMENT"),
            "renderPreviewNodes must special-case COMMENT / 预览必须特判 COMMENT");
        assertTrue(body.contains("renderCommentNodes"),
            "COMMENT must ride the comment facade in previews / COMMENT 预览必须走注释门面");
    }

    @Test
    @DisplayName("注释渲染器容忍预览的空屏幕 / the comment renderer tolerates the preview's null screen")
    void commentRendererToleratesThePreviewNullScreen() throws Exception {
        String src = Files.readString(Path.of(
            "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/NodeCommentRenderer.java"));
        assertTrue(src.contains("screen != null ? screen.width"),
            "the cull must guard the null screen the preview passes / 剔除必须容忍预览传入的空 screen");
    }
}
