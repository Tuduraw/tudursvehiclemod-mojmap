package com.example.tudursvehiclemod.client.hud;

import com.example.tudursvehiclemod.asset.AddonPaths;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Loads every HUD script under assets/&lt;namespace&gt;/hud/*.txt, from TWO places: <ol> <li>Any real resource pack (any namespace, not just this mod's own).. */
public class HudScriptLoader implements SimpleSynchronousResourceReloadListener {

	/** Identifier plus the PNG's own actual pixel dimensions. */
	public record TextureInfo(Identifier id, int width, int height) {
	}

	private static Map<String, HudScript> loadedScripts = Map.of();
	private static Map<String, TextureInfo> loadedTextures = Map.of();

	/** Scripts that threw a RuntimeException while executing (a broken addon script: a %x conversion handed a Double in HudFormat.format, a null deref, ... - note a %d conversion can NOT throw this way: HudFormat's own switch rounds it with Math.round before formatting, while %x/%o/... fall into the default branch that passes the raw Double straight to String.format), keyed by the same lowercase name the script map uses. Held here rather than per HudExecutionContext because that object is built fresh every frame - a per-frame registry would re-run the broken script (and re-log the crash) every frame forever. Entries are cleared on every resource reload so a fixed script starts running again without a restart. See HudExecutionContext.callScript(). */
	private static final java.util.Set<String> brokenScripts = java.util.concurrent.ConcurrentHashMap.newKeySet();

	public static boolean isScriptBroken(String key) {
		return brokenScripts.contains(key);
	}

	public static void markScriptBroken(String key) {
		brokenScripts.add(key);
	}

	public static Map<String, HudScript> getScripts() {
		return loadedScripts;
	}

	/** Looks up a texture by name (as referenced in a DrawTexture command, lowercase, no extension/path) across every namespace/source it was found under during the.. */
	public static TextureInfo resolveTexture(String name) {
		TextureInfo found = loadedTextures.get(name.toLowerCase(Locale.ROOT));
		if (found != null) {
			return found;
		}
		return new TextureInfo(Identifier.fromNamespaceAndPath("tudursvehiclemod", "textures/gui/" + name + ".png"), 256, 256);
	}

