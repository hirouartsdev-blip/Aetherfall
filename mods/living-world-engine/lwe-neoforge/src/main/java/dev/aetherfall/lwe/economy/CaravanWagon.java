package dev.aetherfall.lwe.economy;

import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.caravan.Caravan;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * O burro de carga da caravana. Perto de um jogador, quando o carroceiro tem corpo, aparece um burro comum do jogo
 * com baú, preso na guia do carroceiro: dá para ver a caravana passando com a carga. Quando a caravana volta a ser
 * só números (ninguém perto) ou termina, o burro sai junto. Se alguém matar o burro, a caravana segue sem ele.
 *
 * <p>O burro não guarda a carga de verdade (a carga fica na simulação, para não duplicar nem sumir ao salvar).
 */
public final class CaravanWagon {
    static final String TAG = "lwe_caravan";
    private static final Map<UUID, Donkey> DONKEYS = new HashMap<>();
    /** Caravanas cujo burro morreu (não volta a aparecer). */
    private static final Set<UUID> LOST = new HashSet<>();

    private CaravanWagon() {}

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 7) return;
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        var bodies = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (sim == null || bodies == null) {
            clear();
            return;
        }
        boolean enabled = EconomyConfigFile.CARAVAN_PACK_ANIMAL.get();
        Set<UUID> live = new HashSet<>();
        for (Caravan c : sim.caravans().book().all()) {
            if (c.kind() != Caravan.Kind.TRADE || c.driver().isEmpty()) continue;
            live.add(c.id());
            PersonaBody driver = bodies.body(c.driver().get()).orElse(null);
            Donkey d = DONKEYS.get(c.id());
            if (d != null && !d.isAlive()) {
                if (d.getRemovalReason() == Entity.RemovalReason.KILLED) LOST.add(c.id());
                DONKEYS.remove(c.id());
                d = null;
            }
            if (!enabled || driver == null || !driver.isAlive() || !(driver.level() instanceof ServerLevel level)) {
                if (d != null) { d.discard(); DONKEYS.remove(c.id()); }
                continue;
            }
            if (d == null && !LOST.contains(c.id()) && c.cargoCount() > 0) {
                d = EntityType.DONKEY.create(level);
                if (d == null) continue;
                d.moveTo(driver.getX() - 1.5, driver.getY(), driver.getZ() - 1.5, driver.getYRot(), 0);
                d.finalizeSpawn(level, level.getCurrentDifficultyAt(d.blockPosition()), MobSpawnType.EVENT, null);
                d.setTamed(true);
                d.setChest(true);
                d.setAge(0);
                d.addTag(TAG);
                d.setCustomName(Component.literal("Burro de carga"));
                d.setCustomNameVisible(false);
                DONKEYS.put(c.id(), d); // antes de entrar no mundo: onJoin deixa entrar só os nossos
                if (!level.addFreshEntity(d)) {
                    DONKEYS.remove(c.id());
                    continue;
                }
            }
            if (d != null) {
                if (d.distanceToSqr(driver) > 24 * 24) d.teleportTo(driver.getX() - 1, driver.getY(), driver.getZ() - 1);
                if (!d.isLeashed()) d.setLeashedTo(driver, true);
            }
        }
        for (var it = DONKEYS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!live.contains(e.getKey())) {
                e.getValue().discard(); // a caravana chegou em casa ou acabou
                it.remove();
            }
        }
        LOST.retainAll(live);
    }

    /** Burro de caravana que sobrou de uma sessão anterior (o servidor reiniciou): sai do mundo. */
    public static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof Donkey d) || !d.getTags().contains(TAG)) return;
        if (!DONKEYS.containsValue(d)) e.setCanceled(true);
    }

    public static void clear() {
        DONKEYS.clear();
        LOST.clear();
    }
}
