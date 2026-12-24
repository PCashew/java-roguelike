package com.roguelike.core.combat;

import com.roguelike.core.common.SynergyType;
import com.roguelike.core.entity.ICombatTarget;
import com.roguelike.core.weapon.WeaponKind;
import java.util.Set;

/** 伤害结算管线接口（成员 B 实现，供成员 A 碰撞检测与成员 C 武器命中调用）。 */
public interface IDamagePipeline {
    /**
     * 当策略批次全部成功、铁匠铺强化成功或刻印与联动状态同步完成后调用，刷新预烘培缓存。
     * 不得在批次准备、应用或回滚中途调用。
     */
    void rebuildBakedStats();

    /**
     * 任务书 B-4：同步指定武器当前生效的联动集合。
     * 联动“拥有”由 D 全局记录；本方法只接收某把武器按自身刻印配对后实际激活的子集，
     * 仅更新战斗效果源数据，不刷新缓存；需随后调用 {@link #rebuildBakedStats()} 才会进入战斗快照。
     */
    void syncActiveSynergies(WeaponKind kind, Set<SynergyType> activeSynergies);

    /**
     * 标准三步结算 + 同质乘区合并批处理。
     * Step 1: 优先执行目标削防(def>=0)与削抗(res>=-50)
     * Step 2: 合并结算物理减防区 (先减防后乘倍率)
     * Step 3: 合并结算元素抗性区 (同属元素只做 1 次抗性乘法)
     */
    DamageResult applyHit(ICombatTarget attacker, ICombatTarget defender, BakedWeaponStats stats);
}
