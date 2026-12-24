package com.roguelike.core.weapon;

import com.roguelike.core.combat.BakedWeaponStats;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.entity.ICombatTarget;

/**
 * 成员 C 的原始冻结接口（v1.2 总纲，保持签名不变）。
 *
 * <p>任务书 C-1 ~ C-7 的新增方法放在 {@link IWeaponService} 扩展接口中，
 * 不修改本冻结接口；{@link WeaponController} 同时实现两者。</p>
 */
public interface IWeaponController {
    WeaponKind getCurrentWeapon();

    void switchWeapon();

    /** 铁匠铺激活唯一专精改装（剑->拔刀次元剑气；弓->奥术法弓）。 */
    void unlockEvolution(WeaponKind kind);

    boolean isEvolved(WeaponKind kind);

    /**
     * 镶嵌主/副刻印（slotIndex 仅限 0 或 1）。
     * 内部强制校验同属性互斥：槽 0 与槽 1 严禁为同一 ElementType。
     * element 为 null 表示清空该槽。
     */
    boolean equipInscription(WeaponKind kind, int slotIndex, ElementType element);

    /** 左键普攻触发（奥术法弓会扣蓝并发射纯刻印属性箭）。 */
    void performPrimaryAttack(double targetX, double targetY);

    /**
     * 右键技能触发：【前 0.35 秒武器抵挡 + 紧接释放改装融合技】。
     * 状态推进由 {@link IWeaponService#tick(double)} 驱动。
     */
    void performRightClickBlockAndSkill(double targetX, double targetY);

    /**
     * 当玩家受击时由成员 A 优先询问：
     * 若正处于 0.35s 抵挡窗口内且非地面已存在的持续毒雾/火海，免除本次伤害、
     * 阻止衍生场地，并标记本次抵挡成功。
     */
    boolean tryInterceptIncomingHit(boolean isGroundPersistentHazard);

    /** 奥术法弓命中怪物或可摧毁障碍物时的旧回调。 */
    void onProjectileHitTarget(ICombatTarget target);

    /** 进入商店/篝火房间时直接回满。 */
    void restoreFullMana();

    /** 导出当前武器的预烘培面板数据供成员 B 结算。 */
    BakedWeaponStats exportBakedStats();
}
