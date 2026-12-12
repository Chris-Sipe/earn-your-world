package dev.eyw;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import dev.eyw.net.Sync;

/**
 * The ending. When a world has earned everything it can reach, players are called back to the first block, where a
 * lectern offers a choice: keep the small world, or open it into ordinary Minecraft. Server thread only.
 */
public final class Homecoming {
	/** Earned by returning to the first block once the call has gone out. */
	public static final Identifier ADVANCEMENT = Identifier.fromNamespaceAndPath(EarnYourWorld.MOD_ID, "where_it_all_started");
	/** The one advancement no small world can hold: 7 km of overworld distance through the Nether. */
	public static final Identifier LAST = Identifier.withDefaultNamespace("nether/fast_travel");

	/** The two entries of the list's "The Way Home" section: worth no blocks and left out of the "x of y" count. */
	public static boolean outsideTheCount(final Identifier id) {
		return id.equals(ADVANCEMENT) || id.equals(LAST);
	}

	/** Horizontal blocks from the first column that count as having returned, at any height. */
	public static final int RETURN_RADIUS = 2;
	private static final String CRITERION = "returned";
	private static final int ARRIVAL_TICKS = 10;
	private static final int LECTERN_TICKS = 20;
	/** How close to the lectern a player has to be to sign. */
	public static final int SIGN_REACH = 8;
	/** Blocks the edge moves outward per tick, on each side, while a world opens. */
	public static final int RING_STEP = 16;
	/** Side at which the moving edge is past anything a player can see, and the world simply becomes open. */
	public static final int RING_END = 1100;
	private static final int NAME_LENGTH = 32;
	/** Side the moving edge has reached, or -1 when no world is opening. Not saved: a restart opens the rest at once. */
	private static int ring = -1;

	/** Signatures the book keeps. Past this, keeping is still accepted and no longer written; opening always is. */
	public static final int MAX_SIGNATURES = 64;
	/** Ticks a player waits between signatures sent from the poem screen, which no command throttle covers. */
	private static final int SIGN_COOLDOWN_TICKS = 20;
	private static final Component CALL_LINE = Component.translatableWithFallback("eyw.home.call", "Everything this world holds is yours. Return to your first block.");
	private static final java.util.Map<java.util.UUID, Integer> lastSigned = new java.util.HashMap<>();

	public enum Refusal {
		NOT_CALLED("Nothing has called you here yet."),
		TOO_FAR("You have to be at the lectern on your first block to sign."),
		ALREADY_OPEN("This world is already open."),
		TOO_SOON("You signed a moment ago.");

		public final String message;

		Refusal(final String message) {
			this.message = message;
		}
	}

