package dev.eyw.client;

import dev.eyw.net.Payloads;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/** Every advancement: what it is worth, how far along it is, what is missing, and whether this world can reach it. */
public class EywScreen extends Screen {
	private enum Filter {
		ALL("All"), REMAINING("Remaining"), DONE("Done");

		final String label;

		Filter(final String label) {
			this.label = label;
		}
	}

	private static final int ROW_HEIGHT = 30;
	/** Which build this is, so a tester can tell a fresh jar from a stale one. */
	private static final String BUILD = FabricLoader.getInstance().getModContainer("eyw").map(mod -> "build " + mod.getMetadata().getVersion().getFriendlyString()).orElse("");
	private static final int LIST_TOP = 84;
	private static final int SCROLLBAR_WIDTH = 6;
	private static final Identifier SCROLLER = Identifier.withDefaultNamespace("widget/scroller");
	private static final Identifier SCROLLER_BACKGROUND = Identifier.withDefaultNamespace("widget/scroller_background");
	/** Height of the "The Way Home" heading above the list's last two rows. */
	private static final int HOME_HEADER = 26;
	private static final int STAR_WIDTH = 16;
	private static final String[] SORTS = {"STATUS", "NAME", "POINTS"};
	private static final String[] SORT_LABELS = {"Sort: Progress", "Sort: A to Z", "Sort: Points"};
	private static final int RED = 0xFFFF6B6B;
	private static final int YELLOW = 0xFFFFD83D;

	private final @Nullable Screen parent;
	private Filter filter = Filter.REMAINING;
	private String search = "";
	private double scroll;
	private boolean draggingBar;
	private final Set<Identifier> expanded = new HashSet<>();
	private List<Payloads.Row> visible = List.of();
	/** Index in {@link #visible} of the first row of The Way Home, which always closes the list; its size when there is none. */
	private int homeFrom;
	private int laidOutVersion = -1;
	private int requestTicks;
	private final int openedVersion = ClientState.rowsVersion;
	private final List<Button> filterButtons = new ArrayList<>();

	public EywScreen(final @Nullable Screen parent) {
		super(Component.translatable("eyw.screen.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		ClientPlayNetworking.send(new Payloads.RequestRows());
		int left = this.left();
		int width = this.contentWidth();
		EditBox box = new EditBox(this.font, left, 38, Math.min(130, width / 3), 18, Component.literal("Search"));
		box.setHint(Component.literal("Search…"));
		box.setValue(this.search);
		box.setResponder(value -> {
			this.search = value.toLowerCase(Locale.ROOT);
			this.scroll = 0;
			this.laidOutVersion = -1;
		});
		this.addRenderableWidget(box);

		this.filterButtons.clear();
		int buttonsLeft = left + box.getWidth() + 6;
		int buttonWidth = (width - box.getWidth() - 6 - 2 * 2) / 3;
		for (Filter f : Filter.values()) {
			Button button = Button.builder(Component.literal(f.label), b -> {
				this.filter = f;
				this.scroll = 0;
				this.laidOutVersion = -1;
				this.updateFilterButtons();
			}).bounds(buttonsLeft + f.ordinal() * (buttonWidth + 2), 37, buttonWidth, 20).build();
			this.filterButtons.add(button);
			this.addRenderableWidget(button);
		}
		this.updateFilterButtons();

		ClientPrefs prefs = ClientPrefs.get();
		this.addRenderableWidget(Button.builder(Component.literal(SORT_LABELS[this.sortIndex()]), b -> {
			prefs.sort = SORTS[(this.sortIndex() + 1) % SORTS.length];
			prefs.save();
			b.setMessage(Component.literal(SORT_LABELS[this.sortIndex()]));
			this.scroll = 0;
			this.laidOutVersion = -1;
		}).bounds(left, 60, 110, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal(prefs.hints ? "Hints: On" : "Hints: Off"), b -> {
			prefs.hints = !prefs.hints;
			prefs.save();
			b.setMessage(Component.literal(prefs.hints ? "Hints: On" : "Hints: Off"));
			this.laidOutVersion = -1;
		}).bounds(left + 114, 60, 80, 20).tooltip(Tooltip.create(Component.literal("Shows whether this world is big enough yet for each advancement, and what it is waiting for. This gives away what is near you."))).build());
		this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose()).bounds(this.width / 2 - 75, this.height - 26, 150, 20).build());
	}

