package com.example.tudursvehiclemod.network;

import com.example.tudursvehiclemod.VehicleMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server -> client: something happened to a status effect of the vehicle this player is in (entity.status.VehicleStatusEffects.Event, by ordinal): one was caused, got worse or was repaired - shown in chat unless the client config turns that off - or an answer to the repair key, on the action bar. effect: StatusEffectType ordinal (-1: none); severity, value and extra: per event (see VehicleStatusEffects.Event); item: the repair item's id. */
public record StatusEffectEventPayload(int event, int effect, int severity, int value, int extra, String item) implements CustomPacketPayload {

	public static final CustomPacketPayload.Type<StatusEffectEventPayload> ID =
			new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(VehicleMod.MOD_ID, "status_effect_event"));

	public static final StreamCodec<RegistryFriendlyByteBuf, StatusEffectEventPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, StatusEffectEventPayload::event,
			ByteBufCodecs.VAR_INT, StatusEffectEventPayload::effect,
			ByteBufCodecs.VAR_INT, StatusEffectEventPayload::severity,
			ByteBufCodecs.VAR_INT, StatusEffectEventPayload::value,
			ByteBufCodecs.VAR_INT, StatusEffectEventPayload::extra,
			ByteBufCodecs.STRING_UTF8, StatusEffectEventPayload::item,
			StatusEffectEventPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return ID;
	}
}
