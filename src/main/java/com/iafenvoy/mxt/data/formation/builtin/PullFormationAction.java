package com.iafenvoy.mxt.data.formation.builtin;

import com.iafenvoy.mxt.data.formation.FormationActionType;
import com.iafenvoy.mxt.data.formation.FormationIntervals;
import com.iafenvoy.mxt.runtime.formation.FormationActionContext;
import com.iafenvoy.mxt.runtime.formation.FormationProtection;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.runtime.movement.SafeMovement;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public record PullFormationAction(NumberProvider distance, EntityCondition condition, boolean requireGround,
                                  int intervalTicks,
                                  FormationIntervals.Origin intervalOrigin) implements FormationActionType {
    public static final MapCodec<PullFormationAction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            NumberProvider.CODEC.fieldOf("distance").forGetter(PullFormationAction::distance),
            EntityCondition.optionalCodec("condition").forGetter(PullFormationAction::condition),
            Codec.BOOL.optionalFieldOf("require_ground", false).forGetter(PullFormationAction::requireGround),
            FormationIntervals.CODEC.optionalFieldOf("interval_ticks", FormationIntervals.PERIOD).forGetter(PullFormationAction::intervalTicks),
            FormationIntervals.Origin.CODEC.optionalFieldOf("interval_origin", FormationIntervals.Origin.WORLD).forGetter(PullFormationAction::intervalOrigin)
    ).apply(i, PullFormationAction::new));

    @Override
    public MapCodec<PullFormationAction> codec() {
        return CODEC;
    }

    @Override
    public void interval(FormationActionContext context) {
        Entity entity = context.entity();
        if (entity == null || !this.condition.test(entity, context.entityContext())) return;
        Vec3 toward = context.carrier().center().subtract(entity.position());
        double amount = Math.min(this.distance.evaluate(context.formula()), toward.length());
        if (Double.isFinite(amount) && amount > 0.0D) {
            Entity owner = context.carrier().owners().primaryEntity(context.level());
            SafeMovement.move(entity, toward.normalize().scale(amount), true, this.requireGround, pos -> !FormationProtection.prevented(context.level(), FormationProtection.Action.ENTITY_INTERACT, pos, owner == null ? null : owner.getUUID()));
        }
    }
}
