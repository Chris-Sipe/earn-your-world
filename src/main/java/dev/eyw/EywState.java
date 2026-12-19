package dev.eyw;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
				Identifier.CODEC.listOf().fieldOf("awarded").forGetter(s -> new ArrayList<>(s.awarded)),
				// The ending. Optional, so worlds saved before it existed load as they are.
				Codec.STRING.optionalFieldOf("stage", "none").forGetter(s -> s.stage.name().toLowerCase(java.util.Locale.ROOT)),
				Codec.INT.optionalFieldOf("lectern_y", Integer.MIN_VALUE).forGetter(s -> s.lecternY),
				Signature.CODEC.listOf().optionalFieldOf("signatures", List.of()).forGetter(s -> List.copyOf(s.signatures)),
				// What Tips and Plants have counted. Optional, so older worlds load and simply start counting.
				Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()).optionalFieldOf("tips", Map.of()).forGetter(s -> Map.copyOf(s.tips))
			)
			.apply(i, EywState::new)
	);
	// Vanilla requires a data fixer type; command storage is free-form NBT, so no fixer rewrites our fields.
	public static final SavedDataType<EywState> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(EarnYourWorld.MOD_ID, "state"), EywState::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE
	);

	/** How far the ending has got. Only ever moves forward, except that KEPT may later become OPENED. */
	public enum Stage {
		NONE, CALLED, RETURNED, KEPT, OPENED;

		static Stage byName(final String name) {
			for (Stage stage : values()) {
				if (stage.name().equalsIgnoreCase(name)) {
					return stage;
				}
			}
			return NONE;
		}
	}

	/** A name written in the book. {@code date} is ISO yyyy-MM-dd; {@code open} is the choice that was signed. */
	public record Signature(String name, String date, boolean open) {
		static final Codec<Signature> CODEC = RecordCodecBuilder.create(
			i -> i.group(
					Codec.STRING.fieldOf("name").forGetter(Signature::name),
					Codec.STRING.fieldOf("date").forGetter(Signature::date),
					Codec.BOOL.fieldOf("open").forGetter(Signature::open)
				)
				.apply(i, Signature::new)
		);
	}

	private boolean active;
	private Stage stage = Stage.NONE;
	private int lecternY = Integer.MIN_VALUE;
	private final List<Signature> signatures = new ArrayList<>();
	private int centerX;
	private int centerZ;
	private int points;
	private final Set<Identifier> awarded = new HashSet<>();
	private final Map<String, List<Integer>> tips = new HashMap<>();

	public EywState() {
	}

	private EywState(
		final boolean active, final int centerX, final int centerZ, final int points, final List<Identifier> awarded,
		final String stage, final int lecternY, final List<Signature> signatures, final Map<String, List<Integer>> tips
	) {
		this.tips.putAll(tips);
		this.stage = Stage.byName(stage);
		this.lecternY = lecternY;
		this.signatures.addAll(signatures);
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
		this.tips.clear();
		this.clearEnding();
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

	public Stage stage() {
		return this.stage;
	}

	public void setStage(final Stage stage) {
		this.stage = stage;
		this.setDirty();
	}

	/** Height of the lectern on the first column, or {@code Integer.MIN_VALUE} when it was never placed. */
	public int lecternY() {
		return this.lecternY;
	}

	public void setLecternY(final int y) {
		this.lecternY = y;
		this.setDirty();
	}

	/** In signing order. */
	public List<Signature> signatures() {
		return java.util.Collections.unmodifiableList(this.signatures);
	}

	public void addSignature(final Signature signature) {
		this.signatures.add(signature);
		this.setDirty();
	}

	/** Back to a world whose ending has not begun. */
	public void clearEnding() {
		this.stage = Stage.NONE;
		this.lecternY = Integer.MIN_VALUE;
		this.signatures.clear();
		this.setDirty();
	}

	public void setPoints(final int points) {
		this.points = Math.max(0, points);
		this.setDirty();
	}

	/** How many containers of a {@link Tips.Tip} were opened and how many of its item were given; {0, 0} if never counted. */
	public int[] tipCounts(final String id) {
		List<Integer> counts = this.tips.get(id);
		return counts == null || counts.size() < 2 ? new int[] {0, 0} : new int[] {counts.get(0), counts.get(1)};
	}

	public void setTip(final String id, final int opened, final int given) {
		this.tips.put(id, List.of(opened, given));
		this.setDirty();
	}
}
