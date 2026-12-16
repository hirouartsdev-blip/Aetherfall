package dev.aetherfall.lwe.world;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.build.BuildPlacer;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.settlement.Founding;
import dev.aetherfall.lwe.sim.settlement.FoundingDef;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.Predicate;

/**
 * Povoados que surgem sozinhos. De tempos em tempos, perto de um jogador (mas fora da vista dele), procura um
 * lugar já carregado: chão firme e seco, quase plano, sem nenhuma construção de jogador em volta e longe das
 * outras vilas. O tipo de povoado sai do bioma (arquivos em {@code founding/}). Nunca carrega chunk (regra 16).
 */
public final class Founder {
    /** Tentativas de lugar por rodada; cada uma olha umas 80 colunas. */
    static final int TRIES = 8;
    /** Raio olhado em volta do lugar: plano e sem nada de jogador. */
    static final int CHECK_RADIUS = 14;
    static final int MAX_SLOPE = 5;
    /** Quantos blocos estranhos (enfeites de mods) a volta tolera antes de achar que é construção. */
    static final int ODD_LIMIT = 10;
    static final int RADIUS = 64;

    private final MinecraftServer server;
    private final WorldSim sim;
    private final SplittableRandom random = new SplittableRandom();
    private long nextTry = -1;

    public Founder(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:founding", 20 * 30, 17, this::slice);
    }

    private boolean slice(long now, Budget budget) {
        if (!LweConfig.FOUNDING_ENABLED.get()) return true;
        if (nextTry < 0) nextTry = now + interval();
        if (now < nextTry) return true;
        nextTry = now + interval();
        attempt(now).ifPresent(s -> LivingWorld.LOG.info("Living World: surgiu o povoado {} ({}) em {}", s.name(),
                s.faction().map(Object::toString).orElse("-"), s.center()));
        return true;
    }

    private static long interval() {
        return LweConfig.FOUNDING_INTERVAL_MINUTES.get() * 60L * 20L;
    }

    /** Uma rodada: escolhe um jogador e tenta achar lugar perto dele. */
    public Optional<Settlement> attempt(long now) {
        List<FoundingDef> defs = LweServer.foundingDefinitions();
        if (defs.isEmpty()) return Optional.empty();
        // Primeiro, ruínas: um grupo novo ocupa uma vila vazia (as ruínas contam no limite de vilas, e o mundo não
        // se enche de vilas abandonadas).
        Optional<Settlement> resettled = resettleRuin(defs, now);
        if (resettled.isPresent()) return resettled;
        if (sim.communities().settlements().size() >= LweConfig.FOUNDING_MAX_SETTLEMENTS.get()) return Optional.empty();
        List<ServerPlayer> players = new ArrayList<>(server.overworld().players().stream().filter(p -> !p.isSpectator()).toList());
        if (players.isEmpty()) return Optional.empty();
        ServerPlayer who = players.get(random.nextInt(players.size()));
        for (int i = 0; i < TRIES; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            int min = LweConfig.FOUNDING_PLAYER_MIN.get(), max = Math.max(min + 1, LweConfig.FOUNDING_PLAYER_MAX.get());
            double d = min + random.nextDouble() * (max - min);
            BlockPos at = BlockPos.containing(who.getX() + Math.cos(a) * d, 0, who.getZ() + Math.sin(a) * d);
            Location here = DimensionKeys.location(server.overworld(), net.minecraft.world.phys.Vec3.atBottomCenterOf(at));
            if (Founding.inRegion(sim.communities(), here, LweConfig.FOUNDING_REGION_SIZE.get()) >= LweConfig.FOUNDING_MAX_PER_REGION.get()) {
                lastReason = "região já tem " + LweConfig.FOUNDING_MAX_PER_REGION.get() + " povoados";
                continue;
            }
            Optional<Settlement> s = tryAt(server.overworld(), at, defs, now).map(Result::settlement);
            if (s.isPresent()) return s;
        }
        return Optional.empty();
    }

