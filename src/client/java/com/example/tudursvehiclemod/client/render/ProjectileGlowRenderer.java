package com.example.tudursvehiclemod.client.render;

import com.example.tudursvehiclemod.entity.projectile.VehicleProjectileEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The glow of a tracer round in flight and of an illumination round's flare (asset.WeaponEffects), drawn by both projectile renderers (VehicleBulletRenderer for plain rounds, VehicleProjectileRenderer for rounds with a bullet model) on top of the round itself.
 *
 * <ul>
 * <li>A tracer: a streak in its colour trailing back along its flight (about a tick and a half of its travel), facing the camera, bright at the head and fading to nothing at the tail, with a small glow at the head.</li>
 * <li>A flare: a bright glow facing the camera with a wide, faint halo, both fading out with the end of its burn. The ground it lights is the terrain's own lighting (SearchLightIllumination's flares, WorldRendererLightmapMixin).</li>
 * </ul>
 * Additive and full bright (vanilla's "eyes" layer, as an enderman's eyes): it adds light to whatever is behind it and night doesn't dim it. */
public final class ProjectileGlowRenderer {

	private ProjectileGlowRenderer() {
	}

	private static final Identifier GLOW_TEXTURE = Identifier.fromNamespaceAndPath(com.example.tudursvehiclemod.VehicleMod.MOD_ID, "textures/misc/projectile_glow.png");
	private static final int FULL_BRIGHT = 0xF000F0;
	/** A tracer's streak length in ticks of its own travel, and the bounds on it (blocks). */
	private static final float TRACER_STREAK_TICKS = 1.5f;
	private static final float TRACER_STREAK_MIN = 0.6f;
	private static final float TRACER_STREAK_MAX = 14f;
	/** A tracer's streak width and head glow size (blocks). */
	private static final float TRACER_WIDTH = 0.22f;
	private static final float TRACER_HEAD_SIZE = 0.45f;
	/** A flare's core glow and halo size (blocks). */
	private static final float FLARE_CORE_SIZE = 2.0f;
	private static final float FLARE_HALO_SIZE = 9f;

	/** What a projectile renderer extracts for the glow - one per render state. */
	public static final class Glow {
		/** Tracer colour (ARGB); 0: not a tracer (or burning as a flare). */
		public int tracerColor;
		public double velocityX;
		public double velocityY;
		public double velocityZ;
		/** Flare colour (ARGB) and strength now (0: not burning). */
		public int flareColor;
		public float flareStrength;
		/** The round's render position (the entity render state's x/y/z), for the camera-facing streak. */
		public double x;
		public double y;
		public double z;
		/** The longest the tracer streak may be (blocks): how far the round has actually come from its muzzle (ProjectileLaunchCompensation.maxTail()); -1: no limit. */
		public float maxTail = -1f;

		public boolean isEmpty() {
			return this.tracerColor == 0 && this.flareStrength <= 0f;
		}
	}

	/** Fills glow from the round (renderer's extractRenderState()), drawn at (x, y, z) - its render position, the launch correction included (ProjectileLaunchCompensation) - with the streak no longer than it has come from its muzzle. */
	public static void extract(VehicleProjectileEntity round, Glow glow, double x, double y, double z, float partialTick) {
		extract(round, glow, x, y, z);
		if (glow.tracerColor != 0) {
			glow.maxTail = ProjectileLaunchCompensation.maxTail(round, partialTick, x, y, z);
		}
	}

	/** Fills glow from the round (renderer's extractRenderState()), with no limit on the streak. */
	public static void extract(VehicleProjectileEntity round, Glow glow, double x, double y, double z) {
		glow.tracerColor = round.tudursvehiclemod$getTracerColor();
		Vec3 velocity = round.getDeltaMovement();
		glow.velocityX = velocity.x;
		glow.velocityY = velocity.y;
		glow.velocityZ = velocity.z;
		glow.flareColor = round.tudursvehiclemod$getIlluminationColor();
		glow.flareStrength = round.tudursvehiclemod$getIlluminationStrength();
		glow.x = x;
		glow.y = y;
		glow.z = z;
		glow.maxTail = -1f;
	}

