package com.iafenvoy.mxt.probe.creature;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.npc.entity.NpcEntity;
import com.iafenvoy.npc.state.InstanceData;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.iafenvoy.mxt.attachment.NpcAttachment;
import com.iafenvoy.mxt.data.cultivation.Cultivation;
import com.iafenvoy.mxt.data.cultivation.Technique;
import com.iafenvoy.mxt.data.npc.NpcAppearance;
import com.iafenvoy.mxt.data.npc.NpcProfile;
import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.probe.ProbeDefinitions;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtEntityTypes;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.npc.NpcActivities;
import com.iafenvoy.mxt.runtime.npc.NpcInteractions;
import com.iafenvoy.mxt.runtime.npc.NpcService;
import com.iafenvoy.npc.runtime.NpcRuntime;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.random.Weighted;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import java.util.*;
import java.util.stream.LongStream;

public final class NpcProbes {
    private static final String INITIALIZED = "mxt_test_npc_initialized";
    private static final String INITIALIZED_TWICE = "mxt_test_npc_initialized_twice";

    private NpcProbes() {}

    public static List<Probe> probes() {
        List<Probe> probes = new ArrayList<>(List.of(Probe.of("creature/npc_appearance", NpcProbes::appearance),
                Probe.of("creature/npc_role_groups", NpcProbes::roleGroups),
                Probe.of("creature/npc_weighted_initialization", NpcProbes::weightedInitialization),
                Probe.of("creature/npc_automatic_paths", NpcProbes::automaticCultivationPaths),
                Probe.of("creature/npc_named_spawn_paths", NpcProbes::namedSpawnPaths),
                Probe.of("creature/npc_initialize_action", NpcProbes::initializeAction),
                Probe.of("creature/npc_schedule", NpcProbes::schedule),
                Probe.of("creature/npc_binding", NpcProbes::binding),
                Probe.of("creature/npc_seated_dimensions", NpcProbes::seatedDimensions),
                Probe.of("creature/npc_patrol", NpcProbes::patrol),
                Probe.of("creature/npc_defense", NpcProbes::defense)));
        if (ModList.get().isLoaded("npco")) probes.add(Probe.of("creature/npco_cultivator", NpcProbes::npcoCultivator));
        return List.copyOf(probes);
    }

    private static void npcoCultivator(ProbeContext context) {
        ServerLevel level = context.level();
        NpcRuntime runtime = NpcRuntime.getOrCreate(context.server());
        String key = Objects.requireNonNull(runtime.summonActor(Identifier.parse("mxt_test:cultivator_probe"),
                level, Vec3.atBottomCenterOf(context.at(2, 2, 2)), 0));
        try {
            NpcEntity npc = Objects.requireNonNull(runtime.body(key));
            NpcAttachment attachment = npc.getData(MxtAttachments.NPC);
            List<Identifier> paths = attachment.rolledCultivationPaths().orElseThrow();
            context.expect("linked profile", attachment.profile(), Identifier.parse("mxt_test:npco_cultivator"));
            context.expect("one or two cultivation paths", paths.size() == 1 || paths.size() == 2, true);
            context.expect("initial spirit roots", npc.getData(MxtAttachments.SPIRIT_IDENTITY).spiritRoots().size(), 1);
            context.expect("initial learned techniques", npc.getData(MxtAttachments.TECHNIQUE).learnedTechniques().size(), 1);

            Holder<Aura> aura = context.require(MxtResourceKeys.AURA, "qi");
            npc.getData(MxtAttachments.CULTIVATION).setCultivationProgress(aura, 37.0D);
            runtime.removeBody(key, "probe");
            InstanceData instance = Objects.requireNonNull(runtime.state().findInstance(key));
            NpcEntity restored = Objects.requireNonNull(runtime.spawn(instance, level, null));
            boolean progressRestored = Math.abs(restored.getData(MxtAttachments.CULTIVATION).cultivationProgress(aura) - 37.0D) < 1.0E-9D;
            context.note("npco_cultivation_progress " + (progressRestored ? "OK" : "MISMATCH"));
            context.expect("rebuilt from a different entity", restored != npc, true);
            context.expect("cultivation progress restored", progressRestored, true);
            context.expect("cultivation paths restored", restored.getData(MxtAttachments.NPC).rolledCultivationPaths().orElseThrow(), paths);
            context.expect("spirit roots restored", restored.getData(MxtAttachments.SPIRIT_IDENTITY).spiritRoots().size(), 1);
            context.expect("learned techniques restored", restored.getData(MxtAttachments.TECHNIQUE).learnedTechniques().size(), 1);
        } finally {
            runtime.removeBody(key, "probe_cleanup");
            runtime.state().removeInstance(key);
        }
    }

