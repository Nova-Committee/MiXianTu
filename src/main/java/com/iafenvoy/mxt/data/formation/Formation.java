package com.iafenvoy.mxt.data.formation;

import com.iafenvoy.mxt.api.QualityProvider;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.quality.ItemQuality;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.saturn.data.cost.Cost;
import com.iafenvoy.saturn.util.codec.CollectionCodecs;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryFixedCodec;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * A formation's static shape, its resource costs and what it does as a list of modules ({@code actions}); everything
 * that happens at a beat is one of those modules. The shape is declared one of two ways, never both:
 * {@code structure_template}, whose air entries are ignored so a template says what must be present and never what
 * must be absent, or {@code structure}, an inline list of required blocks at offsets from the controller.
 * {@code spare_friends} decides whether per-entity work goes to everyone the array covers or only to those its owner
 * does not recognise; what the array is for is its actions, not this field. {@code quality} is the tier a plate
 * carrying this array starts on, which several arrays sharing one built-in plate cannot state by item.
 */
public record Formation(Optional<Holder<ItemQuality>> quality, Optional<Identifier> structureTemplate,
                        StructureCheck structureCheck, List<RequiredBlock> structure, NumberProvider radius,
                        List<Cost> activationCosts, List<Cost> maintenanceCosts, Optional<Storage> storage,
                        List<FormationActionType> actions, boolean spareFriends,
                        long lifetimeTicks) implements QualityProvider {
    public static final Codec<Holder<Formation>> CODEC = RegistryFixedCodec.create(MxtResourceKeys.FORMATION);
    public static final Codec<Formation> DIRECT_CODEC = RecordCodecBuilder.<Formation>create(i -> i.group(
            ItemQuality.CODEC.optionalFieldOf("quality").forGetter(Formation::quality),
            Identifier.CODEC.optionalFieldOf("structure_template").forGetter(Formation::structureTemplate),
            StructureCheck.CODEC.optionalFieldOf("structure_check", StructureCheck.STRUCTURE).forGetter(Formation::structureCheck),
            // the structure easier to satisfy, and a formation standing on half its flags is worse.
            RequiredBlock.CODEC.listOf().optionalFieldOf("structure", List.of()).forGetter(Formation::structure),
            NumberProvider.CODEC.fieldOf("radius").forGetter(Formation::radius),
            Cost.LIST_CODEC.optionalFieldOf("activation_costs", List.of()).forGetter(Formation::activationCosts),
            Cost.LIST_CODEC.optionalFieldOf("maintenance_costs", List.of()).forGetter(Formation::maintenanceCosts),
            // A framework field rather than a module: what an array keeps is a question about its own upkeep,
            // and absent is the answer most arrays give, so this is one field rather than a module.
            Storage.CODEC.optionalFieldOf("storage").forGetter(Formation::storage),
            FormationActionType.CODEC.listOf().optionalFieldOf("actions", List.of()).forGetter(Formation::actions),
            Codec.BOOL.optionalFieldOf("spare_friends", false).forGetter(Formation::spareFriends),
            ExtraCodecs.NON_NEGATIVE_LONG.optionalFieldOf("lifetime_ticks", 0L).forGetter(Formation::lifetimeTicks)
    ).apply(i, Formation::new)).flatXmap(Formation::validate, Formation::validate);

    /**
     * Whether standing on the right blocks is part of raising this array at all. {@code always} is for an array
     * that is meant to stand anywhere, and it refuses a declared structure rather than ignoring one.
     */
    public enum StructureCheck implements StringRepresentable {
        STRUCTURE, ALWAYS;
        public static final Codec<StructureCheck> CODEC = StringRepresentable.fromValues(StructureCheck::values);

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What the array may keep of the aura its own ground supplies; without it the formation is a pass-through.
     * {@code capacity} is required, and stocked aura only offsets a bill of the same resource
     * (see {@code FormationService.MaintainRule}).
     */
    public record Storage(Map<Holder<Aura>, NumberProvider> capacity) {
        public static final Codec<Storage> CODEC = RecordCodecBuilder.create(i -> i.group(
                CollectionCodecs.map(Aura.CODEC, NumberProvider.CODEC).fieldOf("capacity").forGetter(Storage::capacity)
        ).apply(i, Storage::new));
    }

    // Reported as a decode error rather than thrown from the constructor, so a bad definition can be named.
    private static DataResult<Formation> validate(Formation formation) {
        // With nothing checked, a declared template or inline structure is a field this definition never reads.
        if (formation.structureCheck() == StructureCheck.ALWAYS) return DataResult.success(formation);
        boolean template = formation.structureTemplate().isPresent();
        boolean inline = !formation.structure().isEmpty();
        if (template && inline)
            return DataResult.error(() -> "A formation declares both structure_template and structure; keep exactly one");
        if (!template && !inline)
            return DataResult.error(() -> "A formation needs either structure_template or a non-empty structure, or structure_check always");
        return DataResult.success(formation);
    }

    /**
     * One block an inline structure requires, at an offset from the controller.
     */
    public record RequiredBlock(BlockPos offset, BlockState state) {
        /**
         * Accepts a bare block id, falling back to vanilla's {@code {"Name": ..., "Properties": ...}} object only
         * for a non-default state; on write the bare id comes back wherever it can.
         */
        private static final Codec<BlockState> STATE = Codec.either(BuiltInRegistries.BLOCK.byNameCodec(), BlockState.CODEC).xmap(e -> e.map(Block::defaultBlockState, Function.identity()), Either::right);
        public static final Codec<RequiredBlock> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("offset").forGetter(RequiredBlock::offset),
                STATE.fieldOf("state").forGetter(RequiredBlock::state)
        ).apply(i, RequiredBlock::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequiredBlock> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, RequiredBlock::offset,
                ByteBufCodecs.fromCodecWithRegistries(BlockState.CODEC), RequiredBlock::state,
                RequiredBlock::new);
    }
}
