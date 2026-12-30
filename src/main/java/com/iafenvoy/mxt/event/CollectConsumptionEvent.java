package com.iafenvoy.mxt.event;

import com.iafenvoy.mxt.api.OngoingConsumption.Quote;
import com.iafenvoy.mxt.api.OngoingConsumption.Rate;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Append recurring prices only. Listeners must not settle costs or recursively query the entity.
 */
public final class CollectConsumptionEvent extends LivingEvent {
    private final List<Rate> rates = new ArrayList<>();
    private boolean complete = true;

    public CollectConsumptionEvent(LivingEntity entity) {
        super(entity);
    }

    public void add(Rate rate) {
        if (rate.amount() > 0) this.rates.add(rate);
    }

    public void incomplete() {
        this.complete = false;
    }

    public Quote snapshot() {
        return new Quote(this.rates, this.complete);
    }
}
