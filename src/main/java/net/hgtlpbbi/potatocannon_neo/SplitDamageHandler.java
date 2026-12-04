package net.hgtlpbbi.potatocannon_neo;

import com.simibubi.create.api.equipment.potatoCannon.PotatoCannonProjectileType;
import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 把 Create 马铃薯加农炮"每颗弹丸都吃满伤"改成"总伤害守恒"。
 * <p>
 * Create 的开火循环（PotatoCannonItem#use）会为 split 生成 N 个独立弹丸实体，而每个实体命中时
 * 都拿完整的 {@code type.damage()}（PotatoProjectileEntity#onHitEntity），所以只要命中一颗就等于全伤。
 * 连发（burst）又会在之后几个 tick 里重复整轮开火，于是总数还要再乘上 burst。
 * 这里在命中结算时把伤害除以 {@code split × burst}，让"命中几颗就拿几份"。
 * <p>
 * 全程只用 NeoForge 事件，不 Mixin、不碰 Create 的 jar、不需要数据包。
 */
@EventBusSubscriber(modid = Potatocannon_neo.MODID)
public final class SplitDamageHandler {

    /** 一次命中的摊平信息：弹种与总除数（split × burst）。 */
    private record Shot(PotatoCannonProjectileType type, int divisor) {
    }

    /** 一次命中之后紧接着发生的那次击退，要除以的倍数。只在同一游戏刻内有效。 */
    private record PendingKnockback(long gameTime, int divisor) {
    }

    /** 键是受击者，值是它刚刚吃到的加农炮命中的信息。Entity 未重写 equals，天然是身份语义。 */
    private static final Map<LivingEntity, PendingKnockback> PENDING_KNOCKBACKS = new WeakHashMap<>();

    private SplitDamageHandler() {
    }

    /**
     * 只有直接伤害来源是马铃薯弹丸、且 {@code split × burst > 1} 时才返回摊平信息。
     * 普通单发弹种（split == 1、burst == 1）返回 null，行为保持原样。
     */
    private static Shot shotOf(DamageSource source) {
        if (!(source.getDirectEntity() instanceof PotatoProjectileEntity projectile)) {
            return null;
        }
        PotatoCannonProjectileType type = projectile.getProjectileType();
        if (type == null) {
            return null;
        }
        int burst = Math.max(1, ProjectileTypeData.burstFor(projectile.getItem()));
        int divisor = type.split() * burst;
        if (divisor <= 1) {
            return null;
        }
        return new Shot(type, divisor);
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!Config.enabled) {
            return;
        }
        Shot shot = shotOf(event.getSource());
        if (shot == null) {
            return;
        }

        // 护甲之前的除法：每颗弹丸各自吃一遍护甲
        if (Config.divisionMode == Config.DivisionMode.BEFORE_ARMOR) {
            float before = event.getAmount();
            event.setAmount(before / shot.divisor());
            if (Config.debug) {
                Potatocannon_neo.LOGGER.info("[potatocannon_neo] BEFORE_ARMOR 除数={} {} -> {}",
                    shot.divisor(), before, before / shot.divisor());
            }
        }

        // 命中后把无敌帧写成 0，否则同一轮里第 2、3 颗会被 "invulnerableTime > 10" 挡掉
        if (Config.resetInvulnerability) {
            event.setInvulnerabilityTicks(0);
        }

        if (Config.normalizeKnockback) {
            LivingEntity target = event.getEntity();
            PENDING_KNOCKBACKS.put(target,
                new PendingKnockback(target.level().getGameTime(), shot.divisor()));
        }
    }

    @SubscribeEvent
    public static void onDamagePre(LivingDamageEvent.Pre event) {
        if (!Config.enabled || Config.divisionMode != Config.DivisionMode.AFTER_ARMOR) {
            return;
        }
        Shot shot = shotOf(event.getSource());
        if (shot == null) {
            return;
        }

        float before = event.getNewDamage();
        event.setNewDamage(before / shot.divisor());
        if (Config.debug) {
            Potatocannon_neo.LOGGER.info("[potatocannon_neo] AFTER_ARMOR 除数={} {} -> {}",
                shot.divisor(), before, before / shot.divisor());
        }
    }

    /**
     * 击退也按同一个倍数摊平。LivingKnockBackEvent 不带伤害来源，所以只能靠上面记下的
     * "刚被加农炮命中"标记来认领；同刻校验可以避免误伤别的来源造成的击退。
     */
    @SubscribeEvent
    public static void onKnockback(LivingKnockBackEvent event) {
        if (!Config.enabled || !Config.normalizeKnockback) {
            return;
        }
        LivingEntity target = event.getEntity();
        PendingKnockback pending = PENDING_KNOCKBACKS.remove(target);
        if (pending == null || pending.gameTime() != target.level().getGameTime()) {
            return;
        }
        event.setStrength(event.getStrength() / pending.divisor());
    }
}
