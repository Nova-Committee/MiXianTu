package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.attachment.MinorStageAttachment;
import com.iafenvoy.mxt.entity.OfflineCultivatorEntity;
import com.iafenvoy.mxt.event.OfflineCultivationEvent;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;

record OfflineCultivationContext(List<AttributeInstance.Packed> attributes, AbilityAttachment abilities,
                                 MinorStageAttachment stages, CompoundTag extensions) {
    static final Codec<OfflineCultivationContext> CODEC = RecordCodecBuilder.create(i -> i.group(
            AttributeInstance.Packed.CODEC.listOf().fieldOf("attributes").forGetter(OfflineCultivationContext::attributes),
            AbilityAttachment.CODEC.fieldOf("abilities").forGetter(OfflineCultivationContext::abilities),
            MinorStageAttachment.CODEC.fieldOf("stages").forGetter(OfflineCultivationContext::stages),
            CompoundTag.CODEC.fieldOf("extensions").forGetter(OfflineCultivationContext::extensions)
    ).apply(i, OfflineCultivationContext::new));

    static OfflineCultivationContext capture(LivingEntity player, CompoundTag extensions) {
        MinorStageAttachment stages = new MinorStageAttachment();
        player.getData(MxtAttachments.MINOR_STAGES).minorStageRecords().forEach(stages::raiseMinorStageRecord);
        AbilityAttachment abilities = player.getData(SaturnAttachments.ABILITY_HOLDER).copy();
        abilities.setChannelledAbility(null);
        // Equipment contributes modifiers, never a second spendable inventory.
        List<AttributeInstance.Packed> attributes = player.getAttributes().pack().stream().map(a -> new AttributeInstance.Packed(
                a.attribute(), a.baseValue(), List.copyOf(player.getAttribute(a.attribute()).getModifiers()))).toList();
        return new OfflineCultivationContext(attributes, abilities, stages, extensions);
    }

    void apply(OfflineCultivatorEntity body) {
        body.getAttributes().apply(this.attributes);
        body.setData(SaturnAttachments.ABILITY_HOLDER, this.abilities);
        body.setData(MxtAttachments.MINOR_STAGES, this.stages);
    }

    void restore(OfflineCultivatorEntity body) {
        this.apply(body);
        NeoForge.EVENT_BUS.post(new OfflineCultivationEvent.Restore(new Cultivator(body, this.extensions)));
    }
}
