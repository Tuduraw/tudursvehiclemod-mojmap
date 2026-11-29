package com.example.tudursvehiclemod.network;

import com.example.tudursvehiclemod.VehicleMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client -> server: the status effect repair key - start repairing my vehicle's worst status effect, or stop the repair under way (entity.status.VehicleStatusEffects.requestManualRepair()). */
public record StatusRepairPayload() implements CustomPacketPayload {

	public static final CustomPacketPayload.Type<StatusRepairPayload> ID =
			new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(VehicleMod.MOD_ID, "status_repair"));

	public static final StreamCodec<RegistryFriendlyByteBuf, StatusRepairPayload> CODEC =
			StreamCodec.unit(new StatusRepairPayload());

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return ID;
	}
}
