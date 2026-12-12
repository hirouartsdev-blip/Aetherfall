package dev.aetherfall.lwe.ship.aero;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** {@code /lwe ship ...}: ferramentas de administrador para montar e testar naves (só com o Aeronautics instalado). */
public final class ShipCommands {
    private ShipCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2))
                .then(Commands.literal("ship")
                        .then(Commands.literal("spawn")
                                .then(Commands.argument("template", StringArgumentType.word())
                                        .suggests((c, b) -> {
                                            for (String t : new String[] {"airship", "pillager_airship", "airballoon", "pillager_airballoon"}) b.suggest(t);
                                            return b.buildFuture();
                                        })
                                        .executes(c -> spawn(c, 0))
                                        .then(Commands.argument("rotation", IntegerArgumentType.integer(0, 3)).executes(c -> spawn(c, IntegerArgumentType.getInteger(c, "rotation"))))))
                        .then(Commands.literal("list").executes(ShipCommands::list))
                        .then(Commands.argument("id", IntegerArgumentType.integer(1))
                                .then(Commands.literal("info").executes(ShipCommands::info))
                                .then(Commands.literal("helm")
                                        .then(Commands.argument("degrees", FloatArgumentType.floatArg(-90, 90)).executes(ShipCommands::helm))
                                        .then(Commands.literal("release").executes(ShipCommands::release)))
                                .then(Commands.literal("throttle")
                                        .then(Commands.argument("signal", IntegerArgumentType.integer(0, 15)).executes(ShipCommands::throttle)))
                                .then(Commands.literal("engine")
                                        .then(Commands.literal("on").executes(c -> engine(c, true)))
                                        .then(Commands.literal("off").executes(c -> engine(c, false))))
                                .then(Commands.literal("fuel")
                                        .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 36000)).executes(ShipCommands::fuel))))));
    }

    private static AeroShip ship(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        int id = IntegerArgumentType.getInteger(c, "id");
        return AeroShips.get(id).orElseThrow(() -> fail("Nave " + id + " não existe (veja /lwe ship list)"));
    }

    private static CommandSyntaxException fail(String msg) {
        return new SimpleCommandExceptionType(Component.literal(msg)).create();
    }

    private static int spawn(CommandContext<CommandSourceStack> c, int rot) throws CommandSyntaxException {
        ServerLevel level = c.getSource().getLevel();
        BlockPos at = BlockPos.containing(c.getSource().getPosition());
        try {
            AeroShip s = AeroShips.spawn(level, StringArgumentType.getString(c, "template"), at, Rotation.values()[rot]);
            c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + " (" + s.template + ") montada. Controles: timão "
                    + s.helm.toShortString() + ", aceleração " + str(s.throttle) + ", alavanca da hélice " + str(s.engineLever)
                    + ", motor " + str(s.engine) + ", queimador " + str(s.burner)), true);
            return s.id;
        } catch (AeroShips.ShipException e) {
            throw fail("Não montou: " + e.getMessage());
        }
    }

    private static String str(BlockPos p) {
        return p == null ? "—" : p.toShortString();
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        if (AeroShips.all().isEmpty()) c.getSource().sendSuccess(() -> Component.literal("Nenhuma nave"), false);
        for (AeroShip s : AeroShips.all()) {
            String where = AeroShips.body(level, s).map(b -> fmt(b.logicalPose().position().x(), b.logicalPose().position().y(), b.logicalPose().position().z())).orElse("fora do mundo carregado");
            c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + " (" + s.template + "): " + where), false);
        }
        return AeroShips.all().size();
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        ServerLevel level = c.getSource().getLevel();
        var body = AeroShips.body(level, s).orElseThrow(() -> fail("Nave " + s.id + " não está no mundo carregado"));
        var p = body.logicalPose().position();
        Vec3 v = AeroShips.velocity(body);
        String helmWorld = AeroShips.worldPos(level, s, s.helm).map(h -> fmt(h.x, h.y, h.z)).orElse("?");
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "Nave %d: posição %s · proa %.0f° · velocidade %.2f m/s (vertical %.2f) · timão no mundo em %s · aceleração %d · hélice %s · combustível %ds",
                s.id, fmt(p.x(), p.y(), p.z()), AeroShips.yaw(body), v.length(), v.y, helmWorld,
                AeroShips.throttle(level, s), String.valueOf(AeroShips.engineLever(level, s)), AeroShips.fuel(level, s) / 20)), false);
        return 1;
    }

    private static String fmt(double x, double y, double z) {
        return String.format(Locale.ROOT, "%.1f %.1f %.1f", x, y, z);
    }

    private static int helm(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        float deg = FloatArgumentType.getFloat(c, "degrees");
        if (!AeroShips.helm(c.getSource().getLevel(), s, deg)) throw fail("Timão não encontrado");
        s.manualHelm = deg;
        c.getSource().sendSuccess(() -> Component.literal("Timão da nave " + s.id + " em " + deg + "° (segurado até 'release')"), true);
        return 1;
    }

    private static int release(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        s.manualHelm = Float.NaN;
        AeroShips.releaseHelm(c.getSource().getLevel(), s);
        c.getSource().sendSuccess(() -> Component.literal("Timão da nave " + s.id + " solto"), true);
        return 1;
    }

    private static int throttle(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        int sig = IntegerArgumentType.getInteger(c, "signal");
        if (!AeroShips.throttle(c.getSource().getLevel(), s, sig)) throw fail("Alavanca de aceleração não encontrada");
        c.getSource().sendSuccess(() -> Component.literal("Aceleração da nave " + s.id + " em " + sig), true);
        return 1;
    }

    private static int engine(CommandContext<CommandSourceStack> c, boolean on) throws CommandSyntaxException {
        AeroShip s = ship(c);
        if (!AeroShips.engineLever(c.getSource().getLevel(), s, on)) throw fail("Alavanca da hélice não encontrada");
        c.getSource().sendSuccess(() -> Component.literal("Hélice da nave " + s.id + (on ? " ligada" : " desligada")), true);
        return 1;
    }

    private static int fuel(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        int sec = IntegerArgumentType.getInteger(c, "seconds");
        if (!AeroShips.fuel(c.getSource().getLevel(), s, sec * 20)) throw fail("Motor não encontrado");
        c.getSource().sendSuccess(() -> Component.literal("Motor da nave " + s.id + " com " + sec + " s de combustível"), true);
        return 1;
    }
}
