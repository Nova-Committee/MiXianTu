package com.iafenvoy.mxt.render.entity;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.data.npc.NpcAppearance;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.ARGB;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.jspecify.annotations.NonNull;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.stream.IntStream;

@EventBusSubscriber(Dist.CLIENT)
public final class CultivatorSkins extends SimplePreparableReloadListener<Map<Identifier, int[]>> {
    private static final String FOLDER = "textures/entity/cultivator";
    private static final int SIZE = 64;
    private static final int CACHE_SIZE = 128;
    private static final int UPLOADS_PER_FRAME = 2;
    private static final Identifier WIDE_FALLBACK = Identifier.fromNamespaceAndPath("mxt", FOLDER + "/fallback.png");
    private static final Identifier SLIM_FALLBACK = Identifier.fromNamespaceAndPath("mxt", FOLDER + "/fallback_slim.png");
    private static final Identifier[] SLOTS = IntStream.range(0, CACHE_SIZE)
            .mapToObj(index -> Identifier.fromNamespaceAndPath("mxt", "dynamic/cultivator/skin_" + index))
            .toArray(Identifier[]::new);
    private static final CultivatorSkins INSTANCE = new CultivatorSkins();
    private final LinkedHashMap<Skin, Integer> cache = new LinkedHashMap<>(16, 0.75F, true);
    private final LinkedHashSet<Skin> pending = new LinkedHashSet<>();
    private final BitSet visibleSlots = new BitSet(CACHE_SIZE);
    private Map<Identifier, int[]> layers = Map.of();
    private int nextSlot;

