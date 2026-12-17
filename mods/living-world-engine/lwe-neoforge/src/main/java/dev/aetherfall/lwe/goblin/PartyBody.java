package dev.aetherfall.lwe.goblin;

import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.ai.RoutineStep;
import dev.aetherfall.lwe.life.Sight;
import dev.aetherfall.lwe.life.VillageLeisure;
import dev.aetherfall.lwe.sim.goblin.GoblinLines;
import dev.aetherfall.lwe.sim.goblin.GoblinParty;
import dev.aetherfall.lwe.sim.goblin.GoblinTemper;
import dev.aetherfall.lwe.sim.goblin.PrankService;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * O que cada Goblin da festa faz com o corpo: anda (a pé, pelo caminho de verdade), olha a casa, fica de porteiro, entra
 * pela porta (abre e fecha a porta de madeira como um jogador), dança, come a comida que trouxe, ri e faz bagunça que
 * não estraga nada (abre e fecha alçapões e portinhas, toca bloco de nota). Ao ir embora, tudo o que mexeram volta
 * como estava.
 */
public final class PartyBody {
    enum Act { DANCE, EAT, LAUGH, MESS, WANDER, SIT }

    record Doing(Act act, long until, BlockPos spot) {}

    private static final Map<UUID, Doing> DOING = new HashMap<>();
    /** Blocos que a bagunça mexeu (porta, alçapão, portinha) e como estavam: voltam ao normal no fim. */
    private static final Map<BlockPos, Boolean> MOVED = new HashMap<>();
    private static ServerLevel movedLevel;
    /** Portas que um Goblin abriu para passar: fecha quando ninguém mais estiver no vão. */
    private static final Map<BlockPos, Long> OPENED = new HashMap<>();
    private static final Set<UUID> FLEEING = new HashSet<>();
    private static final Set<UUID> SAID_ARRIVE = new HashSet<>();

    private PartyBody() {}

    /**
     * Passo da rotina de um Goblin. Devolve {@code true} se a festa cuidou dele (a rotina normal não roda). Quem não
     * está na festa, está lutando ou num posto de combate segue a vida normal.
     */
    public static boolean step(ServerLevel level, CivilianBody body, WorldSim sim, Persona p, long now) {
        PrankService svc = Goblins.service().orElse(null);
        GoblinParty party = svc == null ? null : svc.party().orElse(null);
        if (party == null || !party.involves(p.id())) {
            release(body);
            return false;
        }
        if (body.getTarget() != null || dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(body)) return false;
        Settlement home = sim.communities().settlement(party.settlement()).orElse(null);
        if (home == null) return false;
        VillageLeisure.leave(body);
        if (body.getNavigation() instanceof GroundPathNavigation g) g.setCanOpenDoors(true);
        Vec3 center = vec(home.center());
        boolean scout = party.scout().filter(p.id()::equals).isPresent();
        if (party.walkingHome().contains(p.id())) {
            body.setActivity(Activity.WORK);
            travel(body, level, center, 0.6f, now); // o porteiro enganado volta sozinho, devagar
            return true;
        }
        HouseDoor door = Goblins.doorOf(party).orElse(null);
        Vec3 house = vec(party.house());
        Vec3 doorstep = door != null ? Vec3.atBottomCenterOf(door.outside()) : vec(party.doorstep().orElse(party.house()));
        switch (party.phase()) {
            case SCOUT_OUT -> {
                if (!scout) return false; // os outros seguem a vida na vila até o batedor voltar
                body.setActivity(Activity.WORK);
                travel(body, level, watchPoint(house, center), 0.7f, now);
            }
            case SCOUT_WATCH -> {
                if (!scout) return false;
                body.setActivity(Activity.LEISURE);
                body.getNavigation().stop();
                body.getLookControl().setLookAt(house.x, house.y + 1, house.z);
                if (level.getRandom().nextInt(3) == 0) Goblins.say(level, body, GoblinLines.When.SCOUT, false);
            }
            case SCOUT_BACK -> {
                if (!scout) return false;
                body.setActivity(Activity.WORK);
                travel(body, level, center, 0.8f, now);
            }
            case PLAN -> {
                body.setActivity(Activity.LEISURE);
                double a = (p.id().hashCode() & 0xFF) / 255.0 * Math.PI * 2;
                Vec3 spot = center.add(Math.cos(a) * 3, 0, Math.sin(a) * 3);
                if (spot.distanceToSqr(body.position()) > 4) VillageLeisure.walk(body, level, spot, 0.6f);
                else {
                    body.getNavigation().stop();
                    body.getLookControl().setLookAt(center.x, center.y + 1, center.z);
                    body.busyHands(CivilianBody.HANDS_TALK, 80);
                    if (level.getRandom().nextInt(4) == 0) Goblins.say(level, body, GoblinLines.When.MARCH, false);
                }
            }
            case MARCH -> {
                body.setActivity(Activity.WORK);
                if (level.getRandom().nextInt(8) == 0) Goblins.say(level, body, GoblinLines.When.MARCH, false);
                travel(body, level, doorstep, 0.85f, now);
            }
            case PARTY -> party(level, body, p, party, door, doorstep, house, now);
            case PRANK -> prank(level, body, p, party, door, doorstep, now);
            case LEAVING -> {
                body.setActivity(Activity.WORK);
                boolean run = FLEEING.contains(party.id());
                if (level.getRandom().nextInt(6) == 0) Goblins.say(level, body, run ? GoblinLines.When.RUN : GoblinLines.When.LEAVE, false);
                // Quem ainda está dentro sai pela porta antes de seguir para a vila.
                if (door != null && door.floor().contains(body.blockPosition()) && !run)
                    VillageLeisure.walk(body, level, doorstep, 0.8f);
                else travel(body, level, center, run ? 1.1f : 0.75f, now);
            }
        }
        return true;
    }

