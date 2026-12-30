package com.iafenvoy.mxt.registry;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.data.ability.type.MountAbilityType;
import com.iafenvoy.mxt.entity.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredRegister.Entities;

@EventBusSubscriber
public final class MxtEntityTypes {
    public static final Entities REGISTRY = DeferredRegister.createEntities(MiXianTu.MOD_ID);
    // These values are only what a mount with no readable definition falls back to. A real one takes its box, its ride
    // height, its seat count and its pose from the `mxt:mount` entry the vehicle carries, on both sides.
    public static final DeferredHolder<EntityType<?>, EntityType<FlyingSwordEntity>> FLYING_SWORD = REGISTRY.registerEntityType("flying_sword", FlyingSwordEntity::new, MobCategory.MISC, b -> b.noLootTable().sized((float) MountAbilityType.DEFAULT_WIDTH, (float) MountAbilityType.DEFAULT_HEIGHT).passengerAttachments((float) MountAbilityType.DEFAULT_SEAT_HEIGHT).clientTrackingRange(10).updateInterval(1));
    public static final DeferredHolder<EntityType<?>, EntityType<OfflineCultivatorEntity>> OFFLINE_CULTIVATOR = REGISTRY.registerEntityType("offline_cultivator", OfflineCultivatorEntity::new, MobCategory.MISC, b -> b.noSave().noSummon().noLootTable().sized(0.6F, 1.375F).clientTrackingRange(10).updateInterval(2));
    public static final DeferredHolder<EntityType<?>, EntityType<SoulEntity>> SOUL = REGISTRY.registerEntityType("soul", SoulEntity::new, MobCategory.MISC, b -> b.noLootTable().sized(0.3F, 0.5F).clientTrackingRange(8).updateInterval(20));
    public static final DeferredHolder<EntityType<?>, EntityType<SpiritBurstEntity>> SPIRIT_BURST = REGISTRY.registerEntityType("spirit_burst", SpiritBurstEntity::new, MobCategory.MISC, b -> b.noLootTable().sized(0.0F, 0.0F).clientTrackingRange(8).updateInterval(1));
    public static final DeferredHolder<EntityType<?>, EntityType<ColoredLightningBolt>> COLORED_LIGHTNING = REGISTRY.registerEntityType("colored_lightning", ColoredLightningBolt::new, MobCategory.MISC, b -> b.noLootTable().noSave().sized(0.0F, 0.0F).clientTrackingRange(16).updateInterval(Integer.MAX_VALUE));
    public static final DeferredHolder<EntityType<?>, EntityType<SwordAuraEntity>> SWORD_AURA = REGISTRY.registerEntityType("sword_aura", SwordAuraEntity::new, MobCategory.MISC, b -> b.noLootTable().sized(0.2F, 0.2F).clientTrackingRange(32).updateInterval(1));
    public static final DeferredHolder<EntityType<?>, EntityType<MeteorEntity>> METEOR = REGISTRY.registerEntityType("meteor", MeteorEntity::new, MobCategory.MISC, b -> b.noLootTable().fireImmune().sized(0.2F, 0.2F).clientTrackingRange(32).updateInterval(1));
    public static final DeferredHolder<EntityType<?>, EntityType<StormCloudEntity>> STORM_CLOUD = REGISTRY.registerEntityType("storm_cloud", StormCloudEntity::new, MobCategory.MISC, b -> b.noLootTable().fireImmune().sized(0.0F, 0.0F).clientTrackingRange(StormCloudEntity.TRACKING_CHUNKS).updateInterval(2));
    public static final DeferredHolder<EntityType<?>, EntityType<TalismanProjectileEntity>> TALISMAN_PROJECTILE = REGISTRY.registerEntityType("talisman_projectile", TalismanProjectileEntity::new, MobCategory.MISC, b -> b.noLootTable().sized(0.25F, 0.25F).clientTrackingRange(8).updateInterval(1));

    @SubscribeEvent
    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(OFFLINE_CULTIVATOR.get(), Player.createAttributes().build());
    }
}
