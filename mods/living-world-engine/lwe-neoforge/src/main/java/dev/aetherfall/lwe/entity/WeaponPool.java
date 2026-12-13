package dev.aetherfall.lwe.entity;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.sim.guard.GearTier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Armas dos outros mods do pack nas mãos dos NPCs (pedido do dono, 2026-12-13): "eles poderem usar qualquer arma [...]
 * os goblins foquem em usar armas pequenas [...] os ogros e o campeão [...] um machadão, um martelão grande [...]
 * villagers mais veteranos foquem em usar armas maiores".
 *
 * <p>Na primeira vez lê todas as armas de corpo a corpo registradas por outros mods (espadas, machados e o que tiver nome
 * de arma: adaga, martelo, alabarda...), com o dano de cada uma, e separa por tamanho pelo nome. Ficam de fora as raras e
 * épicas (armas únicas, como as do Simply Swords, com poderes especiais) e ferramentas. Cada NPC pega sempre a mesma arma
 * (sorteio fixo pela Persona) entre as do seu tamanho com dano perto do material da patente dele. Sem armas de mods,
 * fica a do Minecraft.
 */
public final class WeaponPool {
    public enum Size { SMALL, MEDIUM, LARGE }

    /** {@code tier}: material escrito no nome (-1 sem material; 0 madeira/pedra ... 3 netherite). */
    record Weapon(Item item, Size size, float damage, int tier) {}

    static final String[][] TIERS = {
            {"wood", "stone", "flint", "copper", "bone"},
            {"iron", "gold", "bronze", "steel", "silver"},
            {"diamond", "obsidian"},
            {"netherite"}};

    static int tierOf(String path) {
        // Palavra por palavra do nome ("wooden_sword" é madeira; "brimstone_claymore" não é pedra).
        String[] words = path.split("[_/]");
        for (int i = TIERS.length - 1; i >= 0; i--)
            for (String w : TIERS[i]) for (String word : words) if (word.startsWith(w)) return i;
        return -1;
    }

    static int tierOf(GearTier.Material m) {
        return switch (m) { case LEATHER -> 0; case CHAINMAIL, IRON -> 1; case DIAMOND -> 2; case NETHERITE -> 3; };
    }

    private static volatile List<Weapon> pool;

    private WeaponPool() {}

    static final String[] SMALL = {"dagger", "knife", "kunai", "sai", "tanto", "dirk", "stiletto", "claw", "sickle", "short",
            "wakizashi", "katar", "shiv", "hatchet"};
    static final String[] LARGE = {"great", "claymore", "zwei", "hammer", "maul", "halberd", "glaive", "scythe", "battle",
            "heavy", "colossal", "lance", "pike", "spear", "titan", "giant", "longsword", "long_sword", "cleaver", "poleaxe"};
    static final String[] WEAPON = {"sword", "blade", "axe", "mace", "flail", "katana", "rapier", "sabre", "saber", "cutlass",
            "club", "scimitar", "falchion", "estoc", "trident"};

    static Size sizeOf(String path) {
        for (String w : SMALL) if (path.contains(w)) return Size.SMALL;
        for (String w : LARGE) if (path.contains(w)) return Size.LARGE;
        return Size.MEDIUM;
    }

