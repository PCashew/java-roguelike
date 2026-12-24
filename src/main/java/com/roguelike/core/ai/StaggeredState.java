package com.roguelike.core.ai;

import com.roguelike.core.entity.EnemyActor;
import com.roguelike.core.entity.PlayerActor;

public class StaggeredState implements IEnemyState {
    private double timer = 1.2;

    @Override public void enter(EnemyActor enemy) { enemy.setCharging(false); }

    @Override
    public IEnemyState update(EnemyActor enemy, PlayerActor player, double dt) {
        if (!enemy.isAlive()) return new DeadState();
        timer -= dt;
        if (timer <= 0) {
            enemy.resetStagger();
            return new ChaseState();
        }
        return this;
    }

    @Override public void exit(EnemyActor enemy) {}
}