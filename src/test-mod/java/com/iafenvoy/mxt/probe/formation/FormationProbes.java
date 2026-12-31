package com.iafenvoy.mxt.probe.formation;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.iafenvoy.mxt.api.OngoingConsumption;
import com.iafenvoy.mxt.attachment.ShieldAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.formation.*;
import com.iafenvoy.mxt.event.FormationEvent;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.probe.ProbeDefinitions;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.formation.*;
import com.iafenvoy.mxt.runtime.resulting.failures.FormationWorldFailure;
import com.iafenvoy.mxt.runtime.world.BlockAuraService;
import com.iafenvoy.mxt.testmod.FormationProbeActions;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.resource.Resource;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The formation module dispatch: the four beats every module is offered, on the array and on one entity, and the shape
 * a figure is sampled into.
 */
public final class FormationProbes {
    private FormationProbes() {
    }

    public static List<Probe> probes() {
        return List.of(
                Probe.of("formation/precision", FormationProbes::precision),
                Probe.of("formation/beats", FormationProbes::beats),
                Probe.of("formation/shield_dome", FormationProbes::shieldDome),
                Probe.of("formation/maintenance_context", FormationProbes::maintenanceContext),
                Probe.of("formation/shape", FormationProbes::shape),
                Probe.of("formation/structure", FormationProbes::structure));
    }

    private static void shieldDome(ProbeContext context) {
        Holder<Formation> dome = context.require(MxtResourceKeys.FORMATION, "shield_dome");
        Formation definition = dome.value();
        BlockPos center = context.playerSpot();
        Formation.RequiredBlock block = definition.structure().getFirst();
        BlockState previousBlock = context.level().getBlockState(center);
        ResourceHolderAttachment resources = context.player().getData(SaturnAttachments.RESOURCE_HOLDER);
        FormulaContext formula = FormulaContext.of(context.player());
        ShieldAttachment shields = context.level().getData(MxtAttachments.ENERGY_SHIELDS);
        context.level().setBlockAndUpdate(center, block.state());
        Holder<Formation> fallback = context.require(MxtResourceKeys.FORMATION, "scope_grant_probe");
        context.expect("the ore identifies the shield even when an unconditional candidate comes first",
                FormationCenters.resolveAny(context.level(), center, List.of(fallback, dome)).orElseThrow().formation(), dome);
        BlockAuraService.rebuild(context.level().getChunkAt(center), SectionPos.blockToSectionCoord(center.getY()));
        FormationInstance instance = FormationWorldService.activate(context.level(), center,
                        Identifier.parse("mxt_test:shield_dome"), definition, resources, formula, context.player().getUUID())
                .getData().orElseThrow();
        ShieldAttachment.Field opened = shields.fields().getLast();
        context.expect("shield radius", opened.shield().value().radius(), 10.0D);
        context.expect("starts at full durability", opened.remaining(), 100);
        shields.setFields(List.of(new ShieldAttachment.Field(opened.id(), opened.owner(), opened.shield(),
                opened.origin(), opened.expires(), 90)));
        context.after(42, () -> {
            try {
                context.check("the formation survived at least two maintenance periods", instance.maintenanceCount() >= 2);
                Optional<ShieldAttachment.Field> current = shields.fields().stream().filter(field -> field.id().equals(opened.id())).findFirst();
                context.check("the same shield survived maintenance", current.isPresent());
                context.check("natural upkeep absorption restored durability", current.map(field -> field.remaining() > 90).orElse(false));
            } finally {
                FormationWorldService.deactivate(context.level(), center);
                context.level().setBlockAndUpdate(center, previousBlock);
            }
            context.check("teardown removes the shield", shields.fields().isEmpty());
            context.done();
        });
    }