	public static void register() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			EywState state = Runtime.state(server);
			if (state != null) {
				greet(server, state, handler.getPlayer());
			}
		});
	}

	/**
	 * Brings a joining player up to date with an ending that moved on without them: the world's return is theirs too,
	 * and a player without the mod, who has no pinned mission, is told of a call nobody has answered yet.
	 *
	 * @return whether they were told of the call
	 */
	public static boolean greet(final MinecraftServer server, final EywState state, final ServerPlayer player) {
		if (state.stage().compareTo(EywState.Stage.RETURNED) >= 0) {
			grant(server, player);
			return false;
		}
		if (state.stage() != EywState.Stage.CALLED || Sync.hasMod(player)) {
			return false;
		}
		player.sendSystemMessage(CALL_LINE);
		return true;
	}

	/** Who signed, for the server log: the name in the book is whatever was typed, so the account is written beside it. */
	public static String signer(final ServerPlayer player, final String name) {
		return name + " (account " + player.getName().getString() + ", " + player.getUUID() + ")";
	}

	/** What the world still has to earn before the call: reachable, known to the table, and not one of the Way Home entries. */
	public static List<Identifier> waiting(final Feasibility.Report report, final EywState state) {
		List<Identifier> waiting = new ArrayList<>();
		for (Feasibility.Entry entry : report.entries()) {
			Identifier id = entry.id();
			if (entry.reachable() && !report.unchecked().contains(id) && !outsideTheCount(id) && !state.isAwarded(id)) {
				waiting.add(id);
			}
		}
		return waiting;
	}

	public static boolean finished(final Feasibility.Report report, final EywState state) {
		return waiting(report, state).isEmpty();
	}

	/** Sends the call if the world has just been finished, or was finished before the ending existed. */
	public static void check(final MinecraftServer server) {
		EywState state = Runtime.state(server);
		if (state != null && state.stage() == EywState.Stage.NONE) {
			check(server, state, Sync.report(server));
		}
	}

	public static void check(final MinecraftServer server, final EywState state, final Feasibility.Report report) {
		if (state.stage() == EywState.Stage.NONE && finished(report, state)) {
			call(server, state);
		}
	}

	/** The world is finished: light the way home. Does nothing once the call has gone out. */
	public static void call(final MinecraftServer server, final EywState state) {
		if (state.stage() != EywState.Stage.NONE) {
			return;
		}
		state.setStage(EywState.Stage.CALLED);
		HomeLectern.place(server.overworld(), state);
		Effects.called(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Sync.hasMod(player)) {
				player.sendSystemMessage(CALL_LINE);
			}
		}
		EarnYourWorld.LOGGER.info("The world is finished; the call home has gone out");
		Sync.sendStatusToAll(server);
	}

	public static void tick(final MinecraftServer server) {
		EywState state = Runtime.state(server);
		if (state == null || state.stage() == EywState.Stage.NONE) {
			return;
		}
		if (server.getTickCount() % ARRIVAL_TICKS == 0) {
			lookForArrival(server, state);
			beamForPlainClients(server, state);
		}
		if (server.getTickCount() % LECTERN_TICKS == 0) {
			HomeLectern.ensure(server.overworld(), state);
		}
		advanceRing(server, state);
	}

	/** Signs the book for this player, with the world's own state. */
	public static @org.jspecify.annotations.Nullable Refusal sign(final ServerPlayer player, final boolean open, final String typedName) {
		MinecraftServer server = player.level().getServer();
		EywState state = Runtime.state(server);
		return state == null ? Refusal.NOT_CALLED : sign(server, state, player, open, typedName);
	}

	/** A signature from the poem screen. It is a packet, so it is held to every rule a command would be; a refusal is told to the player. */
	public static @org.jspecify.annotations.Nullable Refusal signFromScreen(
		final MinecraftServer server, final @org.jspecify.annotations.Nullable EywState state, final ServerPlayer player, final dev.eyw.net.Payloads.SignPoem signed
	) {
		Integer last = lastSigned.get(player.getUUID());
		Refusal refusal = state == null ? Refusal.NOT_CALLED
			: last != null && server.getTickCount() - last < SIGN_COOLDOWN_TICKS && server.getTickCount() >= last ? Refusal.TOO_SOON
			: sign(server, state, player, signed.open(), signed.name());
		if (refusal == null) {
			lastSigned.put(player.getUUID(), server.getTickCount());
		}
		if (refusal != null) {
			player.sendSystemMessage(Component.literal(refusal.message).withStyle(net.minecraft.ChatFormatting.RED));
		}
		return refusal;
	}

	/** Shows the poem to a player whose client has the screen for it. A preview is the same screen, and signs nothing. */
	public static void showPoem(final ServerPlayer player, final boolean preview, final EywState.Stage stage, final List<String> signatures) {
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new dev.eyw.net.Payloads.OpenPoem(preview, stage.ordinal(), signatures));
	}

	/** Whether this player's client can show the poem screen; without it they read the lectern's book. */
	public static boolean hasPoemScreen(final ServerPlayer player) {
		return net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, dev.eyw.net.Payloads.OpenPoem.TYPE);
	}

	/**
	 * Writes a name under one of the two choices. Keeping can be signed as often as anyone likes and changes nothing
	 * about the world; opening can be signed once.
	 *
	 * @return why it was refused, or null when it was signed
	 */
	public static @org.jspecify.annotations.Nullable Refusal sign(
		final MinecraftServer server, final EywState state, final ServerPlayer player, final boolean open, final String typedName
	) {
		if (state.stage() == EywState.Stage.NONE) {
			return Refusal.NOT_CALLED;
		}
		if (state.stage() == EywState.Stage.OPENED) {
			return Refusal.ALREADY_OPEN;
		}
		BlockPos lectern = home(server, state);
		if (player.level().dimension() != Level.OVERWORLD || player.distanceToSqr(lectern.getX() + 0.5, lectern.getY() + 0.5, lectern.getZ() + 0.5) > SIGN_REACH * SIGN_REACH) {
			return Refusal.TOO_FAR;
		}
		String name = cleanName(typedName, player.getName().getString());
		// The lectern can be reached from further off than "standing by it". Whoever signs has come home.
		arrive(server, state, player.getName().getString());
		if (open) {
			EarnYourWorld.LOGGER.info("{} is opening the world", signer(player, name));
			open(server, state, name);
		} else {
			List<EywState.Signature> signed = state.signatures();
			boolean repeat = !signed.isEmpty() && !signed.getLast().open() && signed.getLast().name().equals(name);
			if (!repeat && signed.size() < MAX_SIGNATURES) {
				state.addSignature(new EywState.Signature(name, java.time.LocalDate.now().toString(), false));
			}
			state.setStage(EywState.Stage.KEPT);
			HomeLectern.ensure(server.overworld(), state);
			EarnYourWorld.LOGGER.info("{} signed to keep the world as it is", signer(player, name));
			Sync.sendStatusToAll(server);
		}
		return null;
	}

	/** Lets the edge go. The choice is saved first, so a server that stops while the world opens finishes on its next start. */
	public static void open(final MinecraftServer server, final EywState state, final String name) {
		if (state.stage() == EywState.Stage.OPENED) {
			return;
		}
		if (state.stage() == EywState.Stage.NONE) {
			state.setStage(EywState.Stage.CALLED);
			HomeLectern.place(server.overworld(), state);
		}
		// Opened from the console, nobody walked back; the return still belongs to the world.
		arrive(server, state, name);
		state.addSignature(new EywState.Signature(name, java.time.LocalDate.now().toString(), true));
		state.setStage(EywState.Stage.OPENED);
		HomeLectern.ensure(server.overworld(), state);
		Border.release(server);
		ring = EywConfig.get().sideFor(state.points());
		Runtime.publishOpen(state, ring);
		Revealer.markAllDirty();
		Effects.opened(server);
		Component line = Component.translatableWithFallback("eyw.home.opened", "%s let the edge go. The world is open.", name);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.sendSystemMessage(line);
		}
		EarnYourWorld.LOGGER.info("{} signed to open the world", name);
		Sync.sendStatusToAll(server);
	}

	/** One tick of an opening world: the edge moves out a step, until it is past sight and the rest opens at once. */
	public static void advanceRing(final MinecraftServer server, final EywState state) {
		if (ring < 0 || state.stage() != EywState.Stage.OPENED) {
			return;
		}
		ring += 2 * RING_STEP;
		if (ring >= RING_END) {
			ring = -1;
			Runtime.publishOpen(state, Runtime.OPEN_SIDE);
		} else {
			Runtime.publishOpen(state, ring);
		}
		Revealer.markAllDirty();
	}

	public static void clear() {
		ring = -1;
		lastSigned.clear();
	}

	/** A name fit to write in the book: no formatting codes or line breaks, at most 32 letters, never empty. */
	public static String cleanName(final String typed, final String fallback) {
		StringBuilder clean = new StringBuilder();
		for (int i = 0; i < typed.length(); i++) {
			char c = typed.charAt(i);
			if (c == '\u00a7') {
				i++;
			} else if (!Character.isISOControl(c)) {
				clean.append(c);
			}
		}
		String name = clean.toString().strip();
		if (name.length() > NAME_LENGTH) {
			name = name.substring(0, NAME_LENGTH).strip();
		}
		return name.isEmpty() ? fallback : name;
	}

	/** The call has been answered: the return is the world's, so everyone online is given it. Only acts on a called world. */
	private static void arrive(final MinecraftServer server, final EywState state, final String who) {
		if (state.stage() != EywState.Stage.CALLED) {
			return;
		}
		state.setStage(EywState.Stage.RETURNED);
		HomeLectern.ensure(server.overworld(), state);
		for (ServerPlayer each : server.getPlayerList().getPlayers()) {
			grant(server, each);
		}
		EarnYourWorld.LOGGER.info("{} returned to where it all started", who);
	}

	/** The first player to stand by the first column completes the return for the whole world. */
	public static void lookForArrival(final MinecraftServer server, final EywState state) {
		if (state.stage() != EywState.Stage.CALLED) {
			return;
		}
		double reach = RETURN_RADIUS + 0.5;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level().dimension() == Level.OVERWORLD && !player.isSpectator()
				&& Math.abs(player.getX() - (state.centerX() + 0.5)) <= reach && Math.abs(player.getZ() - (state.centerZ() + 0.5)) <= reach) {
				arrive(server, state, player.getName().getString());
				Sync.sendStatusToAll(server);
				return;
			}
		}
	}

	/** Players without the mod cannot be sent the beam, so they get a column of sparks over the first block instead. */
	private static void beamForPlainClients(final MinecraftServer server, final EywState state) {
		if (state.stage() != EywState.Stage.CALLED && state.stage() != EywState.Stage.RETURNED) {
			return;
		}
		BlockPos lectern = home(server, state);
		ServerLevel overworld = server.overworld();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level() == overworld && !Sync.hasMod(player)) {
				for (int up = 2; up <= 200; up += 3) {
					overworld.sendParticles(player, net.minecraft.core.particles.ParticleTypes.END_ROD, true, true, lectern.getX() + 0.5, lectern.getY() + up, lectern.getZ() + 0.5, 1, 0.05, 0.5, 0.05, 0.0);
				}
			}
		}
	}

	/** Back to before the call. Not possible once the world is open: hidden terrain cannot be hidden again. */
	public static void reset(final MinecraftServer server, final EywState state) {
		if (state.stage() == EywState.Stage.OPENED) {
			throw new IllegalStateException("This world has been opened. Hidden terrain cannot be hidden again.");
		}
		AdvancementHolder holder = server.getAdvancements().get(ADVANCEMENT);
		if (holder != null) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				player.getAdvancements().revoke(holder, CRITERION);
			}
		}
		HomeLectern.remove(server.overworld(), state);
		state.clearEnding();
		Sync.sendStatusToAll(server);
	}

	/** Where the lectern stands, or will stand: on top of whatever is highest in the first column. */
	public static BlockPos home(final MinecraftServer server, final EywState state) {
		ServerLevel overworld = server.overworld();
		if (state.lecternY() != Integer.MIN_VALUE) {
			return new BlockPos(state.centerX(), state.lecternY(), state.centerZ());
		}
		overworld.getChunk(state.centerX() >> 4, state.centerZ() >> 4);
		int top = overworld.getHeight(Heightmap.Types.WORLD_SURFACE, state.centerX(), state.centerZ());
		return new BlockPos(state.centerX(), Math.min(top, overworld.getMaxY()), state.centerZ());
	}

	private static void grant(final MinecraftServer server, final ServerPlayer player) {
		AdvancementHolder holder = server.getAdvancements().get(ADVANCEMENT);
		if (holder != null) {
			player.getAdvancements().award(holder, CRITERION);
		}
	}

	private Homecoming() {
	}
}
