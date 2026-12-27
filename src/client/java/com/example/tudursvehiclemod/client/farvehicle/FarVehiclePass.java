package com.example.tudursvehiclemod.client.farvehicle;

import com.example.tudursvehiclemod.VehicleMod;
import com.example.tudursvehiclemod.client.VehicleModClient;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PerspectiveProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/** With Distant Horizons, draws the far vehicles (mixin.LevelRendererFarVehicleMixin) in a pass of their own at the end of the world's main pass, instead of among the ordinary entities. Two things need it:
 *
 * <ul>
 * <li>DH's LOD terrain isn't in the game's depth, so vehicles showed through its hills. This pass draws them against a depth of its own: the nearer of the game's and DH's (DhLodDepth).
 * <li>DH fades the game's own terrain into its LODs by painting its picture over everything the game drew beyond a certain distance - far vehicles too, which made them vanish with DH's default settings (vanillaFadeMode). This pass comes after that.
 * </ul>
 *
 * <p>The game's own depth is left as it was, except that the vehicles drawn are added to it, so clouds and weather go behind and in front of them properly. The pass also has its own near and far planes: the game's near plane (0.05 blocks) leaves a depth too coarse to tell a far vehicle's own parts apart.
 *
 * <p>Not used without DH, with a shader pack on (which draws, and combines DH's terrain, its own way) or with farVehicleLodOcclusion off: the far vehicles are then drawn with the ordinary entities. Costs one depth copy and two full-screen passes, only in frames with a far vehicle in view. */
public final class FarVehiclePass {

	/** A vehicle any part of which may be nearer than this (blocks) is drawn with the ordinary entities, as the pass's near plane would cut it off. */
	private static final double MIN_DISTANCE = 16.0;
	/** The near plane, as a fraction of the distance to the nearest vehicle: below the cosine of the angle to a corner of the screen, at any field of view the game allows short of the most extreme. */
	private static final double NEAR_FRACTION = 0.4;
	/** LOD terrain counts as this much further away (blocks, and as a fraction of its distance, whichever is more): it is coarser than the real terrain, and would otherwise swallow vehicles standing on it. */
	private static final float LOD_BIAS_BLOCKS = 4f;
	private static final float LOD_BIAS_FRACTION = 0.01f;

	private static final List<EntityRenderState> STATES = new ArrayList<>();
	private static double nearest;
	private static double furthest;
	private static final Matrix4f SCENE_PROJECTION = new Matrix4f();

	private static final int INFO_SIZE = new Std140SizeCalculator().putVec4().putVec4().putVec4().putVec4().get();
	private static final RenderPipeline PREPARE_DEPTH = RenderPipelines.register(depthPipeline("far_vehicle_depth", false));
	private static final RenderPipeline RETURN_DEPTH = RenderPipelines.register(depthPipeline("far_vehicle_depth_return", true));

	private static GpuTexture sceneCopy;
	private static GpuTextureView sceneCopyView;
	private static GpuTexture passDepth;
	private static GpuTextureView passDepthView;
	private static GpuBuffer info;
	private static PerspectiveProjectionMatrixBuffer projectionBuffer;

	private static boolean shaderPackCheckResolved;
	private static Object irisApi;
	private static Method irisShaderPackInUse;

	private FarVehiclePass() {
	}

	private static RenderPipeline depthPipeline(String name, boolean returning) {
		RenderPipeline.Builder builder = RenderPipeline.builder()
				.withLocation(Identifier.fromNamespaceAndPath(VehicleMod.MOD_ID, "pipeline/" + name))
				.withVertexShader("core/screenquad")
				.withFragmentShader(Identifier.fromNamespaceAndPath(VehicleMod.MOD_ID, "core/far_vehicle_depth"))
				.withSampler("SceneDepth")
				.withSampler("LodDepth")
				.withUniform("FarVehicleDepthInfo", UniformType.UNIFORM_BUFFER)
				.withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
				.withDepthWrite(true)
				.withColorWrite(false, false)
				.withCull(false)
				.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
		if (returning) {
			builder.withShaderDefine("RETURN_DEPTH").withSampler("PassDepth");
		}
		return builder.build();
	}

