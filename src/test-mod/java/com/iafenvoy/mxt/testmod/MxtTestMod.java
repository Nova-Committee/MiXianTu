package com.iafenvoy.mxt.testmod;

import com.iafenvoy.mxt.event.CurseRemoveEvent.Post;
import com.iafenvoy.mxt.probe.ProbeTests;
import com.iafenvoy.mxt.registry.MxtCapabilities;
import com.iafenvoy.saturn.util.HolderHelper;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.slf4j.Logger;

/**
 * Development-only mod contributing the mxt_test datapack and client resources; behaviour is checked by
 * playing the scenario, not by a suite that runs on boot.
 */
@Mod(MxtTestMod.MOD_ID)
public final class MxtTestMod {
    public static final String MOD_ID = "mxt_test";
    private static final Logger LOGGER = LogUtils.getLogger();

    public MxtTestMod(IEventBus modBus) {
        MxtTestItems.REGISTRY.register(modBus);
        MxtTestTechniqueItems.REGISTRY.register(modBus);
        MxtTestWeaponItems.REGISTRY.register(modBus);
        HerbTestBlocks.register(modBus);
        MxtTestEntities.REGISTRY.register(modBus);
        PillProbeActions.REGISTRY.register(modBus);
        FormationProbeActions.REGISTRY.register(modBus);
        ProbeMountRenders.REGISTRY.register(modBus);
        modBus.addListener(MxtTestMod::registerAttributes);
        modBus.addListener(MxtTestMod::registerCapabilities);
        modBus.addListener(RegisterEvent.class, ProbeTests::registerFunctions);
        modBus.addListener(RegisterGameTestsEvent.class, ProbeTests::registerTests);
        NeoForge.EVENT_BUS.addListener(ShieldTestCommand::register);
        NeoForge.EVENT_BUS.addListener(MxtTestMod::logCurseRemovals);
        LOGGER.info("Loaded MiXianTu test mod");
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(MxtTestEntities.PROBE_BEAST.get(), ProbeBeast.createAttributes().build());
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlock(MxtCapabilities.BLOCK_AURA, (level, pos, state, entity, context) ->
                        level instanceof ServerLevel server && context != null && context.side() == Direction.WEST
                                ? MxtCapabilities.findBlock(server, pos.below(), null, context.actor()) : null,
                Blocks.TARGET);
    }

    // Nothing in the mod logs a removal by itself, and the reason is the one part no data pack can observe.
    private static void logCurseRemovals(Post event) {
        LOGGER.info("curse removed: {} reason={} stacks={} sources={}", HolderHelper.id(event.getCurse()), event.getReason(), event.getState().stacks(), event.getSources().stream().map(Identifier::toString).sorted().toList());
    }
}
