package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.sim.magic.Circle;
import io.redspace.ironsspellbooks.item.weapons.StaffItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Todos os cajados instalados (pedido do dono, 2026-12-15: "faz todos os magos poderem usar os cajados"): os do Iron's
 * (bengala do artífice, cajado do Barba-Cinza, de gelo, de sangue, de pirita, bastão do raio...) e os de qualquer addon
 * que registre cajados do tipo do Iron's ({@code StaffItem}), como os 15 cajados do Arcanum do dono. Cada cajado
 * continua com os bônus dele (poder de magia, recarga...), que o Iron's aplica a quem o segura.
 *
 * <p>Só carregada com o Iron's instalado ({@link MageKit} confere antes).
 */
final class IronsStaffs {
    private IronsStaffs() {}

    /** Cajado com a cara da escola (pela palavra no nome). */
    static final Map<String, List<String>> SCHOOL_WORDS = Map.of(
            "irons_spellbooks:ice", List.of("ice", "frost", "moon"),
            "irons_spellbooks:fire", List.of("pyrium", "fire", "sun", "ruby"),
            "irons_spellbooks:lightning", List.of("lightning", "storm", "star"),
            "irons_spellbooks:blood", List.of("blood"),
            "irons_spellbooks:nature", List.of("flowering", "sprout", "branch", "birch"),
            "irons_spellbooks:ender", List.of("eye", "amethyst"),
            "irons_spellbooks:holy", List.of("golden", "sun"),
            "irons_spellbooks:evocation", List.of("crystal", "pendant"),
            "irons_spellbooks:eldritch", List.of("nines", "eye"));

    private static volatile List<Item> pool;

    static List<Item> pool() {
        List<Item> p = pool;
        if (p != null) return p;
        List<Item> out = new ArrayList<>();
        for (Item it : BuiltInRegistries.ITEM) {
            if (!(it instanceof StaffItem)) continue;
            String path = BuiltInRegistries.ITEM.getKey(it).getPath();
            if (path.startsWith("dev_") || path.contains("haft")) continue; // cajado de teste do Iron's, peça solta
            out.add(it);
        }
        out.sort(Comparator.comparing(i -> BuiltInRegistries.ITEM.getKey(i).toString()));
        pool = List.copyOf(out);
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} cajados para os magos", out.size());
        return pool;
    }

    static int rank(Item it) {
        Rarity r = it.getDefaultInstance().getOrDefault(DataComponents.RARITY, Rarity.COMMON);
        return r.ordinal();
    }

    /** Raridade máxima do cajado por grau: Aprendiz comum, Iniciado incomum, Mago raro, Mestre em diante, qualquer um. */
    static int maxRank(Circle c) {
        return switch (c) {
            case APPRENTICE -> 0;
            case ADEPT -> 1;
            case MAGE -> 2;
            default -> 3;
        };
    }

    /**
     * O cajado deste mago: o mais raro que o grau permite; entre os iguais, um da escola dele se houver, senão um
     * sorteado pela pessoa (sempre o mesmo para ela, e magos diferentes com cajados diferentes).
     */
    static Item pick(UUID persona, Circle circle, String school) {
        List<Item> all = pool();
        if (all.isEmpty()) return null;
        int max = maxRank(circle);
        int best = -1;
        for (Item it : all) { int r = rank(it); if (r <= max && r > best) best = r; }
        if (best < 0) best = all.stream().mapToInt(IronsStaffs::rank).min().orElse(0);
        final int tier = best;
        List<Item> same = all.stream().filter(i -> rank(i) == tier).toList();
        List<String> words = SCHOOL_WORDS.getOrDefault(school, List.of());
        List<Item> themed = same.stream().filter(i -> {
            String path = BuiltInRegistries.ITEM.getKey(i).getPath();
            return words.stream().anyMatch(path::contains);
        }).toList();
        List<Item> from = themed.isEmpty() ? same : themed;
        return from.get(Math.floorMod(persona.hashCode(), from.size()));
    }
}