    private static void maintenanceContext(ProbeContext context) {
        Formation definition = formation(context, """
                {"radius": 8, "structure_check": "always",
                 "maintenance_costs": [{"id": "mxt_test:qi", "amount": 4}]}""");
        Formation free = formation(context, """
                {"radius": 8, "structure_check": "always"}""");
        if (definition == null || free == null) return;
        Holder<Aura> qi = context.require(MxtResourceKeys.AURA, ProbeDefinitions.QI);
        ResourceHolderAttachment resources = new ResourceHolderAttachment();
        resources.set(qi.value().resource(), 10.0D);
        FormationInstance instance = instance(context);
        instance.stored().put(qi, 1.0D);
        OngoingConsumption.Quote quote = OngoingConsumption.formation(instance, definition, resources,
                FormulaContext.of(context.player()), Map.of(qi, 1.0));
        context.check("upkeep quote after stock and supply", quote.complete() && quote.rates().size() == 1);
        context.expect("owner share per second", quote.rates().getFirst().perSecond(), 2.0);
        context.check("unresolved owner payment is refused",
                FormationService.maintain(instance, definition, resources, FormulaContext.EMPTY).getFailure().isPresent());
        context.expect("refusal preserves owner balance", resources.get(qi.value().resource()), 10.0D);
        context.expect("refusal preserves stock", instance.stored().get(qi), 1.0D);
        context.expect("refusal does not count maintenance", instance.maintenanceCount(), 0L);
        context.check("supply and stock need no registry context",
                FormationService.maintain(instance, definition, resources, FormulaContext.EMPTY, Map.of(qi, 3.0D)).getFailure().isEmpty());
        context.expect("covered payment consumes the stock", instance.stored().getOrDefault(qi, 0.0D), 0.0D);
        context.expect("covered payment leaves owner balance", resources.get(qi.value().resource()), 10.0D);
        context.expect("covered payment counts once", instance.maintenanceCount(), 1L);
        context.check("world context resolves owner payment",
                FormationService.maintain(instance, definition, resources, FormulaContext.of(context.level())).getFailure().isEmpty());
        context.expect("resolved payment deducts exactly four", resources.get(qi.value().resource()), 6.0D);
        context.expect("resolved payment counts once", instance.maintenanceCount(), 2L);
        context.check("free maintenance accepts an empty context",
                FormationService.maintain(instance(context), free, resources, FormulaContext.EMPTY).getFailure().isEmpty());
    }

    // A module of the test pack writes down every beat it is offered, so the dispatch is read directly: what a pack
    // used to write as a top-level field and what it writes as a module now run through the same four calls, and the
    // module's own interval decides which beats the third one lands on.
    private static void precision(ProbeContext context) {
        Identifier id = ProbeDefinitions.id("precision");
        ServerLevel level = context.level();
        BlockPos pos = context.playerSpot();
        Holder<Formation> def = context.require(MxtResourceKeys.FORMATION, id);
        int[] counts = new int[3];
        Runnable particles = FormationEvents.register(id, 5, event -> counts[0]++);
        Runnable attack = FormationEvents.register(id, 40, event -> {
            counts[1]++;
            if (event.ageTicks() == 120) FormationWorldService.deactivate(level, pos);
        });
        Runnable last = FormationEvents.register(id, 40, event -> counts[2]++);
        FormationProbeActions.reset();
        try {
            FormationInstance active = FormationWorldService.activate(level, pos, id, def.value(),
                    new ResourceHolderAttachment(), FormulaContext.of(context.player())).getData().orElseThrow();
            long start = active.activatedAt();
            for (int age = 1; age <= 125; age++) FormationWorldTicker.dispatchScheduled(level, start + age);
            context.expect("five tick subscription", counts[0], 24);
            context.expect("three attacks", counts[1], 3);
            context.expect("deactivation stops later callbacks", counts[2], 2);
            List<String> calls = FormationProbeActions.calls();
            context.expect("activation clock", calls.stream().filter("fast:interval:array"::equals).count(), 17L);
            context.expect("world clock", calls.stream().filter("world:interval:array"::equals).count(),
                    (start + 119) / 13 - start / 13);
            context.expect("maintenance unchanged", calls.stream().filter("fast:tick:array"::equals).count(),
                    (start + 119) / 20 - start / 20);
        } finally {
            particles.run();
            attack.run();
            last.run();
            FormationWorldService.deactivate(level, pos);
            FormationProbeActions.reset();
        }
    }

