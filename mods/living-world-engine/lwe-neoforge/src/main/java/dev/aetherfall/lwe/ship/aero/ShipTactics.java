package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.UUID;

/**
 * O que o capitão decide fazer quando o vigia avista um inimigo. Ele compara a força da própria nave com a
 * do inimigo (tripulação viva, canhões com artilheiro, munição e estragos) e, conforme a coragem dele,
 * ataca, desvia, recua ou persegue. Nunca fica parado em combate: a hélice segue ligada, ele rodeia o
 * inimigo aproximando e afastando, e muda de altura de tempos em tempos.
 *
 * <ul>
 *   <li><b>Aproximar:</b> vai na direção de onde o inimigo vai estar (mira adiantada pela velocidade dele),
 *       tentando ficar um pouco mais alto (os canhões atiram melhor para baixo).</li>
 *   <li><b>Costado:</b> perto, rodeia o inimigo com a lateral virada para ele, fechando e abrindo a volta
 *       e subindo e descendo alguns blocos, para não virar alvo parado.</li>
 *   <li><b>Recuar:</b> em desvantagem, vira para longe do inimigo pelo lado que exige menos curva e sobe
 *       (a nave sobe bem mais rápido do que vira). Se for alcançada e não houver saída, vira e luta.</li>
 *   <li><b>Desviar:</b> como recuar, mas logo ao avistar um inimigo forte demais, antes de começar a luta.</li>
 *   <li><b>Perseguir:</b> o inimigo está fugindo e a nave está mais forte: vai atrás, de leve em diagonal
 *       para os canhões laterais alcançarem. Desiste longe demais de onde estava ({@code ships.engageLeash}).</li>
 * </ul>
 * Quem move a nave continua sendo a física: isto só decide para onde o capitão aponta, a altura e a hélice.
 */
final class ShipTactics {
    enum Tactic {
        CRUISE("seguindo a rota"),
        APPROACH("aproximando"),
        BROADSIDE("rodeando de costado"),
        PURSUE("perseguindo"),
        RETREAT("recuando"),
        EVADE("desviando");

        final String label;

        Tactic(String label) {
            this.label = label;
        }

        boolean fleeing() {
            return this == RETREAT || this == EVADE;
        }
    }

    /** O que o capitão faz nos controles. */
    record Steer(double heading, double targetY, boolean engine, String doing, double speed) {}

    /** Perto disso (blocos, no plano) para de ir reto e passa a rodear de costado; longe disso volta a aproximar. */
    static final double STANDOFF = 75, STANDOFF_OUT = 105;
    /** Distância da volta em torno do inimigo que o capitão procura. */
    static final double ORBIT = 50;
    /** Com mago a bordo: perto o bastante para a magia (alcance de 56) chegar à outra amurada. */
    static final double ORBIT_MAGE = 34;
    /** Coragem do capitão a partir da qual ele segue lutando só com os atiradores quando acaba a bala de canhão. */
    static final float BOLD = 0.6f;
    /** Tempo mínimo numa manobra antes de trocar (ticks), para não ficar indeciso. */
    static final int DWELL = 200;
    /** De quanto em quanto tempo o capitão reavalia a luta (ticks). */
    static final int ASSESS = 60;
    /** Encurralado: inimigo a menos disso por {@link #CORNERED_TICKS} durante a fuga, vira e luta. */
    static final double CORNERED = 22;
    static final int CORNERED_TICKS = 400;

    private ShipTactics() {}

    /** A nave do Aeronautics em que uma entidade está (tripulante de outra nave), se houver. */
    @Nullable
    static AeroShip shipOf(ServerLevel level, Entity e) {
        UUID sub = ShipDamage.shipOf(e);
        if (sub == null) return null;
        for (AeroShip s : AeroShips.all()) {
            if (s.state != AeroShip.State.CREWED) continue;
            if (AeroShips.body(level, s).map(b -> b.getUniqueId().equals(sub)).orElse(false)) return s;
        }
        return null;
    }

