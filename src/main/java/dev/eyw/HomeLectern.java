package dev.eyw;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The lectern on the first column and the book it holds. The book is a real written book, so a player without the
 * mod can read the poem and choose by clicking its last page. Nothing here trusts the block to stay put: whatever
 * removes it or its book, {@link #ensure} puts it back. Server thread only.
 */
public final class HomeLectern {
	/** Marks the book, and records which stage and how many signatures it was written for. */
	private static final String MARK = "eyw_home";
	/** Rows a book page shows, less one so a wrapped line never falls off the page. */
	private static final int PAGE_ROWS = 13;
	/** Letters that fit on one row of a book page, on the safe side. */
	private static final int ROW_LETTERS = 19;

	public static void register() {
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> !(level instanceof ServerLevel server && is(server, pos)));
		// With the mod, using the lectern plays the poem in place of the book. Sneaking still places a block against it.
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			EywState state = level instanceof ServerLevel server ? Runtime.state(server.getServer()) : null;
			if (state == null || !(player instanceof ServerPlayer reader) || player.isSecondaryUseActive()
				|| !is((ServerLevel)level, hit.getBlockPos()) || !Homecoming.hasPoemScreen(reader)) {
				return InteractionResult.PASS;
			}
			if (hand == InteractionHand.MAIN_HAND) {
				Homecoming.showPoem(reader, false, state.stage(), signatureLines(state));
			}
			return InteractionResult.SUCCESS;
		});
	}

	/** Puts the lectern on the first column, choosing and remembering its height the first time. */
	public static BlockPos place(final ServerLevel overworld, final EywState state) {
		BlockPos pos = Homecoming.home(overworld.getServer(), state);
		if (state.lecternY() == Integer.MIN_VALUE) {
			state.setLecternY(pos.getY());
		}
		ensure(overworld, state);
		return pos;
	}

	/** Makes sure the lectern stands there and holds the book for the current stage. */
	public static void ensure(final ServerLevel overworld, final EywState state) {
		if (state.stage() == EywState.Stage.NONE || state.lecternY() == Integer.MIN_VALUE) {
			return;
		}
		BlockPos pos = new BlockPos(state.centerX(), state.lecternY(), state.centerZ());
		if (!overworld.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
			return;
		}
		BlockState there = overworld.getBlockState(pos);
		if (!there.is(Blocks.LECTERN)) {
			overworld.setBlock(pos, Blocks.LECTERN.defaultBlockState(), Block.UPDATE_ALL);
		}
		if (!(overworld.getBlockEntity(pos) instanceof LecternBlockEntity lectern)) {
			return;
		}
		String wanted = mark(state);
		if (!wanted.equals(markOf(lectern.getBook()))) {
			lectern.setBook(book(state));
			lectern.setChanged();
		}
		BlockState now = overworld.getBlockState(pos);
		if (now.is(Blocks.LECTERN) && !now.getValue(LecternBlock.HAS_BOOK)) {
			overworld.setBlock(pos, now.setValue(LecternBlock.HAS_BOOK, true), Block.UPDATE_ALL);
		}
	}

	public static void remove(final ServerLevel overworld, final EywState state) {
		if (state.lecternY() == Integer.MIN_VALUE) {
			return;
		}
		BlockPos pos = new BlockPos(state.centerX(), state.lecternY(), state.centerZ());
		if (overworld.getBlockEntity(pos) instanceof LecternBlockEntity lectern) {
			// Emptied first, so removing the block does not drop a copy of the book.
			lectern.clearContent();
		}
		if (overworld.getBlockState(pos).is(Blocks.LECTERN)) {
			overworld.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	/** Whether this block is the lectern of the ending, told by the book it holds. */
	public static boolean is(final ServerLevel level, final BlockPos pos) {
		EywState state = Runtime.state(level.getServer());
		return state != null && is(level, state, pos);
	}

	/** The place decides as well as the book: a copy of the book on some other lectern is only a book on a lectern. */
	public static boolean is(final ServerLevel level, final EywState state, final BlockPos pos) {
		return level.dimension() == Level.OVERWORLD && pos.getX() == state.centerX() && pos.getY() == state.lecternY() && pos.getZ() == state.centerZ()
			&& level.getBlockEntity(pos) instanceof LecternBlockEntity lectern && isTheBook(lectern.getBook());
	}

	public static boolean isTheBook(final ItemStack stack) {
		return markOf(stack) != null;
	}

	/** Everyone who has signed, oldest first, as the book and the poem screen show them. */
	public static List<String> signatureLines(final EywState state) {
		List<String> lines = new ArrayList<>();
		for (EywState.Signature signature : state.signatures()) {
			lines.add("— " + signature.name() + ", " + signature.date() + ", " + (signature.open() ? "opened" : "kept"));
		}
		return lines;
	}

	/** The book as it reads at this point of the ending. */
	public static ItemStack book(final EywState state) {
		EywState.Stage stage = state.stage();
		List<String> lines = new ArrayList<>(PoemText.lines(stage == EywState.Stage.OPENED ? "opened" : stage == EywState.Stage.KEPT ? "again" : "opening"));
		if (!state.signatures().isEmpty()) {
			lines.add("");
			lines.addAll(signatureLines(state));
		}
		List<Filterable<Component>> pages = new ArrayList<>();
		MutableComponent page = Component.empty();
		int rows = 0;
		for (String line : lines) {
			int needs = Math.max(1, (line.length() + ROW_LETTERS - 1) / ROW_LETTERS);
			if (rows + needs > PAGE_ROWS) {
				pages.add(Filterable.passThrough(page));
				page = Component.empty();
				rows = 0;
				if (line.isEmpty()) {
					continue;
				}
			}
			page.append(line + "\n");
			rows += needs;
		}
		if (rows > 0) {
			pages.add(Filterable.passThrough(page));
		}
		if (stage != EywState.Stage.OPENED) {
			pages.add(Filterable.passThrough(Component.empty()
				.append("\n\n")
				.append(choice(PoemText.keepLine(), "/eyw sign keep"))
				.append("\n\n\n")
				.append(choice(PoemText.openLine(), "/eyw sign open"))));
		}
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(PoemText.text("eyw.home.book")), "Earn Your World", 0, pages, true));
		CompoundTag tag = new CompoundTag();
		tag.putString(MARK, mark(state));
		book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return book;
	}

	private static Component choice(final String line, final String command) {
		return Component.literal(line).withStyle(style -> style.withColor(ChatFormatting.DARK_BLUE).withUnderlined(true).withClickEvent(new ClickEvent.RunCommand(command)));
	}

	private static String mark(final EywState state) {
		return state.stage().name() + ":" + state.signatures().size();
	}

	private static @org.jspecify.annotations.Nullable String markOf(final ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return null;
		}
		return data.copyTag().getString(MARK).orElse(null);
	}

	private HomeLectern() {
	}
}
