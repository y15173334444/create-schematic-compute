package io.github.y15173334444.create_schematic_compute.mixin;

import io.github.y15173334444.create_schematic_compute.client.CreativeTabBanner;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 只改 CSC 页的菜单副本。 / Only the menu's copy of the CSC tab receives banner slots. */
@Mixin(CreativeModeInventoryScreen.ItemPickerMenu.class)
public abstract class ItemPickerMenuMixin implements CreativeTabBanner.Holder {
    @Shadow(remap = false)
    public NonNullList<ItemStack> items;

    @Shadow(remap = false)
    protected abstract int getRowIndexForScroll(float f);

    @Unique
    private CreativeTabBanner csc$layout;

    @Override
    public CreativeTabBanner csc$banners() {
        if (csc$layout == null) csc$layout = new CreativeTabBanner();
        return csc$layout;
    }

    // 重载时，原版先按新列表的行数换算滚动比例，之后才调用 scrollTo。
    // On refresh vanilla converts the old row to a fraction of the new list before scrollTo.
    @Inject(method = "getScrollForRowIndex", at = @At("HEAD"), remap = false, cancellable = true)
    private void csc$prepareRefresh(int row, CallbackInfoReturnable<Float> cir) {
        if (CreativeModeInventoryScreenAccessor.csc$getSelectedTab() != CreativeTabBanner.tab()) return;
        csc$banners().prepare(items);
        if (!canScroll()) cir.setReturnValue(0f);
    }

    @Shadow(remap = false)
    public abstract boolean canScroll();

    @Inject(method = "scrollTo", at = @At("HEAD"), remap = false)
    private void csc$prepareSections(float scroll, CallbackInfo ci) {
        if (CreativeModeInventoryScreenAccessor.csc$getSelectedTab() == CreativeTabBanner.tab()) {
            csc$banners().prepare(items);
            csc$banners().scrollTo(getRowIndexForScroll(scroll));
        } else if (csc$layout != null) {
            csc$layout.stop();
        }
    }
}
