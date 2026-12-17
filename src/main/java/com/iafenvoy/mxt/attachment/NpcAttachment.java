package com.iafenvoy.mxt.attachment;

import com.iafenvoy.mxt.data.npc.NpcAppearance;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.action.NoOpAction;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class NpcAttachment {
    private static final int MAX_POINTS = 32;
    private static final int MAX_RELATIONSHIPS = 128;
    private static final Codec<Map<UUID, Integer>> FAVOR = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.intRange(-100, 100))
            .validate(values -> values.size() <= MAX_RELATIONSHIPS ? DataResult.success(values)
                    : DataResult.error(() -> "Too many NPC relationships"));
    public static final MapCodec<NpcAttachment> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Identifier.CODEC.optionalFieldOf("profile").forGetter(data -> Optional.ofNullable(data.profile)),
            Identifier.CODEC.listOf(0, 2).optionalFieldOf("rolled_cultivation_paths").forGetter(NpcAttachment::rolledCultivationPaths),
            Codec.BOOL.optionalFieldOf("initialized", false).forGetter(NpcAttachment::initialized),
            Codec.LONG.optionalFieldOf("seed", 0L).forGetter(NpcAttachment::seed),
            NpcAppearance.CODEC.optionalFieldOf("appearance", NpcAppearance.DEFAULT).forGetter(NpcAttachment::appearance),
            Codec.unboundedMap(Identifier.CODEC, GlobalPos.CODEC).optionalFieldOf("points", Map.of()).forGetter(data -> data.points),
            FAVOR.optionalFieldOf("favor", Map.of()).forGetter(data -> data.favor)
    ).apply(i, NpcAttachment::new));

    private @Nullable Identifier profile;
    private Optional<List<Identifier>> rolledCultivationPaths;
    private boolean initialized;
    private EntityAction pendingInitializeAction = NoOpAction.INSTANCE;
    private long seed;
    private NpcAppearance appearance;
    private final Map<Identifier, GlobalPos> points;
    private final Map<UUID, Integer> favor;

    public NpcAttachment() {
        this(Optional.empty(), Optional.empty(), false, 0, NpcAppearance.DEFAULT, Map.of(), Map.of());
    }

    private NpcAttachment(Optional<Identifier> profile, Optional<List<Identifier>> rolledCultivationPaths, boolean initialized, long seed,
                          NpcAppearance appearance, Map<Identifier, GlobalPos> points, Map<UUID, Integer> favor) {
        this.profile = profile.orElse(null);
        this.rolledCultivationPaths = rolledCultivationPaths.map(List::copyOf);
        this.initialized = initialized;
        this.seed = seed;
        this.appearance = appearance;
        this.points = new LinkedHashMap<>(points);
        this.favor = new LinkedHashMap<>(favor);
    }

    public @Nullable Identifier profile() {
        return this.profile;
    }

    public Optional<List<Identifier>> rolledCultivationPaths() {
        return this.rolledCultivationPaths;
    }

    public boolean initialized() {
        return this.initialized;
    }

    public long seed() {
        return this.seed;
    }

    public NpcAppearance appearance() {
        return this.appearance;
    }

    public @Nullable GlobalPos point(Identifier key) {
        return this.points.get(key);
    }

    public void bind(Identifier profile, long seed, NpcAppearance appearance, Optional<List<Identifier>> rolledCultivationPaths) {
        this.profile = profile;
        this.rolledCultivationPaths = rolledCultivationPaths.map(List::copyOf);
        this.pendingInitializeAction = NoOpAction.INSTANCE;
        this.roll(seed, appearance);
    }

    public void markInitialized() {
        this.initialized = true;
    }

    public void queueInitializeAction(EntityAction action) {
        this.pendingInitializeAction = action;
    }

    public EntityAction takeInitializeAction() {
        EntityAction action = this.pendingInitializeAction;
        this.pendingInitializeAction = NoOpAction.INSTANCE;
        return action;
    }

    public void roll(long seed, NpcAppearance appearance) {
        this.seed = seed;
        this.appearance = appearance;
    }

    public boolean setPoint(Identifier key, GlobalPos point) {
        if (!this.points.containsKey(key) && this.points.size() >= MAX_POINTS) return false;
        this.points.put(key, point);
        return true;
    }

    public int favor(UUID player) {
        return this.favor.getOrDefault(player, 0);
    }

    public boolean setFavor(UUID player, int amount) {
        if (amount == 0) {
            this.favor.remove(player);
            return true;
        }
        if (!this.favor.containsKey(player) && this.favor.size() >= MAX_RELATIONSHIPS) return false;
        this.favor.put(player, Math.clamp(amount, -100, 100));
        return true;
    }

    public void unbind() {
        this.profile = null;
        this.rolledCultivationPaths = Optional.empty();
        this.pendingInitializeAction = NoOpAction.INSTANCE;
    }
}
