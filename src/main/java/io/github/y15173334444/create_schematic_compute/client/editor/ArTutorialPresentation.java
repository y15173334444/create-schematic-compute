package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * AR 面板教程的旁观同步面：操作者侧把整份教程状态采成紧凑快照（走既有 presentation 通道、
 * 变更去重），旁观侧用同一套 {@link TutorialOverlay} 渲染只读副本。练习图是 isolated preview，
 * 快照从不触碰真实图、存档或设备输出；副本不写 {@link TutorialPreferences}（旁观者个人进度隔离）。
 * The spectator face of AR panel tutorials: the operator samples the full tutorial state into a
 * compact snapshot (riding the existing presentation channel with change dedup); watchers render
 * a read-only replica through the same {@link TutorialOverlay}. Practice graphs are isolated
 * previews — snapshots never touch the real graph, saves or device outputs, and the replica never
 * writes {@link TutorialPreferences} (watchers keep their own tutorial progress).
 */
public final class ArTutorialPresentation {

    private static final String CUSTOM_PREFIX = "custom:";

    private TutorialOverlay overlay;
    private String openKey;
    /** 最近一次套用的快照（对象同源 = 未变化，跳过重放）。 / The last applied snapshot; identity means unchanged, so it is not replayed. */
    private CompoundTag applied;

    // ── 课程键 / course keys ──
    // 内置 = 类型 id（信号链按 #n 顺延）；自定义 = custom:modid:node。按需解析、不缓存，
    // 附属晚注册也能跟上。 / Built-in = type id (#n along a signal chain); custom =
    // custom:modid:node. Resolved on demand so late addon registrations just work.

    /** 课程的稳定字符串键；未知课程（不应发生）返回 null。 / Stable key for a course; null if unknown. */
    public static @Nullable String courseKey(NodeTutorial course) {
        if (course == null) return null;
        for (var entry : TutorialRegistry.customCourses().entrySet())
            if (entry.getValue() == course) return CUSTOM_PREFIX + entry.getKey();
        for (NodeType type : NodeType.values()) {
            NodeTutorial step = builtIn(type);
            for (int chain = 0; step != null && chain < 32; chain++, step = SignalTutorials.next(step))
                if (step == course) return chain == 0 ? type.id : type.id + "#" + chain;
        }
        return null;
    }

    /** 按键取课程；解析不出（附属缺失 / 版本错位）返回 null。 / Resolve a course by key; null when unknown. */
    public static @Nullable NodeTutorial course(String key) {
        if (key == null || key.isEmpty()) return null;
        if (key.startsWith(CUSTOM_PREFIX))
            return TutorialRegistry.find(NodeType.CUSTOM, key.substring(CUSTOM_PREFIX.length()));
        int chain = 0;
        int hash = key.indexOf('#');
        String typeId = hash < 0 ? key : key.substring(0, hash);
        if (hash >= 0) {
            try {
                chain = Integer.parseInt(key.substring(hash + 1));
            } catch (NumberFormatException malformed) {
                return null;
            }
        }
        NodeType type = NodeType.BY_ID.get(typeId);
        if (type == null) return null;
        NodeTutorial step = builtIn(type);
        for (int i = 0; step != null && i < chain && i < 32; i++) step = SignalTutorials.next(step);
        return step;
    }

    private static NodeTutorial builtIn(NodeType type) {
        try {
            return TutorialRegistry.builtIn(type);
        } catch (RuntimeException ignored) {
            // 枚举遍历不因单个类型的脚本缺失而中断。 / One missing series must not break enumeration.
            return null;
        }
    }

    // ── 操作者侧 / operator side ──

    /** 整份教程详情；未开教程时 null。 / The complete tutorial details; null when no tutorial runs. */
    public static @Nullable CompoundTag capture(TutorialController controller) {
        if (controller == null || !controller.active()) return null;
        String key = courseKey(controller.lesson().course());
        CompoundTag body = controller.captureRemote();
        if (key == null || body == null) return null;
        body.putString("course", key);
        return body;
    }

    // ── 旁观侧只读副本 / watch-only replica ──

    /** 把详情画上内容面。课程解析不出时回 false，调用方回退实时图。
     *  Paint the details onto the content surface. False when the course is unknown —
     *  the caller falls back to the live graph. */
    public boolean render(CompoundTag tag, Screen screen, GuiGraphics g, Font font,
                          int width, int height, int mx, int my) {
        if (!adopt(tag, screen)) return false;
        overlay.render(g, font, width, height, mx, my, System.nanoTime());
        return true;
    }

