package com.iafenvoy.mxt.event;

import com.iafenvoy.mxt.data.cultivation.Technique;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

import java.util.List;
import java.util.Optional;

/**
 * Server veto before a focus switch or a Saturn ability use backed by one or more learned techniques.
 */
public final class TechniqueActivationEvent extends LivingEvent implements ICancellableEvent {
    private final List<Holder<Technique>> techniques;
    private final Optional<Holder<Ability>> ability;
    private final FormulaContext context;

    public TechniqueActivationEvent(LivingEntity entity, List<Holder<Technique>> techniques, Optional<Holder<Ability>> ability, FormulaContext context) {
        super(entity);
        this.techniques = List.copyOf(techniques);
        this.ability = ability;
        this.context = context;
    }

    public List<Holder<Technique>> getTechniques() {
        return this.techniques;
    }

    /**
     * Empty for a focus switch.
     */
    public Optional<Holder<Ability>> getAbility() {
        return this.ability;
    }

    public FormulaContext getContext() {
        return this.context;
    }
}
