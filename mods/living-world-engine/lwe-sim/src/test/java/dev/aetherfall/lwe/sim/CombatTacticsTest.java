package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.combat.CombatStyle;
import dev.aetherfall.lwe.sim.combat.Formation;
import dev.aetherfall.lwe.sim.combat.Formation.Role;
import dev.aetherfall.lwe.sim.combat.ShieldSense;
import dev.aetherfall.lwe.sim.combat.Tactics;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Combate tático: formações, escolha por estilo, escudo, bando Goblin e Ogro. */
class CombatTacticsTest {
    private static Tactics.Situation sit(int allies, float hp, boolean isolated, double... bearingsDeg) {
        double[] b = new double[bearingsDeg.length];
        for (int i = 0; i < b.length; i++) b[i] = Math.toRadians(bearingsDeg[i]);
        return new Tactics.Situation(allies, hp, b, isolated);
    }

    @Test
    void goblinsAndOgresNeverFormUp() {
        var s = sit(6, 1f, false, 0, 10, 20);
        assertEquals(Formation.NONE, Tactics.choose(CombatStyle.SWARM, s));
        assertEquals(Formation.NONE, Tactics.choose(CombatStyle.BRUTE, s));
        assertEquals(CombatStyle.SWARM, CombatStyle.ofSpecies("goblin"));
        assertEquals(CombatStyle.BRUTE, CombatStyle.ofSpecies("ogre"));
        assertEquals(CombatStyle.AGGRESSIVE, CombatStyle.ofSpecies("illager"));
        assertEquals(CombatStyle.DISCIPLINED, CombatStyle.ofSpecies("villager"));
    }

    @Test
    void twoFightersAreNotASquad() {
        assertEquals(Formation.NONE, Tactics.choose(CombatStyle.DISCIPLINED, sit(2, 1f, false, 0, 5)));
    }

    @Test
    void villagersMakeAShieldWallAgainstEnemiesInFront() {
        assertEquals(Formation.LINE, Tactics.choose(CombatStyle.DISCIPLINED, sit(6, 1f, false, -20, 0, 15, 30, 5, 10)));
    }

    @Test
    void enemiesOnAllSidesMakeARing() {
        assertTrue(Tactics.surrounded(new double[] {0, Math.toRadians(170), Math.toRadians(260)}));
        assertFalse(Tactics.surrounded(new double[] {0, Math.toRadians(40), Math.toRadians(90)}));
        assertEquals(Formation.RING, Tactics.choose(CombatStyle.DISCIPLINED, sit(5, 1f, false, 0, 120, 240)));
        assertEquals(Formation.RING, Tactics.choose(CombatStyle.AGGRESSIVE, sit(5, 1f, false, 0, 120, 240)));
    }

    @Test
    void anIsolatedEnemyGetsSurrounded() {
        // Pillager cerca com qualquer vantagem; Villager só com o dobro.
        assertEquals(Formation.WEDGE, Tactics.choose(CombatStyle.AGGRESSIVE, sit(3, 1f, true, 0, 10)));
        assertEquals(Formation.LINE, Tactics.choose(CombatStyle.DISCIPLINED, sit(3, 1f, true, 0, 10)));
        assertEquals(Formation.WEDGE, Tactics.choose(CombatStyle.DISCIPLINED, sit(4, 1f, true, 0)));
    }

    @Test
    void pillagersPreferTheWedgeWhenTheyOutnumber() {
        assertEquals(Formation.WEDGE, Tactics.choose(CombatStyle.AGGRESSIVE, sit(6, 1f, false, 0, 10, 20, 30)));
        assertEquals(Formation.LINE, Tactics.choose(CombatStyle.DISCIPLINED, sit(6, 1f, false, 0, 10, 20, 30)));
    }

    @Test
    void woundedSquadsFallBackInOrderAndPillagersHoldLonger() {
        assertEquals(Formation.RETREAT, Tactics.choose(CombatStyle.DISCIPLINED, sit(4, 0.35f, false, 0, 10)));
        assertNotEquals(Formation.RETREAT, Tactics.choose(CombatStyle.AGGRESSIVE, sit(4, 0.35f, false, 0, 10)));
        assertEquals(Formation.RETREAT, Tactics.choose(CombatStyle.AGGRESSIVE, sit(4, 0.2f, false, 0, 10)));
        // Em muito menos gente.
        assertEquals(Formation.RETREAT, Tactics.choose(CombatStyle.DISCIPLINED, sit(3, 1f, false, 0, 5, 10, 15, 20, 25)));
    }

