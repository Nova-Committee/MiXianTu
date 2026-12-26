package com.iafenvoy.mxt.data.item;

import com.iafenvoy.mxt.data.cultivation.Element;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.saturn.data.AttributeEntry;
import com.iafenvoy.saturn.data.DescribedEntry;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.action.BiEntityAction;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.util.codec.RegistryCodecs;
import com.iafenvoy.saturn.util.matcher.ItemMatcher;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;

import java.util.List;
import java.util.Optional;

/**
 * Weapon behaviour attached to an already registered physical item. {@code element} is what it is made of (falling
 * back to the aura it stores or declares); attack numbers are ordinary {@code attributes}, never a replacement.
 */
public record WeaponBinding(List<Entry> entries, List<AttributeEntry> attributes, EntityAction useAction,
                            BiEntityAction attackAction, EntityAction tickAction,
                            List<DescribedEntry<EntityCondition>> conditions,
                            List<Either<Holder<Element>, TagKey<Element>>> element, int priority,
                            Optional<Holder<Ability>> hitAbility) implements ItemMatcher {
    public static final Codec<WeaponBinding> CODEC = RecordCodecBuilder.create(i -> i.group(
            ENTRIES_CODEC.fieldOf("items").forGetter(WeaponBinding::entries),
            AttributeEntry.CODEC.listOf().optionalFieldOf("attributes", List.of()).forGetter(WeaponBinding::attributes),
            EntityAction.optionalCodec("use_action").forGetter(WeaponBinding::useAction),
            BiEntityAction.optionalCodec("attack_action").forGetter(WeaponBinding::attackAction),
            EntityAction.optionalCodec("tick_action").forGetter(WeaponBinding::tickAction),
            DescribedEntry.codec(EntityCondition.CODEC, "condition").listOf().optionalFieldOf("conditions", List.of()).forGetter(WeaponBinding::conditions),
            RegistryCodecs.holderOrTagList(MxtResourceKeys.ELEMENT).optionalFieldOf("element", List.of()).forGetter(WeaponBinding::element),
            Codec.INT.optionalFieldOf("priority", DEFAULT_PRIORITY).forGetter(WeaponBinding::priority),
            Ability.CODEC.optionalFieldOf("hit_ability").forGetter(WeaponBinding::hitAbility)
    ).apply(i, WeaponBinding::new));

    public WeaponBinding(List<Entry> entries, List<AttributeEntry> attributes, EntityAction useAction, BiEntityAction attackAction, EntityAction tickAction, List<DescribedEntry<EntityCondition>> conditions, List<Either<Holder<Element>, TagKey<Element>>> element, int priority) {
        this(entries, attributes, useAction, attackAction, tickAction, conditions, element, priority, Optional.empty());
    }
}
