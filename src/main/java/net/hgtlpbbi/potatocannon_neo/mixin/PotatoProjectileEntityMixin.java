package net.hgtlpbbi.potatocannon_neo.mixin;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;

import net.hgtlpbbi.potatocannon_neo.ArcHandler;
import net.hgtlpbbi.potatocannon_neo.Config;
import net.hgtlpbbi.potatocannon_neo.Potatocannon_neo;
import net.hgtlpbbi.potatocannon_neo.ProjectileTypeData;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;

/**
 * 让土豆弹丸命中时可以使用数据包指定的伤害类型。
 * <p>
 * 原版路径只有一条：{@code PotatoProjectileEntity#onHitEntity} → {@code causePotatoDamage()}
 * → {@code CreateDamageSources.potatoCannon(level(), this, getOwner())}。这里在
 * {@code causePotatoDamage} 的 HEAD 上拦截，直接换掉返回的 {@link DamageSource}，
 * {@code onHitEntity} 与 {@code LivingEntity#hurt} 一行都不用改。
 * <p>
 * 保留 {@code causingEntity = getOwner()}、{@code directEntity = this} 的原始语义，
 * 所以依赖 {@code source.getDirectEntity() instanceof PotatoProjectileEntity} 的伤害分摊、
 * 无敌帧重置、击退归一化逻辑依然成立。
 */
@Mixin(PotatoProjectileEntity.class)
public abstract class PotatoProjectileEntityMixin {

    /** Create 自己的类型：命中它时原样退回，保证默认行为与不装模组时完全一致。 */
    private static final ResourceLocation POTATO_CANNON_TYPE = ResourceLocation.tryParse("create:potato_cannon");

    /** 同一个坏 id 只告警一次，避免刷屏。 */
    private static final Set<ResourceLocation> WARNED = ConcurrentHashMap.newKeySet();

    @Inject(method = "causePotatoDamage", at = @At("HEAD"), cancellable = true)
    private void pcn$damageType(CallbackInfoReturnable<DamageSource> cir) {
        PotatoProjectileEntity self = (PotatoProjectileEntity) (Object) this;

        ResourceLocation configured = ProjectileTypeData.damageTypeFor(self.getItem());
        ResourceLocation id = configured != null ? configured : Config.defaultDamageType;
        if (id == null || id.equals(POTATO_CANNON_TYPE)) {
            // 没配置、或配置成原版类型：走 Create 原本的路径，一个字节都不用改
            return;
        }

        Registry<DamageType> registry = self.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        Holder.Reference<DamageType> holder = registry
            .getHolder(ResourceKey.create(Registries.DAMAGE_TYPE, id))
            .orElse(null);
        if (holder == null) {
            if (WARNED.add(id)) {
                Potatocannon_neo.LOGGER.warn(
                    "[potatocannon_neo] 伤害类型 {} 不存在（数据包没加载？），本次回落 create:potato_cannon", id);
            }
            return;
        }

        cir.setReturnValue(new DamageSource(holder, self, self.getOwner()));
    }

    /**
     * 电弧光环：弹丸每刻末尾调用一次 {@link ArcHandler#onTick}，由它自己判断这一拍要不要放电。
     * <p>
     * 之所以挂在 {@code tick} 而不是命中回调上，是因为这个效果与"有没有打中东西"无关：
     * 弹丸只要还在飞，就应该每 {@code arc_interval_ticks} 刻电一次周围。
     */
    @Inject(method = "tick", at = @At("TAIL"))
    private void pcn$arcAura(CallbackInfo ci) {
        ArcHandler.onTick((PotatoProjectileEntity) (Object) this);
    }
}
