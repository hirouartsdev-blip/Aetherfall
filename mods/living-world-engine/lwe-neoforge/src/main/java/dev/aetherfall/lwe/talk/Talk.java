package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.chronicle.ChronicleService;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Closeness;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Episode;
import dev.aetherfall.lwe.sim.memory.Opinion;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.request.Request;
import dev.aetherfall.lwe.sim.request.RequestService;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Conversa do jogador com um NPC (clique com o botão direito):
 * <ol>
 *   <li>o NPC cumprimenta conforme o que pensa do jogador (memória dele, não reputação global):
 *       quem ajudou é reconhecido pelo nome; quem tem rancor é mandado embora;</li>
 *   <li>entrega e recompensa de pedidos aceitos; oferta de pedidos novos (com botão "Aceitar");</li>
 *   <li>uma ou duas notícias que o povoado dele já sabe (a crônica, com o atraso da viagem).</li>
 * </ol>
 */
public final class Talk {
    /** Intervalo mínimo entre duas conversas do mesmo jogador (evita clique duplo). */
    static final long CLICK_GAP = 10;
    /** Notícias novas do mesmo NPC ao mesmo jogador, no máximo uma vez a cada... */
    static final long NEWS_GAP = 2 * 60 * 20;

    private static final Map<UUID, Long> lastClick = new HashMap<>();
    private static final Map<String, Long> lastNews = new HashMap<>();
    private static final Map<String, Long> lastMet = new HashMap<>();

    private Talk() {}

    /** Retorna true se a conversa aconteceu (o clique foi usado). */
    public static boolean interact(ServerPlayer player, PersonaBody body, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return false;
        Optional<LweServer> srv = LweServer.get();
        Optional<WorldSim> simOpt = srv.flatMap(LweServer::sim);
        if (simOpt.isEmpty() || body.personaId().isEmpty()) return false;
        WorldSim sim = simOpt.get();
        Persona p = sim.personas().get(body.personaId().get()).filter(Persona::alive).orElse(null);
        if (p == null) return false;
        long now = srv.get().server().overworld().getGameTime();
        // Ogro com uma história de verdade sobre o gato deste jogador (só se o gato morreu mesmo perto da aldeia).
        if (body instanceof dev.aetherfall.lwe.entity.CivilianBody cb && dev.aetherfall.lwe.culture.OgreLife.onTalk(player, cb)) return true;
        Long last = lastClick.get(player.getUUID());
        if (last != null && now - last < CLICK_GAP) return true;
        lastClick.put(player.getUUID(), now);
        body.getLookControl().setLookAt(player);

        Optional<Settlement> home = p.home().flatMap(sim.communities()::settlement);
        Subject who = Subject.player(player.getUUID());
        Opinion own = p.mind().opinionOf(who, p.personality(), now);
        Opinion o = own;
        boolean heardOf = false;
        if (own.familiarity() < 0.05f && home.isPresent()) {
            // Não conhece pessoalmente, mas pode ter ouvido falar pelos vizinhos.
            Opinion c = sim.reputation().community(home.get().id(), who, now);
            if (!c.isUnknown()) {
                o = new Opinion(c.trust() * 0.6f, c.fear() * 0.6f, c.gratitude() * 0.6f, c.resentment() * 0.6f,
                        c.respect() * 0.6f, 0);
                heardOf = true;
            }
        }
        Mood mood = Mood.of(o);
        boolean neighbor = home.isPresent() && sim.justice().book().citizen(home.get().id(), player.getUUID());
        boolean screen = DialoguePage.begin(player, body.getId(), p.name()).map(b -> {
            hold(body, player, now);
            b.subtitle(subtitle(sim, p, home));
            b.mood(moodLabel(mood, neighbor), moodColor(mood));
            return true;
        }).orElse(false);
        try {
            talkTo(sim, player, body, p, home, who, mood, neighbor, heardOf, now, screen);
        } finally {
            DialoguePage.finish(player);
        }
        return true;
    }

