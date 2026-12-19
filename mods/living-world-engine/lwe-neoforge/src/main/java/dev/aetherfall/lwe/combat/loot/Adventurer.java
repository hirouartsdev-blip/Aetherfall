package dev.aetherfall.lwe.combat.loot;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.compat.CuriosCompat;
import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * O aventureiro com o item achado na mão: se é armadura ou arma melhor que a dele (e sem maldição), veste e guarda como
 * equipamento pessoal; se é acessório (anel, amuleto) e tem vaga, põe; o resto (e o que ele tirou) vai para a mochila.
 */
public final class Adventurer {
    private Adventurer() {}

    /** Oferece o item ao NPC; devolve o que sobrou para a mochila. */
    public static List<ItemStack> offer(CivilianBody b, ItemStack found) {
        List<ItemStack> bag = new ArrayList<>();
        if (found.isEmpty()) return bag;
        UUID id = b.personaId().orElse(null);
        if (id == null || !(b.level() instanceof ServerLevel sl) || LootJudge.cursed(found)) {
            bag.add(found);
            return bag;
        }
        LootSavedData data = LootSavedData.get(sl.getServer());
        EquipmentSlot slot = LootJudge.slot(found);
        boolean twoHandedShield = slot == EquipmentSlot.MAINHAND && b.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD)
                && found.getItem() instanceof net.minecraft.world.item.AxeItem;
        if (slot != null && !twoHandedShield && !((slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND) && b.isLookout())
                && !(slot == EquipmentSlot.MAINHAND && dev.aetherfall.lwe.combat.CombatRoles.ranged(b))
                && LootJudge.better(found, b.getItemBySlot(slot), slot)) {
            var gear = data.gearFor(id);
            ItemStack old = gear.slots.put(slot, found.copy());
            if (old != null) bag.add(old); // o pessoal de antes volta para a mochila (o da vila é da vila)
            b.equipNow();
            LivingWorld.LOG.info("Living World: {} achou e vestiu {}", b.getName().getString(), found.getHoverName().getString());
            return bag;
        }
        String key = CuriosCompat.equip(b, found);
        if (key != null) {
            data.gearFor(id).curios.put(key, found.copy());
            LivingWorld.LOG.info("Living World: {} pôs o acessório {}", b.getName().getString(), found.getHoverName().getString());
            return bag;
        }
        bag.add(found);
        return bag;
    }
}
