package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Trabalho de verdade da tripulação em terra (nave estacionada numa vila ou acampada no meio do caminho). Cada
 * tripulante que desceu pega o bloco mais útil por perto (minério de carvão, árvore, pedra), anda até ele com a
 * ferramenta na mão, bate (golpe, bloco rachando, som) e o bloco quebra quando o trabalho termina. O tempo de cada bloco
 * segue o ritmo dos coletores das vilas (1,5 minério, 6 toras, 10 pedras por hora de jogo).
 *
 * <p>O que rende vai para a nave (acampamento: carvão de minério, carvão vegetal das toras, balas de pedra, material de
 * reparo) ou para o estoque da vila onde a nave está estacionada (coleta de verdade, lançada no livro-caixa como a dos
 * moradores); de lá o carregamento leva para a nave.
 */
final class ShipShoreWork {
    enum Kind {
        COAL_ORE(667), LOG_CHARCOAL(167), STONE(100), LOG_WOOD(167);

        /** Ticks de trabalho por bloco. */
        final int ticks;

        Kind(int ticks) {
            this.ticks = ticks;
        }

        boolean wood() {
            return this == LOG_CHARCOAL || this == LOG_WOOD;
        }
    }

    private static final class Job {
        final BlockPos block;
        final Kind kind;
        final Vec3 stand;
        final long since;
        int done;

        Job(BlockPos block, Kind kind, Vec3 stand, long since) {
            this.block = block;
            this.kind = kind;
            this.stand = stand;
            this.since = since;
        }
    }

    /** Frente de trabalho de uma nave: o que há em volta, para onde vai o que rende, quem está fazendo o quê. */
    private static final class Site {
        final ShipCamp.Found found;
        /** Vila que recebe (estacionada) ou nulo (acampamento: vai direto para a nave). */
        @Nullable final UUID village;
        final Map<UUID, Job> jobs = new HashMap<>();
        final Set<BlockPos> claimed = new HashSet<>();
        double charcoal;
        int blocks;

        Site(ShipCamp.Found found, @Nullable UUID village) {
            this.found = found;
            this.village = village;
        }
    }

    private static final Map<Integer, Site> SITES = new HashMap<>();
    private static final Key COAL = new Key("minecraft", "coal"), CHARCOAL = new Key("minecraft", "charcoal"),
            COBBLE = new Key("minecraft", "cobblestone");

    private ShipShoreWork() {}

    static void open(AeroShip ship, ShipCamp.Found found, @Nullable UUID village) {
        SITES.put(ship.id, new Site(found, village));
    }

    /** Fim do trabalho: guarda as ferramentas e apaga as rachaduras. */
    static void close(ServerLevel level, AeroShip ship) {
        Site s = SITES.remove(ship.id);
        if (s == null) return;
        for (Map.Entry<UUID, Job> e : s.jobs.entrySet()) stop(level, e.getKey(), e.getValue());
    }

    @Nullable
    static ShipCamp.Found found(AeroShip ship) {
        Site s = SITES.get(ship.id);
        return s == null ? null : s.found;
    }

    static int blocks(AeroShip ship) {
        Site s = SITES.get(ship.id);
        return s == null ? 0 : s.blocks;
    }

