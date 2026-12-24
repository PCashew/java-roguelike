package com.roguelike.core.weapon;

import com.roguelike.core.combat.BakedWeaponStats;
import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.entity.ICombatTarget;
import com.roguelike.core.entity.IEnemyActor;
import com.roguelike.core.skill.BlockStateMachine;
import com.roguelike.core.skill.CasterManaPool;
import com.roguelike.core.skill.ManaLedger;
import com.roguelike.core.skill.ManaSnapshot;
import com.roguelike.core.strategy.EffectOwner;
import com.roguelike.core.strategy.EffectScope;
import com.roguelike.core.strategy.PreparedStrategyBatch;
import com.roguelike.core.strategy.StrategyApplication;
import com.roguelike.core.strategy.StrategyPreparation;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 成员 C 的核心实现：剑/弓双武器、双刻印、0.35s 抵挡、改装融合技、
 * 奥术法弓回蓝、铁匠整单强化与策略批次事务。
 *
 * <p>协作边界：
 * <ul>
 *   <li>伤害数值与目标扣血始终由 B 的伤害管线完成；C 只通过
 *       {@link WeaponActionSink} 告诉 A “产生了什么可命中体/技能效果”。</li>
 *   <li>刻印与武器真实状态只由本类维护；D 通过 {@link IWeaponService} 查询，
 *       不直接写字段。</li>
 *   <li>刻印变化通过 {@link Consumer}&lt;{@link WeaponKind}&gt; 通知 D；策略批次
 *       内部修改不回调，批次结束后由 D 统一查询并同步联动。</li>
 * </ul>
 *
 * <p>线程模型：游戏主循环单线程调用即可。内部对状态写入使用本对象作为锁；
 * 策略批次 apply/rollback 与普通写入互斥。</p>
 */
public class WeaponController implements IWeaponService {

    private static final WeaponBakePolicy RAW_BAKE_POLICY =
            (kind, panel, actionMultiplier, arcaneBowMode, slot0, slot1) ->
                    new BakedWeaponStats(panel.attack(), actionMultiplier, arcaneBowMode,
                            slot0, 1.0, slot1, 1.0, 0, 0, Set.of());

    private WeaponState sword = WeaponState.defaults(WeaponKind.SWORD);
    private WeaponState bow = WeaponState.defaults(WeaponKind.BOW);
    private WeaponKind currentWeapon = WeaponKind.SWORD;

    private final BlockStateMachine block = new BlockStateMachine();
    private final ManaLedger manaLedger;

    private WeaponActionSink actionSink;
    private WeaponBakePolicy bakePolicy = RAW_BAKE_POLICY;
    private Consumer<WeaponKind> inscriptionListener;

    private int notificationSuppressed;
    private double blockTargetX;
    private double blockTargetY;
    private boolean barrierRewardPending;
    private PrimaryAttackOutcome lastPrimaryAttackOutcome = PrimaryAttackOutcome.EMITTED;

    public WeaponController() {
        this(WeaponActionSink.NOOP, new CasterManaPool());
    }

    public WeaponController(WeaponActionSink actionSink) {
        this(actionSink, new CasterManaPool());
    }

    /**
     * @param actionSink  A 的动作接收器，null 表示不关心表现/命中体
     * @param manaLedger  法力账本；建议 C 使用默认 CasterManaPool，A 若已维护则注入适配器
     */
    public WeaponController(WeaponActionSink actionSink, ManaLedger manaLedger) {
        this.actionSink = actionSink == null ? WeaponActionSink.NOOP : actionSink;
        this.manaLedger = Objects.requireNonNull(manaLedger, "manaLedger");
    }

    // ------------------------------------------------------------------
    // IWeaponController：原始冻结能力
    // ------------------------------------------------------------------

    @Override
    public synchronized WeaponKind getCurrentWeapon() {
        return currentWeapon;
    }

    @Override
    public synchronized void switchWeapon() {
        currentWeapon = currentWeapon == WeaponKind.SWORD ? WeaponKind.BOW : WeaponKind.SWORD;
    }

    @Override
    public void unlockEvolution(WeaponKind kind) {
        requireKind(kind);
        synchronized (this) {
            stateFor(kind).setEvolved(true);
        }
    }

    @Override
    public boolean isEvolved(WeaponKind kind) {
        requireKind(kind);
        synchronized (this) {
            return stateFor(kind).evolved();
        }
    }

