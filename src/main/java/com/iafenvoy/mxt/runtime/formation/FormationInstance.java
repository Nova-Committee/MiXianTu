package com.iafenvoy.mxt.runtime.formation;

import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.formation.FormationActionType;
import com.iafenvoy.saturn.util.MiscUtil;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.Map.Entry;

/**
 * A live formation instance: which definition it runs, where it reaches, who pays for it, how much upkeep it
 * has already paid, and how much it has banked - the one field no definition supplies, and persisting it is what
 * lets a lean period be paid for. Being in the level's index {@code is} being active: there is no {@code active}
 * flag, and a hand-written one is ignored while upkeep is charged regardless.
 */
public final class FormationInstance {
    public static final Codec<FormationInstance> CODEC = RecordCodecBuilder.<FormationInstance>create(i -> i.group(
            Identifier.CODEC.fieldOf("formation").forGetter(FormationInstance::formation),
            Codec.DOUBLE.fieldOf("radius").forGetter(FormationInstance::radius),
            FormationOwners.CODEC.lenientOptionalFieldOf("owners", FormationOwners.NONE).forGetter(FormationInstance::owners),
            // The shape of the one field an older save has; read so an existing array keeps its owner.
            UUIDUtil.CODEC.lenientOptionalFieldOf("owner").forGetter(_ -> Optional.empty()),//FIXME::Empty
            Codec.LONG.lenientOptionalFieldOf("maintenance_count", 0L).forGetter(FormationInstance::maintenanceCount),
            // Kept so a display module can time an animation from the moment the array was raised. A row without it
            // reads as raised at time zero, which puts any animation already past its end.
            Codec.LONG.lenientOptionalFieldOf("activated_at", 0L).forGetter(FormationInstance::activatedAt),
            // Written only when something is banked, so a save of the common case does not grow a field. Strict
            // rather than tolerant: this map is written by the mod itself, so a row that does not read back is a
            // bug worth seeing, not a row to drop silently.
            Codec.unboundedMap(Aura.CODEC, Codec.DOUBLE).lenientOptionalFieldOf("stored").forGetter(instance -> instance.stored.isEmpty() ? Optional.empty() : Optional.of(instance.stored))
    ).apply(i, FormationInstance::new)).validate(FormationInstance::validate);

    // Reports the problem instead of throwing it, so one malformed row does not fail the whole attachment by
    // escaping the tolerant list decoder that is supposed to skip bad rows.
    private static DataResult<FormationInstance> validate(FormationInstance instance) {
        if (MiscUtil.positive(instance.radius) <= 0.0D)
            return DataResult.error(() -> "Formation radius must be finite and positive: " + instance.radius);
        if (instance.maintenanceCount < 0L)
            return DataResult.error(() -> "Formation upkeep count must not be negative: " + instance.maintenanceCount);
        for (Entry<Holder<Aura>, Double> entry : instance.stored.entrySet())
            if (entry.getKey() == null || entry.getValue() == null || !Double.isFinite(entry.getValue()) || entry.getValue() < 0.0D)
                return DataResult.error(() -> "Formation stock must be a finite, non-negative amount of a named aura: " + entry.getKey() + "=" + entry.getValue());
        return DataResult.success(instance);
    }

    private final Map<FormationActionType, Triggers> triggers = new IdentityHashMap<>();

    boolean claimTrigger(FormationActionType module, UUID target, long now, int cooldown, int limit, boolean first) {
        Triggers state = this.triggers.computeIfAbsent(module, ignored -> new Triggers());
        state.cooldowns.values().removeIf(until -> until <= now);
        if ((first && state.lastTick == now) || (limit > 0 && state.count >= limit) || state.cooldowns.containsKey(target))
            return false;
        state.lastTick = now;
        if (limit > 0) state.count++;
        if (cooldown > 0) state.cooldowns.put(target, now + cooldown);
        return true;
    }

    private static final class Triggers {
        private final Map<UUID, Long> cooldowns = new LinkedHashMap<>();
        private long lastTick = Long.MIN_VALUE;
        private int count;
    }

