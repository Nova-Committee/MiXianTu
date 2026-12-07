package com.iafenvoy.mxt.event;

import com.iafenvoy.mxt.data.cultivation.Technique;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import org.jetbrains.annotations.Nullable;

public abstract class NpcInteractionEvent extends Event {
    private final ServerPlayer player;
    private final Mob npc;
    private final @Nullable Holder<Technique> technique;

    protected NpcInteractionEvent(ServerPlayer player, Mob npc, @Nullable Holder<Technique> technique) {
        this.player = player;
        this.npc = npc;
        this.technique = technique;
    }

    public ServerPlayer player() {
        return this.player;
    }

    public Mob npc() {
        return this.npc;
    }

    public @Nullable Holder<Technique> technique() {
        return this.technique;
    }

    public static final class Pre extends NpcInteractionEvent implements ICancellableEvent {
        public Pre(ServerPlayer player, Mob npc, @Nullable Holder<Technique> technique) {
            super(player, npc, technique);
        }
    }

    public static final class Post extends NpcInteractionEvent {
        public Post(ServerPlayer player, Mob npc, @Nullable Holder<Technique> technique) {
            super(player, npc, technique);
        }
    }
}
