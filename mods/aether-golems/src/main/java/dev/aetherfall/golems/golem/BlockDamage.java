package dev.aetherfall.golems.golem;

import dev.aetherfall.golems.GolemConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Blocos que o golem acerta: cada golpe trinca (a mesma rachadura de quando se minera) e o bloco quebra
 * quando junta golpes suficientes. Terra, areia e madeira quebram num golpe; pedra em dois; ferro em três;
 * obsidiana e bedrock aguentam. A trinca some sozinha depois de um tempo sem apanhar.
 */
public final class BlockDamage {
    private BlockDamage() {}

    private static final int FORGET_TICKS = 400;
    private static final Map<ResourceKey<Level>, Map<BlockPos, Crack>> CRACKS = new HashMap<>();
    private static int nextId = -7_000_000;

    private static final class Crack {
        final int id = nextId--;
        float damage;
        long last;
    }

    /** Quantos golpes o bloco aguenta (0 = não quebra nunca). */
    public static int hitsToBreak(ServerLevel level, BlockPos pos, BlockState state) {
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0 || hardness > GolemConfig.BLOCK_MAX_HARDNESS.get() || hardness >= 30) return 0;
        float resist = state.getBlock().getExplosionResistance();
        double h = Math.max(hardness / 2.1, resist / 3.5) * GolemConfig.BLOCK_TOUGHNESS.get(); // madeira 1, pedra 2, ferro 3
        int hits = (int) Math.ceil(h);
        return hits > 8 ? 0 : Math.max(1, hits);
    }

    /**
     * Um golpe nos blocos sólidos em volta de {@code at}: no máximo {@code maxBlocks}, os mais perto primeiro,
     * e nenhum abaixo de {@code minY} (o chão onde o golem pisa nunca quebra). Devolve quantos quebraram.
     */
    public static int hitAround(ServerLevel level, Entity breaker, Vec3 at, double radius, int minY, int maxBlocks, float power) {
        if (!GolemConfig.BREAK_BLOCKS.get() || !EventHooks.canEntityGrief(level, breaker)) return 0;
        List<BlockPos> found = new ArrayList<>();
        int r = (int) Math.ceil(radius);
        BlockPos c = BlockPos.containing(at);
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            if (p.getY() < minY) continue;
            if (Vec3.atCenterOf(p).distanceToSqr(at) > radius * radius) continue;
            BlockState s = level.getBlockState(p);
            if (s.isAir() || s.getCollisionShape(level, p).isEmpty()) continue;
            found.add(p.immutable());
        }
        found.sort((x, y) -> Double.compare(Vec3.atCenterOf(x).distanceToSqr(at), Vec3.atCenterOf(y).distanceToSqr(at)));
        int broke = 0;
        for (int i = 0; i < Math.min(maxBlocks, found.size()); i++) {
            if (hit(level, breaker, found.get(i), power)) broke++;
        }
        return broke;
    }

    /** Um golpe num bloco: trinca, ou quebra se já apanhou o bastante. */
    public static boolean hit(ServerLevel level, Entity breaker, BlockPos pos, float power) {
        BlockState state = level.getBlockState(pos);
        int hits = hitsToBreak(level, pos, state);
        SoundType sound = state.getSoundType(level, pos, breaker);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                10, 0.4, 0.4, 0.4, 0.15);
        if (hits == 0) { // duro demais: só faz barulho
            level.playSound(null, pos, sound.getHitSound(), SoundSource.BLOCKS, 1.5f, 0.6f);
            return false;
        }
        Map<BlockPos, Crack> map = CRACKS.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        Crack crack = map.computeIfAbsent(pos.immutable(), k -> new Crack());
        crack.damage += power;
        crack.last = level.getGameTime();
        if (crack.damage >= hits) {
            map.remove(pos);
            level.destroyBlockProgress(crack.id, pos, -1);
            level.destroyBlock(pos, true, breaker);
            return true;
        }
        level.destroyBlockProgress(crack.id, pos, Math.min(9, (int) (crack.damage / hits * 10)));
        level.playSound(null, pos, sound.getBreakSound(), SoundSource.BLOCKS, 1.2f, 0.5f);
        return false;
    }

    /** Só trinca (sem nunca quebrar): para o chão embaixo dos golpes no chão. */
    public static void crackOnly(ServerLevel level, BlockPos pos, float power) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return;
        int hits = hitsToBreak(level, pos, state);
        if (hits == 0) return;
        Map<BlockPos, Crack> map = CRACKS.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        Crack crack = map.computeIfAbsent(pos.immutable(), k -> new Crack());
        crack.damage = Math.min(crack.damage + power, hits * 0.9f);
        crack.last = level.getGameTime();
        level.destroyBlockProgress(crack.id, pos, Math.min(9, (int) (crack.damage / hits * 10)));
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % 20 != 0) return;
        Map<BlockPos, Crack> map = CRACKS.get(level.dimension());
        if (map == null) return;
        long now = level.getGameTime();
        for (Iterator<Map.Entry<BlockPos, Crack>> it = map.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, Crack> e = it.next();
            if (now - e.getValue().last > FORGET_TICKS || level.getBlockState(e.getKey()).isAir()) {
                level.destroyBlockProgress(e.getValue().id, e.getKey(), -1);
                it.remove();
            }
        }
    }
}
