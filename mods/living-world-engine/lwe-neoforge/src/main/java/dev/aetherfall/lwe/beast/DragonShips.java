package dev.aetherfall.lwe.beast;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.ship.aero.AeroShip;
import dev.aetherfall.lwe.ship.aero.AeroShips;
import dev.aetherfall.lwe.ship.aero.ShipDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dragão contra nave voadora (pedido do dono: "é o que eu mais quero ver").
 *
 * <ul>
 *   <li><b>O dragão escolhe a nave:</b> a cada 10 s, um dragão selvagem, acordado e crescido (estágio 2 ou mais) a até
 *       {@link #SPOT} blocos de uma nave tripulada pode mergulhar contra ela: mira num tripulante. Raro e configurável
 *       ({@code dragonsHuntShips}); depois o mesmo dragão e a mesma nave descansam alguns minutos.</li>
 *   <li><b>A nave reage sozinha:</b> dragão com alvo é inimigo ({@link Beasts#hostile}); o vigia da nave dá o alarme,
 *       os canhoneiros atiram, os outros pegam a besta e o capitão manobra (tudo isso já é da nave).</li>
 *   <li><b>O sopro queima a nave:</b> a cada sopro do dragão (evento do Ice and Fire), a linha da boca dele até onde o
 *       sopro bateu é conferida; bloco de nave no meio quebra (como bala de canhão) e o dragão de fogo às vezes deixa
 *       fogo no casco. A tripulação conserta com o material de reparo da nave.</li>
 * </ul>
 * Só carregada com o Create Aeronautics instalado (as classes da nave usam o Sable).
 */
final class DragonShips {
    private DragonShips() {}

    static final double SPOT = 128;
    static final long DRAGON_REST = 20 * 60 * 5;
    static final long BREATH_GAP = 10;

    private static final Map<UUID, Long> dragonRest = new HashMap<>();
    private static final Map<Integer, Long> shipRest = new HashMap<>();
    private static final Map<UUID, Long> lastBurn = new HashMap<>();

    /** A cada 10 s: algum dragão por perto resolve atacar uma nave? */
    static void hunt(MinecraftServer server, long now) {
        double chance = BeastConfig.shipHuntChance();
        if (chance <= 0) return;
        var bodies = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (bodies == null) return;
        for (AeroShip ship : AeroShips.all()) {
            if (now < shipRest.getOrDefault(ship.id, Long.MIN_VALUE)) continue;
            List<CivilianBody> crew = new ArrayList<>();
            for (UUID id : ship.crew) bodies.body(id).ifPresent(b -> {
                if (b instanceof CivilianBody cb && cb.isAlive()) crew.add(cb);
            });
            if (crew.isEmpty()) continue;
            CivilianBody any = crew.get(0);
            ServerLevel level = (ServerLevel) any.level();
            LivingEntity dragon = null;
            double best = SPOT * SPOT;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, any.getBoundingBox().inflate(SPOT, 96, SPOT),
                    e -> Beasts.isDragon(e) && Beasts.active(e) && Beasts.power(e) >= 0.6f && e instanceof Mob m && m.getTarget() == null)) {
                if (now < dragonRest.getOrDefault(e.getUUID(), Long.MIN_VALUE)) continue;
                double d = e.distanceToSqr(any);
                if (d < best) { best = d; dragon = e; }
            }
            if (dragon == null || level.random.nextDouble() >= chance) continue;
            CivilianBody victim = crew.get(level.random.nextInt(crew.size()));
            attack(level, (Mob) dragon, ship, victim, now);
        }
    }

    /** O dragão mergulha contra a nave (também usado pelo teste e pelo comando). */
    static void attack(ServerLevel level, Mob dragon, AeroShip ship, CivilianBody victim, long now) {
        dragon.setTarget(victim);
        dragonRest.put(dragon.getUUID(), now + DRAGON_REST);
        shipRest.put(ship.id, now + BeastConfig.shipRestTicks());
        String what = Beasts.label(java.util.Optional.of(BeastWorld.typeKey(dragon.getType())), "dragon");
        String text = "§6🐉§r Um " + what + " mergulhou contra a nave " + ship.id + " (" + ship.template + ")";
        LivingWorld.LOG.info("Living World: {}", text.replaceAll("§.", ""));
        var server = level.getServer();
        for (var p : server.getPlayerList().getPlayers()) {
            if (server.getPlayerList().isOp(p.getGameProfile())) p.sendSystemMessage(Component.literal(text));
            else if (p.distanceToSqr(victim) < 160 * 160)
                p.displayClientMessage(Component.literal("§6🐉 Um " + what + " está atacando a nave!"), true);
        }
    }

    /**
     * Um sopro do dragão bateu em {@code impact}: se a linha da boca até lá atravessa uma nave, a nave perde blocos.
     * Devolve se acertou uma nave.
     */
    static boolean breath(ServerLevel level, LivingEntity dragon, Vec3 impact) {
        long now = level.getGameTime();
        if (now - lastBurn.getOrDefault(dragon.getUUID(), -BREATH_GAP) < BREATH_GAP) return false; // o evento vem várias vezes por sopro
        Vec3 mouth = dragon.getEyePosition();
        ShipDamage.Hit hit = ShipDamage.probe(level, mouth, impact, null);
        if (hit == null) return false;
        lastBurn.put(dragon.getUUID(), now);
        ShipDamage.breakBlock(level, hit);
        String type = BeastWorld.typeKey(dragon.getType()).path();
        if (type.startsWith("fire") && level.random.nextFloat() < 0.25f) {
            // Brasa no casco: fogo de verdade num vão ao lado do bloco atingido (a tripulação conserta o que queimar).
            for (BlockPos q : BlockPos.betweenClosed(hit.plot().offset(-1, 0, -1), hit.plot().offset(1, 1, 1))) {
                if (level.getBlockState(q).isAir() && !level.getBlockState(q.below()).isAir()) {
                    level.setBlock(q.immutable(), Blocks.FIRE.defaultBlockState(), 3);
                    break;
                }
            }
        }
        LivingWorld.LOG.debug("Living World: sopro de {} acertou a nave {}", type, hit.sub().getName());
        return true;
    }

    /** Para o teste: esquece os descansos. */
    static void reset() {
        dragonRest.clear();
        shipRest.clear();
        lastBurn.clear();
    }
}
