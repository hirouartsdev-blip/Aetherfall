package dev.aetherfall.lwe.economy;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.caravan.Caravan;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Depósito e caravana dentro do jogo, com corpos de verdade. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EconomyGameTests {
    private static final Key GUILD = Key.lwe("merchant_guild");
    private static final Key BREAD = new Key("minecraft", "bread"), IRON = new Key("minecraft", "iron_ingot"),
            COBBLE = new Key("minecraft", "cobblestone");
    private static final int FLOOR = 2;

    private EconomyGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    private static Settlement settlement(GameTestHelper h, String name, BlockPos at, int radius) {
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(at));
        Settlement s = new Settlement(UUID.randomUUID(), name, Optional.of(GUILD), DimensionKeys.location(h.getLevel(), c),
                radius, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        return s;
    }

    private static Persona resident(GameTestHelper h, Settlement s, String job, BlockPos at) {
        Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(at));
        Persona p = sim().createPersona(job, Key.lwe("villager"), s.faction(), DimensionKeys.location(h.getLevel(), pos),
                h.getLevel().getGameTime()).orElseThrow();
        if (!sim().assignProfession(p, Key.lwe(job))) throw new AssertionError("profissão recusada: " + job);
        sim().moveIn(s, p);
        return p;
    }

    private static void cleanup(GameTestHelper h, List<Persona> people, List<Settlement> places, ServerPlayer player) {
        for (Persona p : people) {
            bodies().body(p.id()).ifPresent(Entity::discard);
            sim().killPersona(p, 0);
            sim().personas().remove(p.id());
        }
        for (Settlement s : places) sim().abandonSettlement(s);
        if (player != null) h.getLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
    }

    /**
     * Um baú vazio dentro de uma casa da vila é o depósito: deixar pão aumenta o estoque e quem viu fica grato;
     * levar ferro na frente do guarda faz ele avisar; levar de novo faz os guardas atacarem o ladrão.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "economia_deposito")
    @SuppressWarnings("removal")
    public static void depotGiftAndTheft(GameTestHelper h) {
        h.getLevel().setDayTime(6000);
        WorldSim sim = sim();
        Settlement s = settlement(h, "Vila do Baú", new BlockPos(4, FLOOR, 4), 16);
        BlockPos chest = new BlockPos(2, FLOOR, 2);
        h.setBlock(chest, Blocks.CHEST);
        BlockPos o = h.absolutePos(new BlockPos(0, FLOOR, 0));
        s.buildings().add(new Building(UUID.randomUUID(), Key.lwe("test_hut"), o.getX(), o.getY(), o.getZ(), 0, 6, 6, 10, 10,
                Map.of(), Map.of(), Building.Stage.DONE, 0, 10, ""));
        sim.stockIn(s, IRON, 30, StockReason.ADMIN, 0);
        Persona baker = resident(h, s, "farmer", new BlockPos(5, FLOOR, 2));
        Persona guard = resident(h, s, "guard", new BlockPos(5, FLOOR, 5));
        CivilianBody bakerBody = (CivilianBody) bodies().embody(h.getLevel(), baker).orElseThrow();
        CivilianBody guardBody = (CivilianBody) bodies().embody(h.getLevel(), guard).orElseThrow();
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, FLOOR, 2)));
        player.moveTo(at.x, at.y, at.z);
        h.assertTrue(Depot.settlementAt(sim, h.getLevel(), h.absolutePos(chest)).isPresent(), "o baú da casa é o depósito");
        long now = h.getLevel().getGameTime();

        // Doação: 20 pães.
        Depot.Session gift = new Depot.Session(player, h.getLevel(), h.absolutePos(chest), s, sim);
        gift.box.setItem(53, new ItemStack(Items.BREAD, 20));
        gift.box.setChanged();
        h.assertTrue(s.stockpile().count(BREAD) == 20, "o pão entrou no estoque: " + s.stockpile().count(BREAD));
        gift.close();
        h.assertTrue(baker.mind().opinionOf(Subject.player(player.getUUID()), baker.personality(), now).gratitude() > 0,
                "o padeiro viu e ficou grato");

        // Roubo pequeno: o guarda avisa (não ataca).
        Depot.Session theft = new Depot.Session(player, h.getLevel(), h.absolutePos(chest), s, sim);
        int slot = -1;
        for (int i = 0; i < 54; i++) if (theft.box.getItem(i).is(Items.IRON_INGOT)) slot = i;
        h.assertTrue(slot >= 0, "o ferro aparece no depósito");
        theft.box.removeItem(slot, 2);
        h.assertTrue(s.stockpile().count(IRON) == 28, "levou 2 ferros: " + s.stockpile().count(IRON));
        theft.close();
        h.assertTrue(guardBody.getTarget() == null, "roubo pequeno: o guarda só avisa");
        h.assertTrue(guard.mind().opinionOf(Subject.player(player.getUUID()), guard.personality(), now).resentment() > 0,
                "o guarda viu o roubo");

        // De novo depois do aviso: os guardas vão atrás.
        Depot.Session again = new Depot.Session(player, h.getLevel(), h.absolutePos(chest), s, sim);
        for (int i = 0; i < 54; i++) if (again.box.getItem(i).is(Items.IRON_INGOT)) { again.box.removeItem(i, 1); break; }
        again.close();
        h.assertTrue(guardBody.getTarget() == player, "roubou de novo depois do aviso: o guarda ataca");
        guardBody.dropTarget();
        cleanup(h, List.of(baker, guard), List.of(s), player);
        bakerBody.discard();
        h.succeed();
    }

    /** Caravana com corpo: o carroceiro anda pela estrada até a outra vila com um burro de carga na guia. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "economia_caravana")
    @SuppressWarnings("removal")
    public static void caravanWalksWithAPackAnimal(GameTestHelper h) {
        h.getLevel().setDayTime(6000);
        WorldSim sim = sim();
        Settlement quarry = settlement(h, "Pedreira de teste", new BlockPos(2, FLOOR, 2), 8);
        Settlement town = settlement(h, "Vila de teste", new BlockPos(2, FLOOR, 44), 8);
        quarry.setTier(SettlementTier.HAMLET);
        town.setTier(SettlementTier.VILLAGE);
        sim.stockIn(quarry, COBBLE, 300, StockReason.ADMIN, 0);
        sim.stockIn(quarry, BREAD, 100, StockReason.ADMIN, 0);
        sim.stockIn(town, BREAD, 100, StockReason.ADMIN, 0);
        List<Persona> people = new ArrayList<>();
        people.add(resident(h, quarry, "farmer", new BlockPos(2, FLOOR, 2)));
        people.add(resident(h, town, "farmer", new BlockPos(2, FLOOR, 44)));
        ServerPlayer watcher = h.makeMockServerPlayerInLevel();
        Vec3 w = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(6, FLOOR, 20)));
        watcher.moveTo(w.x, w.y, w.z);
        long t0 = h.getLevel().getGameTime();
        Caravan c = sim.caravans().send(quarry, town, t0).orElseThrow(() -> new AssertionError("a caravana não saiu"));
        Persona driver = sim.personas().get(c.driver().orElseThrow()).orElseThrow();
        CivilianBody body = (CivilianBody) bodies().embody(h.getLevel(), driver).orElseThrow();
        double start = body.position().distanceTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, FLOOR, 44))));
        h.succeedWhen(() -> {
            sim.caravans().advance(h.getLevel().getGameTime());
            var donkeys = h.getLevel().getEntitiesOfClass(Donkey.class, new AABB(body.blockPosition()).inflate(16),
                    d -> d.getTags().contains(CaravanWagon.TAG));
            h.assertTrue(!donkeys.isEmpty(), "o burro de carga não apareceu");
            h.assertTrue(donkeys.get(0).isLeashed(), "o burro está na guia do carroceiro");
            double now = body.position().distanceTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, FLOOR, 44))));
            h.assertTrue(now < start - 6, "o carroceiro não andou: " + now + " (começou a " + start + ")");
            for (Donkey d : donkeys) d.discard();
            sim.caravans().book().remove(c);
            body.discard();
            cleanup(h, people, List.of(quarry, town), watcher);
        });
    }
}
