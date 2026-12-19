package com.etherloom.modules.lantern.network;

import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record PedestalGuiSyncPayload(
        boolean openIfClosed,
        BlockPos pedestalPos,
        ItemStack mountedLantern,
        ItemStack socketedCore,
        boolean redstonePaused,
        boolean showRange,
        String feedbackKey
) {

    public static void encode(PedestalGuiSyncPayload val, FriendlyByteBuf buf) {
        buf.writeBoolean(val.openIfClosed());
        buf.writeBlockPos(val.pedestalPos());
        buf.writeItem(val.mountedLantern() == null ? ItemStack.EMPTY : val.mountedLantern());
        buf.writeItem(val.socketedCore() == null ? ItemStack.EMPTY : val.socketedCore());
        buf.writeBoolean(val.redstonePaused());
        buf.writeBoolean(val.showRange());
        buf.writeUtf(val.feedbackKey() == null ? "" : val.feedbackKey(), 256);
    }

    public static PedestalGuiSyncPayload decode(FriendlyByteBuf buf) {
        return new PedestalGuiSyncPayload(
                buf.readBoolean(),
                buf.readBlockPos(),
                buf.readItem(),
                buf.readItem(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readUtf(256)
        );
    }

    public static void handle(PedestalGuiSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LanternClientHandlers.handlePedestalGuiSync(payload)));
        ctx.setPacketHandled(true);
    }
}