    static List<Weapon> pool() {
        List<Weapon> p = pool;
        if (p != null) return p;
        List<Weapon> out = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (id.getNamespace().equals("minecraft") || id.getNamespace().equals(LivingWorld.MOD_ID)) continue;
            String path = id.getPath();
            if (path.contains("pickaxe") || path.contains("shovel") || path.contains("hoe") || path.contains("paxel")
                    || path.contains("template") || path.contains("mold") || path.contains("handle") || path.contains("head")) continue;
            boolean weapon = item instanceof SwordItem || item instanceof AxeItem;
            if (!weapon) for (String w : WEAPON) if (path.contains(w)) { weapon = true; break; }
            if (!weapon) for (String w : SMALL) if (path.contains(w)) { weapon = true; break; }
            if (!weapon) for (String w : LARGE) if (path.contains(w)) { weapon = true; break; }
            if (!weapon) continue;
            ItemStack stack;
            try {
                stack = new ItemStack(item);
            } catch (RuntimeException e) {
                continue;
            }
            Rarity r = stack.getRarity();
            if (r == Rarity.RARE || r == Rarity.EPIC) continue;
            int tier = tierOf(path);
            // Armas únicas (com nome próprio e poderes, como as do Simply Swords) não têm material no nome: ficam de fora.
            // Também as rúnicas (com poder) e as de arremesso.
            if (tier < 0 && id.getNamespace().equals("simplyswords") || path.contains("runic") || path.contains("chakram")
                    || path.contains("on_a_stick")) continue;
            float dmg = damage(stack);
            if (dmg < 4f || dmg > 20f) continue;
            out.add(new Weapon(item, sizeOf(path), dmg, tier));
        }
        LivingWorld.LOG.info("Living World: {} armas de outros mods para os NPCs", out.size());
        pool = List.copyOf(out);
        return pool;
    }

    /** Dano de um golpe (1 da mão + o que a arma soma). */
    static float damage(ItemStack stack) {
        ItemAttributeModifiers mods = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        float dmg = 1f;
        for (var e : mods.modifiers()) {
            if (!e.attribute().is(Attributes.ATTACK_DAMAGE) || e.slot() != EquipmentSlotGroup.MAINHAND && e.slot() != EquipmentSlotGroup.HAND
                    && e.slot() != EquipmentSlotGroup.ANY) continue;
            if (e.modifier().operation() == AttributeModifier.Operation.ADD_VALUE) dmg += (float) e.modifier().amount();
        }
        return dmg;
    }

    /** Dano de referência de cada material (a espada do Minecraft). */
    static float reference(GearTier.Material m) {
        return switch (m) {
            case LEATHER -> 5f;
            case CHAINMAIL, IRON -> 6f;
            case DIAMOND -> 7f;
            case NETHERITE -> 8f;
        };
    }

    /**
     * A arma deste NPC: do tamanho pedido, com dano perto do material. Um em cada três fica com a do Minecraft
     * ({@code vanilla}), para a vila não ficar toda igual a um catálogo de mods. Sem candidatas: {@code vanilla}.
     */
    public static Item pick(UUID who, Size size, GearTier.Material m, Item vanilla) {
        List<Weapon> all = pool();
        if (all.isEmpty()) return vanilla;
        long h = who.getLeastSignificantBits() ^ (who.getMostSignificantBits() * 31);
        if (Math.floorMod(h, 3) == 0) return vanilla;
        float ref = reference(m);
        float lo = switch (size) { case SMALL -> ref - 2.5f; case MEDIUM -> ref - 1f; case LARGE -> ref + 0.5f; };
        float hi = switch (size) { case SMALL -> ref + 0.5f; case MEDIUM -> ref + 1.5f; case LARGE -> ref + 4.5f; };
        List<Weapon> ok = new ArrayList<>();
        int tier = tierOf(m);
        // Com material no nome, vale o material (recruta não pega arma de diamante); sem material, vale o dano.
        for (Weapon w : all)
            if (w.size() == size && (w.tier() >= 0 ? w.tier() == tier : w.damage() >= lo && w.damage() <= hi)) ok.add(w);
        if (ok.isEmpty()) return vanilla;
        return ok.get((int) Math.floorMod(h / 3, ok.size())).item();
    }

    /** Tamanho da arma pelo corpo e pela patente. */
    public static Size sizeFor(CivilianBody b, int veterancy) {
        var t = b.getType();
        if (t == LweEntities.GOBLIN.get()) return Size.SMALL;
        if (t == LweEntities.OGRE.get() || t == LweEntities.VILLAGER_CHAMPION.get()) return Size.LARGE;
        return veterancy >= GearTier.Rank.VETERAN.veterancy ? Size.LARGE : Size.MEDIUM;
    }

    public static boolean large(Item item) {
        for (Weapon w : pool()) if (w.item() == item) return w.size() == Size.LARGE;
        return false;
    }
}
