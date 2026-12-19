package net.hgtlpbbi.potatocannon_neo.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.simibubi.create.api.equipment.potatoCannon.PotatoProjectileRenderMode;
import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Quaternionf;

import java.util.Optional;

public record TumbleForward(float spin, int spriteAngleOffset, Optional<Float> startAngle) implements PotatoProjectileRenderMode {

    public static final MapCodec<TumbleForward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        Codec.FLOAT.optionalFieldOf("spin", 1.0f).forGetter(TumbleForward::spin),
        Codec.INT.optionalFieldOf("sprite_angle_offset", 0).forGetter(TumbleForward::spriteAngleOffset),
        Codec.FLOAT.optionalFieldOf("start_angle").forGetter(TumbleForward::startAngle)
    ).apply(instance, TumbleForward::new));

    @Override
    public MapCodec<? extends PotatoProjectileRenderMode> codec() {
        return CODEC;
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void transform(PoseStack ms, PotatoProjectileEntity entity, float pt) {
        Vec3 motion = entity.getDeltaMovement();
        float yaw = (float) Math.atan2(motion.x, motion.z);

        ms.mulPose(new Quaternionf().rotationY(yaw + (float) (Math.PI / 2.0)));

        float start = startAngle.orElseGet(() -> (float) Math.floorMod(System.identityHashCode(entity) * 31, 360));
        float roll = start + (entity.tickCount + pt) * 20.0f * spin - spriteAngleOffset;

        ms.mulPose(new Quaternionf().rotationZ((float) Math.toRadians(roll)));
    }
}
