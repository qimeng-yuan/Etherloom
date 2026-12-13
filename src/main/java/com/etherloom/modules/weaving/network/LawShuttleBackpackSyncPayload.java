package com.etherloom.modules.weaving.network;

import com.etherloom.core.ModConstants;
import com.etherloom.core.compat.SophisticatedBackpackCompat;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.ShuttleBackpackStockCache;
import com.etherloom.modules.weaving.WeavingItems;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C payload syncing server-resolved Sophisticated Backpack thread stock counts
 * to a client holding a backpack-linked {@code LawShuttleItem}.
 */
public record LawShuttleBackpackSyncPayload(
        int blankCount,
        int[] traitCounts
) implements CustomPacketPayload {

    public static final Type<LawShuttleBackpackSyncPayload> TYPE = new Type<>(ModConstants.id("law_shuttle_backpack_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LawShuttleBackpackSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public LawShuttleBackpackSyncPayload decode(RegistryFriendlyByteBuf buf) {
            int blank = buf.readVarInt();
            int len = buf.readVarInt();
            int clamped = Math.min(Math.max(len, 0), 64);
            int[] arr = new int[clamped];
            for (int i = 0; i < clamped; i++) {
                arr[i] = buf.readVarInt();
            }
            return new LawShuttleBackpackSyncPayload(blank, arr);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, LawShuttleBackpackSyncPayload payload) {
            buf.writeVarInt(payload.blankCount());
            int[] arr = payload.traitCounts();
            buf.writeVarInt(arr.length);
            for (int v : arr) {
                buf.writeVarInt(v);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(LawShuttleBackpackSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ShuttleBackpackStockCache.update(payload.blankCount(), payload.traitCounts()));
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
        PacketDistributor.sendToPlayer(player, new LawShuttleBackpackSyncPayload(blankCnt, counts));
    }
}
