package dev.eyw;

import net.minecraft.resources.Identifier;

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

	private Homecoming() {
	}
}
