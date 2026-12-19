package io.github.mitsang.blocktuberhud.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;

/** Verification only: env BTH_SKINS is the folder with the test PNGs, BTH_OUT receives the screenshots. */
public class ScreenshotTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		Path skins = Path.of(System.getenv("BTH_SKINS"));
		Path out = Path.of(System.getenv("BTH_OUT"));
		Path cfg = FabricLoader.getInstance().getConfigDir().resolve("blocktuberhud.json");
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			ctx.waitTicks(40);
			shot(ctx, out, "A_default_account_skin");

			setConfig(ctx, cfg, "{\"skinFile\":\"" + skins.resolve("test_skin.png") + "\"}");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(20);
			shot(ctx, out, "B_custom_skin_third_person");

			setConfig(ctx, cfg, "{\"skinFile\":\"" + skins.resolve("bad_100.png") + "\"}");
			ctx.waitTicks(10);
			shot(ctx, out, "C1_bad_100x100");
			setConfig(ctx, cfg, "{\"skinFile\":\"" + skins.resolve("bad_text.png") + "\"}");
			ctx.waitTicks(10);
			shot(ctx, out, "C2_bad_text");

			setConfig(ctx, cfg, "{\"skinFile\":\"" + skins.resolve("test_skin.png") + "\"}");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			ctx.waitTicks(5);
			shot(ctx, out, "D_hud_hidden");
			ctx.runOnClient(mc -> { mc.gui.hud.toggle(); mc.debugEntries.setOverlayVisible(true); });
			ctx.waitTicks(5);
			shot(ctx, out, "E_debug_overlay");
			ctx.runOnClient(mc -> mc.debugEntries.setOverlayVisible(false));

			setConfig(ctx, cfg, "{\"enabled\":false}");
			ctx.waitTicks(5);
			shot(ctx, out, "F_disabled");
		}
	}

	private static void setConfig(ClientGameTestContext ctx, Path cfg, String json) {
		try {
			Files.writeString(cfg, json);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
		ctx.runOnClient(mc -> mc.player.connection.sendCommand("blocktuberhud reload"));
		ctx.waitTicks(5);
	}

	private static void shot(ClientGameTestContext ctx, Path out, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix().withDestinationDir(out));
	}
}
