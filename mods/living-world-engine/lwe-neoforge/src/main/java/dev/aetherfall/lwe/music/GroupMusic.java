package dev.aetherfall.lwe.music;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.life.VillageLeisure;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.music.Band;
import dev.aetherfall.lwe.sim.music.MusicMood;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Música em grupo (item 13.5): festa, feira, banquete dos ogros, funeral, banda na rua e (do chat dos goblins) a festa
 * goblin. O SERVIDOR coordena: um evento por lugar, uma música por evento, no máximo 3 músicos, cada um com faixas
 * diferentes da mesma música e o mesmo instante de início. Os outros dançam, batem palma, riem, cantam ou só ouvem.
 *
 * <p>Com o Immersive Melodies ({@link ImmersiveMelodiesCompat}) o músico segura o instrumento de verdade e os
 * Villagers/Pillagers (corpo de jogador) usam a mesma animação de tocar do jogador. Sem ele, o servidor toca notas
 * simples do bloco de notas de UMA fonte (o centro da roda), nunca uma por NPC.
 *
 * <p>Palmas e risadas também saem de uma fonte só por evento (no máximo um som a cada batida). Nada vai para o save:
 * evento de música dura minutos, e depois de reiniciar a festa da simulação começa de novo sozinha.
 *
 * <p>API para outros módulos (festa goblin): {@link #start}, {@link #stop}, {@link #at}, {@link #step}.
 */
public final class GroupMusic {
    private GroupMusic() {}

    /** Um evento de música. */
    public static final class Event {
        public final UUID id = UUID.randomUUID();
        public final ResourceKey<Level> dimension;
        public final Vec3 center;
        public final MusicMood mood;
        public final String reason;
        @Nullable public final UUID settlement;
        final long start, end;
        final Map<UUID, Band.Role> roles = new LinkedHashMap<>();
        /** Músico → instrumento que ele segura e o que tinha na mão antes (devolvido no fim). */
        final Map<UUID, ItemStack> before = new HashMap<>();
        final Map<UUID, String> instrumentOf = new HashMap<>();
        final String melody;
        @Nullable final ResourceLocation melodyId;
        int beat;
        long nextBeat, lastCheer;
        final Map<UUID, Long> offered = new HashMap<>();

        Event(ResourceKey<Level> dimension, Vec3 center, MusicMood mood, String reason, @Nullable UUID settlement, long start,
              long end, String melody, @Nullable ResourceLocation melodyId) {
            this.dimension = dimension;
            this.center = center;
            this.mood = mood;
            this.reason = reason;
            this.settlement = settlement;
            this.start = start;
            this.end = end;
            this.melody = melody;
            this.melodyId = melodyId;
        }

        public MusicMood mood() { return mood; }
        public Map<UUID, Band.Role> roles() { return Map.copyOf(roles); }
        public String melody() { return melody.isEmpty() ? "notas simples (sem Immersive Melodies)" : melody; }
    }

    private static final Map<UUID, Event> EVENTS = new LinkedHashMap<>();
    /** Corpo (UUID da entidade) → evento. */
    private static final Map<UUID, UUID> MEMBER = new HashMap<>();

    /** Instrumento de cada clima (o primeiro músico pega o primeiro da lista). */
    static List<String> instruments(MusicMood mood) {
        return switch (mood) {
            case SAD -> List.of("vielle");
            case FEAST -> List.of("tiny_drum", "didgeridoo");
            case STREET -> List.of("lute", "flute", "tiny_drum");
            case HAPPY, PARTY -> List.of("lute", "flute", "tiny_drum");
        };
    }

    // ------------------------------------------------------------------ começar e parar

    /**
     * Começa um evento com música. Recusa (vazio) se já há outro evento a menos de {@link Band#MIN_GAP} blocos (dois
     * sons ao mesmo tempo no mesmo lugar), ou se ninguém pode participar.
     *
     * @param crowd quem participa (só adultos sem posto de combate viram músicos; os outros entram na roda)
     */
    public static Optional<UUID> start(ServerLevel level, Vec3 center, MusicMood mood, Collection<CivilianBody> crowd, long ticks,
                                       String reason, @Nullable UUID settlement) {
        if (at(level, center).isPresent()) return Optional.empty();
        List<CivilianBody> people = crowd.stream().filter(b -> b.isAlive() && !MEMBER.containsKey(b.getUUID())).toList();
        if (people.isEmpty()) return Optional.empty();
        long now = level.getGameTime();
        long seed = now ^ (settlement == null ? 0 : settlement.getLeastSignificantBits());
        String melody = Band.melody(mood, ImmersiveMelodiesCompat.melodies(), seed);
        ResourceLocation melodyId = ImmersiveMelodiesCompat.melodyId(melody).orElse(null);
        Event e = new Event(level.dimension(), center, mood, reason, settlement, now, now + ticks, melodyId == null ? "" : melody, melodyId);
        List<UUID> ids = people.stream().map(Entity::getUUID).toList();
        List<UUID> canPlay = people.stream().filter(GroupMusic::canPlay).map(Entity::getUUID).toList();
        e.roles.putAll(Band.assign(mood, ids, canPlay, seed));
        e.nextBeat = now + 20;
        EVENTS.put(e.id, e);
        for (UUID u : ids) MEMBER.put(u, e.id);
        int tracks = melodyId == null ? 0 : ImmersiveMelodiesCompat.trackCount(melodyId);
        int musicians = (int) e.roles.values().stream().filter(r -> r == Band.Role.MUSICIAN).count(), i = 0;
        List<String> kit = instruments(mood);
        for (CivilianBody b : people) {
            if (e.roles.get(b.getUUID()) != Band.Role.MUSICIAN) continue;
            String inst = kit.get(Math.min(i, kit.size() - 1));
            List<Integer> mine = Band.tracks(i, musicians, tracks);
            i++;
            if (melodyId != null && !mine.isEmpty()) {
                Optional<ItemStack> s = ImmersiveMelodiesCompat.playing(inst, melodyId, mine, level, b);
                if (s.isPresent()) {
                    e.before.put(b.getUUID(), b.getItemBySlot(EquipmentSlot.MAINHAND).copy());
                    b.setItemSlot(EquipmentSlot.MAINHAND, s.get());
                    b.setDropChance(EquipmentSlot.MAINHAND, 0f);
                    e.instrumentOf.put(b.getUUID(), inst);
                }
            }
        }
        LivingWorld.LOG.info("Living World: 🎵 música {} em {} ({}): {} pessoas, {} músicos, {}", mood.id(),
                String.format("%.0f %.0f %.0f", center.x, center.y, center.z), reason, ids.size(), musicians, e.melody());
        return Optional.of(e.id);
    }

    /** Pode largar o que faz para tocar: adulto, vivo, sem alvo de combate e sem posto de combate. */
    static boolean canPlay(CivilianBody b) {
        return !b.isChild() && b.getTarget() == null && !dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(b) && !b.onDuty();
    }

    /** Põe mais alguém num evento que já está tocando (chegou atrasado na festa): nunca vira músico. */
    public static void join(UUID eventId, CivilianBody b) {
        Event e = EVENTS.get(eventId);
        if (e == null || MEMBER.containsKey(b.getUUID())) return;
        int k = (int) e.roles.values().stream().filter(r -> r != Band.Role.MUSICIAN).count();
        Band.Role r = Band.assign(e.mood, List.of(b.getUUID()), List.of(), k).get(b.getUUID());
        e.roles.put(b.getUUID(), r);
        MEMBER.put(b.getUUID(), e.id);
    }

    /** Para o evento e devolve os instrumentos. */
    public static boolean stop(UUID id) {
        Event e = EVENTS.remove(id);
        if (e == null) return false;
        finish(e);
        return true;
    }

    /** Para os eventos de uma vila. */
    public static int stopSettlement(UUID settlement) {
        int n = 0;
        for (Event e : List.copyOf(EVENTS.values())) if (settlement.equals(e.settlement) && stop(e.id)) n++;
        return n;
    }

    private static void finish(Event e) {
        MEMBER.values().removeIf(v -> v.equals(e.id));
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        ServerLevel level = server == null ? null : server.getLevel(e.dimension);
        if (level == null) return;
        for (UUID u : e.roles.keySet()) {
            if (!(level.getEntity(u) instanceof CivilianBody b)) continue;
            returnInstrument(b, e);
            b.releaseHands(CivilianBody.HANDS_PLAY);
            b.releaseHands(CivilianBody.HANDS_DANCE);
            b.releaseHands(CivilianBody.HANDS_CLAP);
            b.releaseHands(CivilianBody.HANDS_LAUGH);
        }
    }

    private static void returnInstrument(CivilianBody b, Event e) {
        ItemStack held = b.getItemBySlot(EquipmentSlot.MAINHAND);
        if (ImmersiveMelodiesCompat.borrowed(held)) b.setItemSlot(EquipmentSlot.MAINHAND, e.before.getOrDefault(b.getUUID(), ItemStack.EMPTY));
        e.before.remove(b.getUUID());
    }

    /** O evento que soa perto deste ponto (dentro de {@link Band#MIN_GAP}), se houver. */
    public static Optional<Event> at(ServerLevel level, Vec3 pos) {
        for (Event e : EVENTS.values())
            if (e.dimension == level.dimension() && Band.tooClose(e.center.distanceToSqr(pos))) return Optional.of(e);
        return Optional.empty();
    }

    public static Optional<Event> ofSettlement(UUID settlement) {
        return EVENTS.values().stream().filter(e -> settlement.equals(e.settlement)).findFirst();
    }

    /** O evento de que este corpo participa. */
    public static Optional<Event> of(CivilianBody b) {
        UUID id = MEMBER.get(b.getUUID());
        return id == null ? Optional.empty() : Optional.ofNullable(EVENTS.get(id));
    }

    // ------------------------------------------------------------------ cada participante

    /**
     * Um passo de quem está no evento: vai até o seu lugar na roda (andando, pelo chão) e faz o seu papel. Falso se
     * não participa de nenhum evento (a rotina segue normal).
     */
    public static boolean step(CivilianBody body, ServerLevel level, long now) {
        Event e = of(body).orElse(null);
        if (e == null || e.dimension != level.dimension()) return false;
        Band.Role base = e.roles.get(body.getUUID());
        if (base == null) return false;
        if (body.getTarget() != null || dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(body)) {
            leave(body); // perigo ou posto de combate: larga a festa
            return false;
        }
        Band.Role role = Band.now(base, e.mood, body.getUUID(), now);
        Vec3 spot = spot(e, body, base);
        double dx = spot.x - body.getX(), dz = spot.z - body.getZ();
        if (dx * dx + dz * dz > (base == Band.Role.DANCER ? 3.0 : 2.0)) {
            relax(body);
            VillageLeisure.walk(body, level, spot, base == Band.Role.MUSICIAN ? 0.6f : 0.55f);
            return true;
        }
        body.getNavigation().stop();
        body.getLookControl().setLookAt(e.center.x, e.center.y + 1.2, e.center.z);
        switch (role) {
            case MUSICIAN -> body.busyHands(CivilianBody.HANDS_PLAY, 80);
            case DANCER -> body.busyHands(CivilianBody.HANDS_DANCE, 80);
            case CLAPPER, SINGER -> body.busyHands(CivilianBody.HANDS_CLAP, 80);
            case LAUGHER -> body.busyHands(CivilianBody.HANDS_LAUGH, 80);
            case LISTENER -> relax(body);
        }
        return true;
    }

    private static void relax(CivilianBody b) {
        b.releaseHands(CivilianBody.HANDS_PLAY);
        b.releaseHands(CivilianBody.HANDS_DANCE);
        b.releaseHands(CivilianBody.HANDS_CLAP);
        b.releaseHands(CivilianBody.HANDS_LAUGH);
    }

    /** Sai do evento (foi trabalhar, lutar, dormir): devolve o instrumento. */
    public static void leave(CivilianBody b) {
        UUID id = MEMBER.remove(b.getUUID());
        if (id == null) return;
        Event e = EVENTS.get(id);
        if (e != null) {
            e.roles.remove(b.getUUID());
            returnInstrument(b, e);
        }
        relax(b);
    }

    /**
     * Lugar na roda: músicos juntos de um lado do centro (o "palco"), os outros em volta, dançarinos mais perto.
     * Funeral: em pé, mais longe, quietos.
     */
    static Vec3 spot(Event e, CivilianBody b, Band.Role role) {
        long h = b.getUUID().getLeastSignificantBits() ^ e.id.getMostSignificantBits();
        double a = (Math.floorMod(h, 360)) * Math.PI / 180;
        double r = switch (role) {
            case MUSICIAN -> 1.8;
            case DANCER -> 2.6 + Math.floorMod(h >> 9, 10) / 10.0;
            default -> e.mood == MusicMood.SAD ? 4.0 : 3.6 + Math.floorMod(h >> 9, 15) / 10.0;
        };
        if (role == Band.Role.MUSICIAN) a = Math.floorMod(e.id.getLeastSignificantBits(), 360) * Math.PI / 180 + Math.floorMod(h, 3) * 0.6;
        return e.center.add(Math.cos(a) * r, 0, Math.sin(a) * r);
    }

    // ------------------------------------------------------------------ servidor

    /** A cada tick do mundo: fim dos eventos, notas simples (sem IM), palmas e risadas de uma fonte só, doações. */
    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        for (Iterator<Event> it = EVENTS.values().iterator(); it.hasNext(); ) {
            Event e = it.next();
            if (e.dimension != level.dimension()) continue;
            if (now >= e.end || e.roles.isEmpty()) {
                it.remove();
                finish(e);
                LivingWorld.LOG.info("Living World: 🎵 fim da música {} ({})", e.mood.id(), e.reason);
                continue;
            }
            if (!level.hasChunkAt(net.minecraft.core.BlockPos.containing(e.center))) continue; // nunca carregar chunk
            if (now >= e.nextBeat) beat(level, e, now);
            if (now % 40 == 0) offerDonation(level, e, now);
        }
    }

    private static void beat(ServerLevel level, Event e, long now) {
        boolean playing = e.roles.entrySet().stream().anyMatch(x -> x.getValue() == Band.Role.MUSICIAN && near(level, e, x.getKey()));
        List<Band.Beat> pattern = Band.fallback(e.mood);
        Band.Beat b = pattern.get(e.beat % pattern.size());
        e.beat++;
        e.nextBeat = now + b.gapTicks();
        // Sem Immersive Melodies (ou sem instrumento emprestado): uma nota por batida, do centro da roda.
        if (playing && e.instrumentOf.isEmpty()) {
            NoteBlockInstrument inst = instrument(b.instrument());
            float pitch = (float) Math.pow(2.0, (b.note() - 12) / 12.0);
            level.playSound(null, e.center.x, e.center.y + 1, e.center.z, inst.getSoundEvent().value(), SoundSource.RECORDS,
                    e.mood == MusicMood.SAD ? 1.2f : 1.6f, pitch);
            if (e.beat % 2 == 0) level.sendParticles(ParticleTypes.NOTE, e.center.x, e.center.y + 2.2, e.center.z, 1, 0.6, 0.2, 0.6, b.note() / 24.0);
        }
        if (e.mood == MusicMood.SAD) return;
        // Palmas: uma batida a cada 2, de uma fonte só, se alguém está batendo palma.
        boolean clapping = count(level, e, CivilianBody.HANDS_CLAP) > 0;
        if (clapping && e.beat % 2 == 0)
            level.playSound(null, e.center.x, e.center.y + 1, e.center.z, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.NEUTRAL, 0.7f, 1.6f);
        // Risada / canto grave: no máximo um a cada 4 s por evento.
        if (now - e.lastCheer >= 80) {
            CivilianBody who = firstWith(level, e, e.mood == MusicMood.FEAST ? CivilianBody.HANDS_CLAP : CivilianBody.HANDS_LAUGH);
            if (who != null) {
                e.lastCheer = now;
                boolean big = who.getType() == dev.aetherfall.lwe.entity.LweEntities.OGRE.get();
                SoundEvent s = big ? SoundEvents.RAVAGER_CELEBRATE : who.getType() == dev.aetherfall.lwe.entity.LweEntities.GOBLIN.get()
                        ? SoundEvents.PIGLIN_CELEBRATE : SoundEvents.VILLAGER_CELEBRATE;
                level.playSound(null, who.getX(), who.getY() + 1, who.getZ(), s, SoundSource.NEUTRAL, big ? 0.6f : 0.8f, big ? 0.6f : 1.1f);
            }
        }
    }

    private static boolean near(ServerLevel level, Event e, UUID u) {
        Entity x = level.getEntity(u);
        return x != null && x.distanceToSqr(e.center) < 36;
    }

    private static int count(ServerLevel level, Event e, byte hands) {
        int n = 0;
        for (UUID u : e.roles.keySet()) if (level.getEntity(u) instanceof CivilianBody b && b.hands() == hands) n++;
        return n;
    }

    @Nullable
    private static CivilianBody firstWith(ServerLevel level, Event e, byte hands) {
        List<CivilianBody> all = new ArrayList<>();
        for (UUID u : e.roles.keySet()) if (level.getEntity(u) instanceof CivilianBody b && b.hands() == hands) all.add(b);
        return all.isEmpty() ? null : all.get((int) Math.floorMod(level.getGameTime() / 80, all.size()));
    }

    static NoteBlockInstrument instrument(String name) {
        for (NoteBlockInstrument i : NoteBlockInstrument.values()) if (i.getSerializedName().equals(name)) return i;
        return NoteBlockInstrument.HARP;
    }

    // ------------------------------------------------------------------ doação (banda na rua, feira)

    /** Banda tocando: quem passa perto (até 8 blocos) vê o botão de doar, no máximo uma vez a cada 2 minutos. */
    private static void offerDonation(ServerLevel level, Event e, long now) {
        if (e.mood == MusicMood.SAD || e.settlement == null) return;
        if (e.mood != MusicMood.STREET && e.mood != MusicMood.HAPPY) return;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(e.center) > 64) continue;
            Long last = e.offered.get(p.getUUID());
            if (last != null && now - last < 2400) continue;
            e.offered.put(p.getUUID(), now);
            MutableComponent m = Component.literal("♪ A banda está tocando " + e.melody() + ". ").withStyle(ChatFormatting.GOLD);
            m.append(button("[Doar 1 esmeralda]", "/musica doar " + e.id + " 1"));
            m.append(" ").append(button("[Doar 5]", "/musica doar " + e.id + " 5"));
            p.sendSystemMessage(m);
        }
    }

    private static MutableComponent button(String label, String command) {
        return Component.literal(label).withStyle(s -> s.withColor(ChatFormatting.GREEN).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("As esmeraldas saem do seu inventário e vão para a vila"))));
    }

    /**
     * Doa esmeraldas de verdade: saem do inventário do jogador, entram no estoque da vila e os músicos (e quem estava
     * perto) lembram do presente. Recusa se o jogador está longe da banda ou não tem as esmeraldas.
     */
    public static String donate(ServerPlayer player, UUID eventId, int amount) {
        Event e = EVENTS.get(eventId);
        if (e == null) return "A música já acabou.";
        if (e.dimension != player.level().dimension() || player.distanceToSqr(e.center) > 16 * 16) return "Chegue perto da banda para doar.";
        if (e.settlement == null) return "Essa banda não é de nenhuma vila.";
        if (amount < 1 || amount > 64) return "Quantidade inválida.";
        var inv = player.getInventory();
        if (inv.countItem(Items.EMERALD) < amount) return "Você não tem " + amount + " esmeralda" + (amount > 1 ? "s" : "") + ".";
        WorldSim sim = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim).orElse(null);
        var home = sim == null ? null : sim.communities().settlement(e.settlement).orElse(null);
        if (home == null) return "A vila não está disponível agora.";
        int left = amount;
        for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Items.EMERALD)) continue;
            int take = Math.min(left, s.getCount());
            s.shrink(take);
            left -= take;
        }
        long now = player.serverLevel().getGameTime();
        sim.stockIn(home, Key.of("minecraft", "emerald"), amount, StockReason.DONATED, now);
        List<Persona> witnesses = new ArrayList<>();
        for (UUID u : e.roles.keySet())
            if (player.serverLevel().getEntity(u) instanceof CivilianBody b) b.persona().ifPresent(witnesses::add);
        var where = DimensionKeys.location(player.level(), e.center);
        sim.witness(new Rumor(UUID.randomUUID(), Deed.GAVE_GIFT, Subject.player(player.getUUID()), Subject.settlement(home.id()),
                home.faction(), Optional.of(home.id()), now, Optional.of(where), Math.min(2f, 0.6f + amount * 0.2f)), witnesses, now);
        dev.aetherfall.lwe.core.LweServer.get().ifPresent(dev.aetherfall.lwe.core.LweServer::markDirty);
        player.serverLevel().playSound(null, e.center.x, e.center.y + 1, e.center.z, SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1f, 1f);
        player.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, e.center.x, e.center.y + 1.5, e.center.z, 8, 1.5, 0.5, 1.5, 0);
        LivingWorld.LOG.info("Living World: 🎵 {} doou {} esmeralda(s) à banda de {}", player.getGameProfile().getName(), amount, home.name());
        return "Obrigado! " + amount + " esmeralda" + (amount > 1 ? "s" : "") + " para " + home.name() + ". A banda toca mais animada.";
    }

    // ------------------------------------------------------------------ instrumento emprestado não vira item no chão

    /** Instrumento emprestado que caiu no chão (clique do jogador, morte do músico): some. */
    public static void onJoin(EntityJoinLevelEvent ev) {
        if (ev.getLevel().isClientSide() || !(ev.getEntity() instanceof ItemEntity item)) return;
        if (ImmersiveMelodiesCompat.borrowed(item.getItem())) ev.setCanceled(true);
    }

    // ------------------------------------------------------------------ diagnóstico

    public static String status() {
        if (EVENTS.isEmpty()) return "Nenhuma música tocando. Immersive Melodies: " + (ImmersiveMelodiesCompat.present() ? "sim" : "não (notas simples)");
        StringBuilder sb = new StringBuilder("Immersive Melodies: " + (ImmersiveMelodiesCompat.present() ? "sim" : "não (notas simples)"));
        for (Event e : EVENTS.values()) {
            long mus = e.roles.values().stream().filter(r -> r == Band.Role.MUSICIAN).count();
            sb.append("\n- ").append(e.mood.id()).append(" (").append(e.reason).append(") em ")
                    .append(String.format("%.0f %.0f %.0f", e.center.x, e.center.y, e.center.z)).append(": ")
                    .append(e.roles.size()).append(" pessoas, ").append(mus).append(" músicos, ").append(e.melody())
                    .append(", instrumentos ").append(e.instrumentOf.values());
        }
        return sb.toString();
    }

    public static Collection<Event> events() { return List.copyOf(EVENTS.values()); }

    /** Para testes e ao parar o servidor. */
    public static void reset() {
        for (Event e : List.copyOf(EVENTS.values())) stop(e.id);
        EVENTS.clear();
        MEMBER.clear();
    }
}
