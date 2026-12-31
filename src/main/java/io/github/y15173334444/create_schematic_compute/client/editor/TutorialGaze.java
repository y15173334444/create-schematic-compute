package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 视线只追随有教学意义的目标。眼睛先行，头和颈部逐渐跟上。
 *  Track only lesson targets. Eyes lead while the head and upper neck follow more slowly. */
final class TutorialGaze {
    private static final float RAD = (float) (Math.PI / 180);
    private float weight, eyeX, eyeY, headX, headY, neckX, neckY;

    void tick(Pt point, TutorialUi.Box area, long delta) {
        boolean active = point != null && area.w() > 0 && area.h() > 0;
        float x = active ? axis(point.x() - area.x(), area.w()) : 0;
        float y = active ? axis(point.y() - area.y(), area.h()) : 0;
        float eye = response(delta, 55);
        float head = response(delta, 145);
        float neck = response(delta, 235);
        weight += ((active ? 1 : 0) - weight) * eye;
        eyeX += (x - eyeX) * eye;
        eyeY += (y - eyeY) * eye;
        headX += (x - headX) * head;
        headY += (y - headY) * head;
        neckX += (x - neckX) * neck;
        neckY += (y - neckY) * neck;
    }

    private static float axis(float coordinate, int size) {
        return Math.clamp(2 * coordinate / size - 1, -1, 1);
    }

    private static float response(long ms, int tau) {
        return (float) -Math.expm1(-ms / (double) tau);
    }

    // 虹膜沿眼球斜面滑动。直接写到本帧的矩阵，避免把追视写回动作混合缓存。
    // Slide each iris along the angled eye surface. Never feed tracking back into clip blending.
    static float irisZ(float x) { return -0.10f + 0.24f * x; }
    static float irisY(float y) { return -0.08f - 0.30f * y; }
    static float irisX(boolean left, float z) { return (left ? 0.81f : -0.81f) * z; }

    private static float remaining(StarryNightControls controls, StarryNightControls.Channel channel) {
        return controls == null ? 1 : 1 - controls.weight(channel);
    }

    void apply(Matrix4f transform, Vector3f pivot, String bone, Vector3f offset, StarryNightControls controls) {
        switch (bone) {
            case "Iris_L", "Iris_R" -> {
                if (weight == 0) return;
                float z = irisZ(eyeX), y = irisY(eyeY), x = irisX(bone.equals("Iris_L"), z);
                float horizontal = weight * remaining(controls, LOOK_X);
                float vertical = weight * remaining(controls, LOOK_Y);
                transform.translate((x - offset.x) * horizontal, (y - offset.y) * vertical, (z - offset.z) * horizontal);
            }
            // 合计最多左右 6°、上下 5°，看向画布角落也保留清晰的侧影。
            // Limit combined tracking to 6° yaw and 5° pitch to keep a readable profile at the corners.
            case "Head" -> aim(transform, pivot, headX * 5 * remaining(controls, HEAD_YAW),
                    -headY * 4 * remaining(controls, HEAD_PITCH));
            case "Neck_arch" -> aim(transform, pivot, neckX * remaining(controls, HEAD_YAW),
                    -neckY * remaining(controls, HEAD_PITCH));
        }
    }

    private static void aim(Matrix4f m, Vector3f p, float yaw, float pitch) {
        if (Math.abs(yaw) + Math.abs(pitch) < 0.001f) return;
        m.translate(p).rotateY(yaw * RAD).rotateX(pitch * RAD).translate(-p.x, -p.y, -p.z);
    }
}
