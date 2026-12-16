package dev.aetherfall.lwe.combat.site;

import dev.aetherfall.lwe.sim.combat.GateTactics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Um portão da muralha, como a parte das construções o registra.
 *
 * @param id      nome único do portão (por exemplo "vila-uuid/portao-norte")
 * @param center  bloco do chão no meio do vão (onde se pisa ao passar)
 * @param outward direção para fora da vila
 * @param width   largura do vão (blocos)
 * @param blocks  os blocos que são o portão (grade, portas, portão de cerca): só esses levam dano e quebram; a vila
 *                repõe pela obra normal
 * @param create  portão feito com o Create (o estado vem sempre de {@code state})
 * @param state   estado atual dito por quem construiu; nulo = o combate lê pelos blocos (aberto, fechado, faltando)
 */
public record GateInfo(String id, BlockPos center, Direction outward, int width, List<BlockPos> blocks, boolean create,
                       @Nullable GateTactics.State state) {
    public GateInfo {
        blocks = List.copyOf(blocks);
    }

    /** Portão de blocos comuns, estado lido pelos blocos. */
    public GateInfo(String id, BlockPos center, Direction outward, int width, List<BlockPos> blocks) {
        this(id, center, outward, width, blocks, false, null);
    }

    /** O mesmo portão com outro estado (a vila abriu, fechou ou o portão quebrou). */
    public GateInfo withState(@Nullable GateTactics.State s) {
        return new GateInfo(id, center, outward, width, blocks, create, s);
    }
}