	/** Whether a round has a glow worth drawing even when it's outside the normal entity view distance: a burning flare is seen from far off. */
	public static boolean alwaysRender(VehicleProjectileEntity round) {
		return round.tudursvehiclemod$isIlluminating();
	}

	/** Draws glow, with matrices at the round's position (as an entity renderer's submit() gets it). */
	public static void submit(Glow glow, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera) {
		if (glow.isEmpty()) {
			return;
		}
		RenderType layer = RenderTypes.eyes(GLOW_TEXTURE);
		if (glow.flareStrength > 0f) {
			int core = scaleColor(glow.flareColor, glow.flareStrength);
			int halo = scaleColor(glow.flareColor, glow.flareStrength * 0.35f);
			matrices.pushPose();
			matrices.mulPose(camera.orientation);
			queue.submitCustomGeometry(matrices, layer, (pose, consumer) -> {
				billboard(pose, consumer, FLARE_HALO_SIZE, halo);
				billboard(pose, consumer, FLARE_CORE_SIZE, core);
			});
			matrices.popPose();
			return;
		}
		int color = scaleColor(glow.tracerColor, 1f);
		Vector3f direction = new Vector3f((float) glow.velocityX, (float) glow.velocityY, (float) glow.velocityZ);
		float speed = direction.length();
		if (speed > 1.0e-4f) {
			direction.div(speed);
			float length = Math.max(TRACER_STREAK_MIN, Math.min(TRACER_STREAK_MAX, speed * TRACER_STREAK_TICKS));
			// No longer than the round has come from its muzzle: a fresh round's streak would otherwise reach back behind the gun (through the vehicle, for one firing forward on the move).
			if (glow.maxTail >= 0f) {
				length = Math.min(length, glow.maxTail);
			}
			// Facing the camera: widened across both the flight and the line of sight.
			Vector3f toCamera = new Vector3f((float) (camera.pos.x - glow.x), (float) (camera.pos.y - glow.y), (float) (camera.pos.z - glow.z));
			Vector3f side = direction.cross(toCamera, new Vector3f());
			if (side.lengthSquared() < 1.0e-8f) {
				side.set(0, 1, 0).cross(direction);
			}
			if (side.lengthSquared() > 1.0e-8f && length > 0.05f) {
				side.normalize().mul(TRACER_WIDTH * 0.5f);
				Vector3f tail = new Vector3f(direction).mul(-length);
				queue.submitCustomGeometry(matrices, layer, (pose, consumer) -> {
					Matrix4f m = pose.pose();
					// Across the streak the glow texture's middle row gives the soft edges; along it the colour fades from the head to black (nothing, added) at the tail.
					// Both windings: the layer culls back faces, and which side faces the camera depends on the flight.
					vertex(consumer, m, -side.x, -side.y, -side.z, color, 0f, 0.5f);
					vertex(consumer, m, side.x, side.y, side.z, color, 1f, 0.5f);
					vertex(consumer, m, tail.x + side.x, tail.y + side.y, tail.z + side.z, 0xFF000000, 1f, 0.5f);
					vertex(consumer, m, tail.x - side.x, tail.y - side.y, tail.z - side.z, 0xFF000000, 0f, 0.5f);
					vertex(consumer, m, tail.x - side.x, tail.y - side.y, tail.z - side.z, 0xFF000000, 0f, 0.5f);
					vertex(consumer, m, tail.x + side.x, tail.y + side.y, tail.z + side.z, 0xFF000000, 1f, 0.5f);
					vertex(consumer, m, side.x, side.y, side.z, color, 1f, 0.5f);
					vertex(consumer, m, -side.x, -side.y, -side.z, color, 0f, 0.5f);
				});
			}
		}
		matrices.pushPose();
		matrices.mulPose(camera.orientation);
		queue.submitCustomGeometry(matrices, layer, (pose, consumer) -> billboard(pose, consumer, TRACER_HEAD_SIZE, color));
		matrices.popPose();
	}

