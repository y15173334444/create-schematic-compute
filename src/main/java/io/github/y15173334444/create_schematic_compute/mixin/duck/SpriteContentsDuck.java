package io.github.y15173334444.create_schematic_compute.mixin.duck;

import net.minecraft.client.renderer.texture.SpriteTicker;

/** 给 SpriteContents 补一条「拿到原版动画 Ticker」的缝隙：createTicker 每个动画
 *  sprite 只调一次，拿到引用后即可从外部暂停/恢复帧推进（见 SpriteContentsTickerMixin）。
 *  统一用公开的 {@link SpriteTicker} 接口持有——SpriteContents$Ticker 是包私有类，
 *  外部包不可引用。
 *  Gives SpriteContents a seam to fetch the vanilla animation ticker: createTicker runs
 *  once per animated sprite, and with the reference in hand frame playback can be
 *  paused/resumed from the outside (see SpriteContentsTickerMixin). Everything holds the
 *  public {@link SpriteTicker} interface on purpose — SpriteContents$Ticker is
 *  package-private and cannot be referenced from our packages. */
public interface SpriteContentsDuck {

    SpriteTicker csc$getTicker();

    void csc$setTicker(SpriteTicker ticker);
}
