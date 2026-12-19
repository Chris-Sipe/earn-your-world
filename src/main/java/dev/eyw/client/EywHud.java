package dev.eyw.client;

import dev.eyw.EywConfig;
import dev.eyw.net.Payloads;
import net.minecraft.network.chat.Component;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The banner at the top centre of the screen and the world-size readout in the corner. */
public final class EywHud {
	public static final int TASK_COLOR = 0xFF55FF55;
	public static final int GOAL_COLOR = 0xFF55FFFF;
	public static final int CHALLENGE_COLOR = 0xFFFF7BFF;
	public static final int GREEN = 0xFF6BE36B;
	public static final int GRAY = 0xFFA8A8A8;
	public static final int WHITE = 0xFFFFFFFF;
	public static final int PANEL = 0xE6101014;
	public static final int BAR_BACK = 0xFF2C2C34;

	private static final int MIN_WIDTH = 150;
	private static final int MAX_WIDTH = 260;
	private static final int PILL_HEIGHT = 20;
	static final int PILL_EDGE = 0xFF10131C;
	private static final int PILL_BLUE = 0xFF1C6EA4;
	private static final int PILL_BLUE_LIGHT = 0xFF3A8CC2;
	static final int PILL_GOLD = 0xFFC9961A;
	static final int PILL_GOLD_LIGHT = 0xFFE6B740;
	private static final int TOP = 10;
	private static final long CONFETTI_MS = 3600;
	private static final int[] CONFETTI = {0xFF5C5C, 0xFFD23F, 0x4DFF6A, 0x4DC3FF, 0xC77DFF, 0xFFFFFF, 0xFF8AD8};
	private static final long SLIDE_MS = 220;
	private static final long HOLD_COMPLETE_MS = 4500;
	private static final long HOLD_STEP_MS = 2600;
	private static final long HOLD_BUSY_MS = 1100;
	private static final long BAR_FILL_MS = 600;
	private static final ItemStack GRASS = new ItemStack(Items.GRASS_BLOCK);
	private static final ItemStack LECTERN = new ItemStack(Items.LECTERN);

	public static int frameColor(final int frame) {
		return frame == Payloads.FRAME_CHALLENGE ? CHALLENGE_COLOR : frame == Payloads.FRAME_GOAL ? GOAL_COLOR : TASK_COLOR;
	}

