package dev.aetherfall.lwe.embodiment;

import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.entity.LweEntities;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Dá e tira corpos das Personas conforme a presença de jogadores.
 *
 * <ul>
 *   <li>Só materializa Personas a até {@code radius} blocos de um jogador e cujo chunk já está
 *       carregado e processando entidades. <b>Nunca carrega chunks.</b></li>
 *   <li>Desmaterializa quando nenhum jogador está a menos de {@code radius + 16} blocos (folga
 *       para não ficar criando e apagando na borda) ou quando o chunk descarrega. A posição e a
 *       vida voltam para a Persona.</li>
 *   <li>Tudo roda pelo agendador com orçamento: a varredura para quando o tempo do tick acaba.</li>
 * </ul>
 */
public final class EmbodimentManager {
    private static final int HYSTERESIS = 16;
    private static final long HURT_RUMOR_COOLDOWN = 200;

    private final MinecraftServer server;
    private final WorldSim sim;
    private final Map<UUID, PersonaBody> bodies = new HashMap<>();
    private final Map<String, Long> lastHurtRumor = new HashMap<>();
    /** Corpos que ficam mesmo sem jogador por perto (tripulação de nave carregada no mundo). */
    private final java.util.Set<UUID> pinned = new java.util.HashSet<>();
    /**
     * Personas cujo corpo outro sistema põe no lugar (tripulação a bordo de nave): o laço geral não as cria no chão.
     * Mesmo sem fixar: quando a nave sai do mundo carregado, a tripulação é solta, e ao voltar aparecia embaixo dela.
     */
    private static java.util.function.Predicate<UUID> placedElsewhere = id -> false;

    /**
     * Junta mais uma regra de "o corpo desta Persona é posto por outro" (naves, villagers nativos de vila antiga...).
     * Cada chamada soma à anterior: uma não apaga a outra.
     */
    public static synchronized void placedElsewhere(java.util.function.Predicate<UUID> test) {
        java.util.function.Predicate<UUID> before = placedElsewhere;
        placedElsewhere = id -> before.test(id) || test.test(id);
    }
    /**
     * Personas "fora de casa" cuja altura guardada é a certa (Goblin da festa já na porta da casa ou ainda na vila): o corpo
     * aparece nessa altura, e não no topo da coluna (que seria o telhado da casa). Cada chamada soma à anterior.
     */
    private static java.util.function.Predicate<UUID> keepsHeight = id -> false;

    public static synchronized void keepsHeight(java.util.function.Predicate<UUID> test) {
        java.util.function.Predicate<UUID> before = keepsHeight;
        keepsHeight = id -> before.test(id) || test.test(id);
    }
    private long spawned, despawned, unloaded, skippedUnloadedChunk;

    public EmbodimentManager(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:embodiment", 20, 3, this::pass);
    }

    public int bodyCount() { return bodies.size(); }
    public long spawned() { return spawned; }
    public long despawned() { return despawned; }
    public long unloaded() { return unloaded; }
    public long skippedUnloadedChunk() { return skippedUnloadedChunk; }

    public Optional<PersonaBody> body(UUID persona) {
        PersonaBody b = bodies.get(persona);
        return b == null || b.isRemoved() ? Optional.empty() : Optional.of(b);
    }

