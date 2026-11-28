package io.github.y15173334444.create_schematic_compute.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.y15173334444.create_schematic_compute.mixin.duck.SpriteTickerDuck;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 悬停播放门控的落点：包住 {@code SpriteContents$Ticker.tickAndUpload} 里对 frame
 * 字段的写入，暂停时不推进帧号（动画停在当前帧，上传等其余逻辑照常）。
 * 处理器用实例方法形式——mixin 合并进目标类后 {@code this} 即 Ticker 实例，全程不引用
 * 该包私有类型；写入由 {@code original.call(value)} 以正确实例完成。
 * remap = false：NeoForge 1.21.1 生产环境即官方映射，无 reobf（仓内 mixin 同口径）。
 * Where the hover-play gate lands: wraps the write to the frame field inside
 * {@code SpriteContents$Ticker.tickAndUpload} — while paused the frame index is never
 * advanced (the animation freezes on the current frame; upload and the rest carry on).
 * The handler is an instance method — once the mixin merges into the target class,
 * {@code this} is the ticker itself, so the package-private type is never referenced;
 * the write happens through {@code original.call(value)} on the right instance.
 * remap = false: NeoForge 1.21.1 ships official mappings at runtime, no reobf
 * (repo-wide mixin convention).
 */
@Mixin(targets = "net.minecraft.client.renderer.texture.SpriteContents$Ticker", remap = false)
public class SpriteContentsTickerMixin implements SpriteTickerDuck {

    @Unique
    private boolean csc$playing = true;

    @WrapOperation(method = "tickAndUpload", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/texture/SpriteContents$Ticker;frame:I",
            opcode = Opcodes.PUTFIELD, remap = false), remap = false)
    private void csc$guardFrame(int value, Operation<Void> original) {
        if (this.csc$playing) {
            original.call(value);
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
