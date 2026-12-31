package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.Locale;

/** 台词和操作共用的动作。练习短动作由倾听姿势起落。
 *  Motions for speech and interaction. Practice clips start and end in the listening pose. */
enum TutorialMotion {
    LISTEN("dialogue.listen"), EXPLAIN("dialogue.explain"), CURIOUS("dialogue.curious"),
    IDLE("idle.daily"), FOLLOW("reaction.follow"), CORRECT("reaction.correct"), RETRY("reaction.retry");

    final String clip;

    TutorialMotion(String clip) {
        this.clip = clip;
    }

    boolean dialogue() {
        return this == LISTEN || this == EXPLAIN || this == CURIOUS;
    }

    String transitionTo(TutorialMotion next) {
        return "transition." + name().toLowerCase(Locale.ROOT) + "_to_" + next.name().toLowerCase(Locale.ROOT);
    }
}
