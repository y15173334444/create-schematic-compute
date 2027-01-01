package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.creative.CreativeSectionRegistry;
import io.github.y15173334444.create_schematic_compute.duck.SpriteContentsDuck;
import io.github.y15173334444.create_schematic_compute.duck.SpriteTickerDuck;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** 每个创造菜单各自持有排版和滚动位置。 / Each creative menu owns its layout and scroll position. */
public final class CreativeTabBanner {
    public interface Holder {
        CreativeTabBanner csc$banners();
    }

    private static final int SLOT_PX = 18;
    private static final int WIDTH = CreativeTabLayout.COLUMNS * SLOT_PX;
    private static final ResourceLocation GUI_ATLAS = ResourceLocation.withDefaultNamespace("textures/atlas/gui.png");

    private List<CreativeTabLayout.Banner> banners = List.of();
    private int firstRow;
    private SpriteTickerDuck playing;

    public static CreativeModeTab tab() {
        return SchematicCompute.TAB_MAIN.get();
    }

    /** 首次加载和重载后均从静止帧开始。 / Freeze banners on initial atlas stitching and reload. */
    static void onAtlasStitched(TextureAtlas atlas) {
        if (!GUI_ATLAS.equals(atlas.location())) return;
        pause(atlas.getSprite(CreativeSectionRegistry.MAIN_BANNER));
        for (var section : CreativeSectionRegistry.INSTANCE.sections()) {
            pause(atlas.getSprite(section.banner()));
        }
    }

    private static void pause(TextureAtlasSprite sprite) {
        if (((SpriteContentsDuck) sprite.contents()).csc$getTicker() instanceof SpriteTickerDuck ticker) {
            ticker.csc$setPlaying(false);
        }
    }

    /** 仅在原版重新填入真实物品后排版。 / Lay out only a freshly populated copy of the tab. */
    public void prepare(List<ItemStack> items) {
        if (items.isEmpty()) {
            banners = List.of();
        } else if (!items.getFirst().isEmpty()) {
            banners = CreativeTabLayout.arrange(items, ItemStack.EMPTY,
                    stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()), CreativeSectionRegistry.INSTANCE.sections());
        }
    }

    public void scrollTo(int row) {
        firstRow = row;
    }

    public void render(CreativeModeInventoryScreen screen, GuiGraphics graphics, int mouseX, int mouseY) {
        int x = screen.getGuiLeft() + 8;
        int top = screen.getGuiTop() + 17;
        SpriteTickerDuck hovered = null;
        for (int i = 0; i < banners.size(); i++) {
            var banner = banners.get(i);
            if (!banner.visible(firstRow)) continue;
            int y = top + (banner.row() - firstRow) * SLOT_PX;
            graphics.blitSprite(banner.sprite(), x, y, WIDTH, SLOT_PX);
            if (mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + SLOT_PX) {
                var sprite = Minecraft.getInstance().getGuiSprites().getSprite(banner.sprite());
                if (((SpriteContentsDuck) sprite.contents()).csc$getTicker() instanceof SpriteTickerDuck ticker) {
                    hovered = ticker;
                }
            }
        }
        if (playing != hovered) {
            stop();
            playing = hovered;
            if (playing != null) playing.csc$setPlaying(true);
        }
    }

    public void stop() {
        if (playing != null) playing.csc$setPlaying(false);
        playing = null;
    }
}
