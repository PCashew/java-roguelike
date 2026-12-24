package com.roguelike.core.entity;

public class DestructibleObstacle extends AbstractCombatActor {
    public DestructibleObstacle(double x, double y, double w, double h, int maxHp) {
        super(x, y, w, h, maxHp, 0.0, 0.0);
    }

    @Override
    public boolean isDestructibleObstacle() {
        return true;
    }
}