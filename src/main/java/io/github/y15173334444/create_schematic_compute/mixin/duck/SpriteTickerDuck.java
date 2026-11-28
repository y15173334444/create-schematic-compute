package io.github.y15173334444.create_schematic_compute.mixin.duck;

/** 给 SpriteContents$Ticker 补「播放开关」：置 false 时 tickAndUpload 跳过 frame 字段
 *  写入，动画帧停在原地（上传等其余逻辑照常）。
 *  Adds a play switch to SpriteContents$Ticker: when false, tickAndUpload skips the
 *  frame field write and the animation freezes in place (upload and the rest carry on). */
public interface SpriteTickerDuck {

    void csc$setPlaying(boolean playing);

    boolean csc$isPlaying();
}
