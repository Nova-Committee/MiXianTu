package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.runtime.world.BlockAuraService;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelChunk.class)
public abstract class LevelChunkAuraSourceMixin {
    @Unique
    private LevelChunk mxt$self() {
        return (LevelChunk) (Object) this;
    }

    @WrapOperation(method = "setBlockState", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState mxt$trackAuraSource(LevelChunkSection section, int sectionX, int sectionY, int sectionZ, BlockState state, Operation<BlockState> write, BlockPos pos) {
        BlockState previous = write.call(section, sectionX, sectionY, sectionZ, state);
        BlockAuraService.updateSourcePosition(this.mxt$self(), pos, previous, state);
        return previous;
    }
}