    private static void party(ServerLevel level, CivilianBody body, Persona p, GoblinParty party, HouseDoor door, Vec3 doorstep,
                              Vec3 house, long now) {
        body.setActivity(Activity.LEISURE);
        if (SAID_ARRIVE.add(p.id()) && level.getRandom().nextInt(2) == 0) Goblins.say(level, body, GoblinLines.When.ARRIVE, true);
        boolean doorman = party.doorman().filter(p.id()::equals).isPresent();
        if (doorman) {
            // Porteiro: em pé do lado de fora da porta, de costas para ela, olhando quem chega.
            Vec3 post = doorstep;
            if (door != null && party.doormanAside(now)) post = Vec3.atBottomCenterOf(door.outside().relative(
                    level.getBlockState(door.door()).getValue(DoorBlock.FACING).getClockWise()));
            if (post.distanceToSqr(body.position()) > 0.8) VillageLeisure.walk(body, level, post, 0.7f);
            else {
                body.getNavigation().stop();
                Vec3 out = door == null ? post.add(post.subtract(house).normalize()) : post.add(Vec3.atLowerCornerOf(door.outside().subtract(door.inside())));
                body.getLookControl().setLookAt(out.x, body.getEyeY(), out.z);
            }
            return;
        }
        if (party.doorman().isEmpty() && party.doorVacantSince() >= 0 && level.getRandom().nextInt(2) == 0)
            Goblins.say(level, body, GoblinLines.When.ARGUE_DOOR, false);
        if (door == null) {
            // Porta não achada (porta de ferro, casa sem porta): a festa é na frente da casa.
            if (doorstep.distanceToSqr(body.position()) > 25) { travel(body, level, doorstep, 0.8f, now); return; }
            choose(level, body, p, party, null, now);
            return;
        }
        if (!door.floor().contains(body.blockPosition())) {
            // Ainda do lado de fora: entra pela porta (o caminho passa por ela; quem abre é o animate).
            VillageLeisure.walk(body, level, Vec3.atBottomCenterOf(door.inside()), 0.8f);
            return;
        }
        choose(level, body, p, party, door, now);
    }

