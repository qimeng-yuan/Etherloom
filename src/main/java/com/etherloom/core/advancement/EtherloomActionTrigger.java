package com.etherloom.core.advancement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/**
 * Reusable string-keyed custom criterion trigger ({@code etherloom:action}) for gameplay
 * milestones that cannot be represented solely by vanilla inventory predicates.
 */
public final class EtherloomActionTrigger extends SimpleCriterionTrigger<EtherloomActionTrigger.TriggerInstance> {

    @Override
    public Codec<TriggerInstance> codec() {
        return TriggerInstance.CODEC;
    }

    public void trigger(ServerPlayer player, String action) {
        if (player != null && action != null && !action.isEmpty()) {
            this.trigger(player, instance -> instance.matches(action));
        }
    }

    public record TriggerInstance(
            Optional<ContextAwarePredicate> player,
            String action
    ) implements SimpleCriterionTrigger.SimpleInstance {

        public static final Codec<TriggerInstance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(TriggerInstance::player),
                Codec.STRING.fieldOf("action").forGetter(TriggerInstance::action)
        ).apply(instance, TriggerInstance::new));

        public boolean matches(String incomingAction) {
            return this.action.equals(incomingAction);
        }
    }
}
