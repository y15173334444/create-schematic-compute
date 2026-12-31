package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

import java.util.ArrayDeque;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;
import static java.lang.Float.parseFloat;

/** 单次采集的中性参考和滤波历史。 / Neutral reference and filter history for one capture session. */
final class FaceMapper {
    // 角度用度。眼、眉和视线以眼宽为单位，内唇间距以外嘴宽为单位。左右均以本人为准。
    // Degrees, eye widths and outer mouth widths. Left and right are anatomical.
    record Frame(long millis, float confidence, float pitch, float yaw, float roll,
                 float gazeX, float gazeY, float eyeLeft, float eyeRight,
                 float browLeft, float browRight, float mouth) {
        boolean hasGaze() { return Float.isFinite(gazeX) && Float.isFinite(gazeY); }

        private boolean valid() {
            return millis >= 0 && confidence >= 0 && confidence <= 1
                    && Math.abs(pitch) <= 180 && Math.abs(yaw) <= 180 && Math.abs(roll) <= 180
                    && ((Float.isNaN(gazeX) && Float.isNaN(gazeY)) || (Math.abs(gazeX) <= 1 && Math.abs(gazeY) <= 1))
                    && eyeLeft >= 0 && eyeLeft <= 1 && eyeRight >= 0 && eyeRight <= 1
                    && browLeft >= 0 && browLeft <= 2 && browRight >= 0 && browRight <= 2
                    && mouth >= 0 && mouth <= 2;
        }
    }

    private static final Frame DEFAULT = new Frame(0, 1, 0, 0, 0, 0, 0, .30f, .30f, .42f, .42f, .02f);
    private static final int FILTER_RESET_MS = 500, GAZE_HOLD_MS = 100, CALIBRATION_MS = 300;
    private final ArrayDeque<Frame> samples = new ArrayDeque<>();
    private long lastGaze = -1, calibratedAt = -1;
    private Frame neutral = DEFAULT;
    private long lastMillis = -1;
    private final double[] filtered = new double[Channel.values().length];
    private boolean initialized;
    private boolean previousMirror;

