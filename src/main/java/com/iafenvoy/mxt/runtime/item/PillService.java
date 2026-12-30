package com.iafenvoy.mxt.runtime.item;

import com.iafenvoy.mxt.attachment.PillToxicityAttachment;
import com.iafenvoy.mxt.attachment.PillUsageAttachment;
import com.iafenvoy.mxt.config.MxtServerConfig;
import com.iafenvoy.mxt.data.item.Pill;
import com.iafenvoy.mxt.data.item.PillBinding;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.MxtProfilerSources;
import com.iafenvoy.mxt.runtime.item.ItemBindingService.PillResolution;
import com.iafenvoy.saturn.profiling.ProfilerScope;
import com.iafenvoy.saturn.profiling.ServerProfiling;
import com.iafenvoy.saturn.runtime.resulting.Failure;
import com.iafenvoy.saturn.runtime.resulting.Failures;
import com.iafenvoy.saturn.util.MiscUtil;
import com.iafenvoy.saturn.util.TooltipText;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.mojang.serialization.Codec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.jspecify.annotations.NonNull;

import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Server-authoritative pill gate, one-dose settlement and toxicity ledger. Reads use
 * {@code getExistingData}; writes are the only path that creates an attachment. Use limits follow the bound
 * holder, never the overlaid effect copy.
 */
@EventBusSubscriber
public final class PillService {
    public static final int DECAY_PERIOD = 20;

    private PillService() {
    }

    public static Optional<Failure> check(LivingEntity user, ItemStack stack) {
        return check(user.level().registryAccess(), user, stack);
    }

    // Conditions, the use cap and the cooldown. Quality is QualityService's gate, not a second copy of that lookup.
    public static Optional<Failure> check(Provider access, LivingEntity user, ItemStack stack) {
        PillResolution resolution = ItemBindingService.resolvePill(access, stack);
        Pill definition = resolution.effects().orElse(null);
        if (definition == null) return Optional.empty();
        FormulaContext context = FormulaContext.of(user);
        if (definition.conditions().stream().anyMatch(condition -> !condition.value().test(user, context)))
            return Optional.of(Failures.CONDITIONS);
        return resolution.identity().flatMap(holder -> usageFailure(user, holder));
    }

    public static Optional<Failure> usageFailure(LivingEntity user, Holder<PillBinding> pill) {
        OptionalInt maxUses = pill.value().maxUses();
        if (maxUses.isPresent() && uses(user, pill) >= maxUses.getAsInt())
            return Optional.of(Failures.MAX_USES);
        if (onCooldown(user, pill)) return Optional.of(Failures.COOLDOWN);
        return Optional.empty();
    }

    public static int uses(Entity entity, Holder<PillBinding> pill) {
        return entity.getExistingData(MxtAttachments.PILL_USAGE).map(usage -> usage.uses(pill)).orElse(0);
    }

    public static boolean onCooldown(Entity entity, Holder<PillBinding> pill) {
        return entity.getExistingData(MxtAttachments.PILL_USAGE)
                .map(usage -> usage.onCooldown(pill, overworldGameTime(entity))).orElse(false);
    }

    public static long cooldownUntil(Entity entity, Holder<PillBinding> pill) {
        return entity.getExistingData(MxtAttachments.PILL_USAGE).map(usage -> usage.cooldownUntil(pill)).orElse(0L);
    }

    // One successful consume. The caller has already passed the Start/Tick gate; this does not re-check it.
    // Cooldown and the cap are read from the holder, so an effect overlay cannot shorten or erase them.
    public static void registerUse(LivingEntity entity, Holder<PillBinding> pill) {
        if (entity.level().isClientSide()) return;
        PillUsageAttachment usage = entity.getData(MxtAttachments.PILL_USAGE);
        int cooldown = cooldownTicks(pill.value(), entity);
        long until = cooldown == 0 ? 0L : overworldGameTime(entity) + cooldown;
        usage.record(pill, usage.uses(pill) + 1, until);
    }

    public static Optional<Result> settleDose(LivingEntity entity, PillResolution dose) {
        return settleDose(entity, dose, () -> {
        });
    }