	public static void extract(final GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!ClientState.active() || minecraft.gui.hud.isHidden()) {
			// Nothing waits for the HUD to come back: a banner about something long past would only confuse.
			ClientState.banners.clear();
			return;
		}
		EywConfig config = EywConfig.get();
		if (config.growEffects) {
			pulse(graphics);
		}
		// An opened world has no size left to report.
		if (config.showReadout && !minecraft.getDebugOverlay().showDebugScreen() && ClientState.stage() != Payloads.Status.STAGE_OPENED) {
			readout(graphics, minecraft.font);
		}
		if (config.showBanner) {
			banner(graphics, minecraft);
		}
		goals(graphics, minecraft);
	}

	private static void readout(final GuiGraphicsExtractor graphics, final Font font) {
		Payloads.Status status = ClientState.status;
		String size = "Size " + status.size();
		String earned = status.side() + " × " + status.side() + "  ·  " + status.earned() + "/" + status.total();
		int width = 24 + Math.max(font.width(size), font.width(earned)) + 6;
		graphics.fill(2, 2, 2 + width, 28, 0x90000000);
		graphics.fakeItem(GRASS, 6, 7);
		graphics.text(font, size, 26, 6, WHITE, true);
		graphics.text(font, earned, 26, 16, GRAY, true);
	}

	private static void banner(final GuiGraphicsExtractor graphics, final Minecraft minecraft) {
		ClientState.Shown shown = ClientState.banners.peekFirst();
		if (shown == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (shown.startMs == 0) {
			shown.startMs = now;
		}
		Payloads.Banner banner = shown.banner;
		long hold = ClientState.banners.size() > 2 ? HOLD_BUSY_MS : banner.complete() ? HOLD_COMPLETE_MS : HOLD_STEP_MS;
		long age = now - shown.startMs;
		if (age > SLIDE_MS + hold + SLIDE_MS) {
			ClientState.banners.pollFirst();
			return;
		}
		if (!shown.soundPlayed) {
			shown.soundPlayed = true;
			if (banner.complete()) {
				boolean challenge = banner.frame() == Payloads.FRAME_CHALLENGE;
				minecraft.getSoundManager().play(SimpleSoundInstance.forUI(challenge ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.UI_TOAST_IN, 1.0F, 1.0F));
			} else {
				minecraft.getSoundManager().play(SimpleSoundInstance.forUI(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.EXPERIENCE_ORB_PICKUP), 0.6F + 0.8F * banner.done() / Math.max(1, banner.total()), 0.35F));
			}
		}

		float visible = age < SLIDE_MS ? age / (float)SLIDE_MS : age > SLIDE_MS + hold ? 1 - (age - SLIDE_MS - hold) / (float)SLIDE_MS : 1;
		// Ease out, so it settles rather than stops.
		visible = 1 - (1 - visible) * (1 - visible);
		Font font = minecraft.font;
		String count = banner.complete() ? "" : banner.done() + "/" + banner.total();
		int countWidth = font.width(count);
		String title = fit(font, banner.title().getString(), MAX_WIDTH - 40 - (countWidth == 0 ? 0 : countWidth + 12) - 8);
		int width = Math.max(MIN_WIDTH, 40 + font.width(title) + (countWidth == 0 ? 0 : countWidth + 12) + 8);
		int fullHeight = banner.complete() ? PILL_HEIGHT + 30 : PILL_HEIGHT;
		int x = (graphics.guiWidth() - width) / 2;
		int y = Math.round(TOP - (1 - visible) * (fullHeight + TOP + 6));

		float target = banner.complete() ? 1 : banner.total() > 0 ? banner.done() / (float)banner.total() : 0;
		float t = Math.min(1, Math.max(0, (age - SLIDE_MS) / (float)BAR_FILL_MS));
		float fraction = banner.complete() ? t : shown.fromFraction + (target - shown.fromFraction) * t;
		pill(graphics, x, y, width, PILL_HEIGHT, fraction);

		// The advancement frame stands a little taller than the bar, as on the advancement screen.
		graphics.blitSprite(GuiPipeline.TEXTURED, frameSprite(banner.frame(), banner.complete()), x + 6, y - 3, 26, 26);
		graphics.fakeItem(banner.icon().create(), x + 11, y + 2);
		graphics.text(font, title, x + 38, y + 6, WHITE, true);
		if (countWidth > 0) {
			graphics.text(font, count, x + width - 8 - countWidth, y + 6, WHITE, true);
		}

		if (banner.complete()) {
			int color = frameColor(banner.frame());
			// The return home is worth no blocks and was never going to be: it gets words of its own and no running total.
			boolean home = banner.blocks() == Payloads.Banner.NO_BLOCKS;
			boolean whole = banner.blocks() == Payloads.Banner.WHOLE_WORLD;
			String gain = whole ? Component.translatable("eyw.home.unlocked").getString() : home ? Component.translatable("eyw.home.arrived").getString()
				: banner.blocks() > 0 ? "+" + banner.blocks() + (banner.blocks() == 1 ? " block" : " blocks") : "Already counted";
			Payloads.Status status = ClientState.status;
			String total = home || whole ? "" : "Total " + status.sizeText();
			int centerX = graphics.guiWidth() / 2;
			graphics.pose().pushMatrix();
			graphics.pose().translate(centerX, y + PILL_HEIGHT + 5);
			graphics.pose().scale(1.5F, 1.5F);
			graphics.text(font, gain, -font.width(gain) / 2, 0, color, true);
			graphics.pose().popMatrix();
			graphics.text(font, total, centerX - font.width(total) / 2, y + PILL_HEIGHT + 20, WHITE, true);
		}
	}

	/**
	 * The world grew: a green glow sweeps in from the screen edges and fades, wherever the player is looking.
	 * Gains of 50 or more turn it gold and rain confetti.
	 */
	private static void pulse(final GuiGraphicsExtractor graphics) {
		if (ClientState.pulseMs == 0) {
			return;
		}
		long age = System.currentTimeMillis() - ClientState.pulseMs;
		int gain = ClientState.pulseGain;
		boolean big = gain >= 50;
		long glowMs = big ? 1600 : gain >= 10 ? 1100 : 800;
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		if (age < glowMs) {
			float t = age / (float)glowMs;
			// Snap on, ease off; bigger gains flash twice.
			float strength = t < 0.08F ? t / 0.08F : (1 - t) * (1 - t);
			if (gain >= 10) {
				strength = Math.max(strength, 0.7F * (float)Math.max(0, Math.sin((t - 0.25) * Math.PI / 0.35)) * (t > 0.25F && t < 0.6F ? 1 : 0));
			}
			float peak = big ? 0.85F : gain >= 10 ? 0.7F : 0.55F;
			int rgb = big ? 0xFFD23F : 0x4DFF6A;
			int strips = big ? 22 : gain >= 10 ? 18 : 14;
			int thick = Math.max(2, Math.min(width, height) / 90);
			for (int i = 0; i < strips; i++) {
				float falloff = 1 - i / (float)strips;
				int alpha = Math.round(255 * peak * strength * falloff * falloff);
				if (alpha <= 2) {
					continue;
				}
				int color = alpha << 24 | rgb;
				int a = i * thick;
				int b = a + thick;
				graphics.fill(a, a, width - a, b, color);
				graphics.fill(a, height - b, width - a, height - a, color);
				graphics.fill(a, b, b, height - b, color);
				graphics.fill(width - b, b, width - a, height - b, color);
			}
		}
		if (big && age < CONFETTI_MS) {
			confetti(graphics, age, gain >= 100 ? 220 : 140, width, height);
		}
		if (age > Math.max(glowMs, big ? CONFETTI_MS : 0)) {
			ClientState.pulseMs = 0;
		}
	}

	/** Pieces are worked out from their index and the time alone, so nothing has to be stored per piece. */
	private static void confetti(final GuiGraphicsExtractor graphics, final long age, final int count, final int width, final int height) {
		float t = age / 1000F;
		for (int i = 0; i < count; i++) {
			float r1 = hash(i * 3 + 1);
			float r2 = hash(i * 3 + 2);
			float r3 = hash(i * 3 + 3);
			float delay = r3 * 0.9F;
			if (t < delay) {
				continue;
			}
			float life = t - delay;
			float x = r1 * width + (float)Math.sin(life * (3 + r2 * 4) + r3 * 6.28F) * (8 + r2 * 14);
			float y = -6 + life * (60 + r2 * 80) + life * life * 25;
			if (y > height) {
				continue;
			}
			// Pieces tumble: the visible face narrows and widens.
			float turn = (float)Math.abs(Math.sin(life * (5 + r1 * 6) + r2 * 6.28F));
			int w = 2 + Math.round(2 * turn);
			int h = 4 - Math.round(2 * turn);
			int fade = age > CONFETTI_MS - 600 ? Math.round(255 * (CONFETTI_MS - age) / 600F) : 255;
			graphics.fill(Math.round(x), Math.round(y), Math.round(x) + w, Math.round(y) + h, Math.max(0, fade) << 24 | CONFETTI[i % CONFETTI.length]);
		}
	}

	private static float hash(final int n) {
		int h = n * 0x9E3779B1;
		h ^= h >>> 15;
		h *= 0x85EBCA6B;
		h ^= h >>> 13;
		return (h & 0xFFFFFF) / (float)0x1000000;
	}

	/** Pinned advancements, top right, moved down when status effect icons are there. */
	private static void goals(final GuiGraphicsExtractor graphics, final Minecraft minecraft) {
		ClientPrefs prefs = ClientPrefs.get();
		Font font = minecraft.font;
		int width = 132;
		int x = graphics.guiWidth() - width - 2;
		int y = minecraft.player != null && !minecraft.player.getActiveEffects().isEmpty() ? 56 : 2;
		// The call home sits above every goal the player chose, and is not theirs to dismiss: it goes when they arrive.
		net.minecraft.core.BlockPos home = ClientState.home();
		if (ClientState.stage() == Payloads.Status.STAGE_CALLED && home != null && minecraft.player != null) {
			int far = (int)Math.hypot(minecraft.player.getX() - (home.getX() + 0.5), minecraft.player.getZ() - (home.getZ() + 0.5));
			boolean here = minecraft.level != null && minecraft.level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
			String title = Component.translatable("eyw.home.title").getString();
			String where = Component.translatable(here ? "eyw.home.mission" : "eyw.home.mission.elsewhere", far).getString();
			// Wider than a goal when it has to be: this one line must never be cut short.
			int missionWidth = Math.max(width, 24 + Math.max(font.width(title), font.width(where)) + 6);
			int missionX = graphics.guiWidth() - missionWidth - 2;
			graphics.fill(missionX, y, missionX + missionWidth, y + 26, 0x90000000);
			graphics.fill(missionX, y, missionX + 2, y + 26, PILL_GOLD_LIGHT);
			graphics.fakeItem(LECTERN, missionX + 5, y + 5);
			graphics.text(font, title, missionX + 24, y + 4, PILL_GOLD_LIGHT, true);
			graphics.text(font, where, missionX + 24, y + 15, WHITE, true);
			y += 28;
		}
		if (prefs.pinned.isEmpty() || ClientState.rows.isEmpty()) {
			return;
		}
		for (String id : prefs.pinned) {
			Payloads.Row row = null;
			for (Payloads.Row candidate : ClientState.rows) {
				if (candidate.id().toString().equals(id)) {
					row = candidate;
					break;
				}
			}
			if (row == null || row.done()) {
				continue;
			}
			graphics.fill(x, y, x + width, y + 26, 0x90000000);
			graphics.fakeItem(row.icon().create(), x + 4, y + 5);
			graphics.text(font, fit(font, row.title().getString(), width - 28), x + 24, y + 4, WHITE, true);
			if (row.stepsTotal() > 1) {
				String steps = row.stepsDone() + "/" + row.stepsTotal();
				int stepsWidth = font.width(steps);
				graphics.text(font, steps, x + width - 4 - stepsWidth, y + 15, GRAY, true);
				bar(graphics, x + 24, y + 17, width - 28 - stepsWidth - 6, 4, row.stepsDone() / (float)row.stepsTotal(), PILL_GOLD);
			} else {
				graphics.text(font, "+" + row.blocks() + (row.blocks() == 1 ? " block" : " blocks"), x + 24, y + 15, frameColor(row.frame()), true);
			}
			y += 28;
		}
	}

	/** A rounded bar whose background fills with gold from the left. */
	private static void pill(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height, final float fraction) {
		rounded(graphics, x, y, width, height, PILL_EDGE);
		rounded(graphics, x + 1, y + 1, width - 2, height - 2, PILL_BLUE);
		graphics.fill(x + 2, y + 1, x + width - 2, y + 2, PILL_BLUE_LIGHT);
		int filled = Math.round((width - 2) * Math.min(1, Math.max(0, fraction)));
		if (filled > 0) {
			graphics.enableScissor(x + 1, y + 1, x + 1 + filled, y + height - 1);
			rounded(graphics, x + 1, y + 1, width - 2, height - 2, PILL_GOLD);
			graphics.fill(x + 2, y + 1, x + width - 2, y + 2, PILL_GOLD_LIGHT);
			graphics.disableScissor();
		}
	}

	static void rounded(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height, final int color) {
		graphics.fill(x + 1, y, x + width - 1, y + height, color);
		graphics.fill(x, y + 1, x + 1, y + height - 1, color);
		graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, color);
	}

	public static Identifier frameSprite(final int frame, final boolean obtained) {
		String kind = frame == Payloads.FRAME_CHALLENGE ? "challenge" : frame == Payloads.FRAME_GOAL ? "goal" : "task";
		return Identifier.withDefaultNamespace("advancements/" + kind + "_frame_" + (obtained ? "obtained" : "unobtained"));
	}

	public static void bar(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height, final float fraction, final int color) {
		graphics.fill(x, y, x + width, y + height, BAR_BACK);
		int filled = Math.round(width * Math.min(1, Math.max(0, fraction)));
		if (filled > 0) {
			graphics.fill(x, y, x + filled, y + height, color);
		}
	}

	public static String fit(final Font font, final String text, final int width) {
		if (font.width(text) <= width) {
			return text;
		}
		return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
	}

	private EywHud() {
	}
}
