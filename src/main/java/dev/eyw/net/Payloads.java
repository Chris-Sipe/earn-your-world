package dev.eyw.net;

import dev.eyw.EarnYourWorld;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStackTemplate;

/** What the server tells a client that has the mod. Clients without it never receive these. */
public final class Payloads {
	public static final int FRAME_TASK = 0;
	public static final int FRAME_GOAL = 1;
	public static final int FRAME_CHALLENGE = 2;

	/** World size and score, sent on join and whenever either changes. */
	public record Status(
		boolean active, int side, int points, int earned, int total, int startSize, int perBlock, int stage, int homeX, int homeY, int homeZ
	) implements CustomPacketPayload {
		/** Values of {@code stage}: the ordinals of {@code EywState.Stage}. */
		public static final int STAGE_NONE = 0;
		public static final int STAGE_CALLED = 1;
		public static final int STAGE_RETURNED = 2;
		public static final int STAGE_KEPT = 3;
		public static final int STAGE_OPENED = 4;

		/** The number players talk in: the starting size plus every block earned. */
		public int size() {
			return this.startSize + this.points;
		}

		/** The size at which the world is {@code side} blocks across. */
		public int sizeForSide(final int side) {
			return this.startSize + Math.ceilDiv(Math.max(0, side - this.startSize), Math.max(1, this.perBlock));
		}

		/** "12 (23 × 23)". */
		public String sizeText() {
			return this.size() + " (" + this.side + " × " + this.side + ")";
		}

		public static final Type<Status> TYPE = Payloads.id("status");
		public static final StreamCodec<RegistryFriendlyByteBuf, Status> CODEC = StreamCodec.of((buf, v) -> {
			buf.writeBoolean(v.active);
			buf.writeVarInt(v.side);
			buf.writeVarInt(v.points);
			buf.writeVarInt(v.earned);
			buf.writeVarInt(v.total);
			buf.writeVarInt(v.startSize);
			buf.writeVarInt(v.perBlock);
			buf.writeVarInt(v.stage);
			buf.writeInt(v.homeX);
			buf.writeInt(v.homeY);
			buf.writeInt(v.homeZ);
		}, buf -> new Status(
			buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
			buf.readVarInt(), buf.readInt(), buf.readInt(), buf.readInt()
		));

		@Override
		public Type<Status> type() {
			return TYPE;
		}
	}