    @Override
    public boolean equipInscription(WeaponKind kind, int slotIndex, ElementType element) {
        if (kind == null || slotIndex < 0 || slotIndex > 1) {
            return false;
        }
        synchronized (this) {
            WeaponState state = stateFor(kind);
            ElementType old = state.inscription(slotIndex);
            if (Objects.equals(old, element)) {
                return true;
            }
            if (element != null && state.inscription(1 - slotIndex) == element) {
                return false;
            }
            state.setInscription(slotIndex, element);
        }
        notifyInscriptionChanged(kind);
        return true;
    }

    @Override
    public void performPrimaryAttack(double targetX, double targetY) {
        List<WeaponActionEvent> events = new ArrayList<>(2);
        synchronized (this) {
            WeaponState state = currentState();
            WeaponPanel panel = state.panel();

            if (state.kind() == WeaponKind.SWORD) {
                events.add(simpleAttack(WeaponActionType.SWORD_SLASH, state, panel,
                        targetX, targetY, state.elements(), BigDecimal.ZERO));
                if (state.evolved()) {
                    events.add(simpleAttack(WeaponActionType.DIMENSIONAL_SLASH, state, panel,
                            targetX, targetY, state.elements(), BigDecimal.ZERO));
                }
                lastPrimaryAttackOutcome = PrimaryAttackOutcome.EMITTED;
            } else if (!state.evolved()) {
                events.add(simpleAttack(WeaponActionType.PHYSICAL_ARROW, state, panel,
                        targetX, targetY, List.of(), BigDecimal.ZERO));
                lastPrimaryAttackOutcome = PrimaryAttackOutcome.EMITTED;
            } else if (!state.hasAnyInscription()) {
                lastPrimaryAttackOutcome = PrimaryAttackOutcome.NO_INSCRIPTION;
            } else if (!manaLedger.spend(WeaponBalance.ARCANE_ARROW_MANA_COST)) {
                lastPrimaryAttackOutcome = PrimaryAttackOutcome.NO_MANA;
            } else {
                events.add(simpleAttack(WeaponActionType.ARCANE_ARROW, state, panel,
                        targetX, targetY, state.elements(), WeaponBalance.ARCANE_ARROW_MANA_COST));
                lastPrimaryAttackOutcome = PrimaryAttackOutcome.EMITTED;
            }
        }
        emitAll(events);
    }

    @Override
    public void performRightClickBlockAndSkill(double targetX, double targetY) {
        WeaponActionEvent event;
        synchronized (this) {
            WeaponState state = currentState();
            WeaponPanel panel = state.panel();
            if (!block.tryActivate(currentWeapon, state.evolved())) {
                return;
            }
            blockTargetX = targetX;
            blockTargetY = targetY;
            barrierRewardPending = false;
            event = new WeaponActionEvent(WeaponActionType.BLOCK_OPENED, currentWeapon,
                    targetX, targetY, panel.range(), 1.0, 1.0, 0.0, false,
                    state.evolved(), state.elements(), BigDecimal.ZERO);
        }
        emit(event);
    }

    @Override
    public boolean tryInterceptIncomingHit(boolean isGroundPersistentHazard) {
        WeaponActionEvent event;
        synchronized (this) {
            if (!block.tryIntercept(isGroundPersistentHazard)) {
                return false;
            }
            WeaponKind weapon = block.blockWeapon();
            WeaponState state = stateFor(weapon);
            event = new WeaponActionEvent(WeaponActionType.BLOCK_SUCCESS, weapon,
                    blockTargetX, blockTargetY, state.panel().range(), 1.0, 1.0, 0.0,
                    true, state.evolved(), state.elements(), BigDecimal.ZERO);
        }
        emit(event);
        return true;
    }

    @Override
    public void onProjectileHitTarget(ICombatTarget target) {
        synchronized (this) {
            if (currentWeapon != WeaponKind.BOW || !bow.evolved()) {
                return;
            }
            refundArcaneHit(target);
        }
    }

    @Override
    public void restoreFullMana() {
        synchronized (this) {
            manaLedger.restoreFull();
        }
    }

    @Override
    public BakedWeaponStats exportBakedStats() {
        WeaponKind kind;
        synchronized (this) {
            kind = currentWeapon;
        }
        return exportBakedStats(kind);
    }

    // ------------------------------------------------------------------
    // IWeaponService：任务书 C-1 ~ C-7
    // ------------------------------------------------------------------

