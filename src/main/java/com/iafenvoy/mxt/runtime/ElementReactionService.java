package com.iafenvoy.mxt.runtime;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.attachment.ElementAttachment;
import com.iafenvoy.mxt.data.cultivation.Element;
import com.iafenvoy.mxt.data.cultivation.ElementReaction;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.cache.MxtRegistryCaches;
import com.iafenvoy.saturn.data.context.Context;
import com.iafenvoy.saturn.data.context.action.EntityActionContext;
import com.iafenvoy.saturn.profiling.ProfilerScope;
import com.iafenvoy.saturn.profiling.ServerProfiling;
import com.iafenvoy.saturn.util.MiscUtil;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent.Post;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.Map.Entry;

/**
 * The element accumulation pipeline: amount in the attachment, demand in the reaction definition, buildup and
 * decay rates on the element itself. A chain answers while any reaction still qualifies, capped, and an
 * application made from inside a chain joins the running one instead of opening a second.
 */
@EventBusSubscriber
public final class ElementReactionService {
    // How many reactions one application may set off. A reaction that applies the element it consumes is legal
    // and wanted ("it keeps burning until something puts it out"), which is exactly why this bound exists.
    private static final int MAX_CHAIN = 8;
    public static final Identifier ATTACHMENT_SOURCE = Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "attachment");

    public record Origin(Identifier source, @Nullable Entity caster, @Nullable Vec3 position) {
        public static final String KEY = "mxt:element_reaction_origin";

        public static Optional<Origin> of(Context context) {
            return context.get(KEY);
        }
    }

    // The bodies a chain is currently resolving for. MAX_CHAIN cannot bound a chain started from inside one: an
    // action that applies an element again goes back through apply() and would open a second chain, recursing
    // until the thread dies. A body already in here only takes the amount - the running chain sees the new total
    // on its next pass - so at most MAX_CHAIN reactions fire per body per application. Identity, not equality,
    // and per thread because a chain never crosses one.
    private static final ThreadLocal<Set<Entity>> IN_CHAIN = ThreadLocal.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<>()));

    // A negative amount takes away. Zero and non-finite are silent no-ops: applying an element is not a
    // transaction that can fail.
    public static double apply(Entity entity, Holder<Element> element, double amount, FormulaContext context) {
        return apply(entity, element, amount, context, new Origin(ATTACHMENT_SOURCE, context.caster(), null));
    }

    public static double apply(Entity entity, Holder<Element> element, double amount, FormulaContext context, Identifier source, @Nullable Vec3 position) {
        return apply(entity, element, amount, context, new Origin(source, context.caster(), position));
    }

    public static double apply(Entity entity, Holder<Element> element, double amount, FormulaContext context, Origin origin) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.COMBAT)) {
            if (!(entity.level() instanceof ServerLevel)) return 0.0D;
            if (!Double.isFinite(amount) || amount == 0.0D) return 0.0D;
            ElementAttachment attachment = entity.getData(MxtAttachments.ELEMENT_ATTACHMENT);
            double total = attachment.add(element, amount);
            trigger(entity, context, origin);
            return total;
        }
    }

    // An element that writes nothing builds up nothing, which keeps a pack's elements pure relations until it
    // asks for more. This attaches whatever it is handed; which strikes reach it is the pipeline's decision.
    public static void applyFromStrike(LivingEntity target, Set<Holder<Element>> strike, FormulaContext context) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.COMBAT)) {
            applyFromStrike(target, strike, context, 1.0D);
        }
    }

    // Scaled first: a carrier whose gear resists buildup simply receives less and needs more strikes before a
    // reaction answers. 1.0 is "nothing resists"; a non-finite or negative multiplier contributes nothing.
    public static void applyFromStrike(LivingEntity target, Set<Holder<Element>> strike, FormulaContext context, double multiplier) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.COMBAT)) {
            Map<Holder<Element>, Double> amounts = new LinkedHashMap<>();
            for (Holder<Element> element : strike) amounts.put(element, element.value().damageAttachment());
            applyFromStrike(target, amounts, context, multiplier);
        }
    }

    // For a caller that already knows what each element leaves: a damage type's claim may carry a number of its
    // own, so a lava bath and a fireball can be the same element and still build up at different rates.
    public static void applyFromStrike(LivingEntity target, Map<Holder<Element>, Double> amounts, FormulaContext context, double multiplier) {
        applyFromStrike(target, amounts, context, multiplier, new Origin(ATTACHMENT_SOURCE, context.caster(), null));
    }

    public static void applyFromStrike(LivingEntity target, Map<Holder<Element>, Double> amounts, FormulaContext context, double multiplier, Origin origin) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.COMBAT)) {
            if (MiscUtil.positive(multiplier) <= 0.0D) return;
            amounts.forEach((element, amount) -> {
                double scaled = amount * multiplier;
                if (scaled > 0.0D) apply(target, element, scaled, context, origin);
            });
        }
    }

    public static double amount(Entity entity, Holder<Element> element) {
        return entity.getExistingData(MxtAttachments.ELEMENT_ATTACHMENT).map(attachment -> attachment.amount(element)).orElse(0.0D);
    }

    // The highest priority whose demand every listed element meets and whose condition passes, registry id
    // breaking ties.
    @Nullable
    public static Holder<ElementReaction> match(Entity entity, FormulaContext context) {
        return match(entity, context, new Origin(ATTACHMENT_SOURCE, context.caster(), null), Map.of());
    }

    private static @Nullable Holder<ElementReaction> match(Entity entity, FormulaContext context, Origin origin, Map<Holder<ElementReaction>, Integer> counts) {
        ElementAttachment attachment = entity.getExistingData(MxtAttachments.ELEMENT_ATTACHMENT).orElse(null);
        if (attachment == null || attachment.isEmpty()) return null;
        return MxtRegistryCaches.ELEMENT_REACTION_ORDER.stream()
                .filter(holder -> counts.getOrDefault(holder, 0) < holder.value().maxPerTrigger())
                .filter(holder -> holder.value().sources().isEmpty() || holder.value().sources().contains(origin.source()))
                .filter(holder -> satisfied(holder.value(), attachment, entity, context, origin))
                .findFirst().orElse(null);
    }

    // Asked once per element per strike and once per link of a chain, and the answer only changes when the
    // registry does, so the registry instance is the cache key.

    // An application made while this body is already part way through a chain does not start a chain of its own:
    // the amount lands and the running chain answers it, which is what makes MAX_CHAIN bound the whole rule.
    public static int trigger(Entity entity, FormulaContext context) {
        return trigger(entity, context, new Origin(ATTACHMENT_SOURCE, context.caster(), null));
    }

    private static int trigger(Entity entity, FormulaContext context, Origin origin) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.COMBAT)) {
            if (!(entity.level() instanceof ServerLevel)) return 0;
            Set<Entity> chain = IN_CHAIN.get();
            if (chain.size() >= MAX_CHAIN || !chain.add(entity)) return 0;
            try {
                int fired = 0;
                Map<Holder<ElementReaction>, Integer> counts = new HashMap<>();
                while (fired < MAX_CHAIN) {
                    FormulaContext link = context.with("reaction_depth", fired);
                    Holder<ElementReaction> holder = match(entity, link, origin, counts);
                    if (holder == null) break;
                    ElementReaction reaction = holder.value();
                    ElementAttachment attachment = entity.getData(MxtAttachments.ELEMENT_ATTACHMENT);
                    if (reaction.consumeFraction().isPresent()) {
                        double fraction = reaction.consumeFraction().orElseThrow();
                        for (Holder<Element> element : reaction.amounts().keySet())
                            attachment.add(element, -attachment.amount(element) * fraction);
                    } else {
                        for (Entry<Holder<Element>, NumberProvider> entry : reaction.consumption().entrySet()) {
                            double taken = MiscUtil.positive(entry.getValue().evaluate(link));
                            if (taken > 0.0D) attachment.add(entry.getKey(), -taken);
                        }
                    }
                    counts.merge(holder, 1, Integer::sum);
                    reaction.action().ifPresent(action -> action.execute(actionContext(entity, link, origin)));
                    fired++;
                }
                return fired;
            } finally {
                chain.remove(entity);
                if (chain.isEmpty()) IN_CHAIN.remove();
            }
        }
    }

    // Once per entity per tick on the server. Never answers a reaction: decay can only lower a total, so a
    // demand that was unmet stays unmet.
    @SubscribeEvent
    public static void onEntityTick(Post event) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.COMBAT)) {
            Entity entity = event.getEntity();
            if (entity.level().isClientSide()) return;
            ElementAttachment attachment = entity.getExistingData(MxtAttachments.ELEMENT_ATTACHMENT).orElse(null);
            if (attachment == null || attachment.isEmpty()) return;
            for (Entry<Holder<Element>, Double> entry : attachment.amounts().entrySet()) {
                double decay = entry.getKey().value().attachmentDecay();
                if (decay > 0.0D) attachment.add(entry.getKey(), -decay);
            }
        }
    }

    private static boolean satisfied(ElementReaction reaction, ElementAttachment attachment, Entity entity, FormulaContext context, Origin origin) {
        for (Entry<Holder<Element>, NumberProvider> entry : reaction.amounts().entrySet()) {
            double required = entry.getValue().evaluate(context);
            if (!Double.isFinite(required) || required < 0.0D) return false;
            if (attachment.amount(entry.getKey()) < required) return false;
        }
        return reaction.condition().test(entity, actionContext(entity, context, origin));
    }

    private static EntityActionContext actionContext(Entity entity, FormulaContext formula, Origin origin) {
        EntityActionContext context = new EntityActionContext(entity, formula, origin.position());
        context.set(Origin.KEY, origin);
        return context;
    }
}
