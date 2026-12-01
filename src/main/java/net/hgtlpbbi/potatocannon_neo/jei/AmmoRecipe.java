package net.hgtlpbbi.potatocannon_neo.jei;

import java.util.List;

import com.simibubi.create.api.equipment.potatoCannon.PotatoCannonProjectileType;

import mezz.jei.api.recipe.RecipeType;
import net.hgtlpbbi.potatocannon_neo.Potatocannon_neo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * One JEI page per potato cannon projectile type.
 */
public record AmmoRecipe(List<ItemStack> items, PotatoCannonProjectileType type, double spreadDegrees,
						 ResourceLocation damageType, int pierce) {

	public static final RecipeType<AmmoRecipe> TYPE =
		RecipeType.create(Potatocannon_neo.MODID, "potato_cannon_ammo", AmmoRecipe.class);

	public ItemStack primary() {
		return items.get(0);
	}
}
