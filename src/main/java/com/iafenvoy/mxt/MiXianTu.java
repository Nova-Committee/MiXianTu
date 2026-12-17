package com.iafenvoy.mxt;

import com.iafenvoy.jupiter.ConfigManager;
import com.iafenvoy.jupiter.ServerConfigManager.PermissionChecker;
import com.iafenvoy.mxt.compat.CuriosIntegration;
import com.iafenvoy.mxt.compat.npco.NpcoIntegration;
import com.iafenvoy.mxt.config.MxtServerConfig;
import com.iafenvoy.mxt.data.PickerCategories;
import com.iafenvoy.mxt.registry.*;
import com.iafenvoy.mxt.registry.cache.MxtRegistryCaches;
import com.iafenvoy.mxt.runtime.MxtAbilityHooks;
import com.iafenvoy.mxt.runtime.MxtProfilerSources;
import com.iafenvoy.mxt.runtime.wheel.MxtWheelSources;
import com.iafenvoy.saturn.registry.SaturnAliases;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

@Mod(MiXianTu.MOD_ID)
@EventBusSubscriber
public final class MiXianTu {
    public static final String MOD_ID = "mxt";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MiXianTu(IEventBus bus) {
        ConfigManager.getInstance().registerServerConfigHandler(MxtServerConfig.INSTANCE, PermissionChecker.IS_OPERATOR);

        MxtAbilityTypes.REGISTRY.register(bus);
        MxtAttachments.REGISTRY.register(bus);
        MxtAuraMaximums.REGISTRY.register(bus);
        MxtBiEntityActions.REGISTRY.register(bus);
        MxtBiEntityConditions.REGISTRY.register(bus);
        MxtBlockActions.REGISTRY.register(bus);
        MxtBlockConditions.REGISTRY.register(bus);
        MxtBlockEntities.REGISTRY.register(bus);
        MxtBlocks.REGISTRY.register(bus);
        MxtCosts.REGISTRY.register(bus);
        MxtCreativeModeTabs.REGISTRY.register(bus);
        MxtCriteriaTriggers.REGISTRY.register(bus);
        MxtCurseTypes.REGISTRY.register(bus);
        MxtDamageConditions.REGISTRY.register(bus);
        MxtDataComponents.REGISTRY.register(bus);
        MxtDataStorages.REGISTRY.register(bus);
        MxtEntityActions.REGISTRY.register(bus);
        MxtEntityConditions.REGISTRY.register(bus);
        MxtEntityDataSerializers.REGISTRY.register(bus);
        MxtEntityTypes.REGISTRY.register(bus);
        MxtEntityValueGetters.REGISTRY.register(bus);
        MxtFormationActionTypes.REGISTRY.register(bus);
        MxtFormationStrokeTypes.REGISTRY.register(bus);
        MxtFormulaVariables.REGISTRY.register(bus);
        MxtIngredientTypes.REGISTRY.register(bus);
        MxtItemActions.REGISTRY.register(bus);
        MxtItemConditions.REGISTRY.register(bus);
        MxtItemMatchers.REGISTRY.register(bus);
        MxtItems.REGISTRY.register(bus);
        MxtLootConditions.REGISTRY.register(bus);
        MxtLootFunctions.REGISTRY.register(bus);
        MxtMenus.REGISTRY.register(bus);
        MxtMountRenders.REGISTRY.register(bus);
        MxtOpenScreenData.REGISTRY.register(bus);
        MxtParticleTypes.REGISTRY.register(bus);
        MxtRecipeSerializers.REGISTRY.register(bus);
        MxtRecipeTypes.REGISTRY.register(bus);
        MxtResourceBarContexts.REGISTRY.register(bus);
        MxtResourceValueProviders.REGISTRY.register(bus);
        MxtSecretRealmGenerations.REGISTRY.register(bus);
        MxtTalismanTypes.REGISTRY.register(bus);
        MxtTicketTypes.REGISTRY.register(bus);
        MxtTriggers.REGISTRY.register(bus);

        // Old packs and scripts name the built-ins as mxt:<path>; Saturn answers to saturn:<path> and keeps the alias.
        SaturnAliases.add(MOD_ID);
        MxtAbilityHooks.install();
        MxtWheelSources.register();
        MxtServerKeys.register();
        MxtProfilerSources.init();
    }

    @SubscribeEvent
    public static void onInit(FMLCommonSetupEvent event) {
        MxtRegistryCaches.init();
        CuriosIntegration.registerPredicates();
        PickerCategories.register();
        NpcoIntegration.register();
    }

    /**
     * Whether this process may use the doors kept for reproducing something - a self-trade, the verbose formula
     * report, the overflow report of an information panel - and print the diagnostics that only a developer reads,
     * which is what {@link com.iafenvoy.saturn.profiling.LoggerDispatcher} asks. Always on in a development build;
     * on a release server the debug switch opens it, so a player reporting a bug reaches the same doors without a
     * second install.
     */
    public static boolean isDevMode() {
        return !FMLEnvironment.isProduction() || MxtServerConfig.INSTANCE.debug.enabled.getValue();
    }
}
