package dev.eyw.test;

import dev.eyw.EywState;
import dev.eyw.Feasibility;
import dev.eyw.Homecoming;
import dev.eyw.Runtime;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

/** The ending. Tests that change the world's ending state put it back before they finish: every test shares one world. */
public class HomecomingGameTest {
	@GameTest
	public void endingStateSurvivesSaving(final GameTestHelper helper) {
		EywState state = new EywState();
		state.activate(3, -4);
		state.setStage(EywState.Stage.KEPT);
		state.setLecternY(70);
		state.addSignature(new EywState.Signature("Ada", "2026-12-12", false));

		Tag saved = EywState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow();
		EywState loaded = EywState.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
		helper.assertTrue(loaded.stage() == EywState.Stage.KEPT, "the stage should be saved");
		helper.assertTrue(loaded.lecternY() == 70, "the lectern height should be saved");
		helper.assertTrue(loaded.signatures().equals(java.util.List.of(new EywState.Signature("Ada", "2026-12-12", false))), "signatures should be saved");

		// A world saved before the ending existed has none of these fields.
		CompoundTag old = ((CompoundTag)saved).copy();
		old.remove("stage");
		old.remove("lectern_y");
		old.remove("signatures");
		EywState before = EywState.CODEC.parse(NbtOps.INSTANCE, old).getOrThrow();
		helper.assertTrue(before.stage() == EywState.Stage.NONE, "an older world starts with no ending");
		helper.assertTrue(before.lecternY() == Integer.MIN_VALUE, "an older world has no lectern");
		helper.assertTrue(before.signatures().isEmpty(), "an older world has no signatures");
		helper.assertTrue(before.centerX() == 3 && before.centerZ() == -4, "the rest of an older world still loads");
		helper.succeed();
	}

	@GameTest
	public void theWayHomeIsOutsideTheCount(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		EywState state = Runtime.state(server);
		AdvancementHolder home = server.getAdvancements().get(Homecoming.ADVANCEMENT);
		helper.assertTrue(home != null && home.value().display().isPresent(), "the new advancement should exist and be shown");
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		int before = state.points();
		complete(player, home);
		helper.assertTrue(player.getAdvancements().getOrStartProgress(home).isDone(), "the player should hold it");
		helper.assertTrue(state.points() == before, "returning home should not grow the world");
		helper.assertTrue(!state.isAwarded(Homecoming.ADVANCEMENT), "it should not be counted among the world's advancements");

		Feasibility.Report report = Feasibility.analyse(server, state.centerX(), state.centerZ());
		helper.assertTrue(report.entry(Homecoming.ADVANCEMENT.getPath()) == null && !report.unchecked().contains(Homecoming.ADVANCEMENT),
			"the reachability report should not know about it");
		helper.assertTrue(Homecoming.outsideTheCount(Homecoming.LAST) && Homecoming.outsideTheCount(Homecoming.ADVANCEMENT)
			&& !Homecoming.outsideTheCount(net.minecraft.resources.Identifier.withDefaultNamespace("story/mine_stone")), "only the two Way Home entries are outside the count");
		helper.assertTrue(dev.eyw.net.Sync.countedTotal(server) == report.entries().size() - 1, "the shown total leaves out the Nether one as well");
		helper.succeed();
	}

	/** A state of its own at the real centre: the shared world's own record of advancements cannot be un-earned. */
	static EywState detached(final MinecraftServer server) {
		EywState real = Runtime.state(server);
		EywState state = new EywState();
		state.activate(real.centerX(), real.centerZ());
		return state;
	}

