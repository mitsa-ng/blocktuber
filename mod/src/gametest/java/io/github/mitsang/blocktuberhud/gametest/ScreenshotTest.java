package io.github.mitsang.blocktuberhud.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import java.util.function.Predicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;

/** Verification only: env BTH_SKINS is the folder with the test PNGs, BTH_OUT receives the screenshots. */
public class ScreenshotTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		String mode = System.getenv().getOrDefault("BTH_MODE", "basic");
		if (mode.equals("basic")) basic(ctx);
		else if (mode.equals("noserver")) noServer(ctx);
		else tracking(ctx);
	}

	private void basic(ClientGameTestContext ctx) {
		Path skins = Path.of(System.getenv("BTH_SKINS"));
		Path out = Path.of(System.getenv("BTH_OUT"));
		Path cfg = FabricLoader.getInstance().getConfigDir().resolve("blocktuberhud.json");
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			setConfig(ctx, cfg, "{\"tracking\":false}");
			ctx.waitTicks(40);
			shot(ctx, out, "A_default_account_skin");

			setConfig(ctx, cfg, "{\"tracking\":false,\"skinFile\":\"" + skins.resolve("test_skin.png") + "\"}");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(20);
			shot(ctx, out, "B_custom_skin_third_person");

			setConfig(ctx, cfg, "{\"tracking\":false,\"skinFile\":\"" + skins.resolve("bad_100.png") + "\"}");
			ctx.waitTicks(10);
			shot(ctx, out, "C1_bad_100x100");
			setConfig(ctx, cfg, "{\"tracking\":false,\"skinFile\":\"" + skins.resolve("bad_text.png") + "\"}");
			ctx.waitTicks(10);
			shot(ctx, out, "C2_bad_text");

			setConfig(ctx, cfg, "{\"tracking\":false,\"skinFile\":\"" + skins.resolve("test_skin.png") + "\"}");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			ctx.waitTicks(5);
			shot(ctx, out, "D_hud_hidden");
			ctx.runOnClient(mc -> { mc.gui.hud.toggle(); mc.debugEntries.setOverlayVisible(true); });
			ctx.waitTicks(5);
			shot(ctx, out, "E_debug_overlay");
			ctx.runOnClient(mc -> mc.debugEntries.setOverlayVisible(false));

			setConfig(ctx, cfg, "{\"tracking\":false,\"enabled\":false}");
			ctx.waitTicks(5);
			shot(ctx, out, "F_disabled");
		}
	}

	private void noServer(ClientGameTestContext ctx) {
		Path out = Path.of(System.getenv("BTH_OUT"));
		Path cfg = FabricLoader.getInstance().getConfigDir().resolve("blocktuberhud.json");
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			setConfig(ctx, cfg, "{\"size\":80,\"trackingUrl\":\"ws://127.0.0.1:" + System.getenv("BTH_PORT") + "/relay\"}");
			ctx.waitTicks(400); // 20 s, several retries
			shot(ctx, out, "11_server_not_running");
			// the relay appearing later must be picked up by the retry loop within 5 s
			Process server = null;
			try {
				ProcessBuilder pb = new ProcessBuilder("node", "server.js").directory(new java.io.File(System.getenv("BTH_REPO"))).redirectErrorStream(true);
				pb.environment().put("PORT", System.getenv("BTH_PORT"));
				pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
				server = pb.start();
				ctx.waitTicks(200);
			} catch (IOException e) {
				throw new RuntimeException(e);
			} finally {
				if (server != null) server.destroy();
			}
			ctx.waitTicks(100); // relay gone again: disconnect is logged once, retries stay quiet
		}
	}

	private void tracking(ClientGameTestContext ctx) {
		Path skins = Path.of(System.getenv("BTH_SKINS"));
		Path out = Path.of(System.getenv("BTH_OUT"));
		Path ctrl = Path.of(System.getenv("BTH_CTRL"));
		Path cfg = FabricLoader.getInstance().getConfigDir().resolve("blocktuberhud.json");
		String url = "\"trackingUrl\":\"ws://127.0.0.1:" + System.getenv("BTH_PORT") + "/relay\"";
		String face = "\"skinFile\":\"" + skins.resolve("face_skin.png") + "\"";
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			rig(ctrl, "{\"stop\":true}");
			setConfig(ctx, cfg, "{\"size\":80," + face + "," + url + "}");
			ctx.waitTicks(30);
			rigShot(ctx, out, ctrl, "00_normal_pose", "{\"stop\":true}", 5);
			rigShot(ctx, out, ctrl, "01_head_yaw_+0.6", "{\"head\":{\"yaw\":0.6}}", 15);
			rigShot(ctx, out, ctrl, "01b_head_yaw_-0.6", "{\"head\":{\"yaw\":-0.6}}", 15);
			rigShot(ctx, out, ctrl, "02_head_pitch_+0.5", "{\"head\":{\"pitch\":0.5}}", 15);
			rigShot(ctx, out, ctrl, "02b_head_roll_+0.5", "{\"head\":{\"roll\":0.5}}", 15);
			rigShot(ctx, out, ctrl, "03_armL_z_+1.57", "{\"armL\":{\"z\":1.57}}", 15);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			rigShot(ctx, out, ctrl, "03b_third_person_armL_z_+1.57", "{\"armL\":{\"z\":1.57},\"head\":{\"yaw\":0.6}}", 15);
			rigShot(ctx, out, ctrl, "03c_third_person_stopped", "{\"stop\":true}", 40);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			rigShot(ctx, out, ctrl, "04_armR_x_-1.2", "{\"armR\":{\"x\":-1.2}}", 15);
			rigShot(ctx, out, ctrl, "04b_armL_x_-1.2", "{\"armL\":{\"x\":-1.2}}", 15);
			rigShot(ctx, out, ctrl, "05_t_pose", "{\"armL\":{\"z\":1.5708},\"armR\":{\"z\":-1.5708}}", 15);
			rigShot(ctx, out, ctrl, "06_legs_x_-1.3", "{\"legL\":{\"x\":-1.3},\"legR\":{\"x\":-1.3}}", 15);
			rigShot(ctx, out, ctrl, "06b_legR_only_x_-1.3", "{\"legR\":{\"x\":-1.3}}", 15);
			rigShot(ctx, out, ctrl, "07_blinkL", "{\"blinkL\":1}", 15);
			rigShot(ctx, out, ctrl, "08_blinkR", "{\"blinkR\":1}", 15);
			rigShot(ctx, out, ctrl, "09_mouth", "{\"mouth\":1}", 15);
			rigShot(ctx, out, ctrl, "14_body_roll_+0.4", "{\"body\":{\"roll\":0.4}}", 15);
			rigShot(ctx, out, ctrl, "14b_body_yaw_+0.6", "{\"body\":{\"yaw\":0.6}}", 15);
			rigShot(ctx, out, ctrl, "14c_body_roll_head_roll_arm", "{\"body\":{\"roll\":0.4},\"head\":{\"roll\":0.4},\"armL\":{\"z\":1.57}}", 15);
			if (Files.exists(skins.resolve("legacy_skin.png"))) {
				setConfig(ctx, cfg, "{\"size\":80,\"skinFile\":\"" + skins.resolve("legacy_skin.png") + "\"," + url + "}");
				rigShot(ctx, out, ctrl, "15_legacy_64x32_t_pose", "{\"armL\":{\"z\":1.5708},\"armR\":{\"z\":-1.5708},\"legL\":{\"x\":-0.6}}", 20);
				setConfig(ctx, cfg, "{\"size\":80," + face + "," + url + "}");
			}
			setConfig(ctx, cfg, "{\"size\":80,\"facing\":40," + face + "," + url + "}");
			rigShot(ctx, out, ctrl, "17_facing_+40", "{\"stop\":true}", 30);
			rigShot(ctx, out, ctrl, "17b_facing_+40_head_yaw_+0.6_armL", "{\"head\":{\"yaw\":0.6},\"armL\":{\"z\":1.57}}", 15);
			setConfig(ctx, cfg, "{\"size\":80,\"facing\":-40," + face + "," + url + "}");
			rigShot(ctx, out, ctrl, "17c_facing_-40", "{\"stop\":true}", 30);
			setConfig(ctx, cfg, "{\"size\":80," + face + "," + url + "}");
			rigShot(ctx, out, ctrl, "10_sender_stopped_1s+", "{\"stop\":true}", 40);
			rigShot(ctx, out, ctrl, "10b_sender_resumed", "{\"head\":{\"yaw\":0.6},\"mouth\":1}", 15);

			// account skin: its pixels come from the packaged default skin
			setConfig(ctx, cfg, "{\"size\":80," + url + "}");
			rig(ctrl, "{\"stop\":true}");
			ctx.waitTicks(30);
			rigShot(ctx, out, ctrl, "13_account_normal", "{\"stop\":true}", 5);
			rigShot(ctx, out, ctrl, "13a_account_blinkL", "{\"blinkL\":1}", 15);
			rigShot(ctx, out, ctrl, "13b_account_blinkR", "{\"blinkR\":1}", 15);
			rigShot(ctx, out, ctrl, "13c_account_mouth", "{\"mouth\":1}", 15);
			rigShot(ctx, out, ctrl, "13d_account_pose_head_arm", "{\"head\":{\"yaw\":0.6},\"armL\":{\"z\":1.57}}", 15);

			// settings screen
			rig(ctrl, "{\"stop\":true}");
			ctx.runOnClient(mc -> mc.player.connection.sendCommand("blocktuberhud"));
			waitForSettings(ctx);
			ctx.waitTicks(10);
			shot(ctx, out, "12a_settings_en");
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
			ctx.runOnClient(mc -> {
				mc.getLanguageManager().setSelected("zh_tw");
				mc.options.languageCode = "zh_tw";
				mc.reloadResourcePacks();
			});
			ctx.waitFor(mc -> mc.gui.overlay() == null, 1200);
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> mc.player.connection.sendCommand("blocktuberhud"));
			waitForSettings(ctx);
			ctx.waitTicks(10);
			shot(ctx, out, "12b_settings_zh_tw");
			ctx.runOnClient(mc -> mc.player.connection.sendCommand("blocktuberhud reload"));
			ctx.waitTicks(5);
			shot(ctx, out, "12b2_reload_feedback_zh_tw");
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
			ctx.runOnClient(mc -> {
				mc.getLanguageManager().setSelected("en_us");
				mc.options.languageCode = "en_us";
				mc.reloadResourcePacks();
			});
			ctx.waitFor(mc -> mc.gui.overlay() == null, 1200);
			ctx.waitTicks(10);

			// change through the real widgets: bad skin, then a good one, tracking off, arms, size, Done
			rig(ctrl, "{\"head\":{\"yaw\":0.6},\"mouth\":1}");
			ctx.runOnClient(mc -> mc.player.connection.sendCommand("blocktuberhud"));
			waitForSettings(ctx);
			click(ctx, w -> w instanceof EditBox, 0.5);
			ctx.getInput().typeChars(skins.resolve("bad_100.png").toString());
			ctx.waitTicks(5);
			shot(ctx, out, "12c_settings_bad_skin_error");
			ctx.runOnClient(mc -> editBox(mc).setValue(""));
			click(ctx, w -> w instanceof EditBox, 0.5);
			ctx.getInput().typeChars(skins.resolve("face_skin.png").toString());
			ctx.waitTicks(5);
			click(ctx, w -> w.getMessage().getString().startsWith("Arm width"), 0.5);
			click(ctx, w -> w.getMessage().getString().startsWith("Size"), 0.9);
			ctx.waitTicks(5);
			shot(ctx, out, "12d_settings_changed_live_preview");
			click(ctx, w -> w.getMessage().getString().startsWith("Source"), 0.5); // App -> Off
			ctx.waitTicks(20);
			shot(ctx, out, "12e_tracking_off_in_screen");
			ctx.clickScreenButton("gui.done");
			ctx.waitTicks(10);
			shot(ctx, out, "12f_after_done");
			saveText(out, "12_config_after_done.json", cfg);

			// Cancel restores what was saved
			ctx.runOnClient(mc -> mc.player.connection.sendCommand("blocktuberhud"));
			waitForSettings(ctx);
			click(ctx, w -> w.getMessage().getString().startsWith("Show figure"), 0.5);
			click(ctx, w -> w.getMessage().getString().startsWith("Margin"), 0.9);
			ctx.waitTicks(5);
			shot(ctx, out, "12g_cancel_before_figure_hidden_margin_changed");
			ctx.clickScreenButton("gui.cancel");
			ctx.waitTicks(10);
			shot(ctx, out, "12h_after_cancel");
			saveText(out, "12_config_after_cancel.json", cfg);

			// Escape is Cancel too
			ctx.runOnClient(mc -> mc.player.connection.sendCommand("blocktuberhud"));
			waitForSettings(ctx);
			click(ctx, w -> w.getMessage().getString().startsWith("Show figure"), 0.5);
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitFor(mc -> mc.gui.screen() == null, 100);
			ctx.waitTicks(10);
			shot(ctx, out, "12i_after_escape");
			saveText(out, "12_config_after_escape.json", cfg);

			// layout editor: drag the figure, scroll it bigger, right-drag to turn it; Done there, then Done in settings saves
			ctx.runOnClient(mc -> mc.player.connection.sendCommand("blocktuberhud"));
			waitForSettings(ctx);
			click(ctx, w -> w.getMessage().getString().startsWith("Edit position"), 0.5);
			ctx.waitFor(mc -> mc.gui.screen() != null && mc.gui.screen().getClass().getSimpleName().equals("HudLayoutScreen"), 100);
			ctx.waitTicks(5);
			shot(ctx, out, "18a_layout_editor");
			double[] centre = ctx.computeOnClient(mc -> {
				double s = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
				int[] b = io.github.mitsang.blocktuberhud.client.BlockTuberHudClient.config().box(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
				return new double[] {(b[0] + b[2]) / 2.0 * s, (b[1] + b[3]) / 2.0 * s, mc.getWindow().getScreenWidth(), mc.getWindow().getScreenHeight()};
			});
			ctx.getInput().setCursorPos(centre[0], centre[1]);
			ctx.waitTick();
			mouse(ctx, InputConstants.MOUSE_BUTTON_LEFT, 1);
			for (int i = 1; i <= 10; i++) {
				ctx.getInput().setCursorPos(centre[0] - (centre[0] - centre[2] * 0.3) * i / 10, centre[1] - (centre[1] - centre[3] * 0.45) * i / 10);
				ctx.waitTick();
			}
			mouse(ctx, InputConstants.MOUSE_BUTTON_LEFT, 0);
			ctx.runOnClient(mc -> mc.mouseHandler.onScroll(mc.getWindow().handle(), 0, 3));
			ctx.waitTick();
			mouse(ctx, InputConstants.MOUSE_BUTTON_RIGHT, 1);
			for (int i = 1; i <= 5; i++) {
				ctx.getInput().moveCursor(8, 0);
				ctx.waitTick();
			}
			mouse(ctx, InputConstants.MOUSE_BUTTON_RIGHT, 0);
			ctx.waitTicks(5);
			shot(ctx, out, "18b_layout_moved_bigger_turned");
			ctx.clickScreenButton("gui.done");
			waitForSettings(ctx);
			ctx.waitTicks(5);
			shot(ctx, out, "18c_settings_after_layout_done");
			ctx.clickScreenButton("gui.done");
			ctx.waitFor(mc -> mc.gui.screen() == null, 100);
			ctx.waitTicks(5);
			shot(ctx, out, "18d_saved_layout");
			saveText(out, "18_config_after_layout.json", cfg);

			ctx.getInput().pressKey(InputConstants.KEY_H);
			waitForSettings(ctx);
			ctx.waitTicks(10);
			shot(ctx, out, "16_key_h_opens_settings");
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitFor(mc -> mc.gui.screen() == null, 100);
		}
	}

	private static void waitForSettings(ClientGameTestContext ctx) {
		ctx.waitFor(mc -> mc.gui.screen() != null && mc.gui.screen().getClass().getSimpleName().equals("HudSettingsScreen"), 200);
	}

	private static EditBox editBox(net.minecraft.client.Minecraft mc) {
		for (GuiEventListener c : mc.gui.screen().children()) if (c instanceof EditBox e) return e;
		throw new IllegalStateException("no edit box");
	}

	/** Moves the cursor to the widget (fx across its width) and clicks it, like a player would. */
	private static void click(ClientGameTestContext ctx, Predicate<AbstractWidget> which, double fx) {
		double[] p = ctx.computeOnClient(mc -> {
			for (GuiEventListener c : mc.gui.screen().children()) {
				if (c instanceof AbstractWidget w && which.test(w)) {
					double s = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
					return new double[] {(w.getX() + w.getWidth() * fx) * s, (w.getY() + w.getHeight() / 2.0) * s};
				}
			}
			throw new IllegalStateException("widget not found");
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
		ctx.waitTick();
		// TestInput.pressMouse only feeds key mappings; the left button is 1 in this version, delivered like GLFW would
		var left = new net.minecraft.client.input.MouseButtonInfo(1, 0);
		ctx.runOnClient(mc -> mc.mouseHandler.onButton(mc.getWindow().handle(), left, 1));
		ctx.waitTick();
		ctx.runOnClient(mc -> mc.mouseHandler.onButton(mc.getWindow().handle(), left, 0));
		ctx.waitTick();
	}

	/** Presses (1) or releases (0) a mouse button where the cursor is, delivered like GLFW would. */
	private static void mouse(ClientGameTestContext ctx, int button, int action) {
		var info = new net.minecraft.client.input.MouseButtonInfo(button, 0);
		ctx.runOnClient(mc -> mc.mouseHandler.onButton(mc.getWindow().handle(), info, action));
		ctx.waitTick();
	}

	private static void rig(Path ctrl, String json) {
		try {
			Files.writeString(ctrl, json);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	private static void rigShot(ClientGameTestContext ctx, Path out, Path ctrl, String name, String json, int wait) {
		rig(ctrl, json);
		ctx.waitTicks(wait);
		shot(ctx, out, name);
	}

	private static void saveText(Path out, String name, Path file) {
		try {
			Files.writeString(out.resolve(name), Files.readString(file));
		} catch (IOException e) {
			throw new RuntimeException(e);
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