	/** A lit nav light's glow (VehicleEntityRenderer, asset.NavLightPart): a small bright core and a soft halo in its colour (the colour's alpha its strength), facing the camera. matrices at the render origin, in world axes; (x, y, z) from there to the light, (worldX, worldY, worldZ) the light in the world. Drawn a little towards the camera, so the halo isn't cut by the hull the lamp sits on. */
	public static void submitPointGlow(PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera,
			double x, double y, double z, double worldX, double worldY, double worldZ, int argb) {
		int core = scaleColor(argb, 1f);
		int halo = scaleColor(argb, NAV_HALO_STRENGTH);
		Vector3f toCamera = new Vector3f((float) (camera.pos.x - worldX), (float) (camera.pos.y - worldY), (float) (camera.pos.z - worldZ));
		float distance = toCamera.length();
		if (distance > 1.0e-3f) {
			toCamera.mul(Math.min(NAV_TOWARD_CAMERA, distance * 0.5f) / distance);
		} else {
			toCamera.zero();
		}
		matrices.pushPose();
		matrices.translate(x + toCamera.x, y + toCamera.y, z + toCamera.z);
		matrices.mulPose(camera.orientation);
		queue.submitCustomGeometry(matrices, RenderTypes.eyes(GLOW_TEXTURE), (pose, consumer) -> {
			billboard(pose, consumer, NAV_HALO_SIZE, halo);
			billboard(pose, consumer, NAV_CORE_SIZE, core);
		});
		matrices.popPose();
	}

	/** A nav light's core and halo size (blocks), the halo's strength against the core, and how far towards the camera they're drawn (blocks). */
	private static final float NAV_CORE_SIZE = 0.5f;
	private static final float NAV_HALO_SIZE = 2.2f;
	private static final float NAV_HALO_STRENGTH = 0.45f;
	private static final float NAV_TOWARD_CAMERA = 0.35f;

	/** A camera-facing square of the glow texture, size across, centred on the origin (matrices already turned to the camera). */
	private static void billboard(PoseStack.Pose pose, VertexConsumer consumer, float size, int color) {
		Matrix4f m = pose.pose();
		float h = size * 0.5f;
		// Both windings, as for the streak: the layer culls back faces.
		vertex(consumer, m, -h, -h, 0, color, 0f, 1f);
		vertex(consumer, m, h, -h, 0, color, 1f, 1f);
		vertex(consumer, m, h, h, 0, color, 1f, 0f);
		vertex(consumer, m, -h, h, 0, color, 0f, 0f);
		vertex(consumer, m, -h, h, 0, color, 0f, 0f);
		vertex(consumer, m, h, h, 0, color, 1f, 0f);
		vertex(consumer, m, h, -h, 0, color, 1f, 1f);
		vertex(consumer, m, -h, -h, 0, color, 0f, 1f);
	}

	private static void vertex(VertexConsumer consumer, Matrix4f m, float x, float y, float z, int color, float u, float v) {
		Vector3f p = m.transformPosition(x, y, z, new Vector3f());
		consumer.addVertex(p.x, p.y, p.z, color, u, v, OverlayTexture.NO_OVERLAY, FULL_BRIGHT, 0f, 1f, 0f);
	}

	/** The colour with its RGB scaled by its own alpha and by strength - additive blending ignores alpha, so strength has to darken the colour itself. */
	private static int scaleColor(int argb, float strength) {
		float k = Math.max(0f, Math.min(1f, ((argb >>> 24) & 0xFF) / 255f * strength));
		int r = Math.round(((argb >> 16) & 0xFF) * k);
		int g = Math.round(((argb >> 8) & 0xFF) * k);
		int b = Math.round((argb & 0xFF) * k);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

}
