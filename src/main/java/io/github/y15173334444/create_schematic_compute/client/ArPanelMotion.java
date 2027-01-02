package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.ArPanelViewState.Active;
import io.github.y15173334444.create_schematic_compute.network.ArPanelCamera;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.Kind;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.View;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * 仅用于旁观绘制。每次收包从此刻的显示位置接续，最多一个采样周期就到达最新目标。
 * For spectator drawing only. Retarget from the current pose on arrival and finish within one sample period.
 */
final class ArPanelMotion {
    private static final long FRAME_NS = 1_000_000_000L / ArPanelViewPacket.UPDATES_PER_SECOND;

    record Sample(Active active, ArPanelCamera camera) {}

    private Sample from, target;
    private long receivedNs;
    private int[] moveOrigins;

    void clear() {
        from = target = null;
        moveOrigins = null;
    }

    void accept(Active active, ArPanelCamera camera, long nowNs) {
        var current = sample(nowNs);
        receivedNs = nowNs;
        target = new Sample(active, camera);
        from = current != null && sameScope(current, target) ? current : null;
        moveOrigins = null;
        if (from != null && active.view().kind() == Kind.GRAPH && from.active.state() != active.state()
                && active.state().contains("graph", Tag.TAG_COMPOUND))
            moveOrigins = matchMoves(from.active.state().getCompound("graph"), active.state().getCompound("graph"));
    }

    private static boolean sameScope(Sample a, Sample b) {
        var x = a.active.view();
        var y = b.active.view();
        if (a.active.epoch() != b.active.epoch() || a.camera.ownerNodeId() != b.camera.ownerNodeId()
                || x.kind() != y.kind() || x.width() != y.width() || x.height() != y.height()) return false;
        if (a.active.state() == b.active.state()) return true;
        // 演示镜头独立于图视角，进出时指针不能跨画面滑动。
        // The demo has its own camera. Snap the pointer across the screen change.
        if (x.kind() == Kind.GRAPH && a.active.state().contains("idle") != b.active.state().contains("idle"))
            return false;
        // 教程进出或示例链换课同样瞬移：指针不从编辑器画面滑进课程画面。
        // Snap across tutorial transitions and course changes — the pointer never slides from
        // the editor frame into a lesson frame.
        if (x.kind() == Kind.GRAPH) {
            boolean oldLesson = a.active.state().contains("tutorial"), newLesson = b.active.state().contains("tutorial");
            if (oldLesson != newLesson) return false;
            if (oldLesson && !Objects.equals(a.active.state().getCompound("tutorial").getString("course"),
                b.active.state().getCompound("tutorial").getString("course"))) return false;
        }
        // 只在同一设置页内插值光标，不让指针从旧画面滑过来。
        // Smooth the pointer within a settings page, never across page or replay transitions.
        if (x.kind() == Kind.GRAPH && (a.active.state().contains("settings") || b.active.state().contains("settings"))) {
            var oldPage = a.active.state().getCompound("settings");
            var newPage = b.active.state().getCompound("settings");
            return sameInt(oldPage, newPage, "tab") && oldPage.contains("replay") == newPage.contains("replay");
        }
        return switch (x.kind()) {
            case GRAPH, DISPLAY -> Objects.equals(a.active.state().getCompound("graph").get("owner"),
                b.active.state().getCompound("graph").get("owner"));
            case BENCHMARK -> sameInt(a.active.state(), b.active.state(), "chapter");
            case PIXEL, NBS -> true;
        };
    }

    @Nullable Sample sample(long nowNs) {
        if (target == null) return null;
        long elapsed = nowNs - receivedNs;
        if (elapsed >= ArPanelViewPacket.STALE_NS) {
            clear();
            return null;
        }
        if (from == null || elapsed >= FRAME_NS) {
            from = null;
            moveOrigins = null;
            return target;
        }
        float t = (float) Math.max(0, elapsed) / FRAME_NS;
        var a = from.camera;
        var b = target.camera;
        float zoom = lerp(a.zoom(), b.zoom(), t);
        // 屏幕偏移 = (图坐标 + 平移) × 缩放。按屏幕像素匀速过渡，鼠标下的缩放锚点不会漂移。
        // Screen offset = (graph coordinate + pan) * zoom. Blend in pixels to preserve the zoom anchor.
        float graphT = t * b.zoom() / zoom;
        var camera = a.equals(b) ? b : new ArPanelCamera(b.ownerNodeId(),
            lerp(a.camX(), b.camX(), graphT), lerp(a.camY(), b.camY(), graphT), zoom);
        var active = target.active;
        var start = from.active.view();
        var end = active.view();
        var view = end;
        if (start.u() >= 0 && end.u() >= 0 && (start.u() != end.u() || start.v() != end.v()))
            view = new View(end.width(), end.height(), lerp(start.u(), end.u(), t), lerp(start.v(), end.v(), t),
                end.kind(), end.revision(), end.details());
        var state = preview(from.active.state(), active.state(), end.kind(), t, graphT);
        if (view != end || state != active.state()) active = new Active(active.epoch(), view, state, active.detailsAt());
        return active == target.active && camera == b ? target : new Sample(active, camera);
    }

