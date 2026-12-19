package dev.aetherfall.lwe.culture;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.gather.Fisher;
import dev.aetherfall.lwe.gather.Herder;
import dev.aetherfall.lwe.life.VillageLeisure;
import dev.aetherfall.lwe.music.GroupMusic;
import dev.aetherfall.lwe.sim.culture.OgreBook;
import dev.aetherfall.lwe.sim.culture.OgreCulture;
import dev.aetherfall.lwe.sim.culture.PetIncident;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.music.MusicMood;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Cultura dos ogros no mundo (item 13.4), dentro da rotina que já existe (nada de motor novo):
 * <ul>
 *   <li><b>Caça em grupo pequeno</b> (2 a 3 ogros): rastreiam, perseguem, cercam (cada um de um lado) e só então
 *       golpeiam. Só caçam bicho selvagem que já existe no mundo, nunca de estimação, com nome, na coleira, filhote,
 *       cercado, da criação da vila ou perto da casa de um jogador; nunca o último dos de perto; no máximo
 *       {@link OgreCulture#DAILY_KILLS} por dia. A carne é o que o bicho de verdade deixa, e vai para o estoque.</li>
 *   <li><b>Pesca com lança</b> na beira do rio/lago (os mesmos lugares do pescador da vila).</li>
 *   <li><b>Banquete</b> quando há comida guardada para todos: fogueira, tambor, palmas, canto grave, dança pesada, o
 *       contador de histórias conta uma história e todos comem. A música é do {@link GroupMusic}.</li>
 *   <li><b>Conversa do gato</b>: só se o gato do jogador morreu mesmo perto da aldeia ({@link PetIncident}). O mod
 *       nunca inventa morte nem sumiço, e os ogros nunca atacam bicho de estimação.</li>
 * </ul>
 */
public final class OgreLife {
    private OgreLife() {}

    public static final Key OGRE = Key.lwe("ogre");

    public static boolean isOgre(Persona p) {
        return p.species().equals(OGRE);
    }

    public static boolean isOgre(CivilianBody b) {
        return b.persona().map(OgreLife::isOgre).orElse(false);
    }

    /** O livro dos ogros (save próprio). */
    static Optional<OgreBook> book() {
        return LweServer.get().map(s -> OgreSavedData.get(s.server()).book());
    }

    static void dirty() {
        LweServer.get().ifPresent(s -> OgreSavedData.get(s.server()).setDirty());
    }

    // ------------------------------------------------------------------ papéis

    /** Ogros vivos de uma aldeia, do mais velho para o mais novo. */
    static List<Persona> ogresOf(WorldSim sim, Settlement s) {
        Map<UUID, Long> born = new HashMap<>();
        Map<UUID, Persona> by = new HashMap<>();
        for (UUID id : s.residents()) {
            Persona p = sim.personas().get(id).orElse(null);
            if (p == null || !p.alive() || !isOgre(p)) continue;
            born.put(id, p.bornTick());
            by.put(id, p);
        }
        List<Persona> out = new ArrayList<>();
        for (UUID id : OgreCulture.byAge(born)) out.add(by.get(id));
        return out;
    }

    static OgreCulture.Role roleOf(WorldSim sim, Settlement s, Persona p) {
        List<UUID> ids = ogresOf(sim, s).stream().map(Persona::id).toList();
        return OgreCulture.roles(ids).getOrDefault(p.id(), OgreCulture.Role.HUNTER);
    }

    // ------------------------------------------------------------------ trabalho: caça e pesca

    /** Uma caçada em andamento. */
    static final class Hunt {
        final UUID settlement;
        final List<UUID> hunters = new ArrayList<>(); // corpos (UUID da entidade)
        UUID prey;
        Vec3 lastSeen;
        OgreCulture.Phase phase = OgreCulture.Phase.TRACK;
        final long started;
        final Map<UUID, Long> nextHit = new HashMap<>();

        Hunt(UUID settlement, UUID prey, Vec3 at, long started) {
            this.settlement = settlement;
            this.prey = prey;
            this.lastSeen = at;
            this.started = started;
        }
    }

    private static final Map<UUID, Hunt> HUNTS = new LinkedHashMap<>(); // aldeia → caçada
    private static final Map<UUID, UUID> HUNTER = new HashMap<>();      // corpo → aldeia
    /** Caçada dura no máximo 2 minutos. */
    static final long HUNT_TICKS = 2400;
    /** Depois de procurar presa sem achar, a aldeia espera 1 minuto para procurar de novo. */
    private static final Map<UUID, Long> NO_PREY_UNTIL = new HashMap<>();
    /** Pesca com lança: quem está pescando e o próximo golpe. */
    private static final Map<UUID, Long> SPEAR_NEXT = new HashMap<>();

    /**
     * O trabalho do ogro quando a vila não tem outra tarefa para ele (a rotina chama no lugar de "andar à toa"). Falso
     * se não há o que fazer (aí a rotina segue como sempre). Guarda em posto de combate nunca é chamado.
     */
    public static boolean work(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, Persona p, long now) {
        if (!isOgre(p) || body.getTarget() != null || dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(body) || body.onDuty()) return false;
        Hunt h = HUNTS.get(home.id());
        if (h != null && h.hunters.contains(body.getUUID())) return hunt(body, level, sim, home, h, now);
        OgreCulture.Role role = roleOf(sim, home, p);
        if (role != OgreCulture.Role.FISHER && h == null && startHunt(body, level, sim, home, now)) return true;
        return spearFish(body, level, sim, home, now);
    }

    /** Monta o grupo de caça: este ogro e mais 1 ou 2 ogros livres da aldeia, perto. */
    static boolean startHunt(CivilianBody leader, ServerLevel level, WorldSim sim, Settlement home, long now) {
        Long wait = NO_PREY_UNTIL.get(home.id());
        if (wait != null && now < wait) return false;
        OgreBook book = book().orElse(null);
        if (book == null) return false;
        int killed = book.killsToday(home.id(), SimTime.day(now));
        if (killed >= OgreCulture.DAILY_KILLS) return false;
        List<CivilianBody> free = new ArrayList<>();
        free.add(leader);
        for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, leader.getBoundingBox().inflate(32, 8, 32),
                b -> b != leader && b.isAlive() && isOgre(b) && b.getTarget() == null && !b.onDuty()
                        && !dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(b) && !HUNTER.containsKey(b.getUUID()))) {
            Persona o = b.persona().orElse(null);
            if (o == null || sim.homeOf(o).map(s -> !s.id().equals(home.id())).orElse(true)) continue;
            if (sim.activityOf(o, now) != Activity.WORK || roleOf(sim, home, o) == OgreCulture.Role.FISHER) continue;
            free.add(b);
        }
        int n = OgreCulture.hunters(free.size());
        if (n == 0) return false;
        Animal prey = findPrey(level, home, leader.position(), killed);
        if (prey == null) {
            NO_PREY_UNTIL.put(home.id(), now + 1200);
            return false;
        }
        Hunt h = new Hunt(home.id(), prey.getUUID(), prey.position(), now);
        for (int i = 0; i < n; i++) {
            h.hunters.add(free.get(i).getUUID());
            HUNTER.put(free.get(i).getUUID(), home.id());
            SPEAR_NEXT.remove(free.get(i).getUUID());
        }
        HUNTS.put(home.id(), h);
        LivingWorld.LOG.info("Living World: 🍖 {} ogros de {} saem para caçar {}", n, home.name(),
                BuiltInRegistries.ENTITY_TYPE.getKey(prey.getType()).getPath());
        return true;
    }

    /** Presa possível perto da aldeia (só em chunks carregados), seguindo as regras de {@link OgreCulture#mayHunt}. */
    @Nullable
    static Animal findPrey(ServerLevel level, Settlement home, Vec3 from, int killedToday) {
        double range = home.radius() + 40;
        Vec3 c = new Vec3(home.center().x(), home.center().y(), home.center().z());
        Animal best = null;
        double bd = Double.MAX_VALUE;
        for (Animal a : level.getEntitiesOfClass(Animal.class, new net.minecraft.world.phys.AABB(c, c).inflate(range, 24, range), OgreLife::huntable)) {
            int same = level.getEntitiesOfClass(a.getClass(), a.getBoundingBox().inflate(24, 8, 24), x -> x.getType() == a.getType() && x.isAlive()).size();
            var prey = new OgreCulture.Prey(same, false, a.hasCustomName(), a.isLeashed(), a.isBaby(), nearPlayerHome(level, a), penned(level, a));
            if (!OgreCulture.mayHunt(prey, killedToday)) continue;
            // O criador de outra vila já foi buscar esse bicho: é dele.
            if (!level.getEntitiesOfClass(CivilianBody.class, a.getBoundingBox().inflate(48, 12, 48), b -> b.captureTarget() == a).isEmpty()) continue;
            double d = a.distanceToSqr(from);
            if (d < bd) { bd = d; best = a; }
        }
        return best;
    }

    /** Tipos que os ogros caçam: bichos de caça comuns. Nunca bicho que se doma (gato, lobo, papagaio, cavalo...). */
    static boolean huntable(Animal a) {
        if (!a.isAlive() || a instanceof TamableAnimal || a instanceof AbstractHorse) return false;
        if (Herder.isVillageAnimal(a)) return false;
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(a.getType()).getPath();
        return switch (id) {
            case "cow", "pig", "sheep", "rabbit", "goat", "chicken" -> true;
            default -> id.contains("deer") || id.contains("boar") || id.contains("moose") || id.contains("bison");
        };
    }

    /** Perto (32 blocos) da cama de algum jogador. */
    static boolean nearPlayerHome(ServerLevel level, Entity a) {
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            BlockPos bed = p.getRespawnPosition();
            if (bed != null && p.getRespawnDimension() == level.dimension() && bed.distSqr(a.blockPosition()) < 32 * 32) return true;
        }
        return false;
    }

    /** Cerca, portão ou muro a até 3 blocos: é bicho de alguém. */
    static boolean penned(ServerLevel level, Entity a) {
        BlockPos at = a.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, -1, -3), at.offset(3, 1, 3))) {
            if (!level.hasChunkAt(p)) continue;
            var b = level.getBlockState(p).getBlock();
            if (b instanceof FenceBlock || b instanceof FenceGateBlock || b instanceof WallBlock) return true;
        }
        return false;
    }

    /** Um passo de um caçador. */
    static boolean hunt(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, Hunt h, long now) {
        Entity e = level.getEntity(h.prey);
        Animal prey = e instanceof Animal a && a.isAlive() ? a : null;
        if (prey != null) {
            boolean seen = h.hunters.stream().map(level::getEntity).anyMatch(x -> x instanceof CivilianBody c
                    && c.distanceToSqr(prey) < 20 * 20 && c.hasLineOfSight(prey));
            if (seen) h.lastSeen = prey.position();
            double d = body.distanceTo(prey);
            int inPlace = 0;
            for (int i = 0; i < h.hunters.size(); i++) {
                if (level.getEntity(h.hunters.get(i)) instanceof CivilianBody c && c.position().distanceToSqr(ring(h, prey, i)) < 2.5 * 2.5) inPlace++;
            }
            if (body.getUUID().equals(h.hunters.get(0))) h.phase = OgreCulture.next(h.phase, true, seen, d, inPlace, h.hunters.size());
        } else {
            h.phase = OgreCulture.Phase.DONE;
        }
        if (h.phase == OgreCulture.Phase.DONE || now - h.started > HUNT_TICKS) {
            endHunt(home.id(), prey == null ? "presa caída ou perdida" : "tempo acabou");
            return false;
        }
        holdSpear(body);
        int idx = h.hunters.indexOf(body.getUUID());
        switch (h.phase) {
            case TRACK -> VillageLeisure.walk(body, level, h.lastSeen, 0.7f);
            case CHASE -> VillageLeisure.walk(body, level, prey.position(), 1.0f);
            case SURROUND -> VillageLeisure.walk(body, level, ring(h, prey, idx), 0.9f);
            case STRIKE -> {
                if (body.distanceToSqr(prey) > OgreCulture.STRIKE_AT * OgreCulture.STRIKE_AT) {
                    VillageLeisure.walk(body, level, prey.position(), 1.0f);
                } else {
                    body.getNavigation().stop();
                    body.getLookControl().setLookAt(prey);
                    Long next = h.nextHit.get(body.getUUID());
                    if (next == null || now >= next) {
                        h.nextHit.put(body.getUUID(), now + 20);
                        body.swing(InteractionHand.MAIN_HAND);
                        prey.hurt(level.damageSources().mobAttack(body), 6f);
                    }
                }
            }
            default -> {}
        }
        return true;
    }

    /** O lugar do caçador {@code i} na roda em volta da presa (3,5 blocos). */
    static Vec3 ring(Hunt h, Entity prey, int i) {
        double a = OgreCulture.surroundAngle(i, h.hunters.size(), (h.prey.getLeastSignificantBits() & 0xFF) / 256.0 * Math.PI * 2);
        return prey.position().add(Math.cos(a) * 3.5, 0, Math.sin(a) * 3.5);
    }

    static void endHunt(UUID settlement, String why) {
        Hunt h = HUNTS.remove(settlement);
        if (h == null) return;
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        for (UUID u : h.hunters) {
            HUNTER.remove(u);
            if (server != null) for (ServerLevel l : server.getAllLevels())
                if (l.getEntity(u) instanceof CivilianBody b) dropSpear(b);
        }
        LivingWorld.LOG.info("Living World: 🍖 fim da caçada ({})", why);
    }

    /**
     * O bicho caçado caiu: o que ele deixa (a carne de verdade, da tabela do próprio bicho) vai para o estoque da
     * aldeia em vez de ficar no chão.
     */
    public static void onDrops(LivingDropsEvent ev) {
        if (!(ev.getEntity() instanceof Animal a) || !(ev.getSource().getEntity() instanceof CivilianBody b)) return;
        UUID home = HUNTER.get(b.getUUID());
        if (home == null) return;
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        Settlement s = sim == null ? null : sim.communities().settlement(home).orElse(null);
        if (s == null) return;
        long now = a.level().getGameTime();
        int meat = 0;
        for (ItemEntity it : ev.getDrops()) {
            ItemStack st = it.getItem();
            var id = BuiltInRegistries.ITEM.getKey(st.getItem());
            sim.stockIn(s, Key.of(id.getNamespace(), id.getPath()), st.getCount(), StockReason.GATHERED, now);
            if (st.has(net.minecraft.core.component.DataComponents.FOOD)) meat += st.getCount();
        }
        ev.setCanceled(true);
        book().ifPresent(bk -> bk.killed(home, SimTime.day(now)));
        dirty();
        LweServer.get().ifPresent(LweServer::markDirty);
        LivingWorld.LOG.info("Living World: 🍖 ogros de {} caçaram {} ({} de comida para o estoque)", s.name(),
                BuiltInRegistries.ENTITY_TYPE.getKey(a.getType()).getPath(), meat);
        endHunt(home, "presa caçada");
    }

    /** Pesca com lança: vai até a beira, mira e golpeia a água; de vez em quando sai um peixe. */
    static boolean spearFish(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, long now) {
        List<BlockPos[]> spots = Fisher.standAndWater(level, home, now);
        if (spots.isEmpty()) return false;
        BlockPos[] s = spots.get(Math.floorMod(body.getUUID().hashCode(), spots.size()));
        Vec3 stand = Vec3.atBottomCenterOf(s[0]);
        if (body.position().distanceToSqr(stand) > 1.5) {
            body.releaseHands(CivilianBody.HANDS_SPEAR);
            body.walkExactlyTo(stand, 0.7f);
            return true;
        }
        body.getNavigation().stop();
        holdSpear(body);
        Vec3 water = Vec3.atCenterOf(s[1]);
        Vec3 near = stand.add(water.subtract(stand).normalize().scale(1.5));
        body.getLookControl().setLookAt(near.x, near.y - 0.5, near.z);
        body.busyHands(CivilianBody.HANDS_SPEAR, 80);
        Long next = SPEAR_NEXT.get(body.getUUID());
        if (next == null) { SPEAR_NEXT.put(body.getUUID(), now + 200 + body.getRandom().nextInt(200)); return true; }
        if (now < next) return true;
        SPEAR_NEXT.put(body.getUUID(), now + 300 + body.getRandom().nextInt(300));
        level.sendParticles(ParticleTypes.SPLASH, near.x, near.y, near.z, 12, 0.3, 0.1, 0.3, 0.1);
        level.playSound(null, near.x, near.y, near.z, SoundEvents.TRIDENT_HIT, SoundSource.NEUTRAL, 0.8f, 0.9f);
        if (body.getRandom().nextFloat() < 0.4f) {
            boolean salmon = body.getRandom().nextFloat() < 0.3f;
            sim.stockIn(home, Key.of("minecraft", salmon ? "salmon" : "cod"), 1, StockReason.GATHERED, now);
            level.playSound(null, near.x, near.y, near.z, SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.NEUTRAL, 1f, 0.8f);
        }
        return true;
    }

    /** A lança na mão (o tridente do jogo, só de enfeite: não cai, não se pega). */
    static void holdSpear(CivilianBody b) {
        if (b.getMainHandItem().is(Items.TRIDENT)) return;
        if (!b.getMainHandItem().isEmpty() && !b.getMainHandItem().is(Items.FISHING_ROD)) return; // não é nosso: não mexe
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
        b.setDropChance(EquipmentSlot.MAINHAND, 0f);
    }

    static void dropSpear(CivilianBody b) {
        if (b.getMainHandItem().is(Items.TRIDENT)) b.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        b.releaseHands(CivilianBody.HANDS_SPEAR);
    }

    /** Está numa caçada agora. */
    public static boolean hunting(CivilianBody b) {
        return HUNTER.containsKey(b.getUUID());
    }

    /** Saiu do trabalho (foi comer, dormir, lutar): larga a lança e a caçada. */
    public static void leave(CivilianBody b) {
        if (!SPEAR_NEXT.containsKey(b.getUUID()) && !HUNTER.containsKey(b.getUUID()) && b.hands() != CivilianBody.HANDS_SPEAR) return;
        SPEAR_NEXT.remove(b.getUUID());
        UUID h = HUNTER.remove(b.getUUID());
        if (h != null) {
            Hunt hunt = HUNTS.get(h);
            if (hunt != null) {
                hunt.hunters.remove(b.getUUID());
                if (hunt.hunters.isEmpty()) endHunt(h, "caçadores voltaram");
            }
        }
        dropSpear(b);
    }

    // ------------------------------------------------------------------ banquete

    /** Última conferência de banquete por aldeia. */
    private static final Map<UUID, Long> FEAST_CHECK = new HashMap<>();
    /** Histórias em andamento: aldeia → (próxima fala, índice, história). */
    private static final Map<UUID, long[]> STORY = new HashMap<>();
    private static final Map<UUID, UUID> FEAST_EVENT = new HashMap<>();

    /** A cada 10 s: aldeias com ogros e jogador perto conferem se é dia de banquete; histórias seguem. */
    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (now % 20 == 0) tellStories(level, now);
        if (now % 200 != 0) return;
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return;
        for (Iterator<Map.Entry<UUID, Hunt>> it = HUNTS.entrySet().iterator(); it.hasNext(); ) {
            Hunt h = it.next().getValue();
            if (now - h.started > HUNT_TICKS + 200) { it.remove(); h.hunters.forEach(HUNTER::remove); }
        }
        for (Settlement s : sim.communities().settlements()) {
            if (!dimensionOf(level, s)) continue;
            Vec3 c = new Vec3(s.center().x(), s.center().y(), s.center().z());
            if (!level.hasChunkAt(BlockPos.containing(c)) || level.getNearestPlayer(c.x, c.y, c.z, 96, false) == null) continue;
            Long last = FEAST_CHECK.get(s.id());
            if (last != null && now - last < 1200) continue;
            FEAST_CHECK.put(s.id(), now);
            tryFeast(level, sim, s, now, false);
        }
    }

    static boolean dimensionOf(ServerLevel level, Settlement s) {
        return dev.aetherfall.lwe.world.DimensionKeys.dimension(level).equals(s.center().dimension());
    }

    /** Comida que conta para o banquete: carne e peixe (crus ou assados) do estoque. */
    static int feastFood(Settlement s) {
        int n = 0;
        for (Key k : s.stockpile().items()) if (feastItem(k)) n += s.stockpile().count(k);
        return n;
    }

    static boolean feastItem(Key k) {
        String p = k.path();
        return k.namespace().equals("minecraft") && (p.equals("beef") || p.equals("porkchop") || p.equals("mutton") || p.equals("chicken")
                || p.equals("rabbit") || p.equals("cod") || p.equals("salmon") || p.startsWith("cooked_"));
    }

    /**
     * Começa o banquete se for a hora (folga ou refeição dos ogros) e houver comida para todos, ou se {@code force}
     * (comando de admin: ainda exige comida, mas não espera os dias). Devolve o motivo de não começar, ou vazio.
     */
    public static Optional<String> tryFeast(ServerLevel level, WorldSim sim, Settlement s, long now, boolean force) {
        List<Persona> ogres = ogresOf(sim, s);
        if (ogres.isEmpty()) return Optional.of("essa aldeia não tem ogros");
        if (FEAST_EVENT.containsKey(s.id()) && GroupMusic.ofSettlement(s.id()).isPresent()) return Optional.of("já tem banquete");
        Activity a = sim.activityOf(ogres.get(0), now);
        if (!force && a != Activity.LEISURE && a != Activity.EAT) return Optional.of("não é hora de folga");
        OgreBook book = book().orElse(null);
        if (book == null) return Optional.of("save dos ogros indisponível");
        long day = SimTime.day(now);
        int food = feastFood(s);
        boolean due = force ? food >= OgreCulture.feastCost(ogres.size()) : OgreCulture.feastDue(day, book.village(s.id()).lastFeastDay(), food, ogres.size());
        if (!due) return Optional.of("sem comida guardada para todos (" + food + " de " + OgreCulture.feastCost(ogres.size()) + ") ou banquete recente");
        Vec3 fire = VillageLeisure.gatheringOf(level, s, now);
        List<CivilianBody> crowd = new ArrayList<>();
        for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, new net.minecraft.world.phys.AABB(fire, fire).inflate(s.radius() + 8, 8, s.radius() + 8),
                b -> b.isAlive() && !b.isChild() && b.getTarget() == null && !b.onDuty() && !dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(b))) {
            Persona p = b.persona().orElse(null);
            if (p == null || sim.homeOf(p).map(h -> !h.id().equals(s.id())).orElse(true)) continue;
            Activity pa = sim.activityOf(p, now);
            if (pa == Activity.SLEEP) continue;
            crowd.add(b);
        }
        if (crowd.stream().noneMatch(OgreLife::isOgre)) return Optional.of("nenhum ogro por perto agora");
        // O tambor é do ogro tamborileiro (se estiver aqui): ele vai na frente da lista dos que podem tocar.
        Optional<UUID> ev = GroupMusic.start(level, fire, MusicMood.FEAST, crowd, 2400, "banquete dos ogros de " + s.name(), s.id());
        if (ev.isEmpty()) return Optional.of("já tem música tocando perto");
        // Gasta a comida do banquete e todos comem.
        int cost = OgreCulture.feastCost(ogres.size()), left = cost;
        for (Key k : List.copyOf(s.stockpile().items())) {
            if (left <= 0 || !feastItem(k)) continue;
            left -= sim.stockOut(s, k, Math.min(left, s.stockpile().count(k)), StockReason.CONSUMED, now);
        }
        for (CivilianBody b : crowd) b.persona().ifPresent(p -> { if (p.needs().hunger() > 0.05f && sim.eat(p, now) > 0) b.startEating(80); });
        book.feasted(s.id(), day);
        dirty();
        FEAST_EVENT.put(s.id(), ev.get());
        STORY.put(s.id(), new long[] {now + 200, 0, Math.floorMod(day, OgreCulture.STORIES.size())});
        level.sendParticles(ParticleTypes.FLAME, fire.x, fire.y + 0.5, fire.z, 10, 0.4, 0.3, 0.4, 0.01);
        LivingWorld.LOG.info("Living World: 🍖 banquete dos ogros em {}: {} pessoas, {} de comida", s.name(), crowd.size(), cost - Math.max(0, left));
        return Optional.empty();
    }

    /** O contador de histórias fala para quem está perto (24 blocos), uma frase a cada 5 s; entre as histórias, o canto. */
    static void tellStories(ServerLevel level, long now) {
        if (STORY.isEmpty()) return;
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return;
        for (Iterator<Map.Entry<UUID, long[]>> it = STORY.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            long[] st = en.getValue();
            if (now < st[0]) continue;
            Settlement s = sim.communities().settlement(en.getKey()).orElse(null);
            if (s == null || !dimensionOf(level, s) || GroupMusic.ofSettlement(s.id()).isEmpty()) { it.remove(); continue; }
            List<String> story = OgreCulture.STORIES.get((int) st[2]);
            Persona teller = storyteller(sim, s);
            String line;
            if (st[1] < story.size()) line = story.get((int) st[1]);
            else if (st[1] < story.size() + 2) line = OgreCulture.CHANTS.get((int) Math.floorMod(now / 100, OgreCulture.CHANTS.size()));
            else { it.remove(); continue; }
            st[1]++;
            st[0] = now + 100;
            say(level, s, teller == null ? "Ogro" : teller.name(), line);
        }
    }

    @Nullable
    static Persona storyteller(WorldSim sim, Settlement s) {
        List<Persona> ogres = ogresOf(sim, s);
        Map<UUID, OgreCulture.Role> roles = OgreCulture.roles(ogres.stream().map(Persona::id).toList());
        for (Persona p : ogres) if (roles.get(p.id()) == OgreCulture.Role.STORYTELLER) return p;
        return ogres.isEmpty() ? null : ogres.get(0);
    }

    /** Fala do ogro no chat de quem está perto da fogueira (até 24 blocos). */
    static void say(ServerLevel level, Settlement s, String who, String line) {
        // Balão sobre o ogro que conta (alinhamento A11: conversa entre NPCs não vai para o chat).
        Vec3 c = new Vec3(s.center().x(), s.center().y(), s.center().z());
        for (var b : level.getEntitiesOfClass(dev.aetherfall.lwe.entity.CivilianBody.class, new net.minecraft.world.phys.AABB(
                c, c).inflate(s.radius() + 16, 24, s.radius() + 16), b -> b.persona().map(p -> p.name().equals(who)).orElse(false))) {
            dev.aetherfall.lwe.talk.Bubble.say(b, line, 5);
            return;
        }
    }

    // ------------------------------------------------------------------ bicho de estimação

    /**
     * Um bicho de estimação de jogador morreu perto (raio + 16) de uma aldeia com ogros: guarda o acontecimento
     * real, com a causa de verdade. É só isso que permite a conversa do gato.
     */
    public static void onDeath(LivingDeathEvent ev) {
        if (!(ev.getEntity() instanceof TamableAnimal pet) || !(pet.level() instanceof ServerLevel level) || !pet.isTame()) return;
        UUID owner = pet.getOwnerUUID();
        if (owner == null) return;
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return;
        var where = dev.aetherfall.lwe.world.DimensionKeys.location(level, pet.position());
        for (Settlement s : sim.communities().settlements()) {
            if (!s.center().dimension().equals(where.dimension()) || s.center().horizontalDistance(where) > s.radius() + 16) continue;
            if (ogresOf(sim, s).isEmpty()) continue;
            String kind = BuiltInRegistries.ENTITY_TYPE.getKey(pet.getType()).getPath();
            String name = pet.hasCustomName() ? pet.getCustomName().getString() : "";
            String cause = ev.getSource().getLocalizedDeathMessage(pet).getString();
            book().ifPresent(b -> b.petIncident(new PetIncident(owner, s.id(), kind, name, cause, SimTime.day(level.getGameTime()), false)));
            dirty();
            LivingWorld.LOG.info("Living World: 🐾 bicho de estimação ({}) morreu perto de {}: {}", kind, s.name(), cause);
            return;
        }
    }

    /** Conversas do gato esperando o próximo passo: jogador → (próxima fala, índice, ogro). */
    private static final Map<UUID, Object[]> CAT_TALK = new HashMap<>();
    /** Bigodes oferecidos e ainda não respondidos: jogador → nome do gato. */
    private static final Map<UUID, String> WHISKERS = new HashMap<>();

    /**
     * O jogador clicou num ogro. Se houve mesmo um gato dele morto perto desta aldeia e o ogro ainda não contou,
     * começa a conversa do gato (e o clique é usado). Senão, falso: a conversa normal segue.
     */
    public static boolean onTalk(ServerPlayer player, CivilianBody body) {
        Persona p = body.persona().orElse(null);
        if (p == null || !isOgre(p)) return false;
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        Settlement home = sim == null ? null : sim.homeOf(p).orElse(null);
        if (home == null || CAT_TALK.containsKey(player.getUUID())) return CAT_TALK.containsKey(player.getUUID());
        OgreBook book = book().orElse(null);
        if (book == null) return false;
        PetIncident cat = book.untold(player.getUUID(), home.id()).filter(PetIncident::isCat).orElse(null);
        if (cat == null) return false;
        book.told(cat);
        dirty();
        CAT_TALK.put(player.getUUID(), new Object[] {player.serverLevel().getGameTime(), 0, p.name(), cat.name()});
        body.getLookControl().setLookAt(player);
        return true;
    }

    /** Anda as conversas do gato (uma fala a cada 3 s). */
    public static void tickTalks(net.minecraft.server.MinecraftServer server) {
        if (CAT_TALK.isEmpty()) return;
        long now = server.overworld().getGameTime();
        for (Iterator<Map.Entry<UUID, Object[]>> it = CAT_TALK.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            Object[] st = en.getValue();
            if (now < (long) st[0]) continue;
            ServerPlayer pl = server.getPlayerList().getPlayer(en.getKey());
            if (pl == null) { it.remove(); continue; }
            int i = (int) st[1];
            String ogre = (String) st[2];
            pl.sendSystemMessage(Component.literal("[" + ogre + "] ").withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(OgreCulture.CAT_LINES.get(i)).withStyle(ChatFormatting.WHITE)));
            st[1] = i + 1;
            st[0] = now + 60;
            if (i + 1 >= OgreCulture.CAT_LINES.size()) {
                it.remove();
                WHISKERS.put(pl.getUUID(), (String) st[3]);
                MutableComponent m = Component.literal("   ");
                m.append(button("[Aceitar os bigodes]", "/ogro bigodes aceitar", "Ganhar os bigodes do gato"));
                m.append(" ").append(button("[Não, obrigado]", "/ogro bigodes recusar", "Recusar"));
                pl.sendSystemMessage(m);
            }
        }
    }

    static MutableComponent button(String label, String command, String hover) {
        return Component.literal(label).withStyle(s -> s.withColor(ChatFormatting.GREEN).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }

    /** Resposta à oferta dos bigodes (uma vez só por conversa). */
    public static String whiskers(ServerPlayer player, boolean accept) {
        String cat = WHISKERS.remove(player.getUUID());
        if (cat == null) return "Nenhum ogro te ofereceu bigodes.";
        if (!accept) return "O ogro guarda os bigodes de volta. \"Mais pra ogro.\"";
        ItemStack s = new ItemStack(Items.STRING, 2);
        s.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                Component.literal(cat.isEmpty() ? "Bigodes do gato" : "Bigodes de " + cat).withStyle(ChatFormatting.ITALIC));
        if (!player.getInventory().add(s)) player.drop(s, false);
        return "Você recebeu os bigodes. O ogro parece orgulhoso.";
    }

    // ------------------------------------------------------------------ diagnóstico e testes

    public static String culture(WorldSim sim, Settlement s, long now) {
        List<Persona> ogres = ogresOf(sim, s);
        if (ogres.isEmpty()) return s.name() + ": sem ogros.";
        Map<UUID, OgreCulture.Role> roles = OgreCulture.roles(ogres.stream().map(Persona::id).toList());
        StringBuilder sb = new StringBuilder(s.name() + ": " + ogres.size() + " ogros");
        for (Persona p : ogres) sb.append("\n- ").append(p.name()).append(": ").append(roleName(roles.get(p.id())));
        OgreBook b = book().orElse(null);
        long day = SimTime.day(now);
        if (b != null) {
            long last = b.village(s.id()).lastFeastDay();
            sb.append("\nÚltimo banquete: ").append(last < 0 ? "nunca" : "dia " + last + " (hoje é " + day + ")");
            sb.append("\nCaça hoje: ").append(b.killsToday(s.id(), day)).append(" de ").append(OgreCulture.DAILY_KILLS);
        }
        sb.append("\nComida para banquete no estoque: ").append(feastFood(s)).append(" (precisa ").append(OgreCulture.feastCost(ogres.size())).append(")");
        Hunt h = HUNTS.get(s.id());
        sb.append("\nCaçada agora: ").append(h == null ? "nenhuma" : h.hunters.size() + " caçadores, etapa " + h.phase);
        return sb.toString();
    }

    static String roleName(OgreCulture.Role r) {
        return switch (r) {
            case CHIEF -> "chefe do banquete";
            case DRUMMER -> "tambor";
            case STORYTELLER -> "contador de histórias";
            case HUNTER -> "caçador";
            case FISHER -> "pescador de lança";
            case COOK -> "cozinheiro";
        };
    }

    public static String status(WorldSim sim, long now) {
        StringBuilder sb = new StringBuilder();
        int villages = 0;
        for (Settlement s : sim.communities().settlements()) {
            List<Persona> o = ogresOf(sim, s);
            if (o.isEmpty()) continue;
            villages++;
            Hunt h = HUNTS.get(s.id());
            sb.append("\n- ").append(s.name()).append(": ").append(o.size()).append(" ogros, comida ").append(feastFood(s))
                    .append(h == null ? "" : ", caçando").append(GroupMusic.ofSettlement(s.id()).isPresent() ? ", banquete agora" : "");
        }
        OgreBook b = book().orElse(null);
        int pets = b == null ? 0 : b.pets().size();
        return villages + " aldeias com ogros, " + HUNTS.size() + " caçadas, " + pets + " acontecimentos com bichos de estimação" + sb;
    }

    public static Optional<PetIncident> untold(UUID player, UUID settlement) {
        return book().flatMap(b -> b.untold(player, settlement));
    }

    public static void reset() {
        HUNTS.clear();
        HUNTER.clear();
        NO_PREY_UNTIL.clear();
        SPEAR_NEXT.clear();
        FEAST_CHECK.clear();
        STORY.clear();
        FEAST_EVENT.clear();
        CAT_TALK.clear();
        WHISKERS.clear();
    }
}
