package com.iafenvoy.mxt.data.npc;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.NonNull;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public record NpcAppearance(boolean slim, Optional<Identifier> skin, Optional<Identifier> face,
                            Optional<Identifier> hair, Optional<Identifier> outfit, Palette palette,
                            Map<Slot, Identifier> accessories) {
    public static final NpcAppearance DEFAULT = new NpcAppearance(false, Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Palette.DEFAULT, Map.of());

    public static final Codec<NpcAppearance> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("slim", false).forGetter(NpcAppearance::slim),
            Identifier.CODEC.optionalFieldOf("skin").forGetter(NpcAppearance::skin),
            Identifier.CODEC.optionalFieldOf("face").forGetter(NpcAppearance::face),
            Identifier.CODEC.optionalFieldOf("hair").forGetter(NpcAppearance::hair),
            Identifier.CODEC.optionalFieldOf("outfit").forGetter(NpcAppearance::outfit),
            Palette.CODEC.optionalFieldOf("palette", Palette.DEFAULT).forGetter(NpcAppearance::palette),
            Codec.unboundedMap(Slot.CODEC, Identifier.CODEC).optionalFieldOf("accessories", Map.of()).forGetter(NpcAppearance::accessories)
    ).apply(i, NpcAppearance::new));

    public static final StreamCodec<ByteBuf, NpcAppearance> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public NpcAppearance {
        accessories = Map.copyOf(accessories);
    }

    public enum Slot implements StringRepresentable {
        HEAD, CHEST, WAIST, BACK;

        public static final Codec<Slot> CODEC = StringRepresentable.fromEnum(Slot::values);

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    public record Palette(int fabric, int trim, int detail) {
        private static final Codec<Integer> RGB = Codec.intRange(0, 0xFFFFFF);
        public static final Palette DEFAULT = new Palette(0x535F6C, 0xA38B64, 0xDDD6BD);
        public static final Codec<Palette> CODEC = RecordCodecBuilder.create(i -> i.group(
                RGB.fieldOf("fabric").forGetter(Palette::fabric),
                RGB.fieldOf("trim").forGetter(Palette::trim),
                RGB.fieldOf("detail").forGetter(Palette::detail)
        ).apply(i, Palette::new));
    }
}
