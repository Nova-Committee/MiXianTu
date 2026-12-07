package com.iafenvoy.mxt.compat.jade;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.data.npc.NpcProfile;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.saturn.util.DefinitionText;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NonNull;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public enum CultivatorComponentProvider implements IEntityComponentProvider {
    INSTANCE;

    private static final Identifier GROUP_NAMES = Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "npc_role_group");
    private static final List<Identifier> COMMON_GROUPS = List.of(
            Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "identity"),
            NpcProfile.CULTIVATION_PATH_GROUP);
    private static final Comparator<Identifier> GROUP_ORDER = Comparator.<Identifier>comparingInt(group -> {
        int index = COMMON_GROUPS.indexOf(group);
        return index < 0 ? COMMON_GROUPS.size() : index;
    }).thenComparing(Comparator.naturalOrder());

    @Override
    public void appendTooltip(@NonNull ITooltip tooltip, EntityAccessor accessor, @NonNull IPluginConfig config) {
        CompoundTag data = accessor.getServerData().getCompoundOrEmpty(this.getUid().toString());
        data.read(CultivatorDataProvider.PROFILE, Identifier.CODEC).ifPresent(profile ->
                this.add(tooltip, Component.translatable("jade.mxt.cultivator_info.profile"),
                        DefinitionText.nameOrId(MxtResourceKeys.NPC_PROFILE, profile)));
        data.read(CultivatorDataProvider.ROLES, NpcProfile.ROLE_GROUPS_CODEC).ifPresent(groups ->
                groups.entrySet().stream().sorted(Map.Entry.comparingByKey(GROUP_ORDER)).forEach(group ->
                        this.add(tooltip, nameOrId(GROUP_NAMES, group.getKey()),
                                ComponentUtils.formatList(group.getValue(), role -> nameOrId(group.getKey(), role)))));
        data.read(CultivatorDataProvider.REALMS, CultivatorDataProvider.REALM_IDS).filter(realms -> !realms.isEmpty()).ifPresent(realms ->
                this.add(tooltip, Component.translatable("info.mxt.realm"),
                        ComponentUtils.formatList(realms, realm -> DefinitionText.nameOrId(MxtResourceKeys.REALM_STAGE, realm))));
    }

    private void add(ITooltip tooltip, Component label, Component value) {
        tooltip.add(Component.translatable("jade.mxt.cultivator_info.entry", label, value), this.getUid());
    }

    private static Component nameOrId(Identifier category, Identifier id) {
        Optional<MutableComponent> name = DefinitionText.resolved(DefinitionText.text(category, id));
        if (category.equals(NpcProfile.CULTIVATION_PATH_GROUP))
            name = name.or(() -> DefinitionText.resolved(DefinitionText.text(NpcProfile.LEGACY_PROFESSION_GROUP, id)));
        return name.orElseGet(() -> Component.literal(id.toString()));
    }

    @Override
    public @NonNull Identifier getUid() {
        return CultivatorDataProvider.ID;
    }
}
