package com.iafenvoy.mxt.data.condition.builtin.entity;

import com.iafenvoy.mxt.attachment.CreatureSpiritAttachment;
import com.iafenvoy.mxt.data.creature.CreatureProfile;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.data.context.condition.EntityConditionContext;
import com.iafenvoy.saturn.util.codec.RegistryCodecs;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.NonNull;

import java.util.List;

public record CreatureProfileEntityCondition(
        List<Either<Holder<CreatureProfile>, TagKey<CreatureProfile>>> profiles) implements EntityCondition {
    public static final MapCodec<CreatureProfileEntityCondition> CODEC = RegistryCodecs.holderOrTagList(MxtResourceKeys.CREATURE_PROFILE)
            .fieldOf("profiles").xmap(CreatureProfileEntityCondition::new, CreatureProfileEntityCondition::profiles);

    public boolean matches(Entity entity) {
        return entity.getExistingData(MxtAttachments.CREATURE_SPIRIT).flatMap(CreatureSpiritAttachment::profile)
                .filter(profile -> RegistryCodecs.matches(this.profiles, profile)).isPresent();
    }

    @Override
    public boolean test(@NonNull EntityConditionContext context) {
        return this.matches(context.entity());
    }

    @Override
    public @NonNull MapCodec<CreatureProfileEntityCondition> codec() {
        return CODEC;
    }
}
