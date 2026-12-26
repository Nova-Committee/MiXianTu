package com.iafenvoy.mxt.registry.cache;

import com.iafenvoy.mxt.data.aura.BlockAura;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.saturn.registry.cache.ReverseMappingListCache;
import com.iafenvoy.saturn.util.codec.RegistryCodecs;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

public final class BlockAuraCache extends ReverseMappingListCache<Block, BlockAura> {
    private volatile long version;

    public BlockAuraCache() {
        super(MxtResourceKeys.BLOCK_AURA, aura -> RegistryCodecs.resolve(aura.value().blocks(), BuiltInRegistries.BLOCK).map(Holder::value).toList());
    }

    @Override
    protected void build(RegistryAccess access) {
        super.build(access);
        this.version++;
    }

    @Override
    protected void clear() {
        super.clear();
        this.version++;
    }

    public long getVersion() {
        return this.version;
    }
}
