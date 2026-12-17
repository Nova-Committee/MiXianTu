package com.iafenvoy.mxt.command.server;

import com.iafenvoy.mxt.attachment.NpcAttachment;
import com.iafenvoy.mxt.command.ServerCommandManager;
import com.iafenvoy.mxt.data.cultivation.Cultivation;
import com.iafenvoy.mxt.data.npc.NpcAppearance;
import com.iafenvoy.mxt.data.npc.NpcProfile;
import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtEntityTypes;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.npc.NpcActivities;
import com.iafenvoy.mxt.runtime.npc.NpcInteractions;
import com.iafenvoy.mxt.runtime.npc.NpcService;
import com.iafenvoy.mxt.runtime.world.AuraService;
import com.iafenvoy.saturn.util.DefinitionText;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.stream.Collectors;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class NpcCommand {
    private NpcCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build(CommandBuildContext context) {
        return literal("npc")
                .then(literal("spawn").requires(ServerCommandManager::mayChange)
                        .executes(c -> spawn(c.getSource(), null))
                        .then(argument("profile", ResourceArgument.resource(context, MxtResourceKeys.NPC_PROFILE))
                                .executes(c -> spawn(c.getSource(), ResourceArgument.getResource(c, "profile", MxtResourceKeys.NPC_PROFILE)))))
                .then(literal("bind").requires(ServerCommandManager::mayChange).then(argument("target", EntityArgument.entity())
                        .then(argument("profile", ResourceArgument.resource(context, MxtResourceKeys.NPC_PROFILE))
                                .executes(c -> {
                                    CommandSourceStack source = c.getSource();
                                    Entity target = EntityArgument.getEntity(c, "target");
                                    Holder.Reference<NpcProfile> holder = ResourceArgument.getResource(c, "profile", MxtResourceKeys.NPC_PROFILE);
                                    if (!(target instanceof Mob mob) || !NpcService.bind(source.getLevel(), mob, holder, mob.getRandom().nextLong()))
                                        return fail(source);
                                    return inspect(source, mob);
                                }))))
                .then(literal("inspect").requires(ServerCommandManager::mayChange).then(argument("target", EntityArgument.entity())
                        .executes(c -> inspect(c.getSource(), EntityArgument.getEntity(c, "target")))))
                .then(literal("cultivate").requires(ServerCommandManager::mayChange).then(argument("target", EntityArgument.entity())
                        .then(argument("method", ResourceArgument.resource(context, MxtResourceKeys.CULTIVATION))
                                .executes(c -> {
                                    Entity target = EntityArgument.getEntity(c, "target");
                                    Holder<Cultivation> method = ResourceArgument.getResource(c, "method", MxtResourceKeys.CULTIVATION);
                                    if (!(target instanceof CultivatorEntity npc) || !NpcService.startCultivation(npc, method))
                                        return fail(c.getSource());
                                    return inspect(c.getSource(), npc);
                                }))))
                .then(literal("stand").requires(ServerCommandManager::mayChange).then(argument("target", EntityArgument.entity())
                        .executes(c -> {
                            if (!(EntityArgument.getEntity(c, "target") instanceof CultivatorEntity npc)
                                    || !NpcActivities.stopCultivating(npc)) return fail(c.getSource());
                            return inspect(c.getSource(), npc);
                        })))
                .then(literal("point").requires(ServerCommandManager::mayChange).then(argument("target", EntityArgument.entity())
                        .then(argument("point_id", IdentifierArgument.id()).then(argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                            CommandSourceStack source = c.getSource();
                            Entity target = EntityArgument.getEntity(c, "target");
                            BlockPos pos = BlockPosArgument.getBlockPos(c, "pos");
                            if (!(target instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)
                                    || !NpcService.setPoint(level, mob, IdentifierArgument.getId(c, "point_id"), GlobalPos.of(source.getLevel().dimension(), pos)))
                                return fail(source);
                            source.sendSuccess(() -> Component.translatable("command.mxt.npc.point", pos.toShortString()), true);
                            return 1;
                        })))))
                .then(literal("reroll").requires(ServerCommandManager::mayChange).then(argument("target", EntityArgument.entity())
                        .executes(c -> {
                            if (!(EntityArgument.getEntity(c, "target") instanceof CultivatorEntity npc))
                                return fail(c.getSource());
                            NpcService.reroll(c.getSource().getLevel(), npc, npc.getRandom().nextLong());
                            return inspect(c.getSource(), npc);
                        })))
                .then(literal("teach").then(argument("session", LongArgumentType.longArg(0)).then(argument("technique", IdentifierArgument.id())
                        .executes(c -> NpcInteractions.teach(c.getSource().getPlayerOrException(), LongArgumentType.getLong(c, "session"),
                                IdentifierArgument.getId(c, "technique")) ? 1 : 0))))
                .then(literal("favor").requires(ServerCommandManager::mayChange).then(argument("target", EntityArgument.entity())
                        .then(argument("player", EntityArgument.player()).then(argument("value", IntegerArgumentType.integer(-100, 100))
                                .executes(c -> {
                                    Entity target = EntityArgument.getEntity(c, "target");
                                    NpcAttachment data = attached(target);
                                    ServerPlayer player = EntityArgument.getPlayer(c, "player");
                                    int value = IntegerArgumentType.getInteger(c, "value");
                                    if (data == null || !data.setFavor(player.getUUID(), value))
                                        return fail(c.getSource());
                                    c.getSource().sendSuccess(() -> Component.translatable("command.mxt.npc.favor",
                                            target.getDisplayName(), player.getDisplayName(), value), true);
                                    return 1;
                                })))))
                .then(literal("unbind").requires(ServerCommandManager::mayChange).then(argument("target", EntityArgument.entity())
                        .executes(c -> {
                            Entity target = EntityArgument.getEntity(c, "target");
                            NpcAttachment data = attached(target);
                            if (!(target instanceof Mob mob) || data == null || data.profile() == null)
                                return fail(c.getSource());
                            data.unbind();
                            NpcActivities.untrack(c.getSource().getLevel(), mob);
                            if (mob instanceof CultivatorEntity) NpcActivities.track(c.getSource().getLevel(), mob);
                            return inspect(c.getSource(), mob);
                        })));
    }

    private static int spawn(CommandSourceStack source, @Nullable Holder<NpcProfile> profile) {
        ServerLevel level = source.getLevel();
        Vec3 position = source.getPosition();
        BlockPos block = BlockPos.containing(position);
        if (level.isOutsideBuildHeight(block) || !level.getWorldBorder().isWithinBounds(block)
                || AuraService.loadedChunk(level, SectionPos.blockToSectionCoord(block.getX()), SectionPos.blockToSectionCoord(block.getZ())) == null)
            return fail(source);
        CultivatorEntity npc = MxtEntityTypes.CULTIVATOR.get().create(level, EntitySpawnReason.COMMAND);
        if (npc == null) return fail(source);
        npc.setPos(position);
        if (!level.noCollision(npc) || profile != null && !NpcService.bindForSpawn(level, npc, profile, npc.getRandom().nextLong()))
            return fail(source);
        if (!level.addFreshEntity(npc)) return fail(source);
        return inspect(source, npc);
    }

    private static @Nullable NpcAttachment attached(Entity target) {
        return target instanceof Mob ? target.getExistingData(MxtAttachments.NPC).orElse(null) : null;
    }

    private static int inspect(CommandSourceStack source, Entity target) {
        NpcAttachment data = attached(target);
        if (data == null) return fail(source);
        Holder<NpcProfile> profile = NpcService.profile(source.getLevel(), data);
        Component name = profile == null ? Component.literal(data.profile() == null ? "—" : data.profile().toString()) : DefinitionText.nameOrId(profile);
        NpcAppearance look = data.appearance();
        source.sendSuccess(() -> Component.translatable("command.mxt.npc.inspect", target.getDisplayName(), name,
                look.slim() ? "slim" : "wide", look.outfit().map(Identifier::toString).orElse("—"), data.seed()), false);
        if (profile != null)
            NpcService.roleGroups(profile.value(), data).entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(group -> {
                String roles = group.getValue().stream().map(Identifier::toString).collect(Collectors.joining(", "));
                source.sendSuccess(() -> Component.translatable("command.mxt.npc.roles", group.getKey().toString(), roles), false);
            });
        return 1;
    }

    private static int fail(CommandSourceStack source) {
        source.sendFailure(Component.translatable("command.mxt.npc.failed"));
        return 0;
    }
}
