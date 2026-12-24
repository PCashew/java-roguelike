package com.roguelike.core.entity;

import java.math.BigDecimal;

public class RecoveryParticle extends AbstractEntity {
    public enum Kind { HP, MANA }

    private final Kind kind;
    private final BigDecimal amount;

    public RecoveryParticle(double x, double y, Kind kind, BigDecimal amount) {
        super(x, y, 12, 12);
        this.kind = kind;
        this.amount = amount;
    }

    @Override public void update(double dt) {}
    public Kind getKind() { return kind; }
    public BigDecimal getAmount() { return amount; }
}