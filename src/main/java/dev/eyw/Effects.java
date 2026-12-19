package dev.eyw;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * What players hear and see when the world grows: a beacon charging and releasing into a chord for everyone, and waves
 * of sparkles along the new edge for players close enough to see it. Sent with vanilla packets, so it needs nothing on the client.
 */
public final class Effects {
	private static final int SPARKLE_RANGE = 40;
	/** Columns lit per wave. The edge is sampled evenly to stay under this, so a long edge costs no more than a short one. */
	private static final int MAX_SPARKLES = 110;
	/** Semitone steps of a major chord with the octave on top. */
	private static final int[] CHORD = {0, 4, 7, 12};

	private record Later(int dueTick, Runnable action) {
	}

	private static final List<Later> queue = new ArrayList<>();

	public static void tick(final MinecraftServer server) {
		if (queue.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		List<Runnable> due = new ArrayList<>();
		for (Iterator<Later> it = queue.iterator(); it.hasNext();) {
			Later later = it.next();
			if (later.dueTick <= now) {
				due.add(later.action);
				it.remove();
			}
		}
		due.forEach(Runnable::run);
	}

	public static void clear() {
		queue.clear();
	}

	public static void grew(final MinecraftServer server, final int gained) {
		if (!EywConfig.get().growEffects || !Runtime.limiting()) {
			return;
		}
		// A burst of awards (a command granting everything) should not stack hundreds of runs.
		if (queue.size() > 64) {
			return;
		}
		int now = server.getTickCount();
		fanfare(server, now, gained);
		int waves = gained >= 50 ? 12 : gained >= 10 ? 9 : 7;
		for (int wave = 0; wave < waves; wave++) {
			int index = wave;
			queue.add(new Later(now + wave * 4, () -> sparkleAll(server, index)));
		}
	}

	/** The sounds of the world growing, heavier and longer the more was earned. */
	private static void fanfare(final MinecraftServer server, final int now, final int gained) {
		boolean medium = gained >= 10;
		boolean big = gained >= 50;
		boolean huge = gained >= 100;

		// The charge: a beacon powering up, lower and heavier the more was earned.
		toAll(server, SoundEvents.BEACON_ACTIVATE, 1.4F, big ? 1.0F : medium ? 1.2F : 1.45F);
		toAll(server, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.7F, big ? 0.9F : 1.3F);

		// The release, a few ticks later: the beacon's confirm tone under a bright chord.
		float base = huge ? 0.84F : big ? 0.75F : medium ? 0.67F : 0.63F;
		queue.add(new Later(now + 5, () -> {
			toAll(server, SoundEvents.BEACON_POWER_SELECT, 1.3F, big ? 1.0F : 1.25F);
			for (int step : CHORD) {
				toAll(server, SoundEvents.NOTE_BLOCK_CHIME.value(), 0.8F, (float)(base * Math.pow(2, step / 12.0)));
			}
			toAll(server, SoundEvents.AMETHYST_BLOCK_CHIME, 2.2F, 1.2F);
			toAll(server, SoundEvents.AMETHYST_CLUSTER.breakSound().orElseThrow().value(), 1.0F, 1.3F);
		}));
		if (medium) {
			queue.add(new Later(now + 9, () -> toAll(server, SoundEvents.PLAYER_LEVELUP, 0.8F, 1.2F)));
		}
		if (big) {
			queue.add(new Later(now + 8, () -> toAll(server, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1.0F, 1.0F)));
			queue.add(new Later(now + 14, () -> toAll(server, SoundEvents.FIREWORK_ROCKET_TWINKLE, 1.0F, 1.0F)));
			queue.add(new Later(now + 20, () -> toAll(server, SoundEvents.FIREWORK_ROCKET_BLAST, 0.8F, 1.2F)));
		}
		if (huge) {
			queue.add(new Later(now + 5, () -> toAll(server, SoundEvents.TOTEM_USE, 0.45F, 1.1F)));
			queue.add(new Later(now + 26, () -> toAll(server, SoundEvents.FIREWORK_ROCKET_TWINKLE, 1.0F, 1.2F)));
		}
	}

	/** The edge letting go: the sound of the biggest growth there is, then sparkles riding the edge outward for as long as it can be seen. */
	public static void opened(final MinecraftServer server) {
		int now = server.getTickCount();
		fanfare(server, now, 100);
		for (int wave = 0; wave < 16; wave++) {
			int index = wave;
			queue.add(new Later(now + wave * 4, () -> sparkleAll(server, index)));
		}
	}

	/** The call home: a bell and a beacon, heard by everyone wherever they are. */
	public static void called(final MinecraftServer server) {
		int now = server.getTickCount();
		toAll(server, SoundEvents.BEACON_ACTIVATE, 1.6F, 0.8F);
		toAll(server, SoundEvents.BELL_BLOCK, 2.0F, 0.7F);
		queue.add(new Later(now + 30, () -> toAll(server, SoundEvents.BELL_RESONATE, 1.5F, 1.0F)));
	}

	private static void toAll(final MinecraftServer server, final SoundEvent sound, final float volume, final float pitch) {
		Holder<SoundEvent> holder = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.connection.send(new ClientboundSoundPacket(holder, SoundSource.MASTER, player.getX(), player.getY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
		}
	}

	private static void sparkleAll(final MinecraftServer server, final int wave) {
		Runtime.Snapshot snapshot = Runtime.snapshot();
		// A fully opened world has no edge left to light up.
		if (snapshot == null || snapshot.side() >= Runtime.OPEN_SIDE) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			Region region = Runtime.regionFor(level.dimension(), snapshot);
			if (region != null) {
				sparkle(level, region, wave);
			}
		}
	}

	/** One wave: a curtain along the edge. The first is a bright flash; later ones climb, so the edge seems to pulse upward. */
	// Sent to each player separately: the curtain is placed around that player, so others must not get a copy of it.
	private static void sparkle(final ServerLevel level, final Region region, final int wave) {
		for (ServerPlayer player : level.players()) {
			int px = player.getBlockX();
			int pz = player.getBlockZ();
			// Each wave sits higher than the last, then the cycle restarts: the edge reads as a wall of light pulsing upward.
			double y = player.getY() - 3 + (wave % 5) * 3.0;
			List<long[]> cells = new ArrayList<>();
			for (int x = Math.max(region.minX(), px - SPARKLE_RANGE); x <= Math.min(region.maxX(), px + SPARKLE_RANGE); x++) {
				for (int z : new int[] {region.minZ(), region.maxZ()}) {
					if (Math.abs(z - pz) <= SPARKLE_RANGE) {
						cells.add(new long[] {x, z});
					}
				}
			}
			for (int z = Math.max(region.minZ(), pz - SPARKLE_RANGE); z <= Math.min(region.maxZ(), pz + SPARKLE_RANGE); z++) {
				for (int x : new int[] {region.minX(), region.maxX()}) {
					if (Math.abs(x - px) <= SPARKLE_RANGE) {
						cells.add(new long[] {x, z});
					}
				}
			}
			// Shift the sample each wave so the gaps move and the curtain still looks continuous.
			int step = Math.max(1, Math.ceilDiv(cells.size(), MAX_SPARKLES));
			for (int i = wave % step; i < cells.size(); i += step) {
				column(level, player, (int)cells.get(i)[0], y, (int)cells.get(i)[1], wave);
			}
		}
	}

	private static void column(final ServerLevel level, final ServerPlayer player, final int x, final double y, final int z, final int wave) {
		level.sendParticles(player, ParticleTypes.END_ROD, true, false, x + 0.5, y, z + 0.5, 6, 0.35, 2.0, 0.35, 0.05);
		if (wave == 0) {
			// The flash: a dense burst the full height of the curtain.
			level.sendParticles(player, ParticleTypes.FIREWORK, true, false, x + 0.5, y + 5, z + 0.5, 10, 0.3, 6.0, 0.3, 0.15);
		} else {
			SimpleParticleType extra = wave % 2 == 1 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.TOTEM_OF_UNDYING;
			level.sendParticles(player, extra, true, false, x + 0.5, y, z + 0.5, 4, 0.35, 2.0, 0.35, 0.08);
		}
	}

	private Effects() {
	}
}
