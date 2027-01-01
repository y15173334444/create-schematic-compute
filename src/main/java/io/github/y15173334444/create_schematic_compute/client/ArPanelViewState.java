package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.View;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/**
 * 每次开板的单向状态。每次详情变化发送完整快照，移动光标、平移或心跳只引用同一版详情。
 * One direction per opening. Send complete snapshots on edits and only a revision on movement or heartbeat.
 */
final class ArPanelViewState {
    private static final byte[] REUSE = new byte[0];
    private View view;
    private CompoundTag state;
    private int revision;
    private long lastUpdate;
    // 只随详情版本更新。光标包会延长有效期，但不能把动画拨回上一帧。
    // Cursor packets refresh liveness without moving the animation's time origin.
    private long detailsAt;

    record Active(long epoch, View view, CompoundTag state, long detailsAt) {}

    // 服务端重新请求或观众归零时保留序号，防止同一轮中迟到的旧数据覆盖新草稿。
    // Keep the sequence across a resync or an empty audience to reject late drafts in the same epoch.
    void clear() {
        view = null;
        state = null;
    }

    @Nullable View publish(int width, int height, float u, float v, ArPanelPresentation next,
                           boolean moved, long now) {
        if (width < 1 || width > ArPanelViewPacket.MAX_DIMENSION
                || height < 1 || height > ArPanelViewPacket.MAX_DIMENSION) return null;
        if (!(u >= 0 && u <= 1 && v >= 0 && v <= 1)) u = v = -1;
        boolean changed = view == null || view.kind() != next.kind()
            || width != view.width() || height != view.height() || !next.reuses(state, now - detailsAt);
        if (!changed && !moved && u == view.u() && v == view.v() && now - lastUpdate < 1_000_000_000L)
            return null;
        byte[] details = REUSE;
        if (changed) {
            details = next.encode();
            if (details == null) return null;
            ++revision;
            state = next.state();
            detailsAt = now;
        }
        lastUpdate = now;
        return view = new View(width, height, u, v, next.kind(), revision, details);
    }

    boolean receive(View next, long now) {
        if (next.revision() < revision) return false;
        if (next.details().length == 0) {
            if (view == null || !view.sameContent(next)) return false;
        } else {
            CompoundTag decoded = ArPanelPresentation.decode(next.details());
            if (decoded == null || (view != null && next.revision() == revision
                    && (!view.sameContent(next) || !state.equals(decoded)))) return false;
            if (view == null || next.revision() != revision) detailsAt = now;
            state = decoded;
        }
        view = next;
        revision = view.revision();
        lastUpdate = now;
        return true;
    }

    boolean fresh(long now) {
        return view != null && now - lastUpdate < ArPanelViewPacket.STALE_NS;
    }

    @Nullable Active active(long epoch, long now) {
        return fresh(now) ? new Active(epoch, view, state, detailsAt) : null;
    }
}
