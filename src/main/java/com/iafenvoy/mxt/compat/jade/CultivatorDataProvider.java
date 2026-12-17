package com.iafenvoy.mxt.compat.jade;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.compat.npco.NpcoIntegration;
import com.iafenvoy.mxt.data.npc.NpcProfile;
import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.npc.NpcService;
import com.iafenvoy.saturn.util.HolderHelper;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.NonNull;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IServerDataProvider;

import java.util.List;
import java.util.Map;

public enum CultivatorDataProvider implements IServerDataProvider<EntityAccessor> {
    INSTANCE;

    static final Identifier ID = Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "cultivator_info");
    static final String PROFILE = "profile";
    static final String ROLES = "roles";
    static final String REALMS = "realms";
    static final Codec<List<Identifier>> REALM_IDS = Identifier.CODEC.listOf();

    @Override
    public void appendServerData(@NonNull CompoundTag data, EntityAccessor accessor) {
        if (!(accessor.getRawEntity() instanceof Mob npc) || !(npc.level() instanceof ServerLevel level)) return;
        if (!(npc instanceof CultivatorEntity)
                && (!NpcoIntegration.matches(npc) || npc.getExistingData(MxtAttachments.NPC).isEmpty())) return;

        CompoundTag info = new CompoundTag();
        npc.getExistingData(MxtAttachments.NPC).ifPresent(attachment -> {
            Holder<NpcProfile> profile = NpcService.profile(level, attachment);
            if (profile == null) return;
            info.store(PROFILE, Identifier.CODEC, HolderHelper.id(profile));
            Map<Identifier, List<Identifier>> groups = NpcService.roleGroups(profile.value(), attachment);
            if (!groups.isEmpty()) info.store(ROLES, NpcProfile.ROLE_GROUPS_CODEC, groups);
        });
        npc.getExistingData(MxtAttachments.CULTIVATION).ifPresent(cultivation -> {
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
