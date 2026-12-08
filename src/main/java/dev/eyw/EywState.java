package dev.eyw;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Per-world progress, saved with the overworld. A world without this data is left untouched by the mod. */
public final class EywState extends SavedData {
	public static final Codec<EywState> CODEC = RecordCodecBuilder.create(
		i -> i.group(
				Codec.BOOL.fieldOf("active").forGetter(s -> s.active),
				Codec.INT.fieldOf("center_x").forGetter(s -> s.centerX),
				Codec.INT.fieldOf("center_z").forGetter(s -> s.centerZ),
				Codec.INT.fieldOf("points").forGetter(s -> s.points),
				Identifier.CODEC.listOf().fieldOf("awarded").forGetter(s -> new ArrayList<>(s.awarded))
			)
			.apply(i, EywState::new)
	);
	// Vanilla requires a data fixer type; command storage is free-form NBT, so no fixer rewrites our fields.
	public static final SavedDataType<EywState> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(EarnYourWorld.MOD_ID, "state"), EywState::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE
	);

	private boolean active;
	private int centerX;
	private int centerZ;
	private int points;
	private final Set<Identifier> awarded = new HashSet<>();

	public EywState() {
	}

	private EywState(final boolean active, final int centerX, final int centerZ, final int points, final List<Identifier> awarded) {
		this.active = active;
		this.centerX = centerX;
		this.centerZ = centerZ;
		this.points = points;
		this.awarded.addAll(awarded);
	}

	public void activate(final int centerX, final int centerZ) {
		this.active = true;
		this.points = 0;
		this.awarded.clear();
		this.centerX = centerX;
		this.centerZ = centerZ;
		this.setDirty();
	}

	public boolean active() {
		return this.active;
	}

	public int centerX() {
		return this.centerX;
	}

	public int centerZ() {
		return this.centerZ;
	}

	public int points() {
		return this.points;
	}

	public int awardedCount() {
		return this.awarded.size();
	}

	public boolean isAwarded(final Identifier id) {
		return this.awarded.contains(id);
	}

	/** Returns false if this advancement was already counted for this world. */
	public boolean markAwarded(final Identifier id) {
		boolean added = this.awarded.add(id);
		if (added) {
			this.setDirty();
		}
		return added;
	}

	public void setPoints(final int points) {
		this.points = Math.max(0, points);
		this.setDirty();
	}
}