    /** Escolhe o que fazer agora dentro da festa (pelo jeito do Goblin). */
    private static void choose(ServerLevel level, CivilianBody body, Persona p, GoblinParty party, HouseDoor door, long now) {
        Doing d = DOING.get(p.id());
        if (d != null && d.until > now) {
            if (d.act == Act.WANDER && d.spot != null) VillageLeisure.walk(body, level, Vec3.atBottomCenterOf(d.spot), 0.6f);
            return;
        }
        GoblinTemper t = GoblinTemper.of(p.id(), p.personality());
        int[] w = switch (t) {          // DANCE EAT LAUGH MESS WANDER SIT
            case DEBOCHADO -> new int[] {5, 1, 4, 1, 2, 1};
            case GANANCIOSO -> new int[] {2, 5, 2, 1, 2, 2};
            case TRAPACEIRO -> new int[] {2, 1, 2, 5, 3, 1};
            case ATRAPALHADO -> new int[] {3, 2, 2, 2, 3, 3};
        };
        int sum = 0;
        for (int x : w) sum += x;
        int r = level.getRandom().nextInt(sum), i = 0;
        while (r >= w[i]) r -= w[i++];
        Act act = Act.values()[i];
        BlockPos spot = null;
        body.releaseHands(CivilianBody.HANDS_SIT);
        switch (act) {
            case EAT -> {
                if (!eat(level, body, p, party)) act = Act.DANCE;
            }
            case MESS -> {
                if (!mess(level, body, door)) act = Act.LAUGH;
            }
            case WANDER -> {
                if (door != null) spot = door.floor().get(level.getRandom().nextInt(door.floor().size()));
            }
            case SIT -> {
                body.getNavigation().stop();
                body.busyHands(CivilianBody.HANDS_SIT, 160);
            }
            default -> {}
        }
        if (act == Act.DANCE || act == Act.LAUGH || act == Act.SIT) body.getNavigation().stop();
        DOING.put(p.id(), new Doing(act, now + 100 + level.getRandom().nextInt(80), spot));
        GoblinLines.When line = switch (act) {
            case DANCE -> GoblinLines.When.DANCE;
            case EAT -> GoblinLines.When.EAT;
            case MESS -> GoblinLines.When.MESS;
            default -> GoblinLines.When.LAUGH;
        };
        Goblins.say(level, body, line, false);
    }

