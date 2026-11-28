package io.github.y15173334444.create_schematic_compute.client.editor;
import io.github.y15173334444.create_schematic_compute.client.ModFolders;

import net.minecraft.client.Minecraft;

import java.nio.file.Path;

/**
 * 「文件」面板的动作面（功能面拆分落点守则：GraphEditor 不再长功能面，新动作进卫星件）——
 * 新建图 / 导入 / 导出 / 撤销 / 重做五按钮的真正行为都住这里。撤销/重做与
 * {@link GraphActionExecutor} 的 UNDO/REDO case 同口径（先提交焦点 EditBox 草稿）；
 * 新建图 = 确认弹窗 → 当前作用域全选 → 既有删除管线（逐 REMOVE_NODE op + 批量撤销组，
 * Ctrl+Z 可整批恢复，占用封装/软锁守卫照常生效）。
 *
 * <p>The "Files" panel's action face (feature-face split landing rule: GraphEditor grows no
 * new feature faces — new actions live in satellites) — the real behavior of the five
 * buttons (new graph / import / export / undo / redo). Undo/redo mirror the
 * {@link GraphActionExecutor} UNDO/REDO cases (commit the focused EditBox draft first);
 * new-graph = confirm popup → select all in the current scope → the existing delete
 * pipeline (per-node REMOVE_NODE ops inside one undo batch, so Ctrl+Z restores the batch;
 * occupied-encapsulation / soft-lock guards apply as usual).
 *
 * <p>plan：docs/sidebar-file-system-plan.md（§5 导入、§6 面板五按钮）。
 */
final class GraphFileActions {

    private final GraphEditor ed;

    GraphFileActions(GraphEditor ed) {
        this.ed = ed;
    }

    /** 撤销（与 UNDO 动作同口径：先提交焦点 EditBox 草稿，再走撤销栈）。
     *  Undo (the UNDO-action discipline: commit the focused EditBox draft, then the undo stack). */
    void undo() {
        ed.commitFocusedEditBox();
        ed.history.opUndo();
    }

    /** 重做（同上口径）。/ Redo (same discipline). */
    void redo() {
        ed.commitFocusedEditBox();
        ed.history.opRedo();
    }

    /** 新建图：弹确认窗（防误触清空整图）。/ New graph: open the confirm popup (guarding
     *  against accidentally wiping the graph). */
    void newGraph() {
        ed.popups.showNewGraphConfirm = true;
    }

    /** 新建图确认：当前作用域全选 → 既有删除管线。撤销栈记一个批量组，整批可恢复。
     *  New-graph confirm: select all in the current scope → the existing delete pipeline.
     *  The undo stack records one batch — the whole wipe is restorable. */
    void confirmNewGraph() {
        ed.popups.showNewGraphConfirm = false;
        var g = ed.getGraph();
        ed.selectedNodes.clear();
        ed.selectedNodes.addAll(g.nodes);
        ed.selectedNode = ed.selectedNodes.isEmpty() ? null : ed.selectedNodes.iterator().next();
        ed.sel.deleteSelectedNodes();        ed.saveFeedbackText = net.minecraft.client.resources.language.I18n
            .get("gui.create_schematic_compute.files_new_graph_done");
        ed.popups.importFeedbackUntil = System.currentTimeMillis() + 3000;
    }

    // ── 文件系统目录（graph 文件，plan §3）/ file-system directories (graph files, plan §3) ──

    /** 新格式图文件目录：{@code <gameDir>/create_schematic_compute/graphs}（单源
     *  {@link ModFolders}，启动即建）。
     *  The new-format graph file directory (single-sourced in {@link ModFolders}, created
     *  at startup). */
    static Path graphsDir() {
        return ModFolders.graphs();
    }

    /** 旧版封装导出目录（已发布 1.2.x 形态，导入兼容扫描用；单源 {@link ModFolders}）。
     *  The legacy encapsulation-export directory (released 1.2.x shape; scanned for
     *  import compatibility; single-sourced in {@link ModFolders}). */
    static Path legacyExportsDir() {
        return ModFolders.legacyExports();
    }

