package dev.aetherfall.lwe.combat.raid;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.combat.RaidRules;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Quem decide quando a vila manda aventureiros é a parte das vilas; até ela assumir, esta regra simples manda: a partir
 * do nível Vila, com 3 lutadores ou mais, a cada {@code combat.adventureEveryDays} dias a vila manda um grupo à masmorra
 * mais perto (até 96 blocos). Com força bastante, entra para limpar e saquear; senão, tapa as entradas. Masmorra já
 * limpa ou tapada não é visitada de novo (até reiniciar o servidor).
 */
public final class AdventureScheduler {
    static final int RADIUS = 96;
    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();
    private static final Set<String> DONE = ConcurrentHashMap.newKeySet();

    private AdventureScheduler() {}

    static {
        DungeonRaid.addResultListener(o -> {
            // Limpa, tapada ou sem caminho: não volta lá. Recuou ou faltou material: tenta de novo outro dia.
            if (o.result() != DungeonRaid.Result.RETREATED && o.result() != DungeonRaid.Result.FAILED_NO_MATERIAL) DONE.add(o.targetId());
        });
    }

    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        int days = LweConfig.ADVENTURE_EVERY_DAYS.get();
        if (days <= 0 || now % 1200 != 600) return;
        var sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return;
        for (Settlement s : sim.communities().settlements()) {
            if (s.tier().ordinal() < SettlementTier.VILLAGE.ordinal()) continue;
            if (!s.center().dimension().equals(DimensionKeys.dimension(level))) continue;
            Long last = LAST.get(s.id());
            if (last == null) { // vila que o servidor acabou de ver: a primeira saída é depois de um dia, não na hora
                LAST.put(s.id(), now - (days - 1) * 24000L);
                continue;
            }
            if (now - last < days * 24000L) continue;
            if (sendNow(level, s, now)) LAST.put(s.id(), now);
        }
    }

    /** Manda já o grupo da vila à masmorra mais perto (também usado pelo comando). Devolve se saiu. */
    public static boolean sendNow(ServerLevel level, Settlement s, long now) {
        return sendNow(level, s, now, null);
    }

    /** {@code forced}: modo escolhido por quem mandou (comando de teste), em vez de pela força da vila. */
    public static boolean sendNow(ServerLevel level, Settlement s, long now, @org.jetbrains.annotations.Nullable RaidRules.Mode forced) {
        BlockPos c = DimensionKeys.blockPos(s.center());
        for (DungeonRaid.Target t : DungeonFinder.near(level, s.id(), c, RADIUS)) {
            if (DONE.contains(t.id()) || DungeonRaid.active(t.id())) continue;
            double strength = DungeonRaid.strength(s.id());
            RaidRules.Mode mode = forced != null ? forced : RaidRules.decide(strength, t.spawners().size()) == RaidRules.Mode.CLEAR ? RaidRules.Mode.ADVENTURE : RaidRules.Mode.SEAL;
            if (DungeonRaid.request(level, t, mode)) {
                LivingWorld.LOG.info("Living World: {} manda aventureiros a {} ({}, força {})", s.name(), t.id(),
                        mode == RaidRules.Mode.SEAL ? "tapar" : "explorar", String.format(java.util.Locale.ROOT, "%.1f", strength));
                return true;
            }
            // Não deu para esta (gente longe dela): tenta a próxima.
        }
        return false;
    }
}