    /**
     * Chamado pela corda ({@link ShipRope}) para cada tripulante em terra, a cada tick, no lugar do passeio. Falso: não há
     * trabalho para ele (passeia como sempre).
     */
    static boolean ashoreWork(ServerLevel level, AeroShip ship, UUID id, CivilianBody b, long now) {
        Site s = SITES.get(ship.id);
        if (s == null) return false;
        Job j = s.jobs.get(id);
        if (j != null && level.getBlockState(j.block).isAir()) { // alguém (ou algo) já tirou
            drop(level, s, id, j, b);
            j = null;
        }
        if (j == null) {
            j = assign(level, ship, s, b, now);
            if (j == null) {
                tools(b, null);
                if (now % 200 == 0) LivingWorld.LOG.debug("Living World: nave {}: {} sem trabalho (fila: {} minério, {} troncos, {} pedra)",
                        ship.id, b.getName().getString(), s.found.coal.size(), s.found.logs.size(), s.found.stone.size());
                return false;
            }
            LivingWorld.LOG.debug("Living World: nave {}: {} vai {} em {} (de pé em {})", ship.id, b.getName().getString(),
                    j.kind, j.block.toShortString(), String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", j.stand.x, j.stand.y, j.stand.z));
            s.jobs.put(id, j);
            s.claimed.add(j.block);
        }
        Vec3 look = Vec3.atCenterOf(j.block);
        b.setDutyWalk(j.stand, look); // em terra: anda pelo caminho, não atravessa o morro
        tools(b, j.kind);
        double dx = b.getX() - j.stand.x, dz = b.getZ() - j.stand.z;
        boolean there = dx * dx + dz * dz < 1.0 && Math.abs(b.getY() - j.stand.y) < 1.5;
        if (!there) {
            // Não chegou em tempo razoável (caminho tampado): larga esse bloco e pega outro.
            if (now - j.since > 600 + j.kind.ticks * 2L) {
                LivingWorld.LOG.info("Living World: nave {}: {} não chegou em {} (está em {}), larga", ship.id, b.getName().getString(),
                        j.block.toShortString(), b.blockPosition().toShortString());
                drop(level, s, id, j, b);
            }
            return true;
        }
        j.done++;
        if (j.done % 12 == 0) {
            b.triggerAnim("action", "attack");
            BlockState st = level.getBlockState(j.block);
            level.playSound(null, j.block, st.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.6f, 0.9f);
        }
        level.destroyBlockProgress(b.getId(), j.block, Math.min(9, j.done * 10 / j.kind.ticks));
        if (j.done >= j.kind.ticks) {
            level.destroyBlockProgress(b.getId(), j.block, -1);
            level.destroyBlock(j.block, false);
            deliver(level, ship, s, j.kind, now);
            s.jobs.remove(id);
            s.claimed.remove(j.block);
            s.blocks++;
        }
        return true;
    }

    // ------------------------------------------------------------------ escolha do trabalho

    @Nullable
    private static Job assign(ServerLevel level, AeroShip ship, Site s, CivilianBody b, long now) {
        ShipCamp.Found f = s.found;
        Settlement village = village(s);
        var inv = village == null ? null : village.stockpile();
        // O que ainda falta (descontando o que já está no estoque da vila, quando estacionada).
        int coalNeed = ShipSupply.COAL_CAP - ship.coal - (inv == null ? 0 : inv.count(COAL) + inv.count(CHARCOAL));
        int ballNeed = ship.cannons.isEmpty() ? 0 : ShipSupply.AMMO_CAP - ship.ammo
                - (inv == null ? 0 : (inv.count(COBBLE) + ship.supply.cobbleChange) / 2);
        Key logKey = inv == null ? null : inv.first(k -> k.path().endsWith("_log"));
        int repairNeed = ShipSupply.REPAIR_CAP - ship.repairStock - (logKey == null ? 0 : inv.count(logKey) * 4);
        // Quantos já estão indo atrás de cada coisa (para dividir a turma).
        int onCoal = 0, onStone = 0, onWood = 0;
        for (Job o : s.jobs.values()) {
            if (o.kind == Kind.COAL_ORE || o.kind == Kind.LOG_CHARCOAL) onCoal++;
            else if (o.kind == Kind.STONE) onStone++;
            else onWood++;
        }
        // Horas de trabalho que cada coisa ainda pede, divididas por quem já está nela: vai para a mais atrasada.
        double coalH = coalNeed <= 0 ? 0 : !f.coal.isEmpty() ? coalNeed / 1.5 : f.logs.isEmpty() ? 0 : coalNeed / 0.6 / 6;
        double ballH = ballNeed <= 0 || f.stone.isEmpty() ? 0 : ballNeed * 2 / 10.0;
        double woodH = repairNeed <= 0 || f.logs.isEmpty() ? 0 : Math.ceil(repairNeed / 4.0) / 6;
        double c = coalH / (1 + onCoal), st = ballH / (1 + onStone), w = woodH / (1 + onWood);
        Kind kind;
        Deque<BlockPos> from;
        if (c <= 0 && st <= 0 && w <= 0) return null;
        if (c >= st && c >= w) {
            kind = !f.coal.isEmpty() ? Kind.COAL_ORE : Kind.LOG_CHARCOAL;
            from = kind == Kind.COAL_ORE ? f.coal : f.logs;
        } else if (st >= w) {
            kind = Kind.STONE;
            from = f.stone;
        } else {
            kind = Kind.LOG_WOOD;
            from = f.logs;
        }
        // O mais perto dele entre os próximos da fila (a fila já vem do mais perto da nave).
        BlockPos best = null;
        Vec3 bestStand = null;
        double bestD = Double.MAX_VALUE;
        int seen = 0;
        for (Iterator<BlockPos> it = from.iterator(); it.hasNext() && seen < 16; ) {
            BlockPos p = it.next();
            if (s.claimed.contains(p)) continue;
            if (level.getBlockState(p).isAir()) {
                it.remove();
                continue;
            }
            seen++;
            Vec3 stand = stand(level, p, kind);
            if (stand == null) {
                LivingWorld.LOG.debug("Living World: nave {}: sem lugar para ficar de pé junto de {} ({})", ship.id, p.toShortString(), level.getBlockState(p).getBlock());
                it.remove(); // inalcançável: tira da fila
                continue;
            }
            double d = stand.distanceToSqr(b.position());
            if (d < bestD) {
                bestD = d;
                best = p;
                bestStand = stand;
            }
        }
        if (best == null) return null;
        from.remove(best);
        return new Job(best, kind, bestStand, now);
    }

    /**
     * Onde ficar de pé para trabalhar no bloco: do lado dele, com chão embaixo. Tronco: ao pé da árvore (a copa vai
     * sendo cortada de lá).
     */
    @Nullable
    private static Vec3 stand(ServerLevel level, BlockPos p, Kind kind) {
        BlockPos base = p;
        if (kind.wood()) {
            while (level.getBlockState(base.below()).is(net.minecraft.tags.BlockTags.LOGS) && p.getY() - base.getY() < 16) base = base.below();
        }
        // O ponto livre mais perto da base (até 3 blocos para o lado e 3 para baixo/cima), com chão firme embaixo.
        Vec3 best = null;
        double bestD = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int dy = -3; dy <= 2; dy++) {
                    m.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
                    if (!level.getBlockState(m).getCollisionShape(level, m).isEmpty()) continue;
                    if (!level.getBlockState(m.above()).getCollisionShape(level, m.above()).isEmpty()) continue;
                    BlockPos below = m.below();
                    if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) continue;
                    double d = dx * dx + dz * dz + dy * dy * 2;
                    if (d < bestD) {
                        bestD = d;
                        best = new Vec3(m.getX() + 0.5, m.getY(), m.getZ() + 0.5);
                    }
                }
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ o que rende

