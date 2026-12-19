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

	@Test void clampsAndRejectsWrongTypes() {
		HudConfig.Result r = HudConfig.parse("{\"size\":9999,\"margin\":-5,\"enabled\":\"yes\",\"slim\":true}");
		assertEquals(160, r.config().size());
		assertEquals(0, r.config().margin());
		assertTrue(r.config().enabled());
		assertEquals(Boolean.TRUE, r.config().slim());
		assertEquals(3, r.warnings().size());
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

	@Test void rejectsBadFiles() throws IOException {
		assertThrows(IOException.class, () -> SkinFile.read(png("w.png", 100, 100, false), null));
		assertThrows(IOException.class, () -> SkinFile.read(png("l.png", 64, 32, false), null));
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
