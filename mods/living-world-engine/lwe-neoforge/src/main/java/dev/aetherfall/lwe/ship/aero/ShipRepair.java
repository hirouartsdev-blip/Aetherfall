package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Reparo da nave: a tripulação que não está no timão nem no canhão conserta os blocos que faltam, comparando
 * a nave com o projeto guardado na montagem. Cada conserto leva tempo ({@code ships.repairSeconds}) e gasta
 * material de reparo. Como um jogador: o tripulante anda pelo convés até um lugar de onde o bloco está ao alcance
 * da mão ({@link #REACH} blocos) e conserta dali. Não sobe voando: o que ninguém alcança do convés (o alto do
 * balão, por baixo do casco) fica sem conserto até a nave ancorar. Nave caída (destroço) não é consertada.
 */
final class ShipRepair {
    /** Blocos do projeto conferidos por chamada (a cada 5 ticks): a nave inteira em poucos segundos. */
    static final int SCAN_PER_CALL = 96;
    /** Alcance da mão, o mesmo do jogador no modo sobrevivência (dos olhos ao centro do bloco). */
    static final double REACH = 4.5;

    static final class Job {
        final int index;
        final BlockPos stand;
        int progress;
        int walking;

        Job(int index, BlockPos stand) {
            this.index = index;
            this.stand = stand;
        }
    }

    private ShipRepair() {}

    /** Procura blocos que sumiram ou foram trocados (só o tipo do bloco conta, não o estado). */
    static void scan(ServerLevel level, AeroShip ship) {
        int n = ship.designPos.size();
        if (n == 0) return;
        for (int k = 0; k < Math.min(SCAN_PER_CALL, n); k++) {
            int i = ship.scanAt++ % n;
            if (ship.scanAt >= n) ship.scanAt = 0;
            BlockPos p = ship.designPos.get(i);
            if (!level.isLoaded(p)) continue;
            // A corda instalada troca blocos de propósito (carretel, manivela, eixos, portinhola): não é estrago.
            // Antes a cerca trocada pela manivela ficava "faltando" para sempre e prendia alguém no conserto.
            if (p.equals(ship.winch) || p.equals(ship.crank) || p.equals(ship.crankPost) || p.equals(ship.board) || ship.ropeParts.contains(p)) {
                ship.damaged.remove(i);
                continue;
            }
            if (level.getBlockState(p).getBlock() != ship.designState.get(i).getBlock()) ship.damaged.add(i);
            else ship.damaged.remove(i);
        }
    }

    /**
     * Um tripulante de reparo. Devolve falso quando não há nada para ele fazer (ele volta ao convés normal);
     * verdadeiro quando está indo, trabalhando ou descendo de volta.
     */
    static boolean work(ServerLevel level, AeroShip ship, CivilianBody b, UUID who, BlockPos deckSpot) {
        if (b.climbing()) b.setClimb(null); // nada de subir voando: quem ficou pendurado (versão antiga) volta a ter peso
        Job job = ship.jobs.get(who);
        if (job != null && !ship.damaged.contains(job.index)) {
            ship.jobs.remove(who);
            job = null;
        }
        if (job == null && ship.repairStock > 0) {
            job = pick(level, ship, b);
            if (job != null) ship.jobs.put(who, job);
        }
        if (job == null) return false;

        Vec3 target = ShipCrew.center(level, ship, ship.designPos.get(job.index));
        if (target == null) return true;
        // Anda pelo convés (pelo mapa da nave, como na folga) até o lugar de onde alcança o bloco.
        if (!ShipLife.station(level, ship, b, job.stand, target)) {
            ship.status = b.getName().getString() + " indo consertar a nave";
            if (++job.walking > 400) { ship.jobs.remove(who); job.walking = 0; } // 20 s sem chegar: escolhe outro
            return true;
        }
        if (b.getEyePosition().distanceTo(target) > REACH + 0.5) return true; // ainda ajeitando o passo
        job.progress += 5;
        if (job.progress % 20 == 0) {
            b.triggerAnim("action", "attack");
            level.playSound(null, target.x, target.y, target.z, ship.designState.get(job.index).getSoundType().getHitSound(),
                    SoundSource.NEUTRAL, 0.6f, 1.0f);
        }
        int need = LweConfig.REPAIR_SECONDS.get() * 20;
        ship.status = String.format(java.util.Locale.ROOT, "%s consertando %s (%d%%), faltam %d blocos",
                b.getName().getString(), name(ship.designState.get(job.index)), Math.min(100, job.progress * 100 / need), ship.damaged.size());
        if (job.progress < need) return true;

        BlockPos p = ship.designPos.get(job.index);
        BlockState want = ship.designState.get(job.index);
        if (level.getBlockState(p).isAir() || level.getBlockState(p).canBeReplaced()) {
            level.setBlock(p, want, Block.UPDATE_ALL);
            // O bloco volta com os mesmos ajustes de antes (um link de redstone sem a frequência não passaria
            // o sinal da alavanca para o queimador, e a nave não subiria mais).
            CompoundTag data = ship.designData.get(p);
            net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(p);
            if (data != null && be != null) {
                be.loadWithComponents(data, level.registryAccess());
                be.setChanged();
                level.sendBlockUpdated(p, want, want, Block.UPDATE_ALL);
            }
            // Avisa os vizinhos, para redstone e peças do Create relerem o bloco novo.
            level.updateNeighborsAt(p, want.getBlock());
            ship.repairStock--;
            AeroShips.dirty();
            level.playSound(null, target.x, target.y, target.z, want.getSoundType().getPlaceSound(), SoundSource.NEUTRAL, 1f, 1f);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, want), target.x, target.y, target.z, 8, 0.3, 0.3, 0.3, 0.05);
            LivingWorld.LOG.debug("Living World: nave {}: {} consertou {}", ship.id, b.getName().getString(), name(want));
        }
        ship.damaged.remove(job.index);
        ship.jobs.remove(who);
        return true;
    }

    /**
     * O conserto mais importante que ninguém pegou e que dá para alcançar do convés: controles e motor, depois o
     * balão, depois o resto; entre os de mesma prioridade, o mais perto.
     */
    @Nullable
    private static Job pick(ServerLevel level, AeroShip ship, CivilianBody b) {
        ShipWalk.Grid g = ShipWalk.grid(level, ship, level.getGameTime());
        var body = AeroShips.body(level, ship).orElse(null);
        if (g == null || body == null) return null;
        Vec3 me = body.logicalPose().transformPositionInverse(b.position());
        Set<Integer> taken = new HashSet<>();
        for (Job j : ship.jobs.values()) taken.add(j.index);
        Job best = null;
        double bestScore = Double.MAX_VALUE;
        for (int i : ship.damaged) {
            if (taken.contains(i)) continue;
            BlockPos p = ship.designPos.get(i);
            BlockState have = level.getBlockState(p);
            if (!have.isAir() && !have.canBeReplaced()) continue; // outro bloco no lugar: não arranca
            BlockPos stand = reachFrom(g, p, me);
            if (stand == null) continue; // ninguém alcança daqui do convés
            double score = priority(ship, i) * 1000 + stand.distToCenterSqr(me.x, me.y, me.z);
            if (score < bestScore) {
                bestScore = score;
                best = new Job(i, stand);
            }
        }
        return best;
    }

    /** Lugar andável do convés de onde o bloco fica ao alcance da mão (o mais perto de quem vai), ou nulo. */
    @Nullable
    static BlockPos reachFrom(ShipWalk.Grid g, BlockPos p, Vec3 me) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos c : g.cells) {
            if (c.equals(p) || c.above().equals(p)) continue; // não fica de pé dentro do buraco que vai tapar
            double ex = c.getX() + 0.5 - (p.getX() + 0.5), ey = c.getY() + 1.62 - (p.getY() + 0.5), ez = c.getZ() + 0.5 - (p.getZ() + 0.5);
            if (ex * ex + ey * ey + ez * ez > REACH * REACH) continue;
            double d = c.distToCenterSqr(me.x, me.y, me.z);
            if (d < bd) { bd = d; best = c; }
        }
        return best;
    }

    /** Alguma peça de comando (timão, acelerador, motor, queimador, alavanca da hélice) foi arrancada. */
    static boolean controlDown(ServerLevel level, AeroShip ship) {
        for (BlockPos p : new BlockPos[] {ship.helm, ship.throttle, ship.engine, ship.burner, ship.engineLever})
            if (p != null && level.getBlockState(p).isAir()) return true;
        // O link de redstone leva o sinal da alavanca ao queimador: sem ele o balão esfria e a nave desce até o chão.
        for (int i : ship.damaged)
            if (BuiltInRegistries.BLOCK.getKey(ship.designState.get(i).getBlock()).getPath().contains("redstone_link")) return true;
        return false;
    }

    /** 0: controles, motor, queimador, hélices e canhões; 1: balão; 2: o resto. */
    private static int priority(AeroShip ship, int i) {
        BlockPos p = ship.designPos.get(i);
        if (p.equals(ship.helm) || p.equals(ship.throttle) || p.equals(ship.engine) || p.equals(ship.burner) || p.equals(ship.engineLever)) return 0;
        for (AeroShip.Cannon c : ship.cannons) if (p.equals(c.pos)) return 0;
        String id = BuiltInRegistries.BLOCK.getKey(ship.designState.get(i).getBlock()).getPath();
        if (id.contains("propeller") || id.contains("bearing") || id.contains("redstone_link")) return 0;
        if (id.contains("envelope")) return 1;
        return 2;
    }

    /** Teste do administrador: arranca {@code n} blocos ao acaso (nunca o timão nem o canhão). */
    static int damage(ServerLevel level, AeroShip ship, int n) {
        // Avariada de propósito: não "restaura o que o Sable perdeu" por cima do estrago. Pôr de volta o conector da
        // corda de uma nave destruída deixava um suporte sem corda, e o Simulated derrubava o servidor.
        ship.restoreUntil = 1;
        java.util.List<Integer> present = new java.util.ArrayList<>();
        for (int i = 0; i < ship.designPos.size(); i++) {
            BlockPos p = ship.designPos.get(i);
            if (p.equals(ship.helm)) continue;
            boolean cannon = false;
            for (AeroShip.Cannon c : ship.cannons) cannon |= p.equals(c.pos);
            if (cannon || level.getBlockState(p).isAir()) continue;
            present.add(i);
        }
        java.util.Collections.shuffle(present, new java.util.Random(level.random.nextLong()));
        int done = 0;
        for (int i : present) {
            if (done >= n) break;
            BlockPos p = ship.designPos.get(i);
            Vec3 w = ShipCrew.center(level, ship, p);
            if (w != null) level.sendParticles(ParticleTypes.EXPLOSION, w.x, w.y, w.z, 1, 0, 0, 0, 0);
            level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            ship.damaged.add(i);
            done++;
        }
        return done;
    }

    private static String name(BlockState s) {
        return s.getBlock().getName().getString();
    }
}
