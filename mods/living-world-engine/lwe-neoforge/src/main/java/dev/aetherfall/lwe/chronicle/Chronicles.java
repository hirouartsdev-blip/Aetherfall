package dev.aetherfall.lwe.chronicle;

import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.chronicle.ChronicleEntry;
import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.UUID;

/**
 * Porta de entrada simples da crônica para o resto do mod (naves, guerra, integrações).
 *
 * <pre>
 *   Chronicles.record(NewsKind.SHIP, vila.id(), "A nave de Vale Verde levou 2 passageiros a Pedra Alta.");
 *   Chronicles.recordAt(NewsKind.SHIP_LOST, level, pos, "Uma nave caiu perto do Rio Fundo.", 3);
 * </pre>
 *
 * O texto é uma frase pronta em português, que os NPCs repetem quando a notícia chega até eles.
 * Se a simulação não estiver ativa, não faz nada.
 */
public final class Chronicles {
    private Chronicles() {}

    /** Algo aconteceu num povoado. O povoado sabe na hora; os outros, quando a notícia chegar. */
    public static Optional<ChronicleEntry> record(NewsKind kind, UUID settlement, String text) {
        return LweServer.get().flatMap(srv -> srv.sim().map(sim -> sim.chronicle()
                .record(kind, settlement, text, srv.server().overworld().getGameTime())));
    }

    /** Igual, escolhendo a importância (1 = só vizinhos, 2 = região próxima, 3 = região inteira). */
    public static Optional<ChronicleEntry> record(NewsKind kind, UUID settlement, String text, int importance) {
        return LweServer.get().flatMap(srv -> srv.sim().map(sim -> sim.chronicle()
                .record(kind, settlement, text, importance, srv.server().overworld().getGameTime())));
    }

    /** Algo aconteceu num lugar (fora de povoado): os povoados perto sabem primeiro. */
    public static Optional<ChronicleEntry> recordAt(NewsKind kind, Level level, Vec3 pos, String text, int importance) {
        return LweServer.get().flatMap(srv -> srv.sim().map(sim -> sim.chronicle().recordAt(kind,
                DimensionKeys.location(level, pos), Optional.empty(), text, importance, srv.server().overworld().getGameTime())));
    }

    /** Nome do povoado, para montar frases. */
    public static String name(UUID settlement) {
        return LweServer.get().flatMap(LweServer::sim).flatMap(sim -> sim.communities().settlement(settlement))
                .map(Settlement::name).orElse("um povoado");
    }
}
