package com.roguelike.core.skill;

import com.roguelike.core.weapon.WeaponBalance;
import com.roguelike.core.weapon.WeaponKind;

/**
 * 右键 0.35s 抵挡 + 5.0s 冷却状态机。
 *
 * <p>状态仅由 C 维护。A 在玩家受击时调用 {@code tryInterceptIncomingHit}，
 * 并在每个逻辑帧调用 C 的 tick；C 在窗口结束的同一帧释放融合技。</p>
 */
public final class BlockStateMachine {

    private double blockRemaining;
    private double cooldownRemaining;
    private boolean intercepted;
    private WeaponKind blockWeapon;
    private boolean blockEvolved;

    /**
     * 尝试开启一次抵挡窗口。
     *
     * @return 冷却中或窗口尚未结束时返回 false
     */
    public boolean tryActivate(WeaponKind weapon, boolean evolved) {
        if (weapon == null) {
            throw new IllegalArgumentException("weapon 不能为空");
        }
        if (isBlocking() || cooldownRemaining > 0) {
            return false;
        }
        blockRemaining = WeaponBalance.BLOCK_WINDOW_SECONDS;
        cooldownRemaining = WeaponBalance.BLOCK_COOLDOWN_SECONDS;
        intercepted = false;
        blockWeapon = weapon;
        blockEvolved = evolved;
        return true;
    }

    /**
     * 尝试用当前窗口免除一次直接伤害。
     *
     * @param groundPersistentHazard 是否为地面已存在的持续毒雾/火海；此类伤害不能被抵挡
     * @return 成功免除返回 true，并标记本次抵挡成功（每个窗口最多一次）
     */
    public boolean tryIntercept(boolean groundPersistentHazard) {
        if (!isBlocking() || intercepted || groundPersistentHazard) {
            return false;
        }
        intercepted = true;
        return true;
    }

    /**
     * 推进状态。
     *
     * @return 本帧刚好结束抵挡窗口时返回 true，调用方应释放融合技
     */
    public boolean tick(double deltaSeconds) {
        if (Double.isNaN(deltaSeconds) || Double.isInfinite(deltaSeconds) || deltaSeconds < 0) {
            throw new IllegalArgumentException("deltaSeconds 必须为非负有限数");
        }
        boolean ended = false;
        if (blockRemaining > 0) {
            blockRemaining -= deltaSeconds;
            if (blockRemaining <= 1e-9) {
                blockRemaining = 0;
                ended = true;
            }
        }
        if (cooldownRemaining > 0) {
            cooldownRemaining -= deltaSeconds;
            if (cooldownRemaining <= 1e-9) {
                cooldownRemaining = 0;
            }
        }
        return ended;
    }

    public boolean isBlocking() {
        return blockRemaining > 1e-9;
    }

    public boolean wasIntercepted() {
        return intercepted;
    }

    public WeaponKind blockWeapon() {
        return blockWeapon;
    }

    public boolean blockEvolved() {
        return blockEvolved;
    }

    public double blockRemaining() {
        return blockRemaining;
    }

    public double cooldownRemaining() {
        return cooldownRemaining;
    }
}