	@GameTest
	public void theCallAndTheReturn(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		EywState state = detached(server);
		Feasibility.Report report = dev.eyw.net.Sync.report(server);
		java.util.List<net.minecraft.resources.Identifier> waiting = Homecoming.waiting(report, state);
		helper.assertTrue(waiting.size() > 10, "a new world should have plenty left to earn, found " + waiting.size());
		helper.assertTrue(!waiting.contains(Homecoming.LAST) && !waiting.contains(Homecoming.ADVANCEMENT), "the Way Home entries never hold the call back");

		for (net.minecraft.resources.Identifier id : waiting.subList(1, waiting.size())) {
			state.markAwarded(id);
		}
		Homecoming.check(server, state, report);
		helper.assertTrue(state.stage() == EywState.Stage.NONE, "one advancement short, nothing should happen");
		// The same path a world takes that was finished before the ending existed: everything earned, stage still NONE.
		state.markAwarded(waiting.getFirst());
		Homecoming.check(server, state, report);
		helper.assertTrue(state.stage() == EywState.Stage.CALLED, "the last reachable advancement should send the call");
		Homecoming.check(server, state, report);
		helper.assertTrue(state.stage() == EywState.Stage.CALLED, "checking again should change nothing");

		// An advancement the table does not know about (another mod, a datapack) must not hold the ending back.
		net.minecraft.resources.Identifier foreign = net.minecraft.resources.Identifier.fromNamespaceAndPath("other", "thing");
		java.util.List<Feasibility.Entry> entries = new java.util.ArrayList<>(report.entries());
		entries.add(new Feasibility.Entry(foreign, 1, new Feasibility.Need(0, ""), 1));
		Feasibility.Report withForeign = new Feasibility.Report(report.centerX(), report.centerZ(), report.maxSide(), report.finalSide(), entries, java.util.List.of(foreign));
		helper.assertTrue(Homecoming.finished(withForeign, state), "an unknown advancement should not count as unfinished");

		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AdvancementHolder home = server.getAdvancements().get(Homecoming.ADVANCEMENT);
		net.minecraft.core.BlockPos lectern = Homecoming.home(server, state);
		player.teleportTo(server.overworld(), state.centerX() + 10.5, lectern.getY(), state.centerZ() + 0.5, java.util.Set.of(), 0, 0, false);
		Homecoming.lookForArrival(server, state);
		helper.assertTrue(state.stage() == EywState.Stage.CALLED, "ten blocks away is not home");
		player.teleportTo(server.overworld(), state.centerX() + Homecoming.RETURN_RADIUS + 0.5, lectern.getY() + 40, state.centerZ() + 0.5, java.util.Set.of(), 0, 0, false);
		Homecoming.lookForArrival(server, state);
		helper.assertTrue(state.stage() == EywState.Stage.RETURNED, "standing by the first column, at any height, is home");
		helper.assertTrue(player.getAdvancements().getOrStartProgress(home).isDone(), "returning should earn the advancement");

		Homecoming.reset(server, state);
		helper.assertTrue(state.stage() == EywState.Stage.NONE, "reset should go back to before the call");
		helper.assertTrue(!player.getAdvancements().getOrStartProgress(home).isDone(), "reset should take the advancement back");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void theLecternCannotBeLost(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		net.minecraft.server.level.ServerLevel overworld = server.overworld();
		EywState state = detached(server);
		int cx = state.centerX();
		int cz = state.centerZ();
		overworld.getChunk(cx >> 4, cz >> 4);
		int top = overworld.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, cx, cz);
		net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(cx, top, cz);

		Homecoming.call(server, state);
		helper.assertTrue(state.lecternY() == top, "the lectern should stand on top of the first column, expected y " + top + " but was " + state.lecternY());
		helper.assertTrue(hasTheBook(overworld, pos), "a lectern holding the book should stand on the first column");
		helper.assertTrue(dev.eyw.HomeLectern.is(overworld, pos) && !dev.eyw.HomeLectern.is(overworld, pos.above()), "only that block is the lectern");

		java.util.List<String> commands = commands(dev.eyw.HomeLectern.book(state));
		helper.assertTrue(commands.contains("/eyw home sign keep") && commands.contains("/eyw home sign open"), "the book should offer both choices, found " + commands);
		String text = text(dev.eyw.HomeLectern.book(state));
		helper.assertTrue(text.contains("You started on one block.") && text.contains("Keep this world your own") && text.contains("Let the edge go"),
			"the book should hold the poem and the two lines");

		// Gone for any reason (an explosion, fire, a command): it comes back.
		overworld.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
		dev.eyw.HomeLectern.ensure(overworld, state);
		helper.assertTrue(hasTheBook(overworld, pos), "a missing lectern should be put back");
		((net.minecraft.world.level.block.entity.LecternBlockEntity)overworld.getBlockEntity(pos)).clearContent();
		dev.eyw.HomeLectern.ensure(overworld, state);
		helper.assertTrue(hasTheBook(overworld, pos), "a missing book should be put back");

		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
		player.gameMode.destroyBlock(pos);
		helper.assertTrue(hasTheBook(overworld, pos), "a player should not be able to break the lectern");
		net.minecraft.world.level.block.entity.LecternBlockEntity lectern = (net.minecraft.world.level.block.entity.LecternBlockEntity)overworld.getBlockEntity(pos);
		lectern.createMenu(1, player.getInventory(), player).clickMenuButton(player, 3);
		helper.assertTrue(hasTheBook(overworld, pos), "a player should not be able to take the book");
		helper.assertTrue(!player.getInventory().contains(dev.eyw.HomeLectern.book(state)), "and should not end up holding a copy");

		// The book changes with the ending: once the world is open there is nothing left to choose.
		state.addSignature(new EywState.Signature("Ada", "2026-12-12", true));
		state.setStage(EywState.Stage.OPENED);
		helper.assertTrue(commands(dev.eyw.HomeLectern.book(state)).isEmpty(), "an opened world's book offers no choice");
		helper.assertTrue(text(dev.eyw.HomeLectern.book(state)).contains("Ada"), "the book should carry the signatures");
		dev.eyw.HomeLectern.ensure(overworld, state);
		helper.assertTrue(commands(((net.minecraft.world.level.block.entity.LecternBlockEntity)overworld.getBlockEntity(pos)).getBook()).isEmpty(), "the lectern's book should follow the stage");
		state.setStage(EywState.Stage.RETURNED);

		Homecoming.reset(server, state);
		helper.assertTrue(overworld.getBlockState(pos).isAir(), "reset should take the lectern away");

		// A first column built up to the height limit still gets its lectern: the top block gives way.
		java.util.List<net.minecraft.core.BlockPos> filled = new java.util.ArrayList<>();
		for (int y = top; y <= overworld.getMaxY(); y++) {
			net.minecraft.core.BlockPos each = new net.minecraft.core.BlockPos(cx, y, cz);
			overworld.setBlock(each, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
			filled.add(each);
		}
		Homecoming.call(server, state);
		helper.assertTrue(state.lecternY() == overworld.getMaxY() && hasTheBook(overworld, new net.minecraft.core.BlockPos(cx, overworld.getMaxY(), cz)),
			"a column built to the height limit should get the lectern as its top block, was y " + state.lecternY());
		Homecoming.reset(server, state);
		for (net.minecraft.core.BlockPos each : filled) {
			overworld.setBlock(each, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
		}
		for (net.minecraft.world.entity.item.ItemEntity item : overworld.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(8, 400, 8))) {
			item.discard();
		}
		player.discard();
		helper.succeed();
	}

	private static boolean hasTheBook(final net.minecraft.server.level.ServerLevel level, final net.minecraft.core.BlockPos pos) {
		return level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.LECTERN)
			&& level.getBlockState(pos).getValue(net.minecraft.world.level.block.LecternBlock.HAS_BOOK)
			&& level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.LecternBlockEntity lectern
			&& lectern.getBook().is(net.minecraft.world.item.Items.WRITTEN_BOOK)
			&& text(lectern.getBook()).contains("block");
	}

