package com.roguelike.core.element;

/** 目标属性状态的只读快照（供 view、A 的减速 / 瘫痪读取与测试断言）。 */
public record ElementStatusView(
    String targetId,
    int poisonStacks,
    double poisonRemainingSeconds,
    int fireSeeds,
    boolean paralyzed,
    boolean tremorStunned,
    int poisonDefenseShredded,
    boolean dead
) {
    public static ElementStatusView none(String targetId) {
        return new ElementStatusView(targetId, 0, 0.0, 0, false, false, 0, false);
    }

    /** 等离子超载判定：处于麻痹或震颤瘫痪。 */
    public boolean isParalyzedOrStunned() {
        return paralyzed || tremorStunned;
    }
}
