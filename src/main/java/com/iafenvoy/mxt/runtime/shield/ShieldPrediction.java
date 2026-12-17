package com.iafenvoy.mxt.runtime.shield;

import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.iafenvoy.mxt.network.payload.ShieldAccessS2CPayload;
import com.iafenvoy.mxt.network.payload.ShieldAttackC2SPayload;
import com.iafenvoy.mxt.network.payload.ShieldBreakS2CPayload;
import com.iafenvoy.mxt.network.payload.ShieldContactC2SPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

@EventBusSubscriber(Dist.CLIENT)
public final class ShieldPrediction {
    private static final Map<Player, Map<UUID, Byte>> ACCESS = new WeakHashMap<>();
    private static final Map<Player, ShieldContactC2SPayload> PENDING = new WeakHashMap<>();

    private ShieldPrediction() {
    }

    public static void shatter(ShieldBreakS2CPayload payload, IPayloadContext context) {
        Player player = context.player();
        EnergyShield shield = payload.shield().value();
        ShieldBurst.emit(player.getEyePosition(), payload.center(), shield, (pos, velocity) ->
                player.level().addParticle(shield.effects().particle(), pos.x, pos.y, pos.z, velocity.x, velocity.y, velocity.z));
    }

    public static void receive(ShieldAccessS2CPayload payload, IPayloadContext context) {
        ACCESS.put(context.player(), payload.permissions());
    }

    private static ShieldService.@Nullable Hit target(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator() || mc.getCameraEntity() != player) return null;
        Map<UUID, Byte> permissions = ACCESS.get(player);
        if (permissions == null) return null;
        ShieldService.Hit hit = ShieldService.aim(player, permissions);
        if (hit == null || mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.MISS) return hit;
        Vec3 eye = player.getEyePosition();
        return eye.distanceToSqr(hit.point()) < eye.distanceToSqr(mc.hitResult.getLocation()) ? hit : null;
    }

    public static boolean blocksMining(Minecraft mc) {
        return mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK && target(mc) != null;
    }

    @SubscribeEvent
    public static void attack(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;
        Minecraft mc = Minecraft.getInstance();
        ShieldService.Hit hit = target(mc);
        if (hit == null) return;
        event.setCanceled(true);
        LocalPlayer player = mc.player;
        // A fast turn and click can precede the next regular rotation packet.
        player.connection.send(new ServerboundMovePlayerPacket.Rot(player.getYRot(), player.getXRot(),
                player.onGround(), player.horizontalCollision));
        ClientPacketDistributor.sendToServer(new ShieldAttackC2SPayload(hit.field().id()));
        player.resetAttackStrengthTicker();
    }

    public static Vec3 clip(Player player, Vec3 motion) {
        Map<UUID, Byte> permissions = ACCESS.get(player);
        if (permissions == null || permissions.isEmpty() || motion.lengthSqr() == 0) return motion;
        ShieldService.Stop stop = ShieldService.predict(player, motion, permissions);
        if (stop == null) return motion;
        PENDING.put(player, new ShieldContactC2SPayload(stop.field(), motion));
        return stop.motion();
    }

    // Vanilla sends the clipped position during the local player's tick.
    @SubscribeEvent
    public static void flush(ClientTickEvent.Post event) {
        if (PENDING.isEmpty()) return;
        ShieldContactC2SPayload report = PENDING.get(Minecraft.getInstance().player);
        PENDING.clear();
        if (report != null) ClientPacketDistributor.sendToServer(report);
    }
}