    @Test
    void formationsHoldForAWhileExceptForDanger() {
        assertEquals(Formation.LINE, Tactics.keep(Formation.LINE, Formation.WEDGE, 10));
        assertEquals(Formation.WEDGE, Tactics.keep(Formation.LINE, Formation.WEDGE, Tactics.HOLD_TICKS));
        assertEquals(Formation.LINE, Tactics.keep(Formation.LINE, Formation.RING, 1), "nem a roda troca antes de 1 s");
        assertEquals(Formation.RING, Tactics.keep(Formation.LINE, Formation.RING, Tactics.MIN_SWITCH));
        assertEquals(Formation.RETREAT, Tactics.keep(Formation.WEDGE, Formation.RETREAT, Tactics.MIN_SWITCH));
        assertEquals(Formation.LINE, Tactics.keep(Formation.NONE, Formation.LINE, 0), "formar do zero é na hora");
    }

    @Test
    void theLeaderIsTheHighestRank() {
        assertEquals(2, Tactics.leader(new int[] {Tactics.rankScore(false, 3), Tactics.rankScore(false, 12), Tactics.rankScore(true, 0)}));
        assertEquals(1, Tactics.leader(new int[] {Tactics.rankScore(false, 3), Tactics.rankScore(false, 12)}));
    }

    @Test
    void theShieldWallPutsShieldsInFrontAndCrossbowsBehindInTheGaps() {
        List<Role> roles = List.of(Role.SHIELD, Role.RANGED, Role.SHIELD, Role.MELEE, Role.SHIELD, Role.RANGED);
        double facing = 0; // olhando para +X
        var slots = Formation.LINE.slots(roles, facing);
        assertEquals(roles.size(), slots.size());
        double shieldX = slots.get(0).dx();
        for (int i = 0; i < roles.size(); i++) {
            var s = slots.get(i);
            assertEquals(roles.get(i), s.role());
            if (roles.get(i) == Role.SHIELD) assertEquals(shieldX, s.dx(), 1e-9, "escudos na mesma fila");
            else assertTrue(s.dx() < shieldX - 1, "quem não tem escudo fica atrás da parede");
            assertEquals(facing, s.face(), 1e-9);
        }
        // Escudos lado a lado, sem se encostar.
        List<Double> zs = new ArrayList<>();
        for (var s : slots) if (s.role() == Role.SHIELD) zs.add(s.dz());
        Collections.sort(zs);
        for (int i = 1; i < zs.size(); i++) assertEquals(Formation.SPACING, zs.get(i) - zs.get(i - 1), 1e-9);
        // Besteiros nos vãos: nunca bem atrás de um escudo.
        for (var s : slots) if (s.role() == Role.RANGED)
            for (double z : zs) assertTrue(Math.abs(s.dz() - z) > 0.3, "besteiro escondido atrás de um escudo");
    }

    @Test
    void theRingFacesOutwardWithCrossbowsInside() {
        List<Role> roles = List.of(Role.SHIELD, Role.SHIELD, Role.MELEE, Role.SHIELD, Role.RANGED);
        var slots = Formation.RING.slots(roles, 0);
        for (var s : slots) {
            double r = Math.hypot(s.dx(), s.dz());
            if (s.role() == Role.RANGED) assertTrue(r < 1.5, "besteiro devia ficar no meio");
            else {
                assertTrue(r >= 2.0 - 1e-9, "roda apertada demais");
                // Olha para fora: a direção do olhar aponta para longe do centro.
                assertTrue(Math.cos(s.face()) * s.dx() + Math.sin(s.face()) * s.dz() > 0, "de costas para fora");
            }
        }
    }

    @Test
    void theWedgeSurroundsTheEnemyFromOurSideAndClosesWithFive() {
        double facing = 0; // grupo a oeste do inimigo, olhando para +X
        var three = Formation.WEDGE.slots(List.of(Role.MELEE, Role.SHIELD, Role.MELEE), facing);
        for (var s : three) {
            assertEquals(2.0, Math.hypot(s.dx(), s.dz()), 1e-9);
            assertTrue(s.dx() <= 1e-9, "com 3, o arco fica do nosso lado");
        }
        var five = Formation.WEDGE.slots(List.of(Role.MELEE, Role.MELEE, Role.MELEE, Role.MELEE, Role.MELEE), facing);
        long east = five.stream().filter(s -> s.dx() > 0.5).count();
        assertTrue(east >= 1, "com 5, alguém fecha o cerco pelo outro lado");
    }