    // ── 导出（plan §4：默认全图，有选中时只存所选）/ export (plan §4: whole graph by
    // default, the selection only when one exists) ──

    /** 导出对话框打开时冻结的节点 id 集（对话框存续期间选择变化不影响导出意图）。
     *  The node-id set frozen at export-dialog open (later selection changes don't alter
     *  the export intent). */
    private java.util.Set<Integer> pendingExportIds = null;

    /** 打开导出对话框：有选中 → 冻结选中集；否则冻结整图（当前作用域）。
     *  Opens the export dialog: with a selection the selected set freezes; otherwise the
     *  whole graph (current scope) does. */
    void export() {
        var g = ed.getGraph();
        var ids = new java.util.HashSet<Integer>();
        if (!ed.selectedNodes.isEmpty()) {
            for (var n : ed.selectedNodes) ids.add(n.id);
        } else {
            for (var n : g.nodes) ids.add(n.id);
        }
        pendingExportIds = ids;
        // 默认名：单封装选中取其显示文本，否则图名，兜底 export。
        // Default name: a lone selected encapsulation's display text, else the graph name,
        // else "export".
        String def = "export";
        if (ed.selectedNodes.size() == 1 && ed.selectedNode != null
            && ed.selectedNode.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.ENCAPSULATION
            && !ed.selectedNode.displayText.isEmpty()) {
            def = ed.selectedNode.displayText;
        } else if (!g.customName.isEmpty()) {
            def = g.customName;
        }
        var mc = Minecraft.getInstance();
        ed.popups.showExportDialog = true;
        ed.popups.exportNameEdit = new net.minecraft.client.gui.components.EditBox(
            mc.font, ed.host.asScreen().width / 2 - 80, ed.host.asScreen().height / 2 - 10, 160, 20,
            net.minecraft.network.chat.Component.literal(def));
        ed.popups.exportNameEdit.setValue(def);
        ed.popups.exportNameEdit.setFocused(true);
    }

    /** 执行导出（对话框 Save/Enter）：片段构建（调试节点剔除）→ {@code <类型>+<名>.nbt} 落盘。
     *  Runs the export (dialog Save/Enter): fragment build (debug nodes pruned) → write
     *  {@code <type>+<name>.nbt}. */
    void performExport(String rawName) {
        String name = GraphEditor.sanitizeFileName(rawName == null ? "" : rawName.trim());
        if (name.isEmpty()) { feedback("gui.create_schematic_compute.files_export_failed"); return; }
        var ids = pendingExportIds;
        if (ids == null || ids.isEmpty()) { feedback("gui.create_schematic_compute.files_export_empty"); return; }
        var frag = io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat
            .buildFragment(ed.getGraph(), ids);
        if (frag.nodes.isEmpty()) { feedback("gui.create_schematic_compute.files_export_empty"); return; }
        try {
            var level = Minecraft.getInstance().level;
            var registries = level != null ? level.registryAccess() : null;
            // 来源类型戳：与菜单/服务端准入门同源（宿主名单键），派生文件名短类型。
            // The source-type stamp: same source as the menu/server gate (the host roster
            // key), deriving the filename's short block type.
            String type = io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat
                .shortBlockType(ed.customRosterHost == null ? "" : ed.customRosterHost);
            var root = io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat
                .wrapFile(frag.save(registries), type);
            Path dir = graphsDir();
            java.nio.file.Files.createDirectories(dir);
            // 同名自动追加序号（沿旧导出口径）/ auto-append a sequence number on name clashes
            Path file = dir.resolve(name + ".nbt");
            String finalName = name;
            if (java.nio.file.Files.exists(file)) {
                for (int n = 2; n < 1000; n++) {
                    Path alt = dir.resolve(name + "_" + n + ".nbt");
                    if (!java.nio.file.Files.exists(alt)) { file = alt; finalName = name + "_" + n; break; }
                }
            }
            net.minecraft.nbt.NbtIo.writeCompressed(root, file);
            pendingExportIds = null;
            ed.saveFeedbackText = "§a" + net.minecraft.client.resources.language.I18n
                .get("gui.create_schematic_compute.files_exported", finalName);
            ed.popups.importFeedbackUntil = System.currentTimeMillis() + 3000;
        } catch (Exception e) {
            // 含 registries 缺席 / InvalidPathException——一律反馈，不崩游戏。
            // Covers a missing registry / invalid paths — always surface, never crash the game.
            pendingExportIds = null;
            ed.saveFeedbackText = "§c" + e.getMessage();
            ed.popups.importFeedbackUntil = System.currentTimeMillis() + 3000;
        }
    }

