package com.iafenvoy.mxt.data.npc;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cultivation.*;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.util.codec.RegistryCodecs;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryFixedCodec;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.random.Weighted;
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.NonNull;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public record NpcProfile(Map<Identifier, List<Weighted<Identifier>>> roleCandidates, int weight,
                         List<Either<Holder<EntityType<?>>, TagKey<EntityType<?>>>> entities,
                         EntityCondition condition, Initialization initialization, EntityAction initializeAction,
                         NpcAppearancePool appearance,
                         List<Holder<Cultivation>> cultivation, List<Holder<Aura>> breakthroughs,
                         Map<Identifier, Activity> activities, List<Schedule> schedule,
                         List<Holder<Ability>> combatAbilities, List<Holder<Technique>> teach, int minimumTeachFavor,
                         List<Identifier> groups) {
    public static final Identifier CULTIVATION_PATH_GROUP = Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "cultivation_path");
    public static final Identifier LEGACY_PROFESSION_GROUP = Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "profession");
    private static final int MAX_ROLES_PER_GROUP = 32;
    private static final int MAX_CULTIVATION_PATHS = 2 * MAX_ROLES_PER_GROUP;
    private static final int MAX_WEIGHT = 1_000_000;
    private static final Codec<Weighted<Identifier>> WEIGHTED_ROLE_ENTRY = Weighted.codec(Identifier.CODEC)
            .validate(entry -> entry.weight() >= 1 && entry.weight() <= MAX_WEIGHT
                    ? DataResult.success(entry)
                    : DataResult.error(() -> "NPC role weight must be between 1 and " + MAX_WEIGHT));
    private static final Codec<Weighted<Identifier>> ROLE_ENTRY = Codec.either(Identifier.CODEC, WEIGHTED_ROLE_ENTRY)
            .xmap(e -> e.map(id -> new Weighted<>(id, 1), Function.identity()), e -> e.weight() == 1 ? Either.left(e.value()) : Either.right(e));
    private static final Codec<List<Weighted<Identifier>>> ROLE_ENTRIES = ROLE_ENTRY.listOf(1, MAX_CULTIVATION_PATHS)
            .validate(entries -> entries.stream().map(Weighted::value).distinct().count() == entries.size() ? DataResult.success(entries) : DataResult.error(() -> "Duplicate NPC role in a group"));
    private static final Codec<Map<Identifier, List<Weighted<Identifier>>>> ROLE_CANDIDATES_CODEC = Codec.withAlternative(Codec.unboundedMap(Identifier.CODEC, ROLE_ENTRIES), Codec.either(ROLE_ENTRY, ROLE_ENTRIES), e -> Map.of(CULTIVATION_PATH_GROUP, e.map(List::of, Function.identity())))
            .flatXmap(NpcProfile::canonicalRoleGroups, NpcProfile::canonicalRoleGroups);
    public static final Codec<Map<Identifier, List<Identifier>>> ROLE_GROUPS_CODEC = ROLE_CANDIDATES_CODEC.xmap(NpcProfile::roleIds,
            map -> map.entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue().stream().map(id -> new Weighted<>(id, 1)).toList())).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
    public static final Codec<Holder<NpcProfile>> CODEC = RegistryFixedCodec.create(MxtResourceKeys.NPC_PROFILE);
    public static final Codec<NpcProfile> DIRECT_CODEC = RecordCodecBuilder.<NpcProfile>create(i -> i.group(
            ROLE_CANDIDATES_CODEC.optionalFieldOf("profession", Map.of()).forGetter(NpcProfile::roleCandidates),
            Codec.intRange(1, MAX_WEIGHT).optionalFieldOf("weight", 1).forGetter(NpcProfile::weight),
            RegistryCodecs.holderOrTagList(Registries.ENTITY_TYPE).optionalFieldOf("entities", List.of()).forGetter(NpcProfile::entities),
            EntityCondition.optionalCodec("condition").forGetter(NpcProfile::condition),
            Initialization.CODEC.optionalFieldOf("initialization", Initialization.EMPTY).forGetter(NpcProfile::initialization),
            EntityAction.optionalCodec("initialize_action").forGetter(NpcProfile::initializeAction),
            NpcAppearancePool.CODEC.optionalFieldOf("appearance", NpcAppearancePool.DEFAULT).forGetter(NpcProfile::appearance),
            Cultivation.CODEC.listOf(0, 32).optionalFieldOf("cultivation", List.of()).forGetter(NpcProfile::cultivation),
            Aura.CODEC.listOf(0, 32).optionalFieldOf("breakthroughs", List.of()).forGetter(NpcProfile::breakthroughs),
            Codec.unboundedMap(Identifier.CODEC, Activity.CODEC).optionalFieldOf("activities", Map.of()).forGetter(NpcProfile::activities),
            Schedule.CODEC.listOf(0, 64).optionalFieldOf("schedule", List.of()).forGetter(NpcProfile::schedule),
            Ability.CODEC.listOf(0, 32).optionalFieldOf("combat_abilities", List.of()).forGetter(NpcProfile::combatAbilities),
            Technique.CODEC.listOf(0, 8).optionalFieldOf("teach", List.of()).forGetter(NpcProfile::teach),
            Codec.intRange(-100, 100).optionalFieldOf("minimum_teach_favor", 0).forGetter(NpcProfile::minimumTeachFavor),
            Identifier.CODEC.listOf(0, 32).optionalFieldOf("groups", List.of()).forGetter(NpcProfile::groups)
    ).apply(i, NpcProfile::new)).validate(profile -> {
        if (profile.activities().size() > 64) return DataResult.error(() -> "Too many NPC activities");
        for (Schedule entry : profile.schedule())
            if (!profile.activities().containsKey(entry.activity()))
                return DataResult.error(() -> "Unknown NPC activity " + entry.activity());
        return DataResult.success(profile);
    });

    public Map<Identifier, List<Identifier>> roleGroups() {
        return roleIds(this.roleCandidates);
    }

    private static Map<Identifier, List<Identifier>> roleIds(Map<Identifier, List<Weighted<Identifier>>> map) {
        return map.entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue().stream().map(Weighted::value).toList())).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static DataResult<Map<Identifier, List<Weighted<Identifier>>>> canonicalRoleGroups(Map<Identifier, List<Weighted<Identifier>>> groups) {
        if (groups.size() > 16) return DataResult.error(() -> "Too many NPC role groups");
        for (Map.Entry<Identifier, List<Weighted<Identifier>>> group : groups.entrySet()) {
            if (!group.getKey().equals(CULTIVATION_PATH_GROUP) && group.getValue().size() > MAX_ROLES_PER_GROUP)
                return DataResult.error(() -> "Too many NPC roles in " + group.getKey());
            if (!group.getKey().equals(CULTIVATION_PATH_GROUP) && !group.getKey().equals(LEGACY_PROFESSION_GROUP)
                    && group.getValue().stream().anyMatch(entry -> entry.weight() != 1))
                return DataResult.error(() -> "NPC role weights are only used for cultivation paths");
        }

        List<Weighted<Identifier>> professions = groups.get(LEGACY_PROFESSION_GROUP);
        if (professions == null) return DataResult.success(groups);
        Map<Identifier, Weighted<Identifier>> paths = new LinkedHashMap<>();
        groups.getOrDefault(CULTIVATION_PATH_GROUP, List.of()).forEach(entry -> paths.put(entry.value(), entry));
        professions.forEach(entry -> paths.putIfAbsent(entry.value(), entry));
        if (paths.size() > MAX_CULTIVATION_PATHS) return DataResult.error(() -> "Too many NPC cultivation paths");
        Map<Identifier, List<Weighted<Identifier>>> merged = new LinkedHashMap<>(groups);
        merged.remove(LEGACY_PROFESSION_GROUP);
        merged.put(CULTIVATION_PATH_GROUP, List.copyOf(paths.values()));
        return DataResult.success(Map.copyOf(merged));
    }

    public record Initialization(List<Holder<SpiritRoot>> roots, List<Holder<Physique>> physiques,
                                 List<Holder<RealmStage>> realms, List<Holder<Technique>> techniques,
                                 RandomInitialization random) {
        static final Initialization EMPTY = new Initialization(List.of(), List.of(), List.of(), List.of(), RandomInitialization.EMPTY);
        static final Codec<Initialization> CODEC = RecordCodecBuilder.create(i -> i.group(
                SpiritRoot.CODEC.listOf(0, 16).optionalFieldOf("roots", List.of()).forGetter(Initialization::roots),
                Physique.CODEC.listOf(0, 16).optionalFieldOf("physiques", List.of()).forGetter(Initialization::physiques),
                RealmStage.CODEC.listOf(0, 16).optionalFieldOf("realms", List.of()).forGetter(Initialization::realms),
                Technique.CODEC.listOf(0, 32).optionalFieldOf("techniques", List.of()).forGetter(Initialization::techniques),
                RandomInitialization.CODEC.optionalFieldOf("random", RandomInitialization.EMPTY).forGetter(Initialization::random)
        ).apply(i, Initialization::new));
    }

    public record RandomInitialization(List<Weighted<Holder<SpiritRoot>>> roots,
                                       List<Weighted<Holder<Physique>>> physiques,
                                       List<Weighted<Holder<RealmStage>>> realms,
                                       List<Weighted<Holder<Technique>>> techniques) {
        static final RandomInitialization EMPTY = new RandomInitialization(List.of(), List.of(), List.of(), List.of());
        static final Codec<RandomInitialization> CODEC = RecordCodecBuilder.create(i -> i.group(
                Weighted.codec(SpiritRoot.CODEC).listOf(0, 16).optionalFieldOf("roots", List.of()).forGetter(RandomInitialization::roots),
                Weighted.codec(Physique.CODEC).listOf(0, 16).optionalFieldOf("physiques", List.of()).forGetter(RandomInitialization::physiques),
                Weighted.codec(RealmStage.CODEC).listOf(0, 16).optionalFieldOf("realms", List.of()).forGetter(RandomInitialization::realms),
                Weighted.codec(Technique.CODEC).listOf(0, 32).optionalFieldOf("techniques", List.of()).forGetter(RandomInitialization::techniques)
        ).apply(i, RandomInitialization::new));
    }

    public record Activity(Kind type, List<Identifier> points) {
        static final Codec<Activity> CODEC = RecordCodecBuilder.<Activity>create(i -> i.group(
                Kind.CODEC.fieldOf("type").forGetter(Activity::type),
                Identifier.CODEC.listOf(0, 32).optionalFieldOf("points", List.of()).forGetter(Activity::points)
        ).apply(i, Activity::new)).validate(activity -> {
            int count = activity.points().size();
            boolean valid = switch (activity.type()) {
                case IDLE -> count == 0;
                case RETURN, CULTIVATE -> count == 1;
                case PATROL -> count > 0;
            };
            return valid ? DataResult.success(activity) : DataResult.error(() -> "Invalid number of points for " + activity.type());
        });
    }

    public record Schedule(int from, int to, Identifier activity, int priority) {
        private static final Codec<Integer> DAY_TIME = Codec.intRange(0, 23999);
        static final Codec<Schedule> CODEC = RecordCodecBuilder.<Schedule>create(i -> i.group(
                DAY_TIME.fieldOf("from").forGetter(Schedule::from),
                DAY_TIME.fieldOf("to").forGetter(Schedule::to),
                Identifier.CODEC.fieldOf("activity").forGetter(Schedule::activity),
                Codec.INT.optionalFieldOf("priority", 0).forGetter(Schedule::priority)
        ).apply(i, Schedule::new)).validate(schedule -> schedule.from == schedule.to
                ? DataResult.error(() -> "NPC time window endpoints must differ") : DataResult.success(schedule));

        public boolean contains(int time) {
            return this.from < this.to ? this.from <= time && time < this.to : this.from <= time || time < this.to;
        }
    }

    public enum Kind implements StringRepresentable {
        IDLE("mxt:idle"), RETURN("mxt:return"), CULTIVATE("mxt:cultivate"), PATROL("mxt:patrol");

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String id;

        Kind(String id) {
            this.id = id;
        }

        @Override
        public @NonNull String getSerializedName() {
            return this.id;
        }
    }
}