    /** Come um pedaço da comida que trouxe da vila, se a festa ainda não comeu o limite. */
    private static boolean eat(ServerLevel level, CivilianBody body, Persona p, GoblinParty party) {
        var sim = body.sim().orElse(null);
        if (sim == null || body.isEating()) return false;
        Key food = p.inventory().first(k -> sim.catalog().nutrition(k) > 0);
        if (food == null || !party.eatOne()) return false;
        p.inventory().remove(food, 1);
        body.getNavigation().stop();
        body.startEating(60);
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} comeu 1 {} na festa ({} de {})", p.name(), food, party.foodEaten(), party.foodLimit());
        return true;
    }

    /** Bagunça que não estraga nada: abre/fecha um alçapão, portinha ou porta de dentro, ou toca um bloco de nota. */
    private static boolean mess(ServerLevel level, CivilianBody body, HouseDoor door) {
        BlockPos at = body.blockPosition();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -1; dy <= 2; dy++) {
            m.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
            if (door != null && (m.equals(door.door()) || m.equals(door.door().above()))) continue; // a porta da casa não
            BlockState st = level.getBlockState(m);
            if (st.getBlock() instanceof NoteBlock) {
                body.getLookControl().setLookAt(Vec3.atCenterOf(m));
                level.blockEvent(m, st.getBlock(), 0, 0); // só o som (não muda o bloco)
                return true;
            }
            boolean wooden = st.getBlock() instanceof TrapDoorBlock && st.is(BlockTags.WOODEN_TRAPDOORS)
                    || st.getBlock() instanceof FenceGateBlock
                    || st.getBlock() instanceof DoorBlock && st.is(BlockTags.MOB_INTERACTABLE_DOORS)
                    && st.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER;
            if (!wooden || !st.hasProperty(BlockStateProperties.OPEN)) continue;
            BlockPos pos = m.immutable();
            boolean was = st.getValue(BlockStateProperties.OPEN);
            if (movedLevel != null && movedLevel != level) restoreMoved();
            movedLevel = level;
            MOVED.putIfAbsent(pos, was);
            setOpen(level, pos, !was);
            body.getLookControl().setLookAt(Vec3.atCenterOf(pos));
            return true;
        }
        // Nada para mexer: bate o pé e assobia (só som).
        level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.NEUTRAL, 0.8f,
                0.6f + level.getRandom().nextFloat());
        return true;
    }

    private static void prank(ServerLevel level, CivilianBody body, Persona p, GoblinParty party, HouseDoor door, Vec3 doorstep, long now) {
        body.setActivity(Activity.LEISURE);
        if (doorstep.distanceToSqr(body.position()) > 2.5) {
            VillageLeisure.walk(body, level, doorstep, 0.8f);
            return;
        }
        body.getNavigation().stop();
        if (door != null) {
            body.getLookControl().setLookAt(Vec3.atCenterOf(door.door()));
            // Toc toc: o som de bater na porta de madeira, depois abre a porta e ri.
            level.playSound(null, door.door(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.NEUTRAL, 0.5f, 1.6f);
            BlockState st = level.getBlockState(door.door());
            if (st.getBlock() instanceof DoorBlock && !st.getValue(DoorBlock.OPEN) && level.getRandom().nextBoolean()) {
                MOVED.putIfAbsent(door.door(), false);
                movedLevel = level;
                setOpen(level, door.door(), true);
            }
        }
        level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PIGLIN_CELEBRATE, SoundSource.NEUTRAL, 1f, 1.6f);
        Goblins.say(level, body, GoblinLines.When.PRANK, false);
    }

    /** Anda até longe: passos que o caminho alcança; ninguém vendo e o caminho travado, pula 24 blocos (regra das viagens). */
    static void travel(CivilianBody body, ServerLevel level, Vec3 to, float speed, long now) {
        Vec3 d = to.subtract(body.position());
        double len = Math.sqrt(d.x * d.x + d.z * d.z);
        if (len < 1.5) { body.getNavigation().stop(); return; }
        long stalled = body.tripStalled(len, now);
        if (stalled >= 600 && len > 24 && Sight.of(body).mayHop()) {
            body.resetTrip();
            RoutineStep.hop(body, level, body.position().add(d.x / len * 24, 0, d.z / len * 24));
            return;
        }
        if (len <= 20) { VillageLeisure.walk(body, level, to, speed); return; }
        if (!VillageLeisure.walkToward(body, level, to, speed))
            VillageLeisure.walk(body, level, body.position().add(d.x / len * 20, 0, d.z / len * 20), speed);
    }

    static Vec3 watchPoint(Vec3 house, Vec3 from) {
        Vec3 d = from.subtract(house);
        double len = Math.sqrt(d.x * d.x + d.z * d.z);
        if (len < 1) return house;
        double f = Math.min(14, len) / len;
        return new Vec3(house.x + d.x * f, house.y, house.z + d.z * f);
    }

    // ------------------------------------------------------------------ a cada 5 ticks

    /** Dança, risada, porta que abre para passar e fecha depois. Só corpos da festa, perto de jogadores. */
    static void animate(MinecraftServer server) {
        PrankService svc = Goblins.service().orElse(null);
        GoblinParty party = svc == null ? null : svc.party().orElse(null);
        if (party == null) return;
        var emb = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (emb == null) return;
        HouseDoor door = Goblins.doorOf(party).orElse(null);
        long now = server.overworld().getGameTime();
        ServerLevel level = null;
        for (UUID id : party.members()) {
            var pb = emb.body(id).orElse(null);
            if (!(pb instanceof CivilianBody body) || !(body.level() instanceof ServerLevel lv)) continue;
            level = lv;
            if (door != null && (party.phase() == GoblinParty.Phase.PARTY || party.phase() == GoblinParty.Phase.LEAVING)
                    && body.blockPosition().distSqr(door.door()) <= 4) {
                BlockState st = lv.getBlockState(door.door());
                if (st.getBlock() instanceof DoorBlock && !st.getValue(DoorBlock.OPEN)) {
                    setOpen(lv, door.door(), true);
                    OPENED.put(door.door(), now + 40);
                } else if (OPENED.containsKey(door.door())) OPENED.put(door.door(), now + 40);
            }
            if (party.phase() != GoblinParty.Phase.PARTY) continue;
            Doing d = DOING.get(id);
            if (d == null || d.until <= now) continue;
            switch (d.act) {
                case DANCE -> {
                    if (body.onGround() && (now / 5) % 2 == 0) body.getJumpControl().jump();
                    body.setYRot(body.getYRot() + 45);
                    body.setYHeadRot(body.getYRot());
                    if ((now / 5) % 4 == 0) lv.sendParticles(ParticleTypes.NOTE, body.getX(), body.getY() + 2.1, body.getZ(), 1,
                            0, 0, 0, lv.getRandom().nextDouble());
                }
                case LAUGH -> {
                    if ((now / 5) % 8 == 0) lv.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PIGLIN_CELEBRATE,
                            SoundSource.NEUTRAL, 0.9f, 1.5f + lv.getRandom().nextFloat() * 0.3f);
                    body.busyHands(CivilianBody.HANDS_TALK, 10);
                }
                case SIT -> body.busyHands(CivilianBody.HANDS_SIT, 10);
                default -> {}
            }
        }
        // Fecha a porta que abriram para passar, quando ninguém está mais no vão.
        if (level != null) {
            for (var it = OPENED.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (e.getValue() > now) continue;
                BlockState st = level.getBlockState(e.getKey());
                if (st.getBlock() instanceof DoorBlock && st.getValue(DoorBlock.OPEN)) setOpen(level, e.getKey(), false);
                it.remove();
            }
        }
    }

    /** Porteiro sem o chat do Diálogo: só olha bravo e resmunga (as falas do porteiro são de lá). */
    static void doormanGlare(ServerLevel level, UUID doorman, ServerPlayer owner) {
        LweServer.get().flatMap(LweServer::embodiment).flatMap(m -> m.body(doorman)).ifPresent(b -> {
            b.getLookControl().setLookAt(owner, 30, 30);
            level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.PIGLIN_ANGRY, SoundSource.NEUTRAL, 1f, 1.6f);
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, b.getX(), b.getY() + 2.2, b.getZ(), 1, 0, 0, 0, 0);
        });
    }

    static void fleeing(UUID party) {
        FLEEING.add(party);
    }

    /** Fim da festa (ou servidor parando): tudo o que mexeram volta como estava, portas fechadas. */
    static void tidyAll() {
        restoreMoved();
        if (movedLevel != null) {
            for (BlockPos pos : OPENED.keySet()) {
                BlockState st = movedLevel.getBlockState(pos);
                if (st.getBlock() instanceof DoorBlock && st.getValue(DoorBlock.OPEN)) setOpen(movedLevel, pos, false);
            }
        }
        OPENED.clear();
        DOING.clear();
        SAID_ARRIVE.clear();
    }

    private static void restoreMoved() {
        if (movedLevel != null) {
            for (var e : MOVED.entrySet()) {
                BlockState st = movedLevel.getBlockState(e.getKey());
                if (st.hasProperty(BlockStateProperties.OPEN) && st.getValue(BlockStateProperties.OPEN) != e.getValue())
                    setOpen(movedLevel, e.getKey(), e.getValue());
            }
        }
        MOVED.clear();
    }

    private static void setOpen(ServerLevel level, BlockPos pos, boolean open) {
        if (!level.isLoaded(pos)) return;
        BlockState st = level.getBlockState(pos);
        if (st.getBlock() instanceof DoorBlock door) {
            door.setOpen(null, level, st, pos, open);
            if (movedLevel == null) movedLevel = level;
            return;
        }
        if (!st.hasProperty(BlockStateProperties.OPEN)) return;
        level.setBlock(pos, st.setValue(BlockStateProperties.OPEN, open), 10);
        level.playSound(null, pos, open ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1f, 1f);
    }

    /** Saiu da festa: volta a ser um Goblin comum (sem abrir portas de casa alheia). */
    private static void release(CivilianBody body) {
        if (body.getNavigation() instanceof GroundPathNavigation g && g.canOpenDoors()) g.setCanOpenDoors(false);
        body.persona().ifPresent(p -> DOING.remove(p.id()));
    }

    private static Vec3 vec(Location l) {
        return new Vec3(l.x(), l.y(), l.z());
    }
}
