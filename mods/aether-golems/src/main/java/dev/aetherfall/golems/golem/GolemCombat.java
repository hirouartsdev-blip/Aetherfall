package dev.aetherfall.golems.golem;

import dev.aetherfall.golems.GolemConfig;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Golem contra golem. O corpo de um golem não é uma criatura (são blocos com física), então os golpes comuns não o
 * enxergam: aqui o punho, a onda de choque ou a pedra arremessada arrancam blocos do corpo do outro golem, dão um
 * tranco na parte atingida e, quanto mais o tronco estiver aberto, mais o núcleo sofre.
 */
public final class GolemCombat {
    private GolemCombat() {}

    /**
     * Pode bater nesse golem? Só no alvo que recebeu (mesmo sendo do mesmo dono: treino/briga mandada pelo mago)
     * ou num golem de outro dono que esteja no caminho. Golens do mesmo dono nunca se acertam por acidente.
     */
    public static boolean canHurt(GolemCoreEntity attacker, GolemCoreEntity other, @Nullable UUID target) {
        if (attacker == other) return false;
        if (other.getUUID().equals(target)) return true;
        return !Objects.equals(ownerId(attacker), ownerId(other));
    }

    private static @Nullable UUID ownerId(GolemCoreEntity c) {
        Entity o = SummonManager.getOwner(c);
        return o == null ? null : o.getUUID();
    }

