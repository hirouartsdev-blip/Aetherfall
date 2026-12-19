package dev.aetherfall.lwe.life;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.tslat.smartbrainlib.util.BrainUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Lazer e refeição da vila com corpo (itens 1.6 e 2.2): em vez de ficar em pé num ponto, o morador passeia, senta num
 * banco (escada ou laje das casas), conversa em roda com os vizinhos (balançando a mão e virando para quem fala) e
 * junta-se em volta da fogueira ou do centro da vila. Na hora de comer, vai até a fogueira/centro e come com os outros
 * (sentado se achar um banco perto, senão em pé na roda). Ninguém senta no chão: só senta quem está num assento.
 *
 * <p>Tudo físico e perto do jogador: só anda por caminho de verdade (nada de teleporte; o último meio bloco até o
 * assento é um encaixe, como quem senta). A conversa física conta como uma conversa da simulação: o boato passa de quem
 * fala para quem ouve ({@link WorldSim#converse}), respeitando o limite diário de cada um.
 *
 * <p>Nada daqui vai para o save: bancos, fogueiras e rodas de conversa são achados de novo depois de reiniciar.
 */
public final class VillageLeisure {
    private VillageLeisure() {}

    /** O que o morador escolheu fazer neste minuto de folga. */
    public enum Plan { STROLL, CHAT, SIT, FIRE }

    /** Ticks que uma escolha dura (1 minuto de jogo real). */
    static final long PLAN_TICKS = 1200;
    /** Até onde procura alguém para conversar. */
    static final double CHAT_RANGE = 16;
    /** Uma roda tem no máximo 4 pessoas (mais que isso vira bagunça no caminho). */
    static final int MAX_CIRCLE = 4;
    /** Tempo de cada fala numa roda. */
    static final long TURN_TICKS = 70;
    /** Chegou (ao quadrado, no plano): a navegação para a até 1 bloco do destino, então 1,6 bloco já é "lá". */
    static final double ARRIVED = 1.6 * 1.6;

    // ------------------------------------------------------------------ lugares da vila

    /** Bancos, fogueiras e caminhos de uma vila, achados aos poucos (uma faixa de colunas por chamada). */
    static final class Places {
        List<BlockPos> seats = new ArrayList<>(), fires = new ArrayList<>(), paths = new ArrayList<>();
        final List<BlockPos> nSeats = new ArrayList<>(), nFires = new ArrayList<>(), nPaths = new ArrayList<>();
        int cursor;
        long finishedAt = Long.MIN_VALUE;
    }

    private static final Map<UUID, Places> PLACES = new HashMap<>();
    /** Colunas olhadas por chamada (cada coluna, ~16 blocos de altura). */
    static final int COLUMNS_PER_CALL = 96;
    /** Depois de olhar a vila inteira, espera 2 minutos para olhar de novo (casas novas, bancos novos). */
    static final long RESCAN_TICKS = 2400;

    static Places places(ServerLevel level, Settlement s, long now) {
        Places pl = PLACES.computeIfAbsent(s.id(), k -> new Places());
        if (now - pl.finishedAt < RESCAN_TICKS && pl.finishedAt != Long.MIN_VALUE) return pl;
        int r = Math.min(40, s.radius() + 4);
        int side = 2 * r + 1, total = side * side;
        int cx = (int) Math.floor(s.center().x()), cy = (int) Math.floor(s.center().y()), cz = (int) Math.floor(s.center().z());
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int n = 0; n < COLUMNS_PER_CALL && pl.cursor < total; n++, pl.cursor++) {
            int x = cx - r + pl.cursor % side, z = cz - r + pl.cursor / side;
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            for (int y = Math.max(cy - 8, top - 16); y <= Math.min(top, cy + 12); y++) {
                m.set(x, y, z);
                BlockState st = level.getBlockState(m);
                if (st.isAir()) continue;
                if (st.is(BlockTags.CAMPFIRES) && st.getValue(CampfireBlock.LIT) || st.is(Blocks.BELL)) pl.nFires.add(m.immutable());
                else if (st.is(Blocks.DIRT_PATH) && y >= top - 1 && pl.nPaths.size() < 96) pl.nPaths.add(m.immutable());
                else if (seat(level, m, st) != null && pl.nSeats.size() < 64) pl.nSeats.add(m.immutable());
            }
        }
        if (pl.cursor >= total) {
            pl.seats = new ArrayList<>(pl.nSeats);
            pl.fires = new ArrayList<>(pl.nFires);
            pl.paths = new ArrayList<>(pl.nPaths);
            pl.nSeats.clear();
            pl.nFires.clear();
            pl.nPaths.clear();
            pl.cursor = 0;
            pl.finishedAt = now;
        }
        return pl;
    }

    /**
     * Para onde a pessoa sentada olha, se {@code pos} é um assento: escada de baixo (encosto atrás) ou laje de baixo,
     * com chão firme embaixo, duas de altura livres em cima e lugar para as pernas na frente. A beira do telhado não
     * serve: a frente dela não tem chão.
     */
    @javax.annotation.Nullable
    static Direction seat(ServerLevel level, BlockPos pos, BlockState st) {
        Direction facing;
        if (st.getBlock() instanceof StairBlock && st.getValue(StairBlock.HALF) == Half.BOTTOM) {
            facing = st.getValue(StairBlock.FACING).getOpposite();
        } else if (st.getBlock() instanceof SlabBlock && st.getValue(SlabBlock.TYPE) == SlabType.BOTTOM) {
            facing = null; // laje: senta virado para onde houver lugar para as pernas
        } else return null;
        if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return null;
        if (!free(level, pos.above()) || !free(level, pos.above(2))) return null;
        for (Direction d : facing != null ? new Direction[] {facing} : Direction.Plane.HORIZONTAL.stream().toArray(Direction[]::new)) {
            BlockPos front = pos.relative(d);
            if (!level.hasChunk(front.getX() >> 4, front.getZ() >> 4)) continue; // nunca carregar chunk só para olhar
            if (free(level, front) && free(level, front.above())
                    && level.getBlockState(front.below()).isFaceSturdy(level, front.below(), Direction.UP)) return d;
        }
        return null;
    }

    private static boolean free(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty();
    }

    /** Ponto de encontro: a fogueira (ou sino) mais perto do centro; sem nenhum, o próprio centro. */
    static Vec3 gathering(Settlement s, Places pl) {
        Vec3 c = new Vec3(s.center().x(), s.center().y(), s.center().z());
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos f : pl.fires) {
            double d = Vec3.atCenterOf(f).distanceToSqr(c);
            if (d < bd) { bd = d; best = f; }
        }
        return best == null ? c : Vec3.atBottomCenterOf(best);
    }

    // ------------------------------------------------------------------ estado de cada um

    /** Assento ocupado → quem está nele e até quando a reserva vale. */
    private static final Map<BlockPos, Seat> TAKEN = new HashMap<>();
    private record Seat(UUID who, long until) {}

    /** Roda de conversa (2 a 4 pessoas). */
    static final class Circle {
        final List<UUID> members = new ArrayList<>();
        Vec3 center;
        long until, seed;
        int lastTurn = -1;
    }

    private static final Map<UUID, Circle> CIRCLES = new HashMap<>();
    private static final Map<UUID, Long> MEAL_START = new HashMap<>();

    /** Limpa o que é velho (rodas acabadas, reservas vencidas). Barato: chamado a cada passo de lazer. */
    private static void sweep(long now) {
        TAKEN.values().removeIf(t -> t.until < now);
        for (Iterator<Map.Entry<UUID, Circle>> it = CIRCLES.entrySet().iterator(); it.hasNext(); ) {
            Circle c = it.next().getValue();
            if (c.until < now || c.members.size() < 2) it.remove();
        }
        if (MEAL_START.size() > 512) MEAL_START.clear();
        if (PLACES.size() > 256) PLACES.clear();
        if (LAST_PARTY.size() > 256) LAST_PARTY.clear();
    }

    /** Saiu do lazer/refeição (foi trabalhar, dormir, fugir): levanta, larga o banco e sai da roda. */
    public static void leave(CivilianBody body) {
        body.releaseHands(CivilianBody.HANDS_SIT);
        body.releaseHands(CivilianBody.HANDS_TALK);
        UUID me = body.persona().map(Persona::id).orElse(null);
        if (me == null) return;
        TAKEN.values().removeIf(t -> t.who.equals(me));
        Circle c = CIRCLES.remove(me);
        if (c != null) c.members.remove(me);
        MEAL_START.remove(me);
    }

    /** O que esta pessoa faz agora na folga (muda a cada minuto; quem é sociável conversa mais). */
    static Plan plan(Persona p, long now, boolean hasFire) {
        long slot = (now + (p.id().getLeastSignificantBits() & 0x3FF)) / PLAN_TICKS;
        long h = p.id().getMostSignificantBits() * 0x9E3779B97F4A7C15L + slot * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        double roll = (h & 0xFFFF) / 65536.0;
        double social = p.personality().get(Trait.SOCIABILITY);
        double chat = 0.2 + 0.3 * social, sit = 0.22, fire = hasFire ? 0.2 : 0.1;
        if (roll < chat) return Plan.CHAT;
        if (roll < chat + sit) return Plan.SIT;
        if (roll < chat + sit + fire) return Plan.FIRE;
        return Plan.STROLL;
    }

    // ------------------------------------------------------------------ lazer

    /** Um passo de folga. Sempre faz alguma coisa visível. */
    public static void leisure(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, Persona p, long now) {
        sweep(now);
        Places pl = places(level, home, now);
        // Enterro (no dia da morte, todos) e luto (família e amigos, 2 dias): vão ao túmulo e ficam quietos lá.
        Optional<BlockPos> grave = graveToVisit(sim, home, p, now);
        if (grave.isPresent()) { visitGrave(body, level, grave.get(), p, now); return; }
        // Festa ou feira: todos na praça, mais conversa, e alegria no ar.
        if (sim.life().festival(home, now).isPresent() || sim.life().marketDay(home, now)) {
            celebrate(level, home, pl, now, sim.life().festival(home, now).isPresent());
            Circle c = CIRCLES.get(p.id()) != null ? CIRCLES.get(p.id()) : startCircle(body, level, sim, home, p, now);
            if (c != null && chat(body, level, sim, p, c, now)) return;
            gatherAround(body, level, home, pl, p, now, (p.id().getLeastSignificantBits() & 3) == 0);
            return;
        }
        Circle mine = CIRCLES.get(p.id());
        // Alguém chamou para conversar: vai (a roda manda mais que o plano do minuto).
        if (mine != null && chat(body, level, sim, p, mine, now)) return;
        Plan plan = plan(p, now, !pl.fires.isEmpty());
        switch (plan) {
            case CHAT -> {
                Circle c = startCircle(body, level, sim, home, p, now);
                if (c != null && chat(body, level, sim, p, c, now)) return;
                gatherAround(body, level, home, pl, p, now, false);
            }
            case SIT -> {
                // Sem banco livre por perto: fica em pé na roda do fogo (ninguém senta no chão).
                if (!sit(body, level, pl, p, now, body.position(), 20)) gatherAround(body, level, home, pl, p, now, false);
            }
            case FIRE -> gatherAround(body, level, home, pl, p, now, true);
            case STROLL -> stroll(body, level, home, pl, p, now);
        }
    }

    // ------------------------------------------------------------------ crianças, enterro, festa

    /**
     * Criança brincando: pega-pega com outra criança da vila (corre atrás, depois foge), senão corre em volta dos pais
     * ou da fogueira. Sempre correndo, sempre perto de casa.
     */
    public static void play(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, Persona p, long now) {
        sweep(now);
        body.releaseHands(CivilianBody.HANDS_SIT);
        body.releaseHands(CivilianBody.HANDS_TALK);
        Places pl = places(level, home, now);
        CivilianBody friend = null;
        double bd = Double.MAX_VALUE;
        for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, body.getBoundingBox().inflate(20, 4, 20),
                b -> b != body && b.isAlive() && b.isChild() && b.isAlly(body))) {
            double d = b.distanceToSqr(body);
            if (d < bd) { bd = d; friend = b; }
        }
        Vec3 center = gathering(home, pl);
        if (friend != null) {
            // Quem pega troca a cada 10 s: ora corre atrás, ora foge para longe dele.
            boolean chasing = ((now / 200) + (p.id().getLeastSignificantBits() & 1)) % 2 == 0;
            Vec3 to = chasing ? friend.position()
                    : body.position().add(body.position().subtract(friend.position()).normalize().scale(6));
            if (to.distanceToSqr(center) > 20 * 20) to = center; // não sai da vila
            walk(body, level, to, 0.95f);
            return;
        }
        if (!body.getNavigation().isInProgress()) {
            double a = body.getRandom().nextDouble() * Math.PI * 2, r = 2 + body.getRandom().nextDouble() * 8;
            walk(body, level, center.add(Math.cos(a) * r, 0, Math.sin(a) * r), 0.9f);
        }
    }

    /** O túmulo que esta pessoa visita agora: o do dia (enterro, todos vão) ou o de quem ela chora (luto). */
    static Optional<BlockPos> graveToVisit(WorldSim sim, Settlement home, Persona p, long now) {
        var graves = sim.life().book().gravesOf(home.id());
        dev.aetherfall.lwe.sim.life.LifeBook.Grave best = null;
        boolean mourning = sim.life().mourning(p.id(), now);
        for (var g : graves) {
            if (!g.placed()) continue;
            boolean funeral = now - g.died() < dev.aetherfall.lwe.sim.time.SimTime.TICKS_PER_DAY;
            if (!funeral && !(mourning && now - g.died() < dev.aetherfall.lwe.sim.world.LifeService.MOURNING_DAYS
                    * dev.aetherfall.lwe.sim.time.SimTime.TICKS_PER_DAY)) continue;
            if (best == null || g.died() > best.died()) best = g;
        }
        return best == null ? Optional.empty() : Optional.of(new BlockPos(best.x(), best.y(), best.z()));
    }

    /** Em pé perto do túmulo, cabeça baixa, olhando para a lápide. Sem conversa. */
    private static void visitGrave(CivilianBody body, ServerLevel level, BlockPos grave, Persona p, long now) {
        body.releaseHands(CivilianBody.HANDS_SIT);
        body.releaseHands(CivilianBody.HANDS_TALK);
        Vec3 c = Vec3.atBottomCenterOf(grave);
        Vec3 spot = ringSpot(level, c, p, 1.8, 3.2);
        if (spot == null) return;
        if (horizontalSqr(spot, body.position()) > ARRIVED) { walk(body, level, spot, 0.45f); return; }
        body.getNavigation().stop();
        body.getLookControl().setLookAt(c.x, c.y, c.z); // olha para baixo, para a lápide
    }

    /** Festa: bolinhas de alegria e notas no ar sobre a praça (feira é mais calma: só gente e conversa). */
    private static void celebrate(ServerLevel level, Settlement home, Places pl, long now, boolean festival) {
        if (!festival) return;
        Long last = LAST_PARTY.get(home.id());
        if (last != null && now - last < 40) return;
        LAST_PARTY.put(home.id(), now);
        Vec3 c = gathering(home, pl);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, c.x, c.y + 1.5, c.z, 8, 3, 1, 3, 0);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.NOTE, c.x, c.y + 2.2, c.z, 3, 2, 0.5, 2, 1);
    }

    private static final Map<UUID, Long> LAST_PARTY = new HashMap<>();

    /**
     * Refeição: vai até a fogueira/centro e come junto com os outros: sentado num banco perto, ou em pé na roda em
     * volta do fogo (ninguém senta no chão: pedido do dono, só senta quem está num assento de verdade).
     */
    public static void meal(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, Persona p, long now) {
        sweep(now);
        Places pl = places(level, home, now);
        Vec3 spot = gathering(home, pl);
        long started = MEAL_START.computeIfAbsent(p.id(), k -> now);
        boolean hungry = p.needs().hunger() > 0.1f;
        boolean seated = body.hands() == CivilianBody.HANDS_SIT && !body.getNavigation().isInProgress();
        // Longe demais ou sem caminho: depois de 20 s come onde está (ninguém fica sem comer por causa do caminho).
        boolean late = now - started > 400;
        if (!seated && !late) {
            body.releaseHands(CivilianBody.HANDS_TALK);
            boolean there = sit(body, level, pl, p, now, spot, 7)
                    ? body.hands() == CivilianBody.HANDS_SIT
                    : ringStand(body, level, spot, p, now, 2.6, 4.2);
            if (!there) return; // ainda indo
        }
        if (hungry && !body.isEating() && sim.eat(p, now) > 0) {
            body.getNavigation().stop();
            body.startEating(80);
        } else if (!hungry && !body.isEating()) {
            // Já comeu: fica um pouco de prosa com quem está do lado.
            neighbourTalk(body, level, p, now, 5);
        }
    }

    private static boolean chat(CivilianBody body, ServerLevel level, WorldSim sim, Persona p, Circle c, long now) {
        int idx = c.members.indexOf(p.id());
        if (idx < 0 || c.until < now) return false;
        // Quem saiu da roda (foi trabalhar, longe, morreu) sai da lista; roda de um só acaba.
        List<CivilianBody> bodies = new ArrayList<>();
        for (Iterator<UUID> it = c.members.iterator(); it.hasNext(); ) {
            UUID id = it.next();
            CivilianBody b = id.equals(p.id()) ? body : find(level, body, id);
            if (b == null || b.distanceToSqr(Vec3.atCenterOf(BlockPos.containing(c.center))) > 24 * 24) {
                it.remove();
                CIRCLES.remove(id);
            } else bodies.add(b);
        }
        if (c.members.size() < 2) {
            CIRCLES.remove(p.id());
            body.releaseHands(CivilianBody.HANDS_TALK);
            return false;
        }
        idx = c.members.indexOf(p.id());
        double angle = (c.seed & 0xFF) / 256.0 * Math.PI * 2 + idx * Math.PI * 2 / c.members.size();
        double radius = c.members.size() == 2 ? 0.9 : 1.3;
        Vec3 stand = c.center.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
        if (horizontalSqr(stand, body.position()) > ARRIVED) {
            body.releaseHands(CivilianBody.HANDS_TALK);
            walk(body, level, stand, 0.55f);
            return true;
        }
        body.getNavigation().stop();
        int turn = (int) ((now + c.seed) / TURN_TICKS);
        int speaker = Math.floorMod(turn, c.members.size());
        CivilianBody talker = bodies.get(Math.min(speaker, bodies.size() - 1));
        if (talker == body) {
            body.busyHands(CivilianBody.HANDS_TALK, 80);
            // Olha para os outros, um por vez.
            CivilianBody other = bodies.get((speaker + 1 + (int) ((now / 40) % Math.max(1, bodies.size() - 1))) % bodies.size());
            if (other != body) body.getLookControl().setLookAt(other.getX(), other.getEyeY(), other.getZ());
            // Cada fala nova passa um boato (a simulação decide qual, e respeita o limite do dia).
            if (turn != c.lastTurn) {
                c.lastTurn = turn;
                for (CivilianBody b : bodies) if (b != body) b.persona().ifPresent(l -> sim.converse(p, l, now));
            }
        } else {
            body.releaseHands(CivilianBody.HANDS_TALK);
            body.getLookControl().setLookAt(talker.getX(), talker.getEyeY(), talker.getZ());
        }
        return true;
    }

    /** Chama alguém de folga por perto para conversar (ou entra numa roda que já existe). */
    @javax.annotation.Nullable
    private static Circle startCircle(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, Persona p, long now) {
        Circle best = null;
        CivilianBody partner = null;
        double bd = Double.MAX_VALUE;
        for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, body.getBoundingBox().inflate(CHAT_RANGE, 4, CHAT_RANGE),
                b -> b != body && b.isAlive() && b.getTarget() == null && !b.onDuty())) {
            Persona o = b.persona().orElse(null);
            if (o == null || !o.alive() || sim.homeOf(o).map(h -> !h.id().equals(home.id())).orElse(true)) continue;
            Activity a = sim.activityOf(o, now);
            if (a != Activity.LEISURE) continue;
            double d = b.distanceToSqr(body);
            Circle theirs = CIRCLES.get(o.id());
            if (theirs != null) {
                if (theirs.members.size() >= MAX_CIRCLE) continue;
                if (d < bd) { bd = d; best = theirs; partner = null; }
            } else if (b.hands() != CivilianBody.HANDS_SIT && d < bd) {
                bd = d;
                best = null;
                partner = b;
            }
        }
        if (best != null) {
            best.members.add(p.id());
            best.until = Math.max(best.until, now + 400);
            CIRCLES.put(p.id(), best);
            return best;
        }
        if (partner == null) return null;
        UUID other = partner.persona().get().id();
        Vec3 mid = body.position().add(partner.position()).scale(0.5);
        Vec3 dry = dryGround(level, mid);
        if (dry == null) return null;
        Circle c = new Circle();
        c.members.add(p.id());
        c.members.add(other);
        c.center = dry;
        c.seed = p.id().getLeastSignificantBits() ^ now;
        c.until = now + 600 + Math.floorMod(c.seed, 900);
        CIRCLES.put(p.id(), c);
        CIRCLES.put(other, c);
        return c;
    }

    /** Senta num banco livre perto de {@code near} (até {@code range} blocos). Falso se não houver nenhum. */
    private static boolean sit(CivilianBody body, ServerLevel level, Places pl, Persona p, long now, Vec3 near, double range) {
        BlockPos mine = null;
        for (var e : TAKEN.entrySet()) if (e.getValue().who.equals(p.id())) { mine = e.getKey(); break; }
        if (mine == null) {
            double bd = range * range;
            for (BlockPos s : pl.seats) {
                Seat t = TAKEN.get(s);
                if (t != null && !t.who.equals(p.id())) continue;
                double d = Vec3.atCenterOf(s).distanceToSqr(near);
                if (d < bd) { bd = d; mine = s; }
            }
            if (mine == null) return false;
        }
        if (!level.hasChunk(mine.getX() >> 4, mine.getZ() >> 4)) return false;
        Direction face = seat(level, mine, level.getBlockState(mine));
        if (face == null) { // o banco sumiu (quebrado, obra)
            TAKEN.remove(mine);
            pl.seats.remove(mine);
            return false;
        }
        TAKEN.put(mine, new Seat(p.id(), now + 200));
        Vec3 top = new Vec3(mine.getX() + 0.5, mine.getY() + 0.5, mine.getZ() + 0.5);
        double d = horizontalSqr(top, body.position());
        if (d > 1.6 * 1.6 || Math.abs(body.getY() - top.y) > 1.2) {
            body.releaseHands(CivilianBody.HANDS_SIT);
            BrainUtils.setMemory(body, MemoryModuleType.WALK_TARGET, new WalkTarget(Vec3.atBottomCenterOf(mine), 0.55f, 1));
            return true;
        }
        // Chegou: o último passo é sentar (encaixa no assento, virado para a frente dele, sem embalo do andar: com
        // embalo o corpo "andava sentado" até parar).
        body.getNavigation().stop();
        // Apaga o "ande até o banco": parava a 1,6 bloco e o cérebro voltava a andar o último pedaço no tick seguinte,
        // e quem anda levanta (sentava e levantava sem parar; ninguém ficava no banco).
        BrainUtils.clearMemory(body, MemoryModuleType.WALK_TARGET);
        body.setDeltaMovement(Vec3.ZERO);
        if (d > 0.05) body.moveTo(top.x, top.y, top.z, face.toYRot(), 0);
        body.setYBodyRot(face.toYRot());
        body.setYHeadRot(face.toYRot());
        body.busyHands(CivilianBody.HANDS_SIT, 100);
        neighbourTalk(body, level, p, now, 3);
        return true;
    }

    /**
     * Em pé numa roda em volta da fogueira/centro, virado para o fogo. Verdadeiro quando já chegou no seu lugar da roda.
     * (Antes sentava no chão aqui; o dono pediu: só senta quem está num assento de verdade.)
     */
    private static boolean ringStand(CivilianBody body, ServerLevel level, Vec3 center, Persona p, long now, double rMin, double rMax) {
        Vec3 spot = ringSpot(level, center, p, rMin, rMax);
        if (spot == null) { stroll(body, level, null, null, p, now); return false; }
        if (horizontalSqr(spot, body.position()) > ARRIVED) {
            body.releaseHands(CivilianBody.HANDS_SIT);
            walk(body, level, spot, 0.55f);
            return false;
        }
        body.getNavigation().stop();
        if (sitIfOnSeat(body, level, p, now)) return true;
        body.getLookControl().setLookAt(center.x, center.y + 0.5, center.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(center.z - body.getZ(), center.x - body.getX())) - 90);
        body.setYBodyRot(yaw);
        return true;
    }

    /**
     * O lugar da roda caiu em cima de um banco (degrau, laje): senta nele de verdade, em vez de ficar em pé em cima do
     * assento. Verdadeiro se sentou.
     */
    private static boolean sitIfOnSeat(CivilianBody body, ServerLevel level, Persona p, long now) {
        // Em cima do degrau (meio bloco) ou em cima do encosto (bloco inteiro, aí o assento é o bloco de baixo).
        BlockPos at = body.blockPosition();
        Direction face = seat(level, at, level.getBlockState(at));
        if (face == null) {
            at = at.below();
            face = seat(level, at, level.getBlockState(at));
        }
        if (face == null) return false;
        Seat t = TAKEN.get(at);
        if (t != null && !t.who.equals(p.id())) return false;
        TAKEN.put(at.immutable(), new Seat(p.id(), now + 200));
        BrainUtils.clearMemory(body, MemoryModuleType.WALK_TARGET);
        body.setDeltaMovement(Vec3.ZERO);
        body.moveTo(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, face.toYRot(), 0);
        body.setYBodyRot(face.toYRot());
        body.setYHeadRot(face.toYRot());
        body.busyHands(CivilianBody.HANDS_SIT, 100);
        return true;
    }

    /**
     * Em pé em volta da fogueira (ou do centro), olhando o fogo; às vezes senta num banco perto do fogo (se houver),
     * às vezes puxa conversa.
     */
    private static void gatherAround(CivilianBody body, ServerLevel level, Settlement home, Places pl, Persona p, long now, boolean maySit) {
        Vec3 center = gathering(home, pl);
        boolean sits = maySit && (p.id().getMostSignificantBits() & 1) == 0;
        if (sits && sit(body, level, pl, p, now, center, 7)) return;
        Vec3 spot = ringSpot(level, center, p, 2.8, 5.0);
        if (spot == null) { stroll(body, level, home, pl, p, now); return; }
        if (horizontalSqr(spot, body.position()) > ARRIVED) {
            body.releaseHands(CivilianBody.HANDS_SIT);
            body.releaseHands(CivilianBody.HANDS_TALK);
            walk(body, level, spot, 0.55f);
            return;
        }
        body.getNavigation().stop();
        if (sitIfOnSeat(body, level, p, now)) { neighbourTalk(body, level, p, now, 4); return; }
        body.getLookControl().setLookAt(center.x, center.y + 0.6, center.z);
        neighbourTalk(body, level, p, now, 4);
    }

    /** Fala com quem está do lado de vez em quando (gesto e olhar), sem montar roda. */
    private static void neighbourTalk(CivilianBody body, ServerLevel level, Persona p, long now, double range) {
        long beat = (now + (p.id().getLeastSignificantBits() & 0xFF)) / 90;
        if (Math.floorMod(beat * 31 + p.id().hashCode(), 4) != 0) {
            body.releaseHands(CivilianBody.HANDS_TALK);
            return;
        }
        List<CivilianBody> near = level.getEntitiesOfClass(CivilianBody.class, body.getBoundingBox().inflate(range, 2, range),
                b -> b != body && b.isAlive() && b.isAlly(body));
        if (near.isEmpty()) return;
        CivilianBody o = near.get(Math.floorMod((int) beat, near.size()));
        body.getLookControl().setLookAt(o.getX(), o.getEyeY(), o.getZ());
        if (body.hands() != CivilianBody.HANDS_SIT) body.busyHands(CivilianBody.HANDS_TALK, 80);
    }

    /** Passeio: pelas estradas da vila e entre as casas, devagar, com paradas para olhar em volta. */
    private static void stroll(CivilianBody body, ServerLevel level, @javax.annotation.Nullable Settlement home,
                               @javax.annotation.Nullable Places pl, Persona p, long now) {
        body.releaseHands(CivilianBody.HANDS_SIT);
        body.releaseHands(CivilianBody.HANDS_TALK);
        if (body.getNavigation().isInProgress()) return;
        if (body.getRandom().nextInt(3) == 0) return; // parada curta para olhar em volta
        Vec3 to;
        if (pl != null && !pl.paths.isEmpty() && body.getRandom().nextBoolean()) {
            to = Vec3.atBottomCenterOf(pl.paths.get(body.getRandom().nextInt(pl.paths.size())).above());
        } else {
            Vec3 c = home == null ? body.position() : new Vec3(home.center().x(), home.center().y(), home.center().z());
            double r = home == null ? 8 : Math.max(6, home.radius() * 0.7);
            double a = body.getRandom().nextDouble() * Math.PI * 2, d = 3 + body.getRandom().nextDouble() * r;
            to = c.add(Math.cos(a) * d, 0, Math.sin(a) * d);
        }
        walk(body, level, to, 0.5f);
    }

    // ------------------------------------------------------------------ andar

    /**
     * Anda até perto de {@code target} pelo chão seco. Se o ponto cair na água, tenta pontos próximos (indo na
     * direção de quem anda); nenhum seco, não anda (e o passo seguinte escolhe outra coisa).
     */
    public static boolean walk(CivilianBody body, ServerLevel level, Vec3 target, float speed) {
        Vec3 dry = dryGround(level, target);
        Vec3 from = body.position();
        if (dry == null) {
            // Ponto na água: primeiro a margem de cá, no caminho até lá.
            for (double f : new double[] {0.75, 0.5, 0.25}) {
                dry = dryGround(level, from.add(target.subtract(from).scale(f)));
                if (dry != null) break;
            }
        }
        if (dry == null) dry = farShore(level, from, target);
        if (dry == null) return false;
        BrainUtils.setMemory(body, MemoryModuleType.WALK_TARGET, new WalkTarget(dry, speed, 0));
        return true;
    }

    /**
     * Já está na água (ou o caminho todo é água): a margem do outro lado, seguindo na mesma direção, até 32 blocos além
     * do ponto. Lá o caminho atravessa nadando, como um morador de verdade faria. Era assim que o grupo de mineração
     * ficava boiando parado num lago no caminho da mina (rodada no pack, 2026-12-14).
     */
    @javax.annotation.Nullable
    public static Vec3 farShore(ServerLevel level, Vec3 from, Vec3 target) {
        Vec3 d = target.subtract(from);
        double len = Math.sqrt(d.x * d.x + d.z * d.z);
        if (len < 0.5) return null;
        Vec3 dir = new Vec3(d.x / len, 0, d.z / len);
        for (double step = 2; step <= 32; step += 2) {
            Vec3 dry = dryGround(level, target.add(dir.scale(step)));
            if (dry != null) return dry;
        }
        return null;
    }

    /**
     * A margem seca mais perto de quem está na água, olhando em anéis até {@code maxRadius} blocos. Primeiro a margem
     * baixa (no máximo 1 bloco acima da água, dá para sair nadando); só depois o alto de um barranco. No pack, o grupo de
     * mineração ficava boiando ao lado de um barranco de 7 blocos porque a "margem" escolhida era o alto dele.
     */
    @javax.annotation.Nullable
    public static Vec3 nearestShore(ServerLevel level, Vec3 at, int maxRadius) {
        for (boolean low : new boolean[] {true, false}) {
            for (int r = 4; r <= maxRadius; r += 4) {
                Vec3 best = null;
                double bd = Double.MAX_VALUE;
                int n = Math.max(8, r * 2);
                for (int i = 0; i < n; i++) {
                    double a = i * Math.PI * 2 / n;
                    Vec3 dry = dryGround(level, at.add(Math.cos(a) * r, 0, Math.sin(a) * r));
                    if (dry == null || low && dry.y > Math.floor(at.y) + 1.5) continue;
                    if (dry.distanceToSqr(at) < bd) { bd = dry.distanceToSqr(at); best = dry; }
                }
                if (best != null) return best;
            }
        }
        return null;
    }

    /**
     * Um passo de viagem (mina, mudança) que o caminho alcança de verdade: tenta reto e desviando para os lados
     * (25°, 50°, 80°), com passos de 24, 16 e 10 blocos, e só vai para um que o pathfinding confirma. Em terreno
     * acidentado (planaltos do Terralith) o passo reto caía num penhasco, o jogo apagava o destino e o grupo ficava
     * parado na vila (rodada de 7 dias no pack). Nenhum serve: atravessa pela margem do outro lado, se houver água.
     */
    public static boolean walkToward(CivilianBody body, ServerLevel level, Vec3 to, float speed) {
        Vec3 from = body.position();
        double dx = to.x - from.x, dz = to.z - from.z, len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.5) return false;
        double base = Math.atan2(dz, dx);
        for (double step : new double[] {24, 16, 10}) {
            double st = Math.min(step, len);
            for (double off : new double[] {0, 25, -25, 50, -50, 80, -80}) {
                double a = base + Math.toRadians(off);
                Vec3 dry = dryGround(level, new Vec3(from.x + Math.cos(a) * st, from.y, from.z + Math.sin(a) * st));
                if (dry == null) continue;
                var path = body.getNavigation().createPath(BlockPos.containing(dry), 0);
                if (path != null && path.canReach()) {
                    BrainUtils.setMemory(body, MemoryModuleType.WALK_TARGET, new WalkTarget(dry, speed, 0));
                    return true;
                }
            }
            if (st >= len) break;
        }
        Vec3 shore = farShore(level, from, to);
        if (shore == null) return false;
        BrainUtils.setMemory(body, MemoryModuleType.WALK_TARGET, new WalkTarget(shore, speed, 0));
        return true;
    }

    /**
     * O chão seco na coluna de {@code at} (ou num vizinho até 2 blocos), perto da altura pedida: dentro de casa vale o
     * piso, não o telhado. Nulo se só houver água ou o chunk não estiver carregado (nunca carrega chunk).
     */
    @javax.annotation.Nullable
    public static Vec3 dryGround(ServerLevel level, Vec3 at) {
        BlockPos base = BlockPos.containing(at);
        for (int ring = 0; ring <= 2; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int x = base.getX() + dx, z = base.getZ() + dz;
                    if (!level.hasChunk(x >> 4, z >> 4)) continue;
                    Integer y = floor(level, x, base.getY(), z);
                    if (y != null) return new Vec3(x + 0.5, y, z + 0.5);
                }
            }
        }
        return null;
    }

    /** Piso andável na coluna (x, z) perto de {@code y}: bloco firme embaixo, dois livres em cima, sem água. */
    @javax.annotation.Nullable
    private static Integer floor(ServerLevel level, int x, int y, int z) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int from = Math.min(top, y + 3), to = Math.max(y - 4, level.getMinBuildHeight());
        // Primeiro perto da altura pedida (piso da casa), depois a superfície.
        for (int yy = from; yy >= to; yy--) if (standable(level, m, x, yy, z)) return yy;
        if (top > from && standable(level, m, x, top, z)) return top;
        return null;
    }

    private static boolean standable(ServerLevel level, BlockPos.MutableBlockPos m, int x, int y, int z) {
        m.set(x, y - 1, z);
        if (!level.getFluidState(m).isEmpty()) return false;
        if (!level.getBlockState(m).isFaceSturdy(level, m, Direction.UP)) return false;
        m.set(x, y, z);
        if (!level.getFluidState(m).isEmpty() || !level.getBlockState(m).getCollisionShape(level, m).isEmpty()) return false;
        m.set(x, y + 1, z);
        return level.getFluidState(m).isEmpty() && level.getBlockState(m).getCollisionShape(level, m).isEmpty();
    }

    /** O lugar de cada um numa roda em volta de {@code center} (fixo por pessoa, para não brigarem pelo mesmo). */
    @javax.annotation.Nullable
    private static Vec3 ringSpot(ServerLevel level, Vec3 center, Persona p, double rMin, double rMax) {
        long h = p.id().getMostSignificantBits() ^ p.id().getLeastSignificantBits() * 0x9E3779B97F4A7C15L;
        for (int tryN = 0; tryN < 4; tryN++) {
            double a = ((h >>> (tryN * 8)) & 0xFF) / 256.0 * Math.PI * 2;
            double r = rMin + ((h >>> (32 + tryN * 4)) & 0xF) / 16.0 * (rMax - rMin);
            Vec3 spot = dryGround(level, center.add(Math.cos(a) * r, 0, Math.sin(a) * r));
            if (spot != null) return spot;
        }
        return null;
    }

    @javax.annotation.Nullable
    private static CivilianBody find(ServerLevel level, CivilianBody near, UUID persona) {
        for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, new AABB(near.blockPosition()).inflate(32),
                b -> b.isAlive() && b.persona().map(o -> o.id().equals(persona)).orElse(false))) return b;
        return null;
    }

    private static double horizontalSqr(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return dx * dx + dz * dz;
    }

    /** Mercador na banca da feira: vira para quem passa perto e oferece (gesto de conversa). */
    public static void hawk(CivilianBody body, ServerLevel level, long now) {
        body.getNavigation().stop();
        List<net.minecraft.world.entity.LivingEntity> near = level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                body.getBoundingBox().inflate(6, 2, 6), e -> e != body && (e instanceof CivilianBody || e instanceof net.minecraft.world.entity.player.Player));
        if (near.isEmpty()) { body.releaseHands(CivilianBody.HANDS_TALK); return; }
        var o = near.get((int) Math.floorMod(now / 100, near.size()));
        body.getLookControl().setLookAt(o.getX(), o.getEyeY(), o.getZ());
        if ((now / 60) % 3 != 2) body.busyHands(CivilianBody.HANDS_TALK, 80);
        else body.releaseHands(CivilianBody.HANDS_TALK);
    }

    /** Para o diagnóstico de ociosos: está sentado ou conversando de propósito. */
    public static boolean busy(CivilianBody b) {
        return b.hands() == CivilianBody.HANDS_SIT || b.hands() == CivilianBody.HANDS_TALK
                || b.persona().map(p -> CIRCLES.containsKey(p.id())).orElse(false);
    }

    /** Quantas rodas de conversa e bancos ocupados há agora (para /lwe diag). */
    public static String summary() {
        long circles = CIRCLES.values().stream().distinct().count();
        return circles + " rodas de conversa, " + TAKEN.size() + " bancos ocupados";
    }

    /** Para testes: esquece tudo. */
    public static void reset() {
        PLACES.clear();
        TAKEN.clear();
        CIRCLES.clear();
        MEAL_START.clear();
    }

    /** Ponto de encontro da vila (fogueira mais perto do centro, ou o centro), para festas e banquetes. */
    public static Vec3 gatheringOf(ServerLevel level, Settlement s, long now) {
        return gathering(s, places(level, s, now));
    }

    static Optional<Places> placesOf(UUID settlement) { return Optional.ofNullable(PLACES.get(settlement)); }
}
