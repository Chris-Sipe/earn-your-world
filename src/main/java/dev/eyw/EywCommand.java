package dev.eyw;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunk;

/** /eyw status for everyone; /eyw add, /eyw set, /eyw probe and /eyw feasibility for operators. */
public final class EywCommand {
	public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("eyw")
				.then(Commands.literal("status").executes(c -> status(c.getSource())))
				.then(
					Commands.literal("probe")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(
							Commands.argument("x", IntegerArgumentType.integer())
								.then(
									Commands.argument("z", IntegerArgumentType.integer())
										.executes(c -> probe(c.getSource(), IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z")))
								)
						)
				)
				.then(
					Commands.literal("feasibility")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.executes(c -> feasibility(c.getSource(), false))
						.then(Commands.literal("detail").executes(c -> feasibility(c.getSource(), true)))
				)
				.then(
					Commands.literal("scout")
						.requires(Commands.hasPermission(Commands.LEVEL_OWNERS))
						.then(
							Commands.argument("seeds", IntegerArgumentType.integer(1))
								.executes(c -> {
									SeedScout.run(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "seeds"));
									return 1;
								})
						)
				)
				.then(
					Commands.literal("add")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(
							Commands.argument("blocks", IntegerArgumentType.integer())
								.executes(c -> change(c.getSource(), IntegerArgumentType.getInteger(c, "blocks"), true))
						)
				)
				.then(
					Commands.literal("finish")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.executes(c -> finish(c.getSource()))
				)
				.then(
					Commands.literal("home")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.executes(c -> home(c.getSource()))
						.then(Commands.literal("tp").executes(c -> homeTp(c.getSource())))
						.then(Commands.literal("reset").executes(c -> homeReset(c.getSource())))
						.then(
							// For testing from the server console, where nobody can stand at the lectern.
							Commands.literal("open")
								.requires(Commands.hasPermission(Commands.LEVEL_OWNERS))
								.executes(c -> homeOpen(c.getSource()))
						)
				)
				.then(
					// The poem screen as a preview, for looking at: whatever is chosen and signed in it changes nothing.
					Commands.literal("poem")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.executes(c -> poem(c.getSource(), dev.eyw.EywState.Stage.CALLED))
						.then(Commands.literal("again").executes(c -> poem(c.getSource(), dev.eyw.EywState.Stage.KEPT)))
						.then(Commands.literal("opened").executes(c -> poem(c.getSource(), dev.eyw.EywState.Stage.OPENED)))
				)
				.then(
					// What the last page of the lectern's book runs. Anyone may, but only standing at the lectern.
					Commands.literal("sign")
						.then(Commands.literal("keep").executes(c -> sign(c.getSource(), false)))
						.then(Commands.literal("open").executes(c -> sign(c.getSource(), true)))
				)
				.then(
					Commands.literal("set")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(
							Commands.argument("blocks", IntegerArgumentType.integer(0))
								.executes(c -> change(c.getSource(), IntegerArgumentType.getInteger(c, "blocks"), false))
						)
				)
		);
	}

	/** Reports what is actually in a column, for checking a world without flying to it. */
	private static int probe(final CommandSourceStack source, final int x, final int z) {
		ServerLevel level = source.getLevel();
		LevelChunk chunk = level.getChunkAt(new BlockPos(x, 0, z));
		Revealer.sync(level, chunk);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int blocks = 0;
		int top = level.getMinY() - 1;
		for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
			if (!chunk.getBlockState(pos.set(x, y, z)).isAir()) {
				blocks++;
				top = y;
			}
		}
		Set<String> structures = new TreeSet<>();
		for (int y = level.getMinY(); y <= level.getMaxY(); y += 2) {
			StructureStart start = level.structureManager().getStructureWithPieceAt(pos.set(x, y, z), structure -> true);
			if (start.isValid()) {
				structures.add(String.valueOf(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure())));
			}
		}
		int count = blocks;
		int topY = top;
		boolean stashed = chunk.hasAttached(ChunkStash.TYPE);
		source.sendSuccess(
			() -> Component.literal(
				"Column x=" + x + ", z=" + z + " in " + level.dimension().identifier() + ": " + count + " blocks"
					+ (count > 0 ? ", top y=" + topY : "") + ", sky light at top " + level.getBrightness(LightLayer.SKY, new BlockPos(x, Math.max(topY, level.getMinY()) + 1, z))
					+ (stashed ? ", chunk has hidden terrain" : ", chunk fully revealed")
					+ (structures.isEmpty() ? "" : ", structures: " + String.join(" ", structures))
			),
			false
		);
		return count;
	}

	/** Which advancements this world can reach, and what stops the rest. */
	private static int feasibility(final CommandSourceStack source, final boolean detail) {
		EywState state = Runtime.state(source.getServer());
		if (state == null) {
			source.sendFailure(Component.literal("This world was not created with Earn Your World."));
			return 0;
		}
		Feasibility.Report report = Feasibility.analyse(source.getServer(), state.centerX(), state.centerZ());
		List<String> lines = new ArrayList<>();
		lines.add("Feasibility for the centre at x=" + report.centerX() + ", z=" + report.centerZ() + ":");
		lines.add(
			report.reachableCount() + " of " + report.entries().size() + " advancements are reachable. The world can grow to "
				+ report.finalSide() + " wide (" + report.maxSide() + " if every advancement were possible)."
		);
		lines.add(milestone(report, "The Nether", "story/enter_the_nether"));
		lines.add(milestone(report, "The End", "story/enter_the_end"));
		if (detail) {
			lines.add("In the order they open up (world size needed, then what decides it):");
			report.entries().stream()
				.filter(Feasibility.Entry::reachable)
				.sorted(Comparator.comparingInt((Feasibility.Entry e) -> e.need().side()).thenComparing(e -> e.id().toString()))
				.forEach(e -> lines.add("  " + e.need().side() + "  " + e.id().getPath() + (e.need().why().isEmpty() ? "" : "  <- " + e.need().why())));
		}
		Map<String, List<Feasibility.Entry>> blocked = Feasibility.blockedByReason(report);
		if (!blocked.isEmpty()) {
			lines.add("Out of reach:");
			blocked.forEach((why, entries) -> {
				int side = entries.get(0).need().side();
				String needs = side == Feasibility.UNREACHABLE ? "" : " (needs a world " + side + " wide)";
				lines.add("  " + why + needs + ": " + String.join(", ", entries.stream().map(e -> e.id().getPath()).toList()));
			});
		}
		if (!report.unchecked().isEmpty()) {
			lines.add("Not checked: " + String.join(", ", report.unchecked().stream().map(id -> id.getPath()).toList()));
		}
		lines.add("Mob drops, trades and luck are not checked. Structure distances are to where the structure starts.");
		for (String line : lines) {
			source.sendSuccess(() -> Component.literal(line), false);
		}
		return (int)report.reachableCount();
	}

	private static String milestone(final Feasibility.Report report, final String name, final String path) {
		Feasibility.Entry entry = report.entry(path);
		if (entry == null) {
			return name + ": not an advancement in this game version.";
		}
		return entry.reachable()
			? name + ": reachable once the world is " + Math.max(entry.need().side(), 1) + " wide (" + entry.need().why() + ")."
			: name + ": out of reach (" + entry.need().why() + ").";
	}

	private static int status(final CommandSourceStack source) {
		EywState state = Runtime.state(source.getServer());
		if (state == null) {
			source.sendFailure(Component.literal("This world was not created with Earn Your World."));
			return 0;
		}
		int side = EywConfig.get().sideFor(state.points());
		source.sendSuccess(
			() -> Component.literal(
				"Size " + EywConfig.get().sizeFor(state.points()) + " (" + side + "×" + side + ") around x=" + state.centerX() + ", z=" + state.centerZ()
					+ ". " + state.points() + " blocks earned from " + state.awardedCount() + " advancements. Ending: " + ending(state.stage()) + "."
			),
			false
		);
		return side;
	}

	private static String ending(final EywState.Stage stage) {
		return switch (stage) {
			case NONE -> "not called";
			case CALLED -> "called";
			case RETURNED -> "returned";
			case KEPT -> "kept";
			case OPENED -> "opened";
		};
	}

	private static @org.jspecify.annotations.Nullable EywState stateOrFail(final CommandSourceStack source) {
		EywState state = Runtime.state(source.getServer());
		if (state == null) {
			source.sendFailure(Component.literal("This world was not created with Earn Your World."));
		}
		return state;
	}

	/** For testing the ending: earns everything this world can reach, exactly as play would. */
	private static int finish(final CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		EywState state = stateOrFail(source);
		if (state == null) {
			return 0;
		}
		net.minecraft.server.level.ServerPlayer player = source.getPlayerOrException();
		java.util.List<net.minecraft.resources.Identifier> waiting = Homecoming.waiting(dev.eyw.net.Sync.report(source.getServer()), state);
		for (net.minecraft.resources.Identifier id : waiting) {
			net.minecraft.advancements.AdvancementHolder holder = source.getServer().getAdvancements().get(id);
			if (holder != null) {
				for (String criterion : java.util.List.copyOf(holder.value().criteria().keySet())) {
					player.getAdvancements().award(holder, criterion);
				}
			}
		}
		// Advancements another player already earned for the world are done; if nothing was left, send the call anyway.
		Homecoming.check(source.getServer());
		source.sendSuccess(() -> Component.literal("Earned " + waiting.size() + " advancements. Ending: " + ending(state.stage()) + "."), true);
		return waiting.size();
	}

	private static int home(final CommandSourceStack source) {
		EywState state = stateOrFail(source);
		if (state == null) {
			return 0;
		}
		if (state.stage() != EywState.Stage.NONE) {
			source.sendFailure(Component.literal("The call has already gone out. Ending: " + ending(state.stage()) + "."));
			return 0;
		}
		Homecoming.call(source.getServer(), state);
		BlockPos at = Homecoming.home(source.getServer(), state);
		source.sendSuccess(() -> Component.literal("The call home has gone out. The lectern is at " + at.toShortString() + "."), true);
		return 1;
	}

	private static int homeTp(final CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		EywState state = stateOrFail(source);
		if (state == null) {
			return 0;
		}
		BlockPos at = Homecoming.home(source.getServer(), state);
		net.minecraft.server.level.ServerPlayer player = source.getPlayerOrException();
		player.teleportTo(source.getServer().overworld(), at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), false);
		return 1;
	}

	private static int homeOpen(final CommandSourceStack source) {
		EywState state = stateOrFail(source);
		if (state == null) {
			return 0;
		}
		if (state.stage() == EywState.Stage.OPENED) {
			source.sendFailure(Component.literal(Homecoming.Refusal.ALREADY_OPEN.message));
			return 0;
		}
		Homecoming.open(source.getServer(), state, source.getTextName());
		source.sendSuccess(() -> Component.literal("The world is opening."), true);
		return 1;
	}

	private static int poem(final CommandSourceStack source, final dev.eyw.EywState.Stage stage) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		net.minecraft.server.level.ServerPlayer player = source.getPlayerOrException();
		if (!Homecoming.hasPoemScreen(player)) {
			source.sendFailure(Component.literal("The poem screen needs the mod on your own game. The book on the lectern holds the same words."));
			return 0;
		}
		// The later readings show who signed; a preview has nobody, so it borrows the reader's name.
		java.util.List<String> signatures = stage == dev.eyw.EywState.Stage.CALLED ? java.util.List.of()
			: java.util.List.of("— " + player.getName().getString() + ", " + java.time.LocalDate.now() + ", " + (stage == dev.eyw.EywState.Stage.OPENED ? "opened" : "kept"));
		Homecoming.showPoem(player, true, stage, signatures);
		return 1;
	}

	private static int sign(final CommandSourceStack source, final boolean open) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		net.minecraft.server.level.ServerPlayer player = source.getPlayerOrException();
		Homecoming.Refusal refusal = Homecoming.sign(player, open, player.getName().getString());
		if (refusal != null) {
			source.sendFailure(Component.literal(refusal.message));
			return 0;
		}
		return 1;
	}

	private static int homeReset(final CommandSourceStack source) {
		EywState state = stateOrFail(source);
		if (state == null) {
			return 0;
		}
		try {
			Homecoming.reset(source.getServer(), state);
		} catch (IllegalStateException refused) {
			source.sendFailure(Component.literal(refused.getMessage()));
			return 0;
		}
		source.sendSuccess(() -> Component.literal("The ending has been put back to before the call."), true);
		return 1;
	}

	private static int change(final CommandSourceStack source, final int blocks, final boolean relative) {
		EywState state = Runtime.state(source.getServer());
		if (state == null) {
			source.sendFailure(Component.literal("This world was not created with Earn Your World."));
			return 0;
		}
		Progress.setPoints(source.getServer(), state, relative ? state.points() + blocks : blocks);
		int side = EywConfig.get().sideFor(state.points());
		source.sendSuccess(() -> Component.literal("Size is now " + EywConfig.get().sizeFor(state.points()) + " (" + side + "×" + side + ")."), true);
		return side;
	}

	private EywCommand() {
	}
}