    @SubscribeEvent
    public static void register(AddClientReloadListenersEvent event) {
        event.addListener(Identifier.fromNamespaceAndPath("mxt", "cultivator_skins"), INSTANCE);
    }

    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        INSTANCE.uploadPending();
        INSTANCE.visibleSlots.clear();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        INSTANCE.clear();
    }

    static Identifier resolve(NpcAppearance appearance) {
        Skin key = Skin.of(appearance);
        Integer slot = INSTANCE.cache.get(key);
        if (slot != null) {
            INSTANCE.visibleSlots.set(slot);
            return SLOTS[slot];
        }
        if (INSTANCE.pending.size() < CACHE_SIZE)
            INSTANCE.pending.add(key);
        return key.slim() ? SLIM_FALLBACK : WIDE_FALLBACK;
    }

    @Override
    protected @NonNull Map<Identifier, int[]> prepare(@NonNull ResourceManager manager, @NonNull ProfilerFiller profiler) {
        Map<Identifier, int[]> result = new HashMap<>();
        manager.listResources(FOLDER, id -> id.getPath().endsWith(".png")).forEach((id, resource) -> {
            try (InputStream stream = resource.open(); NativeImage image = NativeImage.read(stream)) {
                if (image.getWidth() != SIZE || image.getHeight() != SIZE) return;
                int[] pixels = new int[SIZE * SIZE];
                for (int y = 0; y < SIZE; y++)
                    for (int x = 0; x < SIZE; x++) pixels[y * SIZE + x] = image.getPixel(x, y);
                result.put(id, pixels);
            } catch (IOException exception) {
                MiXianTu.LOGGER.warn("Could not read NPC skin layer {}", id, exception);
            }
        });
        return Map.copyOf(result);
    }

    @Override
    protected void apply(@NonNull Map<Identifier, int[]> layers, @NonNull ResourceManager manager, @NonNull ProfilerFiller profiler) {
        this.clear();
        this.layers = layers;
    }

    private void clear() {
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        this.cache.values().forEach(slot -> textures.release(SLOTS[slot]));
        this.cache.clear();
        this.pending.clear();
        this.visibleSlots.clear();
        this.nextSlot = 0;
    }

    private void uploadPending() {
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        for (int uploaded = 0; uploaded < UPLOADS_PER_FRAME && !this.pending.isEmpty(); uploaded++) {
            Map.Entry<Skin, Integer> evicted = this.nextSlot < CACHE_SIZE ? null : this.cache.entrySet().stream()
                    .filter(entry -> !this.visibleSlots.get(entry.getValue())).findFirst().orElse(null);
            if (this.nextSlot == CACHE_SIZE && evicted == null) return;
            Skin skin = this.pending.removeFirst();
            if (this.cache.containsKey(skin)) continue;
            int[] pixels = this.compose(skin);
            if (pixels == null) continue;
            int slot;
            if (evicted == null) slot = this.nextSlot++;
            else {
                slot = evicted.getValue();
                this.cache.remove(evicted.getKey());
                textures.release(SLOTS[slot]);
            }
            NativeImage image = new NativeImage(SIZE, SIZE, false);
            for (int y = 0; y < SIZE; y++)
                for (int x = 0; x < SIZE; x++) image.setPixel(x, y, pixels[y * SIZE + x]);
            DynamicTexture texture = new DynamicTexture(() -> SLOTS[slot].toString(), image);
            textures.register(SLOTS[slot], texture);
            this.cache.put(skin, slot);
            this.visibleSlots.set(slot);
        }
    }

    private int[] compose(Skin key) {
        int[] body = this.pixels("skin", key.skin(), key.slim());
        if (body == null)
            body = this.pixels("skin", Optional.of(Identifier.fromNamespaceAndPath("mxt", "warm")), key.slim());
        if (body == null) return null;
        int[] result = body.clone();
        blend(result, this.pixels("face", key.face(), key.slim()), null, key.palette());
        blend(result, this.pixels("hair", key.hair(), key.slim()), null, key.palette());
        blend(result, this.pixels("outfit", key.outfit(), key.slim()),
                this.pixels("outfit", key.outfit().map(id -> id.withSuffix("_mask")), key.slim()), key.palette());
        return result;
    }

    private int[] pixels(String kind, Optional<Identifier> part, boolean slim) {
        if (part.isEmpty()) return null;
        Identifier id = part.get();
        String path = FOLDER + "/" + kind + "/" + id.getPath();
        if (slim) {
            int[] variant = this.layers.get(Identifier.fromNamespaceAndPath(id.getNamespace(), path + "_slim.png"));
            if (variant != null) return variant;
        }
        return this.layers.get(Identifier.fromNamespaceAndPath(id.getNamespace(), path + ".png"));
    }

    private static void blend(int[] target, int[] layer, int[] mask, NpcAppearance.Palette palette) {
        if (layer == null) return;
        for (int i = 0; i < target.length; i++) {
            int source = layer[i];
            int alpha = ARGB.alpha(source);
            if (alpha == 0) continue;
            if (mask != null && (mask[i] & 0xFFFFFF) != 0) {
                int rgb = ARGB.red(mask[i]) != 0 ? palette.fabric() : ARGB.green(mask[i]) != 0 ? palette.trim() : palette.detail();
                int shade = ARGB.red(source);
                source = ARGB.color(alpha, ARGB.red(rgb) * shade / 255, ARGB.green(rgb) * shade / 255, ARGB.blue(rgb) * shade / 255);
            }
            if (alpha == 255) target[i] = source;
            else if (ARGB.alpha(target[i]) == 0) target[i] = source;
            else {
                int bottom = target[i];
                int behind = ARGB.alpha(bottom) * (255 - alpha) / 255;
                int total = alpha + behind;
                target[i] = ARGB.color(total, (ARGB.red(source) * alpha + ARGB.red(bottom) * behind) / total,
                        (ARGB.green(source) * alpha + ARGB.green(bottom) * behind) / total,
                        (ARGB.blue(source) * alpha + ARGB.blue(bottom) * behind) / total);
            }
        }
    }

    private record Skin(boolean slim, Optional<Identifier> skin, Optional<Identifier> face, Optional<Identifier> hair,
                        Optional<Identifier> outfit, NpcAppearance.Palette palette) {
        static Skin of(NpcAppearance look) {
            return new Skin(look.slim(), look.skin().or(() -> Optional.of(Identifier.fromNamespaceAndPath("mxt", "warm"))),
                    look.face().or(() -> Optional.of(Identifier.fromNamespaceAndPath("mxt", "gentle"))),
                    look.hair().or(() -> Optional.of(Identifier.fromNamespaceAndPath("mxt", "topknot"))),
                    look.outfit().or(() -> Optional.of(Identifier.fromNamespaceAndPath("mxt", "traveler"))), look.palette());
        }
    }
}
