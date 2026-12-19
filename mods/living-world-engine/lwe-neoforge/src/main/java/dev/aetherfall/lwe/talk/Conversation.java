package dev.aetherfall.lwe.talk;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.chronicle.ChronicleEntry;
import dev.aetherfall.lwe.sim.chronicle.ChronicleService;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;

/**
 * {@code /conversa <npc> <escolha>}: o que os botões da tela de conversa mandam. Cada escolha monta uma
 * página nova com a resposta do NPC (e as perguntas de sempre). {@code do <comando>} roda um comando
 * da conversa (aceitar pedido, pagar multa...) e mostra a resposta na mesma tela.
 */
public final class Conversation {
    private Conversation() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("conversa").then(Commands.argument("npc", IntegerArgumentType.integer())
                .then(Commands.literal("novidades").executes(c -> run(c, "novidades", "")))
                .then(Commands.literal("vila").executes(c -> run(c, "vila", "")))
                .then(Commands.literal("opiniao").executes(c -> run(c, "opiniao", "")))
                .then(Commands.literal("fim").executes(c -> {
                    var e = c.getSource().getPlayerOrException().level().getEntity(IntegerArgumentType.getInteger(c, "npc"));
                    if (e instanceof PersonaBody b) Talk.release(b);
                    return 1;
                }))
                .then(Commands.literal("do").then(Commands.argument("comando", StringArgumentType.greedyString())
                        .executes(c -> run(c, "do", StringArgumentType.getString(c, "comando")))))));
        // Demonstração para administradores: monta uma vila com uma moradora na frente e abre a conversa.
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2)).then(Commands.literal("conversa")
                .then(Commands.literal("demo").executes(c -> demo(c, ""))
                        .then(Commands.argument("especie", StringArgumentType.word())
                                .executes(c -> demo(c, "especie:" + StringArgumentType.getString(c, "especie")))))
                .then(Commands.literal("demo-escolha").then(Commands.argument("escolha", StringArgumentType.word())
                        .executes(c -> demo(c, StringArgumentType.getString(c, "escolha")))))));
    }

    private static PersonaBody demoBody;

    private static int demo(CommandContext<CommandSourceStack> c, String choice) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        var em = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (sim == null || em == null) return 0;
        long now = player.server.overworld().getGameTime();
        String species = "villager";
        if (choice.startsWith("especie:")) {
            species = choice.substring(8);
            choice = "";
        }
        if (!choice.isEmpty() && demoBody != null && !demoBody.isRemoved()) {
            player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(),
                    "conversa " + demoBody.getId() + " " + choice);
            return 1;
        }
        if (demoBody != null) {
            demoBody.personaId().ifPresent(em::unpin);
            demoBody.discard();
            demoBody = null;
        }
        var here = dev.aetherfall.lwe.world.DimensionKeys.location(player.level(), player.position());
        var faction = sim.definitions().allFactions().stream().filter(f -> f.accepts(dev.aetherfall.lwe.sim.id.Key.lwe("villager")))
                .map(f -> f.id()).findFirst().orElse(null);
        if (faction == null) return 0;
        Settlement vale = new Settlement(java.util.UUID.randomUUID(), "Vale Verde", Optional.of(faction), here, 48, List.of(), Optional.empty());
        Settlement pedra = new Settlement(java.util.UUID.randomUUID(), "Pedra Alta",
                Optional.of(faction), new dev.aetherfall.lwe.sim.space.Location(here.dimension(), here.x() + 900, here.y(), here.z()),
                48, List.of(), Optional.empty());
        sim.communities().addSettlement(vale);
        sim.communities().addSettlement(pedra);
        Persona leader = sim.createPersona("Ana", dev.aetherfall.lwe.sim.id.Key.lwe("villager"), Optional.of(faction), here, now).orElseThrow();
        sim.moveIn(vale, leader);
        vale.setLeader(Optional.of(leader.id()));
        var speciesKey = dev.aetherfall.lwe.sim.id.Key.lwe(species);
        var fac = sim.definitions().allFactions().stream().filter(f -> f.accepts(speciesKey)).map(f -> f.id()).findFirst().orElse(faction);
        String npcName = switch (species) { case "goblin" -> "Grak"; case "ogre" -> "Brum"; case "illager" -> "Vorn"; default -> "Marta"; };
        Persona cook = sim.createPersona(npcName, speciesKey, Optional.of(fac), here, now).orElseThrow();
        sim.assignProfession(cook, dev.aetherfall.lwe.sim.id.Key.lwe("cook"));
        sim.moveIn(vale, cook);
        sim.chronicle().record(dev.aetherfall.lwe.sim.chronicle.NewsKind.ATTACKED, pedra.id(), "Pedra Alta resistiu a um ataque de bandidos.", 3, now - 72000);
        sim.chronicle().book().learn(vale.id(), sim.chronicle().book().entries().stream().reduce((a, b) -> b).orElseThrow().id(), now - 24000);
        sim.chronicle().record(dev.aetherfall.lwe.sim.chronicle.NewsKind.BUILT, vale.id(), "Um novo poço ficou pronto em Vale Verde.", now - 30000);
        sim.requests().review(vale, now);
        // A moradora aparece 3 blocos à frente, olhando para o jogador.
        var look = player.getLookAngle().multiply(1, 0, 1).normalize();
        var at = player.position().add(look.scale(3));
        demoBody = em.embodyAt((net.minecraft.server.level.ServerLevel) player.level(), cook, at).orElse(null);
        if (demoBody == null) return 0;
        em.pin(cook.id());
        demoBody.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, player.getEyePosition());
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, demoBody.getEyePosition());
        // Vira a câmera do jogador para a moradora (o cliente só obedece a um teleporte).
        player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot() + 8);
        Talk.interact(player, demoBody, net.minecraft.world.InteractionHand.MAIN_HAND);
        return 1;
    }

    private static int run(CommandContext<CommandSourceStack> c, String what, String command) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return 0;
        var e = player.level().getEntity(IntegerArgumentType.getInteger(c, "npc"));
        if (!(e instanceof PersonaBody body) || body.distanceTo(player) > 12 || body.personaId().isEmpty()) {
            player.sendSystemMessage(Component.literal("Quem falava com você se afastou."));
            return 0;
        }
        Persona p = sim.personas().get(body.personaId().get()).filter(Persona::alive).orElse(null);
        if (p == null) return 0;
        Optional<Settlement> home = p.home().flatMap(sim.communities()::settlement);
        long now = player.server.overworld().getGameTime();
        body.getLookControl().setLookAt(player);
        Talk.hold(body, player, now);
        var o = p.mind().opinionOf(Subject.player(player.getUUID()), p.personality(), now);
        Talk.Mood mood = Talk.Mood.of(o);
        boolean neighbor = home.isPresent() && sim.justice().book().citizen(home.get().id(), player.getUUID());
        DialoguePage.begin(player, body.getId(), p.name()).ifPresent(b -> b.subtitle(Talk.subtitle(sim, p, home))
                .mood(Talk.moodLabel(mood, neighbor), Talk.moodColor(mood)));
        try {
            switch (what) {
                case "novidades" -> home.ifPresentOrElse(h -> Talk.newsNow(sim, player, p, h, now),
                        () -> Talk.say(player, p, "Não sei de nada, ando longe de tudo."));
                case "vila" -> home.ifPresent(h -> village(sim, player, p, h, now));
                case "opiniao" -> Talk.thoughts(player, body, net.minecraft.world.InteractionHand.MAIN_HAND);
                case "do" -> player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
                default -> { }
            }
            if (mood != Talk.Mood.HOSTILE && mood != Talk.Mood.AFRAID) {
                home.ifPresent(h -> ChronicleBook.offerIfScribe(sim, player, p, h));
                Talk.menu(sim, player, body, p, home);
            }
        } finally {
            DialoguePage.finish(player);
        }
        return 1;
    }

    /** "Conte da vila": o NPC fala da vila dele com o que ele sabe. */
    private static void village(WorldSim sim, ServerPlayer player, Persona p, Settlement h, long now) {
        int people = h.residents().size();
        String leader = sim.leaders().leaderOf(h).map(l -> l.id().equals(p.id()) ? "eu mesmo" : l.name()).orElse("ninguém, por enquanto");
        Talk.say(player, p, h.name() + " é " + article(h.tier().label()) + " de " + people + (people == 1 ? " morador" : " moradores")
                + ". Quem manda aqui é " + leader + ", e o rumo é " + sim.leaders().agendaOf(h).goal() + ".");
        if (h.activeBuilding().isPresent()) Talk.say(player, p, "Agora mesmo estamos levantando uma obra nova.");
        List<ChronicleEntry> past = sim.chronicle().book().about(h.id());
        int from = Math.max(0, past.size() - 3);
        for (ChronicleEntry e : past.subList(from, past.size())) {
            Talk.say(player, p, "Lembro que " + ChronicleService.ago(now - e.tick()) + ": " + e.text());
        }
        if (past.isEmpty()) Talk.say(player, p, "Somos novos por aqui. Ainda não temos muita história para contar.");
    }

    private static String article(String label) {
        String l = label.toLowerCase(java.util.Locale.ROOT);
        return (l.endsWith("a") || l.equals("capital") || l.equals("cidade") ? "uma " : "um ") + l;
    }
}
