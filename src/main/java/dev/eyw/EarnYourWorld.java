package dev.eyw;

import dev.eyw.net.Sync;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class EarnYourWorld implements ModInitializer {
	public static final String MOD_ID = "eyw";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		EywConfig.load();
		ChunkStash.init();
		EywRules.init();
		Sync.init();

		// The overworld is created before any chunk is generated, so the saved area is known in time.
		ServerLevelEvents.LOAD.register((server, level) -> {
			if (level.dimension() == Level.OVERWORLD) {
				Runtime.publish(level.getDataStorage().get(EywState.TYPE));
				Plants.load(level.getDataStorage().get(EywState.TYPE));
			}
		});
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			Sync.prepare(server);
			// A world that was finished before the ending existed gets its call now.
			Homecoming.check(server);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			Runtime.clear();
			Revealer.clear();
			EdgeLiquid.clear();
			Sync.clear();
			Effects.clear();
			Homecoming.clear();
			Plants.clear();
		});
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> Revealer.onChunkLoad(level, chunk));
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> EdgeLiquid.onChunkLoad(level, chunk));
		ServerChunkEvents.CHUNK_UNLOAD.register(Revealer::onChunkUnload);
		ServerTickEvents.END_LEVEL_TICK.register(Revealer::tick);
		ServerTickEvents.END_LEVEL_TICK.register(EdgeLiquid::tick);
		ServerTickEvents.END_SERVER_TICK.register(Border::tick);
		ServerTickEvents.END_SERVER_TICK.register(Effects::tick);
		ServerTickEvents.END_SERVER_TICK.register(Homecoming::tick);
		ServerTickEvents.END_SERVER_TICK.register(Plants::tick);
		Tips.register();
		Homecoming.register();
		HomeLectern.register();
		LeafDecay.register();
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> EywCommand.register(dispatcher));
	}
}
