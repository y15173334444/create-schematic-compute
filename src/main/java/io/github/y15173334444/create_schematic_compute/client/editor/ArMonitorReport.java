package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntFunction;

/**
 * 性能报告的显示项。只共享汇总、章节及固定数量的图表桶，原始样本留在操作者一端。
 * Read-only scorecard. Only summary, chapters and bounded chart buckets travel, never raw frame samples.
 */
record ArMonitorReport(List<PerfBenchmark.Result> results, PerfBenchmark.Summary summary,
                       PerfBenchDriver.ReportEnvironment reportEnvironment, IntFunction<int[]> histogram) {
    static ArMonitorReport local(PerfBenchDriver driver) {
        return new ArMonitorReport(driver.results(), driver.summary(), driver.reportEnvironment(), driver::frameTimeHistogram);
    }

    int[] frameTimeHistogram(int count) { return histogram.apply(count); }

    CompoundTag capture(int buckets) {
        var t = new CompoundTag();
        var s = summary;
        t.putDouble("fps", s.avgFps());
        t.putDouble("low", s.low1Fps());
        t.putDouble("worst", s.worstChapterFps());
        t.putDouble("peak", s.maxMs());
        t.putDouble("median", s.p50Ms());
        t.putDouble("p99", s.p99Ms());
        t.putDouble("jitter", s.jitterMs());
        t.putDouble("canvas", s.avgCanvasMs());
        t.putDouble("canvas95", s.canvasP95Ms());
        t.putInt("frames", s.totalFrames());
        t.putInt("hitches", s.hitches());
        t.putInt("w", reportEnvironment.width());
        t.putInt("h", reportEnvironment.height());
        t.putBoolean("lod", reportEnvironment.textLod());
        t.putIntArray("hist", frameTimeHistogram(buckets));
        var rows = new ListTag();
        for (var r : results) {
            var row = new CompoundTag();
            row.putInt("shot", r.shot().ordinal());
            row.putDouble("fps", r.fps());
            row.putDouble("low", r.low1Fps());
            row.putDouble("avg", r.avgMs());
            row.putDouble("p95", r.p95Ms());
            row.putDouble("canvas", r.canvasAvgMs());
            int[] trend = new int[Math.min(r.sparkFps().length, PerfBenchmark.SPARK_BUCKETS)];
            for (int i = 0; i < trend.length; i++) trend[i] = Float.floatToIntBits(r.sparkFps()[i]);
            row.putIntArray("trend", trend);
            rows.add(row);
        }
        t.put("chapters", rows);
        return t;
    }

    static ArMonitorReport read(CompoundTag t) {
        var chapters = t.getList("chapters", Tag.TAG_COMPOUND);
        var shots = PerfBenchmark.Shot.values();
        if (chapters.isEmpty() || chapters.size() > shots.length) return null;
        var rows = new ArrayList<PerfBenchmark.Result>();
        for (int i = 0; i < chapters.size(); i++) {
            var row = chapters.getCompound(i);
            int index = row.getInt("shot");
            if (index < 0 || index >= shots.length) return null;
            var values = row.getIntArray("trend");
            float[] spark = new float[Math.min(values.length, PerfBenchmark.SPARK_BUCKETS)];
            for (int j = 0; j < spark.length; j++) spark[j] = Math.max(0, ArGraphPresentation.coord(Float.intBitsToFloat(values[j])));
            rows.add(new PerfBenchmark.Result(shots[index], 0, 0, 0, 0, reading(row, "fps"), reading(row, "low"),
                reading(row, "avg"), 0, reading(row, "p95"), 0, 0, 0, 0, reading(row, "canvas"), 0, spark));
        }
        var summary = new PerfBenchmark.Summary(reading(t, "fps"), 0, 0, reading(t, "peak"),
            reading(t, "low"), reading(t, "worst"), reading(t, "canvas"), Math.max(0, t.getInt("frames")),
            reading(t, "median"), reading(t, "p99"), reading(t, "jitter"), Math.max(0, t.getInt("hitches")),
            reading(t, "canvas95"));
        var settings = new PerfBenchDriver.ReportEnvironment(t.getInt("w"), t.getInt("h"), t.getBoolean("lod"), false, false, 0);
        int[] hist = t.getIntArray("hist");
        return new ArMonitorReport(List.copyOf(rows), summary, settings, count -> Arrays.copyOf(hist, count));
    }

    private static double reading(CompoundTag t, String key) {
        double v = t.getDouble(key);
        return Double.isFinite(v) ? Math.clamp(v, 0, 1_000_000) : 0;
    }
}
