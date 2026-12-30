package com.iafenvoy.mxt.probe;

import com.iafenvoy.mxt.attachment.ElementAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cultivation.Element;
import com.iafenvoy.mxt.data.cultivation.RealmStage;
import com.iafenvoy.mxt.data.formation.FormationIntervals;
import com.iafenvoy.mxt.event.FormationEvent;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.registry.cache.MxtRegistryCaches;
import com.iafenvoy.mxt.registry.cache.RealmChainCache;
import com.iafenvoy.mxt.runtime.ElementReactionService;
import com.iafenvoy.mxt.runtime.formation.FormationInstance;
import com.iafenvoy.mxt.runtime.formation.FormationWorldAttachment;
import com.iafenvoy.mxt.runtime.formation.FormationWorldTicker;
import com.iafenvoy.saturn.util.chain.Chain;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;

public final class RuntimeBenchmarks {
    private RuntimeBenchmarks() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.of("formation/legacy_owner", RuntimeBenchmarks::legacyOwner),
                Probe.of("benchmark/formation_dispatch", RuntimeBenchmarks::dispatch),
                Probe.of("benchmark/formation_storage", RuntimeBenchmarks::storage),
                Probe.of("benchmark/element_reaction", RuntimeBenchmarks::reaction),
                Probe.of("benchmark/realm_cache", RuntimeBenchmarks::cache));
    }

    public static void measure(ProbeContext context, String name, int size, IntUnaryOperator query, int expected) {
        long[] samples = new long[size];
        int sum = 0;
        int warmup = Math.min(2000, size / 5);
        for (int i = 0; i < warmup; i++) query.applyAsInt(i);
        for (int i = 0; i < size; i++) {
            long start = System.nanoTime();
            sum += query.applyAsInt(i);
            samples[i] = System.nanoTime() - start;
        }
        Arrays.sort(samples);
        context.note(name + " n=" + size + " warmup=" + warmup + " ns mean=" + Arrays.stream(samples).average().orElseThrow()
                + " P50=" + samples[size / 2 - 1] + " P95=" + samples[size * 95 / 100 - 1]
                + " P99=" + samples[size * 99 / 100 - 1] + " max=" + samples[size - 1]);
        context.expect(name + " checksum", sum, expected);
    }

    private static CompoundTag legacy(ProbeContext context) {
        CompoundTag tag = new CompoundTag();
        tag.putString("formation", context.id("formation_protection_open_probe").toString());
        tag.putDouble("radius", 8);
        tag.put("owner", UUIDUtil.CODEC.encodeStart(NbtOps.INSTANCE, context.player().getUUID()).getOrThrow());
        tag.putLong("maintenance_count", 7);
        return tag;
    }

    private static void legacyOwner(ProbeContext context) {
        UUID owner = context.player().getUUID();
        FormationInstance original = FormationInstance.CODEC.parse(NbtOps.INSTANCE, legacy(context)).getOrThrow();
        context.expect("legacy UUID accepted", original.owners().ids(), List.of(owner));
        CompoundTag modern = (CompoundTag) FormationInstance.CODEC.encodeStart(NbtOps.INSTANCE, original).getOrThrow();
        context.check("modern key only", modern.contains("owners") && !modern.contains("owner"));
        FormationInstance restored = FormationInstance.CODEC.parse(NbtOps.INSTANCE, modern).getOrThrow();
        context.expect("single owner survives", restored.owners().ids(), List.of(owner));
        UUID second = UUID.randomUUID();
        restored.addOwner(second);
        CompoundTag shared = (CompoundTag) FormationInstance.CODEC.encodeStart(NbtOps.INSTANCE, restored).getOrThrow();
        shared.put("owner", UUIDUtil.CODEC.encodeStart(NbtOps.INSTANCE, second).getOrThrow());
        FormationInstance mixed = FormationInstance.CODEC.parse(NbtOps.INSTANCE, shared).getOrThrow();
        context.expect("modern owners take precedence", mixed.owners().ids(), List.of(owner, second));
        mixed.removeOwner(owner);
        mixed.removeOwner(second);
        Tag empty = FormationInstance.CODEC.encodeStart(NbtOps.INSTANCE, mixed).getOrThrow();
        context.check("removed owners stay removed", FormationInstance.CODEC.parse(NbtOps.INSTANCE, empty).getOrThrow().owners().isEmpty());
    }

    private static FormationWorldAttachment sample(ProbeContext context, BlockPos base) {
        FormationInstance instance = FormationInstance.CODEC.parse(NbtOps.INSTANCE, legacy(context)).getOrThrow();
        FormationWorldAttachment sample = new FormationWorldAttachment();
        for (int i = 0; i < 16; i++) sample.put(base.above(i), instance.copy());
        return sample;
    }

    private static void dispatch(ProbeContext context) {
        ServerLevel level = context.level();
        FormationWorldAttachment previous = level.getData(MxtAttachments.FORMATION_WORLD);
        FormationWorldAttachment sample = sample(context, context.at(1, 1, 1));
        int[] beats = {0};
        Consumer<FormationEvent.TickEffects> counter = event -> beats[0]++;
        NeoForge.EVENT_BUS.addListener(counter);
        try {
            level.setData(MxtAttachments.FORMATION_WORLD, sample);
            measure(context, "dispatch 16 formations non-upkeep", 500, i -> {
                beats[0] = 0;
                FormationWorldTicker.dispatch(level, FormationIntervals.TICK);
                return beats[0];
            }, 8000);
        } finally {
            level.setData(MxtAttachments.FORMATION_WORLD, previous);
            NeoForge.EVENT_BUS.unregister(counter);
        }
    }

    private static void storage(ProbeContext context) {
        RegistryOps<Tag> ops = context.registries().createSerializationContext(NbtOps.INSTANCE);
        FormationWorldAttachment sample = sample(context, BlockPos.ZERO);
        Codec<FormationWorldAttachment> codec = FormationWorldAttachment.CODEC;
        Tag encoded = codec.encodeStart(ops, sample).getOrThrow();
        measure(context, "encode 16 formations NBT", 500, i ->
                codec.encodeStart(ops, sample).getOrThrow() instanceof CompoundTag ? 1 : 0, 500);
        measure(context, "decode 16 formations NBT", 500, i ->
                (int) codec.parse(ops, encoded).getOrThrow().get(BlockPos.ZERO.above(i % 16)).orElseThrow().maintenanceCount(), 3500);
    }

    private static void reaction(ProbeContext context) {
        ServerPlayer player = context.player();
        Holder<Element> element = context.require(MxtResourceKeys.ELEMENT, context.id("reaction_probe"));
        Identifier source = context.id("ignition");
        FormulaContext formula = FormulaContext.of(player);
        ElementAttachment attachment = player.getData(MxtAttachments.ELEMENT_ATTACHMENT);
        double previous = attachment.amount(element);
        try {
            attachment.set(element, 2);
            measure(context, "element reaction half consumption", 2000, i -> {
                ElementReactionService.apply(player, element, 2, formula, source, player.position());
                return attachment.amount(element) == 2 ? 1 : 0;
            }, 2000);
        } finally {
            attachment.set(element, previous);
        }
    }

    private static void cache(ProbeContext context) {
        Holder<Aura> aura = context.require(MxtResourceKeys.AURA, context.id("flight_training"));
        RealmChainCache cache = MxtRegistryCaches.REALM_CHAIN;
        Chain<RealmStage> original = cache.getChainByAura(aura).orElseThrow();
        long generation = cache.generation();
        measure(context, "realm cache hit", 100_000, i -> cache.getChainByAura(aura).orElseThrow() == original ? 1 : 0, 100_000);
        context.expect("reads do not rebuild", cache.generation(), generation);
    }
}
