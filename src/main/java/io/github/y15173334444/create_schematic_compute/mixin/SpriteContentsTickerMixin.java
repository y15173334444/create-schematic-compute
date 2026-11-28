package io.github.y15173334444.create_schematic_compute.mixin;

import io.github.y15173334444.create_schematic_compute.duck.SpriteTickerDuck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 悬停播放门控的落点：暂停时整个 {@code tickAndUpload} 直接跳过——帧号不推进、插值帧
 * 不上传。停住的帧区域本就只会重传同一帧，跳过与「只拦 frame 写入」在画面上完全等价，
 * 还省掉每次 tick 的无谓上传；{@code this} 即合并后的 Ticker 实例，全程不引用该包私有
 * 类型。<b>不用 {@code @WrapOperation} 包 {@code frame} 写入</b>：MixinExtras 要求字段写
 * 处理器显式捕获 owner 实例（首参必须是 {@code SpriteContents$Ticker}），而该类包私有
 * 不可引用——{@code Injector.validateParams} 当场拒掉 {@code (int, Operation)} 签名，
 * 渲染线程带未捕获异常死在资源重载里、窗口永久冻结（2026-11-28 实机实证）。
 * remap = false：NeoForge 1.21.1 生产环境即官方映射，无 reobf（仓内 mixin 同口径）。
 * Where the hover-play gate lands: while paused the whole {@code tickAndUpload} is skipped
 * — the frame index never advances and no interpolated frame is uploaded. A frozen frame's
 * region would only re-upload the identical frame, so skipping is visually identical to
 * gating just the frame write and saves the per-tick upload; {@code this} is the merged
 * ticker itself, so the package-private type is never referenced. <b>Not a
 * {@code @WrapOperation} over the {@code frame} write</b>: MixinExtras requires field-write
 * handlers to capture the owner instance explicitly (first parameter must be
 * {@code SpriteContents$Ticker}), which is package-private and unreferencable —
 * {@code Injector.validateParams} rejects the {@code (int, Operation)} shape outright and
 * the render thread died uncaught mid resource-reload, freezing the window forever
 * (live-verified 2026-11-28).
 * remap = false: NeoForge 1.21.1 ships official mappings at runtime, no reobf
 * (repo-wide mixin convention).
 */
@Mixin(targets = "net.minecraft.client.renderer.texture.SpriteContents$Ticker", remap = false)
public class SpriteContentsTickerMixin implements SpriteTickerDuck {

    @Unique
    private boolean csc$playing = true;

    @Inject(method = "tickAndUpload", at = @At("HEAD"), cancellable = true)
    private void csc$skipTickWhenPaused(int x, int y, CallbackInfo ci) {
        if (!this.csc$playing) {
            ci.cancel();
        }
    }

    @Override
    public void csc$setPlaying(boolean playing) {
        this.csc$playing = playing;
    }

    @Override
    public boolean csc$isPlaying() {
        return this.csc$playing;
    }
}
