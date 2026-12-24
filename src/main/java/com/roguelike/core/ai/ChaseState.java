package com.roguelike.core.ai;

import com.roguelike.core.common.ActionTier;
import com.roguelike.core.entity.EnemyActor;
import com.roguelike.core.entity.PlayerActor;

public class ChaseState implements IEnemyState {
    private final ActionTier attackTier;
    private final double attackRange;

    public ChaseState() { this(ActionTier.TIER_1_NORMAL, 48.0); }
    public ChaseState(ActionTier attackTier, double attackRange) {
        this.attackTier = attackTier;
        this.attackRange = attackRange;
    }

    @Override public void enter(EnemyActor enemy) { enemy.setCharging(false); }

    @Override
    public IEnemyState update(EnemyActor enemy, PlayerActor player, double dt) {
        if (!enemy.isAlive()) return new DeadState();
        if (enemy.isStaggered()) return new StaggeredState();
        if (player == null) return new PatrolState();

        double dx = player.getX() - enemy.getX(), dy = player.getY() - enemy.getY();
        double dist = Math.hypot(dx, dy);
        if (dist <= attackRange) {
            return attackTier.hasSuperArmor() ? new ChargingState(attackTier) : this;
        }
        enemy.setPosition(enemy.getX() + (dx / dist) * enemy.getSpeed() * dt,
                enemy.getY() + (dy / dist) * enemy.getSpeed() * dt);
        return this;
    }

    @Override public void exit(EnemyActor enemy) {}
}