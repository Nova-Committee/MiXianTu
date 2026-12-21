package com.iafenvoy.mxt.compat.jade;

import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.saturn.util.DefinitionText;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NonNull;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;


public enum CultivatorComponentProvider implements IEntityComponentProvider {
    INSTANCE;

    @Override
    public void appendTooltip(@NonNull ITooltip tooltip, EntityAccessor accessor, @NonNull IPluginConfig config) {
        CompoundTag data = accessor.getServerData().getCompoundOrEmpty(this.getUid().toString());
        data.read(CultivatorDataProvider.REALMS, CultivatorDataProvider.REALM_IDS).filter(realms -> !realms.isEmpty()).ifPresent(realms ->
                this.add(tooltip, Component.translatable("info.mxt.realm"),
                        ComponentUtils.formatList(realms, realm -> DefinitionText.nameOrId(MxtResourceKeys.REALM_STAGE, realm))));
    }

    private void add(ITooltip tooltip, Component label, Component value) {
        tooltip.add(Component.translatable("jade.mxt.cultivator_info.entry", label, value), this.getUid());
    }

    @Override
    public @NonNull Identifier getUid() {
        return CultivatorDataProvider.ID;
    }
}
