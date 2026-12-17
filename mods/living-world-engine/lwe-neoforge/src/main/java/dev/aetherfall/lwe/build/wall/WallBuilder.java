package dev.aetherfall.lwe.build.wall;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.build.BuildPlacer;
import dev.aetherfall.lwe.combat.site.DefenseSite;
import dev.aetherfall.lwe.combat.site.DefenseSites;
import dev.aetherfall.lwe.combat.site.GateInfo;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.build.WallOutline;
import dev.aetherfall.lwe.sim.combat.GateTactics;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.WallWork;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WallService;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Põe no mundo a muralha que a vila está fazendo nos números ({@link WallService}): só até onde o papel já chegou, só
 * com o chão carregado (nunca carrega chunk), poucos blocos por vez, e nunca por cima de construção de ninguém.
 *
 * <ul>
 *   <li>Antes do primeiro bloco, confere a linha no mundo: o que já existia de construção perto (de jogador, de outro mod,
 *   ruína) entra no anel, e a linha é refeita ({@link WallPreview#obstacles}).</li>
 *   <li>Madeira da região no lugar do abeto (paliçada); pedra da vila no lugar da pedra (ardósia, se é o que ela tem).</li>
 *   <li>Com o anel novo pronto, o velho é desmanchado aos poucos (só os blocos que ainda são do muro).</li>
 *   <li>Muro pronto: registra portão, lugares de tiro, escadas e torres para o combate ({@link DefenseSites}). O portão
 *   fecha de noite e quando o combate pede; abre de dia. Abrir tira a grade de baixo para cima (sobe); fechar põe de cima
 *   para baixo (desce).</li>
 * </ul>
 */
public final class WallBuilder {
    /** Blocos por passada (a cada 2 s) por vila. */
    static final int PER_PASS = Integer.getInteger("lwe.wallPerPass", 6); // teste: -Dlwe.wallPerPass=60

    private final MinecraftServer server;
    private final WorldSim sim;
    private int cursor;
    /** Desenho em uso por vila (refeito quando muda a geração, o estágio ou a linha). */
    private final Map<UUID, Cached> plans = new HashMap<>();
    /** Pedido do combate: fechar (true) ou deixar abrir. */
    private final Map<UUID, Boolean> closeRequest = new HashMap<>();

    private record Cached(int generation, WallWork.Stage stage, int loopHash, WallDesign.Plan plan) {}

    public WallBuilder(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:walls", 40, 17, this::pass);
        DefenseSites.addCloseListener((id, close) -> closeRequest.put(id, close));
        DefenseSites.addBrokenListener((id, gate) -> LivingWorld.LOG.info("Living World: portão {} quebrado em {}", gate, id));
    }

    private boolean pass(long now, Budget budget) {
        if (!LweConfig.BUILDING_ENABLED.get()) return true;
        List<WallWork> all = new ArrayList<>(sim.communities().walls());
        if (all.isEmpty()) return true;
        WallWork w = all.get(cursor++ % all.size());
        Settlement s = sim.communities().settlement(w.settlement()).orElse(null);
        if (s == null || !budget.hasTime()) return true;
        ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
        if (level != null) work(level, s, w, PER_PASS);
        return true;
    }

    /** Estilo da muralha pela espécie e o estágio. */
    public static WallDesign.Style style(Optional<Key> species, WallWork.Stage stage) {
        String sp = species.map(Key::path).orElse("villager");
        if (sp.equals("goblin") || sp.equals("ogre")) return WallDesign.Style.GOBLIN;
        if (sp.equals("pillager") || sp.equals("illager")) return WallDesign.Style.PILLAGER;
        return stage == WallWork.Stage.STONE ? WallDesign.Style.STONE : WallDesign.Style.PALISADE;
    }

    /** Uma passada numa vila: confere a linha, põe até {@code quota} blocos, desmancha o anel velho, cuida do portão. */
    public int work(ServerLevel level, Settlement s, WallWork w, int quota) {
        if (!loaded(level, w.loop())) return 0;
        if (!w.refined()) refine(level, s, w);
        WallDesign.Plan plan = plan(level, s, w);
        List<WallDesign.Piece> pieces = plan.pieces();
        int allowed = (int) Math.floor(pieces.size() * (double) w.progress());
        int done = 0, inPlace = 0;
        for (int i = 0; i < allowed && done < quota; i++) {
            WallDesign.Piece p = pieces.get(i);
            BlockState have = level.getBlockState(p.pos());
            if (p.role() == WallDesign.Role.GATE) { inPlace++; continue; } // a grade é do portão (abre e fecha)
            if (have.is(p.state().getBlock())) { inPlace++; continue; }
            if (!replaceable(have, w)) { inPlace++; continue; } // construção de alguém: pula (nunca destrói)
            if (playerAt(level, p.pos())) break;
            level.setBlock(p.pos(), p.state(), Block.UPDATE_ALL);
            done++;
        }
        if (done == 0) inPlace = countInPlace(level, pieces, allowed);
        w.setPlaced(inPlace);
        if (w.done() && allowed >= pieces.size()) {
            demolishOld(level, s, w, quota);
            DefenseSites.register(s.id(), site(level, s, plan));
            gate(level, s, plan, level.getGameTime());
        }
        if (done > 0) LweServer.get().ifPresent(LweServer::markDirty);
        return done;
    }

    private int countInPlace(ServerLevel level, List<WallDesign.Piece> pieces, int allowed) {
        int n = 0;
        for (int i = 0; i < allowed; i++) {
            WallDesign.Piece p = pieces.get(i);
            if (p.role() == WallDesign.Role.GATE || level.getBlockState(p.pos()).is(p.state().getBlock())) n++;
        }
        return n;
    }

    /** O que o muro pode trocar: chão natural, mato, árvore no caminho e os blocos do próprio muro (paliçada → pedra). */
    static boolean replaceable(BlockState st, WallWork w) {
        if (st.isAir() || BuildPlacer.natural(st) || BuildPlacer.tree(st)) return true;
        if (!st.getFluidState().isEmpty()) return false;
        // Troca da paliçada pela pedra: madeira e cerca do muro velho podem sair.
        return w.stage() == WallWork.Stage.STONE && (st.is(net.minecraft.tags.BlockTags.LOGS) || st.is(net.minecraft.tags.BlockTags.FENCES)
                || st.is(net.minecraft.tags.BlockTags.PLANKS));
    }

    private static boolean playerAt(ServerLevel level, BlockPos p) {
        return !level.getEntitiesOfClass(ServerPlayer.class, new net.minecraft.world.phys.AABB(p).inflate(0.6)).isEmpty();
    }

    private static boolean loaded(ServerLevel level, List<Long> loop) {
        for (long c : loop) {
            int x = WallWork.x(c), z = WallWork.z(c);
            if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return false;
        }
        return !loop.isEmpty();
    }

    /** Antes do primeiro bloco: o que existe de construção perto da linha entra no anel. */
    private void refine(ServerLevel level, Settlement s, WallWork w) {
        List<WallOutline.Rect> rects = new ArrayList<>(WallService.rects(s));
        int[] c = WallService.center(s, rects);
        List<int[]> loop = new ArrayList<>();
        for (long k : w.loop()) loop.add(new int[] {WallWork.x(k), WallWork.z(k)});
        Set<Long> known = new HashSet<>();
        boolean changed = false;
        List<WallOutline.Rect> all = new ArrayList<>(rects);
        // As construções reservadas para o futuro já estão na linha do papel: ela inteira entra como "área da vila".
        var inside = WallOutline.insideOf(w.loop());
        for (int round = 0; round < 4; round++) {
            List<WallOutline.Rect> hit = WallPreview.obstacles(level, loop, known);
            hit.removeIf(r -> inside.contains(WallOutline.key(r.x(), r.z())) && inside.contains(WallOutline.key(r.x() + r.w() - 1, r.z() + r.d() - 1))
                    && rects.stream().anyMatch(b -> b.x() <= r.x() && b.z() <= r.z() && b.x() + b.w() >= r.x() + r.w() && b.z() + b.d() >= r.z() + r.d()));
            if (hit.isEmpty()) break;
            all.addAll(hit);
            // Mantém a área do papel (com os lotes futuros) somando um retângulo por célula de canto da linha antiga.
            var r = w.stage() == WallWork.Stage.FENCE ? WallOutline.of(withArea(all, w.loop()), c[0], c[1], 4, 1, 6)
                    : WallOutline.of(withArea(all, w.loop()), c[0], c[1], WallService.PLAZA, WallService.MARGIN, WallService.CLOSE);
            loop = r.loop();
            changed = true;
        }
        if (changed) {
            List<Long> cells = new ArrayList<>();
            for (int[] p : loop) cells.add(WallWork.cell(p[0], p[1]));
            w.refine(cells, WallService.estimate(cells.size(), w.stage()));
            LivingWorld.LOG.info("Living World: muro de {} desviou de construções que já existiam ({} colunas)", s.name(), cells.size());
        } else w.refine(new ArrayList<>(w.loop()), w.total());
    }

    /** A área de dentro da linha antiga como retângulos (a linha nova não encolhe). */
    private static List<WallOutline.Rect> withArea(List<WallOutline.Rect> rects, List<Long> oldLoop) {
        List<WallOutline.Rect> out = new ArrayList<>(rects);
        for (int i = 0; i < oldLoop.size(); i += 4) {
            long k = oldLoop.get(i);
            out.add(new WallOutline.Rect(WallWork.x(k) - WallService.MARGIN + 1, WallWork.z(k) - WallService.MARGIN + 1, 1, 1));
        }
        return out;
    }

    private WallDesign.Plan plan(ServerLevel level, Settlement s, WallWork w) {
        int hash = w.loop().hashCode();
        Cached c = plans.get(s.id());
        if (c != null && c.generation == w.generation() && c.stage == w.stage() && c.loopHash == hash) return c.plan;
        WallDesign.Plan p = design(level, s, w.loop(), w.stage());
        plans.put(s.id(), new Cached(w.generation(), w.stage(), hash, p));
        return p;
    }

    /** O desenho da muralha desta vila por uma linha (com a madeira e a pedra da vila). */
    public WallDesign.Plan design(ServerLevel level, Settlement s, List<Long> loopCells, WallWork.Stage stage) {
        List<int[]> loop = new ArrayList<>();
        for (long k : loopCells) loop.add(new int[] {WallWork.x(k), WallWork.z(k)});
        var inside = WallOutline.insideOf(loopCells);
        List<WallOutline.Rect> rects = WallService.rects(s);
        double tx = 0, tz = 1, best = Double.MAX_VALUE;
        for (Settlement o : sim.communities().settlements()) {
            if (o == s || !o.center().dimension().equals(s.center().dimension())) continue;
            double d = o.center().horizontalDistance(s.center());
            if (d < best) { best = d; tx = o.center().x() - s.center().x(); tz = o.center().z() - s.center().z(); }
        }
        java.util.function.BiPredicate<Integer, Integer> free = (x, z) -> {
            for (var r : rects) if (x >= r.x() - 1 && x <= r.x() + r.w() && z >= r.z() - 1 && z <= r.z() + r.d()) return false;
            return true;
        };
        WallDesign.Style style = style(sim.dominantSpecies(s), stage);
        if (stage == WallWork.Stage.FENCE) {
            WallDesign.Plan fence = WallDesign.designFence(style, loop, (x, z) -> inside.contains(WallOutline.key(x, z)), tx, tz, free,
                    (x, z) -> { for (var r : rects) if (x >= r.x() && x < r.x() + r.w() && z >= r.z() && z < r.z() + r.d()) return true; return false; },
                    (x, z) -> WallPreview.ground(level, x, z), s.id().getMostSignificantBits());
            return material(s, fence, style);
        }
        WallDesign.Plan plan = WallDesign.designLoop(style, loop, (x, z) -> inside.contains(WallOutline.key(x, z)),
                tx, tz, free, (x, z) -> WallPreview.ground(level, x, z), s.id().getMostSignificantBits());
        return material(s, plan, style);
    }

    /** Madeira da região no lugar do abeto e do carvalho descascado; pedra da vila no lugar da pedra. */
    private WallDesign.Plan material(Settlement s, WallDesign.Plan plan, WallDesign.Style style) {
        if (style == WallDesign.Style.PILLAGER) return plan; // carvalho-escuro é a cara deles
        Optional<Key> log = sim.regionalWood(s);
        String wood = log.map(k -> k.path().replace("_log", "").replace("_stem", "")).orElse("spruce");
        String ns = log.map(Key::namespace).orElse("minecraft");
        boolean deep = s.stockpile().count(Key.of("minecraft", "cobbled_deepslate")) > s.stockpile().count(Key.of("minecraft", "cobblestone"));
        Map<Block, Block> swap = new HashMap<>();
        List<WallDesign.Piece> out = new ArrayList<>(plan.pieces().size());
        for (WallDesign.Piece p : plan.pieces()) {
            Block b = p.state().getBlock();
            Block to = swap.computeIfAbsent(b, k -> swapBlock(k, ns, wood, deep));
            out.add(to == b ? p : new WallDesign.Piece(p.pos(), copy(p.state(), to.defaultBlockState()), p.role()));
        }
        return new WallDesign.Plan(out, plan.gates(), plan.firingSpots(), plan.stairs(), plan.towerTops());
    }

    private static Block swapBlock(Block b, String ns, String wood, boolean deep) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
        if (!id.getNamespace().equals("minecraft")) return b;
        String p = id.getPath(), to = null;
        if (p.startsWith("spruce_") && !wood.equals("spruce")) to = wood + "_" + p.substring(7);
        else if (p.startsWith("stripped_oak_") && !wood.equals("oak")) to = "stripped_" + wood + "_" + p.substring(13);
        else if (deep) to = switch (p) {
            case "cobblestone" -> "cobbled_deepslate";
            case "stone_bricks" -> "deepslate_bricks";
            case "mossy_stone_bricks" -> "deepslate_tiles";
            case "cracked_stone_bricks" -> "cracked_deepslate_bricks";
            case "stone_brick_wall" -> "deepslate_brick_wall";
            case "stone_brick_stairs" -> "deepslate_brick_stairs";
            default -> null;
        };
        if (to == null) return b;
        ResourceLocation rl = ResourceLocation.fromNamespaceAndPath(to.startsWith("cobbled") || to.startsWith("deepslate") || to.startsWith("cracked") ? "minecraft" : ns, to);
        return BuiltInRegistries.BLOCK.getOptional(rl).orElse(b);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState copy(BlockState from, BlockState to) {
        for (Property prop : from.getProperties()) if (to.hasProperty(prop)) to = to.setValue(prop, from.getValue(prop));
        return to;
    }

    /** Desmancha aos poucos o anel velho: só os blocos que ainda são do desenho dele. */
    private void demolishOld(ServerLevel level, Settlement s, WallWork w, int quota) {
        if (w.oldLoop().isEmpty()) return;
        if (!loaded(level, w.oldLoop())) return;
        WallDesign.Plan old = design(level, s, w.oldLoop(), w.stage());
        Set<Long> newWall = new HashSet<>();
        for (var p : plan(level, s, w).pieces()) newWall.add(p.pos().asLong());
        int done = 0;
        List<WallDesign.Piece> pieces = new ArrayList<>(old.pieces());
        java.util.Collections.reverse(pieces); // de cima para baixo
        for (WallDesign.Piece p : pieces) {
            if (done >= quota) return;
            if (newWall.contains(p.pos().asLong())) continue;
            if (!level.getBlockState(p.pos()).is(p.state().getBlock()) || playerAt(level, p.pos())) continue;
            level.setBlock(p.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            done++;
        }
        if (done == 0) w.oldLoop().clear(); // nada mais do velho no mundo
    }

    /** O que o combate usa. */
    private DefenseSite site(ServerLevel level, Settlement s, WallDesign.Plan plan) {
        boolean closed = shouldClose(level, s);
        List<GateInfo> gates = new ArrayList<>();
        for (GateInfo g : plan.gates()) gates.add(g.withState(closed ? GateTactics.State.CLOSED : GateTactics.State.OPEN));
        return new DefenseSite(s.id(), level.dimension(), gates, plan.firingSpots(), plan.stairs(), plan.towerTops());
    }

    private boolean shouldClose(ServerLevel level, Settlement s) {
        Boolean req = closeRequest.get(s.id());
        if (req != null && req) return true;
        long t = level.getDayTime() % 24000;
        return t >= 13000 && t < 23500; // noite
    }

    /** Abre de dia (tira a grade de baixo para cima: ela "sobe"), fecha de noite e no ataque (põe de cima para baixo). */
    private void gate(ServerLevel level, Settlement s, WallDesign.Plan plan, long now) {
        boolean close = shouldClose(level, s);
        for (GateInfo g : plan.gates()) {
            List<WallDesign.Piece> grate = new ArrayList<>();
            for (WallDesign.Piece p : plan.pieces()) if (p.role() == WallDesign.Role.GATE && g.blocks().contains(p.pos())) grate.add(p);
            grate.sort((a, b) -> close ? Integer.compare(b.pos().getY(), a.pos().getY()) : Integer.compare(a.pos().getY(), b.pos().getY()));
            // Uma fileira por passada (dá para ver subindo e descendo).
            Integer row = null;
            for (WallDesign.Piece p : grate) {
                BlockState have = level.getBlockState(p.pos());
                boolean isGrate = have.is(p.state().getBlock());
                if (close == isGrate) continue;
                if (row == null) row = p.pos().getY();
                if (p.pos().getY() != row) break;
                if (close && !(have.isAir() || BuildPlacer.natural(have))) continue;
                if (close && !level.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(p.pos())).isEmpty()) continue; // ninguém embaixo
                level.setBlock(p.pos(), close ? p.state() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    /** Para o comando de informação. */
    public String status(ServerLevel level, Settlement s, WallWork w) {
        WallDesign.Plan plan = plan(level, s, w);
        return String.format(java.util.Locale.ROOT, "Muralha: %s %s (anel %d) · %d colunas · papel %d/%d (%.0f%%) · no mundo %d/%d blocos%s",
                switch (w.stage()) { case FENCE -> "cerca básica"; case PALISADE -> "paliçada"; case STONE -> "pedra"; }, w.done() ? "pronta" : "em obra",
                w.generation(), w.loop().size(), w.built(), w.total(), w.progress() * 100, w.placed(), plan.pieces().size(),
                w.oldLoop().isEmpty() ? "" : " · desmanchando o anel velho");
    }
}