    private static void appearance(ProbeContext context) {
        NpcProfile profile = context.require(MxtResourceKeys.NPC_PROFILE, "wanderer").value();
        NpcAppearance appearance = profile.appearance().roll(46L);
        context.expect("same seed preserves the selected parts", profile.appearance().roll(46L), appearance);
        List<NpcAppearance> sample = LongStream.range(0, 64).mapToObj(profile.appearance()::roll).toList();
        context.expect("arms include both variants", sample.stream().map(NpcAppearance::slim).distinct().count(), 2L);
        context.expect("faces vary", sample.stream().map(NpcAppearance::face).distinct().count(), 3L);
        context.expect("clothing colors vary within one profile", sample.stream().map(NpcAppearance::palette).distinct().count(), 2L);
        context.expect("waist choices include the empty choice", sample.stream().map(NpcAppearance::accessories).distinct().count(), 3L);
        NpcAttachment data = new NpcAttachment();
        Identifier id = Identifier.parse("mxt_test:wanderer");
        UUID student = new UUID(1L, 2L);
        data.bind(id, 46, appearance, Optional.empty());
        data.markInitialized();
        data.setFavor(student, 15);
        data.setPoint(id, GlobalPos.of(context.level().dimension(), context.at(2, 1, 2)));
        NpcAttachment restored = NpcAttachment.CODEC.codec().parse(NbtOps.INSTANCE,
                NpcAttachment.CODEC.codec().encodeStart(NbtOps.INSTANCE, data).getOrThrow()).getOrThrow();
        context.expect("persisted appearance matches the selected one", restored.appearance(), appearance);
        context.expect("persisted profile matches", restored.profile(), id);
        context.expect("favor survives save and load", restored.favor(student), 15);
        context.expect("unknown player starts neutral", restored.favor(new UUID(1L, 3L)), 0);
        context.expect("persistent point retains dimension and position", restored.point(id), data.point(id));
        ByteBuf buffer = Unpooled.buffer();
        try {
            NpcAppearance.STREAM_CODEC.encode(buffer, appearance);
            context.expect("tracking snapshot codec round trips", NpcAppearance.STREAM_CODEC.decode(buffer), appearance);
        } finally {
            buffer.release();
        }
    }

