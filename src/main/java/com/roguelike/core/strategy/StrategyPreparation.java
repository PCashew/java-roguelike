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

    public static StrategyPreparation ok(PreparedStrategyBatch batch) {
        return new StrategyPreparation(true, "", batch);
    }

    public static StrategyPreparation success(PreparedStrategyBatch batch) {
        return ok(batch);
    }

    public static StrategyPreparation fail(String reason) {
        return new StrategyPreparation(false, reason == null ? "" : reason, null);
    }

    public static StrategyPreparation failure(String reason) {
        return fail(reason);
    }
}
