package dev.eyw;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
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
 * What players hear and see when the world grows: a rising run of chimes for everyone, and waves of sparkles along the
 * new edge for players close enough to see it. Sent with vanilla packets, so it needs nothing on the client.
 */
public final class Effects {
	private static final int SPARKLE_RANGE = 32;
	private static final int MAX_SPARKLES = 420;
	/** Semitone steps of a major chord, one octave and a bit: each note of the run is one of these. */
	private static final int[] RUN = {0, 4, 7, 12, 16};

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
		if (!EywConfig.get().growEffects) {
			return;
		}
		// A burst of awards (a command granting everything) should not stack hundreds of runs.
		if (queue.size() > 64) {
			return;
		}
		int now = server.getTickCount();
		// Bigger gains play a longer, higher run and more waves.
		int notes = gained >= 100 ? 5 : gained >= 50 ? 5 : gained >= 10 ? 4 : 3;
		int waves = gained >= 50 ? 6 : gained >= 10 ? 5 : 4;
		float base = gained >= 100 ? 0.84F : gained >= 50 ? 0.75F : gained >= 10 ? 0.67F : 0.63F;

		toAll(server, SoundEvents.BEACON_POWER_SELECT, 0.9F, gained >= 10 ? 1.25F : 1.5F);
		toAll(server, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.6F, 1.0F);
		for (int i = 0; i < notes; i++) {
			float pitch = (float)(base * Math.pow(2, RUN[i] / 12.0));
			boolean last = i == notes - 1;
			queue.add(new Later(now + i * 2, () -> {
				toAll(server, SoundEvents.NOTE_BLOCK_CHIME.value(), 1.0F, pitch);
				toAll(server, SoundEvents.AMETHYST_BLOCK_CHIME, 2.2F, Math.min(2.0F, pitch * 1.5F));
				if (last) {
					toAll(server, SoundEvents.PLAYER_LEVELUP, gained >= 10 ? 0.6F : 0.3F, 1.3F);
					toAll(server, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.2F, 1.2F);
				}
			}));
		}
		for (int wave = 0; wave < waves; wave++) {
			int index = wave;
			queue.add(new Later(now + wave * 6, () -> sparkleAll(server, index)));
		}
	}

	private static void toAll(final MinecraftServer server, final SoundEvent sound, final float volume, final float pitch) {
		Holder<SoundEvent> holder = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.connection.send(new ClientboundSoundPacket(holder, SoundSource.MASTER, player.getX(), player.getY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
		}
	}

	private static void sparkleAll(final MinecraftServer server, final int wave) {
		Runtime.Snapshot snapshot = Runtime.snapshot();
		if (snapshot == null) {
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
	private static void sparkle(final ServerLevel level, final Region region, final int wave) {
		Set<Long> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			int px = player.getBlockX();
			int pz = player.getBlockZ();
			double y = player.getY() - 2 + wave * 2.5;
			for (int x = Math.max(region.minX(), px - SPARKLE_RANGE); x <= Math.min(region.maxX(), px + SPARKLE_RANGE); x++) {
				for (int z : new int[] {region.minZ(), region.maxZ()}) {
					if (Math.abs(z - pz) <= SPARKLE_RANGE && seen.size() < MAX_SPARKLES && seen.add(((long)x << 32) ^ (z & 0xFFFFFFFFL))) {
						column(level, x, y, z, wave);
					}
				}
			}
			for (int z = Math.max(region.minZ(), pz - SPARKLE_RANGE); z <= Math.min(region.maxZ(), pz + SPARKLE_RANGE); z++) {
				for (int x : new int[] {region.minX(), region.maxX()}) {
					if (Math.abs(x - px) <= SPARKLE_RANGE && seen.size() < MAX_SPARKLES && seen.add(((long)x << 32) ^ (z & 0xFFFFFFFFL))) {
						column(level, x, y, z, wave);
					}
				}
			}
		}
	}

	private static void column(final ServerLevel level, final int x, final double y, final int z, final int wave) {
		level.sendParticles(ParticleTypes.END_ROD, x + 0.5, y, z + 0.5, 3, 0.3, 1.5, 0.3, 0.04);
		SimpleParticleType extra = wave == 0 ? ParticleTypes.FIREWORK : wave % 2 == 1 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.TOTEM_OF_UNDYING;
		level.sendParticles(extra, x + 0.5, y, z + 0.5, wave == 0 ? 4 : 2, 0.3, 1.5, 0.3, wave == 0 ? 0.12 : 0.06);
	}

	private Effects() {
	}
}
