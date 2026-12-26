package com.iafenvoy.mxt.runtime.item;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.data.cultivation.Technique;
import com.iafenvoy.mxt.data.item.*;
import com.iafenvoy.mxt.registry.MxtDataComponents;
import com.iafenvoy.mxt.registry.MxtDatapackRegistries;
import com.iafenvoy.mxt.registry.MxtItems;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.registry.cache.MxtRegistryCaches;
import com.iafenvoy.mxt.runtime.MxtProfilerSources;
import com.iafenvoy.saturn.data.AttributeEntry;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.profiling.ProfilerScope;
import com.iafenvoy.saturn.profiling.ServerProfiling;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.runtime.ability.AbilityService;
import com.iafenvoy.saturn.runtime.hold.ItemUseCycles;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.matcher.ItemMatcher;
import com.iafenvoy.saturn.util.matcher.ItemMatcher.Entry;
import com.iafenvoy.saturn.util.matcher.builtin.ItemEntry;
import com.iafenvoy.saturn.util.matcher.builtin.TagEntry;
import net.minecraft.core.Holder;
import net.minecraft.core.Holder.Reference;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemAttributeModifiers.Builder;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Finish;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem;
import net.neoforged.neoforge.event.tick.EntityTickEvent.Post;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Resolves datapack gameplay bindings for items already registered by Minecraft, a mod or KubeJS. A binding table
 * attaches this mod's rules to a stack. A pill stack may also name its own pill with {@code mxt:pill.pill}; effect
 * fields on that component overlay the pill, and the use cap and cooldown stay with the matched binding.
 */
@EventBusSubscriber
public final class ItemBindingService {
    // One consume must not settle again when its own action finishes another use on the same body.
    private static final ThreadLocal<WeaponHit> WEAPON_HIT = new ThreadLocal<>();
    private static final ThreadLocal<Set<UUID>> SETTLING = ThreadLocal.withInitial(HashSet::new);

    private ItemBindingService() {
    }

