package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.FaceMapper.Frame;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;

import java.util.Arrays;
import java.util.DoubleSummaryStatistics;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 只汇总手机提示期间的动作，丢弃单帧。测试固定按镜像、100% 灵敏度评估。
 *  Keep aggregates only. Evaluate against the mirrored phone prompts at unit sensitivity. */
final class FollowCheck {
    record Result(String brief, String details) {}
    private static final String[] PROMPTS = {"正视","左转","右转","低头","抬头","回正","左看","右看","上看","下看",
            "一眨","二眨","抬眉","张嘴","回中"};
    private static final int RECENTER = 5, FIRST_BLINK = 10, SECOND_BLINK = 11, RETURN = 14;
    private static final Channel[] AXES = {HEAD_YAW,HEAD_PITCH,LOOK_X,LOOK_Y,BLINK_LEFT,BLINK_RIGHT,
            BROW_LEFT,BROW_RIGHT,JAW_OPEN};
    private final AtomicReference<Frame> neutral = new AtomicReference<>();
    private volatile Result last;
    private Run run;

    Result result() { return last; }
    Frame takeNeutral() { return neutral.getAndSet(null); }
    void cancel() { run = null; }

    void sample(int stage, int ms, CameraFeed.Event event, int phoneMs, int encodeMs, long visionMs) {
        if (stage < 0 || stage >= PROMPTS.length || ms < 0 || ms >= 2500) return;
        if (stage == 0 && (run == null || run.stage > 0)) run = new Run();
        if (run == null || stage < run.stage) return;
        if (stage > run.stage && (run.stage == 0 || run.stage == RECENTER)) {
            Frame center = (run.stage == 0 ? run.center : run.front).mean();
            if (center != null) {
                run.mapper.useNeutral(center);
                neutral.set(center);
            }
        }
        run.sample(stage,ms,event,phoneMs,encodeMs,visionMs);
    }

    String finish() {
        if (run == null) return "没有测试数据，请重新开始";
        last = run.report();
        run = null;
        return last.brief();
    }

    private static final class Center {
        final double[] sum = new double[10];
        int count, pupils;
        void add(Frame f) {
            if (!FaceMapper.frontal(f)) return;
            count++;
            sum[0] += f.pitch(); sum[1] += f.yaw(); sum[2] += f.roll();
            sum[3] += f.eyeLeft(); sum[4] += f.eyeRight();
            sum[5] += f.browLeft(); sum[6] += f.browRight(); sum[7] += f.mouth();
            if (f.hasGaze()) {
                pupils++;
                sum[8] += f.gazeX(); sum[9] += f.gazeY();
            }
        }
        float avg(int i) {
            int n = i < 8 ? count : pupils;
            return n > 0 ? (float)(sum[i] / n) : Float.NaN;
        }
        Frame mean() {
            return count < 5 ? null : new Frame(0,1,avg(0),avg(1),avg(2),avg(8),avg(9),avg(3),avg(4),
                    avg(5),avg(6),avg(7));
        }
    }

    private static final class Stats {
        final DoubleSummaryStatistics[] values = new DoubleSummaryStatistics[AXES.length];
        int total, found, gaze;
        Stats() { Arrays.setAll(values,i -> new DoubleSummaryStatistics()); }
        double avg(int i) { return values[i].getAverage(); }
        boolean held(int i, double minimum) {
            return values[i].getCount() >= 5 && Math.copySign(1,minimum)*avg(i) >= Math.abs(minimum);
        }
    }

    private static final class Timing {
        final int[] bins = new int[3001];
        int count;
        void add(double ms) {
            if (ms >= 0 && ms <= 3000) { count++; bins[(int)Math.round(ms)]++; }
        }
        int percentile(int pct) {
            int n=0;
            for (int i=0; i<bins.length; i++) if ((n+=bins[i])*100 >= count*pct) return i;
            return bins.length-1;
        }
        String range() { return count == 0 ? "无数据" : percentile(50) + " / " + percentile(95) + " ms"; }
    }

    private static final class Run {
        final FaceMapper mapper = new FaceMapper();
        final Center center = new Center(), front = new Center();
        final Stats[] stats = new Stats[PROMPTS.length];
        final Timing phone = new Timing(), encode = new Timing(), vision = new Timing();
        int stage, frames, valid, blinks;
        boolean closed;
        long start=-1, end;
        double lastYaw, lastPitch, shake;
        int still;

        Run() { Arrays.setAll(stats,i -> new Stats()); }