    private static void roleGroups(ProbeContext context) {
        NpcProfile profile = context.require(MxtResourceKeys.NPC_PROFILE, "wanderer").value();
        RegistryOps<JsonElement> ops = context.registries().createSerializationContext(JsonOps.INSTANCE);
        Codec<NpcProfile> codec = NpcProfile.DIRECT_CODEC;
        Identifier pathGroup = NpcProfile.CULTIVATION_PATH_GROUP;
        List<Identifier> paths = List.of(context.id("sword_cultivation"), context.id("talisman_cultivation"), context.id("alchemist"));
        leg(context, "one identity coexists with three cultivation paths", profile.roleGroups().equals(Map.of(
                Identifier.parse("mxt:identity"), List.of(context.id("wanderer")),
                pathGroup, paths)));
        leg(context, "weighted path entries and implicit unit weights decode together",
                profile.roleCandidates().get(pathGroup).stream().map(Weighted::weight).toList().equals(List.of(8, 1, 2)));

        NpcProfile shorthand = codec.parse(ops, JsonParser.parseString("""
                {"profession":["mxt_test:sword_cultivation","mxt_test:talisman_cultivation"],"groups":["mxt_test:guild"]}
                """)).getOrThrow();
        leg(context, "a shorthand list belongs to cultivation paths", shorthand.roleGroups().equals(Map.of(pathGroup, paths.subList(0, 2))));
        leg(context, "organization labels coexist with role groups", shorthand.groups().equals(List.of(context.id("guild"))));
        NpcProfile legacy = codec.parse(ops, JsonParser.parseString("""
                {"profession":"mxt_test:legacy"}
                """)).getOrThrow();
        leg(context, "a legacy ID becomes one cultivation path", legacy.roleGroups().equals(Map.of(pathGroup, List.of(context.id("legacy")))));

        NpcProfile mixed = codec.parse(ops, JsonParser.parseString("""
                {"profession":{
                  "mxt:cultivation_path":["mxt_test:sword_cultivation","mxt_test:talisman_cultivation"],
                  "mxt:profession":["mxt_test:alchemist","mxt_test:sword_cultivation"]}}
                """)).getOrThrow();
        leg(context, "legacy professions merge after current paths without duplicates", mixed.roleGroups().equals(Map.of(pathGroup, paths)));
        JsonObject encoded = codec.encodeStart(ops, mixed).getOrThrow().getAsJsonObject().getAsJsonObject("profession");
        leg(context, "encoding emits one cultivation path group", encoded.keySet().equals(Set.of(pathGroup.toString())));

        JsonObject fullGroups = new JsonObject();
        JsonArray currentPaths = new JsonArray();
        JsonArray oldProfessions = new JsonArray();
        for (int index = 0; index < 32; index++) {
            currentPaths.add("mxt_test:path_" + index);
            oldProfessions.add("mxt_test:profession_" + index);
        }
        fullGroups.add(pathGroup.toString(), currentPaths);
        fullGroups.add(NpcProfile.LEGACY_PROFESSION_GROUP.toString(), oldProfessions);
        Map<Identifier, List<Identifier>> merged = NpcProfile.ROLE_GROUPS_CODEC.parse(JsonOps.INSTANCE, fullGroups).getOrThrow();
        leg(context, "both full legacy groups fit in one cultivation path group", merged.get(pathGroup).size() == 64
                && NpcProfile.ROLE_GROUPS_CODEC.encodeStart(JsonOps.INSTANCE, merged).result().isPresent());
        leg(context, "the profession field may be omitted", codec.parse(ops, JsonParser.parseString("{}")).getOrThrow().roleGroups().isEmpty());
        JsonElement invalid = JsonParser.parseString("""
                {"profession":{"mxt:identity":["mxt_test:wanderer","mxt_test:wanderer"]}}
                """);
        leg(context, "duplicate IDs in the same role group are rejected", codec.parse(ops, invalid).error().isPresent());
        JsonElement zeroWeight = JsonParser.parseString("""
                {"profession":[{"data":"mxt_test:sword_cultivation","weight":0}]}
                """);
        leg(context, "zero-weight paths are rejected during decoding", codec.parse(ops, zeroWeight).error().isPresent());
        JsonElement excessiveWeight = JsonParser.parseString("""
                {"profession":{"mxt:cultivation_path":[{"data":"mxt_test:sword_cultivation","weight":1000001}]}}
                """);
        leg(context, "paths above the documented weight limit are rejected", codec.parse(ops, excessiveWeight).error().isPresent());
    }

