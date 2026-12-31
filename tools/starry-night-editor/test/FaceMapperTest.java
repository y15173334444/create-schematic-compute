package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.FaceMapper.Frame;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

import static io.github.y15173334444.create_schematic_compute.client.editor.FaceMapper.parse;
import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 只使用合成数值，不连接设备。 / Synthetic samples only. No device access. */
public final class FaceMapperTest {
    private static final String REST = "0 0 0 0 0 .30 .30 .42 .42 .02";
    private static final String ACTION = "6 8 4 .08 -.05 0 .30 .51 .42 .245";

    public static void main(String[] args) {
        protocol();
        calibrateAndMirror();
        calibrationWindow();
        externalNeutral();
        missingPupils();
        gainAndLimits();
        timeAndNoise();
        constantTargets();
        fineSteps();
        stabilityAndResponse();
        pitchAndBrows();
        System.out.println("PASS FaceMapperTest");
    }

    private static void protocol() {
        var f = parse("  FACE  17  .95 " + ACTION + "  ");
        assert f.millis() == 17 && f.confidence() == .95f && f.hasGaze();
        assert f.pitch() == 6 && f.yaw() == 8 && f.roll() == 4;
        assert f.gazeX() == .08f && f.gazeY() == -.05f;
        assert f.eyeLeft() == 0 && f.eyeRight() == .30f;
        assert f.browLeft() == .51f && f.browRight() == .42f && f.mouth() == .245f;
        for (var line : new String[]{null, "", "STATUS noface", "FACE 1 1", "FACE 1 1 " + REST + " 1",
                "FACE -1 1 " + REST, "FACE 1 1.1 " + REST, "FACE 1 NaN " + REST,
                "FACE 1 1 Infinity 0 0 0 0 .30 .30 .42 .42 .02",
                "FACE 1 1 0 0 0 - 0 .30 .30 .42 .42 .02",
                "FACE 1 1 0 0 0 NaN NaN .30 .30 .42 .42 .02",
                "FACE 1 1 0 0 0 - - .30 -.2 .42 .42 .02"})
            assert parse(line) == null : line;
    }

    // 中性帧故意左右不对称。 / Use deliberately asymmetric neutral landmarks.
    private static void calibrateAndMirror() {
        var mapper = new FaceMapper();
        var reference = parse("FACE 12 1 3 -6 2 .04 .03 .26 .35 .40 .47 .05");
        assert mapper.map(reference, false, 1).value(HEAD_YAW) == -6;
        assert mapper.calibrate(reference);
        assert mapper.map(reference, false, 1) == null;
        assert !mapper.calibrate(parse("FACE 13 1 3 -6 2 - - .03 .35 .40 .47 .05"));
        assert !mapper.calibrate(parse("FACE 13 1 3 -6 2 - - .26 .03 .40 .47 .05"));
        assert !mapper.calibrate(parse("FACE 13 1 3 -6 2 .04 .03 .26 .35 .40 .47 .35"));
        assert !mapper.calibrate(parse("FACE 13 1 3 36 2 .04 .03 .26 .35 .40 .47 .05"));
        assert !mapper.calibrate(parse("FACE 13 .49 " + REST));
        assert !mapper.calibrate(parse("FACE 11 1 " + REST));
        assertNeutral(mapper.map(parse("FACE 14 1 3 -6 2 .04 .03 .26 .35 .40 .47 .05"), false, 1));
        String action = "9 2 6 .12 -.02 0 .35 .49 .47 .275";
        var normal = mapper.map(parse("FACE 600 1 " + action), false, 1);
        var mirror = mapper.map(parse("FACE 601 1 " + action), true, 1);
        for (var pose : new Pose[]{normal, mirror}) {
            boolean flip = pose == mirror;
            near(pose.value(HEAD_PITCH), 6);
            near(pose.value(HEAD_YAW), flip ? -8 : 8);
            near(pose.value(HEAD_ROLL), flip ? -4 : 4);
            near(pose.value(LOOK_X), flip ? -.5f : .5f);
            near(pose.value(LOOK_Y), -.5f);
            near(pose.value(flip ? BLINK_LEFT : BLINK_RIGHT), 1);
            near(pose.value(flip ? BLINK_RIGHT : BLINK_LEFT), 0);
            near(pose.value(flip ? BROW_LEFT : BROW_RIGHT), .5f);
            near(pose.value(flip ? BROW_RIGHT : BROW_LEFT), 0);
            near(pose.value(JAW_OPEN), .5f);
        }
        mapper.reset();
        assertNeutral(mapper.map(parse("FACE 0 .5 " + REST), true, 1));
    }

