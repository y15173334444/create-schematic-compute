package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

import static io.github.y15173334444.create_schematic_compute.client.editor.PartTiming.Part.*;

/** 时间窗口属于左键，按段长的百分比保存。缺省部位始终沿用整段补间。
 *  Windows belong to the outgoing key. Omitted parts inherit the full segment. */
record PartTiming(Map<Part, Span> windows) {
    enum Part {
        GAZE("视线"), BLINK("眨眼"), BEAK("喙"), HEAD("头颈"), CREST("冠羽"),
        BODY("身体"), WING_LEFT("左翼"), WING_RIGHT("右翼"), TAIL("尾巴");

        final String label;
        Part(String label) { this.label = label; }
    }

    record Span(int start, int end) {
        static final Span FULL = new Span(0,100);

        Span {
            if (start < 0 || start >= end || end > 100)
                throw new IllegalArgumentException("部位时序需满足 0 ≤ 开始 < 到位 ≤ 100");
        }

        // 先截取时间窗口再缓动，保证起止速度与段落曲线一致。
        // Remap time before easing, preserving the curve's endpoint slopes.
        float progress(float t) {
            if (equals(FULL)) return t;
            if (t <= start/100f) return 0;
            if (t >= end/100f) return 1;
            return (t*100 - start)/(end - start);
        }
    }

    static final PartTiming NONE = new PartTiming(Map.of());
    static final PartTiming LEAD = NONE.with(GAZE,0,40).with(BLINK,8,68).with(HEAD,22,100);
    static final PartTiming FOLLOW = NONE.with(GAZE,0,45).with(BLINK,5,72).with(BEAK,5,85)
            .with(HEAD,12,88).with(CREST,32,100).with(BODY,14,95)
            .with(WING_LEFT,22,98).with(WING_RIGHT,22,98).with(TAIL,38,100);

    PartTiming {
        var copy = new EnumMap<Part, Span>(Part.class);
        copy.putAll(windows);
        copy.values().removeIf(Span.FULL::equals);
        windows = Map.copyOf(copy);
    }

    boolean isDefault() { return windows.isEmpty(); }
    Span span(Part part) { return windows.getOrDefault(part,Span.FULL); }

    PartTiming with(Part part, int start, int end) {
        var value = new Span(start,end);
        if (value.equals(span(Objects.requireNonNull(part)))) return this;
        var next = new EnumMap<Part, Span>(Part.class);
        next.putAll(windows);
        next.put(part,value);
        return new PartTiming(next);
    }
}
