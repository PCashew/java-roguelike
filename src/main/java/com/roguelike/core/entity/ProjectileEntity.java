package com.roguelike.core.entity;

import com.roguelike.core.weapon.WeaponActionType;
import com.roguelike.core.weapon.WeaponKind;
import java.util.HashSet;
import java.util.Set;

public class ProjectileEntity extends AbstractEntity {
    private final double vx, vy;
    private final int damage;
    private final boolean fromPlayer;
    private final WeaponKind sourceWeapon;
    private final WeaponActionType actionType;
    private final double damageScale;
    private final boolean piercing;
    private final Set<String> hitTargetIds = new HashSet<>();
    private double lifeTime = 3.0;

    public ProjectileEntity(double x, double y, double vx, double vy, int damage, boolean fromPlayer) {
        this(x, y, vx, vy, 10, 10, damage, fromPlayer, null, null, 1.0, false, 3.0);
    }

    public ProjectileEntity(double x, double y, double vx, double vy, double width, double height,
                            int damage, boolean fromPlayer, WeaponKind sourceWeapon,
                            WeaponActionType actionType, double damageScale, boolean piercing,
                            double lifeTime) {
        super(x, y, width, height);
        this.vx = vx;
        this.vy = vy;
        this.damage = damage;
        this.fromPlayer = fromPlayer;
        this.sourceWeapon = sourceWeapon;
        this.actionType = actionType;
        this.damageScale = damageScale > 0 ? damageScale : 1.0;
        this.piercing = piercing;
        this.lifeTime = lifeTime > 0 ? lifeTime : 2.5;
    }

    @Override
    public void update(double dt) {
        this.x += vx * dt;
        this.y += vy * dt;
        this.lifeTime -= dt;
        if (this.lifeTime <= 0) destroy();
    }

    public boolean markHit(String targetId) {
        return targetId != null && hitTargetIds.add(targetId);
    }

    public int getDamage() { return damage; }
    public boolean isFromPlayer() { return fromPlayer; }
    public WeaponKind getSourceWeapon() { return sourceWeapon; }
    public WeaponActionType getActionType() { return actionType; }
    public double getDamageScale() { return damageScale; }
    public boolean isPiercing() { return piercing; }
    public double getVx() { return vx; }
    public double getVy() { return vy; }
}