	/** At the start of a frame's world: nothing to draw yet; the projection the world is drawn with (view bobbing included). */
	public static void beginFrame(Matrix4fc projection) {
		STATES.clear();
		nearest = Double.MAX_VALUE;
		furthest = 0.0;
		SCENE_PROJECTION.set(projection);
	}

	/** Whether far vehicles are drawn in this pass at all, now. */
	public static boolean active() {
		return DhLodDepth.DH_LOADED && VehicleModClient.getConfig().farVehicleLodOcclusion && !isShaderPackInUse();
	}

	/** Takes over drawing state - distance blocks from the camera, reaching at most radius from its position - or returns false to leave it to the ordinary entities. */
	public static boolean take(EntityRenderState state, double distance, double radius) {
		if (distance - radius < MIN_DISTANCE || state.appearsGlowing()) {
			return false;
		}
		STATES.add(state);
		nearest = Math.min(nearest, distance - radius);
		furthest = Math.max(furthest, distance + radius);
		return true;
	}

	/** Draws the vehicles taken this frame. submit draws the states given to it with the game's own entity rendering, to the end. */
	public static void draw(java.util.function.Consumer<List<EntityRenderState>> submit) {
		if (STATES.isEmpty()) {
			return;
		}
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		Matrix4d scene = new Matrix4d(SCENE_PROJECTION);
		// Any perspective projection's depth is a + b / w (before it is stored as 0.5 * depth + 0.5), whatever turns or shifts the view (bobbing, nausea) is multiplied in: w is the distance ahead.
		double wx = scene.m03();
		double wy = scene.m13();
		double wz = scene.m23();
		double sceneA = (scene.m02() * wx + scene.m12() * wy + scene.m22() * wz) / (wx * wx + wy * wy + wz * wz);
		double sceneB = scene.m32() - sceneA * scene.m33();
		double near = nearest * NEAR_FRACTION;
		double far = furthest + 16.0;
		double passA = (far + near) / (far - near);
		double passB = -2.0 * far * near / (far - near);
		Matrix4f passProjection = new Matrix4f(SCENE_PROJECTION);
		passProjection.m02((float) (passA * wx)).m12((float) (passA * wy)).m22((float) (passA * wz)).m32((float) (passA * scene.m33() + passB));

		prepareTargets(main);
		DhLodDepth.Frame lod = DhLodDepth.current(main);
		writeInfo(scene, lod, passA, passB, sceneA, sceneB);
		GpuTextureView lodDepth = lod == null ? sceneCopyView : lod.depth();
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		encoder.copyTextureToTexture(main.getDepthTexture(), sceneCopy, 0, 0, 0, 0, 0, main.width, main.height);
		try (RenderPass pass = encoder.createRenderPass(() -> "tudursvehiclemod far vehicle depth", main.getColorTextureView(), OptionalInt.empty(),
				passDepthView, OptionalDouble.of(1.0))) {
			drawFullScreen(pass, PREPARE_DEPTH, lodDepth);
		}

		GpuBufferSlice projectionBefore = RenderSystem.getProjectionMatrixBuffer();
		ProjectionType projectionTypeBefore = RenderSystem.getProjectionType();
		GpuTextureView depthBefore = RenderSystem.outputDepthTextureOverride;
		RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(passProjection), ProjectionType.PERSPECTIVE);
		RenderSystem.outputDepthTextureOverride = passDepthView;
		try {
			submit.accept(STATES);
		} finally {
			RenderSystem.outputDepthTextureOverride = depthBefore;
			RenderSystem.setProjectionMatrix(projectionBefore, projectionTypeBefore);
			STATES.clear();
		}

