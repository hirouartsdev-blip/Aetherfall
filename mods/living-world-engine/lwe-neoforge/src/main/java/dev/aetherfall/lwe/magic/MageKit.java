package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.LweEntities;
import dev.aetherfall.lwe.sim.magic.Circle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Map;

/**
 * Roupa e cajado do mago. Com o Iron's Spells, quem tem corpo de jogador (Villager, Pillager, humano) veste as roupas
 * de mago do Iron's: Aprendiz e Iniciado, a do mago andarilho; do grau Mago em diante, a da escola da primeira magia
 * que aprendeu. O cajado sai de todos os instalados ({@link IronsStaffs}): mais raro com o grau, com a cara da escola. Goblin e Ogro só levam o cajado (as roupas do Iron's não servem no corpo deles). Sem o Iron's, o mago
 * leva uma vara de blaze e sem armadura.
 */
public final class MageKit {
    private MageKit() {}

    /** Roupa de mago por escola do Iron's (capacete e peitoral). */
    static final Map<String, String> ROBES = Map.of(
            "irons_spellbooks:fire", "pyromancer", "irons_spellbooks:ice", "cryomancer",
            "irons_spellbooks:lightning", "electromancer", "irons_spellbooks:holy", "priest",
            "irons_spellbooks:blood", "cultist", "irons_spellbooks:evocation", "archevoker",
            "irons_spellbooks:nature", "plagued", "irons_spellbooks:ender", "shadowwalker",
            "irons_spellbooks:eldritch", "netherite_mage");

    public static CivilianBody.Kit of(CivilianBody b, Map<EquipmentSlot, Item> map) {
        var t = b.getType();
        boolean playerBody = t != LweEntities.GOBLIN.get() && t != LweEntities.OGRE.get();
        var persona = b.persona().orElse(null);
        Circle circle = persona == null ? Circle.APPRENTICE : Circle.of(persona.grimoire().arcana());
        String school = persona == null ? "" : b.sim().flatMap(w -> persona.grimoire().spells().stream().findFirst()
                .flatMap(id -> w.magic().spell(id))).map(s -> s.school()).orElse("");
        // Todos os cajados instalados (Iron's e addons, como os do Arcanum), pelo grau e pela escola.
        Item staff = persona != null && net.neoforged.fml.ModList.get().isLoaded("irons_spellbooks")
                ? IronsStaffs.pick(persona.id(), circle, school) : null;
        if (staff == null) staff = item(circle.ordinal() >= Circle.MASTER.ordinal() ? "irons_spellbooks:graybeard_staff" : "irons_spellbooks:artificer_cane");
        map.put(EquipmentSlot.MAINHAND, staff != null ? staff : Items.BLAZE_ROD);
        if (playerBody) {
            String robe = circle.ordinal() >= Circle.MAGE.ordinal() ? ROBES.getOrDefault(school, "wizard") : "wandering_magician";
            for (var slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST)) {
                Item it = item("irons_spellbooks:" + robe + (slot == EquipmentSlot.HEAD ? "_helmet" : "_chestplate"));
                if (it != null) map.put(slot, it);
            }
        }
        return new CivilianBody.Kit(map, !map.containsKey(EquipmentSlot.CHEST));
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElse(null);
    }
}
