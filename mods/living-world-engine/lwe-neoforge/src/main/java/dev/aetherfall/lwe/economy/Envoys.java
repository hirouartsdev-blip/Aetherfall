package dev.aetherfall.lwe.economy;

import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.caravan.Caravan;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.reputation.Decree;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Matar um emissário é crime grave (item 4.2): quem estava perto vê e o caso marca para sempre (intensidade máxima),
 * e a facção do emissário declara o jogador procurado.
 */
public final class Envoys {
    private Envoys() {}

    public static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof CivilianBody body) || !(body.level() instanceof ServerLevel level)) return;
        if (!(e.getSource().getEntity() instanceof ServerPlayer killer)) return;
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        Persona victim = body.persona().orElse(null);
        if (sim == null || victim == null) return;
        Optional<Caravan> c = sim.caravans().of(victim.id());
        if (c.isEmpty() || c.get().kind() != Caravan.Kind.ENVOY || !c.get().driver().equals(Optional.of(victim.id()))) return;
        long now = level.getServer().overworld().getGameTime();
        List<Persona> witnesses = new ArrayList<>();
        for (UUID id : c.get().members()) {
            if (!id.equals(victim.id())) sim.personas().get(id).filter(Persona::alive).ifPresent(witnesses::add);
        }
        for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, body.getBoundingBox().inflate(32, 8, 32))) {
            if (b != body) b.persona().filter(Persona::alive).filter(p -> !witnesses.contains(p)).ifPresent(witnesses::add);
        }
        sim.witness(new Rumor(UUID.randomUUID(), Deed.KILLED_KIN, Subject.player(killer.getUUID()), victim.asSubject(),
                victim.faction(), victim.home(), now, Optional.of(DimensionKeys.location(level, body.position())), 2f), witnesses, now);
        victim.faction().ifPresent(f -> sim.decree(new Decree(f, Subject.player(killer.getUUID()), Decree.Type.WANTED, now)));
        killer.displayClientMessage(Component.literal("Você matou um emissário. Isso não será esquecido."), false);
    }
}
