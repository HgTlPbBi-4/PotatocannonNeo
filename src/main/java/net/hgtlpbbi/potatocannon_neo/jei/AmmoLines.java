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
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/**
 * Builds the text lines shown inside the JEI recipe page, one line per attribute,
 * in the order the attributes are declared by Create's codec.
 */
public final class AmmoLines {

	private AmmoLines() {
	}

	public static List<FormattedText> build(AmmoRecipe recipe) {
		PotatoCannonProjectileType type = recipe.type();
		List<FormattedText> lines = new ArrayList<>(18);

		lines.add(line("items", joinItems(recipe.items())));
		lines.add(line("reload_ticks", Integer.toString(type.reloadTicks())));
		lines.add(line("damage", Integer.toString(type.damage())));
		lines.add(line("split", Integer.toString(type.split())));
		lines.add(line("knockback", decimals(type.knockback())));
		lines.add(line("drag", decimals(type.drag())));
		lines.add(line("velocity_multiplier", decimals(type.velocityMultiplier())));
		lines.add(line("gravity_multiplier", decimals(type.gravityMultiplier())));
		lines.add(line("sound_pitch", decimals(type.soundPitch())));
		lines.add(line("sticky", Boolean.toString(type.sticky())));
		lines.add(line("drop_stack", describeStack(type.dropStack())));
		lines.add(line("render_mode", describeRenderMode(type.renderMode())));
		lines.add(line("pre_entity_hit", describeEntityAction(type.preEntityHit())));
		lines.add(line("on_entity_hit", describeEntityAction(type.onEntityHit())));
		lines.add(line("on_block_hit", describeBlockAction(type.onBlockHit())));
		lines.add(line("spread", decimals(recipe.spreadDegrees())));
		lines.add(line("damage_type", describeDamageType(recipe.damageType())));
		lines.add(line("pierce", Integer.toString(recipe.pierce())));

		return lines;
	}

	public static int lineCount() {
		return 18;
	}

	private static FormattedText line(String key, String value) {
		return Component.translatable("jei.potatocannon_neo.line." + key, value);
	}

	private static String joinItems(List<ItemStack> stacks) {
		if (stacks.isEmpty()) {
			return "-";
		}
		StringBuilder builder = new StringBuilder();
		for (ItemStack stack : stacks) {
			if (builder.length() > 0) {
				builder.append(", ");
			}
			builder.append(BuiltInRegistries.ITEM.getKey(stack.getItem()));
		}
		return builder.toString();
	}

	private static String describeStack(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return "-";
		}
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		return stack.getCount() > 1 ? id + " " + stack.getCount() : id;
	}

	private static String describeDamageType(ResourceLocation id) {
		ResourceLocation resolved = id != null ? id : Config.defaultDamageType;
		return resolved == null ? "-" : resolved.toString();
	}

	private static String describeRenderMode(PotatoProjectileRenderMode mode) {
		if (mode == null) {
			return "-";
		}
		if (mode == AllPotatoProjectileRenderModes.Billboard.INSTANCE) {
			return "create:billboard";
		}
		if (mode == AllPotatoProjectileRenderModes.Tumble.INSTANCE) {
			return "create:tumble";
		}
		if (mode instanceof AllPotatoProjectileRenderModes.TowardMotion towardMotion) {
			return "create:toward_motion " + towardMotion.spriteAngleOffset() + " " + plain(towardMotion.spin());
		}
		if (mode instanceof AllPotatoProjectileRenderModes.StuckToEntity stuckToEntity) {
			Vec3 offset = stuckToEntity.offset();
			return "create:stuck_to_entity " + plain(offset.x) + " " + plain(offset.y) + " " + plain(offset.z);
		}
		return registryKey(CreateBuiltInRegistries.POTATO_PROJECTILE_RENDER_MODE, mode.codec());
	}

	private static String describeEntityAction(Optional<PotatoProjectileEntityHitAction> optional) {
		if (optional == null || optional.isEmpty()) {
			return "-";
		}
		PotatoProjectileEntityHitAction action = optional.get();
		String id = registryKey(CreateBuiltInRegistries.POTATO_PROJECTILE_ENTITY_HIT_ACTION, action.codec());

		if (action instanceof AllPotatoProjectileEntityHitActions.SetOnFire setOnFire) {
			return id + " " + setOnFire.ticks();
		}
		if (action instanceof AllPotatoProjectileEntityHitActions.PotionEffect potionEffect) {
			return id + " " + effectId(potionEffect.effect()) + " " + potionEffect.level() + " " + potionEffect.ticks();
		}
		if (action instanceof AllPotatoProjectileEntityHitActions.FoodEffects) {
			return id + " " + Component.translatable("jei.potatocannon_neo.same_as_food_effects")
				.getString();
		}
		if (action instanceof AllPotatoProjectileEntityHitActions.ChorusTeleport chorusTeleport) {
			return id + " " + plain(chorusTeleport.teleportDiameter());
		}
		return id;
	}

	private static String describeBlockAction(Optional<PotatoProjectileBlockHitAction> optional) {
		if (optional == null || optional.isEmpty()) {
			return "-";
		}
		PotatoProjectileBlockHitAction action = optional.get();
		String id = registryKey(CreateBuiltInRegistries.POTATO_PROJECTILE_BLOCK_HIT_ACTION, action.codec());

		if (action instanceof AllPotatoProjectileBlockHitActions.PlantCrop plantCrop) {
			return id + " " + blockId(plantCrop.cropBlock());
		}
		if (action instanceof AllPotatoProjectileBlockHitActions.PlaceBlockOnGround placeBlockOnGround) {
			return id + " " + blockId(placeBlockOnGround.block());
		}
		return id;
	}

	private static String effectId(Holder<?> holder) {
		if (holder == null || holder.value() == null) {
			return "?";
		}
		ResourceLocation id = BuiltInRegistries.MOB_EFFECT.getKey((net.minecraft.world.effect.MobEffect) holder.value());
		return id == null ? "?" : id.toString();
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
