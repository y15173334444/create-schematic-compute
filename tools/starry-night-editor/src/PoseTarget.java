package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.EnumMap;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

/** 姿势文档与选中的动作关键帧共用手调逻辑。 / Edit a standalone pose or the selected key through the same controls. */
abstract class PoseTarget {
    abstract PoseSession.Frame current();
    abstract void begin();
    abstract void finish();
    abstract void pose(Pose pose);

    void edit(Channel channel, Float value, Channel linked) {
        var values = new EnumMap<Channel, Float>(Channel.class);
        values.putAll(current().pose().channels());
        if (value == null) {
            values.remove(channel);
            if (linked != null) values.remove(linked);
        } else {
            values.put(channel, value);
            if (linked != null) values.put(linked, value);
        }
        var builder = Pose.builder().folding(current().pose().folding());
        values.forEach(builder::set);
        pose(builder.build());
    }

    void folding(boolean fold) {
        var builder = Pose.builder().folding(fold);
        current().pose().channels().forEach(builder::set);
        pose(builder.build());
    }
}
