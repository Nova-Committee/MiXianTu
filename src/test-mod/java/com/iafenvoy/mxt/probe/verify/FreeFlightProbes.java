package com.iafenvoy.mxt.probe.verify;

import com.iafenvoy.mxt.api.OngoingConsumption;
import com.iafenvoy.mxt.api.FreeFlight;
import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cultivation.RealmStage;
import com.iafenvoy.mxt.event.FreeFlightPermissionEvent;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.resource.Resource;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.animal.cow.Cow;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Set;
import java.util.function.Consumer;
import com.iafenvoy.mxt.probe.Probe;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.probe.ProbeDefinitions;
import com.iafenvoy.mxt.probe.ProbeKit;
import com.iafenvoy.mxt.runtime.flight.FreeFlightMotion;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.cultivation.CultivationService;
import com.iafenvoy.mxt.runtime.cultivation.MinorStageService;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.mxt.runtime.flight.FreeFlightPermission;
import com.iafenvoy.mxt.runtime.flight.FreeFlightService;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;

import java.util.List;
import java.util.Arrays;
import java.util.function.IntPredicate;
import net.minecraft.world.entity.LivingEntity;

public final class FreeFlightProbes {
    private FreeFlightProbes() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.of("verify/free_flight/payment", FreeFlightProbes::payment),
                Probe.of("verify/free_flight/performance", FreeFlightProbes::performance),
                Probe.of("verify/free_flight/living", FreeFlightProbes::living),
                Probe.of("verify/free_flight/permission", FreeFlightProbes::permission),
                Probe.of("verify/free_flight/movement", FreeFlightProbes::movement),
                Probe.of("verify/free_flight/realm", FreeFlightProbes::realm),
                Probe.of("verify/free_flight/exhaustion", FreeFlightProbes::exhaustion));
    }

    private static void performance(ProbeContext context) {
        LivingEntity[] entities = new LivingEntity[128];
        Identifier source = context.id("pilot");
        Holder<Resource> resource = context.require(SaturnResourceKeys.RESOURCE, "flight_training");
        for (int i = 0; i < entities.length; i++) {
            Cow cow = EntityType.COW.create(context.level(), EntitySpawnReason.COMMAND);
            if (cow == null) {
                context.fail("missing cow");
                return;
            }
            cow.setPos(Vec3.atBottomCenterOf(context.at(2, 2, 2)));
            entities[i] = cow;
        }
        try {
            measure(context, "inspect_empty", entities.length, i -> FreeFlight.inspect(entities[i]).reason() == FreeFlight.Reason.NO_ABILITY);
            for (LivingEntity entity : entities) {
                FreeFlight.grant(entity, context.id("free_flight_low"), source);
                ProbeKit.ensureResource(entity, entity.getData(SaturnAttachments.RESOURCE_HOLDER), resource, 10);
            }
            measure(context, "inspect_granted", entities.length, i -> FreeFlight.inspect(entities[i]).reason() == FreeFlight.Reason.OK);
            measure(context, "paid_cycle", entities.length, i -> {
                LivingEntity entity = entities[i];
                ResourceHolderAttachment balance = entity.getData(SaturnAttachments.RESOURCE_HOLDER);
                balance.set(resource, 10.0);
                return FreeFlight.start(entity, source).flying() && balance.get(resource) == 5.0
                        && FreeFlight.release(entity, source).phase() == FreeFlight.Phase.IDLE;
            });
        } finally {
            for (LivingEntity entity : entities) entity.discard();
        }
    }

    private static void measure(ProbeContext context, String name, int count, IntPredicate operation) {
        long[] samples = new long[1024];
        boolean valid = true;
        for (int i = 0; i < count; i++) valid &= operation.test(i);
        for (int i = 0; i < samples.length; i++) {
            long start = System.nanoTime();
            valid &= operation.test(i % count);
            samples[i] = System.nanoTime() - start;
        }
        Arrays.sort(samples);
        int n = samples.length;
        context.note(name + " entities=" + count + " warmup=" + count + " n=" + n + " ns mean=" + Arrays.stream(samples).sum() / n
                + " P50=" + samples[(n - 1) / 2] + " P95=" + samples[(n * 95 - 1) / 100]
                + " P99=" + samples[(n * 99 - 1) / 100] + " max=" + samples[n - 1]);
        context.check(name + " results correct", valid);
    }

    private static void living(ProbeContext context) {
        Cow cow = EntityType.COW.create(context.level(), EntitySpawnReason.COMMAND);
        if (cow == null) {
            context.fail("missing cow");
            return;
        }
        cow.setPos(Vec3.atBottomCenterOf(context.at(2, 2, 2)));
        Identifier source = context.id("pilot");
        Identifier other = context.id("competitor");
        Identifier low = context.id("free_flight_low");
        Identifier mid = context.id("free_flight_mid");
        ResourceHolderAttachment balance = cow.getData(SaturnAttachments.RESOURCE_HOLDER);
        Holder<Resource> resource = context.require(SaturnResourceKeys.RESOURCE, "flight_training");
        ProbeKit.ensureResource(cow, balance, resource, 10);
        balance.set(resource, 0.0);
        context.expect("ungranted", FreeFlight.inspect(cow).reason(), FreeFlight.Reason.NO_ABILITY);
        context.check("temporary grant", FreeFlight.grant(cow, low, source));
        context.expect("preflight rejects empty balance", FreeFlight.preflight(cow).reason(), FreeFlight.Reason.INSUFFICIENT_COST);
        balance.set(resource, 10.0);
        Consumer<FreeFlightPermissionEvent> forbid = event -> {
            if (event.getEntity() == cow && event.getPosition().equals(cow.blockPosition())) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(forbid);
        try {
            context.expect("flight region denial", FreeFlight.start(cow, source).reason(), FreeFlight.Reason.FORBIDDEN);
            context.check("neighboring region allowed", FreeFlight.permit(cow, cow.blockPosition().above()));
        } finally {
            NeoForge.EVENT_BUS.unregister(forbid);
        }
        context.expect("takeoff affordable", FreeFlight.preflight(cow).reason(), FreeFlight.Reason.OK);
        context.expect("preview does not bill", balance.get(resource), 10.0);
        context.check("takeoff", FreeFlight.start(cow, source).flying());
        OngoingConsumption.Quote quote = OngoingConsumption.query(cow);
        context.check("flight quote complete and sourced", quote.complete() && quote.rates().stream().anyMatch(r -> r.source().equals(low)));
        context.expect("upkeep excludes takeoff", quote.perSecond(OngoingConsumption.Kind.RESOURCE, context.id("flight_training")), 2.0);
        context.expect("query is read-only", balance.get(resource), 5.0);
        context.expect("concurrent controller refused", FreeFlight.start(cow, other).reason(), FreeFlight.Reason.BUSY);
        context.expect("duplicate start", FreeFlight.start(cow, source).phase(), FreeFlight.Phase.FLYING);
        context.expect("single payment", balance.get(resource), 5.0);
        cow.getData(SaturnAttachments.ABILITY_HOLDER).grant(context.require(SaturnResourceKeys.ABILITY, mid), other);
        FreeFlight.grant(cow, mid, source);
        FreeFlight.Result upgraded = FreeFlight.tick(cow, source);
        context.expect("merged grants", upgraded.profile().orElseThrow().sources(), Set.of(source, other));
        context.expect("priority upgrade", upgraded.motion().horizontal(), 0.6);
        FreeFlight.revoke(cow, mid, source);
        context.expect("permanent grant retained", FreeFlight.tick(cow, source).motion().horizontal(), 0.6);
        cow.getData(SaturnAttachments.ABILITY_HOLDER).revoke(context.require(SaturnResourceKeys.ABILITY, mid), other);
        cow.setOnGround(false);
        balance.set(resource, 0.0);
        FreeFlight.Result descent = FreeFlight.tick(cow, source);
        context.expect("upkeep unavailable", descent.reason(), FreeFlight.Reason.INSUFFICIENT_COST);
        context.expect("bounded descent", descent.motion().constrain(Vec3.ZERO, cow.getY(), false, true).y, -0.15);
        cow.setOnGround(true);
        context.expect("landed", FreeFlight.tick(cow, source).phase(), FreeFlight.Phase.IDLE);
        context.expect("players retain input authority", FreeFlight.start(context.player(), source).reason(), FreeFlight.Reason.PLAYER_CONTROLLED);
        FreeFlight.grant(cow, mid, source);
        context.check("takeoff after recovery", FreeFlight.start(cow, other).flying());
        cow.setOnGround(false);
        context.expect("requested landing", FreeFlight.land(cow, other).phase(), FreeFlight.Phase.DESCENDING);
        context.expect("release", FreeFlight.release(cow, other).phase(), FreeFlight.Phase.IDLE);
        context.expect("tick after release", FreeFlight.tick(cow, other).reason(), FreeFlight.Reason.NOT_STARTED);
        cow.discard();
    }

    private static void payment(ProbeContext context) {
        ServerPlayer player = context.player();
        AbilityAttachment grants = player.getData(SaturnAttachments.ABILITY_HOLDER);
        Holder<Ability> low = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_low"));
        Holder<Ability> mid = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_mid"));
        Holder<Resource> resource = context.require(SaturnResourceKeys.RESOURCE, ProbeDefinitions.id("flight_training"));
        ResourceHolderAttachment balance = player.getData(SaturnAttachments.RESOURCE_HOLDER);
        Identifier source = ProbeDefinitions.id("free_flight_probe");
        player.setGameMode(GameType.SURVIVAL);
        player.setOnGround(true);
        balance.set(resource, 0.0);
        grants.grant(low, source);
        FreeFlightService.tick(player);
        FreeFlightService.handleToggle(player, true);
        context.check("insufficient balance prevents takeoff", !player.getAbilities().flying);
        ProbeKit.ensureResource(player, balance, resource, 10);
        balance.set(resource, 10.0);
        FreeFlightService.handleToggle(player, true);
        context.check("paid takeoff starts flight", player.getAbilities().flying);
        context.expect("first bill includes takeoff and interval only once", balance.get(resource), 5.0);
        FreeFlightService.handleToggle(player, true);
        context.expect("duplicate start packet does not charge again", balance.get(resource), 5.0);
        grants.grant(mid, source);
        FreeFlightService.tick(player);
        context.expect("higher priority uses 12 blocks per second", FreeFlightService.motion(player).horizontal(), 0.6);
        context.expect("lower ability is not billed while higher ability is active", balance.get(resource), 5.0);
        grants.revoke(mid, source);
        grants.revoke(low, source);
        player.setOnGround(false);
        FreeFlightService.tick(player);
        context.expect("revoking the final ability triggers bounded descent", FreeFlightService.motion(player).forcedDescent(), 0.15);
        for (int i = 0; i < 20; i++) FreeFlightService.tick(player);
        context.check("delayed movement packets do not cancel safe descent", player.getAbilities().flying);
        player.setOnGround(true);
        FreeFlightService.tick(player);
        context.check("touchdown removes the temporary grant", !FreeFlightPermission.owns(player));
    }

    private static void exhaustion(ProbeContext context) {
        ServerPlayer player = context.player();
        Holder<Ability> low = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_low"));
        Holder<Resource> resource = context.require(SaturnResourceKeys.RESOURCE, ProbeDefinitions.id("flight_training"));
        ResourceHolderAttachment balance = player.getData(SaturnAttachments.RESOURCE_HOLDER);
        player.setGameMode(GameType.SURVIVAL);
        player.setOnGround(true);
        player.getData(SaturnAttachments.ABILITY_HOLDER).grant(low, ProbeDefinitions.id("flight_exhaustion_probe"));
        balance.set(resource, 5.0);
        FreeFlightService.tick(player);
        FreeFlightService.handleToggle(player, true);
        context.check("can take off with only one billing interval", player.getAbilities().flying);
        context.expect("first interval has been paid", balance.get(resource), 0.0);
        player.setPos(player.position().add(0, 4, 0));
        player.setOnGround(false);
        long started = player.level().getGameTime();
        context.after(22, () -> {
            context.check("upkeep interval elapsed", player.level().getGameTime() >= started + 20);
            balance.set(resource, 0.0);
            player.setOnGround(false);
            FreeFlightService.tick(player);
            context.expect("upkeep exhaustion triggers safe descent", FreeFlightService.motion(player).forcedDescent(), 0.15);
            context.check("repeated start packet cannot override safe descent", FreeFlightService.handleToggle(player, true));
            context.expect("protected descent has no upward movement", FreeFlightService.motion(player).ascent(), 0.0);
            context.done();
        });
    }

    private static void permission(ProbeContext context) {
        ServerPlayer player = context.player();
        player.setGameMode(GameType.SURVIVAL);
        AttributeInstance attribute = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        Identifier external = ProbeDefinitions.id("external_flight");
        Holder<Ability> unlimited = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_unlimited"));
        player.getData(SaturnAttachments.ABILITY_HOLDER).grant(unlimited, ProbeDefinitions.id("restored_flight"));
        player.getAbilities().flying = true;
        FreeFlightService.tick(player);
        context.check("a restored flying flag does not resume an unpaid session",
                FreeFlightPermission.owns(player) && !player.getAbilities().flying);
        attribute.addTransientModifier(new AttributeModifier(external, 1, AttributeModifier.Operation.ADD_VALUE));
        player.getAbilities().flying = true;
        player.getAbilities().setFlyingSpeed(0.13F);
        FreeFlightService.reset(player);
        context.check("external attribute and flying flag survive cleanup", player.mayFly() && player.getAbilities().flying && attribute.hasModifier(external));
        context.expect("external flight speed survives cleanup", player.getAbilities().getFlyingSpeed(), 0.13F);
        attribute.removeModifier(external);
        player.setGameMode(GameType.CREATIVE);
        FreeFlightService.tick(player);
        context.check("creative permission survives and uses its own motion", player.mayFly() && FreeFlightService.motion(player) == FreeFlightMotion.INACTIVE);
        player.setGameMode(GameType.SPECTATOR);
        FreeFlightService.tick(player);
        context.check("spectator flight survives and uses its own motion", player.mayFly() && FreeFlightService.motion(player) == FreeFlightMotion.INACTIVE);
    }

    private static void realm(ProbeContext context) {
        ServerPlayer player = context.player();
        CultivationAttachment cultivation = player.getData(MxtAttachments.CULTIVATION);
        Holder<Aura> aura = context.require(MxtResourceKeys.AURA, ProbeDefinitions.id("flight_training"));
        Holder<RealmStage> first = context.require(MxtResourceKeys.REALM_STAGE, ProbeDefinitions.id("flight_training_low"));
        Holder<RealmStage> second = context.require(MxtResourceKeys.REALM_STAGE, ProbeDefinitions.id("flight_training_mid"));
        Holder<Ability> low = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_low"));
        Holder<Ability> mid = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_mid"));
        FormulaContext formula = FormulaContext.of(player);
        context.check("training realm resolves from the loaded chain", CultivationService.setRealm(cultivation, first));
        MinorStageService.refresh(player, aura, formula);
        AbilityAttachment grants = player.getData(SaturnAttachments.ABILITY_HOLDER);
        context.check("stage zero grants the first flight", grants.has(low));
        CultivationService.addProgressForChain(player, aura, 20, formula);
        context.check("native breakthrough advances the training realm", CultivationService.attempt(player, cultivation, player.getData(SaturnAttachments.RESOURCE_HOLDER), aura, formula, () -> true).getFailure().isEmpty());
        context.check("breakthrough keeps the first flight and grants the next", grants.has(low) && grants.has(mid));
    }

    private static void movement(ProbeContext context) {
        FreeFlightMotion motion = new FreeFlightMotion(0.3, 0.2, 0.25, 2, 0.5, 89, 4, 0, 0);
        Vec3 diagonal = motion.constrain(new Vec3(1, 1, 1), 87, true, false);
        context.check("diagonal sprint uses one horizontal cap", Math.abs(diagonal.horizontalDistance() - 0.5) < 1e-9);
        context.expect("soft ceiling slows ascent independently", diagonal.y, 0.1);
        context.check("above the ceiling a horizontal request descends", motion.constrain(new Vec3(0.3, 0, 0), 90, false, false).y < 0);
    }
}


