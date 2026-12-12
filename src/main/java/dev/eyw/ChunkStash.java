package dev.eyw;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;

/**
 * The terrain a chunk was generated with, kept aside while its columns are locked.
 * Instances are immutable; a chunk's stash is replaced as columns are revealed.
 *
 * @param syncedSide the unlocked side length this chunk's live blocks currently reflect
 * @param spawnPending true if the chunk was mostly void when generated and still owes its initial animals
 * @param post hidden positions the game would have post-processed when the chunk was finished: springs that start to
 *     flow, plants that check their footing. Done when the position is revealed instead
 * @param ticks hidden positions that had a block or fluid tick scheduled by world generation
 */
public record ChunkStash(
	int syncedSide, boolean spawnPending, List<Section> sections, List<CompoundTag> blockEntities, List<CompoundTag> entities, List<Long> post, List<Long> ticks
) {
	public record Section(int index, PalettedContainer<BlockState> states) {
	}

	private static final Codec<PalettedContainer<BlockState>> STATES_CODEC = PalettedContainer.codecRW(
		BlockState.CODEC, Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY), Blocks.AIR.defaultBlockState()
	);
	private static final Codec<Section> SECTION_CODEC = RecordCodecBuilder.create(
		i -> i.group(Codec.INT.fieldOf("index").forGetter(Section::index), STATES_CODEC.fieldOf("states").forGetter(Section::states)).apply(i, Section::new)
	);
	public static final Codec<ChunkStash> CODEC = RecordCodecBuilder.create(
		i -> i.group(
				Codec.INT.fieldOf("synced_side").forGetter(ChunkStash::syncedSide),
				Codec.BOOL.fieldOf("spawn_pending").forGetter(ChunkStash::spawnPending),
				SECTION_CODEC.listOf().fieldOf("sections").forGetter(ChunkStash::sections),
				CompoundTag.CODEC.listOf().fieldOf("block_entities").forGetter(ChunkStash::blockEntities),
				CompoundTag.CODEC.listOf().fieldOf("entities").forGetter(ChunkStash::entities),
				Codec.LONG.listOf().optionalFieldOf("post", List.of()).forGetter(ChunkStash::post),
				Codec.LONG.listOf().optionalFieldOf("ticks", List.of()).forGetter(ChunkStash::ticks)
			)
			.apply(i, ChunkStash::new)
	);

	public static final AttachmentType<ChunkStash> TYPE = AttachmentRegistry.createPersistent(
		Identifier.fromNamespaceAndPath(EarnYourWorld.MOD_ID, "stash"), CODEC
	);

	public static void init() {
		// Forces class loading so the attachment type is registered during mod init.
	}
}
