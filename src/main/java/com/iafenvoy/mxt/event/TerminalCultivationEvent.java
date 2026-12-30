package com.iafenvoy.mxt.event;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cultivation.RealmStage;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.neoforged.bus.api.Event;

/**
 * Read-only query on either side. The first finite positive limit wins in event priority order.
 */
public final class TerminalCultivationEvent extends Event {
    public final CultivationAttachment cultivation;
    public final Holder<Aura> aura;
    public final Holder<RealmStage> realm;
    public final FormulaContext context;
    private double limit;

    public TerminalCultivationEvent(CultivationAttachment cultivation, Holder<Aura> aura, Holder<RealmStage> realm, FormulaContext context) {
        this.cultivation = cultivation;
        this.aura = aura;
        this.realm = realm;
        this.context = context;
    }

    public double limit() {
        return this.limit;
    }

    public void offer(double value) {
        if (this.limit == 0 && Double.isFinite(value) && value > 0) this.limit = value;
    }
}
