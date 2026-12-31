package com.iafenvoy.mxt.probe.lifespan;

import com.iafenvoy.mxt.compat.playerrevive.PlayerRevivePillInteraction;
import com.iafenvoy.mxt.data.action.builtin.entity.RevivePlayerAction;
import com.iafenvoy.mxt.data.condition.builtin.entity.PlayerDownedCondition;
import com.iafenvoy.mxt.data.item.PillBinding;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.item.PillService;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract;
import team.creative.playerrevive.server.PlayerReviveServer;

import java.util.List;

public final class PlayerReviveProbes {
    private PlayerReviveProbes() {
    }

    public static List<Probe> probes() {
        Probe revive = Probe.of("lifespan/player_revive", PlayerReviveProbes::revive);
        return ModList.get().isLoaded("playerrevive")
                ? List.of(revive, Probe.of("lifespan/player_revive_feed", PlayerReviveProbes::feed)) : List.of(revive);
    }

    private static void revive(ProbeContext context) {
        ServerPlayer player = context.player();
        FormulaContext formula = FormulaContext.of(player);
        PlayerDownedCondition condition = new PlayerDownedCondition();
        RevivePlayerAction action = new RevivePlayerAction();
        EntityActionContext actionContext = new EntityActionContext(player, formula, player.position());
        context.check("standing player is not downed", !condition.test(player, formula));
        if (ModList.get().isLoaded("playerrevive")) {
            PlayerReviveServer.startBleeding(player, player.damageSources().generic());
            context.check("PlayerRevive downed state is visible", condition.test(player, formula));
        }
        action.execute(actionContext);
        context.check("player_revive clears downed state", player.isAlive() && !condition.test(player, formula));
    }

    private static void feed(ProbeContext context) {
        ServerPlayer helper = context.player();
        ServerPlayer target = context.joinBeside(helper, 1, 0);
        Holder<PillBinding> binding = context.require(MxtResourceKeys.PILL_BINDING, "rescue_probe");
        ItemStack stack = new ItemStack(Items.CHORUS_FRUIT, 2);
        helper.setItemInHand(InteractionHand.MAIN_HAND, stack);
        PlayerReviveServer.startBleeding(target, target.damageSources().generic());
        PlayerRevivePillInteraction.onEntityInteract(new EntityInteract(helper, InteractionHand.MAIN_HAND, target));
        if (!context.check("player_revive_feed settles exactly one target dose", stack.getCount() == 1
                && !PlayerReviveServer.isBleeding(target) && PillService.uses(target, binding) == 1
                && PillService.toxicity(target) == 4.0D && PillService.uses(helper, binding) == 0)) {
            PlayerReviveServer.revive(target);
            return;
        }

        PlayerReviveServer.startBleeding(target, target.damageSources().generic());
        PlayerRevivePillInteraction.onEntityInteract(new EntityInteract(helper, InteractionHand.MAIN_HAND, target));
        context.check("player_revive_feed cooldown leaves dose and target untouched", stack.getCount() == 1
                && PlayerReviveServer.isBleeding(target) && PillService.uses(target, binding) == 1
                && PillService.toxicity(target) == 4.0D);
        PlayerReviveServer.revive(target);
    }

}

