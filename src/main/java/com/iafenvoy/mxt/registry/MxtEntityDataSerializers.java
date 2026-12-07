package com.iafenvoy.mxt.registry;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.data.StormCloudOptions;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.npc.NpcAppearance;
import com.iafenvoy.mxt.data.talisman.Talisman;
import com.iafenvoy.mxt.runtime.world.SoulAppearance;
import net.minecraft.core.Holder;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.List;
import java.util.Optional;

/**
 * Entity data serializers this mod adds. They must go through {@link NeoForgeRegistries#ENTITY_DATA_SERIALIZERS}
 * (the vanilla registry refuses outside callers, which would let client and server disagree about the wire ids),
 * and the one instance built here is what an entity's accessor and the registry entry both use.
 */
public final class MxtEntityDataSerializers {
    public static final DeferredRegister<EntityDataSerializer<?>> REGISTRY = DeferredRegister.create(NeoForgeRegistries.ENTITY_DATA_SERIALIZERS, MiXianTu.MOD_ID);

    public static final DeferredHolder<EntityDataSerializer<?>, EntityDataSerializer<Double>> DOUBLE = REGISTRY.register("double", () -> EntityDataSerializer.forValueType(ByteBufCodecs.DOUBLE));
    public static final DeferredHolder<EntityDataSerializer<?>, EntityDataSerializer<NpcAppearance>> NPC_APPEARANCE =
            REGISTRY.register("npc_appearance", () -> EntityDataSerializer.forValueType(NpcAppearance.STREAM_CODEC));
    public static final DeferredHolder<EntityDataSerializer<?>, EntityDataSerializer<List<Integer>>> COLOR_LIST = REGISTRY.register("color_list", () -> EntityDataSerializer.forValueType(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list())));
    public static final DeferredHolder<EntityDataSerializer<?>, EntityDataSerializer<Optional<Holder<Aura>>>> AURA = REGISTRY.register("aura", () -> EntityDataSerializer.forValueType(ByteBufCodecs.optional(Aura.STREAM_CODEC)));
    public static final DeferredHolder<EntityDataSerializer<?>, EntityDataSerializer<Optional<Holder<Talisman>>>> TALISMAN = REGISTRY.register("talisman", () -> EntityDataSerializer.forValueType(ByteBufCodecs.optional(Talisman.STREAM_CODEC)));
    public static final DeferredHolder<EntityDataSerializer<?>, EntityDataSerializer<Optional<SoulAppearance>>> SOUL_APPEARANCE = REGISTRY.register("soul_appearance", () -> EntityDataSerializer.forValueType(ByteBufCodecs.optional(SoulAppearance.STREAM_CODEC)));
    public static final DeferredHolder<EntityDataSerializer<?>, EntityDataSerializer<StormCloudOptions>> STORM_CLOUD_OPTIONS = REGISTRY.register("storm_cloud_options", () -> EntityDataSerializer.forValueType(StormCloudOptions.STREAM_CODEC));
}
