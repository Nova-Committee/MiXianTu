package com.iafenvoy.mxt.probe.creature;

import com.iafenvoy.mxt.api.FreeFlight;
import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.npc.api.instance.AirNavigation;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.resource.Resource;
import net.minecraft.core.BlockPos;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeKit;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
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
import java.util.Optional;

public final class NpcoProbes {
    private NpcoProbes() {}

    public static List<Probe> probes() {
        return ModList.get().isLoaded("npco")
                ? List.of(Probe.of("creature/npco_cultivator", NpcoProbes::npcoCultivator),
                        Probe.of("creature/npco_free_flight", NpcoProbes::flight),
                        Probe.of("creature/npco_cultivation_tick", NpcoProbes::cultivationTick)) : List.of();
    }

    private static void flight(ProbeContext context) {
        NpcRuntime runtime = NpcRuntime.getOrCreate(context.server());
        String key = Objects.requireNonNull(runtime.summonActor(context.id("cultivator_probe"),
                context.level(), Vec3.atBottomCenterOf(context.at(2, 2, 2)), 0));
        Identifier source = context.id("air_navigation");
        Identifier ability = context.id("free_flight_low");
        try (AutoCloseable adapter = runtime.air.register(new AirNavigation.Ability() {
            private FreeFlight.Result flight;

            @Override
            public double speed(NpcEntity npc, Vec3 destination) {
                if (!key.equals(npc.instanceKey())) return 0;
                this.flight = FreeFlight.start(npc, source);
                return this.flight.motion().horizontalLimit(false);
            }

            @Override
            public Optional<Vec3> waypoint(NpcEntity npc, Vec3 goal) {
                Vec3 step = this.flight.motion().constrain(goal.subtract(npc.position()), npc.getY(), false, false);
                return Optional.of(npc.position().add(step));
            }

            @Override
            public int ceiling(NpcEntity npc) {
                return (int) Math.floor(FreeFlight.inspect(npc).motion().ceiling());
            }

            @Override
            public boolean permit(NpcEntity npc, BlockPos pos) {
                return FreeFlight.permit(npc, pos);
            }

            @Override
            public void moved(NpcEntity npc, double distance, boolean landed) {
                if (landed) FreeFlight.release(npc, source);
            }
        })) {
            NpcEntity npc = Objects.requireNonNull(runtime.body(key));
            Holder<Resource> resource = context.require(SaturnResourceKeys.RESOURCE, "flight_training");
            ResourceHolderAttachment balance = npc.getData(SaturnAttachments.RESOURCE_HOLDER);
            ProbeKit.ensureResource(npc, balance, resource, 10);
            balance.set(resource, 10.0);
            FreeFlight.grant(npc, ability, source);
            double y = npc.getY();
            Vec3 target = npc.position().add(0, 2, 0);
            runtime.air.steer(npc, target);
            context.check("NPCO steers upward", npc.getY() > y);
            context.expect("NPCO pays takeoff and one interval", balance.get(resource), 5.0);
            runtime.air.steer(npc, target);
            context.expect("NPCO repeated steering does not pay again", balance.get(resource), 5.0);
            double peak = npc.getY();
            FreeFlight.revoke(npc, ability, source);
            runtime.air.steer(npc, target);
            context.expect("revocation triggers safe descent", FreeFlight.inspect(npc).phase(), FreeFlight.Phase.DESCENDING);
            context.check("NPCO descends instead of ascending", npc.getY() < peak);
            FreeFlight.release(npc, source);
            FreeFlight.grant(npc, ability, source);
            npc.setHealth(0);
            context.expect("dead NPC cannot resume", FreeFlight.start(npc, source).reason(), FreeFlight.Reason.INELIGIBLE);
            context.expect("dead NPC not billed", balance.get(resource), 5.0);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        } finally {
            runtime.removeBody(key, "probe_cleanup");
            runtime.state().removeInstance(key);
        }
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
