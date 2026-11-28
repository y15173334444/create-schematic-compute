package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToIntFunction;

/** 只交互选择色槽；不创建可编辑图，不发包，不求值。 / Selects color slots only: no editable graph, packets or evaluation. */
final class EditorSettingsNodePreview {
    private static final int PADDING = 8;
    private static final int WIRE_GAP = 46;
    private static final int STAGGER = 14;
    private static final int TILE_GAP = 20;
    private static final int WIRE_STEPS = 12;
    private static final float MIN_FULL_ZOOM = 0.45f;
    private static final int HOVER = 0xFFE6F9FF, SELECTED = 0xFF8DD9FF;

    private enum Slot {
        BG("bg"), GRID("grid"), BODY("node"), HEADER("header"), TITLE("node_title"), BORDER("border"),
        ACCENT("accent"), INPUT("input"), INPUT_BORDER("input_border"), OUTPUT("output"),
        OUTPUT_BORDER("output_border"), AUDIO("pin_audio"), AUDIO_BORDER("pin_audio_border"),
        VEC3("pin_vec3"), VEC3_BORDER("pin_vec3_border"), EMPTY("pin_empty"), EMPTY_BORDER("pin_empty_border"),
        WIRE("wire"), AUDIO_WIRE("wire_audio"), VEC3_WIRE("wire_vec3");

        final int index;

        Slot(String key) {
            index = Arrays.asList(EditorTheme.COLOR_KEYS).indexOf(key);
            if (index < 0) throw new IllegalArgumentException(key);
        }

        int highlight(int hovered, int selected) {
            return index == hovered ? HOVER : index == selected ? SELECTED : 0;
        }
    }

    private record Sample(GraphNode source, GraphNode target, List<GraphNode> nodes, boolean selected, boolean wired) {
        static Sample of(NodeType sourceType, NodeType targetType, boolean selected, boolean wired) {
            GraphNode source = new GraphNode(1, sourceType, 0, 0);
            GraphNode target = new GraphNode(2, targetType, NodeRenderer.nw(source) + WIRE_GAP, STAGGER);
            return new Sample(source, target, List.of(source, target), selected, wired);
        }

        float width() { return target.x + NodeRenderer.nw(target); }
        float height() { return Math.max(NodeRenderer.nh(source), target.y + NodeRenderer.nh(target)); }
    }

    // 只在首次显示时构造样例。 / Build the sample nodes only when the preview is first shown.
    private static final class Samples {
        static final List<Sample> ALL = List.of(
            Sample.of(NodeType.CONST, NodeType.ADD, true, true),
            Sample.of(NodeType.VEC3_CONST, NodeType.VEC3_LENGTH, false, true),
            Sample.of(NodeType.CHANNEL, NodeType.SPEAKER_PLAY, false, true),
            Sample.of(NodeType.PRIVATE_OUT, NodeType.PRIVATE_OUT, false, false)
        );
        static final float WIDTH = (float) ALL.stream().mapToDouble(Sample::width).max().orElseThrow();
        static final float HEIGHT = (float) ALL.stream().mapToDouble(Sample::height).max().orElseThrow();
    }

    private record Layout(int columns, float width, float height, float zoom) {
        static Layout fit(int columns, int count, int width, int height) {
            int rows = (count + columns - 1) / columns;
            float sampleW = columns * Samples.WIDTH + (columns - 1) * TILE_GAP;
            float sampleH = rows * Samples.HEIGHT + (rows - 1) * TILE_GAP;
            float zoom = Math.min(1f, Math.min((width - PADDING * 2f) / sampleW,
                (height - PADDING * 2f - 4) / sampleH));
            return new Layout(columns, sampleW, sampleH, zoom);
        }
    }

    private record Rect(float x, float y, float right, float bottom) {
        boolean contains(double mx, double my) { return mx >= x && my >= y && mx < right && my < bottom; }

        void outline(GuiGraphics g, int pad, int color) {
            if (color == 0 || right <= x || bottom <= y) return;
            int l = (int) Math.floor(x) - pad, t = (int) Math.floor(y) - pad;
            int r = (int) Math.ceil(right) + pad, b = (int) Math.ceil(bottom) + pad;
            g.renderOutline(l, t, r - l, b - t, color);
        }
    }

    private record Region(Slot slot, Rect bounds, Rect interior) {
        boolean contains(double mouseX, double mouseY) {
            return bounds.contains(mouseX, mouseY) && (interior == null || !interior.contains(mouseX, mouseY));
        }
    }

