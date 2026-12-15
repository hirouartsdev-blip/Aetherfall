package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Closeness;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Episode;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.request.Request;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Conversa, pedidos e crônica dentro de um servidor de verdade (jogador falso). */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TalkGameTests {
    private static final Key VILLAGER = Key.lwe("villager");
    private static final Key LEAGUE = Key.lwe("villager_league");
    private static final int FLOOR = 2;

    private TalkGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    private static Key faction() {
        // Facção Villager do datapack; se o nome mudar, usa a primeira que aceita Villagers.
        return sim().definitions().allFactions().stream().filter(f -> f.accepts(VILLAGER)).map(f -> f.id()).findFirst()
                .orElse(LEAGUE);
    }

    private static Settlement village(GameTestHelper h, String name) {
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4)));
        Settlement s = new Settlement(UUID.randomUUID(), name, Optional.of(faction()), DimensionKeys.location(h.getLevel(), c),
                12, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        return s;
    }

    private static Persona resident(GameTestHelper h, Settlement s, String name, String profession) {
        Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, FLOOR, 3)));
        Persona p = sim().createPersona(name, VILLAGER, s.faction(), DimensionKeys.location(h.getLevel(), pos),
                h.getLevel().getGameTime()).orElseThrow();
        sim().assignProfession(p, Key.lwe(profession));
        sim().moveIn(s, p);
        return p;
    }

    @SuppressWarnings("removal")
    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer pl = h.makeMockServerPlayerInLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, FLOOR, 5)));
        pl.moveTo(at.x, at.y, at.z);
        return pl;
    }

    private static void cleanup(GameTestHelper h, ServerPlayer pl, Settlement s, Persona... ps) {
        for (Persona p : ps) {
            bodies().body(p.id()).ifPresent(Entity::discard);
            sim().killPersona(p, 0);
            sim().personas().remove(p.id());
        }
        for (Request r : List.copyOf(sim().requests().book().all())) {
            if (r.settlement().equals(s.id()) && r.state().active()) r.player().ifPresent(x -> sim().requests().giveUp(r, x, 0));
        }
        sim().abandonSettlement(s);
        h.getLevel().removePlayerImmediately(pl, Entity.RemovalReason.DISCARDED);
    }

    /** Vila com fome pede comida; o jogador aceita, entrega pão conversando e recebe esmeraldas; o NPC fica grato. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "talk")
    public static void foodRequestRoundTrip(GameTestHelper h) {
        Settlement s = village(h, "Vila do Teste A");
        Persona cook = resident(h, s, "Cozinheira Ana", "cook");
        Persona other = resident(h, s, "Beto", "farmer");
        ServerPlayer pl = player(h);
        try {
            food(h, s, cook, other, pl);
        } catch (RuntimeException e) {
            cleanup(h, pl, s, cook, other);
            throw e;
        }
    }

    private static void food(GameTestHelper h, Settlement s, Persona cook, Persona other, ServerPlayer pl) {
        long now = h.getLevel().getGameTime();
        sim().stockIn(s, Talk.EMERALD, 5, StockReason.ADMIN, now);
        sim().chronicle().record(NewsKind.BUILT, s.id(), "Uma nova casa ficou pronta em Vila do Teste A.", now);
        sim().requests().review(s, now);
        Request r = sim().requests().book().activeIn(s.id()).stream().findFirst()
                .orElseThrow(() -> new AssertionError("sem comida e sem pedido"));
        h.assertTrue(r.kind() == Request.Kind.FOOD, "pedido de comida: " + r);
        PersonaBody body = bodies().embody(h.getLevel(), sim().personas().get(r.giver()).orElseThrow())
                .orElseThrow(() -> new AssertionError("não materializou"));

        // Primeira conversa: cumprimenta, oferece o pedido e conta a notícia.
        h.assertTrue(Talk.interact(pl, body, InteractionHand.MAIN_HAND), "conversou");
        h.assertTrue(sim().chronicle().book().toldTo(pl.getUUID(), sim().chronicle().book().about(s.id()).get(0).id()),
                "contou a notícia da vila");
        Persona giver = sim().personas().get(r.giver()).orElseThrow();
        h.assertTrue(giver.mind().opinionOf(Subject.player(pl.getUUID()), giver.personality(), now + 1).familiarity() > 0,
                "agora conhece o jogador");

        h.assertTrue(sim().requests().accept(r, pl.getUUID(), now).isEmpty(), "aceitou");
        pl.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 64));
        h.runAfterDelay(Talk.CLICK_GAP + 1, () -> {
          try {
            Talk.interact(pl, body, InteractionHand.MAIN_HAND);
            h.assertTrue(r.state() == Request.State.DONE, "pedido cumprido: " + r);
            h.assertTrue(pl.getInventory().countItem(Items.EMERALD) > 0, "recebeu esmeraldas");
            h.assertTrue(pl.getMainHandItem().getCount() == 64 - r.amount(), "deu só o que faltava");
            h.assertTrue(s.stockpile().count(new Key("minecraft", "bread")) >= r.amount(), "o pão foi para o estoque");
            long t = h.getLevel().getGameTime();
            var o = giver.mind().opinionOf(Subject.player(pl.getUUID()), giver.personality(), t + 2);
            h.assertTrue(o.gratitude() > 0.1f, "ficou grato: " + o);
            h.assertTrue(Talk.Mood.of(o) == Talk.Mood.FRIEND, "agora é amigo: " + o);
          } finally {
            cleanup(h, pl, s, cook, other);
          }
            h.succeed();
        });
    }

    /** Zumbis rondando viram pedido; matar conta; quem tem rancor não conversa. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "talk")
    public static void monstersBecomeRequestAndKillsCount(GameTestHelper h) {
        Settlement s = village(h, "Vila do Teste B");
        Persona guard = resident(h, s, "Guarda Caio", "guard");
        Persona other = resident(h, s, "Dora", "farmer");
        ServerPlayer pl = player(h);
        ServerPlayer enemy = player(h);
        try {
            monsters(h, s, guard, pl, enemy);
        } finally {
            h.getLevel().removePlayerImmediately(enemy, Entity.RemovalReason.DISCARDED);
            cleanup(h, pl, s, guard, other);
        }
        h.succeed();
    }

    private static void monsters(GameTestHelper h, Settlement s, Persona guard, ServerPlayer pl, ServerPlayer enemy) {
        Zombie z1 = h.spawn(EntityType.ZOMBIE, new BlockPos(1, FLOOR, 7));
        Zombie z2 = h.spawn(EntityType.ZOMBIE, new BlockPos(7, FLOOR, 1));
        long now = h.getLevel().getGameTime();
        Requests.watch(sim(), h.getLevel(), s, now);
        h.assertTrue(sim().requests().book().activeIn(s.id()).isEmpty(), "uma olhada só não basta");
        Requests.watch(sim(), h.getLevel(), s, now + 100);
        Request r = sim().requests().book().activeIn(s.id()).stream().filter(x -> x.kind() == Request.Kind.SLAY).findFirst()
                .orElseThrow(() -> new AssertionError("os zumbis não viraram pedido"));
        h.assertTrue(r.amount() == 2 && r.item().orElseThrow().path().equals("zombie"), "2 zumbis: " + r);
        sim().requests().accept(r, pl.getUUID(), now);
        z1.hurt(pl.damageSources().playerAttack(pl), 1000);
        z2.hurt(pl.damageSources().playerAttack(pl), 1000);
        h.assertTrue(sim().requests().ready(r), "abates contados: " + r.progress());

        // Outro jogador com rancor: o guarda não conversa.
        sim().remember(guard, Episode.witnessed(Deed.ATTACKED_ME, Subject.player(enemy.getUUID()), Closeness.SELF, now,
                guard.location(), 1.5f), now);
        var o = guard.mind().opinionOf(Subject.player(enemy.getUUID()), guard.personality(), now + 1);
        h.assertTrue(Talk.Mood.of(o) == Talk.Mood.HOSTILE, "rancor: " + o);
        PersonaBody body = bodies().embody(h.getLevel(), guard).orElseThrow();
        Talk.interact(enemy, body, InteractionHand.MAIN_HAND);
        h.assertTrue(r.state() == Request.State.ACCEPTED, "quem tem rancor não mexe no pedido de outro");
        Talk.interact(pl, body, InteractionHand.MAIN_HAND);
        h.assertTrue(r.state() == Request.State.DONE, "recebeu ao conversar");
    }

    /** O livro da crônica tem a história da vila. */
    @GameTest(template = "empty", batch = "talk")
    public static void chronicleBookHasTheHistory(GameTestHelper h) {
        Settlement s = village(h, "Vila do Teste C");
        long now = h.getLevel().getGameTime();
        for (int i = 0; i < 12; i++) sim().chronicle().record(NewsKind.BUILT, s.id(), "Acontecimento número " + i + " em Vila do Teste C.", now);
        ItemStack book = ChronicleBook.book(sim(), s, "Escriba", now);
        var content = book.get(DataComponents.WRITTEN_BOOK_CONTENT);
        h.assertTrue(content != null && content.pages().size() >= 3, "livro com várias páginas");
        String all = content.pages().stream().map(p -> p.raw().getString()).reduce("", String::concat);
        h.assertTrue(all.contains("número 0") && all.contains("número 11"), "tem tudo: " + all);
        h.assertTrue(content.title().raw().startsWith("Crônica de"), "título");
        sim().abandonSettlement(s);
        h.succeed();
    }
}
