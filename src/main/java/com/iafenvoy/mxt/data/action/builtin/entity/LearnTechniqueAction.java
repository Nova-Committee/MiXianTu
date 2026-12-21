package com.iafenvoy.mxt.data.action.builtin.entity;

import com.iafenvoy.mxt.data.cultivation.Technique;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.cultivation.TechniqueService;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.iafenvoy.saturn.util.formula.FormulaContexts;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.NonNull;

public record LearnTechniqueAction(Holder<Technique> technique) implements EntityAction {
    public static final MapCodec<LearnTechniqueAction> CODEC = Technique.CODEC.fieldOf("technique")
            .xmap(LearnTechniqueAction::new, LearnTechniqueAction::technique);

    @Override
    public void execute(@NonNull EntityActionContext ctx) {
        if (!(ctx.entity() instanceof LivingEntity living) || living.level().isClientSide()) return;
        TechniqueService.learn(living, living.getData(MxtAttachments.TECHNIQUE), this.technique,
                FormulaContexts.forEntity(living, ctx.formula()));
    }

    @Override
    public @NonNull MapCodec<LearnTechniqueAction> codec() {
        return CODEC;
    }
}
