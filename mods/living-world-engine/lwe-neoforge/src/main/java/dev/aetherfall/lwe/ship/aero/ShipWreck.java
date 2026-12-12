package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.LivingWorld;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * Nave sem tripulação (regra 5 do dono do pack): sem ar quente e sem hélice ela cai pela física do Sable.
 * Quando bate, a estrutura sofre de verdade: os controles se perdem, boa parte do balão e do casco é
 * destruída (sem soltar itens) e sobra um casco quebrado parado no chão. Dá para desmontar o que sobrou
 * a picareta (recuperação limitada), mas não dá para sair voando com ela: timão, alavancas, motor e
 * queimador foram destruídos.
 */
final class ShipWreck {
    /** Queda mais rápida que isso (m/s) e depois parada = bateu. */
    static final double IMPACT_SPEED = 2.5;
    /** Sem bater em 2 minutos (pousou devagar, enroscou em algo): destroça do mesmo jeito. */
    static final long GIVE_UP = 2400;

    private ShipWreck() {}

    static void tick(ServerLevel level, AeroShip ship, long now) {
        Optional<SubLevelAccess> body = AeroShips.body(level, ship);
        if (body.isEmpty()) return;
        if (ship.lostAt < 0) {
            ship.lostAt = now;
            ship.fallPeak = 0;
        }
        Vec3 v = AeroShips.velocity(body.get());
        ship.fallPeak = Math.min(ship.fallPeak, v.y);
        boolean hit = ship.fallPeak < -IMPACT_SPEED && v.y > -0.5;
        boolean stuck = now - ship.lostAt > GIVE_UP && v.length() < 0.2;
        if (hit || stuck) {
            crash(level, ship, body.get(), Math.abs(ship.fallPeak));
            return;
        }
        ship.status = String.format(java.util.Locale.ROOT, "sem tripulação: caindo (%.1f m/s)", -v.y);
        // Pedido do dono do pack: sem ninguém vivo, a nave explode alguns segundos depois. As explosões
        // arrancam blocos da própria nave (motor, queimador, timão e pedaços do balão), sem soltar itens e sem
        // quebrar nada do mundo; o que sobra perde sustentação, cai e vira destroço ao bater.
        if (!ship.exploded && LweConfig.SHIP_EXPLODES.get() && now - ship.lostAt >= LweConfig.SHIP_EXPLODE_DELAY.get() * 20L) {
            explode(level, ship, body.get());
            return;
        }
        // Sem ninguém cuidando, o balão vai rasgando: a cada 2 s um bloco do balão se perde (até 1/4 dele),
        // e sai fumaça. Assim a nave perde sustentação de verdade e desce, em vez de ficar boiando.
        Vec3 c = body.get().logicalPose().transformPosition(Vec3.atCenterOf(ship.helm));
        if (now % 10 == 0)
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, c.x, c.y + 3, c.z, 6, 1.5, 1.5, 1.5, 0.02);
        if (now - ship.lastTear >= 40 && ship.torn < envelopeCount(ship) / 4) {
            ship.lastTear = now;
            List<BlockPos> env = new java.util.ArrayList<>();
            for (int i = 0; i < ship.designPos.size(); i++) {
                BlockPos p = ship.designPos.get(i);
                if (level.getBlockState(p).getBlock().builtInRegistryHolder().key().location().getPath().contains("envelope")) env.add(p);
            }
            if (!env.isEmpty()) {
                BlockPos p = env.get(level.getRandom().nextInt(env.size()));
                level.destroyBlock(p, false);
                ship.torn++;
            }
        }
    }

    /** Pontos de explosão: motor, queimador, timão e 4 pontos do balão; cada um arranca a nave num raio de 2,5. */
    static void explode(ServerLevel level, AeroShip ship, SubLevelAccess body) {
        ship.exploded = true;
        RandomSource r = level.getRandom();
        List<BlockPos> centers = new java.util.ArrayList<>();
        for (BlockPos p : new BlockPos[] {ship.engine, ship.burner, ship.helm}) if (p != null) centers.add(p);
        List<BlockPos> env = new java.util.ArrayList<>();
        for (int i = 0; i < ship.designPos.size(); i++)
            if (ship.designState.get(i).getBlock().builtInRegistryHolder().key().location().getPath().contains("envelope")) env.add(ship.designPos.get(i));
        for (int i = 0; i < 4 && !env.isEmpty(); i++) centers.add(env.remove(r.nextInt(env.size())));
        int removed = 0;
        for (BlockPos c : centers) {
            for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -3, -3), c.offset(3, 3, 3))) {
                if (ship.min != null && (p.getX() < ship.min.getX() || p.getY() < ship.min.getY() || p.getZ() < ship.min.getZ()
                        || p.getX() > ship.max.getX() || p.getY() > ship.max.getY() || p.getZ() > ship.max.getZ())) continue;
                double d = Math.sqrt(p.distSqr(c));
                if (d > 2.5 || r.nextFloat() < d / 3.5) continue; // borda irregular
                BlockState st = level.getBlockState(p);
                if (st.isAir() || st.getDestroySpeed(level, p) < 0) continue;
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                removed++;
            }
            Vec3 w = body.logicalPose().transformPosition(Vec3.atCenterOf(c));
            level.explode(null, w.x, w.y, w.z, 3f, false, Level.ExplosionInteraction.NONE);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER, w.x, w.y, w.z, 1, 0, 0, 0, 0);
        }
        Vec3 c = body.logicalPose().transformPosition(Vec3.atCenterOf(ship.helm));
        level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 6f, 0.5f);
        ship.status = "explodiu: " + removed + " blocos arrancados, caindo";
        AeroShips.dirty();
        LivingWorld.LOG.info("Living World: nave {} explodiu sem tripulação ({} blocos arrancados)", ship.id, removed);
    }

    private static int envelopeCount(AeroShip ship) {
        int n = 0;
        for (var st : ship.designState) if (st.getBlock().builtInRegistryHolder().key().location().getPath().contains("envelope")) n++;
        return n;
    }

    static void crash(ServerLevel level, AeroShip ship, SubLevelAccess body, double speed) {
        RandomSource r = level.getRandom();
        int removed = 0, kept = 0;
        if (ship.min != null && ship.max != null) {
            int height = Math.max(1, ship.max.getY() - ship.min.getY());
            for (BlockPos p : BlockPos.betweenClosed(ship.min, ship.max)) {
                BlockState s = level.getBlockState(p);
                if (s.isAir()) continue;
                if (r.nextFloat() < chance(ship, p, s, (p.getY() - ship.min.getY()) / (float) height, speed)) {
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    removed++;
                } else kept++;
            }
        }
        // Explosões só de efeito e dano em quem estiver perto: os blocos já foram tratados acima.
        for (BlockPos p : new BlockPos[] {ship.helm, ship.burner, ship.engine}) {
            if (p == null) continue;
            Vec3 w = body.logicalPose().transformPosition(Vec3.atCenterOf(p));
            level.explode(null, w.x, w.y, w.z, 2.5f, false, Level.ExplosionInteraction.NONE);
        }
        Vec3 c = body.logicalPose().transformPosition(Vec3.atCenterOf(ship.helm));
        level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 4f, 0.6f);
        ship.state = AeroShip.State.WRECKED;
        ship.status = "destroçada: " + removed + " blocos perdidos, " + kept + " sobraram";
        AeroShips.dirty();
        LivingWorld.LOG.info("Living World: nave {} caiu a {} m/s e virou destroço ({} blocos perdidos, {} sobraram)",
                ship.id, String.format(java.util.Locale.ROOT, "%.1f", speed), removed, kept);
    }

    /** Chance de um bloco se perder: controles sempre; balão e a parte de baixo (que bateu) mais. */
    static float chance(AeroShip ship, BlockPos p, BlockState s, float heightFraction, double speed) {
        if (p.equals(ship.helm) || p.equals(ship.throttle) || p.equals(ship.engineLever) || p.equals(ship.engine) || p.equals(ship.burner))
            return 1f;
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        if (id.contains("steering") || id.contains("throttle") || id.contains("engine") || id.contains("burner") || id.contains("propeller"))
            return 1f;
        float base = id.contains("envelope") ? 0.7f : 0.45f;
        if (heightFraction < 0.25f) base += 0.2f; // quilha e convés baixo levam o impacto
        float hard = (float) Math.min(1.3, 0.7 + speed / 15.0); // queda mais rápida, mais estrago
        return Math.min(0.95f, base * hard);
    }
}
