package dev.aetherfall.lwe.combat.site;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/**
 * Tudo o que um povoado tem de defesa pronto: portões, lugares de tiro na passarela do muro, escadas e rampas, topos
 * de torre. Registrado pela parte das construções ({@link DefenseSites#register}); o combate só lê.
 */
public record DefenseSite(UUID settlement, ResourceKey<Level> dimension, List<GateInfo> gates, List<FiringSpot> firingSpots,
                          List<Stairs> stairs, List<BlockPos> towerTops) {
    public DefenseSite {
        gates = List.copyOf(gates);
        firingSpots = List.copyOf(firingSpots);
        stairs = List.copyOf(stairs);
        towerTops = List.copyOf(towerTops);
    }

    /** Lugar de tiro: onde o atirador fica em pé na passarela ({@code stand}) e para onde é fora do muro. */
    public record FiringSpot(BlockPos stand, Direction outward) {}

    /** Escada ou rampa: o pé (embaixo) e o topo, os dois blocos onde se pisa. */
    public record Stairs(BlockPos bottom, BlockPos top) {}
}