        void sample(int step, int ms, CameraFeed.Event event, int phoneMs, int encodeMs, long visionMs) {
            stage = step;
            if (start < 0) start = event.received();
            end = event.received();
            phone.add(phoneMs);
            encode.add(encodeMs);
            vision.add(visionMs);
            frames++;
            var s = stats[step];
            s.total++;
            var f = event.frame();
            if (f == null || f.confidence() < .5f || visionMs > LiveSession.FRESH_MS) return;
            var pose = mapper.map(f,true,1);
            if (pose == null) return;
            valid++;
            s.found++;
            if (f.hasGaze()) s.gaze++;
            // 忽略换动作的第一秒。眨眼是短事件，按双眼闭合再睁开计数。
            // Skip the reaction interval except for blinks. Count a close-open cycle once.
            if (step == FIRST_BLINK || step == SECOND_BLINK) {
                float a = pose.value(BLINK_LEFT), b = pose.value(BLINK_RIGHT);
                if (Math.min(a,b) >= .55f) closed = true;
                if (closed && Math.max(a,b) < .25f) { blinks++; closed = false; }
            } else if (ms < 1000) return;
            if (step == 0) center.add(f);
            if (step == RECENTER) front.add(f);
            for (int i=0;i<AXES.length;i++) {
                if ((i==2 || i==3) && !f.hasGaze()) continue;
                s.values[i].accept(pose.value(AXES[i]));
            }
            if (step == RETURN) {
                double y = pose.value(HEAD_YAW), p = pose.value(HEAD_PITCH);
                if (still++ > 0) shake += Math.pow(y-lastYaw,2) + Math.pow(p-lastPitch,2);
                lastYaw=y; lastPitch=p;
            }
        }

        Result report() {
            boolean head = stats[1].held(0,-5) && stats[2].held(0,5)
                    && stats[3].held(1,3) && stats[4].held(1,-3);
            // 回中仍然抬眉时不能把偏离基准当成成功。 / Require a lift above the relaxed return pose.
            boolean brow = stats[12].held(6,stats[RETURN].avg(6)+.12) && stats[12].held(7,stats[RETURN].avg(7)+.12)
                    && Math.max(stats[RETURN].avg(6),stats[RETURN].avg(7)) < .25;
            boolean jaw = stats[13].held(8,.25);
            var missed = new java.util.ArrayList<String>();
            if (!head) missed.add("头部");
            if (front.pupils < 5) missed.add("视线");
            else {
                if (!stats[6].held(2,-.08) || !stats[7].held(2,.08)) missed.add("左右视线");
                if (!stats[8].held(3,-.06) || !stats[9].held(3,.06)) missed.add("上下视线");
            }
            if (blinks != 2) missed.add("眨眼");
            if (!brow) missed.add("抬眉");
            if (!jaw) missed.add("张嘴");
            String brief = center.count < 5 || stage > RECENTER && front.count < 5 ? "正脸校准不足，请放松表情重试" :
                    stage < RETURN || still < 5 || valid < .7*frames ||
                    Arrays.stream(stats).anyMatch(s -> s.found < 5 || s.found < .5*s.total)
                    ? "跟踪样本不足，请保持单人入镜重试" :
                    missed.isEmpty() ? "五项均有响应，已完成校准" : "建议复核 " + String.join("、",missed);
            StringBuilder text = new StringBuilder(brief).append("\n");
            var fmt = new java.util.Formatter(text,Locale.ROOT);
            fmt.format("有效 %d/%d 帧   %.1f 帧/秒   正脸校准 %d + %d 帧   双眼眨动 %d 次%n",
                    valid,frames,1000.0*(frames-1)/Math.max(1,end-start),center.count,front.count,blinks);
            fmt.format("中位 / P95   手机编码到响应 %s   其中编码 %s   Mac 收帧至识别 %s%n",
                    phone.range(),encode.range(),vision.range());
            if (still >= 5) fmt.format("回中时头部相邻帧角度变化 RMS %.3f°%n",Math.sqrt(shake/(still-1)));
            fmt.format("镜像 100%%，正视和回正为各次校准前数值。方向取保持段均值，眨眼取峰值，视线及表情单位 %%%n");
            fmt.format("动作    有效/全部   视线帧   转头°   点头°    眼 X    眼 Y    闭左    闭右    眉左    眉右    张喙%n");
            for (int j=0;j<stats.length;j++) {
                Stats s = stats[j];
                fmt.format("%s   %3d/%3d   %3d ",PROMPTS[j],s.found,s.total,s.gaze);
                for (int k=0;k<AXES.length;k++) {
                    if (s.values[k].getCount()==0) fmt.format("%7s","—");
                    else {
                        boolean peak = (j==FIRST_BLINK || j==SECOND_BLINK) && (k==4 || k==5);
                        fmt.format("%7.1f",(k<2 ? 1 : 100)*(peak ? s.values[k].getMax() : s.avg(k)));
                    }
                }
                fmt.format("%n");
            }
            return new Result(brief,text.toString());
        }
    }
}