		try (RenderPass pass = encoder.createRenderPass(() -> "tudursvehiclemod far vehicle depth return", main.getColorTextureView(), OptionalInt.empty(),
				main.getDepthTextureView(), OptionalDouble.empty())) {
			pass.bindTexture("PassDepth", passDepthView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			drawFullScreen(pass, RETURN_DEPTH, lodDepth);
		}
	}

	private static void drawFullScreen(RenderPass pass, RenderPipeline pipeline, GpuTextureView lodDepth) {
		var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		pass.setPipeline(pipeline);
		pass.bindTexture("SceneDepth", sceneCopyView, sampler);
		pass.bindTexture("LodDepth", lodDepth, sampler);
		pass.setUniform("FarVehicleDepthInfo", info);
		pass.draw(0, 3);
	}

	private static void writeInfo(Matrix4d scene, DhLodDepth.Frame lod, double passA, double passB, double sceneA, double sceneB) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			Std140Builder builder = Std140Builder.onStack(stack, INFO_SIZE);
			putInverseDistance(builder, scene, false);
			putInverseDistance(builder, lod == null ? scene : lod.projection(), lod != null && lod.zeroToOne());
			builder.putVec4((float) (passA * 0.5 + 0.5), (float) (passB * 0.5), (float) (sceneA * 0.5 + 0.5), (float) (sceneB * 0.5));
			builder.putVec4(lod == null ? 0f : 1f, lod == null ? 0f : lod.emptyDepth(), LOD_BIAS_BLOCKS, LOD_BIAS_FRACTION);
			RenderSystem.getDevice().createCommandEncoder().writeToBuffer(info.slice(), builder.get());
		}
	}

	/** What turns a pixel (x and y, -1 to 1) and its stored depth into 1 / distance: x * v.x + y * v.y + (1 - depth) * v.z + v.w. From 1 - depth, as that keeps the precision of depths close to 1. */
	private static void putInverseDistance(Std140Builder builder, Matrix4d projection, boolean zeroToOne) {
		Matrix4d inverse = projection.invert(new Matrix4d());
		builder.putVec4((float) inverse.m03(), (float) inverse.m13(), (float) (inverse.m23() * (zeroToOne ? -1.0 : -2.0)), (float) (inverse.m23() + inverse.m33()));
	}

	private static void prepareTargets(RenderTarget main) {
		var device = RenderSystem.getDevice();
		if (info == null) {
			info = device.createBuffer(() -> "tudursvehiclemod far vehicle depth info", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, INFO_SIZE);
			projectionBuffer = new PerspectiveProjectionMatrixBuffer("tudursvehiclemod far vehicles");
		}
		if (sceneCopy != null && sceneCopy.getWidth(0) == main.width && sceneCopy.getHeight(0) == main.height) {
			return;
		}
		if (sceneCopy != null) {
			sceneCopyView.close();
			sceneCopy.close();
			passDepthView.close();
			passDepth.close();
		}
		sceneCopy = device.createTexture("tudursvehiclemod scene depth copy", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.DEPTH32, main.width, main.height, 1, 1);
		sceneCopyView = device.createTextureView(sceneCopy);
		passDepth = device.createTexture("tudursvehiclemod far vehicle depth", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.DEPTH32, main.width, main.height, 1, 1);
		passDepthView = device.createTextureView(passDepth);
	}

	/** Whether Iris has a shader pack on (it can be switched at any time). */
	private static boolean isShaderPackInUse() {
		if (!shaderPackCheckResolved) {
			shaderPackCheckResolved = true;
			if (FabricLoader.getInstance().isModLoaded("iris")) {
				try {
					Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
					irisApi = api.getMethod("getInstance").invoke(null);
					irisShaderPackInUse = api.getMethod("isShaderPackInUse");
				} catch (ReflectiveOperationException | LinkageError e) {
					irisApi = null;
				}
			}
		}
		if (irisApi == null || irisShaderPackInUse == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(irisShaderPackInUse.invoke(irisApi));
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}
}
