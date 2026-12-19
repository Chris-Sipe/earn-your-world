package dev.eyw;

import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jspecify.annotations.Nullable;

/**
 * Keeps an advancement from hanging on one unlucky roll.
 *
 * <p>A few advancements need an item that the world only hands out by chance, from a handful of containers that a
 * limited world may hold very few of: the Silence trim is about one ancient city chest in a hundred. Each such item
 * is promised by the Nth container of its kind that players open in this world. A natural roll counts; once the world
 * has given as many as an advancement needs, nothing more is touched. Nothing is placed or moved: the item joins the
 * roll of a container that was there anyway.
 *
 * <p>Only in a world the mod is still limiting. Counts are kept per world in {@link EywState}.
 */
public final class Tips {
	/**
	 * @param tables  loot tables (paths in the minecraft namespace) whose rolls count as one container of this kind
	 * @param every   the item is given by this many containers per item still owed
	 * @param wanted  how many the advancements need in all
	 * @param replace the roll yields a single item (brushing), so the item takes its place instead of joining it
	 */
	public record Tip(String id, Set<String> tables, Item item, int every, int wanted, boolean replace) {
	}

	private static final List<Tip> ALL = List.of(
		new Tip("silence", Set.of("chests/ancient_city"), Items.SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE, 4, 1, false),
		new Tip("ward", Set.of("chests/ancient_city"), Items.WARD_ARMOR_TRIM_SMITHING_TEMPLATE, 2, 1, false),
		new Tip("snout", Set.of("chests/bastion_treasure", "chests/bastion_other", "chests/bastion_bridge", "chests/bastion_hoglin_stable"),
			Items.SNOUT_ARMOR_TRIM_SMITHING_TEMPLATE, 3, 1, false),
		new Tip("rib", Set.of("chests/nether_bridge"), Items.RIB_ARMOR_TRIM_SMITHING_TEMPLATE, 2, 1, false),
		new Tip("vex", Set.of("chests/woodland_mansion"), Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE, 2, 1, false),
		new Tip("wayfinder", Set.of("archaeology/trail_ruins_rare"), Items.WAYFINDER_ARMOR_TRIM_SMITHING_TEMPLATE, 2, 1, true),
		new Tip("sniffer_egg", Set.of("archaeology/ocean_ruin_warm"), Items.SNIFFER_EGG, 2, 2, true),
		// Dropped by an elder guardian a player killed, one time in five; a monument has three.
		new Tip("tide", Set.of("entities/elder_guardian"), Items.TIDE_ARMOR_TRIM_SMITHING_TEMPLATE, 2, 1, false),
		// For the mace. A player can open each ominous vault once, and a trial chamber has only a few.
		new Tip("heavy_core", Set.of("chests/trial_chambers/reward_ominous"), Items.HEAVY_CORE, 3, 1, false),
		new Tip("enchanted_golden_apple",
			Set.of("chests/simple_dungeon", "chests/abandoned_mineshaft", "chests/ruined_portal", "chests/desert_pyramid", "chests/woodland_mansion",
				"chests/bastion_treasure", "chests/ancient_city", "chests/trial_chambers/reward_ominous"),
			Items.ENCHANTED_GOLDEN_APPLE, 8, 1, false)
	);

	public static void register() {
		LootTableEvents.MODIFY_DROPS.register(Tips::onDrops);
	}

	public static @Nullable Tip byId(final String id) {
		return ALL.stream().filter(tip -> tip.id().equals(id)).findFirst().orElse(null);
	}

	/** The tip that promises this item out of this loot table, if there is one. */
	public static @Nullable Tip promising(final Identifier item, final String table) {
		return ALL.stream()
			.filter(tip -> tip.tables().contains(table) && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(tip.item()).equals(item))
			.findFirst()
			.orElse(null);
	}

	private static void onDrops(final Holder<LootTable> table, final LootContext context, final List<ItemStack> drops) {
		if (!Runtime.limiting()) {
			return;
		}
		Identifier id = table.unwrapKey().map(key -> key.identifier()).orElse(null);
		if (id == null || !id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
			return;
		}
		// Somebody has to be opening, brushing or killing: a vault choosing what to show, a hopper or the seed check must not count.
		boolean byPlayer = context.getOptional(LootContextParams.THIS_ENTITY) instanceof Player || context.getOptional(LootContextParams.LAST_DAMAGE_PLAYER) != null;
		MinecraftServer server = context.getLevel().getServer();
		if (!byPlayer || !server.isSameThread()) {
			return;
		}
		EywState state = Runtime.state(server);
		if (state == null) {
			return;
		}
		for (Tip tip : ALL) {
			if (tip.tables().contains(id.getPath())) {
				int[] counts = state.tipCounts(tip.id());
				if (roll(tip, counts, drops)) {
					EarnYourWorld.LOGGER.info("Tipped a roll of {}: added {}", id, tip.id());
				}
				state.setTip(tip.id(), counts[0], counts[1]);
			}
		}
	}

	/**
	 * One container of this kind has been rolled. Updates {@code counts} (opened, given) and the drops.
	 *
	 * @return whether the item was added
	 */
	public static boolean roll(final Tip tip, final int[] counts, final List<ItemStack> drops) {
		counts[0]++;
		if (drops.stream().anyMatch(stack -> stack.is(tip.item()))) {
			counts[1]++;
			return false;
		}
		if (counts[1] >= tip.wanted() || counts[0] < tip.every() * (counts[1] + 1)) {
			return false;
		}
		if (tip.replace()) {
			drops.clear();
		}
		drops.add(new ItemStack(tip.item()));
		counts[1]++;
		return true;
	}

	private Tips() {
	}
}
