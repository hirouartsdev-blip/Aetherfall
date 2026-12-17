package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Linha de tiro limpa (pedido do dono: o mago "só tem que tomar cuidado com os aliados"). Antes de lançar uma magia de
 * ataque (raio, projétil), o mago confere se tem algum companheiro na frente; se tem, não dispara: dá um passo de lado e
 * tenta de novo. Com o raio contínuo (Zoltraak) já disparado, corta o raio se alguém entrar na frente.
 */
public final class FireLine {
    private FireLine() {}

    /** Algum aliado do atirador perto da linha (até ~1 bloco de folga) entre {@code from} e {@code to}. */
    public static boolean allyInTheWay(CivilianBody b, Vec3 from, Vec3 to) {
        AABB box = new AABB(from, to).inflate(1.5);
        for (CivilianBody c : b.level().getEntitiesOfClass(CivilianBody.class, box, c -> c != b && c.isAlive() && c.isAlly(b))) {
            if (c.getBoundingBox().inflate(0.7).clip(from, to).isPresent()) return true;
        }
        return false;
    }

    public static boolean allyInTheWay(CivilianBody b, LivingEntity target) {
        return allyInTheWay(b, b.getEyePosition(), target.getEyePosition());
    }

    /** Passo de lado (3 blocos, alternando o lado) para abrir a linha até o alvo. */
    public static void sidestep(CivilianBody b, LivingEntity target) {
        Vec3 to = target.position().subtract(b.position()).multiply(1, 0, 1);
        if (to.lengthSqr() < 1e-4) return;
        Vec3 side = new Vec3(-to.z, 0, to.x).normalize().scale(((b.tickCount / 40) % 2 == 0) ? 3 : -3);
        b.getNavigation().moveTo(b.getX() + side.x, b.getY(), b.getZ() + side.z, 1.1);
    }
}
