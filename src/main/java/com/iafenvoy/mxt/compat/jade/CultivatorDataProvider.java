package com.iafenvoy.mxt.compat.jade;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.saturn.util.HolderHelper;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.NonNull;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IServerDataProvider;

import java.util.List;

public enum CultivatorDataProvider implements IServerDataProvider<EntityAccessor> {
    INSTANCE;

    static final Identifier ID = Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "cultivator_info");
    static final String REALMS = "realms";
    static final Codec<List<Identifier>> REALM_IDS = Identifier.CODEC.listOf();

    @Override
    public void appendServerData(@NonNull CompoundTag data, EntityAccessor accessor) {
        if (!(accessor.getRawEntity() instanceof Mob mob) || mob.level().isClientSide()) return;

        CompoundTag info = new CompoundTag();
        mob.getExistingData(MxtAttachments.CULTIVATION).ifPresent(cultivation -> {
            List<Identifier> realms = cultivation.realmStages().entrySet().stream()
                    .filter(entry -> entry.getKey().value().showCultivationInfo())
                    .map(entry -> HolderHelper.id(entry.getValue())).sorted().toList();
            if (!realms.isEmpty()) info.store(REALMS, REALM_IDS, realms);
        });
        if (!info.isEmpty()) data.put(ID.toString(), info);
    }

    @Override
    public @NonNull Identifier getUid() {
        return ID;
    }
}
