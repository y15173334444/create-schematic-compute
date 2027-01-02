package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.graph.FormulaParser;
import io.github.y15173334444.create_schematic_compute.graph.FormulaParser.Token;
import io.github.y15173334444.create_schematic_compute.graph.FormulaParser.TokType;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/**
 * A multi-line text edit widget extending Minecraft's EditBox.
 * Supports word wrap (visual line wrapping at widget width) and horizontal scroll.
 */
public class MultiLineEditBox extends EditBox {
    /** Visual line height, derived from font metrics instead of hardcoded. */
    private int lineHeight() { return font.lineHeight + 3; }
    private final Font font;

    // Word-wrap visual line mapping; rebuilt only when content or width changes
    private static class VLine { int logLine; int charStart; int charEnd; }
    private final java.util.ArrayList<VLine> visualLines = new java.util.ArrayList<>();
    private String lastBuiltText = null;
    private int lastBuiltWidth = -1;
    private int backgroundColor = 0xFF000000;
    private int textColor = 0xFFE0E0E0;
    private boolean drawMleBorder = true;

    private int cursorColor = 0xFFFFFFFF;

    // ── Syntax highlighting / 语法高亮 ──
    private java.util.function.Function<String, java.util.List<Token>> highlighter;
    private int[] tokenPalette;          // indexed by TokType.ordinal() / 按 TokType.ordinal() 索引
    private boolean hasError = false;    // red border flag / 红色边框标记
    private String lastHighlightedText = null;        // cache key / 缓存键
    private java.util.List<Token> cachedTokens = null; // cached tokenization result / 缓存的词法分析结果

    // ── Autocomplete / 自动补全 ──
    private final FormulaSuggestPopup suggestPopup = new FormulaSuggestPopup();
    private java.util.function.BiFunction<String, GraphNode, java.util.List<FormulaSuggestPopup.Candidate>> completionProvider;
    private GraphNode formulaNode;

    /** Default syntax-highlight palette.  Callers may override via {@link #setTokenPalette}.
     *  默认语法高亮调色板。调用者可通过 {@link #setTokenPalette} 覆盖。 */
    public static final int[] DEFAULT_PALETTE = createDefaultPalette();

    private static int[] createDefaultPalette() {
        int[] p = new int[TokType.values().length];
        p[TokType.FUNCTION.ordinal()]   = 0xFFE6C84D; // yellow / 黄色 — 函数
        p[TokType.CONSTANT.ordinal()]   = 0xFFFF8FC7; // pink / 粉色 — 常量 (PI)/(E)
        p[TokType.IDENT.ordinal()]      = 0xFF7FD8D8; // light cyan / 浅青色 — 标识符/变量
        p[TokType.NUMBER.ordinal()]     = 0xFFFF9D5C; // orange / 橙色 — 数字
        p[TokType.OPERATOR.ordinal()]   = 0xFFD0D0D0; // grey-white / 灰白色 — 运算符
        p[TokType.LPAREN.ordinal()]     = 0xFFD0D0D0; // grey-white / 灰白色 — 左括号
        p[TokType.RPAREN.ordinal()]     = 0xFFD0D0D0; // grey-white / 灰白色 — 右括号
        p[TokType.COMMENT.ordinal()]    = 0xFF6FA86F; // dark green / 深绿色 — 注释
        p[TokType.AT_OUTPUT.ordinal()]  = 0xFFC78BDA; // purple / 紫色 — @output
        p[TokType.ASSIGN.ordinal()]     = 0xFFC78BDA; // purple / 紫色 — 赋值
        p[TokType.UNKNOWN.ordinal()]    = 0xFFFF6B6B; // red / 红色 — 未知/非法字符
        p[TokType.LBRACE.ordinal()]     = 0xFFD0D0D0; // grey-white / 灰白色 — 左大括号
        p[TokType.RBRACE.ordinal()]     = 0xFFD0D0D0; // grey-white / 灰白色 — 右大括号
        p[TokType.KEYWORD.ordinal()]    = 0xFF6FC3FF; // light blue / 浅蓝色 — 控制流关键字
        p[TokType.SWIZZLE.ordinal()]    = 0xFF7FD8D8; // light cyan / 浅青色 — 分量访问(与变量同色)
        p[TokType.SEMICOLON.ordinal()]  = 0xFFD0D0D0; // grey-white / 灰白色 — 语句分隔符
        return p;
    }

    // ── Palette / highlighter / completion setters / 调色板·高亮·补全设置器 ──

