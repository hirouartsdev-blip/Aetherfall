package dev.aetherfall.lwe.compat;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.LweEntities;
import dev.aetherfall.lwe.sim.guard.GearTier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Simply Swords (opcional; conferido no jar {@code simplyswords-neoforge-1.70.2-1.21.1}, licença do autor: só usamos
 * os itens e a API pública em tempo de jogo, nada é copiado).
 *
 * <p><b>Armas por facção e patente</b> (pedido do dono: "guardas graduados/campeões usam espadas do Simply Swords
 * conforme a facção e o nível da vila"). Quem é Veterano, Elite ou Campeão ganha uma arma do Simply Swords do material
 * que a patente e a vila permitem (ferro, diamante, netherite; abaixo do ferro fica a do Minecraft):
 * <ul>
 *   <li>Villager (armas nobres): rapieira e katana (de uma mão, com escudo); espada longa, glaive, alabarda e montante
 *       (de duas mãos);</li>
 *   <li>Pillager (armas brutas): cutelo e sai (uma mão); machadão, martelão, foice, glaive de guerra e lança (duas);</li>
 *   <li>Ogro graduado: machadão ou martelão. Goblin: sem Simply Swords (fica com as armas pequenas comuns).</li>
 * </ul>
 * O Campeão Elite numa Cidade ou Capital ganha uma arma única (com poder): Villager — Fio das Estrelas, Fogo-do-Sol,
 * Chama do Lar, Queda-Gelada; Pillager — Rasga-Almas, Devoradora, Maré do Pavor, Rasto de Sangue.
 *
 * <p><b>Habilidades</b> (efeitos únicos): o golpe de um mob não chama o efeito da arma no Minecraft; a API do Simply
 * Swords tem chamadas próprias para entidades ({@code applyEntityWeaponPostHit} e {@code tryActivateWeaponAbility} com
 * origem {@code MOB}), usadas em {@link SimplySwordsAbilities}. Sem o mod, nada disso carrega.
 */
public final class SimplySwordsCompat {
    public static final String MOD = "simplyswords";
    private static Boolean present;

    private SimplySwordsCompat() {}

    public static boolean present() {
        if (present == null) present = net.neoforged.fml.ModList.get().isLoaded(MOD);
        return present;
    }

    static final List<String> NOBLE_ONE = List.of("rapier", "katana");
    static final List<String> NOBLE_TWO = List.of("longsword", "glaive", "halberd", "claymore");
    static final List<String> BRUTE_ONE = List.of("cutlass", "sai");
    static final List<String> BRUTE_TWO = List.of("greataxe", "greathammer", "scythe", "warglaive", "spear");
    static final List<String> OGRE = List.of("greataxe", "greathammer");
    static final List<String> UNIQUE_NOBLE = List.of("stars_edge", "sunfire", "hearthflame", "frostfall");
    static final List<String> UNIQUE_BRUTE = List.of("soulrender", "the_devourer", "dreadtide", "bloodwake");

    /**
     * Arma do Simply Swords para este NPC, ou nulo (sem o mod, patente baixa, material abaixo do ferro ou item que
     * não existe nesta versão do mod).
     *
     * @param twoHanded arma grande (sem escudo): o tamanho que o corpo e a patente já pedem
     * @param villageTier nível da vila (0 Acampamento ... 4 Capital)
     */
    @Nullable
    public static Item weapon(CivilianBody b, GearTier.Material m, boolean twoHanded, int villageTier) {
        if (!present() || !dev.aetherfall.lwe.core.LweConfig.SIMPLY_SWORDS_ARMS.get()) return null;
        var t = b.getType();
        if (t == LweEntities.GOBLIN.get()) return null;
        int vet = b.persona().map(p -> p.veterancy()).orElse(0);
        boolean elite = b.profession().map(d -> d.combat() > 1f).orElse(false);
        if (!elite && vet < GearTier.Rank.VETERAN.veterancy) return null;
        boolean brute = t == LweEntities.PILLAGER.get() || b.persona().map(p -> p.species().path().equals("illager")).orElse(false);
        UUID who = b.personaId().orElse(b.getUUID());
        long h = Math.floorMod(who.getLeastSignificantBits() ^ who.getMostSignificantBits() * 31, 1_000_003L);
        if (elite && (vet >= GearTier.Rank.ELITE.veterancy || villageTier >= 3) && t != LweEntities.OGRE.get()) {
            List<String> u = brute ? UNIQUE_BRUTE : UNIQUE_NOBLE;
            Item it = item(u.get((int) (h % u.size())));
            if (it != null) return it;
        }
        String mat = switch (m) {
            case IRON -> "iron";
            case DIAMOND -> "diamond";
            case NETHERITE -> "netherite";
            default -> null;
        };
        if (mat == null) return null;
        List<String> kinds = t == LweEntities.OGRE.get() ? OGRE : brute ? (twoHanded ? BRUTE_TWO : BRUTE_ONE) : (twoHanded ? NOBLE_TWO : NOBLE_ONE);
        Item it = item(mat + "_" + kinds.get((int) (h % kinds.size())));
        return it;
    }

    @Nullable
    static Item item(String path) {
        var id = ResourceLocation.fromNamespaceAndPath(MOD, path);
        if (!BuiltInRegistries.ITEM.containsKey(id)) return null;
        Item it = BuiltInRegistries.ITEM.get(id);
        return it == Items.AIR ? null : it;
    }

    public static boolean isSimplySwords(net.minecraft.world.item.ItemStack s) {
        return !s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals(MOD);
    }

    /** Depois de um golpe corpo a corpo do NPC: o efeito da arma (sangrar, queimar, raio...). */
    public static void postHit(CivilianBody attacker, LivingEntity target, float damage) {
        if (!present() || !dev.aetherfall.lwe.core.LweConfig.SIMPLY_SWORDS_ABILITIES.get()) return;
        if (!isSimplySwords(attacker.getMainHandItem())) return;
        try {
            SimplySwordsAbilities.postHit(attacker, target, damage);
        } catch (Throwable e) {
            disable(e);
        }
    }

    /** Em luta, de tempos em tempos: a habilidade ativa da arma única (o que o jogador faz com o botão direito). */
    public static void tick(CivilianBody b, ServerLevel level) {
        if (!present() || !dev.aetherfall.lwe.core.LweConfig.SIMPLY_SWORDS_ABILITIES.get()) return;
        if (!isSimplySwords(b.getMainHandItem())) return;
        try {
            SimplySwordsAbilities.tryActive(b, level);
        } catch (Throwable e) {
            disable(e);
        }
    }

    private static void disable(Throwable e) {
        LivingWorld.LOG.warn("Living World: habilidade do Simply Swords falhou num NPC; habilidades desligadas até reiniciar", e);
        present = false;
    }
}
