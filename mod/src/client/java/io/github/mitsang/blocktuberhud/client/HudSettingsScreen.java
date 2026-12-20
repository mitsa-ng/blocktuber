package io.github.mitsang.blocktuberhud.client;

import io.github.mitsang.blocktuberhud.HudConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Objects;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Edits the HUD config live; Done saves it, Cancel (or Escape, or any other way out) restores the config the screen opened with. */
public class HudSettingsScreen extends Screen {
	private static final Logger LOG = LoggerFactory.getLogger("blocktuberhud");
	private static final int WIDTH = 220;
	private static final int ERROR_COLOR = 0xFFFF6B6B;

	private enum Arms {
		AUTO(null, "blocktuberhud.settings.arms.auto"), CLASSIC(false, "blocktuberhud.settings.arms.classic"), SLIM(true, "blocktuberhud.settings.arms.slim");
		final Boolean slim;
		final String key;
		Arms(Boolean slim, String key) { this.slim = slim; this.key = key; }
		static Arms of(Boolean slim) { return slim == null ? AUTO : slim ? SLIM : CLASSIC; }
	}

	private final HudConfig original;
	private HudConfig draft;
	private boolean done;
	private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
	private StringWidget error;
	private String skinError, cameraError;

	public HudSettingsScreen() {
		this(BlockTuberHudClient.config(), BlockTuberHudClient.config());
	}

	/** Back from the layout editor: Cancel still restores original. */
	HudSettingsScreen(HudConfig original, HudConfig draft) {
		super(Component.translatable("blocktuberhud.settings.title"));
		this.original = original;
		this.draft = draft;
	}

