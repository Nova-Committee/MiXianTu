package com.iafenvoy.mxt.runtime.npc;

import com.iafenvoy.mxt.attachment.NpcAttachment;
import com.iafenvoy.mxt.data.cultivation.Technique;
import com.iafenvoy.mxt.data.npc.NpcProfile;
import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.event.NpcInteractionEvent;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtDatapackRegistries;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.cultivation.TechniqueService;
import com.iafenvoy.saturn.util.DefinitionText;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.*;
import java.util.stream.Collectors;

@EventBusSubscriber
public final class NpcInteractions {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final int SESSION_TICKS = 200;

    private NpcInteractions() {
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        SESSIONS.remove(event.getEntity().getUUID());
    }

    static void invalidate(Mob npc) {
        ResourceKey<Level> dimension = npc.level().dimension();
        SESSIONS.values().removeIf(session -> session.npc().equals(npc.getUUID()) && session.dimension().equals(dimension));
    }

    @SubscribeEvent
    public static void interact(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof Mob npc)
                || npc instanceof CultivatorEntity || event.getHand() != InteractionHand.MAIN_HAND
                || !player.getMainHandItem().isEmpty()) return;
        if (npc.getExistingData(MxtAttachments.NPC).map(NpcAttachment::profile).isEmpty()) return;
        if (greet(player, npc)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    public static boolean greet(ServerPlayer player, Mob npc) {
        if (!nearby(player, npc)) return false;
        ServerLevel level = player.level();
        SESSIONS.remove(player.getUUID());
        NpcAttachment data = npc.getExistingData(MxtAttachments.NPC).orElse(null);
        Holder<NpcProfile> profile = data == null ? null : NpcService.profile(level, data);
        Component title = profile == null ? npc.getDisplayName() : DefinitionText.nameOrId(profile);
        if (NeoForge.EVENT_BUS.post(new NpcInteractionEvent.Pre(player, npc, null)).isCanceled()) return true;
        player.sendSystemMessage(Component.translatable("message.mxt.npc.greet", title));
        NeoForge.EVENT_BUS.post(new NpcInteractionEvent.Post(player, npc, null));
        if (profile == null) return true;
        if (data.favor(player.getUUID()) < profile.value().minimumTeachFavor()) return true;
        List<Holder<Technique>> learned = npc.getData(MxtAttachments.TECHNIQUE).learnedTechniques();
        List<Holder<Technique>> choices = profile.value().teach().stream().distinct().filter(learned::contains).toList();
        if (choices.isEmpty()) return true;
        long nonce = player.getRandom().nextLong() & Long.MAX_VALUE;
        Set<Identifier> ids = choices.stream().map(HolderHelper::id).collect(Collectors.toUnmodifiableSet());
        SESSIONS.put(player.getUUID(), new Session(nonce, npc.getUUID(), level.dimension(), profile.value(),
                level.getGameTime() + SESSION_TICKS, ids));
        for (Holder<Technique> technique : choices) {
            Identifier id = HolderHelper.id(technique);
            player.sendSystemMessage(Component.translatable("message.mxt.npc.teach", DefinitionText.nameOrId(technique))
                    .withStyle(style -> style.withUnderlined(true).withClickEvent(new ClickEvent.RunCommand("/mxt npc teach " + nonce + " " + id))));
        }
        return true;
    }

    public static boolean teach(ServerPlayer player, long nonce, Identifier id) {
        Session session = SESSIONS.get(player.getUUID());
        ServerLevel level = player.level();
        if (session == null || session.nonce() != nonce || !session.choices().contains(id))
            return fail(player);
        SESSIONS.remove(player.getUUID());
        if (session.expires() <= level.getGameTime() || !session.dimension().equals(level.dimension())
                || !(level.getEntity(session.npc()) instanceof Mob npc) || !nearby(player, npc))
            return fail(player);
        NpcAttachment data = npc.getExistingData(MxtAttachments.NPC).orElse(null);
        Holder<NpcProfile> profile = data == null ? null : NpcService.profile(level, data);
        Holder<Technique> technique = MxtDatapackRegistries.holder(level.registryAccess(), MxtResourceKeys.TECHNIQUE, id).orElse(null);
        if (profile == null || profile.value() != session.profile() || technique == null
                || data.favor(player.getUUID()) < profile.value().minimumTeachFavor()
                || !profile.value().teach().contains(technique)
                || !npc.getData(MxtAttachments.TECHNIQUE).learnedTechniques().contains(technique))
            return fail(player);
        if (NeoForge.EVENT_BUS.post(new NpcInteractionEvent.Pre(player, npc, technique)).isCanceled()
                || TechniqueService.learn(player, player.getData(MxtAttachments.TECHNIQUE), technique, FormulaContext.of(player)).getFailure().isPresent())
            return fail(player);
        data.setFavor(player.getUUID(), data.favor(player.getUUID()) + 1);
        NeoForge.EVENT_BUS.post(new NpcInteractionEvent.Post(player, npc, technique));
        player.sendSystemMessage(Component.translatable("message.mxt.npc.learned", DefinitionText.nameOrId(technique)));
        return true;
    }

    private static boolean fail(ServerPlayer player) {
        player.sendSystemMessage(Component.translatable("message.mxt.npc.teach_failed"));
        return false;
    }

    private static boolean nearby(ServerPlayer player, Mob npc) {
        return !player.isSpectator() && player.level() == npc.level() && npc.isAlive()
                && player.isWithinEntityInteractionRange(npc, 0.0D) && player.hasLineOfSight(npc);
    }

    private record Session(long nonce, UUID npc, ResourceKey<Level> dimension, NpcProfile profile, long expires,
                           Set<Identifier> choices) {
    }
}
