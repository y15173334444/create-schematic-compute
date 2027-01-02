package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.WaveShaperTutorial.*;

/** 沿用节点本体的曲线图与刻度。练习只操作中间点，不调用正式编辑器的发包路径。
 *  Use the node's own chart and scale. Only the middle point moves, without sending editor operations. */
final class TutorialWaveShaperPanel extends TutorialPanelStage {
    private final float[] scale = GraphChartEditor.yScale(node);
    private TutorialLesson.Phase phase;
    private int step;
    private long firstClick;
    private boolean moving;
    private float beforeX, beforeY;
    private double progress;

    TutorialWaveShaperPanel(Screen screen) {
        super(screen, TARGET);
    }

    @Override
    NodeGraph doSync(TutorialLesson lesson) {
        if (phase != lesson.phase() || step != lesson.panelStep()) {
            boolean start = phase != lesson.phase();
            cancel();
            phase = lesson.phase();
            step = lesson.panelStep();
            if (step == 0 && (phase == PANEL_PRACTICE || phase == PANEL_DEMO)) {
                removePoint();
                if (start) fit();
            } else if (phase == PANEL_RESULT || phase == PANEL_INVITE) setPoint(node, GOAL);
        }
        if (phase == PANEL_DEMO) {
            progress = lesson.demoProgress();
            if (step == 0) {
                if (progress >= .5) setPoint(node, START);
            } else {
                float t = Math.clamp((float) (progress - .15) / .7f, 0, 1);
                setPoint(node, START + (GOAL - START) * t * t * (3 - 2 * t));
            }
        }
        return graph;
    }

    private void removePoint() {
        if (node.curveX.length == 3) {
            node.curveX = GraphChartEditor.removeFloat(node.curveX, 1);
            node.curveY = GraphChartEditor.removeFloat(node.curveY, 1);
        }
    }

    @Override
    void fit() {
        zoom = Math.clamp(Math.min((view.w() - 24f) / width(), (view.h() - 24f) / NodeRenderer.nh(node)), .4f, 1.65f);
        x = view.x() + (view.w() - width() * zoom) / 2;
        y = view.y() + (view.h() - NodeRenderer.nh(node) * zoom) / 2;
    }

    @Override
    GraphEditor.EditState editState() {
        throw new IllegalStateException("Wave Shaper has no expandable panel");
    }

    private Pt point(float input, float output) {
        return new Pt(px(x) + (2 + input * (width() - 4)) * zoom,
            px(y) + GraphChartEditor.valueToScreenY(scale, output) * zoom);
    }

    private Pt middle() { return point(node.curveX[1], node.curveY[1]); }
    private Pt target() { return point(MID, step == 0 ? START : GOAL); }

    @Override
    Pt attention() {
        if (moving || phase == PANEL_DEMO && step == 1) return middle();
        return target();
    }

    // 吸附仅限临时图。最小倍率下仍保留可点击的整数像素，两个目标不能重叠。
    // Snap only in the lesson. Keep the two targets distinct and reachable at fractional zoom.
    private int radius() { return Math.max(3, px(6 * zoom)); }

    private boolean hit(Pt point, double mx, double my) {
        return Math.abs(mx - point.x()) <= radius() && Math.abs(my - point.y()) <= radius();
    }

    @Override
    void highlight(GuiGraphics g) {
        if (phase != PANEL_PRACTICE && phase != PANEL_DEMO) return;
        var goal = target();
        int gx = px(goal.x()), gy = px(goal.y()), r = radius(), color = NodeRenderer.CWD();
        if (step == 1) {
            var p = middle();
            int x = px(p.x()), y = px(p.y());
            int ticks = Math.max(Math.abs(gx - x), Math.abs(gy - y));
            for (int i = r + 2; i < ticks - r; i += 4) {
                int u = x + (gx - x) * i / ticks, v = y + (gy - y) * i / ticks;
                g.fill(u, v, u + 2, v + 2, color);
            }
            g.renderOutline(x - 3, y - 3, 7, 7, color);
        } else if (phase == PANEL_DEMO && progress < .5) {
            // 两次收圈示意双击。 / Two pulses illustrate the double-click.
            r += px(4 * (1 - (float) ((progress * 4) % 1)));
        }
        g.renderOutline(gx - r, gy - r, 2 * r + 1, 2 * r + 1, color);
    }

    @Override
    void click(double mx, double my, int button, TutorialLesson lesson) {
        if (phase == PANEL_PRACTICE && button == 1 && !moving && step == 1 && hit(middle(), mx, my)) {
            removePoint();
            lesson.checkWavePoint(node);
            sync(lesson);
        } else super.click(mx, my, button, lesson);
    }

    @Override
    boolean pressControl(double mx, double my, TutorialLesson lesson) {
        if (phase != PANEL_PRACTICE) return false;
        if (step == 1) {
            if (!hit(middle(), mx, my)) return false;
            beforeX = node.curveX[1];
            beforeY = node.curveY[1];
            moving = true;
            return true;
        }
        if (!hit(target(), mx, my)) {
            firstClick = 0;
            lesson.checkWavePoint(node);
            return false;
        }
        long now = System.currentTimeMillis();
        if (firstClick != 0 && now - firstClick < GraphChartEditor.DOUBLE_CLICK_MS) {
            setPoint(node, START);
            lesson.checkWavePoint(node);
            sync(lesson);
        } else firstClick = now;
        return true;
    }

    @Override
    boolean dragging() { return moving; }

    private void move(double mx, double my) {
        if (hit(target(), mx, my)) setPoint(node, GOAL);
        else {
            float localX = (float) ((mx - px(x)) / zoom), localY = (float) ((my - px(y)) / zoom);
            GraphChartEditor.movePoint(node, 1, localX, localY, scale);
        }
    }

    @Override
    void drag(double mx, double my, int button, double dx, double dy) {
        if (moving && button == 0) move(mx, my);
        else super.drag(mx, my, button, dx, dy);
    }

    @Override
    void release(double mx, double my, int button, TutorialLesson lesson) {
        super.release(mx, my, button, lesson);
        if (moving && button == 0) {
            if (!view.has(mx, my)) {
                cancel();
                return;
            }
            move(mx, my);
            moving = false;
            lesson.checkWavePoint(node);
            sync(lesson);
        }
    }

    @Override
    void cancel() {
        super.cancel();
        firstClick = 0;
        if (moving) {
            node.curveX[1] = beforeX;
            node.curveY[1] = beforeY;
            moving = false;
        }
    }
}