	private int sortIndex() {
		for (int i = 0; i < SORTS.length; i++) {
			if (SORTS[i].equals(ClientPrefs.get().sort)) {
				return i;
			}
		}
		return 0;
	}

	private void updateFilterButtons() {
		for (int i = 0; i < this.filterButtons.size(); i++) {
			this.filterButtons.get(i).active = Filter.values()[i] != this.filter;
		}
	}

	@Override
	public void tick() {
		// Progress can change while the list is open, for example when an advancement is earned by someone else.
		if (++this.requestTicks >= 40) {
			this.requestTicks = 0;
			ClientPlayNetworking.send(new Payloads.RequestRows());
		}
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		// A paused singleplayer server would never answer the request for the list, so pause once the answer is in.
		return ClientState.rowsVersion != this.openedVersion;
	}

	private int contentWidth() {
		return Math.min(this.width - 24, 440);
	}

	private int left() {
		return (this.width - this.contentWidth()) / 2;
	}

	private int listBottom() {
		return this.height - 32;
	}

	private int side() {
		return ClientState.status == null ? 0 : ClientState.status.side();
	}

	/** 0 in progress, 1 possible now, 2 needs a bigger world, 3 out of reach, 4 done. */
	private int group(final Payloads.Row row) {
		if (row.done()) {
			return 4;
		}
		if (ClientPrefs.get().hints) {
			if (!row.reachable()) {
				return 3;
			}
			if (row.needSide() > this.side()) {
				return 2;
			}
		}
		return row.stepsDone() > 0 ? 0 : 1;
	}

	private void layOut() {
		if (this.laidOutVersion == ClientState.rowsVersion) {
			return;
		}
		this.laidOutVersion = ClientState.rowsVersion;
		List<Payloads.Row> out = new ArrayList<>();
		List<Payloads.Row> home = new ArrayList<>();
		for (Payloads.Row row : ClientState.rows) {
			// The Way Home is not part of the run: it sits under every filter, search and sort, at the end.
			if (row.group() == Payloads.Row.GROUP_HOME) {
				home.add(row);
				continue;
			}
			int group = this.group(row);
			boolean keep = switch (this.filter) {
				case ALL -> true;
				case REMAINING -> group != 4;
				case DONE -> group == 4;
			};
			if (keep && (this.search.isEmpty() || row.title().getString().toLowerCase(Locale.ROOT).contains(this.search)
				|| row.description().getString().toLowerCase(Locale.ROOT).contains(this.search))) {
				out.add(row);
			}
		}
		Comparator<Payloads.Row> byName = Comparator.comparing(row -> row.title().getString());
		out.sort(switch (this.sortIndex()) {
			case 1 -> byName;
			// Biggest reward first, so the list reads as hidden, challenges, goals, then the rest.
			case 2 -> Comparator.comparingInt((Payloads.Row row) -> -row.blocks()).thenComparing(byName);
			default -> Comparator.comparingInt(this::group).thenComparingInt(row -> this.group(row) == 2 ? row.needSide() : 0).thenComparing(byName);
		});
		// The return first, then what it leads to.
		home.sort(Comparator.comparing((Payloads.Row row) -> row.id().getNamespace().equals("minecraft")));
		this.homeFrom = out.size();
		out.addAll(home);
		this.visible = out;
	}

	/** Extra height above a row: the heading before the first row of The Way Home. */
	private int headerAbove(final int index) {
		return index == this.homeFrom ? HOME_HEADER : 0;
	}

	private List<FormattedCharSequence> details(final Payloads.Row row) {
		int width = this.contentWidth() - 40;
		List<FormattedCharSequence> lines = new ArrayList<>(this.font.split(row.description(), width));
		if (!row.done() && !row.missing().isEmpty() && row.stepsTotal() > 1) {
			StringBuilder missing = new StringBuilder("Still needed: ");
			for (int i = 0; i < row.missing().size(); i++) {
				missing.append(i == 0 ? "" : ", ").append(pretty(row.missing().get(i)));
			}
			lines.addAll(this.font.split(Component.literal(missing.toString()).withColor(YELLOW), width));
		}
		boolean hints = ClientPrefs.get().hints || row.group() == Payloads.Row.GROUP_HOME;
		if (row.group() == Payloads.Row.GROUP_HOME) {
			return lines;
		}
		if (hints && !row.done() && !row.why().isEmpty()) {
			lines.addAll(this.font.split(Component.literal("Depends on: " + row.why()).withColor(EywHud.GRAY), width));
		}
		if (hints && !row.checked()) {
			lines.addAll(this.font.split(Component.literal("Not covered by the feasibility check.").withColor(EywHud.GRAY), width));
		}
		return lines;
	}

