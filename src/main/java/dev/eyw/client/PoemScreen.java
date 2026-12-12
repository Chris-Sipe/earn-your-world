package dev.eyw.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.eyw.net.Payloads;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * What the book on the first block says, shown the way the game shows its own ending: the world goes dark, the words
 * climb the screen, and they stop on two lines to choose between. Then a name, then a few last words. Nothing is sent
 * to the server until the name is entered, so leaving at any point before that leaves the world exactly as it was.
 */
public final class PoemScreen extends Screen {
	private enum Phase {
		/** The words are climbing. */
		SCROLL,
		/** They have stopped, and the two lines are on screen. */
		CHOICE,
		/** One was picked; the name is being typed. */
		SIGN,
		/** Signed. The last words climb and the screen closes by itself. */
		CLOSING,
		/** An opened world's book: read to the end, it waits for a key. */
		READ
	}

	private static final int LINE = 12;
	private static final float SPEED = 0.5F;
	/** The last words are an afterword, and somebody may be waiting to watch the edge go. */
	private static final float CLOSING_SPEED = 1.0F;
	private static final int HURRY = 4;
	private static final int FADE_TICKS = 20;
	private static final int REST_TICKS = 40;
	/** How far from the top and bottom edges a line is at full strength. */
	private static final int EDGE_FADE = 30;
	private static final float DIM = 0.93F;
	private static final int NAME_LENGTH = 32;
	private static final int KEEP = 0;
	private static final int OPEN = 1;
	private static final int WHITE = 0xFFFFFF;
	private static final int GREY = 0x8C8C8C;
	private static final int FAINT = 0x6A6A6A;

	private final boolean preview;
	private final int stage;
	private final List<String> signatures;
	private Phase phase = Phase.SCROLL;
	private List<FormattedCharSequence> lines = List.of();
	private int age;
	private int phaseAge;
	private int restTicks;
	private float travelled;
	private boolean hurry;
	/** The line the pointer or the arrow keys are on, or -1. Neither starts chosen: the two are offered evenly. */
	private int selected = -1;
	private boolean open;
	private @Nullable EditBox nameBox;
	private @Nullable String typedName;

	public PoemScreen(final Payloads.OpenPoem poem) {
		super(Component.translatable("eyw.home.book"));
		this.preview = poem.preview();
		this.stage = poem.stage();
		this.signatures = poem.signatures();
	}

	@Override
	protected void init() {
		this.lines = this.wrap(switch (this.phase) {
			case CLOSING -> part(this.open ? "opened" : "kept");
			default -> this.body();
		});
		this.nameBox = null;
		if (this.phase == Phase.SIGN) {
			EditBox box = new EditBox(this.font, this.width / 2 - 90, this.height / 2 - 2, 180, 20, Component.translatable("eyw.poem.sign"));
			box.setMaxLength(NAME_LENGTH);
			box.setCentered(true);
			box.setValue(this.typedName != null ? this.typedName : this.minecraft.player != null ? this.minecraft.player.getName().getString() : "");
			box.setResponder(value -> this.typedName = value);
			this.nameBox = this.addRenderableWidget(box);
			this.setInitialFocus(box);
		}
	}

	/** What the book says before the choice: the whole poem the first time, a line or two once somebody has signed. */
	private List<Component> body() {
		List<Component> out = new ArrayList<>();
		if (this.stage == Payloads.Status.STAGE_OPENED) {
			out.addAll(part("opened"));
			this.addSignatures(out, true);
		} else if (this.stage == Payloads.Status.STAGE_KEPT) {
			this.addSignatures(out, false);
			out.addAll(part("again"));
		} else {
			out.addAll(part("opening"));
		}
		return out;
	}

	private void addSignatures(final List<Component> out, final boolean after) {
		if (this.signatures.isEmpty()) {
			return;
		}
		if (after) {
			out.add(Component.empty());
		}
		for (String signature : this.signatures) {
			out.add(Component.literal(signature).withColor(0xFF000000 | GREY));
		}
		if (!after) {
			out.add(Component.empty());
		}
	}

