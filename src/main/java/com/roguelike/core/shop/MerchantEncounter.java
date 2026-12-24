package com.roguelike.core.shop;

import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomRef;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/** 每局只绑定一个地图和一次成功启动的行商战。 */
public final class MerchantEncounter {
    public interface World {
        boolean startMerchantBoss(RoomRef room, String encounterId);

        /** 同一编号幂等。包括写入实体后响应丢失的重试，不能重建已生成或已领取的实体。 */
        boolean spawnMerchantDrops(RoomRef room, String encounterId, MerchantDropBundle bundle);
    }

    private final DungeonRuntime dungeon;
    private final World world;
    private final int goldAmount;
    private PlayerResourceSnapshot death;
    private MerchantDropBundle bundle;
    private boolean spawned;
    private boolean clearanceReceived;
    private boolean cleared;
    private RoomRef room;
    private String id;

    public MerchantEncounter(DungeonRuntime dungeon, World world) {
        this(dungeon, world, 100);
    }

    public MerchantEncounter(DungeonRuntime dungeon, World world, int goldAmount) {
        if (goldAmount < 0) throw new IllegalArgumentException("Negative gold");
        this.goldAmount = goldAmount;
        this.dungeon = Objects.requireNonNull(dungeon);
        this.world = Objects.requireNonNull(world);
    }

    boolean start(DungeonRuntime currentRun, RoomRef here) {
        if (dungeon != currentRun || started()) return false;
        String key = UUID.randomUUID().toString();
        if (!dungeon.startMerchantBattle(here, key, () -> world.startMerchantBoss(here, key),
            () -> clearanceReceived && spawned)) return false;
        room = here;
        id = key;
        return true;
    }

    boolean belongsTo(DungeonRuntime run) { return dungeon == run; }

    boolean matches(String key) { return id != null && id.equals(key); }

    MerchantDropBundle cached(String key) { return matches(key) ? bundle : null; }

    MerchantDropBundle recordDeath(String key, PlayerResourceSnapshot snapshot) {
        if (!matches(key) || snapshot == null || !room.equals(dungeon.getCurrentRoomRef())) return null;
        if (bundle == null) {
            death = snapshot;
            BigDecimal red = death.maxHp().subtract(death.hp()).divide(BigDecimal.TEN);
            BigDecimal blue = death.maxMana().subtract(death.mana()).divide(BigDecimal.TEN);
            bundle = new MerchantDropBundle(goldAmount, red, blue);
        }
        return bundle;
    }

    boolean spawn(String key) {
        if (cached(key) == null) return false;
        if (spawned) return true;
        if (!room.equals(dungeon.getCurrentRoomRef()) || !dungeon.isDoorsLocked()) return false;
        spawned = world.spawnMerchantDrops(room, id, bundle);
        return spawned;
    }

    boolean clear(String key) {
        if (cleared || cached(key) == null) return false;
        clearanceReceived = true;
        return finishIfReady();
    }

    boolean finishIfReady() {
        if (cleared || !clearanceReceived || !spawned || !dungeon.finishMerchantBattle(room, id).success()) {
            return false;
        }
        cleared = true;
        return true;
    }

    /** 作为第四阶段生成器的 merchantRewardAvailable 使用。实体拾取资格另由 A 检查。 */
    public boolean canPickUpOrb(String key) { return spawned && matches(key); }

    boolean cleared() { return cleared; }
    boolean started() { return id != null; }
    String id() { return id; }
}