    private record PlacedSample(Sample sample, float x, float y, float zoom) {
        NodeRenderer.CoordMapper mapX() { return v -> x + v * zoom; }
        NodeRenderer.CoordMapper mapY() { return v -> y + v * zoom; }

        List<Region> regions(ToIntFunction<GraphNode> titleWidth, int titleHeight) {
            List<Region> regions = new ArrayList<>();
            for (GraphNode node : sample.nodes) {
                int sx = ScreenTransform.nodeX(mapX(), node), sy = ScreenTransform.nodeY(mapY(), node);
                int w = NodeRenderer.nw(node), h = NodeRenderer.collapsedLocalHeight(node, zoom);
                int inset = NodeRenderer.FRAME_INSET;
                Rect frame = rect(sx, sy, 0, 0, w, h);
                Rect inner = rect(sx, sy, inset, inset, w - inset, h - inset);
                regions.add(new Region(Slot.BODY, inner, null));
                regions.add(new Region(Slot.HEADER, rect(sx, sy, inset, inset, w - inset, NodeRenderer.HH), null));
                regions.add(new Region(Slot.TITLE, rect(sx, sy, NodeRenderer.TITLE_X, NodeRenderer.TITLE_Y,
                    NodeRenderer.TITLE_X + titleWidth.applyAsInt(node), NodeRenderer.TITLE_Y + titleHeight), null));
                Rect insideOuterLine = rect(sx, sy, 1, 1, w - 1, h - 1);
                regions.add(new Region(sample.selected && node == sample.target ? Slot.ACCENT : Slot.BORDER, frame, insideOuterLine));
                // 固定暗线不可调，也不能穿透到画布。 / The fixed dark line is not editable and blocks canvas hits.
                regions.add(new Region(null, insideOuterLine, inner));
                // 引脚覆盖框体，与实际绘制顺序一致。 / Pins cover the frame, matching draw order.
                for (int i = 0; i < node.functionalInputs(); i++) {
                    addPin(regions, sx, sy, 0, NodeRenderer.pinRowY(i), node.inputType(i), false);
                }
                for (int i = 0; NodeRenderer.drawsOutputPins(node) && i < node.outputs(); i++) {
                    addPin(regions, sx, sy, w, NodeRenderer.pinRowY(node.functionalInputs() + i), node.outputType(i), true);
                }
            }
            return regions;
        }

        private Rect rect(int sx, int sy, int x1, int y1, int x2, int y2) {
            return new Rect(sx + x1 * zoom, sy + y1 * zoom, sx + x2 * zoom, sy + y2 * zoom);
        }

        private void addPin(List<Region> regions, int sx, int sy, int x, int y, PinType type, boolean output) {
            Slot fill = switch (type) {
                case AUDIO -> Slot.AUDIO;
                case VEC3 -> Slot.VEC3;
                case EMPTY -> Slot.EMPTY;
                default -> output ? Slot.OUTPUT : Slot.INPUT;
            };
            Slot border = switch (type) {
                case AUDIO -> Slot.AUDIO_BORDER;
                case VEC3 -> Slot.VEC3_BORDER;
                case EMPTY -> Slot.EMPTY_BORDER;
                default -> output ? Slot.OUTPUT_BORDER : Slot.INPUT_BORDER;
            };
            int r = NodeRenderer.PR, outer = r + NodeRenderer.PIN_BORDER;
            Rect interior = rect(sx, sy, x - r, y - r, x + r, y + r);
            regions.add(new Region(border, rect(sx, sy, x - outer, y - outer, x + outer, y + outer), interior));
            regions.add(new Region(fill, interior, null));
        }

        Wire wire() {
            if (!sample.wired) return null;
            GraphNode source = sample.source, target = sample.target;
            var from = WireGeometry.fromAnchor(source, 0, zoom);
            var to = WireGeometry.toAnchor(target, 0, zoom);
            Slot slot = switch (source.outputType(0)) {
                case AUDIO -> Slot.AUDIO_WIRE;
                case VEC3 -> Slot.VEC3_WIRE;
                default -> Slot.WIRE;
            };
            return new Wire(slot, ScreenTransform.anchorX(mapX(), source, from, zoom),
                ScreenTransform.anchorY(mapY(), source, from, zoom), ScreenTransform.anchorX(mapX(), target, to, zoom),
                ScreenTransform.anchorY(mapY(), target, to, zoom), NodeWireRenderer.wireHalfWidth(zoom));
        }
    }