    /**
     * Força de combate de uma nave: tripulação viva mais os canhões que têm artilheiro (pesando a munição),
     * multiplicado pela integridade (peças críticas perdidas pesam muito; blocos comuns, menos).
     */
    static double power(AeroShip s) {
        if (s.state != AeroShip.State.CREWED || s.aliveCrew <= 0) return 0;
        int fixed = 1 + (s.lookout != null ? 1 : 0);
        int guns = Math.min(s.cannons.size(), Math.max(0, s.aliveCrew - fixed));
        double ammo = s.ammo <= 0 ? 0.15 : Math.min(1.0, 0.4 + s.ammo / 15.0);
        return (s.aliveCrew + 2.5 * guns * ammo) * integrity(s);
    }

    /** 1 = inteira. Cada peça de comando perdida (timão, aceleração, motor, queimador, canhão) tira 25%. */
    static double integrity(AeroShip s) {
        if (s.designPos.isEmpty()) return 1;
        double lost = s.damaged.size() / (double) s.designPos.size();
        double hull = Math.max(0.2, 1 - 4 * lost);
        int critical = 0;
        for (int i : s.damaged) {
            var p = s.designPos.get(i);
            if (p.equals(s.helm) || p.equals(s.throttle) || p.equals(s.engine) || p.equals(s.burner)) critical++;
            for (AeroShip.Cannon c : s.cannons) if (p.equals(c.pos)) critical++;
        }
        return hull * Math.pow(0.75, critical);
    }

    /** Força de um inimigo que não está numa nave (no chão, voando sozinho): fraco perto de uma nave armada. */
    static double power(Entity e) {
        return e instanceof net.minecraft.world.entity.LivingEntity l ? Math.max(0.5, l.getHealth() / 20.0) : 1;
    }

