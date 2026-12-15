package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.combat.SpellUse;
import dev.aetherfall.lwe.sim.combat.SpellUse.Kind;
import dev.aetherfall.lwe.sim.magic.SpellInfo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * O mago escolhe a magia como um mago de verdade (pedido do dono: "todas as magias do Iron's Spells [...] sem ferir os
 * aliados"). Pela {@link SpellUse} de cada magia, na ordem:
 * <ol>
 *   <li>fuga (teleporte, passo) se um inimigo o alcançou;</li>
 *   <li>proteção ou cura em si mesmo, se ferido;</li>
 *   <li>cura no aliado ferido;</li>
 *   <li>antes do choque: bênçãos e reforços na linha da frente;</li>
 *   <li>invocar ajudantes;</li>
 *   <li>prender ou deixar lento o inimigo, para os aliados irem nele;</li>
 *   <li>ataque: área se os inimigos estão juntos, cone se perto, raio ou projétil.</li>
 * </ol>
 * Cada opção só vale se for segura ({@link SpellUse#safe}): linha livre, nenhum aliado na explosão ou no cone. Nada
 * serve: espera. Ao lançar, avisa os aliados ({@link MagicZones}).
 */
public final class SpellTactics {
    static final double LOOK = 30;

    private SpellTactics() {}

    public static boolean enabled() {
        return dev.aetherfall.lwe.core.LweConfig.COMBAT_TACTICS.get();
    }

    static SpellUse.P p(Vec3 v) {
        return new SpellUse.P(v.x, v.y, v.z);
    }

    static SpellUse.P p(LivingEntity e) {
        return new SpellUse.P(e.getX(), e.getY(0.5), e.getZ());
    }

    /**
     * A magia da vez, ou nulo (nada serve agora).
     *
     * @param ready         magia sem tempo de espera agora
     * @param summonedLately invocou há pouco
     */
    @Nullable
    public static SpellInfo choose(CivilianBody b, List<SpellInfo> known, LivingEntity target, Predicate<String> ready, boolean summonedLately) {
        if (!(b.level() instanceof ServerLevel level)) return null;
        long now = level.getGameTime();
        List<CivilianBody> allies = level.getEntitiesOfClass(CivilianBody.class, b.getBoundingBox().inflate(LOOK, 10, LOOK),
                c -> c != b && c.isAlive() && c.isAlly(b));
        List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(LOOK, 10, LOOK),
                e -> e != b && e.isAlive() && ShieldReflex.hostile(b, e));
        List<SpellUse.P> ap = new ArrayList<>(), ep = new ArrayList<>();
        allies.forEach(a -> ap.add(p(a)));
        enemies.forEach(e -> ep.add(p(e)));
        SpellUse.P me = p(b);
        double hp = b.getHealth() / b.getMaxHealth();
        LivingEntity wounded = null;
        for (CivilianBody a : allies)
            if (a.getHealth() < a.getMaxHealth() * 0.5f && a.distanceToSqr(b) < 16 * 16 && (wounded == null || a.getHealth() < wounded.getHealth()))
                wounded = a;
        boolean caught = enemies.stream().anyMatch(e -> e.distanceToSqr(b) < 5 * 5 && !GolemSupport.isGolem(e));
        boolean beforeClash = now - b.combat.lastSupport > 600 && !allies.isEmpty()
                && enemies.stream().anyMatch(e -> allies.stream().anyMatch(a -> a.distanceToSqr(e) < 30 * 30))
                && enemies.stream().noneMatch(e -> allies.stream().anyMatch(a -> a.distanceToSqr(e) < 4 * 4));
        LivingEntity front = frontLiner(allies, target);
        boolean preyTaken = MagicZones.prey(level, b.persona().flatMap(x -> x.faction()).orElse(null) == null ? null
                : b.persona().get().faction().get()) != null;
        int clustered = 0;
        for (LivingEntity e : enemies) if (e.distanceToSqr(target) < 5 * 5) clustered++;

        List<List<Kind>> order = new ArrayList<>();
        if (caught) order.add(List.of(Kind.ESCAPE, Kind.AREA_SELF));
        if (hp < 0.5) order.add(List.of(Kind.SELF_BUFF));
        if (wounded != null) order.add(List.of(Kind.ALLY_BUFF, Kind.ALLY_AREA));
        if (beforeClash) order.add(List.of(Kind.ALLY_AREA, Kind.ALLY_BUFF, Kind.SELF_BUFF));
        if (!summonedLately) order.add(List.of(Kind.SUMMON));
        if (!preyTaken && !allies.isEmpty()) order.add(List.of(Kind.CONTROL));
        if (clustered >= 2) order.add(List.of(Kind.AREA_TARGET));
        order.add(List.of(Kind.CONE, Kind.BOLT, Kind.AREA_TARGET, Kind.MELEE));
        for (List<Kind> kinds : order) {
            List<SpellInfo> options = new ArrayList<>();
            for (SpellInfo s : known) {
                if (!ready.test(s.id())) continue;
                SpellUse.Use u = SpellUse.of(s.id());
                if (!kinds.contains(u.kind())) continue;
                LivingEntity at = aimFor(b, u, target, wounded, front);
                if (at == null) continue;
                if (!SpellUse.safe(u, me, u.kind() == Kind.ALLY_AREA || u.kind() == Kind.SELF_BUFF || u.kind() == Kind.SUMMON
                        || u.kind() == Kind.ESCAPE || u.kind() == Kind.AREA_SELF ? (u.kind() == Kind.AREA_SELF ? p(target) : me) : p(at), ap, ep))
                    continue;
                if ((u.kind() == Kind.BOLT || u.kind() == Kind.CONTROL || u.kind() == Kind.ALLY_BUFF) && at != b && !b.hasLineOfSight(at)
                        && !GolemSupport.isGolem(at)) continue;
                options.add(s);
            }
            if (!options.isEmpty()) {
                SpellInfo pick = options.get(b.getRandom().nextInt(options.size()));
                b.combat.supportAim = kinds.contains(Kind.ALLY_BUFF) ? aimFor(b, SpellUse.of(pick.id()), target, wounded, front) : null;
                return pick;
            }
        }
        return null;
    }

    /** Linha da frente: o aliado de escudo mais perto do inimigo (para reforço antes do choque). */
    @Nullable
    static LivingEntity frontLiner(List<CivilianBody> allies, LivingEntity target) {
        CivilianBody best = null;
        for (CivilianBody a : allies)
            if (!dev.aetherfall.lwe.magic.MageCombat.isMage(a) && (best == null || a.distanceToSqr(target) < best.distanceToSqr(target))) best = a;
        return best;
    }

    @Nullable
    static LivingEntity aimFor(CivilianBody b, SpellUse.Use u, LivingEntity target, @Nullable LivingEntity wounded, @Nullable LivingEntity front) {
        return switch (u.kind()) {
            case ALLY_BUFF -> wounded != null ? wounded : front;
            case SELF_BUFF, ALLY_AREA, SUMMON, ESCAPE, AREA_SELF -> b;
            default -> target;
        };
    }

    /** Para quem o mago olha ao lançar (inimigo, aliado a reforçar, ou ele mesmo). Na fuga, vira de costas para o perigo. */
    public static LivingEntity aim(CivilianBody b, SpellInfo s, LivingEntity target) {
        SpellUse.Use u = SpellUse.of(s.id());
        if (u.kind() == Kind.ALLY_BUFF && b.combat.supportAim != null && b.combat.supportAim.isAlive()) return b.combat.supportAim;
        if (u.kind() == Kind.ESCAPE) {
            // Teleporte e passo vão para onde ele olha: olha para longe do inimigo (e um pouco para baixo, para o chão).
            Vec3 away = b.position().subtract(target.position()).multiply(1, 0, 1);
            if (away.lengthSqr() < 1e-3) away = new Vec3(1, 0, 0);
            GolemSupport.face(b, b.getEyePosition().add(away.normalize().scale(10)).add(0, -1.5, 0));
            return b;
        }
        return switch (u.kind()) {
            case SELF_BUFF, ALLY_AREA, SUMMON, AREA_SELF -> b;
            default -> target;
        };
    }

    /** Lançou: avisa os aliados (zona onde a magia vai cair; presa para atacar). */
    public static void onCast(CivilianBody b, SpellInfo s, LivingEntity aim, LivingEntity target, int castTicks) {
        if (!(b.level() instanceof ServerLevel level)) return;
        var faction = b.persona().flatMap(x -> x.faction()).orElse(null);
        if (faction == null) return;
        SpellUse.Use u = SpellUse.of(s.id());
        long now = level.getGameTime();
        if (u.kind() == Kind.ALLY_AREA || u.kind() == Kind.ALLY_BUFF) b.combat.lastSupport = now;
        double[] z = SpellUse.dangerZone(u, p(b), p(target));
        if (z != null) MagicZones.zone(level, faction, new Vec3(z[0], z[1], z[2]), z[3], now + Math.max(40, castTicks + 40), b.getName().getString());
        if (u.kind() == Kind.CONTROL && target.isAlive()) MagicZones.prey(level, faction, target, now + 120, b.getName().getString());
    }
}
