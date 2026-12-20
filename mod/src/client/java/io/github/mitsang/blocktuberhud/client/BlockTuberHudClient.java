package io.github.mitsang.blocktuberhud.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import io.github.mitsang.blocktuberhud.FacePatch;
import io.github.mitsang.blocktuberhud.HudConfig;
import io.github.mitsang.blocktuberhud.ModelPose;
import io.github.mitsang.blocktuberhud.SkinFile;
import io.github.mitsang.blocktuberhud.TrackingMessage;
import io.github.mitsang.blocktuberhud.TrackingMessage.FaceConfig;
import io.github.mitsang.blocktuberhud.TrackingMessage.Rig;
import java.net.URI;
import java.nio.file.Path;
import java.util.Objects;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BlockTuberHudClient implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("blocktuberhud");
	private static final Identifier ID = Identifier.fromNamespaceAndPath("blocktuberhud", "hud");
	private static final Identifier SKIN_ID = Identifier.fromNamespaceAndPath("blocktuberhud", "hud_skin");
	private static final long STALE_NANOS = 1_000_000_000L;

	private record Latest(Rig rig, long nanos) {}

	private static HudConfig config = HudConfig.DEFAULTS;
	private static @Nullable PlayerSkin customSkin;
	private static @Nullable String skinError;
	private static boolean loaded;
	private static boolean openRequested;
	private static @Nullable RelayClient relay;
	private static @Nullable CameraTracker camera;
	private static volatile @Nullable Latest latest;
	private static volatile float[] neutral = new float[3]; // head yaw, pitch, roll that count as straight ahead
	private static volatile boolean calibrateNext;
	private static volatile int generation; // bumped on every stop, so a stopped source's last messages are dropped
	private static volatile @Nullable FaceConfig faces; // null: detect them from the skin
	private static final FaceSkin FACE_SKIN = new FaceSkin();
	private static final FacePatch.Expression EXPRESSION = new FacePatch.Expression();

	@Override
	public void onInitializeClient() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, ID, BlockTuberHudClient::draw);
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("blocktuberhud", "main"));
		KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.blocktuberhud.settings", InputConstants.KEY_H, category));
		// the chat screen closes right after a command runs, so the screen opens from a later tick
		// unbound by default: C, the app's calibrate key, is the toolbar key in vanilla
		KeyMapping calibrateKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.blocktuberhud.calibrate", InputConstants.UNKNOWN.getValue(), category));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (key.consumeClick()) openRequested = true;
			while (calibrateKey.consumeClick()) if (mc.player != null) mc.player.sendOverlayMessage(calibrate());
			if (openRequested && mc.gui.screen() == null && mc.player != null) {
				openRequested = false;
				mc.gui.setScreen(new HudSettingsScreen());
			}
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> stopRelay());
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
			ClientCommands.literal("blocktuberhud")
				.executes(c -> {
					openRequested = true;
					return 1;
				})
				.then(ClientCommands.literal("reload").executes(c -> {
					c.getSource().sendFeedback(reload());
					return 1;
				}))
				.then(ClientCommands.literal("calibrate").executes(c -> {
					c.getSource().sendFeedback(calibrate());
					return 1;
				}))));
	}

	/** The next rig's head pose becomes straight ahead. Returns what to tell the player. */
	public static Component calibrate() {
		if (config().source() == HudConfig.Source.OFF) return Component.translatable("blocktuberhud.msg.calibrate_off");
		calibrateNext = true;
		return Component.translatable("blocktuberhud.msg.calibrated");
	}

	private static float[] neutralAtOpen = new float[3];
	private static boolean pendingAtOpen;

	/** Called when the settings screen opens, so Cancel can undo a calibration made there. */
	static void rememberCalibration() {
		neutralAtOpen = neutral;
		pendingAtOpen = calibrateNext;
	}

	/** Cancel: back to the original config and the calibration from when the settings opened. */
	static void cancel(HudConfig original) {
		int gen = generation;
		apply(original);
		if (gen != generation) return; // the source restarted, which starts its own calibration
		neutral = neutralAtOpen;
		calibrateNext = pendingAtOpen;
	}

	private static void receive(Rig rig, int gen) {
		if (gen != generation) return;
		if (calibrateNext) {
			calibrateNext = false;
			neutral = new float[] {rig.headYaw(), rig.headPitch(), rig.headRoll()};
		}
		latest = new Latest(rig, System.nanoTime());
	}

	public static HudConfig config() {
		if (!loaded) reload();
		return config;
	}

	public static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("blocktuberhud.json");
	}

	/** Why the custom skin file was rejected, or null. */
	public static @Nullable String skinError() {
		return skinError;
	}

	/** Why camera tracking is not running, or null. */
	public static @Nullable String cameraError() {
		CameraTracker c = camera;
		return c == null ? null : c.error();
	}

	/** Re-reads the config and skin file and restarts tracking. Must run on the render thread (it creates a GPU texture). */
	public static Component reload() {
		loaded = true;
		HudConfig.Result r = HudConfig.load(configFile());
		r.warnings().forEach(w -> LOG.warn("config: {}", w));
		stopRelay();
		FACE_SKIN.release();
		config = r.config();
		loadSkin();
		startRelay();
		if (skinError != null) LOG.warn("skinFile {} rejected, using the account skin: {}", config.skinFile(), skinError);
		Component warn = r.warnings().isEmpty() ? Component.empty() : Component.translatable("blocktuberhud.msg.warnings", r.warnings().size());
		Path file = configFile().getParent().resolve(config.skinFile());
		if (config.skinFile().isEmpty()) return Component.translatable("blocktuberhud.msg.account_skin").append(warn);
		if (skinError != null) return Component.translatable("blocktuberhud.msg.skin_rejected", skinError).append(warn);
		return Component.translatable("blocktuberhud.msg.custom_skin", file.toString(),
			Component.translatable(customSkin.model() == PlayerModelType.SLIM ? "blocktuberhud.settings.arms.slim" : "blocktuberhud.settings.arms.classic")).append(warn);
	}

	/** Makes this config the live one without saving it: reloads the skin and the connection only if their settings changed. Returns the skin error, if any. */
	public static @Nullable String apply(HudConfig next) {
		HudConfig old = config;
		config = next;
		if (!next.skinFile().equals(old.skinFile()) || !Objects.equals(next.slim(), old.slim())) loadSkin();
		if (next.source() != old.source() || !next.trackingUrl().equals(old.trackingUrl())) {
			stopRelay();
			startRelay();
		}
		return skinError;
	}

	private static void loadSkin() {
		Minecraft mc = Minecraft.getInstance();
		mc.getTextureManager().release(SKIN_ID);
		FACE_SKIN.release();
		customSkin = null;
		skinError = null;
		if (config.skinFile().isEmpty()) return;
		Path file = configFile().getParent().resolve(config.skinFile());
		try {
			SkinFile skin = SkinFile.read(file, config.slim());
			NativeImage image = NativeImage.read(skin.png());
			mc.getTextureManager().register(SKIN_ID, new DynamicTexture(() -> "blocktuberhud skin", image));
			ClientAsset.ResourceTexture tex = new ClientAsset.ResourceTexture(SKIN_ID, SKIN_ID);
			customSkin = PlayerSkin.insecure(tex, null, null, skin.slim() ? PlayerModelType.SLIM : PlayerModelType.WIDE);
		} catch (Exception e) {
			mc.getTextureManager().release(SKIN_ID);
			skinError = e.getMessage();
			LOG.debug("skinFile {} rejected: {}", file, e.getMessage());
		}
	}

	/** Starts the configured source; both feed the same rig. */
	private static void startRelay() {
		if (config.source() == HudConfig.Source.CAMERA) {
			if (camera == null) {
				calibrateNext = true; // the first face counts as straight ahead
				int gen = generation;
				camera = new CameraTracker(rig -> receive(rig, gen));
			}
			return;
		}
		if (config.source() != HudConfig.Source.APP || relay != null) return;
		String problem = HudConfig.urlError(config.trackingUrl());
		if (problem != null) {
			LOG.warn("trackingUrl rejected ({}), tracking stays off", problem);
			return;
		}
		int gen = generation;
		relay = new RelayClient(URI.create(config.trackingUrl()), m -> {
			if (m instanceof Rig rig) receive(rig, gen);
			else if (m instanceof TrackingMessage.Look look && gen == generation) faces = look.faces();
		});
	}

	private static void stopRelay() {
		generation++;
		if (relay != null) relay.stop();
		relay = null;
		if (camera != null) camera.stop();
		camera = null;
		latest = null;
		neutral = new float[3];
		calibrateNext = false;
		faces = null;
		EXPRESSION.reset();
		FACE_SKIN.release();
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!loaded) reload();
		if (!config.enabled() || mc.player == null || mc.gui.hud.isHidden() || mc.debugEntries.isOverlayVisible()) return;

		// Same steps as InventoryScreen.extractEntityInInventoryFollowsMouse, with the mouse fixed at the figure's centre.
		// The render state is a fresh copy, so the real player is never touched.
		EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(mc.player).createRenderState(mc.player, 1.0F);
		state.shadowPieces.clear();
		state.outlineColor = 0;
		if (state instanceof LivingEntityRenderState living) {
			living.bodyRot = 180.0F - config.facing();
			living.yRot = 0.0F;
			living.xRot = 0.0F;
			living.boundingBoxWidth /= living.scale;
			living.boundingBoxHeight /= living.scale;
			living.scale = 1.0F;
		}
		Latest l = latest;
		Rig rig = l != null && System.nanoTime() - l.nanos() < STALE_NANOS ? config.shape(l.rig(), neutral) : null;
		if (rig != null) PoseOverride.set(state, ModelPose.of(rig));
		if (state instanceof AvatarRenderState avatar) {
			if (customSkin != null) avatar.skin = customSkin;
			if (rig != null) avatar.skin = FACE_SKIN.skinFor(avatar.skin, faces, EXPRESSION.update(rig));
			else EXPRESSION.reset();
		}

		int size = config.size();
		int[] box = config.box(graphics.guiWidth(), graphics.guiHeight());
		Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
		Vector3f translation = new Vector3f(0.0F, state.boundingBoxHeight / 2.0F + 0.0625F, 0.0F);
		graphics.entity(state, size, translation, rotation, new Quaternionf(), box[0], box[1], box[2], box[3]);
	}
}