    private record Wire(Slot slot, float x1, float y1, float x2, float y2, float half) {
        private float xAt(int i) { return WireGeometry.bezierX(x1, x2, i / (float) WIRE_STEPS); }
        private float yAt(int i) { return WireGeometry.bezierY(y1, y2, i / (float) WIRE_STEPS); }

        boolean contains(double mx, double my) {
            // 对亚像素连线保留小幅点击容差，仍使用同一条渲染折线。 / Give thin wires a small hit slop on the rendered polyline.
            double limit = Math.max(2.5, half);
            float px = x1, py = y1;
            for (int i = 1; i <= WIRE_STEPS; i++) {
                float nx = xAt(i), ny = yAt(i);
                double dx = nx - px, dy = ny - py;
                double length2 = dx * dx + dy * dy;
                double t = length2 == 0 ? 0 : Math.clamp(((mx - px) * dx + (my - py) * dy) / length2, 0, 1);
                double offX = mx - (px + t * dx), offY = my - (py + t * dy);
                if (offX * offX + offY * offY <= limit * limit) return true;
                px = nx;
                py = ny;
            }
            return false;
        }

        void render(GuiGraphics g, float thickness, int color) {
            var batch = new NodeWireRenderer.Batch();
            batch.begin(g);
            float px = x1, py = y1;
            for (int i = 1; i <= WIRE_STEPS; i++) {
                float nx = xAt(i), ny = yAt(i);
                batch.quad(px, py, nx, ny, thickness, color);
                px = nx;
                py = ny;
            }
            batch.end();
        }

        int color() {
            return switch (slot) {
                case AUDIO_WIRE -> NodeRenderer.CWA();
                case VEC3_WIRE -> NodeRenderer.CV();
                default -> NodeRenderer.CW();
            };
        }
    }

    static int maxScroll(int width, int height) {
        if (width <= 2 * PADDING || height <= 2 * PADDING + 4) return 0;
        return overflow(layout(width, height), height);
    }

    private static int overflow(Layout layout, int height) {
        return Math.max(0, (int) Math.ceil(layout.height * layout.zoom) + 2 * PADDING + 4 - height);
    }

    private static Layout layout(int width, int height) {
        int count = Samples.ALL.size();
        Layout best = Layout.fit(1, count, width, height);
        for (int cols = 2; cols <= count; cols++) {
            Layout candidate = Layout.fit(cols, count, width, height);
            if (candidate.zoom > best.zoom) best = candidate;
        }
        // 视口不够高时让全部样例滚动，不再隐藏音频等样例。
        // Scroll all samples when the viewport is too short instead of hiding audio and other samples.
        return best.zoom >= MIN_FULL_ZOOM ? best : Layout.fit(1, count, width, Integer.MAX_VALUE);
    }