    private static void talkTo(WorldSim sim, ServerPlayer player, PersonaBody body, Persona p, Optional<Settlement> home,
                               Subject who, Mood mood, boolean neighbor, boolean heardOf, long now, boolean screen) {
        Dialogue.Scene scene = scene(sim, p, player, home);
        if (heardOf) scene.flag("heard");
        if (neighbor && mood != Mood.HOSTILE && mood != Mood.AFRAID) {
            say(player, p, scene.mood("neighbor").line("greet", "Olá, {vizinho} {nome}!"));
            if (mood != Mood.FRIEND) mood = Mood.KNOWN;
        } else {
            String m = mood.name().toLowerCase(java.util.Locale.ROOT);
            String topic = mood == Mood.HOSTILE ? "hostile" : mood == Mood.AFRAID ? "afraid" : "greet";
            say(player, p, scene.mood(m).line(topic, greeting(mood, player, home, heardOf)));
        }
        meet(sim, p, who, player, now);
        if (mood == Mood.HOSTILE) callGuards(sim, player, body, p, home);
        if (mood == Mood.AFRAID) flee(body, player, now);
        if (mood == Mood.HOSTILE || mood == Mood.AFRAID) return;

        if (home.isPresent()) {
            Requests.handleTalk(sim, player, body, p, home.get(), mood, neighbor, now);
            // Na tela, as novidades ficam num botão (conversa por escolhas); no chat, vêm direto como antes.
            if (!screen) news(sim, player, p, home.get(), now, scene);
            ChronicleBook.offerIfScribe(sim, player, p, home.get());
        }
        if (screen) menu(sim, player, body, p, home);
    }

    /** As perguntas de sempre na tela de conversa. */
    static void menu(WorldSim sim, ServerPlayer player, PersonaBody body, Persona p, Optional<Settlement> home) {
        DialoguePage.current(player).ifPresent(b -> {
            String id = String.valueOf(body.getId());
            b.option("Quais as novidades?", "conversa " + id + " novidades", 0);
            if (home.isPresent()) b.option("Conte da vila", "conversa " + id + " vila", 0);
            b.option("O que pensa de mim?", "conversa " + id + " opiniao", 0);
            home.filter(h -> !sim.justice().book().citizen(h.id(), player.getUUID()))
                    .filter(h -> bedInside(player, h))
                    .ifPresent(h -> b.option("Quero morar aqui", "conversa " + id + " do vila morar", 1));
        });
    }

    static boolean bedInside(ServerPlayer player, Settlement s) {
        var bed = player.getRespawnPosition();
        return bed != null && player.getRespawnDimension() == player.level().dimension()
                && s.center().horizontalDistance(dev.aetherfall.lwe.world.DimensionKeys.location(player.level(),
                net.minecraft.world.phys.Vec3.atCenterOf(bed))) <= s.radius() + 8;
    }

    static String subtitle(WorldSim sim, Persona p, Optional<Settlement> home) {
        String prof = p.profession().map(k -> profession(k.path())).orElse("morador");
        String species = switch (p.species().path()) {
            case "goblin" -> "Goblin";
            case "ogre" -> "Ogro";
            case "illager" -> "Illager";
            case "villager" -> "Villager";
            default -> p.species().path();
        };
        String where = home.map(h -> h.name() + (h.leader().filter(p.id()::equals).isPresent() ? " (líder)" : "")).orElse("sem vila");
        return prof + " · " + species + " · " + where;
    }

    static String profession(String path) {
        return switch (path) {
            case "farmer" -> "Fazendeiro"; case "builder" -> "Construtor"; case "cook" -> "Cozinheiro";
            case "guard" -> "Guarda"; case "soldier" -> "Soldado"; case "champion" -> "Campeão"; case "warrior" -> "Guerreiro";
            case "smith" -> "Ferreiro"; case "trader" -> "Comerciante"; case "herder" -> "Criador"; case "fisher" -> "Pescador";
            case "gatherer" -> "Coletor"; case "hauler" -> "Carregador"; case "scout" -> "Batedor"; case "mage" -> "Mago";
            case "evoker" -> "Evocador"; case "noble" -> "Nobre"; case "engineer" -> "Engenheiro"; case "mechanic" -> "Mecânico";
            default -> path;
        };
    }

    static String moodLabel(Mood m, boolean neighbor) {
        if (neighbor && m != Mood.HOSTILE && m != Mood.AFRAID) return "Vizinho";
        return switch (m) {
            case HOSTILE -> "Rancor"; case AFRAID -> "Com medo"; case FRIEND -> "Amigo"; case KNOWN -> "Conhecido"; case STRANGER -> "Estranho";
        };
    }

    static int moodColor(Mood m) {
        return switch (m) {
            case HOSTILE -> 0xFFC0392B; case AFRAID -> 0xFF8E6BBF; case FRIEND -> 0xFF4CAF50; case KNOWN -> 0xFF5B8DB8; case STRANGER -> 0xFF9E9E9E;
        };
    }

