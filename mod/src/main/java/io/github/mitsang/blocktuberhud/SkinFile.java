package io.github.mitsang.blocktuberhud;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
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
			if (w != 64 || h != 64) throw new IOException("skin must be 64x64 but is " + w + "x" + h + " (64x32 is not supported)");
			img = reader.read(0);
			reader.dispose();
		} catch (RuntimeException e) {
			throw new IOException("cannot decode PNG: " + e.getMessage());
		}
		// a fully transparent pixel in the right arm's outer layer marks the 3 pixel wide slim arm
		boolean slim = forceSlim != null ? forceSlim : (img.getRGB(54, 20) >>> 24) == 0;
		return new SkinFile(bytes, slim);
	}
}
