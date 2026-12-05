package com.iafenvoy.mxt.runtime.world;

import com.iafenvoy.mxt.attachment.AuraChunkAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.aura.AuraValue;
import com.iafenvoy.mxt.data.aura.BlockAura;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.registry.cache.MxtRegistryCaches;
import com.iafenvoy.mxt.runtime.MxtProfilerSources;
import com.iafenvoy.saturn.profiling.ProfilerScope;
import com.iafenvoy.saturn.profiling.ServerProfiling;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.objects.Reference2IntLinkedOpenHashMap;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rebuilds the bounded, per-chunk cache for datapack-defined aura-emitting blocks. Formations never enter this
 * cache: they take their share of the same stock through {@code AuraDistributionService}, like a cultivator.
 */
public final class BlockAuraService {
    private static final int SECTION_VOLUME = 16 * 16 * 16;

    /**
     * One section only, for a sub-chunk that went stale.
     */
    public static void rebuild(LevelChunk chunk, int sectionY) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.AURA_BLOCK_CACHE)) {
            rebuild(chunk, chunk.getData(MxtAttachments.AURA_CHUNK), sectionY);
        }
    }

    public static void rebuild(LevelChunk chunk) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.AURA_BLOCK_CACHE)) {
            AuraChunkAttachment attachment = chunk.getData(MxtAttachments.AURA_CHUNK);
            int minSectionY = chunk.getMinSectionY();
            // The cached sections join the filled range, so a section that went back to air - now above the filled
            // range - and one left behind by a changed world height are both revisited and cleared.
            IntSet sections = new IntOpenHashSet(attachment.blockAuraSections().keySet());
            for (int i = 0, highest = chunk.getHighestFilledSectionIndex(); i <= highest; i++)
                sections.add(minSectionY + i);
            sections.forEach(sectionY -> rebuild(chunk, attachment, sectionY));
        }
    }

    private static void rebuild(LevelChunk chunk, AuraChunkAttachment attachment, int sectionY) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.AURA_BLOCK_CACHE)) {
            int sectionIndex = sectionY - chunk.getMinSectionY();
            LevelChunkSection section = sectionIndex >= 0 && sectionIndex < chunk.getSectionsCount()
                    ? chunk.getSection(sectionIndex) : null;
            BitSet positions = null;
            Map<Holder<Aura>, AuraValue> aura = Map.of();
            if (section != null && hasSources(section)) {
                positions = new BitSet(SECTION_VOLUME);
                aura = collectAura(section, positions);
            }
            attachment.setBlockAuraPositions(sectionY, MxtRegistryCaches.BLOCK_AURA.getVersion(), positions);
            if (!aura.isEmpty() || !attachment.sectionAura(sectionY).isEmpty())
                AuraQueryCache.invalidateResults(chunk.getLevel());
            attachment.setSectionAura(sectionY, aura);
        }
    }

    // Includes moves and snapshot rollback, which do not necessarily fire a placement or break event.
    public static void updateSourcePosition(LevelChunk chunk, BlockPos pos, BlockState previous, BlockState current) {
        if (previous.getBlock() == current.getBlock() || !(chunk.getLevel() instanceof ServerLevel level)) return;
        if (!level.getServer().isSameThread()) return;
        boolean source = MxtRegistryCaches.BLOCK_AURA.containsKey(current.getBlock());
        if (!source && !MxtRegistryCaches.BLOCK_AURA.containsKey(previous.getBlock())) return;
        AuraChunkAttachment attachment = chunk.getExistingData(MxtAttachments.AURA_CHUNK).orElse(null);
        if (attachment == null) return;
        BitSet positions = attachment.blockAuraPositions(SectionPos.blockToSectionCoord(pos.getY()), MxtRegistryCaches.BLOCK_AURA.getVersion());
        if (positions != null) positions.set((pos.getY() & 15) << 8 | (pos.getZ() & 15) << 4 | pos.getX() & 15, source);
        AuraQueryCache.invalidateResults(level);
    }

    /**
     * One block changed: only that block's own contribution is re-evaluated, so nothing walks the section.
     */
    public static void updateBlock(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState previous, BlockState current) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.AURA_BLOCK_CACHE)) {
            if (previous.equals(current)) return;
            if (registry(level.registryAccess()).size() == 0) return;
            Map<Holder<Aura>, AuraValue> departed = blockAura(previous), arrived = blockAura(current);
            if (departed.isEmpty() && arrived.isEmpty()) return;
            chunk.getData(MxtAttachments.AURA_CHUNK).changeBlock(SectionPos.blockToSectionCoord(pos.getY()), departed, arrived);
            AuraQueryCache.invalidateResults(level);
        }
    }

    private static boolean hasSources(LevelChunkSection section) {
        return !section.hasOnlyAir() && section.maybeHas(state -> MxtRegistryCaches.BLOCK_AURA.containsKey(state.getBlock()));
    }

    private static Map<Holder<Aura>, AuraValue> collectAura(LevelChunkSection section, @Nullable BitSet positions) {
        Map<Holder<Aura>, AuraValue> total = new LinkedHashMap<>();
        PalettedContainer.CountConsumer<BlockState> aggregate = (state, count) -> {
            for (Holder<BlockAura> definition : definitions(state))
                definition.value().aura().forEach((aura, value) -> total.merge(aura, value.scale(count), AuraValue::merge));
        };
        if (positions == null) section.getStates().count(aggregate);
        else {
            Reference2IntLinkedOpenHashMap<BlockState> counts = new Reference2IntLinkedOpenHashMap<>();
            scanPositions(section, positions, counts);
            counts.reference2IntEntrySet().forEach(entry -> aggregate.accept(entry.getKey(), entry.getIntValue()));
        }
        return total.isEmpty() ? Map.of() : total;
    }

    private static void scanPositions(LevelChunkSection section, BitSet positions,
                                      @Nullable Reference2IntLinkedOpenHashMap<BlockState> counts) {
        if (section.getStates().bitsPerEntry() == 0) {
            BlockState state = section.getBlockState(0, 0, 0);
            if (MxtRegistryCaches.BLOCK_AURA.containsKey(state.getBlock())) {
                positions.set(0, SECTION_VOLUME);
                if (counts != null) counts.put(state, SECTION_VOLUME);
            }
            return;
        }
        for (int cell = 0; cell < SECTION_VOLUME; cell++) {
            BlockState state = section.getBlockState(cell & 15, cell >> 8, cell >> 4 & 15);
            if (!MxtRegistryCaches.BLOCK_AURA.containsKey(state.getBlock())) continue;
            positions.set(cell);
            if (counts != null) counts.addTo(state, 1);
        }
    }

    @FunctionalInterface
    public interface SourceVisitor {
        void accept(int x, int y, int z, List<Holder<BlockAura>> definitions);
    }

    public static void visitSources(Level level, LevelChunk chunk, int sectionY, SourceVisitor visitor) {
        if (registry(level.registryAccess()).size() == 0) return;
        visitSources(chunk, chunk.getData(MxtAttachments.AURA_CHUNK), sectionY, visitor);
    }

    static void visitSources(LevelChunk chunk, AuraChunkAttachment attachment, int sectionY, SourceVisitor visitor) {
        int sectionIndex = sectionY - chunk.getMinSectionY();
        if (sectionIndex < 0 || sectionIndex >= chunk.getSectionsCount()) return;
        LevelChunkSection section = chunk.getSection(sectionIndex);
        long version = MxtRegistryCaches.BLOCK_AURA.getVersion();
        BitSet positions = attachment.blockAuraPositions(sectionY, version);
        if (positions == null) {
            boolean hasSources = hasSources(section);
            positions = new BitSet(hasSources ? SECTION_VOLUME : 0);
            if (hasSources) scanPositions(section, positions, null);
            attachment.setBlockAuraPositions(sectionY, version, positions);
        }
        if (positions.isEmpty()) return;
        List<Holder<BlockAura>> uniform = section.getStates().bitsPerEntry() == 0 ? definitions(section.getBlockState(0, 0, 0)) : List.of();
        int baseX = chunk.getPos().getMinBlockX();
        int baseY = SectionPos.sectionToBlockCoord(sectionY);
        int baseZ = chunk.getPos().getMinBlockZ();
        for (int cell = positions.nextSetBit(0); cell >= 0; cell = positions.nextSetBit(cell + 1)) {
            int x = cell & 15, y = cell >> 8, z = cell >> 4 & 15;
            List<Holder<BlockAura>> found = uniform.isEmpty() ? definitions(section.getBlockState(x, y, z)) : uniform;
            if (!found.isEmpty()) visitor.accept(baseX + x, baseY + y, baseZ + z, found);
        }
    }

    /**
     * What emitters inside a formation's sphere supply from one chunk, summed per aura and kept per section. A
     * section the sphere covers or misses completely is answered by its palette counts; only the sections the
     * surface crosses are walked cell by cell, so the cost follows the surface instead of the volume.
     */
    public static Int2ObjectMap<Map<Holder<Aura>, Double>> groundInSphere(ServerLevel level, LevelChunk chunk, BlockPos center, double radiusSquared) {
        Int2ObjectMap<Map<Holder<Aura>, Double>> sections = new Int2ObjectOpenHashMap<>();
        if (registry(level.registryAccess()).size() == 0) return sections;
        int minSectionY = chunk.getMinSectionY();
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        for (int i = 0, highest = chunk.getHighestFilledSectionIndex(); i <= highest; i++) {
            LevelChunkSection section = chunk.getSection(i);
            if (!hasSources(section)) continue;
            int baseY = SectionPos.sectionToBlockCoord(minSectionY + i);
            if (!sphereReaches(center, baseX, baseY, baseZ, radiusSquared)) continue;
            int sectionY = minSectionY + i;
            Map<Holder<Aura>, Double> totals = sections.computeIfAbsent(sectionY, ignored -> new LinkedHashMap<>());
            if (sphereCovers(center, baseX, baseY, baseZ, radiusSquared)) {
                collectAura(section, null).forEach((aura, value) -> totals.merge(aura, value.amount(), Double::sum));
                continue;
            }
            List<Holder<BlockAura>> uniform = section.getStates().bitsPerEntry() == 0 ? definitions(section.getBlockState(0, 0, 0)) : List.of();
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (center.distToCenterSqr(baseX + x + 0.5D, baseY + y + 0.5D, baseZ + z + 0.5D) > radiusSquared)
                            continue;
                        List<Holder<BlockAura>> found = uniform.isEmpty() ? definitions(section.getBlockState(x, y, z)) : uniform;
                        for (Holder<BlockAura> definition : found)
                            definition.value().aura().forEach((aura, value) -> totals.merge(aura, value.amount(), Double::sum));
                    }
                }
            }
            if (totals.isEmpty()) sections.remove(sectionY);
        }
        return sections;
    }

    // The sphere reaches a section when its nearest block centre is inside, and covers one when the farthest is.
    private static boolean sphereReaches(BlockPos center, int baseX, int baseY, int baseZ, double radiusSquared) {
        return center.distToCenterSqr(Math.clamp(center.getX(), baseX + 0.5D, baseX + 15.5D),
                Math.clamp(center.getY(), baseY + 0.5D, baseY + 15.5D),
                Math.clamp(center.getZ(), baseZ + 0.5D, baseZ + 15.5D)) <= radiusSquared;
    }

    private static boolean sphereCovers(BlockPos center, int baseX, int baseY, int baseZ, double radiusSquared) {
        return center.distToCenterSqr(farthest(center.getX(), baseX), farthest(center.getY(), baseY),
                farthest(center.getZ(), baseZ)) <= radiusSquared;
    }

    private static double farthest(int value, int base) {
        return Math.abs(value - (base + 0.5D)) >= Math.abs(value - (base + 15.5D)) ? base + 0.5D : base + 15.5D;
    }

    private static Map<Holder<Aura>, AuraValue> blockAura(BlockState state) {
        List<Holder<BlockAura>> found = definitions(state);
        if (found.isEmpty()) return Map.of();
        Map<Holder<Aura>, AuraValue> total = new LinkedHashMap<>();
        for (Holder<BlockAura> definition : found)
            definition.value().aura().forEach((aura, value) -> total.merge(aura, value.scale(1), AuraValue::merge));
        return total;
    }

    private static List<Holder<BlockAura>> definitions(BlockState state) {
        return MxtRegistryCaches.BLOCK_AURA.get(state.getBlock());
    }

    private static Registry<BlockAura> registry(RegistryAccess access) {
        return access.lookupOrThrow(MxtResourceKeys.BLOCK_AURA);
    }
}