    static Optional<Result> settleDose(LivingEntity entity, PillResolution dose, Runnable itemActions) {
        if (entity.level().isClientSide()) return Optional.empty();
        dose.identity().ifPresent(identity -> registerUse(entity, identity));
        itemActions.run();
        return dose.effects().map(definition -> apply(entity, definition));
    }

    public static Result apply(LivingEntity entity, Pill definition) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ITEM)) {
            // Toxicity and the overdose action are state: the settlement is the server's, and the caller already is.
            if (entity.level().isClientSide()) return Result.consumed(0.0D);
            FormulaContext context = FormulaContext.of(entity);
            definition.onConsume().execute(entity, context);
            PillToxicityAttachment toxicity = entity.getData(MxtAttachments.PILL_TOXICITY);
            double value = toxicity.add(definition.toxicityGain().evaluate(context));
            double threshold = definition.toxicityThreshold().evaluate(context);
            if (Double.isFinite(threshold) && value >= threshold) {
                definition.onOverdose().execute(entity, context);
                toxicity.set(MiscUtil.positive(definition.toxicityAfterOverdose().evaluate(context)));
                notifyOverdose(entity, toxicity.toxicity());
                return Result.overdosed(toxicity.toxicity());
            }
            return Result.consumed(value);
        }
    }

    // Every other outcome is whatever the pack's own actions say; an overdose with no word of its own would be the
    // one built-in behaviour nobody can see.
    private static void notifyOverdose(LivingEntity entity, double toxicity) {
        if (entity instanceof ServerPlayer player)
            player.sendSystemMessage(Component.translatable("actionbar.mxt.pill.overdose",
                    TooltipText.number(toxicity)).withStyle(ChatFormatting.DARK_PURPLE), true);
    }

    public static double toxicity(Entity entity) {
        return entity.getExistingData(MxtAttachments.PILL_TOXICITY).map(PillToxicityAttachment::toxicity).orElse(0.0D);
    }

    public static double modify(LivingEntity entity, ModifyMode mode, double amount) {
        if (entity.level().isClientSide() || !Double.isFinite(amount)) return toxicity(entity);
        PillToxicityAttachment toxicity = entity.getData(MxtAttachments.PILL_TOXICITY);
        if (mode == ModifyMode.SET) toxicity.set(amount);
        else toxicity.add(amount);
        return toxicity.toxicity();
    }

    public static long overworldGameTime(Entity entity) {
        MinecraftServer server = entity.level().getServer();
        return server == null ? entity.level().getGameTime() : server.overworld().getGameTime();
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ITEM)) {
            if (!(event.getEntity() instanceof LivingEntity entity) || entity.level().isClientSide()) return;
            double rate = MiscUtil.positive(MxtServerConfig.INSTANCE.alchemy.toxicityDecayPerSecond.getValue());
            if (rate <= 0.0D) return;
            PillToxicityAttachment toxicity = entity.getExistingData(MxtAttachments.PILL_TOXICITY).orElse(null);
            if (toxicity == null || toxicity.toxicity() <= 0.0D) return;
            int remainder = toxicity.decayRemainder() + 1;
            if (remainder >= DECAY_PERIOD) {
                toxicity.add(-rate);
                remainder -= DECAY_PERIOD;
            }
            toxicity.setDecayRemainder(remainder);
        }
    }

    static int cooldownTicks(PillBinding definition, LivingEntity entity) {
        double value = MiscUtil.positive(definition.cooldown().evaluate(FormulaContext.of(entity)));
        if (value <= 0.0D) return 0;
        long ticks = Math.round(value);
        return ticks >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) ticks;
    }

    public enum ModifyMode implements StringRepresentable {
        ADD, SET;

        public static final Codec<ModifyMode> CODEC = StringRepresentable.fromEnum(ModifyMode::values);

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    public record Result(boolean consumed, boolean overdosed, double toxicity) {
        public static Result consumed(double toxicity) {
            return new Result(true, false, toxicity);
        }

        public static Result overdosed(double toxicity) {
            return new Result(true, true, toxicity);
        }
    }
}
