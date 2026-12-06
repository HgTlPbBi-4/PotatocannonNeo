package net.hgtlpbbi.potatocannon_neo.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;

import net.hgtlpbbi.potatocannon_neo.PotatoExplosion;
import net.minecraft.world.entity.Entity;

/**
 * 爆炸的唯一触发点：土豆弹丸 {@code kill()} 的那一刻。
 *
 * <p>之所以不再挂在 {@code onHitBlock} / {@code onHitEntity} 的 HEAD 上，是因为钻地会在 HEAD 把
 * 整个方法拦下来——若爆炸也挂在 HEAD，每钻掉一格都会先炸一次。挂在 {@code kill()} 上就天然解决了
 * 顺序问题：钻穿时不调用 {@code kill()}，所以不炸；钻不动、寿命到期、被其它伤害打死时都会走
 * {@code kill()}，于是都会炸。
 */
@Mixin(Entity.class)
public abstract class EntityKillMixin {

	@Inject(method = "kill", at = @At("HEAD"))
	private void pcn$explodeOnDeath(CallbackInfo callback) {
		if ((Object) this instanceof PotatoProjectileEntity projectile) {
			PotatoExplosion.explode(projectile);
		}
	}
}