    private static void deliver(ServerLevel level, AeroShip ship, Site s, Kind kind, long now) {
        Settlement village = village(s);
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (village != null && sim != null) {
            // Estacionada: tudo vai para o estoque da vila (o carregamento leva para a nave).
            switch (kind) {
                case COAL_ORE -> sim.stockIn(village, COAL, 1, StockReason.GATHERED, now);
                case STONE -> sim.stockIn(village, COBBLE, 1, StockReason.GATHERED, now);
                case LOG_WOOD -> sim.stockIn(village, new Key("minecraft", "oak_log"), 1, StockReason.GATHERED, now);
                case LOG_CHARCOAL -> {
                    s.charcoal += 0.6; // 5 toras: 3 viram carvão, 2 de lenha na fogueira
                    int n = (int) s.charcoal;
                    s.charcoal -= n;
                    if (n > 0) sim.stockIn(village, CHARCOAL, n, StockReason.GATHERED, now);
                }
            }
            LweServer.get().ifPresent(LweServer::markDirty);
            return;
        }
        switch (kind) {
            case COAL_ORE -> ship.coal = Math.min(ShipSupply.COAL_CAP, ship.coal + 1);
            case LOG_WOOD -> ship.repairStock = Math.min(ShipSupply.REPAIR_CAP, ship.repairStock + 4);
            case STONE -> {
                int stone = ship.supply.cobbleChange + 1;
                ship.ammo = Math.min(ShipSupply.AMMO_CAP, ship.ammo + stone / 2);
                ship.supply.cobbleChange = stone % 2;
            }
            case LOG_CHARCOAL -> {
                s.charcoal += 0.6;
                int n = (int) s.charcoal;
                s.charcoal -= n;
                ship.coal = Math.min(ShipSupply.COAL_CAP, ship.coal + n);
            }
        }
        AeroShips.dirty();
    }

    @Nullable
    private static Settlement village(Site s) {
        if (s.village == null) return null;
        return LweServer.get().flatMap(LweServer::sim).flatMap(sim -> sim.communities().settlement(s.village)).orElse(null);
    }

    // ------------------------------------------------------------------ ferramentas

    private static void tools(CivilianBody b, @Nullable Kind kind) {
        ItemStack want = kind == null ? ItemStack.EMPTY : kind.wood() ? new ItemStack(Items.IRON_AXE) : new ItemStack(Items.IRON_PICKAXE);
        ItemStack have = b.getMainHandItem();
        boolean ours = have.isEmpty() || have.is(Items.IRON_AXE) || have.is(Items.IRON_PICKAXE);
        if (!ours) return; // não tira o que ele já tinha (luneta, espada)
        if (!ItemStack.isSameItem(have, want)) b.setItemSlot(EquipmentSlot.MAINHAND, want);
    }

    private static void drop(ServerLevel level, Site s, UUID id, Job j, CivilianBody b) {
        level.destroyBlockProgress(b.getId(), j.block, -1);
        s.jobs.remove(id);
        s.claimed.remove(j.block);
    }

    private static void stop(ServerLevel level, UUID id, Job j) {
        LweServer.get().flatMap(LweServer::embodiment).flatMap(e -> e.body(id)).ifPresent(body -> {
            level.destroyBlockProgress(body.getId(), j.block, -1);
            if (body instanceof CivilianBody c) tools(c, null);
        });
        LivingWorld.LOG.debug("Living World: {} larga o trabalho em {}", id, j.block);
    }
}
