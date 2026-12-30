package com.iafenvoy.mxt.runtime.formation;

import com.iafenvoy.mxt.data.formation.Formation;
import com.iafenvoy.mxt.data.formation.FormationActionType;
import com.iafenvoy.mxt.data.formation.FormationIntervals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Only deadlines between two regular beats need storage. No registry holders survive a dispatch.
 */
final class FormationSchedule {
    private final Map<Long, Map<BlockPos, FormationInstance>> deadlines = new HashMap<>();
    private final Map<BlockPos, FormationInstance> added = new LinkedHashMap<>();
    private long previous = Long.MIN_VALUE;
    private long revision;
    private Registry<Formation> registry;

    void added(BlockPos pos, FormationInstance instance) {
        this.added.put(pos.immutable(), instance);
    }

    void removed(BlockPos pos) {
        this.added.remove(pos);
        this.deadlines.values().forEach(bucket -> bucket.remove(pos));
    }

    Map<BlockPos, FormationInstance> take(FormationWorldAttachment world, long time, Registry<Formation> registry) {
        long version = FormationEvents.REVISION.get();
        boolean rebuild = time != this.previous + 1 || version != this.revision || registry != this.registry;
        this.previous = time;
        this.revision = version;
        this.registry = registry;
        if (rebuild || FormationIntervals.beatDue(time)) {
            this.deadlines.clear();
            this.added.clear();
            return world.formations();
        }
        Map<BlockPos, FormationInstance> due = this.deadlines.remove(time);
        if (!this.added.isEmpty()) {
            if (due == null) due = new LinkedHashMap<>();
            due.putAll(this.added);
            this.added.clear();
        }
        return due == null ? Map.of() : due;
    }

    void schedule(BlockPos pos, FormationInstance instance, Formation definition, long time) {
        long start = instance.activatedAt();
        long boundary = time + FormationIntervals.TICK - Math.floorMod(time, FormationIntervals.TICK);
        long next = boundary;
        for (FormationActionType action : definition.actions()) next = Math.min(next, action.nextInterval(time, start));
        for (FormationEvents.Subscription sub : FormationEvents.listeners(instance.formation()))
            next = Math.min(next, sub.origin().next(sub.interval(), time, start));
        if (next < boundary && next > time)
            this.deadlines.computeIfAbsent(next, ignored -> new LinkedHashMap<>()).put(pos, instance);
    }
}
