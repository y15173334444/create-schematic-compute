package io.github.y15173334444.create_schematic_compute.client.editor;

import static io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State.TRACKING;

/** 模拟手机的十五个动作和失跟，不使用摄像头。 / Replay the guided sequence and dropouts without a camera. */
public final class FollowCheckTest {
    private enum Trial { NORMAL, REVERSED, WEAK_DOWN, NO_PUPILS, ONE_BLINK, STUCK_BROWS, STALE, NO_CENTER, SHORT_RETURN }

    public static void main(String[] args) {
        var check = new FollowCheck();
        check.sample(-1,1200,null,42,6,9);
        check.sample(0,2500,null,42,6,9);
        check.sample(1,10,null,42,6,9);
        assert check.result() == null && check.finish().contains("没有测试数据");
        check.sample(0,1500,new CameraFeed.Event(TRACKING,null,0),42,6,9);
        check.cancel();
        assert check.finish().contains("没有测试数据");
        var good = run(Trial.NORMAL);
        assert good.brief().contains("五项均有响应") : good;
        assert good.details().contains("双眼眨动 2 次") && good.details().contains("42 / 42 ms");
        assert good.details().contains("6 / 6 ms") && good.details().contains("9 / 9 ms");
        assert good.details().contains("RMS 0.000°");
        assert run(Trial.REVERSED).brief().contains("头部、左右视线");
        assert run(Trial.WEAK_DOWN).brief().equals("建议复核 上下视线");
        assert run(Trial.NO_PUPILS).brief().equals("建议复核 视线");
        assert run(Trial.ONE_BLINK).brief().equals("建议复核 眨眼");
        assert run(Trial.STUCK_BROWS).brief().equals("建议复核 抬眉");
        assert run(Trial.NO_CENTER).brief().contains("正脸校准不足");
        assert run(Trial.STALE).brief().contains("样本不足");
        assert run(Trial.SHORT_RETURN).brief().contains("样本不足");
        System.out.println("PASS FollowCheckTest");
    }

    private static FollowCheck.Result run(Trial trial) {
        var check = new FollowCheck();
        int sign = trial == Trial.REVERSED ? -1 : 1;
        for (int step=0;step<15;step++) {
            for (int t=0;t<2500;t+=42) {
                if (trial == Trial.SHORT_RETURN && step == 14 && t >= 1000) break;
                int ms = step*2500 + t;
                float yaw = step >= 5 ? -3 : 4 + sign*(step == 1 ? 10 : step == 2 ? -10 : 0);
                float pitch = step == 3 ? 9 : step == 4 ? -9 : 0;
                float x = sign*(step == 6 ? .12f : step == 7 ? -.12f : 0);
                float y = step == 8 ? -.07f : step == 9 ? .07f : 0;
                if (trial == Trial.WEAK_DOWN && step == 9) y = -.01f;
                if (trial == Trial.NO_PUPILS) x = y = Float.NaN;
                boolean blink = (step == 10 || trial != Trial.ONE_BLINK && step == 11) && t >= 400 && t < 900;
                float eye = blink || trial == Trial.NO_CENTER && (step == 0 || step == 5) ? .10f : .30f;
                float brow = step == 12 || trial == Trial.STUCK_BROWS && step == 14 ? .62f : .42f;
                var f = new FaceMapper.Frame(ms,1,pitch,yaw,0,x,y,eye,eye,brow,brow,step == 13 ? .47f : .02f);
                check.sample(step,t,new CameraFeed.Event(TRACKING,f,ms),42,6,
                        trial == Trial.STALE && step == 7 ? 181 : 9);
            }
        }
        var center = check.takeNeutral();
        if (trial == Trial.NO_CENTER) assert center == null;
        else assert center != null && center.yaw() == -3 && center.hasGaze() == (trial != Trial.NO_PUPILS);
        assert check.takeNeutral() == null;
        var brief = check.finish();
        assert brief.equals(check.result().brief());
        return check.result();
    }
}
