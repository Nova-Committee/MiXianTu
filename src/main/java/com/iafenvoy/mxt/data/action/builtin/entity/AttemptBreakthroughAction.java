package com.iafenvoy.mxt.data.action.builtin.entity;

import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.cultivation.CultivationService;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.util.formula.FormulaContexts;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.NonNull;

public record AttemptBreakthroughAction(Holder<Aura> aura) implements EntityAction {
    public static final MapCodec<AttemptBreakthroughAction> CODEC = Aura.CODEC.fieldOf("aura")
            .xmap(AttemptBreakthroughAction::new, AttemptBreakthroughAction::aura);

    @Override
    public void execute(@NonNull EntityActionContext ctx) {
        if (!(ctx.entity() instanceof LivingEntity living) || living.level().isClientSide()) return;
        CultivationService.attempt(living, living.getData(MxtAttachments.CULTIVATION),
                living.getData(SaturnAttachments.RESOURCE_HOLDER), this.aura,
                FormulaContexts.forEntity(living, ctx.formula()), () -> true);
    }

    @Override
    public @NonNull MapCodec<AttemptBreakthroughAction> codec() {
        return CODEC;
    }
}