    // 只有成对的短横线表示瞳孔不可用，拒绝文本 NaN 和残缺的坐标。
    // Only a pair of dashes denotes missing pupils. Reject literal NaNs and partial coordinates.
    static Frame parse(String line) {
        if (line == null || line.length() > 512) return null;
        var t = line.strip().split(" +", 14);
        if (t.length != 13 || !t[0].equals("FACE")) return null;
        boolean missing = t[6].equals("-") && t[7].equals("-");
        try {
            var frame = new Frame(Long.parseLong(t[1]), parseFloat(t[2]), parseFloat(t[3]),
                    parseFloat(t[4]), parseFloat(t[5]), missing ? Float.NaN : parseFloat(t[6]),
                    missing ? Float.NaN : parseFloat(t[7]), parseFloat(t[8]), parseFloat(t[9]),
                    parseFloat(t[10]), parseFloat(t[11]), parseFloat(t[12]));
            return frame.valid() && (missing || frame.hasGaze()) ? frame : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean usable(Frame f) {
        return f != null && f.valid() && f.confidence >= .5f && f.millis >= calibratedAt && f.millis >= lastMillis;
    }

    static boolean frontal(Frame f) {
        return Math.abs(f.pitch) <= 20 && Math.abs(f.yaw) <= 20 && Math.abs(f.roll) <= 20
                && f.eyeLeft >= .14f && f.eyeRight >= .14f && f.mouth <= .15f;
    }

    // 只平均与当前正脸接近的样本。异常旧帧不否决本次校准，首帧也可单独使用。
    // Average only near the current neutral expression. Outliers cannot veto a valid single frame.
    boolean calibrate(Frame f) {
        if (!usable(f) || !frontal(f)) return false;
        int count = 1, gazeCount = f.hasGaze() ? 1 : 0;
        double pitch = f.pitch, yaw = f.yaw, roll = f.roll;
        double x = f.hasGaze() ? f.gazeX : 0, y = f.hasGaze() ? f.gazeY : 0;
        double el = f.eyeLeft, er = f.eyeRight, bl = f.browLeft, br = f.browRight, mouth = f.mouth;
        for (var p : samples) {
            if (p.millis == f.millis || f.millis - p.millis > CALIBRATION_MS
                    || Math.abs(p.pitch-f.pitch) > 3 || Math.abs(p.yaw-f.yaw) > 3 || Math.abs(p.roll-f.roll) > 3
                    || Math.abs(p.eyeLeft-f.eyeLeft) > .05 || Math.abs(p.eyeRight-f.eyeRight) > .05
                    || Math.abs(p.browLeft-f.browLeft) > .06 || Math.abs(p.browRight-f.browRight) > .06
                    || Math.abs(p.mouth-f.mouth) > .04) continue;
            count++;
            pitch += p.pitch; yaw += p.yaw; roll += p.roll;
            el += p.eyeLeft; er += p.eyeRight; bl += p.browLeft; br += p.browRight; mouth += p.mouth;
            // 瞳孔单独筛选，缺测不能用零稀释均值。 / Missing pupils do not contribute zero to the mean.
            if (p.hasGaze() && (!f.hasGaze() || (Math.abs(p.gazeX-f.gazeX) <= .05 && Math.abs(p.gazeY-f.gazeY) <= .04))) {
                x += p.gazeX; y += p.gazeY;
                gazeCount++;
            }
        }
        useNeutral(new Frame(f.millis, f.confidence, (float)(pitch/count), (float)(yaw/count), (float)(roll/count),
                gazeCount == 0 ? Float.NaN : (float)(x/gazeCount), gazeCount == 0 ? Float.NaN : (float)(y/gazeCount),
                (float)(el/count), (float)(er/count), (float)(bl/count), (float)(br/count), (float)(mouth/count)));
        calibratedAt = f.millis;
        return true;
    }

    // 外部基准没有本地时序含义，保留输入流去重时钟。 / An external baseline never advances the source clock.
    void useNeutral(Frame baseline) {
        neutral = baseline;
        samples.clear();
        lastGaze = -1;
        java.util.Arrays.fill(filtered, 0);
        initialized = false;
    }

    void reset() {
        useNeutral(DEFAULT);
        lastMillis = calibratedAt = -1;
    }

    Pose map(Frame f, boolean mirror, float sensitivity) {
        if (!usable(f) || f.millis == lastMillis || !Float.isFinite(sensitivity)) return null;
        while (!samples.isEmpty() && f.millis - samples.getFirst().millis > CALIBRATION_MS) samples.removeFirst();
        if (frontal(f)) samples.addLast(f);
        float gain = Math.clamp(sensitivity, .5f, 2f);
        float direction = mirror ? -1 : 1;
        // 先各自减去本人的基准，再交换两侧，避免将天生的不对称误作表情。
        // Subtract each side's own baseline before mirroring so asymmetry stays neutral.
        float blinkL = blink(f.eyeLeft, neutral.eyeLeft, gain);
        float blinkR = blink(f.eyeRight, neutral.eyeRight, gain);
        float browL = brow(f.browLeft, neutral.browLeft, gain);
        float browR = brow(f.browRight, neutral.browRight, gain);
        float x = 0, y = 0;
        if (f.hasGaze()) {
            x = quiet(f.gazeX - (neutral.hasGaze() ? neutral.gazeX : 0), .01f) * gain / .16f;
            // 俯仰会混入小幅纵向瞳孔偏移。扩大中性区，不从点头方向推断视线。
            // Pitch contaminates small vertical pupil shifts. Reject ambiguous motion without inventing gaze.
            float margin = .01f + .0015f * Math.min(10, Math.abs(f.pitch - neutral.pitch));
            y = quiet(f.gazeY - (neutral.hasGaze() ? neutral.gazeY : 0), margin) * gain / .10f;
        }

        // 镜像切换或长时间失跟后直接采用新姿势。 / Start fresh after mirroring or a long gap.
        long dt = !initialized || mirror != previousMirror ? FILTER_RESET_MS : f.millis - lastMillis;
        var pose = Pose.builder();
        smooth(pose, HEAD_PITCH, quiet(f.pitch - neutral.pitch, .5f) * gain, dt);
        smooth(pose, HEAD_YAW, quiet(f.yaw - neutral.yaw, .5f) * gain * direction, dt);
        smooth(pose, HEAD_ROLL, quiet(f.roll - neutral.roll, .5f) * gain * direction, dt);
        // 短暂缺瞳时保持上次方向，跨越宽限期时只衰减超出的时间。
        // Hold brief pupil dropouts. Decay only the part of this interval beyond the grace period.
        if (dt >= FILTER_RESET_MS) lastGaze = -1;
        if (f.hasGaze()) lastGaze = f.millis;
        long gazeDt = !f.hasGaze() && lastGaze >= 0
                ? Math.clamp(f.millis - lastGaze - GAZE_HOLD_MS, 0, dt) : dt;
        smooth(pose, LOOK_X, x * direction, gazeDt);
        smooth(pose, LOOK_Y, y, gazeDt);
        // 模型的 _L 投影到正面画面左侧，和开启镜像时本人的左眼同侧。
        // The rig's _L appears on screen left, matching the subject's left eye in mirror mode.
        smooth(pose, BLINK_LEFT, mirror ? blinkL : blinkR, dt);
        smooth(pose, BLINK_RIGHT, mirror ? blinkR : blinkL, dt);
        smooth(pose, BROW_LEFT, mirror ? browL : browR, dt);
        smooth(pose, BROW_RIGHT, mirror ? browR : browL, dt);
        smooth(pose, JAW_OPEN, quiet(f.mouth - neutral.mouth, .015f) * gain / .45f, dt);
        initialized = true;
        lastMillis = f.millis;
        previousMirror = mirror;
        return pose.build();
    }

    // 中心死区外渐入，偏移达到阈值两倍时还原全量。 / Fade in outside the dead zone, reaching full scale at twice its width.
    private static float quiet(float delta, float threshold) {
        return delta * Math.clamp(Math.abs(delta) / threshold - 1, 0, 1);
    }

    // 灵敏度只改变半闭眼强度。最低档也能完全闭眼。 / Adjust partial blinks while retaining full closure at low gain.
    private static float blink(float eye, float open, float gain) {
        return (float) Math.pow(Math.clamp((.77f - eye / open) / .41f, 0, 1), 1 / gain);
    }

    // 静止时的眉眼间距因人而异。小变化先留出余量，持续抬眉不自动归零。
    // Tolerate more noise for wider resting gaps without adapting away a held brow raise.
    private static float brow(float lift, float rest, float gain) {
        float margin = Math.clamp(rest * .095f, .04f, .075f);
        return quiet(lift - rest, margin) * gain / .18f;
    }

    private void smooth(Pose.Builder pose, Channel channel, float target, long dt) {
        // 只在交给骨架时取单精度，避免短间隔采样时舍入误差累积。
        // Round only at the rig boundary so short sampling intervals do not accumulate float error.
        double value = Math.clamp(target, channel.min, channel.max);
        if (initialized && dt < FILTER_RESET_MS) {
            double error = value - filtered[channel.ordinal()];
            double remaining = switch (channel) {
                case HEAD_PITCH, HEAD_YAW, HEAD_ROLL -> decay(error, dt, 1.42, 29, 115);
                case LOOK_X, LOOK_Y -> decay(error, dt, .10, 25, 100);
                case BROW_LEFT, BROW_RIGHT -> decay(error, dt, .22, 40, 145);
                case JAW_OPEN -> decay(error, dt, .065, 14, 45);
                default -> error * Math.exp(-dt / 10.0); // 眨眼不加慢尾。 / Blinks stay fast through closure.
            };
            value -= remaining;
        }
        filtered[channel.ordinal()] = value;
        pose.set(channel, (float) value);
    }

    // 大动作快速跟随，接近目标时压低细抖。精确计算跨越阈值的时刻，恒定目标拆帧不改变结果。
    // Solve the fast-to-slow crossing inside the interval so a constant target is frame-rate independent.
    private static double decay(double error, long dt, double threshold, int fast, int slow) {
        if (Math.abs(error) <= threshold) return error * Math.exp(-dt / (double) slow);
        double crossing = fast * Math.log(Math.abs(error) / threshold);
        if (dt <= crossing) return error * Math.exp(-dt / (double) fast);
        return Math.copySign(threshold * Math.exp((crossing - dt) / slow), error);
    }
}