    /**
     * Agachar e clicar: mostra só para o jogador o que aquele NPC pensa dele, em palavras simples,
     * e por quê (as lembranças mais fortes).
     */
    public static boolean thoughts(ServerPlayer player, PersonaBody body, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return false;
        Optional<LweServer> srv = LweServer.get();
        WorldSim sim = srv.flatMap(LweServer::sim).orElse(null);
        if (sim == null || body.personaId().isEmpty()) return false;
        Persona p = sim.personas().get(body.personaId().get()).filter(Persona::alive).orElse(null);
        if (p == null) return false;
        long now = srv.get().server().overworld().getGameTime();
        Subject who = Subject.player(player.getUUID());
        Opinion o = p.mind().opinionOf(who, p.personality(), now);
        send(player, Component.literal("— O que " + p.name() + " pensa de você —").withStyle(ChatFormatting.GOLD));
        if (o.isUnknown()) {
            send(player, Component.literal("Não conhece você.").withStyle(ChatFormatting.GRAY));
        } else {
            send(player, Component.literal(feelings(o)).withStyle(ChatFormatting.WHITE));
            List<Episode> about = new java.util.ArrayList<>(p.mind().memory().about(who));
            about.sort(java.util.Comparator.comparingDouble((Episode e) -> -Math.abs(e.intensity())));
            int shown = 0;
            for (Episode e : about) {
                if (e.deed() == Deed.MET || shown >= 3) continue;
                send(player, Component.literal(" • " + memoryLine(e, now)).withStyle(ChatFormatting.GRAY));
                shown++;
            }
        }
        p.home().flatMap(sim.communities()::settlement).ifPresent(home -> {
            Opinion c = sim.reputation().community(home.id(), who, now);
            if (!c.isUnknown()) send(player, Component.literal("Em " + home.name() + ", no geral: " + feelings(c))
                    .withStyle(ChatFormatting.DARK_AQUA));
            sim.leaders().leaderOf(home).filter(l -> l.id().equals(p.id())).ifPresent(l -> send(player, 
                    Component.literal(p.name() + " lidera " + home.name() + " e quer " + sim.leaders().agendaOf(home).goal() + ".")
                            .withStyle(ChatFormatting.DARK_AQUA)));
        });
        return true;
    }

    static String feelings(Opinion o) {
        List<String> parts = new java.util.ArrayList<>();
        if (o.gratitude() >= 0.5f) parts.add("muito grato");
        else if (o.gratitude() >= 0.15f) parts.add("grato");
        if (o.trust() >= 0.4f) parts.add("confia em você");
        else if (o.trust() <= -0.4f) parts.add("não confia em você");
        else if (o.trust() < -0.1f) parts.add("desconfiado");
        if (o.resentment() >= 0.5f) parts.add("com muito rancor");
        else if (o.resentment() >= 0.15f) parts.add("magoado");
        if (o.fear() >= 0.4f) parts.add("com medo de você");
        if (o.respect() >= 0.3f) parts.add("respeita você");
        if (parts.isEmpty()) parts.add(o.familiarity() >= 0.15f ? "conhece você, nada de mais" : "mal conhece você");
        return String.join(", ", parts) + ".";
    }

    static String memoryLine(Episode e, long now) {
        String what = switch (e.deed()) {
            case TRADED_HONESTLY -> "negociou honestamente";
            case GAVE_GIFT -> "deu um presente";
            case HELPED_COMMUNITY -> "ajudou a vila";
            case HELPED_KIN -> "ajudou alguém da família";
            case PROTECTED_CARAVAN -> "protegeu a vila ou a caravana";
            case PROTECTED_ME -> "protegeu";
            case HEALED_ME -> "curou";
            case SPARED_ME -> "poupou a vida";
            case SAVED_MY_LIFE -> "salvou a vida";
            case CHEATED_TRADE -> "não cumpriu o combinado";
            case THREATENED_ME -> "ameaçou";
            case DESTROYED_PROPERTY -> "destruiu algo da vila";
            case STOLE_FROM_COMMUNITY -> "roubou da vila";
            case STOLE_FROM_ME -> "roubou";
            case ATTACKED_COMMUNITY -> "atacou a vila";
            case ATTACKED_ME -> "atacou";
            case BROKE_AGREEMENT -> "quebrou um acordo";
            case KILLED_KIN -> "matou alguém próximo";
            case MET -> "conheceu";
        };
        return "Lembra que você " + what + " (" + ChronicleService.ago(now - e.tick()) + (e.firsthand() ? "" : ", ouviu dizer") + ").";
    }

