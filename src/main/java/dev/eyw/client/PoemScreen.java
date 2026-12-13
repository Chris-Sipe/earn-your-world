package dev.eyw.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.eyw.net.Payloads;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * What the lectern on the first block shows. The first time, the way the game shows its own ending: the world goes
 * dark, a short poem climbs the screen and stops over two buttons, and a few last words follow keeping. Every time
 * after that it is only the menu: the same two buttons, or a note that the world is open. Nothing is sent to the
 * server until a choice is confirmed, so leaving before that leaves the world exactly as it was.
 */
public final class PoemScreen extends Screen {
	private enum Phase {
		/** The words are climbing. */
		SCROLL,
		/** The two buttons are on screen. */
		CHOICE,
		/** "Let the edge go" was picked. It cannot be undone, so it is asked once more. */
		CONFIRM,
		/** Chosen. The last words climb and the screen closes by itself. */
		CLOSING,
		/** An opened world: nothing left to choose. */
		OPENED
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
	private static final int BUTTON_WIDTH = 200;
	private static final int WHITE = 0xFFFFFF;
	private static final int GREY = 0xA0A0A0;
	private static final int FAINT = 0x6A6A6A;

	private final boolean preview;
	/** Somebody has chosen before: no poem and no last words, only the menu. */
	private final boolean returning;
	private Phase phase;
	private List<FormattedCharSequence> lines = List.of();
	/** Ticks since the screen opened and since the words stopped. Fractional: they follow the frame clock. */
	private float age;
	private float rest;
	private float travelled;
	private boolean hurry;
	private boolean open;

	public PoemScreen(final Payloads.OpenPoem poem) {
		super(Component.translatable("eyw.home.book"));
		this.preview = poem.preview();
		this.returning = poem.stage() == Payloads.Status.STAGE_KEPT || poem.stage() == Payloads.Status.STAGE_OPENED;
		this.phase = poem.stage() == Payloads.Status.STAGE_OPENED ? Phase.OPENED : this.returning ? Phase.CHOICE : Phase.SCROLL;
	}

