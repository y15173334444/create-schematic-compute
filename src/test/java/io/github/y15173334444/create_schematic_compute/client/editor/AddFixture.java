package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;

/** 加法示例的预期端点。 / Expected endpoints in the Add example. */
final class AddFixture {
    static final NodeTutorial ADD = AddTutorial.COURSE;
    static final Port A = new Port("add", "float:0");
    static final Port B = new Port("add", "float:1");
    static final Port FIVE = new Port("five", "float:0");
    static final Port THREE = new Port("three", "float:0");
    static final Port NONE = null;

    private AddFixture() {}
}
