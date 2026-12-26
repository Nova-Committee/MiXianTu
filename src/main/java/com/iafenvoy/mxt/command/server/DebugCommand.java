package com.iafenvoy.mxt.command.server;

import com.iafenvoy.mxt.data.talisman.type.EmptyTalismanType;
import com.iafenvoy.mxt.registry.MxtDatapackRegistries;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.util.ProfilerSubscriptions;
import com.iafenvoy.saturn.data.ability.type.ActiveAbilityType;
import com.iafenvoy.saturn.data.action.NoOpAction;
import com.iafenvoy.saturn.profiling.Profiler;
import com.iafenvoy.saturn.profiling.ProfilerSource;
import com.iafenvoy.saturn.profiling.ProfilerWindowSnapshot;
import com.iafenvoy.saturn.profiling.ServerProfiling;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.matcher.builtin.ItemEntry;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.Item;

import java.util.*;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class DebugCommand {
    private DebugCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return literal("debug").requires(source -> ProfilerSubscriptions.mayView(source.permissions()))
                .then(literal("datapack").executes(ctx -> datapack(ctx.getSource())))
                .then(literal("gui").executes(ctx -> ProfilerSubscriptions.open(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                .then(literal("on").executes(ctx -> toggle(ctx.getSource(), true)))
                .then(literal("off").executes(ctx -> toggle(ctx.getSource(), false)))
                .then(literal("status").executes(ctx -> status(ctx.getSource(), ""))
                        .then(argument("sources", StringArgumentType.greedyString())
                                .suggests((_, builder) -> {
                                    String remaining = builder.getRemaining();
                                    int offset = remaining.lastIndexOf(' ') + 1;
                                    return SharedSuggestionProvider.suggest(ProfilerSource.all().stream().map(ProfilerSource::id),
                                            builder.createOffset(builder.getStart() + offset));
                                })
                                .executes(ctx -> status(ctx.getSource(), StringArgumentType.getString(ctx, "sources")))));
    }

    private static int datapack(CommandSourceStack source) {
        RegistryAccess.Frozen access = source.getServer().registryAccess();
        List<String> findings = new ArrayList<>();
        ResourceManager packs = source.getServer().getResourceManager();
        MxtDatapackRegistries.holders(access, MxtResourceKeys.TALISMAN)
                .filter(holder -> holder.value().type() instanceof EmptyTalismanType)
                .forEach(holder -> findings.add(finding(packs, "INFO", "mxt:talisman", HolderHelper.id(holder), "$.type mxt:empty")));
        access.lookupOrThrow(SaturnResourceKeys.ABILITY).listElements()
                .filter(holder -> holder.value().type() instanceof ActiveAbilityType active && active.entityAction() == NoOpAction.INSTANCE && active.biEntityAction() == NoOpAction.INSTANCE)
                .forEach(holder -> findings.add(finding(packs, "WARN", "saturn:ability", HolderHelper.id(holder), "$.entity_action, $.bi_entity_action")));
        Map<Item, Identifier> artifactUses = new HashMap<>();
        MxtDatapackRegistries.holders(access, MxtResourceKeys.ARTIFACT)
                .filter(holder -> holder.value().useAction() != NoOpAction.INSTANCE)
                .forEach(holder -> holder.value().items().forEach(entry -> {
                    if (entry instanceof ItemEntry(Item item)) artifactUses.putIfAbsent(item, HolderHelper.id(holder));
                }));
        MxtDatapackRegistries.holders(access, MxtResourceKeys.WEAPON_BINDING)
                .filter(holder -> holder.value().useAction() != NoOpAction.INSTANCE)
                .forEach(holder -> holder.value().entries().forEach(entry -> {
                    if (entry instanceof ItemEntry(Item item) && artifactUses.containsKey(item))
                        findings.add(finding(packs, "WARN", "mxt:weapon_binding", HolderHelper.id(holder), "$.use_action overlaps mxt:artifact " + artifactUses.get(item)));
                }));
        findings.stream().sorted().forEach(finding -> source.sendSuccess(() -> Component.literal(finding), false));
        source.sendSuccess(() -> Component.translatable("command.mxt.debug.datapack", findings.size()), false);
        return findings.size();
    }

    private static String finding(ResourceManager packs, String severity, String registry, Identifier id, String field) {
        Identifier file = Identifier.fromNamespaceAndPath(id.getNamespace(), registry.replace(':', '/') + "/" + id.getPath() + ".json");
        String pack = packs.getResource(file).map(Resource::sourcePackId).orElse("?");
        return severity + " [" + pack + "] " + registry + " " + id + " " + field;
    }

    private static int toggle(CommandSourceStack source, boolean enabled) {
        if (!ServerProfiling.setEnabled(source.getServer(), enabled)) {
            source.sendFailure(Component.translatable("command.mxt.debug.unavailable"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(enabled ? "command.mxt.debug.enabled" : "command.mxt.debug.disabled"), true);
        return 1;
    }

    private static int status(CommandSourceStack source, String arguments) {
        LinkedHashSet<ProfilerSource> selected = new LinkedHashSet<>();
        if (arguments.isBlank()) selected.addAll(ProfilerSource.all());
        else for (String id : arguments.strip().split("\\s+")) {
            ProfilerSource match = ProfilerSource.all().stream().filter(value -> value.id().equals(id)).findFirst().orElse(null);
            if (match == null) {
                source.sendFailure(Component.translatable("command.mxt.debug.unknown_source", id));
                return 0;
            }
            selected.add(match);
        }
        if (!ServerProfiling.enabled(source.getServer())) {
            source.sendFailure(Component.translatable("command.mxt.debug.disabled"));
            return 0;
        }
        List<ProfilerSource> sources = List.copyOf(selected);
        ServerProfiling.snapshot(source.getServer()).thenAccept(snapshot ->
                source.getServer().execute(() -> show(source, sources, snapshot)));
        return sources.size();
    }

    private static void show(CommandSourceStack source, List<ProfilerSource> selected, ProfilerWindowSnapshot snapshot) {
        if (!ProfilerSubscriptions.mayView(source.permissions())) return;
        if (source.getEntity() instanceof ServerPlayer player && (!ProfilerSubscriptions.mayView(player.permissions())
                || source.getServer().getPlayerList().getPlayer(player.getUUID()) != player)) return;
        if (snapshot.producers().isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.mxt.debug.no_data"), false);
            return;
        }
        source.sendSuccess(() -> Component.translatable("command.mxt.debug.header", number(Profiler.WINDOW_TICKS), discarded(snapshot.droppedBatches())), false);
        for (ProfilerWindowSnapshot.Producer producer : snapshot.producers()) {
            source.sendSuccess(() -> Component.translatable("command.mxt.debug.producer", producer.name(), number(producer.sampleCount()),
                    discarded(producer.discardedSpans())), false);
            for (ProfilerSource selectedSource : selected) {
                ProfilerSource registered = producer.sources().stream()
                        .filter(value -> value.id().equals(selectedSource.id())).findFirst().orElse(null);
                if (registered == null) continue;
                ProfilerWindowSnapshot.Statistics stats = producer.statistics(registered);
                source.sendSuccess(() -> Component.translatable("command.mxt.debug.source", selectedSource.id(),
                        millis(stats.minNanos()), millis(stats.averageNanos()), millis(stats.maxNanos()),
                        millis(stats.medianNanos()), millis(stats.p95Nanos()), millis(stats.p99Nanos()), number(stats.hits()), number(stats.samples())), false);
            }
        }
    }

    private static Component millis(double nanos) {
        return Component.literal(String.format(Locale.ROOT, "%.3f", nanos / 1_000_000.0D))
                .withStyle(nanos >= 50_000_000D ? ChatFormatting.RED : nanos >= 10_000_000D ? ChatFormatting.YELLOW : ChatFormatting.GREEN);
    }

    private static Component number(long value) {
        return Component.literal(Long.toString(value)).withStyle(ChatFormatting.AQUA);
    }

    private static Component discarded(long value) {
        return Component.literal(Long.toString(value)).withStyle(value == 0L ? ChatFormatting.GREEN : ChatFormatting.RED);
    }
}
