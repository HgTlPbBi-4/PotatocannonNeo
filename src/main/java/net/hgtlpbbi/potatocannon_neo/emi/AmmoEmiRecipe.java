package net.hgtlpbbi.potatocannon_neo.emi;

import java.util.List;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.hgtlpbbi.potatocannon_neo.jei.AmmoLines;
import net.hgtlpbbi.potatocannon_neo.jei.AmmoRecipe;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;

/** One EMI page per potato cannon projectile type, laid out like the JEI page. */
public class AmmoEmiRecipe implements EmiRecipe {

	public static final int WIDTH = 200;
	public static final int HEIGHT = 186;

	private static final int SLOT_X = 4;
	private static final int SLOT_Y = 4;
	private static final int TEXT_X = 4;
	private static final int TEXT_Y = 26;

	private final ResourceLocation id;
	private final AmmoRecipe data;
	private final List<FormattedText> lines;
	private final EmiIngredient input;

	public AmmoEmiRecipe(ResourceLocation id, AmmoRecipe data) {
		this.id = id;
		this.data = data;
		this.lines = AmmoLines.build(data);
		this.input = EmiIngredient.of(data.items()
			.stream()
			.map(EmiStack::of)
			.toList());
	}

	@Override
	public EmiRecipeCategory getCategory() {
		return PotatocannonEmiPlugin.CATEGORY;
	}

	@Override
	public ResourceLocation getId() {
		return id;
	}

	@Override
	public List<EmiIngredient> getInputs() {
		return List.of(input);
	}

	@Override
	public List<EmiStack> getOutputs() {
		return List.of();
	}

	@Override
	public int getDisplayWidth() {
		return WIDTH;
	}

	@Override
	public int getDisplayHeight() {
		return HEIGHT;
	}

	@Override
	public void addWidgets(WidgetHolder holder) {
		holder.addSlot(input, SLOT_X, SLOT_Y);
		holder.add(new EmiTextScrollWidget(TEXT_X, TEXT_Y, WIDTH - TEXT_X * 2, HEIGHT - TEXT_Y - 4, lines));
	}
}
