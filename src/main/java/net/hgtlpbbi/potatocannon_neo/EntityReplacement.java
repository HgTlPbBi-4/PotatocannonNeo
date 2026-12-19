package net.hgtlpbbi.potatocannon_neo;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 把加农炮弹丸替换成数据包指定的实体（弹种字段 {@code replace_to} 与 {@code replace_to_nbt}）。
 * <p>
 * 替换实体沿用发射时的位置与速度（视线 × 2 × {@code velocity_multiplier}，可选散布偏移），
 * 朝向取速度方向；{@code replace_to_nbt} 只提供实体的附加数据，位置、速度、朝向、UUID 与归属
 * 永远由发射逻辑统一写入。
 */
public final class EntityReplacement {

    /** 这些键由发射逻辑接管，不允许 NBT 覆盖。 */
    private static final String[] RESERVED_KEYS = { "id", "Pos", "Motion", "Rotation", "UUID", "Owner" };

    private EntityReplacement() {
    }

    /** 该弹种是否配置了 {@code replace_to}。 */
    public static boolean isConfigured(ItemStack ammo) {
        return ProjectileTypeData.replaceToFor(ammo) != null;
    }

    /**
     * 校验能否生成替换实体（开火前调用；失败时调用方应取消整次开火）。
     */
    public static boolean canCreate(ServerLevel level, ItemStack ammo) {
        ResourceLocation id = ProjectileTypeData.replaceToFor(ammo);
        if (id == null) {
            return true;
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
        if (type == null) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 发射失败：replace_to={} 不是已注册的实体类型", id);
            return false;
        }
        try {
            if (type.create(level) == null) {
                Potatocannon_neo.LOGGER.warn(
                    "[potatocannon_neo] 发射失败：实体类型 {} 无法创建（create 返回 null）", id);
                return false;
            }
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 发射失败：创建实体 {} 时出错：{}", id,
                exception.toString());
            return false;
        }
        return true;
    }

    /**
     * 生成替换实体：先应用附加 NBT，再统一写入位置、速度、朝向与归属。
     *
     * @return 是否成功加入世界
     */
    public static boolean spawn(ServerLevel level, ItemStack ammo, Vec3 pos, Vec3 motion, Entity owner) {
        ResourceLocation id = ProjectileTypeData.replaceToFor(ammo);
        if (id == null) {
            return false;
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
        if (type == null) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 发射失败：replace_to={} 不是已注册的实体类型", id);
            return false;
        }
        Entity entity;
        try {
            entity = type.create(level);
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 发射失败：创建实体 {} 时出错：{}", id,
                exception.toString());
            return false;
        }
        if (entity == null) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 发射失败：实体类型 {} 无法创建（create 返回 null）", id);
            return false;
        }

        applyNbt(entity, ammo);

        entity.setPos(pos.x, pos.y, pos.z);
        entity.setDeltaMovement(motion);
        float[] rotation = rotationOf(motion);
        entity.setYRot(rotation[0]);
        entity.setXRot(rotation[1]);
        entity.setOldPosAndRot();
        entity.hasImpulse = true;
        if (entity instanceof Projectile projectile) {
            projectile.setOwner(owner);
        }
        return level.addFreshEntity(entity);
    }

    /** 应用替换实体的附加 NBT：删掉发射逻辑接管的键后再 load。 */
    private static void applyNbt(Entity entity, ItemStack ammo) {
        CompoundTag tag = ProjectileTypeData.replaceToNbtFor(ammo);
        if (tag == null) {
            return;
        }
        for (String key : RESERVED_KEYS) {
            tag.remove(key);
        }
        try {
            entity.load(tag);
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 应用 replace_to_nbt 失败：{}", exception.toString());
        }
    }

    /** 由速度向量反推 yaw/pitch，与实体视角一致。 */
    private static float[] rotationOf(Vec3 motion) {
        double horizontal = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        if (horizontal < 1.0e-6 && Math.abs(motion.y) < 1.0e-6) {
            return new float[] { 0.0f, 0.0f };
        }
        float yaw = (float) (Math.atan2(motion.z, motion.x) * (180.0 / Math.PI)) - 90.0f;
        float pitch = (float) (-(Math.atan2(motion.y, horizontal) * (180.0 / Math.PI)));
        return new float[] { yaw, pitch };
    }
}
