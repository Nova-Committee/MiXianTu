package com.iafenvoy.mxt.probe.verify;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.iafenvoy.mxt.attachment.TribulationAttachment;
import com.iafenvoy.mxt.data.Tribulation;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cost.context.CostSources;
import com.iafenvoy.mxt.data.formation.Formation;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.probe.ProbeDefinitions;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.artifact.ArtifactService;
import com.iafenvoy.mxt.runtime.formation.FormationInstance;
import com.iafenvoy.mxt.runtime.formation.FormationOwners;
import com.iafenvoy.mxt.runtime.formation.FormationService;
import com.iafenvoy.mxt.runtime.tribulation.TribulationService;
import com.iafenvoy.saturn.api.AbilityHooks;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.attachment.TriggerCooldownAttachment;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.ability.ItemAbilitiesComponent;
import com.iafenvoy.saturn.data.action.ItemAction;
import com.iafenvoy.saturn.data.action.builtin.item.AddAbilityAction;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.data.condition.ItemCondition;
import com.iafenvoy.saturn.data.context.action.ItemActionContext;
import com.iafenvoy.saturn.data.cost.context.CostContext;
import com.iafenvoy.saturn.data.resource.Resource;
import com.iafenvoy.saturn.data.trigger.TriggerContext;
import com.iafenvoy.saturn.data.trigger.TriggerSignals;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.runtime.trigger.TriggerDispatcher;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ServerLevelData;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The behaviours the C-group audit closed, each asserted through the runtime a pack really goes through: the
 * trigger gates, the item-ability producer, the upkeep bill, timeline control, and a formation's owner set.
 */
public final class ClosureVerifyProbes {
    private ClosureVerifyProbes() {
    }

    public static List<Probe> probes() {
        return List.of(
                Probe.kitted("verify/trigger_gates", ClosureVerifyProbes::triggerGates),
                Probe.of("verify/item_ability_producer", ClosureVerifyProbes::itemAbilityProducer),
                Probe.of("verify/item_ability_condition", ClosureVerifyProbes::itemAbilityCondition),
                Probe.of("verify/equipped_item_condition", ClosureVerifyProbes::equippedItemCondition),
                Probe.kitted("verify/upkeep_bill", ClosureVerifyProbes::upkeepBill),
                Probe.of("verify/timeline_control", ClosureVerifyProbes::timelineControl),
                Probe.of("verify/owner_set", ClosureVerifyProbes::ownerSet));
    }

    private static void triggerGates(ProbeContext context) {
        String failure = verifyTriggerGates(context);
        if (failure != null) context.fail(failure);
    }

    private static void itemAbilityProducer(ProbeContext context) {
        String failure = verifyItemAbilityProducer(context);
        if (failure != null) context.fail(failure);
        else context.note("legacy add_ability grants the component ability once on an ordinary stack");
    }