    /** Quem está fugindo de quem, e até quando (5.2: NPC com medo foge). */
    private static final Map<PersonaBody, Long> fleeing = new HashMap<>();

    static void flee(PersonaBody body, ServerPlayer player, long now) {
        if (!(body instanceof dev.aetherfall.lwe.entity.CivilianBody c) || c.isFighter()) return;
        var away = body.position().subtract(player.position()).multiply(1, 0, 1);
        if (away.lengthSqr() < 0.01) away = new net.minecraft.world.phys.Vec3(1, 0, 0);
        c.setDutyWalk(body.position().add(away.normalize().scale(12)), null);
        fleeing.put(body, now + 100);
    }

    /** NPCs parados conversando: corpo → (jogador, até quando). */
    private static final Map<PersonaBody, Object[]> holding = new HashMap<>();

    /** Durante a conversa o NPC para e olha para o jogador (até ele fechar a tela ou ir embora). */
    static void hold(PersonaBody body, ServerPlayer player, long now) {
        if (!(body instanceof dev.aetherfall.lwe.entity.CivilianBody c) || c.onDuty() && !holding.containsKey(body)) return;
        c.setDuty(body.position(), player.getEyePosition());
        holding.put(body, new Object[]{player, now + 20 * 60});
    }

    /** Com quem o NPC está conversando (conversa de clique), ou nulo. */
    static ServerPlayer heldBy(PersonaBody body) {
        if (holding.isEmpty()) return null;
        Object[] v = holding.get(body);
        return v == null ? null : (ServerPlayer) v[0];
    }

    /** O jogador está numa conversa que ele mesmo abriu (clique)? O NPC que tem motivo espera. */
    static boolean talking(ServerPlayer player) {
        for (Object[] v : holding.values()) if (v[0] == player) return true;
        return false;
    }

    /** A conversa acabou: o NPC volta ao que fazia. */
    static void release(PersonaBody body) {
        if (holding.remove(body) != null && body instanceof dev.aetherfall.lwe.entity.CivilianBody c && !c.isRemoved()) c.setDuty(null, null);
    }

    /** Solta quem já fugiu o bastante (chamado a cada tick do servidor). */
    public static void tick(long now) {
        holding.entrySet().removeIf(e -> {
            PersonaBody b = e.getKey();
            ServerPlayer pl = (ServerPlayer) e.getValue()[0];
            boolean done = b.isRemoved() || pl.isRemoved() || now > (Long) e.getValue()[1] || b.distanceTo(pl) > 10;
            if (done && b instanceof dev.aetherfall.lwe.entity.CivilianBody c && !c.isRemoved()) c.setDuty(null, null);
            else if (!done && b instanceof dev.aetherfall.lwe.entity.CivilianBody c && now % 10 == 0) c.setDuty(b.position(), pl.getEyePosition());
            return done;
        });
        fleeing.entrySet().removeIf(e -> {
            if (e.getKey().isRemoved()) return true;
            if (now < e.getValue()) return false;
            if (e.getKey() instanceof dev.aetherfall.lwe.entity.CivilianBody c) c.setDuty(null, null);
            return true;
        });
    }

    /** Rancor forte: o NPC chama os guardas, e um guarda vem cobrar a multa (ver {@link Justice}). */
    private static void callGuards(WorldSim sim, ServerPlayer player, PersonaBody body, Persona p, Optional<Settlement> home) {
        say(player, p, "Guardas! Guardas!");
        home.ifPresent(h -> Justice.summon(sim, player, h));
    }

    /** O que o NPC sente pelo jogador, simplificado para escolher as falas. */
    enum Mood {
        HOSTILE, AFRAID, FRIEND, KNOWN, STRANGER;

        static Mood of(Opinion o) {
            if (o.resentment() >= 0.45f && o.resentment() > o.gratitude() + 0.1f) return HOSTILE;
            if (o.fear() >= 0.5f && o.fear() > o.gratitude()) return AFRAID;
            if (o.gratitude() >= 0.25f || o.trust() >= 0.35f) return FRIEND;
            if (o.familiarity() >= 0.15f) return KNOWN;
            return STRANGER;
        }
    }