    public void setBackgroundColor(int color) { this.backgroundColor = color; }
    public void setTextColor(int color) { this.textColor = color; }
    public void setCursorColor(int color) { this.cursorColor = color; }
    public void setDrawBorder(boolean draw) { this.drawMleBorder = draw; }

    /** Dismiss popup when losing focus / 失去焦点时关闭候选框 */
    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused) suggestPopup.close();
    }

    /** Set the tokenizer for syntax highlighting / 设置语法高亮的词法分析器 */
    public void setHighlighter(java.util.function.Function<String, java.util.List<Token>> h) { this.highlighter = h; }
    /** Set the colour palette indexed by {@link TokType#ordinal()} / 设置按 {@link TokType#ordinal()} 索引的调色板 */
    public void setTokenPalette(int[] palette) { this.tokenPalette = palette; }
    /** Mark the editor as having validation errors (red border) / 标记编辑器存在校验错误（红色边框） */
    public void setHasError(boolean err) { this.hasError = err; }
    /** Set the completion provider and the node whose pins provide variable suggestions.
     *  设置补全提供器和用于变量建议的节点。 */
    public void setCompletionProvider(
            java.util.function.BiFunction<String, GraphNode, java.util.List<FormulaSuggestPopup.Candidate>> provider,
            GraphNode node) {
        this.completionProvider = provider;
        this.formulaNode = node;
    }
    /** Expose the popup so that {@code NodeRenderer} can render it at C=5.5.
     *  暴露弹出框供 {@code NodeRenderer} 在 C=5.5 渲染。 */
    public FormulaSuggestPopup getSuggestPopup() { return suggestPopup; }

    /** Compute the caret's (x, y) position relative to this widget's origin.
     *  The returned y is the bottom of the text line + 1px padding — suitable
     *  for anchoring a suggestion popup just below the caret line.
     *  计算光标相对于此组件原点的 (x, y) 位置。
     *  返回的 y 是文本行底部 + 1px 间距 —— 适合作为候选框锚点。 */
    public int[] getCaretLocalXY() {
        buildVisualLines();
        String text = getValue();
        int cursor = getCursorPosition();
        int cl = getLineOf(cursor);
        int cc = cursor - getLineStart(cl);
        int vi = findVisualLine(cl, cc);
        if (vi < 0 || vi >= visualLines.size()) return new int[]{2, 3};
        VLine vl = visualLines.get(vi);
        int ls = getLineStart(vl.logLine);
        String chunk = text.substring(ls + vl.charStart, ls + Math.min(vl.charEnd, text.length() - ls));
        int visCol = Math.min(cc - vl.charStart, chunk.length());
        int x = Math.round(2 + TextRuler.prefixWidth(font, chunk, Math.max(0, visCol)));
        // y = top-padding + visual-line-offset + font-height + 1px gap
        int y = 3 + vi * lineHeight() + font.lineHeight + 1;
        return new int[]{x, y};
    }

    /** 脚本最大长度(刀5 火控脚本 ~5KB;16KB 对 NBT/网络包仍轻量)/ max script length
     *  (knife-5 fire-control scripts run ~5KB; 16KB stays light for NBT/network packets). */
    public static final int MAX_LENGTH = 16384;

    public MultiLineEditBox(Font font, int x, int y, int width, int height) {
        super(font, x, y, width, height, Component.empty());
        this.font = font;
        setMaxLength(MAX_LENGTH);
    }

    // ==================== Line utilities ====================

    public int getLineCount() {
        String text = getValue();
        if (text.isEmpty()) return 1;
        int count = 1;
        for (int i = 0; i < text.length(); i++)
            if (text.charAt(i) == '\n') count++;
        return count;
    }

    public int getLineStart(int line) {
        if (line <= 0) return 0;
        String text = getValue();
        int lc = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') { lc++; if (lc == line) return i + 1; }
        }
        return text.length();
    }

    public int getLineEnd(int line) {
        String text = getValue();
        int start = getLineStart(line);
        int end = start;
        while (end < text.length() && text.charAt(end) != '\n') end++;
        return end;
    }

    public int getCursorLine() { return getLineOf(getCursorPosition()); }
    public int getCursorColumn() { return getCursorPosition() - getLineStart(getCursorLine()); }

    private int getLineOf(int pos) {
        String text = getValue();
        int line = 0;
        for (int i = 0; i < pos && i < text.length(); i++)
            if (text.charAt(i) == '\n') line++;
        return line;
    }

    /** Build the visual line map, skipping if content and width unchanged */
    private void buildVisualLines() {
        String text = getValue();
        int w = getWidth();
        if (text.equals(lastBuiltText) && w == lastBuiltWidth && !visualLines.isEmpty()) return;
        lastBuiltText = text;
        lastBuiltWidth = w;
        visualLines.clear();
        int availW = w - 4;
        if (availW <= 0) { availW = 100; }
        for (int li = 0; li < getLineCount(); li++) {
            int ls = getLineStart(li), le = getLineEnd(li);
            String lineText = text.substring(ls, le);
            if (lineText.isEmpty()) {
                VLine vl = new VLine(); vl.logLine = li; vl.charStart = 0; vl.charEnd = 0;
                visualLines.add(vl);
                continue;
            }
            // Word wrap: split line into chunks that fit available width
            int pos = 0;
            while (pos < lineText.length()) {
                // Use font.plainSubstrByWidth for O(log n) binary search instead of O(n²) substring loop
                String remaining = lineText.substring(pos);
                String fitted = font.plainSubstrByWidth(remaining, availW, false);
                int fit = fitted.length();
                if (fit == 0 && pos < lineText.length()) fit = 1; // force at least 1 char
                VLine vl = new VLine();
                vl.logLine = li;
                vl.charStart = pos;
                vl.charEnd = pos + fit;
                visualLines.add(vl);
                pos += fit;
            }
        }
    }

    /** Find which visual line corresponds to (logLine, col) */
    private int findVisualLine(int logLine, int col) {
        for (int vi = 0; vi < visualLines.size(); vi++) {
            VLine vl = visualLines.get(vi);
            if (vl.logLine == logLine && col >= vl.charStart && (col < vl.charEnd || (col == vl.charEnd && vl.charEnd == getLineEnd(logLine) - getLineStart(logLine))))
                return vi;
        }
        return Math.max(0, visualLines.size() - 1);
    }

    /** Get total visual line count */
    public int getVisualLineCount() {
        if (visualLines.isEmpty()) buildVisualLines();
        return visualLines.size();
    }

    // ==================== Rendering ====================

    @Override
    public void renderWidget(GuiGraphics g, int mx, int my, float pt) {
        if (!isVisible()) return;
        g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), backgroundColor);
        if (drawMleBorder) {
            int borderColor = isFocused()
                ? (hasError ? EditorTheme.get().error() : 0xFFFFFFFF)
                : (hasError ? 0xFFAA3333 : 0xFFA0A0A0);
            g.fill(getX() - 1, getY() - 1, getX() + getWidth() + 1, getY(), borderColor);
            g.fill(getX() - 1, getY() + getHeight(), getX() + getWidth() + 1, getY() + getHeight() + 1, borderColor);
            g.fill(getX() - 1, getY(), getX(), getY() + getHeight(), borderColor);
            g.fill(getX() + getWidth(), getY(), getX() + getWidth() + 1, getY() + getHeight(), borderColor);
        }

        buildVisualLines();
        String text = getValue();
        int cursorLine = getCursorLine();
        int cursorCol = getCursorColumn();
        int cursorVisLine = findVisualLine(cursorLine, cursorCol);

        // Token list for syntax highlighting (null if no highlighter set).
        // Cache tokenization — only re-tokenize when text changes.
        if (highlighter != null && !text.equals(lastHighlightedText)) {
            cachedTokens = highlighter.apply(text);
            lastHighlightedText = text;
        }
        java.util.List<Token> tokens = cachedTokens;
        int[] palette = tokenPalette != null ? tokenPalette : DEFAULT_PALETTE;
        int tokIdx = 0; // cursor into the token list for efficient scanning

        for (int vi = 0; vi < visualLines.size(); vi++) {
            int y = getY() + 3 + vi * lineHeight();
            if (y + lineHeight() > getY() + getHeight()) break;

            VLine vl = visualLines.get(vi);
            int ls = getLineStart(vl.logLine);
            String chunk = text.substring(ls + vl.charStart, ls + vl.charEnd);
            int chunkStartGlobal = ls + vl.charStart;
            int chunkEndGlobal = ls + vl.charEnd;
            // 单一坐标模型：偏移 k 的 x = x0 + prefixWidth(chunk, k)（浮点、与绘制同缝）——
            // 各 token 段按**绝对**落点绘制，绝不逐段累加 ceil 宽度（字体模组的浮点字距下
            // 那会系统性拉宽整行、光标与字符错位）。/ The single coordinate model: the x at
            // offset k is x0 + prefixWidth(chunk, k) (float, the same seam as drawing) —
            // token runs are placed at **absolute** positions, never by accumulating ceiled
            // widths (which systematically stretches the line under fractional-advance font
            // mods and misaligns the caret).
            float x0 = getX() + 2;

            // Selection bookkeeping
            int selA = Math.min(getCursorPosition(), selAnchor());
            int selB = Math.max(getCursorPosition(), selAnchor());
            boolean hasSel = selA != selB;
            int selStartInChunk = hasSel ? Math.max(0, selA - chunkStartGlobal) : 0;
            int selEndInChunk = hasSel ? Math.min(chunk.length(), selB - chunkStartGlobal) : 0;

            if (tokens == null || tokens.isEmpty()) {
                // ── No highlighter: fallback to uniform-colour rendering ──
                if (hasSel && selStartInChunk < selEndInChunk) {
                    float selX1 = x0 + TextRuler.prefixWidth(font, chunk, selStartInChunk);
                    float selX2 = x0 + TextRuler.prefixWidth(font, chunk, selEndInChunk);
                    g.fill(Math.round(selX1), y - 1, Math.round(selX2), y + font.lineHeight, 0xFF2B5A8C);
                    g.drawString(font, chunk.substring(0, selStartInChunk), x0, y, textColor, false);
                    g.drawString(font, chunk.substring(selStartInChunk, selEndInChunk), selX1, y, 0xFFFFFFFF, false);
                    g.drawString(font, chunk.substring(selEndInChunk), selX2, y, textColor, false);
                } else {
                    g.drawString(font, chunk, x0, y, textColor, false);
                }
            } else {
                // ── Syntax-highlighted rendering: segment chunk by intersecting tokens ──
                // Draw selection background first (spanning the entire selected range in this chunk)
                if (hasSel && selStartInChunk < selEndInChunk) {
                    float selX1 = x0 + TextRuler.prefixWidth(font, chunk, selStartInChunk);
                    float selX2 = x0 + TextRuler.prefixWidth(font, chunk, selEndInChunk);
                    g.fill(Math.round(selX1), y - 1, Math.round(selX2), y + font.lineHeight, 0xFF2B5A8C);
                }
                // Advance tokIdx past tokens that end before this chunk
                while (tokIdx < tokens.size() && tokens.get(tokIdx).end() <= chunkStartGlobal) tokIdx++;

                int posInChunk = 0; // how many chars of the chunk we've rendered so far
                int curTok = tokIdx;
                while (curTok < tokens.size() && posInChunk < chunk.length()) {
                    Token tk = tokens.get(curTok);
                    if (tk.start() >= chunkEndGlobal) break;
                    // Intersection of token range with chunk range
                    int segStartGlobal = Math.max(tk.start(), chunkStartGlobal);
                    int segEndGlobal   = Math.min(tk.end(),   chunkEndGlobal);
                    if (segStartGlobal >= segEndGlobal) { curTok++; continue; }

                    // Map global offsets → chunk-relative indices
                    int segStart = segStartGlobal - chunkStartGlobal;
                    int segEnd   = segEndGlobal   - chunkStartGlobal;

                    // If there is a gap before this segment, render it in default colour
                    if (segStart > posInChunk) {
                        String gap = chunk.substring(posInChunk, segStart);
                        drawChunkSegment(g, font, gap, x0 + TextRuler.prefixWidth(font, chunk, posInChunk),
                            y, textColor, null, 0, selStartInChunk, selEndInChunk, posInChunk);
                        posInChunk = segStart;
                    }

                    String segText = chunk.substring(segStart, segEnd);
                    int segColor = (tk.type().ordinal() < palette.length) ? palette[tk.type().ordinal()] : textColor;
                    drawChunkSegment(g, font, segText, x0 + TextRuler.prefixWidth(font, chunk, segStart),
                        y, segColor, tk.type() == TokType.UNKNOWN ? EditorTheme.get().error() : null, lineHeight(),
                        selStartInChunk, selEndInChunk, segStart);
                    posInChunk = segEnd;
                    curTok++;
                }
                // Trailing text after the last token
                if (posInChunk < chunk.length()) {
                    String tail = chunk.substring(posInChunk);
                    drawChunkSegment(g, font, tail, x0 + TextRuler.prefixWidth(font, chunk, posInChunk),
                        y, textColor, null, 0, selStartInChunk, selEndInChunk, posInChunk);
                }
            }

            // Blinking cursor
            if (isFocused() && vi == cursorVisLine
                && System.currentTimeMillis() / 500 % 2 == 0) {
                int visCol = cursorCol - vl.charStart;
                if (visCol >= 0 && visCol <= chunk.length()) {
                    float curX = x0 + TextRuler.prefixWidth(font, chunk, Math.min(visCol, chunk.length()));
                    int cx = Math.round(curX);
                    g.fill(cx, y - 1, cx + 1, y + font.lineHeight, cursorColor);
                }
            }
        }

        // ── Update popup anchor from cursor position (no visualLines dependency) ──
        // 用光标位置更新候选框锚点（不依赖 visualLines）
        {
            int ls = getLineStart(cursorLine);
            String lineText = text.substring(ls, Math.min(ls + cursorCol, text.length()));
            suggestPopup.anchorX = Math.round(2 + TextRuler.width(font, lineText));
            suggestPopup.anchorY = 3 + cursorLine * lineHeight() + font.lineHeight;
        }
    }

    /** Draw a segment of a visual-line chunk, respecting selection highlight.
     *  If {@code errorColor} is non-null and non-zero, draw a 1px underline in that colour.
     *  {@code chunkOffset} is the position of this segment within the chunk.
     *  绘制视觉行的一个片段，正确处理选区高亮。errorColor 非 null 且非零时画 1px 下划线。
     *  片段内再切分（选区）时仍按浮点绝对测量定位——与光标同一坐标模型。
     *  Sub-splits within the segment (selection) stay on the float absolute measure —
     *  the same coordinate model as the caret. */
    private static void drawChunkSegment(GuiGraphics g, Font font, String text,
            float drawX, int y, int color, Integer errorColor, int lineH,
            int selStart, int selEnd, int chunkOffset) {
        int len = text.length();
        int segEnd = chunkOffset + len;
        // No overlap with selection → draw uniformly
        if (selStart >= selEnd || segEnd <= selStart || chunkOffset >= selEnd) {
            g.drawString(font, text, drawX, y, color, false);
        } else {
            // Split segment around selection
            int preLen = Math.max(0, selStart - chunkOffset);
            int selLen = Math.min(len - preLen, selEnd - Math.max(chunkOffset, selStart));
            // Pre-selection
            if (preLen > 0) g.drawString(font, text.substring(0, preLen), drawX, y, color, false);
            // Selection
            if (selLen > 0) {
                float selX = drawX + TextRuler.width(font, text.substring(0, preLen));
                g.drawString(font, text.substring(preLen, preLen + selLen), selX, y, 0xFFFFFFFF, false);
                // Post-selection
                int postStart = preLen + selLen;
                if (postStart < len) {
                    float postX = drawX + TextRuler.width(font, text.substring(0, postStart));
                    g.drawString(font, text.substring(postStart), postX, y, color, false);
                }
            }
        }
        // Error underline
        if (errorColor != null && errorColor != 0) {
            float uw = TextRuler.width(font, text);
            g.fill(Math.round(drawX), y + font.lineHeight, Math.round(drawX + uw), y + font.lineHeight + 1, errorColor);
        }
    }

    // ==================== Keyboard ====================

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isFocused()) return false;

        // ── Autocomplete popup visible: route keys ──
        if (suggestPopup.isVisible()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                suggestPopup.close();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_TAB) {
                String insert = suggestPopup.acceptSelected();
                if (insert != null) replaceCurrentWord(insert);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_UP)   { suggestPopup.moveUp();   return true; }
            if (keyCode == GLFW.GLFW_KEY_DOWN) { suggestPopup.moveDown(); return true; }
            // Any other key: close popup, fall through to normal handling
            suggestPopup.close();
        }

        String text = getValue();
        int cursor = getCursorPosition();
        int cursorLine = getCursorLine();

        // Ctrl+A / Ctrl+C / Ctrl+X / Ctrl+V — handled before per-key logic
        if (keyCode == GLFW.GLFW_KEY_A && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            // Select all
            setCursorPosition(getValue().length());
            setHighlightPos(0);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_C && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            // Copy: delegate to parent
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == GLFW.GLFW_KEY_V && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            // Paste: my insertText already handles \r\n → \n
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == GLFW.GLFW_KEY_X && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            // Cut: delegate to parent
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        return switch (keyCode) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                // 走 insertText 同一条路：选区替换语义 + 单次响应器天然一致
                // (ride the same insertText path: selection-replace semantics + single responder fire for free)
                insertText("\n");
                yield true;
            }
            case GLFW.GLFW_KEY_UP -> {
                int col = getCursorColumn();
                int curVL = findVisualLine(cursorLine, col);
                int newPos;
                if (curVL > 0) {
                    VLine prevVL = visualLines.get(curVL - 1);
                    int prevStart = getLineStart(prevVL.logLine);
                    int newCol = Math.min(col, prevVL.charEnd - 1);
                    newPos = prevStart + newCol;
                } else { newPos = 0; }
                setCursorPosition(newPos);
                // Arrow keys (without Shift) collapse selection / 方向键（无 Shift）折叠选区
                if ((modifiers & GLFW.GLFW_MOD_SHIFT) == 0) {
                    setHighlightPos(newPos);
                }
                yield true;
            }
            case GLFW.GLFW_KEY_DOWN -> {
                int col = getCursorColumn();
                int curVL = findVisualLine(cursorLine, col);
                int newPos;
                if (curVL < visualLines.size() - 1) {
                    VLine nextVL = visualLines.get(curVL + 1);
                    int nextStart = getLineStart(nextVL.logLine);
                    int newCol = Math.min(col, nextVL.charEnd - 1);
                    newPos = nextStart + newCol;
                } else { newPos = text.length(); }
                setCursorPosition(newPos);
                if ((modifiers & GLFW.GLFW_MOD_SHIFT) == 0) {
                    setHighlightPos(newPos);
                }
                yield true;
            }
            case GLFW.GLFW_KEY_HOME -> {
                int curVL = findVisualLine(cursorLine, getCursorColumn());
                int newPos = getLineStart(visualLines.get(curVL).logLine) + visualLines.get(curVL).charStart;
                setCursorPosition(newPos);
                if ((modifiers & GLFW.GLFW_MOD_SHIFT) == 0) {
                    setHighlightPos(newPos);
                }
                yield true;
            }
            case GLFW.GLFW_KEY_END -> {
                int curVL = findVisualLine(cursorLine, getCursorColumn());
                int newPos = getLineStart(visualLines.get(curVL).logLine) + visualLines.get(curVL).charEnd;
                setCursorPosition(newPos);
                if ((modifiers & GLFW.GLFW_MOD_SHIFT) == 0) {
                    setHighlightPos(newPos);
                }
                yield true;
            }
            case GLFW.GLFW_KEY_LEFT -> {
                int newPos = cursor > 0 ? cursor - 1 : 0;
                setCursorPosition(newPos);
                if ((modifiers & GLFW.GLFW_MOD_SHIFT) == 0) {
                    setHighlightPos(newPos);
                }
                yield true;
            }
            case GLFW.GLFW_KEY_RIGHT -> {
                int newPos = cursor < text.length() ? cursor + 1 : cursor;
                setCursorPosition(newPos);
                if ((modifiers & GLFW.GLFW_MOD_SHIFT) == 0) {
                    setHighlightPos(newPos);
                }
                yield true;
            }
            case GLFW.GLFW_KEY_BACKSPACE -> { deleteText(-1); yield true; }
            case GLFW.GLFW_KEY_DELETE -> { deleteText(1); yield true; }
            default -> super.keyPressed(keyCode, scanCode, modifiers);
        };
    }

    // ==================== Autocomplete helpers ====================

    /** Override charTyped to trigger completion on identifier-char input.
     *  重写 charTyped 以在输入标识符字符时触发补全。 */
    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        // Force-insert '@' — MC may reject it in isAllowedChatCharacter / 强制插入 @ — MC 可能拒绝它
        if (codePoint == '@') {
            insertText("@");
            if (completionProvider != null) triggerCompletion();
            return true;
        }
        boolean result = super.charTyped(codePoint, modifiers);
        if (completionProvider != null) triggerCompletion();
        return result;
    }

    /** Compute the current word prefix at cursor and show the suggestion popup.
     *  计算光标处的当前单词前缀并显示建议候选框。 */
    private void triggerCompletion() {
        String text = getValue();
        int cursor = getCursorPosition();
        if (cursor <= 0 || cursor > text.length()) { suggestPopup.close(); return; }

        // ── @ completion: show @output when user types '@' ──
        char atCursor = text.charAt(cursor - 1);
        if (atCursor == '@') {
            var cand = java.util.List.of(
                new FormulaSuggestPopup.Candidate("@output",
                    I18n.get("gui.create_schematic_compute.formula.suggest.output"), "@output "));
            int cl = getCursorLine();
            int ls = getLineStart(cl);
            int x = Math.round(2 + TextRuler.width(font, getValue().substring(ls, getCursorPosition())));
            int y = 3 + cl * lineHeight() + font.lineHeight;
            suggestPopup.open(x, y, cand);
            return;
        }

        // Walk backwards from cursor-1 to find the start of the current identifier
        int start = cursor - 1;
        while (start >= 0) {
            char c = text.charAt(start);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9') || c == '_') start--;
            else break;
        }
        start++; // first char of the identifier
        String prefix = text.substring(start, cursor);
        if (prefix.isEmpty()) { suggestPopup.close(); return; }

        // Build candidates
        var allCandidates = completionProvider.apply(text, formulaNode);
        if (allCandidates == null || allCandidates.isEmpty()) { suggestPopup.close(); return; }
        var filtered = FormulaSuggestPopup.filter(allCandidates, prefix, 8);
        // Remove exact prefix matches: don't suggest the word the user already typed
        filtered.removeIf(c -> c.name().equalsIgnoreCase(prefix));
        if (filtered.isEmpty()) { suggestPopup.close(); return; }

        // Anchor at caret position — computed directly, no visualLines dependency.
        int cl = getCursorLine();
        int ls = getLineStart(cl);
        int x = Math.round(2 + TextRuler.width(font, text.substring(ls, cursor)));
        int y = 3 + cl * lineHeight() + font.lineHeight;
        suggestPopup.open(x, y, filtered);
    }

    /** Public entry point for popup click-to-accept (called from GraphEditor). */
    public void replaceCurrentWordForPopup(String replacement) { replaceCurrentWord(replacement); }

    /** Replace the word at the cursor with the given text. Used to accept a completion.
     *  Note: the responder rides {@code setValue()}'s onValueChange (the single fire
     *  point) — no explicit second fire, which once double-sent every edit. */
    private void replaceCurrentWord(String replacement) {
        String text = getValue();
        int cursor = getCursorPosition();
        if (replacement == null || replacement.isEmpty()) return;
        // Find word boundaries at cursor
        int end = cursor;
        while (end < text.length()) {
            char c = text.charAt(end);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9') || c == '_' || c == '@') end++;
            else break;
        }
        int start = cursor > 0 ? cursor - 1 : 0;
        while (start >= 0) {
            char c = text.charAt(start);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9') || c == '_' || c == '@') start--;
            else break;
        }
        start++; // first char of current word
        String before = text.substring(0, start);
        String after = text.substring(end);
        setValue(before + replacement + after);
        setCursorPosition(start + replacement.length());
        setHighlightPos(start + replacement.length());
        // setValue already calls onValueChange → responder; no explicit fireResponder needed
    }

    // ==================== Responder ====================

    private int hlPos = 0; // selection anchor (mirrors parent's private highlightPos)

    /** Get the selection anchor position (parent EditBox.getHighlightPos is private in MC 1.21) */
    private int selAnchor() { return hlPos; }

    /** 选区锚点的**单一写入口** = setHighlightPos（同时写父类 highlightPos 与 hlPos）。
     *  父类的 getHighlighted()（Ctrl+C/X）读它自己的 highlightPos——两处锚点曾分叉
     *  （insertText 只写 hlPos），Ctrl+C 会拷到「光标→文末」的幽灵区间。
     *  The **single write path** for the selection anchor is setHighlightPos (it writes both
     *  the parent's highlightPos and hlPos). The parent's getHighlighted() (Ctrl+C/X) reads
     *  its own highlightPos — the two anchors once diverged (insertText wrote hlPos only),
     *  so Ctrl+C copied a phantom caret→end range. */
    @Override
    public void setHighlightPos(int pos) {
        super.setHighlightPos(pos);
        this.hlPos = Mth.clamp(pos, 0, getValue().length());
    }

    /** 重建保留用：读选区锚点，与光标**成对**恢复（见 NodeEditStateFactory 焦点保留）。
     *  For rebuild preservation: read the selection anchor — restored **as a pair** with the
     *  caret (see NodeEditStateFactory's focus preservation). */
    public int getSelectionAnchor() { return hlPos; }

    @Override
    public void setCursorPosition(int pos) {
        super.setCursorPosition(pos);
        // NOTE: Do NOT sync hlPos here — that would break mouse-drag
        // selection by overwriting the anchor set in mouseClicked.
        // Callers that need the anchor synced (insertText, deleteText,
        // replaceCurrentWord) do so explicitly via setHighlightPos().
        // 注意：不要在这里同步 hlPos——那会覆盖 mouseClicked 设置的锚点，
        // 导致鼠标拖拽选区失效。需要同步锚点的调用者（insertText、deleteText、
        // replaceCurrentWord）显式通过 setHighlightPos() 处理。
    }

    @Override
    public void insertText(String textToInsert) {
        // 输入即转:中文/全角符号实时转半角 ASCII(（）→()、×→* 等),显示与解析均为英文符号
        // Convert on input: CJK/full-width symbols become half-width ASCII live — display and parser both see English symbols
        String clean = io.github.y15173334444.create_schematic_compute.graph.FormulaParser.sanitizeFullwidth(
            textToInsert.replace("\r\n", "\n").replace("\r", ""));
        // 原版契约：键入**替换选区**——先删选区再插入。旧实现只在光标处插入、不碰选区，
        // 选中一段文字打字变成「原文留着、新字插在选区尾」。
        // Vanilla contract: typing **replaces the selection** — delete it, then insert. The
        // old form inserted at the caret without touching the selection, so typing over
        // selected text left the original in place and appended at the selection's end.
        int selStart = Math.min(getCursorPosition(), selAnchor());
        int selEnd = Math.max(getCursorPosition(), selAnchor());
        String text = getValue();
        String combined = text.substring(0, selStart) + clean + text.substring(selEnd);
        if (combined.length() > MAX_LENGTH) return;
        // setValue 内部经 onValueChange 触发响应器——**唯一一次**；旧实现在此之后又
        // fireResponder() 一次，每击键双发 SET_FORMULA。/ setValue fires the responder
        // via onValueChange internally — the **single** fire; the old form fired again
        // afterwards, double-sending SET_FORMULA per keystroke.
        setValue(combined);
        int caret = selStart + clean.length();
        setCursorPosition(caret);
        setHighlightPos(caret);
    }

    public void deleteText(int count) {
        int selStart = Math.min(getCursorPosition(), selAnchor());
        int selEnd = Math.max(getCursorPosition(), selAnchor());
        String text = getValue();
        if (selStart != selEnd) {
            // 选区整体删除（setValue 触发响应器，单次）/ delete the whole selection (setValue fires the responder — once)
            setValue(text.substring(0, selStart) + text.substring(selEnd));
            setCursorPosition(selStart);
            setHighlightPos(selStart);
            return;
        }
        int cursor = getCursorPosition();
        if (count < 0) {
            int del = Math.min(-count, cursor);
            if (del <= 0) return;
            setValue(text.substring(0, cursor - del) + text.substring(cursor));
            setCursorPosition(cursor - del);
            setHighlightPos(cursor - del);
        } else {
            int del = Math.min(count, text.length() - cursor);
            if (del <= 0) return;
            setValue(text.substring(0, cursor) + text.substring(cursor + del));
            // Restore cursor position: setValue() calls moveCursorToEnd() internally,
            // which moves both cursor and highlightPos to the end. Without this restore
            // selAnchor() would return a stale hlPos on the next keystroke → entire
            // selection range deleted instead of a single character.
            setCursorPosition(cursor);
            setHighlightPos(cursor);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!isVisible()) return false;
        if (mx < getX() || mx > getX() + getWidth() || my < getY() || my > getY() + getHeight())
            return false;
        suggestPopup.close(); // cursor moved — dismiss popup
        setFocused(true);
        buildVisualLines();
        int relY = (int)(my - getY() - 3);
        int clickedVL = Mth.clamp(relY / lineHeight(), 0, visualLines.size() - 1);
        VLine vl = visualLines.get(clickedVL);
        int ls = getLineStart(vl.logLine);
        String lineText = getValue().substring(ls + vl.charStart, ls + vl.charEnd);

        float relX = (float)(mx - getX() - 2);
        // 命中映射与光标同坐标模型（浮点前缀宽）/ hit mapping shares the caret's coordinate model (float prefix widths)
        int bestCol = TextRuler.charIndexAt(font, lineText, relX);
        int newPos = ls + vl.charStart + bestCol;
        setCursorPosition(newPos);
        setHighlightPos(newPos); // reset selection on click / 点击重置选区
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!isVisible() || !isFocused()) return false;
        buildVisualLines();
        int relY = (int)(my - getY() - 3);
        int dragVL = Mth.clamp(relY / lineHeight(), 0, visualLines.size() - 1);
        VLine vl = visualLines.get(dragVL);
        int ls = getLineStart(vl.logLine);
        String lineText = getValue().substring(ls + vl.charStart, ls + vl.charEnd);
        float relX = (float)(mx - getX() - 2);
        // 命中映射与光标同坐标模型（浮点前缀宽）/ hit mapping shares the caret's coordinate model (float prefix widths)
        int bestCol = TextRuler.charIndexAt(font, lineText, relX);
        // Move cursor to drag position; anchor stays where mouseClicked set it
        setCursorPosition(ls + vl.charStart + bestCol);
        return true;
    }

    /** Visual line count for a logical line (for prefix alignment in EditPanel) */
    public int visualLinesForLogicalLine(int logLine) {
        int count = 0;
        for (VLine vl : visualLines) if (vl.logLine == logLine) count++;
        return Math.max(1, count);
    }

    public int getContentHeight() {
        return Math.max(visualLines.size() * lineHeight() + 6, lineHeight() + 6);
    }
}
