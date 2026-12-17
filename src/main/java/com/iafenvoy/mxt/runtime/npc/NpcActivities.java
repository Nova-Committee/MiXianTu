package com.iafenvoy.mxt.runtime.npc;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.attachment.NpcAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cultivation.Cultivation;
import com.iafenvoy.mxt.data.npc.NpcProfile;
import com.iafenvoy.mxt.data.npc.NpcProfile.Activity;
import com.iafenvoy.mxt.data.npc.NpcProfile.Kind;
import com.iafenvoy.mxt.data.npc.NpcProfile.Schedule;
import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.MxtProfilerSources;
import com.iafenvoy.mxt.runtime.cultivation.CultivationModeService;
import com.iafenvoy.mxt.runtime.cultivation.CultivationService;
import com.iafenvoy.mxt.runtime.world.AuraService;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.profiling.ProfilerScope;
import com.iafenvoy.saturn.profiling.ServerProfiling;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.runtime.ability.AbilityActivationService;
import com.iafenvoy.saturn.util.dispatcher.TickDispatcher;
import com.iafenvoy.saturn.util.dispatcher.TickExecutionLimit;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.FormulaContexts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;

@EventBusSubscriber
public final class NpcActivities {
    private static final Map<ServerLevel, LevelState> LEVELS = new IdentityHashMap<>();
    private static final int PATH_REQUESTS_PER_TICK = 8;
    private static final int MAX_PATH_DISTANCE = 24;
    private static final int HURT_RECOVERY_TICKS = 100;
    private static final double DEFENSE_RANGE_SQUARED = 64.0D;

