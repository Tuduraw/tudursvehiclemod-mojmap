package com.example.tudursvehiclemod.client.render;

import com.example.tudursvehiclemod.client.VehicleModClient;
import com.example.tudursvehiclemod.client.VehicleModConfig;

/** How coarsely a vehicle far from the camera is drawn (VehicleModConfig.simplifiedVehicleRenderDistance) - the far vehicles over an LOD mod's distant terrain (client.farvehicle.FarVehicleProxies) and ordinary ones alike, by their distance alone, not the render distance.
 *
 * <p>From that distance on, VehicleEntityRenderer draws each piece of a vehicle's geometry - its body and every part, each still moving as it does - simplified (ObjModel.simplified(): vertex clustering on a grid of cellAt() blocks). The grid is about two pixels at that distance on a 1080-line screen at the default field of view, so it grows with distance: detail too small to see goes, and with it most of the vertices the renderer would otherwise write out every frame. Its size is rounded down to a power of two, so each piece of geometry is simplified at only a few sizes (each once, in the background); a vehicle crossing from one size to the next changes a little. The crawler tracks' links are left as they are (see VehicleEntityRenderer). Nothing else is left out: search lights, nav lights, wakes and the rest are as near. */
public final class SimplifiedVehicleRendering {

	private SimplifiedVehicleRendering() {
	}

	/** The grid's size per block of distance: a pixel is about distance x 2 tan(35 degrees) / 1080 = 0.0013 distance across, at the default 70-degree field of view on a 1080-line screen. */
	private static final double CELL_PER_BLOCK = 0.003;
	/** The coarsest grid (blocks). */
	private static final float MAX_CELL = 16f;

	/** The grid size (blocks) a vehicle distance blocks from the camera is drawn simplified to - a power of two - or 0 nearer than simplifiedVehicleRenderDistance (or with it off: 0). */
	public static float cellAt(double distance) {
		VehicleModConfig config = VehicleModClient.getConfig();
		int from = config == null ? 0 : config.simplifiedVehicleRenderDistance;
		if (from <= 0 || !(distance >= from)) {
			return 0f;
		}
		double cell = distance * CELL_PER_BLOCK;
		return (float) Math.min(MAX_CELL, Math.pow(2.0, Math.floor(Math.log(cell) / Math.log(2.0))));
	}
}
