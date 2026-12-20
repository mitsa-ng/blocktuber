package io.github.mitsang.blocktuberhud.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mitsang.blocktuberhud.HudConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * Places the HUD figure with the mouse over the real game view: drag it to move, scroll to resize, right-drag to turn it.
 * Done and Cancel both return to the settings screen, which still saves or restores as before.
 */
public class HudLayoutScreen extends Screen {
	private static final int BOX_COLOR = 0xFFFFFF55;
	private static final float DEGREES_PER_PIXEL = 2;
	private final HudConfig original, before;
	private HudConfig draft;
	private boolean returning;
	private boolean moving, turning;
	private double grabX, grabY;

	HudLayoutScreen(HudConfig original, HudConfig draft) {
		super(Component.translatable("blocktuberhud.layout.title"));
		this.original = original;
		this.before = draft;
		this.draft = draft;
	}

	@Override
	protected void init() {
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> back(draft)).bounds(width / 2 - 104, 30, 100, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose()).bounds(width / 2 + 4, 30, 100, 20).build());
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// no dimming: the figure is edited over the game as it will look
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		int[] box = draft.box(width, height);
		graphics.outline(box[0], box[1], box[2] - box[0], box[3] - box[1], BOX_COLOR);
		graphics.centeredText(font, Component.translatable("blocktuberhud.layout.hint"), width / 2, 6, 0xFFFFFFFF);
		graphics.centeredText(font, Component.translatable("blocktuberhud.layout.values", draft.size(), draft.facing()), width / 2, 18, 0xFFFFFFFF);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		int[] box = draft.box(width, height);
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && event.x() >= box[0] && event.x() < box[2] && event.y() >= box[1] && event.y() < box[3]) {
			moving = true;
			grabX = event.x() - box[0];
			grabY = event.y() - box[1];
			return true;
		}
		turning = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		return turning;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (moving) {
			int[] box = draft.box(width, height);
			double x = draft.fraction((int) Math.round(event.x() - grabX), width, box[2] - box[0]);
			double y = draft.fraction((int) Math.round(event.y() - grabY), height, box[3] - box[1]);
			set(draft.size(), draft.facing(), x, y);
			return true;
		}
		if (turning) {
			// 1 GUI pixel turns it 2 degrees; accumulate the fraction so slow drags still turn
			grabX += dx * DEGREES_PER_PIXEL;
			int steps = (int) grabX;
			grabX -= steps;
			set(draft.size(), Mth.clamp(draft.facing() + steps, HudConfig.FACING_MIN, HudConfig.FACING_MAX), draft.x(), draft.y());
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (moving || turning) {
			moving = turning = false;
			grabX = 0;
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (scrollY == 0) return false;
		set(Mth.clamp(draft.size() + (int) Math.signum(scrollY) * 4, HudConfig.SIZE_MIN, HudConfig.SIZE_MAX), draft.facing(), draft.x(), draft.y());
		return true;
	}

	private void set(int size, int facing, double x, double y) {
		HudConfig d = draft;
		draft = new HudConfig(d.enabled(), d.skinFile(), d.slim(), size, d.margin(), facing, d.tracking(), d.trackingUrl(), d.camera(), x, y);
		BlockTuberHudClient.apply(draft);
	}

	private void back(HudConfig result) {
		returning = true;
		BlockTuberHudClient.apply(result);
		minecraft.gui.setScreen(new HudSettingsScreen(original, result));
	}

	@Override
	public void onClose() {
		back(before);
	}

	@Override
	public void removed() {
		if (!returning) BlockTuberHudClient.apply(original); // left some other way, like the settings screen does
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}
}
