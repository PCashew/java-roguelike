package com.roguelike.core.entity;

import com.roguelike.core.combat.DamageResult;
import java.math.BigDecimal;

public class BossActor extends EnemyActor {
    private final String encounterId;
    private final boolean merchant;
    private boolean phaseTwo = false;
    private boolean dropHandled = false;

    public BossActor(String encounterId, String name, double x, double y, int maxHp) {
        this(encounterId, name, x, y, maxHp, true);
    }

    public BossActor(String encounterId, String name, double x, double y, int maxHp, boolean merchant) {
        super(name, x, y, maxHp, 20.0, 15.0, 110.0, 22);
        this.encounterId = encounterId;
        this.merchant = merchant;
        this.maxStaggerGauge = 150.0;
    }

    @Override
    public void deductHpDecimal(BigDecimal amount) {
        super.deductHpDecimal(amount);
        checkPhaseTwo();
    }

    @Override
    protected void onDamaged(DamageResult result) {
        super.onDamaged(result);
        checkPhaseTwo();
    }

    private void checkPhaseTwo() {
        if (!merchant && !phaseTwo && hp.compareTo(maxHp.multiply(new BigDecimal("0.6"))) <= 0) {
            phaseTwo = true;
            this.speed = 145.0;
            this.contactDamage = 34;
        }
    }

    public String getEncounterId() { return encounterId; }
    public boolean isPhaseTwo() { return phaseTwo; }
    public boolean isDropHandled() { return dropHandled; }
    public void markDropHandled() { this.dropHandled = true; }
    @Override public boolean isBoss() { return true; }
    @Override public boolean isEnragedMerchant() { return merchant; }
}
