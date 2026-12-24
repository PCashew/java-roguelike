package com.roguelike.core.strategy;

import java.util.List;

/** B、C 分别接收同一份完整只读选择。准备时只校验并保存快照，不修改真实状态。 */
@FunctionalInterface
public interface StrategyBatchPreparer {
    /** 只准备本模块的变化。没有负责的效果时仍返回可提交和回滚的空批次。 */
    StrategyPreparation prepareStrategyBatch(List<StrategyApplication> selections);
}
