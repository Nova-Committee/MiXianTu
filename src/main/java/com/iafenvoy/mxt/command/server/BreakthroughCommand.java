package com.iafenvoy.mxt.command.server;

import com.iafenvoy.mxt.command.ServerCommandManager;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.cultivation.CultivationService;
import com.iafenvoy.saturn.data.cost.CostDisplay;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.runtime.resulting.Failure;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.DefinitionText;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.core.Holder.Reference;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class BreakthroughCommand {
    public static LiteralArgumentBuilder<CommandSourceStack> build(CommandBuildContext context) {
        return literal("breakthrough")
                .requires(ServerCommandManager::mayChange)
                .then(literal("preview").then(argument("aura", ResourceArgument.resource(context, MxtResourceKeys.AURA))
                        .executes(ctx -> preview(ctx.getSource(), ResourceArgument.getResource(ctx, "aura", MxtResourceKeys.AURA)))))
                .then(argument("aura", ResourceArgument.resource(context, MxtResourceKeys.AURA))
                        .executes(ctx -> attemptBreakthrough(ctx.getSource(), ResourceArgument.getResource(ctx, "aura", MxtResourceKeys.AURA))));
    }

    private static int preview(CommandSourceStack source, Reference<Aura> aura) {
        ServerPlayer player = source.getPlayer();
        if (player == null) return 0;
        CultivationService.BreakthroughPreview view = CultivationService.preview(player, aura, FormulaContext.of(player));
        source.sendSuccess(() -> Component.translatable("command.mxt.breakthrough.preview",
                value(view.currentRealm()), value(view.nextRealm()), value(view.progress()), value(view.requiredProgress()),
                value(view.maximumProgress()), value(view.minorStage())), false);
        for (CostDisplay cost : view.costs()) {
            cost.descriptions().forEach(description -> source.sendSuccess(() -> description, false));
            cost.items().forEach(item -> source.sendSuccess(() -> Component.translatable("command.mxt.breakthrough.preview.cost", item.item().create().getHoverName(), item.amount()), false));
        }
        source.sendSuccess(() -> view.failure().map(Failure::message).orElseGet(() -> Component.translatable("command.mxt.breakthrough.preview.ready")), false);
        return 1;
    }

    private static Component value(Object value) {
        return value == null ? Component.literal("—") : Component.literal(value.toString());
    }

    private static int attemptBreakthrough(CommandSourceStack source, Reference<Aura> aura) {
        ServerPlayer player = source.getPlayer();
        if (player == null) return 0;
        Result<Void> result = CultivationService.attempt(player, player.getData(MxtAttachments.CULTIVATION), player.getData(SaturnAttachments.RESOURCE_HOLDER), aura, FormulaContext.of(player), () -> true);
        if (result instanceof Result.FailureResult<Void>(Failure failure1)) {
            source.sendFailure(Component.translatable("command.mxt.breakthrough.failed", failure1.message()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("command.mxt.breakthrough.success", DefinitionText.nameOrId(aura)), true);
        return 1;
    }
}
