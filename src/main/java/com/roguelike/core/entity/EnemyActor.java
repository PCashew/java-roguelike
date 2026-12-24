package com.roguelike.core.entity;

import com.roguelike.core.combat.DamageResult;
import com.roguelike.core.common.ActionTier;

public class EnemyActor extends AbstractCombatActor implements IEnemyActor {
    protected final String name;
    protected ActionTier currentTier = ActionTier.TIER_1_NORMAL;
    protected double staggerGauge = 0.0, maxStaggerGauge = 100.0, executeGauge = 0.0;
    protected int poisonStacks = 0, fireStacks = 0;
    protected boolean staggered = false, charging = false;
    protected double speed;
    protected int contactDamage;
    protected double contactAttackCooldown = 0.0;

    public EnemyActor(String name, double x, double y, int maxHp, double def, double res, double speed, int contactDamage) {
        super(x, y, 36, 36, maxHp, def, res);
        this.name = name;
        this.speed = speed;
        this.contactDamage = contactDamage;
    }

    @Override
    public void update(double dt) {
        super.update(dt);
        if (contactAttackCooldown > 0) {
            contactAttackCooldown = Math.max(0.0, contactAttackCooldown - dt);
        }
    }

    public boolean tryConsumeContactAttack() {
        if (contactAttackCooldown > 0) return false;
        contactAttackCooldown = 0.85;
        return true;
    }

    @Override
    protected void onDamaged(DamageResult result) {
        if (result != null && result.triggeredTremorBreak()) {
            staggered = true;
            charging = false;
            currentTier = ActionTier.TIER_1_NORMAL;
        }
    }

    @Override
    public boolean addTremorAndTryInterrupt(int amount) {
        if (amount <= 0 || staggered) return false;
        staggerGauge = Math.min(maxStaggerGauge, staggerGauge + amount);
        if (staggerGauge >= maxStaggerGauge) {
            staggered = true;
            charging = false;
            currentTier = ActionTier.TIER_1_NORMAL;
            return true;
        }
        return false;
    }

    @Override
    public boolean addExecutionMark(int amount, int extraThresholdFromPoison) {
        if (amount <= 0) return false;
        this.executeGauge = Math.min(100.0, this.executeGauge + amount);
        double threshold = Math.max(50.0, 100.0 - Math.max(0, extraThresholdFromPoison));
        if (this.executeGauge >= threshold) {
            this.executeGauge = 0.0;
            return true;
        }
        return false;
    }

    public double getExecutionMark() { return executeGauge; }
    public void resetExecutionMark() { this.executeGauge = 0.0; }

    @Override
    public boolean isWindingUp() {
        return charging;
    }

    public void addStagger(double amount) {
        addTremorAndTryInterrupt((int) Math.round(amount));
    }

    public void resetStagger() { this.staggered = false; this.staggerGauge = 0.0; }
    public String getName() { return name; }
    public double getSpeed() { return speed; }
    public int getContactDamage() { return contactDamage; }
    @Override public ActionTier getCurrentActionTier() { return currentTier; }
    public void setCurrentActionTier(ActionTier tier) { this.currentTier = tier == null ? ActionTier.TIER_1_NORMAL : tier; }
    public boolean isCharging() { return charging; }
    public void setCharging(boolean charging) { this.charging = charging; }
    public boolean isStaggered() { return staggered; }
    public double getStaggerGauge() { return staggerGauge; }
    public double getMaxStaggerGauge() { return maxStaggerGauge; }
    public double getExecuteGauge() { return executeGauge; }
    public void addExecuteGauge(double amount) { addExecutionMark((int) Math.round(amount), 0); }
    public int getPoisonStacks() { return poisonStacks; }
    public void addPoisonStacks(int stacks) { this.poisonStacks = Math.max(0, this.poisonStacks + stacks); }
    public int getFireStacks() { return fireStacks; }
    public void addFireStacks(int stacks) { this.fireStacks = Math.max(0, this.fireStacks + stacks); }
    public boolean isBoss() { return false; }
    public boolean isEnragedMerchant() { return false; }
}