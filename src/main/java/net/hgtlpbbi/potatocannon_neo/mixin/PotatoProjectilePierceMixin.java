package net.hgtlpbbi.potatocannon_neo.mixin;

import java.util.HashSet;
import java.util.Set;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;

import net.hgtlpbbi.potatocannon_neo.Config;
import net.hgtlpbbi.potatocannon_neo.Potatocannon_neo;
import net.hgtlpbbi.potatocannon_neo.ProjectileDropControl;
import net.hgtlpbbi.potatocannon_neo.ProjectileTypeData;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

/**
 * 让弹丸按弹种数据里的 {@code "pierce"} 值穿透多个目标。
 *
 * <p>Create 的 {@code onHitEntity} 里一共有三处 {@code kill()}：目标被 {@code hurt()} 挡下时、
 * 目标不是 {@code LivingEntity} 时、以及正常命中收尾时。基类 {@code AbstractHurtingProjectile}
 * 与 {@code Projectile} 都不会在命中时销毁自己，所以"穿透"只需要在还有预算时跳过这三处
 * {@code kill()}，不必重建实体，也不必改移动逻辑。
 *
 * <p>同一发弹丸的掉落（{@code recoverItem()} / {@code spawnAtLocation()}）也要在"这一发还没结束"
 * 时跳过，否则每穿一个目标就回收一份物品，等于无限弹药。
 */
@Mixin(PotatoProjectileEntity.class)
public abstract class PotatoProjectilePierceMixin implements ProjectileDropControl {

	/** 连发后续轮次的弹丸：命中时不要掉落、也不要走「土豆回收」。 */
	@Unique
	private boolean pcn$suppressDrops;

	@Override
	public void pcn$setSuppressDrops(boolean suppress) {
		pcn$suppressDrops = suppress;
	}

	@Override
	public boolean pcn$getSuppressDrops() {
		return pcn$suppressDrops;
	}

    @Unique
    private static final String TARGET_KILL =
        "Lcom/simibubi/create/content/equipment/potatoCannon/PotatoProjectileEntity;kill()V";

    @Unique
    private static final String TARGET_RECOVER_ITEM =
        "Lcom/simibubi/create/content/equipment/potatoCannon/PotatoProjectileEntity;recoverItem()V";

    @Unique
    private static final String TARGET_SPAWN_AT_LOCATION =
        "Lcom/simibubi/create/content/equipment/potatoCannon/PotatoProjectileEntity;spawnAtLocation"
            + "(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/entity/item/ItemEntity;";

    /** 预算是否已经从弹种数据里读出来了（懒初始化，这样 /summon 出来的弹丸也算得对）。 */
    @Unique
    private boolean pcn$pierceInitialized;

    /** 还能额外穿透几个目标。0 = 原版行为。 */
    @Unique
    private int pcn$pierceLeft;

    /** 已经穿过的实体 id，防止同一发弹丸对同一个目标反复触发命中。 */
    @Unique
    private Set<Integer> pcn$pierced;

    /** 本次命中是否选择了"穿过去"，供同一方法内的掉落判断使用。 */
    @Unique
    private boolean pcn$keepFlying;

    @Unique
    private void pcn$ensureInitialized(PotatoProjectileEntity self) {
        if (pcn$pierceInitialized) {
            return;
        }
        pcn$pierceInitialized = true;
        pcn$pierceLeft = ProjectileTypeData.pierceFor(self.getItem());
        pcn$pierced = new HashSet<>();
        if (pcn$pierceLeft > 0 && Config.debug) {
            Potatocannon_neo.LOGGER.info("[potatocannon_neo] 这发弹丸获得 {} 层穿透", pcn$pierceLeft);
        }
    }

    @Inject(method = "onHitEntity", at = @At("HEAD"), cancellable = true)
    private void pcn$beforeHit(EntityHitResult ray, CallbackInfo callback) {
        PotatoProjectileEntity self = (PotatoProjectileEntity) (Object) this;
        pcn$ensureInitialized(self);
        pcn$keepFlying = false;

        if (ray == null || ray.getEntity() == null) {
            return;
        }
        if (!pcn$pierced.add(ray.getEntity().getId())) {
            // 这一发已经处理过这个目标（穿透过程中可能连续几 tick 压在同一个实体上），整段跳过
            callback.cancel();
        }
    }

    @WrapOperation(method = "onHitEntity", at = @At(value = "INVOKE", target = TARGET_KILL))
    private void pcn$maybeKill(PotatoProjectileEntity self, Operation<Void> original) {
        if (pcn$pierceLeft > 0) {
            pcn$pierceLeft--;
            pcn$keepFlying = true;
            if (Config.debug) {
                Potatocannon_neo.LOGGER.info("[potatocannon_neo] 穿透一层，剩余 {}", pcn$pierceLeft);
            }
            return;
        }
        original.call(self);
    }

    @WrapOperation(method = "onHitEntity", at = @At(value = "INVOKE", target = TARGET_RECOVER_ITEM))
    private void pcn$maybeRecoverItem(PotatoProjectileEntity self, Operation<Void> original) {
        if (pcn$suppressDrops || pcn$pierceLeft > 0 || pcn$keepFlying) {
            return;
        }
        original.call(self);
    }

    @WrapOperation(method = "onHitEntity", at = @At(value = "INVOKE", target = TARGET_SPAWN_AT_LOCATION))
    private ItemEntity pcn$maybeSpawnAtLocation(PotatoProjectileEntity self, ItemStack stack,
        Operation<ItemEntity> original) {
        if (pcn$suppressDrops || pcn$pierceLeft > 0 || pcn$keepFlying) {
            return null;
        }
        return original.call(self, stack);
    }
}
