package com.iafenvoy.mxt.data.action.builtin.entity;

import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.iafenvoy.mxt.runtime.shield.ShieldService;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.iafenvoy.saturn.data.cost.Cost;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.NonNull;

import java.util.List;

public record RepairShieldAction(Holder<EnergyShield> shield, NumberProvider amount,
                                 List<Cost> costs) implements EntityAction {
    public static final MapCodec<RepairShieldAction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            EnergyShield.CODEC.fieldOf("shield").forGetter(RepairShieldAction::shield),
            NumberProvider.CODEC.fieldOf("amount").forGetter(RepairShieldAction::amount),
            Cost.LIST_CODEC.optionalFieldOf("costs", List.of()).forGetter(RepairShieldAction::costs)
    ).apply(i, RepairShieldAction::new));

    @Override
    public void execute(@NonNull EntityActionContext context) {
        if (context.entity() instanceof LivingEntity actor)
            ShieldService.repair(actor, context.position(), this.shield, this.amount, this.costs, context.formula());
    }

    @Override
    public @NonNull MapCodec<RepairShieldAction> codec() {
        return CODEC;
    }
}