    /** Decide (de tempos em tempos) e devolve o que fazer nos controles neste momento. */
    static Steer steer(ServerLevel level, AeroShip ship, SubLevelAccess body, Entity enemy, long now, float courage, String captain) {
        var pos = body.logicalPose().position();
        double yaw = AeroShips.yaw(body, ship);
        AeroShip foe = shipOf(level, enemy);
        Vec3 foePos = enemy.position();
        Vec3 foeVel = Vec3.ZERO;
        if (foe != null) {
            var fb = AeroShips.body(level, foe).orElse(null);
            if (fb != null) {
                var fp = fb.logicalPose().position();
                foePos = new Vec3(fp.x(), fp.y(), fp.z());
                foeVel = AeroShips.velocity(fb);
            }
        }
        double dx = foePos.x - pos.x(), dz = foePos.z - pos.z();
        double dist = Math.sqrt(dx * dx + dz * dz);
        double bearing = Math.toDegrees(Math.atan2(-dx, dz));
        double baseY = ship.resume != null ? ship.resume.y : pos.y();

        if (ship.tactic == Tactic.CRUISE || now >= ship.nextAssess) {
            ship.nextAssess = now + ASSESS;
            decide(level, ship, foe, enemy, dist, now, courage, captain);
        }
        // Distância decide entre aproximar e rodear (sem precisar reavaliar forças).
        if (ship.tactic == Tactic.APPROACH && dist < STANDOFF) switchTo(ship, Tactic.BROADSIDE, now, null);
        else if (ship.tactic == Tactic.BROADSIDE && dist > STANDOFF_OUT) switchTo(ship, Tactic.APPROACH, now, null);
        // Encurralado durante a fuga: vira e luta.
        if (ship.tactic.fleeing()) {
            if (dist < CORNERED) {
                if (ship.corneredSince < 0) ship.corneredSince = now;
                else if (now - ship.corneredSince > CORNERED_TICKS) {
                    say(ship, captain + ": sem como fugir, vira de costado e luta!");
                    switchTo(ship, Tactic.BROADSIDE, now, null);
                }
            } else ship.corneredSince = -1;
        }

        double t = (now - ship.tacticSince) / 20.0;
        double heading, wantY, speed = 6;
        // Desvio: de tempos em tempos o capitão dá uma guinada (rumo e altura) para não ser alvo fácil.
        if (now >= ship.jinkUntil) {
            ship.jinkUntil = now + 80 + level.random.nextInt(100);
            ship.jinkYaw = (level.random.nextDouble() * 2 - 1) * 28;
            ship.jinkY = (level.random.nextDouble() * 2 - 1) * 7;
        }
        boolean bow = hasGun(ship, body, true), stern = hasGun(ship, body, false);
        switch (ship.tactic) {
            case APPROACH -> {
                heading = intercept(pos.x(), pos.z(), foePos, foeVel, dist) + ship.jinkYaw * 0.5;
                wantY = Mth.clamp(foePos.y + 6, baseY - 15, baseY + 20) + ship.jinkY * 0.5;
                speed = 6;
            }
            case BROADSIDE -> {
                if (ship.orbitSign == 0) {
                    // Lado que pede menos curva a partir da proa atual.
                    ship.orbitSign = Math.abs(Mth.wrapDegrees(bearing + 90 - yaw)) <= Math.abs(Mth.wrapDegrees(bearing - 90 - yaw)) ? 1 : -1;
                }
                // Tangente à volta, puxando para dentro quando está longe e para fora quando está perto demais.
                // A distância-alvo da volta "respira" (fecha e abre) para a luta não virar um círculo parado.
                // Mago, ou luta só com bestas e arcos (sem bala de canhão): volta mais fechada, para eles alcançarem.
                double orbit = (ship.mageAboard || ship.closeFight ? ORBIT_MAGE : ORBIT) + 10 * Math.sin(t / 25.0);
                double pull = Mth.clamp((dist - orbit) * 2.0, -40, 40);
                heading = bearing + ship.orbitSign * (90 - pull) + ship.jinkYaw;
                wantY = Mth.clamp(foePos.y + 4, baseY - 15, baseY + 20) + 7 * Math.sin(t / 9.5) + ship.jinkY;
                speed = 5 + 1.5 * Math.sin(t / 7.0); // acelera e alivia: o inimigo erra a mira adiantada
            }
            case PURSUE -> {
                heading = intercept(pos.x(), pos.z(), foePos, foeVel, dist);
                speed = 7;
                // Já perto: em diagonal, para a lateral (onde estão os canhões) alcançar o fujão. Com canhão de
                // proa, vai reto atrás dele atirando pela frente.
                if (dist < 45 && !bow) {
                    if (ship.orbitSign == 0) ship.orbitSign = 1;
                    heading = bearing + ship.orbitSign * 55;
                }
                wantY = Mth.clamp(foePos.y + 3, baseY - 30, baseY + 30);
            }
            case RETREAT, EVADE -> {
                double away = bearing + 180;
                // Qualquer rumo a até 45° do "para longe" serve: fica com o que exige menos curva.
                double off = Mth.wrapDegrees(yaw - away);
                // Com canhão de popa foge reto (a popa fica virada para o perseguidor e o canhão de trás atira);
                // sem ele, qualquer rumo a até 45° do "para longe" serve, ziguezagueando.
                heading = stern ? away + ship.jinkYaw * 0.6 : away + Mth.clamp(off, -45, 45) + ship.jinkYaw;
                speed = 7;
                if (ship.tactic == Tactic.RETREAT) wantY = baseY + 25;
                else wantY = foePos.y > pos.y() ? baseY - 12 : baseY + 18;
            }
            default -> {
                heading = bearing;
                wantY = baseY;
            }
        }
        String doing = String.format(Locale.ROOT, "%s %s (%.0f blocos, força %.1f × %.1f)", ship.tactic.label,
                enemy.getName().getString(), dist, ship.myPower, ship.foePower);
        return new Steer(heading, wantY, true, doing, speed);
    }

