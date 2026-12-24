package com.roguelike.core.entity;

import com.roguelike.core.combat.DamageResult;
import com.roguelike.core.combat.DecimalHealthTarget;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

public abstract class AbstractCombatActor extends AbstractEntity implements ICombatTarget, DecimalHealthTarget {
    protected final String id = UUID.randomUUID().toString();
    protected final double radius;
    protected BigDecimal hp;
    protected BigDecimal maxHp;
    protected double def;
    protected double res;
    protected double invulnTimer = 0.0;

    protected AbstractCombatActor(double x, double y, double w, double h, int maxHp, double def, double res) {
        super(x, y, w, h);
        this.radius = Math.max(w, h) * 0.5;
        this.maxHp = BigDecimal.valueOf(maxHp);
        this.hp = this.maxHp;
        this.def = def;
        this.res = res;
    }

    @Override
    public void update(double dt) {
        if (invulnTimer > 0) invulnTimer = Math.max(0.0, invulnTimer - dt);
    }

    @Override
    public void applyPreHitShred(int armorPen, int resistShred) {
        applyDefenseShred(armorPen, resistShred);
    }

    public void applyDefenseShred(double defShred, double resShred) {
        this.def = Math.max(0.0, this.def - defShred);
        this.res = Math.max(-50.0, this.res - resShred);
    }

    @Override
    public void deductHp(int amount) {
        if (amount <= 0) return;
        deductHpDecimal(BigDecimal.valueOf(amount));
    }

    @Override
    public void deductHpDecimal(BigDecimal amount) {
        if (!alive || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) return;
        hp = hp.subtract(amount).max(BigDecimal.ZERO);
        if (hp.compareTo(BigDecimal.ZERO) == 0) {
            alive = false;
            onDeath();
        }
    }

    @Override public BigDecimal getHpDecimal() { return hp; }
    @Override public BigDecimal getMaxHpDecimal() { return maxHp; }

    // 模板方法：final 锁死受击主流程，禁止子类破坏
    public final void applyDamage(DamageResult result) {
        if (!alive || invulnTimer > 0 || result == null || result.totalDamage() <= 0) return;
        deductHp(result.totalDamage());
        onDamaged(result);
    }

    protected void onDamaged(DamageResult result) {}
    protected void onDeath() {}

    @Override public String getId() { return id; }
    @Override public double getRadius() { return radius; }
    @Override public int getHp() { return hp.setScale(0, RoundingMode.CEILING).intValue(); }
    @Override public int getMaxHp() { return maxHp.intValue(); }
    public BigDecimal getExactHp() { return hp; }
    public BigDecimal getExactMaxHp() { return maxHp; }
    @Override public int getPhysicalDefense() { return (int) Math.round(def); }
    @Override public int getMagicResistance() { return (int) Math.round(res); }
    public double getDef() { return def; }
    public double getRes() { return res; }
    @Override public boolean isDestructibleObstacle() { return false; }
    public boolean isInvulnerable() { return invulnTimer > 0; }
}
