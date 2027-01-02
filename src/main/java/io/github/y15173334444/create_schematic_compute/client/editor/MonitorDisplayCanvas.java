package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import java.util.List;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.client.resources.language.I18n;

import static io.github.y15173334444.create_schematic_compute.client.GeometryConstants.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.MonitorDisplayEditor.*;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;

/**
 * 全息显示器「显示编辑」GUI 的显示区画布（拓扑审查 §三 P7 三分，自 MonitorDisplayEditor 逐字迁出）：
 * 显示区渲染（网格/元素/选中高亮/悬停提示）、显示区点击（元素命中/孤儿重映射/软锁）与拖拽更新
 * （节流流式布局 op）。几何（DisplayArea/getContentArea）与元素收集（collectDisplayElements）
 * 留守编辑器（presence 叠加层共用），经委托取用；共享状态（selectedDisplayNode /
 * draggedDisplayNode）仍在编辑器，接收者为 ed.*。图层面板、缩放/旋转与进出模式的出口都住
 * 侧栏的工具页，画布自己不画 chrome。不建继承体系。
 * <p>The display-area canvas of the holographic monitor display-layout editor (topology
 * §三 P7 three-way split, relocated verbatim from MonitorDisplayEditor): the render
 * (grid / elements / selection highlight / hover hints), the display-area click (element
 * hit with orphan remap and soft locks) and the drag update (throttle-streamed layout
 * ops). The geometry (DisplayArea / getContentArea) and the element collection stay on
 * the editor (shared with the presence overlay) and are reached through delegates; shared
 * state (selectedDisplayNode / draggedDisplayNode) also stays on the editor with ed.*
 * receivers. The layer list, scale/rotation and the mode's exits live in the sidebar's
 * tool page, so the canvas draws no chrome of its own. No inheritance hierarchy.</p>
 */
final class MonitorDisplayCanvas {

    private final MonitorDisplayEditor ed;
    private final MonitorDisplayEditor.Host host;

    MonitorDisplayCanvas(MonitorDisplayEditor ed) {
        this.ed = ed;
        this.host = ed.host();
    }

    // ── 编辑器共享原语的委托（保持迁入方法体逐字）/ delegates to the editor's shared primitives ──

    private static float[] elemRotAABB(float ex, float ey, float w, float h, float rot) { return MonitorDisplayEditor.elemRotAABB(ex, ey, w, h, rot); }
    private float getEffectiveScreenW() { return ed.getEffectiveScreenW(); }
    private float getEffectiveScreenL() { return ed.getEffectiveScreenL(); }
    private MonitorDisplayEditor.DisplayArea computeDisplayArea() { return ed.computeDisplayArea(); }
    private int[] getContentArea(MonitorDisplayEditor.DisplayArea da) { return ed.getContentArea(da); }
    private float getContentWorldW() { return ed.getContentWorldW(); }

    // ── Dragging state (display mode) ──
    /** 拖拽中的元素（共享：编辑器路由/接缝读写 → 留编辑器；此处经 ed.draggedDisplayNode）。 */
    private float dragOffX, dragOffY;

    // ── Phase 2: Display area render cache ──
    private List<ScopedNode> lastOrder;
    private EvalSnapshot lastSnapshot;
    private float lastDisplaySW = -1, lastDisplaySL = -1;
    private java.util.List<MonitorDisplayEditor.DisplayElement> cachedDisplayElements = null;

    private boolean cachedPreview;

