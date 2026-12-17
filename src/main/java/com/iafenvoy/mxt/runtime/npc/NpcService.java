package com.iafenvoy.mxt.runtime.npc;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.attachment.NpcAttachment;
import com.iafenvoy.mxt.attachment.TechniqueAttachment;
import com.iafenvoy.mxt.data.cultivation.Cultivation;
import com.iafenvoy.mxt.data.cultivation.RealmStage;
import com.iafenvoy.mxt.data.npc.NpcAppearance;
import com.iafenvoy.mxt.data.npc.NpcAppearancePool;
import com.iafenvoy.mxt.data.npc.NpcAppearancePool.*;
import com.iafenvoy.mxt.data.npc.NpcProfile;
import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtDatapackRegistries;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.cultivation.CultivationIdentityService;
import com.iafenvoy.mxt.runtime.cultivation.CultivationModeService;
import com.iafenvoy.mxt.runtime.cultivation.CultivationService;
import com.iafenvoy.mxt.runtime.cultivation.TechniqueService;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.action.NoOpAction;
import com.iafenvoy.saturn.runtime.ability.AbilityGrantService;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.codec.RegistryCodecs;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedRandom;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Stream;

public final class NpcService {
    // A visual fallback for a bare summon. Roles and gameplay rules are supplied by data packs.
    private static final NpcAppearancePool DEFAULT_LOOKS = new NpcAppearancePool(
            List.of(new Choice<>(Body.WIDE, 1), new Choice<>(Body.SLIM, 1)),
            List.of(part("warm"), part("umber"), part("olive")),
            List.of(part("gentle"), part("keen"), part("bearded")),
            List.of(part("topknot"), part("loose"), part("silver")),
            List.of(outfit("traveler", 0x536354, 0xB39B61, 0xD7D7BF),
                    outfit("guard", 0x4E546D, 0xA47A49, 0xB1D0C5),
                    outfit("scholar", 0x73535A, 0xBA9561, 0xEDDDC0)),
            Map.of(NpcAppearance.Slot.WAIST, new AccessoryPool(List.of(part("jade_pendant"), part("wooden_token")), 1)));

    private NpcService() {
    }

    public static void join(ServerLevel level, CultivatorEntity entity, boolean loadedFromDisk) {
        NpcAttachment data = entity.getData(MxtAttachments.NPC);
        if (!data.initialized() && data.appearance().equals(NpcAppearance.DEFAULT)) {
            long seed = entity.getRandom().nextLong();
            Holder<NpcProfile> profile = choose(level, entity, seed);
            if (profile != null)
                bind(level, entity, profile, seed, Optional.of(rollCultivationPaths(profile.value(), seed)), !loadedFromDisk);
            else data.roll(seed, DEFAULT_LOOKS.roll(seed));
        }
        entity.setAppearance(data.appearance());
    }

    public static void initializeAfterSpawn(ServerLevel level, Mob entity) {
        if (!entity.isAlive() || level.getEntity(entity.getUUID()) != entity) return;
        EntityAction action = entity.getData(MxtAttachments.NPC).takeInitializeAction();
        if (action != NoOpAction.INSTANCE) action.execute(entity, FormulaContext.of(entity));
    }

    private static @Nullable Holder<NpcProfile> choose(ServerLevel level, Mob entity, long seed) {
        FormulaContext context = FormulaContext.of(entity);
        List<Holder.Reference<NpcProfile>> candidates = MxtDatapackRegistries.holders(level.registryAccess(), MxtResourceKeys.NPC_PROFILE)
                .filter(holder -> permits(holder.value(), entity, context))
                .sorted(Comparator.comparing(holder -> holder.key().identifier())).toList();
        long total = candidates.stream().mapToLong(holder -> holder.value().weight()).sum();
        if (total == 0) return null;
        long draw = new SplittableRandom(seed).nextLong(total);
        for (Holder.Reference<NpcProfile> holder : candidates) {
            draw -= holder.value().weight();
            if (draw < 0) return holder;
        }
        return null;
    }

