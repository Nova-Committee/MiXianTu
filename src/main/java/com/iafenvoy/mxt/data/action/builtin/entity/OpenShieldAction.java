package com.iafenvoy.mxt.data.action.builtin.entity;

import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.iafenvoy.mxt.runtime.shield.ShieldService;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import org.jspecify.annotations.NonNull;

public record OpenShieldAction(Holder<EnergyShield> shield) implements EntityAction {
    public static final MapCodec<OpenShieldAction> CODEC = EnergyShield.CODEC.fieldOf("shield").xmap(OpenShieldAction::new, OpenShieldAction::shield);

    @Override
    public void execute(@NonNull EntityActionContext context) {
        ShieldService.open(context.entity(), context.position(), this.shield);
    }

    @Override
    public @NonNull MapCodec<OpenShieldAction> codec() {
        return CODEC;
    }
}
