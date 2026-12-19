package io.github.mitsang.blocktuberhud.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mitsang.blocktuberhud.FacePatch;
import io.github.mitsang.blocktuberhud.TrackingMessage.FaceConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;

/** A private copy of the HUD figure's skin with blink and mouth pixels painted in; the skin the world uses is never written. */
final class FaceSkin {
	private static final Identifier ID = Identifier.fromNamespaceAndPath("blocktuberhud", "hud_face");
	private @Nullable Identifier source;
	private int @Nullable [] base;
	private @Nullable DynamicTexture texture;
	private @Nullable PlayerSkin skin;
	private @Nullable FaceConfig config;
	private @Nullable FaceConfig detected;
	private int bits = -1;

	/** The skin to draw for these L/R/M bits; uploads to the GPU only when the source, the face config or the bits changed. */
	PlayerSkin skinFor(PlayerSkin src, @Nullable FaceConfig cfg, int newBits) {
		if (newBits == 0) return src;
		Identifier path = src.body().texturePath();
		if (!path.equals(source)) {
			release();
			source = path;
			base = pixelsOf(path);
		}
		if (base == null) return src;
		if (cfg == null) cfg = detected != null ? detected : (detected = FacePatch.detect(base));
		if (texture == null) {
			texture = new DynamicTexture(() -> "blocktuberhud face", new NativeImage(64, 64, true));
			Minecraft.getInstance().getTextureManager().register(ID, texture);
			ClientAsset.ResourceTexture tex = new ClientAsset.ResourceTexture(ID, ID);
			skin = PlayerSkin.insecure(tex, src.cape(), src.elytra(), src.model());
			bits = -1;
		}
		if (bits != newBits || config != cfg) {
			NativeImage image = texture.getPixels();
			int[] pixels = FacePatch.patch(base, cfg, newBits);
			for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) image.setPixel(x, y, pixels[y * 64 + x]);
			texture.upload();
			bits = newBits;
			config = cfg;
		}
		return skin;
	}

	void release() {
		if (texture != null) Minecraft.getInstance().getTextureManager().release(ID);
		texture = null;
		source = null;
		base = null;
		skin = null;
		config = null;
		detected = null;
		bits = -1;
	}

	/** ARGB pixels of a 64x64 skin: a dynamic texture (custom or downloaded skin) keeps its image, a packaged one is read from the resources. */
	private static int @Nullable [] pixelsOf(Identifier path) {
		Minecraft mc = Minecraft.getInstance();
		try {
			AbstractTexture t = mc.getTextureManager().getTexture(path);
			if (t instanceof DynamicTexture dt) return size(dt.getPixels());
			try (TextureContents c = TextureContents.load(mc.getResourceManager(), path)) {
				return size(c.image());
			}
		} catch (Exception e) {
			return null;
		}
	}

	private static int @Nullable [] size(NativeImage image) {
		return image.getWidth() == 64 && image.getHeight() == 64 ? image.getPixels() : null;
	}
}
