package dev.aetherfall.lwe.talk;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.chronicle.ChronicleEntry;
import dev.aetherfall.lwe.sim.chronicle.ChronicleService;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.request.Request;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O livro "Crônica de &lt;vila&gt;": a história da vila escrita pelo escriba (o líder, um nobre ou um
 * mago, enquanto a vila não tem escriba próprio). Amigo da vila ganha; estranho paga 10 esmeraldas.
 * Também os comandos {@code /cronica} (jogador) e {@code /lwe cronica} (administrador).
 */
public final class ChronicleBook {
    /** Preço para quem não é amigo da vila (decisão do dono). */
    static final int PRICE = 10;
    /** Um livro por jogador por dia de jogo. */
    private static final Map<UUID, Long> lastBook = new HashMap<>();

    private ChronicleBook() {}

    static boolean isScribe(Settlement home, Persona p) {
        if (home.leader().filter(p.id()::equals).isPresent()) return true;
        return p.profession().map(k -> k.path().equals("noble") || k.path().equals("mage")).orElse(false);
    }

    static void offerIfScribe(WorldSim sim, ServerPlayer player, Persona p, Settlement home) {
        if (!isScribe(home, p) || sim.chronicle().book().about(home.id()).isEmpty()) return;
        Talk.say(player, p, Component.literal("Eu guardo a história de " + home.name() + ". Quer ler? ")
                .append(Talk.button("Pedir a Crônica", "/cronica livro", "Receber o livro com a história da vila")));
    }

    // ------------------------------------------------------------------ livro