    private CompoundTag preview(CompoundTag old, CompoundTag next, Kind kind, float t, float graphT) {
        if (old == next || kind == Kind.NBS || kind == Kind.PIXEL || next.contains("settings")
                || next.contains("idle")) return next;
        if (kind == Kind.BENCHMARK) {
            var result = blend(old, next, t, "zoom");
            float zoom = result.getFloat("zoom");
            return zoom > 0 ? blend(old, result, t * next.getFloat("zoom") / zoom, "x", "y") : next;
        }
        String key = kind == Kind.GRAPH ? "graph" : "display";
        var a = old.getCompound(key);
        var b = next.getCompound(key);
        var result = b;
        if (kind == Kind.DISPLAY) {
            if (Objects.equals(a.get("owner"), b.get("owner"))
                    && sameInt(a, b, "drag") && b.getInt("drag") >= 0 && sameInt(a, b, "selected")
                    && b.getInt("selected") == b.getInt("drag"))
                result = blend(a, b, t, "x", "y");
        } else {
            if (sameInt(a, b, "wire") && sameInt(a, b, "pin"))
                result = blend(a, result, graphT, "endX", "endY");
            if (sameInt(a, b, "resize")) result = blend(a, result, graphT, "width", "height");
            // 选框起点固定，起点变化表示另一轮框选。 / A new anchor starts a different box selection.
            if (a.contains("left", Tag.TAG_FLOAT) && a.contains("top", Tag.TAG_FLOAT)
                    && a.get("left").equals(b.get("left")) && a.get("top").equals(b.get("top")))
                result = blend(a, result, t, "right", "bottomY");
            if (moveOrigins != null) {
                if (result == b) result = shallow(b);
                int[] moves = b.getIntArray("moves").clone();
                for (int i = 0; i + 3 < moves.length; i += 4) {
                    for (int k = i + 1; k <= i + 2; k++) {
                        if (moves[k] != moveOrigins[k]) moves[k] = Float.floatToIntBits(lerp(
                            Float.intBitsToFloat(moveOrigins[k]), Float.intBitsToFloat(moves[k]), graphT));
                    }
                }
                result.putIntArray("moves", moves);
            }
        }
        if (result == b) return next;
        var root = shallow(next);
        root.put(key, result);
        return root;
    }

    // 每包只匹配一次，顺序和 sortB 均取最新值。只在有节点移动时分配起点数组。
    // Match once per packet. Keep the latest order and sortB, allocating origins only for moving nodes.
    private static int @Nullable [] matchMoves(CompoundTag a, CompoundTag b) {
        if (!a.contains("moves", Tag.TAG_INT_ARRAY) || !b.contains("moves", Tag.TAG_INT_ARRAY)) return null;
        int[] old = a.getIntArray("moves"), next = b.getIntArray("moves");
        var offsets = new Int2IntOpenHashMap(old.length / 4);
        for (int i = 0; i + 3 < old.length; i += 4) offsets.put(old[i], i);
        int[] origins = null;
        for (int i = 0; i + 3 < next.length; i += 4) {
            int j = offsets.getOrDefault(next[i], -1);
            if (j < 0 || old[j + 1] == next[i + 1] && old[j + 2] == next[i + 2]) continue;
            if (origins == null) origins = next.clone();
            origins[i + 1] = old[j + 1];
            origins[i + 2] = old[j + 2];
        }
        return origins;
    }

    private static boolean sameInt(CompoundTag a, CompoundTag b, String key) {
        return a.contains(key, Tag.TAG_INT) && a.get(key).equals(b.get(key));
    }

    private static float lerp(float a, float b, float t) {
        return Float.isFinite(a) && Float.isFinite(b) ? (float) (a + ((double) b - a) * t) : b;
    }

    // 仅复制有改动的路径。草稿、色板、选择集等保留原引用，绘制时只读。
    // Copy changed paths only. Drafts, palettes and selections remain shared and read-only.
    private static CompoundTag blend(CompoundTag a, CompoundTag b, float t, String... keys) {
        var result = b;
        for (String key : keys) {
            if (!a.contains(key, Tag.TAG_FLOAT) || !b.contains(key, Tag.TAG_FLOAT)) continue;
            float start = a.getFloat(key), end = b.getFloat(key);
            if (start == end) continue;
            if (result == b) result = shallow(b);
            result.putFloat(key, lerp(start, end, t));
        }
        return result;
    }

    private static CompoundTag shallow(CompoundTag source) {
        var result = new CompoundTag();
        for (String key : source.getAllKeys()) result.put(key, source.get(key));
        return result;
    }
}
