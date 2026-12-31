package com.iafenvoy.mxt.probe.world;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.iafenvoy.mxt.api.ShieldProjectile;
import com.iafenvoy.mxt.attachment.ShieldAttachment;
import com.iafenvoy.mxt.data.action.builtin.entity.ExplodeAction;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.iafenvoy.mxt.entity.MeteorEntity;
import com.iafenvoy.mxt.entity.SpiritBurstEntity;
import com.iafenvoy.mxt.entity.SwordAuraEntity;
import com.iafenvoy.mxt.entity.VisualProjectileEntity;
import com.iafenvoy.mxt.item.block.entity.SpiritCraftingTableBlockEntity;
import com.iafenvoy.mxt.network.payload.ShieldContactC2SPayload;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtBlocks;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.shield.ShieldBurst;
import com.iafenvoy.mxt.runtime.shield.ShieldExplosions;
import com.iafenvoy.mxt.runtime.shield.ShieldService;
import com.iafenvoy.mxt.runtime.shield.ShieldSweep;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.ability.type.ActiveAbilityType;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.iafenvoy.saturn.data.resource.Resource;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import org.jspecify.annotations.NonNull;

import java.util.*;
import java.util.function.Consumer;

public final class ShieldProbes {
    private ShieldProbes() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.of("world/shield/sweep", ShieldProbes::sweep),
                Probe.of("world/shield/limits", ShieldProbes::limits),
                Probe.of("world/shield/repair", ShieldProbes::repair),
                Probe.of("world/shield/sounds", ShieldProbes::sounds),
                Probe.of("world/shield/burst", ShieldProbes::burst),
                Probe.of("world/shield/arrow", ShieldProbes::arrow),
                Probe.of("world/shield/sharpness", ShieldProbes::sharpness),
                Probe.of("world/shield/power_bow", ShieldProbes::powerBow),
                Probe.of("world/shield/sword_explosion", ShieldProbes::swordExplosion),
                Probe.of("world/shield/explosion_access", ShieldProbes::explosionAccess),
                Probe.of("world/shield/sword_aura", c -> visualImpact(c, false)),
                Probe.of("world/shield/meteor", c -> visualImpact(c, true)),
                Probe.of("world/shield/custom_projectile", ShieldProbes::customProjectile),
                Probe.of("world/shield/impact_event", ShieldProbes::impactEvent),
                Probe.of("world/shield/spirit_burst", ShieldProbes::spiritBurst),
                Probe.of("world/shield/explosion", ShieldProbes::explosion),
                Probe.of("world/shield/explosion_wall", ShieldProbes::explosionWall),
                Probe.of("world/shield/dynamic_melee", c -> meleeDamage(c, "dynamic", 18)),
                Probe.of("world/shield/melee", ShieldProbes::melee),
                Probe.of("world/shield/melee_block", ShieldProbes::meleeBlock),
                Probe.of("world/shield/melee_access", ShieldProbes::meleeAccess),
                Probe.of("world/shield/melee_target", ShieldProbes::meleeTarget),
                Probe.of("world/shield/melee_damage", c -> meleeDamage(c, "prison", 98)),
                Probe.of("world/shield/spectator", ShieldProbes::spectator),
                Probe.of("world/shield/prediction", ShieldProbes::prediction),
                Probe.of("world/shield/command", ShieldProbes::command),
                Probe.of("world/shield/dome", ShieldProbes::dome),
                Probe.of("world/shield/escort", ShieldProbes::escort));
    }

    private static void melee(ProbeContext c) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        double base = player.getAttribute(Attributes.ATTACK_DAMAGE).getBaseValue();
        try {
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getViewVector(1);
            ShieldService.open(player, eye.add(look.scale(10)), c.require(MxtResourceKeys.ENERGY_SHIELD, "prison"));
            ShieldService.open(player, eye.subtract(look.scale(2)), c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"));
            ShieldAttachment.Field near = data.fields().getLast();
            player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(5);
            player.resetAttackStrengthTicker();
            ShieldService.attack(player, near.id());
            ShieldService.attack(player, near.id());
            c.expect("one melee attack on nearest surface", data.fields().getLast().remaining(), 4);
            c.expect("far shield untouched", data.fields().get(before.size()).remaining(), 100);
        } finally {
            player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(base);
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void meleeBlock(ProbeContext c) {
        ServerPlayer player = c.player();
        // Keep the previous head rotation to simulate a turn immediately before the click.
        player.setYRot(-90);
        player.setXRot(0);
        Vec3 eye = player.getEyePosition();
        BlockPos pos = BlockPos.containing(eye.add(1, 0, 0));
        BlockState original = c.level().getBlockState(pos);
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        try {
            c.level().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            ShieldService.open(player, eye.subtract(1, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"));
            ShieldService.attack(player, data.fields().getLast().id());
            c.expect("stone blocks melee", data.fields().getLast().remaining(), 5);
        } finally {
            c.level().setBlockAndUpdate(pos, original);
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void meleeAccess(ProbeContext c) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        try {
            Vec3 center = player.getEyePosition().add(player.getViewVector(1).scale(4));
            ShieldService.open(player, center, c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"));
            ShieldService.attack(player, data.fields().getLast().id());
            c.expect("permitted entry ignores near surface", data.fields().getLast().remaining(), 5);
        } finally {
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void meleeTarget(ProbeContext c) {
        ServerPlayer player = c.player();
        ServerPlayer visitor = c.joinBeside(player, 2, 0);
        c.look(-90, 0);
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        try {
            Vec3 eye = player.getEyePosition();
            Holder<EnergyShield> prison = c.require(MxtResourceKeys.ENERGY_SHIELD, "prison");
            ShieldService.open(player, eye.add(10.5, 0, 0), prison);
            ShieldService.attack(player, data.fields().getLast().id());
            c.expect("nearer entity takes priority", data.fields().getLast().remaining(), 100);
            ShieldService.open(player, eye.subtract(2, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"));
            AttackEntityEvent attack = new AttackEntityEvent(player, visitor);
            ShieldService.intercept(attack);
            c.check("entity attack blocked by nearer shield", attack.isCanceled());
        } finally {
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void sounds(ProbeContext c) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 start = player.position();
        Vec3 center = start.add(5, 0, 0);
        List<SoundEvent> sounds = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getLevel() == c.level() && event.getSource() == SoundSource.BLOCKS && event.getSound() != null)
                sounds.add(event.getSound().value());
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            ShieldService.open(player, center, c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            shoot(c, start);
            c.check("zero cost is silent", sounds.isEmpty());
            player.setPos(center);
            player.setPos(center);
            c.check("contact is silent", sounds.isEmpty());
            fireArrow(c, start, 1, 2);
            c.expect("custom impact once", sounds, List.of(SoundEvents.AMETHYST_BLOCK_HIT));
            sounds.clear();
            data.setFields(before);
            ShieldService.open(player, center, c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"));
            for (int i = 0; i < 3; i++) fireArrow(c, start, 1, 2);
            c.expect("only glass on final impact", sounds, List.of(SoundEvents.HEAVY_CORE_PLACE,
                    SoundEvents.HEAVY_CORE_PLACE, SoundEvents.GLASS_BREAK));
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
            player.setPos(start);
        }
    }

    private static void shoot(ProbeContext c, Vec3 start) {
        Snowball shot = new Snowball(EntityType.SNOWBALL, c.level());
        try {
            shot.setPos(start);
            c.level().addFreshEntity(shot);
            shot.setPos(start.add(10, 0, 0));
            c.check("snowball intercepted", shot.isRemoved());
        } finally {
            shot.discard();
        }
    }

    private static void burst(ProbeContext c) {
        for (String id : List.of("dynamic", "giant")) {
            EnergyShield shield = c.require(MxtResourceKeys.ENERGY_SHIELD, id).value();
            boolean giant = id.equals("giant");
            Vec3 eye = giant ? new Vec3(1024, 0, 0) : Vec3.ZERO;
            c.check("particle type " + id, shield.effects().particle() == (giant ? ParticleTypes.END_ROD : ParticleTypes.ELECTRIC_SPARK));
            List<Vec3> points = new ArrayList<>();
            ShieldBurst.emit(eye, Vec3.ZERO, shield, (point, velocity) -> {
                points.add(point);
                c.check("on shell and in range", close(point.length(), shield.radius()) && point.distanceTo(eye) < 32);
                c.check("outward speed", close(point.normalize().dot(velocity), giant ? 0.15 : 0.2));
            });
            c.expect("particle count " + id, points.size(), giant ? 128 : 96);
            ShieldBurst.emit(new Vec3(0, 2048, 0), Vec3.ZERO, shield, (p, v) -> c.fail("distant burst"));
        }
    }

    private static void fireArrow(ProbeContext c, Vec3 start, double speed, double base) {
        Arrow arrow = new Arrow(EntityType.ARROW, c.level());
        try {
            arrow.setPos(start);
            arrow.setDeltaMovement(speed, 0, 0);
            arrow.setBaseDamage(base);
            c.level().addFreshEntity(arrow);
            arrow.setPos(start.add(10, 0, 0));
            c.check("arrow intercepted", arrow.isRemoved());
        } finally {
            arrow.discard();
        }
    }

    private static void arrow(ProbeContext c) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 start = player.getEyePosition();
        try {
            ShieldService.open(player, start.add(5, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            fireArrow(c, start, 1.25, 2);
            c.expect("vanilla rounds 2.5 up", data.fields().getLast().remaining(), 17);
            fireArrow(c, start, 3, 4);
            c.expect("fast arrow deals twelve", data.fields().getLast().remaining(), 5);
        } finally {
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void sharpness(ProbeContext c) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
        double original = speed.getBaseValue();
        ItemStack held = player.getMainHandItem();
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.enchant(c.registries().getOrThrow(Enchantments.SHARPNESS), 5);
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, sword);
            speed.setBaseValue(100);
            player.resetAttackStrengthTicker();
            Vec3 center = player.getEyePosition().add(player.getForward().scale(5));
            ShieldService.open(player, center, c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            int base = (int) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
            ShieldService.attack(player, data.fields().getLast().id());
            c.expect("sharpness V adds three", data.fields().getLast().remaining(), 20 - base - 3);
        } finally {
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            speed.setBaseValue(original);
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void powerBow(ProbeContext c) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        ItemStack bow = new ItemStack(Items.BOW);
        bow.enchant(c.registries().getOrThrow(Enchantments.POWER), 5);
        Arrow arrow = new Arrow(c.level(), player, new ItemStack(Items.ARROW), bow);
        try {
            Vec3 start = player.getEyePosition();
            ShieldService.open(player, start.add(5, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            arrow.setDeltaMovement(3, 0, 0);
            c.level().addFreshEntity(arrow);
            arrow.tick();
            c.check("power arrow intercepted in flight", arrow.isRemoved());
            c.expect("power V adds three before speed", data.fields().getLast().remaining(), 5);
        } finally {
            arrow.discard();
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void swordExplosion(ProbeContext c) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 start = player.getEyePosition();
        SwordAuraEntity aura = new SwordAuraEntity(c.level(), start, new Vec3(8, 0, 0));
        try {
            ShieldService.open(player, start.add(5, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            aura.setCollideAction(player, new ExplodeAction(1, Level.ExplosionInteraction.NONE, Optional.empty(), false));
            c.level().addFreshEntity(aura);
            aura.tick();
            c.expect("one point-blank power one blast", data.fields().getLast().remaining(), 5);
        } finally {
            aura.discard();
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void explosionAccess(ProbeContext c) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 origin = player.getEyePosition();
        BlockPos behind = BlockPos.containing(origin.add(2, 0, 0));
        try {
            ShieldService.open(player, origin.add(4, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"));
            new ServerExplosion(c.level(), player, null, null, origin, 2, false, Explosion.BlockInteraction.KEEP).explode();
            c.expect("owner blast allowed to enter", data.fields().getLast().remaining(), 5);
            ServerExplosion blast = new ServerExplosion(c.level(), null, null, null, origin, 3, false, Explosion.BlockInteraction.DESTROY);
            ArrayList<BlockPos> blocks = new ArrayList<>(List.of(behind, BlockPos.containing(origin)));
            ExplosionEvent.Detonate event = new ExplosionEvent.Detonate(c.level(), blast, new ArrayList<>(), blocks);
            ShieldExplosions.detonate(event);
            c.expect("only exposed block remains", blocks, List.of(BlockPos.containing(origin)));
            new ServerExplosion(c.level(), null, null, null, origin, 3, false, Explosion.BlockInteraction.KEEP).explode();
            c.expect("unowned blast breaks shield", data.fields(), before);
        } finally {
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void customProjectile(ProbeContext c) {
        ServerPlayer player = c.player();
        Vec3 start = player.getEyePosition();
        Vec3 center = start.add(5, 0, 0);
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        class CustomShot extends Marker implements ShieldProjectile {
            int hits;

            CustomShot() {
                super(EntityType.MARKER, c.level());
            }

            @Override
            public Entity mxt$shieldOwner() {
                return player;
            }

            @Override
            public void mxt$onShieldImpact(EntityHitResult hit) {
                this.hits++;
                c.check("projectile moved to surface", this.position().equals(hit.getLocation())
                        && close(this.position().distanceTo(center), 3));
                hit.getEntity().hurtServer(c.level(), c.level().damageSources().generic(), 4);
            }
        }
        CustomShot shot = new CustomShot();
        try {
            shot.setPos(start);
            c.level().addFreshEntity(shot);
            ShieldService.open(player, center, c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"));
            shot.setPos(center);
            c.check("owner allowed in", shot.position().equals(center) && shot.hits == 0);
            shot.setPos(start);
            c.expect("single custom impact", shot.hits, 1);
            c.expect("custom damage", data.fields().getLast().remaining(), 1);
            c.check("framework removes shot", shot.isRemoved());
        } finally {
            shot.discard();
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void impactEvent(ProbeContext c) {
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 start = c.player().getEyePosition();
        List<Vec3> hits = new ArrayList<>();
        Consumer<ProjectileImpactEvent> listener = event -> {
            if (event.getProjectile().level() != c.level() || !(event.getProjectile() instanceof Arrow)) return;
            hits.add(event.getRayTraceResult().getLocation());
            event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            ShieldService.open(c.player(), start.add(5, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            fireArrow(c, start, 3, 2);
            c.expect("one NeoForge impact", hits.size(), 1);
            c.expect("canceled impact did not damage shield", data.fields().getLast().remaining(), 20);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void spiritBurst(ProbeContext c) {
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Holder<Aura> qi = c.require(MxtResourceKeys.AURA, "qi");
        BlockPos pos = c.at(6, 2, 5);
        BlockState state = c.level().getBlockState(pos);
        SpiritBurstEntity burst = new SpiritBurstEntity(c.level(), c.player(), qi, 0.5, 0xFFFFFF);
        try {
            c.level().setBlockAndUpdate(pos, MxtBlocks.SPIRIT_CRAFTING_TABLE.get().defaultBlockState());
            SpiritCraftingTableBlockEntity table = (SpiritCraftingTableBlockEntity) c.level().getBlockEntity(pos);
            table.configureAuraCosts(Map.of(qi, 1.0));
            Vec3 start = pos.getCenter().add(-4, 1, 0);
            burst.setPos(start);
            burst.setDeltaMovement(5, 0, 0);
            c.level().addFreshEntity(burst);
            ShieldService.open(c.player(), start.add(5, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            burst.tick();
            c.check("intercepted before deposit", burst.isRemoved() && close(table.getAmount(qi), 0));
            c.expect("no damage from transfer", data.fields().getLast().remaining(), 20);
            data.setFields(before);
            ShieldService.open(c.player(), start.add(5, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"));
            SpiritBurstEntity allowed = new SpiritBurstEntity(c.level(), c.player(), qi, 0.5, 0xFFFFFF);
            try {
                allowed.setPos(start);
                allowed.setDeltaMovement(5, 0, 0);
                c.level().addFreshEntity(allowed);
                allowed.tick();
                c.check("permitted burst deposits once", allowed.isRemoved() && close(table.getAmount(qi), 0.5));
            } finally {
                allowed.discard();
            }
        } finally {
            burst.discard();
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
            c.level().setBlockAndUpdate(pos, state);
        }
    }

    private static void visualImpact(ProbeContext c, boolean meteor) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 start = player.getEyePosition();
        Vec3 center = start.add(5, 0, 0);
        Vec3 velocity = new Vec3(8, 0, 0);
        VisualProjectileEntity aura = meteor ? new MeteorEntity(c.level(), start, velocity)
                : new SwordAuraEntity(c.level(), start, velocity);
        List<Vec3> points = new ArrayList<>();
        try {
            ShieldService.open(player, center, c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            aura.setCollideAction(player, new EntityAction() {
                @Override
                public @NonNull MapCodec<? extends EntityAction> codec() {
                    return MapCodec.unit(this);
                }

                @Override
                public void execute(@NonNull EntityActionContext ctx) {
                    c.check("original caster", ctx.entity() == player);
                    points.add(ctx.position());
                }
            });
            c.level().addFreshEntity(aura);
            aura.tick();
            c.check("discarded", aura.isRemoved());
            c.expect("one collision", points.size(), 1);
            if (!points.isEmpty()) c.check("impact on shell", close(points.getFirst().distanceTo(center), 3));
            c.expect("visual alone deals no damage", data.fields().getLast().remaining(), 20);
        } finally {
            aura.discard();
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void explosion(ProbeContext c) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 origin = player.getEyePosition().subtract(3, 0, 0);
        float health = player.getHealth();
        try {
            ShieldService.open(player, origin.add(5, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            new ServerExplosion(c.level(), null, null, null, origin, 2, false, Explosion.BlockInteraction.KEEP).explode();
            c.expect("blast two blocks from surface", data.fields().getLast().remaining(), 8);
            c.check("sheltered player", close(player.getHealth(), health));
        } finally {
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void explosionWall(ProbeContext c) {
        ServerPlayer player = c.player();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 origin = player.getEyePosition();
        BlockPos pos = BlockPos.containing(origin.add(1, 0, 0));
        BlockState state = c.level().getBlockState(pos);
        try {
            c.level().setBlockAndUpdate(pos, Blocks.OBSIDIAN.defaultBlockState());
            ShieldService.open(player, origin.add(5, 0, 0), c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            new ServerExplosion(c.level(), player, null, null, origin, 2, false, Explosion.BlockInteraction.KEEP).explode();
            c.expect("solid wall occludes blast", data.fields().getLast().remaining(), 20);
        } finally {
            c.level().setBlockAndUpdate(pos, state);
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void meleeDamage(ProbeContext c, String id, int expected) {
        ServerPlayer player = c.player();
        AttributeInstance damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
        double original = damage.getBaseValue();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        try {
            damage.setBaseValue(10);
            player.resetAttackStrengthTicker();
            Holder<EnergyShield> shield = c.require(MxtResourceKeys.ENERGY_SHIELD, id);
            Vec3 center = player.getEyePosition().add(player.getViewVector(1).scale(shield.value().radius() + 2));
            ShieldService.open(player, center, shield);
            ShieldService.attack(player, data.fields().getLast().id());
            c.expect("uncharged melee cost for " + id, data.fields().getLast().remaining(), expected);
        } finally {
            damage.setBaseValue(original);
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void spectator(ProbeContext c) {
        ServerPlayer owner = c.player();
        ServerPlayer visitor = c.joinWithGameMode(new Vec3(8.5, 0, 4.5), GameType.SURVIVAL);
        GameType mode = visitor.gameMode();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 start = owner.position();
        Vec3 outside = visitor.position();
        try {
            ShieldService.open(owner, owner.getBoundingBox().getCenter(), c.require(MxtResourceKeys.ENERGY_SHIELD, "dynamic"));
            Map<UUID, Byte> denied = ShieldService.permissions(visitor, data.fields());
            Vec3 inward = start.subtract(outside);
            visitor.setGameMode(GameType.SPECTATOR);
            if (!c.check("spectator mode active", visitor.isSpectator())) return;
            c.check("ignore pre-switch permissions", ShieldService.predict(visitor, inward, denied) == null);
            visitor.setPos(start);
            c.expect("spectator enters", visitor.position(), start);
            visitor.setPos(outside);
            c.expect("spectator exits", visitor.position(), outside);
            visitor.setGameMode(GameType.SURVIVAL);
            visitor.setPos(start);
            c.expect("collision resumes in survival", visitor.position(), outside);
            data.setFields(before);
            visitor.setGameMode(GameType.SPECTATOR);
            ShieldService.open(owner, start, c.require(MxtResourceKeys.ENERGY_SHIELD, "escort"));
            owner.setPos(start.add(2, 0, 0));
            c.expect("moving shield passes spectator", owner.position(), start.add(2, 0, 0));
        } finally {
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
            visitor.setGameMode(mode);
            owner.setPos(start);
        }
    }

    private static void repair(ProbeContext c) {
        ServerPlayer owner = c.player();
        ServerPlayer visitor = c.joinBeside(owner, 1, 0);
        Holder<Resource> qi = c.require(SaturnResourceKeys.RESOURCE, "qi");
        ResourceHolderAttachment ownerResources = owner.getData(SaturnAttachments.RESOURCE_HOLDER);
        ResourceHolderAttachment visitorResources = visitor.getData(SaturnAttachments.RESOURCE_HOLDER);
        ownerResources.set(qi, 3, 0, 100, 0, "probe");
        visitorResources.set(qi, 6, 0, 100, 0, "probe");
        ActiveAbilityType ability = (ActiveAbilityType) c.require(SaturnResourceKeys.ABILITY, "shield_repair").value().type();
        EntityAction action = ability.entityAction();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 center = owner.position();
        ShieldAttachment.Field damaged = new ShieldAttachment.Field(UUID.randomUUID(), owner.getUUID(),
                c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"), center, c.level().getGameTime() + 200, 2);
        List<ShieldAttachment.Field> fields = new ArrayList<>(before);
        fields.add(damaged);
        data.setFields(fields);
        try {
            EntityActionContext ownerContext = new EntityActionContext(owner, FormulaContext.of(owner), center);
            EntityActionContext visitorContext = new EntityActionContext(visitor, FormulaContext.of(visitor), center);
            action.execute(visitorContext);
            c.check("stranger pays nothing and cannot repair", close(visitorResources.get(qi), 6)
                    && close(data.fields().getLast().remaining(), 2));
            action.execute(ownerContext);
            c.check("owner pays three and restores two", close(ownerResources.get(qi), 0)
                    && close(data.fields().getLast().remaining(), 4));
            action.execute(ownerContext);
            c.check("insufficient resources leave durability unchanged", close(data.fields().getLast().remaining(), 4));
            owner.getData(MxtAttachments.FRIEND).add(new NameAndId(visitor.getGameProfile()));
            action.execute(visitorContext);
            ShieldAttachment.Field repaired = data.fields().getLast();
            c.check("friend pays three and repair caps at five", close(visitorResources.get(qi), 3)
                    && close(repaired.remaining(), 5));
            c.expect("repair preserves the existing instance and expiry", repaired,
                    new ShieldAttachment.Field(damaged.id(), damaged.owner(), damaged.shield(), center, damaged.expires(), 5));
            action.execute(visitorContext);
            c.check("full shield costs nothing", close(visitorResources.get(qi), 3));
        } finally {
            owner.getData(MxtAttachments.FRIEND).remove(visitor.getUUID());
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void prediction(ProbeContext c) {
        ServerPlayer owner = c.player();
        ServerPlayer visitor = c.joinBeside(owner, 4, 0);
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        try {
            ShieldService.open(owner, owner.getBoundingBox().getCenter(), c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"));
            ShieldAttachment.Field field = data.fields().getLast();
            Vec3 inward = new Vec3(-1, 0, 0);
            Map<UUID, Byte> denied = ShieldService.permissions(visitor, data.fields());
            c.expect("visitor denied both ways", denied.get(field.id()), (byte) 0);
            c.expect("owner can only enter", ShieldService.permissions(owner, data.fields()).get(field.id()), (byte) 1);
            ShieldService.Stop stop = ShieldService.predict(visitor, inward, denied);
            if (!c.check("local collision predicted", stop != null)) return;
            c.check("clip to near wall", close(stop.motion().x, -(1 - visitor.getBbWidth() / 2 - 1.0E-5)));
            visitor.setPos(visitor.position().add(stop.motion()));
            c.expect("prediction costs nothing", data.fields().getLast().remaining(), 5);
            ShieldContactC2SPayload report = new ShieldContactC2SPayload(field.id(), inward);
            ShieldService.contact(visitor, report);
            ShieldService.contact(visitor, report);
            c.expect("verified contact costs nothing", data.fields().getLast().remaining(), 5);
            owner.getData(MxtAttachments.FRIEND).add(new NameAndId(visitor.getGameProfile()));
            Map<UUID, Byte> allowed = ShieldService.permissions(visitor, data.fields());
            c.expect("friend can enter only", allowed.get(field.id()), (byte) 1);
            c.check("friend moves through", ShieldService.predict(visitor, inward, allowed) == null);
        } finally {
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void command(ProbeContext c) {
        CommandSourceStack source = c.server().createCommandSourceStack().withLevel(c.level()).withEntity(c.player()).withPosition(c.player().position());
        CommandDispatcher<CommandSourceStack> dispatcher = c.server().getCommands().getDispatcher();
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        try {
            c.expect("fixed shield", dispatcher.execute("mxt test shield spawn mxt_test:giant ~5 ~ ~", source), 1);
            c.expect("fixed origin", data.fields().getLast().origin(), c.player().position().add(5, 0, 0));
            c.expect("cracked follower", dispatcher.execute("mxt test shield cracked mxt_test:halo", source), 1);
            c.expect("quarter durability", data.fields().getLast().remaining(), 25);
            c.expect("clear owned shields", dispatcher.execute("mxt test shield clear", source), 2);
            c.expect("restore initial fields", data.fields(), before);
        } catch (CommandSyntaxException e) {
            c.fail(e.getMessage());
        } finally {
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }

    private static void sweep(ProbeContext c) {
        AABB box = AABB.ofSize(Vec3.ZERO, 2, 2, 2);
        Vec3 move = new Vec3(20, 0, 0);
        c.check("fast entry", close(ShieldSweep.hit(box.move(-10, 0, 0), Vec3.ZERO, move, 3, true), 0.3));
        c.check("inner corner", close(ShieldSweep.hit(box, Vec3.ZERO, move, 3, false), (Math.sqrt(7) - 1) / 20));
        c.check("tangent passes", Double.isInfinite(ShieldSweep.hit(box.move(-10, 4, 0), Vec3.ZERO, move, 3, true)));
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) < 1.0E-7;
    }

    private static void limits(ProbeContext c) {
        for (boolean follow : List.of(false, true)) {
            int max = follow ? 64 : 1024;
            for (double radius : new double[]{0.5, 1, 2.5, max, max + 0.1}) {
                JsonElement json = JsonParser.parseString("{\"duration\":20,\"color\":0,\"radius\":" + radius + ",\"follow\":" + follow + "}");
                c.expect("radius " + radius + " follow " + follow, EnergyShield.DIRECT_CODEC.parse(JsonOps.INSTANCE, json).isSuccess(),
                        radius >= 1 && radius <= max);
            }
        }
    }

    private static void dome(ProbeContext c) {
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        Vec3 start = c.player().position();
        Vec3 center = start.add(5, 0, 0);
        try {
            ShieldService.open(c.player(), center, c.require(MxtResourceKeys.ENERGY_SHIELD, "dome"));
            c.player().setPos(center);
            c.expect("owner enters", c.player().position(), center);
            c.player().setPos(start);
            c.expect("exit denied", c.player().position(), center);
            c.expect("contact costs nothing", data.fields().getLast().remaining(), 5);
            shoot(c, start);
            c.expect("snowball costs nothing", data.fields().getLast().remaining(), 5);
            fireArrow(c, start, 3, 2);
            c.expect("break", data.fields(), before);
        } finally {
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
            c.player().setPos(start);
        }
    }

    private static void escort(ProbeContext c) {
        ShieldAttachment data = c.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<ShieldAttachment.Field> before = data.fields();
        ServerPlayer stranger = c.joinBeside(c.player(), 4, 0);
        Vec3 start = c.player().position();
        try {
            ShieldService.open(c.player(), Vec3.ZERO, c.require(MxtResourceKeys.ENERGY_SHIELD, "escort"));
            c.player().setPos(start.add(2, 0, 0));
            c.expect("stationary stranger blocks moving shield", c.player().position(), start);
            stranger.setPos(start);
            c.check("stranger denied entry", close(stranger.getX(), start.x + 4));
        } finally {
            data.setFields(before);
            c.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
    }
}
