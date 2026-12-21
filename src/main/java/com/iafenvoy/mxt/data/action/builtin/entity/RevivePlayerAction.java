package com.iafenvoy.mxt.data.action.builtin.entity;

import com.iafenvoy.mxt.compat.playerrevive.PlayerReviveCompat;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.mojang.serialization.MapCodec;
import org.jspecify.annotations.NonNull;

public record RevivePlayerAction() implements EntityAction {
    public static final MapCodec<RevivePlayerAction> CODEC = MapCodec.unit(RevivePlayerAction::new);

    @Override
    public void execute(@NonNull EntityActionContext context) {
        PlayerReviveCompat.revive(context.entity());
    }

    @Override
    public @NonNull MapCodec<RevivePlayerAction> codec() {
        return CODEC;
    }
}
