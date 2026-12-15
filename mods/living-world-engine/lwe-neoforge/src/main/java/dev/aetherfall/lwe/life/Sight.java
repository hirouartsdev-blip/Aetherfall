package dev.aetherfall.lwe.life;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * O jogador está vendo este NPC? Decide como ele pode se mover (pedido do dono, 2026-12-15):
 * <ul>
 *   <li>{@link #FAR}: nenhum jogador dentro da distância de visão do servidor. Viaja tranquilo para qualquer lugar,
 *   sem se preocupar com buraco ou parede.</li>
 *   <li>{@link #HIDDEN}: jogador perto, mas o NPC está fora do que o cliente desenha (além da distância em que o jogo
 *   mostra a entidade) ou atrás de morro/parede. Pode "pular" para o lugar (lago sem saída, penhasco no caminho).</li>
 *   <li>{@link #SEEN}: algum jogador está vendo. Só caminho normal, andando.</li>
 * </ul>
 */
public enum Sight {
    FAR, HIDDEN, SEEN;

    /** Pode aparecer no lugar (sem andar o caminho)? Só quando ninguém está vendo. */
    public boolean mayHop() { return this != SEEN; }

    public static Sight of(Entity e) {
        if (!(e.level() instanceof ServerLevel level)) return SEEN;
        double view = level.getServer().getPlayerList().getViewDistance() * 16.0;
        // Até onde o cliente desenha esta entidade (o jogo nem manda o NPC para o cliente além disso).
        double drawn = Math.min(view, e.getType().clientTrackingRange() * 16.0);
        Sight best = FAR;
        for (Player p : level.players()) {
            if (p.isSpectator()) continue;
            double dx = p.getX() - e.getX(), dz = p.getZ() - e.getZ(), d = Math.sqrt(dx * dx + dz * dz);
            if (d > view) continue;
            if (d <= drawn && p.hasLineOfSight(e)) return SEEN;
            best = HIDDEN;
        }
        return best;
    }
}
