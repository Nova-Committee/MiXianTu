package com.iafenvoy.mxt.probe.verify;

import com.iafenvoy.mxt.attachment.TechniqueAttachment;
import com.iafenvoy.mxt.data.cultivation.Element;
import com.iafenvoy.mxt.data.cultivation.Technique;
import com.iafenvoy.mxt.data.formation.Formation;
import com.iafenvoy.mxt.event.TechniqueActivationEvent;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.probe.ProbeDefinitions;
import com.iafenvoy.mxt.probe.ProbeKit;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.ElementReactionService;
import com.iafenvoy.mxt.runtime.MxtSources;
import com.iafenvoy.mxt.runtime.artifact.FlightService;
import com.iafenvoy.mxt.runtime.cultivation.TechniqueFocus;
import com.iafenvoy.mxt.runtime.formation.FormationInstance;
import com.iafenvoy.mxt.runtime.formation.FormationWorldAttachment;
import com.iafenvoy.mxt.runtime.formation.FormationWorldService;
import com.iafenvoy.mxt.runtime.formation.FormationWorldTicker;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.resource.Resource;
import com.iafenvoy.saturn.event.AbilityUseEvent;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.runtime.Sources;
import com.iafenvoy.saturn.runtime.movement.SafeMovement;
import com.iafenvoy.saturn.runtime.resulting.Failures;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.function.Consumer;

