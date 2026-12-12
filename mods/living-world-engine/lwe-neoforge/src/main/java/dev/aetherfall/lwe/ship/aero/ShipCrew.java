package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A tripulação de uma nave (regras do dono do pack, aprovacoes.md "Tripulação das aeronaves"):
 * <ol>
 *   <li>o capitão pilota de pé na frente do timão;</li>
 *   <li>longe do timão, a nave fica sem comando (o timão é solto);</li>
 *   <li>virar, subir, descer, andar e parar saem das mãos do capitão, nos controles da própria nave;</li>
 *   <li>capitão morto: o próximo da tripulação (em ordem de comando) vai até o timão e assume;</li>
 *   <li>todos mortos: controles soltos, queimador e hélice desligados — a nave cai.</li>
 * </ol>
 * Nada empurra a nave: o capitão só mexe nos controles; quem move é a física do Sable e do Aeronautics.
 */
final class ShipCrew {
    /** Ao chegar a menos disso (blocos, no plano) do posto o capitão está "no timão". */
    static final double AT_POST = 0.8;
    /** Ticks por carvão no motor portátil (o mesmo do carvão numa fornalha). */
    static final int COAL_TICKS = 1600;
    static final double ARRIVE = 16;

    private ShipCrew() {}

    static void tick(ServerLevel level, AeroShip ship, long now) {
        Optional<SubLevelAccess> body = AeroShips.body(level, ship);
        if (body.isEmpty()) return;
        if (ship.state != AeroShip.State.CREWED) return;
        LweServer lwe = LweServer.get().orElse(null);
        if (lwe == null || lwe.sim().isEmpty() || lwe.embodiment().isEmpty()) return;
        WorldSim sim = lwe.sim().get();
        EmbodimentManager emb = lwe.embodiment().get();

        // Quem ainda está vivo, em ordem de comando: capitão, vigia (se a nave tem posto de vigia), um
        // artilheiro por canhão e o resto (conserto e convés).
        int alive = 0;
        CivilianBody captain = null, lookout = null;
        List<CivilianBody> gunners = new ArrayList<>();
        List<UUID> gunnerIds = new ArrayList<>();
        List<CivilianBody> others = new ArrayList<>();
        List<UUID> otherIds = new ArrayList<>();
        List<BlockPos> free = freeDeck(ship);
        for (UUID id : ship.crew) {
            Optional<Persona> p = sim.personas().get(id).filter(Persona::alive);
            if (p.isEmpty()) {
                emb.unpin(id);
                continue;
            }
            alive++;
            BlockPos where;
            if (captain == null) where = ship.post;
            else if (lookout == null && ship.lookout != null) where = ship.lookout;
            else if (gunners.size() < ship.cannons.size()) where = ship.cannons.get(gunners.size()).post();
            else where = free.isEmpty() ? ship.post : free.get(others.size() % free.size());
            CivilianBody b = crewBody(level, ship, emb, p.get(), where);
            if (b == null) continue;
            if (captain == null) {
                captain = b;
                // De pé um pouco atrás do timão, para não entrar no manche.
                b.setDuty(behindHelm(level, ship), center(level, ship, ship.helm));
                hold(b, null);
            } else if (lookout == null && ship.lookout != null) {
                lookout = b;
            } else if (gunners.size() < ship.cannons.size()) {
                gunners.add(b);
                gunnerIds.add(id);
                hold(b, null);
            } else {
                others.add(b);
                otherIds.add(id);
                hold(b, null);
            }
        }
        ShipRepair.scan(level, ship);
        if (lookout != null) ShipLookout.tick(level, ship, body.get(), lookout, now);
        else if (!gunners.isEmpty()) ShipLookout.selfWatch(level, ship, body.get(), gunners.get(0), now);
        boolean alarm = now < ship.alarmUntil;
        reshuffleIdle(ship, now);
        for (int i = 0; i < gunners.size(); i++) {
            CivilianBody g = gunners.get(i);
            AeroShip.Cannon c = ship.cannons.get(i);
            if (alarm || (ship.fireAt != null && now < ship.fireUntil)) {
                // Alarme: volta correndo para o canhão (larga o conserto) e atira quando puder.
                ship.jobs.remove(gunnerIds.get(i));
                g.setClimb(null);
                g.setDuty(at(level, ship, c.post()), center(level, ship, c.pos));
                ShipGunnery.tick(level, ship, body.get(), c, g, now);
            } else {
                // Sem inimigo à vista: pode sair do canhão, ajudar no conserto ou dar uma volta no convés.
                idle(level, ship, g, gunnerIds.get(i), free);
            }
        }
        for (int i = 0; i < others.size(); i++) idle(level, ship, others.get(i), otherIds.get(i), free);
        if (alive == 0) {
            if (!ship.crew.isEmpty()) lost(level, ship); // nave recém-montada, ainda sem ninguém, não está "perdida"
            else ship.status = "sem tripulação";
            return;
        }
        if (captain == null) {
            ship.status = "tripulação fora do mundo carregado";
            return;
        }
        UUID capId = captain.personaId().orElse(null);
        if (capId != null && !capId.equals(ship.lastCaptain)) {
            if (ship.lastCaptain != null)
                LivingWorld.LOG.info("Living World: nave {}: {} assume o timão", ship.id, captain.getName().getString());
            ship.lastCaptain = capId;
        }
        refuel(level, ship);
        if (captain.distanceToPostSqr() > AT_POST * AT_POST) {
            // Regra 2: ninguém no timão = nave sem comando.
            AeroShips.releaseHelm(level, ship);
            ship.status = captain.getName().getString() + " indo para o timão";
            return;
        }
        pilot(level, ship, body.get(), now, captain);
    }

