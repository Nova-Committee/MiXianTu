package com.iafenvoy.mxt.attachment;

import com.iafenvoy.mxt.data.cultivation.Technique;
import com.iafenvoy.mxt.data.progression.ProgressionHolder;
import com.iafenvoy.saturn.util.AbstractChangeTrackable;
import com.iafenvoy.saturn.util.codec.CollectionCodecs;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;

import java.util.LinkedList;
import java.util.List;

/**
 * The techniques a body learned and how far each of them has been climbed. The two belong together because the
 * levels of a technique the body no longer learned are state nothing can read: giving one up drops its record in
 * the same write, which only holds while both live in one attachment.
 */
public final class TechniqueAttachment extends AbstractChangeTrackable {
    public static final MapCodec<TechniqueAttachment> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            CollectionCodecs.list(Technique.CODEC).lenientOptionalFieldOf("learned_techniques", List.of()).forGetter(TechniqueAttachment::learnedTechniques),
            // The absent-field default is one instance every decode shares, so the constructor copies it.
            ProgressionHolder.codec(Technique.CODEC).lenientOptionalFieldOf("technique_levels", new ProgressionHolder<>()).forGetter(TechniqueAttachment::techniqueLevels),
            Codec.unboundedMap(Identifier.CODEC, FocusSlot.CODEC).optionalFieldOf("focus_slots", Map.of()).forGetter(data -> data.focusSlots)
    ).apply(i, TechniqueAttachment::new));
    private final List<Holder<Technique>> learnedTechniques;
    private final ProgressionHolder<Technique> techniqueLevels;
    private final Map<Identifier, FocusSlot> focusSlots;

    public record FocusSlot(Optional<Identifier> technique, long lockedUntil) {
        private static final Codec<FocusSlot> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.optionalFieldOf("technique").forGetter(FocusSlot::technique),
                Codec.LONG.fieldOf("locked_until").forGetter(FocusSlot::lockedUntil)
        ).apply(i, FocusSlot::new));
    }

    public FocusSlot focus(Identifier group) {
        return this.focusSlots.getOrDefault(group, new FocusSlot(Optional.empty(), 0L));
    }

    public void setFocus(Identifier group, FocusSlot value) {
        this.focusSlots.put(group, value);
        this.markDirty();
    }

    public TechniqueAttachment() {
        this(List.of(), new ProgressionHolder<>(), Map.of());
    }

    private TechniqueAttachment(List<Holder<Technique>> learnedTechniques, ProgressionHolder<Technique> techniqueLevels,
                                Map<Identifier, FocusSlot> focusSlots) {
        this.learnedTechniques = new LinkedList<>(learnedTechniques);
        this.techniqueLevels = new ProgressionHolder<>(techniqueLevels);
        this.focusSlots = new LinkedHashMap<>(focusSlots);
    }

    public TechniqueAttachment copy() {
        return new TechniqueAttachment(this.learnedTechniques, this.techniqueLevels, this.focusSlots);
    }

    @Override
    public boolean checkDirty() {
        if (this.techniqueLevels.checkDirty()) this.markDirty();
        return super.checkDirty();
    }

    public List<Holder<Technique>> learnedTechniques() {
        return this.learnedTechniques;
    }

    // Where each learned technique stands in its own chain.
    public ProgressionHolder<Technique> techniqueLevels() {
        return this.techniqueLevels;
    }

    public void setLearnedTechniques(List<Holder<Technique>> values) {
        this.learnedTechniques.clear();
        this.learnedTechniques.addAll(values);
        // A record for a technique the body no longer learned is state nothing can read, so it goes with it.
        this.techniqueLevels.retainOnly(this.learnedTechniques);
        this.focusSlots.replaceAll((_, slot) -> slot.technique().isPresent()
                && this.learnedTechniques.stream().noneMatch(technique -> technique.is(slot.technique().orElseThrow()))
                ? new FocusSlot(Optional.empty(), slot.lockedUntil()) : slot);
        this.markDirty();
    }

    public void addLearnedTechnique(Holder<Technique> value) {
        if (value != null && !this.learnedTechniques.contains(value)) {
            this.learnedTechniques.add(value);
            this.markDirty();
        }
    }
}
