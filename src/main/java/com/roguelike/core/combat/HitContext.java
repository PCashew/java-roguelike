package com.roguelike.core.combat;

/**
 * 命中来源补充上下文（B 内部扩展重载使用，不修改 v1.2 IDamagePipeline 冻结签名）。
 * dimensionalSlash 由成员 C 在【拔刀剑·次元剑气】命中时传入，用于触发火+物【熔火重击】。
 * 用法：{@code pipeline.applyHit(attacker, defender, stats, HitContext.ofDimensionalSlash())}；
 * 普通命中不用传，四参重载 / 三参重载默认等价于 {@link #DEFAULT}。
 */
public record HitContext(boolean dimensionalSlash) {
    public static final HitContext DEFAULT = new HitContext(false);

    /** 次元斩命中。 */
    public static HitContext ofDimensionalSlash() {
        return new HitContext(true);
    }
}
