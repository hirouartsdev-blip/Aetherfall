package dev.aetherfall.lwe.combat.loot;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Save do saque: {@code world/data/livingworld_loot.dat}, separado do save principal (um problema aqui nunca estraga
 * a simulação). Guarda:
 * <ul>
 *   <li>o equipamento pessoal de cada NPC (o que ele achou e vestiu: armadura, arma, acessórios, mochila);</li>
 *   <li>a tesouraria de cada vila: itens especiais (encantados, de mod, com dados) que não cabem no estoque comum.</li>
 * </ul>
 * Se o arquivo não puder ser lido, ele é regravado como estava e o módulo começa vazio.
 */
public final class LootSavedData extends SavedData {
    public static final String NAME = LivingWorld.MOD_ID + "_loot";

    /** Equipamento pessoal de um NPC. */
    public static final class Gear {
        public final Map<EquipmentSlot, ItemStack> slots = new EnumMap<>(EquipmentSlot.class);
        /** Acessórios do Curios: "tipo#índice" → item. */
        public final Map<String, ItemStack> curios = new LinkedHashMap<>();
        public ItemStack backpack = ItemStack.EMPTY;

        boolean empty() {
            return slots.isEmpty() && curios.isEmpty() && backpack.isEmpty();
        }
    }

    private final Map<UUID, Gear> gear = new HashMap<>();
    private final Map<UUID, List<ItemStack>> treasury = new HashMap<>();
    @Nullable private final CompoundTag unreadable;

    private LootSavedData(@Nullable CompoundTag unreadable) {
        this.unreadable = unreadable;
    }

    public static Factory<LootSavedData> factory() {
        return new Factory<>(() -> new LootSavedData(null), LootSavedData::load);
    }

    public static LootSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), NAME);
    }

    static LootSavedData load(CompoundTag tag, HolderLookup.Provider reg) {
        try {
            LootSavedData d = new LootSavedData(null);
            CompoundTag g = tag.getCompound("gear");
            for (String k : g.getAllKeys()) {
                CompoundTag one = g.getCompound(k);
                Gear gr = new Gear();
                CompoundTag sl = one.getCompound("slots");
                for (String s : sl.getAllKeys()) {
                    ItemStack st = ItemStack.parseOptional(reg, sl.getCompound(s));
                    if (!st.isEmpty()) gr.slots.put(EquipmentSlot.byName(s), st);
                }
                CompoundTag cu = one.getCompound("curios");
                for (String s : cu.getAllKeys()) {
                    ItemStack st = ItemStack.parseOptional(reg, cu.getCompound(s));
                    if (!st.isEmpty()) gr.curios.put(s, st);
                }
                gr.backpack = ItemStack.parseOptional(reg, one.getCompound("backpack"));
                d.gear.put(UUID.fromString(k), gr);
            }
            CompoundTag t = tag.getCompound("treasury");
            for (String k : t.getAllKeys()) {
                List<ItemStack> list = new ArrayList<>();
                for (Tag e : t.getList(k, Tag.TAG_COMPOUND)) {
                    ItemStack st = ItemStack.parseOptional(reg, (CompoundTag) e);
                    if (!st.isEmpty()) list.add(st);
                }
                d.treasury.put(UUID.fromString(k), list);
            }
            return d;
        } catch (RuntimeException e) {
            LivingWorld.LOG.error("Living World: save do saque ilegível ({}); começando vazio e mantendo o arquivo", e.toString());
            return new LootSavedData(tag.copy());
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        if (unreadable != null) return unreadable.copy();
        CompoundTag g = new CompoundTag();
        for (var e : gear.entrySet()) {
            if (e.getValue().empty()) continue;
            CompoundTag one = new CompoundTag();
            CompoundTag sl = new CompoundTag();
            e.getValue().slots.forEach((s, st) -> sl.put(s.getName(), st.save(reg)));
            one.put("slots", sl);
            CompoundTag cu = new CompoundTag();
            e.getValue().curios.forEach((s, st) -> cu.put(s, st.save(reg)));
            one.put("curios", cu);
            if (!e.getValue().backpack.isEmpty()) one.put("backpack", e.getValue().backpack.save(reg));
            g.put(e.getKey().toString(), one);
        }
        tag.put("gear", g);
        CompoundTag t = new CompoundTag();
        for (var e : treasury.entrySet()) {
            ListTag list = new ListTag();
            for (ItemStack st : e.getValue()) if (!st.isEmpty()) list.add(st.save(reg));
            t.put(e.getKey().toString(), list);
        }
        tag.put("treasury", t);
        return tag;
    }

    /** Equipamento pessoal do NPC (nulo se não tem nada). */
    @Nullable
    public Gear gearOf(UUID persona) {
        return gear.get(persona);
    }

    public Gear gearFor(UUID persona) {
        setDirty();
        return gear.computeIfAbsent(persona, k -> new Gear());
    }

    /** A pessoa morreu ou saiu: o equipamento pessoal some com ela (vai para a tesouraria da vila, se houver). */
    public void forget(UUID persona, @Nullable UUID settlement) {
        Gear g = gear.remove(persona);
        if (g == null) return;
        if (settlement != null) {
            List<ItemStack> t = treasury.computeIfAbsent(settlement, k -> new ArrayList<>());
            t.addAll(g.slots.values());
            t.addAll(g.curios.values());
            if (!g.backpack.isEmpty()) t.add(g.backpack);
        }
        setDirty();
    }

    /** Itens especiais guardados pela vila (para vender, forjar ou equipar alguém depois). */
    public List<ItemStack> treasury(UUID settlement) {
        return treasury.computeIfAbsent(settlement, k -> new ArrayList<>());
    }

    public void deposit(UUID settlement, ItemStack st) {
        if (st.isEmpty()) return;
        treasury(settlement).add(st.copy());
        setDirty();
    }
}