    private static boolean permits(NpcProfile profile, Mob entity, FormulaContext context) {
        return (profile.entities().isEmpty() ? entity instanceof CultivatorEntity
                : RegistryCodecs.matches(profile.entities(), BuiltInRegistries.ENTITY_TYPE, entity.getType()))
                && profile.condition().test(entity, context);
    }

    public static boolean bind(ServerLevel level, Mob entity, Holder<NpcProfile> profile, long seed) {
        return bind(level, entity, profile, seed, Optional.empty(), false);
    }

    public static boolean bindForSpawn(ServerLevel level, CultivatorEntity entity, Holder<NpcProfile> profile, long seed) {
        return bind(level, entity, profile, seed, Optional.of(rollCultivationPaths(profile.value(), seed)), true);
    }

    public static boolean bindExternalSpawn(ServerLevel level, Mob entity, Holder<NpcProfile> profile, long seed) {
        if (entity.getExistingData(MxtAttachments.NPC).filter(NpcAttachment::initialized).isPresent()) return false;
        return bind(level, entity, profile, seed, Optional.of(rollCultivationPaths(profile.value(), seed)), true, true);
    }

    private static boolean bind(ServerLevel level, Mob entity, Holder<NpcProfile> profile, long seed,
                                Optional<List<Identifier>> rolledCultivationPaths, boolean initializeAfterSpawn) {
        return bind(level, entity, profile, seed, rolledCultivationPaths, initializeAfterSpawn, false);
    }

    private static boolean bind(ServerLevel level, Mob entity, Holder<NpcProfile> profile, long seed,
                                Optional<List<Identifier>> rolledCultivationPaths, boolean initializeAfterSpawn,
                                boolean externalSpawn) {
        if (entity.level() != level || !entity.isAlive()) return false;
        NpcProfile definition = profile.value();
        FormulaContext context = FormulaContext.of(entity);
        boolean permitted = externalSpawn && definition.entities().isEmpty()
                ? definition.condition().test(entity, context) : permits(definition, entity, context);
        if (!permitted) return false;
        NpcAttachment data = entity.getData(MxtAttachments.NPC);
        boolean first = !data.initialized();
        NpcActivities.untrack(level, entity);
        NpcAppearancePool pool = definition.appearance().equals(NpcAppearancePool.DEFAULT) ? DEFAULT_LOOKS : definition.appearance();
        data.bind(HolderHelper.id(profile), seed, pool.roll(seed), rolledCultivationPaths);
        data.markInitialized();
        if (first) {
            if (initializeAfterSpawn) data.queueInitializeAction(definition.initializeAction());
            NpcProfile.Initialization initial = definition.initialization();
            NpcProfile.RandomInitialization pools = initial.random();
            RandomSource random = RandomSource.create(seed).fork();
            withRandom(initial.roots(), pools.roots(), random.nextLong())
                    .forEach(root -> CultivationIdentityService.grantSpiritRoot(entity, root));
            withRandom(initial.physiques(), pools.physiques(), random.nextLong())
                    .forEach(physique -> CultivationIdentityService.grantPhysique(entity, physique, context));
            CultivationAttachment spirit = entity.getData(MxtAttachments.CULTIVATION);
            List<Weighted<Holder<RealmStage>>> additionalRealms = pools.realms().stream().filter(candidate -> initial.realms().stream()
                    .noneMatch(fixed -> fixed.value().aura().equals(candidate.value().value().aura()))).toList();
            withRandom(initial.realms(), additionalRealms, random.nextLong())
                    .forEach(realm -> CultivationService.setRealm(spirit, realm));
            TechniqueAttachment techniques = entity.getData(MxtAttachments.TECHNIQUE);
            withRandom(initial.techniques(), pools.techniques(), random.nextLong())
                    .forEach(technique -> TechniqueService.learn(entity, techniques, technique, context));
            AbilityGrantService.recalculate(entity);
        }
        if (entity instanceof CultivatorEntity cultivator) cultivator.setAppearance(data.appearance());
        if (level.getEntity(entity.getUUID()) == entity) NpcActivities.track(level, entity);
        return true;
    }

