package com.roguelike.core.ai;

import com.roguelike.core.entity.EnemyActor;
import com.roguelike.core.entity.PlayerActor;

public interface IEnemyState {
    void enter(EnemyActor enemy);
    IEnemyState update(EnemyActor enemy, PlayerActor player, double dt);
    void exit(EnemyActor enemy);
}