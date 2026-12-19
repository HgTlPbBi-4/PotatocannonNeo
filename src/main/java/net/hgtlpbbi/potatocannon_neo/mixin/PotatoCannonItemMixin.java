package net.hgtlpbbi.potatocannon_neo.mixin;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.api.equipment.potatoCannon.PotatoCannonProjectileType;
import com.simibubi.create.content.equipment.potatoCannon.PotatoCannonItem;
import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.hgtlpbbi.potatocannon_neo.BurstContext;
import net.hgtlpbbi.potatocannon_neo.Config;
import net.hgtlpbbi.potatocannon_neo.EntityReplacement;
import net.hgtlpbbi.potatocannon_neo.Potatocannon_neo;
import net.hgtlpbbi.potatocannon_neo.ProjectileDropControl;
import net.hgtlpbbi.potatocannon_neo.ProjectileTypeData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 对 Create 马铃薯加农炮开火代码的三处注入，都在
 * {@code PotatoCannonItem#use(Level, Player, InteractionHand)} 内，用 MixinExtras 的
 * {@code @WrapOperation} 包住原有调用（原生 {@code @Redirect} 需要的 {@code Operation}
 * 类不在 NeoForge 自带的精简 mixin API 里）。
 * <p>
 * 1. 瞄准：包住 {@code ShootableGadgetItemMethods.getGunBarrelVec}，让炮口回到眼睛、横向修正归零，
 * 使弹道严格沿准心。等价于早先直接改 class 常量池（0.75/-0.15/-0.05 → 0）的做法。
 * <p>
 * 2. 抑制原版散布：包住 {@code VecHelper.lookAt}，返回零向量，抵消 Create 写死的那 0.1 横向踢腿
 * （{@code spreadMode = KEEP} 时放行，保留原版环）。
 * <p>
 * 3. 施加新散布：包住循环末尾的 {@code Level.addFreshEntity}，按数据包给出的半角，在垂直于射线的
 * 平面里给每颗弹丸加一个随机偏移。这是循环里唯一每颗弹丸都会经过的位置，因此单发弹种也能覆盖
 * （虽然按当前策略只对 {@code split > 1} 生效）。
 * <p>
 * 目标字符串按 Create 1.21.1-6.0.10 的运行时字节码写死（注意 {@code getGunBarrelVec} 在这个版本里
 * 位于 {@code ...equipment.zapper} 包，而不是源码树里的 {@code ...potatoCannon} 包）。
 * 这是硬注入：Create 换版本后若这些调用消失，注入会抛错。改动前务必重验。
 */
@Mixin(PotatoCannonItem.class)
public abstract class PotatoCannonItemMixin {

    private static final String METHOD_USE =
        "use(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;"
            + "Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResultHolder;";

    private static final String TARGET_GET_GUN_BARREL_VEC =
        "Lcom/simibubi/create/content/equipment/zapper/ShootableGadgetItemMethods;"
            + "getGunBarrelVec(Lnet/minecraft/world/entity/player/Player;Z"
            + "Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;";

    private static final String TARGET_VEC_HELPER_LOOK_AT =
        "Lnet/createmod/catnip/math/VecHelper;"
            + "lookAt(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)"
            + "Lnet/minecraft/world/phys/Vec3;";

    private static final String TARGET_ADD_FRESH_ENTITY =
        "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z";

    private static final String TARGET_SHRINK = "Lnet/minecraft/world/item/ItemStack;shrink(I)V";

    private static final String TARGET_HURT_AND_BREAK =
        "Lnet/minecraft/world/item/ItemStack;hurtAndBreak(ILnet/minecraft/world/entity/LivingEntity;"
            + "Lnet/minecraft/world/entity/EquipmentSlot;)V";

    private static final double TWO_PI = Math.PI * 2.0;

    static {
        // 自检：mixin 类被加载 = 注入已作用到 PotatoCannonItem；注入失败会直接抛错崩游戏，走不到这里
        Potatocannon_neo.LOGGER.debug("[potatocannon_neo] PotatoCannonItemMixin applied (aiming + spread).");
    }

    /**
     * 开火前校验：配置了 {@code replace_to} 但实体无法创建时，取消整次开火
     * （不消耗弹药、不扣耐久、不设冷却、不播发射音效、不触发连发）。
     */
    @Inject(method = METHOD_USE, at = @At("HEAD"), cancellable = true)
    private void pcn$validateReplacement(Level level, Player player, InteractionHand hand,
        CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        ItemStack heldStack = player.getItemInHand(hand);
        PotatoCannonItem.Ammo ammo = PotatoCannonItem.getAmmo(player, heldStack);
        if (ammo == null || !EntityReplacement.isConfigured(ammo.stack())) {
            return;
        }
        if (!EntityReplacement.canCreate(serverLevel, ammo.stack())) {
            cir.setReturnValue(InteractionResultHolder.fail(heldStack));
        }
    }

    /**
     * 同一次 {@code use()} 里 getGunBarrelVec 被调两次：
     * <ul>
     * <li>第一次 {@code (0.75, -0.15, 1.5)} —— 真正决定生成点，x 为正；</li>
     * <li>第二次 {@code (-0.05, 0, 0)} —— 只用来算横向修正，x 为负。</li>
     * </ul>
     * 因此可以用 {@code offset.x} 的符号区分这两处，不必依赖 ordinal。
     */
    @WrapOperation(method = METHOD_USE, at = @At(value = "INVOKE", target = TARGET_GET_GUN_BARREL_VEC))
    private static Vec3 pcn$aim(Player player, boolean mainHand, Vec3 offset, Operation<Vec3> original) {
        if (!Config.aimFromEyes) {
            return original.call(player, mainHand, offset);
        }
        // 第二处：调用方会拿返回值减去眼睛位置得到 correction，返回眼睛位置即 correction = 0
        if (offset.x < 0) {
            return player.position().add(0.0, player.getEyeHeight(), 0.0);
        }
        return original.call(player, mainHand, new Vec3(0.0, 0.0, Config.barrelForwardOffset));
    }

    /**
     * 原版这里返回的是"垂直于射线、长度 0.1"的横向偏移，再被加进 motion，于是 N 颗弹丸落在
     * 一个正 N 边形上（环心永远是空的）。新散布改在弹丸生成时统一施加，所以这里直接归零，
     * 避免"原版环 + 新圆盘"叠加。
     */
    @WrapOperation(method = METHOD_USE, at = @At(value = "INVOKE", target = TARGET_VEC_HELPER_LOOK_AT))
    private static Vec3 pcn$suppressVanillaRing(Vec3 offset, Vec3 facing, Operation<Vec3> original) {
        if (Config.spreadMode == Config.SpreadMode.KEEP) {
            return original.call(offset, facing);
        }
        return Vec3.ZERO;
    }

    /**
     * 循环末尾每颗弹丸都会经过这里（字节码里 {@code addFreshEntity} 在 {@code use} 内只有这一处）。
     * 此时 {@code setPos} / {@code setDeltaMovement} 都已经做完，所以直接改速度即可。
     */
    @WrapOperation(method = METHOD_USE, at = @At(value = "INVOKE", target = TARGET_ADD_FRESH_ENTITY))
    private static boolean pcn$spread(Level level, Entity entity, Operation<Boolean> original) {
        if (entity instanceof PotatoProjectileEntity projectile) {
            ItemStack ammo = projectile.getItem();
            ResourceLocation replaceTo = ProjectileTypeData.replaceToFor(ammo);
            if (replaceTo != null) {
                if (Config.spreadMode != Config.SpreadMode.KEEP) {
                    applySpread(projectile);
                }
                if (Config.debug) {
                    logSpawn(projectile);
                    Potatocannon_neo.LOGGER.info("[pcn-debug] spawn-replace entity={}", replaceTo);
                }
                boolean added = false;
                if (level instanceof ServerLevel serverLevel) {
                    added = EntityReplacement.spawn(serverLevel, ammo, projectile.position(),
                        projectile.getDeltaMovement(), projectile.getOwner());
                }
                if (!BurstContext.replaying() && projectile.getOwner() instanceof ServerPlayer shooter) {
                    BurstContext.noteVolley(shooter, ammo);
                }
                return added;
            }
            if (Config.spreadMode != Config.SpreadMode.KEEP) {
                applySpread(projectile);
            }
            if (Config.debug) {
                logSpawn(projectile);
            }
            if (BurstContext.replaying()) {
                // 连发的后续几轮：只参与伤害分摊，不再掉落 drop_stack、也不再回收
                ((ProjectileDropControl) projectile).pcn$setSuppressDrops(true);
            } else if (projectile.getOwner() instanceof ServerPlayer shooter) {
                // 用真实弹药栈判断连发次数；同一 tick 内的多颗弹丸只会排一次队
                BurstContext.noteVolley(shooter, projectile.getItem());
            }
        }
        return original.call(level, entity);
    }

    /** 连发的后续几轮不再消耗弹药；每次扳机按 count 结算消耗（耐久物品扣耐久）。 */
    @WrapOperation(method = METHOD_USE, at = @At(value = "INVOKE", target = TARGET_SHRINK))
    private static void pcn$keepAmmo(ItemStack self, int amount, Operation<Void> original,
        @Local Level level, @Local Player player) {
        if (BurstContext.replaying()) {
            return;
        }
        int count = ProjectileTypeData.countFor(self);
        if (count <= 0) {
            return;
        }
        if (self.isDamageableItem() && level instanceof ServerLevel serverLevel
            && player instanceof ServerPlayer serverPlayer) {
            self.hurtAndBreak(count, serverLevel, serverPlayer, item -> {
            });
            return;
        }
        original.call(self, count);
    }

    /** 连发的后续几轮不再消耗耐久。 */
    @WrapOperation(method = METHOD_USE, at = @At(value = "INVOKE", target = TARGET_HURT_AND_BREAK))
    private static void pcn$keepDurability(ItemStack self, int amount, LivingEntity holder, EquipmentSlot slot,
        Operation<Void> original) {
        if (BurstContext.replaying()) {
            return;
        }
        original.call(self, amount, holder, slot);
    }

    private static void applySpread(PotatoProjectileEntity projectile) {
        PotatoCannonProjectileType type = projectile.getProjectileType();
        if (type == null) {
            return;
        }
        // 散弹没写 spread 时用配置的兜底角度（复刻原版环）；单发没写时视为 0，只有显式配置才有偏转
        double degrees = ProjectileTypeData.effectiveDegreesFor(projectile.getItem(), type.split());
        if (degrees <= 0.0) {
            return;
        }

        Vec3 motion = projectile.getDeltaMovement();
        double speed = motion.length();
        if (speed < 1.0e-6) {
            return;
        }

        // 半角 θ 对应"横向速度 = tan(θ) × 弹速"，这样 θ 与弹种速度无关
        double lateral = Math.tan(Math.toRadians(degrees)) * speed;
        Vec3 dir = motion.scale(1.0 / speed);

        // 以射线为轴建正交基；射线接近竖直时换一个参考向量，避免叉积退化
        Vec3 reference = Math.abs(dir.y) > 0.999 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 right = dir.cross(reference).normalize();
        Vec3 up = dir.cross(right).normalize();

        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble() * TWO_PI;
        double radius = Config.spreadMode == Config.SpreadMode.RANDOM_ANGLE
            ? lateral
            : lateral * Math.sqrt(random.nextDouble());

        projectile.setDeltaMovement(
            motion.add(right.scale(Math.cos(angle) * radius).add(up.scale(Math.sin(angle) * radius))));
    }

    /** 只在 {@code debugLog = true} 时调用：打印出膛瞬间的朝向与速度。 */
    private static void logSpawn(PotatoProjectileEntity projectile) {
        Vec3 pos = projectile.position();
        Vec3 motion = projectile.getDeltaMovement();
        double speed = motion.length();
        PotatoCannonProjectileType type = projectile.getProjectileType();
        int split = type == null ? 1 : type.split();

        Vec3 eye = null;
        Vec3 look = Vec3.ZERO;
        float yaw = 0.0f;
        float pitch = 0.0f;
        if (projectile.getOwner() instanceof Player player) {
            eye = player.position().add(0.0, player.getEyeHeight(), 0.0);
            yaw = player.getYRot();
            pitch = player.getXRot();
            look = player.getLookAngle();
        }

        double angle = 0.0;
        if (speed > 1.0e-6 && look.lengthSqr() > 1.0e-6) {
            double dot = Mth.clamp(look.normalize().dot(motion.scale(1.0 / speed)), -1.0, 1.0);
            angle = Math.toDegrees(Math.acos(dot));
        }

        Potatocannon_neo.LOGGER.info(
            "[pcn-debug] spawn item={} split={} burst={} spread={} yaw={} pitch={} eye={} pos={} look={} motion={} speed={} angleToLook={}",
            BuiltInRegistries.ITEM.getKey(projectile.getItem().getItem()),
            split,
            ProjectileTypeData.burstFor(projectile.getItem()),
            ProjectileTypeData.effectiveDegreesFor(projectile.getItem(), split),
            num(yaw), num(pitch), vec(eye), vec(pos), vec(look), vec(motion), num(speed), num(angle));
    }

    private static String vec(Vec3 vector) {
        if (vector == null) {
            return "null";
        }
        return "(" + num(vector.x) + ", " + num(vector.y) + ", " + num(vector.z) + ")";
    }

    private static String num(double value) {
        return String.format(Locale.ROOT, "%.5f", value);
    }
}
