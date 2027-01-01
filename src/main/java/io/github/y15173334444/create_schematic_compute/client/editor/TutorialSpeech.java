package io.github.y15173334444.create_schematic_compute.client.editor;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 同一条本地化时间轴驱动字形和下喙。 / A single localized timeline drives text and the lower beak. */
final class TutorialSpeech {
    private record Glyph(int at, int end) {}
    private record Beat(int at, int codePoint) {}
    private record Key(int at, float degrees) {}

    private static final int RELEASE_MS = 90;
    private final List<Glyph> glyphs = new ArrayList<>();
    private final List<Key> keys = new ArrayList<>();
    private String line;
    private int visibleEnd;
    private long time, cut = -1;
    private float jaw, carry;

    float jawDegrees() { return jaw; }

    // 翻译后的长句可能比默认拉线更久。 / Localized speech may outlast a standard wire animation.
    long durationMs() {
        return Math.max(glyphs.isEmpty() ? 0 : glyphs.getLast().at, keys.isEmpty() ? 0 : keys.getLast().at);
    }

    int visibleEnd() { return visibleEnd; }
    boolean revealed() { return cut >= 0 || line != null && visibleEnd == line.length(); }

    // 显示最后一个字时仍可能在发音，句中标点也会短暂闭喙。
    // The final glyph can precede the last beat, and silence at punctuation is not the end.
    boolean finished() {
        return revealed() && (cut >= 0 ? time - cut >= RELEASE_MS : keys.isEmpty() || time >= keys.getLast().at);
    }

    // 练习反馈可以打断半句话，下一句从当前开度起步。 / Interrupted feedback starts from the displayed angle.
    void reset() {
        carry = jaw;
        time = visibleEnd = 0;
        cut = -1;
        line = null;
    }

    void reveal() {
        if (revealed()) return;
        cut = time;
        carry = jaw;
        if (line != null) visibleEnd = line.length();
    }

    void sample(String text, long elapsedMs) {
        if (!text.equals(line)) build(text);
        time = elapsedMs;
        if (cut >= 0) {
            visibleEnd = line.length();
            jaw = carry * (1 - smooth(time - cut, RELEASE_MS));
            return;
        }
        visibleEnd = 0;
        for (Glyph glyph : glyphs) {
            if (glyph.at > time) break;
            visibleEnd = glyph.end;
        }
        jaw = openingAt(time);
        if (carry > 0 && time < RELEASE_MS)
            jaw = carry + (jaw - carry) * smooth(time, RELEASE_MS);
    }

    private static float smooth(long elapsed, int duration) {
        float t = Math.clamp((float) elapsed / duration, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private float openingAt(long ms) {
        Key last = null;
        for (Key key : keys) {
            if (ms < key.at) {
                if (last == null) return 0;
                return last.degrees + (key.degrees - last.degrees) * smooth(ms - last.at, key.at - last.at);
            }
            last = key;
        }
        return 0;
    }

    // 只在换句或切换语言时分段。先显示标点，等停顿结束再显示下一个字。
    // Segment only on text changes. Show punctuation immediately, then hold the next glyph.
    private void build(String text) {
        line = text;
        glyphs.clear();
        keys.clear();
        var beats = new ArrayList<Beat>();
        var chars = BreakIterator.getCharacterInstance(Locale.ROOT);
        chars.setText(text);
        int now = 36, voicedEnd = 0, pause = 0;
        for (int start = chars.first(), end = chars.next(); end != BreakIterator.DONE;
             start = end, end = chars.next()) {
            int cp = text.codePointAt(start);
            int stop = pauseAfter(text, cp, start, end);
            if (stop > 0) {
                finishPhrase(beats, voicedEnd);
                glyphs.add(new Glyph(now, end));
                pause = Math.max(pause, stop);
                continue;
            }
            now += pause;
            pause = 0;
            glyphs.add(new Glyph(now, end));
            if (!Character.isLetterOrDigit(cp)) {
                now += 22;
                continue;
            }
            // 约每两个汉字或五个拉丁字母起一拍。空格、引号和撇号均不单独开喙。
            // Group about two Han characters or five Latin letters. Spaces and quotes never trigger a beat.
            if (beats.isEmpty() || now - beats.getLast().at >= 165) beats.add(new Beat(now, cp));
            boolean pin = (cp == 'A' || cp == 'B') && (end == text.length() || !Character.isLetter(text.codePointAt(end)));
            now += Character.isIdeographic(cp) || Character.isDigit(cp) || pin ? 92 : 36;
            voicedEnd = now;
        }
        finishPhrase(beats, voicedEnd);
    }

    private static int pauseAfter(String text, int cp, int start, int end) {
        if ((cp == '.' || cp == ',') && start > 0 && end < text.length()
                && Character.isDigit(text.codePointBefore(start)) && Character.isDigit(text.codePointAt(end))) return 0;
        return switch (cp) {
            case '，', ',', '、', '：', ':' -> 145;
            case '；', ';', '—' -> 210;
            case '。', '.', '！', '!', '？', '?', '\n', '\r' -> 280;
            case '…' -> 380;
            default -> 0;
        };
    }

    // 短尾音并入上一拍。词组内只略收喙，在标点和句尾完全闭合。
    // Fold a short final sound into the previous beat. Close fully only at phrase boundaries.
    private void finishPhrase(List<Beat> beats, int end) {
        if (beats.isEmpty()) return;
        if (beats.size() > 1 && end - beats.getLast().at < 85) beats.removeLast();
        keys.add(new Key(beats.getFirst().at, 0));
        for (int i = 0; i < beats.size(); i++) {
            Beat beat = beats.get(i);
            boolean last = i + 1 == beats.size();
            int until = last ? end : beats.get(i + 1).at;
            float peak = Character.isDigit(beat.codePoint) ? 21 : switch (i % 3) {
                case 0 -> 18;
                case 1 -> 13;
                default -> 16;
            };
            keys.add(new Key(beat.at + (until - beat.at) * 2 / 5, peak));
            keys.add(new Key(until, last ? 0 : 4));
        }
        beats.clear();
    }
}
