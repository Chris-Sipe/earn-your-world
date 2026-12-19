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
	/** The poem screen's signature arrives as a packet any client could forge, so it gets no shortcut past the rules. */
	@GameTest
	public void signPayloadGoesThroughTheSameChecks(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		EywState state = detached(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		Homecoming.call(server, state);
		net.minecraft.core.BlockPos at = Homecoming.home(server, state);

		player.teleportTo(server.overworld(), at.getX() + 20.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, false);
		Homecoming.Refusal far = Homecoming.signFromScreen(server, state, player, new dev.eyw.net.Payloads.SignPoem(true, "Ada"));
		helper.assertTrue(far == Homecoming.Refusal.TOO_FAR, "a signature sent from twenty blocks away is refused, got " + far);
		helper.assertTrue(state.stage() == EywState.Stage.CALLED && state.signatures().isEmpty(), "a refused packet changes nothing");

		player.teleportTo(server.overworld(), at.getX() + 1.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, false);
		Homecoming.Refusal near = Homecoming.signFromScreen(server, state, player, new dev.eyw.net.Payloads.SignPoem(false, "\u00a7kAda\n" + "x".repeat(60)));
		helper.assertTrue(near == null, "keeping from the lectern is accepted, got " + near);
		helper.assertTrue(state.stage() == EywState.Stage.KEPT && state.signatures().size() == 1, "and recorded once");
		String name = state.signatures().getFirst().name();
		helper.assertTrue(name.startsWith("Adax") && name.length() == 32, "the name from the packet is cleaned and cut like any other, got '" + name + "'");

		dev.eyw.HomeLectern.remove(server.overworld(), state);
		leave(server, player);
		helper.succeed();
	}

	/** The lectern can be used from further away than "arriving" reaches, so signing has to count as having come home. */
	@GameTest
	public void signingBeforeArrivingStillCountsAsTheReturn(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		EywState state = detached(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AdvancementHolder home = server.getAdvancements().get(Homecoming.ADVANCEMENT);
		Homecoming.call(server, state);
		net.minecraft.core.BlockPos at = Homecoming.home(server, state);
		player.teleportTo(server.overworld(), at.getX() + 4.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, false);
		helper.assertTrue(!player.getAdvancements().getOrStartProgress(home).isDone(), "four blocks away is not yet home");
		helper.assertTrue(Homecoming.sign(server, state, player, false, "Ada") == null, "four blocks away is close enough to sign");
		helper.assertTrue(player.getAdvancements().getOrStartProgress(home).isDone(), "whoever signs has come home, and should hold the advancement");

		dev.eyw.HomeLectern.remove(server.overworld(), state);
		leave(server, player);
		helper.succeed();
	}

	/** One player, or one forged client, must not be able to fill the book and the save without end. */
	@GameTest
	public void signaturesCannotPileUp(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		EywState state = detached(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		Homecoming.call(server, state);
		net.minecraft.core.BlockPos at = Homecoming.home(server, state);
		player.teleportTo(server.overworld(), at.getX() + 1.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, false);

		helper.assertTrue(Homecoming.signFromScreen(server, state, player, new dev.eyw.net.Payloads.SignPoem(false, "Ada")) == null, "the first signature is taken");
		Homecoming.Refusal again = Homecoming.signFromScreen(server, state, player, new dev.eyw.net.Payloads.SignPoem(false, "Bea"));
		helper.assertTrue(again == Homecoming.Refusal.TOO_SOON && state.signatures().size() == 1, "a second signature in the same moment is refused, got " + again);

		helper.assertTrue(Homecoming.sign(server, state, player, false, "Ada") == null && state.signatures().size() == 1, "the same name keeping twice in a row is written once");
		for (int i = 0; i < 200; i++) {
			Homecoming.sign(server, state, player, false, "Name " + i);
		}
		helper.assertTrue(state.signatures().size() == Homecoming.MAX_SIGNATURES, "the book holds " + Homecoming.MAX_SIGNATURES + " signatures at most, but has " + state.signatures().size());
		helper.assertTrue(state.signatures().getFirst().name().equals("Ada"), "and the first to sign stays first");

		dev.eyw.HomeLectern.remove(server.overworld(), state);
		leave(server, player);
		helper.succeed();
	}

	/** A player without the mod who joins after the call has no beam and no mission, so the join has to tell them. */
	@GameTest
	public void latecomersAreToldOfTheCall(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		EywState state = detached(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		helper.assertTrue(!Homecoming.greet(server, state, player), "before the call there is nothing to tell");
		Homecoming.call(server, state);
		helper.assertTrue(Homecoming.greet(server, state, player), "a player without the mod who joins after the call is told of it");
		state.setStage(EywState.Stage.KEPT);
		helper.assertTrue(!Homecoming.greet(server, state, player), "and not once somebody has answered it");
		helper.assertTrue(player.getAdvancements().getOrStartProgress(server.getAdvancements().get(Homecoming.ADVANCEMENT)).isDone(), "but is given the world's return");

		dev.eyw.HomeLectern.remove(server.overworld(), state);
		leave(server, player);
		helper.succeed();
	}

	/** The name in the book is free text. The server log has to say whose hand wrote it. */
	@GameTest
	public void theLogNamesTheAccountThatSigned(final GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		String who = Homecoming.signer(player, "Notch");
		helper.assertTrue(who.contains("Notch") && who.contains(player.getName().getString()) && who.contains(player.getUUID().toString()), "got '" + who + "'");
		leave(helper.getLevel().getServer(), player);
		helper.succeed();
	}

	/** If a copy of the book ever gets out, putting it on another lectern must not make a second untouchable one. */
	@GameTest
	public void aCopyOfTheBookMakesNoSecondLectern(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		net.minecraft.server.level.ServerLevel overworld = server.overworld();
		EywState state = detached(server);
		Homecoming.call(server, state);
		net.minecraft.core.BlockPos pos = Homecoming.home(server, state);
		net.minecraft.core.BlockPos other = pos.offset(3, 0, 0);
		overworld.setBlock(other, net.minecraft.world.level.block.Blocks.LECTERN.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
		net.minecraft.world.level.block.entity.LecternBlockEntity copy = (net.minecraft.world.level.block.entity.LecternBlockEntity)overworld.getBlockEntity(other);
		copy.setBook(dev.eyw.HomeLectern.book(state));
		helper.assertTrue(dev.eyw.HomeLectern.is(overworld, state, pos), "the lectern on the first block is the one");
		helper.assertTrue(!dev.eyw.HomeLectern.is(overworld, state, other), "a lectern elsewhere holding a copy is an ordinary lectern");

		copy.clearContent();
		overworld.setBlock(other, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
		dev.eyw.HomeLectern.remove(overworld, state);
		helper.succeed();
	}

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
		leave(server, player);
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
		helper.assertTrue(dev.eyw.HomeLectern.is(overworld, state, pos) && !dev.eyw.HomeLectern.is(overworld, state, pos.above()), "only that block is the lectern");

		java.util.List<String> commands = commands(dev.eyw.HomeLectern.book(state));
		helper.assertTrue(commands.contains("/eyw sign keep") && commands.contains("/eyw sign open"), "the book should offer both choices, found " + commands);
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
		// Breaking is refused through the world's own state, which this test's detached one stands in for.
		Runtime.state(server).setLecternY(pos.getY());
		player.gameMode.destroyBlock(pos);
		Runtime.state(server).setLecternY(Integer.MIN_VALUE);
		helper.assertTrue(hasTheBook(overworld, pos), "a player should not be able to break the lectern");
		net.minecraft.world.level.block.entity.LecternBlockEntity lectern = (net.minecraft.world.level.block.entity.LecternBlockEntity)overworld.getBlockEntity(pos);
		lectern.createMenu(1, player.getInventory(), player).clickMenuButton(player, 3);
		helper.assertTrue(hasTheBook(overworld, pos), "a player should not be able to take the book");
		helper.assertTrue(!player.getInventory().contains(dev.eyw.HomeLectern.book(state)), "and should not end up holding a copy");

		// The book changes with the ending: once the world is open there is nothing left to choose.
		state.addSignature(new EywState.Signature("Ada", "2026-12-12", true));
		state.setStage(EywState.Stage.OPENED);
		helper.assertTrue(commands(dev.eyw.HomeLectern.book(state)).isEmpty(), "an opened world's book offers no choice");
		helper.assertTrue(!text(dev.eyw.HomeLectern.book(state)).contains("Ada"), "the book no longer shows who chose: the record is kept in the save and the log only");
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
		leave(server, player);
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
			page.visitUnbounded((style, part) -> {
				if (style.getClickEvent() instanceof net.minecraft.network.chat.ClickEvent.RunCommand run) {
					found.add(run.command());
				}
				return java.util.Optional.empty();
			}, net.minecraft.network.chat.Style.EMPTY);
		}
		return found;
	}

	@GameTest
	public void signingHasRules(final GameTestHelper helper) {
		helper.assertTrue(Homecoming.cleanName("", "Steve").equals("Steve"), "an empty name falls back to the player's");
		helper.assertTrue(Homecoming.cleanName("   ", "Steve").equals("Steve"), "a blank name falls back to the player's");
		helper.assertTrue(Homecoming.cleanName("a".repeat(40), "Steve").equals("a".repeat(32)), "a long name is cut to 32 letters");
		helper.assertTrue(Homecoming.cleanName("\u00a7kAda\n", "Steve").equals("Ada"), "formatting codes and line breaks are removed, got '" + Homecoming.cleanName("\u00a7kAda\n", "Steve") + "'");

		MinecraftServer server = helper.getLevel().getServer();
		EywState state = detached(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		net.minecraft.core.BlockPos at = Homecoming.home(server, state);
		player.teleportTo(server.overworld(), at.getX() + 1.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, false);
		helper.assertTrue(Homecoming.sign(server, state, player, false, "Ada") == Homecoming.Refusal.NOT_CALLED, "nothing can be signed before the call");
		helper.assertTrue(state.stage() == EywState.Stage.NONE && state.signatures().isEmpty(), "a refused signature changes nothing");

		Homecoming.call(server, state);
		player.teleportTo(server.overworld(), at.getX() + 9.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, false);
		helper.assertTrue(Homecoming.sign(server, state, player, true, "Ada") == Homecoming.Refusal.TOO_FAR, "nine blocks from the lectern is too far to sign");
		helper.assertTrue(state.stage() == EywState.Stage.CALLED && state.signatures().isEmpty(), "a refused signature changes nothing");

		player.teleportTo(server.overworld(), at.getX() + 1.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, false);
		helper.assertTrue(Homecoming.sign(server, state, player, false, "  ") == null, "keeping should be accepted at the lectern");
		helper.assertTrue(state.stage() == EywState.Stage.KEPT && state.signatures().size() == 1, "keeping is recorded");
		helper.assertTrue(state.signatures().getFirst().name().equals(player.getName().getString()) && !state.signatures().getFirst().open(), "a blank signature is the player's own name");
		helper.assertTrue(state.signatures().getFirst().date().matches("\\d{4}-\\d{2}-\\d{2}"), "the signature is dated");

		// Open cannot be undone, so keeping is refused afterwards. (The stage is set by hand: really opening reveals the test world.)
		state.setStage(EywState.Stage.OPENED);
		helper.assertTrue(Homecoming.sign(server, state, player, false, "Ada") == Homecoming.Refusal.ALREADY_OPEN, "an opened world cannot be kept");
		helper.assertTrue(Homecoming.sign(server, state, player, true, "Ada") == Homecoming.Refusal.ALREADY_OPEN, "or opened twice");
		helper.assertTrue(state.signatures().size() == 1, "a refused signature changes nothing");

		dev.eyw.HomeLectern.remove(server.overworld(), state);
		leave(server, player);
		helper.succeed();
	}

	/**
	 * Opening the world for real. Called at the end of the growth test, the only one that needs hidden terrain:
	 * what this reveals stays revealed. Leaves the shared world limited again, as the other tests expect.
	 */
	static void openingTheWorld(final GameTestHelper helper, final MinecraftServer server, final int points) {
		net.minecraft.server.level.ServerLevel overworld = server.overworld();
		EywState real = Runtime.state(server);
		EywState state = detached(server);
		state.setPoints(points);
		Runtime.publish(state);
		int cx = state.centerX();
		int cz = state.centerZ();
		int side = dev.eyw.EywConfig.get().sideFor(points);
		int out = side / 2 + 3;
		helper.assertTrue(column(overworld, cx + out, cz) == 0 && column(overworld, cx + 400, cz + 400) == 0, "terrain beyond the edge should start hidden");
		helper.assertTrue(Runtime.limiting(), "an ordinary run is limited");

		Homecoming.call(server, state);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		net.minecraft.core.BlockPos at = Homecoming.home(server, state);
		player.teleportTo(overworld, at.getX() + 1.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, false);
		helper.assertTrue(Homecoming.sign(server, state, player, false, "Ada") == null, "keep");
		for (int i = 0; i < 40; i++) {
			Homecoming.advanceRing(server, state);
		}
		dev.eyw.Revealer.flush(overworld);
		helper.assertTrue(Runtime.limiting() && column(overworld, cx + out, cz) == 0, "keeping the world changes nothing about it");

		helper.assertTrue(Homecoming.sign(server, state, player, true, "Ada") == null, "then open");
		helper.assertTrue(state.stage() == EywState.Stage.OPENED, "the choice is saved before anything is revealed");
		helper.assertTrue(state.signatures().size() == 2 && !state.signatures().get(0).open() && state.signatures().get(1).open(), "both signatures are kept, in order");
		helper.assertTrue(!Runtime.limiting(), "an opening world is no longer limited");
		Homecoming.advanceRing(server, state);
		int early = Runtime.snapshot().side();
		helper.assertTrue(early > side && early < Runtime.OPEN_SIDE, "the edge should move outward in steps, was " + early);
		for (int i = 0; i < 400 && Runtime.snapshot().side() < Runtime.OPEN_SIDE; i++) {
			Homecoming.advanceRing(server, state);
		}
		helper.assertTrue(Runtime.snapshot().side() == Runtime.OPEN_SIDE, "the ring should give way to a fully open world");
		dev.eyw.Revealer.flush(overworld);
		helper.assertTrue(column(overworld, cx + out, cz) > 0 && column(overworld, cx + 400, cz + 400) > 0, "hidden terrain should be back");
		helper.assertTrue(!overworld.getChunkAt(new net.minecraft.core.BlockPos(cx + 400, 0, cz + 400)).hasAttached(dev.eyw.ChunkStash.TYPE), "an opened chunk keeps no stash");
		helper.assertTrue(column(overworld, cx + 3000, cz) > 0, "a chunk generated after opening is ordinary terrain");
		helper.assertTrue(overworld.getWorldBorder().getSize() > 5.0E7 && overworld.getWorldBorder().getCenterX() == 0 && overworld.getWorldBorder().getWarningBlocks() == 5,
			"the world border should be back to the game's own");
		dev.eyw.Border.tick(server);
		helper.assertTrue(overworld.getWorldBorder().getSize() > 5.0E7, "and the mod should leave it alone from then on");

		// No more growth: advancements are just advancements again.
		AdvancementHolder task = server.getAdvancements().get(net.minecraft.resources.Identifier.withDefaultNamespace("story/mine_stone"));
		int before = real.points();
		boolean had = real.isAwarded(task.id());
		complete(player, task);
		helper.assertTrue(real.points() == before && real.isAwarded(task.id()) == had, "an opened world does not grow or count advancements");

		// A server that stopped halfway through opening: on the next start the saved stage alone opens everything.
		Runtime.publish(real);
		helper.assertTrue(Runtime.limiting(), "the shared test world is limited again");
		helper.assertTrue(column(overworld, cx + 6000, cz) == 0, "a chunk generated under the limit is hidden");
		EywState stopped = detached(server);
		stopped.setPoints(points);
		stopped.setStage(EywState.Stage.OPENED);
		Runtime.publish(stopped);
		helper.assertTrue(Runtime.snapshot().open() && Runtime.snapshot().side() == Runtime.OPEN_SIDE, "a saved opened world starts fully open");
		dev.eyw.Revealer.flush(overworld);
		helper.assertTrue(column(overworld, cx + 6000, cz) > 0, "and what was still hidden comes back");

		Runtime.publish(real);
		dev.eyw.HomeLectern.remove(overworld, state);
		leave(server, player);
	}

	private static int column(final net.minecraft.server.level.ServerLevel level, final int x, final int z) {
		net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkAt(new net.minecraft.core.BlockPos(x, 0, z));
		net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
		int count = 0;
		for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
			if (!chunk.getBlockState(pos.set(x, y, z)).isAir()) {
				count++;
			}
		}
		return count;
	}

	/** Mock players stay in the server's player list after discard(), where the next test would find them standing at the lectern. */
	private static void leave(final MinecraftServer server, final ServerPlayer player) {
		player.teleportTo(server.overworld(), player.getX() + 100000, player.getY(), player.getZ(), java.util.Set.of(), 0, 0, false);
		player.discard();
	}

	static void complete(final ServerPlayer player, final AdvancementHolder holder) {
		for (String criterion : holder.value().criteria().keySet()) {
			player.getAdvancements().award(holder, criterion);
		}
	}
}
