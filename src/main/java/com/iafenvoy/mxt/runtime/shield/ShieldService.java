package com.iafenvoy.mxt.runtime.shield;

import com.iafenvoy.mxt.api.ShieldProjectile;
import com.iafenvoy.mxt.attachment.ShieldAttachment;
import com.iafenvoy.mxt.attachment.ShieldAttachment.Field;
import com.iafenvoy.mxt.data.cost.context.CostSources;
import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.iafenvoy.mxt.network.payload.ShieldAccessS2CPayload;
import com.iafenvoy.mxt.network.payload.ShieldAttackC2SPayload;
import com.iafenvoy.mxt.network.payload.ShieldBreakS2CPayload;
import com.iafenvoy.mxt.network.payload.ShieldContactC2SPayload;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.friend.FriendService;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.iafenvoy.saturn.data.cost.Cost;
import com.iafenvoy.saturn.data.cost.CostPayment;
import com.iafenvoy.saturn.data.cost.context.CostContext;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.TriState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.SweepAttackEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

import java.util.*;

@EventBusSubscriber
public final class ShieldService {
    private static final ThreadLocal<Set<Entity>> CHECKING = ThreadLocal.withInitial(HashSet::new);

    private static final ThreadLocal<Set<UUID>> REPAIRING = ThreadLocal.withInitial(HashSet::new);

    private ShieldService() {
    }

    public static boolean open(Entity owner, Vec3 origin, Holder<EnergyShield> shield) {
        if (!(owner.level() instanceof ServerLevel level) || shield.value().follow() && !(owner instanceof ServerPlayer))
            return false;
        ShieldAttachment data = level.getData(MxtAttachments.ENERGY_SHIELDS);
        List<Field> fields = new ArrayList<>(data.fields());
        fields.removeIf(f -> f.owner().equals(owner.getUUID()) && f.shield().equals(shield) && f.id().version() == 4);
        fields.add(new Field(UUID.randomUUID(), owner.getUUID(), shield, origin,
                level.getGameTime() + shield.value().duration(), shield.value().durability()));
        update(level, data, fields);
        return true;
    }

    public static void openFixed(ServerLevel level, UUID id, UUID owner, Vec3 center, Holder<EnergyShield> shield, long expires) {
        ShieldAttachment data = level.getData(MxtAttachments.ENERGY_SHIELDS);
        List<Field> fields = new ArrayList<>(data.fields());
        fields.removeIf(field -> field.id().equals(id));
        fields.add(new Field(id, owner, shield, center, expires, shield.value().durability()));
        update(level, data, fields);
    }

