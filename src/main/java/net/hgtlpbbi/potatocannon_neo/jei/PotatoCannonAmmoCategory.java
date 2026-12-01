package net.hgtlpbbi.potatocannon_neo.jei;

import java.util.ArrayList;
import java.util.List;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.gui.widgets.ScrollbarVisibility;
import mezz.jei.api.helpers.IJeiHelpers;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class PotatoCannonAmmoCategory implements IRecipeCategory<AmmoRecipe> {

	public static final int WIDTH = 168;
	public static final int HEIGHT = 96;

	private static final int SLOT_X = 4;
	private static final int SLOT_Y = 4;

	private static final int SCROLL_X = 4;
	private static final int SCROLL_Y = 26;
	private static final int SCROLL_WIDTH = 160;
	private static final int SCROLL_HEIGHT = 66;

	private static final int TEXT_WIDTH = SCROLL_WIDTH - 10;

	private static final ResourceLocation CANNON_ID =
		ResourceLocation.fromNamespaceAndPath("create", "potato_cannon");

	private final IDrawable icon;

	public PotatoCannonAmmoCategory(IJeiHelpers helpers) {
		Item cannon = BuiltInRegistries.ITEM.get(CANNON_ID);
		ItemStack stack = cannon == null ? ItemStack.EMPTY : new ItemStack(cannon);
		this.icon = helpers.getGuiHelper()
			.createDrawableItemStack(stack);
	}

	@Override
	public RecipeType<AmmoRecipe> getRecipeType() {
		return AmmoRecipe.TYPE;
	}

	@Override
	public Component getTitle() {
		return Component.translatable("jei.potatocannon_neo.category.ammo");
	}

	@Override
	public IDrawable getIcon() {
		return icon;
	}

	@Override
	public int getWidth() {
		return WIDTH;
	}

	@Override
	public int getHeight() {
		return HEIGHT;
	}

	@Override
	public void setRecipe(IRecipeLayoutBuilder builder, AmmoRecipe recipe, IFocusGroup focuses) {
		builder.addSlot(RecipeIngredientRole.INPUT, SLOT_X, SLOT_Y)
			.addItemStacks(recipe.items());
	}

	@Override
	public void createRecipeExtras(IRecipeExtrasBuilder builder, AmmoRecipe recipe, IFocusGroup focuses) {
		Font font = Minecraft.getInstance().font;
		List<FormattedText> wrapped = new ArrayList<>();
		for (FormattedText line : AmmoLines.build(recipe)) {
			wrapped.addAll(wrap(font, line, TEXT_WIDTH));
		}

		builder.addScrollBoxWidget(SCROLL_WIDTH, SCROLL_HEIGHT, SCROLL_X, SCROLL_Y)
			.setScrollbarVisibility(ScrollbarVisibility.AUTO_HIDE)
			.setContents(wrapped);
	}

	private static List<FormattedText> wrap(Font font, FormattedText line, int maxWidth) {
		List<FormattedText> result = new ArrayList<>();
		if (font.width(line) <= maxWidth) {
			result.add(line);
			return result;
		}

		StringBuilder current = new StringBuilder();
		for (String word : line.getString().split(" ")) {
			String candidate = current.length() == 0 ? word : current + " " + word;
			if (current.length() == 0 || font.width(candidate) <= maxWidth) {
				current.setLength(0);
				current.append(candidate);
			} else {
				result.add(Component.literal(current.toString()));
				current.setLength(0);
				current.append(word);
			}
		}
		if (current.length() > 0) {
			result.add(Component.literal(current.toString()));
		}
		return result;
	}
}