    public static ItemStack book(WorldSim sim, Settlement s, String author, long now) {
        List<String> lines = new ArrayList<>();
        long founded = sim.chronicle().book().about(s.id()).stream().mapToLong(ChronicleEntry::tick).min().orElse(now);
        lines.add("§l" + s.name() + "§r\n" + s.tier().label() + "\n" + s.residents().size() + " moradores\n"
                + "Escrito por " + author + "\n\nHistória registrada desde o dia " + (SimTime.day(founded) + 1) + ".");
        List<ChronicleEntry> own = sim.chronicle().book().about(s.id());
        if (own.size() > 60) own = own.subList(own.size() - 60, own.size());
        for (ChronicleEntry e : own) lines.add("§7Dia " + (SimTime.day(e.tick()) + 1) + "§r\n" + e.text());
        List<ChronicleEntry> far = new ArrayList<>();
        for (Map.Entry<Long, Long> k : sim.chronicle().book().knownBy(s.id()).entrySet()) {
            sim.chronicle().book().entry(k.getKey()).filter(e -> e.settlement().filter(s.id()::equals).isEmpty()).ifPresent(far::add);
        }
        if (!far.isEmpty()) {
            if (far.size() > 15) far = far.subList(far.size() - 15, far.size());
            lines.add("§lNotícias de longe§r");
            for (ChronicleEntry e : far) lines.add("§7" + ChronicleService.ago(now - e.tick()) + "§r\n" + e.text());
        }
        List<Filterable<Component>> pages = new ArrayList<>();
        StringBuilder page = new StringBuilder();
        for (String l : lines) {
            if (page.length() > 0 && page.length() + l.length() > 220) {
                pages.add(Filterable.passThrough(Component.literal(page.toString())));
                page.setLength(0);
            }
            if (page.length() > 0) page.append("\n\n");
            page.append(l);
        }
        if (page.length() > 0) pages.add(Filterable.passThrough(Component.literal(page.toString())));
        if (pages.size() > 100) pages = pages.subList(0, 100);
        String title = "Crônica de " + s.name();
        if (title.length() > 32) title = title.substring(0, 32);
        ItemStack st = new ItemStack(Items.WRITTEN_BOOK);
        st.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), author, 0, pages, true));
        return st;
    }

    // ------------------------------------------------------------------ comandos

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("cronica").then(Commands.literal("livro").executes(ChronicleBook::giveBook)));
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2))
                .then(Commands.literal("cronica").executes(c -> list(c, null))
                        .then(Commands.argument("vila", StringArgumentType.greedyString())
                                .executes(c -> list(c, StringArgumentType.getString(c, "vila")))))
                .then(Commands.literal("pedidos").executes(ChronicleBook::listRequests)));
    }

    private static int giveBook(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return 0;
        long now = player.server.overworld().getGameTime();
        PersonaBody scribeBody = null;
        Persona scribe = null;
        Settlement home = null;
        for (PersonaBody b : player.level().getEntitiesOfClass(PersonaBody.class, player.getBoundingBox().inflate(6))) {
            Persona p = b.personaId().flatMap(sim.personas()::get).filter(Persona::alive).orElse(null);
            if (p == null) continue;
            Settlement h = p.home().flatMap(sim.communities()::settlement).orElse(null);
            if (h != null && isScribe(h, p)) {
                scribeBody = b;
                scribe = p;
                home = h;
                break;
            }
        }
        if (scribe == null) {
            player.sendSystemMessage(Component.literal("Chegue perto de quem guarda a história da vila (o líder).").withStyle(ChatFormatting.RED));
            return 0;
        }
        Long last = lastBook.get(player.getUUID());
        if (last != null && now - last < SimTime.TICKS_PER_DAY) {
            Talk.say(player, scribe, "Já te dei uma cópia hoje. Volte amanhã, que eu escrevo o que tiver de novo.");
            return 0;
        }
        var o = scribe.mind().opinionOf(dev.aetherfall.lwe.sim.memory.Subject.player(player.getUUID()), scribe.personality(), now);
        Talk.Mood mood = Talk.Mood.of(o);
        if (mood == Talk.Mood.HOSTILE || mood == Talk.Mood.AFRAID) {
            Talk.say(player, scribe, "Não. Não para você.");
            return 0;
        }
        if (mood != Talk.Mood.FRIEND) {
            if (player.getInventory().countItem(Items.EMERALD) < PRICE) {
                Talk.say(player, scribe, "Copiar a crônica dá muito trabalho. Custa " + PRICE + " esmeraldas. Amigos da vila ganham de graça.");
                return 0;
            }
            Justice.takeItems(player, Talk.EMERALD, PRICE);
            sim.stockIn(home, Talk.EMERALD, PRICE, dev.aetherfall.lwe.sim.economy.StockReason.TRADED, now);
        }
        ItemStack book = book(sim, home, scribe.name(), now);
        if (!player.getInventory().add(book)) player.drop(book, false);
        lastBook.put(player.getUUID(), now);
        scribeBody.getLookControl().setLookAt(player);
        Talk.say(player, scribe, mood == Talk.Mood.FRIEND ? "Para você, de graça. Cuide bem dela!" : "Aqui está. Boa leitura.");
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> c, String name) {
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return 0;
        long now = c.getSource().getServer().overworld().getGameTime();
        List<ChronicleEntry> list;
        if (name == null) {
            list = new ArrayList<>(sim.chronicle().book().entries());
        } else {
            Optional<Settlement> s = sim.communities().settlements().stream().filter(x -> x.name().equalsIgnoreCase(name)).findFirst();
            if (s.isEmpty()) {
                c.getSource().sendFailure(Component.literal("Não achei o povoado " + name));
                return 0;
            }
            list = sim.chronicle().book().about(s.get().id());
            int known = sim.chronicle().book().knownBy(s.get().id()).size();
            c.getSource().sendSuccess(() -> Component.literal(s.get().name() + " conhece " + known + " notícias."), false);
        }
        if (list.size() > 30) list = list.subList(list.size() - 30, list.size());
        int total = sim.chronicle().book().size();
        c.getSource().sendSuccess(() -> Component.literal("Crônica (" + total + " acontecimentos no total):").withStyle(ChatFormatting.GOLD), false);
        for (ChronicleEntry e : list) {
            String line = " " + ChronicleService.ago(now - e.tick()) + " [" + e.kind().name().toLowerCase() + "] " + e.text();
            c.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        return list.size();
    }

    private static int listRequests(CommandContext<CommandSourceStack> c) {
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return 0;
        int n = 0;
        for (Request r : sim.requests().book().all()) {
            String place = sim.communities().settlement(r.settlement()).map(Settlement::name).orElse("?");
            String who = r.player().map(UUID::toString).map(u -> u.substring(0, 8)).orElse("-");
            c.getSource().sendSuccess(() -> Component.literal(" nº" + r.number() + " " + place + " " + r.kind() + " "
                    + r.progress() + "/" + r.amount() + " " + r.item().map(Object::toString).orElse(r.what()) + " " + r.state()
                    + " jogador=" + who), false);
            n++;
        }
        int total = n;
        c.getSource().sendSuccess(() -> Component.literal(total + " pedidos guardados."), false);
        return n;
    }

    public static void clear() {
        lastBook.clear();
    }
}
