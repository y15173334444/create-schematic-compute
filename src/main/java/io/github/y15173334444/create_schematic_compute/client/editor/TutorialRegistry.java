package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.neoforged.fml.ModLoadingContext;

import java.util.concurrent.ConcurrentHashMap;

/** 客户端课程索引。 / Client lesson index. */
public final class TutorialRegistry {
    private record Entry(CustomNodeType owner, NodeTutorial course) {}
    private static final ConcurrentHashMap<String, Entry> CUSTOM = new ConcurrentHashMap<>();

    private TutorialRegistry() {}

    /** 先验证整个脚本，再一次性发布。 / Validate the complete script before publishing it. */
    public static void register(CustomNodeType owner, NodeTutorial course) {
        if (owner == null || CustomNodeRegistry.get(owner.id()) != owner)
            throw new IllegalArgumentException("Use the original registered custom node schema");
        // 公共常量也可能暴露原始 schema，须同时核对加载器当前分发事件的模组。
        // The schema may be public. Also require the mod receiving the active loader event.
        String namespace = ModLoadingContext.get().getActiveNamespace();
        if (!owner.id().startsWith(namespace + ":"))
            throw new IllegalArgumentException("Mod " + namespace + " cannot register a tutorial for " + owner.id());
        TutorialGraphs.validate(course, owner.id());
        CUSTOM.compute(owner.id(), (id, old) -> {
            if (old != null && old.owner == owner)
                throw new IllegalStateException("Duplicate custom node tutorial " + id);
            return new Entry(owner, course);
        });
    }

    static NodeTutorial find(NodeType type, String customId) {
        if (type == NodeType.ADD) return AddTutorial.COURSE;
        if (type != NodeType.CUSTOM || customId == null) return null;
        Entry entry = CUSTOM.get(customId);
        // 提供方卸载或重新注册后，旧脚本不能套用到同名新节点上。
        // Do not reuse a stale lesson after its provider is removed or replaced.
        return entry != null && entry.owner == CustomNodeRegistry.get(customId) ? entry.course : null;
    }

    static void clearForTests() {
        CUSTOM.clear();
    }
}
