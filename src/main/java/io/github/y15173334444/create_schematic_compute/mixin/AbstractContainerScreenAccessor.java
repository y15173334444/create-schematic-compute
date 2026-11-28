package io.github.y15173334444.create_schematic_compute.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 取容器屏的 leftPos / topPos（创造横幅要拿网格区的屏幕锚点）。
 *  remap = false：NeoForge 1.21.1 生产环境即官方映射，无 reobf（仓内 mixin 同口径）。
 *  Fetches the container screen's leftPos / topPos (the creative banner needs the
 *  screen-space anchor of the grid area). remap = false: NeoForge 1.21.1 ships official
 *  mappings at runtime, no reobf (repo-wide mixin convention). */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {

    @Accessor(value = "leftPos", remap = false)
    int csc$getLeftPos();

    @Accessor(value = "topPos", remap = false)
    int csc$getTopPos();
}
