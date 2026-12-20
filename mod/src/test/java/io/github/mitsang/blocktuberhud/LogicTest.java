package io.github.mitsang.blocktuberhud;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LogicTest {
	@TempDir Path dir;

	@Test void defaultsRoundTrip() {
		HudConfig.Result r = HudConfig.parse(HudConfig.DEFAULT_JSON);
		assertEquals(HudConfig.DEFAULTS, r.config());
		assertTrue(r.warnings().isEmpty());
	}

	@Test void boxPlacement() {
		// defaults keep the old bottom-right placement: size 40 is a 60 x 93 box, 8 from the edges
		assertArrayEquals(new int[] {359, 139, 419, 232}, HudConfig.DEFAULTS.box(427, 240));
		HudConfig c = HudConfig.parse("{\"x\":0,\"y\":0.5}").config();
		int[] box = c.box(427, 240);
		assertEquals(8, box[0]);
		assertEquals(0.5, c.fraction(box[1], 240, box[3] - box[1]), 0.01);
		assertEquals(HudConfig.POS_MIN, c.fraction(-500, 427, 60));
		assertEquals(HudConfig.POS_MAX, c.fraction(5000, 427, 60));
		// past the bottom edge: y 1.5 hides the lower half, and dragging there gives 1.5 back
		HudConfig half = HudConfig.parse("{\"y\":1.5}").config();
		int[] hb = half.box(427, 240);
		assertEquals(232 + 93 / 2, hb[3], 1);
		assertEquals(1.5, half.fraction(hb[1], 240, 93), 0.02);
		assertEquals(-0.5, c.fraction(8 - 30, 427, 60), 1e-9);
		assertEquals(1, c.fraction(8, 56, 40)); // no room to move: was 0/0
		assertEquals(HudConfig.POS_MAX, HudConfig.parse("{\"x\":7}").config().x());
		assertEquals(1, HudConfig.parse("{\"x\":7}").warnings().size());
	}

	@Test void clampsAndRejectsWrongTypes() {
		HudConfig.Result r = HudConfig.parse("{\"size\":9999,\"margin\":-5,\"facing\":-999,\"enabled\":\"yes\",\"slim\":true}");
		assertEquals(160, r.config().size());
		assertEquals(0, r.config().margin());
		assertEquals(-180, r.config().facing());
		assertTrue(r.config().enabled());
		assertEquals(Boolean.TRUE, r.config().slim());
		assertEquals(4, r.warnings().size());
	}

	@Test void malformedJsonUsesDefaultsAndKeepsFile() throws IOException {
		Path f = dir.resolve("c.json");
		Files.writeString(f, "{ nope");
		HudConfig.Result r = HudConfig.load(f);
		assertEquals(HudConfig.DEFAULTS, r.config());
		assertFalse(r.warnings().isEmpty());
		assertEquals("{ nope", Files.readString(f));
	}

	@Test void missingFileIsCreated() {
		Path f = dir.resolve("sub/c.json");
		assertEquals(HudConfig.DEFAULTS, HudConfig.load(f).config());
		assertTrue(Files.isRegularFile(f));
	}

	private Path png(String name, int w, int h, boolean opaqueAt5420) throws IOException {
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		if (opaqueAt5420) img.setRGB(54, 20, 0xFFFF0000);
		Path f = dir.resolve(name);
		ImageIO.write(img, "png", f.toFile());
		return f;
	}

	@Test void slimDetection() throws IOException {
		assertTrue(SkinFile.read(png("a.png", 64, 64, false), null).slim());
		assertFalse(SkinFile.read(png("b.png", 64, 64, true), null).slim());
		assertFalse(SkinFile.read(png("c.png", 64, 64, false), false).slim());
		assertTrue(SkinFile.read(png("d.png", 64, 64, true), true).slim());
	}

	@Test void legacySkinBecomes64x64() throws IOException {
		BufferedImage old = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) old.setRGB(x, y, 0xFF000000);
		old.setRGB(0, 20, 0xFFFF0000); // first pixel of the right leg's outer side
		Path f = dir.resolve("legacy.png");
		ImageIO.write(old, "png", f.toFile());
		SkinFile skin = SkinFile.read(f, null);
		assertFalse(skin.slim());
		BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(skin.png()));
		assertEquals(64, img.getHeight());
		assertEquals(0xFFFF0000, img.getRGB(27, 52)); // mirrored onto the left leg's outer side
		assertEquals(0xFF000000, img.getRGB(44, 52)); // left arm copied from the right arm
		assertEquals(0, img.getRGB(40, 8) >>> 24); // solid hat area is hidden
		assertEquals(0xFF000000, img.getRGB(44, 20)); // the arm next to it is kept
	}

	@Test void rejectsBadFiles() throws IOException {
		assertThrows(IOException.class, () -> SkinFile.read(png("w.png", 100, 100, false), null));
		assertThrows(IOException.class, () -> SkinFile.read(png("l.png", 64, 48, false), null));
		Path txt = dir.resolve("t.png");
		Files.writeString(txt, "hello world, not a png");
		assertThrows(IOException.class, () -> SkinFile.read(txt, null));
		assertThrows(IOException.class, () -> SkinFile.read(dir, null));
		assertThrows(IOException.class, () -> SkinFile.read(dir.resolve("missing.png"), null));
		Path big = dir.resolve("big.png");
		Files.write(big, new byte[(int) SkinFile.MAX_BYTES + 1]);
		assertThrows(IOException.class, () -> SkinFile.read(big, null));
	}
}
