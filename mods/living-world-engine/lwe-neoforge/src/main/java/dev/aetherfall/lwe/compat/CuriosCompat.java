package dev.aetherfall.lwe.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Acessórios (anel, amuleto, cinto, mochila nas costas) pelo Curios, opcional. Os NPCs ganham as vagas pelo arquivo
 * {@code data/livingworld/curios/entities/npcs.json}; sem o Curios, nada disto é carregado. API conferida com javap no
 * jar 9.6.1 ({@code CuriosApi.getCuriosInventory}, {@code getItemStackSlots}, {@code ICurioStacksHandler.getStacks}).
 */
public final class CuriosCompat {
    private CuriosCompat() {}

    public static boolean present() {
        return ModList.get().isLoaded("curios");
    }

    /** Põe o acessório numa vaga livre que aceite o item. Devolve a chave "tipo#índice" ou nulo se não coube. */
    @Nullable
    public static String equip(LivingEntity e, ItemStack st) {
        return present() ? Impl.equip(e, st) : null;
    }

    /** Põe de volta os acessórios salvos (corpo novo): chave "tipo#índice" → item. */
    public static void restore(LivingEntity e, Map<String, ItemStack> saved) {
        if (present() && !saved.isEmpty()) Impl.restore(e, saved);
    }

    /** Só carregada com o Curios instalado. */
    static final class Impl {
        @Nullable
        static String equip(LivingEntity e, ItemStack st) {
            var slots = top.theillusivec4.curios.api.CuriosApi.getItemStackSlots(st, e);
            if (slots.isEmpty()) return null;
            var inv = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(e).orElse(null);
            if (inv == null) return null;
            for (String id : slots.keySet()) {
                var h = inv.getStacksHandler(id).orElse(null);
                if (h == null) continue;
                var stacks = h.getStacks();
                for (int i = 0; i < stacks.getSlots(); i++)
                    if (stacks.getStackInSlot(i).isEmpty()) {
                        inv.setEquippedCurio(id, i, st.copy());
                        return id + "#" + i;
                    }
            }
            return null;
        }

        static void restore(LivingEntity e, Map<String, ItemStack> saved) {
            var inv = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(e).orElse(null);
            if (inv == null) return;
            for (var en : saved.entrySet()) {
                String[] k = en.getKey().split("#");
                if (k.length != 2) continue;
                var h = inv.getStacksHandler(k[0]).orElse(null);
                if (h == null) continue;
                int i = Integer.parseInt(k[1]);
                if (i < h.getStacks().getSlots() && !ItemStack.matches(h.getStacks().getStackInSlot(i), en.getValue()))
                    inv.setEquippedCurio(k[0], i, en.getValue().copy());
            }
        }
    }
}
