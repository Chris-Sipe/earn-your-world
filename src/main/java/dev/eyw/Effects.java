package dev.eyw;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** What players hear and see when the world grows. Sent with vanilla packets, so it needs nothing on the client. */
public final class Effects {
	private static final int SPARKLE_RANGE = 24;
	private static final int MAX_SPARKLES = 240;

	/** A chime for every player wherever they are, and sparkles along the new edge for players close enough to see it. */
	public static void grew(final MinecraftServer server, final int gained) {
		if (!EywConfig.get().growEffects) {
			return;
		}
		// A bigger gain rings higher and fuller.
		float pitch = gained >= 100 ? 1.9F : gained >= 50 ? 1.6F : gained >= 10 ? 1.3F : 1.0F;
		Runtime.Snapshot snapshot = Runtime.snapshot();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			play(player, SoundEvents.AMETHYST_BLOCK_CHIME, 2.0F, pitch);
			play(player, SoundEvents.NOTE_BLOCK_CHIME.value(), 0.7F, pitch);
			if (gained >= 10) {
				play(player, SoundEvents.PLAYER_LEVELUP, 0.35F, pitch);
			}
		}
		if (snapshot == null) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			Region region = Runtime.regionFor(level.dimension(), snapshot);
			if (region != null) {
				sparkle(level, region);
			}
		}
	}

	private static void play(final ServerPlayer player, final SoundEvent sound, final float volume, final float pitch) {
		Holder<SoundEvent> holder = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound);
		player.connection.send(new ClientboundSoundPacket(holder, SoundSource.MASTER, player.getX(), player.getY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
	}

	private static void sparkle(final ServerLevel level, final Region region) {
		// Edge columns near any player, each once however many players are near it.
		Set<Long> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			int px = player.getBlockX();
			int pz = player.getBlockZ();
			double y = player.getY() + 1;
			for (int x = Math.max(region.minX(), px - SPARKLE_RANGE); x <= Math.min(region.maxX(), px + SPARKLE_RANGE); x++) {
				for (int z : new int[] {region.minZ(), region.maxZ()}) {
					if (Math.abs(z - pz) <= SPARKLE_RANGE && seen.size() < MAX_SPARKLES && seen.add(((long)x << 32) ^ (z & 0xFFFFFFFFL))) {
						level.sendParticles(ParticleTypes.END_ROD, x + 0.5, y, z + 0.5, 2, 0.3, 2.5, 0.3, 0.03);
					}
				}
			}
			for (int z = Math.max(region.minZ(), pz - SPARKLE_RANGE); z <= Math.min(region.maxZ(), pz + SPARKLE_RANGE); z++) {
				for (int x : new int[] {region.minX(), region.maxX()}) {
					if (Math.abs(x - px) <= SPARKLE_RANGE && seen.size() < MAX_SPARKLES && seen.add(((long)x << 32) ^ (z & 0xFFFFFFFFL))) {
						level.sendParticles(ParticleTypes.END_ROD, x + 0.5, y, z + 0.5, 2, 0.3, 2.5, 0.3, 0.03);
					}
				}
			}
		}
	}

	private Effects() {
	}
}
