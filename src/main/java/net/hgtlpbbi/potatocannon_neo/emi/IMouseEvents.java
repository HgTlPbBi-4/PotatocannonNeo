package net.hgtlpbbi.potatocannon_neo.emi;

/**
 * Mouse events that EMI's {@code RecipeScreen} does not forward to widgets by itself.
 * A mixin on {@code RecipeScreen} relays them to every widget implementing this interface.
 * Coordinates are page-local: page origin is the top-left corner of the recipe area.
 */
public interface IMouseEvents {

	boolean onMouseScrolled(double mouseX, double mouseY, double scrollDeltaY);

	boolean onMouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY);
}
