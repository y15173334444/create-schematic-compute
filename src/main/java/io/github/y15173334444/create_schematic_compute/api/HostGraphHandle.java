package io.github.y15173334444.create_schematic_compute.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;

/**
 * {@link HostGraphs#bind} 返回的引擎句柄。宿主方块实体通过此句柄转发每个 tick、
 * NBT 读写和生命周期事件，无需直接操作图域对象。
 * <p>The engine handle returned by {@link HostGraphs#bind}. The host block entity
 * forwards ticks, NBT reads and writes, and lifecycle events through this handle
 * without accessing graph objects directly.</p>
 *
 * <p>使用原版同步流程时，在 {@code getUpdateTag(r)} 中创建 {@code CompoundTag tag}，
 * 调用 {@code handle.save(tag, r, false)} 写入完整数据，再返回 {@code tag}。
 * {@code getUpdatePacket()} 返回 {@code ClientboundBlockEntityDataPacket.create(this)}，
 * {@code handleUpdateTag(tag, r)} 调用 {@code handle.load(tag, r)}。继承 Create 方块实体的
 * 宿主在 {@code write} 中向 {@link #save} 传递原有的 {@code clientPacket} 标志，
 * 在 {@code read} 中调用 {@link #load}。</p>
 * <p>For vanilla sync, create a {@code CompoundTag tag} in {@code getUpdateTag(r)}, call
 * {@code handle.save(tag, r, false)} to write the full data, then return {@code tag}.
 * Return {@code ClientboundBlockEntityDataPacket.create(this)} from {@code getUpdatePacket()}
 * and call {@code handle.load(tag, r)} in {@code handleUpdateTag(tag, r)}. Hosts extending
 * Create block entities pass the original {@code clientPacket} flag from {@code write}
 * to {@link #save} and call {@link #load} from {@code read}.</p>
 */
public interface HostGraphHandle {

    /** 每 tick 推进（BE 的 tick() 转发位；Create 系宿主先调自己的 super.tick()）。
     *  Per-tick advancement (forward from the BE's tick(); Create hosts call their own
     *  super.tick() first). */
    void tick();

    /**
     * 将宿主状态写入调用方提供的 NBT。完整数据包含图、图代际、运行标志和运行时状态。
     * <p>Writes host state into the supplied NBT tag. A full write includes the graph,
     * its generation, the running flag and the runtime state.</p>
     *
     * @param tag 接收宿主数据的标签 / destination tag for the host data
     * @param registries 序列化图时使用的注册表查询器 / registry lookup used to serialize the graph
     * @param clientPacket 为 {@code false} 时写入完整数据。为 {@code true} 时，只有待执行全量同步才写入
     *                     完整数据，其余情况仅写入 {@code running}
     *                     / {@code false} for a full write. With {@code true}, only {@code running}
     *                     is written unless a full sync is pending
     */
    void save(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket);

    /**
     * 从存档或同步包恢复宿主状态。引擎负责保护客户端正在进行的编辑。
     * 只含 {@code running} 的更新保留当前图和运行时状态。
     * <p>Restores host state from saved data or a sync packet. The engine protects ongoing
     * client edits. An update containing only {@code running} preserves the current graph
     * and runtime state.</p>
     *
     * @param tag 包含宿主数据的源标签 / source tag containing the host data
     * @param registries 反序列化图时使用的注册表查询器 / registry lookup used to deserialize the graph
     */
    void load(CompoundTag tag, HolderLookup.Provider registries);

    /** BE 加入世界（onLoad 转发位）。The BE joined the world (forward from onLoad). */
    void onHostLoad();

    /** 区块休眠（onChunkUnloaded 转发位）。The chunk went dormant (forward from
     *  onChunkUnloaded). */
    void onHostChunkUnloaded();

    /** BE 拆除/替换（remove 或 setRemoved 转发位；顺带注销适配器登记与编辑会话）。
     *  The BE was broken/replaced (forward from remove or setRemoved; also deregisters
     *  the adapter mapping and the edit session). */
    void onHostRemoved();

    /** 停机收尾（{@link HostGraphBehavior#stopBody} 的默认实现走这里）。
     *  The stop epilogue (the default {@link HostGraphBehavior#stopBody} rides this). */
    void stopRunning();
}
