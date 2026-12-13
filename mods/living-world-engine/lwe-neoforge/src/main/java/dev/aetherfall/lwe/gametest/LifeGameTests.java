package dev.aetherfall.lwe.gametest;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.LweEntities;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Fase 3 (E5): corpos de espécie com IA de rotina, dentro de um servidor real.
 * Cada teste cria sua própria Persona e seu assentamento e limpa tudo no fim.
 */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LifeGameTests {
    private static final Key GOBLIN = Key.lwe("goblin");
    private static final Key OGRE = Key.lwe("ogre");
    private static final Key CLAN = Key.lwe("mossfang_clan");
    private static final Key BREAD = new Key("minecraft", "bread");
    /** No modelo "empty" o piso de pedra fica na camada 1: quem fica de pé está na camada 2. */
    private static final int FLOOR = 2;

    private LifeGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow(() -> new IllegalStateException("simulação não iniciou"));
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    private static Settlement camp(GameTestHelper h) {
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4)));
        Settlement s = new Settlement(UUID.randomUUID(), "Teste", Optional.of(CLAN), DimensionKeys.location(h.getLevel(), c),
                8, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        return s;
    }

    private static Persona resident(GameTestHelper h, Settlement s, Key species, Key profession, BlockPos at) {
        Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(at));
        Persona p = sim().createPersona("t", species, Optional.of(CLAN), DimensionKeys.location(h.getLevel(), pos),
                h.getLevel().getGameTime()).orElseThrow();
        if (!sim().assignProfession(p, profession)) throw new AssertionError("profissão recusada: " + profession);
        sim().moveIn(s, p);
        return p;
    }

    /**
     * Um jogador simulado perto da área. Sem ele, o gerenciador desmaterializa os corpos na
     * varredura seguinte (corpos só existem perto de jogadores) e o teste olharia um corpo removido.
     */
    @SuppressWarnings("removal")   // ainda é a forma suportada em 1.21.1 de pôr um jogador falso no nível
    private static ServerPlayer observer(GameTestHelper h) {
        ServerPlayer pl = h.makeMockServerPlayerInLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(0, FLOOR, 0)));
        pl.moveTo(at.x, at.y, at.z);
        return pl;
    }

    private static void leave(GameTestHelper h, ServerPlayer pl) {
        h.getLevel().removePlayerImmediately(pl, Entity.RemovalReason.DISCARDED);
    }

    private static CivilianBody embody(GameTestHelper h, Persona p) {
        PersonaBody b = bodies().embody(h.getLevel(), p).orElseThrow(() -> new AssertionError("não materializou"));
        if (!(b instanceof CivilianBody c)) throw new AssertionError("o corpo deveria ser de espécie, veio " + b.getType());
        return c;
    }

    private static void cleanup(Settlement s, Persona... ps) {
        for (Persona p : ps) {
            bodies().body(p.id()).ifPresent(Entity::discard);
            sim().killPersona(p, 0);
            sim().personas().remove(p.id());
        }
        sim().abandonSettlement(s);
    }

    /** Cada espécie ganha a sua entidade (definida no JSON da espécie). */
    /** As construções aprovadas viram lista de materiais, com receitas a partir do que se coleta. */
    @GameTest(template = "empty")
    public static void buildingsBecomeMaterialLists(GameTestHelper h) {
        var bp = sim().blueprints();
        var house = bp.plan(Key.lwe("plains_small_house")).orElseThrow(() -> new AssertionError("casa pequena não carregou"));
        h.assertTrue(house.buildable(), "casa pequena construível, faltam " + house.missing());
        h.assertTrue(house.beds() >= 1, "tem cama: " + house.beds());
        h.assertTrue(house.materials().getOrDefault(new Key("minecraft", "cobblestone"), 0) > 10, "leva pedregulho: " + house.materials());
        h.assertFalse(house.materials().containsKey(new Key("minecraft", "jigsaw")), "bloco de encaixe não vira material");
        Key planks = new Key("minecraft", "oak_planks");
        h.assertTrue(bp.recipes().stream().anyMatch(r -> r.output().equals(planks)
                && r.inputs().stream().anyMatch(i -> i.options().contains(new Key("minecraft", "oak_log")))), "tábua vem de tronco");
        h.assertTrue(bp.plans().size() >= 14, "as 14 construções aprovadas carregaram: " + bp.plans().size());
        h.succeed();
    }

    /** O levantamento da região acha as árvores e os animais em volta, só com chunks carregados. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void surveyFindsTreesAndAnimals(GameTestHelper h) {
        for (int x = 1; x <= 7; x++) for (int z = 1; z <= 4; z++) for (int y = FLOOR; y <= FLOOR + 2; y++)
            h.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.OAK_LOG);
        h.spawn(EntityType.COW, new BlockPos(4, FLOOR, 7));
        Settlement s = camp(h);
        LweServer.get().flatMap(LweServer::surveyor).orElseThrow().requestNow(s);
        h.succeedWhen(() -> {
            h.assertTrue(s.survey().done(), "levantamento ainda não terminou");
            h.assertTrue(s.survey().resource(Key.lwe("oak_wood")) > 0, "achou carvalho: " + s.survey().resources());
            h.assertTrue(s.survey().animal(new Key("minecraft", "cow")) >= 1, "achou a vaca: " + s.survey().animals());
            h.assertTrue(s.survey().resource(Key.lwe("spruce_wood")) == 0, "não inventou pinheiro");
            sim().abandonSettlement(s);
        });
    }

    /** O livro de comida veio dos dados e das receitas do próprio jogo. */
    @GameTest(template = "empty")
    public static void foodBookComesFromDataAndGameRecipes(GameTestHelper h) {
        var book = sim().foodBook();
        Key bread = new Key("minecraft", "bread"), wheat = new Key("minecraft", "wheat");
        h.assertTrue(book.crop(wheat).isPresent(), "lavoura de trigo carregada");
        h.assertTrue(book.animal(new Key("minecraft", "cow")).isPresent(), "vacas carregadas");
        h.assertTrue(book.recipes().stream().anyMatch(r -> r.output().equals(bread) && r.station().path().equals("crafting_table")
                && r.inputs().stream().anyMatch(i -> i.options().contains(wheat) && i.count() == 3)), "pão = 3 trigos na bancada");
        h.assertTrue(book.recipes().stream().anyMatch(r -> r.output().path().equals("cooked_beef") && r.station().path().equals("campfire")),
                "carne assada na fogueira");
        h.assertFalse(book.recipes().stream().anyMatch(r -> r.output().path().equals("cake")), "bolo fica de fora (ninguém produz leite nem açúcar)");
        boolean fd = net.neoforged.fml.ModList.get().isLoaded("farmersdelight");
        h.assertTrue(book.crop(new Key("farmersdelight", "tomatoes")).isPresent() == fd, "tomate só com o Farmer's Delight");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void speciesGetTheirOwnBodies(GameTestHelper h) {
        Settlement s = camp(h);
        Persona g = resident(h, s, GOBLIN, Key.lwe("trader"), new BlockPos(2, FLOOR, 2));
        Persona o = resident(h, s, OGRE, Key.lwe("warrior"), new BlockPos(6, FLOOR, 6));
        CivilianBody gb = embody(h, g), ob = embody(h, o);
        h.assertTrue(gb.getType() == LweEntities.GOBLIN.get(), "Goblin com corpo errado");
        h.assertTrue(ob.getType() == LweEntities.OGRE.get(), "Ogro com corpo errado");
        h.assertTrue(ob.isFighter() && !gb.isFighter(), "só o guerreiro anda armado");
        cleanup(s, g, o);
        h.succeed();
    }

    /** Com fome e comida no estoque, o corpo come de verdade (e a simulação abstrata não come por ele). */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void hungryBodyEatsFromTheStockpile(GameTestHelper h) {
        h.getLevel().setDayTime(6000);
        Settlement s = camp(h);
        s.stockpile().add(BREAD, 5);
        Persona p = resident(h, s, GOBLIN, Key.lwe("trader"), new BlockPos(4, FLOOR, 4));
        p.needs().setHunger(0.8f);
        ServerPlayer watcher = observer(h);
        CivilianBody body = embody(h, p);
        h.succeedWhen(() -> {
            h.assertTrue(!body.isRemoved(), "o corpo foi desmaterializado: " + body.getRemovalReason() + " vivo=" + body.isAlive() + " dano=" + body.getLastDamageSource() + (body.getLastDamageSource() == null ? "" : " " + body.getLastDamageSource().getMsgId()) + " jogador=" + watcher.position() + " corpo=" + body.position());
            h.assertTrue(s.stockpile().count(BREAD) < 5, "não comeu do estoque");
            h.assertTrue(p.needs().hunger() < 0.8f, "a fome não baixou");
            h.assertTrue(body.activity().orElse(null) == Activity.EAT, "a atividade mostrada não é comer");
            cleanup(s, p);
            leave(h, watcher);
        });
    }

    /** Quem não anda armado foge de um monstro por perto. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void unarmedGoblinFleesFromAMonster(GameTestHelper h) {
        h.getLevel().setDayTime(6000);
        Settlement s = camp(h);
        Persona p = resident(h, s, GOBLIN, Key.lwe("trader"), new BlockPos(3, FLOOR, 3));
        ServerPlayer watcher = observer(h);
        CivilianBody body = embody(h, p);
        Mob zombie = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(5, FLOOR, 5));   // husk: não queima no sol
        double start = body.distanceTo(zombie);
        h.succeedWhen(() -> {
            h.assertTrue(!body.isRemoved(), "o corpo foi desmaterializado: " + body.getRemovalReason() + " vivo=" + body.isAlive() + " dano=" + body.getLastDamageSource() + (body.getLastDamageSource() == null ? "" : " " + body.getLastDamageSource().getMsgId()) + " jogador=" + watcher.position() + " corpo=" + body.position());
            h.assertTrue(body.distanceTo(zombie) > start + 3, "o Goblin não fugiu (distância " + body.distanceTo(zombie) + ")");
            zombie.discard();
            cleanup(s, p);
            leave(h, watcher);
        });
    }

    /** O guerreiro enfrenta o monstro em vez de fugir. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void armedOgreAttacksAMonster(GameTestHelper h) {
        h.getLevel().setDayTime(6000);
        Settlement s = camp(h);
        Persona p = resident(h, s, OGRE, Key.lwe("warrior"), new BlockPos(2, FLOOR, 2));
        ServerPlayer watcher = observer(h);
        CivilianBody ogre = embody(h, p);
        Mob zombie = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(6, FLOOR, 6));   // husk: não queima no sol
        h.succeedWhen(() -> {
            h.assertTrue(!ogre.isRemoved(), "o corpo foi desmaterializado");
            h.assertTrue(zombie.getLastHurtByMob() == ogre, "o Ogro não atacou: alvo=" + net.tslat.smartbrainlib.util.BrainUtils.getMemory(ogre, net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET) + " dist=" + ogre.distanceTo(zombie) + " removido=" + ogre.getRemovalReason() + " vêHusk=" + java.util.Optional.ofNullable(net.tslat.smartbrainlib.util.BrainUtils.getMemory(ogre, net.minecraft.world.entity.ai.memory.MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES)).map(v -> v.contains(zombie)).orElse(null) + " ameaça=" + ogre.isThreat(zombie) + " lutador=" + ogre.isFighter() + " atividade=" + ogre.getBrain().getActiveNonCoreActivity());
            zombie.discard();
            cleanup(s, p);
            leave(h, watcher);
        });
    }
}
