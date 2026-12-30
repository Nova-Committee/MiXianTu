package com.iafenvoy.mxt.data.formation.builtin;

import com.iafenvoy.mxt.data.formation.FormationActionType;
import com.iafenvoy.mxt.data.formation.FormationIntervals;
import com.iafenvoy.mxt.runtime.formation.FormationActionContext;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.NonNull;

import java.util.Locale;
import java.util.Optional;

public record EntityTriggerFormationAction(Phase phase, EntityCondition condition, EntityAction action, int minAge,
                                           int interval, int cooldown, int maxTriggers, boolean firstTarget,
                                           Optional<FormationIntervals.Origin> origin) implements FormationActionType {

    public static final MapCodec<EntityTriggerFormationAction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Phase.CODEC.fieldOf("phase").forGetter(EntityTriggerFormationAction::phase),
            EntityCondition.optionalCodec("condition").forGetter(EntityTriggerFormationAction::condition),
            EntityAction.CODEC.fieldOf("action").forGetter(EntityTriggerFormationAction::action),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("min_age", 0).forGetter(EntityTriggerFormationAction::minAge),
            FormationIntervals.CODEC.optionalFieldOf("interval_ticks", FormationIntervals.PERIOD).forGetter(EntityTriggerFormationAction::interval),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("target_cooldown", 0).forGetter(EntityTriggerFormationAction::cooldown),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("max_triggers", 0).forGetter(EntityTriggerFormationAction::maxTriggers),
            Codec.BOOL.optionalFieldOf("first_target", false).forGetter(EntityTriggerFormationAction::firstTarget),
            FormationIntervals.Origin.CODEC.optionalFieldOf("interval_origin").forGetter(EntityTriggerFormationAction::origin)
    ).apply(i, EntityTriggerFormationAction::new));

    public enum Phase implements StringRepresentable {
        ENTER, LEAVE, INTERVAL;

        private static final Codec<Phase> CODEC = StringRepresentable.fromEnum(Phase::values);

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    @Override
    public MapCodec<EntityTriggerFormationAction> codec() {
        return CODEC;
    }

    @Override
    public void activate(FormationActionContext context) {
        if (this.phase == Phase.ENTER) this.run(context);
    }

    @Override
    public int intervalTicks() {
        return this.legacy() ? FormationIntervals.TICK : this.interval;
    }

    private boolean legacy() {
        return this.origin.isEmpty() && this.interval % FormationIntervals.TICK == 0;
    }

    @Override
    public FormationIntervals.Origin intervalOrigin() {
        return this.origin.orElse(this.legacy() ? FormationIntervals.Origin.WORLD : FormationIntervals.Origin.ACTIVATION);
    }

    @Override
    public boolean intervalDue(long time, long start) {
        return this.phase == Phase.INTERVAL && FormationActionType.super.intervalDue(time, start);
    }

    @Override
    public long nextInterval(long time, long start) {
        return this.phase == Phase.INTERVAL ? FormationActionType.super.nextInterval(time, start) : Long.MAX_VALUE;
    }

    @Override
    public void interval(FormationActionContext context) {
        long age = context.age() - this.minAge;
        if (this.phase == Phase.INTERVAL && age >= 0L && (!this.legacy() || age % this.interval < FormationIntervals.TICK))
            this.run(context);
    }

    @Override
    public void inactivate(FormationActionContext context) {
        if (this.phase == Phase.LEAVE) this.run(context);
    }

    private void run(FormationActionContext context) {
        Entity entity = context.entity();
        if (entity == null || context.age() < this.minAge) return;
        EntityActionContext actionContext = context.entityContext();
        if (this.condition.test(entity, actionContext) && context.claimEntityTrigger(this, this.cooldown, this.maxTriggers, this.firstTarget))
            this.action.execute(actionContext);
    }
}
