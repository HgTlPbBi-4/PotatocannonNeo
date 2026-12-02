package net.hgtlpbbi.potatocannon_neo.emi;

import java.util.ArrayList;
import java.util.List;

import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.api.widget.Widget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * A plain text block with a vertical scrollbar. EMI has no scrollable widget of its own,
 * so the wheel and drag events arrive through the {@code RecipeScreen} mixin.
 *
 * <p>EMI renders recipe pages through a picture-in-picture pass with its own scissor rectangle,
 * so {@link GuiGraphics#enableScissor} cannot clip the text. Instead the scroll position is kept
 * in whole rows and only rows that fit completely are drawn.</p>
 *
 * <p>EMI also shrinks the recipe page ({@code RecipeScreen#backgroundHeight}) when the window is
 * small, while widgets keep their authored coordinates. The mixin therefore publishes the live page
 * size and this widget clips itself to the space that is really left on the page.</p>
 *
 * <p>The scrollbar imitates the creative inventory one: a grey groove with the vanilla
 * {@code container/creative_inventory/scroller} sprite as the thumb.</p>
 */
public class EmiTextScrollWidget extends Widget implements IMouseEvents {

	private static final ResourceLocation SCROLLER_SPRITE =
			ResourceLocation.withDefaultNamespace("container/creative_inventory/scroller");

	private static final int LINE_HEIGHT = 10;
	private static final int SCROLLBAR_WIDTH = 12;
	private static final int THUMB_HEIGHT = 15;
	private static final int TEXT_COLOR = 0xFF404040;
	private static final int GROOVE_COLOR = 0xFF8B8B8B;
	private static final int GROOVE_BORDER_COLOR = 0xFF373737;

	/** Space at the bottom of a page EMI reserves for the workstation icon. */
	/** Space EMI keeps below the recipe content (workstation row and its margins), measured in-game. */
	private static final int FOOTER_RESERVE = 71;

	/** Leftover pixels that still allow one more text line without visibly leaving the content box. */
	private static final int SLIVER_PIXELS = 8;

	private static volatile int pageWidth = -1;
	private static volatile int pageHeight = -1;

	private final int x;
	private final int y;
	private final int width;
	private final int height;
	private final List<FormattedText> lines;

	private List<FormattedCharSequence> rows;
	private int viewportWidth;

	/** First visible row, in whole rows. */
	private int scrollRow;
	private int maxScrollRow;
	private int visibleRows = 1;

	/** Offset of the mouse inside the thumb while dragging, or -1. */
	private int dragOffsetY = -1;

	public EmiTextScrollWidget(int x, int y, int width, int height, List<FormattedText> lines) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.lines = List.copyOf(lines);
	}

	/** Called by the {@code RecipeScreen} mixin before the page is rendered. */
	public static void setPageSize(int width, int height) {
		if (pageHeight != height) {
			net.hgtlpbbi.potatocannon_neo.Potatocannon_neo.LOGGER
					.info("[potatocannon_neo] EMI 配方页高度：{}", height);
		}
		pageWidth = width;
		pageHeight = height;
	}

	private void ensureWrapped() {
		if (rows != null) {
			return;
		}

		Font font = Minecraft.getInstance().font;
		viewportWidth = width - SCROLLBAR_WIDTH - 2;
		int maxWidth = Math.max(8, viewportWidth - 2);
		List<FormattedCharSequence> wrapped = new ArrayList<>();
		for (FormattedText line : lines) {
			List<FormattedCharSequence> split = font.split(line, maxWidth);
			if (split.isEmpty()) {
				wrapped.add(FormattedCharSequence.EMPTY);
			} else {
				wrapped.addAll(split);
			}
		}

		rows = List.copyOf(wrapped);
	}

	/**
	 * The page height EMI actually draws can be smaller than the height this widget was authored
	 * with, so the usable height has to be derived from the live page size on every frame.
	 */
	private int effectiveHeight() {
		int page = pageHeight;
		// EMI draws the page with exactly this height, so the text must use all of it instead of the
		// height this widget was authored with (a fixed value underfills at small GUI scales).
		int usable = page > 0 ? page - y - FOOTER_RESERVE : height;
		return Math.max(LINE_HEIGHT, usable);
	}

	private void layout() {
		ensureWrapped();
		int previousRows = visibleRows;
		int usable = effectiveHeight();
		// A remaining sliver of at least SLIVER_PIXELS still fits the next line on screen at some
		// GUI scales (for example 159px usable fits 16 lines), so use it instead of leaving it blank.
		int fullRows = usable / LINE_HEIGHT;
		int sliver = usable % LINE_HEIGHT;
		visibleRows = Math.max(1, fullRows + (sliver >= SLIVER_PIXELS ? 1 : 0));
		if (previousRows != visibleRows) {
			net.hgtlpbbi.potatocannon_neo.Potatocannon_neo.LOGGER.info(
					"[potatocannon_neo] EMI 文本行：{}（页高 {}，可用 {}，总行 {}）",
					visibleRows, pageHeight, usable, rows.size());
		}
		maxScrollRow = Math.max(0, rows.size() - visibleRows);
		scrollRow = Mth.clamp(scrollRow, 0, maxScrollRow);
	}

	private float scrollRatio() {
		return maxScrollRow == 0 ? 0f : scrollRow / (float) maxScrollRow;
	}

	private int trackX() {
		return x + width - SCROLLBAR_WIDTH;
	}

	private int thumbY() {
		int travel = Math.max(0, effectiveHeight() - THUMB_HEIGHT);
		return y + Math.round(travel * scrollRatio());
	}

	@Override
	public Bounds getBounds() {
		return new Bounds(x, y, width, effectiveHeight());
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		layout();

		if (dragOffsetY >= 0 && !Minecraft.getInstance().mouseHandler.isLeftPressed()) {
			dragOffsetY = -1;
		}

		Font font = Minecraft.getInstance().font;
		int drawn = Math.min(visibleRows, rows.size() - scrollRow);
		for (int i = 0; i < drawn; i++) {
			int row = scrollRow + i;
			if (row < 0 || row >= rows.size()) {
				continue;
			}
			graphics.drawString(font, rows.get(row), x, y + i * LINE_HEIGHT, TEXT_COLOR, false);
		}

		drawScrollbar(graphics);
	}

	private void drawScrollbar(GuiGraphics graphics) {
		if (maxScrollRow <= 0) {
			return;
		}

		int trackX = trackX();
		int bottom = y + effectiveHeight();
		int right = trackX + SCROLLBAR_WIDTH;
		graphics.fill(trackX, y, right, bottom, GROOVE_COLOR);
		// Close all four ends so the groove reads as a recessed slot instead of an open column.
		graphics.fill(trackX, y, right, y + 1, GROOVE_BORDER_COLOR);
		graphics.fill(trackX, bottom - 1, right, bottom, GROOVE_BORDER_COLOR);
		graphics.fill(trackX, y, trackX + 1, bottom, GROOVE_BORDER_COLOR);
		graphics.fill(right - 1, y, right, bottom, GROOVE_BORDER_COLOR);

		graphics.blitSprite(SCROLLER_SPRITE, trackX, thumbY(), SCROLLBAR_WIDTH, THUMB_HEIGHT);
	}

	@Override
	public boolean mouseClicked(int mouseX, int mouseY, int button) {
		layout();
		if (button != 0 || maxScrollRow <= 0) {
			dragOffsetY = -1;
			return false;
		}
		if (!isOnScrollbar(mouseX, mouseY)) {
			return false;
		}

		int thumbTop = thumbY();
		if (mouseY < thumbTop || mouseY >= thumbTop + THUMB_HEIGHT) {
			scrollRow = rowForThumbTop(mouseY - THUMB_HEIGHT / 2);
			thumbTop = thumbY();
		}
		dragOffsetY = mouseY - thumbTop;
		net.hgtlpbbi.potatocannon_neo.Potatocannon_neo.LOGGER.info(
				"[potatocannon_neo] EMI 点击滑块：mouseY={} thumbTop={} offset={}", mouseY, thumbTop, dragOffsetY);
		return true;
	}

	@Override
	public boolean onMouseScrolled(double mouseX, double mouseY, double scrollDeltaY) {
		layout();
		if (maxScrollRow <= 0 || !getBounds().contains((int) mouseX, (int) mouseY)) {
			return false;
		}

		int step = Mth.clamp((int) Math.abs(scrollDeltaY), 1, 3);
		scrollRow += scrollDeltaY > 0 ? -step : step;
		scrollRow = Mth.clamp(scrollRow, 0, maxScrollRow);
		return true;
	}

	@Override
	public boolean onMouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		layout();
		if (button != 0 || maxScrollRow <= 0) {
			dragOffsetY = -1;
			return false;
		}

		// Not every EMI version delivers the initial click to recipe widgets, so a drag that starts
		// on the track grabs the thumb on its own instead of requiring a preceding mouseClicked.
		if (dragOffsetY < 0) {
			if (!isOnScrollbar((int) mouseX, (int) mouseY)) {
				return false;
			}
			dragOffsetY = Mth.clamp((int) mouseY - thumbY(), 0, THUMB_HEIGHT - 1);
			net.hgtlpbbi.potatocannon_neo.Potatocannon_neo.LOGGER.info(
					"[potatocannon_neo] EMI 拖动开始：mouseY={} thumbY={} offset={}", (int) mouseY, thumbY(), dragOffsetY);
		}

		scrollRow = rowForThumbTop(mouseY - dragOffsetY);
		scrollRow = Mth.clamp(scrollRow, 0, maxScrollRow);
		return true;
	}

	private boolean isOnScrollbar(int mouseX, int mouseY) {
		int trackX = trackX();
		return mouseX >= trackX && mouseX < trackX + SCROLLBAR_WIDTH
				&& mouseY >= y && mouseY < y + effectiveHeight();
	}

	private int rowForThumbTop(double thumbTop) {
		int travel = Math.max(1, effectiveHeight() - THUMB_HEIGHT);
		double ratio = Mth.clamp((thumbTop - y) / (double) travel, 0.0, 1.0);
		return (int) Math.round(ratio * maxScrollRow);
	}
}