    // 当前帧只算一次。剔除超时、偏头和眨眼样本，缺瞳不改变其他通道的权重。
    // Count the current frame once. Reject old, turned and blinking samples. Missing pupils affect only gaze.
    private static void calibrationWindow() {
        var mapper = new FaceMapper();
        for (String sample : new String[]{
                "0 1 0 6 0 .01 0 .30 .30 .42 .42 .02",
                "100 1 0 4 0 .02 0 .30 .30 .42 .42 .02",
                "185 1 0 5 0 - - .30 .30 .42 .42 .02",
                "220 1 0 15 0 .04 0 .30 .30 .42 .42 .02",
                "350 1 0 6 0 .04 0 0 .30 .42 .42 .02"})
            assert mapper.map(parse("FACE " + sample), false, 1) != null;
        var current = parse("FACE 400 1 0 6 0 .06 0 .30 .30 .42 .42 .02");
        assert mapper.map(current, false, 1) != null;
        assert mapper.calibrate(current);
        var pose = mapper.map(parse("FACE 401 1 0 9 0 .12 0 .30 .30 .42 .42 .02"), false, 1);
        near(pose.value(HEAD_YAW), 4);
        near(pose.value(LOOK_X), .5f);
        // 异常历史不能污染或阻止新的单帧校准。 / An extreme prior frame cannot veto a new baseline.
        mapper.map(parse("FACE 420 1 0 -17 0 .10 0 .18 .30 .52 .42 .02"), false, 1);
        assert mapper.calibrate(parse("FACE 421 1 " + REST));
        assertNeutral(mapper.map(parse("FACE 422 1 " + REST), false, 1));
    }

    private static void externalNeutral() {
        var mapper = new FaceMapper();
        mapper.map(parse("FACE 70 1 " + ACTION), false, 1);
        mapper.useNeutral(parse("FACE 99999 1 0 5 0 .04 0 .30 .30 .42 .42 .02"));
        assert mapper.map(parse("FACE 70 1 " + REST), false, 1) == null;
        var pose = mapper.map(parse("FACE 71 1 0 5 0 - - .30 .30 .42 .42 .02"), false, 1);
        assertNeutral(pose);
        mapper.useNeutral(parse("FACE 1 1 " + REST));
        assertNeutral(mapper.map(parse("FACE 72 1 " + REST), false, 1));
        mapper.reset();
        assertNeutral(mapper.map(parse("FACE 0 1 " + REST), false, 1));
    }

    private static void missingPupils() {
        var mapper = new FaceMapper();
        var first = mapper.map(parse("FACE 0 1 " + ACTION), false, 1);
        String missing = " 1 6 8 4 - - 0 .30 .51 .42 .245";
        for (int t : new int[]{33, 86, 100}) {
            var f = parse("FACE " + t + missing);
            assert !f.hasGaze();
            var pose = mapper.map(f, false, 1);
            near(pose.value(LOOK_X), .5f);
            near(pose.value(LOOK_Y), -.5f);
            assert pose.value(BLINK_RIGHT) == 1 && pose.value(HEAD_YAW) == 8;
        }
        var decaying = mapper.map(parse("FACE 135" + missing), false, 1);
        assert decaying.value(LOOK_X) > 0 && decaying.value(LOOK_X) < first.value(LOOK_X);
        var single = new FaceMapper();
        single.map(parse("FACE 0 1 " + ACTION), false, 1);
        near(single.map(parse("FACE 135" + missing), false, 1).value(LOOK_X), decaying.value(LOOK_X));
        assert mapper.map(parse("FACE 460" + missing), false, 1).value(LOOK_X) < .01f;
        assert mapper.map(parse("FACE 960" + missing), false, 1).value(LOOK_X) == 0;
        assert mapper.calibrate(parse("FACE 961 1 0 0 0 - - .30 .30 .42 .42 .02"));
        near(mapper.map(parse("FACE 962 1 " + ACTION), false, 1).value(LOOK_X), .5f);
        assert mapper.map(parse("FACE 980" + missing), true, 1).value(LOOK_X) == 0;
    }

    private static void gainAndLimits() {
        for (float gain : new float[]{.5f, 1, 2}) {
            var pose = new FaceMapper().map(parse("FACE 0 1 " + ACTION), false, gain);
            near(pose.value(HEAD_YAW), 8 * gain);
            near(pose.value(LOOK_X), .5f * gain);
            near(pose.value(BROW_RIGHT), .5f * gain);
            near(pose.value(JAW_OPEN), .5f * gain);
            near(pose.value(BLINK_RIGHT), 1);
        }
        var edge = new FaceMapper().map(parse("FACE 1 1 -45 55 60 -.3 .3 0 0 .9 .9 1"), false, 2);
        for (var c : Channel.values()) {
            assert edge.has(c) == c.tracked : c;
            if (c.tracked) assert edge.value(c) == (c == HEAD_PITCH || c == LOOK_X ? c.min : c.max) : c;
        }
    }