    /** Compara as forças e escolhe a manobra. */
    private static void decide(ServerLevel level, AeroShip ship, @Nullable AeroShip foe, Entity enemy, double dist, long now, float courage, String captain) {
        // Luta em grupo: soma as naves do mesmo lado por perto (a até 150 blocos), dos dois lados.
        double mine = power(ship) + groupPower(level, ship, ship, true);
        double theirs = (foe != null ? power(foe) + groupPower(level, foe, ship, false) : power(enemy));
        boolean escorted = escorted(ship);
        ship.myPower = mine;
        ship.foePower = theirs;
        double ratio = mine / Math.max(0.1, theirs);
        // Capitão corajoso aguenta mais desvantagem antes de recuar.
        double retreatAt = 0.8 - 0.4 * courage;
        double engageAt = retreatAt + 0.25;
        boolean foeFleeing = foe != null && foe.tactic.fleeing();
        boolean dwelt = now - ship.tacticSince >= DWELL;
        String forces = String.format(Locale.ROOT, "força %.1f contra %.1f", mine, theirs);
        switch (ship.tactic) {
            case CRUISE -> {
                if (escorted && foe != null) {
                    // Comboio: a nave escoltada (comércio) desvia e se afasta atirando de popa; a escolta briga.
                    say(ship, captain + ": a escolta segura o inimigo, o comboio desvia!");
                    switchTo(ship, Tactic.EVADE, now, null);
                } else if (ratio >= engageAt) {
                    say(ship, captain + " avalia " + forces + ": vai atacar");
                    switchTo(ship, dist < STANDOFF ? Tactic.BROADSIDE : Tactic.APPROACH, now, null);
                } else {
                    say(ship, captain + " avalia " + forces + ": inimigo forte demais, desvia");
                    switchTo(ship, Tactic.EVADE, now, null);
                }
            }
            case APPROACH, BROADSIDE, PURSUE -> {
                if (ship.ammo <= 0) {
                    // Sem bala de canhão. Com atiradores a bordo (bestas, arcos, mago) e em vantagem, o capitão
                    // corajoso ("lutar até não dar mais") chega perto e segue a luta com eles; o cauteloso ("vamos
                    // voltar e abastecer") larga a luta. A coragem é o traço de personalidade do capitão.
                    boolean bold = courage >= BOLD;
                    if (ship.shootersAboard > 0 && bold && ratio >= 1.0) {
                        if (!ship.closeFight) {
                            ship.closeFight = true;
                            say(ship, captain + ": acabou a bala dos canhões, mas temos " + ship.shootersAboard
                                    + " atirador(es) e a vantagem (" + forces + "): chega perto, ninguém foge!");
                        }
                        if (ship.tactic == Tactic.APPROACH && dist < STANDOFF) switchTo(ship, Tactic.BROADSIDE, now, null);
                        return;
                    }
                    ship.closeFight = false;
                    say(ship, captain + (ship.shootersAboard > 0 && ratio >= 1.0
                            ? ": acabou a munição dos canhões; vamos voltar e abastecer"
                            : ": acabou a munição dos canhões" + (ship.shootersAboard == 0 ? " e não há atiradores" : ", e o inimigo é forte") + ", sai da luta!"));
                    switchTo(ship, Tactic.RETREAT, now, null);
                    return;
                }
                ship.closeFight = false;
            }
            default -> {}
        }
        switch (ship.tactic) {
            case APPROACH, BROADSIDE -> {
                // Sem munição ou em desvantagem clara, recua já; senão, só depois do tempo mínimo da manobra.
                if (ratio < retreatAt && (dwelt || ship.ammo <= 0 || ratio < retreatAt * 0.6)) {
                    say(ship, captain + " percebe a desvantagem (" + forces + (ship.ammo <= 0 ? ", sem munição" : "") + "): recuar!");
                    switchTo(ship, Tactic.RETREAT, now, null);
                } else if (foeFleeing && ratio >= 1.0 && dwelt) {
                    say(ship, captain + ": o inimigo está fugindo, atrás dele!");
                    switchTo(ship, Tactic.PURSUE, now, null);
                }
            }
            case PURSUE -> {
                if (ratio < retreatAt) {
                    say(ship, captain + " percebe a desvantagem (" + forces + "): para a perseguição e recua");
                    switchTo(ship, Tactic.RETREAT, now, null);
                } else if (!foeFleeing && dwelt) {
                    say(ship, captain + ": o inimigo virou para lutar");
                    switchTo(ship, dist < STANDOFF ? Tactic.BROADSIDE : Tactic.APPROACH, now, null);
                }
            }
            case RETREAT, EVADE -> {
                // O inimigo ficou fraco (sem munição, tripulação morta): volta para a luta.
                if (escorted) break;
                if (dwelt && ratio >= engageAt + 0.35 && ship.ammo > 0) {
                    say(ship, captain + " vê o inimigo enfraquecido (" + forces + "): dá meia-volta e ataca");
                    switchTo(ship, dist < STANDOFF ? Tactic.BROADSIDE : Tactic.APPROACH, now, null);
                }
            }
        }
    }