    /** Tempo mínimo vazia antes de alguém ocupar (3 dias de jogo): a vila não "renasce" logo depois de morrer. */
    static final long RUIN_MIN_AGE = 3L * 24000L;

    /**
     * Um grupo novo ocupa a ruína mais antiga que esteja carregada e fora da vista dos jogadores. O tipo de grupo
     * sai do bioma da ruína.
     */
    public Optional<Settlement> resettleRuin(List<FoundingDef> defs, long now) {
        List<Settlement> ruins = ruins(now);
        return ruins.isEmpty() ? Optional.empty() : occupy(server.overworld(), ruins.get(0), defs, now);
    }

    /** Ruínas que um grupo pode ocupar agora (carregadas, fora da vista), da mais antiga para a mais nova. */
    public List<Settlement> ruins(long now) {
        List<Settlement> out = new ArrayList<>();
        for (Settlement s : sim.communities().settlements()) if (whyNotRuin(s, now).isEmpty()) out.add(s);
        out.sort(java.util.Comparator.comparingLong(Settlement::emptySince));
        return out;
    }

    /** Por que um grupo não pode ocupar {@code s} agora; vazio: pode. */
    public Optional<String> whyNotRuin(Settlement s, long now) {
        if (!s.abandoned()) return Optional.of("não está vazia");
        if (Founding.ruinAge(s, now) < RUIN_MIN_AGE) return Optional.of("vazia há pouco tempo");
        ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
        if (level == null || level != server.overworld()) return Optional.of("fora do mundo normal");
        BlockPos c = BlockPos.containing(s.center().x(), s.center().y(), s.center().z());
        if (!level.hasChunk(c.getX() >> 4, c.getZ() >> 4)) return Optional.of("área não carregada");
        for (ServerPlayer p : level.players()) {
            double dx = p.getX() - c.getX(), dz = p.getZ() - c.getZ();
            if (!p.isSpectator() && dx * dx + dz * dz < sq(LweConfig.FOUNDING_PLAYER_MIN.get())) return Optional.of("jogador perto");
        }
        return Optional.empty();
    }

    /** Um grupo do bioma da ruína ocupa a ruína. */
    public Optional<Settlement> occupy(ServerLevel level, Settlement ruin, List<FoundingDef> defs, long now) {
        BlockPos c = BlockPos.containing(ruin.center().x(), ruin.center().y(), ruin.center().z());
        Optional<FoundingDef> def = Founding.pick(defs, matches(level.getBiome(c)), random);
        if (def.isEmpty()) {
            lastReason = "nenhum tipo de povoado combina com o bioma da ruína " + ruin.name();
            return Optional.empty();
        }
        Optional<Settlement> s = Founding.resettle(sim, def.get(), ruin, now);
        s.ifPresent(r -> {
            LivingWorld.LOG.info("Living World: {} ocuparam as ruínas de {} em {}", def.get().faction(), r.name(), r.center());
            LweServer.get().flatMap(LweServer::surveyor).ifPresent(sv -> sv.requestNow(r));
            LweServer.get().ifPresent(LweServer::markDirty);
        });
        if (s.isEmpty()) lastReason = "limite de NPCs ou facção ausente ao ocupar " + ruin.name();
        return s;
    }

    public record Result(Settlement settlement, FoundingDef def) {}

    /** Tenta fundar exatamente aqui (comando de administrador também usa). */
    public Optional<Result> tryAt(ServerLevel level, BlockPos column, List<FoundingDef> defs, long now) {
        return tryAt(level, column, defs, now, false);
    }

