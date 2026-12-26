package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import net.minecraft.client.Minecraft;

/**
 * AR 图面板的客户端会话态（批 2）：开屏包先于实体追踪包到达时的挂起重试。
 * Client session state for AR panels (batch 2): the deferred retry when the open-screen
 * packet beats the entity's tracking packet.
 *
 * <p>召唤回包（{@code ArPanelOpenPacket}）在服务端当 tick 就发出，而面板实体的追踪包要到
 * 后续的实体广播才到——客户端收到开屏包时实体可能还不在世界里。这里把开屏挂起，每 tick 重试，
 * 超时放弃。</p>
 * <p>The summon reply ({@code ArPanelOpenPacket}) goes out in the same server tick, while the
 * panel entity's tracking packet only arrives with a later entity broadcast — the client may
 * not have the entity yet when the open packet lands. The open is deferred here, retried each
 * tick, and dropped after a timeout.</p>
 */
public final class ArPanelClientState {

    /** 开屏重试窗口（≈60 tick）/ the open retry window (≈60 ticks). */
    static final long OPEN_RETRY_MS = 3000;

    private static int pendingOpenId = -1;
    private static long pendingOpenDeadline;

    private ArPanelClientState() {}

    /** 请求打开面板交互屏：实体已到即开，否则挂起重试。 / Request the panel's interaction screen:
     *  open at once when the entity is there, else defer and retry. */
    public static void requestOpen(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || tryOpen(mc, entityId)) return;
        pendingOpenId = entityId;
        pendingOpenDeadline = System.currentTimeMillis() + OPEN_RETRY_MS;
    }

    /** 每 tick（ClientTickEvent.Post）：重试挂起的开屏。 / Per tick (ClientTickEvent.Post):
     *  retry a deferred open. */
    public static void clientTick() {
        if (pendingOpenId < 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || System.currentTimeMillis() > pendingOpenDeadline) {
            pendingOpenId = -1;
            return;
        }
        if (tryOpen(mc, pendingOpenId)) pendingOpenId = -1;
    }

    /** 是否有挂起的开屏（测试观测面）。 / Whether an open is pending (test observation). */
    static boolean hasPendingOpen() { return pendingOpenId >= 0; }

    /** 离开世界：丢弃挂起的开屏。 / Leaving the world: drop any pending open. */
    public static void reset() { pendingOpenId = -1; }

    private static boolean tryOpen(Minecraft mc, int entityId) {
        if (mc.level.getEntity(entityId) instanceof ArPanelEntity panel) {
            mc.setScreen(new ArGraphScreen(panel));
            return true;
        }
        return false;
    }
}
