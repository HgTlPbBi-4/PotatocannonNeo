package net.hgtlpbbi.potatocannon_neo;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 弹种文件里的爆炸字段：{@code explosion_radius}、{@code explosion_chance}、
 * {@code explosion_damage_multiplier}、{@code explosion_damage_type}、{@code explosion_fire}、
 * {@code explosion_breaks_blocks}、{@code explosion_damages_shooter}。
 *
 * <p>触发点有三个：命中方块、命中实体、以及 {@code lifetime} 到期静默消失的那一刻。
 *
 * <p>伤害公式沿用原版：{@code (e² + e) / 2 × 7 × radius + 1}，其中 {@code e = (1 - 距离 / (2 × radius)) × 视野遮挡系数}，
 * 再由 {@code explosion_damage_multiplier} 整体缩放。想调爆炸威力，调 {@code explosion_radius} 最直观，
 * 想只调伤害不动范围，就动倍率。
 *
 * <p>伤害类型默认 {@code minecraft:explosion}（带 {@code is_explosion} 标签，会被爆炸保护减免）；
 * 改成别的类型就完全按那个类型的标签走，例如 {@code minecraft:magic} 会无视护甲。
 *
 * <p>方块破坏走 {@link Level.ExplosionInteraction#BLOCK}（受 {@code blockExplosionDropDecay} 游戏规则影响），
 * 不破坏则用 {@link Level.ExplosionInteraction#NONE}。
 */
public final class PotatoExplosion {

    /** 同一个坏 id 只告警一次，避免刷屏。 */
    private static final Set<ResourceLocation> WARNED = ConcurrentHashMap.newKeySet();

    /**
     * 爆炸重入保护。
     *
     * <p>爆炸会伤害半径内的实体；如果这发弹丸自己（或同一次齐射的其它弹丸）被炸到，
     * 就会走 {@code hurt -> kill -> 再爆炸} 的递归，最终 StackOverflowError。
     * 爆炸只在服务端主线程执行，所以用一个静态布尔量就够了。
     */
    private static boolean exploding = false;

    private PotatoExplosion() {
    }

    /**
     * 按弹种数据尝试引爆这颗弹丸。
     *
     * @return 是否真的爆炸了（半径 ≤ 0、概率没中、非服务端都返回 false）
     */
    public static boolean explode(PotatoProjectileEntity projectile) {
        if (!Config.enabled) {
            return false;
        }
        if (exploding) {
            // 正处于另一场爆炸的伤害结算里，不再套娃
            return false;
        }
        if (projectile.isRemoved()) {
            return false;
        }
        if (!(projectile.level() instanceof ServerLevel level)) {
            return false;
        }

        ItemStack ammo = projectile.getItem();
        float radius = (float) ProjectileTypeData.explosionRadiusFor(ammo);
        if (!(radius > 0.0f) || Float.isNaN(radius) || Float.isInfinite(radius)) {
            return false;
        }

        double chance = ProjectileTypeData.explosionChanceFor(ammo);
        if (chance <= 0.0) {
            return false;
        }
        if (chance < 1.0 && level.random.nextDouble() >= chance) {
            return false;
        }

        Entity owner = projectile.getOwner();
        boolean damagesShooter = ProjectileTypeData.explosionDamagesShooterFor(ammo, Config.explosionDamagesShooter);
        float multiplier = (float) ProjectileTypeData.explosionDamageMultiplierFor(ammo);
        Vec3 center = projectile.position();

        exploding = true;
        try {
            if (Config.debug) {
                Potatocannon_neo.LOGGER.info("[potatocannon_neo] 爆炸：半径 {}，位置 {}，伤害类型 {}，破坏方块 {}，引燃 {}，伤害射手 {}",
                    radius, center, ProjectileTypeData.explosionDamageTypeFor(ammo) == null
                        ? ProjectileTypeData.VANILLA_EXPLOSION : ProjectileTypeData.explosionDamageTypeFor(ammo),
                    ProjectileTypeData.explosionBreaksBlocksFor(ammo), ProjectileTypeData.explosionFireFor(ammo),
                    damagesShooter);
            }
            level.explode(projectile, damageSource(level, ammo, projectile, owner),
                new Calculator(projectile, owner, damagesShooter, multiplier), center.x, center.y, center.z,
                radius, ProjectileTypeData.explosionFireFor(ammo),
                ProjectileTypeData.explosionBreaksBlocksFor(ammo) ? Level.ExplosionInteraction.BLOCK
                    : Level.ExplosionInteraction.NONE);
        } finally {
            exploding = false;
        }
        return true;
    }

    /** 取伤害类型：数据包没配就用 {@code minecraft:explosion}；配了但不存在时告警并回落。 */
    private static DamageSource damageSource(ServerLevel level, ItemStack ammo, Entity direct, Entity owner) {
        ResourceLocation id = ProjectileTypeData.explosionDamageTypeFor(ammo);
        if (id == null) {
            id = ProjectileTypeData.VANILLA_EXPLOSION;
        }
        Registry<DamageType> registry = level.registryAccess()
            .registryOrThrow(Registries.DAMAGE_TYPE);
        Holder.Reference<DamageType> holder = registry
            .getHolder(ResourceKey.create(Registries.DAMAGE_TYPE, id))
            .orElse(null);
        if (holder == null) {
            if (WARNED.add(id)) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 爆炸伤害类型 {} 不存在（数据包没加载？），本次回落 minecraft:explosion",
                    id);
            }
            holder = registry.getHolderOrThrow(
                ResourceKey.create(Registries.DAMAGE_TYPE, ProjectileTypeData.VANILLA_EXPLOSION));
        }
        // 与 Create 的 potatoCannon(level, 弹丸, 射手) 顺序一致：directEntity = 弹丸，causingEntity = 射手
        return new DamageSource(holder, direct, owner);
    }

    /** 负责"不伤射手""不伤弹丸自己"以及爆炸伤害倍率。 */
    private static final class Calculator extends ExplosionDamageCalculator {

        private final Entity projectile;
        private final Entity owner;
        private final boolean damagesShooter;
        private final float multiplier;

        private Calculator(Entity projectile, Entity owner, boolean damagesShooter, float multiplier) {
            this.projectile = projectile;
            this.owner = owner;
            this.damagesShooter = damagesShooter;
            this.multiplier = multiplier;
        }

        @Override
        public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
            if (entity == this.projectile) {
                return false;
            }
            // 同一次齐射的其它弹丸也不炸：否则会一发接一发地连锁引爆，
            // 既容易触发极深的递归，也没什么实际收益
            if (entity instanceof PotatoProjectileEntity) {
                return false;
            }
            if (!this.damagesShooter && this.owner != null && entity == this.owner) {
                return false;
            }
            return super.shouldDamageEntity(explosion, entity);
        }

        @Override
        public float getEntityDamageAmount(Explosion explosion, Entity entity) {
            // 原版的默认实现不会回头调 shouldDamageEntity，必须在这里自己挡一次，
            // 否则"不伤弹丸自己"的规则会被绕过，进而 hurt -> kill -> 爆炸 无限递归
            if (!shouldDamageEntity(explosion, entity)) {
                return 0.0f;
            }
            float base = super.getEntityDamageAmount(explosion, entity);
            float scaled = base * this.multiplier;
            if (Float.isNaN(scaled) || Float.isInfinite(scaled)) {
                return 0.0f;
            }
            return Math.max(0.0f, scaled);
        }
    }
}
