package dev.aetherfall.lwe.combat.raid;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.combat.loot.LootJudge;
import dev.aetherfall.lwe.combat.loot.LootSavedData;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Os baús da masmorra: achar (só nos pedaços já carregados), abrir com a tampa, pegar o que tem e levar para a vila.
 * Baú do Lootr (cada jogador tem o seu saque): o NPC ganha a cópia dele, sorteada pela mesma tabela, e o saque dos
 * jogadores fica intacto. O Lootr é lido por reflexão, só os métodos conferidos com javap no jar 1.11.38
 * ({@code ILootrInfo.getInfoLootTable}, {@code getInfoLootSeed}).
 */
public final class Treasure {
    private Treasure() {}

    static final String LOOTR_INFO = "noobanidus.mods.lootr.common.api.data.ILootrInfo";

    /** Baús e barris dentro da caixa, em ordem de caminho (o mais perto do último, a partir da entrada). */
    static List<BlockPos> containers(ServerLevel level, BoundingBox box, @Nullable BlockPos from) {
        List<BlockPos> all = new ArrayList<>();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue; // nunca carrega chunk
                for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values())
                    if (box.isInside(be.getBlockPos()) && isContainer(be)) all.add(be.getBlockPos().immutable());
            }
        List<BlockPos> path = new ArrayList<>();
        BlockPos at = from != null ? from : new BlockPos(box.minX(), box.minY(), box.minZ());
        while (!all.isEmpty()) {
            final BlockPos here = at;
            BlockPos next = all.stream().min(Comparator.comparingDouble(p -> p.distSqr(here))).orElseThrow();
            all.remove(next);
            path.add(next);
            at = next;
        }
        return path;
    }

    static boolean isContainer(ServerLevel level, BlockPos p) {
        BlockEntity be = level.getBlockEntity(p);
        return be != null && isContainer(be);
    }

    static boolean isContainer(BlockEntity be) {
        return be instanceof RandomizableContainerBlockEntity || lootr(be);
    }

    static boolean lootr(BlockEntity be) {
        for (Class<?> c = be.getClass(); c != null; c = c.getSuperclass())
            for (Class<?> i : c.getInterfaces()) if (implementsLootr(i)) return true;
        return false;
    }

    private static boolean implementsLootr(Class<?> i) {
        if (i.getName().equals(LOOTR_INFO)) return true;
        for (Class<?> s : i.getInterfaces()) if (implementsLootr(s)) return true;
        return false;
    }

    /** Abre ou fecha a tampa (baú) com o som, como quando um jogador abre. */
    static void lid(ServerLevel level, BlockPos p, boolean open) {
        var st = level.getBlockState(p);
        level.blockEvent(p, st.getBlock(), 1, open ? 1 : 0);
        level.playSound(null, p, open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.6f, 1f);
    }

    /** Pega tudo do baú. Lootr: a cópia do NPC, sorteada pela tabela (o baú dos jogadores não muda). */
    @SuppressWarnings("unchecked")
    static List<ItemStack> take(ServerLevel level, BlockPos p, CivilianBody who) {
        List<ItemStack> out = new ArrayList<>();
        BlockEntity be = level.getBlockEntity(p);
        if (be == null) return out;
        if (lootr(be)) {
            try {
                var table = (ResourceKey<LootTable>) be.getClass().getMethod("getInfoLootTable").invoke(be);
                long seed = (long) be.getClass().getMethod("getInfoLootSeed").invoke(be);
                if (table != null && !LootedByNpc.mark(level, p)) {
                    LootTable lt = level.getServer().reloadableRegistries().getLootTable(table);
                    LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(p))
                            .withParameter(LootContextParams.THIS_ENTITY, who).create(LootContextParamSets.CHEST);
                    out.addAll(lt.getRandomItems(params, seed ^ who.getUUID().getLeastSignificantBits()));
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                LivingWorld.LOG.warn("Living World: não consegui ler o baú do Lootr em {}: {}", p.toShortString(), e.toString());
            }
            return out;
        }
        if (be instanceof RandomizableContainerBlockEntity rc) {
            rc.unpackLootTable(null); // sorteia o que ainda não foi sorteado (baú nunca aberto)
            for (int i = 0; i < rc.getContainerSize(); i++) {
                ItemStack st = rc.removeItemNoUpdate(i);
                if (!st.isEmpty()) out.add(st);
            }
            rc.setChanged();
        } else if (be instanceof Container c) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack st = c.removeItemNoUpdate(i);
                if (!st.isEmpty()) out.add(st);
            }
            c.setChanged();
        }
        return out;
    }

    /**
     * Deposita o que voltou: comum (sem dados próprios) no estoque da vila; especial (encantado, de mod, com dados) na
     * tesouraria. Item com maldição: o mago da vila tira a maldição, se a vila tem mago. Devolve o que foi depositado.
     */
    static List<ItemStack> deposit(ServerLevel level, UUID settlement, List<ItemStack> bag) {
        List<ItemStack> done = new ArrayList<>();
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        Settlement home = sim == null ? null : sim.communities().settlement(settlement).orElse(null);
        if (home == null || bag.isEmpty()) return done;
        LootSavedData data = LootSavedData.get(level.getServer());
        Persona mage = null;
        for (UUID id : home.residents()) {
            Persona p = sim.personas().get(id).orElse(null);
            if (p != null && p.alive() && sim.professionOf(p).map(d -> d.magic()).orElse(false)) {
                mage = p;
                break;
            }
        }
        for (ItemStack st : bag) {
            if (st.isEmpty()) continue;
            if (LootJudge.cursed(st) && mage != null && LootJudge.purify(st))
                LivingWorld.LOG.info("Living World: o mago {} tirou a maldição de {}", mage.name(), st.getHoverName().getString());
            done.add(st.copy());
            if (st.getComponentsPatch().isEmpty()) {
                Key k = Key.parse(BuiltInRegistries.ITEM.getKey(st.getItem()).toString());
                int added = home.stockpile().add(k, st.getCount());
                if (added < st.getCount()) data.deposit(settlement, st.copyWithCount(st.getCount() - added)); // estoque cheio
            } else data.deposit(settlement, st);
        }
        return done;
    }
}
