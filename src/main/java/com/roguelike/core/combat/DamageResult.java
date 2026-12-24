package com.roguelike.core.combat;

/**
 * 单次命中复合飘字与结算结果包（Composite Popup）。
 * 保证单次命中只扣一次血、只生成一个飘字实例。
 */
public record DamageResult(
    int totalDamage,              // 最终合并扣除的总生命值
    int physicalPart,             // 物理伤害段数值（前端渲染主白字）
    int slot0ElementPart,         // 主刻印属性伤害数值（前端渲染对应属性彩字）
    int slot1ElementPart,         // 副刻印属性伤害数值
    boolean isCritical,           // 是否暴击（由火+电【等离子超载】必然暴击触发）
    boolean triggeredTremorBreak, // 是否触发了电系【震颤】破招打断
    boolean triggeredExecution    // 是否触发了物理【2.5x 处决斩杀】
) {
    /** 无伤害结果（目标已死亡/未命中时返回，不扣血）。 */
    public static DamageResult zero() {
        return new DamageResult(0, 0, 0, 0, false, false, false);
    }
}
