package dev.aetherfall.lwe.combat.raid;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Baús do Lootr que os NPCs já saquearam (cada baú dá uma cópia só para os NPCs, como para cada jogador). Não vai no
 * save: depois de reiniciar, um grupo pode tirar outra cópia (raro; aceitável).
 */
final class LootedByNpc {
    private static final Map<ServerLevel, Set<BlockPos>> DONE = new WeakHashMap<>();

    private LootedByNpc() {}

    /** Marca como saqueado; devolve se já estava. */
    static synchronized boolean mark(ServerLevel level, BlockPos p) {
        return !DONE.computeIfAbsent(level, l -> ConcurrentHashMap.newKeySet()).add(p.immutable());
    }
}