    private final Identifier formation;
    private final double radius;
    private FormationOwners owners;
    private long maintenanceCount;
    private long activatedAt;
    private final Map<Holder<Aura>, Double> stored;

    FormationInstance(Identifier formation, double radius) {
        this(formation, radius, FormationOwners.NONE, 0L, 0L, Map.of());
    }

    FormationInstance(Identifier formation, double radius, UUID owner) {
        this(formation, radius, FormationOwners.of(owner), 0L, 0L, Map.of());
    }

    private FormationInstance(@NotNull Identifier formation, double radius, @NotNull FormationOwners owners, @NotNull Optional<UUID> legacyOwner, long maintenanceCount, long activatedAt, @NotNull Optional<Map<Holder<Aura>, Double>> stored) {
        this(formation, radius, owners.isEmpty() && legacyOwner.isPresent() ? FormationOwners.of(legacyOwner.get()) : owners, maintenanceCount, activatedAt, stored.orElse(Map.of()));
    }

    private FormationInstance(@NotNull Identifier formation, double radius, @NotNull FormationOwners owners, long maintenanceCount, long activatedAt, @NotNull Map<Holder<Aura>, Double> stored) {
        this.formation = formation;
        this.radius = radius;
        this.owners = owners;
        this.maintenanceCount = maintenanceCount;
        this.activatedAt = activatedAt;
        this.stored = new LinkedHashMap<>(stored);
    }

    public FormationInstance copy() {
        return new FormationInstance(this.formation, this.radius, this.owners, this.maintenanceCount, this.activatedAt, this.stored);
    }

    public Identifier formation() {
        return this.formation;
    }

    public double radius() {
        return this.radius;
    }

    // The whole set: being on it is what makes somebody an owner, and it is what every ownership question reads.
    public FormationOwners owners() {
        return this.owners;
    }

    // The first listed owner, for the questions that need one answer: whose account pays, and whose friend list
    // the conditions that predate shared ownership ask. Use {@link #owners()} for "is this an owner".
    public Optional<UUID> owner() {
        return this.owners.primary();
    }

    // Mutated in place, like the upkeep counter: the index holds this object, so there is nothing to write back.
    public boolean addOwner(UUID id) {
        FormationOwners updated = this.owners.with(id);
        if (updated == this.owners) return false;
        this.owners = updated;
        return true;
    }

    public boolean removeOwner(UUID id) {
        FormationOwners updated = this.owners.without(id);
        if (updated == this.owners) return false;
        this.owners = updated;
        return true;
    }

    public long maintenanceCount() {
        return this.maintenanceCount;
    }

    // The world clock when the array was raised, stamped by the service that put it into the level index. Written
    // after that put rather than at construction, because the instance is built where no level is at hand.
    public long activatedAt() {
        return this.activatedAt;
    }

    void activated(long gameTime) {
        this.activatedAt = gameTime;
    }

    // The live map the upkeep pass reads and writes through {@link #deposit} / {@link #withdraw}; empty for a
    // formation that declares no storage.
    public Map<Holder<Aura>, Double> stored() {
        return this.stored;
    }

    void maintained() {
        this.maintenanceCount++;
    }

    // Banks a period's surplus, dropping an entry that rounds to nothing. Capacity is the caller's business:
    // it was already applied when the amount was worked out.
    void deposit(Map<Holder<Aura>, Double> amounts) {
        amounts.forEach((resource, amount) -> {
            if (resource == null || amount == null || MiscUtil.positive(amount) <= 0.0D) return;
            double total = this.stored.getOrDefault(resource, 0.0D) + amount;
            if (total <= 0.0D) this.stored.remove(resource);
            else this.stored.put(resource, total);
        });
    }

    // The amount was already clamped to what is on hand when the period was planned, and removing a drained
    // entry keeps it out of the save.
    void withdraw(Map<Holder<Aura>, Double> amounts) {
        amounts.forEach((resource, amount) -> {
            if (resource == null || amount == null || MiscUtil.positive(amount) <= 0.0D) return;
            double left = this.stored.getOrDefault(resource, 0.0D) - amount;
            if (left <= 0.0D) this.stored.remove(resource);
            else this.stored.put(resource, left);
        });
    }
}
