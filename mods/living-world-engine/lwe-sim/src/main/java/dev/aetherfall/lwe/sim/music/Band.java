package dev.aetherfall.lwe.sim.music;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Regras da música em grupo (item 13.5), sem Minecraft: quem toca, quem dança, quem bate palma, qual música e quantas
 * faixas cada músico toca. Quem decide é o servidor, uma vez por evento.
 *
 * <p>Regras fixas:
 * <ul>
 *   <li>Uma só música por evento. Os músicos tocam faixas diferentes da mesma música, todos a partir do mesmo instante
 *       (assim não há duas músicas soando juntas nem a mesma faixa dobrada).</li>
 *   <li>Dois eventos não tocam a menos de {@link #MIN_GAP} blocos um do outro (alcance do som do Immersive Melodies é 48).</li>
 *   <li>Funeral é triste: um músico só, ninguém dança, ninguém bate palma nem ri.</li>
 * </ul>
 */
public final class Band {
    private Band() {}

    /** Distância mínima entre dois eventos com música (blocos). */
    public static final double MIN_GAP = 64;
    /** Cada papel dura isto antes de trocar (quem dança para e ri, quem bate palma entra na dança). */
    public static final long ROLE_TICKS = 300;

    /** Papel de alguém num evento de música. */
    public enum Role { MUSICIAN, DANCER, CLAPPER, LAUGHER, SINGER, LISTENER }

    /** Quantos músicos o evento tem, pelo clima e pelo tamanho da roda. */
    public static int musicians(MusicMood mood, int crowd) {
        if (crowd <= 0) return 0;
        int max = switch (mood) {
            case SAD -> 1;
            case FEAST -> 2;
            case STREET -> 3;
            case HAPPY, PARTY -> crowd >= 6 ? 3 : crowd >= 3 ? 2 : 1;
        };
        return Math.min(max, crowd);
    }

    /**
     * Papéis de todos. Os músicos são escolhidos entre os {@code canPlay} (adultos que podem largar o que fazem); os
     * outros recebem o papel-base do clima. A ordem é sempre a mesma para a mesma semente.
     */
    public static Map<UUID, Role> assign(MusicMood mood, List<UUID> crowd, List<UUID> canPlay, long seed) {
        Map<UUID, Role> out = new LinkedHashMap<>();
        List<UUID> players = new ArrayList<>(canPlay);
        players.retainAll(crowd);
        players.sort(Comparator.comparingLong(u -> mix(u, seed)));
        int n = Math.min(musicians(mood, crowd.size()), players.size());
        for (int i = 0; i < n; i++) out.put(players.get(i), Role.MUSICIAN);
        int k = 0;
        for (UUID u : crowd) {
            if (out.containsKey(u)) continue;
            out.put(u, baseRole(mood, k++));
        }
        return out;
    }

    /** Papel de quem não toca, alternando entre os da roda. */
    static Role baseRole(MusicMood mood, int index) {
        return switch (mood) {
            case SAD -> Role.LISTENER;
            case FEAST -> switch (index % 3) { case 0 -> Role.SINGER; case 1 -> Role.DANCER; default -> Role.CLAPPER; };
            case STREET -> index % 3 == 0 ? Role.CLAPPER : Role.LISTENER;
            case HAPPY, PARTY -> index % 2 == 0 ? Role.DANCER : Role.CLAPPER;
        };
    }

    /**
     * O papel agora, com troca de tempos em tempos: quem dança às vezes para e ri, quem bate palma às vezes dança.
     * Músico continua músico, e no clima triste ninguém troca.
     */
    public static Role now(Role base, MusicMood mood, UUID who, long now) {
        if (base == Role.MUSICIAN || mood == MusicMood.SAD) return base;
        long slot = (now + (who.getLeastSignificantBits() & 0xFF)) / ROLE_TICKS;
        int r = (int) Math.floorMod(mix(who, slot), 10);
        if (!mood.laughs() || r >= 3) return base;
        if (r == 0) return Role.LAUGHER;
        if (r == 1 && base == Role.CLAPPER && mood.dances()) return Role.DANCER;
        if (r == 2 && base == Role.DANCER) return Role.CLAPPER;
        return base;
    }

    /** Dois eventos perto demais (distância ao quadrado) para tocarem juntos. */
    public static boolean tooClose(double distanceSqr) {
        return distanceSqr < MIN_GAP * MIN_GAP;
    }

    /**
     * A música do evento, entre as disponíveis (nome sem o "mod:"). Prefere as do clima; se nenhuma estiver
     * disponível, qualquer uma; sem nenhuma, vazio (sem Immersive Melodies, o servidor toca as notas simples).
     */
    public static String melody(MusicMood mood, List<String> available, long seed) {
        if (available.isEmpty()) return "";
        List<String> fit = new ArrayList<>();
        for (String s : mood.songs()) if (available.contains(s)) fit.add(s);
        List<String> from = fit.isEmpty() ? available : fit;
        return from.get(Math.floorMod(Long.hashCode(seed * 0x9E3779B97F4A7C15L), from.size()));
    }

    /**
     * Faixas da música para o músico {@code index} de {@code count}: as faixas são repartidas em rodízio, sem repetir.
     * Com mais músicos que faixas, os que sobram recebem lista vazia: seguram o instrumento e fazem a pose, mas não
     * soam (dobrar uma faixa seria áudio repetido).
     */
    public static List<Integer> tracks(int index, int count, int totalTracks) {
        List<Integer> out = new ArrayList<>();
        if (count <= 0 || totalTracks <= 0 || index >= totalTracks) return out;
        for (int t = index; t < totalTracks; t += count) out.add(t);
        return out;
    }

    /** Uma nota simples (sem Immersive Melodies): qual instrumento do bloco de notas, altura 0..24 e intervalo. */
    public record Beat(String instrument, int note, int gapTicks) {}

    /**
     * O padrão de notas do bloco de notas quando o Immersive Melodies não está no pack. Uma fonte só por evento, no
     * centro da roda (nunca uma por NPC).
     */
    public static List<Beat> fallback(MusicMood mood) {
        return switch (mood) {
            case SAD -> List.of(new Beat("bass", 6, 20), new Beat("bass", 3, 20), new Beat("harp", 1, 30), new Beat("bass", 1, 30));
            case FEAST -> List.of(new Beat("basedrum", 0, 8), new Beat("basedrum", 0, 8), new Beat("bass", 1, 8), new Beat("snare", 0, 8));
            case STREET -> List.of(new Beat("flute", 13, 6), new Beat("flute", 15, 6), new Beat("flute", 17, 6), new Beat("harp", 13, 6));
            case HAPPY, PARTY -> List.of(new Beat("harp", 13, 5), new Beat("harp", 17, 5), new Beat("harp", 20, 5), new Beat("basedrum", 0, 5));
        };
    }

    static long mix(UUID u, long seed) {
        long h = u.getMostSignificantBits() * 0x9E3779B97F4A7C15L ^ u.getLeastSignificantBits() ^ seed * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        return h ^ (h >>> 29);
    }
}
