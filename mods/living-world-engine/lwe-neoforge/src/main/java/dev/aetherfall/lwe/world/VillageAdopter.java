package dev.aetherfall.lwe.world;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.LifeBook;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Founding;
import dev.aetherfall.lwe.sim.settlement.FoundingDef;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Vilas que já existiam no mundo entram no sistema (resposta do dono, 2026-12-15: o mod entra num mundo que já existe).
 *
 * <p><b>Como acha:</b> pelas estruturas de vila do jogo (tag {@code #minecraft:village}, e as de mods cujo nome tem
 * "village") nos chunks já carregados perto dos jogadores. Nunca carrega chunk. A vila só entra quando o pedaço dela
 * em volta do centro está carregado (para contar as camas e os moradores de verdade).
 *
 * <p><b>Sem quebrar nem duplicar:</b> nenhum bloco é mexido. Cada villager do jogo ganha uma Persona (memória,
 * profissão, facção) ligada a ele; o próprio villager continua sendo o corpo (com as trocas, a casa e a cama dele), e o
 * mod não cria outro corpo para essa Persona. As camas que as casas já têm contam como camas da vila; a vila ganha a
 * mesma reserva de comida de um povoado recém-fundado. Villager que morre vira morte na simulação (e túmulo); villager
 * que nasce depois (procriação do jogo) entra como morador na passada seguinte.
 *
 * <p><b>Vila vazia</b> (todo mundo virou zumbi): entra como ruína; um grupo novo pode ocupá-la depois.
 */
public final class VillageAdopter {
    /** Marca no villager do jogo: a Persona dele (para não adotar duas vezes). */
    public static final String TAG = "lwe_persona";
    /** Raio (em chunks) em volta de cada jogador onde se procura vila. */
    static final int SCAN_CHUNKS = 8;

    private final MinecraftServer server;
    private final WorldSim sim;
    private static boolean listening;

    public VillageAdopter(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:adopt", 20 * 30, 9, this::pass);
        if (!listening) {
            listening = true;
            NeoForge.EVENT_BUS.addListener(VillageAdopter::onDeath);
        }
        // A Persona nativa já tem corpo: o villager do jogo. O mod não cria outro.
        dev.aetherfall.lwe.embodiment.EmbodimentManager.placedElsewhere(id -> sim.life().book().isNative(id));
    }

    private boolean pass(long now, Budget budget) {
        if (!LweConfig.FOUNDING_ADOPT.get()) return true;
        for (ServerPlayer p : server.overworld().players()) {
            if (p.isSpectator()) continue;
            ServerLevel level = p.serverLevel();
            ChunkPos c = p.chunkPosition();
            for (int dx = -SCAN_CHUNKS; dx <= SCAN_CHUNKS; dx++) {
                for (int dz = -SCAN_CHUNKS; dz <= SCAN_CHUNKS; dz++) {
                    if (!budget.hasTime()) return false;
                    LevelChunk chunk = level.getChunkSource().getChunkNow(c.x + dx, c.z + dz);
                    if (chunk == null) continue;
                    for (Map.Entry<Structure, StructureStart> e : chunk.getAllStarts().entrySet()) {
                        StructureStart start = e.getValue();
                        if (start == null || !start.isValid() || !village(level, e.getKey())) continue;
                        long key = start.getChunkPos().toLong();
                        if (sim.life().book().structureAdopted(key)) continue;
                        adopt(level, start, key, now).ifPresent(s -> LivingWorld.LOG.info(
                                "Living World: a vila antiga em {} entrou no sistema como {} ({} moradores)",
                                s.center(), s.name(), s.residentList().size()));
                    }
                }
            }
        }
        refreshNatives(now);
        return true;
    }

    static boolean village(ServerLevel level, Structure s) {
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        if (reg.wrapAsHolder(s).is(StructureTags.VILLAGE)) return true;
        var id = reg.getKey(s);
        return id != null && id.getPath().contains("village") && !id.getPath().contains("pillager");
    }

    /** Adota a vila que começa em {@code start}, se o miolo dela está carregado e não há povoado do mod em cima. */
    public Optional<Settlement> adopt(ServerLevel level, StructureStart start, long key, long now) {
        BoundingBox box = start.getBoundingBox();
        BlockPos center = box.getCenter();
        // Só com o miolo carregado (raio de 48 blocos em volta do centro): para contar camas e gente de verdade.
        for (int dx = -48; dx <= 48; dx += 16) for (int dz = -48; dz <= 48; dz += 16)
            if (!level.hasChunk((center.getX() + dx) >> 4, (center.getZ() + dz) >> 4)) return Optional.empty();
        Location here = DimensionKeys.location(level, net.minecraft.world.phys.Vec3.atBottomCenterOf(center));
        if (!Founding.farFromSettlements(sim.communities(), here, 96)) {
            // Já tem povoado do mod ali (fundado em cima, ou adotado antes de existir o registro): só marca.
            sim.life().book().adopt(new LifeBook.Adopted(new UUID(0, key), key, 0, 0, now));
            return Optional.empty();
        }
        Optional<FoundingDef> def = LweServer.foundingDefinitions().stream()
                .filter(d -> d.members().stream().anyMatch(m -> m.species().equals(Key.lwe("villager")))).findFirst();
        if (def.isEmpty()) return Optional.empty();
        // O chão do centro (a estrutura começa embaixo da terra).
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.getX(), center.getZ());
        Location loc = DimensionKeys.location(level, new net.minecraft.world.phys.Vec3(center.getX() + 0.5, y, center.getZ() + 0.5));
        int radius = Math.max(32, Math.min(96, Math.max(box.getXSpan(), box.getZSpan()) / 2 + 8));
        String name = Founding.name(def.get(), sim.communities(), new SplittableRandom(key));
        Settlement s = new Settlement(UUID.nameUUIDFromBytes(("lwe-adopted:" + key).getBytes()), name, Optional.of(def.get().faction()),
                loc, radius, List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        int[] bedsHouses = beds(level, start);
        sim.life().book().adopt(new LifeBook.Adopted(s.id(), key, bedsHouses[0], bedsHouses[1], now));
        int people = 0;
        for (Villager v : level.getEntitiesOfClass(Villager.class, aabb(box).inflate(16))) if (adoptVillager(s, v, now)) people++;
        if (people == 0) {
            s.setEmptySince(now - dev.aetherfall.lwe.world.Founder.RUIN_MIN_AGE); // vila vazia: ruína que pode ser ocupada
        } else {
            // A reserva de comida de um povoado novo (os moradores comem do estoque; a vila antiga não tinha um).
            int days = Math.max(1, def.get().provisionDays());
            sim.stockIn(s, def.get().provision(), Math.min(512, people * days), StockReason.ADMIN, now);
        }
        LweServer.get().flatMap(LweServer::surveyor).ifPresent(sv -> sv.requestNow(s));
        LweServer.get().ifPresent(LweServer::markDirty);
        return Optional.of(s);
    }

    /** Camas (contando a cabeceira) e casas (peças com cama) da estrutura, só em chunks carregados. */
    static int[] beds(ServerLevel level, StructureStart start) {
        int beds = 0, houses = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (StructurePiece piece : start.getPieces()) {
            BoundingBox b = piece.getBoundingBox();
            int here = 0;
            for (int x = b.minX(); x <= b.maxX(); x++) for (int z = b.minZ(); z <= b.maxZ(); z++) {
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                for (int y = b.minY(); y <= b.maxY(); y++) {
                    BlockState st = level.getBlockState(m.set(x, y, z));
                    if (st.is(BlockTags.BEDS) && st.getValue(BedBlock.PART) == BedPart.HEAD) here++;
                }
            }
            beds += here;
            if (here > 0) houses++;
        }
        return new int[] {beds, houses};
    }

    /** O villager do jogo vira morador: uma Persona ligada a ele (ele continua sendo o corpo). */
    boolean adoptVillager(Settlement s, Villager v, long now) {
        if (v.isBaby() || v.getPersistentData().hasUUID(TAG)) return false;
        Location at = DimensionKeys.location((ServerLevel) v.level(), v.position());
        String name = v.hasCustomName() ? v.getCustomName().getString() : name(v.getUUID());
        Optional<Persona> created = sim.createPersona(name, Key.lwe("villager"), s.faction(), at, now);
        if (created.isEmpty()) return false;
        Persona p = created.get();
        sim.assignProfession(p, profession(v.getVillagerData().getProfession()));
        sim.moveIn(s, p);
        sim.life().book().addNative(p.id(), v.getUUID());
        v.getPersistentData().putUUID(TAG, p.id());
        return true;
    }

    private static final String[] SYLLABLES = {"ar", "be", "ka", "lo", "mi", "nor", "ra", "sel", "tu", "vin", "do", "gra", "il", "ma", "zu"};

    /** Nome de quem não tinha (fixo por villager: o mesmo villager sempre ganharia o mesmo nome). */
    static String name(UUID entity) {
        java.util.SplittableRandom r = new java.util.SplittableRandom(entity.getMostSignificantBits() ^ entity.getLeastSignificantBits());
        StringBuilder b = new StringBuilder();
        for (int i = 0, n = 2 + r.nextInt(2); i < n; i++) b.append(SYLLABLES[r.nextInt(SYLLABLES.length)]);
        return Character.toUpperCase(b.charAt(0)) + b.substring(1);
    }

    /** Profissão do jogo → a nossa mais parecida. */
    static Key profession(VillagerProfession prof) {
        return Key.lwe(switch (prof.name()) {
            case "farmer" -> "farmer";
            case "fisherman" -> "fisher";
            case "shepherd", "leatherworker" -> "herder";
            case "butcher" -> "cook";
            case "armorer", "weaponsmith", "toolsmith" -> "smith";
            case "mason" -> "builder";
            case "cartographer", "librarian", "cleric" -> "trader";
            default -> "gatherer"; // sem profissão, bobo da vila, flecheiro
        });
    }

    /**
     * De tempo em tempo: a Persona nativa vai para onde o villager dela está (memória e boatos no lugar certo), e
     * villager novo (nasceu na vila) vira morador.
     */
    void refreshNatives(long now) {
        for (var a : sim.life().book().adopted()) {
            Settlement s = sim.communities().settlement(a.settlement()).orElse(null);
            if (s == null) continue;
            ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
            if (level == null) continue;
            BlockPos c = DimensionKeys.blockPos(s.center());
            if (!level.hasChunk(c.getX() >> 4, c.getZ() >> 4)) continue;
            int alive = 0;
            for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(c).inflate(s.radius(), 32, s.radius()))) {
                if (!v.getPersistentData().hasUUID(TAG)) {
                    if (!v.isBaby() && alive < s.tier().maxResidents() && adoptVillager(s, v, now)) alive++;
                    continue;
                }
                UUID pid = v.getPersistentData().getUUID(TAG);
                sim.personas().get(pid).filter(Persona::alive).ifPresent(p ->
                        sim.movePersona(p, DimensionKeys.location(level, v.position())));
                alive++;
            }
        }
    }

    /** Villager nativo morreu: a Persona morre junto (vai para o cemitério da vila). */
    static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof Villager v) || v.level().isClientSide || !v.getPersistentData().hasUUID(TAG)) return;
        UUID pid = v.getPersistentData().getUUID(TAG);
        LweServer.get().flatMap(LweServer::sim).ifPresent(w -> w.personas().get(pid).filter(Persona::alive)
                .ifPresent(p -> w.killPersona(p, v.level().getGameTime())));
    }

    private static AABB aabb(BoundingBox b) {
        return new AABB(b.minX(), b.minY(), b.minZ(), b.maxX() + 1, b.maxY() + 1, b.maxZ() + 1);
    }
}
