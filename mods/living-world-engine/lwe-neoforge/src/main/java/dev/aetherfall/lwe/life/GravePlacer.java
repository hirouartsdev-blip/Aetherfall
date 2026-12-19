package dev.aetherfall.lwe.life;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.build.BuildPlacer;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.life.LifeBook;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * O cemitério da vila (item 2.2): cada morador que morre ganha uma lápide de verdade na beira da vila, com placa
 * ("Aqui jaz", nome, dia) e uma vela acesa em cima, sobre um montinho de terra. Só blocos do Minecraft, nada de fora.
 *
 * <p>Regras: só onde o chão é natural e livre (nunca em cima de construção, estrada ou bloco de jogador), só com o
 * lugar carregado (nunca carrega chunk) e só quando nenhum jogador está olhando de perto (a lápide não "aparece" na
 * frente de ninguém; quem chega depois encontra o túmulo pronto). As lápides ficam em fileiras, sempre do mesmo lado
 * da vila, para o cemitério crescer junto.
 */
public final class GravePlacer {
    /** Ninguém a menos que isso vê a lápide surgir. */
    static final double WITNESS = 24;

    private final MinecraftServer server;
    private final WorldSim sim;

    public GravePlacer(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:graves", 200, 5, this::pass);
    }

    private boolean pass(long now, Budget budget) {
        List<LifeBook.Grave> todo = new ArrayList<>();
        for (var g : sim.life().book().graves()) if (!g.placed()) todo.add(g);
        for (var g : todo) {
            if (!budget.hasTime()) return false;
            Settlement s = sim.communities().settlement(g.settlement()).orElse(null);
            if (s == null) continue;
            ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
            if (level == null) continue;
            place(level, s, g, now).ifPresent(at -> {
                sim.life().book().placeGrave(g.persona(), at.getX(), at.getY(), at.getZ());
                LweServer.get().ifPresent(LweServer::markDirty);
                LivingWorld.LOG.info("Living World: túmulo de {} no cemitério de {} em {}", g.name(), s.name(), at.toShortString());
            });
        }
        return true;
    }

    /** Põe a lápide de {@code g}; devolve onde ficou a pedra, ou vazio se agora não deu. */
    Optional<BlockPos> place(ServerLevel level, Settlement s, LifeBook.Grave g, long now) {
        BlockPos c = DimensionKeys.blockPos(s.center());
        if (!level.hasChunk(c.getX() >> 4, c.getZ() >> 4)) return Optional.empty();
        // Lado do cemitério: fixo por vila. "out" aponta para fora da vila; as fileiras correm de lado.
        double a = (s.id().getLeastSignificantBits() & 0xFFFF) / 65536.0 * Math.PI * 2;
        Direction out = Direction.fromYRot(Math.toDegrees(a));
        Direction side = out.getClockWise();
        int dist = Math.max(14, Math.min(40, (int) (s.radius() * 0.7)));
        BlockPos anchor = c.relative(out, dist);
        for (int attempt = 0; attempt < 24; attempt++) {
            int slot = g.index() + attempt * 7;          // pulando lugares que não servem
            int col = slot % 4, row = slot / 4;
            BlockPos column = anchor.relative(side, (col - 2) * 3).relative(out, row * 3);
            Optional<BlockPos> at = fits(level, s, column, out);
            if (at.isEmpty()) continue;
            if (level.getNearestPlayer(at.get().getX() + 0.5, at.get().getY(), at.get().getZ() + 0.5, WITNESS, false) != null)
                return Optional.empty(); // alguém vendo: espera
            build(level, at.get(), out, g);
            return at;
        }
        return Optional.empty();
    }

    /** A pedra vai em {@code column} (em cima do chão); o montinho fica do lado da vila. Vazio se o lugar não serve. */
    private Optional<BlockPos> fits(ServerLevel level, Settlement s, BlockPos column, Direction out) {
        BlockPos mound = column.relative(out.getOpposite());
        for (BlockPos q : new BlockPos[] {column, mound})
            if (!level.hasChunk(q.getX() >> 4, q.getZ() >> 4)) return Optional.empty();
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
        int ym = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, mound.getX(), mound.getZ());
        if (y != ym) return Optional.empty();
        BlockPos stone = new BlockPos(column.getX(), y, column.getZ()), front = new BlockPos(mound.getX(), y, mound.getZ());
        for (BlockPos q : new BlockPos[] {stone, front}) {
            BlockState ground = level.getBlockState(q.below());
            if (!ground.getFluidState().isEmpty() || ground.is(Blocks.DIRT_PATH)) return Optional.empty();
            if (!(ground.is(net.minecraft.tags.BlockTags.DIRT) || ground.is(net.minecraft.tags.BlockTags.SAND)
                    || ground.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || ground.is(Blocks.GRAVEL))) return Optional.empty();
            BlockState here = level.getBlockState(q), up = level.getBlockState(q.above());
            if (!(here.isAir() || here.canBeReplaced() && BuildPlacer.natural(here))) return Optional.empty();
            if (!(up.isAir() || up.canBeReplaced() && BuildPlacer.natural(up))) return Optional.empty();
        }
        for (var b : s.buildings())
            if (b.overlaps(Math.min(stone.getX(), front.getX()), Math.min(stone.getZ(), front.getZ()), 2, 2, 1)) return Optional.empty();
        return Optional.of(stone);
    }

    private void build(ServerLevel level, BlockPos stone, Direction out, LifeBook.Grave g) {
        BlockPos front = stone.relative(out.getOpposite());
        String sp = g.species().path();
        BlockState rock = sp.contains("goblin") || sp.contains("ogre") ? Blocks.MOSSY_COBBLESTONE.defaultBlockState()
                : sp.contains("illager") || sp.contains("pillager") ? Blocks.COBBLED_DEEPSLATE.defaultBlockState()
                : Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
        level.setBlock(stone, rock, 3);
        level.setBlock(stone.above(), Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.LIT, true), 3);
        // Montinho de terra na frente, e a placa presa na pedra virada para a vila.
        BlockPos dirt = front.below();
        if (level.getBlockState(dirt).is(net.minecraft.tags.BlockTags.DIRT)) level.setBlock(dirt, Blocks.COARSE_DIRT.defaultBlockState(), 3);
        level.setBlock(front, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, out.getOpposite()), 3);
        if (level.getBlockEntity(front) instanceof SignBlockEntity sign) {
            String name = g.name().length() > 15 ? g.name().substring(0, 15) : g.name();
            SignText text = new SignText()
                    .setMessage(0, Component.literal("Aqui jaz"))
                    .setMessage(1, Component.literal(name))
                    .setMessage(2, Component.literal(g.profession().map(k -> k.path().replace('_', ' ')).orElse("")))
                    .setMessage(3, Component.literal("dia " + (SimTime.day(g.died()) + 1)));
            sign.setText(text, true);
            sign.setWaxed(true);
            sign.setChanged();
            level.sendBlockUpdated(front, level.getBlockState(front), level.getBlockState(front), 3);
        }
    }
}
