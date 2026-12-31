package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cultivation.RealmStage;
import com.iafenvoy.mxt.entity.OfflineCultivatorEntity;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtDatapackRegistries;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.world.AuraService;
import com.iafenvoy.saturn.data.resource.Resource;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.runtime.resource.ResourceService;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.FormulaContexts;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.*;

/**
 * Server-thread API. Logical ticks count normal and accelerated cultivation, independently of wall time.
 */
public final class CultivationAdvance {
    private CultivationAdvance() {
    }

    /**
     * Maximum work for one synchronous call. Continue a BATCH_LIMIT receipt at end().
     */
    public static final int BATCH_TICKS = 4096;

    public enum Stop {
        COMPLETE, INVALID_INTERVAL, STALE_INTERVAL, GAP, BUSY, UNAVAILABLE, INACTIVE,
        CONDITIONS, INSUFFICIENT_RESOURCE, BREAKTHROUGH, TRIBULATION, CHOICE, TERMINAL,
        SHARED_POOL, INVALID_FORMULA, BATCH_LIMIT
    }

    /**
     * Half-open interval on this member's clock. Reuse the entire request for retries.
     */
    public record Request(UUID operation, UUID member, long from, long until) {
        public Request {
            Objects.requireNonNull(operation);
            Objects.requireNonNull(member);
        }
    }

    /**
     * Signed progress and resource changes; fees are positive and already included in resource changes.
     */
    public record Receipt(Request request, long advanced, Stop stop, Map<Identifier, Double> progress,
                          Map<Identifier, Double> resources, Map<Identifier, Double> fees) {
        public Receipt {
            progress = Map.copyOf(progress);
            resources = Map.copyOf(resources);
            fees = Map.copyOf(fees);
        }

        public long end() {
            return this.request.from + this.advanced;
        }
    }

    public record Route(Identifier aura, Identifier resource, Optional<Identifier> realm, Optional<Identifier> next,
                        OptionalInt minorStage, double progress, OptionalDouble threshold, double remaining,
                        boolean eligible, Stop barrier) {
    }

    public record State(UUID member, long cursor, boolean online, boolean active, boolean tribulation,
                        Optional<Identifier> method, List<Route> routes, Map<Identifier, Double> resources) {
    }

    /**
     * Empty if neither a connected player nor an offline session exists. Never loads a player file.
     */
    public static Optional<State> query(MinecraftServer server, UUID member) {
        CultivationLedger ledger = CultivationLedger.get(server);
        Source source = Source.find(server, member);
        if (source == null) return Optional.empty();
        OfflineCultivatorEntity body = source.draft();
        CultivationAttachment spirit = body.getData(MxtAttachments.CULTIVATION);
        List<Route> routes = routes(body);
        Map<Identifier, Double> balances = balances(body);
        for (Route route : routes) balances.putIfAbsent(route.resource, 0D);
        return Optional.of(new State(member, ledger.clock(member), source.player != null, spirit.cultivating(), source.tribulation(), spirit.cultivation().map(HolderHelper::id), routes, Map.copyOf(balances)));
    }

    /**
     * Reads the progress snapshot itself. Never reconstruct a missing stamp from a ledger receipt.
     */
    public static Optional<CultivationAttachment.AdvanceStamp> lastApplied(MinecraftServer server, UUID member) {
        if (!server.isSameThread()) throw new IllegalStateException("Cultivation requires the server thread");
        OfflineCultivationSavedData data = OfflineCultivationService.data(server);
        OfflineCultivationSavedData.Session session = data.sessions.get(member);
        if (session != null) return session.spirit.lastAdvance();
        ServerPlayer player = server.getPlayerList().getPlayer(member);
        if (player != null)
            return player.getExistingData(MxtAttachments.CULTIVATION).flatMap(CultivationAttachment::lastAdvance);
        OfflineCultivationSavedData.Session pending = data.pending.get(member);
        return pending == null ? Optional.empty() : pending.spirit.lastAdvance();
    }

    /**
     * Reads the persisted outcome even after logout or a server restart.
     */
    public static Optional<Receipt> receipt(MinecraftServer server, Request request) {
        return Optional.ofNullable(CultivationLedger.get(server).receipts.get(request));
    }

    /**
     * Runs on detached accounts. A previously settled request always returns the original receipt.
     */
    public static Receipt preview(MinecraftServer server, Request request) {
        return run(server, request, false);
    }

    /**
     * Rechecks current state. A partial result consumes only its accepted prefix.
     */
    public static Receipt settle(MinecraftServer server, Request request) {
        return run(server, request, true);
    }

    static Receipt empty(Request request, Stop reason) {
        return new Receipt(request, 0, reason, Map.of(), Map.of(), Map.of());
    }

    private static Receipt run(MinecraftServer server, Request request, boolean commit) {
        CultivationLedger ledger = CultivationLedger.get(server);
        Receipt prior = ledger.receipts.get(request);
        if (prior != null) return prior;
        UUID member = request.member;
        if (request.from < 0 || request.until <= request.from) return empty(request, Stop.INVALID_INTERVAL);
        if (!ledger.busy.add(member)) return empty(request, Stop.BUSY);
        try {
            long cursor = ledger.clock(member);
            if (request.from != cursor) return empty(request, request.from < cursor ? Stop.STALE_INTERVAL : Stop.GAP);
            Source source = Source.find(server, member);
            if (source == null) return empty(request, Stop.UNAVAILABLE);
            if (source.session != null && source.session.deferred) return empty(request, Stop.BUSY);
            long first = ledger.nextTick(member, source.level.getGameTime());
            Receipt result = CultivationSimulation.run(source, request, first, commit);
            if (commit) ledger.record(result);
            return result;
        } finally {
            ledger.busy.remove(member);
        }
    }

