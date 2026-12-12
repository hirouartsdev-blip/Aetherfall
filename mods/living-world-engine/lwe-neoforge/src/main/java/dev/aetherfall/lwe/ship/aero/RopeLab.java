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
    private static BlockPos crankPos;
    private static int crankTicks;
    private static boolean crankBack;

    /** Gira a manivela como um jogador segurando o botão: {@code turn} a cada tick. */
    public static void tick(net.minecraft.server.MinecraftServer server) {
        if (crankTicks <= 0 || crankPos == null) return;
        crankTicks--;
        if (server.overworld().getBlockEntity(crankPos) instanceof com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity c)
            c.turn(crankBack);
    }

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2)).then(Commands.literal("rope")
                .then(Commands.literal("hang").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(c -> hang(c, BlockPosArgument.getLoadedBlockPos(c, "pos")))))
                .then(Commands.literal("where").executes(RopeLab::where))
                .then(Commands.literal("post").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    // poste com um conector livre em cima: lugar para prender a ponta
                    BlockPos at = BlockPosArgument.getLoadedBlockPos(c, "pos");
                    ServerLevel l = c.getSource().getLevel();
                    l.setBlock(at, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
                    BlockState cs = block("simulated:rope_connector");
                    if (cs.hasProperty(DirectionalBlock.FACING)) cs = cs.setValue(DirectionalBlock.FACING, Direction.UP);
                    l.setBlock(at.above(), cs, Block.UPDATE_ALL);
                    return 1;
                })))
                .then(Commands.literal("crank").then(Commands.argument("ticks", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                        .then(Commands.argument("back", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
                            crankTicks = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "ticks");
                            crankBack = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "back");
                            return 1;
                        }))))));
    }

    private static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
    }

    private static int hang(CommandContext<CommandSourceStack> c, BlockPos at) {
        ServerLevel level = c.getSource().getLevel();
        BlockPos winch = at;
        BlockPos hook = at.below(3);
        level.setBlock(winch.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        BlockState ws = block("simulated:rope_winch");
        if (ws.hasProperty(DirectionalBlock.FACING)) ws = ws.setValue(DirectionalBlock.FACING, Direction.DOWN);
        level.setBlock(winch, ws, Block.UPDATE_ALL);
        // Manivela no eixo do carretel (é ela que o NPC gira para descer e subir a corda).
        Direction.Axis axis = ((com.simibubi.create.content.kinetics.base.IRotate) ws.getBlock()).getRotationAxis(ws);
        Direction side = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
        crankPos = winch.relative(side);
        level.setBlock(crankPos, block("create:hand_crank").setValue(DirectionalBlock.FACING, side), Block.UPDATE_ALL);
        BlockState hs = block("simulated:rope_connector");
        if (hs.hasProperty(DirectionalBlock.FACING)) hs = hs.setValue(DirectionalBlock.FACING, Direction.UP);

        BlockPos plot = FreeRope.spawnHook(level, winch, hook);
        boolean ok = plot != null;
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
        float rpm = level.getBlockEntity(winchPos) instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity k ? k.getSpeed() : 0;
        c.getSource().sendSuccess(() -> Component.literal("gancho " + pos + " · " + rope + " · carretel " + rpm + " rpm"), false);
        return 1;
    }

    private static String fmt(Vec3 v) {
        return String.format(Locale.ROOT, "%.2f %.2f %.2f", v.x, v.y, v.z);
    }
}
