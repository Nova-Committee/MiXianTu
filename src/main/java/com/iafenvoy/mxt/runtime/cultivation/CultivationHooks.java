package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.api.OngoingConsumption.Kind;
import com.iafenvoy.mxt.api.OngoingConsumption.Rate;
import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.attachment.MinorStageAttachment;
import com.iafenvoy.mxt.attachment.SpiritIdentityAttachment;
import com.iafenvoy.mxt.attachment.TechniqueAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cost.Costs;
import com.iafenvoy.mxt.data.cost.builtin.AuraCost;
import com.iafenvoy.mxt.data.cost.context.CostSources;
import com.iafenvoy.mxt.data.cultivation.*;
import com.iafenvoy.mxt.data.progression.ProgressionHolder;
import com.iafenvoy.mxt.event.CollectConsumptionEvent;
import com.iafenvoy.mxt.event.CollectProgressionOwnersEvent;
import com.iafenvoy.mxt.event.TechniqueActivationEvent;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.MxtSources;
import com.iafenvoy.mxt.runtime.flight.LivingFlightService;
import com.iafenvoy.mxt.runtime.progression.ProgressionOwners;
import com.iafenvoy.mxt.runtime.progression.ProgressionService;
import com.iafenvoy.saturn.api.AbilityHooks;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.data.ability.ChannelSource;
import com.iafenvoy.saturn.data.cost.CostPayment;
import com.iafenvoy.saturn.data.cost.context.CostContext;
import com.iafenvoy.saturn.data.cost.context.CostOrigins;
import com.iafenvoy.saturn.event.AbilityUseEvent;
import com.iafenvoy.saturn.event.CollectAbilityGrantsEvent;
import com.iafenvoy.saturn.event.CollectPassiveAttributesEvent;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.runtime.Sources;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Everything a body's cultivation identity contributes: what its spirit roots, physiques, techniques and minor
 * stages grant, the passive modifiers they declare, and the techniques it owns a progression chain for. Each of
 * those lives in the attachment of its own module, so this reads three of them.
 */
@EventBusSubscriber
public final class CultivationHooks {
    private CultivationHooks() {
    }

    @SubscribeEvent
    public static void collectConsumption(CollectConsumptionEvent event) {
        LivingEntity entity = event.getEntity();
        LivingFlightService.collectConsumption(event);
        entity.getExistingData(SaturnAttachments.ABILITY_HOLDER).flatMap(a -> a.channelledAbility().filter(a::has)).ifPresent(ability -> {
            if (!(ability.value().type() instanceof ChannelSource channel)) return;
            FormulaContext formula = FormulaContext.of(entity).with(AbilityHooks.DAMAGE_MULTIPLIER, AbilityHooks.get().damageMultiplier(entity, ability));
            double interval = channel.channelInterval().evaluate(formula);
            CostPayment bill = CostPayment.of(CostContext.of(entity, formula, CostOrigins.CHANNEL_UPKEEP));
            if (!Double.isFinite(interval) || interval <= 0 || interval > Integer.MAX_VALUE || bill.price(channel.upkeepCosts()).isPresent() || bill.beyondResources()) {
                event.incomplete();
                return;
            }
            int ticks = Math.max(1, (int) Math.round(interval));
            bill.resources().forEach((id, amount) -> event.add(new Rate(HolderHelper.id(ability), Kind.RESOURCE, id, amount, ticks)));
        });
        entity.getExistingData(MxtAttachments.CULTIVATION).flatMap(CultivationAttachment::cultivation).ifPresent(action -> {
            Cultivation definition = action.value();
            Identifier id = HolderHelper.id(action);
            int ticks = definition.tickInterval();
            CostContext context = CostContext.of(entity, FormulaContext.of(entity), CostSources.CULTIVATION);
            Map<Holder<Aura>, Double> amounts = Costs.auras(definition.costs(), context);
            if (amounts == null) event.incomplete();
            else
                amounts.forEach((aura, amount) -> event.add(new Rate(id, Kind.AURA, HolderHelper.id(aura), amount, ticks)));
            CostPayment bill = CostPayment.of(context);
            if (bill.price(definition.costs().stream().filter(cost -> !(cost instanceof AuraCost)).toList()).isPresent())
                event.incomplete();
            else
                bill.resources().forEach((target, amount) -> event.add(new Rate(id, Kind.RESOURCE, target, amount, ticks)));
        });
    }