    @Override
    public ElementType getInscription(WeaponKind kind, int slotIndex) {
        requireKind(kind);
        if (slotIndex < 0 || slotIndex > 1) {
            throw new IllegalArgumentException("slotIndex 只能为 0 或 1");
        }
        synchronized (this) {
            return stateFor(kind).inscription(slotIndex);
        }
    }

    @Override
    public WeaponPanel getWeaponPanel(WeaponKind kind) {
        requireKind(kind);
        synchronized (this) {
            return stateFor(kind).panel();
        }
    }

    @Override
    public List<UpgradeOptionView> listUpgradeOptions(WeaponKind kind) {
        requireKind(kind);
        synchronized (this) {
            WeaponState state = stateFor(kind);
            List<UpgradeOptionView> views = new ArrayList<>();
            for (WeaponUpgradeOption option : WeaponUpgradeOption.values()) {
                if (option.weaponKind() != kind) {
                    continue;
                }
                int currentLevel = state.level(option);
                views.add(new UpgradeOptionView(option.id(), option.displayName(),
                        option.description(), option.maxLevel(), currentLevel,
                        Math.max(0, option.maxLevel() - currentLevel)));
            }
            return List.copyOf(views);
        }
    }

    public synchronized boolean isBlockActive() {
        return block.isBlocking();
    }

    public int getUpgradeCount(WeaponKind kind, String optionId) {
        requireKind(kind);
        WeaponUpgradeOption opt = WeaponUpgradeOption.find(kind, optionId).orElse(null);
        if (opt == null || opt.weaponKind() != kind) {
            return 0;
        }
        synchronized (this) {
            return stateFor(kind).level(opt);
        }
    }

    @Override
    public UpgradePreview previewUpgrades(WeaponKind kind, List<UpgradeRequest> requests) {
        requireKind(kind);
        synchronized (this) {
            UpgradePlan plan = planUpgrades(kind, requests);
            return new UpgradePreview(plan.valid(), plan.reason(), plan.before(), plan.after());
        }
    }

    @Override
    public boolean applyUpgrades(WeaponKind kind, List<UpgradeRequest> requests) {
        requireKind(kind);
        synchronized (this) {
            UpgradePlan plan = planUpgrades(kind, requests);
            if (!plan.valid()) {
                return false;
            }
            if (kind == WeaponKind.SWORD) {
                sword = plan.next();
            } else {
                bow = plan.next();
            }
            return true;
        }
    }

    @Override
    public StrategyPreparation prepareStrategyBatch(List<StrategyApplication> selections) {
        if (selections == null) {
            return StrategyPreparation.fail("selections 不能为空");
        }
        synchronized (this) {
            WeaponState beforeSword = sword.copy();
            WeaponState beforeBow = bow.copy();
            WeaponState afterSword = beforeSword.copy();
            WeaponState afterBow = beforeBow.copy();

            for (StrategyApplication selection : selections) {
                if (selection == null || selection.card() == null) {
                    return StrategyPreparation.fail("策略选择项不能为空");
                }
                if (selection.card().effectOwner() != EffectOwner.C) {
                    // 归 B 或 D 处理的策略，C 在准备阶段忽略，但仍必须保证本批次可回滚。
                    continue;
                }
                String cardId = selection.card().id();
                if (cardId == null || cardId.isBlank()) {
                    return StrategyPreparation.fail("武器策略缺少 id");
                }
                WeaponKind target = selection.targetWeapon();
                WeaponStrategyEffect effect = WeaponStrategyEffect.find(cardId).orElse(null);
                if (effect != null) {
                    WeaponKind resolvedTarget = target != null ? target : effect.targetWeapon();
                    if (effect.targetWeapon() != resolvedTarget) {
                        return StrategyPreparation.fail("武器策略 " + effect.id()
                                + " 的目标武器应为 " + effect.targetWeapon());
                    }
                    WeaponState targetState = resolvedTarget == WeaponKind.SWORD ? afterSword : afterBow;
                    targetState.applyStrategyEffect(effect);
                } else if (selection.card().effectScope() == EffectScope.PLAYER) {
                    // 玩家级 C 策略（U01/U02/U03/C02/C05）：同时增益剑/弓基础攻速或攻击，纳入快照可完整回滚
                    switch (cardId.trim()) {
                        case "U01" -> {
                            afterSword.applyStrategyEffect(WeaponStrategyEffect.SWORD_SPEED_UP);
                            afterBow.applyStrategyEffect(WeaponStrategyEffect.BOW_SPEED_UP);
                        }
                        case "U02" -> {
                            afterSword.applyStrategyEffect(WeaponStrategyEffect.SWORD_CRIT_UP);
                            afterBow.applyStrategyEffect(WeaponStrategyEffect.BOW_CRIT_UP);
                        }
                        case "U03", "C02", "C05" -> {
                            afterSword.applyStrategyEffect(WeaponStrategyEffect.SWORD_ATTACK_UP);
                            afterBow.applyStrategyEffect(WeaponStrategyEffect.BOW_ATTACK_UP);
                        }
                        default -> {
                            afterSword.applyStrategyEffect(WeaponStrategyEffect.SWORD_ATTACK_UP);
                        }
                    }
                } else {
                    return StrategyPreparation.fail("未注册的武器策略: " + cardId);
                }
            }

            PreparedStrategyBatch batch = new WeaponStrategyBatch(beforeSword, beforeBow,
                    afterSword, afterBow);
            return StrategyPreparation.ok(batch);
        }
    }

