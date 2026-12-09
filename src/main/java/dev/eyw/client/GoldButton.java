package dev.eyw.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A button drawn as the gold bar of the progress banner, so it reads as part of the mod rather than the vanilla menu. */
final class GoldButton extends Button {
	private static final int TEXT = 0xFF2A1B00;
	private static final int HOVER = 0xFFF5CF6A;

	GoldButton(final int x, final int y, final int width, final int height, final Component message, final OnPress onPress) {
		super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
	}

	@Override
	protected void extractContents(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		int x = this.getX();
		int y = this.getY();
		boolean lit = this.isHoveredOrFocused();
		EywHud.rounded(graphics, x, y, this.width, this.height, lit ? EywHud.WHITE : EywHud.PILL_EDGE);
		EywHud.rounded(graphics, x + 1, y + 1, this.width - 2, this.height - 2, lit ? EywHud.PILL_GOLD_LIGHT : EywHud.PILL_GOLD);
		graphics.fill(x + 2, y + 1, x + this.width - 2, y + 2, lit ? HOVER : EywHud.PILL_GOLD_LIGHT);
		Font font = Minecraft.getInstance().font;
		graphics.text(font, this.getMessage(), x + (this.width - font.width(this.getMessage())) / 2, y + (this.height - 8) / 2, TEXT, false);
	}
}
