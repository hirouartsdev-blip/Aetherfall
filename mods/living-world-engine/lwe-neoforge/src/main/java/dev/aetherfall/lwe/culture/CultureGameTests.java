package dev.aetherfall.lwe.culture;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.music.GroupMusic;
import dev.aetherfall.lwe.music.ImmersiveMelodiesCompat;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.music.Band;
import dev.aetherfall.lwe.sim.music.MusicMood;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Itens 13.4 (ogros) e 13.5 (música) num servidor de verdade. Sem o Immersive Melodies (runGameTestServer) confere a
 * música simples; com ele (runGameTestServerMelodies) confere também os instrumentos emprestados.
 */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CultureGameTests {
    private static final Key GOBLIN = Key.lwe("goblin"), OGRE = Key.lwe("ogre");
    private static final Key CLAN = Key.lwe("mossfang_clan");
    private static final int FLOOR = 2;

    private CultureGameTests() {}

    private static WorldSim sim() { return LweServer.get().flatMap(LweServer::sim).orElseThrow(); }
    private static EmbodimentManager bodies() { return LweServer.get().flatMap(LweServer::embodiment).orElseThrow(); }

    private static Settlement village(GameTestHelper h, int cx, int cz, int radius) {
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(cx, FLOOR, cz)));
        Settlement s = new Settlement(UUID.randomUUID(), "Toca " + UUID.randomUUID().toString().substring(0, 4), Optional.of(CLAN),
                DimensionKeys.location(h.getLevel(), c), radius, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        return s;
    }

    private static List<Persona> people(GameTestHelper h, Settlement s, Key species, String prof, int n, int x0, int z0) {
        List<Persona> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(x0 + 2 * i, FLOOR, z0)));
            Persona p = sim().createPersona("t", species, Optional.of(CLAN), DimensionKeys.location(h.getLevel(), pos),
                    h.getLevel().getGameTime() - 1000L * i).orElseThrow();
            sim().assignProfession(p, Key.lwe(prof));
            sim().moveIn(s, p);
            out.add(p);
        }
        return out;
    }

    private static List<CivilianBody> embody(GameTestHelper h, List<Persona> ps) {
        List<CivilianBody> out = new ArrayList<>();
        for (Persona p : ps) {
            PersonaBody b = bodies().embody(h.getLevel(), p).orElseThrow(() -> new AssertionError("não materializou"));
            out.add((CivilianBody) b);
        }
        return out;
    }

    @SuppressWarnings("removal")
    private static ServerPlayer watcher(GameTestHelper h, int x, int z) {
        ServerPlayer pl = h.makeMockServerPlayerInLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(x, FLOOR, z)));
        pl.moveTo(at.x, at.y, at.z);
        return pl;
    }

    private static void cleanup(GameTestHelper h, Settlement s, List<Persona> ps, ServerPlayer pl) {
        GroupMusic.reset();
        OgreLife.reset();
        for (Persona p : ps) {
            bodies().body(p.id()).ifPresent(Entity::discard);
            sim().killPersona(p, 0);
            sim().personas().remove(p.id());
        }
        sim().abandonSettlement(s);
        if (pl != null) h.getLevel().removePlayerImmediately(pl, Entity.RemovalReason.DISCARDED);
    }

    // ------------------------------------------------------------------ música

    /**
     * Festa: o servidor escolhe uma só música, os músicos ficam com faixas diferentes, os outros dançam e batem palma;
     * um segundo evento no mesmo lugar é recusado; com o Immersive Melodies, o instrumento emprestado não vira item no
     * chão e volta no fim (a mão fica como estava).
     */
    @GameTest(template = "empty", timeoutTicks = 900, batch = "culture_party")
    public static void partyHasOneSongDancersAndNoDoubleEvent(GameTestHelper h) {
        h.getLevel().setDayTime(13500);
        GroupMusic.reset();
        Settlement s = village(h, 4, 4, 8);
        List<Persona> ps = people(h, s, GOBLIN, "trader", 4, 1, 1);
        ServerPlayer pl = watcher(h, 0, 0);
        List<CivilianBody> bs = embody(h, ps);
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4)));
        UUID id = GroupMusic.start(h.getLevel(), c, MusicMood.HAPPY, bs, 600, "teste", s.id()).orElseThrow(() -> new AssertionError("não começou"));
        h.assertTrue(GroupMusic.start(h.getLevel(), c.add(10, 0, 0), MusicMood.HAPPY, bs, 600, "teste 2", s.id()).isEmpty(),
                "segundo evento a 10 blocos foi aceito (áudio duplicado)");
        var ev = GroupMusic.events().iterator().next();
        long musicians = ev.roles().values().stream().filter(r -> r == Band.Role.MUSICIAN).count();
        h.assertTrue(musicians == 2, "4 pessoas, esperava 2 músicos: " + ev.roles());
        if (ImmersiveMelodiesCompat.present()) {
            long lent = bs.stream().filter(b -> ImmersiveMelodiesCompat.borrowed(b.getItemBySlot(EquipmentSlot.MAINHAND))).count();
            h.assertTrue(lent >= 1 && lent <= 2, "com Immersive Melodies, instrumentos emprestados: " + lent);
            // Clique do jogador faz o mob largar o instrumento: o item emprestado não pode aparecer no mundo.
            CivilianBody player = bs.stream().filter(b -> ImmersiveMelodiesCompat.borrowed(b.getMainHandItem())).findFirst().orElseThrow();
            ItemEntity dropped = new ItemEntity(h.getLevel(), c.x, c.y + 1, c.z, player.getMainHandItem().copy());
            h.assertFalse(h.getLevel().addFreshEntity(dropped), "instrumento emprestado virou item no chão");
        }
        boolean[] dance = {false}, clap = {false}, play = {false};
        h.onEachTick(() -> {
            for (CivilianBody b : bs) {
                if (b.hands() == CivilianBody.HANDS_DANCE) dance[0] = true;
                if (b.hands() == CivilianBody.HANDS_CLAP) clap[0] = true;
                if (b.hands() == CivilianBody.HANDS_PLAY) play[0] = true;
            }
        });
        h.runAfterDelay(500, () -> {
            h.assertTrue(play[0], "ninguém tocou: " + GroupMusic.status());
            h.assertTrue(dance[0] || clap[0], "ninguém dançou nem bateu palma");
            GroupMusic.stop(id);
            for (CivilianBody b : bs) h.assertFalse(ImmersiveMelodiesCompat.borrowed(b.getMainHandItem()), "instrumento não foi devolvido");
            cleanup(h, s, ps, pl);
            h.succeed();
        });
    }

    /** Funeral: um músico só, e ninguém dança, bate palma ou ri. */
    @GameTest(template = "empty", timeoutTicks = 700, batch = "culture_funeral")
    public static void funeralIsQuiet(GameTestHelper h) {
        h.getLevel().setDayTime(13500);
        GroupMusic.reset();
        Settlement s = village(h, 4, 4, 8);
        List<Persona> ps = people(h, s, GOBLIN, "trader", 4, 1, 1);
        ServerPlayer pl = watcher(h, 0, 0);
        List<CivilianBody> bs = embody(h, ps);
        Vec3 grave = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4)));
        GroupMusic.start(h.getLevel(), grave, MusicMood.SAD, bs, 600, "funeral de teste", s.id()).orElseThrow();
        var ev = GroupMusic.events().iterator().next();
        h.assertTrue(ev.roles().values().stream().filter(r -> r == Band.Role.MUSICIAN).count() == 1, "funeral com mais de um músico");
        if (ImmersiveMelodiesCompat.present())
            h.assertTrue(MusicMood.SAD.songs().contains(ev.melody()), "música do funeral não é triste: " + ev.melody());
        boolean[] party = {false};
        h.onEachTick(() -> {
            for (CivilianBody b : bs) if (b.hands() == CivilianBody.HANDS_DANCE || b.hands() == CivilianBody.HANDS_CLAP || b.hands() == CivilianBody.HANDS_LAUGH) party[0] = true;
        });
        h.runAfterDelay(500, () -> {
            h.assertFalse(party[0], "alguém dançou, bateu palma ou riu no funeral");
            cleanup(h, s, ps, pl);
            h.succeed();
        });
    }

    // ------------------------------------------------------------------ ogros

    /**
     * Caça: três ogros sem tarefa saem juntos, cercam e caçam vacas selvagens; a carne vai para o estoque; o lobo
     * domesticado e a vaca com nome nunca são atacados; sobram vacas (limite do dia e "nunca o último").
     */
    @GameTest(template = "arena", timeoutTicks = 3600, batch = "culture_hunt")
    public static void ogresHuntTogetherAndSparePetsAndTheLastOnes(GameTestHelper h) {
        h.getLevel().setDayTime(6000); // meio do dia: trabalho
        OgreLife.reset();
        Settlement s = village(h, 6, 6, 6);
        List<Persona> ps = people(h, s, OGRE, "hauler", 3, 3, 3);
        ServerPlayer pl = watcher(h, 1, 1);
        // Dono do lobo: outro jogador de mentira, longe de tudo (sem cama).
        Wolf wolf = h.spawn(EntityType.WOLF, new BlockPos(20, FLOOR, 20));
        wolf.tame(pl);
        Cow named = h.spawn(EntityType.COW, new BlockPos(18, FLOOR, 24));
        named.setCustomName(Component.literal("Mimosa"));
        List<Cow> cows = new ArrayList<>();
        for (int i = 0; i < 6; i++) cows.add(h.spawn(EntityType.COW, new BlockPos(16 + (i % 3) * 3, FLOOR, 16 + (i / 3) * 3)));
        List<CivilianBody> bs = embody(h, ps);
        int beefBefore = s.stockpile().count(Key.of("minecraft", "beef"));
        boolean[] wolfHurt = {false};
        h.onEachTick(() -> { if (wolf.getHealth() < wolf.getMaxHealth() || !wolf.isAlive()) wolfHurt[0] = true; });
        h.succeedWhen(() -> {
            long alive = cows.stream().filter(Entity::isAlive).count();
            h.assertTrue(alive <= 4, "nenhuma caçada ainda: " + OgreLife.culture(sim(), s, h.getLevel().getGameTime()));
            h.assertTrue(s.stockpile().count(Key.of("minecraft", "beef")) > beefBefore, "a carne não foi para o estoque");
            h.assertTrue(alive >= 3, "caçaram demais: sobraram " + alive);
            h.assertFalse(wolfHurt[0], "o lobo domesticado foi atacado");
            h.assertTrue(named.isAlive() && named.getHealth() == named.getMaxHealth(), "a vaca com nome foi atacada");
            for (CivilianBody b : bs) h.assertFalse(b.isThreat(wolf), "ogro considera o lobo domesticado ameaça");
            h.assertTrue(OgreLife.book().orElseThrow().killsToday(s.id(), SimTime.day(h.getLevel().getGameTime())) <= 2, "passou do limite do dia");
            cleanup(h, s, ps, pl);
            wolf.discard();
            named.discard();
            cows.forEach(Entity::discard);
        });
    }

    /** Banquete: com comida para todos, começa com tambor (música FEAST), gasta a comida e não repete no mesmo dia. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "culture_feast")
    public static void feastNeedsFoodPlaysAndDoesNotRepeat(GameTestHelper h) {
        h.getLevel().setDayTime(13500);
        GroupMusic.reset();
        OgreLife.reset();
        Settlement s = village(h, 4, 4, 8);
        List<Persona> ps = people(h, s, OGRE, "hauler", 3, 1, 1);
        ServerPlayer pl = watcher(h, 0, 0);
        List<CivilianBody> bs = embody(h, ps);
        long now = h.getLevel().getGameTime();
        h.assertTrue(OgreLife.tryFeast(h.getLevel(), sim(), s, now, true).isPresent(), "banquete sem comida");
        s.stockpile().add(Key.of("minecraft", "beef"), 10);
        Optional<String> why = OgreLife.tryFeast(h.getLevel(), sim(), s, now, false);
        h.assertTrue(why.isEmpty(), "banquete não começou: " + why.orElse(""));
        h.assertTrue(GroupMusic.ofSettlement(s.id()).map(e -> e.mood() == MusicMood.FEAST).orElse(false), "sem música de banquete");
        h.assertTrue(s.stockpile().count(Key.of("minecraft", "beef")) == 4, "gastou errado: " + s.stockpile().count(Key.of("minecraft", "beef")));
        GroupMusic.reset();
        h.assertTrue(OgreLife.tryFeast(h.getLevel(), sim(), s, now, false).isPresent(), "dois banquetes no mesmo dia");
        cleanup(h, s, ps, pl);
        bs.forEach(Entity::discard);
        h.succeed();
    }

    /** O gato: sem morte real, o ogro não fala nada do gato; depois que o gato do jogador morre ali, fala uma vez. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "culture_cat")
    public static void catTalkOnlyAfterARealDeath(GameTestHelper h) {
        OgreLife.reset();
        Settlement s = village(h, 4, 4, 8);
        List<Persona> ps = people(h, s, OGRE, "hauler", 1, 2, 2);
        ServerPlayer pl = watcher(h, 0, 0);
        CivilianBody ogre = embody(h, ps).get(0);
        h.assertFalse(OgreLife.onTalk(pl, ogre), "falou do gato sem o gato ter morrido");
        Cat cat = h.spawn(EntityType.CAT, new BlockPos(6, FLOOR, 6));
        cat.tame(pl);
        cat.setCustomName(Component.literal("Mingau"));
        h.runAfterDelay(5, () -> cat.hurt(h.getLevel().damageSources().fellOutOfWorld(), 1000));
        h.runAfterDelay(20, () -> {
            h.assertTrue(OgreLife.untold(pl.getUUID(), s.id()).isPresent(), "a morte real do gato não foi guardada");
            h.assertTrue(OgreLife.onTalk(pl, ogre), "o ogro não contou do gato");
        });
        h.runAfterDelay(400, () -> {
            h.assertTrue(OgreLife.untold(pl.getUUID(), s.id()).isEmpty(), "ainda não contado");
            h.assertFalse(OgreLife.onTalk(pl, ogre), "contou duas vezes");
            String r = OgreLife.whiskers(pl, true);
            h.assertTrue(pl.getInventory().countItem(Items.STRING) == 2, "não ganhou os bigodes: " + r);
            cleanup(h, s, ps, pl);
            h.succeed();
        });
    }
}
