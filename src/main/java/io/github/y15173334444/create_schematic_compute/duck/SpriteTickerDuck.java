package io.github.y15173334444.create_schematic_compute.duck;

/** duck 接口住在本包而非 {@code mixin.duck} 的原因见 {@link SpriteContentsDuck} 类注
 *  （mixin 包内类不可被生产代码先于 mixin 应用直接引用）。
 *  Why duck interfaces live here instead of {@code mixin.duck}: see the
 *  {@link SpriteContentsDuck} class doc (mixin-package classes cannot be referenced
 *  directly by production code before their mixin is applied).
 *
 *  给 SpriteContents$Ticker 补「播放开关」：置 false 时 tickAndUpload 跳过 frame 字段
 *  写入，动画帧停在原地（上传等其余逻辑照常）。
 *  Adds a play switch to SpriteContents$Ticker: when false, tickAndUpload skips the
 *  frame field write and the animation freezes in place (upload and the rest carry on). */
public interface SpriteTickerDuck {

    void csc$setPlaying(boolean playing);

    boolean csc$isPlaying();
}
