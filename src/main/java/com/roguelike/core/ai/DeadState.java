package com.roguelike.core.ai;

import com.roguelike.core.entity.EnemyActor;
import com.roguelike.core.entity.PlayerActor;

public class DeadState implements IEnemyState {
    @Override public void enter(EnemyActor enemy) { enemy.setCharging(false); }
    @Override public IEnemyState update(EnemyActor enemy, PlayerActor player, double dt) { return this; }
    @Override public void exit(EnemyActor enemy) {}
}