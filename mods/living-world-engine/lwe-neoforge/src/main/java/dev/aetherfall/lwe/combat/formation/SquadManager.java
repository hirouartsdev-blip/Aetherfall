package dev.aetherfall.lwe.combat.formation;

import dev.aetherfall.lwe.combat.CombatRoles;
import dev.aetherfall.lwe.combat.CombatState;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.combat.CombatStyle;
import dev.aetherfall.lwe.sim.combat.Formation;
import dev.aetherfall.lwe.sim.combat.Posture;
import dev.aetherfall.lwe.sim.combat.Tactics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Grupos em luta (pedido do dono: "formações em grupos pra lutar, se defender, às vezes uma roda pra ninguém atacar eles
 * pelas costas [...] parede de escudos").
 *
 * <p>A cada meio segundo, em cada mundo: junta os lutadores Villager e Pillager da mesma facção que estão a até
 * {@link #LINK} blocos uns dos outros e em que pelo menos um está lutando. Com 3 ou mais, o mais graduado (Campeão,
 * depois quem tem mais experiência) é o líder e escolhe a formação ({@link Tactics#choose}); cada um recebe um lugar
 * ({@link Formation#slots}), anda até ele pelo caminho normal e luta dali. Quem não acha chão no seu lugar luta solto;
 * se mais da metade não acha, o grupo desfaz a formação por 3 segundos e tenta de novo.
 *
 * <p>Goblin e Ogro nunca entram (ver {@code Brawlers}). Vigia, mago, quem está recuando ferido e tripulante no posto
 * também não.
 */
public final class SquadManager {
    static final double LINK = 10, SCAN = 70;
    static final int PERIOD = 10, ORDER_TICKS = 25;

    /** O que cada grupo lembra entre uma conta e outra (pelo líder). */
    static final class Memo {
        Formation shape = Formation.NONE;
        final dev.aetherfall.lwe.sim.combat.FormationClock clock = new dev.aetherfall.lwe.sim.combat.FormationClock();
        long since, seen, brokenUntil, lastContact;
        @Nullable Vec3 anchor;
        double facing;
        int size;
        String leaderName = "";
        /** Facção do grupo (para o mago achar a linha dos seus). */
        @Nullable dev.aetherfall.lwe.sim.id.Key faction;
        /** Esperando atrás do golem aliado. */
        boolean reserve;
        /** Última zona de magia e última presa avisadas (para o líder gritar uma vez só). */
        @Nullable Object zoneSeen, preySeen;
        /** Passaram pelo golem: a reserva luta pelo menos até aqui (sem ficar trocando de ordem). */
        long passedUntil;
        /** Defende, ataca ou é encontro; {@link #hold}: onde a defesa segura; {@link #sally}: a defesa saiu para cima. */
        @Nullable Posture posture;
        @Nullable Vec3 hold;
        boolean sally;
        /** O inimigo chegou perto: a defesa vai para cima dele (não fica presa no lugar). */
        boolean closing;
        /** Para onde a defesa olha enquanto espera (só muda se o inimigo vier de outro lado). */
        double holdFacing = Double.NaN;
        /** Distância média de cada um até o seu lugar (para ver se a formação está firme). */
        double off;
        /** O maior peso de inimigos visto nesta postura (para saber quando o ataque quebrou). */
        double enemyPeak;
    }

    private static final Map<ServerLevel, Map<UUID, Memo>> MEMOS = new WeakHashMap<>();

    private SquadManager() {}

    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (now % PERIOD != 0 || !dev.aetherfall.lwe.core.LweConfig.COMBAT_TACTICS.get()) return;
        Map<UUID, Memo> memos = MEMOS.computeIfAbsent(level, l -> new HashMap<>());
        memos.values().removeIf(m -> now - m.seen > 100);
        List<CivilianBody> fighters = new ArrayList<>();
        for (CivilianBody b : level.getEntities(EntityTypeTest.forClass(CivilianBody.class), SquadManager::candidate)) fighters.add(b);
        if (fighters.size() < Tactics.MIN_SQUAD) return;
        for (List<CivilianBody> group : clusters(fighters)) {
            if (group.size() < Tactics.MIN_SQUAD) continue;
            if (group.stream().noneMatch(SquadManager::engaged)) continue;
            command(level, group, memos, now);
        }
    }

    static boolean candidate(CivilianBody b) {
        return b.isAlive() && b.isFighter() && CombatRoles.style(b).formations() && !b.isLookout() && !b.retreating()
                && b.combat.gateUntil <= b.level().getGameTime() // no portão: a ordem é do portão (GateWar)
                && !b.onDuty() && !dev.aetherfall.lwe.magic.MageCombat.isMage(b) && b.persona().flatMap(p -> p.faction()).isPresent();
    }

    static boolean engaged(CivilianBody b) {
        LivingEntity t = b.getTarget();
        return t != null && t.isAlive();
    }

    /** Grupos: mesma facção e encadeados a até {@link #LINK} blocos. */
    static List<List<CivilianBody>> clusters(List<CivilianBody> all) {
        int n = all.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                CivilianBody a = all.get(i), c = all.get(j);
                if (a.distanceToSqr(c) <= LINK * LINK && a.isAlly(c)) parent[find(parent, i)] = find(parent, j);
            }
        Map<Integer, List<CivilianBody>> by = new HashMap<>();
        for (int i = 0; i < n; i++) by.computeIfAbsent(find(parent, i), k -> new ArrayList<>()).add(all.get(i));
        return new ArrayList<>(by.values());
    }

    private static int find(int[] p, int i) {
        while (p[i] != i) i = p[i] = p[p[i]];
        return i;
    }

    static void command(ServerLevel level, List<CivilianBody> group, Map<UUID, Memo> memos, long now) {
        group.sort(Comparator.comparing(net.minecraft.world.entity.Entity::getUUID));
        int[] ranks = new int[group.size()];
        for (int i = 0; i < ranks.length; i++) ranks[i] = CombatRoles.rank(group.get(i));
        CivilianBody leader = group.get(Tactics.leader(ranks));
        CombatStyle style = CombatRoles.style(leader);
        Vec3 center = Vec3.ZERO;
        float hp = 0;
        for (CivilianBody b : group) {
            center = center.add(b.position());
            hp += b.getHealth() / b.getMaxHealth();
        }
        center = center.scale(1.0 / group.size());
        hp /= group.size();
        // Inimigos por perto (de qualquer membro), na direção vista do centro do grupo.
        final Vec3 c0 = center;
        List<LivingEntity> threats = level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(center, center).inflate(SCAN, 8, SCAN),
                e -> e.isAlive() && !(e instanceof CivilianBody cb && cb.isAlly(leader)) && hostileToGroup(group, e)
                        && !(e instanceof Player p && (p.isCreative() || p.isSpectator())));
        Memo memo = memos.computeIfAbsent(leader.getUUID(), k -> new Memo());
        memo.seen = now;
        memo.size = group.size();
        memo.leaderName = leader.getName().getString();
        if (threats.isEmpty()) {
            release(group);
            memo.clock.drop();
            memo.shape = Formation.NONE;
            return;
        }
        double[] bearings = new double[threats.size()];
        Vec3 threatMean = Vec3.ZERO;
        for (int i = 0; i < bearings.length; i++) {
            Vec3 p = threats.get(i).position();
            bearings[i] = Math.atan2(p.z - c0.z, p.x - c0.x);
            threatMean = threatMean.add(p);
        }
        threatMean = threatMean.scale(1.0 / threats.size());
        LivingEntity isolated = isolated(threats, center);
        int rangedThreats = (int) threats.stream().filter(SquadManager::shooter).count();
        boolean contact = false;
        for (CivilianBody b : group) for (LivingEntity t : threats) if (!shooter(t) && t.distanceToSqr(b) < 4 * 4) contact = true;
        // O empurrão de um golpe afasta o inimigo por um instante: o contato "dura" um pouco depois do choque.
        if (contact) memo.lastContact = now;
        contact = Tactics.inContact(contact, now, memo.lastContact);
        var sit = new Tactics.Situation(group.size(), hp, bearings, isolated != null, rangedThreats, contact);
        // Golem aliado em campo: ele vai na frente e o grupo espera de reserva atrás dele. Se o inimigo passa pelo golem
        // (chega perto do grupo, ou fica mais perto do grupo que o golem), a reserva luta; se o golem cai, avança.
        LivingEntity golem = dev.aetherfall.lwe.combat.GolemSupport.friendlyGolem(leader, SCAN);
        boolean passed = false;
        if (golem != null) for (LivingEntity t : threats) {
            if (dev.aetherfall.lwe.combat.GolemSupport.isGolem(t)) continue;
            double dt = t.position().distanceToSqr(c0);
            if (dt < 10 * 10 || dt < golem.position().distanceToSqr(c0)) {
                passed = true;
                break;
            }
        }
        if (passed) memo.passedUntil = now + 200;
        boolean reserve = golem != null && now >= memo.passedUntil;
        // (Esperando na defesa, a linha não sai do lugar de qualquer jeito: o líder não fica gritando sobre o golem.)
        boolean waiting = memo.posture == Posture.DEFEND && !memo.sally && !memo.closing;
        if (reserve != memo.reserve) {
            if (!waiting) shout(level, leader, style == CombatStyle.AGGRESSIVE, reserve ? "Deixem o golem ir na frente! Segurem a linha!"
                    : golem == null ? "O golem caiu! Avançar!" : "Passaram pelo golem! Atacar!");
            memo.reserve = reserve;
            memo.anchor = null;
        }
        // Magos do grupo: presa marcada (preso, gelado, lento) → todos nela; magia de área para cair perto do inimigo →
        // a linha espera (não avança para dentro dela).
        var faction = leader.persona().flatMap(p -> p.faction()).orElseThrow();
        memo.faction = faction;
        dev.aetherfall.lwe.combat.MagicZones.Prey prey = dev.aetherfall.lwe.combat.MagicZones.prey(level, faction);
        if (prey != null && prey.target().distanceToSqr(c0) > SCAN * SCAN) prey = null;
        if (prey != null && prey != memo.preySeen) {
            memo.preySeen = prey;
            shout(level, leader, style == CombatStyle.AGGRESSIVE, "Ele está preso! Todos nele!");
        }
        dev.aetherfall.lwe.combat.MagicZones.Zone zoneAhead = dev.aetherfall.lwe.combat.MagicZones.near(level, faction, threatMean, 6);
        if (zoneAhead != null && zoneAhead != memo.zoneSeen && !reserve) {
            memo.zoneSeen = zoneAhead;
            shout(level, leader, style == CombatStyle.AGGRESSIVE, "Esperem a magia cair!");
        }
        // Defende, ataca ou encontro. Quem defende forma no lugar e espera; sai para cima quando o ataque quebra.
        Posture posture = posture(level, group, leader, faction, c0, threats.size());
        int enemyMelee = threats.size() - rangedThreats;
        double weight = Posture.weight(enemyMelee, rangedThreats);
        if (posture != memo.posture) {
            if (memo.posture != null || posture != Posture.MEET)
                shout(level, leader, style == CombatStyle.AGGRESSIVE, switch (posture) {
                    case DEFEND -> "Segurem a posição! Deixem eles virem!";
                    case ATTACK -> "Avançar! Em formação!";
                    case MEET -> "Formem! Vamos ao encontro deles!";
                });
            memo.posture = posture;
            memo.sally = false;
            memo.closing = false;
            memo.holdFacing = Double.NaN;
            memo.enemyPeak = 0;
            memo.hold = posture == Posture.DEFEND ? c0 : null;
            memo.anchor = null;
        }
        memo.enemyPeak = Math.max(memo.enemyPeak, weight);
        if (posture == Posture.DEFEND && !memo.sally && Posture.sally(group.size(), enemyMelee, rangedThreats, memo.enemyPeak)) {
            memo.sally = true;
            memo.anchor = null;
            shout(level, leader, style == CombatStyle.AGGRESSIVE, "Eles quebraram! Atrás deles!");
        }
        // O inimigo de perto chegou (a uns 12 blocos da linha): agora sim, a defesa vai para cima. Atirador lá longe não
        // puxa ninguém para fora.
        if (posture == Posture.DEFEND && !memo.sally && !memo.closing && memo.hold != null) {
            for (LivingEntity t : threats)
                if (!shooter(t) && t.position().distanceTo(memo.hold) <= Posture.CHARGE_AT) {
                    memo.closing = true;
                    memo.anchor = null;
                    shout(level, leader, style == CombatStyle.AGGRESSIVE, "Agora! Pra cima deles!");
                    break;
                }
        }
        final Vec3 hold = posture == Posture.DEFEND && !memo.sally && !memo.closing ? memo.hold : null;
        Formation wanted = memo.brokenUntil > now ? Formation.NONE : reserve ? Formation.LINE
                : prey != null && !dev.aetherfall.lwe.combat.GolemSupport.isGolem(prey.target())
                        && (hold == null || prey.target().position().distanceTo(hold) <= Posture.DEFEND_REACH + 4) ? Formation.WEDGE : Tactics.choose(style, sit, memo.clock.recent(now));
        // Esperando: parede de escudos simples (sem ficar trocando de formação), e ninguém sai para cercar longe.
        if (hold != null && wanted == Formation.TESTUDO) wanted = Formation.LINE;
        if (hold != null && wanted == Formation.WEDGE) {
            LivingEntity aim = prey != null ? prey.target() : isolated != null ? isolated
                    : leader.getTarget() != null && leader.getTarget().isAlive() ? leader.getTarget() : nearest(threats, hold);
            if (rangedThreats == threats.size()) aim = nearest(threats, hold);
            if (aim.position().distanceTo(hold) > Posture.DEFEND_REACH + 4 || nearest(threats, hold).position().distanceTo(hold) > Posture.DEFEND_REACH + 4)
                wanted = Formation.LINE;
        }
        // Relógio da formação (sem ficar trocando de forma toda hora; ver FormationClock).
        var order = memo.clock.step(wanted, now);
        Formation shape = order.shape();
        if (shape != memo.shape) memo.anchor = null;
        if (order.changed()) announce(level, leader, style, shape, hold != null);
        memo.since = memo.clock.since();
        memo.shape = shape;
        if (shape == Formation.NONE) {
            release(group);
            return;
        }
        // Ponto e frente da formação.
        final dev.aetherfall.lwe.combat.MagicZones.Prey preyNow = prey;
        LivingEntity focus = preyNow != null ? preyNow.target() : isolated != null ? isolated : leader.getTarget() != null && leader.getTarget().isAlive() ? leader.getTarget()
                : nearest(threats, center);
        // Só sobraram atiradores: o cerco vai no atirador mais perto.
        if (shape == Formation.WEDGE && rangedThreats == threats.size()) focus = nearest(threats, center);
        Vec3 anchor = hold != null ? hold : memo.anchor != null ? memo.anchor : center;
        double facing;
        switch (shape) {
            case LINE -> {
                // A parede anda devagar até o inimigo (até 3 blocos dele) e para: quem chega bate no escudo.
                LivingEntity near = nearest(threats, anchor);
                Vec3 to = near.position().subtract(anchor).multiply(1, 0, 1);
                double d = to.length(), step = zoneAhead != null || hold != null ? 0 : style == CombatStyle.DISCIPLINED ? 0.5 : 0.9; // espera a magia / segura
                if (d > 3.0) anchor = anchor.add(to.normalize().scale(Math.min(step, d - 3.0)));
                facing = Math.atan2(threatMean.z - anchor.z, threatMean.x - anchor.x);
            }
            case RING -> facing = Tactics.meanBearing(bearings);
            case TESTUDO -> {
                // A tartaruga anda devagar, de escudos levantados, até o inimigo mais perto.
                LivingEntity near = nearest(threats, anchor);
                Vec3 to = near.position().subtract(anchor).multiply(1, 0, 1);
                double d = to.length();
                if (d > 3.0 && hold == null) anchor = anchor.add(to.normalize().scale(Math.min(0.35, d - 3.0)));
                facing = Math.atan2(threatMean.z - anchor.z, threatMean.x - anchor.x);
            }
            case WEDGE -> {
                anchor = focus.position();
                facing = Math.atan2(focus.getZ() - center.z, focus.getX() - center.x);
            }
            case RETREAT -> {
                Vec3 home = leader.persona().flatMap(p -> leader.sim().flatMap(s -> s.homeOf(p)))
                        .map(h -> new Vec3(h.center().x(), c0.y, h.center().z()))
                        .filter(h -> h.distanceToSqr(c0) < 96 * 96 && h.distanceToSqr(c0) > 4 * 4).orElse(null);
                Vec3 away = home != null ? home.subtract(anchor) : anchor.subtract(threatMean);
                away = away.multiply(1, 0, 1);
                if (away.lengthSqr() > 1e-4) anchor = anchor.add(away.normalize().scale(0.5));
                facing = Math.atan2(threatMean.z - anchor.z, threatMean.x - anchor.x);
            }
            default -> facing = 0;
        }
        if (reserve && shape == Formation.LINE && hold == null) {
            // Reserva: linha parada atrás do golem, virada para o inimigo. (Quem defende não segue o golem: ele vai
            // sozinho e a linha fica no lugar.)
            anchor = dev.aetherfall.lwe.combat.GolemSupport.behind(golem, threatMean, dev.aetherfall.lwe.combat.GolemSupport.BEHIND);
            facing = Math.atan2(threatMean.z - anchor.z, threatMean.x - anchor.x);
        }
        if (hold != null && shape == Formation.LINE) {
            // Esperando: a linha olha sempre para o mesmo lado; só vira se o inimigo vier de outro lado (45 graus).
            double diff = Double.isNaN(memo.holdFacing) ? Math.PI : Math.abs(Math.atan2(Math.sin(facing - memo.holdFacing), Math.cos(facing - memo.holdFacing)));
            if (diff > Math.PI / 4) memo.holdFacing = facing;
            facing = memo.holdFacing;
        }
        memo.anchor = anchor;
        memo.facing = facing;
        double off = 0;
        int counted = 0;
        for (CivilianBody b : group) if (b.combat.slot != null) { off += Math.sqrt(b.distanceToSqr(b.combat.slot)); counted++; }
        memo.off = counted == 0 ? 0 : off / counted;
        // Lugares: cada um pega o mais perto do seu papel.
        boolean cover = shape == Formation.RETREAT || shape == Formation.RING;
        List<Formation.Role> roles = new ArrayList<>();
        double[] xs = new double[group.size()], zs = new double[group.size()];
        for (int i = 0; i < group.size(); i++) {
            CivilianBody b = group.get(i);
            roles.add(CombatRoles.role(b, cover));
            xs[i] = b.getX() - anchor.x;
            zs[i] = b.getZ() - anchor.z;
        }
        List<Formation.Slot> slots = shape.slots(roles, facing);
        int[] pick = Formation.assign(slots, xs, zs, roles);
        Vec3[] spots = new Vec3[group.size()];
        int lost = 0;
        for (int i = 0; i < group.size(); i++) {
            Formation.Slot s = slots.get(pick[i] < 0 ? i : pick[i]);
            Double y = stand(level, anchor.x + s.dx(), anchor.z + s.dz(), group.get(i).getY());
            if (y == null) lost++;
            else spots[i] = new Vec3(anchor.x + s.dx(), y, anchor.z + s.dz());
        }
        if (lost * 2 > group.size()) {
            // O terreno não deixa (barranco, água, parede): desfaz e tenta de novo em 3 segundos.
            memo.brokenUntil = now + 60;
            memo.clock.drop();
            memo.shape = Formation.NONE;
            release(group);
            return;
        }
        // Flanco (Pillager em linha): os das pontas da linha dão a volta e batem de lado.
        java.util.Set<CivilianBody> flank = new java.util.HashSet<>();
        int melee = (int) roles.stream().filter(r -> r == Formation.Role.SHIELD || r == Formation.Role.MELEE).count();
        int nFlank = reserve || hold != null ? 0 : Tactics.flankers(style, shape, melee);
        if (nFlank > 0) {
            double sx = -Math.sin(facing), sz = Math.cos(facing);
            final Vec3 a0 = anchor;
            List<CivilianBody> ends = new ArrayList<>(group.stream().filter(b -> !CombatRoles.ranged(b)).toList());
            ends.sort(Comparator.comparingDouble(b -> -Math.abs((b.getX() - a0.x) * sx + (b.getZ() - a0.z) * sz)));
            flank.addAll(ends.subList(0, Math.min(nFlank, ends.size())));
        }
        // Fogo contra fogo: metade dos atiradores mira nos atiradores do outro lado.
        List<LivingEntity> enemyShooters = threats.stream().filter(SquadManager::shooter).toList();
        int rangedIndex = 0;
        for (int i = 0; i < group.size(); i++) {
            CivilianBody b = group.get(i);
            CombatState st = b.combat;
            Formation.Slot s = slots.get(pick[i] < 0 ? i : pick[i]);
            if (flank.contains(b) && !st.flankDone) {
                // Ponto de lado e um pouco atrás do inimigo, do lado em que ele já está.
                double sx = -Math.sin(facing), sz = Math.cos(facing), fx = Math.cos(facing), fz = Math.sin(facing);
                double side = Math.signum((b.getX() - anchor.x) * sx + (b.getZ() - anchor.z) * sz);
                if (side == 0) side = 1;
                double px = threatMean.x + sx * side * 7 + fx * 2, pz = threatMean.z + sz * side * 7 + fz * 2;
                Double y = stand(level, px, pz, b.getY());
                if (y != null) {
                    st.slot = new Vec3(px, y, pz);
                    st.shape = shape;
                    st.role = Formation.Role.MELEE;
                    st.flank = true;
                    st.orderUntil = now + ORDER_TICKS;
                    continue;
                }
            }
            if (flank.contains(b) && st.flankDone) {
                // Chegou no flanco: luta solto, batendo de lado.
                st.clearOrder();
                LivingEntity t = nearest(threats, b.position());
                if (b.getTarget() == null || !b.getTarget().isAlive()) b.engage(t);
                continue;
            }
            st.flank = false;
            if (spots[i] == null) {
                st.clearOrder();
            } else {
                st.slot = spots[i];
                st.slotFace = (float) Math.toDegrees(s.face()) - 90f;
                st.shape = shape;
                st.role = s.role();
                st.orderUntil = now + ORDER_TICKS;
                st.leader = b == leader;
            }
            // Alvo de cada um: no cerco, todos no mesmo; na parede e na roda, o inimigo mais perto do seu lugar; o
            // besteiro, o mais perto que ele enxerga.
            Vec3 from = spots[i] != null ? spots[i] : b.position();
            LivingEntity t;
            List<LivingEntity> soldiers = threats.stream().filter(x -> !dev.aetherfall.lwe.combat.GolemSupport.isGolem(x)).toList();
            if (soldiers.isEmpty()) soldiers = threats;
            if (shape == Formation.WEDGE && s.role() != Formation.Role.RANGED && !dev.aetherfall.lwe.combat.GolemSupport.isGolem(focus)) t = focus;
            else if (s.role() == Formation.Role.RANGED) {
                t = Tactics.counterBattery(rangedIndex++, enemyShooters.size()) ? nearestVisible(b, enemyShooters) : null;
                if (t == null) t = nearestVisible(b, threats);
            }
            else t = nearest(soldiers, from);
            // De espada contra o golem, não: troca para um soldado.
            if (b.getTarget() != null && dev.aetherfall.lwe.combat.GolemSupport.meleeSkips(b, b.getTarget()) && t != null && !dev.aetherfall.lwe.combat.GolemSupport.isGolem(t)) {
                b.engage(t);
                continue;
            }
            if (t != null && t != b.getTarget() && (b.getTarget() == null || !b.getTarget().isAlive()
                    || shape == Formation.WEDGE || t.distanceToSqr(from) + 4 < b.getTarget().distanceToSqr(from))) b.engage(t);
        }
    }

    /** A linha de um grupo: o meio dela e para onde ela olha (radianos, no chão). */
    public record Line(Vec3 anchor, double facing) {
        /** Quanto o ponto está à frente da linha (negativo: atrás). */
        public double ahead(Vec3 p) {
            return (p.x - anchor.x) * Math.cos(facing) + (p.z - anchor.z) * Math.sin(facing);
        }

        /** O ponto puxado para trás da linha, a pelo menos {@code behind} blocos (de lado fica onde estava). */
        public Vec3 behind(Vec3 p, double behind) {
            double a = ahead(p);
            if (a <= -behind) return p;
            double k = a + behind;
            return new Vec3(p.x - Math.cos(facing) * k, p.y, p.z - Math.sin(facing) * k);
        }
    }

    /**
     * A parede de escudos (ou tartaruga, ou recuo) dos aliados deste corpo mais perto dele, até {@code range} blocos.
     * O mago usa para ficar atrás dela.
     */
    @Nullable
    public static Line lineOf(CivilianBody b, double range) {
        var faction = b.persona().flatMap(p -> p.faction()).orElse(null);
        if (faction == null || !(b.level() instanceof ServerLevel level)) return null;
        long now = level.getGameTime();
        Line best = null;
        double bd = range * range;
        for (Memo m : MEMOS.getOrDefault(level, Map.of()).values()) {
            if (now - m.seen > 30 || m.anchor == null || !faction.equals(m.faction)) continue;
            if (m.shape != Formation.LINE && m.shape != Formation.TESTUDO && m.shape != Formation.RETREAT) continue;
            double d = m.anchor.distanceToSqr(b.position());
            if (d < bd) {
                bd = d;
                best = new Line(m.anchor, m.facing);
            }
        }
        return best;
    }

    /**
     * Postura do grupo: a mandada (encenação) ou pelo lugar. Em casa = dentro de uma vila da sua facção; na terra do
     * inimigo = dentro de uma vila de facção hostil.
     */
    static Posture posture(ServerLevel level, List<CivilianBody> group, CivilianBody leader, dev.aetherfall.lwe.sim.id.Key faction, Vec3 at, int enemies) {
        var ordered = dev.aetherfall.lwe.combat.CombatStage.orderOf(leader);
        if (ordered != null) return ordered;
        for (CivilianBody b : group) if ((ordered = dev.aetherfall.lwe.combat.CombatStage.orderOf(b)) != null) return ordered;
        var sim = leader.sim().orElse(null);
        if (sim == null) return Posture.MEET;
        var dim = dev.aetherfall.lwe.world.DimensionKeys.dimension(level);
        boolean own = false, enemy = false;
        for (var s : sim.communities().settlements()) {
            if (s.abandoned() || s.faction().isEmpty() || !s.center().dimension().equals(dim)) continue;
            double dx = s.center().x() - at.x, dz = s.center().z() - at.z;
            if (dx * dx + dz * dz > (s.radius() + 16.0) * (s.radius() + 16.0)) continue;
            if (s.faction().get().equals(faction)) own = true;
            else if (hostile(sim, faction, s.faction().get())) enemy = true;
        }
        return Posture.of(own, enemy, enemies);
    }

    static boolean hostile(dev.aetherfall.lwe.sim.world.WorldSim sim, dev.aetherfall.lwe.sim.id.Key a, dev.aetherfall.lwe.sim.id.Key b) {
        if (a.equals(b)) return false;
        var defs = sim.definitions();
        var ca = defs.faction(a).flatMap(dev.aetherfall.lwe.sim.civ.FactionDef::civilization);
        var cb = defs.faction(b).flatMap(dev.aetherfall.lwe.sim.civ.FactionDef::civilization);
        if (ca.isEmpty() || cb.isEmpty() || ca.get().equals(cb.get())) return false;
        return sim.diplomacy().get(ca.get(), cb.get(), defs).status().isHostile();
    }

    /** Inimigo que luta de longe (arco, besta, atirador do grupo, esqueleto...). */
    static boolean shooter(LivingEntity e) {
        if (e instanceof CivilianBody c) return CombatRoles.ranged(c) || c.isLookout();
        if (e instanceof net.minecraft.world.entity.monster.RangedAttackMob) return true;
        var m = e.getMainHandItem();
        return m.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem;
    }

    static boolean hostileToGroup(List<CivilianBody> group, LivingEntity e) {
        for (CivilianBody b : group) {
            if (b.getTarget() == e || b.isThreat(e)) return true;
            if (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() == b) return true;
        }
        return false;
    }

    /** Inimigo sozinho: nenhum outro inimigo a menos de 6 blocos dele. O mais perto do grupo. */
    @Nullable
    static LivingEntity isolated(List<LivingEntity> threats, Vec3 center) {
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity t : threats) {
            boolean alone = true;
            for (LivingEntity o : threats) if (o != t && o.distanceToSqr(t) < 6 * 6) { alone = false; break; }
            double d = t.position().distanceToSqr(center);
            if (alone && d < bestD) {
                best = t;
                bestD = d;
            }
        }
        return best;
    }

    static LivingEntity nearest(List<LivingEntity> threats, Vec3 from) {
        return threats.stream().min(Comparator.comparingDouble(t -> t.position().distanceToSqr(from))).orElseThrow();
    }

    @Nullable
    static LivingEntity nearestVisible(CivilianBody b, List<LivingEntity> threats) {
        return threats.stream().filter(b::hasLineOfSight).min(Comparator.comparingDouble(b::distanceToSqr)).orElse(null);
    }

    static void release(List<CivilianBody> group) {
        for (CivilianBody b : group) b.combat.clearOrder();
    }

    /** Altura onde dá para ficar de pé perto de (x, z), sem cair nem entrar em parede; nulo se não há. */
    @Nullable
    static Double stand(ServerLevel level, double x, double z, double y0) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), by = (int) Math.floor(y0 + 0.01);
        for (int dy : new int[] {0, 1, -1, 2, -2}) {
            BlockPos p = new BlockPos(bx, by + dy, bz);
            if (!level.hasChunkAt(p)) return null;
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) continue;
            if (!level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) continue;
            if (!level.getFluidState(p).isEmpty()) continue;
            BlockPos below = p.below();
            if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) continue;
            return (double) p.getY();
        }
        return null;
    }

    /** O líder grita a ordem: som de corneta e a frase para quem está perto. */
    /** O líder grita uma ordem fora das formações (golem na frente, golem caiu...). */
    static void shout(ServerLevel level, CivilianBody leader, boolean pillager, String order) {
        leader.swing(InteractionHand.MAIN_HAND);
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} ({}) manda: {}", leader.getName().getString(),
                pillager ? "Pillager" : "Villager", order);
        Component msg = Component.literal(leader.getName().getString() + ": " + order).withStyle(pillager
                ? net.minecraft.ChatFormatting.DARK_RED : net.minecraft.ChatFormatting.GOLD);
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(leader) < 48 * 48) p.displayClientMessage(msg, true);
    }

    static void announce(ServerLevel level, CivilianBody leader, CombatStyle style, Formation shape, boolean holding) {
        if (shape == Formation.NONE) return;
        leader.swing(InteractionHand.MAIN_HAND);
        boolean pillager = style == CombatStyle.AGGRESSIVE;
        String order = switch (shape) {
            case LINE -> holding ? "Parede de escudos! Ninguém sai da linha!" : pillager ? "Em linha! Besteiros, atirar!" : "Parede de escudos!";
            case RING -> pillager ? "Fechem a roda!" : "Em roda! Costas com costas!";
            case WEDGE -> pillager ? "Cerquem!" : "Cerquem ele!";
            case RETREAT -> pillager ? "Recuar, protejam os feridos!" : "Recuar em ordem! Cubram os feridos!";
            case TESTUDO -> holding ? "Tartaruga! Escudos no alto, ninguém sai!" : "Tartaruga! Escudos no alto, avançar!";
            default -> "";
        };
        if (pillager) level.playSound(null, leader.getX(), leader.getY(), leader.getZ(),
                shape == Formation.WEDGE ? SoundEvents.PILLAGER_CELEBRATE : SoundEvents.PILLAGER_AMBIENT, leader.getSoundSource(), 1.4f, 0.9f);
        else {
            int variant = switch (shape) { case LINE -> 5; case RING -> 2; case WEDGE -> 0; default -> 6; };
            level.playSound(null, leader.getX(), leader.getY(), leader.getZ(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(variant).value(),
                    leader.getSoundSource(), 2.0f, 1f);
        }
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} ({}) manda: {} [{}]", leader.getName().getString(),
                pillager ? "Pillager" : "Villager", order, label(shape));
        Component msg = Component.literal(leader.getName().getString() + ": " + order).withStyle(pillager
                ? net.minecraft.ChatFormatting.DARK_RED : net.minecraft.ChatFormatting.GOLD);
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(leader) < 32 * 32) p.displayClientMessage(msg, true);
    }

    /** Grupos ativos agora (para o comando de teste). */
    public static List<String> describe(ServerLevel level) {
        List<String> out = new ArrayList<>();
        long now = level.getGameTime();
        for (Memo m : MEMOS.getOrDefault(level, Map.of()).values()) {
            if (now - m.seen > 40) continue;
            String stance = m.posture == null ? "" : switch (m.posture) {
                case DEFEND -> m.sally ? ", defesa saiu para cima" : m.closing ? ", defesa foi para cima" : ", defendendo";
                case ATTACK -> ", atacando";
                case MEET -> ", encontro";
            };
            String where = m.anchor == null ? "" : String.format(java.util.Locale.ROOT, " em %.0f %.0f, fora do lugar %.1f", m.anchor.x, m.anchor.z, m.off);
            out.add(String.format(java.util.Locale.ROOT, "%s: %d lutadores, %s%s%s%s", m.leaderName, m.size, label(m.shape), stance, where,
                    m.brokenUntil > now ? " (terreno não deixa)" : ""));
        }
        return out;
    }

    public static String label(Formation f) {
        return switch (f) {
            case NONE -> "sem formação";
            case LINE -> "parede de escudos";
            case RING -> "roda";
            case WEDGE -> "cerco";
            case RETREAT -> "recuo em ordem";
            case TESTUDO -> "tartaruga de escudos";
        };
    }
}
