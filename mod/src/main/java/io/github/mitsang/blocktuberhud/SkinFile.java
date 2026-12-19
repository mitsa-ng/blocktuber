package io.github.mitsang.blocktuberhud;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** Validated skin PNG bytes and whether it uses the slim (3 pixel arm) layout. */
public record SkinFile(byte[] png, boolean slim) {
	static final long MAX_BYTES = 1024 * 1024;
	private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

	/** Throws IOException with a human readable reason when the file is not an acceptable skin. */
	public static SkinFile read(Path file, Boolean forceSlim) throws IOException {
		if (!Files.isRegularFile(file)) throw new IOException("not a regular file: " + file);
		if (Files.size(file) > MAX_BYTES) throw new IOException("file is larger than 1 MiB: " + file);
		byte[] bytes = Files.readAllBytes(file);
		if (bytes.length < 8 || !java.util.Arrays.equals(java.util.Arrays.copyOf(bytes, 8), PNG_MAGIC)) {
			throw new IOException("not a PNG file: " + file);
		}
		BufferedImage img;
		try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
			ImageReader reader = ImageIO.getImageReadersByFormatName("png").next();
			reader.setInput(in);
			// check the header size before decoding so a tiny file cannot expand to a huge image
			int w = reader.getWidth(0), h = reader.getHeight(0);
			if (w != 64 || (h != 64 && h != 32)) throw new IOException("skin must be 64x64 (or legacy 64x32) but is " + w + "x" + h);
			img = reader.read(0);
			reader.dispose();
		} catch (RuntimeException e) {
			throw new IOException("cannot decode PNG: " + e.getMessage());
		}
		boolean legacy = img.getHeight() == 32;
		if (legacy) {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(fromLegacy(img), "png", out);
			bytes = out.toByteArray();
		}
		// a fully transparent pixel in the right arm's outer layer marks the 3 pixel wide slim arm; legacy skins predate slim arms
		boolean slim = forceSlim != null ? forceSlim : !legacy && (img.getRGB(54, 20) >>> 24) == 0;
		return new SkinFile(bytes, slim);
	}

	/** A legacy 64x32 skin as 64x64, the way vanilla converts it: the left arm and leg are mirrored copies of the right ones. */
	private static BufferedImage fromLegacy(BufferedImage old) {
		BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, 64, 32, old.getRGB(0, 0, 64, 32, null, 0, 64), 0, 64);
		mirrorLimb(img, 0, 16, 16, 48);
		mirrorLimb(img, 40, 16, 32, 48);
		// old skins often filled the unused hat area with a solid colour; vanilla hides the hat when nothing right of the head is transparent
		for (int y = 0; y < 32; y++) for (int x = 32; x < 64; x++) if ((img.getRGB(x, y) >>> 24) < 128) return img;
		for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) img.setRGB(x, y, 0);
		return img;
	}

	/** Limb (4x12x4 at u,v) to a mirrored copy at (du,dv); the two side faces swap places. */
	private static void mirrorLimb(BufferedImage d, int u, int v, int du, int dv) {
		int dx = du - u, dy = dv - v;
		for (int[] f : new int[][] {{4, 4, 4, 0}, {8, 4, 4, 0}, {4, 4, 12, 4}, {12, 4, 12, 4}}) copyFlipped(d, u + f[0], v + f[3], f[1], f[2], u + f[0] + dx, v + f[3] + dy);
		copyFlipped(d, u, v + 4, 4, 12, u + 8 + dx, v + 4 + dy);
		copyFlipped(d, u + 8, v + 4, 4, 12, u + dx, v + 4 + dy);
	}

	private static void copyFlipped(BufferedImage d, int sx, int sy, int w, int h, int dx, int dy) {
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) d.setRGB(dx + w - 1 - x, dy + y, d.getRGB(sx + x, sy + y));
	}
}
