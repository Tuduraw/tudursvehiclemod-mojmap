package com.example.tudursvehiclemod.command;

import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import com.example.tudursvehiclemod.entity.status.StatusEffectDifficulty;
import com.example.tudursvehiclemod.entity.status.StatusEffectSettings;
import com.example.tudursvehiclemod.entity.status.StatusEffectType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/** "/tvm statuseffects ..." (status effects - entity.status):
 * <ul>
 * <li>(nothing): the difficulty in play, and whether it is the world's own or the server config's.</li>
 * <li>world &lt;difficulty&gt;: gives this world its own difficulty (StatusEffectSettings.setWorldDifficulty() - its file in the world's data folder, with custom values to edit there).</li>
 * <li>world reset: removes the world's own settings - the server config's apply again.</li>
 * <li>reload: re-reads the world's own file after editing it by hand.</li>
 * <li>inflict &lt;type&gt; &lt;severity&gt;: gives the vehicle you're in that status effect (severity 0 removes it) - for trying them out.</li>
 * <li>clear: removes every status effect from the vehicle you're in.</li>
 * </ul>
 * Under /tvm, so operators only. */
final class StatusEffectCommand {

	private StatusEffectCommand() {
	}

	private static final SuggestionProvider<CommandSourceStack> DIFFICULTIES = (ctx, builder) -> SharedSuggestionProvider.suggest(
			java.util.Arrays.stream(StatusEffectDifficulty.values()).map(StatusEffectDifficulty::id), builder);
	private static final SuggestionProvider<CommandSourceStack> TYPES = (ctx, builder) -> SharedSuggestionProvider.suggest(
			java.util.Arrays.stream(StatusEffectType.values()).map(type -> type.id), builder);

	static LiteralArgumentBuilder<CommandSourceStack> build() {
		return Commands.literal("statuseffects")
				.executes(ctx -> show(ctx.getSource()))
				.then(Commands.literal("world")
						.then(Commands.literal("reset").executes(ctx -> resetWorld(ctx.getSource())))
						.then(Commands.argument("difficulty", StringArgumentType.word()).suggests(DIFFICULTIES)
								.executes(ctx -> setWorld(ctx.getSource(), StringArgumentType.getString(ctx, "difficulty")))))
				.then(Commands.literal("reload").executes(ctx -> reload(ctx.getSource())))
				.then(Commands.literal("inflict")
						.then(Commands.argument("type", StringArgumentType.word()).suggests(TYPES)
								.then(Commands.argument("severity", IntegerArgumentType.integer(0, StatusEffectType.MAX_SEVERITY))
										.executes(StatusEffectCommand::inflict))))
				.then(Commands.literal("clear").executes(ctx -> clear(ctx.getSource())));
	}

	private static int show(CommandSourceStack source) {
		String where = StatusEffectSettings.hasWorldSettings() ? "this world's own settings" : "the server config";
		source.sendSuccess(() -> Component.literal("[tvm] Status effects: difficulty " + StatusEffectSettings.difficulty().id() + " (" + where + ")"), false);
		return 1;
	}

	private static int setWorld(CommandSourceStack source, String name) {
		StatusEffectDifficulty difficulty = StatusEffectDifficulty.byId(name);
		if (difficulty == null) {
			source.sendFailure(Component.literal("[tvm] Unknown difficulty: " + name + " (casual, easy, normal, hard, realistic, custom)"));
			return 0;
		}
		java.nio.file.Path path = StatusEffectSettings.setWorldDifficulty(difficulty);
		if (path == null) {
			source.sendFailure(Component.literal("[tvm] The world's folder isn't known yet - try again in a moment."));
			return 0;
		}
		source.sendSuccess(() -> Component.literal("[tvm] This world's status effect difficulty is now " + difficulty.id() + " (" + path + ")"), true);
		return 1;
	}

	private static int resetWorld(CommandSourceStack source) {
		boolean had = StatusEffectSettings.resetWorld();
		source.sendSuccess(() -> Component.literal(had
				? "[tvm] This world's own status effect settings were removed: the server config's apply (" + StatusEffectSettings.difficulty().id() + ")"
				: "[tvm] This world has no settings of its own: the server config's apply (" + StatusEffectSettings.difficulty().id() + ")"), true);
		return 1;
	}

	private static int reload(CommandSourceStack source) {
		boolean has = StatusEffectSettings.reloadWorld();
		source.sendSuccess(() -> Component.literal("[tvm] Status effects: difficulty " + StatusEffectSettings.difficulty().id() + (has ? " (this world's own settings)" : " (the server config)")), true);
		return 1;
	}

	private static AbstractVehicleEntity vehicleOf(CommandSourceStack source) {
		Entity entity = source.getEntity();
		Entity vehicle = entity == null ? null : entity.getVehicle();
		if (vehicle instanceof AbstractVehicleEntity abstractVehicle) {
			return abstractVehicle;
		}
		source.sendFailure(Component.literal("[tvm] Get into a vehicle first."));
		return null;
	}

	private static int inflict(CommandContext<CommandSourceStack> ctx) {
		CommandSourceStack source = ctx.getSource();
		StatusEffectType type = StatusEffectType.byId(StringArgumentType.getString(ctx, "type"));
		if (type == null) {
			source.sendFailure(Component.literal("[tvm] Unknown status effect (fire, flooding, engine_failure, fuel_leak)"));
			return 0;
		}
		AbstractVehicleEntity vehicle = vehicleOf(source);
		if (vehicle == null) {
			return 0;
		}
		if (!type.appliesTo(vehicle)) {
			source.sendFailure(Component.literal("[tvm] This vehicle can't have " + type.id));
			return 0;
		}
		int severity = IntegerArgumentType.getInteger(ctx, "severity");
		vehicle.tudursvehiclemod$getStatusEffects().inflict(type, severity, true);
		return 1;
	}

	private static int clear(CommandSourceStack source) {
		AbstractVehicleEntity vehicle = vehicleOf(source);
		if (vehicle == null) {
			return 0;
		}
		vehicle.tudursvehiclemod$getStatusEffects().clearAll();
		source.sendSuccess(() -> Component.literal("[tvm] Status effects cleared."), false);
		return 1;
	}
}
