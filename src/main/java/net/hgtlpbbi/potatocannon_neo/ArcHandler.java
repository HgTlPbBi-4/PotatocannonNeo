package net.hgtlpbbi.potatocannon_neo;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.simibubi.create.api.equipment.potatoCannon.PotatoCannonProjectileType;
import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;

import net.hgtlpbbi.potatocannon_neo.network.ArcSyncPayload;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 电弧：弹丸只要还活着，就按 {@code arc_interval_ticks} 的节奏对周围目标放电（光环式），
 * 与是否命中无关；命中、撞墙或寿命到期后弹丸消失，放电自然停止。
 * <p>
 * 每次放电的服务端流程：以弹丸当前位置为球心、{@code arc_range} 为半径取最近的
 * {@code arc_max_targets} 个活着的生物 → 按 {@code arc_chance} 掷骰（逐目标或整批，见配置
 * {@code arcChancePerTarget}）→ 命中者吃 {@code 弹种单颗伤害 × arc_damage_multiplier} →
 * 给附近玩家发一条电弧渲染包。
 * <p>
 * 伤害源把 {@code directEntity} 留空：这样 {@link SplitDamageHandler} 不会把电弧当成炮弹再除一次，
 * 也不会去清目标的受击无敌帧（电弧沿用目标原本的无敌帧节奏）。
 * <p>
 * 整个功能只在装了 {@code lightningsuperpeashooter} 时生效，视觉部分见
 * {@code client/ArcClientRenderer}（反射调用它的闪电链渲染器）。
 */
public final class ArcHandler {

    /** 联动目标模组的 id。 */
    public static final String TARGET_MOD_ID = "lightningsuperpeashooter";

    /** 电弧渲染包里的存活刻数，与目标模组保持一致。 */
    private static final int ARC_MAX_AGE = 2;

    /** 把电弧发包给多远的玩家（格）。 */
    private static final double VIEW_RADIUS = 64.0;

    /** 同一个坏伤害类型只告警一次，避免每刻刷屏。 */
    private static final Set<ResourceLocation> WARNED = ConcurrentHashMap.newKeySet();

    private ArcHandler() {
    }

    /**
     * 弹丸每刻调用一次；只有"到了放电刻"才会真正做事。
     *
     * @param projectile 当前弹丸
     */
    public static void onTick(PotatoProjectileEntity projectile) {
        if (!Config.enabled || projectile.isRemoved()) {
            return;
        }
        if (!(projectile.level() instanceof ServerLevel level)) {
            return;
        }
        if (!ModList.get().isLoaded(TARGET_MOD_ID)) {
            return;
        }

        ItemStack ammo = projectile.getItem();
        if (!ProjectileTypeData.arcFor(ammo)) {
            return;
        }

        int interval = Math.max(1, ProjectileTypeData.arcIntervalFor(ammo));
        if (projectile.tickCount <= 0 || projectile.tickCount % interval != 0) {
            return;
        }

        double radius = ProjectileTypeData.arcRangeFor(ammo);
        int maxTargets = ProjectileTypeData.arcMaxTargetsFor(ammo);
        double multiplier = ProjectileTypeData.arcDamageMultiplierFor(ammo);
        if (radius <= 0.0 || maxTargets <= 0 || multiplier <= 0.0) {
            return;
        }

        float damage = perPulseDamage(projectile, ammo, multiplier);
        if (damage <= 0.0F) {
            return;
        }

        Vec3 center = projectile.position();
        AABB box = new AABB(
            center.x - radius, center.y - radius, center.z - radius,
            center.x + radius, center.y + radius, center.z + radius);

        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                candidate -> candidate.isAlive() && !candidate.isSpectator()
                    && candidate != projectile.getOwner())
            .stream()
            .sorted(Comparator.comparingDouble(candidate -> candidate.distanceToSqr(center)))
            .limit(maxTargets)
            .toList();
        if (targets.isEmpty()) {
            return;
        }

        double chance = ProjectileTypeData.arcChanceFor(ammo);
        boolean perTarget = Config.arcChancePerTarget;
        boolean pulseRoll = !perTarget && level.random.nextDouble() < chance;
        DamageSource source = damageSource(level, projectile, ammo);

        for (LivingEntity victim : targets) {
            if (perTarget) {
                if (level.random.nextDouble() >= chance) {
                    continue;
                }
            } else if (!pulseRoll) {
                break;
            }
            Vec3 end = victim.position().add(0.0, victim.getBbHeight() * 0.5, 0.0);
            PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z, VIEW_RADIUS,
                new ArcSyncPayload(center.x, center.y, center.z, end.x, end.y, end.z, ARC_MAX_AGE));
            victim.hurt(source, damage);
        }
    }

    /** 单颗弹丸的伤害（总伤 / (分裂数 × 连发数)）再乘以电弧倍率。 */
    private static float perPulseDamage(PotatoProjectileEntity projectile, ItemStack ammo, double multiplier) {
        PotatoCannonProjectileType type = projectile.getProjectileType();
        if (type == null) {
            return 0.0F;
        }
        double divisor = (double) Math.max(1, type.split())
            * Math.max(1, ProjectileTypeData.burstFor(ammo));
        return (float) (type.damage() / divisor * multiplier);
    }

    /** 电弧的伤害源：directEntity 留空（不触发分摊与无敌帧重置），造成者是射手。 */
    private static DamageSource damageSource(ServerLevel level, PotatoProjectileEntity projectile, ItemStack ammo) {
        ResourceLocation id = ProjectileTypeData.arcDamageTypeFor(ammo);
        if (id == null) {
            id = ProjectileTypeData.VANILLA_MAGIC;
        }
        Holder.Reference<DamageType> holder = level.registryAccess()
            .registryOrThrow(Registries.DAMAGE_TYPE)
            .getHolder(ResourceKey.create(Registries.DAMAGE_TYPE, id))
            .orElse(null);
        if (holder == null) {
            if (WARNED.add(id)) {
                Potatocannon_neo.LOGGER.warn(
                    "[potatocannon_neo] 电弧伤害类型 {} 不存在（数据包没加载？），本次回落 minecraft:magic", id);
            }
            holder = level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, ProjectileTypeData.VANILLA_MAGIC));
        }
        return new DamageSource(holder, null, projectile.getOwner());
    }
}
