package dev.eyw;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;

/** Game rules, so the choice appears on the Create World screen and is stored with the world. */
public final class EywRules {
	/**
	 * On: the starting column has wood within a few blocks of the top. Off: wood is guaranteed somewhere in the column,
	 * at any depth. Only read once, when the world is created.
	 */
	public static final GameRule<Boolean> EASY_START = GameRuleBuilder.forBoolean(true)
		.category(GameRuleCategory.MISC)
		.buildAndRegister(Identifier.fromNamespaceAndPath(EarnYourWorld.MOD_ID, "easy_start"));

	/** On: a world border sits on the edge of the unlocked area. Read continuously, so it can be switched in play. */
	public static final GameRule<Boolean> WORLD_BORDER = GameRuleBuilder.forBoolean(true)
		.category(GameRuleCategory.MISC)
		.buildAndRegister(Identifier.fromNamespaceAndPath(EarnYourWorld.MOD_ID, "world_border"));

	public static void init() {
	}

	private EywRules() {
	}
}
