package com.iafenvoy.mxt.data.shield;

import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryFixedCodec;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.NonNull;

import java.util.Locale;

public record EnergyShield(double radius, boolean follow, int duration, Access entry, Access exit,
                           int durability, EntityAction contact, EntityAction projectile,
                           EntityAction broken, int color, boolean cracks, Effects effects) {
    public static final Codec<Holder<EnergyShield>> CODEC = RegistryFixedCodec.create(MxtResourceKeys.ENERGY_SHIELD);
    public static final Codec<EnergyShield> DIRECT_CODEC = RecordCodecBuilder.<EnergyShield>create(i -> i.group(
            Codec.doubleRange(1, 1024).fieldOf("radius").forGetter(EnergyShield::radius),
            Codec.BOOL.optionalFieldOf("follow", false).forGetter(EnergyShield::follow),
            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("duration").forGetter(EnergyShield::duration),
            Access.CODEC.optionalFieldOf("entry", Access.FRIENDS).forGetter(EnergyShield::entry),
            Access.CODEC.optionalFieldOf("exit", Access.FRIENDS).forGetter(EnergyShield::exit),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("durability", 0).forGetter(EnergyShield::durability),
            EntityAction.optionalCodec("on_contact").forGetter(EnergyShield::contact),
            EntityAction.optionalCodec("on_projectile").forGetter(EnergyShield::projectile),
            EntityAction.optionalCodec("on_break").forGetter(EnergyShield::broken),
            Codec.intRange(0, 0xffffff).fieldOf("color").forGetter(EnergyShield::color),
            Codec.BOOL.optionalFieldOf("cracks", true).forGetter(EnergyShield::cracks),
            Effects.CODEC.forGetter(EnergyShield::effects)
    ).apply(i, EnergyShield::new)).validate(s -> !Double.isFinite(s.radius) || s.follow && s.radius > 64
            ? DataResult.error(() -> "Expected finite radius <= 64 for following shields or <= 1024 for fixed shields")
            : DataResult.success(s));

    public record Effects(Holder<SoundEvent> hitSound, Holder<SoundEvent> breakSound,
                          ParticleOptions particle, int count, float speed) {
        private static final MapCodec<Effects> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                SoundEvent.CODEC.optionalFieldOf("hit_sound", BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.HEAVY_CORE_PLACE)).forGetter(Effects::hitSound),
                SoundEvent.CODEC.optionalFieldOf("break_sound", BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.GLASS_BREAK)).forGetter(Effects::breakSound),
                ParticleTypes.CODEC.optionalFieldOf("break_particle", ParticleTypes.END_ROD).forGetter(Effects::particle),
                Codec.intRange(0, 1024).optionalFieldOf("break_particle_count", 128).forGetter(Effects::count),
                Codec.floatRange(0, 4).optionalFieldOf("break_particle_speed", 0.15F).forGetter(Effects::speed)
        ).apply(i, Effects::new));
    }

    public enum Access implements StringRepresentable {
        NONE, OWNER, FRIENDS;

        private static final Codec<Access> CODEC = StringRepresentable.fromEnum(Access::values);

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }
}
