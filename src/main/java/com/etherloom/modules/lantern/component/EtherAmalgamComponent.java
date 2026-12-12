package com.etherloom.modules.lantern.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;

/**
 * Data Component attached to {@code EtherAmalgamItem} recording the exact set of
 * base fuel effects synthesized into this amalgam and its total burn duration.
 */
public record EtherAmalgamComponent(
        List<String> effects,
        int burnTicks
) {
    public static final EtherAmalgamComponent EMPTY = new EtherAmalgamComponent(List.of(), 0);

    public EtherAmalgamComponent {
        effects = LanternFuelComponent.normalizeEffects(effects);
        burnTicks = Math.max(0, burnTicks);
    }

    public static final Codec<EtherAmalgamComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.listOf().fieldOf("effects").forGetter(EtherAmalgamComponent::effects),
            Codec.INT.fieldOf("burn_ticks").forGetter(EtherAmalgamComponent::burnTicks)
    ).apply(instance, EtherAmalgamComponent::new));

    public static final StreamCodec<ByteBuf, EtherAmalgamComponent> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), EtherAmalgamComponent::effects,
            ByteBufCodecs.VAR_INT, EtherAmalgamComponent::burnTicks,
            EtherAmalgamComponent::new
    );

    public boolean isValid() {
        return !effects.isEmpty() && burnTicks > 0;
    }
}