    @SubscribeEvent
    public static void beforeAbility(AbilityUseEvent.Pre event) {
        if (!(event.getEntity() instanceof LivingEntity entity) || entity.level().isClientSide()) return;
        TechniqueAttachment techniques = entity.getExistingData(MxtAttachments.TECHNIQUE).orElse(null);
        AbilityAttachment abilities = entity.getExistingData(SaturnAttachments.ABILITY_HOLDER).orElse(null);
        if (techniques == null || abilities == null) return;
        Set<Identifier> sources = abilities.sources().of(event.getAbility());
        if (sources.isEmpty()) return;
        List<Holder<Technique>> matches = techniques.learnedTechniques().stream().filter(t -> sources.contains(Sources.granted(MxtSources.Grant.TECHNIQUE, HolderHelper.id(t)))).toList();
        if (!matches.isEmpty() && NeoForge.EVENT_BUS.post(new TechniqueActivationEvent(entity, matches, Optional.of(event.getAbility()), event.getContext())).isCanceled())
            event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onCollectGrants(CollectAbilityGrantsEvent event) {
        LivingEntity entity = event.getEntity();
        Provider access = entity.level().registryAccess();
        SpiritIdentityAttachment roots = entity.getExistingData(MxtAttachments.SPIRIT_IDENTITY).orElse(null);
        if (roots != null) {
            for (Holder<SpiritRoot> root : roots.activeSpiritRoots())
                event.want(Sources.granted(MxtSources.Grant.SPIRIT_ROOT, HolderHelper.id(root)), root.value().grantedAbilities());
            for (Holder<Physique> physique : roots.activePhysiques())
                event.want(Sources.granted(MxtSources.Grant.PHYSIQUE, HolderHelper.id(physique)), physique.value().grantedAbilities());
        }
        TechniqueAttachment techniques = entity.getExistingData(MxtAttachments.TECHNIQUE).orElse(null);
        if (techniques != null)
            for (Holder<Technique> technique : techniques.learnedTechniques()) {
                Identifier id = HolderHelper.id(technique);
                Identifier source = Sources.granted(MxtSources.Grant.TECHNIQUE, id);
                event.want(source, technique.value().grantedAbilities());
                // Mastery adds to the same source, so a promotion only has to change the level: a technique's grants
                // are one contribution, not one per level it passed.
                techniques.techniqueLevels().current(technique).ifPresent(current -> event.wantResolved(source, ProgressionService.grantedAbilities(technique.value(), current, access)));
            }
        // A realm stage's unlocks are keyed by how far the body got inside it, so the record is the whole answer:
        // no record means the body never stood in that realm, and a realm it has left keeps granting.
        MinorStageAttachment stages = entity.getExistingData(MxtAttachments.MINOR_STAGES).orElse(null);
        if (stages != null)
            for (Map.Entry<Holder<RealmStage>, Integer> record : stages.minorStageRecords().entrySet())
                event.wantResolved(Sources.granted(MxtSources.Grant.REALM_STAGE, HolderHelper.id(record.getKey())), MinorStageService.unlockedAbilities(record.getKey(), record.getValue(), access));
    }

    // Every attachment is read without being created, so a body that never cultivated costs nothing here.
    @SubscribeEvent
    public static void onCollectAttributes(CollectPassiveAttributesEvent event) {
        LivingEntity entity = event.getEntity();
        CultivationAttachment cultivation = entity.getExistingData(MxtAttachments.CULTIVATION).orElse(null);
        if (cultivation != null)
            for (Holder<RealmStage> realm : cultivation.realmStages().values())
                event.add(MxtSources.Declaration.REALM, HolderHelper.id(realm), realm.value().passiveModifiers());
        TechniqueAttachment techniques = entity.getExistingData(MxtAttachments.TECHNIQUE).orElse(null);
        if (techniques != null)
            for (Holder<Technique> technique : techniques.learnedTechniques())
                event.add(MxtSources.Declaration.TECHNIQUE, HolderHelper.id(technique), technique.value().passiveModifiers());
        SpiritIdentityAttachment roots = entity.getExistingData(MxtAttachments.SPIRIT_IDENTITY).orElse(null);
        if (roots != null)
            for (Holder<Physique> physique : roots.activePhysiques())
                event.add(MxtSources.Declaration.PHYSIQUE, HolderHelper.id(physique), physique.value().attributeModifiers());
    }

    // Every learned technique owns its own chain, and the technique attachment holds the levels of exactly those.
    @SubscribeEvent
    public static void onCollectOwners(CollectProgressionOwnersEvent event) {
        TechniqueAttachment techniques = event.getEntity().getExistingData(MxtAttachments.TECHNIQUE).orElse(null);
        if (techniques == null) return;
        ProgressionHolder<Technique> levels = techniques.techniqueLevels();
        for (Holder<Technique> technique : techniques.learnedTechniques())
            event.add(new ProgressionOwners.Owner<>(technique, levels));
    }
}