    private static void beats(ProbeContext context) {
        Formation definition = formation(context, """
                {"radius": 8, "structure_check": "always", "actions": [
                  {"type": "mxt_test:beats", "tag": "slow", "interval_ticks": 30}]}""");
        if (definition == null) return;
        FormationInstance instance = instance(context);
        BlockPos controller = context.playerSpot();
        FormationActionContext array = FormationActionContext.array(context.level(), controller, instance);
        FormationActionContext entity = new FormationActionContext(context.level(),
                FormationActionContext.carrier(instance, controller), context.player());
        FormationProbeActions.reset();
        FormationActionRunner.activate(definition, array);
        FormationActionRunner.activate(definition, entity);
        // Four beats over two clocks: a 30-tick interval lands on the beats the world clock puts on a third boundary,
        // while a tick beat only lands on the upkeep period. Beat three is the one that shows the difference - it is
        // an interval without a tick.
        FormationActionRunner.periodic(definition, array, 0L);
        FormationActionRunner.periodic(definition, array, 10L);
        FormationActionRunner.periodic(definition, array, 20L);
        FormationActionRunner.periodic(definition, array, 30L);
        FormationActionRunner.periodic(definition, entity, 30L);
        FormationActionRunner.inactivate(definition, array);
        FormationActionRunner.inactivate(definition, entity);
        context.expect("formation probe: the four beats reach both scopes in order", FormationProbeActions.calls(),
                List.of("slow:activate:array", "slow:activate:entity", "slow:tick:array", "slow:interval:array",
                        "slow:tick:array", "slow:interval:array", "slow:interval:entity",
                        "slow:inactivate:array", "slow:inactivate:entity"));
        // The two clocks themselves: the module beat is the finer one, which is what keeps a tick beat landing more
        // often than an interval beat.
        context.check("formation probe: the module beat is finer than the upkeep period",
                FormationIntervals.beatDue(30L) && !FormationIntervals.periodDue(30L));
        // The array's own beat sees nothing but the level; an entity's beat adds the array's numbers, which is what
        // the conditions about the array read.
        context.check("formation probe: the array's own formula carries no array numbers",
                Double.isNaN(array.formula().explicit("formation_radius")));
        context.expect("formation probe: an entity's formula carries the radius",
                entity.formula().explicit("formation_radius"), 8.0D);
        context.expect("formation probe: an entity's formula carries its distance",
                entity.formula().explicit("distance"),
                Math.sqrt(context.player().distanceToSqr(Vec3.atCenterOf(controller))));
    }

