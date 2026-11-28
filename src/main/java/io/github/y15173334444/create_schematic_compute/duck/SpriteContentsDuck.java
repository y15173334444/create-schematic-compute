package io.github.y15173334444.create_schematic_compute.duck;

import net.minecraft.client.renderer.texture.SpriteTicker;

/** duck 接口住在本包而非 {@code mixin.duck}：mixin JSON 声明的 mixin 包内所有类都归
 *  mixin 变换器管——包内类若先于对应 mixin 被应用就遭生产代码直接引用，会被 Mixin 以
 *  「is in a defined mixin package and cannot be referenced directly」拒载（横幅线实机
 *  实证：CreativeTabBanner 在 SpriteContentsMixin 应用前类加载即炸）。duck 是被 mixin
 *  实现的普通接口，本就不必住在 mixin 包里；放在包外则两条加载序都合法。
 *  Duck interfaces live here, not under {@code mixin.duck}: every class inside the mixin
 *  JSON's declared package belongs to the mixin transformer — a package class referenced
 *  directly by production code before its mixin has been applied is refused with
 *  "is in a defined mixin package and cannot be referenced directly" (live-verified on
 *  the banner line: classloading CreativeTabBanner before SpriteContentsMixin applied
 *  crashed the client). A duck is a plain interface implemented by a mixin and never has
 *  to live in the mixin package; outside it, both classload orders are legal. */
public interface SpriteContentsDuck {

    /** 给 SpriteContents 补一条「拿到原版动画 Ticker」的缝隙：createTicker 每个动画
     *  sprite 只调一次，拿到引用后即可从外部暂停/恢复帧推进（见 SpriteContentsTickerMixin）。
     *  统一用公开的 {@link SpriteTicker} 接口持有——SpriteContents$Ticker 是包私有类，
     *  外部包不可引用。
     *  Gives SpriteContents a seam to fetch the vanilla animation ticker: createTicker runs
     *  once per animated sprite, and with the reference in hand frame playback can be
     *  paused/resumed from the outside (see SpriteContentsTickerMixin). Everything holds the
     *  public {@link SpriteTicker} interface on purpose — SpriteContents$Ticker is
     *  package-private and cannot be referenced from our packages. */
    SpriteTicker csc$getTicker();

    void csc$setTicker(SpriteTicker ticker);
}
