package com.iafenvoy.mxt.attachment;

import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public final class ShieldAttachment {
    public static final MapCodec<ShieldAttachment> CODEC = Field.CODEC.listOf().fieldOf("fields").xmap(ShieldAttachment::new, ShieldAttachment::fields);
    private List<Field> fields;
    private final Set<Contact> contacts = new HashSet<>();
    private final Map<ServerPlayer, Map<UUID, Byte>> sent = new WeakHashMap<>();
    private final Map<ServerPlayer, Long> reports = new WeakHashMap<>();
    private final Map<ServerPlayer, Long> attacks = new WeakHashMap<>();
    private long tick;

    public boolean acceptAttack(ServerPlayer player, long time) {
        return !Objects.equals(this.attacks.put(player, time), time);
    }

    public void retainPlayers(List<ServerPlayer> players) {
        this.sent.keySet().retainAll(players);
    }

    public boolean changed(ServerPlayer player, Map<UUID, Byte> permissions) {
        return !permissions.equals(this.sent.put(player, permissions));
    }

    public boolean acceptReport(ServerPlayer player, long time) {
        return !Objects.equals(this.reports.put(player, time), time);
    }

    public ShieldAttachment() {
        this(List.of());
    }

    private ShieldAttachment(List<Field> fields) {
        this.fields = List.copyOf(fields);
    }

    public List<Field> fields() {
        return this.fields;
    }

    public void setFields(List<Field> fields) {
        if (fields.isEmpty()) this.sent.clear();
        this.fields = List.copyOf(fields);
    }

    public boolean firstContact(long time, UUID field, int entity) {
        if (this.tick != time) {
            this.contacts.clear();
            this.tick = time;
        }
        return this.contacts.add(new Contact(field, entity));
    }

    private record Contact(UUID field, int entity) {
    }

    public record Field(UUID id, UUID owner, Holder<EnergyShield> shield, Vec3 origin, long expires, int remaining) {
        private static final Codec<Field> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Field::id), UUIDUtil.CODEC.fieldOf("owner").forGetter(Field::owner),
                EnergyShield.CODEC.fieldOf("shield").forGetter(Field::shield), Vec3.CODEC.fieldOf("origin").forGetter(Field::origin),
                Codec.LONG.fieldOf("expires").forGetter(Field::expires), Codec.INT.fieldOf("remaining").forGetter(Field::remaining)
        ).apply(i, Field::new));
    }
}
