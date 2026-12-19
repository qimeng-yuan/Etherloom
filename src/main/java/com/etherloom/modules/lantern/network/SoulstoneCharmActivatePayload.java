package com.etherloom.modules.lantern.network;

import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record SoulstoneCharmActivatePayload(ItemStack charmStack) {

    public static void encode(SoulstoneCharmActivatePayload msg, FriendlyByteBuf buf) {
        buf.writeItem(msg.charmStack() == null ? ItemStack.EMPTY : msg.charmStack());
    }

    public static SoulstoneCharmActivatePayload decode(FriendlyByteBuf buf) {
        return new SoulstoneCharmActivatePayload(buf.readItem());
    }

    public static void handle(SoulstoneCharmActivatePayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LanternClientHandlers.handleSoulstoneCharmActivate(payload)));
        ctx.setPacketHandled(true);
    }
}
