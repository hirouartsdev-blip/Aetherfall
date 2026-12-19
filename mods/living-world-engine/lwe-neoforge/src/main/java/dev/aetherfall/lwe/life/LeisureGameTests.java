package dev.aetherfall.lwe.life;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Lazer e refeição na vila (itens 1.6 e 2.2), num servidor de verdade. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LeisureGameTests {
    private static final Key GOBLIN = Key.lwe("goblin");
    private static final Key CLAN = Key.lwe("mossfang_clan");
    private static final Key BREAD = new Key("minecraft", "bread");
    private static final int FLOOR = 2;

    private LeisureGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    /** Praça de teste: fogueira no meio, dois degraus de banco virados para ela e uma poça num canto. */
    private static Settlement square(GameTestHelper h) {
        h.setBlock(new BlockPos(4, FLOOR, 2), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        for (int x = 3; x <= 4; x++)
            h.setBlock(new BlockPos(x, FLOOR, 6), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, h.getTestRotation().rotate(Direction.SOUTH)));
        for (int x = 7; x <= 8; x++) for (int z = 7; z <= 8; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.WATER);
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4)));
        Settlement s = new Settlement(UUID.randomUUID(), "Praça", Optional.of(CLAN), DimensionKeys.location(h.getLevel(), c),
                8, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        VillageLeisure.reset();
        return s;
    }

    private static List<Persona> people(GameTestHelper h, Settlement s, int n) {
        List<Persona> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1 + 2 * i, FLOOR, 1)));
            Persona p = sim().createPersona("t", GOBLIN, Optional.of(CLAN), DimensionKeys.location(h.getLevel(), pos),
                    h.getLevel().getGameTime()).orElseThrow();
            sim().assignProfession(p, Key.lwe("trader"));
            sim().moveIn(s, p);
            out.add(p);
        }
        return out;
    }

    @SuppressWarnings("removal")
    private static ServerPlayer watcher(GameTestHelper h) {
        ServerPlayer pl = h.makeMockServerPlayerInLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(0, FLOOR, 0)));
        pl.moveTo(at.x, at.y, at.z);
        return pl;
    }

    private static List<CivilianBody> embody(GameTestHelper h, List<Persona> ps) {
        List<CivilianBody> out = new ArrayList<>();
        for (Persona p : ps) {
            PersonaBody b = bodies().embody(h.getLevel(), p).orElseThrow(() -> new AssertionError("não materializou"));
            out.add((CivilianBody) b);
        }
        return out;
    }

    private static void cleanup(GameTestHelper h, Settlement s, List<Persona> ps, ServerPlayer pl) {
        for (Persona p : ps) {
            bodies().body(p.id()).ifPresent(Entity::discard);
            sim().killPersona(p, 0);
            sim().personas().remove(p.id());
        }
        sim().abandonSettlement(s);
        h.getLevel().removePlayerImmediately(pl, Entity.RemovalReason.DISCARDED);
        VillageLeisure.reset();
    }

    /**
     * De folga (19h), ninguém fica plantado nem entra na poça: uns sentam no banco ou em volta do fogo, outros
     * conversam em roda ou passeiam.
     */
    @GameTest(template = "empty", timeoutTicks = 2400, batch = "leisure_free")
    public static void freeTimeIsSpentSittingTalkingAndWalking(GameTestHelper h) {
        h.getLevel().setDayTime(13500);
        Settlement s = square(h);
        List<Persona> ps = people(h, s, 4);
        ServerPlayer pl = watcher(h);
        List<CivilianBody> bs = embody(h, ps);
        boolean[] sat = {false}, talked = {false}, wet = {false};
        h.onEachTick(() -> {
            for (CivilianBody b : bs) {
                if (b.hands() == CivilianBody.HANDS_SIT) sat[0] = true;
                if (b.hands() == CivilianBody.HANDS_TALK) talked[0] = true;
                if (b.isInWater()) wet[0] = true;
            }
        });
        h.runAfterDelay(1800, () -> {
            h.assertFalse(wet[0], "alguém entrou na poça");
            h.assertTrue(sat[0] || talked[0], "ninguém sentou nem conversou em 90 s: " + VillageLeisure.summary());
            for (CivilianBody b : bs) h.assertTrue(!b.isRemoved(), "corpo sumiu");
            cleanup(h, s, ps, pl);
            h.succeed();
        });
    }

    /** No jantar (18h) cada um vai para perto do fogo e come sentado, junto com os outros. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "leisure_dinner")
    public static void dinnerIsEatenSittingTogether(GameTestHelper h) {
        h.getLevel().setDayTime(12100);
        Settlement s = square(h);
        s.stockpile().add(BREAD, 10);
        List<Persona> ps = people(h, s, 3);
        for (Persona p : ps) p.needs().setHunger(0.8f);
        ServerPlayer pl = watcher(h);
        List<CivilianBody> bs = embody(h, ps);
        boolean[] sitEat = {false};
        h.onEachTick(() -> {
            for (CivilianBody b : bs) if (b.hands() == CivilianBody.HANDS_SIT && b.isEating()) sitEat[0] = true;
        });
        h.succeedWhen(() -> {
            for (Persona p : ps) h.assertTrue(p.needs().hunger() < 0.8f, p.name() + " não comeu");
            h.assertTrue(sitEat[0], "ninguém comeu sentado; estado: " + bs.stream().map(b -> b.getName().getString() + " rel=" + h.relativeVec(b.position())
                    + " mãos=" + b.hands() + " come=" + b.isEating() + " alvo=" + b.getTarget() + " ativ=" + b.activity() + " fome=" + b.persona().map(x -> x.needs().hunger())).toList());
            Vec3 fire = Vec3.atCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 2)));
            for (CivilianBody b : bs) h.assertTrue(b.position().distanceTo(fire) < 7, b.getName().getString() + " comeu longe do fogo");
            cleanup(h, s, ps, pl);
        });
    }

    /**
     * Sem banco na praça ninguém senta: nem na folga nem no jantar (antes sentavam no chão em volta do fogo, e de longe
     * parecia que tinham "sentado porque pararam de andar"). Pedido do dono: só senta quem está num assento de verdade.
     */
    @GameTest(template = "empty", timeoutTicks = 2400, batch = "leisure_nobench")
    public static void withoutBenchesNobodySitsOnTheGround(GameTestHelper h) {
        h.getLevel().setDayTime(12000); // jantar (18h às 19h), depois folga
        Settlement s = square(h);
        for (int x = 3; x <= 4; x++) h.setBlock(new BlockPos(x, FLOOR, 6), Blocks.AIR.defaultBlockState());
        VillageLeisure.reset();
        s.stockpile().add(BREAD, 10);
        List<Persona> ps = people(h, s, 4);
        for (Persona p : ps) p.needs().setHunger(0.8f);
        ServerPlayer pl = watcher(h);
        List<CivilianBody> bs = embody(h, ps);
        String[] sat = {null};
        h.onEachTick(() -> {
            for (CivilianBody b : bs) if (b.hands() == CivilianBody.HANDS_SIT && sat[0] == null) sat[0] = b.getName().getString();
        });
        h.runAfterDelay(1000, () -> {
            for (int i = 0; i < ps.size(); i++) {
                Persona p = ps.get(i);
                CivilianBody b = bs.get(i);
                h.assertTrue(p.needs().hunger() < 0.8f, p.name() + " não comeu no jantar (em pé na roda; corpo "
                        + (b.isRemoved() ? "recolhido" : "em " + b.blockPosition().toShortString()) + ", atividade " + b.activity().orElse(null) + ")");
            }
            h.getLevel().setDayTime(13500);
        });
        h.runAfterDelay(2000, () -> {
            h.assertTrue(sat[0] == null, sat[0] + " sentou no chão (não há banco)");
            cleanup(h, s, ps, pl);
            h.succeed();
        });
    }

    /**
     * De noite, na cama, o morador deita como o jogador (pose de dormir do jogo, não sentado no chão); de manhã levanta
     * e fica de pé ao lado da cama. Outro não deita na mesma cama.
     */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "leisure_bed")
    public static void aResidentLiesInBedAtNightAndGetsUpInTheMorning(GameTestHelper h) {
        h.getLevel().setDayTime(18000);
        Settlement s = square(h);
        BlockPos head = new BlockPos(1, FLOOR, 4), foot = head.south();
        h.setBlock(foot, Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.NORTH)
                .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
        h.setBlock(head, Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.NORTH)
                .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        BlockPos bed = h.absolutePos(head);
        List<Persona> ps = people(h, s, 2);
        ServerPlayer pl = watcher(h);
        List<CivilianBody> bs = embody(h, ps);
        CivilianBody a = bs.get(0), b = bs.get(1);
        h.runAfterDelay(40, () -> {
            h.assertTrue(a.activity().orElse(null) == dev.aetherfall.lwe.sim.life.Activity.SLEEP, "de noite a atividade é dormir");
            h.assertTrue(a.lieInBed(bed), "não deitou na cama");
            h.assertTrue(a.isSleeping() && a.hasPose(net.minecraft.world.entity.Pose.SLEEPING), "não está na pose de dormir do jogo");
            h.assertTrue(a.hands() != CivilianBody.HANDS_SIT, "deitado não pode estar sentado");
            h.assertFalse(h.getLevel().getBlockState(bed).getValue(net.minecraft.world.level.block.BedBlock.OCCUPIED), "a cama não fica marcada como ocupada");
            h.assertFalse(b.lieInBed(bed), "dois na mesma cama");
        });
        h.runAfterDelay(200, () -> h.assertTrue(a.isSleeping(), "acordou no meio da noite sem motivo"));
        h.runAfterDelay(201, () -> h.getLevel().setDayTime(3000)); // 9h: hora de trabalhar
        h.runAfterDelay(500, () -> {
            h.assertFalse(a.isSleeping(), "de manhã continuou deitado");
            h.assertTrue(a.hasPose(net.minecraft.world.entity.Pose.STANDING), "levantou mas não ficou de pé: " + a.getPose());
            cleanup(h, s, ps, pl);
            h.succeed();
        });
    }
}