    /** {@code admin}: comando de administrador, que pode fundar perto de jogadores (o surgimento natural nunca). */
    public Optional<Result> tryAt(ServerLevel level, BlockPos column, List<FoundingDef> defs, long now, boolean admin) {
        Optional<String> why = admin ? adminWhyNot(level, column) : whyNot(level, column);
        if (why.isPresent()) { lastReason = why.get(); return Optional.empty(); }
        // O chão de verdade: desce por tronco e ar até a terra (numa floresta, a altura do mapa é a copa).
        BlockPos ground = new BlockPos(column.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ()) - 1, column.getZ());
        while (ground.getY() > level.getMinBuildHeight() && (level.getBlockState(ground).isAir() || BuildPlacer.tree(level.getBlockState(ground))))
            ground = ground.below();
        BlockPos center = ground.above();
        Location loc = DimensionKeys.location(level, net.minecraft.world.phys.Vec3.atBottomCenterOf(center));
        Holder<Biome> biome = level.getBiome(center);
        Optional<FoundingDef> def = Founding.pick(defs, matches(biome), random);
        if (def.isEmpty()) {
            lastReason = "nenhum tipo de povoado combina com o bioma " + biome.unwrapKey().map(k -> k.location().toString()).orElse("?");
            return Optional.empty();
        }
        String name = Founding.name(def.get(), sim.communities(), random);
        Optional<Settlement> s = Founding.found(sim, def.get(), loc, RADIUS, name, now);
        if (s.isEmpty()) {
            lastReason = "limite de NPCs ou facção ausente (" + sim.personas().size() + " de " + sim.config().maxPersonas() + " NPCs)";
            return Optional.empty();
        }
        LweServer.get().flatMap(LweServer::surveyor).ifPresent(sv -> sv.requestNow(s.get()));
        LweServer.get().ifPresent(LweServer::markDirty);
        return Optional.of(new Result(s.get(), def.get()));
    }

    private String lastReason = "";

    /** Por que a última tentativa de {@link #tryAt} não fundou nada. */
    public String lastReason() { return lastReason; }

    /** Por que não dá para fundar aqui; vazio: dá. */
    public Optional<String> whyNot(ServerLevel level, BlockPos column) {
        int cx = column.getX(), cz = column.getZ();
        // Antes de olhar o terreno: só área carregada (nunca consultar chunk descarregado, isso o carregaria).
        if (!level.hasChunk(cx >> 4, cz >> 4)) return Optional.of("área não carregada");
        Location here = DimensionKeys.location(level, net.minecraft.world.phys.Vec3.atBottomCenterOf(column));
        if (!Founding.farFromSettlements(sim.communities(), here, LweConfig.FOUNDING_MIN_DISTANCE.get()))
            return Optional.of("outra vila perto");
        for (ServerPlayer p : level.players()) {
            double dx = p.getX() - cx, dz = p.getZ() - cz;
            if (dx * dx + dz * dz < sq(LweConfig.FOUNDING_PLAYER_MIN.get()) && !p.isSpectator()) return Optional.of("jogador perto");
        }
        return terrainWhyNot(level, column);
    }

    private Optional<String> adminWhyNot(ServerLevel level, BlockPos column) {
        if (!level.hasChunk(column.getX() >> 4, column.getZ() >> 4)) return Optional.of("área não carregada");
        Location here = DimensionKeys.location(level, net.minecraft.world.phys.Vec3.atBottomCenterOf(column));
        if (!Founding.farFromSettlements(sim.communities(), here, LweConfig.FOUNDING_MIN_DISTANCE.get()))
            return Optional.of("outra vila perto");
        return terrainWhyNot(level, column);
    }

    /** Só o terreno: carregado, natural em volta, chão firme e quase plano no meio. Vazio: serve. */
    public static Optional<String> terrainWhyNot(ServerLevel level, BlockPos column) {
        int cx = column.getX(), cz = column.getZ();
        for (int dx = -CHECK_RADIUS; dx <= CHECK_RADIUS + 15; dx += 16) for (int dz = -CHECK_RADIUS; dz <= CHECK_RADIUS + 15; dz += 16)
            if (!level.hasChunk((cx + Math.min(dx, CHECK_RADIUS)) >> 4, (cz + Math.min(dz, CHECK_RADIUS)) >> 4)) return Optional.of("área não carregada");
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, odd = 0;
        String oddName = "";
        for (int dx = -CHECK_RADIUS; dx <= CHECK_RADIUS; dx += 2) for (int dz = -CHECK_RADIUS; dz <= CHECK_RADIUS; dz += 2) {
            int x = cx + dx, z = cz + dz;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos ground = new BlockPos(x, top - 1, z);
            BlockState g = level.getBlockState(ground);
            // Barreira é bloco de administrador (limite de mapa, cerca dos testes), não construção nem chão.
            if (g.is(net.minecraft.world.level.block.Blocks.BARRIER)) continue;
            boolean tree = BuildPlacer.tree(g), wet = !g.getFluidState().isEmpty();
            // Na volta, só coisa natural (árvores e água contam). Sinal de gente (plantação, tábua, cerca,
            // porta, baú...) recusa na hora. Bloco estranho de mod (pedrinha, chapéu de cogumelo gigante,
            // pedregulho solto) só recusa quando há vários: é enfeite do mundo, não construção.
            BlockState above = level.getBlockState(ground.above());
            for (BlockState st : new BlockState[]{g, above}) {
                if (st == g && (tree || wet)) continue;
                if (st.isAir() || BuildPlacer.natural(st) || BuildPlacer.tree(st) || !st.getFluidState().isEmpty() || wild(st)) continue;
                if (manMade(st)) return Optional.of("construção em volta: " + st.getBlock());
                odd++;
                oddName = st.getBlock().toString();
            }
            if (odd > ODD_LIMIT) return Optional.of("construção em volta: " + oddName);
            if (Math.abs(dx) <= 6 && Math.abs(dz) <= 6) {
                if (wet) return Optional.of("água ou lava no meio");
                if (tree) continue; // o tronco não conta para a inclinação: a obra limpa o lote depois
                if (!g.isSolid()) return Optional.of("chão mole");
                lo = Math.min(lo, top);
                hi = Math.max(hi, top);
            }
        }
        if (lo == Integer.MAX_VALUE) return Optional.of("só árvore no meio");
        if (hi - lo > MAX_SLOPE) return Optional.of("muito íngreme");
        // Espaço para crescer: até ROOM_RADIUS do centro, boa parte do chão perto da altura do meio e seco.
        // Sem isso o acampamento nascia num cume e a segunda casa nunca achava lote (teste no pack, 2026-12-14).
        for (int dx = -ROOM_RADIUS; dx <= ROOM_RADIUS + 15; dx += 16) for (int dz = -ROOM_RADIUS; dz <= ROOM_RADIUS + 15; dz += 16)
            if (!level.hasChunk((cx + Math.min(dx, ROOM_RADIUS)) >> 4, (cz + Math.min(dz, ROOM_RADIUS)) >> 4)) return Optional.of("área não carregada");
        int mid = (lo + hi) / 2, good = 0, all = 0;
        for (int dx = -ROOM_RADIUS; dx <= ROOM_RADIUS; dx += 4) for (int dz = -ROOM_RADIUS; dz <= ROOM_RADIUS; dz += 4) {
            if (dx * dx + dz * dz > ROOM_RADIUS * ROOM_RADIUS) continue;
            int x = cx + dx, z = cz + dz;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            all++;
            BlockState g = level.getBlockState(new BlockPos(x, top - 1, z));
            if (g.getFluidState().isEmpty() && Math.abs(top - mid) <= ROOM_STEP) good++;
        }
        if (good < all * ROOM_SHARE) return Optional.of("sem espaço plano em volta para as casas (" + good + " de " + all + " pontos)");
        return Optional.empty();
    }

    /** Até onde do centro se procura chão para as casas seguintes. */
    static final int ROOM_RADIUS = 28;
    /** Diferença de altura que ainda conta como "mesmo nível" (a obra aplaina o resto). */
    static final int ROOM_STEP = 4;
    /** Parte dos pontos que precisa estar nesse nível. */
    static final double ROOM_SHARE = 0.5;

    /** Bloco que só existe porque alguém o pôs: plantação, madeira trabalhada, porta, vidro, luz, baú e afins. */
    /** Palavras de pedra bruta: laje, escada ou muro feitos delas podem ser terreno (rochedos do Terralith). */
    private static final String[] RAW_STONE = {"stone", "cobble", "andesite", "diorite", "granite", "sandstone", "tuff",
            "deepslate", "basalt", "blackstone", "calcite", "mud"};
    private static final java.util.Set<net.minecraft.world.level.block.SoundType> PLANT_SOUNDS = java.util.Set.of(
            net.minecraft.world.level.block.SoundType.GRASS, net.minecraft.world.level.block.SoundType.AZALEA,
            net.minecraft.world.level.block.SoundType.FLOWERING_AZALEA, net.minecraft.world.level.block.SoundType.BIG_DRIPLEAF,
            net.minecraft.world.level.block.SoundType.SMALL_DRIPLEAF, net.minecraft.world.level.block.SoundType.MOSS,
            net.minecraft.world.level.block.SoundType.MOSS_CARPET, net.minecraft.world.level.block.SoundType.VINE,
            net.minecraft.world.level.block.SoundType.HANGING_ROOTS, net.minecraft.world.level.block.SoundType.PINK_PETALS,
            net.minecraft.world.level.block.SoundType.SPORE_BLOSSOM, net.minecraft.world.level.block.SoundType.CAVE_VINES);

    /**
     * Coisa do mundo que parece construção mas não é (rodada no pack, 2026-12-14: nenhum povoado conseguia nascer no
     * planalto do Terralith nem no prado do Biomes O' Plenty): laje, escada e muro de pedra bruta dos rochedos, barro
     * compactado do terreno e plantas de mods (pétala de trevo gigante etc., reconhecidas pelo som de planta).
     * Tábua, tijolo, pedra polida e lavrada continuam sendo sinal de gente.
     */
    @SuppressWarnings("deprecation")
    static boolean wild(BlockState st) {
        if (st.hasBlockEntity()) return false;
        if (st.is(net.minecraft.world.level.block.Blocks.PACKED_MUD)) return true;
        if (PLANT_SOUNDS.contains(st.getSoundType()) && !st.is(BlockTags.WOOL_CARPETS)) return true;
        if (st.is(BlockTags.SLABS) || st.is(BlockTags.STAIRS) || st.is(BlockTags.WALLS)) {
            String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
            if (path.contains("brick") || path.contains("polished") || path.contains("smooth") || path.contains("cut_")
                    || path.contains("chiseled") || path.contains("tile")) return false;
            for (String w : RAW_STONE) if (path.contains(w)) return true;
        }
        return false;
    }

    static boolean manMade(BlockState st) {
        var b = st.getBlock();
        if (b instanceof net.minecraft.world.level.block.CropBlock || b instanceof net.minecraft.world.level.block.StemBlock
                || b instanceof net.minecraft.world.level.block.AttachedStemBlock || b instanceof net.minecraft.world.level.block.FarmBlock
                || b instanceof net.minecraft.world.level.block.TorchBlock || b instanceof net.minecraft.world.level.block.LanternBlock)
            return true;
        if (st.hasBlockEntity()) return true;
        return st.is(BlockTags.PLANKS) || st.is(BlockTags.FENCES) || st.is(BlockTags.FENCE_GATES) || st.is(BlockTags.DOORS)
                || st.is(BlockTags.TRAPDOORS) || st.is(BlockTags.BEDS) || st.is(BlockTags.WOOL) || st.is(BlockTags.WOOL_CARPETS)
                || st.is(BlockTags.STAIRS) || st.is(BlockTags.SLABS) || st.is(BlockTags.WALLS) || st.is(BlockTags.RAILS)
                || st.is(BlockTags.CANDLES) || st.is(BlockTags.BANNERS) || st.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS)
                || st.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES) || st.is(net.minecraft.world.level.block.Blocks.BRICKS);
    }

    private static Predicate<String> matches(Holder<Biome> biome) {
        return s -> {
            if (s.startsWith("#")) {
                ResourceLocation rl = ResourceLocation.tryParse(s.substring(1));
                return rl != null && biome.is(TagKey.create(Registries.BIOME, rl));
            }
            ResourceLocation rl = ResourceLocation.tryParse(s);
            return rl != null && biome.is(rl);
        };
    }

    private static double sq(double v) { return v * v; }
}
