package com.roguelike.core.engine;

public record GameEvent(Type type, String message, Object payload) {
    public enum Type {
        DAMAGE_DEALT, ROOM_CLEARED, BOSS_DEFEATED, BOSS_PHASE_TWO, GOLD_CHANGED, PLAYER_DIED,
        ENEMY_STAGGERED, PROJECTILE_FIRED
    }
}
