package dev.aetherfall.lwe.entity;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Consumer;

/**
 * Quebrar um bloco como um jogador (alinhamento A4–A6): o NPC segura a ferramenta, olha para o bloco, bate com o braço
 * no ritmo de um jogador, o bloco racha aos poucos ({@code destroyBlockProgress}) e quebra no tempo que um jogador
 * levaria com aquela ferramenta (pedra com picareta de madeira ~1 s; sem a ferramenta certa, bem mais devagar).
 * Quem decide o que quebrar e o que acontece depois é quem chamou ({@code done}).
 */
public final class HandWork {
    /** Desiste se não terminar em 40 s (não alcança, bloco trocado...). */
    static final int GIVE_UP = 20 * 40;
    static final double REACH = 4.6;

    final BlockPos pos;
    final ItemStack tool;
    final Consumer<CivilianBody> done;
    float progress;
    int ticks;
    int lastStage = -1;

    private HandWork(BlockPos pos, ItemStack tool, Consumer<CivilianBody> done) {
        this.pos = pos.immutable();
        this.tool = tool;
        this.done = done;
    }

    public static HandWork of(BlockPos pos, ItemStack tool, Consumer<CivilianBody> done) {
        return new HandWork(pos, tool, done);
    }

    public BlockPos pos() { return pos; }

    /** Um tick de trabalho. Devolve false quando acabou (quebrou ou desistiu). */
    boolean tick(CivilianBody b) {
        if (!(b.level() instanceof ServerLevel level)) return false;
        BlockState st = level.getBlockState(pos);
        float hardness = st.getDestroySpeed(level, pos);
        if (st.isAir() || hardness < 0 || ++ticks > GIVE_UP) {
            stop(level, b);
            return false;
        }
        if (Vec3.atCenterOf(pos).distanceToSqr(b.getEyePosition()) > REACH * REACH) return true; // ainda chegando
        b.getNavigation().stop();
        b.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        b.holdForWork(tool.copy());
        if (ticks % 5 == 0) {
            b.swing(InteractionHand.MAIN_HAND);
            b.triggerAnim("action", "attack");
            var sound = st.getSoundType(level, pos, b);
            level.playSound(null, pos, sound.getHitSound(), SoundSource.BLOCKS, (sound.getVolume() + 1f) / 8f, sound.getPitch() * 0.5f);
        }
        boolean correct = !st.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(st);
        float speed = Math.max(1f, tool.getDestroySpeed(st));
        progress += hardness <= 0 ? 1f : speed / hardness / (correct ? 30f : 100f);
        int stage = Math.min(9, (int) (progress * 10f));
        if (stage != lastStage) {
            level.destroyBlockProgress(b.getId(), pos, stage);
            lastStage = stage;
        }
        if (progress < 1f) return true;
        level.destroyBlockProgress(b.getId(), pos, -1);
        done.accept(b);
        return false;
    }

    void stop(ServerLevel level, CivilianBody b) {
        level.destroyBlockProgress(b.getId(), pos, -1);
    }

    // ------------------------------------------------------------------ ferramentas

    private static final List<Item> PICKAXES = List.of(Items.NETHERITE_PICKAXE, Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE,
            Items.STONE_PICKAXE, Items.WOODEN_PICKAXE);
    private static final List<Item> AXES = List.of(Items.NETHERITE_AXE, Items.DIAMOND_AXE, Items.IRON_AXE, Items.STONE_AXE,
            Items.WOODEN_AXE);

    private static final List<Item> SHOVELS = List.of(Items.NETHERITE_SHOVEL, Items.DIAMOND_SHOVEL, Items.IRON_SHOVEL,
            Items.STONE_SHOVEL, Items.WOODEN_SHOVEL);

    /** A melhor ferramenta que a vila tem no estoque; de pedra e de madeira ela sempre faz. */
    static ItemStack best(List<Item> tools, Settlement home) {
        for (Item t : tools) {
            if (t == Items.STONE_PICKAXE || t == Items.STONE_AXE || t == Items.STONE_SHOVEL) return new ItemStack(t);
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(t);
            if (home != null && home.stockpile().count(Key.of(id.getNamespace(), id.getPath())) > 0) return new ItemStack(t);
        }
        return new ItemStack(tools.get(tools.size() - 1));
    }

    public static ItemStack pickaxe(Settlement home) { return best(PICKAXES, home); }

    public static ItemStack axe(Settlement home) { return best(AXES, home); }

    public static ItemStack shovel(Settlement home) { return best(SHOVELS, home); }

    /** A ferramenta certa para cavar o bloco: pá para terra, areia e cascalho; machado para madeira; senão picareta. */
    public static ItemStack toolFor(BlockState st, Settlement home) {
        if (st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL)) return shovel(home);
        if (st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE)) return axe(home);
        return pickaxe(home);
    }

    /** A ferramenta consegue tirar o bloco (ferro precisa de picareta de pedra, diamante de ferro...). */
    public static boolean canHarvest(ItemStack tool, BlockState st) {
        return !st.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(st);
    }
}