	private static List<Component> part(final String name) {
		List<Component> out = new ArrayList<>();
		for (int n = 1; Language.getInstance().has("eyw.poem." + name + "." + n); n++) {
			out.add(Component.translatable("eyw.poem." + name + "." + n));
		}
		return out;
	}

	private List<FormattedCharSequence> wrap(final List<Component> text) {
		List<FormattedCharSequence> out = new ArrayList<>();
		for (Component line : text) {
			List<FormattedCharSequence> split = this.font.split(line, Math.max(120, this.width - 48));
			if (split.isEmpty()) {
				out.add(FormattedCharSequence.EMPTY);
			} else {
				out.addAll(split);
			}
		}
		return out;
	}

	/** Whether the words stop for the two lines, rather than being read to the end. */
	private boolean endsInTheChoice() {
		return this.phase != Phase.CLOSING && this.stage != Payloads.Status.STAGE_OPENED;
	}

	/** Where the last line comes to rest: a third of the way down above the choice, otherwise with the text centred. */
	private int restY() {
		if (this.endsInTheChoice()) {
			return this.height / 3;
		}
		return Math.max(LINE, Math.min(this.height - 3 * LINE, this.height / 2 + this.lines.size() * LINE / 2 - LINE));
	}

	/** How far the words climb before they stop. They start just under the bottom edge. */
	private float distance() {
		return this.height + (this.lines.size() - 1) * LINE - this.restY();
	}

	@Override
	public void tick() {
		this.age++;
		this.phaseAge++;
		if (this.phase != Phase.SCROLL && this.phase != Phase.CLOSING) {
			return;
		}
		float step = (this.phase == Phase.CLOSING ? CLOSING_SPEED : SPEED) * (this.hurry ? HURRY : 1);
		this.travelled = Math.min(this.distance(), this.travelled + step);
		if (this.travelled < this.distance()) {
			return;
		}
		if (this.phase == Phase.SCROLL) {
			this.enter(this.endsInTheChoice() ? Phase.CHOICE : Phase.READ);
		} else if (++this.restTicks >= REST_TICKS) {
			this.onClose();
		}
	}

	private void enter(final Phase next) {
		this.phase = next;
		this.phaseAge = 0;
		this.restTicks = 0;
		if (next == Phase.CLOSING) {
			this.travelled = 0;
		}
		if (next == Phase.SIGN || next == Phase.CLOSING) {
			this.rebuildWidgets();
		}
	}

	private void choose(final int line) {
		this.open = line == OPEN;
		this.enter(Phase.SIGN);
	}

	private void sign() {
		String name = this.nameBox == null ? "" : this.nameBox.getValue();
		// A preview is for looking at: it plays to the end and tells the server nothing.
		if (!this.preview) {
			ClientPlayNetworking.send(new Payloads.SignPoem(this.open, name));
		}
		this.enter(Phase.CLOSING);
	}

	private int choiceY(final int line) {
		return this.height / 3 + (4 + 2 * line) * LINE;
	}

	private Component choiceText(final int line) {
		return Component.translatable(line == OPEN ? "eyw.poem.choice.open" : "eyw.poem.choice.keep");
	}

	private int choiceAt(final double x, final double y) {
		for (int line = KEEP; line <= OPEN; line++) {
			int half = this.font.width(this.choiceText(line)) / 2 + 8;
			if (Math.abs(x - this.width / 2.0) <= half && y >= this.choiceY(line) - 4 && y < this.choiceY(line) + LINE + 2) {
				return line;
			}
		}
		return -1;
	}

