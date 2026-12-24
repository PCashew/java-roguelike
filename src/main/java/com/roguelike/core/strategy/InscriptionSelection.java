package com.roguelike.core.strategy;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.weapon.WeaponKind;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** 本局免费刻印选择。只记已完成的步数，刻印始终从 C 读取。 */
public final class InscriptionSelection {
    public interface Slots {
        ElementType getInscription(WeaponKind kind, int slotIndex);

        /** 成功写入后由 C 同步通知 onInscriptionsChanged，失败时保持原槽不变。 */
        boolean equipInscription(WeaponKind kind, int slotIndex, ElementType element);
    }

    public enum Phase {
        SWORD_PRIMARY(WeaponKind.SWORD, 0), BOW_PRIMARY(WeaponKind.BOW, 0),
        CHALLENGE(null, -1),
        SWORD_SECONDARY(WeaponKind.SWORD, 1), BOW_SECONDARY(WeaponKind.BOW, 1),
        READY(null, -1), FAILED(null, -1);

        public final WeaponKind weapon;
        public final int slot;

        Phase(WeaponKind weapon, int slot) {
            this.weapon = weapon;
            this.slot = slot;
        }
    }

    private final DungeonRuntime dungeon;
    private final Slots slots;
    private final BooleanSupplier challengeCompleted;
    private final Runnable rebuildBakedStats;
    private int completedSlots;
    private boolean submitting;
    private Throwable failure;

    InscriptionSelection(DungeonRuntime dungeon, Slots slots, BooleanSupplier challengeCompleted,
                         Runnable rebuildBakedStats) {
        this.dungeon = dungeon;
        this.slots = slots;
        this.challengeCompleted = challengeCompleted;
        this.rebuildBakedStats = rebuildBakedStats;
    }

    /** 严重异常后由 A 停止本局，核实 C 槽位和 B 缓存，不自动补写。 */
    public Throwable failure() {
        return failure;
    }

    public Phase phase() {
        if (failure != null) return Phase.FAILED;
        if (completedSlots == 0) return Phase.SWORD_PRIMARY;
        if (completedSlots == 1) return Phase.BOW_PRIMARY;
        if (!challengeCompleted.getAsBoolean()) return Phase.CHALLENGE;
        if (dungeon.getCurrentRoomRef().stage() == 1 || completedSlots == 4) return Phase.READY;
        return completedSlots == 2 ? Phase.SWORD_SECONDARY : Phase.BOW_SECONDARY;
    }

    /** 只表示开局和跨层选择已就绪，战斗启动仍由 A 决定。 */
    public boolean readyForBattle() {
        return !submitting && phase() == Phase.READY;
    }

    public boolean usesSlots(Slots source) {
        return slots == source;
    }

    public int completedSlots() {
        return completedSlots;
    }

    boolean canOpenChallenge() {
        return !submitting && phase() == Phase.CHALLENGE && atEntrance(1);
    }

    private boolean atEntrance(int stage) {
        RoomRef room = dungeon.getCurrentRoomRef();
        return room.stage() == stage && room.roomIndex() == 1 && !dungeon.getState(room).completed();
    }

    public Set<ElementType> choices() {
        if (submitting) return Set.of();
        return available();
    }

    private Set<ElementType> available() {
        Phase step = phase();
        WeaponKind kind = step.weapon;
        if (kind == null || !atEntrance(step.slot + 1)
            || slots.getInscription(kind, step.slot) != null) return Set.of();

        EnumSet<ElementType> options = EnumSet.allOf(ElementType.class);
        if (step.slot == 1) {
            ElementType primary = slots.getInscription(kind, 0);
            if (primary == null) return Set.of();
            options.remove(primary);
        }
        return Set.copyOf(options);
    }

    public ActionResult select(WeaponKind kind, int slotIndex, ElementType element) {
        Phase step = phase();
        if (submitting || kind == null || kind != step.weapon || slotIndex != step.slot || element == null) {
            return new ActionResult(false, "Unexpected inscription choice");
        }
        submitting = true;
        try {
            if (!available().contains(element) || !slots.equipInscription(kind, slotIndex, element)) {
                return new ActionResult(false, "Inscription unavailable or rejected");
            }
            // C 已写入。即使 B 刷新异常也不能再次发放本槽。
            completedSlots++;
            rebuildBakedStats.run();
            return new ActionResult(true, "");
        } catch (RuntimeException | Error cause) {
            failure = cause;
            throw cause;
        } finally {
            submitting = false;
        }
    }
}