    /** A nave tem canhão apontado para a proa ({@code bow}) ou para a popa (no plot, pela proa do modelo). */
    static boolean hasGun(AeroShip ship, SubLevelAccess body, boolean bow) {
        Vec3 b = ship.bowLocal();
        for (AeroShip.Cannon c : ship.cannons) {
            double dot = c.facing.getStepX() * b.x + c.facing.getStepZ() * b.z;
            if (bow ? dot > 0.7 : dot < -0.7) return true;
        }
        return false;
    }

    /** Alguém escolta esta nave (e ainda está tripulado)? */
    static boolean escorted(AeroShip ship) {
        for (AeroShip s : AeroShips.all())
            if (s != ship && s.escortOf == ship.id && s.state == AeroShip.State.CREWED && s.aliveCrew > 0) return true;
        return false;
    }

    /**
     * Força das outras naves do lado de {@code center}, a até 150 blocos dela: com {@code allies}, as da mesma facção
     * de {@code me}; senão, as inimigas de {@code me}. Pesa 80% (não estão todas na mesma posição).
     */
    private static double groupPower(ServerLevel level, AeroShip center, AeroShip me, boolean allies) {
        var sim = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim).orElse(null);
        if (sim == null) return 0;
        var mine = ShipDirector.faction(sim, me).orElse(null);
        var cb = AeroShips.body(level, center).orElse(null);
        if (mine == null || cb == null) return 0;
        var cp = cb.logicalPose().position();
        double sum = 0;
        for (AeroShip s : AeroShips.all()) {
            if (s == center || s == me || s.state != AeroShip.State.CREWED) continue;
            var f = ShipDirector.faction(sim, s).orElse(null);
            if (f == null) continue;
            boolean same = f.equals(mine);
            if (allies ? !same : !ShipDirector.hostile(sim, f, mine)) continue;
            var b = AeroShips.body(level, s).orElse(null);
            if (b == null) continue;
            var p = b.logicalPose().position();
            double dx = p.x() - cp.x(), dz = p.z() - cp.z();
            if (dx * dx + dz * dz > 150 * 150) continue;
            sum += 0.8 * power(s);
        }
        return sum;
    }

    /** Rumo para onde o inimigo vai estar quando a nave chegar (no máximo 30 s à frente). */
    private static double intercept(double x, double z, Vec3 foePos, Vec3 foeVel, double dist) {
        double ahead = Math.min(30, dist / 1.2);
        double tx = foePos.x + foeVel.x * ahead, tz = foePos.z + foeVel.z * ahead;
        return Math.toDegrees(Math.atan2(-(tx - x), tz - z));
    }

    static void switchTo(AeroShip ship, Tactic t, long now, @Nullable String why) {
        if (ship.tactic == t) return;
        Tactic old = ship.tactic;
        ship.tactic = t;
        ship.tacticSince = now;
        ship.corneredSince = -1;
        if (t != Tactic.BROADSIDE && t != Tactic.PURSUE) ship.orbitSign = 0;
        if (why != null) say(ship, why);
        LivingWorld.LOG.info("Living World: nave {}: {} -> {}", ship.id, old.label, t.label);
    }

    /** Fim do combate (alarme acabou ou inimigo sumiu). */
    static void calm(AeroShip ship, long now) {
        if (ship.tactic != Tactic.CRUISE) switchTo(ship, Tactic.CRUISE, now, null);
    }

    private static void say(AeroShip ship, String msg) {
        ship.combat = msg;
        LivingWorld.LOG.info("Living World: nave {}: {}", ship.id, msg);
    }
}
