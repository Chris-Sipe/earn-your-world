package dev.eyw.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The light over the first block, from the call until somebody signs the book. Drawn by the client rather than by a
 * beacon block, so it shines through any roof built over the start and nothing in the world can put it out.
 */
public final class HomeBeam {
	private static final int COLOR = 0xFFFFF4D0;
	/** Stages CALLED and RETURNED. */
	private static final int FIRST_STAGE = 1;
	private static final int LAST_STAGE = 2;

	public static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			Minecraft minecraft = Minecraft.getInstance();
			BlockPos home = ClientState.home();
			int stage = ClientState.stage();
			if (home == null || stage < FIRST_STAGE || stage > LAST_STAGE || minecraft.level == null || minecraft.level.dimension() != Level.OVERWORLD) {
				return;
			}
			Vec3 camera = context.levelState().cameraRenderState.pos;
			float distance = (float)Math.hypot(camera.x - (home.getX() + 0.5), camera.z - (home.getZ() + 0.5));
			// Like a beacon's, the beam is drawn wider the further away it is, so it stays a visible line.
			float scale = minecraft.player != null && minecraft.player.isScoping() ? 1.0F : Math.max(1.0F, distance / 96.0F);
			float time = Math.floorMod(minecraft.level.getGameTime(), 40) + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			PoseStack pose = context.poseStack();
			pose.pushPose();
			pose.translate(home.getX() - camera.x, home.getY() + 1 - camera.y, home.getZ() - camera.z);
			BeaconRenderer.submitBeaconBeam(pose, context.submitNodeCollector(), BeaconRenderer.BEAM_LOCATION, 1.0F, time, 0, BeaconRenderer.MAX_RENDER_Y, COLOR, 0.2F * scale, 0.25F * scale);
			pose.popPose();
		});
	}

	private HomeBeam() {
	}
}