	private static java.util.List<net.minecraft.network.chat.Component> pages(final net.minecraft.world.item.ItemStack book) {
		net.minecraft.world.item.component.WrittenBookContent content = book.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
		return content == null ? java.util.List.of() : content.pages().stream().map(net.minecraft.server.network.Filterable::raw).toList();
	}

	private static String text(final net.minecraft.world.item.ItemStack book) {
		StringBuilder all = new StringBuilder();
		pages(book).forEach(page -> all.append(page.getString()).append('\n'));
		return all.toString();
	}

	/** Every command a click somewhere in the book would run. */
	private static java.util.List<String> commands(final net.minecraft.world.item.ItemStack book) {
		java.util.List<String> found = new java.util.ArrayList<>();
		for (net.minecraft.network.chat.Component page : pages(book)) {
			page.visit((style, part) -> {
				if (style.getClickEvent() instanceof net.minecraft.network.chat.ClickEvent.RunCommand run) {
					found.add(run.command());
				}
				return java.util.Optional.empty();
			}, net.minecraft.network.chat.Style.EMPTY);
		}
		return found;
	}

	static void complete(final ServerPlayer player, final AdvancementHolder holder) {
		for (String criterion : holder.value().criteria().keySet()) {
			player.getAdvancements().award(holder, criterion);
		}
	}
}