    public static @Nullable Holder<NpcProfile> profile(ServerLevel level, NpcAttachment data) {
        return data.profile() == null ? null
                : MxtDatapackRegistries.holder(level.registryAccess(), MxtResourceKeys.NPC_PROFILE, data.profile()).orElse(null);
    }

    public static Map<Identifier, List<Identifier>> roleGroups(NpcProfile profile, NpcAttachment data) {
        Optional<List<Identifier>> rolled = data.rolledCultivationPaths();
        if (rolled.isEmpty()) return profile.roleGroups();
        HashMap<Identifier, List<Identifier>> groups = new HashMap<>(profile.roleGroups());
        if (rolled.get().isEmpty()) groups.remove(NpcProfile.CULTIVATION_PATH_GROUP);
        else groups.put(NpcProfile.CULTIVATION_PATH_GROUP, rolled.get());
        return Map.copyOf(groups);
    }

    private static List<Identifier> rollCultivationPaths(NpcProfile profile, long seed) {
        List<Weighted<Identifier>> candidates = profile.roleCandidates().getOrDefault(NpcProfile.CULTIVATION_PATH_GROUP, List.of());
        if (candidates.size() < 2) return candidates.stream().map(Weighted::value).toList();
        RandomSource random = RandomSource.create(seed);
        Identifier first = WeightedRandom.getRandomItem(random, candidates, Weighted::weight).orElseThrow().value();
        if (random.nextInt(100) >= 5) return List.of(first);
        List<Weighted<Identifier>> remaining = candidates.stream().filter(entry -> !entry.value().equals(first)).toList();
        Identifier second = WeightedRandom.getRandomItem(random, remaining, Weighted::weight).orElseThrow().value();
        return List.of(first, second);
    }

    private static <T> Stream<T> withRandom(List<T> fixed, List<Weighted<T>> pool, long seed) {
        List<Weighted<T>> available = pool.stream().filter(entry -> !fixed.contains(entry.value())).toList();
        Optional<Weighted<T>> selected = WeightedRandom.getRandomItem(RandomSource.create(seed), available, Weighted::weight);
        return Stream.concat(fixed.stream(), selected.stream().map(Weighted::value));
    }

    public static void reroll(ServerLevel level, CultivatorEntity entity, long seed) {
        NpcAttachment data = entity.getData(MxtAttachments.NPC);
        Holder<NpcProfile> profile = profile(level, data);
        NpcAppearancePool pool = profile == null ? NpcAppearancePool.DEFAULT : profile.value().appearance();
        data.roll(seed, (pool.equals(NpcAppearancePool.DEFAULT) ? DEFAULT_LOOKS : pool).roll(seed));
        entity.setAppearance(data.appearance());
    }

    public static boolean setPoint(ServerLevel level, Mob npc, Identifier key, GlobalPos point) {
        NpcAttachment data = npc.getExistingData(MxtAttachments.NPC).orElse(null);
        if (data == null || npc.level() != level || !data.setPoint(key, point)) return false;
        NpcActivities.pointChanged(level, npc);
        return true;
    }

    public static boolean startCultivation(Mob npc, Holder<Cultivation> cultivation) {
        if (CultivationModeService.startNamed(npc, cultivation).getData().isEmpty()) return false;
        if (npc instanceof CultivatorEntity) npc.getNavigation().stop();
        return true;
    }

    private static Part part(String id) {
        return new Part(Identifier.fromNamespaceAndPath("mxt", id), 1, List.of());
    }

    private static Outfit outfit(String id, int fabric, int trim, int detail) {
        return new Outfit(Identifier.fromNamespaceAndPath("mxt", id), 1, List.of(),
                List.of(new Choice<>(new NpcAppearance.Palette(fabric, trim, detail), 2),
                        new Choice<>(new NpcAppearance.Palette((fabric & 0xFEFEFE) >>> 1, trim, detail), 1)));
    }
}
