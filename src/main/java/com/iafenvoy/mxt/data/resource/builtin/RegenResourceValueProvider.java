package com.iafenvoy.mxt.data.resource.builtin;

import com.iafenvoy.mxt.registry.cache.MxtRegistryCaches;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.resource.Resource;
import com.iafenvoy.saturn.data.resource.ResourceValueProvider;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;

public enum RegenResourceValueProvider implements ResourceValueProvider {
    INSTANCE;

    public static final MapCodec<RegenResourceValueProvider> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public double resolve(ResourceHolderAttachment holder, Holder<Resource> resource, FormulaContext context) {
        return MxtRegistryCaches.RESOURCE_AURA.get(resource).map(Holder::value).map(aura -> aura.regen().evaluate(context)).orElse(0.0D);
    }

    @Override
    public MapCodec<RegenResourceValueProvider> codec() {
        return CODEC;
    }
}
