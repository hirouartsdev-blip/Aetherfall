package dev.aetherfall.golems.golem;

import dev.aetherfall.golems.entity.GolemCoreEntity;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * O tranco de um impacto no chão: quem está perto mas não foi atingido leva um empurrão
 * para longe do centro (mais forte perto, quase nada na borda), e um pulinho para cima.
 */
public final class ImpactPush {
    private ImpactPush() {}

    /**
     * @param hitRadius raio de quem já levou o golpe (esses ficam de fora: já foram jogados longe)
     * @param radius    até onde o tranco chega
     * @param strength  força do empurrão no centro (blocos/tick)
     */
    public static void push(ServerLevel level, GolemCoreEntity core, Vec3 at, double hitRadius, double radius, double strength, Set<? extends Entity> alreadyHit) {
        Entity owner = SummonManager.getOwner(core);
        dev.aetherfall.golems.AetherGolems.LOGGER.debug("[golem] tranco em volta de {} raio {}", at, radius);
        for (Entity e : level.getEntities((Entity) null, new AABB(at, at).inflate(radius, 3.5, radius))) {
            if (e == core || e instanceof GolemCoreEntity || alreadyHit.contains(e)) continue;
            if (!(e instanceof LivingEntity || e instanceof ItemEntity)) continue;
            if (e.isSpectator() || e.getY() > at.y + 3.0) continue; // quem está em cima do golem ou voando não sente
            if (e instanceof Player p && (p.getAbilities().flying)) continue;
            Vec3 away = e.position().subtract(at).multiply(1, 0, 1);
            double d = away.length();
            if (d > radius) continue;
            if (d < 1e-3) away = new Vec3(1, 0, 0); else away = away.scale(1 / d);
            double f = 1.0 - Math.max(0, d - hitRadius * 0.5) / (radius - hitRadius * 0.5); // 1 perto, 0 na borda
            f = Math.max(0.15, Math.min(1, f));
            // o dono e as invocações dele levam metade: é um tranco, não um golpe
            if (e == owner || (owner != null && e instanceof LivingEntity && SummonManager.getOwner(e) == owner)) f *= 0.5;
            double s = strength * f;
            dev.aetherfall.golems.AetherGolems.LOGGER.debug("[golem] tranco em {} a {} blocos: forca {}", e.getType().getDescriptionId(),
                    String.format("%.1f", d), String.format("%.2f", s));
            e.push(away.x * s, 0.15 + 0.2 * f, away.z * s);
            e.hurtMarked = true;
        }
    }
}
