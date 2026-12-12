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

	static void complete(final ServerPlayer player, final AdvancementHolder holder) {
		for (String criterion : holder.value().criteria().keySet()) {
			player.getAdvancements().award(holder, criterion);
		}
	}
}
