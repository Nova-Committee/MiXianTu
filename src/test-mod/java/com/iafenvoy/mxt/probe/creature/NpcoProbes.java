package com.iafenvoy.mxt.probe.creature;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.npc.entity.NpcEntity;
import com.iafenvoy.npc.runtime.NpcRuntime;
import com.iafenvoy.npc.state.InstanceData;
import com.iafenvoy.npc.state.VarValue;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import java.util.List;
import java.util.Objects;

public final class NpcoProbes {
    private NpcoProbes() {}

    public static List<Probe> probes() {
        return ModList.get().isLoaded("npco")
                ? List.of(Probe.of("creature/npco_cultivator", NpcoProbes::npcoCultivator),
                        Probe.of("creature/npco_cultivation_tick", NpcoProbes::cultivationTick)) : List.of();
    }

    private static void npcoCultivator(ProbeContext context) {
        ServerLevel level = context.level();
        NpcRuntime runtime = NpcRuntime.getOrCreate(context.server());
        String key = Objects.requireNonNull(runtime.summonActor(Identifier.parse("mxt_test:cultivator_probe"),
                level, Vec3.atBottomCenterOf(context.at(2, 2, 2)), 0));
        try {
            NpcEntity npc = Objects.requireNonNull(runtime.body(key));
            InstanceData instance = Objects.requireNonNull(runtime.state().findInstance(key));
            VarValue direction = Objects.requireNonNull(instance.variable("mxt_test:direction"));
            VarValue secondDirection = instance.variable("mxt_test:second_direction");
            context.check("direction rolls without replacement", !direction.equals(secondDirection));
            context.expect("initial spirit roots", npc.getData(MxtAttachments.SPIRIT_IDENTITY).spiritRoots().size(), 1);
            context.expect("initial learned techniques", npc.getData(MxtAttachments.TECHNIQUE).learnedTechniques().size(), 1);

            Holder<Aura> aura = context.require(MxtResourceKeys.AURA, "qi");
            npc.getData(MxtAttachments.CULTIVATION).setCultivationProgress(aura, 37.0D);
            runtime.removeBody(key, "probe");
            NpcEntity restored = Objects.requireNonNull(runtime.spawn(instance, level, null));
            boolean progressRestored = Math.abs(restored.getData(MxtAttachments.CULTIVATION).cultivationProgress(aura) - 37.0D) < 1.0E-9D;
            context.note("npco_cultivation_progress " + (progressRestored ? "OK" : "MISMATCH"));
            context.expect("rebuilt from a different entity", restored != npc, true);
            context.expect("cultivation progress restored", progressRestored, true);
            context.expect("direction unchanged", instance.variable("mxt_test:direction"), direction);
            context.check("second direction unchanged", Objects.equals(instance.variable("mxt_test:second_direction"), secondDirection));
            context.expect("spirit roots restored", restored.getData(MxtAttachments.SPIRIT_IDENTITY).spiritRoots().size(), 1);
            context.expect("learned techniques restored", restored.getData(MxtAttachments.TECHNIQUE).learnedTechniques().size(), 1);
        } finally {
            runtime.removeBody(key, "probe_cleanup");
            runtime.state().removeInstance(key);
        }
    }

    private static void cultivationTick(ProbeContext context) {
        ServerLevel level = context.level();
        NpcRuntime runtime = NpcRuntime.getOrCreate(context.server());
        String key = Objects.requireNonNull(runtime.summonActor(Identifier.parse("mxt_test:cultivator_probe"),
                level, Vec3.atBottomCenterOf(context.at(2, 2, 2)), 0));
        context.after(60, () -> {
            try {
                NpcEntity npc = Objects.requireNonNull(runtime.body(key));
                CultivationAttachment cultivation = npc.getData(MxtAttachments.CULTIVATION);
                context.check("NPCO behavior starts cultivation", cultivation.cultivating());
                context.check("npco_cultivation_tick", cultivation.nextCultivateTick() > cultivation.cultivateStartedAt());
            } finally {
                runtime.removeBody(key, "probe_cleanup");
                runtime.state().removeInstance(key);
            }
            context.done();
        });
    }
}
