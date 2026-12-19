package dev.eyw.test;

import dev.eyw.EywState;
import dev.eyw.Plants;
import dev.eyw.Runtime;
import dev.eyw.Tips;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SculkShriekerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/** The small helps that keep an advancement from hanging on one unlucky roll. */
public class NudgeGameTest {
	@GameTest
	public void aRareItemArrivesByTheNthContainer(final GameTestHelper helper) {
		Tips.Tip silence = Tips.byId("silence");
		helper.assertTrue(silence != null && silence.every() == 4, "the Silence trim should be promised by the fourth ancient city chest");

		int[] counts = {0, 0};
		for (int chest = 1; chest <= 3; chest++) {
			List<ItemStack> drops = new ArrayList<>(List.of(new ItemStack(Items.COAL)));
			Tips.roll(silence, counts, drops);
			helper.assertTrue(drops.size() == 1, "chest " + chest + " should be left as it rolled");
		}
		List<ItemStack> fourth = new ArrayList<>(List.of(new ItemStack(Items.COAL)));
		Tips.roll(silence, counts, fourth);
		helper.assertTrue(fourth.size() == 2 && fourth.get(1).is(Items.SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE), "the fourth chest should also hold the trim");
		List<ItemStack> fifth = new ArrayList<>(List.of(new ItemStack(Items.COAL)));
		Tips.roll(silence, counts, fifth);
		Tips.roll(silence, counts, fifth);
		Tips.roll(silence, counts, fifth);
		Tips.roll(silence, counts, fifth);
		helper.assertTrue(fifth.size() == 1, "one trim is enough: later chests are left alone");

		// A lucky natural roll counts, so nothing is added afterwards.
		int[] lucky = {0, 0};
		Tips.roll(silence, lucky, new ArrayList<>(List.of(new ItemStack(Items.SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE))));
		for (int chest = 0; chest < 8; chest++) {
			List<ItemStack> drops = new ArrayList<>();
			Tips.roll(silence, lucky, drops);
			helper.assertTrue(drops.isEmpty(), "after a natural trim no chest should be tipped");
		}

		// Brushing gives exactly one item, so the egg takes the place of what was rolled; two eggs are promised.
		Tips.Tip egg = Tips.byId("sniffer_egg");
		int[] brushed = {0, 0};
		int eggs = 0;
		for (int sand = 1; sand <= 4; sand++) {
			List<ItemStack> drops = new ArrayList<>(List.of(new ItemStack(Items.COAL)));
			Tips.roll(egg, brushed, drops);
			helper.assertTrue(drops.size() == 1, "a brushed block holds one item");
			if (drops.getFirst().is(Items.SNIFFER_EGG)) {
				eggs++;
			}
		}
		helper.assertTrue(eggs == 2, "four warm ruin sands should give two eggs, got " + eggs);
		helper.succeed();
	}

