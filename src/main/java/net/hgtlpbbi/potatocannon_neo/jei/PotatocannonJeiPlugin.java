package net.hgtlpbbi.potatocannon_neo.jei;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.simibubi.create.api.equipment.potatoCannon.PotatoCannonProjectileType;
import com.simibubi.create.api.registry.CreateRegistries;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.hgtlpbbi.potatocannon_neo.Config;
import net.hgtlpbbi.potatocannon_neo.ProjectileTypeData;
import net.hgtlpbbi.potatocannon_neo.Potatocannon_neo;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

@JeiPlugin
public class PotatocannonJeiPlugin implements IModPlugin {

	private static final ResourceLocation PLUGIN_UID =
		ResourceLocation.fromNamespaceAndPath(Potatocannon_neo.MODID, "jei_plugin");

	private static final ResourceLocation CANNON_ID =
		ResourceLocation.fromNamespaceAndPath("create", "potato_cannon");

	@Override
	public ResourceLocation getPluginUid() {
		return PLUGIN_UID;
	}

	@Override
	public void registerCategories(IRecipeCategoryRegistration registration) {
		if (emiPresent()) {
			Potatocannon_neo.LOGGER.info("[potatocannon_neo] JEI: 检测到 EMI，炮弹属性页面交由 EMI 提供");
			return;
		}
		registration.addRecipeCategories(new PotatoCannonAmmoCategory(registration.getJeiHelpers()));
		Potatocannon_neo.LOGGER.info("[potatocannon_neo] JEI: 炮弹属性分类已注册");
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		if (emiPresent()) {
			return;
		}
		List<AmmoRecipe> recipes = collectRecipes();
		registration.addRecipes(AmmoRecipe.TYPE, recipes);
		Potatocannon_neo.LOGGER.info("[potatocannon_neo] JEI: 提交 {} 个弹种页面", recipes.size());
	}

	private static boolean emiPresent() {
		return ModList.get() != null && ModList.get().isLoaded("emi");
	}

	@Override
	public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
		Item cannon = BuiltInRegistries.ITEM.get(CANNON_ID);
		if (cannon != null) {
			registration.addRecipeCatalyst(cannon, AmmoRecipe.TYPE);
		}
	}

	private static List<AmmoRecipe> collectRecipes() {
		Level level = Minecraft.getInstance().level;
		if (level == null) {
			return List.of();
		}

		Registry<PotatoCannonProjectileType> registry =
			level.registryAccess().registryOrThrow(CreateRegistries.POTATO_PROJECTILE_TYPE);

		List<Map.Entry<ResourceKey<PotatoCannonProjectileType>, PotatoCannonProjectileType>> entries =
			new ArrayList<>(registry.entrySet());
		entries.sort(Comparator
			.comparingInt((Map.Entry<ResourceKey<PotatoCannonProjectileType>, PotatoCannonProjectileType> entry) ->
				entry.getKey().location().getNamespace().equals("create") ? 0 : 1)
			.thenComparing(entry -> entry.getKey().location().toString()));

		List<AmmoRecipe> recipes = new ArrayList<>(entries.size());
		for (Map.Entry<ResourceKey<PotatoCannonProjectileType>, PotatoCannonProjectileType> entry : entries) {
			addRecipe(recipes, entry.getValue());
		}
		return recipes;
	}

	private static void addRecipe(List<AmmoRecipe> out, PotatoCannonProjectileType type) {
		List<ItemStack> stacks = new ArrayList<>();
		for (Holder<Item> holder : type.items()) {
			ItemStack stack = new ItemStack(holder.value());
			if (!stack.isEmpty()) {
				stacks.add(stack);
			}
		}
		if (stacks.isEmpty() || out.size() >= 4096) {
			return;
		}

		ItemStack primary = stacks.get(0);
		double spreadDegrees = ProjectileTypeData.effectiveDegreesFor(primary, type.split());
		ResourceLocation damageType = ProjectileTypeData.damageTypeFor(primary);
		if (damageType == null) {
			damageType = Config.defaultDamageType;
		}
		int pierce = ProjectileTypeData.pierceFor(primary);

		out.add(new AmmoRecipe(List.copyOf(stacks), type, spreadDegrees, damageType, pierce));
	}
}
