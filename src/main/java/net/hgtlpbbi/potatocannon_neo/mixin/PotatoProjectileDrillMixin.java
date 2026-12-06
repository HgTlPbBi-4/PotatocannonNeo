package net.hgtlpbbi.potatocannon_neo.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;

import net.hgtlpbbi.potatocannon_neo.DrillHandler;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 让弹丸按弹种数据里的 {@code drill} 值钻穿方块。
 *
 * <p>Create 的 {@code onHitBlock} 只做两件事：掉落弹药，然后 {@code kill()}。
 * 钻穿成功时这里把整个方法拦下（既不掉落弹药、也不死），让弹丸带着原来的速度继续飞；
 * 钻不动时什么都不做，交回原版流程——弹药照常掉，{@code kill()} 照常触发爆炸。
 */
@Mixin(PotatoProjectileEntity.class)
public abstract class PotatoProjectileDrillMixin {

	/** 懒初始化，避免 Mixin 字段初始化器的问题（也保证 /summon 出来的弹丸算得对）。 */
	@Unique
	private DrillHandler.State pcn$drillState;

	@Unique
	private DrillHandler.State pcn$drillState() {
		if (pcn$drillState == null) {
			pcn$drillState = new DrillHandler.State();
		}
		return pcn$drillState;
	}

	@Inject(method = "onHitBlock", at = @At("HEAD"), cancellable = true)
	private void pcn$drillThrough(BlockHitResult hit, CallbackInfo callback) {
		if (hit == null) {
			return;
		}
		DrillHandler.Outcome outcome = DrillHandler.process(pcn$drillState(), (PotatoProjectileEntity) (Object) this, hit);
		if (outcome == DrillHandler.Outcome.CONTINUE) {
			callback.cancel();
		}
	}
}
