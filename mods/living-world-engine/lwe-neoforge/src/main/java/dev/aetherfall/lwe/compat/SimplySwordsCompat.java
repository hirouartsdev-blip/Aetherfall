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
 *   <li>Ogro graduado: machadão ou martelão. Goblin veterano: sai ou cutelo.</li>
 * </ul>
 * <b>Todas as armas do mod</b> entram (pedido do dono): as de material (ferro, ouro, diamante, netherite, rúnica) pelo
 * estilo e pelo tamanho; e as únicas (com poder) para quem é Elite, para o Campeão numa Cidade ou Capital e para
 * veteranos numa Capital. As únicas de sombra, sangue e alma vão para os Pillagers; as de luz, fogo, gelo e tempestade,
 * para os Villagers. A habilidade da arma não é usada com aliado perto do alvo ou de quem a usa.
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

    /** Tipos de arma de material (ferro, ouro, diamante, netherite, rúnica) por estilo de facção. */
    static final List<String> NOBLE = List.of("rapier", "katana", "longsword", "glaive", "halberd", "claymore", "twinblade", "spear");
    static final List<String> BRUTE = List.of("cutlass", "sai", "greataxe", "greathammer", "scythe", "warglaive", "spear", "twinblade");
    static final List<String> OGRE = List.of("greataxe", "greathammer");
    static final List<String> GOBLIN = List.of("sai", "cutlass");
    /** Palavras das armas únicas com cara de Pillager (sombra, sangue, alma); as de luz, fogo, gelo e tempestade são Villager. */
    public static final List<String> DARK = List.of("soul", "blood", "dread", "wraith", "devour", "plague", "tainted", "twisted", "harbinger",
            "shadow", "hive", "chompolotl", "lich", "decaying", "riftmane", "enigma", "gloam", "toxic", "watch");
    static final List<String> SKIP = List.of("sword_on_a_stick", "remnant", "chakram", "template", "handheld", "compat", "tablet", "forge");

    private static volatile List<Item> uniques, all;

    /** Todas as armas do Simply Swords registradas (lidas uma vez): as de material e as únicas. */
    static List<Item> all() {
        List<Item> a = all;
        if (a != null) return a;
        List<Item> out = new java.util.ArrayList<>(), uni = new java.util.ArrayList<>();
        for (Item it : BuiltInRegistries.ITEM) {
            var id = BuiltInRegistries.ITEM.getKey(it);
            if (!id.getNamespace().equals(MOD) || !(it instanceof net.minecraft.world.item.SwordItem)) continue;
            String path = id.getPath();
            if (SKIP.stream().anyMatch(path::contains)) continue;
            out.add(it);
            if (!path.matches("^(iron|gold|diamond|netherite|runic)_.*")) uni.add(it);
        }
        uniques = List.copyOf(uni);
        all = List.copyOf(out);
        LivingWorld.LOG.info("Living World: Simply Swords: {} armas ({} únicas) para os NPCs", out.size(), uni.size());
        return all;
    }

    /**
     * Arma do Simply Swords para este NPC, ou nulo (sem o mod, patente baixa, material abaixo do ferro ou nenhuma serve).
     * Usa todas as armas do mod: as de material pelo estilo da facção e pelo tamanho que o corpo pede; as únicas (com
     * poder) para quem é Elite, para o Campeão numa Cidade ou Capital, e para veteranos numa Capital.
     *
     * @param twoHanded arma grande (sem escudo): o tamanho que o corpo e a patente já pedem
     * @param villageTier nível da vila (0 Acampamento ... 4 Capital)
     */
    @Nullable
    public static Item weapon(CivilianBody b, GearTier.Material m, boolean twoHanded, int villageTier) {
        if (!present() || !dev.aetherfall.lwe.core.LweConfig.SIMPLY_SWORDS_ARMS.get()) return null;
        all();
        var t = b.getType();
        int vet = b.persona().map(p -> p.veterancy()).orElse(0);
        boolean elite = b.profession().map(d -> d.combat() > 1f).orElse(false);
        if (!elite && vet < GearTier.Rank.VETERAN.veterancy) return null;
        boolean goblin = t == LweEntities.GOBLIN.get(), ogre = t == LweEntities.OGRE.get();
        boolean brute = goblin || ogre || t == LweEntities.PILLAGER.get() || b.persona().map(p -> p.species().path().equals("illager")).orElse(false);
        UUID who = b.personaId().orElse(b.getUUID());
        long h = Math.floorMod(who.getLeastSignificantBits() ^ who.getMostSignificantBits() * 31, 1_000_003L);
        boolean unique = !goblin && (vet >= GearTier.Rank.ELITE.veterancy || elite && villageTier >= 3 || villageTier >= 4);
        if (unique && !uniques.isEmpty()) {
            List<Item> mine = new java.util.ArrayList<>();
            for (Item it : uniques) {
                String path = BuiltInRegistries.ITEM.getKey(it).getPath();
                boolean dark = DARK.stream().anyMatch(path::contains);
                if (dark == brute && (!twoHandedOnly(b) || twoHanded(it))) mine.add(it);
            }
            if (!mine.isEmpty()) return mine.get((int) (h % mine.size()));
        }
        String mat = switch (m) {
            case IRON -> h % 4 == 0 ? "gold" : "iron";
            case DIAMOND -> "diamond";
            case NETHERITE -> h % 3 == 0 ? "runic" : "netherite";
            default -> null;
        };
        if (mat == null) return null;
        List<String> kinds = ogre ? OGRE : goblin ? GOBLIN : brute ? BRUTE : NOBLE;
        List<Item> ok = new java.util.ArrayList<>();
        for (String k : kinds) {
            Item it = item(mat + "_" + k);
            if (it == null) continue;
            // O tamanho que o corpo e a patente pedem: arma de duas mãos só para quem não leva escudo.
            if (twoHanded(it) == twoHanded || ogre) ok.add(it);
        }
        if (ok.isEmpty()) for (String k : kinds) { Item it = item(mat + "_" + k); if (it != null) ok.add(it); }
        return ok.isEmpty() ? null : ok.get((int) (h % ok.size()));
    }

    /** Campeão e Ogro lutam de duas mãos (não levam escudo). */
    static boolean twoHandedOnly(CivilianBody b) {
        return b.getType() == LweEntities.VILLAGER_CHAMPION.get() || b.getType() == LweEntities.OGRE.get();
    }

    /** Arma de duas mãos do Simply Swords (sem escudo): a marca do próprio mod, ou o tamanho pelo nome. */
    public static boolean twoHanded(Item it) {
        if (!present()) return false;
        var id = BuiltInRegistries.ITEM.getKey(it);
        if (!id.getNamespace().equals(MOD)) return false;
        try {
            if (SimplySwordsAbilities.twoHanded(it)) return true;
        } catch (Throwable ignored) {
            // versão sem a interface
        }
        String p = id.getPath();
        return p.contains("claymore") || p.contains("greataxe") || p.contains("greathammer") || p.contains("halberd")
                || p.contains("glaive") || p.contains("scythe") || p.contains("longsword") || p.contains("spear");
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
