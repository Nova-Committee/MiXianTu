package com.iafenvoy.mxt.testmod;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.attachment.ShieldAttachment;
import com.iafenvoy.mxt.attachment.ShieldAttachment.Field;
import com.iafenvoy.mxt.command.ServerCommandManager;
import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.shield.ShieldService;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

final class ShieldTestCommand {
    private ShieldTestCommand() {
    }

    static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> shield = literal("shield").requires(ServerCommandManager::mayChange)
                .then(literal("clear").executes(c -> clear(c.getSource())));
        for (boolean cracked : List.of(false, true)) {
            shield.then(literal(cracked ? "cracked" : "spawn")
                    .then(argument("shield", ResourceArgument.resource(event.getBuildContext(), MxtResourceKeys.ENERGY_SHIELD))
                            .executes(c -> open(c, cracked, c.getSource().getPosition()))
                            .then(argument("pos", Vec3Argument.vec3()).executes(c -> open(c, cracked, Vec3Argument.getVec3(c, "pos"))))));
        }
        event.getDispatcher().register(literal(MiXianTu.MOD_ID).then(literal("test").then(shield)));
    }

    private static int open(CommandContext<CommandSourceStack> context, boolean cracked, Vec3 origin) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        Holder.Reference<EnergyShield> shield = ResourceArgument.getResource(context, "shield", MxtResourceKeys.ENERGY_SHIELD);
        EnergyShield definition = shield.value();
        if (cracked && (!definition.cracks() || definition.durability() < 2)) {
            source.sendFailure(Component.translatable("commands.mxt_test.shield.no_cracks"));
            return 0;
        }
        if (!ShieldService.open(player, origin, shield)) return 0;
        if (cracked) {
            ShieldAttachment data = player.level().getData(MxtAttachments.ENERGY_SHIELDS);
            List<Field> fields = new ArrayList<>(data.fields());
            Field f = fields.removeLast();
            fields.add(new Field(f.id(), f.owner(), f.shield(), f.origin(), f.expires(), Math.max(1, definition.durability() / 4)));
            data.setFields(fields);
            player.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
        source.sendSuccess(() -> Component.translatable("commands.mxt_test.shield.open", shield.key().identifier().toString(),
                Double.toString(definition.radius())), false);
        return 1;
    }

    private static int clear(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ShieldAttachment data = player.level().getData(MxtAttachments.ENERGY_SHIELDS);
        List<Field> fields = new ArrayList<>(data.fields());
        fields.removeIf(f -> f.owner().equals(player.getUUID()) && f.shield().unwrapKey()
                .filter(key -> key.identifier().getNamespace().equals(MxtTestMod.MOD_ID)).isPresent());
        int count = data.fields().size() - fields.size();
        if (count > 0) {
            data.setFields(fields);
            player.level().syncData(MxtAttachments.ENERGY_SHIELDS);
        }
        source.sendSuccess(() -> Component.translatable("commands.mxt_test.shield.clear", count), false);
        return count;
    }
}
