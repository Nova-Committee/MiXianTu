package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cultivation.Cultivation;
import com.iafenvoy.mxt.entity.OfflineCultivatorEntity;
import com.iafenvoy.mxt.event.FormationEvent;
import com.iafenvoy.mxt.event.OfflineCultivationEvent;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.cultivation.OfflineCultivationSavedData.Session;
import com.iafenvoy.mxt.runtime.world.AuraResult;
import com.iafenvoy.mxt.runtime.world.AuraService;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.runtime.ability.AbilityGrantService;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.FormulaContexts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.ResolvableProfile;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.SaveToFile;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

@EventBusSubscriber
public final class OfflineCultivationService {
    private static final String RECEIPT = "mxt:offline_receipt";

    private record LastShare(ServerLevel level, BlockPos position, long started, long paidAt,
                             Map<Holder<Aura>, Double> amounts) {
    }

    private static final Map<ServerPlayer, LastShare> ONLINE = new WeakHashMap<>();

    private OfflineCultivationService() {
    }

    static OfflineCultivationSavedData data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(OfflineCultivationSavedData.TYPE);
    }

    @SubscribeEvent
    public static void onLogout(PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive()) return;
        LastShare last = ONLINE.remove(player);
        CultivationAttachment spirit = player.getData(MxtAttachments.CULTIVATION);
        if (!spirit.cultivating() || spirit.cultivation().isEmpty()) return;
        ServerLevel level = player.level();
        OfflineCultivationSavedData saved = data(level.getServer());
        if (saved.sessions.containsKey(player.getUUID())) return;
        CompoundTag extensions = new CompoundTag();
        if (player.getData(MxtAttachments.TRIBULATION).tribulation().isPresent())
            extensions.putBoolean("mxt:tribulation", true);
        if (NeoForge.EVENT_BUS.post(new OfflineCultivationEvent.Capture(new Cultivator(player, extensions))).isCanceled())
            return;
        boolean recent = last != null && last.level == level && last.position.equals(player.blockPosition())
                && last.started == spirit.cultivateStartedAt()
                && level.getGameTime() - last.paidAt <= spirit.cultivation().orElseThrow().value().tickInterval();
        Session session = new Session(ResolvableProfile.createResolved(player.getGameProfile()), level.dimension(),
                player.position(), spirit.copy(), player.getData(SaturnAttachments.RESOURCE_HOLDER).copy(),
                player.getData(MxtAttachments.SPIRIT_IDENTITY).copy(), player.getData(MxtAttachments.TECHNIQUE).copy(),
                AuraService.getPositionAura(level, player.blockPosition()), recent ? last.amounts : Map.of(), 0, Optional.empty(),
                Optional.of(OfflineCultivationContext.capture(player, extensions)), false, false);
        saved.pending.remove(player.getUUID());
        saved.sessions.put(player.getUUID(), session);
        saved.setDirty();
        prepare(level, session);
    }

    @SubscribeEvent
    public static void onSave(SaveToFile event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        OfflineCultivationSavedData saved = data(player.level().getServer());
        Session session = saved.pending.get(player.getUUID());
        if (session != null && acknowledged(player, session)) {
            saved.pending.remove(player.getUUID());
            saved.setDirty();
        }
    }

    private static boolean acknowledged(ServerPlayer player, Session session) {
        return player.getPersistentData().getCompoundOrEmpty(Player.PERSISTED_NBT_TAG)
                .getStringOr(RECEIPT, "").equals(session.receipt.toString());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLogin(PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        resume(player, null);
    }

    /**
     * Returns the held session ID even after a restart. Call on the server thread.
     */
    public static Optional<UUID> deferredSession(MinecraftServer server, UUID member) {
        Session session = data(server).sessions.get(member);
        return session != null && session.deferred ? Optional.of(session.receipt) : Optional.empty();
    }

    /**
     * Retries only the indicated held session for the connected player, firing BeforeResume again.
     */
    public static boolean retryResume(ServerPlayer player, UUID sessionId) {
        MinecraftServer server = player.level().getServer();
        return server.isSameThread() && server.getPlayerList().getPlayer(player.getUUID()) == player && sessionId != null && resume(player, sessionId);
    }

    private static boolean resume(ServerPlayer player, UUID retry) {
        MinecraftServer server = player.level().getServer();
        UUID id = player.getUUID();
        OfflineCultivationSavedData saved = data(server);
        Session session = saved.sessions.getOrDefault(id, saved.pending.get(id));
        if (session == null || session.delivered || session.deferred == (retry == null)
                || retry != null && !retry.equals(session.receipt)) return false;
        Set<UUID> busy = CultivationLedger.get(server).busy;
        if (!busy.add(id)) return false;
        try {
            boolean applied = acknowledged(player, session);
            boolean hold = !applied && NeoForge.EVENT_BUS.post(new OfflineCultivationEvent.BeforeResume(new Cultivator(player, session.context == null ? new CompoundTag() : session.context.extensions().copy()), session.receipt, session.spirit.lastAdvance())).isCanceled();
            discard(session);
            session.body = null;
            saved.pending.remove(id);
            saved.setDirty();
            session.deferred = hold;
            session.awaitingSave = false;
            if (hold) {
                saved.sessions.put(id, session);
                return false;
            }
            saved.sessions.remove(id);
            if (applied) return false;
            deliver(player, saved, session);
            return true;
        } finally {
            busy.remove(id);
        }
    }

    private static void deliver(ServerPlayer player, OfflineCultivationSavedData saved, Session session) {
        session.awaitingSave = session.delivered = true;
        saved.pending.put(player.getUUID(), session);
        CultivationAttachment previous = player.getData(MxtAttachments.CULTIVATION);
        double delta = session.spirit.cultivationProgresses().values().doubleStream().sum() - previous.cultivationProgresses().values().doubleStream().sum();
        player.setData(MxtAttachments.CULTIVATION, session.spirit.copy());
        player.setData(SaturnAttachments.RESOURCE_HOLDER, session.resources.copy());
        if (session.context != null) {
            session.context.stages().minorStageRecords().forEach(player.getData(MxtAttachments.MINOR_STAGES)::raiseMinorStageRecord);
            AbilityGrantService.recalculate(player);
            NeoForge.EVENT_BUS.post(new OfflineCultivationEvent.Resume(new Cultivator(player, session.context.extensions())));
        }
        CompoundTag persisted = player.getPersistentData().getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
        persisted.putString(RECEIPT, session.receipt.toString());
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        player.sendSystemMessage(Component.translatable("message.mxt.offline_cultivation", session.ticks, String.format(Locale.ROOT, "%+.2f", delta)));
    }

    private static void discard(Session session) {
        if (session.spawned && !session.avatar.isRemoved()) session.avatar.discard();
        session.reported = false;
        session.avatar = null;
        session.spawned = false;
    }

    private static void prepare(ServerLevel level, Session session) {
        if (session.avatar == null || session.avatar.isRemoved() || session.avatar.level() != level) {
            discard(session);
            OfflineCultivatorEntity avatar = new OfflineCultivatorEntity(level, session.profile);
            avatar.setPos(session.position);
            session.avatar = avatar;
        }
        if (session.body == null || session.body.level() != level) {
            OfflineCultivatorEntity body = new OfflineCultivatorEntity(level, session.profile);
            body.setPos(session.position);
            body.setData(MxtAttachments.CULTIVATION, session.spirit);
            body.setData(SaturnAttachments.RESOURCE_HOLDER, session.resources);
            body.setData(MxtAttachments.SPIRIT_IDENTITY, session.identity);
            body.setData(MxtAttachments.TECHNIQUE, session.technique);
            if (session.context != null) session.context.restore(body);
            session.body = body;
        }
        session.body.setCachedEnvironment(null);
        if (!session.spawned && level.isPositionEntityTicking(BlockPos.containing(session.position)))
            session.spawned = level.addFreshEntity(session.avatar);
    }

    @SubscribeEvent
    public static void beforeTick(ServerTickEvent.Pre event) {
        MinecraftServer server = event.getServer();
        for (Session session : data(server).sessions.values()) {
            session.allowed = null;
            if (session.deferred) continue;
            session.reported = false;
            ServerLevel level = server.getLevel(session.dimension);
            if (level != null && session.spirit.cultivating()) prepare(level, session);
        }
    }

    public static boolean report(ServerLevel level, OfflineCultivatorEntity avatar) {
        Session session = data(level.getServer()).sessions.get(avatar.playerId());
        if (session == null || session.avatar != avatar || !session.spawned || level.dimension() != session.dimension
                || !avatar.blockPosition().equals(BlockPos.containing(session.position))) return false;
        session.reported = true;
        return true;
    }

    private static boolean allowed(Session session) {
        if (session.allowed == null) {
            CompoundTag state = session.context == null ? new CompoundTag() : session.context.extensions();
            Set<UUID> busy = CultivationLedger.get(((ServerLevel) session.body.level()).getServer()).busy;
            UUID id = session.body.playerId();
            if (!busy.add(id)) return false;
            try {
                session.allowed = !NeoForge.EVENT_BUS.post(new OfflineCultivationEvent.BeforeTick(new Cultivator(session.body, state), session.receipt)).isCanceled();
            } finally {
                busy.remove(id);
            }
        }
        return session.allowed;
    }

    static void collect(ServerLevel level, List<LivingEntity> consumers) {
        for (Session session : data(level.getServer()).sessions.values())
            if (session.dimension == level.dimension() && session.reported && session.spawned && !session.avatar.isRemoved() && session.spirit.cultivating() && allowed(session))
                consumers.add(session.body);
    }

    @SubscribeEvent
    public static void reload(OnDatapackSyncEvent event) {
        if (event.getPlayer() != null) return;
        ONLINE.clear();
        data(event.getPlayerList().getServer()).sessions.values().forEach(s -> s.invalid = true);
    }

    @SubscribeEvent
    public static void activated(FormationEvent.Activated event) {
        formationChanged(event);
    }

    @SubscribeEvent
    public static void removed(FormationEvent.Deactivate event) {
        formationChanged(event);
    }

    private static void formationChanged(FormationEvent event) {
        ServerLevel level = event.getLevel();
        double radius = event.getInstance().radius() + 2;
        ONLINE.values().removeIf(last -> last.level == level && event.getController().distSqr(last.position) <= radius * radius);
        for (Session session : data(level.getServer()).sessions.values())
            if (session.dimension == level.dimension() && event.getController().distToCenterSqr(session.position) <= radius * radius)
                session.invalid = true;
    }

    static void recordShares(LivingEntity entity, Map<Holder<Aura>, Double> shares) {
        if (entity instanceof ServerPlayer player) {
            if (shares == null) ONLINE.remove(player);
            else ONLINE.put(player, new LastShare(player.level(), player.blockPosition(),
                    player.getData(MxtAttachments.CULTIVATION).cultivateStartedAt(), player.level().getGameTime(), Map.copyOf(shares)));
            return;
        }
        if (!(entity instanceof OfflineCultivatorEntity avatar)) return;
        Session session = data(((ServerLevel) avatar.level()).getServer()).sessions.get(avatar.playerId());
        if (session != null && session.body == avatar) session.shares = shares == null ? Map.of() : Map.copyOf(shares);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        OfflineCultivationSavedData saved = data(server);
        for (Session session : saved.sessions.values()) {
            OfflineCultivatorEntity avatar = session.avatar;
            Holder<Cultivation> action = session.spirit.cultivation().orElse(null);
            ServerLevel level = server.getLevel(session.dimension);
            if (level == null || avatar == null || action == null || !session.spirit.cultivating()) continue;
            boolean advance = allowed(session);
            session.allowed = null;
            if (!advance) continue;
            if (avatar.isRemoved()) prepare(level, session);
            avatar = session.body;
            boolean live = session.reported && session.spawned && level.isPositionEntityTicking(avatar.blockPosition());
            if (live || session.invalid) {
                AuraResult current = AuraService.getPositionAura(level, avatar.blockPosition());
                if (session.invalid || !Objects.equals(current.source(), session.environment.source())
                        || current.sourceKind() != session.environment.sourceKind()
                        || live && level.getGameTime() >= session.spirit.nextCultivateTick())
                    session.shares = Map.of();
                session.environment = current;
                session.invalid = false;
            }
            if (!live) avatar.setCachedEnvironment(session.environment);
            CultivationLedger ledger = CultivationLedger.get(server);
            if (!ledger.busy.add(avatar.playerId())) continue;
            try {
                FormulaContext context = FormulaContexts.forEntity(avatar);
                boolean allowed = action.value().tickCondition().test(avatar, context);
                CultivationMethodService.tick(avatar, session.spirit, session.resources, session.environment, action, action.value(), level.getGameTime(), context, () -> allowed, live ? null : session.shares);
                ledger.normal(avatar.playerId(), level.getGameTime());
            } finally {
                ledger.busy.remove(avatar.playerId());
            }
            session.ticks++;
            session.reported = false;
            if (!session.spirit.cultivating()) discard(session);
            saved.setDirty();
        }
    }
}
