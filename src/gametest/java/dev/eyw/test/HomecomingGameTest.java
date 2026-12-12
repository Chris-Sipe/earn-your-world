package dev.eyw.test;

import dev.eyw.EywState;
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
}
