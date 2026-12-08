package dev.eyw;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunk;

/** /eyw status for everyone; /eyw add, /eyw set and /eyw probe for operators. */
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
					Commands.literal("add")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(
							Commands.argument("blocks", IntegerArgumentType.integer())
								.executes(c -> change(c.getSource(), IntegerArgumentType.getInteger(c, "blocks"), true))
						)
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

	private static int status(final CommandSourceStack source) {
		EywState state = Runtime.state(source.getServer());
		if (state == null) {
			source.sendFailure(Component.literal("This world was not created with Earn Your World."));
			return 0;
		}
		int side = EywConfig.get().sideFor(state.points());
		source.sendSuccess(
			() -> Component.literal(
				"World is " + side + "×" + side + " around x=" + state.centerX() + ", z=" + state.centerZ()
					+ ". " + state.points() + " blocks earned from " + state.awardedCount() + " advancements."
			),
			false
		);
		return side;
	}

	private static int change(final CommandSourceStack source, final int blocks, final boolean relative) {
		EywState state = Runtime.state(source.getServer());
		if (state == null) {
			source.sendFailure(Component.literal("This world was not created with Earn Your World."));
			return 0;
		}
		Progress.setPoints(source.getServer(), state, relative ? state.points() + blocks : blocks);
		int side = EywConfig.get().sideFor(state.points());
		source.sendSuccess(() -> Component.literal("World is now " + side + "×" + side + "."), true);
		return side;
	}

	private EywCommand() {
	}
}