    /** O capitão no timão: aponta a proa para o destino, liga ou desliga a hélice e ajusta a altitude. */
    private static void pilot(ServerLevel level, AeroShip ship, SubLevelAccess body, long now, CivilianBody captain) {
        var pos = body.logicalPose().position();
        Vec3 v = AeroShips.velocity(body);
        double targetY;
        float helm = 0;
        boolean engineOn = false;
        String doing;
        net.minecraft.world.entity.Entity enemy = engageTarget(level, ship, now);
        if (enemy != null) {
            // Combate: o capitão vai para cima do inimigo que o vigia apontou. Longe, aponta a proa para ele;
            // perto, dá a volta em torno dele com a lateral virada para ele, para os canhões alcançarem.
            if (ship.resume == null) {
                ship.resume = ship.target != null ? ship.target : new Vec3(pos.x(), Double.isNaN(ship.holdY) ? pos.y() : ship.holdY, pos.z());
                LivingWorld.LOG.info("Living World: nave {} vai atacar {}", ship.id, enemy.getName().getString());
            }
            double dx = enemy.getX() - pos.x(), dz = enemy.getZ() - pos.z();
            double dist = Math.sqrt(dx * dx + dz * dz);
            double bearing = Math.toDegrees(Math.atan2(-dx, dz));
            double yaw = AeroShips.yaw(body);
            double want = bearing;
            if (dist < STANDOFF) {
                // Lado mais próximo da proa atual: +90 ou -90 a partir da direção do inimigo.
                double a = bearing + 90, b = bearing - 90;
                want = Math.abs(Mth.wrapDegrees(a - yaw)) < Math.abs(Mth.wrapDegrees(b - yaw)) ? a : b;
            }
            double err = Mth.wrapDegrees(want - yaw);
            helm = (float) Mth.clamp(-err * 1.5, -45, 45);
            engineOn = true;
            // Inimigo no chão: fica uns 20 blocos acima dele. Inimigo em outra nave: mantém a altura em que estava
            // quando o combate começou (se cada uma seguisse a altura da outra, as duas subiriam juntas sem parar).
            double enemyY = ShipDamage.shipOf(enemy) != null ? ship.resume.y : enemy.getY() + ABOVE_ENEMY;
            targetY = Math.max(enemyY, clearance(level, pos.x(), pos.z(), want)) + ship.climb;
            doing = String.format(java.util.Locale.ROOT, "atacando %s (%.0f blocos)", enemy.getName().getString(), dist);
        } else if (ship.target != null) {
            double dx = ship.target.x - pos.x(), dz = ship.target.z - pos.z();
            double dist = Math.sqrt(dx * dx + dz * dz);
            double want = Math.toDegrees(Math.atan2(-dx, dz));
            double err = Mth.wrapDegrees(want - AeroShips.yaw(body));
            // Timão positivo vira a proa para o lado de yaw menor (medido no pack).
            helm = (float) Mth.clamp(-err * 1.5, -45, 45);
            // A hélice gira junto com o leme: sem empurrão a nave não vira. Fica ligada até chegar.
            engineOn = dist > ARRIVE;
            // Não bater no terreno: o capitão olha o chão embaixo e à frente (só onde já está carregado)
            // e sobe se for preciso. Se mesmo assim ficar preso, pede mais altura.
            targetY = Math.max(ship.target.y, clearance(level, pos.x(), pos.z(), want)) + ship.climb;
            double hs = Math.sqrt(v.x * v.x + v.z * v.z);
            if (hs < 0.15 && dist > ARRIVE) {
                if (ship.stuckSince < 0) ship.stuckSince = now;
                else if (now - ship.stuckSince > 200 && ship.climb < 40) {
                    ship.climb += 8;
                    ship.stuckSince = now;
                    LivingWorld.LOG.info("Living World: nave {} presa, o capitão sobe mais {} blocos", ship.id, 8);
                }
            } else if (hs > 0.4) {
                ship.stuckSince = -1;
            }
            doing = String.format(java.util.Locale.ROOT, "rumo a %.0f %.0f %.0f (%.0f blocos, desvio %.0f°)", ship.target.x, ship.target.y, ship.target.z, dist, err);
            if (dist <= ARRIVE) {
                ship.holdY = targetY;
                ship.climb = 0;
                ship.target = null;
                AeroShips.dirty();
                doing = "chegou";
            }
        } else {
            if (ship.resume != null) {
                // Fim do combate: volta para onde estava (ou retoma a rota).
                ship.target = ship.resume;
                ship.resume = null;
                AeroShips.dirty();
            }
            if (Double.isNaN(ship.holdY)) {
                ship.holdY = pos.y();
                AeroShips.dirty();
            }
            targetY = ship.holdY;
            doing = "parada";
        }
        AeroShips.helm(level, ship, helm);
        Boolean lever = AeroShips.engineLever(level, ship);
        if (lever != null && lever != engineOn) AeroShips.engineLever(level, ship, engineOn);
        // Altitude: o queimador acha o próprio equilíbrio; o capitão quer subir ou descer devagar (no máximo
        // 1,5 bloco/s, mais devagar perto da altura certa) e mexe um ponto da alavanca por vez, a cada 2 s,
        // conforme a nave está mais rápida ou mais lenta do que ele quer. O ar quente demora a responder.
        if (now - ship.lastThrottleChange >= 40) {
            int t = AeroShips.throttle(level, ship);
            if (t >= 0) {
                double want = Mth.clamp((targetY - pos.y()) / 8.0, -1.5, 1.5);
                int next = t;
                if (v.y < want - 0.35) next = Math.min(15, t + 1);
                else if (v.y > want + 0.35) next = Math.max(0, t - 1);
                if (next != t) {
                    AeroShips.throttle(level, ship, next);
                    ship.lastThrottleChange = now;
                }
            }
        }
        ship.status = captain.getName().getString() + " no timão, " + doing;
    }