    private record Scene(int[] gridX, int[] gridY, List<PlacedSample> samples) {
        static Scene fit(int x, int y, int width, int height, int scroll) {
            if (width <= 2 * PADDING || height <= 2 * PADDING + 4) {
                return new Scene(new int[0], new int[0], List.of());
            }
            int count = Samples.ALL.size();
            Layout layout = layout(width, height);
            int maxScroll = overflow(layout, height);
            float zoom = layout.zoom;
            float oy = maxScroll == 0 ? y + (height - layout.height * zoom - 4) / 2f
                : y + PADDING - Math.clamp(scroll, 0, maxScroll);
            float gridOriginX = (width - layout.width * zoom) / 2f;
            float spacing = Math.max(8, NodeRenderer.GS * zoom);
            List<PlacedSample> samples = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int row = i / layout.columns;
                int inRow = Math.min(layout.columns, count - row * layout.columns);
                float rowW = inRow * Samples.WIDTH + (inRow - 1) * TILE_GAP;
                float sx = x + (width - rowW * zoom) / 2f + (i % layout.columns) * (Samples.WIDTH + TILE_GAP) * zoom;
                float sy = oy + row * (Samples.HEIGHT + TILE_GAP) * zoom;
                samples.add(new PlacedSample(Samples.ALL.get(i), sx, sy, zoom));
            }
            return new Scene(ScreenTransform.gridLattice(gridOriginX, spacing, width - 1),
                ScreenTransform.gridLattice(oy - y, spacing, height - 1), samples);
        }
    }

    private EditorSettingsNodePreview() {}

    static int hit(int x, int y, int width, int height, int scroll, double mouseX, double mouseY) {
        if (!(new Rect(x, y, x + width, y + height)).contains(mouseX, mouseY)) return -1;
        var font = Minecraft.getInstance().font;
        return hit(x, y, width, height, scroll, mouseX, mouseY, node -> font.width(NodeRenderer.nodeTitle(node)), font.lineHeight);
    }

    static int hit(int x, int y, int width, int height, double mouseX, double mouseY,
                   ToIntFunction<GraphNode> titleWidth, int titleHeight) {
        return hit(x, y, width, height, 0, mouseX, mouseY, titleWidth, titleHeight);
    }

    static int hit(int x, int y, int width, int height, int scroll, double mouseX, double mouseY,
                   ToIntFunction<GraphNode> titleWidth, int titleHeight) {
        if (!(new Rect(x, y, x + width, y + height)).contains(mouseX, mouseY)) return -1;
        Scene scene = Scene.fit(x, y, width, height, scroll);
        for (PlacedSample sample : scene.samples.reversed()) {
            for (Region region : sample.regions(titleWidth, titleHeight).reversed()) {
                if (region.contains(mouseX, mouseY)) return region.slot == null ? -1 : region.slot.index;
            }
            Wire wire = sample.wire();
            if (wire != null && wire.contains(mouseX, mouseY)) return wire.slot.index;
        }
        for (int gx : scene.gridX) if (mouseX >= x + gx && mouseX < x + gx + 1) return Slot.GRID.index;
        for (int gy : scene.gridY) if (mouseY >= y + gy && mouseY < y + gy + 1) return Slot.GRID.index;
        return Slot.BG.index;
    }

    static void render(GuiGraphics g, int x, int y, int width, int height, int scroll, int hoveredSlot, int selectedSlot) {
        if (width <= 0 || height <= 0) return;
        g.enableScissor(x, y, x + width, y + height);
        try {
            g.fill(x, y, x + width, y + height, NodeRenderer.CG());
            Scene scene = Scene.fit(x, y, width, height, scroll);
            int grid = NodeRenderer.CGL(), gridHighlight = Slot.GRID.highlight(hoveredSlot, selectedSlot);
            for (int gx : scene.gridX) {
                g.fill(x + gx, y, x + gx + 1, y + height, grid);
                if (gridHighlight != 0) g.fill(x + gx, y, x + gx + 1, y + 3, gridHighlight);
            }
            for (int gy : scene.gridY) {
                g.fill(x, y + gy, x + width, y + gy + 1, grid);
                if (gridHighlight != 0) g.fill(x, y + gy, x + 3, y + gy + 1, gridHighlight);
            }

            var font = Minecraft.getInstance().font;
            for (PlacedSample placed : scene.samples) {
                Wire wire = placed.wire();
                if (wire != null) {
                    int highlight = wire.slot.highlight(hoveredSlot, selectedSlot);
                    if (highlight != 0) wire.render(g, wire.half + 1, highlight);
                    wire.render(g, wire.half, wire.color());
                }
                Sample sample = placed.sample;
                NodeRenderer.renderPreviewNodes(g, placed.mapX(), placed.mapY(), placed.zoom,
                    sample.nodes, sample.selected ? sample.target : null);
                if (hoveredSlot >= 0 || selectedSlot >= 0) {
                    for (Region region : placed.regions(node -> font.width(NodeRenderer.nodeTitle(node)), font.lineHeight)) {
                        if (region.slot == null) continue;
                        int highlight = region.slot.highlight(hoveredSlot, selectedSlot);
                        if (highlight == 0) continue;
                        // 轮廓放在目标之外，不盖住用户正在调的颜色。 / Outline around the target, leaving its color visible.
                        Rect bounds = region.bounds;
                        if (region.slot == Slot.BODY) {
                            bounds = new Rect(bounds.x, bounds.y + (NodeRenderer.HH - NodeRenderer.FRAME_INSET) * placed.zoom,
                                bounds.right, bounds.bottom);
                        }
                        bounds.outline(g, 1, highlight);
                    }
                }
            }
            new Rect(x, y, x + width, y + height).outline(g, 0, Slot.BG.highlight(hoveredSlot, selectedSlot));
        } finally {
            g.disableScissor();
        }
    }
}
