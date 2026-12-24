package com.roguelike.core.ai;

import com.roguelike.core.common.ActionTier;
import com.roguelike.core.entity.EnemyActor;
import com.roguelike.core.entity.PlayerActor;

public class ChargingState implements IEnemyState {
    private final ActionTier tier;
    private double elapsed = 0.0;

    public ChargingState(ActionTier tier) { this.tier = tier; }

    @Override
    public void enter(EnemyActor enemy) {
        enemy.setCurrentActionTier(tier);
        enemy.setCharging(true);
    }

    @Override
    public IEnemyState update(EnemyActor enemy, PlayerActor player, double dt) {
        if (!enemy.isAlive()) return new DeadState();
        if (enemy.isStaggered()) return new StaggeredState(); // 震颤满槽强制打断 2/3 类蓄力
        elapsed += dt;
        if (elapsed >= tier.getChargeDuration()) {
            return new ChaseState(tier, 52.0); // 蓄力完成，切回追击
        }
        return this;
    }

    @Override
    public void exit(EnemyActor enemy) {
        enemy.setCharging(false);
        enemy.setCurrentActionTier(ActionTier.TIER_1_NORMAL);
    }
}