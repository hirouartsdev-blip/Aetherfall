package dev.aetherfall.lwe.sim.goblin;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.persist.VersionedCodec;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tudo o que os Goblins guardam sobre travessuras: o único jogador-alvo do servidor, as pistas da casa de cada jogador,
 * a festa em andamento e quando foi a última festa de cada um. Fica num arquivo próprio
 * ({@code livingworld_goblins.dat}): um problema aqui nunca estraga o save principal.
 */
public final class PrankBook {
    public static final int SCHEMA = 1;

    /** Como o alvo foi escolhido. */
    public enum Origin {
        /** Os Goblins escolheram sozinhos (raro). */
        AUTO,
        /** Um administrador escolheu ({@code /lwe goblins target}). */
        ADMIN;

        public static final Codec<Origin> CODEC = Codecs.enumCodec(Origin.class);
    }

    public enum TargetState {
        /** Jogador online: as travessuras podem acontecer. */
        ACTIVE,
        /** Jogador offline: tudo parado até ele voltar (o alvo não muda sozinho). */
        PAUSED;

        public static final Codec<TargetState> CODEC = Codecs.enumCodec(TargetState.class);
    }

    /** O jogador-alvo das travessuras: no máximo um por servidor. */
    public record Target(UUID player, String name, Origin origin, TargetState state, long since) {
        static final Codec<Target> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("player").forGetter(Target::player),
                Codec.STRING.optionalFieldOf("name", "").forGetter(Target::name),
                Origin.CODEC.fieldOf("origin").forGetter(Target::origin),
                TargetState.CODEC.fieldOf("state").forGetter(Target::state),
                Codec.LONG.fieldOf("since").forGetter(Target::since)
        ).apply(i, Target::new));

        Target withState(TargetState s) { return new Target(player, name, origin, s, since); }
    }

    private static final Codec<PrankBook> RAW = RecordCodecBuilder.create(i -> i.group(
            Target.CODEC.optionalFieldOf("target").forGetter(b -> b.target),
            Codec.unboundedMap(Codecs.UUID_CODEC, HomeClues.CODEC).optionalFieldOf("clues", Map.of()).forGetter(b -> Map.copyOf(b.clues)),
            GoblinParty.CODEC.optionalFieldOf("party").forGetter(b -> b.party),
            Codec.unboundedMap(Codecs.UUID_CODEC, Codec.LONG).optionalFieldOf("last_party", Map.of()).forGetter(b -> Map.copyOf(b.lastParty)),
            Codec.LONG.optionalFieldOf("last_auto_roll", 0L).forGetter(b -> b.lastAutoRoll),
            Codec.LONG.optionalFieldOf("last_party_roll", 0L).forGetter(b -> b.lastPartyRoll)
    ).apply(i, (t, c, p, lp, ar, pr) -> {
        PrankBook b = new PrankBook();
        b.target = t;
        b.clues.putAll(c);
        b.party = p;
        b.lastParty.putAll(lp);
        b.lastAutoRoll = ar;
        b.lastPartyRoll = pr;
        return b;
    }));

    public static final VersionedCodec<PrankBook> CODEC = VersionedCodec.of(RAW, SCHEMA);

    Optional<Target> target = Optional.empty();
    final Map<UUID, HomeClues> clues = new HashMap<>();
    Optional<GoblinParty> party = Optional.empty();
    final Map<UUID, Long> lastParty = new HashMap<>();
    long lastAutoRoll;
    long lastPartyRoll;

    public Optional<Target> target() { return target; }
    public Optional<GoblinParty> party() { return party; }

    public HomeClues clues(UUID player) {
        return clues.computeIfAbsent(player, k -> new HomeClues());
    }

    public Optional<HomeClues> cluesIfAny(UUID player) {
        return Optional.ofNullable(clues.get(player));
    }

    public Optional<Long> lastParty(UUID player) {
        return Optional.ofNullable(lastParty.get(player));
    }
}
