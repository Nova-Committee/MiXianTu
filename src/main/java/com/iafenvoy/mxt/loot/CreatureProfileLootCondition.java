package com.iafenvoy.mxt.loot;

import com.iafenvoy.mxt.data.condition.builtin.entity.CreatureProfileEntityCondition;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootContext.EntityTarget;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jspecify.annotations.NonNull;

public record CreatureProfileLootCondition(EntityTarget target,
                                           CreatureProfileEntityCondition profileCondition) implements LootItemCondition {
    public static final MapCodec<CreatureProfileLootCondition> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            EntityTarget.CODEC.optionalFieldOf("entity", EntityTarget.THIS).forGetter(CreatureProfileLootCondition::target),
            CreatureProfileEntityCondition.CODEC.forGetter(CreatureProfileLootCondition::profileCondition)
    ).apply(i, CreatureProfileLootCondition::new));

    @Override
    public boolean test(LootContext context) {
        Entity entity = this.target.get(context);
        return entity != null && this.profileCondition.matches(entity);
    }

    @Override
    public @NonNull MapCodec<CreatureProfileLootCondition> codec() {
        return CODEC;
    }
}