    /** Perto disso (blocos, no plano) o capitão para de ir reto e passa a rodear o inimigo de lado. */
    static final double STANDOFF = 40;
    /** Altura acima do inimigo que o capitão procura. */
    static final double ABOVE_ENEMY = 20;

    /**
     * O inimigo a perseguir: o que o vigia apontou, vivo, com alarme ativo e a no máximo
     * {@code ships.engageLeash} blocos de onde a nave estava quando o combate começou.
     */
    @Nullable
    private static net.minecraft.world.entity.Entity engageTarget(ServerLevel level, AeroShip ship, long now) {
        if (!LweConfig.ENGAGE.get() || now >= ship.alarmUntil || ship.alarmTarget == null) return null;
        var e = level.getEntity(ship.alarmTarget);
        if (e == null || !e.isAlive()) return null;
        if (ship.resume != null) {
            double leash = LweConfig.ENGAGE_LEASH.get();
            double dx = e.getX() - ship.resume.x, dz = e.getZ() - ship.resume.z;
            if (dx * dx + dz * dz > leash * leash) return null;
        }
        return e;
    }

    /** Distância mínima do chão: a quilha fica uns 5 blocos abaixo do timão; o capitão quer mais 10 de folga. */
    static final double HULL = 5, CLEAR = 10;