	@Override
	public void mouseMoved(final double x, final double y) {
		if (this.phase == Phase.CHOICE) {
			this.selected = this.choiceAt(x, y);
		}
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (this.phase == Phase.CHOICE) {
			int line = this.choiceAt(event.x(), event.y());
			if (line >= 0) {
				this.choose(line);
			}
			return true;
		}
		if (this.phase == Phase.READ) {
			this.onClose();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (event.isEscape()) {
			return super.keyPressed(event);
		}
		switch (this.phase) {
			case SCROLL, CLOSING -> {
				if (event.key() == InputConstants.KEY_SPACE) {
					this.hurry = true;
				}
				return true;
			}
			case CHOICE -> {
				if (event.isUp()) {
					this.selected = this.selected < 0 ? OPEN : KEEP;
				} else if (event.isDown()) {
					this.selected = this.selected < 0 ? KEEP : OPEN;
				} else if (event.isConfirmation() && this.selected >= 0) {
					this.choose(this.selected);
				}
				return true;
			}
			case SIGN -> {
				if (event.isConfirmation()) {
					this.sign();
					return true;
				}
				return super.keyPressed(event);
			}
			default -> {
				this.onClose();
				return true;
			}
		}
	}

	@Override
	public boolean keyReleased(final KeyEvent event) {
		if (event.key() == InputConstants.KEY_SPACE) {
			this.hurry = false;
		}
		return super.keyReleased(event);
	}

	@Override
	public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		// No blur and no menu texture: the world simply goes dark, over a second.
		float dim = Math.min(1.0F, (this.age + a) / FADE_TICKS) * DIM;
		graphics.fill(0, 0, this.width, this.height, (int)(dim * 255) << 24);
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		int middle = this.width / 2;
		if (this.phase == Phase.SIGN) {
			graphics.centeredText(this.font, this.choiceText(this.open ? OPEN : KEEP), middle, this.height / 2 - 40, 0xFF000000 | WHITE);
			graphics.centeredText(this.font, Component.translatable("eyw.poem.sign"), middle, this.height / 2 - 16, 0xFF000000 | GREY);
			this.hint(graphics, "eyw.poem.hint.sign", 1.0F);
		} else {
			boolean moving = this.phase == Phase.SCROLL || this.phase == Phase.CLOSING;
			float step = (this.phase == Phase.CLOSING ? CLOSING_SPEED : SPEED) * (this.hurry ? HURRY : 1);
			float climbed = moving ? Math.min(this.distance(), this.travelled + step * a) : this.distance();
			int y = Math.round(this.height - climbed);
			for (FormattedCharSequence line : this.lines) {
				// Words come out of the dark at the bottom edge and go back into it at the top.
				float shown = Math.min(1.0F, Math.min(y - 2, this.height - LINE - 2 - y) / (float)EDGE_FADE);
				if (shown > 0.04F) {
					graphics.centeredText(this.font, line, middle, y, faded(WHITE, shown));
				}
				y += LINE;
			}
		}
		if (this.phase == Phase.CHOICE) {
			float shown = Math.min(1.0F, (this.phaseAge + a) / FADE_TICKS);
			for (int line = KEEP; line <= OPEN; line++) {
				graphics.centeredText(this.font, this.choiceText(line), middle, this.choiceY(line), faded(line == this.selected ? WHITE : GREY, shown));
			}
			this.hint(graphics, "eyw.poem.hint.choose", shown);
		}
		if (this.phase == Phase.READ) {
			this.hint(graphics, "eyw.poem.hint.close", Math.min(1.0F, (this.phaseAge + a) / FADE_TICKS));
		}
		if (this.preview) {
			graphics.text(this.font, Component.translatable("eyw.poem.preview"), 6, this.height - LINE, 0xFF000000 | FAINT, false);
		}
	}

	private void hint(final GuiGraphicsExtractor graphics, final String key, final float shown) {
		graphics.centeredText(this.font, Component.translatable(key), this.width / 2, this.height - 2 * LINE, faded(FAINT, shown));
	}

	/** Text this faint is simply not drawn yet, so the lowest alpha used is one the font still honours. */
	private static int faded(final int rgb, final float shown) {
		return Math.max(8, (int)(shown * 255)) << 24 | rgb;
	}

	@Override
	public boolean isPauseScreen() {
		// The world keeps going behind the words. When the edge is let go, it is already moving as they finish.
		return false;
	}
}
