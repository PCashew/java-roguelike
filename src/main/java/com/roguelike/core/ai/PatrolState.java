package com.roguelike.core.ai;

import com.roguelike.core.entity.EnemyActor;
import com.roguelike.core.entity.PlayerActor;

public class PatrolState implements IEnemyState {
    private double timer = 0.0;
    private int dir = 1;

    @Override public void enter(EnemyActor enemy) { timer = 0.0; }

    @Override
    public IEnemyState update(EnemyActor enemy, PlayerActor player, double dt) {
        if (!enemy.isAlive()) return new DeadState();
        if (enemy.isStaggered()) return new StaggeredState();
        timer += dt;
        if (timer >= 1.5) { timer = 0.0; dir = -dir; }
        enemy.setPosition(enemy.getX() + dir * enemy.getSpeed() * 0.4 * dt, enemy.getY());
        if (player != null && Math.hypot(player.getX() - enemy.getX(), player.getY() - enemy.getY()) < 260.0) {
            return new ChaseState();
        }
        return this;
    }

    @Override public void exit(EnemyActor enemy) {}
}