	@Override
	protected void init() {
		this.lines = this.wrap(this.phase == Phase.CLOSING ? part("kept") : this.returning ? List.of() : part("opening"));
		int left = this.width / 2 - BUTTON_WIDTH / 2;
		int top = this.buttonsTop();
		switch (this.phase) {
			// Two ordinary buttons of the same size, neither focused: the two are offered evenly.
			case CHOICE -> {
				this.addRenderableWidget(Button.builder(Component.translatable("eyw.poem.choice.keep"), button -> this.choose(false)).bounds(left, top, BUTTON_WIDTH, 20).build());
				this.addRenderableWidget(Button.builder(Component.translatable("eyw.poem.choice.open"), button -> this.choose(true)).bounds(left, top + 26, BUTTON_WIDTH, 20).build());
			}
			case CONFIRM -> {
				this.addRenderableWidget(Button.builder(Component.translatable("eyw.poem.choice.open"), button -> this.decide()).bounds(left, top, BUTTON_WIDTH, 20).build());
				this.addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, button -> this.enter(Phase.CHOICE)).bounds(left, top + 26, BUTTON_WIDTH, 20).build());
			}
			case OPENED -> this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose()).bounds(left, top, BUTTON_WIDTH, 20).build());
			default -> {
			}
		}
	}

	@Override
	protected void setInitialFocus() {
		// Nothing starts focused: the two choices are offered evenly, and a second Enter must not confirm the opening by itself.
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

	/** Where the last line comes to rest: a third of the way down above the buttons, otherwise with the text centred. */
	private int restY() {
		if (this.phase != Phase.CLOSING) {
			return this.height / 3;
		}
		return Math.max(LINE, Math.min(this.height - 3 * LINE, this.height / 2 + this.lines.size() * LINE / 2 - LINE));
	}

	private int buttonsTop() {
		return this.height / 3 + 2 * LINE + 6;
	}

	/** How far the words climb before they stop. They start just under the bottom edge. */
	private float distance() {
		return this.height + (this.lines.size() - 1) * LINE - this.restY();
	}

	/**
	 * Moves everything on by the time since the last frame. The words climb by fractions of a pixel each frame; moved
	 * once a tick and rounded to whole pixels, they visibly stepped.
	 */
	private void advance(final float ticks) {
		this.age += ticks;
		if (this.phase != Phase.SCROLL && this.phase != Phase.CLOSING) {
			return;
		}
		float step = (this.phase == Phase.CLOSING ? CLOSING_SPEED : SPEED) * (this.hurry ? HURRY : 1);
		this.travelled = Math.min(this.distance(), this.travelled + step * ticks);
		if (this.travelled < this.distance()) {
			return;
		}
		if (this.phase == Phase.SCROLL) {
			this.enter(Phase.CHOICE);
		} else {
			this.rest += ticks;
			if (this.rest >= REST_TICKS) {
				this.onClose();
			}
		}
	}

	private void enter(final Phase next) {
		boolean wasMoving = this.phase == Phase.SCROLL;
		this.phase = next;
		this.rest = 0;
		if (next == Phase.CLOSING) {
			this.travelled = 0;
		} else if (wasMoving) {
			this.travelled = this.distance();
		}
		this.rebuildWidgets();
	}

	private void choose(final boolean open) {
		this.open = open;
		if (open) {
			this.enter(Phase.CONFIRM);
		} else {
			this.decide();
		}
	}

	/** Tells the server, unless this is a preview, which is for looking at. A returning player gets no last words. */
	private void decide() {
		if (!this.preview) {
			ClientPlayNetworking.send(new Payloads.SignPoem(this.open, ""));
		}
		// Letting the edge go gets no more words: the screen is gone and the world is already opening.
		if (this.returning || this.open) {
			this.onClose();
		} else {
			this.enter(Phase.CLOSING);
		}
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		if ((this.phase == Phase.SCROLL || this.phase == Phase.CLOSING) && !event.isEscape()) {
			if (event.key() == InputConstants.KEY_SPACE) {
				this.hurry = true;
			}
			return true;
		}
		return super.keyPressed(event);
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
		// No blur and no menu texture: the world simply goes dark, over a second. The menu on a later visit is there at once.
		float dim = (this.returning ? 1.0F : Math.min(1.0F, this.age / FADE_TICKS)) * DIM;
		graphics.fill(0, 0, this.width, this.height, (int)(dim * 255) << 24);
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		// Widgets may be rebuilt by this, so it comes before anything is drawn.
		this.advance(a);
		if (this.minecraft.gui.screen() != this) {
			return;
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		int middle = this.width / 2;
		if (this.phase == Phase.CONFIRM) {
			graphics.centeredText(this.font, Component.translatable("eyw.poem.confirm"), middle, this.height / 3, 0xFF000000 | WHITE);
		} else if (this.phase == Phase.OPENED) {
			graphics.centeredText(this.font, Component.translatable("eyw.poem.menu.opened"), middle, this.height / 3, 0xFF000000 | WHITE);
		} else if (this.returning) {
			graphics.centeredText(this.font, Component.translatable("eyw.poem.menu.kept"), middle, this.height / 3, 0xFF000000 | GREY);
		} else {
			boolean moving = this.phase == Phase.SCROLL || this.phase == Phase.CLOSING;
			float top = this.height - (moving ? this.travelled : this.distance());
			// The whole block is shifted by the fraction, so it glides between pixels as the game's own credits do.
			int whole = (int)Math.floor(top);
			graphics.pose().pushMatrix();
			graphics.pose().translate(0.0F, top - whole);
			int y = whole;
			for (FormattedCharSequence line : this.lines) {
				// Words come out of the dark at the bottom edge and go back into it at the top.
				float shown = Math.min(1.0F, Math.min(y - 2, this.height - LINE - 2 - y) / (float)EDGE_FADE);
				if (shown > 0.04F) {
					graphics.centeredText(this.font, line, middle, y, Math.max(8, (int)(shown * 255)) << 24 | WHITE);
				}
				y += LINE;
			}
			graphics.pose().popMatrix();
		}
		if (this.preview) {
			graphics.text(this.font, Component.translatable("eyw.poem.preview"), 6, this.height - LINE, 0xFF000000 | FAINT, false);
		}
	}

	@Override
	public boolean isPauseScreen() {
		// The world keeps going behind the words. When the edge is let go, it is already moving as they finish.
		return false;
	}
}
