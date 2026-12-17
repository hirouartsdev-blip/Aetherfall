package dev.aetherfall.lwe.gather;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.NpcBobber;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pescador com corpo (pedido do dono, 2026-12-13): vai até a beira da água perto da vila, lança a linha, a boia cai na
 * água e fica boiando; quando o peixe morde, a boia afunda e espirra, ele puxa a linha e o que veio no anzol vai para o
 * estoque da vila. Depois lança de novo. Pose de Villager: as duas mãos juntas na frente, com a vara no meio.
 *
 * <p>O que vem no anzol sai da mesma tabela de pesca do Minecraft (peixes e, às vezes, lixo). Os tesouros não vêm: a
 * tabela só os dá para o anzol do jogador em águas abertas.
 *
 * <p>Desempenho: a beira da água é procurada no máximo uma vez a cada 5 minutos por vila (só em chunks carregados, pela
 * altura do terreno) e guardada; cada pescador escolhe um dos lugares achados. A pesca anda a cada 5 ticks.
 *
 * <p>Longe dos jogadores (sem corpo), a pesca ainda não produz nada na simulação: isso é da economia (outro módulo).
 */
public final class Fisher {
    /** Até onde procura água além do raio da vila (blocos). */
    static final int SEARCH_EXTRA = 24;
    /** Espera pela mordida, em ticks (o Minecraft usa de 100 a 600). Os testes podem encurtar. */
    public static int biteMin = 100, biteMax = 500;

    private Fisher() {}

    /** Um lugar para pescar: onde ficar em pé e o ponto da água para onde lançar. */
    record Spot(BlockPos stand, BlockPos water) {}

    /** Pesca em andamento de um corpo. */
    public static final class Trip {
        final Spot spot;
        @Nullable NpcBobber bobber;
        long next;          // quando acontece o próximo passo
        int phase;          // 0 andando, 1 esperando a boia assentar, 2 esperando mordida, 3 mordendo, 4 pausa
        final UUID home;

        Trip(Spot spot, UUID home) {
            this.spot = spot;
            this.home = home;
        }
    }

    private record Found(long at, List<Spot> spots) {}

    private static final Map<UUID, Found> FOUND = new HashMap<>();

    /**
     * Chamado pela rotina (a cada poucos segundos) quando o trabalho é pescar. Devolve falso se não há água por perto:
     * aí a rotina faz o trabalho de sempre.
     */
    public static boolean step(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, long now) {
        if (body.fishing == null) {
            List<Spot> spots = spots(level, home, now);
            if (spots.isEmpty()) return false;
            UUID id = body.personaId().orElse(body.getUUID());
            Spot spot = spots.get(Math.floorMod(id.hashCode(), spots.size()));
            body.fishing = new Trip(spot, home.id());
        }
        Trip t = body.fishing;
        if (t.phase == 0) {
            Vec3 stand = Vec3.atBottomCenterOf(t.spot.stand());
            if (body.position().distanceToSqr(stand) > 1.2) body.walkExactlyTo(stand, 0.7f);
        }
        return true;
    }

