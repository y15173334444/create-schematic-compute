package io.github.y15173334444.create_schematic_compute.graph;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

public record GraphOp(
    OpType type,
    BlockPos graphPos,
    int ownerNodeId,
    int targetNodeId,
    int tempId,
    NodeType nodeType,
    float x, float y,
    int fromId, int fromPin, int toId, int toPin,
    int paramIndex, float paramValue,
    String stringValue,
    int colorBg, int colorBorder, int colorText,
    int sortB,
    List<String> bands,
    int keyIndex,
    int imageFrameIndex,
    int hotbarSlot,
    ItemStack itemStack,    // 仅 SET_HOTBAR_ITEM 读取；其余 op 传 null（工厂不得用 ItemStack.EMPTY —— 其 <clinit> 需注册表引导，纯 JUnit 构造不了）/ only read by SET_HOTBAR_ITEM; all other ops pass null (factories must not use ItemStack.EMPTY — its <clinit> needs registry bootstrap, unconstructible in plain JUnit)
    long editVersion,
    UUID actor,
    int blobRefId,          // 非零 → 通过 BlobRegistry 查找大数据 / non-zero → BlobRegistry lookup for large data
    int[] imageData,        // 直接像素数据（替代 Base64 stringValue）/ direct pixel data (replaces Base64 stringValue)
    String customNodeId     // 自定义节点的稳定字符串 id（公开 API 波 1；nodeType=CUSTOM 哨兵时非 null，
                            // 其余 op 一律 null —— 与 itemStack 同款「其余传 null」记录契约）
                            // a custom node's stable string id (public-API wave 1; non-null only when
                            // nodeType is the CUSTOM sentinel, null on every other op — the same
                            // "null otherwise" record contract as itemStack)
) {
    public GraphOp(OpType type, BlockPos graphPos, int ownerNodeId, int targetNodeId, UUID actor) {
        this(type, graphPos, ownerNodeId, targetNodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    public GraphOp(OpType type, BlockPos graphPos, int ownerNodeId, int targetNodeId,
                   NodeType nodeType, float x, float y, long editVersion, UUID actor) {
        this(type, graphPos, ownerNodeId, targetNodeId,
            0, nodeType, x, y, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, 0, null, 0, 0, 0, null, editVersion, actor, 0, null, null);
    }

    /**
     * 向后兼容的 22 参数构造函数，供尚未采用 blobRefId/imageData 的调用方使用。
     * Backward-compatible 22-arg constructor for callers that haven't adopted blobRefId/imageData yet.
     */
    public GraphOp(OpType type, BlockPos graphPos, int ownerNodeId, int targetNodeId,
                   int tempId, NodeType nodeType, float x, float y,
                   int fromId, int fromPin, int toId, int toPin,
                   int paramIndex, float paramValue, String stringValue,
                   int colorBg, int colorBorder, int colorText,
                   int sortB, List<String> bands, int keyIndex, int imageFrameIndex,
                   int hotbarSlot, ItemStack itemStack, long editVersion, UUID actor) {
        this(type, graphPos, ownerNodeId, targetNodeId,
            tempId, nodeType, x, y, fromId, fromPin, toId, toPin,
            paramIndex, paramValue, stringValue,
            colorBg, colorBorder, colorText,
            sortB, bands, keyIndex, imageFrameIndex,
            hotbarSlot, itemStack, editVersion, actor, 0, null, null);
    }

    /**
     * 向后兼容的 28 参构造（customNodeId 加入前的 canonical 形态），供不携带自定义节点
     * id 的调用方（存量测试为主）使用 —— 与 blobRefId/imageData 增补时的 22 参兼容构造
     * 同一款先例。customNodeId 恒 null（记录契约：非自定义 op 线上恒 null）。
     * Backward-compatible 28-arg constructor (the pre-customNodeId canonical shape) for
     * callers carrying no custom-node id — existing tests mainly — the same precedent as
     * the 22-arg constructor added with blobRefId/imageData. customNodeId is always null
     * (record contract: non-custom ops are null on the wire).
     */
    public GraphOp(OpType type, BlockPos graphPos, int ownerNodeId, int targetNodeId,
                   int tempId, NodeType nodeType, float x, float y,
                   int fromId, int fromPin, int toId, int toPin,
                   int paramIndex, float paramValue, String stringValue,
                   int colorBg, int colorBorder, int colorText,
                   int sortB, List<String> bands, int keyIndex, int imageFrameIndex,
                   int hotbarSlot, ItemStack itemStack, long editVersion, UUID actor,
                   int blobRefId, int[] imageData) {
        this(type, graphPos, ownerNodeId, targetNodeId,
            tempId, nodeType, x, y, fromId, fromPin, toId, toPin,
            paramIndex, paramValue, stringValue,
            colorBg, colorBorder, colorText,
            sortB, bands, keyIndex, imageFrameIndex,
            hotbarSlot, itemStack, editVersion, actor, blobRefId, imageData, null);
    }

    /** 自定义节点版建点请求（公开 API 波 1 批 C）：customNodeId 随 op 抵达服务端，
     *  准入门按注册表校验。/ The custom-node add request (wave 1 batch C): customNodeId
     *  rides the op to the server, whose admission gate validates it against the registry. */
    public static GraphOp addNodeRequest(BlockPos pos, int ownerNodeId, int tempId,
                                          NodeType type, String customNodeId, float x, float y, UUID actor) {
        return addNodeRequest(pos, ownerNodeId, tempId, type, customNodeId, x, y, actor, null);
    }

    /** 复制频道节点时随请求发送引脚和订阅名，ID 仍由服务端分配。
     *  A duplicate carries its pins and subscription while the server still assigns the ID. */
    public static GraphOp addNodeRequest(BlockPos pos, int ownerNodeId, int tempId,
                                          NodeType type, String customNodeId, float x, float y, UUID actor,
                                          String channelSnapshot) {
        return new GraphOp(OpType.ADD_NODE_REQUEST, pos, ownerNodeId, 0,
            tempId, type, x, y, 0, 0, 0, 0, 0, 0f,
            channelSnapshot, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, customNodeId);
    }

    public static GraphOp addNodeRequest(BlockPos pos, int ownerNodeId, int tempId,
                                          NodeType type, float x, float y, UUID actor) {
        return addNodeRequest(pos, ownerNodeId, tempId, type, null, x, y, actor);
    }

    /** 从服务端已接受的节点生成协作者操作，不转发请求中的原始快照。
     *  Build the peer update from the accepted server node, never from the raw request snapshot. */
    public GraphOp assignedNode(GraphNode node, long version) {
        String snapshot = stringValue == null ? null : node.channelCopySnapshot();
        return new GraphOp(OpType.ADD_NODE, graphPos, ownerNodeId, node.id,
            node.id, node.type, node.x, node.y, 0, 0, 0, 0, 0, 0f,
            snapshot, 0, 0, 0, 0, null, 0, 0, 0, null, version, actor, 0, null, node.customId);
    }

    public static GraphOp moveNode(BlockPos pos, int ownerNodeId, int nodeId,
                                    float x, float y, UUID actor) {
        return new GraphOp(OpType.MOVE_NODE, pos, ownerNodeId, nodeId,
            0, null, x, y, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    public static GraphOp addConn(BlockPos pos, int ownerNodeId,
                                   int fromId, int fromPin, int toId, int toPin, UUID actor) {
        return addConn(pos, ownerNodeId, fromId, fromPin, toId, toPin, null, null, actor);
    }

    /** ADD_CONN，携带稳定 pinId（v1.2.4+）。pinId 编入 stringValue，协议零扩面。
     *  ADD_CONN carrying stable pinIds (v1.2.4+). Packed into stringValue — no wire change. */
    public static GraphOp addConn(BlockPos pos, int ownerNodeId,
                                   int fromId, int fromPin, int toId, int toPin,
                                   String fromPinId, String toPinId, UUID actor) {
        return new GraphOp(OpType.ADD_CONN, pos, ownerNodeId, 0,
            0, null, 0f, 0f, fromId, fromPin, toId, toPin, 0, 0f,
            packConnPinIds(fromPinId, toPinId), 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    public static GraphOp removeConn(BlockPos pos, int ownerNodeId,
                                      int fromId, int fromPin, int toId, int toPin, UUID actor) {
        return removeConn(pos, ownerNodeId, fromId, fromPin, toId, toPin, null, null, actor);
    }

    /** REMOVE_CONN，携带稳定 pinId（v1.2.4+）。pinId 编入 stringValue，协议零扩面。
     *  REMOVE_CONN carrying stable pinIds (v1.2.4+). Packed into stringValue — no wire change. */
    public static GraphOp removeConn(BlockPos pos, int ownerNodeId,
                                      int fromId, int fromPin, int toId, int toPin,
                                      String fromPinId, String toPinId, UUID actor) {
        return new GraphOp(OpType.REMOVE_CONN, pos, ownerNodeId, 0,
            0, null, 0f, 0f, fromId, fromPin, toId, toPin, 0, 0f,
            packConnPinIds(fromPinId, toPinId), 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /** pinId 打包分隔符（U+0001）。pinId 是变量名/频段名/十进制索引，不会包含它。
     *  PinId pack separator (U+0001). PinIds are var names / band names / decimal indices — never contain it. */
    private static final char CONN_PINID_SEP = 1;

    /** 把连线的稳定 pinId 打进 stringValue（ADD_CONN / REMOVE_CONN 专用）。
     *  两端都为空时返回 null（走整数引脚旧路径）。
     *  Pack a connection's stable pinIds into stringValue (ADD_CONN / REMOVE_CONN only).
     *  Returns null when both ends are null (legacy integer-pin path). */
    public static String packConnPinIds(String fromPinId, String toPinId) {
        if (fromPinId == null && toPinId == null) return null;
        return (fromPinId == null ? "" : fromPinId) + CONN_PINID_SEP + (toPinId == null ? "" : toPinId);
    }

    /** 解析 {@link #packConnPinIds} 的编码。返回 {fromPinId, toPinId}，空串还原为 null；
     *  无编码、分隔符缺失或出现多于一个分隔符（畸形串）返回 null（调用方回落整数引脚）。
     *  Parse {@link #packConnPinIds}. Returns {fromPinId, toPinId} with empty slots as null;
     *  null when absent, missing separator, or more than one separator (malformed — caller
     *  falls back to integer pins). */
    public static String[] parseConnPinIds(String packed) {
        if (packed == null || packed.isEmpty()) return null;
        int sep = packed.indexOf(CONN_PINID_SEP);
        if (sep < 0) return null;
        // 多于一个分隔符 = 畸形串，不把垃圾尾巴当 toPinId / more than one separator = malformed
        if (packed.indexOf(CONN_PINID_SEP, sep + 1) >= 0) return null;
        String f = packed.substring(0, sep);
        String t = packed.substring(sep + 1);
        return new String[]{ f.isEmpty() ? null : f, t.isEmpty() ? null : t };
    }

    /**
     * 服务端拒绝回执：回显被拒 op 的**类型**（打包进 paramIndex —— REJECT 自身的类型无法承载它，
     * 与 pinId 打包 stringValue 同一惯例）、tempId（ADD_NODE_REQUEST 的临时 id）与连线两端。
     * 客户端 REJECT 处理器（GraphRemoteApplier）按类型回滚本地乐观态（连线回滚连线、被拒加点
     * 清挂起队列），并归还待 ACK 计数 —— 静默丢弃会让计数永远挂着，整图同步守卫闩死。
     * Server rejection receipt: echoes the refused op's <b>type</b> (packed into paramIndex —
     * the REJECT's own type cannot carry it, same packing convention as pinIds into stringValue),
     * its tempId (ADD_NODE_REQUEST's temporary id) and the wire ends. The client REJECT handler
     * (GraphRemoteApplier) rolls back the local optimistic state per type — wires roll back as
     * wires, a rejected add clears the pending queue — and returns the pending-ACK count; a
     * silent drop would latch the counter and wedge the full-sync guard.
     * <p>已标记的请求保留请求号（editVersion），并以负 tempId 显式表示无值 —— 丢掉请求号，
     * 旧会话的无值回执就会被当成当前会话的拒绝。 / A tagged request keeps its request ID
     * (editVersion) and marks "no value" with a negative tempId — dropping the ID would let a
     * valueless receipt from a closed session pass as a refusal of the current one.</p>
     */
    public static GraphOp reject(GraphOp refused, UUID actor) {
        return new GraphOp(OpType.REJECT, refused.graphPos(), refused.ownerNodeId(), refused.targetNodeId(),
            refused.editVersion() > 0 ? -1 : refused.tempId(), refused.nodeType(), 0f, 0f, refused.fromId(), refused.fromPin(), refused.toId(), refused.toPin(),
            refused.type().ordinal(), 0f, refused.type() == OpType.ADD_CONN ? refused.stringValue() : null,
            0, 0, 0, 0, null, 0, 0, 0, null, refused.editVersion(), actor);
    }

    /**
     * REJECT 回执（P2-9 未知 op 序号变体）：paramIndex 显式携带**线缆原始序号**而非本端
     * 枚举序 —— 对端（较新版本）可按它自己的枚举定位被拒类型并回滚本地乐观态；本端
     * 无法表达该类型（这正是它被拒的原因），故不能用 {@link #reject(GraphOp, UUID)}。
     * <p>REJECT receipt for unknown op ordinals (P2-9): paramIndex carries the <b>raw wire
     * ordinal</b> instead of a local enum ordinal — the peer (a newer version) can locate the
     * refused type in its own enum and roll back its optimistic state. This side cannot
     * express that type (which is exactly why it was refused), so
     * {@link #reject(GraphOp, UUID)} cannot be used here.</p>
     */
    public static GraphOp rejectUnknownOrdinal(GraphOp refused, int wireOrdinal, UUID actor) {
        return new GraphOp(OpType.REJECT, refused.graphPos(), refused.ownerNodeId(), refused.targetNodeId(),
            refused.tempId(), refused.nodeType(), 0f, 0f, refused.fromId(), refused.fromPin(), refused.toId(), refused.toPin(),
            wireOrdinal, 0f, null, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor);
    }

    public static GraphOp setParam(BlockPos pos, int ownerNodeId, int nodeId,
                                    int paramIdx, float value, UUID actor) {
        return setParam(pos, ownerNodeId, nodeId, paramIdx, value, null, actor);
    }

    /**
     * SET_PARAM，可携带输入框草稿原文（{@code stringValue}）。
     * <p>数值权威仍走 {@code paramValue}；{@code draftText} 只驱动对端 EditBox 显示，
     * 使协作方看到的字符串与正在输入的完全一致（含清空 / 未完成输入）。{@code null} = 无草稿，
     * 对端回退 {@code ff3(paramValue)}。</p>
     * SET_PARAM with optional raw EditBox draft text ({@code stringValue}).
     * The authoritative number stays in {@code paramValue}; {@code draftText} only drives
     * the peer's box display so collaborators see the exact in-progress string (including
     * empty / partial input). {@code null} = no draft, peer falls back to {@code ff3(paramValue)}.
     */
    public static GraphOp setParam(BlockPos pos, int ownerNodeId, int nodeId,
                                    int paramIdx, float value, String draftText, UUID actor) {
        return new GraphOp(OpType.SET_PARAM, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, paramIdx, value,
            draftText, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /** 设置自定义节点的文本控件。 / Assign a custom node's text control. */
    public static GraphOp setCustomText(BlockPos pos, int ownerNodeId, int nodeId,
                                        int paramIdx, String text, UUID actor) {
        return new GraphOp(OpType.SET_CUSTOM_TEXT, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, paramIdx, 0f, text,
            0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor);
    }

    public static GraphOp setFormula(BlockPos pos, int ownerNodeId, int nodeId,
                                      String formula, UUID actor) {
        return new GraphOp(OpType.SET_FORMULA, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            formula, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    public static GraphOp setCommentColors(BlockPos pos, int ownerNodeId, int nodeId,
                                            int bg, int border, int text, UUID actor) {
        return new GraphOp(OpType.SET_COMMENT_COLORS, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            null, bg, border, text, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    public static GraphOp setCommentSize(BlockPos pos, int ownerNodeId, int nodeId,
                                          float w, float h, UUID actor) {
        return new GraphOp(OpType.SET_COMMENT_SIZE, pos, ownerNodeId, nodeId,
            0, null, w, h, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    public static GraphOp setTextColor(BlockPos pos, int ownerNodeId, int nodeId,
                                        int color, UUID actor) {
        return new GraphOp(OpType.SET_TEXT_COLOR, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, color, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    public static GraphOp setBands(BlockPos pos, int ownerNodeId, int nodeId,
                                    java.util.List<String> bands, UUID actor) {
        return new GraphOp(OpType.SET_BANDS, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, 0, bands, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /** 引脚声明载荷类型变更（v1.3.0）：stringValue = PinType 稳定类型码，paramIndex =
     *  引脚/频段槽位（PRIVATE_* 恒 0）。 Declared payload-type change (v1.3.0):
     *  stringValue = the PinType stable code, paramIndex = the pin/band slot
     *  (always 0 for PRIVATE_*). */
    public static GraphOp setPinType(BlockPos pos, int ownerNodeId, int nodeId,
                                     int pin, String typeCode, UUID actor) {
        return new GraphOp(OpType.SET_PIN_TYPE, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, pin, 0f,
            typeCode, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /** 触发器当前态手动切换（GATE / T_FLIPFLOP 编辑区「当前状态」按钮）。自反 op。
     *  Manual toggle of a trigger's current state (the "Current state" row button on
     *  GATE / T_FLIPFLOP). Self-inverse. */
    public static GraphOp toggleCurState(BlockPos pos, int ownerNodeId, int nodeId, UUID actor) {
        return new GraphOp(OpType.TOGGLE_CUR_STATE, pos, ownerNodeId, nodeId, actor);
    }

    /** 设置本图的玩家可见名称（编辑器顶栏；targetNodeId=0 —— 名称属于图，不属于任何节点）。
     *  Set the player-visible graph name (editor top bar; targetNodeId=0 — the name
     *  belongs to the graph, not to any node). */
    public static GraphOp setBlockName(BlockPos pos, int ownerNodeId, String name, UUID actor) {
        return new GraphOp(OpType.SET_BLOCK_NAME, pos, ownerNodeId, 0,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            name, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    public static GraphOp setZOrder(BlockPos pos, int ownerNodeId, int nodeId,
                                     int sortB, UUID actor) {
        return new GraphOp(OpType.SET_ZORDER, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, sortB, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /**
     * 设置显示器布局图层序（layerIndex），供图层重排的定向同步使用。
     * Set the monitor display layer index, for the targeted layer-reorder sync.
     */
    public static GraphOp setLayerIndex(BlockPos pos, int ownerNodeId, int nodeId,
                                         int layer, UUID actor) {
        return new GraphOp(OpType.SET_LAYER_INDEX, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, layer, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    public static GraphOp setDisplayLayout(BlockPos pos, int ownerNodeId, int nodeId,
                                            float lx, float ly, float scale, float rot,
                                            float moveScale, UUID actor) {
        return new GraphOp(OpType.SET_DISPLAY_LAYOUT, pos, ownerNodeId, nodeId,
            0, null, lx, ly, 0, 0, 0, 0, 0, scale,
            null, 0, 0, 0, (int)(moveScale * 10000f), null, (int)(rot * 100f), 0, 0,
            null, 0L, actor, 0, null, null);
    }

    public static GraphOp setHotbarItem(BlockPos pos, int ownerNodeId, int nodeId,
                                         int slot, ItemStack stack, UUID actor) {
        return new GraphOp(OpType.SET_HOTBAR_ITEM, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, 0, null, 0, 0, slot, stack, 0L, actor, 0, null, null);
    }

    /**
     * 直接传输像素数据 — 不再使用 Base64。
     * Direct pixel data transfer — no more Base64.
     */
    public static GraphOp setImagePixels(BlockPos pos, int ownerNodeId, int nodeId,
                                          int frameIndex, int[] pixels, UUID actor) {
        return new GraphOp(OpType.SET_IMAGE_PIXELS, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, frameIndex, 0f,
            null, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, pixels, null);
    }

    /**
     * 曲目写入/替换（plan §3.5 数据面）：blobRefId 指向 {@code BlobRegistry} 里已重组的
     * NBS v5 字节（分片走 {@code BlobDataPacket}，op 只带引用——C2S 单包 32 KB 上限装不下曲目）。
     * Song write/replace (plan §3.5 data plane): blobRefId references NBS v5 bytes reassembled
     * in {@code BlobRegistry} (chunks ride {@code BlobDataPacket}; the op carries only the
     * reference — songs don't fit the 32 KB single-packet C2S cap).
     */
    public static GraphOp setSong(BlockPos pos, int ownerNodeId, int nodeId,
                                  int blobRefId, UUID actor) {
        return new GraphOp(OpType.SET_SONG, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, blobRefId, null, null);
    }

    /**
     * 设置 IMAGE/IMAGE_SEQUENCE 画布尺寸（1..32）。paramIndex=w, keyIndex=h。
     * Set the IMAGE/IMAGE_SEQUENCE canvas size (1..32). paramIndex=w, keyIndex=h.
     */
    public static GraphOp setImageSize(BlockPos pos, int ownerNodeId, int nodeId,
                                        int w, int h, UUID actor) {
        return new GraphOp(OpType.SET_IMAGE_SIZE, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, w, 0f,
            null, 0, 0, 0, 0, null, h, 0, 0, null, 0L, actor, 0, null, null);
    }

    /**
     * 删除 IMAGE_SEQUENCE 帧。paramIndex=frameIndex。服务端保留至少一帧（清空而非删光）。
     * Remove an IMAGE_SEQUENCE frame. paramIndex=frameIndex. The server keeps at least
     * one frame (last frame is cleared rather than removed).
     */
    public static GraphOp removeImageFrame(BlockPos pos, int ownerNodeId, int nodeId,
                                            int frameIndex, UUID actor) {
        return new GraphOp(OpType.REMOVE_IMAGE_FRAME, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, frameIndex, 0f,
            null, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /**
     * 移动 IMAGE_SEQUENCE 帧（重排）。paramIndex=from, keyIndex=to。
     * Move an IMAGE_SEQUENCE frame (reorder). paramIndex=from, keyIndex=to.
     */
    public static GraphOp moveImageFrame(BlockPos pos, int ownerNodeId, int nodeId,
                                          int from, int to, UUID actor) {
        return new GraphOp(OpType.MOVE_IMAGE_FRAME, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, from, 0f,
            null, 0, 0, 0, 0, null, to, 0, 0, null, 0L, actor, 0, null, null);
    }

    /** 添加共享视角书签。 stringValue=name, x=camX, y=camY, paramValue=zoom */
    public static GraphOp addBookmark(BlockPos pos, int ownerNodeId,
                                        String name, float camX, float camY, float zoom, UUID actor) {
        return new GraphOp(OpType.ADD_BOOKMARK, pos, ownerNodeId, 0,
            0, null, camX, camY, 0, 0, 0, 0, 0, zoom,
            name, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /** 移动书签位置。 targetNodeId=fromIndex, paramIndex=toIndex */
    public static GraphOp moveBookmark(BlockPos pos, int ownerNodeId, int fromIdx, int toIdx, UUID actor) {
        return new GraphOp(OpType.MOVE_BOOKMARK, pos, ownerNodeId, fromIdx,
            0, null, 0f, 0f, 0, 0, 0, 0, toIdx, 0f,
            null, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /** 重命名共享视角书签。 targetNodeId=bookmark index, stringValue=new name */
    public static GraphOp renameBookmark(BlockPos pos, int ownerNodeId, int index, String newName, UUID actor) {
        return new GraphOp(OpType.RENAME_BOOKMARK, pos, ownerNodeId, index,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            newName, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /** 删除共享视角书签。 targetNodeId=bookmark index */
    public static GraphOp removeBookmark(BlockPos pos, int ownerNodeId, int index, UUID actor) {
        return new GraphOp(OpType.REMOVE_BOOKMARK, pos, ownerNodeId, index,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /** 全量替换 DEBUG_SIGNAL_GEN 控制点数组。stringValue="x0,y0;x1,y1;..." */
    public static GraphOp setCtrlPoints(BlockPos pos, int ownerNodeId, int nodeId,
                                         float[] ctrlX, float[] ctrlY, UUID actor) {
        var sb = new StringBuilder();
        for (int i = 0; i < ctrlX.length; i++) {
            if (i > 0) sb.append(';');
            sb.append(ctrlX[i]).append(',').append(ctrlY[i]);
        }
        return new GraphOp(OpType.SET_CTRL_POINTS, pos, ownerNodeId, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
            sb.toString(), 0, 0, 0, 0, null, 0, 0, 0, null, 0L, actor, 0, null, null);
    }

    /** 解析 SET_CTRL_POINTS 的 stringValue 为控制点对。返回 [ctrlX[], ctrlY[]] 或 null。
     *  K15 上界：点数超过 {@link #MAX_CTRL_POINTS}（曲线节点实际用量 ≤ 64）返回 null
     *  （执行器按拒绝处理）；stringValue 由 readUtf 的 32 767 字符上限兜底，split 本身有界。
     *  Parse SET_CTRL_POINTS' stringValue into control-point pairs. Returns [ctrlX[], ctrlY[]]
     *  or null. K15 cap: more than {@link #MAX_CTRL_POINTS} pairs (curve nodes actually use
     *  at most 64) yields null (the executor treats it as refused); stringValue is itself
     *  bounded by readUtf's 32 767-char cap, so the split is bounded too. */
    public static final int MAX_CTRL_POINTS = 64;

    public static float[][] parseCtrlPoints(String str) {
        if (str == null || str.isEmpty()) return null;
        try {
            String[] pairs = str.split(";");
            // K15 上界：超限点数视为非法输入（拒绝），不分配超大数组
            // K15 cap: an oversized point count is illegal input (refused), never allocated
            if (pairs.length > MAX_CTRL_POINTS) return null;
            float[] cx = new float[pairs.length];
            float[] cy = new float[pairs.length];
            for (int i = 0; i < pairs.length; i++) {
                String[] xy = pairs[i].split(",");
                if (xy.length < 2) return null;
                cx[i] = Float.parseFloat(xy[0]);
                cy[i] = Float.parseFloat(xy[1]);
            }
            return new float[][]{cx, cy};
        } catch (Exception e) { return null; }
    }
}