    @Override
    public void restoreMana(BigDecimal amount) {
        if (amount == null) {
            return;
        }
        synchronized (this) {
            manaLedger.restore(amount);
        }
    }

    // ------------------------------------------------------------------
    // IWeaponService：运行期扩展
    // ------------------------------------------------------------------

    @Override
    public void tick(double deltaSeconds) {
        List<WeaponActionEvent> events = new ArrayList<>(3);
        synchronized (this) {
            boolean blockEnded = block.tick(deltaSeconds);
            manaLedger.tick(deltaSeconds);
            if (!blockEnded) {
                return;
            }

            WeaponKind weapon = block.blockWeapon();
            boolean success = block.wasIntercepted();
            boolean evolved = block.blockEvolved();
            WeaponState state = stateFor(weapon);
            WeaponPanel panel = state.panel();

            if (evolved && weapon == WeaponKind.SWORD) {
                double scale = success ? WeaponBalance.BLOCK_SUCCESS_SWORD_BONUS : 1.0;
                events.add(new WeaponActionEvent(WeaponActionType.CROSS_SLASH, weapon,
                        blockTargetX, blockTargetY, panel.range() * scale,
                        scale, scale, 0.0, success, true,
                        state.elements(), BigDecimal.ZERO));
            } else if (evolved && weapon == WeaponKind.BOW) {
                events.add(new WeaponActionEvent(WeaponActionType.ARCANE_BARRIER, weapon,
                        blockTargetX, blockTargetY, WeaponBalance.ARCANE_BARRIER_RADIUS,
                        0.0, 1.0, WeaponBalance.ARCANE_BARRIER_RADIUS, success, true,
                        state.elements(), BigDecimal.ZERO));
                if (success) {
                    manaLedger.restore(manaLedger.maxMana()
                            .multiply(WeaponBalance.ARCANE_BARRIER_MANA_REFUND_RATIO));
                    barrierRewardPending = false;
                } else {
                    // 未抵挡成功时，等待 A 报告障壁命中敌人；命中后只回一次 25%。
                    barrierRewardPending = true;
                }
            } else {
                barrierRewardPending = false;
            }

            events.add(new WeaponActionEvent(WeaponActionType.BLOCK_CLOSED, weapon,
                    blockTargetX, blockTargetY, panel.range(), 1.0, 1.0, 0.0,
                    success, evolved, state.elements(), BigDecimal.ZERO));
        }
        emitAll(events);
    }

    @Override
    public void setInscriptionChangeListener(Consumer<WeaponKind> listener) {
        synchronized (this) {
            inscriptionListener = listener;
        }
    }

    @Override
    public void setActionSink(WeaponActionSink sink) {
        synchronized (this) {
            actionSink = sink == null ? WeaponActionSink.NOOP : sink;
        }
    }

    @Override
    public void setBakePolicy(WeaponBakePolicy policy) {
        synchronized (this) {
            bakePolicy = policy == null ? RAW_BAKE_POLICY : policy;
        }
    }

