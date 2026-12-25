package com.iafenvoy.mxt.data.formation.builtin;

import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.formation.FormationActionType;
import com.iafenvoy.mxt.data.formation.FormationIntervals;
import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.iafenvoy.mxt.runtime.formation.FormationActionContext;
import com.iafenvoy.mxt.runtime.shield.ShieldService;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

public record ShieldFormationAction(Holder<EnergyShield> shield, Holder<Aura> aura,
                                    NumberProvider repair) implements FormationActionType {
    public static final MapCodec<ShieldFormationAction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            EnergyShield.CODEC.fieldOf("shield").forGetter(ShieldFormationAction::shield),
            Aura.CODEC.fieldOf("aura").forGetter(ShieldFormationAction::aura),
            NumberProvider.CODEC.fieldOf("repair").forGetter(ShieldFormationAction::repair)
    ).apply(i, ShieldFormationAction::new));

    @Override
    public MapCodec<ShieldFormationAction> codec() {
        return CODEC;
    }

    @Override
    public void activate(FormationActionContext context) {
        if (context.perEntity() || this.shield.value().follow()) return;
        context.carrier().owner().ifPresent(owner -> ShieldService.openFixed(context.level(), this.id(context), owner,
                context.carrier().center(), this.shield, this.expiry(context)));
    }

    @Override
    public boolean drawsUpkeepAura() {
        return true;
    }

    @Override
    public void tick(FormationActionContext context) {
        if (context.perEntity() || this.shield.value().follow()) return;
        double supplied = context.upkeepSupply().getOrDefault(this.aura, 0.0D);
        double amount = supplied > 0 ? this.repair.evaluate(context.formula().with("absorbed_aura", supplied)) : 0;
        int repair = Double.isFinite(amount) && amount > 0 ? (int) Math.min(Integer.MAX_VALUE, Math.round(amount)) : 0;
        ShieldService.maintainFixed(context.level(), this.id(context), repair, this.expiry(context));
    }

    @Override
    public void inactivate(FormationActionContext context) {
        if (!context.perEntity()) ShieldService.close(context.level(), this.id(context));
    }

    private UUID id(FormationActionContext context) {
        String key = "mxt:formation_shield/" + context.controller().asLong() + "/"
                + this.shield.unwrapKey().orElseThrow().identifier();
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    private long expiry(FormationActionContext context) {
        return context.level().getGameTime() + 2L * FormationIntervals.PERIOD;
    }
}
