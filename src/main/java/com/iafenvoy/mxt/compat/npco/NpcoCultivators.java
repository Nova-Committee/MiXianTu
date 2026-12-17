package com.iafenvoy.mxt.compat.npco;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.attachment.NpcAttachment;
import com.iafenvoy.mxt.attachment.SpiritIdentityAttachment;
import com.iafenvoy.mxt.attachment.TechniqueAttachment;
import com.iafenvoy.mxt.data.npc.NpcProfile;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.npc.NpcService;
import com.iafenvoy.npc.entity.NpcEntity;
import com.iafenvoy.npc.runtime.NpcRuntime;
import com.iafenvoy.npc.state.InstanceExtensions;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.Optional;

final class NpcoCultivators {
    private NpcoCultivators() {
    }

    static void register() {
        InstanceExtensions.register(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "cultivator"), State.CODEC, new InstanceExtensions.Lifecycle<>() {
            @Override
            public void restore(NpcEntity npc, Optional<State> saved) {
                saved.ifPresent(state -> state.restore(npc));
            }

            @Override
            public Optional<State> capture(NpcEntity npc) {
                return npc.getExistingData(MxtAttachments.NPC).filter(NpcAttachment::initialized)
                        .map(profile -> new State(profile, npc.getExistingData(MxtAttachments.SPIRIT_IDENTITY),
                                npc.getExistingData(MxtAttachments.CULTIVATION),
                                npc.getExistingData(MxtAttachments.TECHNIQUE),
                                npc.getExistingData(SaturnAttachments.RESOURCE_HOLDER),
                                npc.getExistingData(SaturnAttachments.ABILITY_HOLDER)));
            }
        });
    }

    static boolean matches(Entity entity) {
        return entity instanceof NpcEntity;
    }

    static void initialize(ServerLevel level, Entity entity, Holder<NpcProfile> profile) {
        if (!(entity instanceof NpcEntity npc)) return;
        NpcRuntime runtime = NpcRuntime.get(level.getServer());
        if (runtime == null || runtime.body(npc.instanceKey()) != npc) return;
        if (NpcService.bindExternalSpawn(level, npc, profile, npc.getRandom().nextLong()))
            NpcService.initializeAfterSpawn(level, npc);
    }

    private record State(NpcAttachment profile, Optional<SpiritIdentityAttachment> identity,
                         Optional<CultivationAttachment> cultivation,
                         Optional<TechniqueAttachment> techniques, Optional<ResourceHolderAttachment> resources,
                         Optional<AbilityAttachment> abilities) {
        private static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
                NpcAttachment.CODEC.codec().fieldOf("npc").forGetter(State::profile),
                SpiritIdentityAttachment.CODEC.codec().optionalFieldOf("identity").forGetter(State::identity),
                CultivationAttachment.CODEC.codec().optionalFieldOf("cultivation").forGetter(State::cultivation),
                TechniqueAttachment.CODEC.codec().optionalFieldOf("techniques").forGetter(State::techniques),
                ResourceHolderAttachment.CODEC.codec().optionalFieldOf("resources").forGetter(State::resources),
                AbilityAttachment.CODEC.codec().optionalFieldOf("abilities").forGetter(State::abilities)
        ).apply(i, State::new));

        private void restore(NpcEntity npc) {
            npc.setData(MxtAttachments.NPC, this.profile);
            this.identity.ifPresent(value -> npc.setData(MxtAttachments.SPIRIT_IDENTITY, value));
            this.cultivation.ifPresent(value -> npc.setData(MxtAttachments.CULTIVATION, value));
            this.techniques.ifPresent(value -> npc.setData(MxtAttachments.TECHNIQUE, value));
            this.resources.ifPresent(value -> npc.setData(SaturnAttachments.RESOURCE_HOLDER, value));
            this.abilities.ifPresent(value -> npc.setData(SaturnAttachments.ABILITY_HOLDER, value));
        }
    }
}
