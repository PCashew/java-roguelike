package com.roguelike.core.ai;

import com.roguelike.core.entity.EnemyActor;

public final class EnemyFactory {
    public enum EnemyKind { SLIME, SKELETON_ARCHER, ARMORED_KNIGHT }

    private EnemyFactory() {}

    public static EnemyActor create(EnemyKind kind, double x, double y) {
        return switch (kind) {
            case SLIME -> new EnemyActor("腐化史莱姆", x, y, 60, 4.0, 2.0, 95.0, 8);
            case SKELETON_ARCHER -> new EnemyActor("骸骨射手", x, y, 45, 2.0, 4.0, 80.0, 10);
            case ARMORED_KNIGHT -> new EnemyActor("重甲精英骑士", x, y, 140, 18.0, 10.0, 65.0, 18);
        };
    }
}