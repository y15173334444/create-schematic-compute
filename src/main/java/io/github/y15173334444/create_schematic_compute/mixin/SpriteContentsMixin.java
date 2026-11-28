package io.github.y15173334444.create_schematic_compute.mixin;

import io.github.y15173334444.create_schematic_compute.mixin.duck.SpriteContentsDuck;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteTicker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 在原版 {@code SpriteContents.createTicker} 返回时把动画 Ticker 引用存进 duck 字段：
 * 每个 GUI 图集动画 sprite 只建一次 Ticker，存住才能从渲染侧做悬停播放门控。
 * 统一以公开的 {@link SpriteTicker} 接口持有（SpriteContents$Ticker 包私有，不可引用）。
 * remap = false：NeoForge 1.21.1 生产环境即官方映射，无 reobf（仓内 mixin 同口径）。
 * Captures the vanilla animation ticker at the return of
 * {@code SpriteContents.createTicker} into a duck field: the ticker is created once per
 * animated GUI-atlas sprite, and keeping the reference is what lets the render side gate
 * playback on hover. The reference is held as the public {@link SpriteTicker} interface
 * on purpose (SpriteContents$Ticker is package-private). remap = false: NeoForge 1.21.1
 * ships official mappings at runtime, no reobf (repo-wide mixin convention).
 */
@Mixin(SpriteContents.class)
public class SpriteContentsMixin implements SpriteContentsDuck {

    @Unique
    private SpriteTicker csc$ticker;

    @Override
    public SpriteTicker csc$getTicker() {
        return this.csc$ticker;
    }

    @Override
    public void csc$setTicker(SpriteTicker ticker) {
        this.csc$ticker = ticker;
    }

    @Inject(method = "createTicker", at = @At("RETURN"), remap = false)
    private void csc$captureTicker(CallbackInfoReturnable<SpriteTicker> cir) {
        this.csc$setTicker(cir.getReturnValue());
    }
}
