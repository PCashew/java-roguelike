package com.roguelike.core.strategy;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.weapon.WeaponKind;
import java.util.Set;

/** 每局一份。候选不可用时返回 null，重复打开同一待选奖励复用原候选。 */
public interface IStrategyService {
    int getAcquiredCount(String cardId);
    int getRemainingCount(String cardId);

    /** 普通池生成失败或缓存五张全部不可选的原因，无此问题返回 null。 */
    String getOfferFailure(String rewardId);

    StrategyOffer openStartingChallengeOffer();
    StrategyOffer drawPentagramFive(String rewardId);

    /** 仅当原普通候选五张均不可选时主动重抽，拒绝或池不足返回 null。 */
    StrategyOffer redrawPentagramFive(String offerId);

    /** 查询快照对应的当前状态，已被替换的快照返回 INVALIDATED。 */
    OfferStatus getOfferStatus(StrategyOffer snapshot);

    /** 普通五芒星与行商限定候选共用单选入口。 */
    ActionResult selectStrategyCard(String offerId, String cardId);

    /** 从原候选中选择零至五张，空集合表示跳过。 */
    ActionResult selectStartingChallenges(String offerId, Set<String> cardIds);

    /** C 成功修改刻印后通知，仅同步指定武器。 */
    void onInscriptionsChanged(WeaponKind kind);

    /** 本局全局已获取的联动，只读快照。 */
    Set<SynergyType> getOwnedSynergies();

    /** 指定武器的待保底联动，没有时返回 null。 */
    SynergyType getPendingSynergy(WeaponKind kind);

    /** 已获取且符合指定武器当前刻印的联动，没有时返回 null。 */
    SynergyType getActiveSynergy(WeaponKind kind);
}
