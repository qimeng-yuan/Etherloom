package com.etherloom.modules.weaving.network;

import com.etherloom.core.compat.SophisticatedBackpackCompat;
import com.etherloom.modules.lantern.network.LanternNetwork;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.ShuttleBackpackStockCache;
import com.etherloom.modules.weaving.WeavingItems;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record LawShuttleBackpackSyncPayload(
        int blankCount,
        int[] traitCounts
) {

    public static void encode(LawShuttleBackpackSyncPayload payload, FriendlyByteBuf buf) {
        buf.writeVarInt(payload.blankCount());
        int[] arr = payload.traitCounts();
        buf.writeVarInt(arr.length);
        for (int v : arr) {
            buf.writeVarInt(v);
        }
    }

    public static LawShuttleBackpackSyncPayload decode(FriendlyByteBuf buf) {
        int blank = buf.readVarInt();
        int len = buf.readVarInt();
        int clamped = Math.min(Math.max(len, 0), 64);
        int[] arr = new int[clamped];
        for (int i = 0; i < clamped; i++) {
            arr[i] = buf.readVarInt();
        }
        return new LawShuttleBackpackSyncPayload(blank, arr);
    }

    public static void handle(LawShuttleBackpackSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ShuttleBackpackStockCache.update(payload.blankCount(), payload.traitCounts())));
        ctx.setPacketHandled(true);
    }

    public static void sendTo(ServerPlayer player) {
        if (!SophisticatedBackpackCompat.isLoaded()) {
            return;
        }
        Item blank = WeavingItems.BLANK_LAW_THREAD.get();
        int blankCnt = SophisticatedBackpackCompat.countMatching(player, s -> s.is(blank));
        LawTrait[] traits = LawTrait.values();
        int[] counts = new int[traits.length];
        for (int i = 0; i < traits.length; i++) {
            Item tItem = traits[i].threadItem();
            counts[i] = SophisticatedBackpackCompat.countMatching(player, s -> s.is(tItem));
        }
        LanternNetwork.sendToPlayer(player, new LawShuttleBackpackSyncPayload(blankCnt, counts));
    }
}
