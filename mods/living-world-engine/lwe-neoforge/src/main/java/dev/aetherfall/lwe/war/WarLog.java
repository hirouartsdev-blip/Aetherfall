package dev.aetherfall.lwe.war;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.SimEvents;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/**
 * Conta no log (e aos administradores, no chat) o que acontece nas guerras: tropas saindo, guerras
 * declaradas, batalhas e retornos. Só informa; não muda nada.
 */
public final class WarLog {
    private WarLog() {}

    public static void attach(MinecraftServer server, WorldSim sim) {
        sim.bus().subscribe(SimEvents.RaidLaunched.class, e -> say(server, "§c⚔§r %s mandou %d lutadores atacar %s",
                name(sim, e.home()), e.members(), name(sim, e.target())));
        sim.bus().subscribe(SimEvents.WarDeclared.class, e -> say(server, "§c⚔§r Guerra: %s × %s",
                sim.definitions().civilization(e.a()).map(c -> c.name()).orElse(e.a().toString()),
                sim.definitions().civilization(e.b()).map(c -> c.name()).orElse(e.b().toString())));
        sim.bus().subscribe(SimEvents.BattleStarted.class, e -> say(server, "§c⚔§r A batalha começou em %s", name(sim, e.target())));
        sim.bus().subscribe(SimEvents.BattleFought.class, e -> say(server,
                "§c⚔§r Batalha em %s (%s): %s · mortos: %d atacantes, %d defensores · saque: %d itens",
                name(sim, e.target()), e.physical() ? "com corpos" : "em números",
                e.attackersWon() ? "atacantes venceram" : "defensores venceram",
                e.attackersDead(), e.defendersDead(), e.loot()));
        sim.bus().subscribe(SimEvents.RaidEnded.class, e -> say(server, "§c⚔§r Tropa de %s: %s", name(sim, e.home()), e.why()));
        sim.bus().subscribe(SimEvents.SettlementTierChanged.class, e -> say(server, "§6🏠§r %s agora é %s",
                name(sim, e.settlement()), e.to().label()));
        sim.bus().subscribe(SimEvents.ResidentArrived.class, e -> LivingWorld.LOG.info("Living World: 🏠 {} chegou em {}",
                sim.personas().get(e.persona()).map(p -> p.name()).orElse("?"), name(sim, e.settlement())));
        sim.bus().subscribe(SimEvents.ExpeditionLeft.class, e -> LivingWorld.LOG.info("Living World: ⛏ {} mandou {} minerar ({} de escolta)",
                name(sim, e.home()), e.workers(), e.escorts()));
        sim.bus().subscribe(SimEvents.ExpeditionAmbushed.class, e -> LivingWorld.LOG.info("Living World: ⛏ grupo de {} topou com monstros na mina: {}",
                name(sim, e.home()), e.held() ? "venceu" : "fugiu largando metade da carga"));
        sim.bus().subscribe(SimEvents.ExpeditionEnded.class, e -> LivingWorld.LOG.info("Living World: ⛏ grupo de {}: {}",
                name(sim, e.home()), e.why()));
    }

    private static String name(WorldSim sim, UUID settlement) {
        return sim.communities().settlement(settlement).map(Settlement::name).orElse("(assentamento desaparecido)");
    }

    private static void say(MinecraftServer server, String format, Object... args) {
        String text = String.format(format, args);
        LivingWorld.LOG.info("Living World: {}", text.replaceAll("§.", ""));
        for (var p : server.getPlayerList().getPlayers()) {
            if (server.getPlayerList().isOp(p.getGameProfile())) p.sendSystemMessage(Component.literal(text));
        }
    }
}