    // How a figure is sampled into points: the layout is pure arithmetic, and a count that does not follow the length
    // shows up in play only as an outline with holes in it.
    private static void shape(ProbeContext context) {
        // What one stroke may say about its own paint, and what it may not: one field, written flat or as a ramp.
        FormationShape ramped = definition(context, """
                {"strokes": [{"type": "mxt:polyline", "points": [[0, 0], [1, 0]],
                  "color": [{"at": 0, "color": "#ff0000"}, {"at": 1, "color": "#0000ff"}]}]}""");
        context.check("formation probe: a ramp is read along the stroke it is on",
                ramped != null && ramped.strokes().getFirst().color().right().isPresent()
                        && ramped.strokes().getFirst().colorAt(0.0D) == 0xFF0000
                        && ramped.strokes().getFirst().colorAt(0.5D) == 0x800080
                        && ramped.strokes().getFirst().colorAt(1.0D) == 0x0000FF);
        // The window: a stroke says which part of the figure's progress it belongs to, so a figure can be drawn one
        // stroke at a time. The window has to open, and both ends live inside the progress a formation animates over.
        FormationShape windowed = definition(context, """
                {"strokes": [
                  {"type": "mxt:circle", "radius": 1, "color": "#ffffff", "start": 0.5, "end": 1},
                  {"type": "mxt:polyline", "points": [[0, 0], [1, 0]], "color": "#ffffff", "end": 0.5}
                ]}""");
        Vec3 origin = new Vec3(0.0D, 0.0D, 0.0D);
        double radius = 8.0D;
        FormationShape five = figure(context, "five");
        List<FormationShapePath.Dot> full = FormationShapePath.outline(five, origin, radius, 1.0F);
        context.check("formation probe: nothing is drawn before any progress",
                FormationShapePath.outline(five, origin, radius, 0.0F).isEmpty());
        // Vertex zero is due east, and the ring starts there, so the very first point is the +X one.
        context.check("formation probe: the figure starts due east on the ring",
                full.getFirst().position().equals(new Vec3(radius, 0.0D, 0.0D)));
        context.check("formation probe: a stroke with one colour hands that colour and its size to every point",
                five.strokes().getFirst().colorAt(0.5D) == 0xFFFFFF
                        && full.stream().allMatch(dot -> dot.color() == 0xFFFFFF)
                        && full.stream().allMatch(dot -> dot.size() == FormationStroke.Common.DEFAULT_SIZE));
        // A circle may begin past due east: the angle is written in degrees, counted the way every other angle here is.
        FormationShape turned = definition(context, """
                {"strokes": [{"type": "mxt:circle", "radius": 1, "color": "#ffffff", "start_angle": 90}]}""");
        List<FormationShapePath.Dot> turnedDots = turned == null ? List.of()
                : FormationShapePath.outline(turned, origin, radius, 1.0F);
        context.check("formation probe: a circle begins at its own angle",
                turned != null && turned.strokes().getFirst() instanceof FormationStroke.Circle circle
                        && circle.startAngle() == 90.0D && !turnedDots.isEmpty()
                        && turnedDots.getFirst().position().distanceToSqr(new Vec3(0.0D, 0.0D, radius)) < 1.0E-9D);
        // A figure is not drawn all at once unless every stroke says so: a stroke waits for its window to open, and a
        // later progress picks up the one after it without the earlier one being laid out again.
        double unit = 4.0D;
        List<FormationShapePath.Dot> early = FormationShapePath.outline(windowed, origin, unit, 0.25F);
        List<FormationShapePath.Dot> half = FormationShapePath.outline(windowed, origin, unit, 0.5F);
        List<FormationShapePath.Dot> late = FormationShapePath.outline(windowed, origin, unit, 0.75F);
        context.check("formation probe: a stroke waits for its own window before it is drawn",
                !early.isEmpty() && early.stream().allMatch(dot -> dot.position().z == 0.0D)
                        && early.stream().allMatch(dot -> dot.position().x >= 0.0D && dot.position().x <= unit));
        context.check("formation probe: one window closing and the next opening is a hand-over",
                half.size() > early.size() && half.stream().allMatch(dot -> dot.position().z == 0.0D)
                        && late.size() > half.size()
                        && late.stream().anyMatch(dot -> Math.abs(dot.position().z) > 1.0D));
        context.check("formation probe: the star stays inside the ring and the whole figure is at one height",
                full.stream().allMatch(dot -> dot.position().y == 0.0D
                        && dot.position().distanceToSqr(origin) <= radius * radius * (1.0D + 1.0E-6D)));
        context.check("formation probe: a half-drawn figure has fewer points than a complete one",
                FormationShapePath.outline(five, origin, radius, 0.5F).size() < full.size());
        // One stroke of the same length at two densities: the count follows the stroke's own spacing, and the endpoint
        // that makes the drawn line land exactly on the progress it was asked for is the extra one.
        FormationShape fine = definition(context, """
                {"strokes": [{"type": "mxt:polyline", "points": [[0, 0], [1, 0]], "color": "#ffffff",
                  "spacing": 1, "size": 1.5}]}""");
        FormationShape coarse = definition(context, """
                {"strokes": [{"type": "mxt:polyline", "points": [[0, 0], [1, 0]], "color": "#ffffff",
                  "spacing": 2}]}""");
        List<FormationShapePath.Dot> fineDots = fine == null ? List.of()
                : FormationShapePath.outline(fine, origin, radius, 1.0F);
        List<FormationShapePath.Dot> coarseDots = coarse == null ? List.of()
                : FormationShapePath.outline(coarse, origin, radius, 1.0F);
        // Eight blocks of line: one point every block is nine points, one every two blocks is five.
        context.check("formation probe: the point count follows the stroke's own spacing",
                fineDots.size() == 9 && coarseDots.size() == 5);
        context.check("formation probe: a stroke's own dust size reaches every point of it",
                fineDots.stream().allMatch(dot -> dot.size() == 1.5F)
                        && coarseDots.stream().allMatch(dot -> dot.size() == FormationStroke.Common.DEFAULT_SIZE));
        // Two strokes of one figure may be laid out differently: the gap between two points of the fine one is half the
        // coarse one's, which is what lets a dense outline and a sparse detail live in the same figure.
        FormationShape mixed = definition(context, """
                {"strokes": [
                  {"type": "mxt:polyline", "points": [[0, 0], [1, 0]], "color": "#ffffff", "spacing": 1},
                  {"type": "mxt:polyline", "points": [[0, 0], [0, 1]], "color": "#ffffff", "spacing": 4}
                ]}""");
        List<FormationShapePath.Dot> twoSpeeds = mixed == null ? List.of()
                : FormationShapePath.outline(mixed, origin, radius, 1.0F);
        context.check("formation probe: one figure can lay two strokes out at two densities",
                twoSpeeds.size() == 12
                        && twoSpeeds.stream().filter(dot -> dot.position().x > 0.0D).count() == 8
                        && twoSpeeds.stream().filter(dot -> dot.position().z > 0.0D).count() == 2);
        // The ceiling exists so a tiny spacing on a huge radius cannot flood one frame; the eight-figure has three
        // strokes to cap, so three times the per-stroke limit is the most any frame can ask for.
        context.check("formation probe: one frame is capped",
                FormationShapePath.outline(figure(context, "eight"), origin, 4096.0D, 1.0F).size()
                        <= 3 * FormationShapePath.MAX_POINTS_PER_STROKE);
        // A growing figure reaches the client as a band per tick: a band is the piece between two progress values, so
        // the leading edge moves without the outline behind it being laid out again.
        List<FormationShapePath.Dot> firstHalf = FormationShapePath.band(five, origin, radius, 0.0F, 0.5F);
        List<FormationShapePath.Dot> secondHalf = FormationShapePath.band(five, origin, radius, 0.5F, 1.0F);
        // A band is measured from its own start, so the second half begins at the ring's antipode rather than at due
        // east, and it holds less than the whole figure.
        context.check("formation probe: a band holds only the part between two progress values",
                !firstHalf.isEmpty() && firstHalf.size() < full.size()
                        && secondHalf.getFirst().position().distanceToSqr(new Vec3(-radius, 0.0D, 0.0D)) < 1.0E-9D);
        context.check("formation probe: a band that adds nothing draws nothing",
                FormationShapePath.band(five, origin, radius, 0.5F, 0.5F).isEmpty()
                        && FormationShapePath.band(five, origin, radius, 0.5F, 0.25F).isEmpty());
        // Two halves cover the figure again. Each half rounds its own ends up and the two share the seam point, so
        // together they hold a couple of points per stroke more than the whole figure - nowhere near twice it.
        int halves = firstHalf.size() + secondHalf.size();
        context.check("formation probe: consecutive bands cover the whole figure",
                halves >= full.size() && halves <= full.size() + 2 * five.strokes().size());
        // The sampler carries each point's colour, which is what lets one stroke of a figure ramp while another is flat.
        List<FormationShapePath.Dot> rampDots = ramped == null ? List.of()
                : FormationShapePath.outline(ramped, origin, radius, 1.0F);
        context.check("formation probe: the sampler hands over the colour of each point",
                !rampDots.isEmpty() && rampDots.getFirst().color() == 0xFF0000
                        && rampDots.getLast().color() == 0x0000FF);
        // An order is what the server tells a client about a figure's clock: which raise it belongs to, how much of the
        // figure already exists, how long the rest takes on the client's own clock, and how long the order stays good
        // for without another one.
        FormationDrawIn opening = FormationDrawIn.at(1000L, 1000L, 600, 10);
        context.check("formation probe: the first order of a draw-in carries nothing drawn",
                opening.raisedAt() == 1000L && opening.drawn() == 0.0F && opening.drawInTicks() == 600);
        FormationDrawIn beat = FormationDrawIn.at(1000L, 1300L, 600, 10);
        context.check("formation probe: a later order carries the rest of the draw-in",
                Math.abs(beat.drawn() - 0.5F) < 1.0E-6F && beat.drawInTicks() == 300);
        // This is the whole reason the client can own the clock: its ramp and the server's have one slope, so starting
        // from `drawn` and growing for `drawInTicks` lands on the figure at the moment the server's own ramp would.
        context.check("formation probe: the client's ramp lands where the server's does",
                Math.abs((1.0F - beat.drawn()) * 600 - beat.drawInTicks()) < 1.0E-3F);
        context.check("formation probe: a finished draw-in is a still picture",
                FormationDrawIn.at(1000L, 2000L, 600, 10).drawn() == 1.0F
                        && FormationDrawIn.at(1000L, 2000L, 600, 10).drawInTicks() == 0);
        context.check("formation probe: an array with no draw-in never animates",
                FormationDrawIn.at(1000L, 1000L, 0, 10).drawInTicks() == 0
                        && FormationDrawIn.at(0L, 60000L, 600, 10).drawInTicks() == 0);
        // The hold window follows how often orders come, so a slow interval is not a figure that blinks out between two
        // of them - and a huge one is not a figure that stands for half an hour after its array is gone.
        context.check("formation probe: the hold window follows the order interval",
                FormationDrawIn.at(0L, 0L, 600, 10).holdTicks() == 30
                        && FormationDrawIn.at(0L, 0L, 600, 60).holdTicks() == 120
                        && FormationDrawIn.at(0L, 0L, 600, 24000).holdTicks() == 200);
        boolean ordered = true;
        for (int duration : new int[]{10, 55, 600, 24000}) {
            for (int interval : new int[]{10, 30, 24000}) {
                for (long time = 0L; time <= duration + 2L * interval; time += interval) {
                    FormationDrawIn order = FormationDrawIn.at(0L, time, duration, interval);
                    ordered &= order.drawn() >= 0.0F && order.drawn() <= 1.0F
                            && order.drawInTicks() >= 0 && order.drawInTicks() <= duration
                            && order.holdTicks() > 0
                            && Math.abs((1.0F - order.drawn()) * duration - order.drawInTicks()) <= 1.0F;
                }
            }
        }
        context.check("formation probe: every order agrees with the server's own ramp", ordered);
        // Where the figure sits: the height is not a data pack field, so a probe is the only thing that can pin it.
        // The centre is still the middle of the controller block in x and z, and 0.1 above its bottom in y.
        context.check("formation probe: the figure is drawn just above the ground",
                FormationShapeDisplay.center(new BlockPos(3, 64, -5)).distanceToSqr(new Vec3(3.5D, 64.1D, -4.5D)) < 1.0E-9D);
        context.note("formation probe: " + full.size() + " points on the whole figure, " + halves + " on the two halves,"
                + " one stroke at spacing 1 is " + fineDots.size() + " points and at 2 is " + coarseDots.size()
                + ", an order half way through a 600 tick draw-in carries drawn=" + beat.drawn()
                + " and " + beat.drawInTicks() + " ticks left");
    }

