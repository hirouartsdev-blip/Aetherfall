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
                        .then(Commands.literal("yard").executes(c -> {
                            var sim = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim).orElse(null);
                            boolean ok = sim != null && AeroShips.data() != null && PaperShips.yard(c.getSource().getLevel(), AeroShips.data(), sim, c.getSource().getLevel().getGameTime());
                            c.getSource().sendSuccess(() -> Component.literal(ok ? "Uma vila construiu uma nave (ver log)" : "Nenhuma vila pode construir agora"), false);
                            return 1;
                        }))
                        .then(Commands.literal("towns").executes(c -> {
                            String t = ShipDirector.towns(c.getSource().getLevel());
                            c.getSource().sendSuccess(() -> Component.literal(t), false);
                            return 1;
                        }))
                        .then(Commands.argument("id", IntegerArgumentType.integer(1))
                                .then(Commands.literal("info").executes(ShipCommands::info))
                                .then(Commands.literal("rope")
                                        .then(Commands.literal("install").executes(c -> rope(c, ShipRope.install(c.getSource().getLevel(), ship(c)))))
                                        .then(Commands.literal("remove").executes(c -> rope(c, ShipRope.remove(c.getSource().getLevel(), ship(c)))))
                                        .then(Commands.literal("down").then(Commands.argument("count", IntegerArgumentType.integer(1, 20))
                                                .executes(c -> rope(c, ShipRope.disembark(c.getSource().getLevel(), ship(c), IntegerArgumentType.getInteger(c, "count"))))))
                                        .then(Commands.literal("up").executes(c -> rope(c, ShipRope.embark(c.getSource().getLevel(), ship(c)))))
                                        .then(Commands.literal("status").executes(c -> rope(c, ShipRope.status(c.getSource().getLevel(), ship(c)))))
                                        .then(Commands.literal("cam").executes(c -> {
                                            ShipCamera.watchRope(c.getSource().getPlayerOrException(), ship(c).id);
                                            return rope(c, "câmera na corda (pare com /lwe ship <id> unwatch)");
                                        })))
                                .then(Commands.literal("helm")
                                        .then(Commands.argument("degrees", FloatArgumentType.floatArg(-90, 90)).executes(ShipCommands::helm))
                                        .then(Commands.literal("release").executes(ShipCommands::release)))
                                .then(Commands.literal("throttle")
                                        .then(Commands.argument("signal", IntegerArgumentType.integer(0, 15)).executes(ShipCommands::throttle)))
                                .then(Commands.literal("engine")
                                        .then(Commands.literal("on").executes(c -> engine(c, true)))
                                        .then(Commands.literal("off").executes(c -> engine(c, false))))
                                .then(Commands.literal("crew")
                                        .then(Commands.argument("species", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                                                .then(Commands.argument("faction", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                                                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 16)).executes(ShipCommands::crew)))))
                                .then(Commands.literal("mage").executes(ShipCommands::mage))
                                .then(Commands.literal("goto")
                                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).executes(ShipCommands::goTo)))
                                .then(Commands.literal("hold").executes(ShipCommands::hold))
                                .then(Commands.literal("mission")
                                        .then(Commands.literal("patrol").then(Commands.argument("a", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).then(Commands.argument("b", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3())
                                                .executes(c -> mission(c, ShipMission.Kind.PATROL, 0))
                                                .then(Commands.argument("c", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).executes(c -> mission(c, ShipMission.Kind.PATROL, 0))))))
                                        .then(Commands.literal("cargo").then(Commands.argument("a", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).then(Commands.argument("b", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3())
                                                .executes(c -> mission(c, ShipMission.Kind.CARGO, 0)))))
                                        .then(Commands.literal("transport").then(Commands.argument("a", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).then(Commands.argument("b", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3())
                                                .then(Commands.argument("passengers", IntegerArgumentType.integer(1, 8))
                                                        .executes(c -> mission(c, ShipMission.Kind.TRANSPORT, IntegerArgumentType.getInteger(c, "passengers")))))))
                                        .then(Commands.literal("trade").then(Commands.argument("a", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).then(Commands.argument("b", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3())
                                                .executes(c -> mission(c, ShipMission.Kind.TRADE, 0))
                                                .then(Commands.argument("c", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).executes(c -> mission(c, ShipMission.Kind.TRADE, 0))))))
                                        .then(Commands.literal("stop").executes(ShipCommands::missionStop)))
                                .then(Commands.literal("escort")
                                        .then(Commands.argument("lead", IntegerArgumentType.integer(1)).executes(ShipCommands::escort))
                                        .then(Commands.literal("stop").executes(c -> {
                                            AeroShip s = ship(c);
                                            s.escortOf = -1;
                                            s.target = null;
                                            AeroShips.dirty();
                                            c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + " deixou a escolta"), true);
                                            return 1;
                                        })))
                                .then(Commands.literal("watch")
                                        .then(Commands.argument("other", IntegerArgumentType.integer(1)).executes(ShipCommands::watch)
                                                .then(Commands.argument("side", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(-1, 1)).executes(ShipCommands::watch))))
                                .then(Commands.literal("unwatch").executes(c -> {
                                    ShipCamera.stop(c.getSource().getPlayerOrException());
                                    return 1;
                                }))
                                .then(Commands.literal("view")
                                        .then(Commands.argument("offset", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3(false)).executes(ShipCommands::view)
                                                .then(Commands.argument("look", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3(false)).executes(ShipCommands::view))))
                                .then(Commands.literal("materials")
                                        .then(Commands.argument("count", IntegerArgumentType.integer(0, 100000)).executes(ShipCommands::materials)))
                                .then(Commands.literal("damage")
                                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 500)).executes(ShipCommands::damage)))
                                .then(Commands.literal("ammo")
                                        .then(Commands.argument("count", IntegerArgumentType.integer(0, 4096)).executes(ShipCommands::ammo)))
                                .then(Commands.literal("fire")
                                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).executes(ShipCommands::fire)))
                                .then(Commands.literal("supply").executes(ShipCommands::supply))
                                .then(Commands.literal("unpaper").executes(c -> {
                                    AeroShip s = ship(c);
                                    boolean ok = s.paper && PaperShips.unstow(c.getSource().getLevel(), s);
                                    c.getSource().sendSuccess(() -> Component.literal(ok ? "Nave " + s.id + " voltou ao mundo" : "Nave " + s.id + " não voltou (não é registro, ou área descarregada/ocupada)"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("paper").executes(c -> {
                                    AeroShip s = ship(c);
                                    boolean ok = PaperShips.stow(c.getSource().getLevel(), s, c.getSource().getLevel().getGameTime(), true);
                                    c.getSource().sendSuccess(() -> Component.literal(ok ? "Nave " + s.id + " virou registro" : "Nave " + s.id + " não pode virar registro agora (corda, combate ou abastecendo)"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("auto")
                                        .then(Commands.literal("on").executes(c -> { AeroShip s = ship(c); s.auto = true; AeroShips.dirty(); c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ": o diretor escolhe as viagens"), true); return 1; }))
                                        .then(Commands.literal("off").executes(c -> { AeroShip s = ship(c); s.auto = false; AeroShips.dirty(); c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ": só com ordens"), true); return 1; })))
                                .then(Commands.literal("walkmap").executes(c -> {
                                    AeroShip s = ship(c);
                                    ShipWalk.Grid g = ShipWalk.grid(c.getSource().getLevel(), s, c.getSource().getLevel().getGameTime());
                                    String m = g == null ? "sem mapa" : ShipWalk.draw(c.getSource().getLevel(), s, g);
                                    StringBuilder dk = new StringBuilder("\nconvés (do posto do capitão; * = alcançável andando):");
                                    var reach = ShipRope.walkableDeck(c.getSource().getLevel(), s);
                                    for (net.minecraft.core.BlockPos dp : s.deck) dk.append(' ').append(dp.getX() - s.post.getX()).append(',').append(dp.getY() - s.post.getY()).append(',').append(dp.getZ() - s.post.getZ()).append(reach.contains(dp) ? "*" : "");
                                    if (s.board != null) dk.append("\nportinhola: ").append(s.board.getX() - s.post.getX()).append(',').append(s.board.getY() - s.post.getY()).append(',').append(s.board.getZ() - s.post.getZ());
                                    if (g != null) for (net.minecraft.core.BlockPos cp : g.cells) {
                                        var lv = c.getSource().getLevel();
                                        dk.append("\n  casa ").append(cp.getX() - s.post.getX()).append(',').append(cp.getY() - s.post.getY()).append(',').append(cp.getZ() - s.post.getZ()).append(": embaixo ")
                                                .append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(lv.getBlockState(cp.below()).getBlock()).getPath());
                                        for (net.minecraft.core.Direction dd : net.minecraft.core.Direction.Plane.HORIZONTAL)
                                            dk.append(", ").append(dd.getName()).append(' ').append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(lv.getBlockState(cp.relative(dd)).getBlock()).getPath())
                                                    .append("/").append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(lv.getBlockState(cp.relative(dd).below()).getBlock()).getPath());
                                    }
                                    m += dk;
                                    dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: nave {}: mapa do convés{}", s.id, m);
                                    c.getSource().sendSuccess(() -> Component.literal("Mapa da nave " + s.id + " no log do servidor"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("coal")
                                        .then(Commands.argument("count", IntegerArgumentType.integer(0, 4096)).executes(ShipCommands::coal)))
                                .then(Commands.literal("fuel")
                                        .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 36000)).executes(ShipCommands::fuel))))));
    }

    private static int rope(CommandContext<CommandSourceStack> c, String msg) throws CommandSyntaxException {
        AeroShip s = ship(c);
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ", corda: " + msg), true);
        return 1;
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
            String where = s.paper ? "no papel em " + fmt(s.paperPos.x, s.paperPos.y, s.paperPos.z) : AeroShips.body(level, s).map(b -> fmt(b.logicalPose().position().x(), b.logicalPose().position().y(), b.logicalPose().position().z())).orElse("fora do mundo carregado");
            c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + " (" + s.template + "): " + where), false);
        }
        return AeroShips.all().size();
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        ServerLevel level = c.getSource().getLevel();
        if (s.paper) {
            c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                    "Nave %d [no papel, %s]: posição %.0f %.0f %.0f · rumo %.0f° · %d carvões · %d balas (%d canhões) · %d blocos quebrados · tripulação %d · serviço: %s%s",
                    s.id, s.template, s.paperPos.x, s.paperPos.y, s.paperPos.z, s.paperYaw, s.coal, s.ammo, s.paperGuns, s.paperBroken.size(),
                    s.crew.size(), s.mission != null ? s.mission.describe() : "nenhum", s.escortOf >= 0 ? " · escoltando " + s.escortOf : "")), false);
            return 1;
        }
        var body = AeroShips.body(level, s).orElseThrow(() -> fail("Nave " + s.id + " não está no mundo carregado"));
        var p = body.logicalPose().position();
        Vec3 v = AeroShips.velocity(body);
        String helmWorld = AeroShips.worldPos(level, s, s.helm).map(h -> fmt(h.x, h.y, h.z)).orElse("?");
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "Nave %d [%s]: posição %s · proa %.0f° · velocidade %.2f m/s (vertical %.2f) · timão no mundo em %s · aceleração %d · hélice %s · combustível %ds + %d carvões · canhões %d, %d balas · reparo: %d blocos faltando, %d de material · tripulação %d · %s",
                s.id, s.state, fmt(p.x(), p.y(), p.z()), AeroShips.yaw(body, s), v.length(), v.y, helmWorld,
                AeroShips.throttle(level, s), String.valueOf(AeroShips.engineLever(level, s)), AeroShips.fuel(level, s) / 20,
                s.coal, s.cannons.size(), s.ammo, s.damaged.size(), s.repairStock, s.crew.size(), s.status) + ShipSupply.describe(s)), false);
        if (s.mission != null || s.escortOf >= 0 || !s.contracts.isEmpty())
            c.getSource().sendSuccess(() -> Component.literal("Serviço: " + (s.mission != null ? s.mission.describe() : "nenhum")
                    + (s.escortOf >= 0 ? " · escoltando a nave " + s.escortOf : "")
                    + (s.contracts.isEmpty() ? "" : " · " + s.contracts.size() + " soldado(s) com contrato")), false);
        if (!s.combat.isEmpty()) {
            long left = (s.alarmUntil - level.getGameTime()) / 20;
            c.getSource().sendSuccess(() -> Component.literal("Combate: " + s.combat + (left > 0 ? " · alarme por mais " + left + " s" : " · sem alarme")
                    + String.format(Locale.ROOT, " · manobra: %s · força %.1f × %.1f · integridade %.0f%%", s.tactic.label, s.myPower, s.foePower,
                    100 * ShipTactics.integrity(s))), false);
        }
        if (!s.fallen.isEmpty()) {
            StringBuilder fb = new StringBuilder("Caíram e estão em terra: ");
            for (java.util.UUID u : s.fallen)
                fb.append(dev.aetherfall.lwe.core.LweServer.get().flatMap(x -> x.sim()).flatMap(sm -> sm.personas().get(u)).map(pp -> pp.name()).orElse(u.toString().substring(0, 8))).append(" ");
            c.getSource().sendSuccess(() -> Component.literal(fb.toString()), false);
        }
        if (!s.damaged.isEmpty()) {
            StringBuilder sb = new StringBuilder("Faltando: ");
            int k = 0;
            for (int i : s.damaged) {
                if (k++ >= 8) { sb.append("…"); break; }
                var p0 = s.designPos.get(i);
                sb.append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.designState.get(i).getBlock()).getPath())
                        .append(" (agora ").append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(p0).getBlock()).getPath()).append(") ");
            }
            c.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
        }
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

    private static int crew(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        var lwe = dev.aetherfall.lwe.core.LweServer.get().orElseThrow(() -> fail("Living World não está ativo"));
        var sim = lwe.sim().orElseThrow(() -> fail("Living World não está ativo"));
        var species = key(net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "species"));
        var faction = key(net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "faction"));
        ServerLevel level = c.getSource().getLevel();
        Vec3 at = AeroShips.worldPos(level, s, s.post).orElseThrow(() -> fail("Nave " + s.id + " não está no mundo carregado"));
        int n = IntegerArgumentType.getInteger(c, "count"), made = 0;
        if (s.maxCrew > 0) {
            n = Math.min(n, s.maxCrew - s.crew.size());
            if (n <= 0) throw fail("A nave " + s.id + " já está cheia (cabem " + s.maxCrew + ")");
        }
        for (int i = 0; i < n; i++) {
            String name = species.path().substring(0, 1).toUpperCase(Locale.ROOT) + species.path().substring(1) + " " + (sim.personas().size() + 1);
            java.util.Optional<dev.aetherfall.lwe.sim.persona.Persona> p;
            try {
                p = sim.createPersona(name, species, java.util.Optional.of(faction), dev.aetherfall.lwe.world.DimensionKeys.location(level, at), level.getGameTime());
            } catch (IllegalArgumentException e) {
                throw fail(e.getMessage());
            }
            if (p.isEmpty()) break;
            s.crew.add(p.get().id());
            // Fixa já: senão o laço geral de corpos cria o tripulante no chão embaixo da nave antes de ele embarcar.
            lwe.embodiment().ifPresent(e -> e.pin(p.get().id()));
            made++;
        }
        if (made == 0) throw fail("Limite de Personas atingido: ninguém embarcou");
        s.state = AeroShip.State.CREWED;
        AeroShips.dirty();
        lwe.markDirty();
        int m = made;
        c.getSource().sendSuccess(() -> Component.literal(m + " tripulantes embarcaram na nave " + s.id + " (o primeiro é o capitão)"), true);
        return m;
    }

    /**
     * Embarca um mago da mesma espécie e facção da tripulação (evocador, se for illager), já com estudo de alguns
     * anos (grau médio). Na luta ele vai para a amurada do lado do inimigo e lança magia na outra nave.
     */
    private static int mage(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        var lwe = dev.aetherfall.lwe.core.LweServer.get().orElseThrow(() -> fail("Living World não está ativo"));
        var sim = lwe.sim().orElseThrow(() -> fail("Living World não está ativo"));
        ServerLevel level = c.getSource().getLevel();
        var model = s.crew.stream().map(id -> sim.personas().get(id)).flatMap(java.util.Optional::stream)
                .filter(dev.aetherfall.lwe.sim.persona.Persona::alive).findFirst()
                .orElseThrow(() -> fail("A nave " + s.id + " não tem tripulação para dizer de que povo é o mago"));
        Vec3 at = AeroShips.worldPos(level, s, s.post).orElseThrow(() -> fail("Nave " + s.id + " não está no mundo carregado"));
        boolean illager = model.species().path().equals("illager");
        var prof = dev.aetherfall.lwe.sim.id.Key.lwe(illager ? "evoker" : "mage");
        String name = (illager ? "Evocador " : "Mago ") + (sim.personas().size() + 1);
        var p = sim.createPersona(name, model.species(), model.faction(), dev.aetherfall.lwe.world.DimensionKeys.location(level, at), level.getGameTime())
                .orElseThrow(() -> fail("Limite de Personas atingido"));
        p.setProfession(java.util.Optional.of(prof));
        p.grimoire().addArcana(400);
        for (int i = 0; i < 6; i++) sim.magic().study(p, new java.util.SplittableRandom(level.random.nextLong()));
        s.crew.add(p.id());
        lwe.embodiment().ifPresent(e -> e.pin(p.id()));
        AeroShips.dirty();
        lwe.markDirty();
        c.getSource().sendSuccess(() -> Component.literal(name + " embarcou na nave " + s.id + " (" + sim.magic().circle(p) + ")"), true);
        return 1;
    }

    private static dev.aetherfall.lwe.sim.id.Key key(net.minecraft.resources.ResourceLocation id) {
        return dev.aetherfall.lwe.world.DimensionKeys.key(id);
    }

    private static int mission(CommandContext<CommandSourceStack> c, ShipMission.Kind kind, int passengers) throws CommandSyntaxException {
        AeroShip s = ship(c);
        ServerLevel level = c.getSource().getLevel();
        ShipMission m = new ShipMission(kind);
        for (String a : new String[] {"a", "b", "c"}) {
            try {
                m.stops.add(net.minecraft.commands.arguments.coordinates.Vec3Argument.getVec3(c, a));
            } catch (IllegalArgumentException e) {
                // argumento opcional que não veio
            }
        }
        StringBuilder note = new StringBuilder();
        if (kind == ShipMission.Kind.TRADE) m.cargo = ShipTrade.STOCK;
        if (kind != ShipMission.Kind.PATROL && (s.winch == null || s.hook == null)) {
            // Carga e passageiros descem pela corda: instala uma se a nave não tem.
            note.append(" · corda: ").append(ShipRope.install(level, s));
        }
        if (kind == ShipMission.Kind.TRANSPORT) {
            var lwe = dev.aetherfall.lwe.core.LweServer.get().orElseThrow(() -> fail("Living World não está ativo"));
            var sim = lwe.sim().orElseThrow(() -> fail("Living World não está ativo"));
            CivilianBodyRef cap = captainPersona(s);
            if (cap == null) throw fail("A nave precisa de tripulação antes de levar passageiros");
            if (s.maxCrew > 0) {
                int free = Math.max(0, s.maxCrew - s.crew.size());
                if (free == 0) throw fail("A nave " + s.id + " não tem lugar para passageiros (cabem " + s.maxCrew + " pessoas, todas da tripulação)");
                if (passengers > free) note.append(" · só cabem ").append(free).append(" passageiro(s)");
                passengers = Math.min(passengers, free);
            }
            Vec3 at = AeroShips.worldPos(level, s, s.post).orElseThrow(() -> fail("Nave " + s.id + " não está no mundo carregado"));
            for (int i = 0; i < passengers; i++) {
                String name = "Passageiro " + (sim.personas().size() + 1);
                var p = sim.createPersona(name, cap.species(), cap.faction(), dev.aetherfall.lwe.world.DimensionKeys.location(level, at), level.getGameTime());
                if (p.isEmpty()) break;
                s.crew.add(p.get().id());
                m.passengers.add(p.get().id());
            }
            lwe.markDirty();
        }
        // Começa indo para o primeiro ponto (de onde sai a carga ou os passageiros).
        m.leg = 0;
        String rope = ShipRope.cancel(c.getSource().getLevel(), s);
        if (!rope.equals("corda recolhida")) dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: nave {}: missão nova; corda: {}", s.id, rope);
        s.mission = m;
        s.target = m.stops.get(0);
        s.resume = null;
        s.engagedFrom = null;
        s.manualHelm = Float.NaN;
        AeroShips.dirty();
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + " em serviço: " + m.describe() + note), true);
        return 1;
    }

    private record CivilianBodyRef(dev.aetherfall.lwe.sim.id.Key species, java.util.Optional<dev.aetherfall.lwe.sim.id.Key> faction) {}

    private static CivilianBodyRef captainPersona(AeroShip s) {
        var sim = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim).orElse(null);
        if (sim == null) return null;
        for (java.util.UUID id : s.crew) {
            var p = sim.personas().get(id).filter(dev.aetherfall.lwe.sim.persona.Persona::alive).orElse(null);
            if (p != null) return new CivilianBodyRef(p.species(), p.faction());
        }
        return null;
    }

    private static int missionStop(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        s.mission = null;
        s.target = null;
        String rope = ShipRope.cancel(c.getSource().getLevel(), s);
        AeroShips.dirty();
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + " fora de serviço (" + rope + ")"), true);
        return 1;
    }

    private static int escort(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        int lead = IntegerArgumentType.getInteger(c, "lead");
        if (lead == s.id || AeroShips.get(lead).isEmpty()) throw fail("Nave " + lead + " não existe");
        s.escortOf = lead;
        s.resume = null;
        s.manualHelm = Float.NaN;
        AeroShips.dirty();
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + " escoltando a nave " + lead), true);
        return 1;
    }

    private static int goTo(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        Vec3 t = net.minecraft.commands.arguments.coordinates.Vec3Argument.getVec3(c, "pos");
        s.target = t;
        s.resume = null; // ordem nova: esquece a rota guardada de antes de um combate
        s.engagedFrom = null;
        s.manualHelm = Float.NaN;
        AeroShips.dirty();
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ": destino " + fmt(t.x, t.y, t.z) + " (o capitão é quem pilota)"), true);
        return 1;
    }

    /** Câmera para prévias: leva quem executou até um ponto do convés (relativo ao posto do capitão, no referencial da nave), olhando para o timão. */
    private static int view(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        ServerLevel level = c.getSource().getLevel();
        net.minecraft.server.level.ServerPlayer player = c.getSource().getPlayerOrException();
        Vec3 off = net.minecraft.commands.arguments.coordinates.Vec3Argument.getCoordinates(c, "offset").getPosition(c.getSource().withPosition(Vec3.ZERO));
        var body = AeroShips.body(level, s).orElseThrow(() -> fail("Nave " + s.id + " não está no mundo carregado"));
        Vec3 eye = body.logicalPose().transformPosition(new Vec3(s.post.getX() + 0.5 + off.x, s.post.getY() + off.y, s.post.getZ() + 0.5 + off.z));
        Vec3 lo = Vec3.ZERO;
        try {
            lo = net.minecraft.commands.arguments.coordinates.Vec3Argument.getCoordinates(c, "look").getPosition(c.getSource().withPosition(Vec3.ZERO));
        } catch (IllegalArgumentException ignored) {
            // sem "look": olha para o capitão
        }
        Vec3 look = body.logicalPose().transformPosition(new Vec3(s.post.getX() + 0.5 + lo.x, s.post.getY() + 1.0 + lo.y, s.post.getZ() + 0.5 + lo.z));
        Vec3 d = look.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        player.teleportTo(level, eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
        return 1;
    }

    /** Câmera de gravação: acompanha esta nave e a outra, de lado (side 1 ou -1). */
    private static int watch(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        int other = IntegerArgumentType.getInteger(c, "other");
        double side = 1;
        try {
            side = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "side");
        } catch (IllegalArgumentException ignored) {
            // lado padrão
        }
        ShipCamera.watch(c.getSource().getPlayerOrException(), s.id, other, side >= 0 ? 1 : -1);
        c.getSource().sendSuccess(() -> Component.literal("Câmera acompanhando as naves " + s.id + " e " + other), false);
        return 1;
    }

    private static int hold(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        s.target = null;
        s.resume = null; // ordem nova: esquece a rota guardada de antes de um combate
        s.engagedFrom = null;
        s.holdY = Double.NaN;
        AeroShips.dirty();
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ": parar e manter a altitude"), true);
        return 1;
    }

    /** Manda a nave reabastecer agora na vila mais perto da facção da tripulação. */
    private static int supply(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        ServerLevel level = c.getSource().getLevel();
        var body = AeroShips.body(level, s).orElseThrow(() -> fail("Nave " + s.id + " não está no mundo carregado"));
        var sim = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim)
                .orElseThrow(() -> fail("Living World não está ativo"));
        java.util.Optional<dev.aetherfall.lwe.sim.id.Key> faction = java.util.Optional.empty();
        for (java.util.UUID id : s.crew) {
            var p = sim.personas().get(id).filter(dev.aetherfall.lwe.sim.persona.Persona::alive);
            if (p.isPresent()) {
                faction = p.get().faction();
                break;
            }
        }
        var pos = body.logicalPose().position();
        String msg = ShipSupply.order(level, s, sim, faction, new Vec3(pos.x(), pos.y(), pos.z()));
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ": " + msg), true);
        return 1;
    }

    private static int coal(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        s.coal = IntegerArgumentType.getInteger(c, "count");
        AeroShips.dirty();
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ": " + s.coal + " carvões a bordo"), true);
        return 1;
    }

    private static int materials(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        s.repairStock = IntegerArgumentType.getInteger(c, "count");
        AeroShips.dirty();
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ": " + s.repairStock + " de material de reparo a bordo"), true);
        return 1;
    }

    /** Teste do administrador: arranca blocos ao acaso para ver a tripulação consertar. */
    private static int damage(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        int n = ShipRepair.damage(c.getSource().getLevel(), s, IntegerArgumentType.getInteger(c, "count"));
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ": " + n + " blocos arrancados"), true);
        return 1;
    }

    private static int ammo(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        s.ammo = IntegerArgumentType.getInteger(c, "count");
        AeroShips.dirty();
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ": " + s.ammo + " balas de canhão a bordo"), true);
        return 1;
    }

    /** Teste: o artilheiro atira nesse ponto por 30 s (se estiver no arco e no alcance do canhão). */
    private static int fire(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        AeroShip s = ship(c);
        if (s.cannons.isEmpty()) throw fail("Nave " + s.id + " não tem canhão");
        s.fireAt = net.minecraft.commands.arguments.coordinates.Vec3Argument.getVec3(c, "pos");
        s.fireUntil = c.getSource().getLevel().getGameTime() + 600;
        c.getSource().sendSuccess(() -> Component.literal("Nave " + s.id + ": artilheiro mirando em " + fmt(s.fireAt.x, s.fireAt.y, s.fireAt.z)), true);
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