    @Override
    public BakedWeaponStats exportBakedStats(WeaponKind kind) {
        requireKind(kind);
        WeaponPanel panel;
        double actionMultiplier;
        boolean arcaneBowMode;
        ElementType slot0;
        ElementType slot1;
        WeaponBakePolicy policy;
        synchronized (this) {
            WeaponState state = stateFor(kind);
            panel = state.panel();
            actionMultiplier = state.actionMultiplier();
            arcaneBowMode = state.arcaneBowMode();
            slot0 = state.inscription(0);
            slot1 = state.inscription(1);
            policy = bakePolicy;
        }
        return policy.bake(kind, panel, actionMultiplier, arcaneBowMode, slot0, slot1);
    }

    @Override
    public ManaSnapshot getManaSnapshot() {
        synchronized (this) {
            return manaLedger.snapshot();
        }
    }

    @Override
    public void onArcaneArrowHitTarget(ICombatTarget target) {
        synchronized (this) {
            if (!bow.evolved()) {
                return;
            }
            refundArcaneHit(target);
        }
    }

    @Override
    public void onArcaneBarrierHitEnemy() {
        synchronized (this) {
            if (!barrierRewardPending) {
                return;
            }
            barrierRewardPending = false;
            manaLedger.restore(manaLedger.maxMana()
                    .multiply(WeaponBalance.ARCANE_BARRIER_MANA_REFUND_RATIO));
        }
    }

    @Override
    public boolean canPerformPrimaryAttack() {
        synchronized (this) {
            WeaponState state = currentState();
            if (state.kind() == WeaponKind.SWORD || !state.evolved()) {
                return true;
            }
            return state.hasAnyInscription()
                    && manaLedger.mana().compareTo(WeaponBalance.ARCANE_ARROW_MANA_COST) >= 0;
        }
    }

    @Override
    public synchronized PrimaryAttackOutcome getLastPrimaryAttackOutcome() {
        return lastPrimaryAttackOutcome;
    }

    @Override
    public synchronized boolean isBlocking() {
        return block.isBlocking();
    }

    @Override
    public synchronized double getBlockTimeRemaining() {
        return block.blockRemaining();
    }

    @Override
    public synchronized double getBlockCooldownRemaining() {
        return block.cooldownRemaining();
    }

    @Override
    public synchronized boolean isBlockSucceeded() {
        return block.wasIntercepted();
    }

    // ------------------------------------------------------------------
    // 内部实现
    // ------------------------------------------------------------------

    private void refundArcaneHit(ICombatTarget target) {
        if (!isValidManaRefundTarget(target)) {
            return;
        }
        manaLedger.restore(WeaponBalance.ARCANE_HIT_MANA_REFUND);
    }

    private static boolean isValidManaRefundTarget(ICombatTarget target) {
        if (target == null || target.getHp() <= 0) {
            return false;
        }
        return target instanceof IEnemyActor || target.isDestructibleObstacle();
    }

    private void notifyInscriptionChanged(WeaponKind kind) {
        Consumer<WeaponKind> listener;
        boolean suppressed;
        synchronized (this) {
            listener = inscriptionListener;
            suppressed = notificationSuppressed > 0;
        }
        if (!suppressed && listener != null) {
            listener.accept(kind);
        }
    }

    private void emitAll(List<WeaponActionEvent> events) {
        if (events.isEmpty()) {
            return;
        }
        WeaponActionSink sink;
        synchronized (this) {
            sink = actionSink;
        }
        for (WeaponActionEvent event : events) {
            sink.onWeaponAction(event);
        }
    }

    private void emit(WeaponActionEvent event) {
        WeaponActionSink sink;
        synchronized (this) {
            sink = actionSink;
        }
        sink.onWeaponAction(event);
    }

    private static WeaponActionEvent simpleAttack(WeaponActionType type, WeaponState state,
                                                  WeaponPanel panel, double targetX, double targetY,
                                                  List<ElementType> elements,
                                                  BigDecimal manaCost) {
        return new WeaponActionEvent(type, state.kind(), targetX, targetY, panel.range(),
                1.0, 1.0, 0.0, false, state.evolved(), elements, manaCost);
    }

