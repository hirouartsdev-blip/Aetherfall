package dev.aetherfall.lwe.sim.music;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * O clima da música de um evento. As músicas listadas são as que vêm dentro do Immersive Melodies 0.8.0 (conferido no
 * jar do pack, pasta {@code data/immersive_melodies/melody/}); se o mod não estiver no pack, nenhuma é usada.
 */
public enum MusicMood {
    /** Feira, festa da vila: alegre, dança e palmas. */
    HAPPY(true, true, List.of("hopser_walzer", "clog_waltz", "elise_polka", "branda_schottisch", "en_alte_plaffeyer",
            "allewander", "chinder_vo_jaun", "ally_croker", "cooleys", "windmill", "gallopede")),
    /** Funeral e luto: lenta, ninguém dança. */
    SAD(false, false, List.of("mondscheinsonate", "wet_hands")),
    /** Banquete dos ogros: tambor pesado, canto grave, dança pesada. */
    FEAST(true, true, List.of("mountain_king", "we_will_rock_you", "drunken_sailor", "a_hunting_we_will_go")),
    /** Festa barulhenta (festa goblin). */
    PARTY(true, true, List.of("ievan_polka", "drunken_sailor", "hopser_walzer", "les_180_pucelles", "elise_polka")),
    /** Banda tocando na rua: quem passa pode doar esmeraldas. */
    STREET(false, true, List.of("the_bard_s_song", "cooleys", "ally_croker", "clog_waltz", "windmill", "row_row_row_your_boat"));

    private final boolean dances, laughs;
    private final List<String> songs;

    MusicMood(boolean dances, boolean laughs, List<String> songs) {
        this.dances = dances;
        this.laughs = laughs;
        this.songs = songs;
    }

    public boolean dances() { return dances; }
    public boolean laughs() { return laughs; }
    public List<String> songs() { return songs; }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<MusicMood> of(String id) {
        for (MusicMood m : values()) if (m.id().equals(id.toLowerCase(Locale.ROOT))) return Optional.of(m);
        return Optional.empty();
    }
}