	private int heightOf(final Payloads.Row row) {
		boolean sealed = row.group() == Payloads.Row.GROUP_HOME && !row.id().getNamespace().equals("minecraft") && ClientState.stage() == Payloads.Status.STAGE_NONE;
		return this.expanded.contains(row.id()) && !sealed ? ROW_HEIGHT + this.details(row).size() * 10 + 6 : ROW_HEIGHT;
	}

	private int totalHeight() {
		int total = this.homeFrom < this.visible.size() ? HOME_HEADER : 0;
		for (Payloads.Row row : this.visible) {
			total += this.heightOf(row);
		}
		return total;
	}

	private void clampScroll() {
		this.scroll = Math.max(0, Math.min(this.scroll, this.totalHeight() - (this.listBottom() - LIST_TOP)));
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		this.layOut();
		this.clampScroll();
		graphics.centeredText(this.font, this.title, this.width / 2, 8, EywHud.WHITE);
		graphics.text(this.font, BUILD, this.width - this.font.width(BUILD) - 4, this.height - 12, 0xFF808080, false);
		Payloads.Status status = ClientState.status;
		if (status != null) {
			long possible = ClientState.rows.stream().filter(row -> row.group() == Payloads.Row.GROUP_NORMAL && this.group(row) <= 1).count();
			String summary = "Size " + status.sizeText() + "   ·   " + status.earned() + " of " + status.total() + " earned"
				+ (ClientState.rows.isEmpty() || !ClientPrefs.get().hints ? "" : "   ·   " + possible + " possible now");
			graphics.centeredText(this.font, summary, this.width / 2, 22, 0xFFE0E0E0);
		}
		String tip = "Click a row for details. Click ☆ to keep it on screen as a goal.";
		if (this.left() + 198 + this.font.width(tip) <= this.left() + this.contentWidth()) {
			graphics.text(this.font, tip, this.left() + 200, 66, EywHud.GRAY, false);
		}

		int left = this.left();
		int width = this.contentWidth();
		int bottom = this.listBottom();
		if (ClientState.rows.isEmpty()) {
			graphics.centeredText(this.font, "Loading…", this.width / 2, LIST_TOP + 20, EywHud.GRAY);
			return;
		}
		if (this.homeFrom == 0 && !this.search.isEmpty()) {
			graphics.centeredText(this.font, "Nothing matches.", this.width / 2, LIST_TOP - 9, EywHud.GRAY);
		}

		graphics.enableScissor(left, LIST_TOP, left + width, bottom);
		int y = LIST_TOP - (int)this.scroll;
		int index = 0;
		for (Payloads.Row row : this.visible) {
			if (this.headerAbove(index) > 0) {
				String heading = Component.translatable("eyw.home.section").getString();
				int headingWidth = this.font.width(heading);
				int middle = left + (width - 6) / 2;
				graphics.fill(left, y + 15, middle - headingWidth / 2 - 8, y + 16, EywHud.PILL_GOLD);
				graphics.fill(middle + headingWidth / 2 + 8, y + 15, left + width - 6, y + 16, EywHud.PILL_GOLD);
				graphics.centeredText(this.font, heading, middle, y + 11, EywHud.PILL_GOLD_LIGHT);
				y += HOME_HEADER;
			}
			int height = this.heightOf(row);
			if (y + height > LIST_TOP && y < bottom) {
				boolean hovered = mouseX >= left && mouseX < left + width && mouseY >= Math.max(y, LIST_TOP) && mouseY < Math.min(y + height, bottom);
				graphics.fill(left, y, left + width - 6, y + height - 1, hovered ? 0x50FFFFFF : index % 2 == 0 ? 0x60000000 : 0x40000000);
				if (row.group() == Payloads.Row.GROUP_HOME) {
					this.homeRow(graphics, row, left, y, width - 6);
				} else {
					this.row(graphics, row, left, y, width - 6);
				}
			}
			y += height;
			index++;
		}
		graphics.disableScissor();

		int total = this.totalHeight();
		int view = bottom - LIST_TOP;
		if (total > view) {
			// The game's own scroll bar, as on its world and option lists.
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLER_BACKGROUND, this.scrollBarX(), LIST_TOP, SCROLLBAR_WIDTH, view);
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLER, this.scrollBarX(), this.scrollBarY(), SCROLLBAR_WIDTH, this.scrollerHeight());
		}
	}

	private int maxScroll() {
		return Math.max(0, this.totalHeight() - (this.listBottom() - LIST_TOP));
	}

	/** Sized as the game sizes its own: in proportion to what is in view, never under 32 high. */
	private int scrollerHeight() {
		int view = this.listBottom() - LIST_TOP;
		return Math.max(Math.min(32, view), Math.min(view - 8, (int)((float)view * view / Math.max(1, this.totalHeight()))));
	}

	public int scrollBarX() {
		return this.left() + this.contentWidth() - SCROLLBAR_WIDTH;
	}

	public int scrollBarY() {
		int max = this.maxScroll();
		return max == 0 ? LIST_TOP : LIST_TOP + (int)(this.scroll * (this.listBottom() - LIST_TOP - this.scrollerHeight()) / max);
	}

	public double scrollAmount() {
		return this.scroll;
	}

	/** A row of The Way Home: no blocks to earn and no star to pin, and words of its own for where it stands. */
	private void homeRow(final GuiGraphicsExtractor graphics, final Payloads.Row row, final int left, final int y, final int width) {
		int stage = ClientState.stage();
		boolean theReturn = !row.id().getNamespace().equals("minecraft");
		// Until the call, the return is a name and nothing more.
		boolean sealed = theReturn && stage == Payloads.Status.STAGE_NONE;
		boolean waiting = !row.done() && (sealed || !row.reachable());
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, EywHud.frameSprite(row.frame(), row.done()), left + 2, y + 2, 26, 26);
		graphics.fakeItem(row.icon().create(), left + 7, y + 7);
		int textX = left + 34;
		graphics.text(this.font, EywHud.fit(this.font, row.title().getString(), left + width - 8 - textX), textX, y + 5,
			row.done() ? EywHud.GREEN : waiting ? EywHud.GRAY : EywHud.PILL_GOLD_LIGHT, true);
		String state = row.done() ? "Done"
			: sealed ? Component.translatable("eyw.home.locked").getString()
			: theReturn ? Component.translatable("eyw.home.go").getString()
			: row.reachable() ? "Possible now" : Component.translatable("eyw.home.waiting").getString();
		graphics.text(this.font, state, textX, y + 17, row.done() ? EywHud.GREEN : waiting ? EywHud.GRAY : EywHud.WHITE, false);
		if (this.expanded.contains(row.id()) && !sealed) {
			int lineY = y + ROW_HEIGHT + 1;
			for (FormattedCharSequence line : this.details(row)) {
				graphics.text(this.font, line, textX, lineY, 0xFFD8D8D8, false);
				lineY += 10;
			}
		}
	}

	private void row(final GuiGraphicsExtractor graphics, final Payloads.Row row, final int left, final int y, final int width) {
		int group = this.group(row);
		int frameColor = EywHud.frameColor(row.frame());
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, EywHud.frameSprite(row.frame(), row.done()), left + 2, y + 2, 26, 26);
		graphics.fakeItem(row.icon().create(), left + 7, y + 7);

		String worth = "+" + row.blocks();
		int worthWidth = this.font.width(worth);
		int right = left + width - 6 - STAR_WIDTH;
		boolean pinned = ClientPrefs.get().pinned.contains(row.id().toString());
		if (!row.done()) {
			graphics.text(this.font, pinned ? "★" : "☆", left + width - STAR_WIDTH + 1, y + 10, pinned ? YELLOW : EywHud.GRAY, true);
		}
		graphics.text(this.font, worth, right - worthWidth, y + 5, row.done() ? EywHud.GRAY : frameColor, true);
		int textX = left + 34;
		graphics.text(this.font, EywHud.fit(this.font, row.title().getString(), right - worthWidth - 8 - textX), textX, y + 5, group == 3 ? EywHud.GRAY : group == 4 ? EywHud.GREEN : EywHud.WHITE, true);

		String state;
		int stateColor;
		switch (group) {
			case 4 -> {
				state = "Done";
				stateColor = EywHud.GREEN;
			}
			case 3 -> {
				state = "Out of reach in this world";
				stateColor = RED;
			}
			case 2 -> {
				state = "This world must reach size " + (ClientState.status == null ? row.needSide() : ClientState.status.sizeForSide(row.needSide())) + " first";
				stateColor = YELLOW;
			}
			default -> {
				boolean hints = ClientPrefs.get().hints;
				state = !hints ? row.stepsDone() > 0 ? "In progress" : "Not earned yet" : row.checked() ? "Possible now" : "Not checked";
				stateColor = hints && row.checked() ? EywHud.GOAL_COLOR : EywHud.GRAY;
			}
		}
		graphics.text(this.font, state, textX, y + 17, stateColor, false);
		if (row.stepsTotal() > 1 && !row.done()) {
			String steps = row.stepsDone() + "/" + row.stepsTotal();
			int stepsWidth = this.font.width(steps);
			graphics.text(this.font, steps, right - stepsWidth, y + 17, EywHud.WHITE, false);
			int barLeft = textX + this.font.width(state) + 8;
			int barRight = right - stepsWidth - 6;
			if (barRight - barLeft > 20) {
				EywHud.bar(graphics, Math.max(barLeft, barRight - 120), y + 19, Math.min(120, barRight - barLeft), 4, row.stepsDone() / (float)row.stepsTotal(), 0xFFC9961A);
			}
		}

		if (this.expanded.contains(row.id())) {
			int lineY = y + ROW_HEIGHT + 1;
			for (FormattedCharSequence line : this.details(row)) {
				graphics.text(this.font, line, textX, lineY, 0xFFD8D8D8, false);
				lineY += 10;
			}
		}
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		int left = this.left();
		if (this.maxScroll() > 0 && event.x() >= this.scrollBarX() && event.x() <= this.scrollBarX() + SCROLLBAR_WIDTH && event.y() >= LIST_TOP && event.y() < this.listBottom()) {
			this.draggingBar = true;
			// A press on the track, off the handle, brings the handle's middle to the pointer.
			if (event.y() < this.scrollBarY() || event.y() >= this.scrollBarY() + this.scrollerHeight()) {
				int travel = this.listBottom() - LIST_TOP - this.scrollerHeight();
				this.scroll = travel <= 0 ? 0 : (event.y() - LIST_TOP - this.scrollerHeight() / 2.0) * this.maxScroll() / travel;
				this.clampScroll();
			}
			return true;
		}
		if (event.x() < left || event.x() >= left + this.contentWidth() - 6 || event.y() < LIST_TOP || event.y() >= this.listBottom()) {
			return false;
		}
		int y = LIST_TOP - (int)this.scroll;
		int index = 0;
		for (Payloads.Row row : this.visible) {
			y += this.headerAbove(index++);
			int height = this.heightOf(row);
			if (event.y() >= y && event.y() < y + height) {
				if (row.group() == Payloads.Row.GROUP_NORMAL && !row.done() && event.x() >= left + this.contentWidth() - 6 - STAR_WIDTH && event.y() < y + ROW_HEIGHT) {
					ClientPrefs.get().togglePin(row.id().toString());
					return true;
				}
				if (!this.expanded.remove(row.id())) {
					this.expanded.add(row.id());
				}
				return true;
			}
			y += height;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(final MouseButtonEvent event, final double dx, final double dy) {
		if (!this.draggingBar) {
			return super.mouseDragged(event, dx, dy);
		}
		// As the game does it: past either end goes to that end, otherwise the list moves by the pointer's share of the track.
		if (event.y() < LIST_TOP) {
			this.scroll = 0;
		} else if (event.y() > this.listBottom()) {
			this.scroll = this.maxScroll();
		} else {
			int travel = this.listBottom() - LIST_TOP - this.scrollerHeight();
			this.scroll += dy * Math.max(1.0, this.maxScroll() / (double)Math.max(1, travel));
			this.clampScroll();
		}
		return true;
	}

	@Override
	public boolean mouseReleased(final MouseButtonEvent event) {
		this.draggingBar = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(final double x, final double y, final double scrollX, final double scrollY) {
		this.scroll -= scrollY * 24;
		this.clampScroll();
		return true;
	}

	/** "minecraft:snowy_plains" becomes "Snowy Plains". */
	private static String pretty(final String criterion) {
		String name = criterion.substring(criterion.indexOf(':') + 1).replace('_', ' ').replace('/', ' ');
		StringBuilder out = new StringBuilder();
		boolean start = true;
		for (char c : name.toCharArray()) {
			out.append(start ? Character.toUpperCase(c) : c);
			start = c == ' ';
		}
		return out.toString();
	}
}
