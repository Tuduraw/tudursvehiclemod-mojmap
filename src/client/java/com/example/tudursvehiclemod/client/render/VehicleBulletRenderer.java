package com.example.tudursvehiclemod.client.render;

import com.example.tudursvehiclemod.entity.projectile.VehicleProjectileEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;

/** The plain round (no bullet model): vanilla's thrown-item sprite as before, plus a tracer's or a flare's glow (ProjectileGlowRenderer). */
public class VehicleBulletRenderer extends ThrownItemRenderer<VehicleProjectileEntity> {

	public VehicleBulletRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
	}

	/** ThrownItemRenderState with the glow. */
	public static class State extends ThrownItemRenderState {
		public final ProjectileGlowRenderer.Glow glow = new ProjectileGlowRenderer.Glow();
	}

	@Override
	public ThrownItemRenderState createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(VehicleProjectileEntity entity, ThrownItemRenderState state, float tickProgress) {
		super.extractRenderState(entity, state, tickProgress);
		// Just after firing, from the muzzle where this client shows the vehicle (ProjectileLaunchCompensation).
		net.minecraft.world.phys.Vec3 launch = ProjectileLaunchCompensation.offset(entity, tickProgress);
		state.x += launch.x;
		state.y += launch.y;
		state.z += launch.z;
		if (state instanceof State glowState) {
			ProjectileGlowRenderer.extract(entity, glowState.glow, state.x, state.y, state.z, tickProgress);
		}
	}

	@Override
	public boolean shouldRender(VehicleProjectileEntity entity, Frustum frustum, double x, double y, double z) {
		if (ProjectileGlowRenderer.alwaysRender(entity)) {
			return true;
		}
		return super.shouldRender(entity, frustum, x, y, z);
	}

	@Override
	public void submit(ThrownItemRenderState state, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera) {
		super.submit(state, matrices, queue, camera);
		if (state instanceof State glowState) {
			ProjectileGlowRenderer.submit(glowState.glow, matrices, queue, camera);
		}
	}
}
