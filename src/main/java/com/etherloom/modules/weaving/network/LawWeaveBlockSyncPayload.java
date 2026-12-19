package com.etherloom.modules.weaving.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Per-player S2C payload syncing a single block's woven LawTrait bitmask alongside its
 * server-filtered concealment state ({@code 0 = none, 1 = veiled visible, 2 = veiled hidden})
 * and the server's active {@code weaving_veil.affects_ops} flag.
 */
public record LawWeaveBlockSyncPayload(
        BlockPos pos,
        int traitMask,
        byte veilState,
        boolean veilAffectsOps
) implements CustomPacketPayload {

    public static final Type<LawWeaveBlockSyncPayload> TYPE = new Type<>(ModConstants.id("law_weave_block_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LawWeaveBlockSyncPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, LawWeaveBlockSyncPayload::pos,
            ByteBufCodecs.VAR_INT, LawWeaveBlockSyncPayload::traitMask,
            ByteBufCodecs.BYTE, LawWeaveBlockSyncPayload::veilState,
            ByteBufCodecs.BOOL, LawWeaveBlockSyncPayload::veilAffectsOps,
            LawWeaveBlockSyncPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(LawWeaveBlockSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> LanternClientHandlers.handleLawWeaveBlockSync(payload));
    }
}
