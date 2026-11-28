package io.github.y15173334444.create_schematic_compute.client;

import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 模组数据文件夹单源：{@code <gameDir>/create_schematic_compute/} 及其子目录——
 * {@code nbs/} = NBS 曲目（NBS 编辑器导入/导出）、{@code graphs/} = 图文件系统
 * （侧栏「文件」面板，plan：docs/sidebar-file-system-plan.md）。
 *
 * <p><b>启动即创建</b>（{@link #ensureCreated}，客户端 setup 调一次）：此前这些目录只在
 * 首次导出时才惰性出现，玩家想把曲目/图档放进来时根本没有可寻的落点（导入对话框对
 * 缺席目录只会显示空列表）——历史遗留，目录集改为随游戏启动落地。{@code exports/} 已
 * 退役为旧版兼容扫描目录（plan §3.2），不再新建。IO 失败只记日志不崩启动（无目录时
 * 各导入对话框维持「空列表」旧语义，导出路径仍会再试创建）。
 *
 * <p>The mod's data-folder single source: {@code <gameDir>/create_schematic_compute/} and
 * its children — {@code nbs/} (NBS songs, the NBS editor's import/export) and
 * {@code graphs/} (the graph file system, the sidebar "Files" panel).
 *
 * <p><b>Created at startup</b> ({@link #ensureCreated}, once from client setup): these
 * directories used to appear lazily on the first export only, leaving players no
 * discoverable place to drop songs/graph files (the import dialogs just show an empty
 * list for a missing directory) — a legacy gap, now the folder set lands with the game.
 * {@code exports/} is retired to a legacy import-scan location (plan §3.2) and is no
 * longer created. IO failures log a warning and never crash startup (without the
 * directories the import dialogs keep their empty-list semantics and the export paths
 * still retry creation).
 */
public final class ModFolders {

    private static final org.slf4j.Logger LOGGER =
        org.slf4j.LoggerFactory.getLogger("create_schematic_compute-folders");

    private ModFolders() {}

    /** 模组数据根目录。/ The mod's data root. */
    public static Path root() {
        return FMLPaths.GAMEDIR.get().resolve("create_schematic_compute");
    }

    /** NBS 曲目目录（NBS 编辑器导入/导出）。/ The NBS song directory. */
    public static Path nbs() {
        return root().resolve("nbs");
    }

    /** 图文件系统目录（「文件」面板导入/导出）。/ The graph file-system directory. */
    public static Path graphs() {
        return root().resolve("graphs");
    }

    /** 旧版封装导出目录（已发布 1.2.x 形态；只作导入兼容扫描，不再新建）。
     *  The legacy encapsulation-export directory (released 1.2.x shape; a legacy
     *  import-scan location only, never created anew). */
    public static Path legacyExports() {
        return root().resolve("exports");
    }

    /** 启动即建目录集（幂等；根 + nbs + graphs）。/ Creates the folder set at startup
     *  (idempotent; root + nbs + graphs). */
    public static void ensureCreated() {
        for (Path dir : new Path[]{root(), nbs(), graphs()}) {
            try {
                Files.createDirectories(dir);
            } catch (Exception e) {
                LOGGER.warn("Failed to create mod folder {}: {}", dir, e.getMessage());
            }
        }
    }
}
