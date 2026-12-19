package com.etherloom.modules.lantern.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;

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

    public boolean isValid() {
        return !effects.isEmpty() && burnTicks > 0;
    }
}
