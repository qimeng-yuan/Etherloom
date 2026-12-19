package com.etherloom.modules.lantern.network;

import com.etherloom.modules.lantern.domain.LanternGuiController;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record OpenLanternGuiPayload() {

    public static void encode(OpenLanternGuiPayload msg, FriendlyByteBuf buf) {
    }

    public static OpenLanternGuiPayload decode(FriendlyByteBuf buf) {
        return new OpenLanternGuiPayload();
    }

    public static void handle(OpenLanternGuiPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer serverPlayer = ctx.getSender();
            if (serverPlayer != null) {
                LanternGuiController.openFirstEquipped(serverPlayer);
            }
        });
        ctx.setPacketHandled(true);
    }
}