	@GameTest
	public void openingRealChestsCountsTowardsTheTip(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerLevel level = server.overworld();
		EywState state = Runtime.state(server);
		helper.assertTrue(state != null, "the test world should be an Earn Your World world");
		state.setTip("silence", 0, 0);

		LootTable table = server.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace("chests/ancient_city")));
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		// Looked at with nobody opening it (a hopper, the seed check): nothing is counted or added.
		table.getRandomItems(new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST), 1L);
		helper.assertTrue(state.tipCounts("silence")[0] == 0, "a roll without a player should not count as an opened chest");

		boolean seen = false;
		for (int chest = 0; chest < 4; chest++) {
			LootParams params = new LootParams.Builder(level)
				.withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
				.withParameter(LootContextParams.THIS_ENTITY, player)
				.create(LootContextParamSets.CHEST);
			for (ItemStack stack : table.getRandomItems(params, 100L + chest)) {
				seen |= stack.is(Items.SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE);
			}
		}
		helper.assertTrue(seen, "four ancient city chests opened by a player should give the Silence trim");
		helper.assertTrue(state.tipCounts("silence")[0] == 4 && state.tipCounts("silence")[1] >= 1, "the world should remember what was opened and given");
		helper.succeed();
	}

	@GameTest
	public void aSculkPatchWithoutAShriekerGetsOne(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ProtoChunk chunk = new ProtoChunk(new ChunkPos(4000, 4000), UpgradeData.EMPTY, level, PalettedContainerFactory.create(level.registryAccess()), null);
		int baseX = chunk.getPos().getMinBlockX();
		int baseZ = chunk.getPos().getMinBlockZ();
		for (int x = 2; x < 8; x++) {
			for (int z = 2; z < 8; z++) {
				chunk.setBlockState(new BlockPos(baseX + x, -40, baseZ + z), Blocks.SCULK.defaultBlockState(), 0);
			}
		}

		Set<String> seen = new HashSet<>();
		Plants.plantSculk(chunk, seen);
		int shriekers = 0;
		int catalysts = 0;
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				for (int y = -42; y <= -38; y++) {
					BlockPos pos = new BlockPos(baseX + x, y, baseZ + z);
					BlockState block = chunk.getBlockState(pos);
					if (block.is(Blocks.SCULK_SHRIEKER)) {
						shriekers++;
						helper.assertTrue(block.getValue(SculkShriekerBlock.CAN_SUMMON), "a planted shrieker should behave like a natural one");
						helper.assertTrue(chunk.getBlockState(pos.below()).is(Blocks.SCULK), "a shrieker should stand on sculk");
						helper.assertTrue(chunk.getBlockEntityNbt(pos) != null, "a shrieker needs its block entity");
					}
					if (block.is(Blocks.SCULK_CATALYST)) {
						catalysts++;
						helper.assertTrue(chunk.getBlockEntityNbt(pos) != null, "a catalyst needs its block entity");
					}
				}
			}
		}
		helper.assertTrue(shriekers == 1 && catalysts == 1, "expected one shrieker and one catalyst, got " + shriekers + " and " + catalysts);
		helper.assertTrue(seen.contains(Plants.SHRIEKER) && seen.contains(Plants.CATALYST), "the world should know it has both now");

		// The world already has them: the next patch is left as it generated.
		ProtoChunk next = new ProtoChunk(new ChunkPos(4001, 4000), UpgradeData.EMPTY, level, PalettedContainerFactory.create(level.registryAccess()), null);
		for (int x = 2; x < 8; x++) {
			for (int z = 2; z < 8; z++) {
				next.setBlockState(new BlockPos(next.getPos().getMinBlockX() + x, -40, next.getPos().getMinBlockZ() + z), Blocks.SCULK.defaultBlockState(), 0);
			}
		}
		Plants.plantSculk(next, seen);
		helper.assertTrue(next.getBlockEntityNbts().isEmpty(), "a second patch should not be touched");

		// A few stray sculk blocks are not a patch.
		ProtoChunk sliver = new ProtoChunk(new ChunkPos(4002, 4000), UpgradeData.EMPTY, level, PalettedContainerFactory.create(level.registryAccess()), null);
		sliver.setBlockState(new BlockPos(sliver.getPos().getMinBlockX() + 3, -40, sliver.getPos().getMinBlockZ() + 3), Blocks.SCULK.defaultBlockState(), 0);
		Set<String> none = new HashSet<>();
		Plants.plantSculk(sliver, none);
		helper.assertTrue(none.isEmpty() && sliver.getBlockEntityNbts().isEmpty(), "three blocks of sculk should not get a shrieker");
		helper.succeed();
	}

	@GameTest
	public void anOutpostGolemCageBecomesAnAllayCage(final GameTestHelper helper) {
		List<CompoundTag> entities = new ArrayList<>(List.of(entity("minecraft:iron_golem", 10.5, 70.0, 20.5), entity("minecraft:pillager", 1.0, 70.0, 1.0)));
		Set<String> seen = new HashSet<>();
		Plants.swapAllays(entities, false, seen);
		helper.assertTrue(entities.size() == 2 && seen.isEmpty(), "a golem outside an outpost (a village) should stay");

		Plants.swapAllays(entities, true, seen);
		long allays = entities.stream().filter(tag -> tag.getStringOr("id", "").equals("minecraft:allay")).count();
		long golems = entities.stream().filter(tag -> tag.getStringOr("id", "").equals("minecraft:iron_golem")).count();
		helper.assertTrue(allays == 2 && golems == 0 && entities.size() == 3, "the caged golem should become two allays, got " + allays + " allays and " + golems + " golems");
		CompoundTag allay = entities.stream().filter(tag -> tag.getStringOr("id", "").equals("minecraft:allay")).findFirst().orElseThrow();
		helper.assertTrue(Math.abs(allay.getListOrEmpty("Pos").getDoubleOr(0, 0.0) - 10.5) < 1.0 && allay.getBooleanOr("PersistenceRequired", false),
			"the allays should be in the cage and should not despawn");
		helper.assertTrue(seen.contains(Plants.ALLAY), "the world should know it has allays now");

		List<CompoundTag> second = new ArrayList<>(List.of(entity("minecraft:iron_golem", 10.5, 70.0, 20.5)));
		Plants.swapAllays(second, true, seen);
		helper.assertTrue(second.getFirst().getStringOr("id", "").equals("minecraft:iron_golem"), "one cage of allays is enough");

		// A pair the world made by itself counts, and then no golem is swapped.
		Set<String> natural = new HashSet<>();
		List<CompoundTag> cage = new ArrayList<>(List.of(
			entity("minecraft:allay", 1.0, 70.0, 1.0), entity("minecraft:allay", 1.5, 70.0, 1.0), entity("minecraft:iron_golem", 5.0, 70.0, 5.0)));
		Plants.swapAllays(cage, true, natural);
		helper.assertTrue(natural.contains(Plants.ALLAY) && cage.size() == 3, "a natural pair of allays should be noticed and nothing changed");

		// A cage the world made with one allay gets a second, since two are needed.
		Set<String> lone = new HashSet<>();
		List<CompoundTag> single = new ArrayList<>(List.of(entity("minecraft:allay", 1.0, 70.0, 1.0)));
		Plants.swapAllays(single, true, lone);
		helper.assertTrue(single.stream().filter(tag -> tag.getStringOr("id", "").equals("minecraft:allay")).count() == 2, "a single natural allay should be given a partner");
		helper.succeed();
	}

	@GameTest
	public void towerAllaysGoOnARoofedFloor(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ProtoChunk chunk = new ProtoChunk(new ChunkPos(4010, 4010), UpgradeData.EMPTY, level, PalettedContainerFactory.create(level.registryAccess()), null);
		int baseX = chunk.getPos().getMinBlockX();
		int baseZ = chunk.getPos().getMinBlockZ();
		// A tower: floors at 70 and 80, a roof at 86, nothing else.
		for (int x = 2; x < 13; x++) {
			for (int z = 2; z < 13; z++) {
				for (int y : new int[] {70, 80, 86}) {
					chunk.setBlockState(new BlockPos(baseX + x, y, baseZ + z), Blocks.DARK_OAK_PLANKS.defaultBlockState(), 0);
				}
			}
		}
		BoundingBox box = new BoundingBox(baseX + 2, 70, baseZ + 2, baseX + 12, 88, baseZ + 12);
		BlockPos spot = Plants.roomIn(chunk, box);
		helper.assertTrue(spot != null && spot.getY() == 81, "the allays belong on the top floor under the roof, got " + spot);
		helper.assertTrue(Math.abs(spot.getX() - (baseX + 7)) <= 1 && Math.abs(spot.getZ() - (baseZ + 7)) <= 1, "and near the middle, got " + spot);

		ProtoChunk empty = new ProtoChunk(new ChunkPos(4011, 4010), UpgradeData.EMPTY, level, PalettedContainerFactory.create(level.registryAccess()), null);
		helper.assertTrue(Plants.roomIn(empty, new BoundingBox(empty.getPos().getMinBlockX(), 70, empty.getPos().getMinBlockZ(), empty.getPos().getMaxBlockX(), 88, empty.getPos().getMaxBlockZ())) == null,
			"open air is no place for them");
		helper.succeed();
	}

	private static CompoundTag entity(final String id, final double x, final double y, final double z) {
		CompoundTag tag = new CompoundTag();
		tag.putString("id", id);
		ListTag pos = new ListTag();
		pos.add(DoubleTag.valueOf(x));
		pos.add(DoubleTag.valueOf(y));
		pos.add(DoubleTag.valueOf(z));
		tag.put("Pos", pos);
		return tag;
	}
}
