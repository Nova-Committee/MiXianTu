package com.iafenvoy.mxt.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;

public final class MxtRenderTypes {
    private static final RenderType SWORD_BLADE = RenderType.create("mxt_sword_blade", RenderSetup.builder(MxtRenderPipelines.SWORD_BLADE).createRenderSetup());
    private static final RenderType RIFT_FALLBACK = RenderType.create("mxt_rift_fallback", RenderSetup.builder(MxtRenderPipelines.RIFT_FALLBACK).createRenderSetup());
    private static final RenderType ENERGY_SHIELD = RenderType.create("mxt_energy_shield", RenderSetup.builder(MxtRenderPipelines.SHIELD)
            .setOutputTarget(new OutputTarget("mxt_shield_terrain", () -> Minecraft.getInstance().levelRenderer.getTranslucentTarget())).sortOnUpload().createRenderSetup());

    private MxtRenderTypes() {
    }

    public static RenderType swordBlade() {
        return SWORD_BLADE;
    }

    public static RenderType riftFallback() {
        return RIFT_FALLBACK;
    }

    public static RenderType energyShield() {
        return ENERGY_SHIELD;
    }

}
