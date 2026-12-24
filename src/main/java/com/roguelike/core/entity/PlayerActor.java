package com.roguelike.core.entity;

import com.roguelike.core.combat.DamageResult;
import com.roguelike.core.skill.ManaLedger;
import java.math.BigDecimal;
import java.util.function.BooleanSupplier;

public class PlayerActor extends AbstractCombatActor {
    private int gold = 0;
    private BigDecimal mana = BigDecimal.valueOf(100);
    private BigDecimal maxMana = BigDecimal.valueOf(100);
    private ManaLedger manaLedger;
    private double speed = 220.0;
    private double dashCooldown = 0.0;

    public PlayerActor(double x, double y) {
        super(x, y, 32, 32, 100, 10.0, 5.0);
    }

    public void bindManaLedger(ManaLedger manaLedger) {
        this.manaLedger = manaLedger;
    }

    @Override
    public void update(double dt) {
        super.update(dt);
        if (dashCooldown > 0) dashCooldown = Math.max(0.0, dashCooldown - dt);
    }

    @Override
    public void deductHpDecimal(BigDecimal amount) {
        if (invulnTimer > 0) return;
        super.deductHpDecimal(amount);
        if (alive && amount != null && amount.compareTo(BigDecimal.ZERO) > 0) {
            this.invulnTimer = 0.4; // 0.4s 受击无敌帧
        }
    }

    @Override
    protected void onDamaged(DamageResult result) {
        this.invulnTimer = 0.4; // 0.4s 受击无敌帧
    }

    public void move(double dx, double dy, double dt) {
        double len = Math.hypot(dx, dy);
        if (len > 0) {
            this.x += (dx / len) * speed * dt;
            this.y += (dy / len) * speed * dt;
        }
    }

    public boolean tryDash(double dx, double dy) {
        if (dashCooldown > 0) return false;
        double len = Math.hypot(dx, dy);
        if (len > 0) {
            this.x += (dx / len) * 90.0;
            this.y += (dy / len) * 90.0;
        }
        this.dashCooldown = 1.0;
        this.invulnTimer = Math.max(this.invulnTimer, 0.15);
        return true;
    }

    public int getGold() { return gold; }
    public void addGold(int amount) { if (amount > 0) this.gold += amount; }

    public boolean trySpendGold(int amount, BooleanSupplier commitAction) {
        if (amount < 0 || gold < amount || commitAction == null) return false;
        if (!commitAction.getAsBoolean()) return false;
        gold -= amount;
        return true;
    }

    public void restoreHp(BigDecimal amount) {
        if (alive && amount != null && amount.compareTo(BigDecimal.ZERO) > 0) {
            hp = hp.add(amount).min(maxHp);
        }
    }

    public void reviveFull() {
        this.alive = true;
        this.hp = this.maxHp;
        this.invulnTimer = 1.0;
    }

    public void restoreMana(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) return;
        if (manaLedger != null) {
            manaLedger.restore(amount);
        } else {
            mana = mana.add(amount).min(maxMana);
        }
    }

    public BigDecimal getMana() {
        return manaLedger != null ? manaLedger.mana() : mana;
    }

    public BigDecimal getMaxMana() {
        return manaLedger != null ? manaLedger.maxMana() : maxMana;
    }

    public double getDashCooldown() {
        return dashCooldown;
    }

    public record PlayerResourceSnapshot(BigDecimal hp, BigDecimal maxHp, BigDecimal mana, BigDecimal maxMana) {}

    public PlayerResourceSnapshot getPlayerResources() {
        return new PlayerResourceSnapshot(hp, maxHp, getMana(), getMaxMana());
    }
}