    private static void weightedInitialization(ProbeContext context) {
        ServerLevel level = context.level();
        Holder<NpcProfile> profile = context.require(MxtResourceKeys.NPC_PROFILE, "mentor");
        CultivatorEntity npc = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), level);
        try {
            List<Weighted<Holder<Technique>>> pool = profile.value().initialization().random().techniques();
            List<Holder<Technique>> candidates = pool.stream().map(Weighted::value).toList();
            leg(context, "technique candidate weights are loaded", pool.stream().map(Weighted::weight).toList().equals(List.of(3, 1)));
            leg(context, "mentor profile binds on the first initialization", NpcService.bind(level, npc, profile, 12L));
            List<Holder<Technique>> learned = npc.getData(MxtAttachments.TECHNIQUE).learnedTechniques();
            Holder<Technique> fixed = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.SWORD_MANUAL);
            leg(context, "fixed technique and exactly one random technique are learned",
                    learned.contains(fixed) && learned.stream().filter(candidates::contains).count() == 1);
            leg(context, "rebinding does not grant a second random technique",
                    NpcService.bind(level, npc, profile, 23L)
                            && npc.getData(MxtAttachments.TECHNIQUE).learnedTechniques().stream().filter(candidates::contains).count() == 1);
        } finally {
            npc.discard();
        }
    }

    private static void schedule(ProbeContext context) {
        NpcProfile profile = context.require(MxtResourceKeys.NPC_PROFILE, "wanderer").value();
        context.expect("window crosses midnight", kind(profile, 0), NpcProfile.Kind.RETURN);
        context.expect("end excluded and next start included", kind(profile, 1000), NpcProfile.Kind.CULTIVATE);
        context.expect("higher priority window is selected", kind(profile, 2000), NpcProfile.Kind.IDLE);
        context.expect("high-priority window ends", kind(profile, 3000), NpcProfile.Kind.CULTIVATE);
        JsonElement json = JsonParser.parseString("""
                {"profession":"mxt_test:broken","schedule":[{"from":1,"to":2,"activity":"missing"}]}
                """);
        context.check("dangling activity gets rejected by the Codec",
                NpcProfile.DIRECT_CODEC.parse(context.registries().createSerializationContext(JsonOps.INSTANCE), json)
                        .error().isPresent());
    }

    private static void automaticCultivationPaths(ProbeContext context) {
        Identifier pathGroup = NpcProfile.CULTIVATION_PATH_GROUP;
        CultivatorEntity single = cultivatorWithPathCount(context, 1);
        CultivatorEntity dual = cultivatorWithPathCount(context, 2);
        try {
            NpcAttachment singleData = single.getData(MxtAttachments.NPC);
            Holder<NpcProfile> singleProfile = Objects.requireNonNull(NpcService.profile(context.level(), singleData));
            List<Identifier> singlePath = NpcService.roleGroups(singleProfile.value(), singleData).get(pathGroup);
            leg(context, "automatic generation can choose a single candidate", singlePath.size() == 1
                    && new HashSet<>(singleProfile.value().roleGroups().get(pathGroup)).containsAll(singlePath));

            NpcAttachment dualData = dual.getData(MxtAttachments.NPC);
            Holder<NpcProfile> dualProfile = Objects.requireNonNull(NpcService.profile(context.level(), dualData));
            List<Identifier> paths = NpcService.roleGroups(dualProfile.value(), dualData).get(pathGroup);
            List<Identifier> candidates = dualProfile.value().roleGroups().get(pathGroup);
            leg(context, "the rare draw chooses two distinct candidates", paths.size() == 2
                    && !paths.getFirst().equals(paths.getLast()) && new HashSet<>(candidates).containsAll(paths));
            Codec<NpcAttachment> codec = NpcAttachment.CODEC.codec();
            NpcAttachment restored = codec.parse(NbtOps.INSTANCE, codec.encodeStart(NbtOps.INSTANCE, dualData).getOrThrow()).getOrThrow();
            leg(context, "the drawn paths survive saving", NpcService.roleGroups(dualProfile.value(), restored).get(pathGroup).equals(paths));

            NpcService.reroll(context.level(), dual, 20L);
            leg(context, "rerolling appearance keeps the drawn paths", NpcService.roleGroups(dualProfile.value(), dualData).get(pathGroup).equals(paths));
            leg(context, "manual binding uses the full list", NpcService.bind(context.level(), single, singleProfile, 1L)
                    && NpcService.roleGroups(singleProfile.value(), singleData).get(pathGroup).equals(singleProfile.value().roleGroups().get(pathGroup)));
        } finally {
            single.discard();
            dual.discard();
        }
    }

    private static void namedSpawnPaths(ProbeContext context) {
        ServerLevel level = context.level();
        Vec3 position = Vec3.atBottomCenterOf(context.at(8, 1, 8));
        CommandSourceStack source = context.server().createCommandSourceStack().withLevel(level).withPosition(position);
        try {
            int result = context.server().getCommands().getDispatcher().execute("mxt npc spawn mxt_test:wanderer", source);
            leg(context, "named profile spawn succeeds", result == 1);
        } catch (CommandSyntaxException failure) {
            throw new IllegalStateException(failure);
        }

        List<CultivatorEntity> spawned = level.getEntitiesOfClass(CultivatorEntity.class, new AABB(position, position).inflate(1));
        try {
            leg(context, "named spawn creates one cultivator", spawned.size() == 1);
            if (spawned.size() != 1) return;
            NpcAttachment data = spawned.getFirst().getData(MxtAttachments.NPC);
            Identifier group = NpcProfile.CULTIVATION_PATH_GROUP;
            NpcProfile profile = context.require(MxtResourceKeys.NPC_PROFILE, "wanderer").value();
            List<Identifier> paths = NpcService.roleGroups(profile, data).getOrDefault(group, List.of());
            leg(context, "named spawn stores one or two distinct weighted paths",
                    data.profile().equals(context.id("wanderer")) && data.rolledCultivationPaths().isPresent()
                            && !paths.isEmpty() && paths.size() <= 2 && paths.stream().distinct().count() == paths.size()
                            && new HashSet<>(profile.roleGroups().get(group)).containsAll(paths));
            leg(context, "the named spawn action runs immediately on the registered cultivator",
                    spawned.getFirst().entityTags().contains(INITIALIZED));
        } finally {
            spawned.forEach(CultivatorEntity::discard);
        }
    }

    private static void initializeAction(ProbeContext context) {
        ServerLevel level = context.level();
        Holder<NpcProfile> profile = context.require(MxtResourceKeys.NPC_PROFILE, "wanderer");
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, context.registries());
        Vec3 position = Vec3.atBottomCenterOf(context.at(8, 1, 8));
        boolean saved = false;
        for (int seed = 0; seed < 128; seed++) {
            CultivatorEntity npc = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), level);
            npc.setPos(position);
            npc.getRandom().setSeed(seed);
            try {
                if (!level.addFreshEntity(npc) || !context.id("wanderer").equals(npc.getData(MxtAttachments.NPC).profile())) continue;
                leg(context, "the automatic spawn action runs once after world registration",
                        npc.entityTags().contains(INITIALIZED) && !npc.entityTags().contains(INITIALIZED_TWICE));
                npc.saveWithoutId(output);
                saved = true;
                break;
            } finally {
                npc.discard();
            }
        }
        leg(context, "automatic spawning selected the wanderer", saved);
        if (!saved) return;

        CultivatorEntity restored = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), level);
        try {
            restored.load(TagValueInput.create(ProblemReporter.DISCARDING, context.registries(), output.buildResult()));
            leg(context, "rejoining preserves the result without rerunning the action",
                    level.addFreshEntity(restored) && restored.entityTags().contains(INITIALIZED)
                            && !restored.entityTags().contains(INITIALIZED_TWICE));
            leg(context, "rebinding preserves the result without rerunning the action",
                    NpcService.bind(level, restored, profile, 18L) && !restored.entityTags().contains(INITIALIZED_TWICE));
        } finally {
            restored.discard();
        }
    }

    private static CultivatorEntity cultivatorWithPathCount(ProbeContext context, int count) {
        for (int seed = 0; seed < 128; seed++) {
            CultivatorEntity npc = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), context.level());
            npc.getRandom().setSeed(seed);
            NpcService.join(context.level(), npc, false);
            Optional<List<Identifier>> paths = npc.getData(MxtAttachments.NPC).rolledCultivationPaths();
            if (paths.isPresent() && paths.get().size() == count) return npc;
            npc.discard();
        }
        throw new AssertionError("No automatic cultivator with " + count + " cultivation paths");
    }

    private static NpcProfile.Kind kind(NpcProfile profile, int tick) {
        return Objects.requireNonNull(NpcActivities.scheduledActivity(profile, tick)).type();
    }

    private static void seatedDimensions(ProbeContext context) {
        CultivatorEntity npc = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), context.level());
        npc.setPos(Vec3.atBottomCenterOf(context.at(8, 1, 8)));
        double feet = npc.getY();
        float standingHeight = npc.getBbHeight();
        float standingEyes = npc.getEyeHeight();
        Holder<Cultivation> action = context.require(MxtResourceKeys.CULTIVATION, "free_meditation");
        context.check("cultivation starts", NpcService.startCultivation(npc, action) && npc.isSeatedCultivating());
        context.expect("seated hitbox is ten pixels shorter", npc.getBbHeight(), standingHeight - 10.0F / 16.0F);
        context.expect("seated eyes are ten pixels lower", npc.getEyeHeight(), standingEyes - 10.0F / 16.0F);
        context.expect("seated hitbox keeps its feet on the ground", npc.getBoundingBox().minY, feet);
        context.check("cultivation stops", NpcActivities.stopCultivating(npc) && !npc.isSeatedCultivating());
        context.expect("standing height is restored", npc.getBbHeight(), standingHeight);
        context.expect("standing eye height is restored", npc.getEyeHeight(), standingEyes);
        context.note("NPC seated dimensions checked");
    }

    private static void binding(ProbeContext context) {
        CultivatorEntity npc = Objects.requireNonNull(MxtEntityTypes.CULTIVATOR.get().create(context.level(), EntitySpawnReason.COMMAND));
        npc.setPos(Vec3.atBottomCenterOf(context.at(4, 1, 4)));
        Holder<NpcProfile> mentor = context.require(MxtResourceKeys.NPC_PROFILE, "mentor");
        context.check("profile binds before the spawn packet", NpcService.bind(context.level(), npc, mentor, 5));
        context.check("cultivator joins the actual level", context.level().addFreshEntity(npc));
        NpcAttachment data = npc.getData(MxtAttachments.NPC);
        context.expect("entity data exposes the stored appearance", npc.appearance(), data.appearance());
        Holder<Technique> technique = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.SWORD_MANUAL);
        context.check("initialization uses the actual learned techniques", npc.getData(MxtAttachments.TECHNIQUE).learnedTechniques().contains(technique));
        ServerPlayer player = context.player();
        player.setPos(Vec3.atBottomCenterOf(context.at(4, 1, 5)));
        context.check("teaching rejects a request without a valid session", !NpcInteractions.teach(player, 1, ProbeDefinitions.SWORD_MANUAL));
        context.check("rebind preserves the already learned technique",
                NpcService.bind(context.level(), npc, context.require(MxtResourceKeys.NPC_PROFILE, "wanderer"), 15)
                        && npc.getData(MxtAttachments.TECHNIQUE).learnedTechniques().contains(technique));
        npc.discard();
        context.check("discard untracks the cultivator", !NpcActivities.usesLevelTick(context.level(), npc));
    }

    private static void patrol(ProbeContext context) {
        ServerLevel level = context.level();
        for (int x = 7; x <= 21; x++) {
            for (int z = 9; z <= 15; z++) context.helper().setBlock(x, 1, z, Blocks.STONE);
        }
        BlockPos origin = context.at(10, 2, 12);
        BlockPos initial = context.at(19, 2, 12);
        BlockPos updated = context.at(8, 2, 12);
        CultivatorEntity npc = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), level);
        npc.setPos(Vec3.atBottomCenterOf(origin));
        Holder<NpcProfile> guard = context.require(MxtResourceKeys.NPC_PROFILE, "guard");
        context.check("guard profile binds", NpcService.bind(level, npc, guard, 2));
        Identifier second = context.id("guard_b");
        context.check("second point binds with the first missing",
                NpcService.setPoint(level, npc, second, GlobalPos.of(level.dimension(), initial)));
        context.check("patrolling NPC spawns", level.addFreshEntity(npc));

        context.after(12, () -> {
            leg(context, "missing first point does not prevent patrol to the second",
                    !npc.getNavigation().isDone() && initial.equals(npc.getNavigation().getTargetPos()));
            context.check("point update succeeds", NpcService.setPoint(level, npc, second, GlobalPos.of(level.dimension(), updated)));
        });
        context.after(16, () -> {
            leg(context, "point update replaces the live route before it completes",
                    !npc.getNavigation().isDone() && updated.equals(npc.getNavigation().getTargetPos()));
            Holder<Cultivation> method = context.require(MxtResourceKeys.CULTIVATION, "free_meditation");
            context.check("manual cultivation starts", NpcService.startCultivation(npc, method));
            leg(context, "taking a seat drops the route immediately", npc.getNavigation().isDone());
        });
        context.after(45, () -> {
            leg(context, "patrol leaves a manual cultivation session alone", npc.getNavigation().isDone() && npc.isSeatedCultivating());
            npc.discard();
            context.done();
        });
    }

    private static void defense(ProbeContext context) {
        ServerLevel level = context.level();
        CultivatorEntity npc = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), level);
        npc.setPos(Vec3.atBottomCenterOf(context.at(10, 2, 12)));
        npc.setNoGravity(true);
        context.check("guard profile binds for spawn",
                NpcService.bindForSpawn(level, npc, context.require(MxtResourceKeys.NPC_PROFILE, "guard"), 2));
        context.check("defending NPC spawns", level.addFreshEntity(npc));
        Pig hostile = Objects.requireNonNull(EntityType.PIG.create(level, EntitySpawnReason.COMMAND));
        hostile.setPos(npc.position().add(4, 0, 0));
        hostile.setNoAi(true);
        hostile.setNoGravity(true);
        context.check("attacker spawns", level.addFreshEntity(hostile));
        npc.setLastHurtByMob(hostile);
        npc.setYRot(0);
        Holder<Cultivation> method = context.require(MxtResourceKeys.CULTIVATION, "free_meditation");
        context.check("guard starts seated", NpcService.startCultivation(npc, method));
        context.check("environment inflicts damage", npc.hurtServer(level, level.damageSources().generic(), 2));
        leg(context, "taking damage interrupts the seated session immediately", !npc.isSeatedCultivating());
        float attackerHealth = hostile.getHealth();
        context.after(5, () -> leg(context, "environment damage does not engage a stale attacker",
                npc.getLookAngle().x < 0.5D && hostile.getHealth() == attackerHealth));
        context.after(25, () -> context.check("the attacker inflicts damage", npc.hurtServer(level, level.damageSources().mobAttack(hostile), 2)));
        context.after(28, () -> {
            leg(context, "the guard faces the current attacker before ability selection", npc.getLookAngle().x > 0.85D);
            leg(context, "the guard counterattack hits the current attacker", hostile.getHealth() == attackerHealth - 2.0F);
            npc.discard();
            hostile.discard();
            context.done();
        });
    }

    private static void leg(ProbeContext context, String name, boolean result) {
        context.check(name, result);
        context.note(name + ": " + (result ? "OK" : "MISMATCH"));
    }
}
