package dev.eyw.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.eyw.EarnYourWorld;
import dev.eyw.net.Payloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class EywClient implements ClientModInitializer {
	private static final Identifier ID = Identifier.fromNamespaceAndPath(EarnYourWorld.MOD_ID, "main");

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Status.TYPE, (payload, context) -> ClientState.status = payload);
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Banner.TYPE, (payload, context) -> ClientState.push(payload));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.Rows.TYPE, (payload, context) -> {
			ClientState.rows = payload.rows();
			ClientState.rowsVersion++;
		});
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> ClientState.clear());

		// After chat, so the banner is never hidden behind another HUD layer.
		HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, ID, EywHud::extract);

		KeyMapping open = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.eyw.open", InputConstants.KEY_J, KeyMapping.Category.register(ID)));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (open.consumeClick()) {
				if (ClientState.active() && client.gui.screen() == null) {
					client.gui.setScreen(new EywScreen(null));
				}
			}
		});

		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof PauseScreen pause && pause.showsPauseMenu() && ClientState.active()) {
				int bottom = 0;
				for (AbstractWidget widget : Screens.getWidgets(screen)) {
					bottom = Math.max(bottom, widget.getY() + widget.getHeight());
				}
				Screens.getWidgets(screen).add(
					Button.builder(Component.translatable("eyw.screen.title"), button -> client.gui.setScreen(new EywScreen(screen)))
						.bounds(width / 2 - 102, bottom + 4, 204, 20)
						.build()
				);
			}
		});
	}
}
