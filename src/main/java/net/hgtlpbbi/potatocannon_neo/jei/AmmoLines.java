package net.hgtlpbbi.potatocannon_neo.jei;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.simibubi.create.api.equipment.potatoCannon.PotatoCannonProjectileType;
import com.simibubi.create.api.equipment.potatoCannon.PotatoProjectileBlockHitAction;
import com.simibubi.create.api.equipment.potatoCannon.PotatoProjectileEntityHitAction;
import com.simibubi.create.api.equipment.potatoCannon.PotatoProjectileRenderMode;
import com.simibubi.create.api.registry.CreateBuiltInRegistries;
import com.simibubi.create.content.equipment.potatoCannon.AllPotatoProjectileBlockHitActions;
import com.simibubi.create.content.equipment.potatoCannon.AllPotatoProjectileEntityHitActions;
import com.simibubi.create.content.equipment.potatoCannon.AllPotatoProjectileRenderModes;

import net.hgtlpbbi.potatocannon_neo.Config;
import net.hgtlpbbi.potatocannon_neo.ProjectileTypeData;
import net.hgtlpbbi.potatocannon_neo.render.TumbleForward;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;


public final class AmmoLines {

	private AmmoLines() {
	}

	public static List<FormattedText> build(AmmoRecipe recipe) {
		PotatoCannonProjectileType type = recipe.type();
		ItemStack primary = recipe.primary();
		boolean compact = Config.compactInfo;
		List<FormattedText> lines = new ArrayList<>(28);

		lines.add(line("items", joinItems(recipe.items())));
		ResourceLocation replaceTo = ProjectileTypeData.replaceToFor(primary);
		if (replaceTo != null) {
			lines.add(line("replace_to", describeEntityType(replaceTo)));
		} else if (!compact) {
			lines.add(line("replace_to", "-"));
		}
		lines.add(line("count", Integer.toString(ProjectileTypeData.countFor(primary))));
		lines.add(line("damage", Integer.toString(type.damage())));
		lines.add(line("reload_ticks", Integer.toString(type.reloadTicks())));
		lines.add(line("damage_type", describeDamageType(recipe.damageType())));
		if (!compact || recipe.pierce() != 0) {
			lines.add(line("pierce", Integer.toString(recipe.pierce())));
		}
		lines.add(line("drill", plain(ProjectileTypeData.drillFor(primary))));
		int lifetime = ProjectileTypeData.lifetimeFor(primary);
		lines.add(lifetime > 0 ? line("lifetime", lifetime) : line("lifetime_unlimited"));
		int burst = ProjectileTypeData.burstFor(primary);
		if (burst > 1) {
			lines.add(line("burst", burst, ProjectileTypeData.burstIntervalFor(primary)));
		} else if (!compact) {
			lines.add(line("burst_single", burst));
		}
		lines.add(line("knockback", decimals(type.knockback())));
		if (!compact || type.split() != 1) {
			lines.add(line("split", Integer.toString(type.split())));
		}
		lines.add(line("spread", decimals(recipe.spreadDegrees())));
		lines.add(line("drag", decimals(type.drag())));
		lines.add(line("velocity_multiplier", decimals(type.velocityMultiplier())));
		lines.add(line("gravity_multiplier", decimals(type.gravityMultiplier())));
		addOptional(lines, "pre_entity_hit", describeEntityAction(type.preEntityHit()), compact);
		addOptional(lines, "on_entity_hit", describeEntityAction(type.onEntityHit()), compact);
		addOptional(lines, "on_block_hit", describeBlockAction(type.onBlockHit()), compact);
		lines.add(line("sticky", bool(type.sticky())));
		if (!compact) {
			lines.add(line("sound_pitch", decimals(type.soundPitch())));
		}
		addOptional(lines, "drop_stack", describeStack(type.dropStack()), compact);
		lines.add(line("render_mode", describeRenderMode(type.renderMode())));

		double explosionRadius = ProjectileTypeData.explosionRadiusFor(primary);
		if (!compact || explosionRadius > 0.0) {
			lines.add(line("explosion_radius", decimals(explosionRadius)));
			lines.add(line("explosion_chance", percent(ProjectileTypeData.explosionChanceFor(primary))));
			lines.add(line("explosion_damage_multiplier",
				decimals(ProjectileTypeData.explosionDamageMultiplierFor(primary))));
			lines.add(line("explosion_damage_type",
				describeExplosionDamageType(ProjectileTypeData.explosionDamageTypeFor(primary))));
			lines.add(line("explosion_breaks_blocks",
				bool(ProjectileTypeData.explosionBreaksBlocksFor(primary))));
			lines.add(line("explosion_fire", bool(ProjectileTypeData.explosionFireFor(primary))));
			lines.add(line("explosion_damages_shooter",
				bool(ProjectileTypeData.explosionDamagesShooterFor(primary, Config.explosionDamagesShooter))));
		}

		if (!compact || ProjectileTypeData.arcFor(primary)) {
			lines.add(line(ProjectileTypeData.arcFor(primary) ? "arc_on" : "arc_off"));
			lines.add(line("arc_interval_ticks", Integer.toString(ProjectileTypeData.arcIntervalFor(primary))));
			lines.add(line("arc_chance", percent(ProjectileTypeData.arcChanceFor(primary))));
			lines.add(line("arc_damage_multiplier", decimals(ProjectileTypeData.arcDamageMultiplierFor(primary))));
			lines.add(line("arc_max_targets", Integer.toString(ProjectileTypeData.arcMaxTargetsFor(primary))));
			lines.add(line("arc_range", decimals(ProjectileTypeData.arcRangeFor(primary))));
			lines.add(line("arc_damage_type", describeArcDamageType(ProjectileTypeData.arcDamageTypeFor(primary))));
		}

		return lines;
	}

