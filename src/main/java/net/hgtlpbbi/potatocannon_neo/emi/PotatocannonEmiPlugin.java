package net.hgtlpbbi.potatocannon_neo.emi;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.simibubi.create.api.equipment.potatoCannon.PotatoCannonProjectileType;
import com.simibubi.create.api.registry.CreateRegistries;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiStack;
import net.hgtlpbbi.potatocannon_neo.Config;
import net.hgtlpbbi.potatocannon_neo.ProjectileTypeData;
import net.hgtlpbbi.potatocannon_neo.Potatocannon_neo;
import net.hgtlpbbi.potatocannon_neo.jei.AmmoRecipe;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

@EmiEntrypoint
public class PotatocannonEmiPlugin implements EmiPlugin {

	public static final ResourceLocation CATEGORY_ID =
		ResourceLocation.fromNamespaceAndPath(Potatocannon_neo.MODID, "ammo");

	private static final ResourceLocation CANNON_ID =
		ResourceLocation.fromNamespaceAndPath("create", "potato_cannon");

	public static EmiRecipeCategory CATEGORY;

	@Override
	public void register(EmiRegistry registry) {
		Item cannon = BuiltInRegistries.ITEM.get(CANNON_ID);
		if (cannon == null) {
			Potatocannon_neo.LOGGER.warn("[potatocannon_neo] EMI: 找不到 create:potato_cannon，跳过炮弹属性分类");
			return;
		}

		CATEGORY = new EmiRecipeCategory(CATEGORY_ID, EmiStack.of(cannon));
		registry.addCategory(CATEGORY);
		registry.addWorkstation(CATEGORY, EmiStack.of(cannon));

		int count = 0;
		for (Map.Entry<ResourceKey<PotatoCannonProjectileType>, AmmoRecipe> entry : collect().entrySet()) {
			ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Potatocannon_neo.MODID,
				"ammo/" + entry.getKey().location().getPath());
			registry.addRecipe(new AmmoEmiRecipe(id, entry.getValue()));
			count++;
		}
		Potatocannon_neo.LOGGER.info("[potatocannon_neo] EMI: 提交 {} 个弹种页面", count);
	}

	private static Map<ResourceKey<PotatoCannonProjectileType>, AmmoRecipe> collect() {
		Level level = Minecraft.getInstance().level;
		if (level == null) {
			return Map.of();
		}

		Registry<PotatoCannonProjectileType> registry =
			level.registryAccess().registryOrThrow(CreateRegistries.POTATO_PROJECTILE_TYPE);

		List<Map.Entry<ResourceKey<PotatoCannonProjectileType>, PotatoCannonProjectileType>> entries =
			new ArrayList<>(registry.entrySet());
		entries.sort(Comparator
			.comparingInt((Map.Entry<ResourceKey<PotatoCannonProjectileType>, PotatoCannonProjectileType> entry) ->
				entry.getKey().location().getNamespace().equals("create") ? 0 : 1)
			.thenComparing(entry -> entry.getKey().location().toString()));

		Map<ResourceKey<PotatoCannonProjectileType>, AmmoRecipe> out = new java.util.LinkedHashMap<>();
		for (Map.Entry<ResourceKey<PotatoCannonProjectileType>, PotatoCannonProjectileType> entry : entries) {
			AmmoRecipe recipe = convert(entry.getValue());
			if (recipe != null) {
				out.put(entry.getKey(), recipe);
			}
		}
		return out;
	}

	private static AmmoRecipe convert(PotatoCannonProjectileType type) {
		List<ItemStack> stacks = new ArrayList<>();
		for (Holder<Item> holder : type.items()) {
			ItemStack stack = new ItemStack(holder.value());
			if (!stack.isEmpty()) {
				stacks.add(stack);
			}
		}
		if (stacks.isEmpty()) {
			return null;
		}

		ItemStack primary = stacks.get(0);
		double spreadDegrees = ProjectileTypeData.effectiveDegreesFor(primary, type.split());
		ResourceLocation damageType = ProjectileTypeData.damageTypeFor(primary);
		if (damageType == null) {
			damageType = Config.defaultDamageType;
		}
		int pierce = ProjectileTypeData.pierceFor(primary);
		return new AmmoRecipe(List.copyOf(stacks), type, spreadDegrees, damageType, pierce);
	}
}
