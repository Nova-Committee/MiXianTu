package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.runtime.cultivation.CultivationAdvance.Receipt;
import com.iafenvoy.mxt.runtime.cultivation.CultivationAdvance.Request;
import com.iafenvoy.mxt.runtime.cultivation.CultivationAdvance.Stop;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.*;

final class CultivationLedger extends SavedData {
    private static final Codec<Map<Identifier, Double>> AMOUNTS = Codec.unboundedMap(Identifier.CODEC, Codec.DOUBLE);
    private static final Codec<Request> REQUEST = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("operation").forGetter(Request::operation),
            UUIDUtil.CODEC.fieldOf("member").forGetter(Request::member),
            Codec.LONG.fieldOf("from").forGetter(Request::from),
            Codec.LONG.fieldOf("until").forGetter(Request::until)
    ).apply(i, Request::new));
    private static final Codec<Receipt> RECEIPT = RecordCodecBuilder.create(i -> i.group(
            REQUEST.fieldOf("request").forGetter(Receipt::request),
            Codec.LONG.fieldOf("advanced").forGetter(Receipt::advanced),
            Codec.STRING.xmap(Stop::valueOf, Stop::name).fieldOf("stop").forGetter(Receipt::stop),
            AMOUNTS.fieldOf("progress").forGetter(Receipt::progress),
            AMOUNTS.fieldOf("resources").forGetter(Receipt::resources),
            AMOUNTS.fieldOf("fees").forGetter(Receipt::fees)
    ).apply(i, Receipt::new));
    private static final Codec<CultivationLedger> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING.xmap(UUID::fromString, UUID::toString), Codec.LONG).fieldOf("clocks").forGetter(l -> l.clocks),
            RECEIPT.listOf().fieldOf("receipts").forGetter(l -> List.copyOf(l.receipts.values()))
    ).apply(i, CultivationLedger::new));
    static final SavedDataType<CultivationLedger> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "cultivation_ledger"), () -> new CultivationLedger(Map.of(), List.of()), CODEC);

    private final Map<UUID, Long> clocks;
    final Map<Request, Receipt> receipts = new LinkedHashMap<>();
    final Set<UUID> busy = new HashSet<>();
    private final Map<UUID, Long> lastTick = new HashMap<>();

    private CultivationLedger(Map<UUID, Long> clocks, List<Receipt> receipts) {
        this.clocks = new HashMap<>(clocks);
        for (Receipt receipt : receipts) this.receipts.put(receipt.request(), receipt);
    }

    static CultivationLedger get(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("Cultivation requires the server thread");
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    long clock(UUID member) {
        return this.clocks.getOrDefault(member, 0L);
    }

    long nextTick(UUID member, long now) {
        return this.lastTick.getOrDefault(member, -1L) == now ? now + 1 : now;
    }

    void normal(UUID member, long now) {
        this.lastTick.put(member, now);
        this.clocks.merge(member, 1L, Long::sum);
        this.setDirty();
    }

    void record(Receipt receipt) {
        this.receipts.put(receipt.request(), receipt);
        if (receipt.advanced() > 0) this.clocks.put(receipt.request().member(), receipt.end());
        this.setDirty();
    }
}
