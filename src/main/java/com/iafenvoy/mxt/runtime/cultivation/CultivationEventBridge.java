package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.data.cultivation.Cultivation;
import com.iafenvoy.mxt.entity.OfflineCultivatorEntity;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtDatapackRegistries;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.CultivationTriggerService;
import com.iafenvoy.mxt.runtime.MxtProfilerSources;
import com.iafenvoy.mxt.runtime.cultivation.CultivationService.BreakthroughStatus;
import com.iafenvoy.mxt.runtime.world.AuraResult;
import com.iafenvoy.mxt.runtime.world.AuraService;
import com.iafenvoy.saturn.profiling.ProfilerScope;
import com.iafenvoy.saturn.profiling.ServerProfiling;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.runtime.resulting.Failure;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.FormulaContexts;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent.Post;

import java.util.*;

/**
 * Drives the one persisted cultivation method using the entity's current chunk aura.
 */
@EventBusSubscriber
public final class CultivationEventBridge {
    private static final Map<UUID, FailureNotice> LAST_FAILURES = new HashMap<>();

    private CultivationEventBridge() {
    }

    @SubscribeEvent
    public static void onLevelTick(Post event) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.CULTIVATION)) {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            List<LivingEntity> cultivators = new ArrayList<>();
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof LivingEntity living && !(living instanceof ServerPlayer) && living.isAlive()
                        && level.isPositionEntityTicking(living.blockPosition())
                        && living.getExistingData(MxtAttachments.CULTIVATION).map(CultivationAttachment::cultivating).orElse(false))
                    cultivators.add(living);
            }
            OfflineCultivationService.collect(level, cultivators);
            AuraDistributionService.prepare(level, cultivators);
            for (ServerPlayer player : level.players()) tick(level, player);
            for (LivingEntity cultivator : cultivators)
                if (!(cultivator instanceof OfflineCultivatorEntity)) tick(level, cultivator);
        }
    }

    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent.Post event) {
        if (event.getInflictedDamage() <= 0.0F || !(event.getEntity() instanceof ServerPlayer player)) return;
        CultivationModeService.stopIfCultivating(player);
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player)
            LAST_FAILURES.remove(player.getUUID());
    }

    private static void tick(ServerLevel level, LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) {
            tickMethod(level, entity);
            return;
        }
        if (!player.getExistingData(MxtAttachments.CULTIVATION).map(CultivationAttachment::cultivating).orElse(false))
            return;
        if (OfflineCultivationService.deferredSession(level.getServer(), player.getUUID()).isPresent()) return;
        CultivationLedger ledger = CultivationLedger.get(level.getServer());
        if (!ledger.busy.add(player.getUUID())) return;
        try {
            tickMethod(level, entity);
        } finally {
            ledger.busy.remove(player.getUUID());
        }
    }

    private static void tickMethod(ServerLevel level, LivingEntity entity) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.CULTIVATION)) {
            CultivationAttachment spirit = entity.getExistingData(MxtAttachments.CULTIVATION).orElse(null);
            if (spirit == null || !spirit.cultivating()) return;
            Holder<Cultivation> action = spirit.cultivation().orElse(null);
            if (action == null) {
                if (entity instanceof ServerPlayer player) LAST_FAILURES.remove(player.getUUID());
                return;
            }
            Cultivation definition = action.value();
            FormulaContext context = FormulaContexts.forEntity(entity);
            boolean mayContinue = definition.tickCondition().test(entity, context);
            AuraResult aura = AuraService.getPositionAura(level, entity.blockPosition());
            Result<CultivationMethodService.CultivationStep> result = CultivationMethodService.tick(entity, spirit, entity.getData(SaturnAttachments.RESOURCE_HOLDER), aura, action, definition,
                    entity.level().getGameTime(), context, () -> mayContinue);
            if (entity instanceof ServerPlayer player) {
                CultivationLedger.get(level.getServer()).normal(player.getUUID(), level.getGameTime());
                if (result instanceof Result.SuccessResult<CultivationMethodService.CultivationStep>) {
                    LAST_FAILURES.remove(player.getUUID());
                } else {
                    FailureNotice notice = new FailureNotice(result.getFailure().orElseThrow());
                    FailureNotice previous = LAST_FAILURES.put(player.getUUID(), notice);
                    long gameTime = entity.level().getGameTime();
                    if (!notice.equals(previous) || gameTime % 20L == 0L)
                        CultivationModeService.notifyFailure(player, result);
                    if (!spirit.cultivating()) LAST_FAILURES.remove(player.getUUID());
                }
                attemptAutomaticBreakthrough(player, spirit);
            }
            // Progress and static conditions may have just armed a persisted
            // breakthrough transition; rebuild its runtime trigger subscriptions.
            CultivationTriggerService.refresh(entity);
        }
    }

    private static void attemptAutomaticBreakthrough(ServerPlayer player, CultivationAttachment spirit) {
        if (!spirit.cultivating()) return;
        FormulaContext context = FormulaContexts.forEntity(player);
        MxtDatapackRegistries.holders(player.level().registryAccess(), MxtResourceKeys.AURA).forEach(cultivation -> {
            BreakthroughStatus status = CultivationService.breakthroughStatusForChain(player, cultivation, context);
            if (!status.automatic() || !status.reached() || !status.conditionsMet()) return;
            CultivationService.attempt(player, spirit, player.getData(SaturnAttachments.RESOURCE_HOLDER), cultivation, context, () -> true);
        });
    }

    private record FailureNotice(Failure failure) {
    }
}
