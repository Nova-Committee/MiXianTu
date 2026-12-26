package com.iafenvoy.mxt.data.ability.type;

import com.iafenvoy.mxt.data.flight.FlightAltitude;
import com.iafenvoy.mxt.data.flight.builtin.UnlimitedFlightAltitude;
import com.iafenvoy.saturn.data.ability.AbilityType;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.data.cost.Cost;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import com.iafenvoy.saturn.util.formula.number.Constant;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Optional;

public record FreeFlightAbilityType(int priority, Speeds speeds, FlightAltitude altitude, double softLimit,
                                    EntityCondition conditions, Fees fees, FailurePolicy failurePolicy,
                                    double descentSpeedOnFailure, boolean allowHover) implements AbilityType {
    public static final MapCodec<FreeFlightAbilityType> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.INT.optionalFieldOf("priority", 0).forGetter(FreeFlightAbilityType::priority),
            Speeds.CODEC.forGetter(FreeFlightAbilityType::speeds),
            FlightAltitude.CODEC.optionalFieldOf("altitude", UnlimitedFlightAltitude.INSTANCE).forGetter(FreeFlightAbilityType::altitude),
            Codec.doubleRange(0, 256).optionalFieldOf("soft_limit", 4.0).forGetter(FreeFlightAbilityType::softLimit),
            EntityCondition.optionalCodec("conditions").forGetter(FreeFlightAbilityType::conditions),
            Fees.CODEC.forGetter(FreeFlightAbilityType::fees),
            FailurePolicy.CODEC.optionalFieldOf("failure_policy", FailurePolicy.SAFE_DESCENT).forGetter(FreeFlightAbilityType::failurePolicy),
            Codec.doubleRange(0.5, 12).optionalFieldOf("descent_speed_on_failure", 3.0).forGetter(FreeFlightAbilityType::descentSpeedOnFailure),
            Codec.BOOL.optionalFieldOf("allow_hover", true).forGetter(FreeFlightAbilityType::allowHover)
    ).apply(i, FreeFlightAbilityType::new));

    @Override
    public MapCodec<FreeFlightAbilityType> codec() {
        return CODEC;
    }

    public record Speeds(NumberProvider horizontal, NumberProvider vertical, Optional<NumberProvider> ascent,
                         Optional<NumberProvider> descent, NumberProvider sprint, NumberProvider maximum) {
        private static final MapCodec<Speeds> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                number("horizontal_speed", 6).forGetter(Speeds::horizontal),
                number("vertical_speed", 6).forGetter(Speeds::vertical),
                NumberProvider.CODEC.optionalFieldOf("ascent_speed").forGetter(Speeds::ascent),
                NumberProvider.CODEC.optionalFieldOf("descent_speed").forGetter(Speeds::descent),
                number("sprint_multiplier", 2).forGetter(Speeds::sprint),
                number("max_horizontal_speed", 64).forGetter(Speeds::maximum)
        ).apply(i, Speeds::new));
    }

    public record Fees(List<Cost> takeoff, int interval, NumberProvider hoverMultiplier,
                       NumberProvider sprintMultiplier) {
        private static final MapCodec<Fees> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Cost.LIST_CODEC.optionalFieldOf("takeoff_costs", List.of()).forGetter(Fees::takeoff),
                Codec.intRange(1, 1200).optionalFieldOf("cost_interval", 20).forGetter(Fees::interval),
                number("hover_cost_multiplier", 1).forGetter(Fees::hoverMultiplier),
                number("sprint_cost_multiplier", 1).forGetter(Fees::sprintMultiplier)
        ).apply(i, Fees::new));
    }

    public enum FailurePolicy implements StringRepresentable {
        SAFE_DESCENT("safe_descent"), IMMEDIATE("immediate"), FREE_FALL("free_fall");

        private static final Codec<FailurePolicy> CODEC = StringRepresentable.fromEnum(FailurePolicy::values);
        private final String name;

        FailurePolicy(String name) {
            this.name = name;
        }

        @Override
        public @NonNull String getSerializedName() {
            return this.name;
        }
    }

    private static MapCodec<NumberProvider> number(String name, double fallback) {
        return NumberProvider.CODEC.optionalFieldOf(name, new Constant(fallback));
    }
}
