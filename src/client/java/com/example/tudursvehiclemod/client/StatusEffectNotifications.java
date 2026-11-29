package com.example.tudursvehiclemod.client;

import com.example.tudursvehiclemod.entity.status.StatusEffectType;
import com.example.tudursvehiclemod.entity.status.VehicleStatusEffects;
import com.example.tudursvehiclemod.network.StatusEffectEventPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Shows what the server tells about the vehicle's status effects (StatusEffectEventPayload): a status effect caused, worsened or repaired in chat (unless VehicleModConfig.statusEffectChatNotification is off), the answers to the repair key above the hotbar. */
public final class StatusEffectNotifications {

	private StatusEffectNotifications() {
	}

	/** The colour a severity is shown in: yellow, gold, red. */
	public static ChatFormatting severityColour(int severity) {
		return severity >= 3 ? ChatFormatting.RED : severity == 2 ? ChatFormatting.GOLD : ChatFormatting.YELLOW;
	}

	/** "Fire (Serious)" - the effect's name with its severity (just the name for one with a fixed severity, such as a belly landing). */
	public static Component describe(StatusEffectType type, int severity) {
		if (type.fixedSeverity() > 0) {
			return Component.translatable(type.langKey());
		}
		return Component.translatable("status.tudursvehiclemod.with_severity", Component.translatable(type.langKey()),
				Component.translatable("status.tudursvehiclemod.severity." + Math.max(1, Math.min(3, severity))));
	}

	public static void show(Minecraft client, StatusEffectEventPayload payload) {
		if (client.player == null) {
			return;
		}
		VehicleStatusEffects.Event[] events = VehicleStatusEffects.Event.values();
		if (payload.event() < 0 || payload.event() >= events.length) {
			return;
		}
		VehicleStatusEffects.Event event = events[payload.event()];
		StatusEffectType[] types = StatusEffectType.values();
		StatusEffectType type = payload.effect() >= 0 && payload.effect() < types.length ? types[payload.effect()] : null;
		Component name = type == null ? Component.empty() : describe(type, payload.severity()).copy().withStyle(severityColour(payload.severity()));
		switch (event) {
			case INFLICTED, WORSENED, AUTO_REPAIRED, REPAIRED -> {
				if (!VehicleModClient.getConfig().statusEffectChatNotification) {
					return;
				}
				String key = "status.tudursvehiclemod.event." + event.name().toLowerCase(java.util.Locale.ROOT);
				client.player.displayClientMessage(Component.translatable(key, name), false);
			}
			case REPAIR_STARTED -> {
				net.minecraft.network.chat.MutableComponent message = Component.translatable("status.tudursvehiclemod.repair.started", payload.extra(), payload.value());
				if ((payload.severity() & VehicleStatusEffects.REPAIR_FLAG_HOLD_STILL) != 0) {
					message.append(Component.translatable("status.tudursvehiclemod.repair.suffix.hold_still"));
				}
				client.player.displayClientMessage(appendLeftOut(message, payload.severity()), true);
			}
			case REPAIR_DONE -> {
				net.minecraft.network.chat.MutableComponent message = Component.translatable("status.tudursvehiclemod.repair.done", payload.value());
				if (payload.extra() > 0) {
					message.append(Component.translatable("status.tudursvehiclemod.repair.suffix.items", itemName(payload.item()), payload.extra()));
				}
				client.player.displayClientMessage(appendLeftOut(message, payload.severity()), true);
			}
			case REPAIR_CANCELLED -> client.player.displayClientMessage(Component.translatable("status.tudursvehiclemod.repair.cancelled"), true);
			case REPAIR_MOVED -> client.player.displayClientMessage(Component.translatable("status.tudursvehiclemod.repair.moved", name), true);
			case REPAIR_NOT_STILL -> client.player.displayClientMessage(Component.translatable("status.tudursvehiclemod.repair.not_still"), true);
			case REPAIR_NOTHING -> client.player.displayClientMessage(Component.translatable("status.tudursvehiclemod.repair.nothing"), true);
			case REPAIR_NO_ITEM -> client.player.displayClientMessage(Component.translatable("status.tudursvehiclemod.repair.no_item", itemName(payload.item()), payload.value()), true);
		}
	}

	/** What a repair left out (VehicleStatusEffects.REPAIR_FLAG_LEFT_*), after its message. */
	private static net.minecraft.network.chat.MutableComponent appendLeftOut(net.minecraft.network.chat.MutableComponent message, int flags) {
		if ((flags & VehicleStatusEffects.REPAIR_FLAG_LEFT_MOVING) != 0) {
			message.append(Component.translatable("status.tudursvehiclemod.repair.suffix.left_moving"));
		}
		if ((flags & VehicleStatusEffects.REPAIR_FLAG_LEFT_NO_ITEM) != 0) {
			message.append(Component.translatable("status.tudursvehiclemod.repair.suffix.left_no_item"));
		}
		return message;
	}

	/** The repair item's name, from its id. */
	private static Component itemName(String itemId) {
		Identifier id = Identifier.tryParse(itemId);
		return id == null ? Component.literal(itemId)
				: BuiltInRegistries.ITEM.getOptional(id).map(found -> found.getDefaultInstance().getHoverName()).orElse(Component.literal(itemId));
	}
}