    static String greeting(Mood mood, ServerPlayer player, Optional<Settlement> home, boolean heardOf) {
        String name = player.getGameProfile().getName();
        String place = home.map(Settlement::name).orElse("estas terras");
        int pick = (int) (Math.abs(player.getUUID().getLeastSignificantBits() + player.tickCount / 200) % 3);
        return switch (mood) {
            case HOSTILE -> new String[]{"Não tenho nada para falar com você. Vá embora.",
                    "Você de novo? Some daqui.", "Não esqueci o que você fez. Saia."}[pick];
            case AFRAID -> new String[]{"P-por favor, não me machuque...", "Fique longe! Eu não fiz nada!",
                    "O que você quer de mim?"}[pick];
            case FRIEND -> heardOf
                    ? "Você é " + name + ", não é? Falam bem de você por aqui. Seja bem-vindo a " + place + "!"
                    : new String[]{"Ah, " + name + "! Que bom te ver de novo.", name + "! Amigo de " + place + ", seja bem-vindo.",
                    "Olha só quem voltou: " + name + "! Ainda lembro da sua ajuda."}[pick];
            case KNOWN -> new String[]{"Olá de novo, viajante.", "Ah, você outra vez. Bom dia.", "Olá. Já nos vimos antes, não?"}[pick];
            case STRANGER -> new String[]{"Salve, viajante. Seja bem-vindo a " + place + ".", "Hm? Não conheço você. O que traz a " + place + "?",
                    "Bom dia, viajante."}[pick];
        };
    }

    /** Lembrança leve de "conheci esta pessoa", no máximo uma vez por dia (dá familiaridade). */
    static void meet(WorldSim sim, Persona p, Subject who, ServerPlayer player, long now) {
        String key = p.id() + "|" + player.getUUID();
        Long last = lastMet.get(key);
        if (last != null && now - last < SimTime.TICKS_PER_DAY) return;
        lastMet.put(key, now);
        sim.remember(p, Episode.witnessed(Deed.MET, who, Closeness.SELF, now,
                dev.aetherfall.lwe.world.DimensionKeys.location(player.level(), player.position()), 1f), now);
    }

    /** "Quais as novidades?": conta notícias agora (sem esperar o intervalo de sempre). */
    static void newsNow(WorldSim sim, ServerPlayer player, Persona p, Settlement home, long now) {
        lastNews.remove(p.id() + "|" + player.getUUID());
        news(sim, player, p, home, now, scene(sim, p, player, Optional.of(home)));
    }

    /** A cena da conversa (para as falas do arquivo). */
    static Dialogue.Scene scene(WorldSim sim, Persona p, ServerPlayer player, Optional<Settlement> home) {
        return new Dialogue.Scene(sim, p, player, home);
    }

    private static void news(WorldSim sim, ServerPlayer player, Persona p, Settlement home, long now, Dialogue.Scene scene) {
        String key = p.id() + "|" + player.getUUID();
        Long last = lastNews.get(key);
        if (last != null && now - last < NEWS_GAP) return;
        lastNews.put(key, now);
        int max = 1 + (p.personality().get(dev.aetherfall.lwe.sim.civ.Trait.SOCIABILITY) > 0.5f ? 1 : 0);
        // A casa do jogador: os exploradores viram (e o jogo sabe como ela é, se ele já esteve lá).
        for (var place : sim.exploration().book().placesOf(home.id())) {
            String seenKey = "casa|" + home.id() + "|" + player.getUUID();
            Long told0 = lastNews.get(seenKey);
            if (place.owner().filter(player.getUUID()::equals).isPresent() && now - place.found() < 30 * SimTime.TICKS_PER_DAY
                    && (told0 == null || now - told0 > SimTime.TICKS_PER_DAY)) {
                lastNews.put(seenKey, now);
                String looks = sim.data().players().house(player.getUUID()).orElse("uma casa bem cuidada");
                scene.var("direcao", dev.aetherfall.lwe.sim.explore.ExplorationService.direction(home.center(), place.at()))
                        .var("casa", looks);
                say(player, p, scene.line("house", "Nossos exploradores passaram pela sua casa, a {direcao} daqui: {casa}. Muito bonita!"));
                break;
            }
        }
        // O líder fala do rumo da vila (de vez em quando).
        if (home.leader().filter(p.id()::equals).isPresent() && (now / 1000 + p.id().hashCode()) % 3 == 0) {
            say(player, p, scene.line("leader", "Quero {rumo} para {vila}."));
        }
        List<ChronicleService.Telling> told = sim.chronicle().tell(home.id(), player.getUUID(), now, max);
        if (told.isEmpty()) {
            say(player, p, scene.line("smalltalk", smallTalk(sim, home, now)));
            return;
        }
        for (ChronicleService.Telling t : told) say(player, p, phrase(t, home, now, scene));
    }

