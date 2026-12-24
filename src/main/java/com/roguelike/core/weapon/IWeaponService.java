package com.roguelike.core.weapon;

import com.roguelike.core.combat.BakedWeaponStats;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.entity.ICombatTarget;
import com.roguelike.core.skill.ManaSnapshot;
import com.roguelike.core.strategy.StrategyApplication;
import com.roguelike.core.strategy.StrategyPreparation;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

/**
 * 成员 C 对外的完整服务门面：在冻结的 {@link IWeaponController} 之上提供任务书
 * C-1 ~ C-7 新增接口，以及 C 模块闭环所需的只读查询/帧驱动入口。
 *
 * <p>成员 D 只通过本接口查询刻印/面板、预览与提交强化、准备策略批次；
 * 成员 A 通过本接口回调受击、命中与每帧 tick；成员 B 通过本接口读取真实武器状态
 * 来重建自己的预烘培缓存。</p>
 */
public interface IWeaponService extends IWeaponController {

    // ------------------------------------------------------------------
    // 任务书 C-1 ~ C-7
    // ------------------------------------------------------------------

    /**
     * C-1 查询指定武器真实刻印。
     *
     * @param kind      SWORD / BOW
     * @param slotIndex 0 主槽、1 副槽
     * @return 空槽返回 null
     */
    ElementType getInscription(WeaponKind kind, int slotIndex);

    /**
     * C-3 查询指定武器当前四维面板（只读）。
     */
    WeaponPanel getWeaponPanel(WeaponKind kind);

    /**
     * 列出指定武器的铁匠铺强化项及当前等级（给 D 渲染购物车/价格用）。
     */
    List<UpgradeOptionView> listUpgradeOptions(WeaponKind kind);

    /**
     * C-4 整单强化预览：校验全部请求并计算强化后四维，不修改真实武器。
     */
    UpgradePreview previewUpgrades(WeaponKind kind, List<UpgradeRequest> requests);

    /**
     * C-5 原子提交整单强化：全部合法才提交，任意失败则保持原样。
     * 该方法不负责扣金币。
     */
    boolean applyUpgrades(WeaponKind kind, List<UpgradeRequest> requests);

    /**
     * C-6 准备 C 负责的武器策略批次。准备阶段不修改真实武器，也不发刻印通知。
     */
    StrategyPreparation prepareStrategyBatch(List<StrategyApplication> selections);

    /**
     * C-7 按指定小数恢复法力并受最大法力约束。
     *
     * <p>仅当团队确认 C 是法力唯一维护者时使用；若 A 已维护真实法力，
     * 应通过 A 的适配器实现 {@link com.roguelike.core.skill.ManaLedger}，
     * 本方法仍委托给同一账本，不另存余额。</p>
     */
    void restoreMana(BigDecimal amount);

    // ------------------------------------------------------------------
    // C 模块运行期扩展（建议随 C 接口一起冻结）
    // ------------------------------------------------------------------

    /**
     * 每逻辑帧调用：推进 0.35s 抵挡窗口、5s 冷却与自然回蓝；窗口结束时释放融合技。
     */
    void tick(double deltaSeconds);

    /**
     * 装配刻印变化通知：只有真实刻印发生改变时才回调，失败/无变化/批次内部修改不回调。
     */
    void setInscriptionChangeListener(Consumer<WeaponKind> listener);

    /** 注入 A 的动作事件接收器（生成弹道/扇形/障壁/护盾）。 */
    void setActionSink(WeaponActionSink sink);

    /** 注入 B 的烘焙策略（系数、削防削抗、激活联动由 B 计算）。 */
    void setBakePolicy(WeaponBakePolicy policy);

    /** 导出指定武器的真实状态投影（供 B 重建缓存）。 */
    BakedWeaponStats exportBakedStats(WeaponKind kind);

    /** 法力只读快照（供 A 组装 PlayerResourceSnapshot）。 */
    ManaSnapshot getManaSnapshot();

    /**
     * 奥术箭命中回调的显式版本：即使玩家在弹道飞行中切回剑，也能正确按来源回蓝。
     * A 对奥术箭应优先调用本方法。
     */
    void onArcaneArrowHitTarget(ICombatTarget target);

    /**
     * 奥术障壁命中至少一个敌人时由 A 调用；每次障壁最多触发一次 25% 最大法力回复。
     */
    void onArcaneBarrierHitEnemy();

    /** 当前是否满足左键发射条件（剑/物理弓恒为 true；奥术弓需有刻印且蓝够）。 */
    boolean canPerformPrimaryAttack();

    /** 上一次左键普攻结果。 */
    PrimaryAttackOutcome getLastPrimaryAttackOutcome();

    boolean isBlocking();

    double getBlockTimeRemaining();

    double getBlockCooldownRemaining();

    boolean isBlockSucceeded();
}
