package net.hgtlpbbi.potatocannon_neo.render;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.api.equipment.potatoCannon.PotatoProjectileRenderMode;
import com.simibubi.create.api.registry.CreateRegistries;
import net.hgtlpbbi.potatocannon_neo.Potatocannon_neo;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ProjectileRenderModes {

    public static final DeferredRegister<MapCodec<? extends PotatoProjectileRenderMode>> REGISTRY =
        DeferredRegister.create(CreateRegistries.POTATO_PROJECTILE_RENDER_MODE, Potatocannon_neo.MODID);

    public static final DeferredHolder<MapCodec<? extends PotatoProjectileRenderMode>, MapCodec<TumbleForward>> TUMBLE_FORWARD =
        REGISTRY.register("tumble_forward", () -> TumbleForward.CODEC);

    private ProjectileRenderModes() {
    }
}
