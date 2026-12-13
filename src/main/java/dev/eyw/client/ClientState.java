package dev.eyw.client;

import dev.eyw.net.Payloads;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** What the server last told this client. Client thread only. */
public final class ClientState {
	/** A banner on screen or waiting for its turn. */
	public static final class Shown {
		public Payloads.Banner banner;
		/** When it started sliding in, or 0 while it waits. */
		public long startMs;
		/** The bar fills from here, so a step visibly moves it. */
		public float fromFraction;
		public boolean soundPlayed;

		Shown(final Payloads.Banner banner) {
			this.banner = banner;
			this.fromFraction = banner.total() > 0 ? Math.max(0, banner.done() - 1) / (float)banner.total() : 0;
		}
	}

	private static final int MAX_QUEUE = 6;

	public static Payloads.@Nullable Status status;
	public static List<Payloads.Row> rows = List.of();
	/** Bumped whenever {@link #rows} is replaced, so the screen knows to lay itself out again. */
	public static int rowsVersion;
	/** Pinned goals seen unfinished in this world during this session. */
	public static final java.util.Set<String> openGoals = new java.util.HashSet<>();
	public static final Deque<Shown> banners = new ArrayDeque<>();
	/** When the world last grew, for the flash at the screen edges; 0 for never. */
	public static long pulseMs;
	/** How many blocks that growth was. */
	public static int pulseGain;

	public static void setStatus(final Payloads.Status next) {
		if (status != null && status.active() && next.active() && next.points() > status.points()) {
			long now = System.currentTimeMillis();
			// Several awards in one moment count as one bigger pulse.
			pulseGain = now - pulseMs < 400 ? pulseGain + next.points() - status.points() : next.points() - status.points();
			pulseMs = now;
		}
		status = next;
	}

	/** How far the ending has got, as one of {@code Payloads.Status.STAGE_*}. */
	public static int stage() {
		return active() ? status.stage() : Payloads.Status.STAGE_NONE;
	}

	/** Where the lectern stands, once the call has gone out. */
	public static net.minecraft.core.@Nullable BlockPos home() {
		return stage() == Payloads.Status.STAGE_NONE ? null : new net.minecraft.core.BlockPos(status.homeX(), status.homeY(), status.homeZ());
	}

	public static boolean active() {
		return status != null && status.active();
	}

	public static void push(final Payloads.Banner banner) {
		if (banner.blocks() == Payloads.Banner.WHOLE_WORLD) {
			// The same gold glow and confetti as the biggest growth.
			pulseMs = System.currentTimeMillis();
			pulseGain = 100;
		}
		// A burst of steps on the same advancement updates the banner already there instead of queueing one each.
		for (Shown shown : banners) {
			if (!shown.banner.complete() && !banner.complete() && shown.banner.title().equals(banner.title())) {
				shown.banner = banner;
				return;
			}
		}
		// The finished banner replaces a waiting step banner for the same advancement.
		banners.removeIf(shown -> shown.startMs == 0 && !shown.banner.complete() && banner.complete() && shown.banner.title().equals(banner.title()));
		while (banners.size() >= MAX_QUEUE) {
			banners.removeLast();
		}
		banners.addLast(new Shown(banner));
	}

	public static void clear() {
		openGoals.clear();
		status = null;
		rows = List.of();
		rowsVersion++;
		banners.clear();
		pulseMs = 0;
	}

	private ClientState() {
	}
}