	@Override
	protected void init() {
		layout.addTitleHeader(title, font);
		LinearLayout body = layout.addToContents(LinearLayout.vertical().spacing(4));
		body.addChild(CycleButton.onOffBuilder(draft.enabled()).create(0, 0, WIDTH, 20, Component.translatable("blocktuberhud.settings.show"),
			(b, v) -> change(new HudConfig(v, draft.skinFile(), draft.slim(), draft.size(), draft.margin(), draft.facing(), draft.tracking(), draft.trackingUrl(), draft.camera(), draft.x(), draft.y()))));
		// size and margin share a row so the screen still fits the smallest window
		LinearLayout row = body.addChild(LinearLayout.horizontal().spacing(4));
		row.addChild(new IntSlider(WIDTH / 2 - 2, "blocktuberhud.settings.size", draft.size(), HudConfig.SIZE_MIN, HudConfig.SIZE_MAX,
			v -> change(new HudConfig(draft.enabled(), draft.skinFile(), draft.slim(), v, draft.margin(), draft.facing(), draft.tracking(), draft.trackingUrl(), draft.camera(), draft.x(), draft.y()))));
		row.addChild(new IntSlider(WIDTH / 2 - 2, "blocktuberhud.settings.margin", draft.margin(), HudConfig.MARGIN_MIN, HudConfig.MARGIN_MAX,
			v -> change(new HudConfig(draft.enabled(), draft.skinFile(), draft.slim(), draft.size(), v, draft.facing(), draft.tracking(), draft.trackingUrl(), draft.camera(), draft.x(), draft.y()))));
		LinearLayout facingRow = body.addChild(LinearLayout.horizontal().spacing(4));
		facingRow.addChild(new IntSlider(WIDTH / 2 - 2, "blocktuberhud.settings.facing", draft.facing(), HudConfig.FACING_MIN, HudConfig.FACING_MAX,
			v -> change(new HudConfig(draft.enabled(), draft.skinFile(), draft.slim(), draft.size(), draft.margin(), v, draft.tracking(), draft.trackingUrl(), draft.camera(), draft.x(), draft.y()))));
		facingRow.addChild(Button.builder(Component.translatable("blocktuberhud.settings.layout"), b -> {
			done = true; // the editor hands the draft back, so leaving for it must not restore the original
			minecraft.gui.setScreen(new HudLayoutScreen(original, draft));
		}).width(WIDTH / 2 - 2).build());
		body.addChild(new StringWidget(Component.translatable("blocktuberhud.settings.skin"), font));
		EditBox skin = body.addChild(new EditBox(font, WIDTH, 20, Component.translatable("blocktuberhud.settings.skin")));
		skin.setMaxLength(256);
		skin.setHint(Component.translatable("blocktuberhud.settings.skin.hint"));
		skin.setValue(draft.skinFile());
		skin.setResponder(v -> change(new HudConfig(draft.enabled(), v.trim(), draft.slim(), draft.size(), draft.margin(), draft.facing(), draft.tracking(), draft.trackingUrl(), draft.camera(), draft.x(), draft.y())));
		error = body.addChild(new StringWidget(WIDTH, font.lineHeight + 2, Component.empty(), font).setMaxWidth(WIDTH, StringWidget.TextOverflow.SCROLLING));
		body.addChild(CycleButton.<Arms>builder(a -> Component.translatable(a.key), Arms.of(draft.slim())).withValues(Arms.values())
			.create(0, 0, WIDTH, 20, Component.translatable("blocktuberhud.settings.arms"),
				(b, v) -> change(new HudConfig(draft.enabled(), draft.skinFile(), v.slim, draft.size(), draft.margin(), draft.facing(), draft.tracking(), draft.trackingUrl(), draft.camera(), draft.x(), draft.y()))));
		LinearLayout sources = body.addChild(LinearLayout.horizontal().spacing(4));
		sources.addChild(CycleButton.onOffBuilder(draft.tracking()).create(0, 0, WIDTH / 2 - 2, 20, Component.translatable("blocktuberhud.settings.tracking"),
			(b, v) -> change(new HudConfig(draft.enabled(), draft.skinFile(), draft.slim(), draft.size(), draft.margin(), draft.facing(), v, draft.trackingUrl(), draft.camera(), draft.x(), draft.y()))));
		sources.addChild(CycleButton.onOffBuilder(draft.camera()).create(0, 0, WIDTH / 2 - 2, 20, Component.translatable("blocktuberhud.settings.camera"),
			(b, v) -> change(new HudConfig(draft.enabled(), draft.skinFile(), draft.slim(), draft.size(), draft.margin(), draft.facing(), draft.tracking(), draft.trackingUrl(), v, draft.x(), draft.y()))));
		showError(BlockTuberHudClient.skinError());

		LinearLayout footer = layout.addToFooter(LinearLayout.horizontal().spacing(8));
		footer.addChild(Button.builder(CommonComponents.GUI_DONE, b -> save()).width(100).build());
		footer.addChild(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose()).width(100).build());
		layout.visitWidgets(this::addRenderableWidget);
		repositionElements();
	}

	@Override
	protected void repositionElements() {
		layout.arrangeElements();
	}

	@Override
	public void tick() {
		// the camera reports asynchronously (macOS asks for access after the first try)
		String e = BlockTuberHudClient.cameraError();
		if (!Objects.equals(e, cameraError)) {
			cameraError = e;
			showError(skinError);
		}
	}

	private void change(HudConfig next) {
		draft = next;
		showError(BlockTuberHudClient.apply(next));
	}

	/** One line for both problems, so the screen still fits the smallest window; the skin error wins. */
	private void showError(String message) {
		skinError = message;
		error.setMessage(message != null ? Component.translatable("blocktuberhud.settings.skin.rejected", message).withColor(ERROR_COLOR)
			: cameraError != null ? Component.translatable("blocktuberhud.settings.camera.error", cameraError).withColor(ERROR_COLOR)
			: Component.empty());
	}

	private void save() {
		try {
			Files.writeString(BlockTuberHudClient.configFile(), draft.toJson());
		} catch (IOException e) {
			LOG.warn("cannot write {}: {}", BlockTuberHudClient.configFile(), e.getMessage());
			error.setMessage(Component.translatable("blocktuberhud.settings.save_failed", e.getMessage()).withColor(ERROR_COLOR));
			return;
		}
		done = true;
		onClose();
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(null);
	}

	@Override
	public void removed() {
		if (!done) BlockTuberHudClient.apply(original);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true; // dim without blur, so the figure stays sharp while its settings change
	}

	private static final class IntSlider extends AbstractSliderButton {
		private final String key;
		private final int min, max;
		private final IntConsumer onChange;

		IntSlider(int width, String key, int value, int min, int max, IntConsumer onChange) {
			super(0, 0, width, 20, Component.translatable(key, value), (double) (value - min) / (max - min));
			this.key = key;
			this.min = min;
			this.max = max;
			this.onChange = onChange;
		}

		private int current() { return min + (int) Math.round(value * (max - min)); }

		@Override
		protected void updateMessage() { setMessage(Component.translatable(key, current())); }

		@Override
		protected void applyValue() { onChange.accept(Mth.clamp(current(), min, max)); }
	}
}
