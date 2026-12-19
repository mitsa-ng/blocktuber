package io.github.mitsang.blocktuberhud.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mitsang.blocktuberhud.HudConfig;
import io.github.mitsang.blocktuberhud.SkinFile;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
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

	private static HudConfig config = HudConfig.DEFAULTS;
	private static @Nullable PlayerSkin customSkin;
	private static boolean loaded;

	@Override
	public void onInitializeClient() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, ID, BlockTuberHudClient::draw);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
			ClientCommands.literal("blocktuberhud").then(ClientCommands.literal("reload").executes(c -> {
				c.getSource().sendFeedback(Component.literal(reload()));
				return 1;
			}))));
	}

	/** Re-reads the config and skin file. Must run on the render thread (it creates a GPU texture). */
	public static String reload() {
		loaded = true;
		Minecraft mc = Minecraft.getInstance();
		mc.getTextureManager().release(SKIN_ID);
		customSkin = null;
		Path dir = FabricLoader.getInstance().getConfigDir();
		HudConfig.Result r = HudConfig.load(dir.resolve("blocktuberhud.json"));
		config = r.config();
		r.warnings().forEach(w -> LOG.warn("config: {}", w));
		String msg = r.warnings().isEmpty() ? "" : " (" + r.warnings().size() + " config warning(s), see log)";
		if (config.skinFile().isEmpty()) return "BlockTuber HUD: using the account skin" + msg;
		Path file = dir.resolve(config.skinFile());
		try {
			SkinFile skin = SkinFile.read(file, config.slim());
			NativeImage image = NativeImage.read(skin.png());
			mc.getTextureManager().register(SKIN_ID, new DynamicTexture(() -> "blocktuberhud skin", image));
			ClientAsset.ResourceTexture tex = new ClientAsset.ResourceTexture(SKIN_ID, SKIN_ID);
			customSkin = PlayerSkin.insecure(tex, null, null, skin.slim() ? PlayerModelType.SLIM : PlayerModelType.WIDE);
			return "BlockTuber HUD: using custom skin " + file + (skin.slim() ? " (slim)" : " (classic)") + msg;
		} catch (Exception e) {
			mc.getTextureManager().release(SKIN_ID);
			LOG.warn("skinFile {} rejected, using the account skin: {}", file, e.getMessage());
			return "BlockTuber HUD: skin file rejected (" + e.getMessage() + "), using the account skin" + msg;
		}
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
			living.bodyRot = 180.0F;
			living.yRot = 0.0F;
			living.xRot = 0.0F;
			living.boundingBoxWidth /= living.scale;
			living.boundingBoxHeight /= living.scale;
			living.scale = 1.0F;
		}
		if (state instanceof AvatarRenderState avatar && customSkin != null) avatar.skin = customSkin;

		int size = config.size();
		int x1 = graphics.guiWidth() - config.margin();
		int y1 = graphics.guiHeight() - config.margin();
		Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
		Vector3f translation = new Vector3f(0.0F, state.boundingBoxHeight / 2.0F + 0.0625F, 0.0F);
		graphics.entity(state, size, translation, rotation, new Quaternionf(), x1 - size * 3 / 2, y1 - size * 7 / 3, x1, y1);
	}
}
