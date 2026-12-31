package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.attachment.SpiritIdentityAttachment;
import com.iafenvoy.mxt.attachment.TechniqueAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.entity.OfflineCultivatorEntity;
import com.iafenvoy.mxt.runtime.world.AuraResult;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.util.codec.CollectionCodecs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.stream.Stream;

final class OfflineCultivationSavedData extends SavedData {
    static final SavedDataType<OfflineCultivationSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "offline_cultivation"), () -> new OfflineCultivationSavedData(List.of()),
            Session.CODEC.listOf().xmap(OfflineCultivationSavedData::new, data -> Stream.concat(data.sessions.values().stream(), data.pending.values().stream()).toList()));
    final Map<UUID, Session> sessions = new HashMap<>(), pending = new HashMap<>();

    OfflineCultivationSavedData(List<Session> entries) {
        for (Session entry : entries)
            (entry.awaitingSave ? this.pending : this.sessions).put(entry.profile.partialProfile().id(), entry);
    }

    static final class Session {
        static final Codec<Session> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResolvableProfile.CODEC.fieldOf("profile").forGetter(s -> s.profile),
                Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(s -> s.dimension),
                Vec3.CODEC.fieldOf("position").forGetter(s -> s.position),
                CultivationAttachment.CODEC.fieldOf("cultivation").forGetter(s -> s.spirit),
                ResourceHolderAttachment.CODEC.fieldOf("resources").forGetter(s -> s.resources),
                SpiritIdentityAttachment.CODEC.fieldOf("identity").forGetter(s -> s.identity),
                TechniqueAttachment.CODEC.fieldOf("technique").forGetter(s -> s.technique),
                AuraResult.SNAPSHOT_CODEC.fieldOf("environment").forGetter(s -> s.environment),
                CollectionCodecs.map(Aura.CODEC, Codec.DOUBLE).fieldOf("shares").forGetter(s -> s.shares),
                Codec.LONG.fieldOf("ticks").forGetter(s -> s.ticks),
                UUIDUtil.CODEC.optionalFieldOf("receipt").forGetter(s -> Optional.of(s.receipt)),
                OfflineCultivationContext.CODEC.optionalFieldOf("context").forGetter(s -> Optional.ofNullable(s.context)),
                Codec.BOOL.optionalFieldOf("awaiting_save", false).forGetter(s -> s.awaitingSave),
                Codec.BOOL.optionalFieldOf("deferred", false).forGetter(s -> s.deferred)
        ).apply(i, Session::new));
        final ResolvableProfile profile;
        final ResourceKey<Level> dimension;
        final Vec3 position;
        final CultivationAttachment spirit;
        final ResourceHolderAttachment resources;
        final SpiritIdentityAttachment identity;
        final TechniqueAttachment technique;
        AuraResult environment;
        Map<Holder<Aura>, Double> shares;
        long ticks;
        OfflineCultivatorEntity avatar;
        OfflineCultivatorEntity body;
        final UUID receipt;
        final OfflineCultivationContext context;
        boolean deferred;
        Boolean allowed;
        boolean delivered;
        boolean awaitingSave;
        boolean invalid;
        boolean spawned;
        boolean reported;

        Session(ResolvableProfile profile, ResourceKey<Level> dimension, Vec3 position, CultivationAttachment spirit, ResourceHolderAttachment resources, SpiritIdentityAttachment identity, TechniqueAttachment technique, AuraResult environment, Map<Holder<Aura>, Double> shares, long ticks, Optional<UUID> receipt, Optional<OfflineCultivationContext> context, boolean awaitingSave, boolean deferred) {
            this.deferred = deferred;
            this.awaitingSave = awaitingSave;
            this.receipt = receipt.orElseGet(UUID::randomUUID);
            this.context = context.orElse(null);
            this.profile = profile;
            this.dimension = dimension;
            this.position = position;
            this.spirit = spirit;
            this.resources = resources;
            this.identity = identity;
            this.technique = technique;
            this.environment = environment;
            this.shares = shares;
            this.ticks = ticks;
        }
    }
}
