package com.iafenvoy.mxt.probe.cultivation;

import com.google.gson.JsonParser;
import com.iafenvoy.mxt.api.CultivationChain;
import com.iafenvoy.mxt.api.OngoingConsumption;
import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.attachment.FloatHoldingItemAttachment;
import com.iafenvoy.mxt.attachment.TechniqueAttachment;
import com.iafenvoy.mxt.attachment.TribulationAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.condition.builtin.entity.CultivatingEntityCondition;
import com.iafenvoy.mxt.data.cultivation.Cultivation;
import com.iafenvoy.mxt.data.cultivation.RealmStage;
import com.iafenvoy.mxt.data.cultivation.Technique;
import com.iafenvoy.mxt.entity.OfflineCultivatorEntity;
import com.iafenvoy.mxt.event.FriendEvent;
import com.iafenvoy.mxt.event.TerminalCultivationEvent;
import com.iafenvoy.mxt.probe.*;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtDataComponents;
import com.iafenvoy.mxt.registry.MxtItems;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.cultivation.*;
import com.iafenvoy.mxt.runtime.cultivation.CultivationAdvance.Request;
import com.iafenvoy.mxt.runtime.cultivation.CultivationAdvance.Stop;
import com.iafenvoy.mxt.runtime.cultivation.CultivationMethodService.CultivationStep;
import com.iafenvoy.mxt.runtime.resulting.MessageFailure;
import com.iafenvoy.mxt.runtime.resulting.failures.TechniqueFailure;
import com.iafenvoy.mxt.runtime.world.AuraPool;
import com.iafenvoy.mxt.runtime.world.AuraQueryCache;
import com.iafenvoy.mxt.runtime.world.AuraResult;
import com.iafenvoy.mxt.runtime.world.AuraService;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.condition.BiEntityCondition;
import com.iafenvoy.saturn.data.resource.Resource;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.runtime.resulting.Failure;
import com.iafenvoy.saturn.runtime.resulting.Failures;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.FormulaContexts;
import com.mojang.serialization.JsonOps;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;

/**
 * The cultivation-method pick: which method a body selects, what each of the three conditions answers, and what a
 * settlement does when one of them says no. One test per sub-scenario, against disposable probe bodies on the grid.
 *
 * <p>The old orchestration built its state up leg by leg; here each test sets up only what it reads, and the legs
 * that shared state (settlement, state, stop) stay together because one cannot be reached without the other.
 */
