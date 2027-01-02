package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.graph.NodeType.SPEAKER_PLAY;

/** 静音示例用预设读数表示送到同一只音响的音符数。声道已在上游拆好。
 *  Scripted counts show how many notes reach one speaker. The silent example splits channels upstream. */
final class SpeakerPlayTutorial {
    private static final String LINE = TutorialUi.PREFIX + "line.speaker_play.";
    private static final String LABEL = TutorialUi.PREFIX + "speaker_play.";
    static final NodeTutorial COURSE = course();

    private SpeakerPlayTutorial() {}

    private static Line line(String key) {
        return new Line(LINE + key, LABEL + key);
    }

    private static NodeTutorial course() {
        var target = new Node(SPEAKER_PLAY.id, SPEAKER_PLAY.id, 1);
        var input = new Port(target.key(), "audio:0");
        var sound = new Wire(TutorialGraphs.SOUND, input);
        var left = new Wire(new Port(TutorialGraphs.AUDIO_BUS.key(), "audio:left"), input);
        return new NodeTutorial(target.key(), List.of(TutorialGraphs.AUDIO_BUS, target), List.of(),
            List.of(line("intro"), line("settings"), line("mute"), line("bands"), line("predict")),
            List.of(new Demo(sound, line("wire"))), line("result"),
            new Practice(line("invite"), line("task"), LINE + "invalid", LINE + "occupied"),
            List.of(new Scene(List.of(sound), LABEL + "both", Feedback.CORRECT, LINE + "correct"),
                new Scene(List.of(left), LABEL + "left", Feedback.RETRY, LINE + "left")));
    }
}
