package com.roguelike.core.engine;

import com.roguelike.core.entity.*;
import java.util.List;
import java.util.function.BiConsumer;

public class CollisionSystem {
    public void resolve(PlayerActor player, List<EnemyActor> enemies, List<ProjectileEntity> projectiles,
                        List<RecoveryParticle> particles) {
        resolve(player, enemies, List.of(), projectiles, particles, null, null);
    }

    public void resolve(PlayerActor player,
                        List<EnemyActor> enemies,
                        List<DestructibleObstacle> obstacles,
                        List<ProjectileEntity> projectiles,
                        List<RecoveryParticle> particles,
                        BiConsumer<ProjectileEntity, AbstractCombatActor> onPlayerProjectileHit,
                        BiConsumer<ProjectileEntity, PlayerActor> onEnemyProjectileHit) {
        if (player == null || !player.isAlive()) return;

        for (ProjectileEntity p : projectiles) {
            if (!p.isAlive()) continue;
            if (!p.isFromPlayer() && p.intersects(player)) {
                if (onEnemyProjectileHit != null) {
                    onEnemyProjectileHit.accept(p, player);
                } else {
                    player.deductHp(p.getDamage());
                }
                p.destroy();
            } else if (p.isFromPlayer()) {
                boolean hitAny = false;
                for (EnemyActor e : enemies) {
                    if (e.isAlive() && p.intersects(e) && p.markHit(e.getId())) {
                        if (onPlayerProjectileHit != null) {
                            onPlayerProjectileHit.accept(p, e);
                        } else {
                            e.deductHp(p.getDamage());
                        }
                        hitAny = true;
                        if (!p.isPiercing()) {
                            p.destroy();
                            break;
                        }
                    }
                }
                if (!p.isAlive()) continue;
                for (DestructibleObstacle obs : obstacles) {
                    if (obs.isAlive() && p.intersects(obs) && p.markHit(obs.getId())) {
                        if (onPlayerProjectileHit != null) {
                            onPlayerProjectileHit.accept(p, obs);
                        } else {
                            obs.deductHp(p.getDamage());
                        }
                        if (!p.isPiercing()) {
                            p.destroy();
                            break;
                        }
                    }
                }
                if (hitAny && !p.isPiercing()) {
                    p.destroy();
                }
            }
        }

        for (RecoveryParticle pt : particles) {
            if (pt.isAlive() && pt.intersects(player)) {
                if (pt.getKind() == RecoveryParticle.Kind.HP) {
                    player.restoreHp(pt.getAmount());
                } else if (pt.getKind() == RecoveryParticle.Kind.MANA) {
                    player.restoreMana(pt.getAmount());
                }
                pt.destroy();
            }
        }
    }
}
