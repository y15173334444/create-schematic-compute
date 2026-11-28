package io.github.y15173334444.create_schematic_compute.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.mixin.AbstractContainerScreenAccessor;
import io.github.y15173334444.create_schematic_compute.mixin.duck.SpriteContentsDuck;
import io.github.y15173334444.create_schematic_compute.mixin.duck.SpriteTickerDuck;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.texture.SpriteTicker;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

/**
 * 创造物品栏顶部的模组横幅（机制对齐 Create: Aeronautics / Simulated 的
 * creative_tab_sections，简化到单 section）：
 * <ul>
 *   <li>地皮 —— {@link io.github.y15173334444.create_schematic_compute.mixin.ItemPickerMenuMixin}
 *       在自家 tab 的物品列表顶部垫一整行 {@link ItemStack#EMPTY}（9 格 = 162px = 一整行宽）；</li>
 *   <li>绘制 —— 创造屏渲染尾部把 GUI 图集动画 sprite（{@code textures/gui/sprites/banner.png}：
 *       用户在 Blockbench 绘制的像素字标题图「CREATE / SCHEMATIC-COMPUTE」居中作图中的节点，
 *       两侧按图上采样配色画节点与金/蓝连线，数据脉冲沿连线流动（左入流→左节点→图标；
 *       图标→右节点双线→流出边缘），12 帧 × 162×18 + mcmeta；源图与合成脚本在
 *       {@code assets-src/creative_tab_banner/}）blit 进空行，跟滚动行号对齐；</li>
 *   <li>悬停播放 —— 横幅不在鼠标矩形内时冻结帧动画（脉冲停在当前帧）；动画面纯资产侧，
 *       换贴图无需动代码；</li>
 * </ul>
 * 标题已画进贴图本体，初版的 drawAuraText 标题标签 overlay 随贴图替换退役。
 * 不注册假物品、不污染搜索与掉落；非自家 tab（含搜索态）零介入。
 *
 * The mod banner at the top of the creative tab (mechanism follows Create: Aeronautics /
 * Simulated's creative_tab_sections, reduced to a single section):
 * <ul>
 *   <li>Ground — {@link io.github.y15173334444.create_schematic_compute.mixin.ItemPickerMenuMixin}
 *       pads one full empty row ({@link ItemStack#EMPTY}, 9 slots = 162px = one row wide)
 *       onto the top of our tab's item list;</li>
 *   <li>Draw — at the tail of the creative screen's render, the animated GUI-atlas sprite
 *       ({@code textures/gui/sprites/banner.png}: the user-drawn pixel-letter title art
 *       "CREATE / SCHEMATIC-COMPUTE" centered as a node in the graph, with same-palette
 *       nodes and gold/blue wires on both sides — pulses flow in from the left edge,
 *       through a node, into the art, and out through a two-wire node off the right edge;
 *       12 frames × 162×18 + mcmeta; source + compose script under
 *       {@code assets-src/creative_tab_banner/}) is blitted into that empty row,
 *       aligned with the scrolled row;</li>
 *   <li>Hover-play — the frame animation freezes while the cursor is off the banner
 *       (pulses stop on the current frame); the animation face is asset-only, so art
 *       swaps never touch code.</li>
 * </ul>
 * The title lives in the art itself, so the initial drawAuraText title-label overlay
 * retired with this art swap. No fake items are registered, so search and drops stay
 * clean; other tabs (search included) are untouched.
 */
public final class CreativeTabBanner {

    /** 横幅 sprite（GUI 图集动画：图标 + 节点连线，12 帧 + mcmeta）/ banner sprite (GUI-atlas animated: art + node wires, 12 frames + mcmeta) */
    public static final ResourceLocation SPRITE = ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "banner");

    /** 一整行 9 格、每格 18px / one row of 9 slots, 18px per slot */
    private static final int ROW_SLOTS = 9;
    private static final int SLOT_PX = 18;
    private static final int BANNER_W = ROW_SLOTS * SLOT_PX;
    /** 创造网格可见 6 行 / the creative grid shows 6 rows */
    private static final int VISIBLE_ROWS = 6;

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

    /** 渲染横幅本体（坐标 = 网格区原点，与原版槽位画法同锚）。
     *  Renders the banner (anchored at the grid area's origin, same anchor as vanilla
     *  slot drawing). */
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

        RenderSystem.disableDepthTest();
    }

    /** 悬停门控：置原版 Ticker 的 playing 开关（sprite 无动画即无 Ticker，空操作；Ticker 以
     *  公开的 SpriteTicker 接口持有，包私有的 SpriteContents$Ticker 不出 mixin 层）。
     *  Hover gate: flips the vanilla ticker's play switch (no-op when the sprite has no
     *  ticker; held as the public SpriteTicker interface — the package-private
     *  SpriteContents$Ticker never leaves the mixin layer). */
    private static void setPlaying(boolean playing) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getGuiSprites().getSprite(SPRITE);
        SpriteTicker ticker = ((SpriteContentsDuck) sprite.contents()).csc$getTicker();
        if (ticker instanceof SpriteTickerDuck duck) {
            duck.csc$setPlaying(playing);
        }
    }
}