public final class CultivationProbes {
    private CultivationProbes() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.on(Probe.GRID, "cultivation/advance_barriers", CultivationProbes::advanceBarriers),
                Probe.on(Probe.GRID, "cultivation/advance", CultivationProbes::advance),
                Probe.on(Probe.GRID, "cultivation/advance_offline", CultivationProbes::advanceOffline),
                Probe.on(Probe.GRID, "cultivation/offline_extension", CultivationProbes::offlineExtension),
                Probe.on(Probe.GRID, "cultivation/offline_share", CultivationProbes::offlineShare),
                Probe.on(Probe.GRID, "cultivation/offline", CultivationProbes::offline),
                Probe.of("cultivation/chain_snapshot", CultivationProbes::chainSnapshot),
                Probe.of("cultivation/chain_snapshot_benchmark", CultivationProbes::chainBenchmark),
                Probe.on(Probe.GRID, "cultivation/method/baseline", CultivationProbes::baseline), Probe.on(Probe.GRID, "cultivation/method/technique", CultivationProbes::technique), Probe.on(Probe.GRID, "cultivation/method/attachment", CultivationProbes::attachment), Probe.on(Probe.GRID, "cultivation/method/upkeep", CultivationProbes::upkeep), Probe.on(Probe.GRID, "cultivation/method/pair", CultivationProbes::pair), Probe.on(Probe.GRID, "cultivation/method/partner", CultivationProbes::partner), Probe.on(Probe.GRID, "cultivation/method/actions", CultivationProbes::actions), Probe.on(Probe.GRID, "cultivation/method/pick", CultivationProbes::pick), Probe.on(Probe.GRID, "cultivation/method/forget", CultivationProbes::forget), Probe.on(Probe.GRID, "cultivation/method/mutual", CultivationProbes::mutual));
    }

    private static void advanceBarriers(ProbeContext context) {
        ServerPlayer player = context.player();
        ServerLevel level = player.level();
        MinecraftServer server = level.getServer();
        UUID id = player.getUUID();
        Holder<Cultivation> method = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.FREE_MEDITATION);
        CultivationAttachment spirit = player.getData(MxtAttachments.CULTIVATION);
        long now = level.getGameTime();
        spirit.startCultivation(method, now, now);
        FloatHoldingItemAttachment held = player.getData(MxtAttachments.FLOAT_HOLDING_ITEM);
        held.set(new ItemStack(Items.DIAMOND, 3));
        long cursor = CultivationAdvance.query(server, id).orElseThrow().cursor();
        OfflineProbeEvents.decision = id;
        OfflineProbeEvents.decisionTick = cursor + 2;
        try {
            Request request = new Request(UUID.randomUUID(), id, cursor, cursor + 10);
            CultivationAdvance.Receipt partial = CultivationAdvance.settle(server, request);
            context.expect("decision", partial.stop(), Stop.CHOICE);
            context.expect("safe prefix", partial.advanced(), 2L);
            context.expect("item protected", held.item().getCount(), 3);
            context.expect("advance next fee", spirit.nextCultivateTick(), now + method.value().tickInterval() - 2);
            Holder<Aura> qi = context.require(MxtResourceKeys.AURA, Identifier.parse("mxt_test:qi"));
            spirit.setCultivationProgress(qi, 100);
            Request next = new Request(request.operation(), id, partial.end(), request.until());
            CultivationAdvance.Receipt blocked = CultivationAdvance.settle(server, next);
            context.expect("breakthrough first", blocked.stop(), Stop.BREAKTHROUGH);
            context.expect("already at limit", blocked.advanced(), 0L);
            context.check("no forced breakthrough", spirit.realmStage(qi) == null);
            context.expect("zero result preserves stamp", CultivationAdvance.lastApplied(server, id).orElseThrow().end(), partial.end());
            context.expect("blocked receipt", CultivationAdvance.receipt(server, next).orElseThrow(), blocked);
            context.expect("no gaps", CultivationAdvance.preview(server,
                    new Request(UUID.randomUUID(), id, cursor + 6, cursor + 7)).stop(), Stop.GAP);
        } finally {
            OfflineProbeEvents.decision = null;
            held.clear();
            spirit.stopCultivation(method, 0);
        }
    }

    private static void advance(ProbeContext context) {
        ServerPlayer player = context.player();
        MinecraftServer server = player.level().getServer();
        UUID id = player.getUUID();
        Holder<Cultivation> method = context.require(MxtResourceKeys.CULTIVATION, Identifier.parse("mxt_test:advance"));
        Identifier fee = Identifier.parse("mxt_test:sword_mastery");
        Holder<Resource> resource = context.require(SaturnResourceKeys.RESOURCE, fee);
        ResourceHolderAttachment account = player.getData(SaturnAttachments.RESOURCE_HOLDER);
        account.set(resource, 5);
        CultivationAttachment spirit = player.getData(MxtAttachments.CULTIVATION);
        long now = player.level().getGameTime();
        spirit.startCultivation(method, now, now);
        CultivationAdvance.State state = CultivationAdvance.query(server, id).orElseThrow();
        context.check("online method and routes", state.online() && state.active() && !state.routes().isEmpty());
        Request request = new Request(UUID.randomUUID(), id, state.cursor(), state.cursor() + 10);
        CultivationAdvance.Receipt preview = CultivationAdvance.preview(server, request);
        context.expect("fee boundary " + preview, preview.advanced(), 4L);
        context.expect("first refusal", preview.stop(), Stop.INSUFFICIENT_RESOURCE);
        context.check("preview has no stamp", CultivationAdvance.lastApplied(server, id).isEmpty());
        context.expect("preview balance", account.get(resource), 5D);
        context.expect("preview schedule", spirit.nextCultivateTick(), now);
        context.check("preview has no receipt", CultivationAdvance.receipt(server, request).isEmpty());
        CultivationAdvance.Receipt result = CultivationAdvance.settle(server, request);
        context.expect("same simulation", result, preview);
        context.expect("actual partial endpoint", CultivationAdvance.lastApplied(server, id).orElseThrow(),
                new CultivationAttachment.AdvanceStamp(request.operation(), id, request.from() + 4));
        context.expect("two payments", result.fees().get(fee), 4D);
        context.expect("net movement", result.resources().get(fee), -4D);
        context.expect("replay", CultivationAdvance.settle(server, request), result);
        context.expect("read receipt", CultivationAdvance.receipt(server, request).orElseThrow(), result);
        context.expect("once", account.get(resource), 1D);
        Request overlap = new Request(UUID.randomUUID(), id, request.from(), request.until());
        context.expect("cross-operation overlap", CultivationAdvance.settle(server, overlap).stop(), Stop.STALE_INTERVAL);
        TribulationAttachment storm = player.getData(MxtAttachments.TRIBULATION);
        storm.start(context.require(MxtResourceKeys.TRIBULATION, Identifier.parse("mxt_test:probe_branch")), List.of(), 1);
        context.expect("active storm", CultivationAdvance.preview(server,
                new Request(UUID.randomUUID(), id, result.end(), result.end() + 2)).stop(), Stop.TRIBULATION);
        storm.clear();
        spirit.stopCultivation(method, 0);
    }

    private static void advanceOffline(ProbeContext context) {
        ServerPlayer player = context.player();
        ServerLevel level = player.level();
        MinecraftServer server = level.getServer();
        UUID id = player.getUUID();
        Holder<Cultivation> method = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.FREE_MEDITATION);
        CultivationAttachment spirit = player.getData(MxtAttachments.CULTIVATION);
        long now = level.getGameTime();
        spirit.startCultivation(method, now, now);
        OfflineCultivationService.onLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
        try {
            CultivationAdvance.State state = CultivationAdvance.query(server, id).orElseThrow();
            context.check("offline state", !state.online() && state.active());
            Request request = new Request(UUID.randomUUID(), id, state.cursor(), state.cursor() + 3);
            CultivationAdvance.Receipt receipt = CultivationAdvance.settle(server, request);
            context.expect("offline accepted " + receipt, receipt.advanced(), 3L);
            context.check("offline gains", !receipt.resources().isEmpty() || !receipt.progress().isEmpty());
            context.expect("live schedule untouched", spirit.nextCultivateTick(), now);
            OfflineCultivationService.onServerTick(new ServerTickEvent.Post(() -> true, server));
            context.expect("normal tick consumes one", CultivationAdvance.query(server, id).orElseThrow().cursor(), receipt.end() + 1);
            context.expect("normal tick overlap", CultivationAdvance.settle(server,
                    new Request(UUID.randomUUID(), id, receipt.end(), receipt.end() + 2)).stop(), Stop.STALE_INTERVAL);
            context.expect("late retry", CultivationAdvance.settle(server, request), receipt);
            CultivationAttachment.AdvanceStamp stamp = new CultivationAttachment.AdvanceStamp(request.operation(), id, receipt.end());
            context.expect("offline stamp", CultivationAdvance.lastApplied(server, id).orElseThrow(), stamp);
            context.check("player still isolated", spirit.lastAdvance().isEmpty());
            CultivationAdvance.State baseline = CultivationAdvance.query(server, id).orElseThrow();
            OfflineProbeEvents.paused = id;
            for (int i = 0; i < 60; i++)
                OfflineCultivationService.onServerTick(new ServerTickEvent.Post(() -> true, server));
            context.expect("paused state", CultivationAdvance.query(server, id).orElseThrow(), baseline);
            OfflineProbeEvents.paused = null;
            OfflineCultivationService.onServerTick(new ServerTickEvent.Post(() -> true, server));
            CultivationAdvance.State thawed = CultivationAdvance.query(server, id).orElseThrow();
            context.expect("thaw without catch-up", thawed.cursor(), baseline.cursor() + 1);
            OfflineProbeEvents.blocked = id;
            OfflineCultivationService.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
            UUID token = OfflineCultivationService.deferredSession(server, id).orElseThrow();
            context.expect("held receipt", OfflineProbeEvents.held.sessionId, token);
            context.expect("held stamp", OfflineProbeEvents.held.lastApplied.orElseThrow(), stamp);
            context.check("retry veto", !OfflineCultivationService.retryResume(player, token));
            OfflineProbeEvents.blocked = null;
            OfflineCultivationService.onLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
            OfflineCultivationService.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
            OfflineCultivationService.beforeTick(new ServerTickEvent.Pre(() -> true, server));
            OfflineCultivationService.onServerTick(new ServerTickEvent.Post(() -> true, server));
            context.expect("held state", CultivationAdvance.query(server, id).orElseThrow(), thawed);
            context.expect("held settlement", CultivationAdvance.settle(server,
                    new Request(UUID.randomUUID(), id, thawed.cursor(), thawed.cursor() + 1)).stop(), Stop.BUSY);
            context.check("no overwrite", player.getData(MxtAttachments.CULTIVATION) == spirit);
            context.check("stale retry", !OfflineCultivationService.retryResume(player, UUID.randomUUID()));
            context.check("explicit retry", OfflineCultivationService.retryResume(player, token));
            context.check("single delivery", !OfflineCultivationService.retryResume(player, token));
            context.expect("resume stamp", CultivationAdvance.lastApplied(server, id).orElseThrow(), stamp);
            context.expect("player copy", player.getData(MxtAttachments.CULTIVATION).copy().lastAdvance().orElseThrow(), stamp);
            TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, context.registries());
            player.saveWithoutId(output);
            player.removeData(MxtAttachments.CULTIVATION);
            player.load(TagValueInput.create(ProblemReporter.DISCARDING, context.registries(), output.buildResult()));
            context.expect("player save", player.getData(MxtAttachments.CULTIVATION).lastAdvance().orElseThrow(), stamp);
        } finally {
            OfflineProbeEvents.paused = OfflineProbeEvents.blocked = null;
            OfflineProbeEvents.held = null;
            OfflineCultivationService.deferredSession(server, id).ifPresent(token -> OfflineCultivationService.retryResume(player, token));
            OfflineCultivationService.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
            player.getData(MxtAttachments.CULTIVATION).stopCultivation(method, 0);
        }
    }

    private static void offlineExtension(ProbeContext context) {
        ServerPlayer player = context.player();
        Holder<Cultivation> method = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.FREE_MEDITATION);
        long now = player.level().getGameTime();
        player.getData(MxtAttachments.CULTIVATION).startCultivation(method, now, now);
        try {
            OfflineProbeEvents.excluded = player.getUUID();
            OfflineCultivationService.onLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
            context.check("online-only exclusion", !OfflineProbeEvents.bodies.containsKey(player.getUUID()));
            OfflineProbeEvents.excluded = null;
            OfflineProbeEvents.tracking = player.getUUID();
            OfflineProbeEvents.resumed = 0;
            OfflineCultivationService.onLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
            OfflineCultivationService.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
            context.expect("extension round trip", OfflineProbeEvents.resumed, 42);
        } finally {
            OfflineProbeEvents.excluded = OfflineProbeEvents.tracking = null;
            OfflineCultivationService.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
            player.getData(MxtAttachments.CULTIVATION).stopCultivation(method, 0);
        }
    }

    private static void offlineShare(ProbeContext context) {
        ServerPlayer player = context.player();
        ServerLevel level = player.level();
        Holder<Aura> qi = context.require(MxtResourceKeys.AURA, ProbeDefinitions.QI);
        Holder<Cultivation> method = context.require(MxtResourceKeys.CULTIVATION, Identifier.parse("mxt_test:offline_share"));
        long now = level.getGameTime();
        BlockPos pos = player.blockPosition();
        AuraService.getPositionAura(level, pos);
        Int2ObjectMap<Map<Holder<Aura>, AuraPool>> sections = level.getChunkAt(pos).getData(MxtAttachments.AURA_CHUNK).auras();
        int section = pos.getY() >> 4;
        AuraPool stock = AuraPool.natural(2, 2, 0);
        Map<Holder<Aura>, AuraPool> previous = sections.put(section, new LinkedHashMap<>(Map.of(qi, stock)));
        AuraQueryCache.invalidateResults(level);
        CultivationAttachment spirit = player.getData(MxtAttachments.CULTIVATION);
        spirit.startCultivation(method, now, now);
        try {
            OfflineCultivationService.onLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
            OfflineCultivatorEntity avatar = level.getEntitiesOfClass(OfflineCultivatorEntity.class, player.getBoundingBox().inflate(2),
                    a -> player.getUUID().equals(a.playerId())).getFirst();
            // The still-connected probe player is a second, equally priced claimant.
            LivingEntity body = OfflineProbeEvents.bodies.remove(player.getUUID());
            context.check("isolated account", avatar.getData(SaturnAttachments.RESOURCE_HOLDER) != body.getData(SaturnAttachments.RESOURCE_HOLDER));
            AuraDistributionService.prepare(level, List.of(body));
            context.expect("online half", AuraDistributionService.take(player).orElseThrow().get(qi), 1.0D);
            OfflineCultivationService.report(level, avatar);
            OfflineCultivationService.onServerTick(new ServerTickEvent.Post(() -> true, level.getServer()));
            context.expect("avatar debits its half", stock.amount(), 1.0D);
            ResourceHolderAttachment account = body.getData(SaturnAttachments.RESOURCE_HOLDER);
            Holder<Resource> resource = qi.value().resource();
            context.expect("display receives nothing", avatar.getData(SaturnAttachments.RESOURCE_HOLDER).get(resource), 0.0D);
            context.expect("avatar receives scaled gain", account.get(resource), 1.0D);
            body.getData(MxtAttachments.CULTIVATION).scheduleCultivateTick(now);
            OfflineCultivationService.onServerTick(new ServerTickEvent.Post(() -> true, level.getServer()));
            context.expect("no report leaves live pool alone", stock.amount(), 1.0D);
            context.check("cached share still pays", account.get(resource) > 1.0D);
        } finally {
            if (previous == null) sections.remove(section);
            else sections.put(section, previous);
            AuraQueryCache.invalidateResults(level);
            OfflineCultivationService.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
            player.getData(MxtAttachments.CULTIVATION).stopCultivation(method, 0);
        }
    }

    private static void offline(ProbeContext context) {
        ServerPlayer player = context.player();
        ServerLevel level = player.level();
        Holder<Cultivation> method = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.FREE_MEDITATION);
        CultivationAttachment spirit = player.getData(MxtAttachments.CULTIVATION);
        long now = level.getGameTime();
        Holder<Attribute> speed = Attributes.MOVEMENT_SPEED;
        AttributeModifier modifier = new AttributeModifier(Identifier.parse("mxt_test:offline_speed"),
                0.125D, AttributeModifier.Operation.ADD_VALUE);
        player.getAttribute(speed).addTransientModifier(modifier);
        spirit.startCultivation(method, now, now);
        OfflineCultivationService.onLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
        try {
            LivingEntity body = OfflineProbeEvents.bodies.get(player.getUUID());
            context.expect("equipment modifier", body.getAttributeValue(speed), player.getAttributeValue(speed));
            player.getAttribute(speed).removeModifier(modifier.id());
            context.check("detached modifier", body.getAttributeValue(speed) > player.getAttributeValue(speed));
            List<OfflineCultivatorEntity> avatars = level.getEntitiesOfClass(OfflineCultivatorEntity.class, player.getBoundingBox().inflate(2),
                    a -> player.getUUID().equals(a.playerId()));
            context.expect("one visible avatar", avatars.size(), 1);
            OfflineCultivatorEntity avatar = avatars.getFirst();
            context.check("independent UUID", !avatar.getUUID().equals(player.getUUID()));
            context.check("bound report", OfflineCultivationService.report(level, avatar));
            OfflineCultivationService.onServerTick(new ServerTickEvent.Post(() -> true, level.getServer()));
            context.expect("player untouched", spirit.nextCultivateTick(), now);
            avatar.discard();
            OfflineCultivationService.beforeTick(new ServerTickEvent.Pre(() -> true, level.getServer()));
            context.check("retired report rejected", !OfflineCultivationService.report(level, avatar));
            OfflineCultivationService.onServerTick(new ServerTickEvent.Post(() -> true, level.getServer()));
        } finally {
            OfflineCultivationService.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
        }
        CultivationAttachment resumed = player.getData(MxtAttachments.CULTIVATION);
        context.expect("offline schedule", resumed.nextCultivateTick(), now + method.value().tickInterval());
        context.check("mode preserved", resumed.cultivating());
        context.check("receipt stored", player.getPersistentData().getCompoundOrEmpty(Player.PERSISTED_NBT_TAG)
                .contains("mxt:offline_receipt"));
        resumed.stopCultivation(method, 0);
        OfflineCultivationService.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));

        context.check("consumed once", !player.getData(MxtAttachments.CULTIVATION).cultivating());
    }

    private static void chainSnapshot(ProbeContext context) {
        Identifier aura = Identifier.parse("mxt_test:flight_training");
        CultivationChain chain = CultivationChain.find(context.registries(), aura).orElseThrow();
        report(context, "cultivation chain: shared index", chain.isCurrent()
                && chain == CultivationChain.inspect(context.registries(), aura).chain().orElseThrow());
        CultivationChain.Stage first = chain.stages().getFirst();
        CultivationChain.Stage tail = chain.stages().getLast();
        Holder<RealmStage> last = context.require(MxtResourceKeys.REALM_STAGE, tail.id());
        Holder<Aura> energy = context.require(MxtResourceKeys.AURA, aura);
        CultivationAttachment spirit = new CultivationAttachment();
        spirit.setRealmStage(last);
        context.expect("terminal closed by default", CultivationService.remainingProgressForChain(spirit, energy, FormulaContext.EMPTY), 0.0);
        Consumer<TerminalCultivationEvent> offer = event -> {
            if (event.cultivation != spirit) return;
            event.offer(Double.NaN);
            event.offer(40);
            event.offer(60);
        };
        NeoForge.EVENT_BUS.addListener(offer);
        try {
            context.expect("terminal limit", CultivationService.remainingProgressForChain(spirit, energy, FormulaContext.EMPTY), 40.0);
            context.expect("terminal overflow", CultivationService.addProgressForChain(spirit, energy, 47, FormulaContext.EMPTY), 40.0);
            context.expect("terminal full", CultivationService.addProgressForChain(spirit, energy, 1, FormulaContext.EMPTY), 0.0);
            context.check("no fictitious successor", chain.next(tail.id()).isEmpty());
        } finally {
            NeoForge.EVENT_BUS.unregister(offer);
        }
        context.expect("removing limit preserves progress", spirit.cultivationProgress(energy), 40.0);
        Identifier mid = Identifier.parse("mxt_test:flight_training_mid");
        report(context, "cultivation chain: navigation and ratio", chain.isCurrent() && chain.auraId().equals(aura)
                && chain.next(first.id()).orElseThrow().id().equals(mid) && chain.previous(mid).orElseThrow().equals(first)
                && chain.previous(first.id()).isEmpty() && chain.next(tail.id()).isEmpty()
                && close(chain.progressRatio(35).orElseThrow(), .5) && chain.progressRatio(50).isEmpty());
        report(context, "cultivation chain: assessment", chain.assess(mid, 19) == CultivationChain.Assessment.INSUFFICIENT_PROGRESS
                && chain.assess(mid, 20) == CultivationChain.Assessment.ELIGIBLE
                && chain.assess(mid, Double.NaN) == CultivationChain.Assessment.INVALID_PROGRESS
                && chain.assess(aura, 20) == CultivationChain.Assessment.UNKNOWN_STAGE
                && CultivationChain.inspect(context.registries(), Identifier.parse("mxt_test:missing_aura"))
                .failure().orElseThrow() == CultivationChain.Failure.UNKNOWN_AURA);
        Identifier foundation = Identifier.parse("mxt_test:foundation");
        CultivationChain qi = CultivationChain.find(context.registries(), Identifier.parse("mxt_test:qi")).orElseThrow();
        CultivationChain.Requirements entry = qi.requirements(foundation).orElseThrow();
        report(context, "cultivation chain: contextual gates remain unknown", entry.conditions().size() == 1
                && entry.costs().size() == 1 && entry.tribulation().isPresent()
                && qi.assess(foundation, 100) == CultivationChain.Assessment.REQUIRES_CONTEXT
                && CultivationChain.focusGroup(context.registries(), Identifier.parse("mxt_test:focus_one"))
                .orElseThrow().equals(Identifier.parse("mxt_test:spirit_power")));
        CultivationChain.Position below = chain.position(19).orElseThrow();
        CultivationChain.Position entered = chain.position(20).orElseThrow();
        report(context, "cultivation chain: entry thresholds",
                chain.stages().size() == 3 && close(first.baseExperience(), 0) && close(first.requiredProgress(), 10)
                        && close(tail.baseExperience(), 50) && close(tail.maximumProgress(), 30));
        report(context, "cultivation chain: boundary and minor stages",
                below.stage().equals(first) && below.minorStage().orElse(-1) == 1
                        && entered.stage().index() == 1 && close(entered.progress(), 0)
                        && entered.minorStage().orElse(-1) == 0 && chain.position(50).orElseThrow().minorStage().isEmpty());
        report(context, "cultivation chain: caller ceiling and invalid inputs",
                close(chain.advance(18, 5, 19), 19) && close(chain.advance(18, 5, 50), 23)
                        && close(chain.advance(20, 1, 19), 20) && close(chain.advance(18, Double.NaN, 50), 18)
                        && chain.position(-1).isEmpty()
                        && CultivationChain.find(context.registries(), Identifier.parse("mxt_test:missing_aura")).isEmpty());
    }

    private static void chainBenchmark(ProbeContext context) {
        Identifier aura = Identifier.parse("mxt_test:flight_training");
        CultivationChain chain = CultivationChain.find(context.registries(), aura).orElseThrow();
        RuntimeBenchmarks.measure(context, "cultivation position", 100_000, i -> chain.position(i % 100).orElseThrow().stage().index(), 130_000);
        RuntimeBenchmarks.measure(context, "cultivation cached lookup", 10_000, i -> CultivationChain.find(context.registries(), aura)
                .orElseThrow().stages().size(), 30_000);
    }

    // 1. Asking starts nothing, and the method that asks for nothing (requirement ②) answers for a body with no
    // technique at all: a joined body already carries an empty record, so the claim is that no session was written.
    // 2. A method whose own condition says no is neither selectable nor usable.
    private static void baseline(ProbeContext context) {
        Holder<Cultivation> gated = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.TECHNIQUE_MEDITATION);
        LivingEntity solo = spawnProbe(context, context.grid(0));
        List<LivingEntity> probes = new ArrayList<>();
        for (LivingEntity probe : Collections.singletonList(solo)) if (probe != null) probes.add(probe);
        if (!created(context, probes, 1)) return;
        assert solo != null;
        try {
            boolean pickedFree = picks(CultivationModeService.select(solo, contextOf(solo)), ProbeDefinitions.FREE_MEDITATION);
            boolean untouched = solo.getExistingData(MxtAttachments.CULTIVATION).map(spirit -> !spirit.cultivating() && spirit.cultivation().isEmpty()).orElse(true);
            report(context, "cultivation probe: baseline pick=" + pickedFree + " attach=" + !untouched, pickedFree && untouched);

            boolean gatedOut = !asks(gated, solo) && !gated.value().startCondition().test(solo, contextOf(solo));
            report(context, "cultivation probe: gated_out=" + gatedOut, gatedOut);
        } finally {
            for (LivingEntity probe : probes) probe.discard();
        }
    }

    // 3. mxt:technique reads the learned list: the tag entry, the named entry, all of them, and none.
    private static void technique(ProbeContext context) {
        Holder<Cultivation> gated = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.TECHNIQUE_MEDITATION);
        Holder<Cultivation> named = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.NAMED_MEDITATION);
        Holder<Cultivation> strict = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.STRICT_MEDITATION);
        Holder<Cultivation> worldly = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.WORLDLY_MEDITATION);
        Holder<Technique> breathing = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.TECHNIQUE);
        Holder<Technique> sword = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.SWORD_MANUAL);
        LivingEntity learner = spawnProbe(context, context.grid(1));
        List<LivingEntity> probes = new ArrayList<>();
        for (LivingEntity probe : Collections.singletonList(learner)) if (probe != null) probes.add(probe);
        if (!created(context, probes, 1)) return;
        assert learner != null;
        try {
            boolean noneLearned = !asks(named, learner) && !asks(strict, learner) && asks(worldly, learner);
            boolean learnedBreathing = TechniqueService.learn(learner, learner.getData(MxtAttachments.TECHNIQUE), breathing, contextOf(learner)).getFailure().isEmpty();
            boolean tagOnly = asks(gated, learner) && !asks(named, learner) && !asks(strict, learner) && !asks(worldly, learner);
            boolean learnedSword = TechniqueService.learn(learner, learner.getData(MxtAttachments.TECHNIQUE), sword, contextOf(learner)).getFailure().isEmpty();
            boolean allOf = asks(named, learner) && asks(strict, learner);
            report(context, "cultivation probe: technique none=" + noneLearned + " learned=" + (learnedBreathing && learnedSword) + " tag=" + tagOnly + " all=" + allOf, noneLearned && learnedBreathing && tagOnly && learnedSword && allOf);
        } finally {
            for (LivingEntity probe : probes) probe.discard();
        }
    }

    // 4. What the attachment holds is a record, not a preference: the moment a higher-priority method becomes
    // applicable the pick moves, while the stored one is still the one running.
    private static void attachment(ProbeContext context) {
        Holder<Cultivation> free = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.FREE_MEDITATION);
        Holder<Technique> breathing = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.TECHNIQUE);
        LivingEntity veteran = spawnProbe(context, context.grid(2));
        List<LivingEntity> probes = new ArrayList<>();
        for (LivingEntity probe : Collections.singletonList(veteran)) if (probe != null) probes.add(probe);
        if (!created(context, probes, 1)) return;
        assert veteran != null;
        try {
            CultivationAttachment veteranSpirit = veteran.getData(MxtAttachments.CULTIVATION);
            boolean seatedFree = started(CultivationModeService.start(veteran, veteranSpirit, free, contextOf(veteran))) && runs(veteranSpirit, ProbeDefinitions.FREE_MEDITATION);
            TechniqueService.learn(veteran, veteran.getData(MxtAttachments.TECHNIQUE), breathing, contextOf(veteran));
            boolean movedOn = picks(CultivationModeService.select(veteran, contextOf(veteran)), ProbeDefinitions.TECHNIQUE_MEDITATION) && runs(veteranSpirit, ProbeDefinitions.FREE_MEDITATION);
            CultivationModeService.stop(veteran, veteranSpirit, free);
            report(context, "cultivation probe: attachment seated=" + seatedFree + " moved=" + movedOn + " still_running=" + veteranSpirit.cultivating(), seatedFree && movedOn && !veteranSpirit.cultivating());
        } finally {
            for (LivingEntity probe : probes) probe.discard();
        }
    }

    // 5. What admits a body is start_condition plus the yield condition, never the upkeep one: A sits down while B
    // is not cultivating, and the first settlement aborts on that very upkeep condition.
    private static void upkeep(ProbeContext context) {
        long now = context.level().getGameTime();
        Holder<Cultivation> dual = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.DUAL_MEDITATION);
        Holder<Technique> breathing = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.TECHNIQUE);
        ItemStack carrier = techniqueBook(breathing);
        LivingEntity seatA = spawnProbe(context, context.grid(3));
        LivingEntity seatB = spawnProbe(context, context.grid(3).offset(3, 0, 0));
        List<LivingEntity> probes = new ArrayList<>();
        for (LivingEntity probe : Arrays.asList(seatA, seatB)) if (probe != null) probes.add(probe);
        if (!created(context, probes, 2)) return;
        assert seatA != null;
        assert seatB != null;
        seatB.setItemInHand(InteractionHand.MAIN_HAND, carrier.copy());
        Set<UUID> friends = friends(probes);
        Consumer<FriendEvent.Relation> relation = relations(friends, new HashSet<>());
        NeoForge.EVENT_BUS.addListener(relation);
        try {
            CultivationAttachment seatSpirit = seatA.getData(MxtAttachments.CULTIVATION);
            boolean yieldHolds = asks(dual, seatA);
            boolean upkeepFalse = !dual.value().tickCondition().test(seatA, contextOf(seatA));
            boolean seated = started(CultivationModeService.start(seatA, seatSpirit, dual, contextOf(seatA)));
            OngoingConsumption.Quote demand = OngoingConsumption.query(seatA);
            context.expect("cultivation resource demand", demand.perSecond(
                    OngoingConsumption.Kind.RESOURCE, ProbeDefinitions.WATER_POWER), 1.0);
            Result<CultivationStep> upkeepTick = tickCultivation(seatA, seatSpirit, dual, now);
            boolean aborted = !seatSpirit.cultivating() && reason(upkeepTick) == Failures.CONDITIONS && named(upkeepTick, "the partner is gone");
            report(context, "cultivation probe: upkeep yield=" + yieldHolds + " false=" + upkeepFalse + " seated=" + seated + " failure=" + reason(upkeepTick) + " reason=" + (upkeepTick.getFailure().map(failure -> failure.message().getString()).orElse("none")), yieldHolds && upkeepFalse && seated && aborted);
        } finally {
            NeoForge.EVENT_BUS.unregister(relation);
            for (LivingEntity probe : probes) probe.discard();
        }
    }

    // 6. Two bodies each hold a manual, so both sit down: the yield test asks what the partner holds, not whether
    // the partner is already seated. The two resources have flat maxima, so nothing here needs a realm.
    // 7. Taking the manual away turns the due settlement into a no-op, and the same settlement yields once it is back.
    // 9. mxt:cultivating reads the run that is on the body, and can name one method.
    // 11. Both sessions of the pair are put away by the stored method, and the method that asks for nothing still
    // answers for a body that has techniques (the regression baseline of requirement ②).
    private static void pair(ProbeContext context) {
        long now = context.level().getGameTime();
        Holder<Cultivation> free = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.FREE_MEDITATION);
        Holder<Cultivation> dual = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.DUAL_MEDITATION);
        Holder<Technique> breathing = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.TECHNIQUE);
        Holder<Technique> sword = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.SWORD_MANUAL);
        Holder<Resource> waterPower = context.require(SaturnResourceKeys.RESOURCE, ProbeDefinitions.WATER_POWER);
        Holder<Resource> mastery = context.require(SaturnResourceKeys.RESOURCE, ProbeDefinitions.SWORD_MASTERY);
        ItemStack carrier = techniqueBook(breathing);
        LivingEntity runA = spawnProbe(context, context.grid(4));
        LivingEntity runB = spawnProbe(context, context.grid(4).offset(3, 0, 0));
        LivingEntity learner = spawnProbe(context, context.grid(1));
        LivingEntity solo = spawnProbe(context, context.grid(0));
        LivingEntity lonely = spawnProbe(context, context.grid(8));
        List<LivingEntity> probes = new ArrayList<>();
        for (LivingEntity probe : Arrays.asList(runA, runB, learner, solo, lonely))
            if (probe != null) probes.add(probe);
        if (!created(context, probes, 5)) return;
        assert runA != null;
        assert runB != null;
        assert learner != null;
        assert solo != null;
        assert lonely != null;
        for (LivingEntity probe : Arrays.asList(runA, runB))
            probe.setItemInHand(InteractionHand.MAIN_HAND, carrier.copy());
        // The baseline leg reads a body that has techniques, which is what its own source leg taught a learner.
        TechniqueService.learn(learner, learner.getData(MxtAttachments.TECHNIQUE), breathing, contextOf(learner));
        TechniqueService.learn(learner, learner.getData(MxtAttachments.TECHNIQUE), sword, contextOf(learner));
        Set<UUID> friends = friends(probes);
        Consumer<FriendEvent.Relation> relation = relations(friends, new HashSet<>());
        NeoForge.EVENT_BUS.addListener(relation);
        try {
            CultivationAttachment runSpiritA = runA.getData(MxtAttachments.CULTIVATION);
            CultivationAttachment runSpiritB = runB.getData(MxtAttachments.CULTIVATION);
            ResourceHolderAttachment runResources = runA.getData(SaturnAttachments.RESOURCE_HOLDER);
            ResourceHolderAttachment otherResources = runB.getData(SaturnAttachments.RESOURCE_HOLDER);
            ProbeKit.ensureResource(runA, runResources, waterPower, 10.0D);
            ProbeKit.ensureResource(runA, runResources, mastery, 0.0D);
            ProbeKit.ensureResource(runB, otherResources, waterPower, 10.0D);
            boolean bothSeated = started(CultivationModeService.start(runA, runSpiritA, dual, contextOf(runA))) && started(CultivationModeService.start(runB, runSpiritB, dual, contextOf(runB)));
            Result<CultivationStep> firstA = tickCultivation(runA, runSpiritA, dual, now);
            Result<CultivationStep> firstB = tickCultivation(runB, runSpiritB, dual, now);
            boolean bothPaid = progressed(firstA) && progressed(firstB) && close(runResources.get(waterPower), 9.0D) && close(runResources.get(mastery), 1.0D);
            report(context, "cultivation probe: pair seated=" + bothSeated + " progressed=" + progressed(firstA) + "/" + progressed(firstB) + " power=" + runResources.get(waterPower) + " mastery=" + runResources.get(mastery), bothSeated && bothPaid);

            ItemStack held = runB.getMainHandItem().copy();
            runB.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            long due = runSpiritA.nextCultivateTick();
            double powerBefore = runResources.get(waterPower);
            double masteryBefore = runResources.get(mastery);
            Result<CultivationStep> skipped = tickCultivation(runA, runSpiritA, dual, due);
            boolean noYield = waiting(skipped) && !progressed(skipped) && runSpiritA.cultivating() && close(runResources.get(waterPower), powerBefore) && close(runResources.get(mastery), masteryBefore) && runSpiritA.nextCultivateTick() == due;
            runB.setItemInHand(InteractionHand.MAIN_HAND, held);
            Result<CultivationStep> resumed = tickCultivation(runA, runSpiritA, dual, due);
            boolean yieldsAgain = progressed(resumed) && close(runResources.get(waterPower), powerBefore - 1.0D) && close(runResources.get(mastery), masteryBefore + 1.0D) && runSpiritA.nextCultivateTick() == due + 20L;
            report(context, "cultivation probe: skipped waiting=" + waiting(skipped) + " resumed=" + yieldsAgain + " power=" + runResources.get(waterPower) + " mastery=" + runResources.get(mastery) + " next_in=" + (runSpiritA.nextCultivateTick() - due), noYield && yieldsAgain);

            boolean state = new CultivatingEntityCondition(Optional.empty()).test(runA, contextOf(runA)) && new CultivatingEntityCondition(Optional.of(dual)).test(runB, contextOf(runB)) && !new CultivatingEntityCondition(Optional.of(free)).test(runA, contextOf(runA)) && !new CultivatingEntityCondition(Optional.empty()).test(lonely, contextOf(lonely));
            report(context, "cultivation probe: state=" + state, state);

            CultivationModeService.stop(runA, runSpiritA, dual);
            CultivationModeService.stop(runB, runSpiritB, dual);
            boolean baselineKept = asks(free, learner) && asks(free, solo);
            report(context, "cultivation probe: stop runs=" + runSpiritA.cultivating() + "/" + runSpiritB.cultivating() + " baseline=" + baselineKept, !runSpiritA.cultivating() && !runSpiritB.cultivating() && baselineKept);
        } finally {
            NeoForge.EVENT_BUS.unregister(relation);
            for (LivingEntity probe : probes) probe.discard();
        }
    }

    // 8. mxt:partner asks about the candidate: the manual has to be in the partner's own hand, the partner has to
    // be inside the range, and count decides how many of them there may be.
    private static void partner(ProbeContext context) {
        Holder<Cultivation> dual = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.DUAL_MEDITATION);
        Holder<Technique> breathing = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.TECHNIQUE);
        ItemStack carrier = techniqueBook(breathing);
        LivingEntity bareA = spawnProbe(context, context.grid(5));
        LivingEntity bareB = spawnProbe(context, context.grid(5).offset(3, 0, 0));
        LivingEntity crowdA = spawnProbe(context, context.grid(6));
        LivingEntity crowd1 = spawnProbe(context, context.grid(6).offset(3, 0, 0));
        LivingEntity crowd2 = spawnProbe(context, context.grid(6).offset(0, 0, 3));
        LivingEntity crowd3 = spawnProbe(context, context.grid(6).offset(3, 0, 3));
        LivingEntity rangeA = spawnProbe(context, context.grid(7));
        LivingEntity rangeFar = spawnProbe(context, context.grid(7).above(8));
        LivingEntity lonely = spawnProbe(context, context.grid(8));
        List<LivingEntity> probes = new ArrayList<>();
        for (LivingEntity probe : Arrays.asList(bareA, bareB, crowdA, crowd1, crowd2, crowd3, rangeA, rangeFar, lonely))
            if (probe != null) probes.add(probe);
        if (!created(context, probes, 9)) return;
        assert bareA != null;
        assert bareB != null;
        assert crowdA != null;
        assert crowd1 != null;
        assert crowd2 != null;
        assert crowd3 != null;
        assert rangeA != null;
        assert rangeFar != null;
        assert lonely != null;
        for (LivingEntity probe : Arrays.asList(bareA, crowd1, crowd2, crowd3, rangeFar))
            probe.setItemInHand(InteractionHand.MAIN_HAND, carrier.copy());
        // The two extra crowd members join the friend pool only for the count leg.
        Set<UUID> friends = friends(probes);
        friends.remove(crowd2.getUUID());
        friends.remove(crowd3.getUUID());
        Consumer<FriendEvent.Relation> relation = relations(friends, new HashSet<>());
        NeoForge.EVENT_BUS.addListener(relation);
        try {
            boolean manualOnPartner = !asks(dual, bareA);
            boolean outOfRange = !asks(dual, rangeA);
            boolean noPartner = !asks(dual, lonely);
            boolean onePartner = asks(dual, crowdA);
            friends.add(crowd2.getUUID());
            friends.add(crowd3.getUUID());
            boolean tooMany = !asks(dual, crowdA);
            report(context, "cultivation probe: partner manual=" + !manualOnPartner + " far=" + outOfRange + " none=" + noPartner + " one=" + onePartner + " crowd=" + tooMany, manualOnPartner && outOfRange && noPartner && onePartner && tooMany);
        } finally {
            NeoForge.EVENT_BUS.unregister(relation);
            for (LivingEntity probe : probes) probe.discard();
        }
    }

    // 10. The two actions are the pack's own way in and out: the first picks, the second stops and writes the
    // method's own cooldown, which a restart inside it runs into and one after it does not.
    private static void actions(ProbeContext context) {
        long now = context.level().getGameTime();
        Holder<Cultivation> free = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.FREE_MEDITATION);
        Holder<Technique> breathing = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.TECHNIQUE);
        Holder<Technique> sword = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.SWORD_MANUAL);
        ItemStack carrier = techniqueBook(breathing);
        LivingEntity actor = spawnProbe(context, context.grid(9));
        LivingEntity learner = spawnProbe(context, context.grid(1));
        LivingEntity lonely = spawnProbe(context, context.grid(8));
        List<LivingEntity> probes = new ArrayList<>();
        for (LivingEntity probe : Arrays.asList(actor, learner, lonely)) if (probe != null) probes.add(probe);
        if (!created(context, probes, 3)) return;
        assert actor != null;
        assert learner != null;
        assert lonely != null;
        actor.setItemInHand(InteractionHand.MAIN_HAND, carrier.copy());
        // The named form needs a body that has the manual, which is what its own source leg taught a learner.
        TechniqueService.learn(learner, learner.getData(MxtAttachments.TECHNIQUE), breathing, contextOf(learner));
        TechniqueService.learn(learner, learner.getData(MxtAttachments.TECHNIQUE), sword, contextOf(learner));
        try {
            CultivationAttachment actorSpirit = actor.getData(MxtAttachments.CULTIVATION);
            entityAction(context.level(), "{\"type\": \"mxt:cultivate\"}").execute(actor, contextOf(actor));
            boolean actionStarted = runs(actorSpirit, ProbeDefinitions.FREE_MEDITATION);
            entityAction(context.level(), "{\"type\": \"mxt:stop_cultivating\"}").execute(actor, contextOf(actor));
            boolean actionStopped = !actorSpirit.cultivating() && actorSpirit.isCultivationOnCooldown(free, now);
            boolean coolingDown = !started(CultivationMethodService.start(actorSpirit, free, free.value(), now, () -> true));
            boolean cooldownOver = started(CultivationMethodService.start(actorSpirit, free, free.value(), now + 200L, () -> true));
            // The named form starts that very method for a body that has the manual, and stays silent for one that
            // does not: nothing in the data pack can hand a failure back.
            entityAction(context.level(), "{\"type\": \"mxt:cultivate\", \"action\": \"mxt_test:named_meditation\"}").execute(learner, contextOf(learner));
            boolean namedStarted = runs(learner.getData(MxtAttachments.CULTIVATION), ProbeDefinitions.NAMED_MEDITATION);
            entityAction(context.level(), "{\"type\": \"mxt:cultivate\", \"action\": \"mxt_test:named_meditation\"}").execute(lonely, contextOf(lonely));
            boolean namedSilent = lonely.getData(MxtAttachments.CULTIVATION).cultivation().isEmpty();
            report(context, "cultivation probe: actions start=" + actionStarted + " stop=" + actionStopped + " cooling=" + coolingDown + " expired=" + cooldownOver + " named=" + namedStarted + " silent=" + namedSilent, actionStarted && actionStopped && coolingDown && cooldownOver && namedStarted && namedSilent);
        } finally {
            for (LivingEntity probe : probes) probe.discard();
        }
    }

    // 12. The explicit pick is one start, not a preference: the named method runs although the selector would
    // choose another, and a pick that does not apply is refused without disturbing the session already running.
    private static void pick(ProbeContext context) {
        Holder<Cultivation> free = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.FREE_MEDITATION);
        Holder<Cultivation> gated = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.TECHNIQUE_MEDITATION);
        Holder<Cultivation> named = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.NAMED_MEDITATION);
        Holder<Cultivation> basic = context.require(MxtResourceKeys.CULTIVATION, ProbeDefinitions.CULTIVATE);
        Holder<Technique> breathing = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.TECHNIQUE);
        Holder<Technique> sword = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.SWORD_MANUAL);
        ItemStack carrier = techniqueBook(breathing);
        LivingEntity veteran = spawnProbe(context, context.grid(2));
        LivingEntity actor = spawnProbe(context, context.grid(9));
        LivingEntity learner = spawnProbe(context, context.grid(1));
        List<LivingEntity> probes = new ArrayList<>();
        for (LivingEntity probe : Arrays.asList(veteran, actor, learner)) if (probe != null) probes.add(probe);
        if (!created(context, probes, 3)) return;
        assert veteran != null;
        assert actor != null;
        assert learner != null;
        actor.setItemInHand(InteractionHand.MAIN_HAND, carrier.copy());
        // This leg reads three bodies the earlier ones left mid-scenario: veteran learned the breathing manual and is
        // off its own free session, actor runs free meditation, and learner runs the named method.
        CultivationAttachment veteranSpirit = veteran.getData(MxtAttachments.CULTIVATION);
        CultivationModeService.start(veteran, veteranSpirit, free, contextOf(veteran));
        TechniqueService.learn(veteran, veteran.getData(MxtAttachments.TECHNIQUE), breathing, contextOf(veteran));
        CultivationModeService.stop(veteran, veteranSpirit, free);
        TechniqueService.learn(learner, learner.getData(MxtAttachments.TECHNIQUE), sword, contextOf(learner));
        CultivationModeService.start(learner, learner.getData(MxtAttachments.CULTIVATION), named, contextOf(learner));
        CultivationAttachment actorSpirit = actor.getData(MxtAttachments.CULTIVATION);
        CultivationModeService.start(actor, actorSpirit, free, contextOf(actor));
        try {
            CultivationAttachment pickSpirit = veteran.getData(MxtAttachments.CULTIVATION);
            Result<CultivationStep> namedPick = CultivationModeService.startNamed(veteran, basic);
            boolean pickedAnyway = started(namedPick) && runs(pickSpirit, ProbeDefinitions.CULTIVATE) && picks(CultivationModeService.select(veteran, contextOf(veteran)), ProbeDefinitions.TECHNIQUE_MEDITATION);
            boolean pickRefused = reason(CultivationModeService.startNamed(actor, gated)) == Failures.NOT_APPLICABLE && runs(actorSpirit, ProbeDefinitions.FREE_MEDITATION);
            boolean pickRunning = reason(CultivationModeService.startNamed(learner, named)) == Failures.ALREADY_ACTIVE;
            report(context, "cultivation probe: pick named=" + pickedAnyway + " refused=" + pickRefused + " running=" + pickRunning + " failure=" + reason(namedPick), pickedAnyway && pickRefused && pickRunning);
        } finally {
            for (LivingEntity probe : probes) probe.discard();
        }
    }

    // 13. Forgetting takes the technique and its own stage record, and rebuilds what it granted; the realm stage
    // and everything else in the body are other state and stay exactly where they were.
    private static void forget(ProbeContext context) {
        Holder<Technique> breathing = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.TECHNIQUE);
        Holder<Technique> sword = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.SWORD_MANUAL);
        ItemStack carrier = techniqueBook(breathing);
        LivingEntity bareA = spawnProbe(context, context.grid(5));
        List<LivingEntity> probes = new ArrayList<>();
        for (LivingEntity probe : Collections.singletonList(bareA)) if (probe != null) probes.add(probe);
        if (!created(context, probes, 1)) return;
        assert bareA != null;
        bareA.setItemInHand(InteractionHand.MAIN_HAND, carrier.copy());
        try {
            TechniqueAttachment bareIdentity = bareA.getData(MxtAttachments.TECHNIQUE);
            CultivationAttachment bareSpirit = bareA.getData(MxtAttachments.CULTIVATION);
            AbilityAttachment bareAbilities = bareA.getData(SaturnAttachments.ABILITY_HOLDER);
            bareSpirit.setRealmStage(context.require(MxtResourceKeys.REALM_STAGE, ProbeDefinitions.QI_REFINING));
            boolean bareLearned = TechniqueService.learn(bareA, bareIdentity, sword, contextOf(bareA)).getFailure().isEmpty();
            bareA.getData(MxtAttachments.TECHNIQUE).techniqueLevels().set(sword, context.require(MxtResourceKeys.PROGRESSION, ProbeDefinitions.PROBE_PROGRESSION_LEVEL));
            boolean bareGranted = bareAbilities.has(context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.PROBE_ABILITY));
            boolean forgotten = TechniqueService.forget(bareA, bareIdentity, sword).getFailure().isEmpty();
            boolean gone = bareIdentity.learnedTechniques().stream().noneMatch(technique -> HolderHelper.id(technique).equals(ProbeDefinitions.SWORD_MANUAL)) && bareIdentity.techniqueLevels().levels().keySet().stream().noneMatch(owner -> HolderHelper.id(owner).equals(ProbeDefinitions.SWORD_MANUAL)) && !bareAbilities.has(context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.PROBE_ABILITY)) && !bareSpirit.realmStages().isEmpty();
            boolean absent = TechniqueService.forget(bareA, bareIdentity, sword).getFailure().orElse(null) == TechniqueFailure.ABSENT;
            report(context, "cultivation probe: forget learned=" + bareLearned + " granted=" + bareGranted + " forgotten=" + forgotten + " gone=" + gone + " absent=" + absent, bareLearned && bareGranted && forgotten && gone && absent);
        } finally {
            for (LivingEntity probe : probes) probe.discard();
        }
    }

    // 14. mxt:mutual is both directions where mxt:undirected is either: a friendship held one way only passes
    // mxt:friend and mxt:undirected in that direction and is refused by the both-ways form.
    private static void mutual(ProbeContext context) {
        Holder<Technique> breathing = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.TECHNIQUE);
        ItemStack carrier = techniqueBook(breathing);
        LivingEntity seatB = spawnProbe(context, context.grid(3).offset(3, 0, 0));
        LivingEntity bareB = spawnProbe(context, context.grid(5).offset(3, 0, 0));
        LivingEntity crowd1 = spawnProbe(context, context.grid(6).offset(3, 0, 0));
        List<LivingEntity> probes = new ArrayList<>();
        for (LivingEntity probe : Arrays.asList(seatB, bareB, crowd1)) if (probe != null) probes.add(probe);
        if (!created(context, probes, 3)) return;
        assert seatB != null;
        assert bareB != null;
        assert crowd1 != null;
        for (LivingEntity probe : Arrays.asList(seatB, crowd1))
            probe.setItemInHand(InteractionHand.MAIN_HAND, carrier.copy());
        Set<UUID> friends = friends(probes);
        // Ordered "judge>candidate" pairs that are not friends, so a friendship going one way only is expressible.
        Set<String> refused = new HashSet<>();
        Consumer<FriendEvent.Relation> relation = relations(friends, refused);
        NeoForge.EVENT_BUS.addListener(relation);
        try {
            refused.add(seatB.getUUID() + ">" + bareB.getUUID());
            BiEntityCondition trust = biEntityCondition(context.level(), "{\"type\": \"mxt:friend\"}");
            BiEntityCondition eitherWay = biEntityCondition(context.level(), "{\"type\": \"mxt:undirected\", \"condition\": {\"type\": \"mxt:friend\"}}");
            BiEntityCondition bothWays = biEntityCondition(context.level(), "{\"type\": \"mxt:mutual\", \"condition\": {\"type\": \"mxt:friend\"}}");
            boolean oneWay = trust.test(bareB, seatB, contextOf(bareB)) && !trust.test(seatB, bareB, contextOf(seatB));
            boolean either = eitherWay.test(bareB, seatB, contextOf(bareB)) && eitherWay.test(seatB, bareB, contextOf(seatB));
            boolean notMutual = !bothWays.test(bareB, seatB, contextOf(bareB)) && !bothWays.test(seatB, bareB, contextOf(seatB));
            boolean mutualPair = bothWays.test(bareB, crowd1, contextOf(bareB));
            report(context, "cultivation probe: mutual one_way=" + oneWay + " either=" + either + " refusing=" + notMutual + " pair=" + mutualPair, oneWay && either && notMutual && mutualPair);
        } finally {
            NeoForge.EVENT_BUS.unregister(relation);
            for (LivingEntity probe : probes) probe.discard();
        }
    }

    // The source's own layout guard: a body the entity type refused to create would make every leg below vacuous.
    private static boolean created(ProbeContext context, List<LivingEntity> probes, int expected) {
        if (probes.size() == expected) return true;
        for (LivingEntity probe : probes) probe.discard();
        context.fail("cultivation probe: could not create the probe beings");
        return false;
    }

    // The source's per-leg line: it goes to the run log with its own verdict, and the check carries it to the ledger.
    private static void report(ProbeContext context, String line, boolean value) {
        context.note(line + (value ? " OK" : " MISMATCH"));
        context.check(line, value);
    }

    // The manual the partner leg reads: the technique book carrying the technique component, because a
    // declaration's claimed item is a manual by matching and would carry no component at all.
    private static ItemStack techniqueBook(Holder<Technique> technique) {
        ItemStack book = MxtItems.TECHNIQUE_BOOK.toStack();
        book.set(MxtDataComponents.TECHNIQUE, technique);
        return book;
    }

    private static Set<UUID> friends(List<LivingEntity> probes) {
        Set<UUID> friends = new HashSet<>();
        for (LivingEntity probe : probes) friends.add(probe.getUUID());
        return friends;
    }

    // Friendship is answered by a listener, because only a player can keep a friend list. FALSE overrides the
    // friend pool, which answers by pair and therefore always answers symmetrically.
    private static Consumer<FriendEvent.Relation> relations(Set<UUID> friends, Set<String> refused) {
        return event -> {
            if (refused.contains(event.getJudgeId() + ">" + event.getCandidate().getUUID()))
                event.setResult(TriState.FALSE);
            else if (friends.contains(event.getJudgeId()) && friends.contains(event.getCandidate().getUUID()))
                event.setResult(TriState.TRUE);
        };
    }

    // One settlement of a running method, driven the way the runtime drives it: the place supplies the aura, the
    // caller supplies the upkeep answer, and the time is whatever the caller says it is.
    private static Result<CultivationStep> tickCultivation(LivingEntity entity, CultivationAttachment spirit, Holder<Cultivation> action, long gameTime) {
        Cultivation definition = action.value();
        FormulaContext context = contextOf(entity);
        AuraResult aura = AuraService.getPositionAura((ServerLevel) entity.level(), entity.blockPosition());
        return CultivationMethodService.tick(entity, spirit, entity.getData(SaturnAttachments.RESOURCE_HOLDER), aura, action, definition, gameTime, context, () -> definition.tickCondition().test(entity, context));
    }

    private static FormulaContext contextOf(LivingEntity entity) {
        return FormulaContexts.forEntity(entity);
    }

    private static boolean asks(Holder<Cultivation> action, LivingEntity entity) {
        return CultivationModeService.applicable(entity, action, contextOf(entity));
    }

    private static boolean picks(Optional<Holder<Cultivation>> chosen, Identifier expected) {
        return chosen.map(action -> HolderHelper.id(action).equals(expected)).orElse(false);
    }

    private static boolean runs(CultivationAttachment spirit, Identifier expected) {
        return spirit.cultivating() && spirit.cultivation().map(action -> HolderHelper.id(action).equals(expected)).orElse(false);
    }

    // A pack-named abort carries its own text; every other failure carries none and is told by its enum.
    private static boolean named(Result<CultivationStep> result, String expected) {
        return result.getFailure().map(failure -> failure.message().getString().equals(expected)).orElse(false);
    }

    // Definitions name other definitions through registry holders, so the parse needs the level's registries: plain
    // JsonOps cannot resolve an `mxt:cultivate` action that names its method.
    private static EntityAction entityAction(ServerLevel level, String json) {
        return EntityAction.SINGLE_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, level.registryAccess()), JsonParser.parseString(json)).getOrThrow();
    }

    private static BiEntityCondition biEntityCondition(ServerLevel level, String json) {
        return BiEntityCondition.SINGLE_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, level.registryAccess()), JsonParser.parseString(json)).getOrThrow();
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) < 1.0E-3D;
    }

    // One disposable probe entity carrying no spirit root; a pig has no armour and no innate resistance, which keeps
    // what the pipeline hands over equal to what it loses. A null return means the type refused to create one.
    private static LivingEntity spawnProbe(ProbeContext context, BlockPos pos) {
        Pig pig = EntityType.PIG.create(context.level(), EntitySpawnReason.COMMAND);
        if (pig == null) return null;
        pig.setNoAi(true);
        pig.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
        context.level().addFreshEntity(pig);
        return pig;
    }

    private static boolean started(Result<CultivationStep> result) {
        return result instanceof Result.SuccessResult<CultivationStep> step && step.data().started();
    }

    private static boolean progressed(Result<CultivationStep> result) {
        return result instanceof Result.SuccessResult<CultivationStep> step && step.data().progressed();
    }

    private static boolean waiting(Result<CultivationStep> result) {
        return result instanceof Result.SuccessResult<CultivationStep> step && step.data().waiting();
    }

    // A pack-named abort rides inside the failure, so the reason and its text are read from the same place.
    private static @Nullable Failure reason(Result<CultivationStep> result) {
        Failure failure = result.getFailure().orElse(null);
        return MessageFailure.reason(failure);
    }
}
