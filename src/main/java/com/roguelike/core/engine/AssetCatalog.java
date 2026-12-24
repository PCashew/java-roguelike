package com.roguelike.core.engine;

import com.roguelike.core.ai.EnemyFactory;

import java.net.URL;
import java.util.EnumMap;
import java.util.Map;

/**
 * 成员A资源索引表（纯标准库，无 JavaFX 强依赖）。
 * 统一管理 sprites / audio 的类路径、精灵图网格规格及事件音效映射。
 */
public final class AssetCatalog {

    public record SpriteSpec(String resourcePath, int cols, int rows) {
        public boolean isAnimatedWalkSheet() {
            return cols == 3 && rows == 4;
        }
    }

    public enum BgmTrack {
        DAOZHONG("/assets/audio/bgm/daozhong.mp3"),
        SHANGDIAN("/assets/audio/bgm/shangdian.mp3"),
        XINGSHANG("/assets/audio/bgm/xingshang.mp3"),
        BOSS_HELLO("/assets/audio/bgm/boss.mp3");

        private final String resourcePath;

        BgmTrack(String resourcePath) {
            this.resourcePath = resourcePath;
        }

        public String getResourcePath() {
            return resourcePath;
        }
    }

    public enum SeTrack {
        STAGGER("/assets/audio/se/zhenchan.mp3", 100L),
        PROJECTILE("/assets/audio/se/touzhiwu.mp3", 160L);

        private final String resourcePath;
        private final long cooldownMs;

        SeTrack(String resourcePath, long cooldownMs) {
            this.resourcePath = resourcePath;
            this.cooldownMs = cooldownMs;
        }

        public String getResourcePath() {
            return resourcePath;
        }

        public long getCooldownMs() {
            return cooldownMs;
        }
    }

    public static final SpriteSpec PLAYER_SPRITE = new SpriteSpec("/assets/sprites/Actor1.png", 1, 4);
    public static final SpriteSpec OBSTACLE_SPRITE = new SpriteSpec("/assets/sprites/xiangzi.png", 1, 1);
    public static final SpriteSpec MERCHANT_BOSS_SPRITE = new SpriteSpec("/assets/sprites/xingshang.png", 3, 4);
    public static final SpriteSpec HELLO_BOSS_SPRITE = new SpriteSpec("/assets/sprites/yiwu.png", 3, 4);

    private static final Map<EnemyFactory.EnemyKind, SpriteSpec> ENEMY_SPRITES = new EnumMap<>(EnemyFactory.EnemyKind.class);
    private static final Map<GameEvent.Type, SeTrack> EVENT_SE_MAP = new EnumMap<>(GameEvent.Type.class);

    static {
        ENEMY_SPRITES.put(EnemyFactory.EnemyKind.SLIME, new SpriteSpec("/assets/sprites/shilaimu.png", 3, 4));
        ENEMY_SPRITES.put(EnemyFactory.EnemyKind.SKELETON_ARCHER, new SpriteSpec("/assets/sprites/kulou.png", 3, 4));
        ENEMY_SPRITES.put(EnemyFactory.EnemyKind.ARMORED_KNIGHT, new SpriteSpec("/assets/sprites/qishi.png", 3, 4));

        EVENT_SE_MAP.put(GameEvent.Type.ENEMY_STAGGERED, SeTrack.STAGGER);
        EVENT_SE_MAP.put(GameEvent.Type.PROJECTILE_FIRED, SeTrack.PROJECTILE);
    }

    private AssetCatalog() {
    }

    public static SpriteSpec getEnemySprite(EnemyFactory.EnemyKind kind) {
        return ENEMY_SPRITES.get(kind);
    }

    public static SeTrack getSeForEvent(GameEvent.Type eventType) {
        return EVENT_SE_MAP.get(eventType);
    }

    public static URL resolveResource(String resourcePath) {
        return AssetCatalog.class.getResource(resourcePath);
    }
}
