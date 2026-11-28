package io.github.y15173334444.create_schematic_compute.mixin;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读创造屏静态 selectedTab：当前选中的创造 tab。搜索态下原版会把它切到全局搜索 tab，
 *  正好当「非搜索态」守卫用（ItemPickerMenuMixin 只对自家 tab 垫行）。
 *  remap = false：NeoForge 1.21.1 生产环境即官方映射，无 reobf（仓内 mixin 同口径）。
 *  Reads the creative screen's static selectedTab. In search mode the vanilla screen
 *  swaps it to the global search tab, which doubles as the "not searching" guard
 *  (ItemPickerMenuMixin only pads for our own tab). remap = false: NeoForge 1.21.1 ships
 *  official mappings at runtime, no reobf (repo-wide mixin convention). */
@Mixin(CreativeModeInventoryScreen.class)
public interface CreativeModeInventoryScreenAccessor {

    @Accessor(value = "selectedTab", remap = false)
    static CreativeModeTab csc$getSelectedTab() {
        throw new AssertionError();
    }
}
