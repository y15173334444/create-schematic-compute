package io.github.y15173334444.create_schematic_compute.client;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.mixin.AbstractContainerScreenAccessor;
import io.github.y15173334444.create_schematic_compute.mixin.duck.SpriteContentsDuck;
import io.github.y15173334444.create_schematic_compute.mixin.duck.SpriteTickerDuck;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.texture.SpriteTicker;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 创造物品栏顶部的模组横幅（机制对齐 Create: Aeronautics / Simulated 的
 * creative_tab_sections，简化到单 section）：
 * <ul>
 *   <li>地皮 —— {@link io.github.y15173334444.create_schematic_compute.mixin.ItemPickerMenuMixin}
 *       在自家 tab 的物品列表顶部垫一整行 {@link ItemStack#EMPTY}（9 格 = 162px = 一整行宽）；</li>
 *   <li>绘制 —— 创造屏渲染尾部把 GUI 图集动画 sprite
 *       （{@code textures/gui/sprites/banner.png} + 同名 mcmeta，12 帧纵向条带）
 *       blit 进空行，跟滚动行号对齐；</li>
 *   <li>悬停播放 —— 横幅不在鼠标矩形内时冻结帧动画；</li>
 *   <li>标题标签 —— 左上角半透明底 + 双色文字（暗层全字带阴影打底、亮层经 scissor 只叠画
 *       文字上半截：上亮下暗浮雕感），文案复用 itemGroup 语言键，中英文自动跟随。</li>
 * </ul>
 * 不注册假物品、不污染搜索与掉落；非自家 tab（含搜索态）零介入。
 *
 * The mod banner at the top of the creative tab (mechanism follows Create: Aeronautics /
 * Simulated's creative_tab_sections, reduced to a single section):
 * <ul>
 *   <li>Ground — {@link io.github.y15173334444.create_schematic_compute.mixin.ItemPickerMenuMixin}
 *       pads one full empty row ({@link ItemStack#EMPTY}, 9 slots = 162px = one row wide)
 *       onto the top of our tab's item list;</li>
 *   <li>Draw — at the tail of the creative screen's render, an animated GUI-atlas sprite
 *       ({@code textures/gui/sprites/banner.png} + its mcmeta, a 12-frame vertical strip)
 *       is blitted into that empty row, aligned with the scrolled row;</li>
 *   <li>Hover-play — the frame animation freezes while the cursor is off the banner;</li>
 *   <li>Title label — translucent backdrop at the top-left + dual-color text (dark layer
 *       drawn first with shadow, light layer re-drawn over the lower half through a
 *       scissor), text reuses the itemGroup lang key so it follows the language.</li>
 * </ul>
 * No fake items are registered, so search and drops stay clean; other tabs (search
 * included) are untouched.
 */
public final class CreativeTabBanner {

    /** 横幅 sprite（GUI 图集动画，尺寸 162×18/帧）/ banner sprite (GUI-atlas animated, 162×18 per frame) */
    public static final ResourceLocation SPRITE = ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "banner");

    /** 一整行 9 格、每格 18px / one row of 9 slots, 18px per slot */
    private static final int ROW_SLOTS = 9;
    private static final int SLOT_PX = 18;
    private static final int BANNER_W = ROW_SLOTS * SLOT_PX;
    /** 创造网格可见 6 行 / the creative grid shows 6 rows */
    private static final int VISIBLE_ROWS = 6;

    /** 标签配色：半透明暖炭底（取主题 inset_bg）/ 亮层 / 暗层 —— 与横幅、图编辑器同一暖色系。
     *  label palette: translucent warm-charcoal backdrop (theme inset_bg) / light / dark —
     *  same warm family as the banner and the graph editor. */
    private static final int LABEL_BG = 0xb41a1814;
    private static final int LABEL_LIGHT = 0xfff2dfc0;
    private static final int LABEL_DARK = 0xffa89678;

    /** 横幅所在网格行（固定第 0 行）对应的可视行，由 ItemPickerMenuMixin 随滚动更新。
     *  Visible row of the banner's grid row (fixed at row 0), updated on scroll by ItemPickerMenuMixin. */
    public static int CURRENT_ROW = 0;

    private CreativeTabBanner() {
    }

    public static CreativeModeTab tab() {
        return SchematicCompute.TAB_MAIN.get();
    }

    /** 顶部垫出一整行空格作横幅地皮。scrollTo 每次滚动都重入，以「首格已空」判定垫过，
     *  保持幂等（displayItems 是原版列表的拷贝时才会重新垫）。
     *  Pads one empty row on top as the banner's ground. scrollTo re-enters on every
     *  scroll step; "first slot already empty" marks it padded and keeps the pad
     *  idempotent (it re-pads only when vanilla hands us a fresh copy of displayItems). */
    public static void padMenuItems(NonNullList<ItemStack> items) {
        if (items.isEmpty() || items.get(0).isEmpty()) return;
        for (int i = 0; i < ROW_SLOTS; i++) {
            items.add(i, ItemStack.EMPTY);
        }
    }

    /** 渲染横幅本体 + 标题标签（坐标 = 网格区原点，与原版槽位画法同锚）。
     *  Renders the banner and its title label (anchored at the grid area's origin,
     *  same anchor as vanilla slot drawing). */
    public static void renderBanner(CreativeModeInventoryScreen screen, GuiGraphics graphics, int mouseX, int mouseY) {
        int row = -CURRENT_ROW; // 横幅固定占网格第 0 行 / the banner lives at grid row 0
        if (row < 0 || row >= VISIBLE_ROWS) return;

        int left = ((AbstractContainerScreenAccessor) screen).csc$getLeftPos() + 8;
        int top = ((AbstractContainerScreenAccessor) screen).csc$getTopPos() + 17;
        int x = left;
        int y = top + row * SLOT_PX;

        RenderSystem.enableDepthTest();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

        boolean hovering = mouseX >= x && mouseX <= x + BANNER_W && mouseY >= y && mouseY <= y + SLOT_PX;
        setPlaying(hovering);

        graphics.blitSprite(SPRITE, x, y, BANNER_W, SLOT_PX);
        drawLabel(graphics, x, y);

        RenderSystem.disableDepthTest();
    }

    /** 左上角标题标签：半透明底条 + 双色文字。宽度随文案自适应。
     *  The top-left title label: translucent backdrop bar + dual-color text, width
     *  follows the text. */
    private static void drawLabel(GuiGraphics graphics, int x, int y) {
        Component text = Component.translatable("itemGroup." + SchematicCompute.MOD_ID);
        int textWidth = Minecraft.getInstance().font.width(text);
        graphics.fill(x + 2, y + 2, x + textWidth + 8, y + SLOT_PX - 2, LABEL_BG);
        drawAuraText(graphics, text, LABEL_DARK, LABEL_LIGHT, x + 5, y + 5);
    }

    /** 双色文字：暗层全字带阴影打底，亮层经 scissor 只叠画文字上半截（GL scissor 原点在
     *  底部，换算回来盖住的是 glyphs 顶部 lineHeight/1.8 一段）—— 得到上亮下暗的浮雕感
     *  （机制移植自 Simulated 的 drawAuraText）。
     *  Dual-color text: the dark layer (with shadow) is drawn whole, then the light layer
     *  is re-drawn through a scissor over only the top of the glyphs (GL scissor origin is
     *  bottom-up; converted back it covers the top lineHeight/1.8 of the glyphs) — an
     *  embossed brighter-top/darker-bottom look (ported from Simulated's drawAuraText). */
    private static void drawAuraText(GuiGraphics graphics, Component text, int colorDark, int colorLight, int x, int y) {
        Font font = Minecraft.getInstance().font;
        Window window = Minecraft.getInstance().getWindow();
        float scale = (float) window.getGuiScale();

        graphics.drawString(font, text, x, y, colorDark, true);

        PoseStack ps = graphics.pose();
        ps.pushPose();
        ps.translate(0, 0, 1);
        Matrix4f pose = ps.last().copy().pose();
        Vector3f position = pose.transformPosition(new Vector3f(x, y, 0));
        Vector3f corner = pose.transformPosition(new Vector3f(x + font.width(text), y + font.lineHeight / 1.8f, 0));

        position.mul(scale);
        corner.mul(scale);
        int height = (int) (corner.y - position.y);
        int width = (int) (corner.x - position.x);
        RenderSystem.enableScissor(
                (int) position.x,
                window.getHeight() - (int) position.y - height,
                width,
                height
        );

        graphics.drawString(font, text, x, y, colorLight, false);

        RenderSystem.disableScissor();

        ps.popPose();
    }

    /** 悬停门控：置原版 Ticker 的 playing 开关（拿不到 Ticker 时为空操作；Ticker 以公开
     *  的 SpriteTicker 接口持有，包私有的 SpriteContents$Ticker 不出 mixin 层）。
     *  Hover gate: flips the vanilla ticker's play switch (no-op when no ticker exists;
     *  held as the public SpriteTicker interface — the package-private
     *  SpriteContents$Ticker never leaves the mixin layer). */
    private static void setPlaying(boolean playing) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getGuiSprites().getSprite(SPRITE);
        SpriteTicker ticker = ((SpriteContentsDuck) sprite.contents()).csc$getTicker();
        if (ticker instanceof SpriteTickerDuck duck) {
            duck.csc$setPlaying(playing);
        }
    }
}
