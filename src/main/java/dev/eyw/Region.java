package dev.eyw;

import net.minecraft.world.level.ChunkPos;

/** An axis-aligned square of unlocked block columns, inclusive on all sides. */
public record Region(int minX, int minZ, int maxX, int maxZ) {
	/**
	 * A square of the given side length around a centre column. Odd sides are centred exactly;
	 * even sides extend one extra block towards negative X/Z, so every size contains the previous one.
	 */
	public static Region of(final int centerX, final int centerZ, final int side) {
		int s = Math.max(side, 0);
		int minX = centerX - s / 2;
		int minZ = centerZ - s / 2;
		return new Region(minX, minZ, minX + s - 1, minZ + s - 1);
	}

	public boolean contains(final int x, final int z) {
		return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
	}

	public boolean containsChunk(final ChunkPos pos) {
		return pos.getMinBlockX() >= this.minX && pos.getMaxBlockX() <= this.maxX && pos.getMinBlockZ() >= this.minZ && pos.getMaxBlockZ() <= this.maxZ;
	}

	public boolean intersectsChunk(final ChunkPos pos) {
		return pos.getMaxBlockX() >= this.minX && pos.getMinBlockX() <= this.maxX && pos.getMaxBlockZ() >= this.minZ && pos.getMinBlockZ() <= this.maxZ;
	}

	public int side() {
		return this.maxX - this.minX + 1;
	}
}