    private UpgradePlan planUpgrades(WeaponKind kind, List<UpgradeRequest> requests) {
        WeaponState current = stateFor(kind);
        WeaponPanel before = current.panel();
        if (requests == null) {
            return UpgradePlan.invalid("强化请求列表不能为空", before, current);
        }

        Map<WeaponUpgradeOption, Integer> totals = new EnumMap<>(WeaponUpgradeOption.class);
        for (UpgradeRequest request : requests) {
            if (request == null) {
                return UpgradePlan.invalid("强化请求中包含空项", before, current);
            }
            if (request.quantity() <= 0) {
                return UpgradePlan.invalid("强化数量必须为正整数", before, current);
            }
            WeaponUpgradeOption option = WeaponUpgradeOption.find(kind, request.optionId())
                    .orElse(null);
            if (option == null) {
                return UpgradePlan.invalid("未知或不属于该武器的强化项: "
                        + request.optionId(), before, current);
            }
            if (option.stat() == WeaponUpgradeOption.Stat.AWAKEN) {
                if (request.quantity() != 1) {
                    return UpgradePlan.invalid("改装项数量只能为 1", before, current);
                }
                if (current.evolved()) {
                    return UpgradePlan.invalid("该武器已完成改装", before, current);
                }
            }
            long total = (long) totals.getOrDefault(option, 0) + request.quantity();
            int remaining = option.maxLevel() - current.level(option);
            if (total > remaining) {
                return UpgradePlan.invalid("强化项超过可购买等级: " + option.id()
                        + "（剩余 " + remaining + " 级）", before, current);
            }
            totals.put(option, (int) total);
        }

        WeaponState next = current.copy();
        for (Map.Entry<WeaponUpgradeOption, Integer> entry : totals.entrySet()) {
            WeaponUpgradeOption option = entry.getKey();
            int quantity = entry.getValue();
            if (option.stat() == WeaponUpgradeOption.Stat.AWAKEN) {
                next.setEvolved(true);
            } else {
                next.setLevel(option, next.level(option) + quantity);
            }
        }
        return new UpgradePlan(true, "", before, next.panel(), next);
    }

    private WeaponState currentState() {
        return currentWeapon == WeaponKind.SWORD ? sword : bow;
    }

    private WeaponState stateFor(WeaponKind kind) {
        return kind == WeaponKind.SWORD ? sword : bow;
    }

    private static void requireKind(WeaponKind kind) {
        if (kind == null) {
            throw new IllegalArgumentException("kind 不能为空");
        }
    }

    private record UpgradePlan(boolean valid, String reason, WeaponPanel before,
                               WeaponPanel after, WeaponState next) {

        static UpgradePlan invalid(String reason, WeaponPanel before, WeaponState current) {
            return new UpgradePlan(false, reason, before, before, current);
        }
    }

    /**
     * 策略批次：保存准备时的真实状态和目标状态；apply 只在状态未被外部修改时提交，
     * rollback 以快照整体覆盖，不做“减去增量”的反向计算。
     */
    private final class WeaponStrategyBatch implements PreparedStrategyBatch {

        private final WeaponState beforeSword;
        private final WeaponState beforeBow;
        private final WeaponState afterSword;
        private final WeaponState afterBow;
        private boolean applied;

        private WeaponStrategyBatch(WeaponState beforeSword, WeaponState beforeBow,
                                    WeaponState afterSword, WeaponState afterBow) {
            this.beforeSword = beforeSword;
            this.beforeBow = beforeBow;
            this.afterSword = afterSword;
            this.afterBow = afterBow;
        }

        @Override
        public ActionResult apply() {
            synchronized (WeaponController.this) {
                if (applied) {
                    return ActionResult.ok();
                }
                if (!sword.equals(beforeSword) || !bow.equals(beforeBow)) {
                    return ActionResult.fail("武器状态在准备后发生变化，批次已失效");
                }
                notificationSuppressed++;
                try {
                    sword = afterSword.copy();
                    bow = afterBow.copy();
                    applied = true;
                    return ActionResult.ok();
                } catch (RuntimeException ex) {
                    sword = beforeSword.copy();
                    bow = beforeBow.copy();
                    applied = false;
                    return ActionResult.fail("应用武器策略失败: " + ex.getMessage());
                } finally {
                    notificationSuppressed--;
                }
            }
        }

        @Override
        public void rollback() {
            synchronized (WeaponController.this) {
                if (!applied) {
                    return;
                }
                notificationSuppressed++;
                try {
                    sword = beforeSword.copy();
                    bow = beforeBow.copy();
                    applied = false;
                } catch (RuntimeException ex) {
                    throw new IllegalStateException("回滚武器策略失败", ex);
                } finally {
                    notificationSuppressed--;
                }
            }
        }
    }
}
