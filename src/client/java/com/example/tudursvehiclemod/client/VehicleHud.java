package com.example.tudursvehiclemod.client;

import com.example.tudursvehiclemod.VehicleMod;
import com.example.tudursvehiclemod.client.hud.HudExecutionContext;
import com.example.tudursvehiclemod.client.hud.HudScript;
import com.example.tudursvehiclemod.client.hud.HudScriptLoader;
import com.example.tudursvehiclemod.client.hud.HudVariables;
import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import java.util.Map;

/** Per-vehicle HUD rendering. Two systems, tried in order: <ol> <li>A ported, MC-Heli-format HUD script (see the com.example.tudursvehiclemod.client.hud package). */
public class VehicleHud {

	private static final int BAR_WIDTH = 80;
	private static final int BAR_HEIGHT = 8;
	/** Minecraft runs at 20 ticks/second, so blocks-per-tick * this constant converts to blocks-per-hour; dividing that by 1000 (1kb = 1000 blocks, per direct spec).. */
	private static final double BLOCKS_PER_TICK_TO_KB_PER_HOUR = 72.0;

	public static void register() {
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(VehicleMod.MOD_ID, "throttle_hud"), VehicleHud::render);
		HudScriptLoader.register();
	}

	private static void render(GuiGraphics context, DeltaTracker tickCounter) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.options.hideGui) {
			return;
		}
		if (!(com.example.tudursvehiclemod.client.VehicleModClient.tudursvehiclemod$getClientEffectiveVehicle(client.player)
				instanceof AbstractVehicleEntity vehicle)) {
			return;
		}
		// Whether this HUD should still actually
		// draw at all while in third-person view specifically - see
		// VehicleModConfig's own showHudInThirdPerson doc. First person
		// is entirely unaffected either way.
		if (!client.options.getCameraType().isFirstPerson() && !VehicleModClient.getConfig().showHudInThirdPerson) {
			return;
		}

		java.util.Optional<String> scriptName = vehicle.getDefinition().hud();
		Map<String, HudScript> scripts = HudScriptLoader.getScripts();
		boolean found = scriptName.isPresent() && scripts.containsKey(scriptName.get());

		if (found) {
			Map<String, Double> variables = HudVariables.build(client, client.player, vehicle);
			Map<String, String> stringVariables = HudVariables.buildStringVariables(client, client.player, vehicle);
			int screenWidth = client.getWindow().getGuiScaledWidth();
			int screenHeight = client.getWindow().getGuiScaledHeight();
			HudExecutionContext execCtx = new HudExecutionContext(context, client, variables, stringVariables,
					screenWidth / 2, screenHeight / 2, scripts);
			execCtx.run(scriptName.get());
			// If this vehicle's own HUD script (or anything it Calls, recursively) doesn't already handle DisplayMortarDistance itself, draws a default fallback line instead of showing nothing at all - an explicit script reference always takes priority (mainly so its own chosen position/styling isn't overridden).
			if (!tudursvehiclemod$scriptUsesMortarDistance(scriptName.get(), scripts, new java.util.HashSet<>())) {
				tudursvehiclemod$renderDefaultMortarDistance(context, client, variables, stringVariables, screenWidth / 2, screenHeight / 2);
			}
			// Likewise the status effects, unless the script shows them itself.
			if (!tudursvehiclemod$scriptUsesStatusEffects(scriptName.get(), scripts)) {
				tudursvehiclemod$renderStatusEffects(context, client, vehicle);
			}
			return;
		}

		renderBuiltinFallback(context, client, vehicle);
		tudursvehiclemod$renderStatusEffects(context, client, vehicle);
		Map<String, Double> fallbackVariables = HudVariables.build(client, client.player, vehicle);
		Map<String, String> fallbackStringVariables = HudVariables.buildStringVariables(client, client.player, vehicle);
		int fallbackScreenWidth = client.getWindow().getGuiScaledWidth();
		int fallbackScreenHeight = client.getWindow().getGuiScaledHeight();
		tudursvehiclemod$renderDefaultMortarDistance(context, client, fallbackVariables, fallbackStringVariables,
				fallbackScreenWidth / 2, fallbackScreenHeight / 2);
	}

	/** Original, simple built-in HUD. */
	private static void renderBuiltinFallback(GuiGraphics context, Minecraft client,
			AbstractVehicleEntity vehicle) {
		float throttle = vehicle.getThrottle();

		int screenWidth = client.getWindow().getGuiScaledWidth();
		int screenHeight = client.getWindow().getGuiScaledHeight();

		int x = screenWidth / 2 - BAR_WIDTH / 2;
		int y = screenHeight - 55;

		// Background + center tick (0 throttle).
		context.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, 0x80000000);
		int mid = x + BAR_WIDTH / 2;

		int filled = Math.round(Math.abs(throttle) * (BAR_WIDTH / 2f));
		if (throttle >= 0) {
			context.fill(mid, y, mid + filled, y + BAR_HEIGHT, 0xFF55DD55);
		} else {
			context.fill(mid - filled, y, mid, y + BAR_HEIGHT, 0xFFDD5555);
		}
		context.fill(mid, y - 1, mid + 1, y + BAR_HEIGHT + 1, 0xFFFFFFFF);

		Component label = Component.translatable("hud.tudursvehiclemod.throttle", Math.round(throttle * 100));
		int labelWidth = client.font.width(label);
		context.drawString(client.font, label, screenWidth / 2 - labelWidth / 2, y - 12, 0xFFFFFFFF, true);

		// This built-in fallback HUD (used whenever
		// a vehicle has no custom HUD script of its own assigned at all
		// - see this class's own doc for the OTHER, fully scriptable
		// MC-Heli-format HUD system, which already supports fuel/
		// low_fuel as ordinary script variables) never actually showed
		// fuel at all, only throttle - a second bar, directly below the
		// throttle one, in the exact same visual style.
		int fuelY = y + BAR_HEIGHT + 6;
		float maxFuel = Math.max(1f, vehicle.getMaxFuel());
		float fuelFraction = vehicle.tudursvehiclemod$isFuelless()
				? 1f
				: net.minecraft.util.Mth.clamp(vehicle.getFuel() / maxFuel, 0f, 1f);
		context.fill(x - 1, fuelY - 1, x + BAR_WIDTH + 1, fuelY + BAR_HEIGHT + 1, 0x80000000);
		int fuelFilled = Math.round(fuelFraction * BAR_WIDTH);
		// Per Readme_HUD.txt's own doc: low_fuel blinks (alternates
		// between "fuel present"/"fuel low" every so often) once fuel
		// actually runs low - this fallback HUD's own fuel bar simply
		// turns red outright instead of blinking (simpler, and no less
		// noticeable), rather than reimplementing that exact same
		// blink timing/threshold logic a second time completely
		// separately from HudVariables' own already-existing copy of it.
		int fuelColor = fuelFraction <= 0.2f ? 0xFFDD5555 : 0xFF55AADD;
		context.fill(x, fuelY, x + fuelFilled, fuelY + BAR_HEIGHT, fuelColor);

		Component fuelLabel = Component.translatable("hud.tudursvehiclemod.fuel", Math.round(fuelFraction * 100));
		int fuelLabelWidth = client.font.width(fuelLabel);
		context.drawString(client.font, fuelLabel, screenWidth / 2 - fuelLabelWidth / 2, fuelY + BAR_HEIGHT + 2, 0xFFFFFFFF, true);

		// getCruiseSpeed() (airspeed), not getVelocity().length() (total physical velocity magnitude).
		double speedKbPerHour = vehicle.getCruiseSpeed() * BLOCKS_PER_TICK_TO_KB_PER_HOUR;
		Component speedLabel = Component.nullToEmpty(String.format("%.1f kb/h", speedKbPerHour));
		context.drawString(client.font, speedLabel, 4, 4, 0xFFFFFFFF, true);

		if (vehicle.isFreeLook()) {
			Component freeLook = Component.translatable("hud.tudursvehiclemod.free_look");
			int freeLookWidth = client.font.width(freeLook);
			context.drawString(client.font, freeLook, screenWidth / 2 - freeLookWidth / 2,
					y + BAR_HEIGHT + 4, 0xFFFFFF55, true);
		}

		if (vehicle instanceof com.example.tudursvehiclemod.entity.AircraftEntity aircraft && aircraft.isManualMode()) {
			Component manualMode = Component.translatable("hud.tudursvehiclemod.manual_mode");
			int manualModeWidth = client.font.width(manualMode);
			context.drawString(client.font, manualMode, screenWidth / 2 - manualModeWidth / 2,
					y + BAR_HEIGHT + 16, 0xFFFF5555, true);
		}

		if (vehicle instanceof com.example.tudursvehiclemod.entity.AircraftEntity aircraft && aircraft.tudursvehiclemod$isStandby()) {
			Component standby = Component.translatable("hud.tudursvehiclemod.standby");
			int standbyWidth = client.font.width(standby);
			context.drawString(client.font, standby, screenWidth / 2 - standbyWidth / 2,
					y + BAR_HEIGHT + 28, 0xFF55FFFF, true);
		}
	}

	/** Whether the HUD script (or one it calls, recursively) uses a status_ variable - then it shows the status effects itself. */
	private static boolean tudursvehiclemod$scriptUsesStatusEffects(String scriptName, Map<String, HudScript> scripts) {
		return tudursvehiclemod$scriptUsesStatusEffects(scriptName, scripts, new java.util.HashSet<>());
	}

	private static boolean tudursvehiclemod$scriptUsesStatusEffects(String scriptName, Map<String, HudScript> scripts, java.util.Set<String> visited) {
		String key = scriptName.toLowerCase(java.util.Locale.ROOT);
		if (!visited.add(key)) {
			return false;
		}
		HudScript script = scripts.get(key);
		if (script == null) {
			return false;
		}
		if (script.referencesStatusEffects()) {
			return true;
		}
		java.util.ArrayDeque<com.example.tudursvehiclemod.client.hud.HudCommand> commands = new java.util.ArrayDeque<>(script.commands());
		while (!commands.isEmpty()) {
			com.example.tudursvehiclemod.client.hud.HudCommand command = commands.poll();
			if (command instanceof com.example.tudursvehiclemod.client.hud.HudCommand.CallCommand call
					&& tudursvehiclemod$scriptUsesStatusEffects(call.scriptName(), scripts, visited)) {
				return true;
			}
			if (command instanceof com.example.tudursvehiclemod.client.hud.HudCommand.IfCommand ifCommand) {
				commands.addAll(ifCommand.body());
			}
		}
		return false;
	}

	/** The vehicle's status effects (entity.status), one line each at the top left of the screen: name and severity in its colour, "manual repair" when it won't repair itself, and a bar for a manual repair under way. Off with VehicleModConfig.showStatusEffectHud. */
	private static void tudursvehiclemod$renderStatusEffects(GuiGraphics context, Minecraft client, AbstractVehicleEntity vehicle) {
		if (!VehicleModClient.getConfig().showStatusEffectHud) {
			return;
		}
		int bits = vehicle.tudursvehiclemod$getStatusBits();
		if (bits == 0) {
			return;
		}
		// The top left corner, under the built-in HUD's speed (4, 4): HUD scripts mostly draw around the centre, and the chat is at the bottom left.
		int x = 4;
		int y = 16;
		int repairingBits = vehicle.tudursvehiclemod$getStatusRepairingBits();
		for (com.example.tudursvehiclemod.entity.status.StatusEffectType type : com.example.tudursvehiclemod.entity.status.StatusEffectType.values()) {
			int severity = com.example.tudursvehiclemod.entity.status.VehicleStatusEffects.severityFromBits(bits, type);
			if (severity == 0) {
				continue;
			}
			net.minecraft.network.chat.MutableComponent line = StatusEffectNotifications.describe(type, severity).copy()
					.withStyle(StatusEffectNotifications.severityColour(severity));
			if (com.example.tudursvehiclemod.entity.status.VehicleStatusEffects.isRepairingFromBits(repairingBits, type)) {
				line.append(Component.literal(" ")).append(Component.translatable("hud.tudursvehiclemod.status_repairing").withStyle(net.minecraft.ChatFormatting.GREEN));
			} else if (severity >= com.example.tudursvehiclemod.entity.status.VehicleStatusEffects.STOPPED_REPAIR_SEVERITY) {
				// Repaired only with the vehicle stopped (and never by itself).
				line.append(Component.literal(" ")).append(Component.translatable("hud.tudursvehiclemod.status_stop_repair").withStyle(net.minecraft.ChatFormatting.GRAY));
			} else if (com.example.tudursvehiclemod.entity.status.VehicleStatusEffects.needsManualRepairFromBits(bits, type)) {
				line.append(Component.literal(" ")).append(Component.translatable("hud.tudursvehiclemod.status_manual").withStyle(net.minecraft.ChatFormatting.GRAY));
			}
			context.drawString(client.font, line, x, y, 0xFFFFFFFF, true);
			y += 10;
		}
		if (repairingBits != 0) {
			// One bar for the timed repair under way, to its longest one (the others finish on the way, and leave the list).
			float progress = Math.max(0f, Math.min(1f, vehicle.tudursvehiclemod$getStatusRepairProgress()));
			int width = 60;
			context.fill(x, y + 1, x + width, y + 4, 0x80000000);
			context.fill(x, y + 1, x + Math.round(width * progress), y + 4, 0xFF55FF55);
		}
	}

	/** True if scriptName (or anything it Calls, recursively) already references mortar_distance/has_mortar_distance - HudScript's own referencesMortarDistance() already covers the whole file's own raw text (including inside If bodies), so this only needs to additionally walk Call chains into OTHER script files. Cycle-safe via visited. */
	private static boolean tudursvehiclemod$scriptUsesMortarDistance(String scriptName, Map<String, HudScript> scripts,
			java.util.Set<String> visited) {
		String key = scriptName.toLowerCase(java.util.Locale.ROOT);
		if (!visited.add(key)) {
			return false;
		}
		HudScript script = scripts.get(key);
		if (script == null) {
			return false;
		}
		if (script.referencesMortarDistance()) {
			return true;
		}
		for (com.example.tudursvehiclemod.client.hud.HudCommand command : script.commands()) {
			if (tudursvehiclemod$commandCallsScriptUsingMortarDistance(command, scripts, visited)) {
				return true;
			}
		}
		return false;
	}

	private static boolean tudursvehiclemod$commandCallsScriptUsingMortarDistance(
			com.example.tudursvehiclemod.client.hud.HudCommand command, Map<String, HudScript> scripts, java.util.Set<String> visited) {
		if (command instanceof com.example.tudursvehiclemod.client.hud.HudCommand.CallCommand call) {
			return tudursvehiclemod$scriptUsesMortarDistance(call.scriptName(), scripts, visited);
		}
		if (command instanceof com.example.tudursvehiclemod.client.hud.HudCommand.IfCommand ifCommand) {
			for (com.example.tudursvehiclemod.client.hud.HudCommand sub : ifCommand.body()) {
				if (tudursvehiclemod$commandCallsScriptUsingMortarDistance(sub, scripts, visited)) {
					return true;
				}
			}
		}
		return false;
	}

	/** The exact default shown whenever no HUD script (or anything it Calls) already handles DisplayMortarDistance itself - "Range: ---b" while not currently computable, matching mortar_distance_str's own doc, rather than hiding the line entirely. */
	private static void tudursvehiclemod$renderDefaultMortarDistance(GuiGraphics context, Minecraft client,
			Map<String, Double> variables, Map<String, String> stringVariables, int centerX, int centerY) {
		if (variables.getOrDefault("has_mortar_distance", 0.0) != 1.0) {
			return;
		}
		String text = "Range: " + stringVariables.getOrDefault("mortar_distance_str", "---b");
		context.drawString(client.font, text, centerX + 10, centerY + 10, 0xFFFFFFFF, true);
	}
}
