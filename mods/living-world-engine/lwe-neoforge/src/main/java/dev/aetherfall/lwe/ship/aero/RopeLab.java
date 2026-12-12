package dev.aetherfall.lwe.ship.aero;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.rope.RopeStrandHolderBehavior;
import dev.simulated_team.simulated.content.blocks.rope.RopeStrandHolderBlockEntity;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

/**
 * Bancada de testes da corda com ponta solta: {@code /lwe rope hang <pos>} monta um carretel parado e um
 * gancho (Rope Connector) virado em sub-level próprio do Sable, preso à corda; {@code /lwe rope where} diz onde
 * o gancho está. Serve para ver se a ponta pendura e balança com a física antes de construir o resto em cima.
 */
public final class RopeLab {
    private RopeLab() {}

    private static BlockPos hookBlock; // bloco do gancho dentro do plot do sub-level
    private static BlockPos winchPos;

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2)).then(Commands.literal("rope")
                .then(Commands.literal("hang").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(c -> hang(c, BlockPosArgument.getLoadedBlockPos(c, "pos")))))
                .then(Commands.literal("where").executes(RopeLab::where))));
    }

    private static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
    }

    private static int hang(CommandContext<CommandSourceStack> c, BlockPos at) {
        ServerLevel level = c.getSource().getLevel();
        BlockPos winch = at;
        BlockPos hook = at.offset(4, -1, 0); // de lado: se a física pega, ele balança e para embaixo do carretel
        level.setBlock(winch.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(winch, block("simulated:rope_winch"), Block.UPDATE_ALL);
        BlockState hs = block("simulated:rope_connector");
        if (hs.hasProperty(DirectionalBlock.FACING)) hs = hs.setValue(DirectionalBlock.FACING, Direction.UP);
        level.setBlock(hook, hs, Block.UPDATE_ALL);

        List<BlockPos> blocks = List.of(hook);
        ServerSubLevel sub;
        try {
            sub = SubLevelAssemblyHelper.assembleBlocks(level, hook, blocks, BoundingBox3i.from(blocks));
        } catch (RuntimeException e) {
            c.getSource().sendFailure(Component.literal("o Sable recusou montar o gancho: " + e));
            return 0;
        }
        if (sub == null) { c.getSource().sendFailure(Component.literal("o Sable não montou o gancho")); return 0; }
        BlockPos plot = BlockPos.containing(sub.logicalPose().transformPositionInverse(Vec3.atCenterOf(hook)));

        RopeStrandHolderBehavior w = behavior(level, winch), h = behavior(level, plot);
        if (w == null || h == null) {
            c.getSource().sendFailure(Component.literal("sem comportamento de corda: carretel " + (w != null) + ", gancho " + (h != null) + " em " + plot));
            return 0;
        }
        boolean ok = w.createRope(h, false);
        hookBlock = plot;
        winchPos = winch;
        c.getSource().sendSuccess(() -> Component.literal("corda criada: " + ok + " · gancho no plot " + plot.toShortString()), true);
        return ok ? 1 : 0;
    }

    private static RopeStrandHolderBehavior behavior(ServerLevel level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof RopeStrandHolderBlockEntity r ? r.getBehavior() : null;
    }

    private static int where(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        if (hookBlock == null) { c.getSource().sendFailure(Component.literal("nenhum gancho")); return 0; }
        SubLevelAccess b = SableCompanion.INSTANCE.getContaining(level, hookBlock);
        String pos = b == null ? "sem sub-level" : fmt(b.logicalPose().transformPosition(Vec3.atCenterOf(hookBlock)));
        RopeStrandHolderBehavior w = behavior(level, winchPos);
        ServerRopeStrand s = w == null ? null : w.getOwnedStrand();
        String rope = s == null ? "sem corda" : s.getPoints().size() + " pontos, extensão " + String.format(Locale.ROOT, "%.2f", s.getExtension());
        c.getSource().sendSuccess(() -> Component.literal("gancho " + pos + " · " + rope), false);
        return 1;
    }

    private static String fmt(Vec3 v) {
        return String.format(Locale.ROOT, "%.2f %.2f %.2f", v.x, v.y, v.z);
    }
}
