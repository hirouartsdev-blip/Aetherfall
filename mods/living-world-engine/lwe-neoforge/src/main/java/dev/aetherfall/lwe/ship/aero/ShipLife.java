package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A vida a bordo de quem não está no timão nem num canhão (pedido do dono, 2026-12-13: "eles têm que andar livremente
 * pelo barco, não ficar parados: andam, observam, como um Villager normal; o da luneta olha em volta, para de olhar,
 * anda para o outro lado, olha; usam as escadas, as partes de dentro, portas, baús. Em alerta vão para a manivela ou
 * um canhão, vão para a beira e usam bestas, tomando cuidado para não atirar nos companheiros na frente").
 *
 * <p>Cada um tem uma atividade: andar até um lugar pelo caminho do barco ({@link ShipWalk}) e lá ficar um tempo
 * fazendo algo (olhar pela amurada, mexer num baú, dar uma volta e olhar em volta, conversar com um colega).
 */
final class ShipLife {
    private ShipLife() {}

    enum Act { RAIL, CHEST, STROLL, CHAT, SCAN, POST, FIGHT, COVER }

    static final class Life {
        Act act;
        @Nullable List<BlockPos> path;
        int step;
        BlockPos goal;
        @Nullable Direction out;     // amurada: o lado de fora
        @Nullable BlockPos box;      // baú ou barril aberto
        @Nullable BlockPos door;     // porta aberta no caminho (fecha depois de passar)
        @Nullable UUID mate;         // com quem conversa
        boolean arrived;
        long until, nextGaze, stuckAt;
        Vec3 gaze;
        int charge, cooldown;
        boolean armed;
    }

    /** Quanto tempo (ticks) fica fazendo cada coisa. */
    private static int stay(ServerLevel level, Act a) {
        return switch (a) {
            case RAIL -> 120 + level.random.nextInt(200);
            case CHEST -> 60 + level.random.nextInt(80);
            case STROLL -> 60 + level.random.nextInt(120);
            case CHAT -> 100 + level.random.nextInt(140);
            case SCAN -> 120 + level.random.nextInt(120);
            default -> 100;
        };
    }

    // ------------------------------------------------------------------ folga

    /** Folga: devolve falso se a nave não tem mapa (aí fica o jeito antigo, um lugar fixo no convés). */
    static boolean idle(ServerLevel level, AeroShip ship, CivilianBody b, UUID id, long now) {
        ShipWalk.Grid g = ShipWalk.grid(level, ship, now);
        if (g == null || g.cells.isEmpty()) return false;
        disarm(b, ship.life.get(id));
        Life l = ship.life.get(id);
        if (l == null || l.act == Act.FIGHT || l.act == Act.COVER || l.act == Act.POST || l.arrived && now >= l.until) {
            if (l != null) finish(level, l);
            l = choose(level, ship, g, b, id, now);
            if (l == null) return false;
            ship.life.put(id, l);
        }
        follow(level, ship, g, b, l, now);
        return true;
    }

    @Nullable
    private static Life choose(ServerLevel level, AeroShip ship, ShipWalk.Grid g, CivilianBody b, UUID id, long now) {
        Life l = new Life();
        double r = level.random.nextDouble();
        List<BlockPos> taken = taken(ship, id);
        if (r < 0.35 && !g.rails.isEmpty()) {
            ShipWalk.Rail rail = pickRail(level, ship, g, taken, null);
            if (rail != null) { l.act = Act.RAIL; l.goal = rail.cell(); l.out = rail.out(); }
        } else if (r < 0.55 && !g.chests.isEmpty()) {
            ShipWalk.Chest c = g.chests.get(level.random.nextInt(g.chests.size()));
            boolean busy = false;
            for (Life o : ship.life.values()) busy |= o.box != null && o.box.equals(c.box()) || o.goal != null && o.goal.equals(c.cell());
            if (!busy) { l.act = Act.CHEST; l.goal = c.cell(); l.box = c.box(); }
        } else if (r < 0.7) {
            // Conversa: vai para perto de um colega que está de folga parado num lugar.
            for (Map.Entry<UUID, Life> e : ship.life.entrySet()) {
                if (e.getKey().equals(id) || !ship.crew.contains(e.getKey()) || e.getValue().goal == null) continue;
                Act a = e.getValue().act;
                if (a != Act.RAIL && a != Act.STROLL && a != Act.CHAT) continue;
                BlockPos near = besideOf(level, g, e.getValue().goal, taken);
                if (near == null) continue;
                l.act = Act.CHAT; l.goal = near; l.mate = e.getKey();
                break;
            }
        }
        if (l.act == null) {
            // Passeio: um lugar qualquer do barco, de preferência longe dos outros.
            List<BlockPos> cells = new ArrayList<>(g.cells);
            for (int tries = 0; tries < 12 && l.goal == null; tries++) {
                BlockPos c = cells.get(level.random.nextInt(cells.size()));
                boolean far = true;
                for (BlockPos t : taken) far &= t.distSqr(c) >= 9;
                if (far || tries == 11) l.goal = c;
            }
            l.act = Act.STROLL;
        }
        boolean ok = plan(level, ship, g, b, l, now);
        dev.aetherfall.lwe.LivingWorld.LOG.debug("Living World: nave {}: {} {} ({} passos até {})", ship.id, b.getName().getString(),
                switch (l.act) { case RAIL -> "vai olhar pela amurada"; case CHEST -> "vai mexer num baú"; case CHAT -> "vai conversar";
                    default -> "dá uma volta"; }, ok ? l.path.size() : -1, l.goal.toShortString());
        return ok ? l : null;
    }

    /** Calcula o caminho até o lugar escolhido. */
    private static boolean plan(ServerLevel level, AeroShip ship, ShipWalk.Grid g, CivilianBody b, Life l, long now) {
        BlockPos from = here(level, ship, g, b);
        // Fora do mapa: não sai andando em linha reta (passava da beirada e caía); fica no lugar fixo antigo.
        if (from == null) return false;
        l.path = ShipWalk.path(level, g, from, l.goal);
        if (l.path == null) return false;
        l.step = 0;
        l.arrived = false;
        l.stuckAt = now;
        return true;
    }

    /** Anda pelo caminho; chegando, faz a atividade. */
    private static void follow(ServerLevel level, AeroShip ship, ShipWalk.Grid g, CivilianBody b, Life l, long now) {
        if (!l.arrived && l.path != null && l.step < l.path.size()) {
            BlockPos next = l.path.get(l.step);
            Vec3 at = ShipCrew.at(level, ship, next);
            if (at == null) return;
            // Porta no caminho: abre ao chegar perto, fecha depois de passar.
            if (l.door == null && ShipWalk.open(level, next, true)) {
                l.door = next;
                level.playSound(null, at.x, at.y, at.z, SoundEvents.WOODEN_DOOR_OPEN, SoundSource.NEUTRAL, 0.7f, 1f);
            } else if (l.door != null && !l.door.equals(next) && l.step > 0 && !l.path.get(l.step - 1).equals(l.door)) {
                closeDoor(level, ship, l);
            }
            BlockPos after = l.step + 1 < l.path.size() ? l.path.get(l.step + 1) : null;
            Vec3 look = after != null ? ShipCrew.at(level, ship, after) : null;
            b.setDuty(at, look == null ? null : look.add(0, 1.5, 0));
            double dx = b.getX() - at.x, dz = b.getZ() - at.z;
            // Alguém parado no caminho (escada e corredor de um bloco): quem está à toa sai da frente de quem vai
            // para um posto (ou de quem já está andando, se ele mesmo já chegou onde queria).
            if (now - l.stuckAt > 20) {
                CivilianBody block = blocker(level, ship, b, at);
                if (block != null) {
                    Life bl = ship.life.get(block.personaId().orElse(block.getUUID()));
                    if (bl != null && bl != l && bl.act != Act.POST && bl.act != Act.FIGHT && bl.act != Act.COVER && (l.act == Act.POST || l.act == Act.FIGHT || l.act == Act.COVER || bl.arrived)) {
                        bl.arrived = true;
                        bl.until = now; // escolhe outra coisa já (e sai andando dali)
                    }
                }
                // Degrau de um bloco inteiro: dá um pulinho.
                if (at.y - b.getY() > 0.6 && dx * dx + dz * dz < 1.6 && b.onGround()) b.getJumpControl().jump();
            }
            if (dx * dx + dz * dz < 0.36 && Math.abs(b.getY() - at.y) < 1.2) {
                l.step++;
                l.stuckAt = now;
            } else if (now - l.stuckAt > 160) {
                // Não passou (alguém na frente, bloco novo): desiste e escolhe outra coisa.
                l.arrived = true;
                l.until = now;
            }
            return;
        }
        if (!l.arrived) {
            l.arrived = true;
            l.until = now + stay(level, l.act);
            l.nextGaze = now;
            closeDoor(level, ship, l);
            if (l.act == Act.CHEST && l.box != null) setBox(level, ship, l.box, true);
        }
        Vec3 at = ShipCrew.at(level, ship, l.goal);
        if (at == null) return;
        if (now >= l.nextGaze) {
            l.gaze = gaze(level, ship, b, l, at);
            l.nextGaze = now + 30 + level.random.nextInt(60);
        }
        b.setDuty(at, l.gaze);
        if (l.act == Act.CHEST && (now / 5) % 6 == 0) b.swing(InteractionHand.MAIN_HAND); // mexendo nas coisas
    }

    /** Outro tripulante de pé no próximo passo do caminho (ou colado nele). */
    @Nullable
    private static CivilianBody blocker(ServerLevel level, AeroShip ship, CivilianBody b, Vec3 at) {
        for (CivilianBody o : level.getEntitiesOfClass(CivilianBody.class, new AABB(at, at).inflate(0.9, 1.2, 0.9), x -> x != b && x.isAlive()))
            if (o.personaId().map(ship.crew::contains).orElse(false)) return o;
        return null;
    }

    /** Para onde olhar parado: mar e chão pela amurada, o baú, o colega, ou em volta. */
    @Nullable
    private static Vec3 gaze(ServerLevel level, AeroShip ship, CivilianBody b, Life l, Vec3 at) {
        switch (l.act) {
            case CHEST -> { return l.box == null ? null : ShipCrew.center(level, ship, l.box); }
            case CHAT -> {
                Entity m = l.mate == null ? null : dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::embodiment)
                        .flatMap(e -> e.body(l.mate)).orElse(null);
                if (m != null && level.random.nextFloat() < 0.8f) return m.getEyePosition();
            }
            case RAIL, SCAN -> {
                if (l.out != null) {
                    // Pela amurada: para fora, ora o horizonte, ora o chão lá embaixo, virando um pouco a cabeça.
                    BlockPos far = l.goal.relative(l.out, 12).relative(l.out.getClockWise(), level.random.nextInt(13) - 6);
                    Vec3 w = ShipCrew.center(level, ship, far);
                    if (w != null) return w.add(0, level.random.nextFloat() < 0.35f ? -10 : level.random.nextInt(4) - 1, 0);
                }
            }
            default -> { }
        }
        double a = level.random.nextDouble() * Math.PI * 2;
        return at.add(Math.cos(a) * 6, 1.4 + level.random.nextInt(3) - 1, Math.sin(a) * 6);
    }

    private static void finish(ServerLevel level, Life l) {
        if (l.box != null && l.arrived) setBoxWorld(level, l.box, false);
        if (l.door != null) ShipWalk.open(level, l.door, false);
    }

    private static void closeDoor(ServerLevel level, AeroShip ship, Life l) {
        if (l.door == null) return;
        ShipWalk.open(level, l.door, false);
        Vec3 w = ShipCrew.center(level, ship, l.door);
        if (w != null) level.playSound(null, w.x, w.y, w.z, SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.NEUTRAL, 0.7f, 1f);
        l.door = null;
    }

    /** Abre ou fecha um baú (tampa) ou barril, com o som. */
    private static void setBox(ServerLevel level, AeroShip ship, BlockPos box, boolean open) {
        setBoxWorld(level, box, open);
        Vec3 w = ShipCrew.center(level, ship, box);
        if (w == null) return;
        boolean barrel = level.getBlockState(box).getBlock() instanceof BarrelBlock;
        level.playSound(null, w.x, w.y, w.z, barrel ? (open ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE)
                : (open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE), SoundSource.NEUTRAL, 0.6f, 1f);
    }

    private static void setBoxWorld(ServerLevel level, BlockPos box, boolean open) {
        BlockState s = level.getBlockState(box);
        if (s.getBlock() instanceof BarrelBlock) level.setBlock(box, s.setValue(BarrelBlock.OPEN, open), 3);
        else level.blockEvent(box, s.getBlock(), 1, open ? 1 : 0); // tampa do baú
    }

    // ------------------------------------------------------------------ vigia

    /**
     * Vigia sem alarme: fica um tempo no posto com a luneta no olho, varrendo; baixa a luneta, anda até a amurada do
     * outro lado, olha de lá; volta. Devolve o lugar e para onde olhar, ou nulo para ficar no posto (o padrão).
     */
    static boolean lookoutWander(ServerLevel level, AeroShip ship, CivilianBody b, UUID id, long now) {
        ShipWalk.Grid g = ShipWalk.grid(level, ship, now);
        if (g == null || g.rails.isEmpty() || ship.lookout == null) return false;
        Life l = ship.life.get(id);
        if (l == null) {
            l = new Life();
            l.act = Act.POST;
            l.arrived = true;
            l.until = now + 160 + level.random.nextInt(160);
            ship.life.put(id, l);
        }
        if (l.act == Act.POST) {
            if (now < l.until) return false; // no posto: o ShipLookout varre com a luneta
            // Baixa a luneta e vai olhar do outro lado.
            ShipWalk.Rail far = null;
            double best = -1;
            for (int i = 0; i < 8; i++) {
                ShipWalk.Rail r = g.rails.get(level.random.nextInt(g.rails.size()));
                double d = r.cell().distSqr(ship.lookout);
                if (d > best) { best = d; far = r; }
            }
            Life w = new Life();
            w.act = Act.SCAN;
            w.goal = far.cell();
            w.out = far.out();
            if (!plan(level, ship, g, b, w, now)) { l.until = now + 200; return false; }
            ship.life.put(id, l = w);
        }
        // Andando: luneta baixada. Chegou: luneta no olho, olhando para fora.
        if (!l.arrived) b.busyHands(CivilianBody.HANDS_REST, 10);
        follow(level, ship, g, b, l, now);
        if (l.arrived && now >= l.until) {
            // Volta ao posto: a próxima vez o ShipLookout cuida dele lá.
            BlockPos post = ship.lookout;
            Life back = new Life();
            back.act = Act.STROLL;
            back.goal = g.cells.contains(post) ? post : ShipWalk.nearest(g, Vec3.atBottomCenterOf(post));
            if (back.goal == null || !plan(level, ship, g, b, back, now)) {
                Life p = new Life(); p.act = Act.POST; p.arrived = true; p.until = now + 200 + level.random.nextInt(200);
                ship.life.put(id, p);
                return false;
            }
            back.until = Long.MAX_VALUE; // marca: voltando
            ship.life.put(id, back);
        }
        if (l.act == Act.STROLL && l.until == Long.MAX_VALUE) {
            b.busyHands(CivilianBody.HANDS_REST, 10);
            if (l.arrived || l.path != null && l.step >= l.path.size()) {
                Life p = new Life(); p.act = Act.POST; p.arrived = true; p.until = now + 200 + level.random.nextInt(200);
                ship.life.put(id, p);
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ alerta

    /**
     * Alerta: o primeiro da folga vai para a manivela (se a nave tem corda), os outros para a amurada do lado do
     * inimigo, com besta, e atiram quando dá — nunca com um colega na frente.
     */
    static void battle(ServerLevel level, AeroShip ship, CivilianBody b, UUID id, LivingEntity enemy, int index, long now) {
        ShipWalk.Grid g = ShipWalk.grid(level, ship, now);
        Life l = ship.life.get(id);
        if (index == 0 && ship.crank != null && ship.crankPost != null) {
            if (l == null || l.act != Act.POST || l.goal == null || !l.goal.equals(ship.crankPost)) {
                if (l != null) finish(level, l);
                l = new Life();
                l.act = Act.POST;
                l.goal = ship.crankPost;
                if (g == null || !g.cells.contains(ship.crankPost) || !plan(level, ship, g, b, l, now)) l.path = new ArrayList<>(List.of(ship.crankPost));
                ship.life.put(id, l);
            }
            disarm(b, l);
            if (g != null) follow(level, ship, g, b, l, now);
            else b.setDuty(ShipCrew.at(level, ship, ship.crankPost), ShipCrew.center(level, ship, ship.crank));
            if (l.arrived) b.setDuty(ShipCrew.at(level, ship, ship.crankPost), ShipCrew.center(level, ship, ship.crank));
            return;
        }
        if (g == null || g.rails.isEmpty()) return;
        // Inimigo longe (fora do alcance da besta) ou acabou de levar um tiro: se protege. Agachado atrás do casco, do
        // lado oposto ao inimigo, e troca de lugar correndo quando a bala cai perto. Antes ficava parado na amurada
        // esperando o inimigo chegar a 40 blocos, de pé, levando tiro de canhão.
        if (dev.aetherfall.lwe.magic.MageCombat.isMage(b)) {
            mage(level, ship, g, b, id, l, enemy, now);
            return;
        }
        boolean far = enemy.distanceToSqr(b) > 40 * 40;
        boolean hit = b.hurtTime > 0;
        if (far || hit || l != null && l.act == Act.COVER && now < l.until) {
            cover(level, ship, g, b, id, l, enemy, hit, now);
            return;
        }
        b.setShiftKeyDown(false);
        if (l == null || l.act != Act.FIGHT) {
            if (l != null) finish(level, l);
            l = new Life();
            l.act = Act.FIGHT;
            ShipWalk.Rail rail = pickRail(level, ship, g, taken(ship, id), enemy.position());
            if (rail == null) return;
            l.goal = rail.cell();
            l.out = rail.out();
            if (!plan(level, ship, g, b, l, now)) return;
            l.cooldown = level.random.nextInt(40);
            ship.life.put(id, l);
        }
        if (!l.arrived) {
            follow(level, ship, g, b, l, now);
            return;
        }
        Vec3 at = ShipCrew.at(level, ship, l.goal);
        if (at == null) return;
        b.setDuty(at, enemy.getEyePosition());
        arm(b, l);
        b.busyHands(CivilianBody.HANDS_CROSSBOW, 10);
        b.getLookControl().setLookAt(enemy, 30f, 30f);
        // O ShipCrew trata a tripulação a cada 5 ticks: carregar a besta leva uns 30.
        if (l.charge == 0) level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.CROSSBOW_LOADING_START.value(), SoundSource.NEUTRAL, 0.5f, 1f);
        l.charge += 5;
        if (l.charge < 30) return;
        if (l.cooldown > 0) { l.cooldown -= 5; return; }
        double range = 40;
        if (enemy.distanceToSqr(b) > range * range) return; // longe demais: segura o tiro
        if (friendInTheWay(level, ship, b, enemy)) return;   // colega na frente: espera
        shoot(level, b, enemy);
        l.charge = 0;
        l.cooldown = 30 + level.random.nextInt(50); // às vezes, não sem parar
    }

    /**
     * Mago na luta: vai para a amurada do lado do inimigo e mira um tripulante da outra nave (o MageCombat lança a
     * magia; a bordo, de até 40 blocos, e nunca através da própria nave). Longe demais, espera agachado no lugar.
     */
    private static void mage(ServerLevel level, AeroShip ship, ShipWalk.Grid g, CivilianBody b, UUID id, @Nullable Life l, LivingEntity enemy, long now) {
        if (l == null || l.act != Act.FIGHT || now >= l.until) {
            if (l != null) finish(level, l);
            l = new Life();
            l.act = Act.FIGHT;
            l.until = now + 300; // troca de lado de tempos em tempos, conforme a nave vira
            ShipWalk.Rail rail = pickRail(level, ship, g, taken(ship, id), enemy.position());
            if (rail == null) return;
            l.goal = rail.cell();
            l.out = rail.out();
            if (!plan(level, ship, g, b, l, now)) return;
            ship.life.put(id, l);
        }
        if (!l.arrived) {
            b.setTarget(null);
            follow(level, ship, g, b, l, now);
            return;
        }
        Vec3 at = ShipCrew.at(level, ship, l.goal);
        if (at == null) return;
        b.setDuty(at, enemy.getEyePosition());
        b.setShiftKeyDown(false);
        double r = dev.aetherfall.lwe.magic.MageCombat.ABOARD_RANGE;
        b.setTarget(enemy.distanceToSqr(b) < r * r ? enemy : null);
    }

    /**
     * Passageiro no ataque: não luta; se esconde agachado do lado do convés oposto ao inimigo e troca de abrigo quando
     * é atingido (o mesmo abrigo da tripulação, {@link #cover}).
     */
    static void hide(ServerLevel level, AeroShip ship, CivilianBody b, UUID id, LivingEntity enemy, long now) {
        ShipWalk.Grid g = ShipWalk.grid(level, ship, now);
        Life l = ship.life.get(id);
        if (g == null || g.cells.isEmpty()) {
            b.setShiftKeyDown(true);
            return;
        }
        cover(level, ship, g, b, id, l, enemy, b.hurtTime > 0, now);
    }

    /** Abrigo durante o combate: um lugar do convés do lado oposto ao inimigo, longe dos colegas; agachado. */
    private static void cover(ServerLevel level, AeroShip ship, ShipWalk.Grid g, CivilianBody b, UUID id, @Nullable Life l, LivingEntity enemy, boolean hit, long now) {
        boolean repick = l == null || l.act != Act.COVER || hit && l.arrived || l.arrived && now >= l.until;
        if (repick) {
            if (l != null) { disarm(b, l); finish(level, l); }
            Vec3 c = ShipCrew.at(level, ship, ship.post);
            if (c == null) return;
            Vec3 to = enemy.position().subtract(c).multiply(1, 0, 1).normalize();
            List<BlockPos> taken = taken(ship, id);
            List<BlockPos> cand = new ArrayList<>(g.cells);
            BlockPos old = l != null ? l.goal : null;
            cand.removeIf(p -> {
                for (BlockPos t : taken) if (t.distSqr(p) < 2.1) return true;
                return p.equals(old);
            });
            if (cand.isEmpty()) return;
            java.util.Map<BlockPos, Double> score = new java.util.HashMap<>();
            for (BlockPos p : cand) {
                Vec3 w = ShipCrew.at(level, ship, p);
                score.put(p, w == null ? 0 : w.subtract(c).multiply(1, 0, 1).dot(to));
            }
            cand.sort(java.util.Comparator.comparingDouble(score::get));
            BlockPos pick = cand.get(level.random.nextInt(Math.min(4, cand.size())));
            Life n = new Life();
            n.act = Act.COVER;
            n.goal = pick;
            n.until = now + 120 + level.random.nextInt(160); // de tempos em tempos troca de abrigo
            if (!plan(level, ship, g, b, n, now)) return;
            if (hit) dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: nave {}: {} foi atingido e corre para outro abrigo", ship.id, b.getName().getString());
            ship.life.put(id, n);
            l = n;
            b.setShiftKeyDown(false);
        }
        if (!l.arrived) {
            follow(level, ship, g, b, l, now);
            return;
        }
        Vec3 at = ShipCrew.at(level, ship, l.goal);
        if (at == null) return;
        b.setDuty(at, enemy.getEyePosition());
        b.setShiftKeyDown(true);
    }

    /** Fim do alerta: guarda a besta. */
    static void calm(AeroShip ship, CivilianBody b, UUID id) {
        Life l = ship.life.get(id);
        if (dev.aetherfall.lwe.magic.MageCombat.isMage(b) && b.getTarget() != null) b.setTarget(null);
        b.setShiftKeyDown(false);
        if (l != null && (l.act == Act.FIGHT || l.act == Act.COVER || l.act == Act.POST && l.goal != null && l.goal.equals(ship.crankPost))) {
            disarm(b, l);
            ship.life.remove(id);
        }
    }

    private static void arm(CivilianBody b, Life l) {
        if (!b.getMainHandItem().is(Items.CROSSBOW)) {
            b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
            b.setDropChance(EquipmentSlot.MAINHAND, 0f);
        }
        l.armed = true;
    }

    private static void disarm(CivilianBody b, @Nullable Life l) {
        if (l != null && l.armed && b.getMainHandItem().is(Items.CROSSBOW)) {
            b.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            l.armed = false;
        }
    }

    /** Alguém da tripulação (ou outro amigo) entre quem atira e o alvo? */
    private static boolean friendInTheWay(ServerLevel level, AeroShip ship, CivilianBody b, LivingEntity enemy) {
        Vec3 from = b.getEyePosition(), to = enemy.getBoundingBox().getCenter();
        double len2 = from.distanceToSqr(to);
        AABB box = new AABB(from, to).inflate(1.5);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != b && e != enemy && e.isAlive())) {
            boolean friend = e instanceof CivilianBody c && (c.personaId().map(ship.crew::contains).orElse(false) || !b.isThreat(c))
                    || e instanceof net.minecraft.world.entity.player.Player;
            if (!friend) continue;
            if (e.distanceToSqr(from) >= len2) continue; // atrás do alvo
            if (e.getBoundingBox().inflate(0.6).clip(from, to).isPresent()) return true;
        }
        return false;
    }

    private static void shoot(ServerLevel level, CivilianBody b, LivingEntity t) {
        ItemStack weapon = b.getMainHandItem();
        AbstractArrow arrow = ProjectileUtil.getMobArrow(b, new ItemStack(Items.ARROW), 1f, weapon);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        double dx = t.getX() - b.getX(), dy = t.getY(0.3333) - arrow.getY(), dz = t.getZ() - b.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        arrow.shoot(dx, dy + flat * 0.06, dz, 3.0f, 3f);
        b.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.NEUTRAL, 1f,
                1f / (b.getRandom().nextFloat() * 0.4f + 0.8f));
        level.addFreshEntity(arrow);
    }

    // ------------------------------------------------------------------ ajuda

    /** Onde a pessoa está no mapa da nave. */
    @Nullable
    private static BlockPos here(ServerLevel level, AeroShip ship, ShipWalk.Grid g, CivilianBody b) {
        var body = AeroShips.body(level, ship);
        if (body.isEmpty()) return null;
        Vec3 plot = body.get().logicalPose().transformPositionInverse(b.position());
        return ShipWalk.nearest(g, plot);
    }

    /** De pé no convés: no chão e em cima de um lugar andável do mapa da nave. */
    static boolean onDeck(ServerLevel level, AeroShip ship, CivilianBody b) {
        ShipWalk.Grid g = ShipWalk.grid(level, ship, level.getGameTime());
        var body = AeroShips.body(level, ship);
        if (g == null || body.isEmpty() || !b.onGround()) return false;
        Vec3 plot = body.get().logicalPose().transformPositionInverse(b.position());
        BlockPos c = BlockPos.containing(plot.x, plot.y + 0.3, plot.z);
        return g.cells.contains(c) || g.cells.contains(c.below());
    }

    /** O centro (no mundo) de um lugar do convés perto de {@code post}, para onde pular. */
    @Nullable
    static Vec3 insideNear(ServerLevel level, AeroShip ship, BlockPos post) {
        ShipWalk.Grid g = ShipWalk.grid(level, ship, level.getGameTime());
        if (g == null) return null;
        BlockPos c = g.cells.contains(post) ? post : ShipWalk.nearestSameFloor(g, post);
        return c == null ? null : ShipCrew.at(level, ship, c);
    }

    /** Lugares já escolhidos pelos outros (para não amontoar). */
    private static List<BlockPos> taken(AeroShip ship, UUID id) {
        List<BlockPos> out = new ArrayList<>();
        for (Map.Entry<UUID, Life> e : ship.life.entrySet())
            if (!e.getKey().equals(id) && ship.crew.contains(e.getKey()) && e.getValue().goal != null) out.add(e.getValue().goal);
        for (AeroShip.Cannon c : ship.cannons) out.add(c.post());
        if (ship.post != null) out.add(ship.post);
        return out;
    }

    /** Um lugar na amurada livre (longe dos outros); com {@code toward}, do lado que dá para lá. */
    @Nullable
    private static ShipWalk.Rail pickRail(ServerLevel level, AeroShip ship, ShipWalk.Grid g, List<BlockPos> taken, @Nullable Vec3 toward) {
        ShipWalk.Rail best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < Math.min(40, g.rails.size() * 2); i++) {
            ShipWalk.Rail r = g.rails.get(level.random.nextInt(g.rails.size()));
            double minD = 99;
            for (BlockPos t : taken) minD = Math.min(minD, t.distSqr(r.cell()));
            if (minD < 4) continue;
            double score = Math.min(minD, 16) + level.random.nextDouble() * 4;
            if (toward != null) score += 100 * facing(level, ship, r, toward);
            if (score > bestScore) { bestScore = score; best = r; }
        }
        return best;
    }

    /** Quanto o lado de fora dessa amurada aponta para um ponto do mundo (-1 a 1). */
    private static double facing(ServerLevel level, AeroShip ship, ShipWalk.Rail r, Vec3 t) {
        Vec3 a = ShipCrew.center(level, ship, r.cell()), o = ShipCrew.center(level, ship, r.cell().relative(r.out()));
        if (a == null || o == null) return 0;
        Vec3 out = o.subtract(a), to = t.subtract(a);
        double lo = Math.sqrt(out.x * out.x + out.z * out.z), lt = Math.sqrt(to.x * to.x + to.z * to.z);
        return lo < 1e-6 || lt < 1e-6 ? 0 : (out.x * to.x + out.z * to.z) / (lo * lt);
    }

    /** Um lugar andável ao lado de outro (para conversar), livre. */
    @Nullable
    private static BlockPos besideOf(ServerLevel level, ShipWalk.Grid g, BlockPos c, List<BlockPos> taken) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = c.relative(d, 2);
            if (!g.cells.contains(n)) n = c.relative(d);
            if (g.cells.contains(n) && !taken.contains(n)) return n;
        }
        return null;
    }

    /**
     * Vai até um posto da nave (portinhola, manivela, canhão) pelo caminho do convés e, perto, fica nele. Devolve
     * verdadeiro quando já está no posto (o {@code setDuty} final é de quem chama, que sabe para onde olhar).
     * Antes ia em linha reta e, travando, atravessava blocos; sem isso, travava para sempre num canto.
     */
    static boolean station(ServerLevel level, AeroShip ship, CivilianBody b, BlockPos post, @Nullable Vec3 look) {
        Vec3 at = ShipCrew.at(level, ship, post);
        if (at == null) return false;
        double dx = b.getX() - at.x, dz = b.getZ() - at.z;
        UUID id = b.personaId().orElse(b.getUUID());
        if (dx * dx + dz * dz < 2.25 && Math.abs(b.getY() - at.y) < 1.2) {
            ship.life.remove(id);
            b.setDuty(at, look);
            return true;
        }
        long now = level.getGameTime();
        ShipWalk.Grid g = ShipWalk.grid(level, ship, now);
        Life l = ship.life.get(id);
        BlockPos goal = g == null ? null : (g.cells.contains(post) ? post : ShipWalk.nearestSameFloor(g, post));
        if (goal == null) { b.setDuty(at, look); return false; }
        if (l == null || l.act != Act.POST || !goal.equals(l.goal) || l.arrived) {
            l = new Life();
            l.act = Act.POST;
            l.goal = goal;
            if (!plan(level, ship, g, b, l, now)) {
                if (now % 200 == 0) dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: nave {}: {} sem caminho de {} até {} (posto {})",
                        ship.id, b.getName().getString(), String.valueOf(here(level, ship, g, b)), goal.toShortString(), post.toShortString());
                b.setDuty(at, look);
                return false;
            }
            l.until = Long.MAX_VALUE;
            ship.life.put(id, l);
        }
        follow(level, ship, g, b, l, now);
        if (l.arrived) { ship.life.remove(id); b.setDuty(at, look); } // pertinho: o último passo é reto
        return false;
    }

    /** Para o log: o que estava fazendo e onde no caminho. */
    static String describe(AeroShip ship, UUID id) {
        Life l = ship.life.get(id);
        if (l == null) return "nada";
        BlockPos at = l.path != null && l.step < l.path.size() ? l.path.get(l.step) : l.goal;
        BlockPos prev = l.path != null && l.step > 0 && l.step <= l.path.size() ? l.path.get(l.step - 1) : null;
        return l.act + " passo " + l.step + "/" + (l.path == null ? 0 : l.path.size()) + " indo de " + (prev == null ? "?" : prev.toShortString())
                + " para " + (at == null ? "?" : at.toShortString()) + (l.arrived ? " (já chegou)" : "");
    }

    static void forget(AeroShip ship, UUID id) {
        ship.life.remove(id);
    }
}