    static String phrase(ChronicleService.Telling t, Settlement home, long now, Dialogue.Scene scene) {
        String text = t.entry().text();
        String happened = ChronicleService.ago(now - t.entry().tick());
        if (t.local()) return scene.var("quando", happened).line("news_local", "Aqui em {vila}, {quando}:") + " " + text;
        String heard = ChronicleService.ago(now - t.learned());
        String s = scene.var("quando", heard).line("news_far", "Um viajante contou {quando}:") + " " + text;
        if (!heard.equals(happened)) s += " (Isso foi " + happened + ".)";
        return s;
    }

    static String phrase(ChronicleService.Telling t, Settlement home, long now) {
        String text = t.entry().text();
        if (t.local()) return "Aqui em " + home.name() + ", " + ChronicleService.ago(now - t.entry().tick()) + ": " + text;
        String heard = ChronicleService.ago(now - t.learned());
        String happened = ChronicleService.ago(now - t.entry().tick());
        String s = "Um viajante contou " + heard + ": " + text;
        if (!heard.equals(happened)) s += " (Isso foi " + happened + ".)";
        return s;
    }

    static String smallTalk(WorldSim sim, Settlement home, long now) {
        if (sim.reserveDays(home) < 1f) return "A comida anda curta por aqui. Tomara que a colheita venha logo.";
        if (home.activeBuilding().isPresent()) return "Estamos trabalhando numa obra nova. Muito trabalho!";
        return "Nada de novo por aqui. Dia tranquilo.";
    }

    // ------------------------------------------------------------------ mensagens

    /** Mensagem do sistema da conversa: na tela, se ela está aberta; senão no chat. */
    static void send(ServerPlayer player, Component text) {
        if (DialoguePage.add(player, null, text)) return;
        player.sendSystemMessage(text);
    }

    static void say(ServerPlayer player, Persona p, String text) {
        say(player, p, Component.literal(text));
    }

    static void say(ServerPlayer player, Persona p, Component text) {
        if (DialoguePage.add(player, p.name(), text)) return;
        player.sendSystemMessage(Component.literal("[" + p.name() + "] ").withStyle(ChatFormatting.YELLOW)
                .append(text.copy().withStyle(s -> s.getColor() == null ? s.withColor(ChatFormatting.WHITE) : s)));
    }

    /** Um botão clicável no chat que roda um comando. */
    static MutableComponent button(String label, String command, String hover) {
        return Component.literal("[" + label + "]").withStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }

    /** Nome do item (traduzido no cliente do jogador). */
    static Component itemName(Key key) {
        Item item = BuiltInRegistries.ITEM.get(ItemCatalogs.id(key));
        return new ItemStack(item).getHoverName();
    }

    /** "3 Esmeralda, 16 Pão" */
    static Component itemList(Map<Key, Integer> items) {
        MutableComponent out = Component.empty();
        boolean first = true;
        for (Map.Entry<Key, Integer> e : items.entrySet()) {
            if (!first) out.append(", ");
            out.append(e.getValue() + "× ").append(itemName(e.getKey()));
            first = false;
        }
        return out;
    }

    /** Descrição curta do pedido: "trazer 32× Tábuas de Carvalho". */
    static Component describe(Request r) {
        MutableComponent c = Component.empty();
        switch (r.kind()) {
            case BRING -> c.append(r.amount() + "× ").append(r.item().map(Talk::itemName).orElse(Component.literal("material")))
                    .append(" " + r.reason());
            case FOOD -> c.append(r.amount() + " porções de comida (qualquer uma)");
            case SLAY -> c.append("alguém que acabe com " + r.amount() + "× " + r.what() + " perto do povoado");
            default -> c.append(r.what());
        }
        return c;
    }

    static Component reward(Request r) {
        return r.reward().isEmpty() ? Component.literal("a gratidão da vila") : itemList(r.reward());
    }

    /** Esquece o estado de conversas (servidor parando). */
    public static void clear() {
        holding.clear();
        fleeing.clear();
        lastClick.clear();
        lastNews.clear();
        lastMet.clear();
    }

    static final Key EMERALD = RequestService.EMERALD;
}
