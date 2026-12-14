package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.threat.BeastEvents;
import dev.aetherfall.lwe.sim.threat.ThreatBook;
import dev.aetherfall.lwe.sim.threat.ThreatService;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Reconstrução depois da fera (ou da explosão). Cada construção marcada ({@link ThreatBook.Scar}) é comparada com a
 * planta: blocos que a obra já tinha posto e que agora estão queimados, congelados, quebrados ou abertos voltam ao lugar.
 *
 * <ul>
 *   <li>Só repõe onde agora há ar, fogo, água solta, capim ou um bloco transformado pelo Ice and Fire (pedra
 *       chamuscada, terra congelada...). Nunca tira um bloco que outro pôs ali; nunca mexe em construção de jogador.</li>
 *   <li>Espera a fera ir embora (com a vila em alerta ninguém sai de casa para consertar).</li>
 *   <li>Com jogador perto, quem põe é um morador de verdade: ele anda até o bloco, olha, bate o braço e o bloco aparece
 *       com o som. Sem jogador olhando (chunk carregado sem ninguém), um bloco por segundo, como a obra comum.</li>
 *   <li>O material sai do estoque da vila. Se faltar, o bloco é posto assim mesmo (ninguém deixa a casa aberta) e a vila
 *       fica devendo: o material é pago nos dias seguintes ({@link ThreatService#owe}).</li>
 * </ul>
 */
public final class Rebuilder {
    /** Quantos moradores ajudam de uma vez. */
    static final int CREW = 3;
    /** De quão longe o morador alcança o bloco. */
    static final double REACH = 4.5;
    static final long RESCAN = 200;
    /** De onde vem a planta (o teste troca por uma cabana de teste). */
    static java.util.function.Function<Key, Optional<Blueprint>> blueprints = k -> LweServer.get().flatMap(x -> x.blueprintBlocks(k));

    private final MinecraftServer server;
    private final WorldSim sim;
    private final ThreatService threats;
    private final Predicate<Settlement> busy;
    private final Map<UUID, List<BlockPos>> todo = new HashMap<>();
    private final Map<UUID, Long> scanned = new HashMap<>();
    /** Morador → bloco que ele foi repor. */
    private final Map<UUID, BlockPos> crew = new HashMap<>();
    private final Map<UUID, Long> lastPlace = new HashMap<>();

    /** {@code busy}: a vila ainda está sendo atacada (espera). */
    public Rebuilder(MinecraftServer server, WorldSim sim, ThreatService threats, BudgetScheduler scheduler, Predicate<Settlement> busy) {
        this.server = server;
        this.sim = sim;
        this.threats = threats;
        this.busy = busy;
        scheduler.register("livingworld:rebuild", 10, 37, this::pass);
    }

    private boolean pass(long now, Budget budget) {
        for (ThreatBook.Scar scar : List.copyOf(threats.book().scars())) {
            if (!budget.hasTime()) return false;
            step(scar, now);
        }
        // Quem estava ajudando numa obra que acabou (ou sumiu) volta à rotina.
        if (now % 100 == 0) crew.entrySet().removeIf(e -> {
            boolean stale = todo.values().stream().noneMatch(l -> l.contains(e.getValue()));
            if (stale) release(e.getKey());
            return stale;
        });
        return true;
    }

    /** Um passo de conserto de uma construção marcada. Devolve quantos blocos repôs. */
    public int step(ThreatBook.Scar scar, long now) {
        Settlement s = sim.communities().settlement(scar.settlement()).orElse(null);
        Building b = s == null ? null : s.buildings().stream().filter(x -> x.id().equals(scar.building())).findFirst().orElse(null);
        if (b == null || !b.sited()) {
            done(scar, null, now, false);
            return 0;
        }
        ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
        Optional<Blueprint> bp = blueprints.apply(b.plan());
        if (level == null || bp.isEmpty() || !BuildPlacer.loaded(level, b.x(), b.z(), b.sizeX(), b.sizeZ())) return 0;
        if (busy.test(s)) {
            releaseAll(b.id());
            return 0;
        }
        BuildPlacer.Placement pl = new BuildPlacer.Placement(bp.get().size(), b);
        WoodPalettes woods = LweServer.get().map(LweServer::woodPalettes).orElse(null);
        List<BlockPos> list = todo.get(b.id());
        if (list == null || now - scanned.getOrDefault(b.id(), -RESCAN) >= RESCAN) {
            list = scan(level, b, bp.get(), pl, woods);
            todo.put(b.id(), list);
            scanned.put(b.id(), now);
        }
        if (list.isEmpty()) {
            done(scar, s, now, true);
            return 0;
        }
        Map<BlockPos, BlockState> wanted = wantedAt(bp.get(), pl, b, woods, list);
        // Com jogador olhando, quem repõe são os moradores. Sem ninguém olhando (ou sem morador livre por perto),
        // um bloco por segundo, como a obra comum faz fora de vista.
        List<CivilianBody> helpers = BuildPlacer.watched(level, b) ? helpers(level, s, b) : List.of();
        if (helpers.isEmpty()) {
            if (now % 20 != 0) return 0;
            BlockPos at = list.get(0);
            if (put(level, s, b, at, wanted.get(at), null)) list.remove(0);
            return 1;
        }
        // Com jogador olhando: moradores andam até o bloco e repõem.
        int placed = 0;
        for (CivilianBody h : helpers) {
            UUID id = h.getUUID();
            BlockPos target = crew.get(id);
            if (target == null || !list.contains(target)) {
                target = nearestFree(list, h);
                if (target == null) { release(id); continue; }
                crew.put(id, target);
            }
            double d = h.position().distanceToSqr(Vec3.atCenterOf(target));
            if (d > REACH * REACH) {
                h.setDutyWalk(stand(level, target, h), Vec3.atCenterOf(target));
                continue;
            }
            h.getLookControl().setLookAt(Vec3.atCenterOf(target));
            if (now - lastPlace.getOrDefault(id, -100L) < 15) continue; // um bloco a cada ~1 s por morador
            if (put(level, s, b, target, wanted.get(target), h)) {
                list.remove(target);
                lastPlace.put(id, now);
                placed++;
                crew.remove(id);
            }
        }
        return placed;
    }

    /** Os blocos que a obra já tinha posto e que agora estão estragados, do chão para cima. */
    static List<BlockPos> scan(ServerLevel level, Building b, Blueprint bp, BuildPlacer.Placement pl, WoodPalettes woods) {
        List<BlockPos> out = new ArrayList<>();
        int n = Math.min(b.placed(), bp.blocks().size());
        for (int i = 0; i < n; i++) {
            Blueprint.Block blk = bp.blocks().get(i);
            BlockState want = BuildPlacer.wanted(blk, pl, b, woods);
            if (want.isAir()) continue;
            BlockPos at = pl.world(blk.pos());
            if (!level.isLoaded(at)) continue;
            BlockState here = level.getBlockState(at);
            if (here.is(want.getBlock()) || !damaged(here)) continue;
            out.add(at);
        }
        out.sort(java.util.Comparator.comparingInt(BlockPos::getY));
        return out;
    }

    private static Map<BlockPos, BlockState> wantedAt(Blueprint bp, BuildPlacer.Placement pl, Building b, WoodPalettes woods, List<BlockPos> list) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        java.util.Set<BlockPos> need = new java.util.HashSet<>(list);
        int n = Math.min(b.placed(), bp.blocks().size());
        for (int i = 0; i < n && out.size() < need.size(); i++) {
            Blueprint.Block blk = bp.blocks().get(i);
            BlockPos at = pl.world(blk.pos());
            if (need.contains(at)) out.put(at, BuildPlacer.wanted(blk, pl, b, woods));
        }
        return out;
    }

    /** Estrago que a vila conserta: vazio, fogo, líquido solto, planta rasteira, ou bloco transformado pelo Ice and Fire. */
    static boolean damaged(BlockState here) {
        if (here.isAir() || here.is(BlockTags.FIRE) || here.canBeReplaced()) return true;
        var id = BuiltInRegistries.BLOCK.getKey(here.getBlock());
        return id != null && "iceandfire".equals(id.getNamespace())
                && (id.getPath().startsWith("chared_") || id.getPath().startsWith("charred_") || id.getPath().startsWith("frozen_")
                || id.getPath().startsWith("crackled_") || id.getPath().contains("ash") || id.getPath().contains("dragon_ice"));
    }

    /** Repõe um bloco: paga do estoque (ou fica devendo) e, se houver morador, ele faz o gesto e o som. */
    boolean put(ServerLevel level, Settlement s, Building b, BlockPos at, BlockState want, CivilianBody who) {
        if (want == null) return true;
        BlockState here = level.getBlockState(at);
        if (here.is(want.getBlock())) return true;
        if (!damaged(here)) return true; // alguém pôs outra coisa ali: não mexe
        if (!want.getCollisionShape(level, at).isEmpty()
                && !level.getEntitiesOfClass(LivingEntity.class, new AABB(at)).isEmpty()) return false; // alguém em pé ali
        var item = want.getBlock().asItem();
        if (item != net.minecraft.world.item.Items.AIR) {
            Key key = ItemCatalogs.key(BuiltInRegistries.ITEM.getKey(item));
            if (s.stockpile().count(key) > 0) sim.stockOut(s, key, 1, StockReason.BUILT, level.getGameTime());
            else threats.owe(s.id(), b.id(), key, 1);
        }
        level.setBlock(at, want, Block.UPDATE_ALL);
        if (who != null) {
            who.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            who.triggerAnim("action", "attack");
            if (item != net.minecraft.world.item.Items.AIR) who.holdForWork(new ItemStack(item));
        }
        var sound = want.getSoundType(level, at, who);
        level.playSound(null, at, sound.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS, (sound.getVolume() + 1f) / 2f, sound.getPitch() * 0.8f);
        return true;
    }

    /** Moradores com corpo perto da obra que podem largar o que fazem: não lutam, não estão em posto nem dormindo. */
    List<CivilianBody> helpers(ServerLevel level, Settlement s, Building b) {
        List<CivilianBody> out = new ArrayList<>();
        // Primeiro os que já estão ajudando.
        for (UUID id : crew.keySet()) {
            var e = level.getEntity(id);
            if (e instanceof CivilianBody cb && cb.isAlive() && belongs(cb, s)) out.add(cb);
        }
        if (out.size() >= CREW) return out;
        AABB box = new AABB(b.x() - 32, b.y() - 12, b.z() - 32, b.x() + b.sizeX() + 32, b.y() + 24, b.z() + b.sizeZ() + 32);
        for (CivilianBody cb : level.getEntitiesOfClass(CivilianBody.class, box, e -> e.isAlive() && !e.isFighter() && !e.onDuty()
                && e.getTarget() == null && !e.isLookout()
                && e.activity().filter(a -> a == dev.aetherfall.lwe.sim.life.Activity.WORK || a == dev.aetherfall.lwe.sim.life.Activity.LEISURE).isPresent())) {
            if (out.size() >= CREW) break;
            if (!out.contains(cb) && belongs(cb, s)) out.add(cb);
        }
        return out;
    }

    private static boolean belongs(CivilianBody cb, Settlement s) {
        return cb.persona().filter(p -> s.residents().contains(p.id())).isPresent();
    }

    private BlockPos nearestFree(List<BlockPos> list, CivilianBody h) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : list) {
            if (crew.containsValue(p)) continue;
            // De baixo para cima: só pega um bloco se não houver outro mais baixo ainda faltando (nada no ar).
            double d = p.getY() * 64.0 + h.position().distanceToSqr(Vec3.atCenterOf(p)) / 16.0;
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    /** Onde o morador fica para alcançar o bloco: no chão firme ao lado, do lado de onde ele vem. */
    private static Vec3 stand(ServerLevel level, BlockPos target, CivilianBody h) {
        Vec3 c = Vec3.atBottomCenterOf(target);
        Vec3 dir = h.position().subtract(c).multiply(1, 0, 1);
        dir = dir.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : dir.normalize();
        BlockPos side = BlockPos.containing(c.add(dir.scale(2)));
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, side.getX(), side.getZ());
        if (y > target.getY() + 3) y = target.getY(); // dentro de casa: fica na altura do bloco
        return new Vec3(side.getX() + 0.5, y, side.getZ() + 0.5);
    }

    private void done(ThreatBook.Scar scar, Settlement s, long now, boolean rebuilt) {
        threats.book().healScar(scar);
        todo.remove(scar.building());
        scanned.remove(scar.building());
        releaseAll(scar.building());
        if (rebuilt && s != null) {
            sim.bus().publish(new BeastEvents.Rebuilt(now, s.id(), scar.building()));
            LivingWorld.LOG.info("Living World: 🔨 {} reconstruiu a construção atingida", s.name());
        }
        dev.aetherfall.lwe.beast.BeastWorld.get().ifPresent(dev.aetherfall.lwe.beast.BeastWorld::markDirty);
    }

    private void releaseAll(UUID building) {
        List<BlockPos> list = todo.get(building);
        crew.entrySet().removeIf(e -> {
            boolean mine = list == null || list.contains(e.getValue());
            if (mine) release(e.getKey());
            return mine;
        });
    }

    private void release(UUID body) {
        for (ServerLevel l : server.getAllLevels()) {
            if (l.getEntity(body) instanceof CivilianBody cb) { cb.setDuty(null, null); return; }
        }
    }

    /** Para o teste: blocos ainda faltando nesta construção. */
    public int missing(UUID building) {
        List<BlockPos> l = todo.get(building);
        return l == null ? -1 : l.size();
    }

    /** Para o teste: esquece a varredura (o próximo passo olha o mundo de novo). */
    public void rescan() { scanned.clear(); }
}