    private static void timeAndNoise() {
        var mapper = new FaceMapper();
        assertNeutral(mapper.map(parse("FACE 10 1 .3 -.4 .1 .009 -.008 .28 .31 .43 .41 .03"), false, 1));
        assert mapper.map(null, false, 1) == null;
        assert mapper.map(parse("FACE 11 1 " + ACTION), false, Float.NaN) == null;
        assert mapper.map(parse("FACE 90 .49 " + ACTION), true, 1) == null;
        assert mapper.map(parse("FACE 10 1 " + ACTION), true, 1) == null;
        assert mapper.map(parse("FACE 9 1 " + ACTION), true, 1) == null;
        assert mapper.map(new Frame(90, 1, 0, 0, 0, Float.NaN, 0, .3f, .3f, .4f, .4f, 0), true, 1) == null;
        var first = mapper.map(parse("FACE 43 1 " + ACTION), false, 1);
        assert first.value(HEAD_YAW) > 0 && first.value(HEAD_YAW) < 8;
        assert first.value(BLINK_RIGHT) > .9f;

        // 同样一段时间拆成两帧，应与一次采样等效。 / A constant target should yield the same result at half frame rate.
        var second = mapper.map(parse("FACE 76 1 " + ACTION), false, 1);
        var slow = new FaceMapper();
        assertNeutral(slow.map(parse("FACE 10 1 " + REST), false, 1));
        var combined = slow.map(parse("FACE 76 1 " + ACTION), false, 1);
        for (var c : Channel.values()) near(second.value(c), combined.value(c));
        assertNeutral(mapper.map(parse("FACE 576 1 " + REST), false, 1));
    }

    // 正反两个方向都跨越快慢阈值，并覆盖限幅目标。 / Cross the transition in both directions, including clamped targets.
    private static void constantTargets() {
        for (String target : new String[]{ACTION, REST, "-45 55 60 -.3 .3 0 0 .9 .9 1"}) {
            String start = target.equals(ACTION) ? REST : ACTION;
            var single = new FaceMapper();
            var split = new FaceMapper();
            var initial = parse("FACE 0 1 " + start);
            single.map(initial, false, 1);
            split.map(initial, false, 1);
            var direct = single.map(parse("FACE 211 1 " + target), false, 1);
            Pose stepped = null;
            for (int t : new int[]{1, 8, 27, 34, 57, 58, 103, 145, 211})
                stepped = split.map(parse("FACE " + t + " 1 " + target), false, 1);
            for (var c : Channel.values()) near(stepped.value(c), direct.value(c));
        }
    }

    private static void stabilityAndResponse() {
        var mapper = new FaceMapper();
        mapper.map(parse("FACE 0 1 " + ACTION), false, 1);
        var small = mapper.map(parse("FACE 42 1 6 9 4 .092 -.05 0 .30 .51 .42 .265"), false, 1);
        assert small.value(HEAD_YAW) > 8 && small.value(HEAD_YAW) < 8.35;
        assert small.value(LOOK_X) > .5 && small.value(LOOK_X) < .53;
        assert small.value(JAW_OPEN) > .5 && small.value(JAW_OPEN) < .53;
        mapper.reset();
        mapper.map(parse("FACE 0 1 " + REST), false, 1);
        var quick = mapper.map(parse("FACE 41 1 " + ACTION), false, 1);
        assert quick.value(JAW_OPEN) >= .45 && quick.value(BLINK_RIGHT) > .97;
        var large = mapper.map(parse("FACE 120 1 " + ACTION), false, 1);
        assert large.value(HEAD_YAW) > 7.2 && large.value(LOOK_X) > .45;
    }

    // 极小的时间间隔也应保持相同响应。 / Check accumulation with sub-frame time steps.
    private static void fineSteps() {
        var split = new FaceMapper();
        var direct = new FaceMapper();
        var start = parse("FACE 0 1 " + REST);
        direct.map(start,false,1);
        split.map(start,false,1);
        for (int t=1;t<=499;t++) {
            var f = new Frame(t,1,4,21.35f,0,0,0,.30f,.30f,.42f,.42f,.02f);
            var pose = split.map(f,false,1);
            if (t==499) near(pose.value(HEAD_YAW),direct.map(f,false,1).value(HEAD_YAW));
        }
    }

    private static void assertNeutral(Pose pose) {
        for (var c : Channel.values()) assert pose.has(c) == c.tracked && pose.value(c) == 0 : c;
    }

    private static void pitchAndBrows() {
        var mapper = new FaceMapper();
        var reference = parse("FACE 0 1 1 2 0 0 0 .3 .3 .78 .72 .02");
        assert mapper.calibrate(reference);
        // 偏头时压制小幅误差。保留明确的上下视线与独立眉毛动作。
        // Suppress small offsets during pitch without losing clear glances or deliberate brow movement.
        var noise = mapper.map(parse("FACE 10 1 -7 2 0 0 -.019 .3 .3 .84 .77 .02"),true,1);
        near(noise.value(LOOK_Y),0);
        near(noise.value(BROW_LEFT),0);
        near(noise.value(BROW_RIGHT),0);
        var down = mapper.map(parse("FACE 510 1 -7 2 0 0 .06 .3 .3 .96 .72 .02"),true,1);
        near(down.value(LOOK_Y),.6f);
        near(down.value(BROW_LEFT),1);
        near(down.value(BROW_RIGHT),0);
        var up = mapper.map(parse("FACE 1010 1 9 2 0 0 -.06 .3 .3 .96 .72 .02"),true,1);
        near(up.value(LOOK_Y),-.6f);
        near(up.value(BROW_LEFT),1);
    }

    private static void near(float actual, float expected) {
        assert Math.abs(actual - expected) < .00001f : actual + " != " + expected;
    }
}
