package io.github.y15173334444.create_schematic_compute.mixin;

import io.github.y15173334444.create_schematic_compute.client.CreativeTabBanner;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 在物品格之后、提示框之前绘制横幅。 / Draw after the slots and before the tooltips. */
@Mixin(CreativeModeInventoryScreen.class)
public class CreativeModeInventoryScreenMixin {
    @Shadow(remap = false)
    private static CreativeModeTab selectedTab;

    @Inject(method = "render", remap = false, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/gui/screens/inventory/EffectRenderingInventoryScreen;render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
    private void csc$renderBanners(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (selectedTab == CreativeTabBanner.tab()) {
            var screen = (CreativeModeInventoryScreen) (Object) this;
            ((CreativeTabBanner.Holder) screen.getMenu()).csc$banners().render(screen, graphics, mouseX, mouseY);
        }
    }

    @Inject(method = "removed", at = @At("HEAD"), remap = false)
    private void csc$stopBanners(CallbackInfo ci) {
        if (selectedTab == CreativeTabBanner.tab()) {
            var screen = (CreativeModeInventoryScreen) (Object) this;
            ((CreativeTabBanner.Holder) screen.getMenu()).csc$banners().stop();
        }
    }
}
