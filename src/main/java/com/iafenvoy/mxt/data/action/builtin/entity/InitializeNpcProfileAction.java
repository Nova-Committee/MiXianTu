package com.iafenvoy.mxt.data.action.builtin.entity;

import com.iafenvoy.mxt.compat.npco.NpcoIntegration;
import com.iafenvoy.mxt.data.npc.NpcProfile;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import org.jspecify.annotations.NonNull;

public record InitializeNpcProfileAction(Holder<NpcProfile> profile) implements EntityAction {
    public static final MapCodec<InitializeNpcProfileAction> CODEC = NpcProfile.CODEC.fieldOf("profile").xmap(InitializeNpcProfileAction::new, InitializeNpcProfileAction::profile);

    @Override
    public void execute(@NonNull EntityActionContext context) {
        NpcoIntegration.initialize(context.entity(), this.profile);
    }

    @Override
    public @NonNull MapCodec<InitializeNpcProfileAction> codec() {
        return CODEC;
    }
}