	/**
	 * One banner. {@code complete} false means a step of a multi-part advancement; true means it was finished, and
	 * {@code blocks} is what the world grew by (0 when another player had already earned it for this world).
	 */
	public record Banner(ItemStackTemplate icon, Component title, int frame, boolean complete, int done, int total, int blocks, int side)
		implements CustomPacketPayload {
		/** {@code blocks} of a finished advancement that is outside the count altogether, which is not the same as one already counted. */
		public static final int NO_BLOCKS = -1;
		public static final Type<Banner> TYPE = Payloads.id("banner");
		public static final StreamCodec<RegistryFriendlyByteBuf, Banner> CODEC = StreamCodec.of((buf, v) -> {
			ItemStackTemplate.STREAM_CODEC.encode(buf, v.icon);
			ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, v.title);
			buf.writeVarInt(v.frame);
			buf.writeBoolean(v.complete);
			buf.writeVarInt(v.done);
			buf.writeVarInt(v.total);
			buf.writeVarInt(v.blocks);
			buf.writeVarInt(v.side);
		}, buf -> new Banner(
			ItemStackTemplate.STREAM_CODEC.decode(buf), ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf),
			buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()
		));

		@Override
		public Type<Banner> type() {
			return TYPE;
		}
	}

	/**
	 * One advancement in the list screen.
	 *
	 * @param needSide  the world size at which it becomes possible; 0 when nothing is needed
	 * @param reachable false when this seed and centre can never grow that far
	 * @param checked   false for advancements the requirements table does not cover
	 * @param why       what decides {@code needSide}, in plain words; may be empty
	 */
	public record Row(
		Identifier id, ItemStackTemplate icon, Component title, Component description, int frame, boolean hidden, int blocks,
		boolean done, int stepsDone, int stepsTotal, List<String> missing, int needSide, boolean reachable, boolean checked, String why, int group
	) {
		/** {@code group} of an ordinary advancement, and of the two entries of the list's last section, "The Way Home". */
		public static final int GROUP_NORMAL = 0;
		public static final int GROUP_HOME = 1;

		static void write(final RegistryFriendlyByteBuf buf, final Row v) {
			buf.writeIdentifier(v.id);
			ItemStackTemplate.STREAM_CODEC.encode(buf, v.icon);
			ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, v.title);
			ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, v.description);
			buf.writeVarInt(v.frame);
			buf.writeBoolean(v.hidden);
			buf.writeVarInt(v.blocks);
			buf.writeBoolean(v.done);
			buf.writeVarInt(v.stepsDone);
			buf.writeVarInt(v.stepsTotal);
			buf.writeVarInt(v.missing.size());
			for (String s : v.missing) {
				buf.writeUtf(s);
			}
			buf.writeVarInt(v.needSide);
			buf.writeBoolean(v.reachable);
			buf.writeBoolean(v.checked);
			buf.writeUtf(v.why);
			buf.writeVarInt(v.group);
		}

		static Row read(final RegistryFriendlyByteBuf buf) {
			Identifier id = buf.readIdentifier();
			ItemStackTemplate icon = ItemStackTemplate.STREAM_CODEC.decode(buf);
			Component title = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
			Component description = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
			int frame = buf.readVarInt();
			boolean hidden = buf.readBoolean();
			int blocks = buf.readVarInt();
			boolean done = buf.readBoolean();
			int stepsDone = buf.readVarInt();
			int stepsTotal = buf.readVarInt();
			int n = buf.readVarInt();
			List<String> missing = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				missing.add(buf.readUtf());
			}
			return new Row(id, icon, title, description, frame, hidden, blocks, done, stepsDone, stepsTotal, missing, buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readUtf(), buf.readVarInt());
		}
	}

	/** Every advancement with its state for the receiving player. Sent on request. */
	public record Rows(List<Row> rows) implements CustomPacketPayload {
		public static final Type<Rows> TYPE = Payloads.id("rows");
		public static final StreamCodec<RegistryFriendlyByteBuf, Rows> CODEC = StreamCodec.of((buf, v) -> {
			buf.writeVarInt(v.rows.size());
			for (Row row : v.rows) {
				Row.write(buf, row);
			}
		}, buf -> {
			int n = buf.readVarInt();
			List<Row> rows = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				rows.add(Row.read(buf));
			}
			return new Rows(rows);
		});

		@Override
		public Type<Rows> type() {
			return TYPE;
		}
	}

	/** Client asks for {@link Rows}. */
	public record RequestRows() implements CustomPacketPayload {
		public static final Type<RequestRows> TYPE = Payloads.id("request_rows");
		public static final StreamCodec<RegistryFriendlyByteBuf, RequestRows> CODEC = StreamCodec.of((buf, v) -> {
		}, buf -> new RequestRows());

		@Override
		public Type<RequestRows> type() {
			return TYPE;
		}
	}

	/** Opens the poem on a client that has the mod. {@code signatures} are ready to show, oldest first. A preview signs nothing. */
	public record OpenPoem(boolean preview, int stage, List<String> signatures) implements CustomPacketPayload {
		public static final Type<OpenPoem> TYPE = Payloads.id("open_poem");
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenPoem> CODEC = StreamCodec.of((buf, v) -> {
			buf.writeBoolean(v.preview);
			buf.writeVarInt(v.stage);
			buf.writeVarInt(v.signatures.size());
			for (String signature : v.signatures) {
				buf.writeUtf(signature);
			}
		}, buf -> {
			boolean preview = buf.readBoolean();
			int stage = buf.readVarInt();
			int n = buf.readVarInt();
			List<String> signatures = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				signatures.add(buf.readUtf());
			}
			return new OpenPoem(preview, stage, signatures);
		});

		@Override
		public Type<OpenPoem> type() {
			return TYPE;
		}
	}

	/** The choice and the name typed under it. The server checks both as if a stranger had sent them. */
	public record SignPoem(boolean open, String name) implements CustomPacketPayload {
		private static final int MAX_NAME = 256;
		public static final Type<SignPoem> TYPE = Payloads.id("sign_poem");
		public static final StreamCodec<RegistryFriendlyByteBuf, SignPoem> CODEC = StreamCodec.of((buf, v) -> {
			buf.writeBoolean(v.open);
			buf.writeUtf(v.name.length() > MAX_NAME ? v.name.substring(0, MAX_NAME) : v.name, MAX_NAME);
		}, buf -> new SignPoem(buf.readBoolean(), buf.readUtf(MAX_NAME)));

		@Override
		public Type<SignPoem> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Status.TYPE, Status.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Banner.TYPE, Banner.CODEC);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Rows.TYPE, Rows.CODEC, 4 * 1024 * 1024);
		PayloadTypeRegistry.serverboundPlay().register(RequestRows.TYPE, RequestRows.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpenPoem.TYPE, OpenPoem.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SignPoem.TYPE, SignPoem.CODEC);
	}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> id(final String path) {
		return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(EarnYourWorld.MOD_ID, path));
	}

	private Payloads() {
	}
}