public final class DataDrivenP1Probes {
    private DataDrivenP1Probes() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.of("verify/p1/focus", DataDrivenP1Probes::focus),
                Probe.of("verify/p1/reaction", DataDrivenP1Probes::reaction),
                Probe.of("verify/p1/formation", DataDrivenP1Probes::formation),
                Probe.of("verify/p1/movement", DataDrivenP1Probes::movement),
                Probe.of("verify/p1/flight_gate", DataDrivenP1Probes::flightGate));
    }

    private static void focus(ProbeContext context) {
        ServerPlayer player = context.player();
        Holder<Technique> one = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.id("focus_one"));
        Holder<Technique> two = context.require(MxtResourceKeys.TECHNIQUE, ProbeDefinitions.id("focus_two"));
        Identifier group = ProbeDefinitions.SPIRIT_POWER;
        TechniqueAttachment attachment = player.getData(MxtAttachments.TECHNIQUE);
        context.check("unlearned technique is refused", TechniqueFocus.select(player, one).getFailure().isPresent());
        attachment.setLearnedTechniques(List.of(one, two));
        Holder<Resource> resource = context.require(SaturnResourceKeys.RESOURCE, group);
        ResourceHolderAttachment balance = player.getData(SaturnAttachments.RESOURCE_HOLDER);
        balance.set(resource, 0.0D);
        context.check("unpaid switch is refused", TechniqueFocus.select(player, one).getFailure().isPresent());
        context.expect("unpaid switch leaves the slot empty", TechniqueFocus.level(player, group), 0);
        ProbeKit.ensureResource(player, balance, resource, 20.0D);
        Consumer<TechniqueActivationEvent> veto = event -> {
            if (event.getEntity() == player && event.getTechniques().contains(one)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(veto);
        try {
            Holder<Ability> skill = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("free_flight_low"));
            AbilityAttachment grants = player.getData(SaturnAttachments.ABILITY_HOLDER);
            Identifier grant = Sources.granted(MxtSources.Grant.TECHNIQUE,
                    ProbeDefinitions.id("focus_one"));
            grants.grant(skill, grant);
            try {
                AbilityUseEvent.Pre pre = new AbilityUseEvent.Pre(player, skill, FormulaContext.of(player));
                context.check("technique source veto reaches Saturn", NeoForge.EVENT_BUS.post(pre).isCanceled());
            } finally {
                grants.revoke(skill, grant);
            }
            context.check("focus veto", TechniqueFocus.select(player, one).getFailure().isPresent());
            context.expect("veto before fee", balance.get(resource), 20.0D);
            context.expect("veto before state", TechniqueFocus.level(player, group), 0);
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
        }
        context.check("learned technique is selected", TechniqueFocus.select(player, one).getFailure().isEmpty());
        context.expect("the focus switch charges once", balance.get(resource), 17.0D);
        context.expect("active technique supplies level", TechniqueFocus.level(player, group), 1);
        context.check("group cooldown blocks a second technique", TechniqueFocus.select(player, two).getFailure().isPresent());
        attachment.setLearnedTechniques(List.of(two));
        context.expect("forgetting removes the focus", TechniqueFocus.level(player, group), 0);
    }

    private static void reaction(ProbeContext context) {
        ServerPlayer player = context.player();
        Holder<Element> element = context.require(MxtResourceKeys.ELEMENT, ProbeDefinitions.id("reaction_probe"));
        FormulaContext formula = FormulaContext.of(player);
        ElementReactionService.apply(player, element, 8.0D, formula);
        context.expect("ordinary application does not match ignition", ElementReactionService.amount(player, element), 8.0D);
        ElementReactionService.apply(player, element, 2.0D, formula, ProbeDefinitions.id("ignition"), player.position());
        context.expect("exactly one application consumes half the total", ElementReactionService.amount(player, element), 5.0D);
    }

    private static void formation(ProbeContext context) {
        ServerLevel level = context.level();
        ServerPlayer player = context.player();
        Identifier id = ProbeDefinitions.id("short_lived");
        Holder<Formation> definition = context.require(MxtResourceKeys.FORMATION, id);
        BlockPos controller = player.blockPosition();
        Result<FormationInstance> raised = FormationWorldService.activate(level, controller, id, definition.value(),
                new ResourceHolderAttachment(), FormulaContext.of(player));
        if (!context.check("short-lived formation activates", raised.getFailure().isEmpty())) return;
        FormationInstance instance = raised.getData().orElseThrow();
        FormationWorldAttachment world = level.getData(MxtAttachments.FORMATION_WORLD);
        Vec3 start = player.position();
        try {
            FormationWorldTicker.dispatch(level, instance.activatedAt());
            context.check("first entry executes", player.hasEffect(MobEffects.SPEED));
            player.removeEffect(MobEffects.SPEED);
            player.setPos(start.add(6.0D, 0.0D, 0.0D));
            FormationWorldTicker.dispatch(level, instance.activatedAt() + 10L);
            context.check("leaving executes once", player.hasEffect(MobEffects.SLOWNESS));
            player.removeEffect(MobEffects.SLOWNESS);
            FormationWorldTicker.dispatch(level, instance.activatedAt() + 20L);
            context.check("remaining outside does not repeat leave", !player.hasEffect(MobEffects.SLOWNESS));
            player.setPos(start);
            FormationWorldTicker.dispatch(level, instance.activatedAt() + 29L);
            context.check("formation remains before expiry", world.get(controller).isPresent());
            FormationWorldTicker.dispatch(level, instance.activatedAt() + 30L);
            context.check("formation is removed at expiry", world.get(controller).isEmpty());
        } finally {
            FormationWorldService.deactivate(level, controller);
        }
    }

    private static void flightGate(ProbeContext context) {
        ServerPlayer player = context.player();
        Holder<Ability> skill = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("flight_policy_probe"));
        context.expect("takeoff checks its terrain condition before looking for a mount",
                FlightService.canMount(player, skill, FormulaContext.of(player)), Failures.CONDITIONS);
    }

    private static void movement(ProbeContext context) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        Vec3 start = Vec3.atBottomCenterOf(player.blockPosition());
        player.setPos(start);
        BlockPos wall = BlockPos.containing(start.add(2.0D, 0.0D, 0.0D));
        BlockState previous = level.getBlockState(wall);
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        try {
            Vec3 delta = new Vec3(4.0D, 0.0D, 0.0D);
            context.check("all-or-nothing dash refuses the wall", !SafeMovement.move(player, delta, false, false, pos -> true));
            context.expect("refused movement preserves the position", player.getX(), start.x);
            context.check("clipped dash moves toward the wall", SafeMovement.move(player, delta, true, false, pos -> true));
            context.check("the swept player remains before the wall", player.getX() > start.x && player.getBoundingBox().maxX <= wall.getX());
        } finally {
            level.setBlockAndUpdate(wall, previous);
        }
    }
}
