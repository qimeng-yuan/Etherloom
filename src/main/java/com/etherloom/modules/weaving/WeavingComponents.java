package com.etherloom.modules.weaving;

import com.etherloom.core.ModConstants;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

/**
 * Registers NeoForge chunk {@link AttachmentType}s and item {@link DataComponentType}s
 * for the Law Weaving module.
 */
public final class WeavingComponents {

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ModConstants.MOD_ID);

    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ModConstants.MOD_ID);

    public static final Supplier<AttachmentType<ChunkLawWeaveData>> CHUNK_LAW_WEAVE =
            ATTACHMENTS.register("chunk_law_weave", () -> AttachmentType.builder(ChunkLawWeaveData::new)
                    .serialize(ChunkLawWeaveData.CODEC)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ShuttleConfig>> SHUTTLE_CONFIG =
            DATA_COMPONENTS.registerComponentType("law_shuttle_config", builder -> builder
                    .persistent(ShuttleConfig.CODEC)
                    .networkSynchronized(ShuttleConfig.STREAM_CODEC)
            );

    private WeavingComponents() {
    }

    public static void register(IEventBus modEventBus) {
        ATTACHMENTS.register(modEventBus);
        DATA_COMPONENTS.register(modEventBus);
    }

    /**
     * Mode &amp; tuning settings persisted directly on each {@link LawShuttleItem}.
     */
    public record ShuttleConfig(
            int mode,
            String selectedTraitId,
            boolean areaBrush3x3,
            boolean showOverlay
    ) {
        public static final int MODE_WEAVE = 0;
        public static final int MODE_EXTRACT = 1;
        public static final int MODE_STRIP = 2;

        public static final ShuttleConfig DEFAULT = new ShuttleConfig(MODE_WEAVE, LawTrait.BOUNCY.id(), false, true);

        public static final Codec<ShuttleConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("mode", MODE_WEAVE).forGetter(ShuttleConfig::mode),
                Codec.STRING.optionalFieldOf("selected_trait", LawTrait.BOUNCY.id()).forGetter(ShuttleConfig::selectedTraitId),
                Codec.BOOL.optionalFieldOf("area_brush", false).forGetter(ShuttleConfig::areaBrush3x3),
                Codec.BOOL.optionalFieldOf("show_overlay", true).forGetter(ShuttleConfig::showOverlay)
        ).apply(instance, ShuttleConfig::new));

        public static final StreamCodec<ByteBuf, ShuttleConfig> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public ShuttleConfig decode(ByteBuf buf) {
                FriendlyByteBuf fbuf = new FriendlyByteBuf(buf);
                int m = fbuf.readVarInt();
                String trait = fbuf.readUtf(32);
                boolean brush = fbuf.readBoolean();
                boolean overlay = fbuf.readBoolean();
                return new ShuttleConfig(m, trait, brush, overlay);
            }

            @Override
            public void encode(ByteBuf buf, ShuttleConfig val) {
                FriendlyByteBuf fbuf = new FriendlyByteBuf(buf);
                fbuf.writeVarInt(val.mode());
                fbuf.writeUtf(val.selectedTraitId(), 32);
                fbuf.writeBoolean(val.areaBrush3x3());
                fbuf.writeBoolean(val.showOverlay());
            }
        };

        public ShuttleConfig {
            mode = (mode >= 0 && mode <= 2) ? mode : MODE_WEAVE;
            selectedTraitId = LawTrait.byId(selectedTraitId) != null ? selectedTraitId : LawTrait.BOUNCY.id();
        }

        public LawTrait selectedTrait() {
            LawTrait t = LawTrait.byId(selectedTraitId);
            return t != null ? t : LawTrait.BOUNCY;
        }

        public ShuttleConfig withMode(int newMode) {
            return new ShuttleConfig(newMode, selectedTraitId, areaBrush3x3, showOverlay);
        }

        public ShuttleConfig withSelectedTrait(String newTraitId) {
            return new ShuttleConfig(mode, newTraitId, areaBrush3x3, showOverlay);
        }

        public ShuttleConfig withAreaBrush(boolean brush) {
            return new ShuttleConfig(mode, selectedTraitId, brush, showOverlay);
        }

        public ShuttleConfig withShowOverlay(boolean overlay) {
            return new ShuttleConfig(mode, selectedTraitId, areaBrush3x3, overlay);
        }
    }
}
