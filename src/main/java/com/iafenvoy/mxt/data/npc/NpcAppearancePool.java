package com.iafenvoy.mxt.data.npc;

import com.iafenvoy.mxt.data.npc.NpcAppearance.Palette;
import com.iafenvoy.mxt.data.npc.NpcAppearance.Slot;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.NonNull;

import java.util.*;
import java.util.function.ToIntFunction;

public record NpcAppearancePool(List<Choice<Body>> models, List<Part> skins, List<Part> faces,
                                List<Part> hair, List<Outfit> outfits, Map<Slot, AccessoryPool> accessories) {
    private static final Codec<Integer> WEIGHT = Codec.intRange(1, 1_000_000);
    public static final NpcAppearancePool DEFAULT = new NpcAppearancePool(List.of(), List.of(), List.of(), List.of(), List.of(), Map.of());
    public static final Codec<NpcAppearancePool> CODEC = RecordCodecBuilder.create(i -> i.group(
            Choice.codec(Body.CODEC).listOf(0, 32).optionalFieldOf("models", List.of()).forGetter(NpcAppearancePool::models),
            Part.CODEC.listOf(0, 64).optionalFieldOf("skins", List.of()).forGetter(NpcAppearancePool::skins),
            Part.CODEC.listOf(0, 64).optionalFieldOf("faces", List.of()).forGetter(NpcAppearancePool::faces),
            Part.CODEC.listOf(0, 64).optionalFieldOf("hair", List.of()).forGetter(NpcAppearancePool::hair),
            Outfit.CODEC.listOf(0, 64).optionalFieldOf("outfits", List.of()).forGetter(NpcAppearancePool::outfits),
            Codec.unboundedMap(Slot.CODEC, AccessoryPool.CODEC).optionalFieldOf("accessories", Map.of()).forGetter(NpcAppearancePool::accessories)
    ).apply(i, NpcAppearancePool::new));

    public NpcAppearance roll(long seed) {
        Choice<Body> selectedModel = choose(this.models, Choice::weight, 0, seed, "model").orElse(null);
        Body body = selectedModel == null ? Body.WIDE : selectedModel.id();
        Optional<Identifier> skin = part(this.skins, body, 0, seed, "skin");
        Optional<Identifier> face = part(this.faces, body, 0, seed, "face");
        Optional<Identifier> hair = part(this.hair, body, 0, seed, "hair");
        Optional<Outfit> outfit = choose(this.outfits.stream().filter(candidate -> candidate.supports(body)).toList(),
                Outfit::weight, 0, seed, "outfit");
        Palette palette = outfit.flatMap(value -> choose(value.palettes(), Choice::weight, 0, seed, "palette"))
                .map(Choice::id).orElse(Palette.DEFAULT);
        Map<Slot, Identifier> decorations = new EnumMap<>(Slot.class);
        this.accessories.forEach((slot, pool) -> part(pool.choices(), body, pool.emptyWeight(), seed, slot.getSerializedName())
                .ifPresent(id -> decorations.put(slot, id)));
        return new NpcAppearance(body == Body.SLIM, skin, face, hair, outfit.map(Outfit::id), palette, decorations);
    }

    private static Optional<Identifier> part(List<Part> parts, Body body, int emptyWeight, long seed, String key) {
        return choose(parts.stream().filter(candidate -> candidate.supports(body)).toList(), Part::weight, emptyWeight, seed, key).map(Part::id);
    }

    private static <T> Optional<T> choose(List<T> values, ToIntFunction<T> weight, int emptyWeight, long seed, String key) {
        long total = emptyWeight;
        for (T value : values) total += weight.applyAsInt(value);
        if (total == 0) return Optional.empty();
        long draw = new SplittableRandom(seed ^ (key.hashCode() * 0x9E3779B97F4A7C15L)).nextLong(total);
        for (T value : values) {
            draw -= weight.applyAsInt(value);
            if (draw < 0) return Optional.of(value);
        }
        return Optional.empty();
    }

    public enum Body implements StringRepresentable {
        WIDE("wide"), SLIM("slim");

        static final Codec<Body> CODEC = StringRepresentable.fromEnum(Body::values);
        private final String id;

        Body(String id) {
            this.id = id;
        }

        @Override
        public @NonNull String getSerializedName() {
            return this.id;
        }
    }

    public record Choice<T>(T id, int weight) {
        static <T> Codec<Choice<T>> codec(Codec<T> idCodec) {
            return RecordCodecBuilder.create(i -> i.group(
                    idCodec.fieldOf("id").forGetter(Choice<T>::id),
                    WEIGHT.optionalFieldOf("weight", 1).forGetter(Choice<T>::weight)
            ).apply(i, Choice::new));
        }
    }

    public record Part(Identifier id, int weight, List<Body> models) {
        static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("id").forGetter(Part::id),
                WEIGHT.optionalFieldOf("weight", 1).forGetter(Part::weight),
                Body.CODEC.listOf(0, 2).optionalFieldOf("models", List.of()).forGetter(Part::models)
        ).apply(i, Part::new));

        boolean supports(Body body) {
            return this.models.isEmpty() || this.models.contains(body);
        }
    }

    public record Outfit(Identifier id, int weight, List<Body> models, List<Choice<Palette>> palettes) {
        static final Codec<Outfit> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("id").forGetter(Outfit::id),
                WEIGHT.optionalFieldOf("weight", 1).forGetter(Outfit::weight),
                Body.CODEC.listOf(0, 2).optionalFieldOf("models", List.of()).forGetter(Outfit::models),
                Choice.codec(Palette.CODEC).listOf(0, 32).optionalFieldOf("palettes", List.of()).forGetter(Outfit::palettes)
        ).apply(i, Outfit::new));

        boolean supports(Body body) {
            return this.models.isEmpty() || this.models.contains(body);
        }
    }

    public record AccessoryPool(List<Part> choices, int emptyWeight) {
        static final Codec<AccessoryPool> CODEC = RecordCodecBuilder.create(i -> i.group(
                Part.CODEC.listOf(0, 64).fieldOf("choices").forGetter(AccessoryPool::choices),
                Codec.intRange(0, 1_000_000).optionalFieldOf("empty_weight", 0).forGetter(AccessoryPool::emptyWeight)
        ).apply(i, AccessoryPool::new));
    }
}