    /** 采纳快照并建好副本（不绘制）——渲染与无头测试共用的入口。
     *  Adopt the snapshot and stand up the replica (no drawing) — shared by render and headless tests. */
    boolean adopt(CompoundTag tag, Screen screen) {
        String key = tag.getString("course");
        if (overlay == null || !key.equals(openKey)) {
            NodeTutorial course = course(key);
            if (course == null) {
                reset();
                return false;
            }
            // 副本不在本地造首次登场（entrance=null）：登场本身随快照同步，提示仍属于玩家本人。
            // The replica never creates a first-visit entrance locally: the entrance itself is
            // synced through the snapshot, while hints stay the player's own.
            overlay = new TutorialOverlay(screen, false, course);
            openKey = key;
            applied = null;
        }
        // 只在快照变化时套用：逐帧重放会把本地平滑推进（演示时钟、拖线、回看滚动）反复
        // 覆盖回上一包的值。 / Apply only when the snapshot changes: replaying every frame would
        // keep overwriting local smoothing (demo clock, wire drags, transcript scroll) with the
        // previous packet's values.
        if (tag != applied) {
            overlay.applyRemote(tag);
            applied = tag;
        }
        return true;
    }

    /** 换人 / 退订 / 退出编辑时整体丢弃。 / Drop the replica wholesale on handoff, unsubscribe or exit. */
    public void reset() {
        overlay = null;
        openKey = null;
        applied = null;
    }

    TutorialOverlay overlay() { return overlay; }

    // ── 草稿节点字段 / draft node fields ──
    // 手调面板的可见值都落在这几个字段上（滑杆/开关写 params，物品槽写 itemParams，
    // 公式/文本/颜色/曲线/注释同名字段）。不搬运行态缓存（cachedScript 等 transient）。
    // Every visible panel value lives in these fields (sliders write params, slots write
    // itemParams, formula/text/colour/curve/comment fields share their names). Runtime
    // caches stay out.

    static void captureNode(CompoundTag tag, GraphNode node) {
        if (node.params != null) tag.putIntArray("params", bits(node.params));
        if (node.itemParams != null && node.itemParams.length > 0) {
            var items = new ListTag();
            for (var item : node.itemParams)
                items.add(StringTag.valueOf(item.isEmpty() ? "" : limit(BuiltInRegistries.ITEM.getKey(item.getItem()).toString(), 128)));
            tag.put("items", items);
        }
        tag.putString("formula", limit(node.formula == null ? "" : node.formula, 4096));
        tag.putString("text", limit(node.displayText == null ? "" : node.displayText, 4096));
        tag.putInt("textColor", node.textColor);
        tag.putFloat("cw", node.commentWidth);
        tag.putFloat("ch", node.commentHeight);
        tag.putInt("cbg", node.commentBgColor);
        tag.putInt("cbd", node.commentBorderColor);
        tag.putInt("ctx", node.commentTextColor);
        if (node.curveX != null) tag.putIntArray("curveX", bits(node.curveX));
        if (node.curveY != null) tag.putIntArray("curveY", bits(node.curveY));
        tag.putInt("din", node.dynamicInputCount);
        tag.putInt("dout", Math.max(1, node.dynamicOutputCount));
        tag.putString("signal", limit(node.signalName == null ? "" : node.signalName, 128));
    }

    static void applyNode(CompoundTag tag, GraphNode node) {
        if (tag.isEmpty()) return;
        float[] params = floats(tag.getIntArray("params"));
        if (params.length > 0 && node.params != null && params.length == node.params.length)
            System.arraycopy(params, 0, node.params, 0, params.length);
        if (tag.contains("items") && node.itemParams != null) {
            var items = tag.getList("items", Tag.TAG_STRING);
            for (int i = 0; i < node.itemParams.length; i++) {
                String id = i < items.size() ? items.getString(i) : "";
                node.itemParams[i] = id.isEmpty() ? ItemStack.EMPTY : BuiltInRegistries.ITEM
                    .getOptional(ResourceLocation.tryParse(id)).map(ItemStack::new).orElse(ItemStack.EMPTY);
            }
        }
        node.formula = tag.getString("formula");
        node.displayText = tag.getString("text");
        node.textColor = tag.getInt("textColor");
        node.commentWidth = tag.getFloat("cw");
        node.commentHeight = tag.getFloat("ch");
        node.commentBgColor = tag.getInt("cbg");
        node.commentBorderColor = tag.getInt("cbd");
        node.commentTextColor = tag.getInt("ctx");
        if (tag.contains("curveX")) node.curveX = floats(tag.getIntArray("curveX"));
        if (tag.contains("curveY")) node.curveY = floats(tag.getIntArray("curveY"));
        node.dynamicInputCount = tag.getInt("din");
        node.dynamicOutputCount = Math.max(1, tag.getInt("dout"));
        node.signalName = tag.getString("signal");
    }

    /** NBT 没有浮点数组，按位放进 int 数组（与 ArGraphPresentation 的 moves 同款）。
     *  NBT has no float arrays — pack bits into int arrays (as ArGraphPresentation does for moves). */
    private static int[] bits(float[] values) {
        int[] out = new int[values.length];
        for (int i = 0; i < values.length; i++) out[i] = Float.floatToIntBits(values[i]);
        return out;
    }

    private static float[] floats(int[] bits) {
        float[] out = new float[bits.length];
        for (int i = 0; i < bits.length; i++) out[i] = Float.intBitsToFloat(bits[i]);
        return out;
    }

    static String limit(String value, int max) {
        if (value.length() <= max) return value;
        int end = Character.isHighSurrogate(value.charAt(max - 1)) ? max - 1 : max;
        return value.substring(0, end);
    }
}