    /** Anda a pesca (o corpo chama a cada 5 ticks). */
    public static void tick(CivilianBody body, ServerLevel level, long now) {
        Trip t = body.fishing;
        if (t == null) return;
        if (body.activity().orElse(null) != Activity.WORK || body.getTarget() != null || body.retreating()) {
            stop(body);
            return;
        }
        Vec3 stand = Vec3.atBottomCenterOf(t.spot.stand());
        Vec3 water = Vec3.atCenterOf(t.spot.water());
        if (t.phase == 0) {
            if (body.position().distanceToSqr(stand) > 1.2) return;
            body.getNavigation().stop();
            holdRod(body);
            face(body, water);
            Vec3 from = body.getEyePosition().add(body.getLookAngle().scale(0.6));
            Vec3 d = water.subtract(from);
            double flat = Math.sqrt(d.x * d.x + d.z * d.z);
            // Arremesso em arco até o ponto da água (o tempo de voo cresce com a distância).
            double ticks = Math.max(8, flat * 3);
            Vec3 v = new Vec3(d.x / ticks, (d.y + 0.5 * 0.04 * ticks * ticks) / ticks, d.z / ticks);
            t.bobber = NpcBobber.cast(level, body, from, v);
            t.phase = 1;
            t.next = now + 60;
            return;
        }
        body.busyHands(CivilianBody.HANDS_FISH, 20);
        face(body, t.bobber != null ? t.bobber.position() : water);
        if (t.bobber == null || t.bobber.isRemoved()) {
            t.phase = 0;
            return;
        }
        if (now < t.next) return;
        switch (t.phase) {
            case 1 -> {
                if (!t.bobber.inWater()) {
                    // Caiu no seco: esse lugar não serve. Procura outro.
                    t.bobber.discard();
                    FOUND.remove(t.home);
                    stop(body);
                    return;
                }
                t.phase = 2;
                t.next = now + biteMin + body.getRandom().nextInt(Math.max(1, biteMax - biteMin));
            }
            case 2 -> {
                t.bobber.setBiting(true);
                t.phase = 3;
                t.next = now + 12;
            }
            case 3 -> {
                reel(body, level, t, now);
                t.phase = 4;
                t.next = now + 40;
            }
            case 4 -> t.phase = 0; // lança de novo
            default -> t.phase = 0;
        }
    }