    @Test
    void eachFighterTakesTheClosestSlotOfItsRole() {
        List<Role> roles = List.of(Role.SHIELD, Role.SHIELD);
        var slots = List.of(new Formation.Slot(0, -1, 0, Role.SHIELD), new Formation.Slot(0, 1, 0, Role.SHIELD));
        int[] a = Formation.assign(slots, new double[] {0, 0}, new double[] {2, -2}, roles);
        assertEquals(1, a[0]);
        assertEquals(0, a[1]);
        // Papel diferente: o besteiro não toma o lugar do escudo.
        int[] b = Formation.assign(List.of(new Formation.Slot(0, 0, 0, Role.SHIELD), new Formation.Slot(-3, 0, 0, Role.RANGED)),
                new double[] {0, -3}, new double[] {0, 0}, List.of(Role.RANGED, Role.SHIELD));
        assertEquals(1, b[0]);
        assertEquals(0, b[1]);
    }

    @Test
    void shieldGoesUpWhenACrossbowIsAimedAtYou() {
        // Atirador a 10 blocos olhando direto para mim.
        assertTrue(ShieldSense.aimedAt(1, 0, 0, 10, 0, 0));
        assertTrue(ShieldSense.aimedAt(1, 0, 0.1, 10, 0, 0));
        // Olhando para o lado.
        assertFalse(ShieldSense.aimedAt(0, 0, 1, 10, 0, 0));
        // Longe demais.
        assertFalse(ShieldSense.aimedAt(1, 0, 0, 40, 0, 0));
        var s = new ShieldSense.Sense(true, false, false, true, true, false);
        assertTrue(ShieldSense.raise(s), "besta apontada: escudo, mesmo podendo bater");
    }

    @Test
    void shieldGoesUpForAnIncomingArrowButNotForOneGoingAway() {
        // Flecha a 10 blocos, vindo a 2 blocos por tick na minha direção.
        assertTrue(ShieldSense.incoming(10, 0, 0, -2, 0, 0, 1.2, 20));
        // Indo embora.
        assertFalse(ShieldSense.incoming(10, 0, 0, 2, 0, 0, 1.2, 20));
        // Passando longe.
        assertFalse(ShieldSense.incoming(10, 0, 5, -2, 0, 0, 1.2, 20));
    }

    @Test
    void shieldComesDownToCounterAndStaysDownWhenAnAxeDisabledIt() {
        var close = new ShieldSense.Sense(false, false, true, false, true, false);
        assertTrue(ShieldSense.raise(close), "inimigo vai bater e eu ainda não posso: escudo");
        // Inimigo chegando mas ainda fora do alcance: segura o escudo (não baixa para um golpe que não alcança).
        assertTrue(ShieldSense.raise(new ShieldSense.Sense(false, false, true, true, false, false)));
        var counter = new ShieldSense.Sense(false, false, true, true, true, false);
        assertFalse(ShieldSense.raise(counter), "posso bater: baixa e contra-ataca");
        var axed = new ShieldSense.Sense(true, true, true, false, true, true);
        assertFalse(ShieldSense.raise(axed), "machado desligou o escudo");
        // Vanilla: escudo cobre o golpe de frente, não o das costas.
        assertTrue(ShieldSense.covers(1, 0, -1, 0));
        assertFalse(ShieldSense.covers(1, 0, 1, 0));
    }

    @Test
    void goblinSwarmBreaksAfterLossesAndRalliesInNumbers() {
        assertFalse(Tactics.swarmBreaks(6, 5, 2));
        assertTrue(Tactics.swarmBreaks(6, 3, 1), "perdeu metade: foge");
        assertTrue(Tactics.swarmBreaks(4, 3, 4), "menos gente que o inimigo: foge");
        assertTrue(Tactics.swarmRallies(4, 2));
        assertFalse(Tactics.swarmRallies(2, 1), "dois Goblins não são um bando");
        double a0 = Tactics.swarmAngle(0, 4, 0), a2 = Tactics.swarmAngle(2, 4, 0);
        assertEquals(Math.PI, a2 - a0, 1e-9, "enxame espalhado em volta do alvo");
    }