    /**
     * Um golpe em {@code at}: cada golem atingível com blocos a até {@code radius} perde até {@code maxBlocks} blocos
     * (no máximo uma vez por golpe: {@code already} guarda quem já apanhou). Devolve quantos blocos saíram no total.
     */
    public static int hitGolems(ServerLevel level, GolemCoreEntity attacker, @Nullable UUID target, Vec3 at, double radius,
                                double blockMult, Vec3 dir, float damage, @Nullable Set<UUID> already) {
        int maxBlocks = (int) Math.round(GolemConfig.GOLEM_VS_GOLEM_BLOCKS.get() * blockMult);
        if (maxBlocks <= 0) return 0;
        int total = 0;
        for (GolemCoreEntity other : level.getEntitiesOfClass(GolemCoreEntity.class, new AABB(at, at).inflate(26))) {
            GolemBody ob = other.getBody();
            if (ob == null || ob.state() == GolemBody.State.COLLAPSING) continue;
            if (already != null && already.contains(other.getUUID())) continue;
            if (!canHurt(attacker, other, target)) continue;
            Vec3 d = dir.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : dir.normalize();
            double tough = ob.toughness(level);
            double sizeRatio = attacker.getBody() == null ? 1 : attacker.getBody().scale() / Math.max(0.3, ob.scale());
            int take = Math.max(1, (int) Math.round(maxBlocks * sizeRatio / tough));
            int n = ob.damageAt(level, at, radius, take, false, new Vector3d(d.x, d.y + 0.25, d.z).mul(12.0 * sizeRatio));
            if (n == 0) continue;
            ob.markGolemHit();
            // o tranco: o corpo todo é empurrado para trás e o golpe que ele estava dando é interrompido
            Vec3 flat = new Vec3(d.x, 0, d.z);
            if (flat.lengthSqr() > 1e-4) {
                flat = flat.normalize().scale(Math.min(2.5, 1.4 * blockMult * sizeRatio));
                ob.root().add(flat.x, 0, flat.z);
            }
            other.brain().stagger((int) Math.round(12 * blockMult * sizeRatio));
            // golpe na junta: depois de alguns, o membro solta
            GolemBlueprint.Part cut = ob.wearJoint(level, at, 2.2 * Math.max(0.6, ob.scale()), blockMult * sizeRatio);
            if (cut != null) {
                for (GolemBody.Detached det : ob.sever(level, cut, new Vector3d(d.x, d.y + 0.4, d.z).mul(6.0))) other.brain().severed(det);
                level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 2.0f, 0.5f);
                dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] golem contra golem: junta quebrada, {} caiu", cut);
            }
            total += n;
            if (already != null) already.add(other.getUUID());
            // o núcleo sente mais quando o peito já está aberto
            float coreDmg = (float) (damage * 0.3 * (1.6 - ob.torsoIntegrity()));
            other.hurt(level.damageSources().mobAttack(attacker), coreDmg);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.HOSTILE, 2.0f, 0.5f);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.DEEPSLATE_BRICKS_BREAK, SoundSource.HOSTILE, 2.0f, 0.6f);
            level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 2, 0.6, 0.6, 0.6, 0);
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 30, 1.0, 1.0, 1.0, 0.4);
            dev.aetherfall.golems.net.CameraShake.send(level, at.x, at.y, at.z, 0.9f, 36f);
            dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] golem contra golem: {} blocos arrancados (núcleo -{})",
                    n, String.format("%.1f", coreDmg));
        }
        return total;
    }

    /** Centro do alvo para mirar: num golem, o núcleo dentro do tronco; senão o meio da criatura. */
    public static Vec3 centerOf(ServerLevel level, net.minecraft.world.entity.LivingEntity t) {
        if (t instanceof GolemCoreEntity g && g.getBody() != null) {
            Vector3d c = g.getBody().coreWorld(level);
            return new Vec3(c.x, c.y, c.z);
        }
        return t.position().add(0, t.getBbHeight() * 0.5, 0);
    }

    /** O golem mais perto mirado pelo raio (até a parede mais próxima), ou null. */
    /**
     * Raio contra o terreno que ignora os corpos do Sable: com o Sable, um raio que bate num bloco de um corpo físico
     * (o golem) devolve o ponto nas coordenadas escondidas onde o Sable guarda esse corpo (a milhões de blocos), e
     * qualquer distância calculada com ele explode. Esses acertos viram "não bateu em nada" (os golens são testados à
     * parte, voxel a voxel).
     */
    public static net.minecraft.world.phys.BlockHitResult clipWorld(net.minecraft.world.level.Level level, net.minecraft.world.level.ClipContext ctx) {
        net.minecraft.world.phys.BlockHitResult hit = level.clip(ctx);
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return hit;
        double len = ctx.getFrom().distanceTo(ctx.getTo());
        boolean bogus = hit.getLocation().distanceTo(ctx.getFrom()) > len + 2
                || dev.aetherfall.golems.physics.SablePhysics.isInPlotGrid(level, hit.getBlockPos());
        if (!bogus) return hit;
        Vec3 d = ctx.getTo().subtract(ctx.getFrom());
        return net.minecraft.world.phys.BlockHitResult.miss(ctx.getTo(), net.minecraft.core.Direction.getNearest(d.x, d.y, d.z),
                net.minecraft.core.BlockPos.containing(ctx.getTo()));
    }

    public static boolean DEBUG_AIM = System.getenv("AG_SCENARIO") != null;

    public static @Nullable GolemCoreEntity aimedGolem(ServerLevel level, Vec3 eye, Vec3 look, double range,
                                                       @Nullable GolemCoreEntity except, double[] distOut) {
        GolemCoreEntity best = null;
        double bestT = range;
        for (GolemCoreEntity g : level.getEntitiesOfClass(GolemCoreEntity.class, new AABB(eye, eye).inflate(range + 16))) {
            if (g == except || g.getBody() == null || g.getBody().state() == GolemBody.State.COLLAPSING) continue;
            double t = g.getBody().rayHit(level, eye, look, bestT);
            if (DEBUG_AIM) {
                var vs = g.getBody().voxelsWorld(level);
                double minPerp = 1e9, atT = 0;
                for (var va : vs) {
                    double rx = va.w().x - eye.x, ry = va.w().y - eye.y, rz = va.w().z - eye.z;
                    double tt = rx * look.x + ry * look.y + rz * look.z;
                    double pp = Math.sqrt(Math.max(0, rx * rx + ry * ry + rz * rz - tt * tt));
                    if (pp < minPerp) { minPerp = pp; atT = tt; }
                }
                dev.aetherfall.golems.AetherGolems.LOGGER.info("[mira] golem {} voxels={} perpMin={} em t={} hit={} max={} core={} olho={} dir={}",
                        g.getId(), vs.size(), String.format("%.2f", minPerp), String.format("%.1f", atT), t, bestT, g.position(), eye, look);
            }
            if (t >= 0 && t < bestT) { bestT = t; best = g; }
        }
        if (distOut != null && distOut.length > 0) distOut[0] = bestT;
        return best;
    }
}