    @SubscribeEvent
    public static void onEntityTick(Post event) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ITEM)) {
            if (event.getEntity() instanceof LivingEntity entity) {
                refreshEquipped(entity);
                tickMainHandWeapon(entity);
            }
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ITEM)) {
            onMainHandWeaponAttack(event.getEntity(), event.getTarget());
        }
    }

    @SubscribeEvent
    public static void onItemUse(RightClickItem event) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ITEM)) {
            if (event.getHand() == InteractionHand.MAIN_HAND)
                onMainHandWeaponUse(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onUseFinish(Finish event) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ITEM)) {
            onUseFinish(event.getEntity(), event.getItem());
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerLoggedInEvent event) {
        refreshEquipped(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerClone(Clone event) {
        refreshEquipped(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerRespawnEvent event) {
        refreshEquipped(event.getEntity());
    }

    public static Optional<WeaponBinding> weapon(Provider access, ItemStack stack) {
        if (!MxtRegistryCaches.WEAPON_BINDINGS.mayMatch(stack)) return Optional.empty();
        return ItemMatcher.find(MxtDatapackRegistries.holders(access, MxtResourceKeys.WEAPON_BINDING).map(Reference::value), stack);
    }

    // The stack's own component decides what the dose does and wins over the binding; the binding decides which
    // items are that pill and owns their use limit and cooldown, so a component never adds or hides limits.
    public static PillResolution resolvePill(Provider access, ItemStack stack) {
        if (stack.isEmpty()) return PillResolution.none();
        PillComponent component = stack.get(MxtDataComponents.PILL);
        Optional<Reference<PillBinding>> matched = MxtRegistryCaches.PILL_BINDINGS.mayMatch(stack)
                ? ItemMatcher.find(MxtDatapackRegistries.holders(access, MxtResourceKeys.PILL_BINDING), Reference::value, stack)
                : Optional.empty();
        Holder<PillBinding> identity = matched.orElse(null);
        Holder<Pill> declared = component == null ? null : component.pill().orElse(null);
        Holder<Pill> source = declared != null ? declared : identity == null ? null : identity.value().pill();
        if (source == null)
            return component == null ? PillResolution.none() : PillResolution.componentOnly(component.applyTo(Pill.defaults()));
        Pill effects = component == null ? source.value() : component.applyTo(source.value());
        return identity == null ? PillResolution.componentOnly(source, effects) : PillResolution.bound(identity, source, effects);
    }

    // What a stack teaches is the stack's own mxt:technique component; the declaration for that technique only
    // says which stacks are its manuals. A stack carrying no component is read as whatever a declaration claiming
    // it names.
    public static Optional<TechniqueBinding> technique(Provider access, ItemStack stack) {
        if (stack.isEmpty()) return Optional.empty();
        // A stack naming its own technique is answered by that technique, not by which table claims the item.
        if (stack.get(MxtDataComponents.TECHNIQUE) == null && !MxtRegistryCaches.TECHNIQUE_BINDINGS.mayMatch(stack))
            return Optional.empty();
        return technique(MxtDatapackRegistries.holders(access, MxtResourceKeys.TECHNIQUE_BINDING), stack);
    }

    // How long reading this stack takes and how it looks: the technique's own declaration, overridden field by
    // field by the stack's mxt:technique_reading component. Empty for a stack that is no manual at all.
    public static Optional<TechniqueReading> reading(Provider access, ItemStack stack) {
        Optional<TechniqueBinding> binding = technique(access, stack);
        if (binding.isEmpty()) return Optional.empty();
        TechniqueReading base = TechniqueReading.of(binding.orElseThrow().technique());
        TechniqueReadingComponent component = stack.get(MxtDataComponents.TECHNIQUE_READING);
        return Optional.of(component == null ? base : component.applyTo(base));
    }

    // The carrier the mod offers for a technique: the item a declaration claims for it, the item that declaration
    // generates a stack from, or the technique book. A claimed item is a manual by matching, so only a generated
    // stack needs the component written onto it.
    public static ItemStack techniqueCarrier(Provider access, Holder<Technique> technique) {
        TechniqueBinding declaration = declaration(access, technique);
        Item claimed = declaration == null ? null : claimedItem(declaration.entries());
        if (claimed != null) return new ItemStack(claimed);
        Item carrier = declaration == null ? MxtItems.TECHNIQUE_BOOK.get() : declaration.carrierItem().orElse(MxtItems.TECHNIQUE_BOOK.get());
        ItemStack stack = new ItemStack(carrier);
        stack.set(MxtDataComponents.TECHNIQUE, technique);
        return stack;
    }

    private static TechniqueBinding declaration(Provider access, Holder<Technique> technique) {
        return MxtDatapackRegistries.holders(access, MxtResourceKeys.TECHNIQUE_BINDING)
                .map(Reference::value)
                .filter(binding -> binding.technique().equals(technique))
                .findFirst()
                .orElse(null);
    }

    // Only an entry naming one item can stand for a declaration here: a tag expands to a whole set, and a matcher
    // that reads the stack names no item at all.
    private static Item claimedItem(List<Entry> entries) {
        for (Entry entry : entries) {
            if (entry instanceof ItemEntry(Item item)) return item;
            if (entry instanceof TagEntry(TagKey<Item> tag))
                return BuiltInRegistries.ITEM.get(tag).flatMap(set -> set.stream().findFirst()).map(Holder::value).orElse(null);
        }
        return null;
    }

    private static Optional<TechniqueBinding> technique(Stream<Reference<TechniqueBinding>> declarations, ItemStack stack) {
        if (stack.isEmpty()) return Optional.empty();
        Holder<Technique> taught = stack.get(MxtDataComponents.TECHNIQUE);
        return taught == null ? ItemMatcher.find(declarations.map(Reference::value), stack) : declarations.map(Reference::value)
                .filter(binding -> binding.technique().equals(taught))
                .findFirst()
                .or(() -> Optional.of(TechniqueBinding.defaults(taught)));
    }

    public static ResolvedBindings resolve(Provider access, ItemStack stack) {
        // An empty stack answers nothing: a wildcard matcher would otherwise claim it, and every component read
        // below would be a miss anyway.
        if (stack.isEmpty())
            return new ResolvedBindings(Optional.empty(), Optional.empty(), PillResolution.none(), Optional.empty());
        return new ResolvedBindings(binding(access, stack), weapon(access, stack), resolvePill(access, stack), technique(access, stack));
    }

    // Both hands carry a weapon, and the group written has to be the hand the stack is in: vanilla looks the entry
    // up per slot, so an offhand stack labelled mainhand is never applied.
    private static void refreshEquipped(LivingEntity entity) {
        if (entity.level().isClientSide()) return;
        refreshWeapon(entity, EquipmentSlot.MAINHAND);
        refreshWeapon(entity, EquipmentSlot.OFFHAND);
    }

    public static void tickMainHandWeapon(LivingEntity holder) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ITEM)) {
            if (holder.level().isClientSide()) return;
            ItemStack stack = holder.getMainHandItem();
            if (!MxtRegistryCaches.WEAPON_BINDINGS.mayMatch(stack)) return;
            ResolvedBindings bindings = resolve(holder.level().registryAccess(), stack);
            if (!QualityService.canUse(holder, stack, bindings)) return;
            FormulaContext context = FormulaContext.of(holder);
            bindings.weapon().ifPresent(weapon -> weapon.tickAction().execute(holder, context));
        }
    }

    public static boolean trackWeaponHit(ServerPlayer player, Entity target, DamageSource source, BooleanSupplier attack) {
        ItemStack stack = player.getWeaponItem();
        if (!(target instanceof LivingEntity) || WEAPON_HIT.get() != null || !MxtRegistryCaches.WEAPON_BINDINGS.mayMatch(stack))
            return attack.getAsBoolean();
        ResolvedBindings bindings = resolve(player.level().registryAccess(), stack);
        Holder<Ability> ability = bindings.weapon().flatMap(WeaponBinding::hitAbility).orElse(null);
        if (ability == null || !QualityService.canUse(player, stack, bindings)) return attack.getAsBoolean();
        WeaponHit hit = new WeaponHit(target, source);
        WEAPON_HIT.set(hit);
        try {
            boolean landed = attack.getAsBoolean();
            if (landed && hit.damage > 0.0F) {
                FormulaContext context = FormulaContext.of(player).withTarget(target).with("hit_damage", hit.damage);
                AbilityService.useCarried(ability, player, player.getData(SaturnAttachments.ABILITY_HOLDER), player.getData(SaturnAttachments.RESOURCE_HOLDER), player.level().getGameTime(), context, target.position());
            }
            return landed;
        } finally {
            WEAPON_HIT.remove();
        }
    }

    @SubscribeEvent
    public static void onWeaponDamage(LivingDamageEvent.Post event) {
        WeaponHit hit = WEAPON_HIT.get();
        if (hit != null && hit.target == event.getEntity() && hit.source == event.getSource())
            hit.damage = event.getInflictedDamage();
    }

    private static final class WeaponHit {
        private final Entity target;
        private final DamageSource source;
        private float damage;

        private WeaponHit(Entity target, DamageSource source) {
            this.target = target;
            this.source = source;
        }
    }

    public static void onMainHandWeaponAttack(LivingEntity holder, Entity target) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ITEM)) {
            if (holder.level().isClientSide()) return;
            ItemStack stack = holder.getMainHandItem();
            if (!MxtRegistryCaches.WEAPON_BINDINGS.mayMatch(stack)) return;
            ResolvedBindings bindings = resolve(holder.level().registryAccess(), stack);
            if (!QualityService.canUse(holder, stack, bindings)) return;
            FormulaContext context = FormulaContext.of(holder, Map.of(
                    "target_is_living", target instanceof LivingEntity ? 1.0D : 0.0D,
                    "target_health", target instanceof LivingEntity living ? (double) living.getHealth() : 0.0D
            ));
            bindings.weapon().ifPresent(weapon -> weapon.attackAction().execute(holder, target, context));
        }
    }

    public static void onMainHandWeaponUse(LivingEntity holder) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ITEM)) {
            if (holder.level().isClientSide()) return;
            ItemStack stack = holder.getMainHandItem();
            if (!MxtRegistryCaches.WEAPON_BINDINGS.mayMatch(stack)) return;
            ResolvedBindings bindings = resolve(holder.level().registryAccess(), stack);
            if (!QualityService.canUse(holder, stack, bindings)) return;
            FormulaContext context = FormulaContext.of(holder);
            bindings.weapon().ifPresent(weapon -> weapon.useAction().execute(holder, context));
        }
    }

    // Finish is after vanilla has already consumed the item. Do not re-check canUse: a condition that the dose
    // itself just changed must not erase this settlement. The Start/Tick gate is what refuses an illegal dose.
    public static void onUseFinish(LivingEntity entity, ItemStack stack) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ITEM)) {
            if (entity.level().isClientSide()) return;
            Set<UUID> settling = SETTLING.get();
            if (!settling.add(entity.getUUID())) return;
            try {
                ResolvedBindings bindings = resolve(entity.level().registryAccess(), stack);
                PillResolution pill = bindings.pill();
                boolean consumed = ItemUseCycles.isConsumption(entity, stack);
                FormulaContext context = FormulaContext.of(entity);
                Runnable itemActions = () -> bindings.item().map(ItemBinding::actions).orElse(List.of())
                        .forEach(action -> action.execute(entity, context));
                if (consumed) PillService.settleDose(entity, pill, itemActions);
                else itemActions.run();
            } finally {
                settling.remove(entity.getUUID());
                if (settling.isEmpty()) SETTLING.remove();
            }
        }
    }

    // Public because it is one of the readings ItemElements takes when it asks what an item is made of; resolve()
    // wraps it for callers that want several binding kinds at once.
    public static Optional<ItemBinding> binding(Provider access, ItemStack stack) {
        if (!MxtRegistryCaches.ITEM_BINDINGS.mayMatch(stack)) return Optional.empty();
        return ItemMatcher.find(MxtDatapackRegistries.holders(access, MxtResourceKeys.ITEM_BINDING).map(Reference::value), stack);
    }

    private static void refreshWeapon(LivingEntity entity, EquipmentSlot slot) {
        ItemStack stack = entity.getItemBySlot(slot);
        if (!MxtRegistryCaches.WEAPON_BINDINGS.mayMatch(stack)) return;
        ResolvedBindings bindings = resolve(entity.level().registryAccess(), stack);
        bindings.weapon().ifPresent(weapon -> {
            ItemAttributeModifiers baseline = baselineModifiers(stack, weapon);
            ItemAttributeModifiers modifiers = QualityService.canUse(entity, stack, bindings) ? weaponModifiers(baseline, weapon, entity, EquipmentSlotGroup.bySlot(slot)) : baseline;
            if (!modifiers.equals(stack.get(DataComponents.ATTRIBUTE_MODIFIERS)))
                stack.set(DataComponents.ATTRIBUTE_MODIFIERS, modifiers);
        });
    }

    // The item's own modifiers plus any attribute another system applied. Everything this declaration writes is
    // dropped first because it is re-derived: the ids it declares would otherwise be added again on every tick.
    private static ItemAttributeModifiers baselineModifiers(ItemStack stack, WeaponBinding weapon) {
        ItemAttributeModifiers current = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (current == null)
            return stack.getPrototype().getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        Set<Identifier> declared = new HashSet<>();
        for (AttributeEntry attribute : weapon.attributes()) declared.add(attribute.modifier().id());
        Builder builder = ItemAttributeModifiers.builder();
        current.modifiers().forEach(entry -> {
            Identifier id = entry.modifier().id();
            if (declared.contains(id) || isBindingModifier(id)) return;
            builder.add(entry.attribute(), entry.modifier(), entry.slot(), entry.display());
        });
        return builder.build();
    }

    // The mod namespace. Only leftovers from before a weapon's numbers became ordinary attributes are still
    // written under it, and they are stripped so a stack saved back then does not keep its old replacement.
    private static boolean isBindingModifier(Identifier id) {
        return id != null && MiXianTu.MOD_ID.equals(id.getNamespace());
    }

    // Only what the declaration writes is added, and what the item type itself ships with is left alone: a pack
    // that wants a different attack number rewrites the item's own modifiers instead of overlaying them.
    private static ItemAttributeModifiers weaponModifiers(ItemAttributeModifiers baseline, WeaponBinding weapon, LivingEntity entity, EquipmentSlotGroup slot) {
        Builder builder = ItemAttributeModifiers.builder();
        baseline.modifiers().forEach(entry -> builder.add(entry.attribute(), entry.modifier(), entry.slot(), entry.display()));
        FormulaContext context = FormulaContext.of(entity);
        for (AttributeEntry attribute : weapon.attributes())
            add(builder, attribute.attribute(), attribute.modifier().id(), attribute.amount(context), attribute.modifier().operation(), slot);
        return builder.build();
    }

    private static void add(Builder builder, Holder<Attribute> attribute, Identifier id, double value, Operation operation, EquipmentSlotGroup slot) {
        if (Double.isFinite(value) && value != 0.0D)
            builder.add(attribute, new AttributeModifier(id, value, operation), slot);
    }

    // Immutable resolution snapshot, so one operation does not repeat the matcher scans. Which quality ladder a
    // stack reads is not here: it comes from the quality the stack resolves, not from a declaration.
    public record ResolvedBindings(Optional<ItemBinding> item, Optional<WeaponBinding> weapon, PillResolution pill,
                                   Optional<TechniqueBinding> technique) {
        public boolean conditionsMet(LivingEntity entity, FormulaContext context) {
            return this.weapon.map(value -> value.conditions().stream().allMatch(condition -> condition.value().test(entity, context))).orElse(true)
                    && this.pill.effects().map(value -> value.conditions().stream().allMatch(condition -> condition.value().test(entity, context))).orElse(true)
                    && this.technique.map(value -> value.conditions().stream().allMatch(condition -> condition.value().test(entity, context))).orElse(true)
                    && this.item.map(value -> value.conditions().stream().allMatch(condition -> condition.value().test(entity, context))).orElse(true);
        }
    }

    /**
     * One pill reading. {@code identity} is the matched binding that owns the counters; empty for a component-only
     * dose. {@code definition} is the pill the dose is named after, which a component-only dose over defaults has
     * none of. {@code effects} is the pill that actually runs, already overlaid.
     */
    public record PillResolution(Optional<Holder<PillBinding>> identity, Optional<Holder<Pill>> definition,
                                 Optional<Pill> effects) {
        public static PillResolution none() {
            return new PillResolution(Optional.empty(), Optional.empty(), Optional.empty());
        }

        public static PillResolution bound(Holder<PillBinding> holder, Holder<Pill> definition, Pill effects) {
            return new PillResolution(Optional.of(holder), Optional.of(definition), Optional.of(effects));
        }

        public static PillResolution componentOnly(Holder<Pill> definition, Pill effects) {
            return new PillResolution(Optional.empty(), Optional.of(definition), Optional.of(effects));
        }

        public static PillResolution componentOnly(Pill effects) {
            return new PillResolution(Optional.empty(), Optional.empty(), Optional.of(effects));
        }

        public boolean present() {
            return this.effects.isPresent();
        }
    }
}