    private void feedback(String key) {
        ed.saveFeedbackText = "§c" + net.minecraft.client.resources.language.I18n.get(key);
        ed.popups.importFeedbackUntil = System.currentTimeMillis() + 3000;
    }

    private void feedbackOk(String text) {
        ed.saveFeedbackText = "§a" + text;
        ed.popups.importFeedbackUntil = System.currentTimeMillis() + 3000;
    }

    // ── 导入（plan §5：新增节点加入，服务端权威）/ import (plan §5: additive nodes,
    // server-authoritative) ──

    /** 已知宿主短方块类型集合（D5 十二条名单单源派生）——文件名前缀解析与列表过滤用。
     *  The known host short-type set (derived single-source from the twelve D5 rosters),
     *  for filename-prefix parsing and list filtering. */
    private static java.util.Set<String> knownShortTypes() {
        var out = new java.util.HashSet<String>();
        for (var a : java.util.List.of(
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.BLUEPRINT,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.PROGRAM_COMPUTER,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.CNC_GEARBOX,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.KINETIC_GAUGE,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.CONTROL_SEAT,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.SENSOR,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.MONITOR,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.RADAR,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.SPEED_PROXY,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.TRANSMISSION,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.AMPLIFIER,
            io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.SPEAKER)) {
            out.add(io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat.shortBlockType(a));
        }
        return out;
    }

    /** 本宿主短方块类型（D5 名单键派生）。/ This host's short block type (from the D5 roster key). */
    private String hostShortType() {
        return io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat
            .shortBlockType(ed.customRosterHost == null ? "" : ed.customRosterHost);
    }

    /** 打开导入对话框：列表 = graphs/ 与旧 exports/ 的合并扫描，按严格同型过滤
     *  （新格式件只留同类型；前缀不认识的按兼容件全宿主可见）。
     *  Opens the import dialog: a merged scan of graphs/ and the legacy exports/, filtered
     *  by strict same-type (new-format files keep only the matching type; unrecognized
     *  prefixes are legacy and visible everywhere). */
    void openImportDialog() {
        ed.popups.showImportDialog = true;
        ed.popups.importScrollOff = 0;
        ed.popups.importFiles = listImportableFiles();
    }

