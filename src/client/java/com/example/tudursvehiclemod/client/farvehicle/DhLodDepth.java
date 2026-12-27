package com.example.tudursvehiclemod.client.farvehicle;

import com.example.tudursvehiclemod.VehicleMod;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.opengl.GlTextureView;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.fabricmc.loader.api.FabricLoader;
import org.joml.Matrix4d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Distant Horizons' own depth of the LOD terrain it drew this frame, for FarVehiclePass to hide far vehicles behind that terrain.
 *
 * <p>DH draws its terrain into textures of its own and copies only the colour into the game's picture, so the game's depth knows nothing of it. The texture, the projection it was drawn with and its conventions are read by reflection (no dependency on DH), afresh each frame: DH makes a new texture when the window is resized, and changes its near/far planes and its depth direction as it goes. Anything missing or failing means "no LOD depth" - the vehicles are then drawn unhidden - and after FAILURE_LIMIT failures in a row it stops trying. */
final class DhLodDepth {

	private static final Logger LOGGER = LoggerFactory.getLogger(VehicleMod.MOD_ID);
	static final boolean DH_LOADED = FabricLoader.getInstance().isModLoaded("distanthorizons");
	private static final int FAILURE_LIMIT = 30;

	/** The depth texture; the projection it was drawn with; whether that projection's depth runs 0 to 1 (else -1 to 1) before it is stored; and the value of a pixel with no LOD terrain. */
	record Frame(GpuTextureView depth, Matrix4d projection, boolean zeroToOne, float emptyDepth) {
	}

	private static boolean resolved;
	private static boolean disabled;
	private static boolean foundLogged;
	private static int failures;

	private static Field renderProxyField;
	private static Method glDepthMethod;
	private static Method blazeDepthMethod;
	private static Field resultPayload;
	private static Field configsField;
	private static Object renderParams;
	private static Method validationMethod;
	private static Field projectionField;
	private static Field definitionField;
	private static final Field[] MATRIX = new Field[16];

	private static GpuTextureView wrapped;
	private static int wrappedId = -1;

	private DhLodDepth() {
	}

	/** This frame's LOD depth, or null when there is none to use. Render thread, after DH has drawn. */
	static Frame current(RenderTarget main) {
		if (!DH_LOADED || disabled) {
			return null;
		}
		try {
			if (!resolved) {
				resolve();
				resolved = true;
			}
			Frame frame = read(main);
			failures = 0;
			if (frame != null && !foundLogged) {
				foundLogged = true;
				LOGGER.info("[tudursvehiclemod] Distant Horizons LOD depth found: far vehicles are hidden behind its terrain");
			}
			return frame;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			if (++failures >= FAILURE_LIMIT) {
				disabled = true;
				LOGGER.warn("[tudursvehiclemod] Can't read Distant Horizons' LOD depth: far vehicles will show through its terrain", e);
			}
			return null;
		}
	}

	private static void resolve() throws ReflectiveOperationException {
		Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
		renderProxyField = delayed.getField("renderProxy");
		configsField = delayed.getField("configs");
		Class<?> proxy = Class.forName("com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderProxy");
		glDepthMethod = proxy.getMethod("getDhDepthTextureGlId");
		blazeDepthMethod = proxy.getMethod("getDhDepthTextureBlazeWrapper");
		resultPayload = Class.forName("com.seibel.distanthorizons.api.objects.DhApiResult").getField("payload");
		// Not part of DH's API: the parameters it draws the current frame with.
		Field params = Class.forName("com.seibel.distanthorizons.core.api.internal.ClientApi").getDeclaredField("RENDER_PARAMS");
		params.setAccessible(true);
		renderParams = params.get(null);
		validationMethod = renderParams.getClass().getMethod("getValidationErrorMessage");
		projectionField = renderParams.getClass().getField("dhProjectionMatrix");
		definitionField = renderParams.getClass().getField("renderDefinition");
		for (int i = 0; i < 16; i++) {
			MATRIX[i] = projectionField.getType().getField("m" + i / 4 + i % 4);
		}
	}

	private static Frame read(RenderTarget main) throws ReflectiveOperationException {
		Object proxy = renderProxyField.get(null);
		Object definition = definitionField.get(renderParams);
		// Not drawing (yet, in this world, or switched off): the texture would still hold an old frame.
		if (proxy == null || definition == null || validationMethod.invoke(renderParams) != null || !isRenderingEnabled()) {
			return null;
		}
		GpuTextureView depth = null;
		if (resultPayload.get(glDepthMethod.invoke(proxy)) instanceof Integer id && id > 0) {
			if (wrapped == null || wrappedId != id || wrapped.texture().getWidth(0) != main.width || wrapped.texture().getHeight(0) != main.height) {
				wrapped = new ForeignView(new ForeignTexture(id, main.width, main.height));
				wrappedId = id;
			}
			depth = wrapped;
		} else {
			Object wrapper = resultPayload.get(blazeDepthMethod.invoke(proxy));
			if (wrapper != null && publicMethod(wrapper, "getTextureView").invoke(wrapper) instanceof GpuTextureView view && !view.isClosed()) {
				depth = view;
			}
		}
		if (depth == null) {
			return null;
		}
		boolean zeroToOne = publicMethod(definition, "getDepthRange").invoke(definition).toString().equals("ZERO_TO_POS_ONE");
		Object direction = publicMethod(definition, "getDepthDirection").invoke(definition);
		float empty = direction.getClass().getField("farDepth").getFloat(direction);
		// DH names its elements row, column; JOML column, row.
		Object matrix = projectionField.get(renderParams);
		Matrix4d projection = new Matrix4d();
		for (int i = 0; i < 16; i++) {
			projection.set(i % 4, i / 4, MATRIX[i].getFloat(matrix));
		}
		return new Frame(depth, projection, zeroToOne, empty);
	}

	private static boolean isRenderingEnabled() throws ReflectiveOperationException {
		Object configs = configsField.get(null);
		if (configs == null) {
			return false;
		}
		Object graphics = publicMethod(configs, "graphics").invoke(configs);
		Object enabled = publicMethod(graphics, "renderingEnabled").invoke(graphics);
		return Boolean.TRUE.equals(publicMethod(enabled, "getValue").invoke(enabled));
	}

	private static final java.util.Map<String, Method> METHODS = new java.util.HashMap<>();

	/** target's public no-argument method, callable whatever the visibility of its class. */
	private static Method publicMethod(Object target, String name) throws ReflectiveOperationException {
		String key = target.getClass().getName() + "#" + name;
		Method method = METHODS.get(key);
		if (method == null) {
			method = target.getClass().getMethod(name);
			method.setAccessible(true);
			METHODS.put(key, method);
		}
		return method;
	}

	/** DH's OpenGL texture, for the game's renderer to read. DH owns it: closing this does nothing. */
	private static final class ForeignTexture extends GlTexture {
		ForeignTexture(int glId, int width, int height) {
			super(GpuTexture.USAGE_TEXTURE_BINDING, "Distant Horizons LOD depth", TextureFormat.DEPTH32, width, height, 1, 1, glId);
		}

		@Override
		public void close() {
		}
	}

	private static final class ForeignView extends GlTextureView {
		ForeignView(GlTexture texture) {
			super(texture, 0, 1);
		}

		@Override
		public void close() {
		}
	}
}
