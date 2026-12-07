package com.iafenvoy.mxt.data.npc;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cultivation.*;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.saturn.data.ability.Ability;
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
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.NonNull;

import java.util.*;

public record NpcProfile(Map<Identifier, List<Identifier>> roleGroups, int weight,
                         List<Either<Holder<EntityType<?>>, TagKey<EntityType<?>>>> entities,
                         EntityCondition condition, Initialization initialization, NpcAppearancePool appearance,
                         List<Holder<Cultivation>> cultivation, List<Holder<Aura>> breakthroughs,
                         Map<Identifier, Activity> activities, List<Schedule> schedule,
                         List<Holder<Ability>> combatAbilities, List<Holder<Technique>> teach, int minimumTeachFavor,
                         List<Identifier> groups) {
    public static final Identifier CULTIVATION_PATH_GROUP = Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "cultivation_path");
    public static final Identifier LEGACY_PROFESSION_GROUP = Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "profession");
    private static final int MAX_ROLES_PER_GROUP = 32;
    private static final int MAX_CULTIVATION_PATHS = 2 * MAX_ROLES_PER_GROUP;
    private static final Codec<List<Identifier>> ROLE_IDS = Identifier.CODEC.listOf(1, MAX_CULTIVATION_PATHS)
            .validate(ids -> new HashSet<>(ids).size() == ids.size() ? DataResult.success(ids)
                    : DataResult.error(() -> "Duplicate NPC role in a group"));
    public static final Codec<Map<Identifier, List<Identifier>>> ROLE_GROUPS_CODEC = Codec.withAlternative(
                    Codec.unboundedMap(Identifier.CODEC, ROLE_IDS),
                    Codec.either(Identifier.CODEC, ROLE_IDS),
                    shorthand -> Map.of(CULTIVATION_PATH_GROUP, shorthand.map(List::of, ids -> ids)))
            .flatXmap(NpcProfile::canonicalRoleGroups, NpcProfile::canonicalRoleGroups);
    public static final Codec<Holder<NpcProfile>> CODEC = RegistryFixedCodec.create(MxtResourceKeys.NPC_PROFILE);
    public static final Codec<NpcProfile> DIRECT_CODEC = RecordCodecBuilder.<NpcProfile>create(i -> i.group(
            ROLE_GROUPS_CODEC.optionalFieldOf("profession", Map.of()).forGetter(NpcProfile::roleGroups),
            Codec.intRange(1, 1_000_000).optionalFieldOf("weight", 1).forGetter(NpcProfile::weight),
            RegistryCodecs.holderOrTagList(Registries.ENTITY_TYPE).optionalFieldOf("entities", List.of()).forGetter(NpcProfile::entities),
            EntityCondition.optionalCodec("condition").forGetter(NpcProfile::condition),
            Initialization.CODEC.optionalFieldOf("initialization", Initialization.EMPTY).forGetter(NpcProfile::initialization),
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

    private static DataResult<Map<Identifier, List<Identifier>>> canonicalRoleGroups(Map<Identifier, List<Identifier>> groups) {
        if (groups.size() > 16) return DataResult.error(() -> "Too many NPC role groups");
        for (Map.Entry<Identifier, List<Identifier>> group : groups.entrySet())
            if (!group.getKey().equals(CULTIVATION_PATH_GROUP) && group.getValue().size() > MAX_ROLES_PER_GROUP)
                return DataResult.error(() -> "Too many NPC roles in " + group.getKey());

        List<Identifier> professions = groups.get(LEGACY_PROFESSION_GROUP);
        if (professions == null) return DataResult.success(groups);
        LinkedHashSet<Identifier> paths = new LinkedHashSet<>(groups.getOrDefault(CULTIVATION_PATH_GROUP, List.of()));
        paths.addAll(professions);
        if (paths.size() > MAX_CULTIVATION_PATHS) return DataResult.error(() -> "Too many NPC cultivation paths");
        LinkedHashMap<Identifier, List<Identifier>> merged = new LinkedHashMap<>(groups);
        merged.remove(LEGACY_PROFESSION_GROUP);
        merged.put(CULTIVATION_PATH_GROUP, List.copyOf(paths));
        return DataResult.success(Map.copyOf(merged));
    }

    public record Initialization(List<Holder<SpiritRoot>> roots, List<Holder<Physique>> physiques,
                                 List<Holder<RealmStage>> realms, List<Holder<Technique>> techniques) {
        static final Initialization EMPTY = new Initialization(List.of(), List.of(), List.of(), List.of());
        static final Codec<Initialization> CODEC = RecordCodecBuilder.create(i -> i.group(
                SpiritRoot.CODEC.listOf(0, 16).optionalFieldOf("roots", List.of()).forGetter(Initialization::roots),
                Physique.CODEC.listOf(0, 16).optionalFieldOf("physiques", List.of()).forGetter(Initialization::physiques),
                RealmStage.CODEC.listOf(0, 16).optionalFieldOf("realms", List.of()).forGetter(Initialization::realms),
                Technique.CODEC.listOf(0, 32).optionalFieldOf("techniques", List.of()).forGetter(Initialization::techniques)
        ).apply(i, Initialization::new));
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