    @Test
    void theOgreChargesFromMidRange() {
        assertTrue(Tactics.ogreCharges(8, 1000, 0));
        assertFalse(Tactics.ogreCharges(2, 1000, 0), "colado: bate, não investe");
        assertFalse(Tactics.ogreCharges(20, 1000, 0), "longe demais");
        assertFalse(Tactics.ogreCharges(8, 1000, 950), "investida ainda recarregando");
    }

    @Test
    void villagersUnderArrowsCloseATortoiseAndPillagersCharge() {
        double[] b = {0, Math.toRadians(10), Math.toRadians(20), Math.toRadians(5)};
        var underFire = new Tactics.Situation(8, 1f, b, false, 3, false);
        assertEquals(Formation.TESTUDO, Tactics.choose(CombatStyle.DISCIPLINED, underFire));
        assertNotEquals(Formation.TESTUDO, Tactics.choose(CombatStyle.AGGRESSIVE, underFire));
        // Chegou no inimigo: desfaz a tartaruga.
        var contact = new Tactics.Situation(8, 1f, b, false, 3, true);
        assertEquals(Formation.LINE, Tactics.choose(CombatStyle.DISCIPLINED, contact));
        assertEquals(Formation.LINE, Tactics.keep(Formation.TESTUDO, Formation.LINE, Tactics.MIN_SWITCH), "tartaruga desfaz logo no choque");
    }

    /**
     * O choque de verdade: o contato pisca (o golpe empurra o inimigo para longe e ele volta). Antes a tartaruga desfazia
     * e voltava várias vezes; agora troca uma vez só.
     */
    @Test
    void theTortoiseDoesNotFlipFlopDuringTheClash() {
        double[] b = {0, Math.toRadians(10), Math.toRadians(20), Math.toRadians(5)};
        Formation shape = Formation.NONE;
        long since = 0, lastContact = 0;
        int switches = 0;
        for (long t = 1; t <= 1200; t += 10) {
            // Primeiro 10 s de flechas sem contato; depois encosta e solta a cada 1,5 s (golpe e empurrão).
            boolean touching = t > 200 && (t / 30) % 2 == 0;
            if (touching) lastContact = t;
            var sit = new Tactics.Situation(8, 0.9f, b, false, 3, Tactics.inContact(touching, t, lastContact));
            Formation next = Tactics.keep(shape, Tactics.choose(CombatStyle.DISCIPLINED, sit), (int) (t - since));
            if (next != shape) {
                switches++;
                shape = next;
                since = t;
            }
        }
        assertEquals(Formation.LINE, shape);
        assertEquals(2, switches, "forma a tartaruga, troca para a parede no choque e fica");
    }

    /** Recuando, o grupo não volta para a parede só porque um ferido saiu do grupo (vida média sobe um pouco). */
    @Test
    void aRetreatingGroupOnlyTurnsBackWhenItReallyRecovered() {
        double[] b = {0, Math.toRadians(15)};
        var hurt = new Tactics.Situation(5, 0.38f, b, false, 0, true);
        var aBitBetter = new Tactics.Situation(5, 0.45f, b, false, 0, true);
        var recovered = new Tactics.Situation(5, 0.6f, b, false, 0, true);
        assertEquals(Formation.RETREAT, Tactics.choose(CombatStyle.DISCIPLINED, hurt));
        assertEquals(Formation.LINE, Tactics.choose(CombatStyle.DISCIPLINED, aBitBetter), "quem não está recuando não recua com 45%");
        assertEquals(Formation.RETREAT, Tactics.choose(CombatStyle.DISCIPLINED, aBitBetter, Formation.RETREAT), "quem já recua continua");
        assertEquals(Formation.LINE, Tactics.choose(CombatStyle.DISCIPLINED, recovered, Formation.RETREAT));
        assertEquals(Formation.RETREAT, Tactics.keep(Formation.RETREAT, Formation.LINE, Tactics.HOLD_TICKS), "volta só depois de se recompor");
        assertEquals(Formation.LINE, Tactics.keep(Formation.RETREAT, Formation.LINE, Tactics.RETREAT_HOLD));
    }

