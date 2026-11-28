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
 * 把 Create 马铃薯加农炮的 split（散弹）从"每颗都吃满伤"改成"每颗吃 1/split"。
 * <p>
 * Create 的开火循环（PotatoCannonItem#use）会为 split 生成 N 个独立弹丸实体，
 * 而每个实体命中时都拿完整的 {@code type.damage()}（PotatoProjectileEntity#onHitEntity），
 * 所以只要命中一颗就等于全伤。这里在命中结算时把伤害逐个除以 split。
 * <p>
 * 全程只用 NeoForge 事件，不 Mixin、不碰 Create 的 jar、不需要数据包。
 */
@EventBusSubscriber(modid = Potatocannon_neo.MODID)
public final class SplitDamageHandler {

    /** 一次命中之后紧接着发生的那次击退，要除以的倍数。只在同一游戏刻内有效。 */
    private record PendingKnockback(long gameTime, int split) {
    }

    /** 键是受击者，值是它刚刚吃到的散弹命中的信息。Entity 未重写 equals，天然是身份语义。 */
    private static final Map<LivingEntity, PendingKnockback> PENDING_KNOCKBACKS = new WeakHashMap<>();

    private SplitDamageHandler() {
    }

    /**
     * 只有当直接伤害来源是马铃薯弹丸、且该弹种 split &gt; 1 时才返回它的类型。
     * 普通弹种（split == 1）一律返回 null，行为保持原样。
     */
    private static PotatoCannonProjectileType splitTypeOf(DamageSource source) {
        if (!(source.getDirectEntity() instanceof PotatoProjectileEntity projectile)) {
            return null;
        }
        PotatoCannonProjectileType type = projectile.getProjectileType();
        if (type == null || type.split() <= 1) {
            return null;
        }
        return type;
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!Config.enabled) {
            return;
        }
        PotatoCannonProjectileType type = splitTypeOf(event.getSource());
        if (type == null) {
            return;
        }

        int split = type.split();

        // 护甲之前的除法：每颗弹丸各自吃一遍护甲
        if (Config.divisionMode == Config.DivisionMode.BEFORE_ARMOR) {
            float before = event.getAmount();
            event.setAmount(before / split);
            if (Config.debug) {
                Potatocannon_neo.LOGGER.info("[potatocannon_neo] BEFORE_ARMOR split={} {} -> {}",
                    split, before, before / split);
            }
        }

        // 命中后把无敌帧写成 0，否则同一轮里第 2、3 颗会被 "invulnerableTime > 10" 挡掉
        if (Config.resetInvulnerability) {
            event.setInvulnerabilityTicks(0);
        }

        if (Config.normalizeKnockback) {
            LivingEntity target = event.getEntity();
            PENDING_KNOCKBACKS.put(target,
                new PendingKnockback(target.level().getGameTime(), split));
        }
    }

    @SubscribeEvent
    public static void onDamagePre(LivingDamageEvent.Pre event) {
        if (!Config.enabled || Config.divisionMode != Config.DivisionMode.AFTER_ARMOR) {
            return;
        }
        PotatoCannonProjectileType type = splitTypeOf(event.getSource());
        if (type == null) {
            return;
        }

        int split = type.split();
        float before = event.getNewDamage();
        event.setNewDamage(before / split);
        if (Config.debug) {
            Potatocannon_neo.LOGGER.info("[potatocannon_neo] AFTER_ARMOR split={} {} -> {}",
                split, before, before / split);
        }
    }

    /**
     * 击退也按 split 摊平。LivingKnockBackEvent 不带伤害来源，所以只能靠上面记下的
     * "刚被散弹命中"标记来认领；同刻校验可以避免误伤别的来源造成的击退。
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
        event.setStrength(event.getStrength() / pending.split());
    }
}
