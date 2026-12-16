package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.talk.ConversationBook;
import dev.aetherfall.lwe.sim.talk.PorterTalk;
import dev.aetherfall.lwe.sim.talk.TalkMemory;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * O goblin porteiro (plano 25, item 13.2 da lista 19). A lógica e as falas exatas estão em {@link PorterTalk}; aqui
 * se confere o inventário de verdade a cada passo e se faz o que acontece no mundo:
 * <ul>
 *   <li>mostrar o "convite" NUNCA tira o item do jogador;</li>
 *   <li>o goblin enganado guarda na memória o item de verdade e vai para casa ANDANDO (navegação normal);</li>
 *   <li>"AGORA VOCÊ SER CONVIDADO!": o porteiro dá passagem (um passo para o lado).</li>
 * </ul>
 * Quem põe o goblin na porta (chat Goblins) chama {@link Conversations#startInPlace} com o assunto
 * {@link #TOPIC} e fica sabendo do resultado por {@link Conversations#onEnd} ({@code ctx.state.get(OUTCOME)}).
 */
public final class PorterScript implements ConvoScript {
    public static final String TOPIC = "porter";
    /** Chave no {@code ctx.state}: o {@link PorterTalk.Outcome} final. */
    public static final String OUTCOME = "porter:outcome";
    private static final String RUN = "porter:run", OFFERED = "porter:offered";

    /** Este jogador foi contratado como músico por esta festa? (Chat Ogros e música registra.) Padrão: ninguém. */
    public static volatile BiPredicate<ServerPlayer, PersonaBody> hired = (p, n) -> false;

    /**
     * O que acontece no mundo depois (chat Goblins pode trocar): devolva {@code true} se você mesmo cuidou do porteiro
     * (andar para casa, dar passagem) e o padrão daqui não deve rodar. A memória do item é guardada sempre.
     */
    public static volatile BiPredicate<Ctx, PorterTalk.Outcome> worldHandler = (c, o) -> false;

    @Override
    public Step open(Ctx c) {
        PorterTalk.Run run = PorterTalk.run();
        c.state.put(RUN, run);
        return toStep(c, PorterTalk.start(run, facts(c)));
    }

    @Override
    public Step choose(Ctx c, String id) {
        PorterTalk.Run run = c.get(RUN);
        if (run == null) return null;
        PorterTalk.Facts f = facts(c);
        // Item escolhido: tem que ser o MESMO item que estava naquele espaço quando a lista foi mostrada.
        if (id.startsWith(PorterTalk.ITEM_PREFIX)) {
            Map<String, String> offered = c.get(OFFERED);
            String was = offered == null ? null : offered.get(id);
            boolean same = false;
            for (PorterTalk.Shown s : f.items()) if ((PorterTalk.ITEM_PREFIX + s.slot()).equals(id) && s.item().equals(was)) same = true;
            if (!same) return null;
        }
        PorterTalk.Reply r = PorterTalk.choose(run, f, id).orElse(null);
        if (r == null) return null;
        if (r.ends()) c.state.put(OUTCOME, r.outcome());
        if (r.outcome() == PorterTalk.Outcome.WENT_HOME) remember(c, r.shown().orElse(""));
        if (r.ends() && !worldHandler.test(c, r.outcome())) {
            switch (r.outcome()) {
                case WENT_HOME -> walkHome(c);
                case LET_IN -> stepAside(c);
                default -> {}
            }
        }
        return toStep(c, r);
    }

    @Override
    public void ended(Ctx c, ConversationBook.EndReason reason) {
        c.state.remove(RUN);
    }

    private static Step toStep(Ctx c, PorterTalk.Reply r) {
        Step s = Step.npc(r.npc().toArray(String[]::new)).said(r.said());
        Map<String, String> offered = new HashMap<>();
        for (PorterTalk.Option o : r.options()) {
            if (o.id().equals(PorterTalk.O_LEAVE)) continue; // "Deixa pra lá" entra no fim (sempre)
            s.option(o.id(), o.label(), o.item());
            if (!o.item().isEmpty()) offered.put(o.id(), o.item());
        }
        if (!offered.isEmpty()) c.state.put(OFFERED, offered);
        if (r.ends()) return s.end();
        return s.leave();
    }

    /** O que é verdade agora no inventário do jogador. */
    static PorterTalk.Facts facts(Ctx c) {
        ServerPlayer p = c.player;
        boolean food = false;
        List<PorterTalk.Shown> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        var inv = p.getInventory();
        for (int slot = 0; slot < inv.items.size(); slot++) {
            ItemStack st = inv.items.get(slot);
            if (st.isEmpty()) continue;
            if (st.has(DataComponents.FOOD)) food = true;
            String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
            if (items.size() < 9 && seen.add(id)) items.add(new PorterTalk.Shown(slot, id, st.getHoverName().getString()));
        }
        return new PorterTalk.Facts(food, hired.test(p, c.npc), items);
    }

    /** O goblin enganado lembra do item de verdade (o id do item, ex.: minecraft:potato). */
    private static void remember(Ctx c, String item) {
        UUID who = c.persona.map(Persona::id).orElse(c.npc.getUUID());
        c.sim.ifPresent(sim -> sim.data().talkMemory().remember(who, c.player.getUUID(), TalkMemory.FAKE_INVITE, item, c.now()));
    }

    /** O goblin enganado vai para casa a pé. */
    private static void walkHome(Ctx c) {
        long now = c.now();
        if (!(c.npc instanceof CivilianBody body)) return;
        Vec3 home = homeOf(c).orElseGet(() -> {
            // Sem casa conhecida: vai embora para longe do jogador.
            Vec3 away = body.position().subtract(c.player.position()).multiply(1, 0, 1);
            if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
            return body.position().add(away.normalize().scale(32));
        });
        NpcWalks.start(body, home, now, 3 * 60 * 20, 6);
        c.state.put(Conversations.KEEP_POST, true);
    }

    static Optional<Vec3> homeOf(Ctx c) {
        WorldSim sim = c.sim.orElse(null);
        if (sim == null || c.persona.isEmpty()) return Optional.empty();
        Optional<Settlement> s = c.persona.get().home().flatMap(sim.communities()::settlement);
        if (s.isEmpty()) return Optional.empty();
        var loc = s.get().center();
        if (!loc.dimension().equals(DimensionKeys.dimension(c.npc.level()))) return Optional.empty();
        return Optional.of(new Vec3(loc.x(), loc.y(), loc.z()));
    }

    /** "AGORA VOCÊ SER CONVIDADO!": um passo para o lado, e depois volta ao que fazia. */
    private static void stepAside(Ctx c) {
        if (!(c.npc instanceof CivilianBody body)) return;
        Vec3 toPlayer = c.player.position().subtract(body.position()).multiply(1, 0, 1);
        if (toPlayer.lengthSqr() < 0.01) toPlayer = new Vec3(1, 0, 0);
        Vec3 side = new Vec3(-toPlayer.z, 0, toPlayer.x).normalize().scale(2);
        NpcWalks.start(body, body.position().add(side), c.now(), 8 * 20, 0.8);
        c.state.put(Conversations.KEEP_POST, true);
    }
}
