package io.github.y15173334444.create_schematic_compute.client.editor;

/** 只等待尚未发出的编辑。超时后恢复输入，由玩家决定是否放弃。
 *  Wait only for unsent edits. On timeout restore input and let the player decide whether to discard. */
final class GraphCloseWait {
    private static final long TIMEOUT_NS = 5_000_000_000L;
    private enum Phase { OPEN, WAITING, TIMED_OUT }

    private Phase phase = Phase.OPEN;
    private long startedAt;

    boolean waiting() { return phase == Phase.WAITING; }
    boolean timedOut() { return phase == Phase.TIMED_OUT; }
    void reset() { phase = Phase.OPEN; }

    /** 重复请求不重置计时，超时提示后的再次关闭才允许丢弃。
     *  Repeated requests keep the deadline. Only another close after the warning may discard edits. */
    boolean request(boolean unsent, long now) {
        if (!unsent || timedOut()) return true;
        if (!waiting()) {
            phase = Phase.WAITING;
            startedAt = now;
        }
        return false;
    }

    /** 在回执处理完成后的 tick 再关屏。超时后用户可能已继续编辑，迟到的回执只清除提示。
     *  Close on a tick after receipt handling. A late receipt only dismisses the warning once editing resumes. */
    boolean shouldFinish(boolean unsent, long now) {
        if (!unsent) {
            boolean finish = waiting();
            reset();
            return finish;
        }
        if (waiting() && now - startedAt >= TIMEOUT_NS) phase = Phase.TIMED_OUT;
        return false;
    }
}