    private static void itemAbilityCondition(ProbeContext context) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, context.registries());
        ItemCondition condition = ItemCondition.SINGLE_CODEC.parse(ops, JsonParser.parseString("""
                {"type":"mxt:item_abilities","abilities":"mxt_test:firebolt"}
                """)).getOrThrow();
        ServerPlayer player = context.player();
        FormulaContext formula = FormulaContext.of(player);
        ItemStack stack = new ItemStack(Items.FEATHER);
        context.expect("unbound feather does not match", condition.test(player, stack, formula), false);
        Holder<Ability> ability = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("firebolt"));
        new AddAbilityAction(List.of(ability)).execute(player, stack, formula);
        context.expect("component ability matches", condition.test(player, stack, formula), true);
        context.expect("artifact definition ability matches", condition.test(player, new ItemStack(Items.DIAMOND_SWORD), formula), true);
        JsonObject encoded = ItemCondition.SINGLE_CODEC.encodeStart(ops, condition).getOrThrow().getAsJsonObject();
        context.expect("legacy item condition saves with the Saturn ID", encoded.get("type").getAsString(), "saturn:item_abilities");
    }

    private static void equippedItemCondition(ProbeContext context) {
        ServerPlayer player = context.player();
        Optional<ICurioStacksHandler> back = CuriosApi.getCuriosInventory(player).flatMap(inventory -> inventory.getStacksHandler("back_weapon"));
        if (!context.check("player has a Curios back slot", back.filter(slot -> slot.getStacks().getSlots() > 0).isPresent()))
            return;
        back.orElseThrow().getStacks().setStackInSlot(0, new ItemStack(Items.IRON_SWORD));
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        FormulaContext formula = FormulaContext.of(player);
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, context.registries());
        for (String slot : List.of("mainhand", "curios:back_weapon", "curios:missing")) {
            EntityCondition condition = EntityCondition.SINGLE_CODEC.parse(ops, JsonParser.parseString("""
                    {
                      "type":"mxt:has_equipped_item",
                      "slots":["%s"],
                      "item_condition":{"type":"saturn:item_id","item":"minecraft:iron_sword"}
                    }
                    """.formatted(slot))).getOrThrow();
            context.expect("legacy equipment condition matches " + slot, condition.test(player, formula), !slot.equals("curios:missing"));
        }
        player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        EntityCondition allSlots = EntityCondition.SINGLE_CODEC.parse(ops, JsonParser.parseString("""
                {"type":"saturn:has_equipped_item","item_condition":{"type":"saturn:item_id","item":"minecraft:iron_sword"}}
                """)).getOrThrow();
        context.expect("omitting slots includes Curios", allSlots.test(player, formula), true);
        back.orElseThrow().getStacks().setStackInSlot(0, ItemStack.EMPTY);
        context.expect("empty slots do not match", allSlots.test(player, formula), false);
    }

    private static void upkeepBill(ProbeContext context) {
        String failure = verifyUpkeepBill(context);
        if (failure != null) context.fail(failure);
    }

    private static void timelineControl(ProbeContext context) {
        String failure = verifyTimelineControl(context);
        if (failure != null) context.fail(failure);
    }

    private static void ownerSet(ProbeContext context) {
        String failure = verifyOwnerSet();
        if (failure != null) context.fail(failure);
        FormationOwners owners = FormationOwners.of(context.player().getUUID());
        context.expect("a formation resolves an owner in its level", owners.primaryEntity(context.level()), context.player());
        ServerLevel other = context.server().getLevel(Level.NETHER);
        context.check("a formation cannot resolve a cached owner in another level",
                other != null && owners.primaryEntity(other) == null);
    }

    // A rule's chance and cooldown, driven through the real dispatcher on two fixtures on the block-break signal:
    // one fires once and is then held back by its own cooldown, and one never fires at all.
    private static String verifyTriggerGates(ProbeContext context) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        Holder<Resource> probe = context.require(SaturnResourceKeys.RESOURCE, ProbeDefinitions.id("trigger_probe"));
        ResourceHolderAttachment resources = player.getData(SaturnAttachments.RESOURCE_HOLDER);
        double previous = resources.get(probe);
        resources.set(probe, 0.0D, 0.0D, 100_000.0D, -1L, "closure");
        TriggerContext trigger = new TriggerContext().actor(player).level(level).formula(FormulaContext.of(player));
        long now = level.getGameTime();
        try {
            TriggerDispatcher.publish(TriggerSignals.BLOCK_BREAK, trigger, now);
            double first = resources.get(probe);
            if (!close(first, 1.0D))
                return "a rule whose cooldown had not started added " + first + " instead of 1";
            TriggerDispatcher.publish(TriggerSignals.BLOCK_BREAK, trigger, now);
            if (!close(resources.get(probe), first))
                return "a rule fired again inside its own cooldown";
            // The chance-0 fixture is held back by its own chance and not by the cooldown, which is what the third
            // publish proves: it lands after the 200-tick cooldown has run out, and still adds nothing.
            // The rule's gate reads the level's own clock rather than the timestamp it was published with, so the
            // clock is what has to move; one tick past the end, because the tick it ends on still counts as on cooldown.
            ServerLevelData clock = context.server().getWorldData().overworldData();
            long savedTime = clock.getGameTime();
            clock.setGameTime(now + 201L);
            TriggerDispatcher.publish(TriggerSignals.BLOCK_BREAK, trigger, level.getGameTime());
            double third = resources.get(probe) - first;
            clock.setGameTime(savedTime);
            if (!close(third, 1.0D))
                return "a publish past the cooldown added " + third + " instead of the 1 the cooldowned rule owes";
            TriggerCooldownAttachment cooldowns = player.getExistingData(SaturnAttachments.TRIGGER_COOLDOWNS).orElse(null);
            if (cooldowns == null || !cooldowns.isOnCooldown(context.require(SaturnResourceKeys.TRIGGER, ProbeDefinitions.id("cooldown_probe")), now + 200L))
                return "the cooldown the last publish armed was not recorded against its own rule";
            if (cooldowns.isOnCooldown(context.require(SaturnResourceKeys.TRIGGER, ProbeDefinitions.id("chance_probe")), now + 200L))
                return "a rule that never fired was charged a cooldown anyway";
        } finally {
            resources.set(probe, previous, 0.0D, 100_000.0D, -1L, "probe");
        }
        return null;
    }

    // The component's dedicated producer: it adds to what the stack already carries, and adding the same ability
    // twice leaves one entry.
    private static String verifyItemAbilityProducer(ProbeContext context) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        Holder<Ability> ability = context.require(SaturnResourceKeys.ABILITY, ProbeDefinitions.id("firebolt"));
        ItemStack stack = new ItemStack(Items.FEATHER);
        if (ArtifactService.definition(level.registryAccess(), stack).isPresent())
            return "the producer fixture must use a stack without an artifact definition";
        ItemAction action = ItemAction.SINGLE_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, context.registries()),
                JsonParser.parseString("""
                        {"type":"mxt:add_ability","abilities":["mxt_test:firebolt"]}
                        """)).getOrThrow();
        action.execute(new ItemActionContext(player, stack, FormulaContext.of(player)));
        action.execute(new ItemActionContext(player, stack, FormulaContext.of(player)));
        List<Holder<Ability>> granted = ItemAbilitiesComponent.get(stack);
        if (!granted.equals(List.of(ability)))
            return "the legacy action wrote " + granted.size() + " entries instead of one";
        if (!AbilityHooks.get().itemAbilities(player, stack).contains(ability))
            return "Saturn's item ability hooks did not grant the written ability";
        if (!ArtifactService.abilities(level.registryAccess(), stack).contains(ability))
            return "the ability the action wrote is not granted by the artifact runtime";
        return null;
    }

    // The bill a period will ask for, as the upkeep report prints it: the whole charge with nothing supplied, and
    // what the formation's own ground leaves once it has supplied some of it.
    private static String verifyUpkeepBill(ProbeContext context) {
        ServerPlayer player = context.player();
        JsonObject json = new JsonObject();
        json.addProperty("radius", 8);
        json.addProperty("structure_check", "always");
        json.add("maintenance_costs", JsonParser.parseString("[{\"id\": \"mxt_test:qi\", \"amount\": 4}]"));
        // The cost names a resource through a holder, so the parse needs the level's registries: plain JsonOps
        // cannot resolve it and the old leg threw here before it ever asserted anything.
        Formation definition = Formation.DIRECT_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, context.registries()), json).result()
                .orElseThrow(() -> new IllegalStateException("The upkeep fixture does not decode"));
        Holder<Aura> qi = context.require(MxtResourceKeys.AURA, ProbeDefinitions.QI);
        CostContext costs = CostContext.account(new ResourceHolderAttachment(), null, FormulaContext.of(player),
                CostSources.FORMATION_MAINTENANCE);
        Map<Identifier, Double> owed = FormationService.MaintainRule.remaining(definition, costs, Map.of());
        if (owed.size() != 1 || !close(owed.getOrDefault(ProbeDefinitions.QI, -1.0D), 4.0D))
            return "the upkeep bill with nothing supplied read " + owed;
        Map<Identifier, Double> covered = FormationService.MaintainRule.remaining(definition, costs, Map.of(qi, 1.5D));
        if (!close(covered.getOrDefault(ProbeDefinitions.QI, -1.0D), 2.5D))
            return "1.5 of supplied aura left the bill at " + covered;
        return null;
    }

    // Two timelines through the real service: one whose second beat branches over the third, and one whose wait
    // runs out on a deadline the difficulty scale is not allowed to stretch.
    private static String verifyTimelineControl(ProbeContext context) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        Holder<Resource> probe = context.require(SaturnResourceKeys.RESOURCE, ProbeDefinitions.id("trigger_probe"));
        ResourceHolderAttachment resources = player.getData(SaturnAttachments.RESOURCE_HOLDER);
        TribulationAttachment data = player.getData(MxtAttachments.TRIBULATION);
        double previous = resources.get(probe);
        data.clear();
        resources.set(probe, 0.0D, 0.0D, 100_000.0D, -1L, "closure");
        try {
            Holder<Tribulation> branch = context.require(MxtResourceKeys.TRIBULATION, ProbeDefinitions.id("probe_branch"));
            if (TribulationService.start(player, data, branch, level.getGameTime(), FormulaContext.of(player)).getFailure().isPresent())
                return "the branching timeline was refused";
            Result<TribulationService.State> branchTick = TribulationService.tick(player, data, branch, level.getGameTime(), FormulaContext.of(player));
            if (branchTick.getData().orElse(null) != TribulationService.State.COMPLETED)
                return "the branching timeline ended as " + branchTick.getData().orElse(null);
            double branched = resources.get(probe);
            if (!close(branched, 1001.0D))
                return "the branch added " + branched + " instead of skipping the 100 it jumped over";

            data.clear();
            resources.set(probe, 0.0D, 0.0D, 100_000.0D, -1L, "closure");
            Holder<Tribulation> timeout = context.require(MxtResourceKeys.TRIBULATION, ProbeDefinitions.id("probe_wait_timeout"));
            if (TribulationService.start(player, data, timeout, level.getGameTime(), FormulaContext.of(player)).getFailure().isPresent())
                return "the timed-wait timeline was refused";
            if (TribulationService.tick(player, data, timeout, level.getGameTime(), FormulaContext.of(player)).getData().orElse(null)
                    != TribulationService.State.RUNNING)
                return "a wait with a two-tick timeout did not hold the run on its first tick";
            Result<TribulationService.State> waitTick = TribulationService.tick(player, data, timeout, level.getGameTime(), FormulaContext.of(player));
            if (waitTick.getData().orElse(null) != TribulationService.State.COMPLETED)
                return "a wait that ran out finished as " + waitTick.getData().orElse(null);
            if (!close(resources.get(probe), 10.0D))
                return "the beat after a timed-out wait added " + resources.get(probe) + " instead of 10";

            // A branch that jumps back onto itself is a cycle: one tick may only consume so many beats, so the
            // run is parked instead of hanging the server thread, and the beat it never reaches adds nothing.
            data.clear();
            resources.set(probe, 0.0D, 0.0D, 100_000.0D, -1L, "closure");
            Holder<Tribulation> cycle = context.require(MxtResourceKeys.TRIBULATION, ProbeDefinitions.id("probe_branch_cycle"));
            if (TribulationService.start(player, data, cycle, level.getGameTime(), FormulaContext.of(player)).getFailure().isPresent())
                return "the cycling timeline was refused";
            Result<TribulationService.State> cycleTick = TribulationService.tick(player, data, cycle, level.getGameTime(), FormulaContext.of(player));
            if (cycleTick.getData().orElse(null) != TribulationService.State.RUNNING)
                return "a cycling branch ended as " + cycleTick.getData().orElse(null) + " instead of parking the run";
            if (!close(resources.get(probe), 0.0D))
                return "a cycling branch reached the beat it loops over, adding " + resources.get(probe);
        } finally {
            data.clear();
            resources.set(probe, previous, 0.0D, 100_000.0D, -1L, "probe");
        }
        return null;
    }

    // A formation's owners are a set, and an instance saved by the version that allowed one owner still reads its
    // owner back. The instance itself cannot be built outside the runtime, so it is read through its own codec.
    private static String verifyOwnerSet() {
        UUID first = UUID.nameUUIDFromBytes("mxt-probe-owner-one".getBytes(StandardCharsets.UTF_8));
        UUID second = UUID.nameUUIDFromBytes("mxt-probe-owner-two".getBytes(StandardCharsets.UTF_8));
        JsonObject legacy = new JsonObject();
        legacy.addProperty("formation", ProbeDefinitions.id("formation_owner_probe").toString());
        legacy.addProperty("radius", 8);
        legacy.add("owner", UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, first).result().orElseThrow());
        FormationInstance instance = FormationInstance.CODEC.parse(JsonOps.INSTANCE, legacy).result().orElse(null);
        if (instance == null || instance.owners().ids().size() != 1 || !instance.owners().ids().getFirst().equals(first))
            return "an instance saved with one owner did not read that owner back";
        if (!instance.addOwner(second) || instance.owners().ids().size() != 2)
            return "adding a second owner did not change the set";
        JsonElement encoded = FormationInstance.CODEC.encodeStart(JsonOps.INSTANCE, instance).getOrThrow();
        JsonElement expected = UUIDUtil.CODEC.listOf().encodeStart(JsonOps.INSTANCE, List.of(first, second)).getOrThrow();
        if (!expected.equals(encoded.getAsJsonObject().get("owners")))
            return "a shared formation changed the on-disk shape or order of its owners";
        if (instance.addOwner(second)) return "adding the same owner twice changed the set again";
        if (!instance.removeOwner(first) || instance.owners().ids().size() != 1)
            return "removing an owner did not change the set";
        if (instance.removeOwner(first)) return "removing an owner that is not listed changed the set";
        return null;
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) < 1.0E-3D;
    }
}
