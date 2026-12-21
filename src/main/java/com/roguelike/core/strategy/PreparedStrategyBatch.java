package com.roguelike.core.strategy;

import com.roguelike.core.common.ActionResult;

/** B/C 各自保存原状态。提交期间不得发布通知、刷新面板或执行不可逆操作。 */
public interface PreparedStrategyBatch {
    /** 重复调用不叠加，回滚后不得再应用。 */
    ActionResult apply();

    /**
     * 恢复部分应用前的原状态。未应用及重复回滚均应安全。
     * 若 B 刷新失败可能留下部分更新，B 还必须恢复面板缓存。
     */
    void rollback();
}
