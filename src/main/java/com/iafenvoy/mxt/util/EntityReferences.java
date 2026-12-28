package com.iafenvoy.mxt.util;

import net.minecraft.core.UUIDUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import org.jspecify.annotations.Nullable;

public final class EntityReferences {
    private EntityReferences() {
    }

    public static <T extends Entity> @Nullable EntityReference<T> read(ValueInput input, String key) {
        // Preserve the vanilla reference bridge for current saves, including third-party reference metadata.
        if (input.getString(key).isEmpty()) return EntityReference.read(input, key);
        return input.read(key, UUIDUtil.STRING_CODEC).map(EntityReference::<T>of).orElse(null);
    }

    public static @Nullable Entity inLevel(@Nullable EntityReference<Entity> reference, Level level) {
        if (reference == null) return null;
        Entity entity = reference.getEntity(level::getEntity, Entity.class);
        // A cached entity can bypass the lookup after changing levels.
        return entity != null && entity.level() == level ? entity : null;
    }
}