    public static void maintainFixed(ServerLevel level, UUID id, int repair, long expires) {
        ShieldAttachment data = level.getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null) return;
        List<Field> fields = new ArrayList<>(data.fields());
        for (int i = 0; i < fields.size(); i++) {
            Field field = fields.get(i);
            if (!field.id().equals(id) || field.expires() <= level.getGameTime()) continue;
            int remaining = restoredDurability(field, repair);
            fields.set(i, new Field(id, field.owner(), field.shield(), field.origin(), expires, remaining));
            update(level, data, fields);
            return;
        }
    }

    public static void close(ServerLevel level, UUID id) {
        ShieldAttachment data = level.getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null) return;
        List<Field> fields = new ArrayList<>(data.fields());
        if (fields.removeIf(field -> field.id().equals(id))) update(level, data, fields);
    }

    private static int restoredDurability(Field field, int repair) {
        return (int) Math.min((long) field.remaining() + repair, field.shield().value().durability());
    }

    public static boolean repair(LivingEntity actor, Vec3 position, Holder<EnergyShield> shield,
                                 NumberProvider amount, List<Cost> costs, FormulaContext formula) {
        if (!(actor.level() instanceof ServerLevel level) || shield.value().durability() == 0) return false;
        ShieldAttachment data = level.getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null) return false;

        Field target = null;
        double nearest = Double.POSITIVE_INFINITY;
        double radius = shield.value().radius();
        for (Field field : data.fields()) {
            if (!field.shield().equals(shield) || field.expires() <= level.getGameTime()
                    || field.remaining() <= 0 || field.remaining() >= shield.value().durability()
                    || (!field.owner().equals(actor.getUUID()) && !allows(level, field, actor, EnergyShield.Access.FRIENDS)))
                continue;
            Vec3 center = field.origin();
            if (shield.value().follow()) {
                Player owner = level.getPlayerByUUID(field.owner());
                if (owner == null || !owner.isAlive()) continue;
                center = owner.getBoundingBox().getCenter();
            }
            double distance = position.distanceToSqr(center);
            if (distance <= radius * radius && distance < nearest) {
                target = field;
                nearest = distance;
            }
        }
        if (target == null) return false;
        double value = amount.evaluate(formula);
        if (!Double.isFinite(value) || Math.round(value) <= 0) return false;
        int repair = (int) Math.min(Math.round(value), shield.value().durability() - target.remaining());
        Set<UUID> repairing = REPAIRING.get();
        if (!repairing.add(target.id())) return false;
        try {
            if (CostPayment.pay(costs, CostContext.of(actor, formula, CostSources.SHIELD_REPAIR)) instanceof Result.FailureResult<?>)
                return false;
            List<Field> fields = new ArrayList<>(data.fields());
            for (int i = 0; i < fields.size(); i++) {
                Field field = fields.get(i);
                if (!field.id().equals(target.id())) continue;
                int restored = restoredDurability(field, repair);
                fields.set(i, new Field(field.id(), field.owner(), field.shield(), field.origin(), field.expires(), restored));
                update(level, data, fields);
                return true;
            }
            return false;
        } finally {
            repairing.remove(target.id());
        }
    }

    private static void update(ServerLevel level, ShieldAttachment data, List<Field> fields) {
        data.setFields(fields);
        level.syncData(MxtAttachments.ENERGY_SHIELDS);
        syncAccess(level, data);
    }

    private static void syncAccess(ServerLevel level, ShieldAttachment data) {
        data.retainPlayers(level.players());
        for (ServerPlayer player : level.players()) {
            Map<UUID, Byte> permissions = permissions(player, data.fields());
            if (data.changed(player, permissions))
                PacketDistributor.sendToPlayer(player, new ShieldAccessS2CPayload(permissions));
        }
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ShieldAttachment data = level.getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null || data.fields().isEmpty()) return;
        List<Field> active = data.fields().stream().filter(f -> f.expires() > level.getGameTime() && (!f.shield().value().follow()
                || level.getPlayerByUUID(f.owner()) instanceof ServerPlayer p && p.isAlive())).toList();
        if (active.size() != data.fields().size()) update(level, data, active);
        else syncAccess(level, data);
    }

    private static final int ENTER = 1, EXIT = 2;

    public static Map<UUID, Byte> permissions(ServerPlayer player, List<Field> fields) {
        Map<UUID, Byte> result = new HashMap<>();
        for (Field field : fields) {
            EnergyShield shield = field.shield().value();
            boolean enter = allows(player.level(), field, player, shield.entry());
            boolean exit = shield.entry() == shield.exit() ? enter : allows(player.level(), field, player, shield.exit());
            result.put(field.id(), (byte) ((enter ? ENTER : 0) | (exit ? EXIT : 0)));
        }
        return result;
    }

    public record Stop(UUID field, Vec3 motion) {
    }

    public static @Nullable Stop predict(Player player, Vec3 motion, Map<UUID, Byte> permissions) {
        if (player.isSpectator()) return null;
        Level level = player.level();
        ShieldAttachment data = level.getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null || data.fields().isEmpty()) return null;
        double first = Double.POSITIVE_INFINITY;
        UUID id = null;
        for (Field field : data.fields()) {
            Byte access = permissions.get(field.id());
            if (access == null || access == (ENTER | EXIT)) continue;
            EnergyShield shield = field.shield().value();
            Vec3 center = field.origin();
            if (shield.follow()) {
                Player owner = level.getPlayerByUUID(field.owner());
                if (owner == null || owner == player || !owner.isAlive()) continue;
                center = owner.getBoundingBox().getCenter();
            }
            double time = ShieldSweep.blockedTime(player.getBoundingBox(), center, motion, shield.radius(),
                    (access & ENTER) != 0, (access & EXIT) != 0);
            if (time < first) {
                first = time;
                id = field.id();
            }
        }
        if (id == null) return null;
        double fraction = Math.max(0, first - 1.0E-5 / motion.length());
        return new Stop(id, motion.scale(fraction));
    }

    static @Nullable Hit aim(Player player, Map<UUID, Byte> permissions) {
        Level level = player.level();
        ShieldAttachment data = level.getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null || permissions.isEmpty()) return null;
        Vec3 eye = player.getEyePosition();
        AttackRange range = player.getAttackRangeWith(player.getMainHandItem());
        double reach = range.effectiveMaxRange(player);
        // The sweep requires crossing the surface, including a hit exactly at maximum reach.
        Vec3 direction = player.isPassenger() ? player.getViewVector(1) : player.getForward();
        Vec3 ray = direction.normalize().scale(reach + 1.0E-7);
        AABB point = new AABB(eye, eye);
        Hit best = null;
        for (Field field : data.fields()) {
            Byte access = permissions.get(field.id());
            if (access == null || access == (ENTER | EXIT) || field.expires() <= level.getGameTime()) continue;
            EnergyShield shield = field.shield().value();
            Vec3 center = field.origin();
            if (shield.follow()) {
                Player owner = level.getPlayerByUUID(field.owner());
                if (owner == null || !owner.isAlive()) continue;
                center = owner.getBoundingBox().getCenter();
            }
            double t = ShieldSweep.blockedTime(point, center, ray, shield.radius(),
                    (access & ENTER) != 0, (access & EXIT) != 0);
            if (!Double.isFinite(t) || best != null && t >= best.time()) continue;
            best = new Hit(field, player, t, center, eye.add(ray.scale(t)));
        }
        if (best == null) return null;
        if (eye.distanceTo(best.point()) + range.hitboxMargin() < range.effectiveMinRange(player)) return null;
        double distance = eye.distanceToSqr(best.point());
        BlockHitResult block = level.clip(new ClipContext(eye, eye.add(ray), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS && eye.distanceToSqr(block.getLocation()) <= distance) return null;
        AABB box = player.getBoundingBox().expandTowards(ray).inflate(1);
        return ProjectileUtil.getEntityHitResult(player, eye, best.point(), box, EntitySelector.CAN_BE_PICKED, distance) == null ? best : null;
    }

    @SubscribeEvent
    public static void sweep(SweepAttackEvent event) {
        if (event.getTarget() instanceof ShieldTarget) event.setSweeping(false);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void intercept(AttackEntityEvent event) {
        if (event.getTarget() instanceof ShieldTarget || !(event.getEntity() instanceof ServerPlayer player)) return;
        ShieldAttachment data = player.level().getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null || data.fields().isEmpty()) return;
        Hit hit = aim(player, permissions(player, data.fields()));
        if (hit == null) return;
        event.setCanceled(true);
        if (data.acceptAttack(player, player.level().getGameTime())) strike(player, hit);
    }

    public static void attack(ShieldAttackC2SPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) attack(player, payload.field());
    }

    public static void attack(ServerPlayer player, UUID expected) {
        ServerLevel level = player.level();
        ShieldAttachment data = level.getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        ItemStack item = player.getMainHandItem();
        if (data == null || data.fields().isEmpty() || player.isSpectator() || !player.isAlive() || player.isUsingItem()
                || !item.isItemEnabled(level.enabledFeatures()) || player.cannotAttackWithItem(item, 0)
                || !data.acceptAttack(player, level.getGameTime())) return;
        Hit hit = aim(player, permissions(player, data.fields()));
        if (hit == null || !hit.field().id().equals(expected)) return;
        strike(player, hit);
    }

    private static void strike(ServerPlayer player, Hit hit) {
        ShieldTarget target = new ShieldTarget(player.level(), hit.field(), hit.center(), hit.point());
        try {
            player.attack(target);
        } finally {
            target.discard();
        }
        contactAction(hit, target.received());
        Vec3 pos = hit.point();
        player.level().sendParticles(ParticleTypes.CRIT, pos.x, pos.y, pos.z, 5, 0.08, 0.08, 0.08, 0.05);
    }

    public static void contact(ShieldContactC2SPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) contact(player, payload);
    }

    public static void contact(ServerPlayer player, ShieldContactC2SPayload payload) {
        ServerLevel level = player.level();
        Vec3 motion = payload.motion();
        if (player.isSpectator() || !player.isAlive() || player.isPassenger() || !motion.isFinite() || motion.lengthSqr() < 1.0E-12)
            return;
        ShieldAttachment data = level.getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null || !data.acceptReport(player, level.getGameTime())) return;
        // A client may report intent only at the wall, never select a target or a durability cost.
        Vec3 step = motion.lengthSqr() > 0.0001 ? motion.normalize().scale(0.01) : motion;
        for (Field field : data.fields()) {
            if (!field.id().equals(payload.field()) || field.expires() <= level.getGameTime()) continue;
            Vec3 center = field.origin();
            if (field.shield().value().follow()) {
                Player owner = level.getPlayerByUUID(field.owner());
                if (owner == null || owner == player || !owner.isAlive()) return;
                center = owner.getBoundingBox().getCenter();
            }
            Hit hit = test(null, level, field, player, center, step, false);
            if (hit != null) settle(level, data, hit);
            return;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void impact(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit && hit.getEntity() instanceof ShieldTarget) return;
        Projectile projectile = event.getProjectile();
        Vec3 end = event.getRayTraceResult().getLocation();
        if (ShieldProjectile.intercept(projectile, end)) event.setCanceled(true);
    }

    public static boolean blocked(Entity mover, double x, double y, double z) {
        if (!(mover.level() instanceof ServerLevel level) || !mover.isAddedToLevel() || mover.isRemoved() || mover.isSpectator()
                || x == mover.getX() && y == mover.getY() && z == mover.getZ()) return false;
        ShieldAttachment data = level.getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null || data.fields().isEmpty()) return false;
        Set<Entity> checking = CHECKING.get();
        if (!checking.add(mover)) return !(mover instanceof ShieldProjectile);
        try {
            Vec3 delta = new Vec3(x, y, z).subtract(mover.position());
            Hit first = null;
            for (Field field : data.fields()) {
                if (field.expires() <= level.getGameTime()) continue;
                if (!field.shield().value().follow()) {
                    first = test(first, level, field, mover, field.origin(), delta, false);
                    continue;
                }
                Entity owner = level.getPlayerByUUID(field.owner());
                if (owner == null || !owner.isAlive()) continue;
                Vec3 center = owner.getBoundingBox().getCenter();
                if (owner != mover) first = test(first, level, field, mover, center, delta, false);
                else {
                    double diameter = field.shield().value().radius() * 2;
                    AABB path = AABB.ofSize(center, diameter, diameter, diameter).expandTowards(delta);
                    Iterable<Entity> candidates = delta.lengthSqr() > 256 * 256 ? level.getEntities().getAll() : level.getEntities(mover, path);
                    for (Entity other : candidates)
                        if (other != mover && other.isAlive() && !other.isSpectator())
                            first = test(first, level, field, other, center, delta.scale(-1), true);
                }
            }
            if (first == null) return false;
            settle(level, data, first);
            return true;
        } finally {
            checking.remove(mover);
            if (checking.isEmpty()) CHECKING.remove();
        }
    }

    private static Hit test(Hit best, ServerLevel level, Field field, Entity entity, Vec3 center, Vec3 delta, boolean movingShield) {
        EnergyShield shield = field.shield().value();
        AABB box = entity.getBoundingBox();
        boolean entry = box.getCenter().distanceToSqr(center) >= shield.radius() * shield.radius();
        double time = ShieldSweep.hit(box, center, delta, shield.radius(), entry);
        if (!Double.isFinite(time) || best != null && time >= best.time()) return best;
        Entity actor = entity instanceof ShieldProjectile projectile ? projectile.mxt$shieldOwner() : entity;
        if (allows(level, field, actor, entry ? shield.entry() : shield.exit())) {
            if (!entry || shield.entry() == shield.exit() || allows(level, field, actor, shield.exit())) return best;
            time = ShieldSweep.blockedTime(box, center, delta, shield.radius(), true, false);
            if (!Double.isFinite(time)) return best;
            if (best != null && time >= best.time()) return best;
        }
        Vec3 displacement = delta.scale(time);
        Vec3 normal = box.getCenter().add(displacement).subtract(center).normalize();
        if (movingShield) center = center.subtract(displacement);
        return new Hit(field, entity, time, center, center.add(normal.scale(shield.radius())));
    }

    static boolean allows(ServerLevel level, Field field, @Nullable Entity actor, EnergyShield.Access access) {
        if (actor == null) return false;
        return switch (access) {
            case NONE -> false;
            case OWNER -> actor.getUUID().equals(field.owner());
            case FRIENDS ->
                    FriendService.identify(field.owner(), level.getEntity(field.owner()), actor) == TriState.TRUE;
        };
    }

    private static void settle(ServerLevel level, ShieldAttachment data, Hit hit) {
        Entity entity = hit.entity();
        if (!data.firstContact(level.getGameTime(), hit.field().id(), entity.getId())) return;
        if (!(entity instanceof ShieldProjectile projectile)) {
            contactAction(hit, 0);
            return;
        }
        ShieldTarget target = new ShieldTarget(level, hit.field(), hit.center(), hit.point());
        Set<Entity> checking = CHECKING.get();
        boolean added = checking.add(entity);
        try {
            // Explosive projectiles use their current position as the blast origin.
            entity.setPos(hit.point());
            contactAction(hit, 0);
            if (!entity.isRemoved()) projectile.mxt$onShieldImpact(new EntityHitResult(target, hit.point()));
        } finally {
            if (added) checking.remove(entity);
            target.discard();
            if (!entity.isRemoved()) entity.discard();
        }
    }

    private static void contactAction(Hit hit, double meleeDamage) {
        Entity entity = hit.entity();
        Field field = hit.field();
        EnergyShield shield = field.shield().value();
        FormulaContext context = FormulaContext.of(entity, Map.of(
                "shield_remaining", (double) field.remaining(), "shield_durability", (double) shield.durability(),
                "melee_damage", meleeDamage));
        boolean projectile = entity instanceof ShieldProjectile;
        (projectile ? shield.projectile() : shield.contact()).execute(new EntityActionContext(entity, context, hit.point()));
    }

    static boolean damage(ServerLevel level, Field original, Vec3 center, Vec3 point, float amount) {
        if (!Float.isFinite(amount) || amount <= 0) return false;
        ShieldAttachment data = level.getData(MxtAttachments.ENERGY_SHIELDS);
        List<Field> fields = new ArrayList<>(data.fields());
        for (int i = 0; i < fields.size(); i++) {
            Field field = fields.get(i);
            if (!field.id().equals(original.id())) continue;
            int cost = Math.round(amount);
            if (field.remaining() == 0 || cost == 0) return true;
            boolean broken = cost >= field.remaining();
            if (broken) fields.remove(i);
            else
                fields.set(i, new Field(field.id(), field.owner(), field.shield(), field.origin(), field.expires(), field.remaining() - cost));
            update(level, data, fields);
            EnergyShield shield = field.shield().value();
            EnergyShield.Effects effects = shield.effects();
            level.playSound(null, point.x, point.y, point.z, broken ? effects.breakSound() : effects.hitSound(), SoundSource.BLOCKS, 1, 1);
            if (!broken) return true;
            if (effects.count() > 0) {
                ShieldBreakS2CPayload packet = new ShieldBreakS2CPayload(field.shield(), center);
                for (ServerPlayer viewer : level.players()) {
                    if (ShieldBurst.inRange(viewer.getEyePosition(), center, shield.radius()))
                        PacketDistributor.sendToPlayer(viewer, packet);
                }
            }
            Entity owner = level.getEntity(field.owner());
            if (owner != null) shield.broken().execute(new EntityActionContext(owner, FormulaContext.of(owner), point));
            return true;
        }
        return false;
    }

    record Hit(Field field, Entity entity, double time, Vec3 center, Vec3 point) {
    }
}