    void renderDisplayArea(GuiGraphics g, int mx, int my, CompoundTag preview, boolean moving) {
        var da = computeDisplayArea();
        int w = host.screenWidth(), h = host.screenHeight();

        // Dark background + grid (matching node editor style)
        g.fill(0, 0, w, h, 0xFF1F1E1A);
        // Placement guide grid aligned to the CONTENT (display) area so cells are exact
        // integers and the center is always locatable. 16 divisions = image-native resolution;
        // major lines every 4 cells; bold center cross at division 8/8.
        // 摆放辅助线绑定内容区：16 等分（与图像原生分辨率一致），每 4 格主线，8/8 处中心十字加粗。
        var gi = getContentArea(da);
        final int GDIV = 16;
        for (int gx = 0; gx <= GDIV; gx++) {
            int x = gi[0] + Math.round(gi[2] * (float) gx / GDIV);
            int c = (gx == GDIV / 2) ? 0xFF5A4D3A : (gx % 4 == 0 ? 0xFF3A3A3A : 0xFF2C2A24);
            g.fill(x, gi[1], x + 1, gi[1] + gi[3], c);
        }
        for (int gy = 0; gy <= GDIV; gy++) {
            int y = gi[1] + Math.round(gi[3] * (float) gy / GDIV);
            int c = (gy == GDIV / 2) ? 0xFF5A4D3A : (gy % 4 == 0 ? 0xFF3A3A3A : 0xFF2C2A24);
            g.fill(gi[0], y, gi[0] + gi[2], y + 1, c);
        }
        g.renderOutline(gi[0], gi[1], gi[2], gi[3], 0xFF5A4D3A);

        // 只在图层、服务端快照、几何或预览变化时重新取值。缓存的最后一帧不能保留拖动预览。
        // Refresh on order, snapshot, geometry or preview changes, including the frame after a drag.
        var order = ed.drawOrder();
        var snapshot = ed.snapshot();
        float sw = getEffectiveScreenW(), sl = getEffectiveScreenL();
        boolean transientFrame = moving || preview != null || ed.draggedDisplayNode != null;
        if (order != lastOrder || snapshot != lastSnapshot || sw != lastDisplaySW || sl != lastDisplaySL
                || transientFrame || cachedPreview || cachedDisplayElements == null) {
            lastOrder = order;
            lastSnapshot = snapshot;
            lastDisplaySW = sw;
            lastDisplaySL = sl;
            cachedDisplayElements = ed.collectDisplayElements(ed.root(), order, snapshot);
            if (preview != null) ed.previewLayer(preview, cachedDisplayElements);
        }
        cachedPreview = transientFrame;
        var elements = cachedDisplayElements;
        // Dynamic guiScale: match world proportions
        // World: 1 font-pixel = 0.015 blocks. GUI: da.w() pixels maps to cw = screenWidth-0.08 blocks.
        // So: guiScale = 0.015 * da.w() / cw  (font-px → screen-px matching world scale)
        float cw = getContentWorldW();
        float guiScale = da.w() * FONT_BLOCK_SCALE / Math.max(cw, 0.01f);
        var ci = getContentArea(da);
        int contentX = ci[0], contentY = ci[1], contentW = ci[2], contentH = ci[3];
        for (var elem : elements) {
            float s = guiScale * elem.scale();

            float elemW = elem.width(), elemH = elem.height();
            // Clamp using same rotated-AABB calculation as the yellow selection outline
            float ex = elem.left(ci, s);
            float ey = elem.top(ci, s);
            float ew = elemW * s, eh = elemH * s;
            float[] bb = elemRotAABB(ex, ey, ew, eh, elem.rotation());
            // Clamp to content area (matching 3D renderer's cx/cw bounds), not display area
            float dl = contentX, dr = contentX + contentW, dt = contentY, db = contentY + contentH;
            if (bb[2] > dr) ex -= (bb[2] - dr);
            if (bb[3] > db) ey -= (bb[3] - db);
            if (bb[0] < dl) ex += (dl - bb[0]);
            if (bb[1] < dt) ey += (dt - bb[1]);
            // Center-based rotation: translate to screen center → rotate → translate back → scale
            var pose = g.pose();
            pose.pushPose();
            pose.translate(ex + elemW * s / 2, ey + elemH * s / 2, 0);
            pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(elem.rotation()));
            pose.scale(s, s, 1);
            pose.translate(-elemW / 2, -elemH / 2, 0);

            switch (elem.type()) {
                case TEXT -> {
                    String text = elem.text().isEmpty() ? I18n.get("gui.create_schematic_compute.text_placeholder") : elem.text();
                    g.drawString(Minecraft.getInstance().font, text, 0, 0, elem.color(), false);
                }
                case DATA -> {
                    String dataStr = ff1(elem.value());
                    g.drawString(Minecraft.getInstance().font, dataStr, 0, 0, elem.color(), false);
                }
                case IMAGE, IMAGE_SEQUENCE -> {
                    if (elem.pixels() != null) {
                        ed.renderPixels(g, elem.pixels(), 0, 0, 2, elem.imgW(), elem.imgH());
                    }
                }
                case HUD_PITCH_LADDER -> {
                    // 固定相机模拟预览：正对面板中心，刻度按 tan(θ) 分布（示意共形俯仰梯）
                    // Fixed-camera mock preview: ticks spread by tan(θ) (conformal ladder sketch)
                    float halfHpx = elemH * 0.5f;
                    pose.translate(0, halfHpx, 0);
                    for (int deg = 5; deg <= 45; deg += 5) {
                        float y = (float)(Math.tan(Math.toRadians(deg)) / Math.tan(Math.toRadians(45))) * halfHpx * 0.85f;
                        g.hLine(0, (int)-y, (int)elemW, 0x55FFFFFF); // 上刻度 / upper ticks
                        g.hLine(0, (int)y, (int)elemW, 0x55FFFFFF);  // 下刻度 / lower ticks
                    }
                    g.hLine(0, (int)(halfHpx * 0.02f), (int)elemW, 0xFF88E866); // 地平线：高亮 / horizon: highlight
                    g.fill((int)(elemW / 2 - 3), (int)(halfHpx * 0.02f - 1), (int)(elemW / 2 + 3), (int)(halfHpx * 0.02f + 1), 0xFF33CC66); // 姿态标记 / marker
                }
            }
            pose.popPose();
        }
        // ── Selection highlight: draw AFTER all elements so it's always on top ──
        if (ed.selectedDisplayNode != null) {
            for (var elem : elements) {
                if (ed.selectedDisplayNode.key() != elem.layer().key()) continue;
                float s = guiScale * elem.scale();
                float elemW = elem.width(), elemH = elem.height();
                float ex = elem.left(ci, s);
                float ey = elem.top(ci, s);
                float ew = elemW * s, eh = elemH * s;
                float[] bb = elemRotAABB(ex, ey, ew, eh, elem.rotation());
                float dl = contentX, dr = contentX + contentW, dt = contentY, db = contentY + contentH;
                if (bb[2] > dr) ex -= (bb[2] - dr);
                if (bb[3] > db) ey -= (bb[3] - db);
                if (bb[0] < dl) ex += (dl - bb[0]);
                if (bb[1] < dt) ey += (dt - bb[1]);
                var pose = g.pose();
                pose.pushPose();
                pose.translate(ex + elemW * s / 2, ey + elemH * s / 2, 0);
                pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(elem.rotation()));
                pose.scale(s, s, 1);
                pose.translate(-elemW / 2, -elemH / 2, 0);
                int hx = -1, hy = -1, hw = (int)elemW + 2, hh = (int)elemH + 2;
                g.renderOutline(hx, hy, hw, hh, EditorTheme.get().accent());
                pose.popPose();
                break;
            }
        }

        // Hover hints (use rotated AABB for accuracy, with bounding-box clamp). 走向与门槛同点击：
        // 从尾（画布最前）往头找，队友占用的元素跳过——提示框圈住的正是点下去会选中的那个元素。
        // Hover hints (use rotated AABB for accuracy, with bounding-box clamp). Same walk and gate
        // as the click: from the tail (canvas front) towards the head, skipping elements a
        // teammate holds — the hint outlines exactly the element a click would select.
        if (ed.selectedDisplayNode == null) {
            for (int i = elements.size() - 1; i >= 0; i--) {
                var elem = elements.get(i);
                if (ed.layerLocked(elem.layer())) continue;
                var hit = hit(elem, guiScale, ci, mx, my);
                if (hit != null) {
                    var aabb = hit.bounds();
                    g.renderOutline((int)aabb[0] - 1, (int)aabb[1] - 1,
                        (int)(aabb[2] - aabb[0]) + 2, (int)(aabb[3] - aabb[1]) + 2, 0xFF88AA44);
                    break;
                }
            }
        }
    }

    boolean handleDisplayAreaClick(double mx, double my, int btn) {
        if (btn != 0) return false;
        var da = computeDisplayArea();
        float scale = da.w() * FONT_BLOCK_SCALE / Math.max(getContentWorldW(), 0.01f);
        var ci = getContentArea(da);
        var elements = ed.collectDisplayElements(ed.root(), ed.drawOrder(), ed.snapshot());
        // 列表选中的图层优先，其余从最前向后。重取活节点，不能拖动整图同步前的旧对象。
        // Prefer a layer selected in the list, then walk front to back. Rebind after graph sync.
        var selected = ed.liveSelected();
        if (selected != null && beginDrag(findInElements(elements, selected.key()), scale, ci, mx, my)) return true;
        for (int i = elements.size() - 1; i >= 0; i--) {
            var elem = elements.get(i);
            if (beginDrag(elem, scale, ci, mx, my)) return true;
        }
        ed.selectedDisplayNode = null;
        return false;
    }

    private boolean beginDrag(DisplayElement elem, float scale, int[] ci, double mx, double my) {
        if (elem == null || ed.layerLocked(elem.layer())) return false;
        var hit = hit(elem, scale, ci, mx, my);
        if (hit == null) return false;
        ed.selectedDisplayNode = elem.layer();
        ed.draggedDisplayNode = elem.layer();
        dragOffX = (float)(mx - hit.x());
        dragOffY = (float)(my - hit.y());
        return true;
    }

    private record Hit(float x, float y, float[] bounds) {}

    /** 悬停和点击共用旋转后的实际裁剪区域。 / Hover and clicks share the clamped rotated bounds. */
    private static Hit hit(DisplayElement elem, float scale, int[] ci, double mx, double my) {
        float s = scale * elem.scale();
        float ew = elem.width() * s, eh = elem.height() * s;
        float ex = elem.left(ci, s), ey = elem.top(ci, s);
        float[] bb = elemRotAABB(ex, ey, ew, eh, elem.rotation());
        if (bb[2] > ci[0] + ci[2]) ex -= (bb[2] - ci[0] - ci[2]);
        if (bb[3] > ci[1] + ci[3]) ey -= (bb[3] - ci[1] - ci[3]);
        if (bb[0] < ci[0]) ex += (ci[0] - bb[0]);
        if (bb[1] < ci[1]) ey += (ci[1] - bb[1]);
        var bounds = elemRotAABB(ex, ey, ew, eh, elem.rotation());
        return mx >= bounds[0] && mx <= bounds[2] && my >= bounds[1] && my <= bounds[3]
            ? new Hit(ex, ey, bounds) : null;
    }

    /** 更新显示区拖拽位置 + 节流流式发送布局 op。
     *  必须在 mouseMoved 与 mouseDragged 中都调用：触屏设备拖动期间只产生
     *  mouseDragged 事件（无 mouseMoved），只挂在 mouseMoved 会导致触屏拖拽
     *  本地渲染冻结、松手才同步（鼠标则正常）。
     *  Update the display drag position + throttle-stream the layout op. MUST run from
     *  both mouseMoved and mouseDragged: touchscreens only emit mouseDragged during a
     *  drag (no mouseMoved), so updating only in mouseMoved froze the local render on
     *  touch until release (mouse worked fine). */
    void updateDisplayDrag(double mx, double my) {
        var da = computeDisplayArea();
        float gsD = da.w() * FONT_BLOCK_SCALE / Math.max(getContentWorldW(), 0.01f);
        var dragged = ed.draggedDisplayNode.node();
        float sD = gsD * dragged.displayScale;
        float eW, eH;
        if (dragged.type == NodeType.IMAGE || dragged.type == NodeType.IMAGE_SEQUENCE) {
            eW = dragged.imageWidth * IMAGE_CELL_FONT; eH = dragged.imageHeight * IMAGE_CELL_FONT;
        } else if (dragged.type == NodeType.HUD_PITCH_LADDER) {
            eW = 72; eH = 48;
        } else {
            String ts = dragged.type == NodeType.DATA
                ? ff1(0f)
                : (dragged.displayText.isEmpty() ? " " : dragged.displayText);
            eW = Minecraft.getInstance().font.width(ts); eH = 10;
        }
        var ciD = getContentArea(da);
        int cXD = ciD[0], cYD = ciD[1], cWD = ciD[2], cHD = ciD[3];
        float rawX = (float)(mx - cXD - dragOffX) / cWD;
        float rawY = (float)(my - cYD - dragOffY) / cHD;
        float exD = cXD + Math.max(0, Math.min(1, rawX)) * cWD;
        float eyD = cYD + Math.max(0, Math.min(1, rawY)) * cHD;
        float[] bbD = elemRotAABB(exD, eyD, eW * sD, eH * sD, dragged.displayRotation);
        int drD = cXD + cWD, dbD = cYD + cHD;
        if (bbD[2] > drD) exD -= (bbD[2] - drD);
        if (bbD[3] > dbD) eyD -= (bbD[3] - dbD);
        if (bbD[0] < cXD) exD += (cXD - bbD[0]);
        if (bbD[1] < cYD) eyD += (cYD - bbD[1]);
        if (dragged.type == NodeType.HUD_PITCH_LADDER) {
            exD += eW * sD / 2;
            eyD += eH * sD / 2;
        }
        dragged.layoutX = Math.max(0, Math.min(1, (exD - cXD) / cWD));
        dragged.layoutY = Math.max(0, Math.min(1, (eyD - cYD) / cHD));
    }
}
