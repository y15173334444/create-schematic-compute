package io.github.y15173334444.create_schematic_compute.mixin;

import io.github.y15173334444.create_schematic_compute.client.CreativeTabBanner;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 创造横幅的“地皮”挂点：原版每次滚动/刷新都会走 {@code ItemPickerMenu.scrollTo}
 * 重建网格内容，在其 HEAD 处对自家 tab 的物品列表顶部垫出一整行空格（9 × ItemStack.EMPTY）
 * 供横幅绘制，并顺手记录滚动行号（getRowIndexForScroll 与原版同一口径，横幅才能跟手滚动）。
 * 非自家 tab（含全局搜索 tab）一律不动，对原版与其他模组零影响。
 * The creative banner's "ground" hook: vanilla rebuilds the grid through
 * {@code ItemPickerMenu.scrollTo} on every scroll/refresh; at HEAD we prepend one full
 * empty row (9 × ItemStack.EMPTY) to our tab's item list for the banner to draw over,
 * and record the scrolled row via getRowIndexForScroll (same math as vanilla, so the
 * banner tracks the scroll). Other tabs — including the global search tab — are left
 * untouched, so vanilla and other mods see zero impact.
 */
@Mixin(CreativeModeInventoryScreen.ItemPickerMenu.class)
public abstract class ItemPickerMenuMixin {

    @Shadow(remap = false)
    public NonNullList<ItemStack> items;

    @Shadow(remap = false)
    protected abstract int getRowIndexForScroll(float f);

    @Inject(method = "scrollTo", at = @At("HEAD"), remap = false)
    private void csc$padBannerRow(float scroll, CallbackInfo ci) {
        if (CreativeModeInventoryScreenAccessor.csc$getSelectedTab() == CreativeTabBanner.tab()) {
            CreativeTabBanner.padMenuItems(this.items);
            CreativeTabBanner.CURRENT_ROW = this.getRowIndexForScroll(scroll);
        }
    }
}
