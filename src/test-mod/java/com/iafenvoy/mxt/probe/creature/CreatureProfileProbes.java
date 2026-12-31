package com.iafenvoy.mxt.probe.creature;

import com.iafenvoy.mxt.attachment.CreatureSpiritAttachment;
import com.iafenvoy.mxt.data.condition.builtin.entity.CreatureProfileEntityCondition;
import com.iafenvoy.mxt.data.creature.CreatureProfile;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.creature.CreatureProfileService;
import com.iafenvoy.saturn.data.resource.Resource;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.mojang.datafixers.util.Either;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.List;
import java.util.Objects;

public final class CreatureProfileProbes {
    private CreatureProfileProbes() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.of("creature/profile/fallback", CreatureProfileProbes::fallback),
                Probe.of("creature/profile/conditions", CreatureProfileProbes::conditions),
                Probe.of("verify/external_api/creature_profile_priority", CreatureProfileProbes::priority));
    }

    private static void fallback(ProbeContext context) {
        Holder<CreatureProfile> expected = context.require(MxtResourceKeys.CREATURE_PROFILE,
                Identifier.fromNamespaceAndPath("mxt_test", "fallback/03_first_valid"));
        Holder<Resource> counter = context.require(SaturnResourceKeys.RESOURCE,
                Identifier.fromNamespaceAndPath("mxt_test", "trigger_probe"));
        Mob eligible = create(context, EntityType.SILVERFISH, 3);
        Mob rejected = create(context, EntityType.ENDERMITE, 5);
        try {
            context.check("profile probe: eligible entity joined", context.level().addFreshEntity(eligible));
            context.check("profile probe: ineligible entity joined", context.level().addFreshEntity(rejected));
            CreatureSpiritAttachment data = eligible.getData(MxtAttachments.CREATURE_SPIRIT);
            context.check("profile probe: first eligible ID selected", data.profile().filter(expected::equals).isPresent());
            context.check("profile probe: persisted winning values", close(data.intelligence(), 12.5D)
                    && data.innerCore().is(Items.AMETHYST_SHARD) && data.innerCore().getCount() == 2);
            context.check("profile probe: selected action ran once",
                    !CreatureProfileService.applySelected(eligible)
                            && close(eligible.getData(SaturnAttachments.RESOURCE_HOLDER).get(counter), 3.0D));
            context.check("profile probe: every candidate refused",
                    rejected.getExistingData(MxtAttachments.CREATURE_SPIRIT).flatMap(CreatureSpiritAttachment::profile).isEmpty()
                            && close(rejected.getData(SaturnAttachments.RESOURCE_HOLDER).get(counter), 0.0D));
        } finally {
            eligible.discard();
            rejected.discard();
        }
    }

    private static void conditions(ProbeContext context) {
        Holder<CreatureProfile> matching = context.require(MxtResourceKeys.CREATURE_PROFILE, context.id("fallback/03_first_valid"));
        Holder<CreatureProfile> other = context.require(MxtResourceKeys.CREATURE_PROFILE, context.id("fallback/04_later_valid"));
        CreatureProfileEntityCondition condition = new CreatureProfileEntityCondition(List.of(Either.left(matching)));
        Mob creature = create(context, EntityType.SILVERFISH, 3);
        LootTable table = context.server().reloadableRegistries().getLootTable(
                ResourceKey.create(Registries.LOOT_TABLE, context.id("creature/profile_probe")));
        LootParams params = new LootParams.Builder(context.level())
                .withParameter(LootContextParams.ORIGIN, creature.position())
                .withParameter(LootContextParams.THIS_ENTITY, creature)
                .create(LootContextParamSets.GIFT);
        context.check("unprofiled entity fails both conditions", !condition.test(creature, FormulaContext.of(creature))
                && table.getRandomItems(params).isEmpty() && !creature.hasData(MxtAttachments.CREATURE_SPIRIT));
        CreatureSpiritAttachment data = creature.getData(MxtAttachments.CREATURE_SPIRIT);
        data.apply(other, 0, ItemStack.EMPTY);
        context.check("different profile on the same entity fails both conditions",
                !condition.test(creature, FormulaContext.of(creature)) && table.getRandomItems(params).isEmpty());
        data.apply(matching, 0, ItemStack.EMPTY);
        List<ItemStack> drops = table.getRandomItems(params);
        context.check("profile id and loot tag match", condition.test(creature, FormulaContext.of(creature))
                && drops.size() == 1 && drops.getFirst().is(Items.EMERALD) && drops.getFirst().getCount() == 1);
        creature.discard();
    }

    private static Mob create(ProbeContext context, EntityType<? extends Mob> type, int offset) {
        Mob creature = Objects.requireNonNull(type.create(context.level(), EntitySpawnReason.COMMAND));
        creature.setNoAi(true);
        creature.setPos(context.player().position().add(offset, 0, 0));
        return creature;
    }

    private static void priority(ProbeContext context) {
        Holder<CreatureProfile> expected = context.require(MxtResourceKeys.CREATURE_PROFILE, "priority/02_winner");
        Mob creature = create(context, EntityType.CAVE_SPIDER, 3);
        try {
            context.check("mob joined", context.level().addFreshEntity(creature));
            CreatureSpiritAttachment data = creature.getData(MxtAttachments.CREATURE_SPIRIT);
            context.expect("valid higher priority wins over earlier default", data.profile().orElse(null), expected);
            context.check("higher ineligible profile falls through", close(data.intelligence(), 8.5D));
        } finally {
            creature.discard();
        }
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) < 1.0E-3D;
    }
}