    private NpcActivities() {
    }

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob)) return;
        if (mob instanceof CultivatorEntity cultivator) NpcService.join(level, cultivator, event.loadedFromDisk());
        else if (mob.getExistingData(MxtAttachments.NPC).map(NpcAttachment::profile).isEmpty()) return;
        levelState(level).track(mob);
    }

    public static void track(ServerLevel level, Mob mob) {
        levelState(level).track(mob);
    }

    public static void untrack(ServerLevel level, Mob mob) {
        LevelState state = LEVELS.get(level);
        if (state != null) state.remove(mob);
    }

    static void pointChanged(ServerLevel level, Mob mob) {
        LevelState state = LEVELS.get(level);
        RuntimeActivity runtime = state == null ? null : state.npcs.get(mob.getUUID());
        if (runtime == null || runtime.mob != mob) return;
        runtime.nextPath = 0;
        state.tasks.reschedule(mob.getUUID(), 1);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Mob mob) untrack(level, mob);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof Mob mob && mob.level() instanceof ServerLevel level) untrack(level, mob);
    }

    @SubscribeEvent
    public static void hurt(LivingDamageEvent.Post event) {
        if (event.getInflictedDamage() <= 0 || !(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level))
            return;
        LevelState state = LEVELS.get(level);
        RuntimeActivity running = state == null ? null : state.npcs.get(mob.getUUID());
        if (running == null || running.mob != mob) return;
        running.stopPath();
        stopCultivating(mob);
        running.cultivation = null;
        Entity attacker = event.getSource().getEntity();
        if (attacker instanceof LivingEntity living && living != mob) {
            running.attacker = EntityReference.of(living);
            running.hurtUntil = level.getGameTime() + HURT_RECOVERY_TICKS;
        } else if (level.getGameTime() >= running.hurtUntil) {
            running.attacker = null;
            running.hurtUntil = level.getGameTime() + HURT_RECOVERY_TICKS;
        }
        NpcInteractions.invalidate(mob);
        state.tasks.reschedule(mob.getUUID(), 1);
    }

    public static boolean usesLevelTick(ServerLevel level, LivingEntity entity) {
        LevelState state = LEVELS.get(level);
        return state != null && state.npcs.containsKey(entity.getUUID());
    }

    public static List<Mob> tick(ServerLevel level) {
        LevelState state = LEVELS.get(level);
        if (state == null) return List.of();
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.NPC_AI)) {
            state.pathRequests = PATH_REQUESTS_PER_TICK;
            TickDispatcher.TickReport<UUID> report = state.tasks.tick(level.getGameTime());
            for (TickDispatcher.TaskFailure<UUID> failure : report.failures())
                MiXianTu.LOGGER.error("Failed to update NPC {} in {}", failure.key(), level.dimension().identifier(), failure.exception());
            List<Mob> active = new ArrayList<>();
            for (RuntimeActivity activity : state.npcs.values()) {
                Mob mob = activity.mob;
                CultivationAttachment cultivation = mob.getExistingData(MxtAttachments.CULTIVATION).orElse(null);
                if (cultivation != null && cultivation.cultivating() && ready(level, mob)) active.add(mob);
            }
            return active;
        }
    }

    private static boolean ready(ServerLevel level, Mob mob) {
        return mob.isAlive() && !mob.isNoAi() && mob.level() == level && level.isPositionEntityTicking(mob.blockPosition());
    }

    private static LevelState levelState(ServerLevel level) {
        return LEVELS.computeIfAbsent(level, LevelState::new);
    }

    public static @Nullable Activity scheduledActivity(NpcProfile profile, int time) {
        Schedule best = null;
        for (Schedule entry : profile.schedule())
            if (entry.contains(time) && (best == null || entry.priority() > best.priority())) best = entry;
        return best == null ? null : profile.activities().get(best.activity());
    }

    public static boolean stopCultivating(Mob mob) {
        CultivationAttachment data = mob.getExistingData(MxtAttachments.CULTIVATION).orElse(null);
        if (data == null || !data.cultivating()) return false;
        return data.cultivation().map(method -> CultivationModeService.stop(mob, data, method).getData().isPresent()).orElse(false);
    }

    private static final class LevelState {
        private final ServerLevel level;
        private final Map<UUID, RuntimeActivity> npcs = new HashMap<>();
        private final TickDispatcher<UUID> tasks;
        private int pathRequests;

        private LevelState(ServerLevel level) {
            this.level = level;
            this.tasks = new TickDispatcher<>(level.getGameTime(), level.getSeed(), TickExecutionLimit.fixed(64));
        }

        private void track(Mob mob) {
            UUID id = mob.getUUID();
            if (this.npcs.containsKey(id)) return;
            RuntimeActivity runtime = new RuntimeActivity(mob);
            this.npcs.put(id, runtime);
            this.tasks.scheduleOnce(id, 1 + Math.floorMod(id.hashCode(), 10), () -> this.decide(runtime));
        }

        private void remove(Mob mob) {
            UUID id = mob.getUUID();
            RuntimeActivity running = this.npcs.get(id);
            if (running == null || running.mob != mob) return;
            this.npcs.remove(id);
            NpcInteractions.invalidate(mob);
            this.tasks.cancel(id);
            running.clearActivity();
        }

        private void decide(RuntimeActivity runtime) {
            Mob mob = runtime.mob;
            UUID id = mob.getUUID();
            if (this.npcs.get(id) != runtime) return;
            long now = this.level.getGameTime();
            int interval = 10 + Math.floorMod(id.hashCode(), 11);
            this.tasks.reschedule(id, interval);
            if (!ready(this.level, mob)) {
                runtime.clearActivity();
                return;
            }
            NpcAttachment data = mob.getData(MxtAttachments.NPC);
            Holder<NpcProfile> holder = NpcService.profile(this.level, data);
            if (holder == null) {
                runtime.clearActivity();
                return;
            }
            NpcProfile profile = holder.value();
            if (now < runtime.hurtUntil) {
                this.defend(runtime, profile);
                return;
            }
            runtime.attacker = null;
            if (!(mob instanceof CultivatorEntity)) return;
            Activity activity = this.level.dimensionType().defaultClock().isEmpty() ? null
                    : scheduledActivity(profile, Math.floorMod(this.level.getDefaultClockTime(), 24000));
            if (!Objects.equals(runtime.activity, activity)) {
                runtime.clearActivity();
                runtime.activity = activity;
            }
            if (activity == null || activity.type() == Kind.IDLE) return;
            CultivationAttachment spirit = mob.getExistingData(MxtAttachments.CULTIVATION).orElse(null);
            if (spirit != null && spirit.cultivating() && !runtime.ownsCultivation(spirit)) {
                runtime.stopPath();
                return;
            }
            BlockPos target = this.destination(runtime, data, activity);
            if (!Objects.equals(target, runtime.destination)) {
                runtime.stopPath();
                runtime.destination = target;
            }
            if (target == null || mob.isPassenger()) {
                runtime.stopCultivation();
                runtime.stopPath();
                return;
            }
            if (arrived(mob, target)) {
                runtime.stopPath();
                if (activity.type() == Kind.PATROL) runtime.advance(activity);
                if (activity.type() == Kind.CULTIVATE) {
                    if (mob.onGround() && !mob.isInLiquid()) this.cultivate(runtime, profile);
                    else runtime.stopCultivation();
                }
                return;
            }
            runtime.stopCultivation();
            if (this.move(runtime, target, now) && activity.type() == Kind.PATROL && activity.points().size() > 1)
                runtime.advance(activity);
        }

        private @Nullable BlockPos destination(RuntimeActivity runtime, NpcAttachment data, Activity activity) {
            for (int i = 0; i < activity.points().size(); i++) {
                GlobalPos point = data.point(activity.points().get(runtime.waypoint));
                if (point != null && point.dimension().equals(this.level.dimension()) && this.navigable(runtime.mob, point.pos()))
                    return point.pos();
                runtime.advance(activity);
            }
            return null;
        }

        private boolean navigable(Mob mob, BlockPos target) {
            return !this.level.isOutsideBuildHeight(target) && this.level.getWorldBorder().isWithinBounds(target)
                    && mob.blockPosition().closerThan(target, MAX_PATH_DISTANCE) && this.loaded(target.getX(), target.getZ());
        }

        private boolean loaded(int x, int z) {
            return AuraService.loadedChunk(this.level, SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z)) != null;
        }

        private static boolean arrived(Mob mob, BlockPos target) {
            Vec3 delta = Vec3.atBottomCenterOf(target).subtract(mob.position());
            return Math.abs(delta.y) <= 0.75D && delta.horizontalDistanceSqr() <= 0.81D;
        }

        private void cultivate(RuntimeActivity runtime, NpcProfile profile) {
            Mob mob = runtime.mob;
            CultivationAttachment spirit = mob.getData(MxtAttachments.CULTIVATION);
            if (!spirit.cultivating()) {
                for (Holder<Cultivation> method : profile.cultivation()) {
                    if (NpcService.startCultivation(mob, method)) {
                        runtime.cultivation = method;
                        runtime.cultivationStartedAt = spirit.cultivateStartedAt();
                        break;
                    }
                }
            }
            if (!spirit.cultivating() || profile.breakthroughs().isEmpty()) return;
            long now = this.level.getGameTime();
            if (now < runtime.nextBreakthrough) return;
            runtime.nextBreakthrough = now + 100;
            FormulaContext context = FormulaContexts.forEntity(mob);
            for (Holder<Aura> aura : profile.breakthroughs()) {
                CultivationService.BreakthroughStatus status = CultivationService.breakthroughStatusForChain(mob, aura, context);
                if (status.automatic() && status.reached() && status.conditionsMet())
                    CultivationService.attempt(mob, spirit, mob.getData(SaturnAttachments.RESOURCE_HOLDER), aura, context, () -> true);
            }
        }

        private void defend(RuntimeActivity runtime, NpcProfile profile) {
            if (profile.combatAbilities().isEmpty()) return;
            Mob mob = runtime.mob;
            LivingEntity threat = EntityReference.getLivingEntity(runtime.attacker, this.level);
            if (threat == null || threat.level() != this.level || !mob.canAttack(threat) || mob.isAlliedTo(threat)
                    || threat instanceof Player player && (player.isCreative() || player.isSpectator())
                    || mob.distanceToSqr(threat) > DEFENSE_RANGE_SQUARED || !mob.hasLineOfSight(threat)) return;
            mob.getLookControl().setLookAt(threat);
            if (mob instanceof CultivatorEntity) mob.lookAt(threat, 360.0F, 360.0F);
            AbilityAttachment abilities = mob.getData(SaturnAttachments.ABILITY_HOLDER);
            for (Holder<Ability> ability : profile.combatAbilities())
                if (abilities.has(ability) && AbilityActivationService.activate(mob, ability, null).getFailure().isEmpty())
                    break;
        }

        // Returns true when a search failed and a patrol may try its next point.
        private boolean move(RuntimeActivity runtime, BlockPos target, long now) {
            Mob mob = runtime.mob;
            if (this.pathRequests <= 0 || !mob.getNavigation().isDone() || now < runtime.nextPath) return false;
            this.pathRequests--;
            try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.NPC_PATHFINDING)) {
                Path path = mob.getNavigation().createPath(target, 0, MAX_PATH_DISTANCE);
                if (path != null && path.canReach() && this.loadedRoute(path) && mob.getNavigation().moveTo(path, 0.85D)) {
                    runtime.path = path;
                    runtime.nextPath = now + 30;
                    return false;
                }
                runtime.nextPath = now + 60;
                return true;
            }
        }

        private boolean loadedRoute(Path path) {
            long previous = Long.MIN_VALUE;
            for (int i = 0; i < path.getNodeCount(); i++) {
                Node node = path.getNode(i);
                long chunk = ChunkPos.pack(SectionPos.blockToSectionCoord(node.x), SectionPos.blockToSectionCoord(node.z));
                if (previous != chunk && !this.loaded(node.x, node.z)) return false;
                previous = chunk;
            }
            return true;
        }
    }

    private static final class RuntimeActivity {
        private final Mob mob;
        private @Nullable Activity activity;
        private @Nullable Holder<Cultivation> cultivation;
        private long cultivationStartedAt;
        private @Nullable BlockPos destination;
        private @Nullable Path path;
        private @Nullable EntityReference<LivingEntity> attacker;
        private int waypoint;
        private long hurtUntil;
        private long nextPath;
        private long nextBreakthrough;

        private RuntimeActivity(Mob mob) {
            this.mob = mob;
        }

        private boolean ownsCultivation(CultivationAttachment spirit) {
            return this.cultivation != null && spirit.cultivateStartedAt() == this.cultivationStartedAt
                    && spirit.cultivation().filter(this.cultivation::equals).isPresent();
        }

        private void stopCultivation() {
            CultivationAttachment spirit = this.mob.getExistingData(MxtAttachments.CULTIVATION).orElse(null);
            if (spirit != null && this.ownsCultivation(spirit)) stopCultivating(this.mob);
            this.cultivation = null;
        }

        private void stopPath() {
            PathNavigation navigation = this.mob.getNavigation();
            if (this.path != null && navigation.getPath() != null
                    && this.path.getTarget().equals(navigation.getPath().getTarget())) navigation.stop();
            this.path = null;
        }

        private void advance(Activity activity) {
            this.waypoint = (this.waypoint + 1) % activity.points().size();
        }

        private void clearActivity() {
            this.stopCultivation();
            this.stopPath();
            this.activity = null;
            this.destination = null;
            this.nextPath = 0;
            this.waypoint = 0;
        }
    }
}