    /** Uma passada: atualiza posições, remove corpos longe e cria corpos perto de jogadores. */
    private boolean pass(long tick, Budget budget) {
        if (!LweConfig.EMBODIMENT_ENABLED.get()) {
            disembodyAll();
            return true;
        }
        int radius = LweConfig.EMBODIMENT_RADIUS.get();
        double keep = radius + HYSTERESIS;
        Iterator<Map.Entry<UUID, PersonaBody>> it = bodies.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, PersonaBody> e = it.next();
            PersonaBody body = e.getValue();
            if (body.isRemoved()) {
                it.remove();
                continue;
            }
            writeBack(body);
            // Mesma régua do surgimento (distância no chão, sem a altura): com 3D aqui, um jogador voando alto ou
            // minerando fundo fazia o corpo nascer e sumir sem parar (rodada no pack: 8.910 corpos criados em 3 dias).
            if (!playerWithin(body, keep) && !pinned.contains(e.getKey())) {
                it.remove();
                body.discard(); // onBodyRemoved já não acha o corpo no mapa: escrevemos antes
                despawned++;
            }
        }
        int maxBodies = LweConfig.MAX_BODIES.get(), perPlayer = LweConfig.MAX_BODIES_PER_PLAYER.get();
        for (ServerLevel level : server.getAllLevels()) {
            for (ServerPlayer player : level.players()) {
                if (player.isSpectator()) continue;
                if (!budget.hasTime() || bodies.size() >= maxBodies) return true;
                int made = 0;
                for (Persona p : sim.personas().near(DimensionKeys.location(level, player.position()), radius)) {
                    if (made >= perPlayer || bodies.size() >= maxBodies) break;
                    if (bodies.containsKey(p.id())) continue;
                    // Fixado (tripulação de nave): quem fixou põe o corpo no lugar certo. Antes este laço criava o
                    // corpo no chão embaixo da nave, e o tripulante recém-criado já contava como "caiu da nave".
                    if (pinned.contains(p.id()) || placedElsewhere.test(p.id())) continue;
                    if (embody(level, p).isPresent()) made++;
                }
            }
        }
        return true;
    }

    /** Algum jogador (que não é espectador) a até {@code dist} blocos no plano, no mesmo mundo. */
    private static boolean playerWithin(PersonaBody body, double dist) {
        double d2 = dist * dist;
        for (Player p : body.level().players()) {
            if (p.isSpectator()) continue;
            double dx = p.getX() - body.getX(), dz = p.getZ() - body.getZ();
            if (dx * dx + dz * dz <= d2) return true;
        }
        return false;
    }

    /** Mantém o corpo vivo sem jogador por perto (quem fixa é responsável por soltar). */
    public void pin(UUID persona) {
        pinned.add(persona);
    }

    public void unpin(UUID persona) {
        pinned.remove(persona);
    }

    public boolean pinned(UUID persona) {
        return pinned.contains(persona);
    }

    /** Leva a Persona até {@code pos} e cria o corpo lá (se o chunk estiver carregado). */
    public Optional<PersonaBody> embodyAt(ServerLevel level, Persona p, net.minecraft.world.phys.Vec3 pos) {
        if (!p.alive() || bodies.containsKey(p.id())) return Optional.empty();
        sim.movePersona(p, DimensionKeys.location(level, pos));
        return embody(level, p);
    }

    /**
     * Cria o corpo da Persona, se o chunk estiver carregado. Não carrega chunk nenhum.
     */
    public Optional<PersonaBody> embody(ServerLevel level, Persona p) {
        if (!p.alive() || bodies.containsKey(p.id())) return Optional.empty();
        if (!DimensionKeys.dimension(level).equals(p.location().dimension())) return Optional.empty();
        BlockPos pos = DimensionKeys.blockPos(p.location());
        if (!level.isPositionEntityTicking(pos)) {
            skippedUnloadedChunk++;
            return Optional.empty();
        }
        PersonaBody body = createBody(level, p);
        if (body == null) return Optional.empty();
        double y = p.location().y();
        // A posição de quem marchava em números é aproximada: o corpo aparece no chão daquele ponto.
        if (sim.isAway(p.id()) && !keepsHeight.test(p.id())) { // tropa, mineração ou caravana
            // Chão sem as folhas: com elas, na floresta do Dynamic Trees o corpo nascia em cima da copa e ficava preso
            // (teste no pack, 2026-12-16: os mineiros de Trigal passaram dias em cima dos abetos).
            y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        }
        body.moveTo(p.location().x(), y, p.location().z(), level.random.nextFloat() * 360f, 0f);
        // Nunca nascer dentro de um bloco (copa de árvore, parede que a obra pôs depois): sobe até achar espaço.
        for (int up = 0; up < 12 && insideBlock(level, body); up++) body.moveTo(body.getX(), Math.floor(body.getY()) + 1, body.getZ());
        if (insideBlock(level, body)) return Optional.empty();
        body.bind(p.id());
        body.setCustomName(Component.literal(p.name()));
        body.setHealth(Math.max(1f, p.health() * body.getMaxHealth()));
        if (!level.addFreshEntity(body)) return Optional.empty();
        bodies.put(p.id(), body);
        spawned++;
        return Optional.of(body);
    }

    /** Algum bloco que sufoca na coluna do corpo, dos pés à cabeça. */
    public static boolean insideBlock(net.minecraft.world.level.Level level, net.minecraft.world.entity.Entity e) {
        // Folga de 0,05: um corpo em pé no chão (y = 64,0 ou 63,9999) não está "dentro" do bloco de baixo.
        int top = (int) Math.ceil(e.getY() + e.getBbHeight() - 0.05);
        for (int y = (int) Math.floor(e.getY() + 0.05); y < top; y++) {
            BlockPos at = BlockPos.containing(e.getX(), y, e.getZ());
            if (level.getBlockState(at).isSuffocating(level, at)) return true;
        }
        return false;
    }

    /**
     * Entidade da espécie ({@code body} no JSON da espécie). Sem definição, ou se a entidade não
     * for um corpo de Persona, usa o corpo genérico.
     */
    private PersonaBody createBody(ServerLevel level, Persona p) {
        Optional<EntityType<?>> type = bodyType(p);
        if (type.isPresent() && type.get().create(level) instanceof PersonaBody body) return body;
        return LweEntities.PERSONA_BODY.get().create(level);
    }

    /** Corpo da Persona: o da profissão para a espécie (guarda Villager, Campeão), senão o da espécie. */
    private Optional<EntityType<?>> bodyType(Persona p) {
        return sim.professionOf(p).flatMap(d -> d.bodyFor(p.species()))
                .or(() -> sim.definitions().species(p.species()).flatMap(SpeciesDef::body))
                .flatMap(k -> BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath(k.namespace(), k.path())));
    }

    /**
     * O corpo deixou de ser o certo (o coletor virou guarda, o guarda virou Campeão): troca pelo corpo novo no mesmo
     * lugar, com a mesma vida. Quem chama é o próprio corpo, de vez em quando e fora de luta.
     */
    public void rebodyIfNeeded(ServerLevel level, PersonaBody body) {
        UUID id = body.personaId().orElse(null);
        if (id == null || bodies.get(id) != body) return;
        Persona p = sim.personas().get(id).filter(Persona::alive).orElse(null);
        if (p == null) return;
        Optional<EntityType<?>> want = bodyType(p);
        if (want.isEmpty() || want.get() == body.getType()) return;
        writeBack(body);
        bodies.remove(id);
        double x = body.getX(), y = body.getY(), z = body.getZ();
        float yaw = body.getYRot();
        body.discard();
        embody(level, p).ifPresent(nb -> nb.moveTo(x, y, z, yaw, 0f));
    }

    /** Devolve posição e vida do corpo para a Persona. */
    public void writeBack(PersonaBody body) {
        body.personaId().flatMap(sim.personas()::get).filter(Persona::alive).ifPresent(p -> {
            Location loc = DimensionKeys.location(body.level(), body.position());
            if (p.location().distanceSqr(loc) > 0.01) sim.movePersona(p, loc);
            p.setHealth(body.getHealth() / body.getMaxHealth());
        });
    }

    public void disembodyAll() {
        for (PersonaBody body : new ArrayList<>(bodies.values())) {
            writeBack(body);
            body.discard();
        }
        bodies.clear();
    }

    /** Chamado quando o corpo sai do mundo por qualquer motivo que não seja morte. */
    public void onBodyRemoved(PersonaBody body, Entity.RemovalReason reason) {
        UUID id = body.personaId().orElse(null);
        if (id == null) return;
        PersonaBody tracked = bodies.get(id);
        if (tracked != body) return; // já tratado (por exemplo, desmaterializado pela passada)
        writeBack(body);
        bodies.remove(id);
        if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER) unloaded++;
        else despawned++;
    }

    /** Um jogador feriu o corpo: a vítima e quem viu lembram (no máximo um boato a cada 10 s). */
    public void onHurtByPlayer(PersonaBody body, Player player) {
        Optional<Persona> victim = body.personaId().flatMap(sim.personas()::get);
        if (victim.isEmpty() || !victim.get().alive()) return;
        long now = server.overworld().getGameTime();
        String key = player.getUUID() + "|" + victim.get().id();
        Long last = lastHurtRumor.get(key);
        if (last != null && now - last < HURT_RUMOR_COOLDOWN) return;
        lastHurtRumor.put(key, now);
        if (lastHurtRumor.size() > 4096) lastHurtRumor.clear();
        List<Persona> witnesses = witnesses(body, 16);
        witnesses.add(victim.get());
        sim.witness(fact(Deed.ATTACKED_ME, Subject.player(player.getUUID()), victim.get(), body, now), witnesses, now);
    }

    /** O corpo morreu: a Persona morre, e quem estava perto viu quem matou. */
    public void onBodyDied(PersonaBody body, DamageSource source) {
        Optional<Persona> victim = body.personaId().flatMap(sim.personas()::get);
        bodies.remove(body.personaId().orElse(null));
        if (victim.isEmpty()) return;
        long now = server.overworld().getGameTime();
        writeBack(body);
        Entity killer = source.getEntity();
        Subject actor = killer instanceof Player pl ? Subject.player(pl.getUUID())
                : killer instanceof PersonaBody pb && pb.personaId().isPresent() ? Subject.persona(pb.personaId().get())
                : null;
        if (actor != null) {
            List<Persona> witnesses = witnesses(body, 24);
            sim.witness(fact(Deed.KILLED_KIN, actor, victim.get(), body, now), witnesses, now);
        }
        sim.killPersona(victim.get(), now);
        LivingWorld.LOG.debug("Persona {} morreu ({})", victim.get(), source.getMsgId());
    }

    private Rumor fact(Deed deed, Subject actor, Persona victim, PersonaBody body, long now) {
        return new Rumor(UUID.randomUUID(), deed, actor, victim.asSubject(), victim.faction(), victim.home(), now,
                Optional.of(DimensionKeys.location(body.level(), body.position())), 1f);
    }

    /** Personas com corpo perto do ponto, exceto o próprio corpo. */
    private List<Persona> witnesses(PersonaBody center, double radius) {
        List<Persona> out = new ArrayList<>();
        Key dim = DimensionKeys.dimension(center.level());
        double r2 = radius * radius;
        for (PersonaBody other : bodies.values()) {
            if (other == center || other.isRemoved() || !DimensionKeys.dimension(other.level()).equals(dim)) continue;
            if (other.distanceToSqr(center) > r2) continue;
            other.personaId().flatMap(sim.personas()::get).filter(Persona::alive).ifPresent(out::add);
        }
        return out;
    }
}
