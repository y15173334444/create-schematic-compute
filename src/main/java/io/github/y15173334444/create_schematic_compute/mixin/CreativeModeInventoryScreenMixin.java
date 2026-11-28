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

/**
 * 创造横幅的绘制挂点：创造屏渲染尾部（网格内容与标签都画完后）若当前 tab 是自家 tab，
 * 把横幅 sprite 与标题标签画进网格第 0 行的垫行空位（见 {@link ItemPickerMenuMixin}）。
 * The creative banner's draw hook: at the tail of the creative screen's render — after
 * grid contents and labels — and only when our tab is selected, the banner sprite and
 * its title label are drawn into the padded empty row at grid row 0 (see
 * {@link ItemPickerMenuMixin}).
 */
@Mixin(CreativeModeInventoryScreen.class)
public class CreativeModeInventoryScreenMixin {

    @Shadow(remap = false)
    private static CreativeModeTab selectedTab;

    @Inject(method = "render", at = @At("TAIL"), remap = false)
    private void csc$renderBanner(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (selectedTab == CreativeTabBanner.tab()) {
            CreativeTabBanner.renderBanner((CreativeModeInventoryScreen) (Object) this, guiGraphics, mouseX, mouseY);
        }
    }
}