    /** Puxa a linha: o que veio no anzol vai para o estoque da vila. */
    private static void reel(CivilianBody body, ServerLevel level, Trip t, long now) {
        NpcBobber b = t.bobber;
        t.bobber = null;
        if (b == null) return;
        body.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.NEUTRAL, 1f, 1f);
        ItemStack rod = body.getMainHandItem().is(Items.FISHING_ROD) ? body.getMainHandItem() : new ItemStack(Items.FISHING_ROD);
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, b.position())
                .withParameter(LootContextParams.TOOL, rod)
                .withParameter(LootContextParams.THIS_ENTITY, b)
                .create(LootContextParamSets.FISHING);
        List<ItemStack> loot = level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.FISHING).getRandomItems(params);
        b.discard();
        var sim = body.sim().orElse(null);
        var home = sim == null ? null : sim.communities().settlement(t.home).orElse(null);
        for (ItemStack s : loot) {
            if (s.isEmpty()) continue;
            var id = BuiltInRegistries.ITEM.getKey(s.getItem());
            if (home != null) sim.stockIn(home, Key.of(id.getNamespace(), id.getPath()), s.getCount(), StockReason.GATHERED, now);
            LivingWorld.LOG.debug("Living World: {} pescou {}", body.getName().getString(), s);
        }
    }

    /** Larga a pesca: recolhe a linha e guarda a vara. */
    public static void stop(CivilianBody body) {
        Trip t = body.fishing;
        body.fishing = null;
        if (t != null && t.bobber != null) t.bobber.discard();
        if (body.getMainHandItem().is(Items.FISHING_ROD)) body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    private static void holdRod(CivilianBody body) {
        if (!body.getMainHandItem().is(Items.FISHING_ROD)) {
            body.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.FISHING_ROD));
            body.setDropChance(EquipmentSlot.MAINHAND, 0f);
        }
    }

    private static void face(CivilianBody body, Vec3 at) {
        double fx = at.x - body.getX(), fz = at.z - body.getZ();
        if (fx * fx + fz * fz < 1e-4) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-fx, fz));
        body.setYRot(yaw);
        body.yBodyRot = yaw;
        body.getLookControl().setLookAt(at.x, at.y, at.z);
    }

    // ------------------------------------------------------------------ beira da água

    /** Lugares de pesca da vila (guardados por 5 minutos). */
    /** Para a pesca com lança dos ogros: lugares da vila (onde ficar em pé, ponto da água). */
    public static List<BlockPos[]> standAndWater(ServerLevel level, Settlement home, long now) {
        return spots(level, home, now).stream().map(s -> new BlockPos[] {s.stand(), s.water()}).toList();
    }

    static List<Spot> spots(ServerLevel level, Settlement home, long now) {
        Found f = FOUND.get(home.id());
        if (f != null && now - f.at() < 6000) return f.spots();
        List<Spot> found = search(level, BlockPos.containing(home.center().x(), home.center().y(), home.center().z()),
                home.radius() + SEARCH_EXTRA);
        FOUND.put(home.id(), new Found(now, found));
        return found;
    }

    /**
     * Procura, do centro para fora, colunas de água parada com chão firme ao lado (onde ficar em pé) e pelo menos 3
     * blocos de água na frente (onde a boia cai). Só lê chunks já carregados. Devolve até 4 lugares bem separados.
     */
    static List<Spot> search(ServerLevel level, BlockPos center, int radius) {
        List<int[]> offsets = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++)
                if (dx * dx + dz * dz <= radius * radius) offsets.add(new int[] {dx, dz});
        offsets.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        List<Spot> out = new ArrayList<>();
        for (int[] o : offsets) {
            int x = center.getX() + o[0], z = center.getZ() + o[1];
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            BlockPos w = surfaceWater(level, x, z);
            if (w == null) continue;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                Spot s = spotFacing(level, w, dir);
                if (s == null) continue;
                if (out.stream().anyMatch(e -> e.stand().distSqr(s.stand()) < 36)) continue;
                out.add(s);
                break;
            }
            if (out.size() >= 4) break;
        }
        return out;
    }

    /**
     * O bloco de água da superfície na coluna, se houver água parada com ar em cima. Desce da altura do terreno
     * pulando ar, folhas e barreira (ponte de folhas, copa de árvore por cima do rio, teto dos testes) até 8 blocos.
     */
    @Nullable
    private static BlockPos surfaceWater(ServerLevel level, int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) return null;
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, top, z);
        for (int i = 0; i < 8 && p.getY() > level.getMinBuildHeight(); i++, p.move(Direction.DOWN)) {
            var state = level.getBlockState(p);
            var fluid = level.getFluidState(p);
            if (fluid.is(FluidTags.WATER)) {
                return fluid.isSource() && level.getBlockState(p.above()).isAir() ? p.immutable() : null;
            }
            if (state.isAir() || state.is(net.minecraft.tags.BlockTags.LEAVES) || state.is(net.minecraft.world.level.block.Blocks.BARRIER)) continue;
            return null; // chão ou outro bloco antes de achar água
        }
        return null;
    }

    /**
     * Com a água em {@code w}: chão firme do lado oposto a {@code out} (onde fica em pé, à altura da água) e água na
     * direção {@code out} até 3 blocos (para onde lança).
     */
    @Nullable
    private static Spot spotFacing(ServerLevel level, BlockPos w, Direction out) {
        BlockPos standCol = w.relative(out.getOpposite());
        if (!level.hasChunk(standCol.getX() >> 4, standCol.getZ() >> 4)) return null;
        // Em pé na margem: no nível da água ou um bloco acima (sem barranco alto).
        BlockPos stand = null;
        for (int dy = 1; dy <= 2 && stand == null; dy++) {
            BlockPos at = standCol.atY(w.getY() + dy);
            var ground = level.getBlockState(at.below());
            if (ground.isSolid() && level.getFluidState(at.below()).isEmpty()
                    && level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()) stand = at;
        }
        if (stand == null) return null;
        BlockPos far = w.relative(out, 3);
        for (int i = 0; i <= 3; i++) {
            BlockPos c = w.relative(out, i);
            if (surfaceWater(level, c.getX(), c.getZ()) == null) return null;
        }
        return new Spot(stand, far);
    }
}