    private java.util.List<Path> listImportableFiles() {
        String hostType = hostShortType();
        var known = knownShortTypes();
        var out = new java.util.ArrayList<Path>();
        for (Path dir : java.util.List.of(graphsDir(), legacyExportsDir())) {
            if (!java.nio.file.Files.isDirectory(dir)) continue;
            try (var s = java.nio.file.Files.list(dir)) {
                s.filter(p -> p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".nbt"))
                    .forEach(p -> {
                        var split = io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat
                            .splitFileName(p.getFileName().toString(), known);
                        // null = 兼容件（无前缀 / 未知前缀）→ 任何宿主可见；否则严格同型。
                        // null = legacy (no / unknown prefix) → visible on every host; else strict same-type.
                        if (split == null || split.blockType().equals(hostType)) out.add(p);
                    });
            } catch (Exception e) {
                GraphEditor.LOGGER.warn("Failed to list import files: {}", e.getMessage());
            }
        }
        out.sort(java.util.Comparator.comparing(p -> p.getFileName().toString()));
        return out;
    }

    /** 执行导入（对话框点行）：单次解析 → 严格同型（文件内类型戳，改文件名绕不过）→
     *  预验证（与服务端同一判据的客户端快路径）→ 原文件字节经 Blob 分片先行上传 →
     *  {@link io.github.y15173334444.create_schematic_compute.network.GraphImportPacket} 引用包。
     *  本地不做乐观插入（无 pending op，无需回滚记账）；服务端落地后随全量同步收敛。
     *  Runs the import (a dialog row click): one parse → strict same-type (the in-file
     *  stamp; renaming cannot bypass) → pre-validation (the client fast path of the same
     *  criterion) → the raw file bytes upload first as Blob chunks → the
     *  {@code GraphImportPacket} reference. No optimistic local insertion (no pending ops,
     *  no rollback bookkeeping); the server's landing converges via the full sync.
     *  @return 是否已发出请求（用于对话框关闭时机）/ whether the request was sent (the
     *  dialog closes only then). */
    boolean importFile(Path file) {
        try {
            long size = java.nio.file.Files.size(file);
            // Blob 载荷上限（64 × 30KB）：超限直接拒绝，不分片不发包。
            // The blob payload ceiling (64 × 30KB): oversized files are refused outright.
            if (size > io.github.y15173334444.create_schematic_compute.network.BlobDataPacket.MAX_TOTAL_CHUNKS
                    * io.github.y15173334444.create_schematic_compute.network.BlobDataPacket.MAX_CHUNK_SIZE) {
                feedback("gui.create_schematic_compute.files_import_too_large");
                return false;
            }
            var level = Minecraft.getInstance().level;
            var registries = level != null ? level.registryAccess() : null;
            var root = net.minecraft.nbt.NbtIo.readCompressed(file,
                net.minecraft.nbt.NbtAccounter.create(8 * 1024 * 1024));
            var parsed = io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat
                .parseFile(root, registries);
            if (!parsed.legacy() && !parsed.sourceShortType().equals(hostShortType())) {
                feedback("gui.create_schematic_compute.files_import_type_mismatch");
                return false;
            }
            // 预验证（普查面客户端不持有 → null 传空）。
            // Pre-validation (the census plane isn't held client-side → null).
            var admission = io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat
                .validateFragmentAdmission(parsed.fragment(), ed.nodeFilter, ed.customRosterHost,
                    ed.ownerNodeId() >= 0, null);
            if (admission != null) {
                feedback("gui.create_schematic_compute.files_import_admission");
                GraphEditor.LOGGER.debug("Import pre-admission refused: {}", admission);
                return false;
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(file);
            var gpos = ed.host.getBlockPos();
            int blobId = java.util.concurrent.ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
            for (var chunk : io.github.y15173334444.create_schematic_compute.network.BlobDataPacket
                    .fromBytes(gpos, blobId, 0, bytes)) {
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(chunk);
            }
            // 落位锚点 = 视口中心（transX = 屏宽/2 + camX·zoom → 图坐标中心 = −cam）。
            // The drop anchor = the viewport center (transX = screenW/2 + camX·zoom → the
            // graph-space center = −cam).
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new io.github.y15173334444.create_schematic_compute.network.GraphImportPacket(
                    gpos, ed.ownerNodeId(), Math.round(-ed.camX), Math.round(-ed.camY), blobId));
            feedbackOk(net.minecraft.client.resources.language.I18n
                .get("gui.create_schematic_compute.files_import_sent"));
            return true;
        } catch (Exception e) {
            feedback("gui.create_schematic_compute.files_import_failed");
            GraphEditor.LOGGER.debug("Import failed: {}", e.getMessage());
            return false;
        }
    }
}
