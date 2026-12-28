package com.iafenvoy.mxt.runtime.hold;

import com.iafenvoy.mxt.data.item.HoldBinding;
import com.iafenvoy.mxt.event.CollectHoldBindingsEvent;
import com.iafenvoy.saturn.registry.cache.RegistryCache;
import com.iafenvoy.saturn.util.matcher.ItemMatcher;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class HoldLookup {
    private static final Cache CACHE = new Cache();

    private HoldLookup() {
    }

    public static void init() {
        // Register after the item binding caches, before Saturn builds its first snapshot.
    }

    public static @Nullable HoldBinding hold(ItemStack stack) {
        Snapshot snapshot = CACHE.get();
        if (stack.isEmpty() || snapshot.bindings.isEmpty()) return null;
        for (Candidate candidate : snapshot.byItem.computeIfAbsent(stack.getItem(), _ -> snapshot.select(stack)))
            if (candidate.fixed || matchesStack(candidate.binding, stack)) return candidate.binding;
        return null;
    }

    private static boolean matchesStack(HoldBinding hold, ItemStack stack) {
        return hold.entries().stream().anyMatch(entry -> !entry.itemLevel() && entry.matches(stack));
    }

    public static void rebuild(RegistryAccess access) {
        CACHE.build(access);
    }

    private record Candidate(HoldBinding binding, boolean fixed) {
    }

    private record Snapshot(List<HoldBinding> bindings, Map<Item, List<Candidate>> byItem) {
        Snapshot(List<HoldBinding> bindings) {
            this(bindings, new ConcurrentHashMap<>());
        }

        List<Candidate> select(ItemStack stack) {
            List<Candidate> result = new LinkedList<>();
            for (HoldBinding binding : this.bindings) {
                boolean dynamic = false;
                for (ItemMatcher.Entry entry : binding.entries()) {
                    if (!entry.itemLevel()) dynamic = true;
                    else if (entry.matches(stack)) {
                        result.add(new Candidate(binding, true));
                        return List.copyOf(result);
                    }
                }
                if (dynamic) result.add(new Candidate(binding, false));
            }
            return List.copyOf(result);
        }
    }

    private static final class Cache extends RegistryCache<Snapshot> {
        private volatile Snapshot snapshot = new Snapshot(List.of());

        @Override
        public Snapshot get() {
            return this.snapshot;
        }

        @Override
        protected boolean replacesSnapshot() {
            return true;
        }

        @Override
        protected void clear() {
            this.snapshot = new Snapshot(List.of());
        }

        @Override
        protected void build(RegistryAccess access) {
            this.snapshot = new Snapshot(NeoForge.EVENT_BUS.post(new CollectHoldBindingsEvent(access)).getBindings().stream().filter(HoldBinding::requiresHold).sorted(ItemMatcher.ORDER).toList());
        }
    }
}
