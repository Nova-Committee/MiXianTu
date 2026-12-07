package com.iafenvoy.mxt.compat.jade;

import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.item.block.DisplayStandBlock;
import com.iafenvoy.mxt.item.block.SpiritCraftingTableBlock;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Jade pairs each server-data provider with its separate client component by UID.
 */
@WailaPlugin
public final class MxtJadePlugin implements IWailaPlugin {
    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(SpiritCraftingTableDataProvider.INSTANCE, SpiritCraftingTableBlock.class);
        // On Block.class with a guard inside: Jade registers against a block class and offers no interface or
        // predicate overload, and a herb block is a data pack's choice, not a type this mod can name.
        registration.registerBlockDataProvider(SpiritHerbDataProvider.INSTANCE, Block.class);
        registration.registerBlockDataProvider(HeatSourceDataProvider.INSTANCE, Block.class);
        registration.registerEntityDataProvider(CultivatorDataProvider.INSTANCE, CultivatorEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(BlockAuraComponentProvider.INSTANCE, Block.class);
        registration.registerBlockComponent(DisplayStandComponentProvider.INSTANCE, DisplayStandBlock.class);
        registration.registerBlockComponent(SpiritCraftingTableComponentProvider.INSTANCE, SpiritCraftingTableBlock.class);
        registration.registerBlockComponent(SpiritHerbComponentProvider.INSTANCE, Block.class);
        registration.registerBlockComponent(HeatSourceComponentProvider.INSTANCE, Block.class);
        registration.registerEntityComponent(EntityResourceBarComponentProvider.INSTANCE, LivingEntity.class);
        registration.registerEntityComponent(CultivatorComponentProvider.INSTANCE, CultivatorEntity.class);
    }
}