    /**
     * Os besteiros no morro: a formação se desfaz por instantes (terreno ruim, inimigo fora de vista) e o que eles
     * querem alterna entre roda e linha. Antes cada desfeita zerava a espera e a ordem mudava a cada 2 a 5 s.
     */
    @Test
    void shortBreaksDoNotResetTheFormationClock() {
        var clock = new dev.aetherfall.lwe.sim.combat.FormationClock();
        int orders = 0;
        for (long t = 0; t < 1200; t += 5) {
            long phase = t % 50;
            Formation wanted = phase < 10 ? Formation.NONE : (t / 50) % 2 == 0 ? Formation.LINE : Formation.RING;
            if (wanted == Formation.NONE) {
                clock.drop();
                continue;
            }
            if (clock.step(wanted, t).changed()) orders++;
        }
        // 60 s de "quer roda, quer linha" alternando: a roda vale na hora (perigo), a linha só depois de 3 s na roda.
        assertTrue(orders <= 12, "ordens demais: " + orders);
        // Sem as desfeitas o grupo não grita a mesma ordem duas vezes seguidas.
        var c2 = new dev.aetherfall.lwe.sim.combat.FormationClock();
        assertTrue(c2.step(Formation.LINE, 0).changed());
        c2.drop();
        assertFalse(c2.step(Formation.LINE, 40).changed(), "volta à mesma formação sem nova ordem");
        assertEquals(Formation.LINE, c2.step(Formation.WEDGE, 50).shape(), "a espera conta desde o começo da linha");
        assertEquals(Formation.WEDGE, c2.step(Formation.WEDGE, Tactics.HOLD_TICKS).shape());
        c2.drop();
        assertTrue(c2.step(Formation.LINE, Tactics.HOLD_TICKS + dev.aetherfall.lwe.sim.combat.FormationClock.RESUME_TICKS + 1).changed(),
                "depois de muito tempo desfeita, é formação nova");
    }

    @Test
    void goingBackToTheFormationJustLeftWaits() {
        var c = new dev.aetherfall.lwe.sim.combat.FormationClock();
        c.step(Formation.RING, 0);
        assertEquals(Formation.LINE, c.step(Formation.LINE, Tactics.RING_HOLD).shape());
        assertEquals(Formation.LINE, c.step(Formation.RING, Tactics.RING_HOLD + Tactics.MIN_SWITCH).shape(),
                "a roda que acabou de abrir não fecha de novo em 1 s");
        assertEquals(Formation.RING, c.step(Formation.RING, Tactics.RING_HOLD + Tactics.HOLD_TICKS).shape());
    }

    @Test
    void contactIsRememberedForAWhile() {
        assertTrue(Tactics.inContact(true, 100, 0));
        assertTrue(Tactics.inContact(false, 150, 100));
        assertFalse(Tactics.inContact(false, 100 + Tactics.CONTACT_MEMORY, 100));
        assertFalse(Tactics.inContact(false, 50, 0), "nunca encostou");
    }

    @Test
    void theTortoiseKeepsShieldsOutsideAndTheRestInside() {
        List<Role> roles = List.of(Role.SHIELD, Role.SHIELD, Role.SHIELD, Role.SHIELD, Role.SHIELD, Role.MELEE, Role.RANGED);
        var slots = Formation.TESTUDO.slots(roles, 0);
        for (var s : slots) {
            double r = Math.hypot(s.dx(), s.dz());
            if (s.role() == Role.SHIELD) assertTrue(r >= 1.6 - 1e-9 && r < 2.0, "escudo fora da borda: " + r);
            else assertTrue(r < 1.2, "sem escudo devia ir no meio: " + r);
        }
    }

    @Test
    void pillagersSendAFlankAndHalfTheArchersShootBack() {
        assertEquals(3, Tactics.flankers(CombatStyle.AGGRESSIVE, Formation.LINE, 9));
        assertEquals(0, Tactics.flankers(CombatStyle.DISCIPLINED, Formation.LINE, 9));
        assertEquals(0, Tactics.flankers(CombatStyle.AGGRESSIVE, Formation.LINE, 4));
        assertTrue(Tactics.counterBattery(0, 3));
        assertFalse(Tactics.counterBattery(1, 3));
        assertFalse(Tactics.counterBattery(0, 0));
    }

    @Test
    void whenOnlyArchersAreLeftTheSurvivorsChargeThem() {
        double[] b = {0, Math.toRadians(5), Math.toRadians(10), Math.toRadians(15), Math.toRadians(20)};
        // 3 Pillagers contra 5 arqueiros no morro: antes recuavam ("em muito menos gente"); agora sobem neles.
        var s = new Tactics.Situation(3, 0.8f, b, false, 5, false);
        assertEquals(Formation.WEDGE, Tactics.choose(CombatStyle.AGGRESSIVE, s));
        assertEquals(Formation.WEDGE, Tactics.choose(CombatStyle.DISCIPLINED, s));
    }
}
