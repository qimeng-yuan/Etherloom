package com.etherloom.modules.lantern.network;

import com.etherloom.modules.lantern.domain.LanternGuiController;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record ToggleLanternPayload() {

    public static void encode(ToggleLanternPayload msg, FriendlyByteBuf buf) {
    }

    public static ToggleLanternPayload decode(FriendlyByteBuf buf) {
        return new ToggleLanternPayload();
    }

    public static void handle(ToggleLanternPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer serverPlayer = ctx.getSender();
            if (serverPlayer != null) {
                LanternGuiController.toggleEquippedLanterns(serverPlayer);
            }
        });
        ctx.setPacketHandled(true);
    }
}
