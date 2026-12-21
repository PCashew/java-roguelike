package com.roguelike.core.strategy;

/** 准备成功时必须提供批次，失败时批次必须为 null。 */
public record StrategyPreparation(boolean success, String reason, PreparedStrategyBatch batch) {
    public StrategyPreparation {
        if (success && batch == null) {
            throw new IllegalArgumentException("A successful preparation requires a batch");
        }
        if (!success && batch != null) {
            throw new IllegalArgumentException("A failed preparation cannot return a batch");
        }
    }
}