	/**
	 * 可选行：有值就加；没有值时只有非压缩模式才补一条 {@code -}。
	 */
	private static void addOptional(List<FormattedText> lines, String key, FormattedText value, boolean compact) {
		if (value != null) {
			lines.add(line(key, value));
		} else if (!compact) {
			lines.add(line(key, "-"));
		}
	}

	public static int lineCount() {
		return 36;
	}

	private static FormattedText line(String key, Object value) {
		return Component.translatable("jei.potatocannon_neo.line." + key, value);
	}

	private static FormattedText line(String key, Object... args) {
		return Component.translatable("jei.potatocannon_neo.line." + key, args);
	}

	private static FormattedText bool(boolean value) {
		return Component.translatable("jei.potatocannon_neo.bool." + (value ? "yes" : "no"));
	}

	private static FormattedText joinItems(List<ItemStack> stacks) {
		if (stacks.isEmpty()) {
			return Component.literal("-");
		}
		MutableComponent joined = Component.empty();
		for (ItemStack stack : stacks) {
			if (!joined.getString()
				.isEmpty()) {
				joined.append(Component.literal(", "));
			}
			joined.append(stack.getHoverName());
		}
		return joined;
	}

	private static FormattedText describeStack(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return null;
		}
		MutableComponent name = stack.getHoverName()
			.copy();
		if (stack.getCount() > 1) {
			name.append(Component.literal(" ×" + stack.getCount()));
		}
		return name;
	}

	private static String describeDamageType(ResourceLocation id) {
		ResourceLocation resolved = id != null ? id : Config.defaultDamageType;
		return resolved == null ? "-" : resolved.toString();
	}

	private static String describeEntityType(ResourceLocation id) {
		if (id == null) {
			return "-";
		}
		net.minecraft.world.entity.EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
		return type == null ? id.toString() : type.getDescription().getString();
	}

	private static FormattedText describeRenderMode(PotatoProjectileRenderMode mode) {
		if (mode == null) {
			return Component.literal("-");
		}
		if (mode == AllPotatoProjectileRenderModes.Billboard.INSTANCE) {
			return renderMode("billboard");
		}
		if (mode == AllPotatoProjectileRenderModes.Tumble.INSTANCE) {
			return renderMode("tumble");
		}
		if (mode instanceof AllPotatoProjectileRenderModes.TowardMotion towardMotion) {
			return renderMode("toward_motion", towardMotion.spriteAngleOffset() + " " + plain(towardMotion.spin()));
		}
		if (mode instanceof AllPotatoProjectileRenderModes.StuckToEntity stuckToEntity) {
			Vec3 offset = stuckToEntity.offset();
			return renderMode("stuck_to_entity", plain(offset.x) + " " + plain(offset.y) + " " + plain(offset.z));
		}
		if (mode instanceof TumbleForward tumbleForward) {
			return renderMode("tumble_forward", tumbleForward.spriteAngleOffset() + " " + plain(tumbleForward.spin()));
		}
		return Component.literal(registryKey(CreateBuiltInRegistries.POTATO_PROJECTILE_RENDER_MODE, mode.codec()));
	}

	private static FormattedText renderMode(String key) {
		return Component.translatable("jei.potatocannon_neo.render_mode." + key);
	}

	private static FormattedText renderMode(String key, String params) {
		MutableComponent name = Component.translatable("jei.potatocannon_neo.render_mode." + key);
		if (params.isEmpty()) {
			return name;
		}
		return name.append(" ")
			.append(Component.literal(params));
	}

	private static FormattedText describeEntityAction(Optional<PotatoProjectileEntityHitAction> optional) {
		if (optional == null || optional.isEmpty()) {
			return null;
		}
		PotatoProjectileEntityHitAction action = optional.get();

		if (action instanceof AllPotatoProjectileEntityHitActions.SetOnFire setOnFire) {
			return withParams("set_on_fire", Component.literal(Integer.toString(setOnFire.ticks())));
		}
		if (action instanceof AllPotatoProjectileEntityHitActions.PotionEffect potionEffect) {
			Component params = Component.empty()
				.append(potionEffect.effect()
					.value()
					.getDisplayName())
				.append(" " + potionEffect.level() + " " + potionEffect.ticks());
			return withParams("potion_effect", params);
		}
		if (action instanceof AllPotatoProjectileEntityHitActions.FoodEffects) {
			return Component.translatable("jei.potatocannon_neo.same_as_food_effects");
		}
		if (action instanceof AllPotatoProjectileEntityHitActions.ChorusTeleport chorusTeleport) {
			return withParams("chorus_teleport", Component.literal(plain(chorusTeleport.teleportDiameter())));
		}
		if (action instanceof AllPotatoProjectileEntityHitActions.CureZombieVillager) {
			return withParams("cure_zombie_villager");
		}
		if (action instanceof AllPotatoProjectileEntityHitActions.SuspiciousStew) {
			return withParams("suspicious_stew");
		}
		return Component.literal(registryKey(CreateBuiltInRegistries.POTATO_PROJECTILE_ENTITY_HIT_ACTION, action.codec()));
	}

	private static FormattedText describeBlockAction(Optional<PotatoProjectileBlockHitAction> optional) {
		if (optional == null || optional.isEmpty()) {
			return null;
		}
		PotatoProjectileBlockHitAction action = optional.get();

		if (action instanceof AllPotatoProjectileBlockHitActions.PlantCrop plantCrop) {
			return withParams("plant_crop", Component.literal(blockId(plantCrop.cropBlock())));
		}
		if (action instanceof AllPotatoProjectileBlockHitActions.PlaceBlockOnGround placeBlockOnGround) {
			return withParams("place_block_on_ground", Component.literal(blockId(placeBlockOnGround.block())));
		}
		return Component.literal(registryKey(CreateBuiltInRegistries.POTATO_PROJECTILE_BLOCK_HIT_ACTION, action.codec()));
	}

	private static FormattedText withParams(String key) {
		return Component.translatable("jei.potatocannon_neo.action." + key);
	}

	private static FormattedText withParams(String key, Component params) {
		MutableComponent name = Component.translatable("jei.potatocannon_neo.action." + key);
		if (params.getString()
			.isEmpty()) {
			return name;
		}
		return name.append(" ")
			.append(params);
	}

	private static String blockId(Holder<Block> holder) {
		if (holder == null || holder.value() == null) {
			return "?";
		}
		ResourceLocation id = BuiltInRegistries.BLOCK.getKey(holder.value());
		return id == null ? "?" : id.toString();
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static String registryKey(Registry registry, Object codec) {
		ResourceLocation id = registry.getKey(codec);
		return id == null ? "-" : id.toString();
	}

	/** Two decimals, trailing zero kept: 1.00, 0.99, 2.70. */
	private static String decimals(float value) {
		return String.format(Locale.ROOT, "%.2f", value);
	}

	/** 百分比，两位小数：100.00%, 25.00%, 0.50%. */
	private static String percent(double ratio) {
		return String.format(Locale.ROOT, "%.2f%%", ratio * 100.0);
	}

	private static String describeExplosionDamageType(ResourceLocation id) {
		ResourceLocation resolved = id != null ? id : ProjectileTypeData.VANILLA_EXPLOSION;
		return resolved.toString();
	}

	/** 电弧没写伤害类型时，显示真正会用的默认值 {@code minecraft:magic}。 */
	private static String describeArcDamageType(ResourceLocation id) {
		ResourceLocation resolved = id != null ? id : ProjectileTypeData.VANILLA_MAGIC;
		return resolved.toString();
	}

	private static String decimals(double value) {
		return String.format(Locale.ROOT, "%.2f", value);
	}

	/** Natural number rendering for action/render-mode parameters: 0, 0.1, -1.5. */
	private static String plain(double value) {
		if (Double.isNaN(value) || Double.isInfinite(value)) {
			return Double.toString(value);
		}
		if (value == Math.rint(value) && Math.abs(value) < 1.0e15) {
			return Long.toString((long) value);
		}
		return BigDecimal.valueOf(value)
			.stripTrailingZeros()
			.toPlainString();
	}
}