    static Map<Identifier, Double> balances(LivingEntity body) {
        Map<Identifier, Double> result = new LinkedHashMap<>();
        body.getData(SaturnAttachments.RESOURCE_HOLDER).values().forEach((key, value) -> result.put(HolderHelper.id(key), value));
        return result;
    }

    static List<Route> routes(LivingEntity body) {
        CultivationAttachment spirit = body.getData(MxtAttachments.CULTIVATION);
        FormulaContext context = FormulaContexts.forEntity(body);
        List<Holder<Aura>> eligible = CultivationMethodService.eligibleRealmCultivations(spirit, body, context);
        return MxtDatapackRegistries.holders(body.level().registryAccess(), MxtResourceKeys.AURA).filter(a -> a.value().firstRealm().isPresent() || spirit.realmStage(a) != null).map(a -> route(body, spirit, a, eligible.contains(a))).toList();
    }

    private static Route route(LivingEntity body, CultivationAttachment spirit, Holder<Aura> aura, boolean eligible) {
        Holder<Resource> resource = aura.value().resource();
        FormulaContext context = ResourceService.formulaContext(body, resource, FormulaContexts.forEntity(body));
        Holder<RealmStage> target = CultivationService.next(aura, spirit);
        CultivationService.Threshold threshold = target == null ? null : CultivationService.threshold(target, context);
        double progress = spirit.cultivationProgress(aura);
        double remaining = CultivationService.remainingProgressForChain(spirit, aura, context);
        Stop stop = Stop.COMPLETE;
        if (target == null && remaining <= 0) stop = Stop.TERMINAL;
        else if (target != null && threshold == null) stop = Stop.INVALID_FORMULA;
        else if (threshold != null && progress + CultivationService.PROGRESS_EPSILON >= threshold.breakthroughExp())
            stop = target.value().tribulation().isPresent() ? Stop.TRIBULATION : Stop.BREAKTHROUGH;
        double minor = CultivationService.minorStage(aura, spirit, context);
        return new Route(HolderHelper.id(aura), HolderHelper.id(resource),
                Optional.ofNullable(spirit.realmStage(aura)).map(HolderHelper::id),
                Optional.ofNullable(target).map(HolderHelper::id), Double.isFinite(minor) ? OptionalInt.of((int) minor) : OptionalInt.empty(), progress,
                threshold == null ? OptionalDouble.empty() : OptionalDouble.of(threshold.breakthroughExp()),
                remaining, eligible, stop);
    }

    record Source(ServerLevel level, ServerPlayer player, OfflineCultivationSavedData.Session session) {
        static Source find(MinecraftServer server, UUID member) {
            OfflineCultivationSavedData.Session session = OfflineCultivationService.data(server).sessions.get(member);
            if (session != null) {
                ServerLevel level = server.getLevel(session.dimension);
                return level == null ? null : new Source(level, null, session);
            }
            ServerPlayer player = server.getPlayerList().getPlayer(member);
            return player == null ? null : new Source(player.level(), player, null);
        }

        boolean tribulation() {
            return this.player != null ? this.player.getData(MxtAttachments.TRIBULATION).tribulation().isPresent()
                    : this.session.context != null && this.session.context.extensions().getBooleanOr("mxt:tribulation", false);
        }

        OfflineCultivatorEntity draft() {
            ResolvableProfile profile = this.player != null ? ResolvableProfile.createResolved(this.player.getGameProfile()) : this.session.profile;
            OfflineCultivatorEntity body = new OfflineCultivatorEntity(this.level, profile);
            body.setPos(this.player != null ? this.player.position() : this.session.position);
            body.setCachedEnvironment(this.player == null ? this.session.environment : AuraService.getPositionAura(this.level, this.player.blockPosition()));
            body.setData(MxtAttachments.CULTIVATION, (this.player != null ? this.player.getData(MxtAttachments.CULTIVATION) : this.session.spirit).copy());
            body.setData(SaturnAttachments.RESOURCE_HOLDER, (this.player != null ? this.player.getData(SaturnAttachments.RESOURCE_HOLDER) : this.session.resources).copy());
            body.setData(MxtAttachments.SPIRIT_IDENTITY, (this.player != null ? this.player.getData(MxtAttachments.SPIRIT_IDENTITY) : this.session.identity).copy());
            body.setData(MxtAttachments.TECHNIQUE, (this.player != null ? this.player.getData(MxtAttachments.TECHNIQUE) : this.session.technique).copy());
            LivingEntity host = this.player != null ? this.player : this.session.body;
            if (host != null) OfflineCultivationContext.capture(host, new CompoundTag()).apply(body);
            else if (this.session.context != null) {
                body.getAttributes().apply(this.session.context.attributes());
                body.setData(SaturnAttachments.ABILITY_HOLDER, this.session.context.abilities().copy());
                this.session.context.stages().minorStageRecords().forEach(body.getData(MxtAttachments.MINOR_STAGES)::raiseMinorStageRecord);
            }
            return body;
        }
    }
}