    /** Altura mínima segura para o timão: o mais alto do chão (árvores incluídas) aqui e até 32 blocos à frente. */
    private static double clearance(ServerLevel level, double x, double z, double headingDeg) {
        double rad = Math.toRadians(headingDeg);
        double fx = -Math.sin(rad), fz = Math.cos(rad);
        int top = Integer.MIN_VALUE;
        for (int d = 0; d <= 32; d += 8) {
            int bx = Mth.floor(x + fx * d), bz = Mth.floor(z + fz * d);
            if (!level.hasChunk(bx >> 4, bz >> 4)) continue; // nunca carregar chunk para olhar o chão
            top = Math.max(top, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz));
        }
        return top == Integer.MIN_VALUE ? Double.NEGATIVE_INFINITY : top + HULL + CLEAR;
    }

    /** Engenharia básica: com alguém vivo a bordo, o carvão vai para o motor quando o fogo está acabando. */
    private static void refuel(ServerLevel level, AeroShip ship) {
        if (ship.coal <= 0) return;
        int burn = AeroShips.fuel(level, ship);
        if (burn >= 0 && burn < 600) {
            AeroShips.fuel(level, ship, burn + COAL_TICKS);
            ship.coal--;
            AeroShips.dirty();
        }
    }

    /** Regra 5: ninguém vivo a bordo. Soltar tudo e desligar: sem ar quente e sem hélice a nave cai. */
    static void lost(ServerLevel level, AeroShip ship) {
        AeroShips.releaseHelm(level, ship);
        AeroShips.throttle(level, ship, 0);
        AeroShips.engineLever(level, ship, false);
        ship.state = AeroShip.State.LOST;
        ship.target = null;
        ship.status = "sem tripulação: caindo";
        AeroShips.dirty();
        LivingWorld.LOG.info("Living World: nave {} perdeu toda a tripulação e está caindo", ship.id);
    }

    /** A nave saiu do mundo carregado: a tripulação deixa de ser fixada (some com a nave, como qualquer NPC). */
    static void unloaded(AeroShip ship) {
        LweServer.get().flatMap(LweServer::embodiment).ifPresent(e -> ship.crew.forEach(e::unpin));
    }

    /** O corpo do tripulante; se ele não estiver no mundo, aparece no posto dele, na nave. */
    @Nullable
    private static CivilianBody crewBody(ServerLevel level, AeroShip ship, EmbodimentManager emb, Persona p, BlockPos spot) {
        emb.pin(p.id());
        Optional<PersonaBody> b = emb.body(p.id());
        if (b.isEmpty()) {
            Vec3 where = at(level, ship, spot);
            if (where == null) return null;
            b = emb.embodyAt(level, p, where);
        }
        return b.filter(x -> x instanceof CivilianBody && x.isAlive()).map(x -> (CivilianBody) x).orElse(null);
    }

    /** Fora do posto: conserta o que faltar; se não há nada, fica num lugar de folga do convés. */
    private static void idle(ServerLevel level, AeroShip ship, CivilianBody b, UUID id, List<BlockPos> free) {
        BlockPos spot = free.isEmpty() ? ship.post : free.get(Math.floorMod(ship.idleSpot.computeIfAbsent(id, k -> level.random.nextInt(1000)), free.size()));
        if (!ShipRepair.work(level, ship, b, id, spot)) b.setDuty(at(level, ship, spot), null);
    }

    /** De tempos em tempos (30 s) cada um troca de lugar de folga: andam pelo convés em vez de ficarem parados. */
    private static void reshuffleIdle(AeroShip ship, long now) {
        if (now - ship.idleShuffle < 600) return;
        ship.idleShuffle = now;
        ship.idleSpot.replaceAll((k, v) -> v + 1 + (int) (Math.random() * 3));
    }

    /** Tira a luneta de quem não é mais vigia. */
    static void hold(CivilianBody b, @Nullable net.minecraft.world.item.ItemStack stack) {
        net.minecraft.world.item.ItemStack want = stack == null ? net.minecraft.world.item.ItemStack.EMPTY : stack;
        net.minecraft.world.item.ItemStack have = b.getMainHandItem();
        if (stack == null && !have.is(net.minecraft.world.item.Items.SPYGLASS)) return;
        if (!net.minecraft.world.item.ItemStack.isSameItem(have, want))
            b.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, want.copy());
    }

    /** Onde o capitão fica: um bloco atrás do timão, quase no fim do posto (longe o bastante para não encostar no manche). */
    @Nullable
    static Vec3 behindHelm(ServerLevel level, AeroShip ship) {
        double dx = ship.post.getX() - ship.helm.getX(), dz = ship.post.getZ() - ship.helm.getZ();
        Vec3 plot = new Vec3(ship.post.getX() + 0.5 + dx * 0.85, ship.post.getY() + 0.05, ship.post.getZ() + 0.5 + dz * 0.85);
        return AeroShips.body(level, ship).map(b -> b.logicalPose().transformPosition(plot)).orElse(null);
    }

    /** Lugares do convés que não são o posto do capitão, um canhão ou o lugar de um artilheiro. */
    private static List<BlockPos> freeDeck(AeroShip ship) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos d : ship.deck) {
            BlockPos below = d.below();
            // Nunca em cima de um controle (timão, alavancas, motor) nem de um canhão.
            boolean taken = d.equals(ship.post) || d.equals(ship.helm) || d.equals(ship.lookout)
                    || below.equals(ship.helm) || below.equals(ship.throttle) || below.equals(ship.engineLever)
                    || below.equals(ship.engine) || below.equals(ship.burner);
            for (AeroShip.Cannon c : ship.cannons) taken |= d.equals(c.pos) || d.equals(c.post()) || below.equals(c.pos);
            if (!taken) out.add(d);
        }
        return out;
    }

    /** Onde ficar de pé: o chão do bloco, no mundo. */
    @Nullable
    static Vec3 at(ServerLevel level, AeroShip ship, BlockPos plot) {
        return AeroShips.body(level, ship).map(b -> b.logicalPose().transformPosition(new Vec3(plot.getX() + 0.5, plot.getY() + 0.05, plot.getZ() + 0.5))).orElse(null);
    }

    @Nullable
    static Vec3 center(ServerLevel level, AeroShip ship, BlockPos plot) {
        return AeroShips.worldPos(level, ship, plot).orElse(null);
    }
}