	public static void register() {
		ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new HudScriptLoader());
	}

	@Override
	public Identifier getFabricId() {
		return Identifier.fromNamespaceAndPath("tudursvehiclemod", "hud_script_loader");
	}

	@Override
	public void onResourceManagerReload(ResourceManager manager) {
		Map<String, HudScript> scripts = new HashMap<>();
		loadScriptsFromResourceManager(manager, scripts);
		loadScriptsFromLooseAddons(scripts);
		loadedScripts = Map.copyOf(scripts);
		// Whatever threw last session gets one more chance now that the scripts may have changed.
		brokenScripts.clear();
		// Always logged (not just on error).
		System.out.println("[tudursvehiclemod] HUD script reload: found " + loadedScripts.size()
				+ " script(s): " + loadedScripts.keySet());

		Map<String, TextureInfo> textures = new HashMap<>();
		loadTexturesFromResourceManager(manager, textures);
		loadTexturesFromLooseAddons(textures);
		loadedTextures = Map.copyOf(textures);
		System.out.println("[tudursvehiclemod] HUD texture reload: found " + loadedTextures.size()
				+ " texture(s): " + loadedTextures.keySet());
	}

	private static void loadScriptsFromResourceManager(ResourceManager manager, Map<String, HudScript> scripts) {
		for (Map.Entry<Identifier, Resource> entry : manager.listResources("hud", id -> id.getPath().endsWith(".txt"))
				.entrySet()) {
			Identifier id = entry.getKey();
			try (InputStream stream = entry.getValue().open()) {
				String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
				String key = keyFromFileName(id.getPath(), ".txt");
				scripts.put(key, HudScript.parse(id, text));
			} catch (IOException e) {
				System.err.println("[tudursvehiclemod] Failed to read HUD script " + id + ": " + e.getMessage());
			} catch (RuntimeException e) {
				System.err.println("[tudursvehiclemod] Failed to parse HUD script " + id + ": " + e.getMessage());
			}
		}
	}

	/** Scans tudursvehiclemod-addons/&lt;addon&gt;/assets/&lt;namespace&gt;/hud/*.txt directly with plain file I/O. */
	private static void loadScriptsFromLooseAddons(Map<String, HudScript> scripts) {
		for (Path addonDir : AddonPaths.listSubdirectories(AddonPaths.getAddonsRoot())) {
			Path assetsDir = addonDir.resolve("assets");
			for (Path namespaceDir : AddonPaths.listSubdirectories(assetsDir)) {
				String namespace = namespaceDir.getFileName().toString();
				Path hudDir = namespaceDir.resolve("hud");
				if (!Files.isDirectory(hudDir)) {
					continue;
				}
				try (var files = Files.walk(hudDir)) {
					for (Path txtFile : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".txt"))::iterator) {
						try {
							Identifier id = Identifier.fromNamespaceAndPath(namespace, "hud/" + hudDir.relativize(txtFile)
									.toString().replace('\\', '/').toLowerCase(java.util.Locale.ROOT));
							String text = Files.readString(txtFile, StandardCharsets.UTF_8);
							String key = keyFromFileName(txtFile.getFileName().toString(), ".txt");
							scripts.put(key, HudScript.parse(id, text));
						} catch (IOException e) {
							System.err.println("[tudursvehiclemod] Failed to read loose HUD script " + txtFile
									+ ": " + e.getMessage());
						} catch (RuntimeException e) {
							System.err.println("[tudursvehiclemod] Failed to parse loose HUD script " + txtFile
									+ ": " + e.getMessage());
						}
					}
				} catch (IOException e) {
					System.err.println("[tudursvehiclemod] Failed to scan " + hudDir + ": " + e.getMessage());
				}
			}
		}
	}

	private static void loadTexturesFromResourceManager(ResourceManager manager, Map<String, TextureInfo> textures) {
		for (Map.Entry<Identifier, Resource> entry :
				manager.listResources("textures/gui", res -> res.getPath().endsWith(".png")).entrySet()) {
			Identifier id = entry.getKey();
			String key = keyFromFileName(id.getPath(), ".png");
			try (InputStream stream = entry.getValue().open()) {
				// Header-only read, not a full ImageIO decode: ALL this method needs is the
				// PNG's own pixel dimensions (the pixels themselves are loaded by the resource
				// system itself when a HUD script actually draws the texture) - decoding every
				// pack's every GUI PNG in full, just to read two integers off its IHDR chunk,
				// was the expensive half of every reload.
				int[] dimensions = readPngDimensions(stream);
				if (dimensions != null) {
					textures.put(key, new TextureInfo(id, dimensions[0], dimensions[1]));
				} else {
					System.err.println("[tudursvehiclemod] Could not decode HUD texture " + id + " - skipping");
				}
			} catch (IOException e) {
				System.err.println("[tudursvehiclemod] Failed to read HUD texture " + id + ": " + e.getMessage());
			}
		}
	}

	/** Reads a PNG's OWN IHDR header - the first 24 bytes are the 8-byte signature, the IHDR chunk's own length+type, then width and height as two big-endian ints - and returns {width, height}, or null if the stream isn't a PNG at all. No pixel data is ever decoded. */
	private static int[] readPngDimensions(InputStream stream) throws IOException {
		byte[] header = new byte[24];
		java.io.DataInputStream in = new java.io.DataInputStream(stream);
		in.readFully(header);
		if (header[0] != (byte) 0x89 || header[1] != 'P' || header[2] != 'N' || header[3] != 'G') {
			return null;
		}
		return new int[] { readPngInt(header, 16), readPngInt(header, 20) };
	}

	private static int readPngInt(byte[] header, int offset) {
		return ((header[offset] & 0xFF) << 24) | ((header[offset + 1] & 0xFF) << 16)
				| ((header[offset + 2] & 0xFF) << 8) | (header[offset + 3] & 0xFF);
	}

	/** Scans tudursvehiclemod-addons/&lt;addon&gt;/assets/&lt;namespace&gt;/ textures/gui/*.png directly with plain file I/O, AND registers each one with the client's.. */
	private static void loadTexturesFromLooseAddons(Map<String, TextureInfo> textures) {
		Minecraft client = Minecraft.getInstance();
		for (Path addonDir : AddonPaths.listSubdirectories(AddonPaths.getAddonsRoot())) {
			Path assetsDir = addonDir.resolve("assets");
			for (Path namespaceDir : AddonPaths.listSubdirectories(assetsDir)) {
				String namespace = namespaceDir.getFileName().toString();
				Path guiTexturesDir = namespaceDir.resolve("textures").resolve("gui");
				if (!Files.isDirectory(guiTexturesDir)) {
					continue;
				}
				try (var files = Files.walk(guiTexturesDir)) {
					for (Path pngFile : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".png"))::iterator) {
						String relative = guiTexturesDir.relativize(pngFile).toString()
								.replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
						String key = keyFromFileName(pngFile.getFileName().toString(), ".png");
						try {
							Identifier id = Identifier.fromNamespaceAndPath(namespace, "textures/gui/" + relative);
							// ONE decode, not two: the old code ran a full ImageIO.read() purely to
							// read the PNG's width/height, then a SECOND full NativeImage.read() of
							// the same file for the texture actually registered with the GPU - and
							// NativeImage carries the dimensions itself, so the first decode was
							// pure waste on every addon PNG on every reload.
							try (InputStream in = Files.newInputStream(pngFile)) {
								NativeImage nativeImage = NativeImage.read(in);
								textures.put(key, new TextureInfo(id, nativeImage.getWidth(), nativeImage.getHeight()));
								client.execute(() -> client.getTextureManager()
										.register(id, new DynamicTexture(id::toString, nativeImage)));
							}
						} catch (IOException | RuntimeException e) {
							// RuntimeException too: a namespace folder that isn't a valid identifier throws from Identifier.of() and used to abort the whole reload.
							System.err.println("[tudursvehiclemod] Failed to read loose HUD texture " + pngFile
									+ ": " + e.getMessage());
						}
					}
				} catch (IOException e) {
					System.err.println("[tudursvehiclemod] Failed to scan " + guiTexturesDir + ": " + e.getMessage());
				}
			}
		}
	}

	private static String keyFromFileName(String pathOrFileName, String extension) {
		String fileName = pathOrFileName.contains("/")
				? pathOrFileName.substring(pathOrFileName.lastIndexOf('/') + 1)
				: pathOrFileName;
		return fileName.substring(0, fileName.length() - extension.length()).toLowerCase(Locale.ROOT);
	}
}
