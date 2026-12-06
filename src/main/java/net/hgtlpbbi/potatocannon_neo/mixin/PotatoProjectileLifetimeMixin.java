package net.hgtlpbbi.potatocannon_neo.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;

import net.hgtlpbbi.potatocannon_neo.PotatoExplosion;
import net.hgtlpbbi.potatocannon_neo.ProjectileTypeData;

/**
 * 弹种文件里的 {@code lifetime} 字段：弹丸从出膛算起最多存活多少刻，到点静默消失。
 *
 * <p>0（或不写）表示不限，也就是原版行为——只会在撞到方块/实体时消失。
 *
 * <p>只在服务端判定：客户端拿不到数据重载的结果，若两端都判会不同步；客户端实体由服务端 kill 的网络包移除。
 *
 * <p>粘性弹（{@code sticky: true}）粘住实体后不计时，否则粘在怪身上的弹丸会到点凭空消失。
 */
@Mixin(PotatoProjectileEntity.class)
public abstract class PotatoProjectileLifetimeMixin {

    /** 还没读过数据时是 -1；0 表示不限。 */
    @Unique
    private int pcn$lifetime = -1;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void pcn$expireByLifetime(CallbackInfo callback) {
        PotatoProjectileEntity self = (PotatoProjectileEntity) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }
        if (pcn$lifetime < 0) {
            pcn$lifetime = ProjectileTypeData.lifetimeFor(self.getItem());
        }
        if (pcn$lifetime <= 0) {
            return;
        }
        if (self.getStuckEntity() != null) {
            return;
        }
        if (self.tickCount < pcn$lifetime) {
            return;
        }
        PotatoExplosion.explode(self);
        self.kill();
        callback.cancel();
    }
}
