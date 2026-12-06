package net.hgtlpbbi.potatocannon_neo.mixin;

import java.util.Locale;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;

import net.hgtlpbbi.potatocannon_neo.Config;
import net.hgtlpbbi.potatocannon_neo.Potatocannon_neo;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 排查用：只在 {@code debugLog = true} 时打印。
 * <p>
 * 打印三类信息：
 * <ul>
 * <li>出膛：开火者 yaw/pitch、视向量、生成位置、实际速度（见 {@code PotatoCannonItemMixin}）；</li>
 * <li>飞行：前 {@link #TRACE_TICKS} 刻每刻的位置与速度；</li>
 * <li>命中：撞方块与撞实体时的位置、速度、刻数。</li>
 * </ul>
 * 全部以 {@code [pcn-debug]} 开头，方便在 latest.log 里搜索。
 */
@Mixin(PotatoProjectileEntity.class)
public abstract class PotatoProjectileDebugMixin {

    /** 只追踪出膛后的前几刻，避免刷屏。 */
    private static final int TRACE_TICKS = 10;

    @Inject(method = "tick", at = @At("HEAD"))
    private void pcn$logTick(CallbackInfo callback) {
        if (!Config.debug) {
            return;
        }
        PotatoProjectileEntity self = (PotatoProjectileEntity) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }
        if (self.tickCount > TRACE_TICKS) {
            return;
        }
        Vec3 pos = self.position();
        Vec3 vel = self.getDeltaMovement();
        Potatocannon_neo.LOGGER.info(
            "[pcn-debug] fly tick={} pos={} vel={} speed={}",
            self.tickCount, vec(pos), vec(vel), num(vel.length()));
    }

    @Inject(method = "onHitBlock", at = @At("HEAD"))
    private void pcn$logHitBlock(BlockHitResult hit, CallbackInfo callback) {
        if (!Config.debug) {
            return;
        }
        PotatoProjectileEntity self = (PotatoProjectileEntity) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }
        Potatocannon_neo.LOGGER.info(
            "[pcn-debug] hit-block tick={} block={} hitPos={} pos={} vel={}",
            self.tickCount, hit.getBlockPos().toShortString(), vec(hit.getLocation()),
            vec(self.position()), vec(self.getDeltaMovement()));
    }

    @Inject(method = "onHitEntity", at = @At("HEAD"))
    private void pcn$logHitEntity(EntityHitResult hit, CallbackInfo callback) {
        if (!Config.debug) {
            return;
        }
        PotatoProjectileEntity self = (PotatoProjectileEntity) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }
        Potatocannon_neo.LOGGER.info(
            "[pcn-debug] hit-entity tick={} entity={} pos={} vel={}",
            self.tickCount, hit.getEntity(), vec(self.position()), vec(self.getDeltaMovement()));
    }

    private static String vec(Vec3 vector) {
        return "(" + num(vector.x) + ", " + num(vector.y) + ", " + num(vector.z) + ")";
    }

    private static String num(double value) {
        return String.format(Locale.ROOT, "%.5f", value);
    }
}
