package com.iafenvoy.mxt.probe.verify;

import com.iafenvoy.mxt.probe.Probe;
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

public final class FreeFlightProbes {
    private FreeFlightProbes() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.of("verify/free_flight/payment", FreeFlightProbes::payment),
                Probe.of("verify/free_flight/permission", FreeFlightProbes::permission),
                Probe.of("verify/free_flight/movement", FreeFlightProbes::movement),
                Probe.of("verify/free_flight/realm", FreeFlightProbes::realm),
                Probe.of("verify/free_flight/exhaustion", FreeFlightProbes::exhaustion));
    }

    private static void payment(ProbeContext context) {
        var player = context.player();
        var grants = player.getData(SaturnAttachments.ABILITY_HOLDER);
        var low = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_low"));
        var mid = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_mid"));
        var resource = context.require(SaturnResourceKeys.RESOURCE, ProbeDefinitions.id("flight_training"));
        var balance = player.getData(SaturnAttachments.RESOURCE_HOLDER);
        var source = ProbeDefinitions.id("free_flight_probe");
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
        player.setOnGround(true);
        FreeFlightService.tick(player);
        context.check("touchdown removes the temporary grant", !FreeFlightPermission.owns(player));
    }

    private static void exhaustion(ProbeContext context) {
        var player = context.player();
        var low = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_low"));
        var resource = context.require(SaturnResourceKeys.RESOURCE, ProbeDefinitions.id("flight_training"));
        var balance = player.getData(SaturnAttachments.RESOURCE_HOLDER);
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
        var player = context.player();
        player.setGameMode(GameType.SURVIVAL);
        var attribute = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        var external = ProbeDefinitions.id("external_flight");
        var unlimited = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_unlimited"));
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
        var player = context.player();
        var cultivation = player.getData(MxtAttachments.CULTIVATION);
        var aura = context.require(MxtResourceKeys.AURA, ProbeDefinitions.id("flight_training"));
        var first = context.require(MxtResourceKeys.REALM_STAGE, ProbeDefinitions.id("flight_training_low"));
        var second = context.require(MxtResourceKeys.REALM_STAGE, ProbeDefinitions.id("flight_training_mid"));
        var low = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_low"));
        var mid = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_mid"));
        var formula = FormulaContext.of(player);
        context.check("training realm resolves from the loaded chain", CultivationService.setRealm(cultivation, first));
        MinorStageService.refresh(player, aura, formula);
        var grants = player.getData(SaturnAttachments.ABILITY_HOLDER);
        context.check("stage zero grants the first flight", grants.has(low));
        CultivationService.addProgressForChain(player, aura, 20, formula);
        context.check("native breakthrough advances the training realm", CultivationService.attempt(player, cultivation, player.getData(SaturnAttachments.RESOURCE_HOLDER), aura, formula, () -> true).getFailure().isEmpty());
        context.check("breakthrough keeps the first flight and grants the next", grants.has(low) && grants.has(mid));
    }

    private static void movement(ProbeContext context) {
        var motion = new FreeFlightMotion(0.3, 0.2, 0.25, 2, 0.5, 89, 4, 0, 0);
        Vec3 diagonal = motion.constrain(new Vec3(1, 1, 1), 87, true, false);
        context.check("diagonal sprint uses one horizontal cap", Math.abs(diagonal.horizontalDistance() - 0.5) < 1e-9);
        context.expect("soft ceiling slows ascent independently", diagonal.y, 0.1);
        context.check("above the ceiling a horizontal request descends", motion.constrain(new Vec3(0.3, 0, 0), 90, false, false).y < 0);
    }
}


