package com.roguelike.core.strategy;

import com.roguelike.core.common.ActionResult;
import java.util.ArrayList;
import java.util.List;

/** 仅供测试。用卡牌 ID 及两个计数值验证属性和面板缓存能否分别恢复。 */
final class TestStrategyModule implements StrategyBatchPreparer {
    final EffectOwner owner;
    final List<String> events;
    final List<String> applied = new ArrayList<>();
    List<StrategyApplication> received;
    boolean rejectPreparation;
    int attribute = 10;
    int panelCache = 10;
    boolean rejectApplication;
    Runnable onPrepare = () -> {};
    Runnable onApply = () -> {};
    Runnable onRefresh = () -> {};
    Runnable onRollback = () -> {};

    TestStrategyModule(EffectOwner owner) {
        this(owner, new ArrayList<>());
    }

    TestStrategyModule(EffectOwner owner, List<String> events) {
        this.owner = owner;
        this.events = events;
    }

    void rebuildBakedStats() {
        events.add("refresh");
        panelCache = attribute;
        onRefresh.run();
    }

    @Override
    public StrategyPreparation prepareStrategyBatch(List<StrategyApplication> selections) {
        events.add("prepare" + owner);
        received = selections;
        onPrepare.run();
        if (rejectPreparation) {
            return new StrategyPreparation(false, "prepare" + owner, null);
        }
        List<String> before = List.copyOf(applied);
        int previousAttribute = attribute;
        int previousCache = panelCache;
        PreparedStrategyBatch batch = new PreparedStrategyBatch() {
            private boolean started;
            private boolean rolledBack;
            private ActionResult result;

            @Override
            public ActionResult apply() {
                events.add("apply" + owner);
                if (rolledBack) throw new IllegalStateException("Batch already rolled back");
                if (started) return result;
                started = true;
                for (StrategyApplication item : selections) {
                    if (item.card().effectOwner() == owner) {
                        applied.add(item.card().id());
                        if (owner == EffectOwner.B) attribute++;
                    }
                }
                // 故意允许在已写入后失败，检验 D 是否回滚了失败的批次。
                onApply.run();
                result = new ActionResult(!rejectApplication, rejectApplication ? "apply" + owner : "");
                return result;
            }

            @Override
            public void rollback() {
                events.add("rollback" + owner);
                if (rolledBack) return;
                rolledBack = true;
                if (started) {
                    applied.clear();
                    applied.addAll(before);
                    attribute = previousAttribute;
                    panelCache = previousCache;
                }
                onRollback.run();
            }
        };
        return new StrategyPreparation(true, "", batch);
    }
}