    // Where an array may stand. Both definitions are tried at the same position, so the pair says the difference is
    // what the definition declares and not what the ground happens to be.
    private static void structure(ProbeContext context) {
        BlockPos spot = context.playerSpot();
        Formation bare = formation(context, """
                {"radius": 8, "structure_check": "always", "actions": [{"type": "mxt:empty"}]}""");
        Formation declared = formation(context, """
                {"radius": 8, "structure": [{"offset": [0, 0, 0], "state": "minecraft:bedrock"}],
                  "actions": [{"type": "mxt:empty"}]}""");
        if (bare == null || declared == null) return;
        ResourceHolderAttachment resources = context.player().getData(SaturnAttachments.RESOURCE_HOLDER);
        FormulaContext formula = FormulaContext.of(context.player());
        UUID owner = context.player().getUUID();
        Result<FormationInstance> refused = FormationWorldService.activate(context.level(), spot,
                ProbeDefinitions.id("probe_declared_structure"), declared, resources, formula, owner);
        context.expect("formation probe: a declared structure is checked when the array is raised",
                refused.getFailure().orElse(null), FormationWorldFailure.INVALID_STRUCTURE);
        // Whatever the first attempt left behind, the position has to be free before the second one is judged.
        FormationWorldService.deactivate(context.level(), spot);
        Identifier id = ProbeDefinitions.id("probe_bare_structure");
        SimpleContainer inventory = new SimpleContainer(new ItemStack(Items.STONE, 3));
        ItemStack pair = new ItemStack(Items.STONE, 2);
        context.check("no double reservation", FormationWorldService.activateWithMaterials(context.level(), spot,
                id, bare, resources, formula, owner, inventory, List.of(pair, pair)).getFailure().isPresent());
        context.expect("missing materials preserve inventory", inventory.getItem(0).getCount(), 3);
        Consumer<FormationEvent.Activate> cancel = event -> {
            if (event.is(id)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(cancel);
        try {
            context.check("activation veto", FormationWorldService.activateWithMaterials(context.level(), spot,
                    id, bare, resources, formula, owner, inventory, List.of(pair)).getFailure().isPresent());
            context.expect("activation veto preserves inventory", inventory.getItem(0).getCount(), 3);
        } finally {
            NeoForge.EVENT_BUS.unregister(cancel);
        }
        Formation priced = formation(context, """
                {"radius":8,"structure_check":"always","activation_costs":[{"id":"mxt_test:spirit_power","amount":3}],
                 "actions":[{"type":"mxt:empty"}]}""");
        if (priced == null) return;
        Holder<Resource> resource = context.require(SaturnResourceKeys.RESOURCE, ProbeDefinitions.SPIRIT_POWER);
        ResourceHolderAttachment account = new ResourceHolderAttachment();
        account.set(resource, 10.0);
        var interrupted = new SimpleContainer(1) {
            @Override
            public void setChanged() {
                super.setChanged();
                if (this.getItem(0).getCount() == 1) account.set(resource, 0.0);
            }
        };
        interrupted.setItem(0, new ItemStack(Items.STONE, 3));
        context.check("late exact fee failure", FormationWorldService.activateWithMaterials(context.level(), spot,
                id, priced, account, formula, owner, interrupted, List.of(pair)).getFailure().isPresent());
        context.expect("fee attempted after material debit", account.get(resource), 0.0);
        context.expect("inventory restored after late failure", interrupted.getItem(0).getCount(), 3);
        account.set(resource, 10.0);
        int[] starts = {0};
        Consumer<FormationEvent.Activated> started = event -> {
            if (event.is(id) && event.getController().equals(spot) && event.ageTicks() == 0
                    && event.activatedAt() == context.level().getGameTime()) starts[0]++;
        };
        NeoForge.EVENT_BUS.addListener(started);
        try {
            context.check("materials and activation commit", FormationWorldService.activateWithMaterials(context.level(), spot,
                    id, priced, account, formula, owner, inventory, List.of(pair)).getFailure().isEmpty());
            context.expect("activation fee charged once", account.get(resource), 7.0);
            context.expect("materials charged once", inventory.getItem(0).getCount(), 1);
            context.expect("one committed event", starts[0], 1);
        } finally {
            NeoForge.EVENT_BUS.unregister(started);
            FormationWorldService.deactivate(context.level(), spot);
        }
        Result<FormationInstance> raised = FormationWorldService.activate(context.level(), spot,
                ProbeDefinitions.id("probe_bare_structure"), bare, resources, formula, owner);
        context.check("formation probe: a formation that declares no structure goes up on bare ground",
                raised.getFailure().isEmpty());
        FormationWorldService.deactivate(context.level(), spot);
        context.check("formation probe: taking it down frees the position",
                context.level().getData(MxtAttachments.FORMATION_WORLD).get(spot).isEmpty());
    }

    // A figure of the mod's own pack, read the way the registry reads it: a missing or refused definition throws, which
    // is the point - these three files are what every formation without a pack of its own draws.
    private static FormationShape figure(ProbeContext context, String name) {
        return context.require(MxtResourceKeys.FORMATION_SHAPE, Identifier.parse("mxt:" + name)).value();
    }

    // A figure decoded straight from JSON, for the definitions that are not a file of any pack. Null is a refusal.
    private static FormationShape definition(ProbeContext context, String json) {
        return FormationShape.DIRECT_CODEC.parse(ops(context), JsonParser.parseString(json)).result().orElse(null);
    }

    private static Formation formation(ProbeContext context, String json) {
        Formation definition = Formation.DIRECT_CODEC.parse(ops(context), JsonParser.parseString(json)).result().orElse(null);
        context.check("formation probe: the fixture decodes: " + json, definition != null);
        return definition;
    }

    private static FormationInstance instance(ProbeContext context) {
        return FormationInstance.CODEC
                .parse(ops(context),
                        JsonParser.parseString("{\"formation\": \"" + ProbeDefinitions.FORMATION + "\", \"radius\": 8}"))
                .result().orElseThrow(() -> new IllegalStateException("The formation instance fixture does not decode"));
    }

    // A zone and an ability are named through holders, so every decode here needs the level's registries.
    private static RegistryOps<JsonElement> ops(ProbeContext context) {
        return RegistryOps.create(JsonOps.INSTANCE, context.registries());
    }
}
