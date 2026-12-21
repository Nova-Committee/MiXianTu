package com.iafenvoy.mxt.data.condition.builtin.entity;

import com.iafenvoy.mxt.compat.playerrevive.PlayerReviveCompat;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.data.context.condition.EntityConditionContext;
import com.mojang.serialization.MapCodec;
import org.jspecify.annotations.NonNull;

public record PlayerDownedCondition() implements EntityCondition {
    public static final MapCodec<PlayerDownedCondition> CODEC = MapCodec.unit(PlayerDownedCondition::new);

    @Override
    public boolean test(@NonNull EntityConditionContext context) {
        return PlayerReviveCompat.isDowned(context.entity());
    }

    @Override
    public @NonNull MapCodec<PlayerDownedCondition> codec() {
        return CODEC;
    }
}
