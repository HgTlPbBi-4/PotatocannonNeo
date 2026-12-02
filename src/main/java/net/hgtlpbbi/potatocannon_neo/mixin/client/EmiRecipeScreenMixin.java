package net.hgtlpbbi.potatocannon_neo.mixin.client;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.gui.GuiGraphics;

import dev.emi.emi.api.widget.Widget;
import dev.emi.emi.screen.RecipeScreen;
import dev.emi.emi.screen.WidgetGroup;
import net.hgtlpbbi.potatocannon_neo.emi.EmiTextScrollWidget;
import net.hgtlpbbi.potatocannon_neo.emi.IMouseEvents;

/**
 * EMI never forwards wheel or drag events to recipe widgets, so scrollable widgets such as
 * {@code EmiTextScrollWidget} cannot work out of the box. This mixin relays both events to every
 * widget implementing {@link IMouseEvents}, using the same page-local coordinates EMI itself uses
 * for {@code Widget#mouseClicked}.
 */
@Mixin(RecipeScreen.class)
public class EmiRecipeScreenMixin {

	@Shadow
	private List<WidgetGroup> currentPage;

	@Shadow
	private int backgroundHeight;

	@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("HEAD"))
	private void pcn$publishPageHeight(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		EmiTextScrollWidget.setPageSize(0, this.backgroundHeight);
	}

	@Inject(method = "mouseScrolled(DDDD)Z", at = @At("HEAD"), cancellable = true)
	private void pcn$mouseScrolled(double mouseX, double mouseY, double amountX, double amountY,
		CallbackInfoReturnable<Boolean> cir) {
		if (tryScroll(mouseX, mouseY, amountY)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "mouseDragged(DDIDD)Z", at = @At("HEAD"), cancellable = true)
	private void pcn$mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY,
		CallbackInfoReturnable<Boolean> cir) {
		if (this.currentPage == null) {
			return;
		}
		for (WidgetGroup group : this.currentPage) {
			if (group.widgets == null) {
				continue;
			}
			for (Widget widget : group.widgets) {
				if (widget instanceof IMouseEvents events
					&& events.onMouseDragged(mouseX - group.x(), mouseY - group.y(), button, deltaX, deltaY)) {
					cir.setReturnValue(true);
					return;
				}
			}
		}
	}

	private boolean tryScroll(double mouseX, double mouseY, double amountY) {
		if (this.currentPage == null) {
			return false;
		}
		for (WidgetGroup group : this.currentPage) {
			if (group.widgets == null) {
				continue;
			}
			for (Widget widget : group.widgets) {
				if (widget instanceof IMouseEvents events
					&& events.onMouseScrolled(mouseX - group.x(), mouseY - group.y(), amountY)) {
					return true;
				}
			}
		}
		return false;
	}
}
