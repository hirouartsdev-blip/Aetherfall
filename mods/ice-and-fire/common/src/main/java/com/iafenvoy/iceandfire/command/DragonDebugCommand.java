package com.iafenvoy.iceandfire.command;

import com.iafenvoy.iceandfire.data.DragonType;
import com.iafenvoy.iceandfire.entity.AmphithereEntity;
import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.entity.DragonEggEntity;
import com.iafenvoy.iceandfire.entity.StymphalianBirdEntity;
import com.iafenvoy.iceandfire.entity.ai.HiroDragonEcologyManager;
import com.iafenvoy.iceandfire.entity.ai.HiroMineralResonance;
import com.iafenvoy.iceandfire.registry.IafBlocks;
import com.iafenvoy.iceandfire.registry.IafDragonTypes;
import com.iafenvoy.iceandfire.registry.IafEntities;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;

import java.util.Comparator;
import java.util.List;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class DragonDebugCommand {
    private DragonDebugCommand() {}

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal("iaf_dragon_debug")
                .requires(source -> source.hasPermissionLevel(2))
                .then(literal("help").executes(ctx -> help(ctx.getSource())))
                .then(literal("status").executes(ctx -> status(ctx.getSource())))
                .then(literal("ecology_status").executes(ctx -> ecologyStatus(ctx.getSource())))
                .then(literal("sky").executes(ctx -> sky(ctx.getSource(), 250))
                        .then(argument("y", IntegerArgumentType.integer(80, 400)).executes(ctx -> sky(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "y")))))
                .then(literal("sleep").then(literal("on").executes(ctx -> sleep(ctx.getSource(), true))).then(literal("off").executes(ctx -> sleep(ctx.getSource(), false))))
                .then(literal("nest_here").then(literal("mother").executes(ctx -> nestHere(ctx.getSource(), true))).then(literal("father").executes(ctx -> nestHere(ctx.getSource(), false))))
                .then(literal("pair_here").then(literal("fire").executes(ctx -> pairHere(ctx.getSource(), IafDragonTypes.FIRE))).then(literal("ice").executes(ctx -> pairHere(ctx.getSource(), IafDragonTypes.ICE))).then(literal("lightning").executes(ctx -> pairHere(ctx.getSource(), IafDragonTypes.LIGHTNING))))
                .then(literal("flyby").then(literal("fire").executes(ctx -> flyby(ctx.getSource(), IafDragonTypes.FIRE))).then(literal("ice").executes(ctx -> flyby(ctx.getSource(), IafDragonTypes.ICE))).then(literal("lightning").executes(ctx -> flyby(ctx.getSource(), IafDragonTypes.LIGHTNING))))
                .then(literal("migration_pair").then(literal("fire").executes(ctx -> migrationPair(ctx.getSource(), IafDragonTypes.FIRE))).then(literal("ice").executes(ctx -> migrationPair(ctx.getSource(), IafDragonTypes.ICE))).then(literal("lightning").executes(ctx -> migrationPair(ctx.getSource(), IafDragonTypes.LIGHTNING))))
                .then(literal("flock").then(literal("fire").executes(ctx -> flock(ctx.getSource(), IafDragonTypes.FIRE))).then(literal("ice").executes(ctx -> flock(ctx.getSource(), IafDragonTypes.ICE))).then(literal("lightning").executes(ctx -> flock(ctx.getSource(), IafDragonTypes.LIGHTNING))))
                .then(literal("young_raid").then(literal("fire").executes(ctx -> youngRaid(ctx.getSource(), IafDragonTypes.FIRE))).then(literal("ice").executes(ctx -> youngRaid(ctx.getSource(), IafDragonTypes.ICE))).then(literal("lightning").executes(ctx -> youngRaid(ctx.getSource(), IafDragonTypes.LIGHTNING))))
                .then(literal("young_raid_small").then(literal("fire").executes(ctx -> youngRaidStage(ctx.getSource(), IafDragonTypes.FIRE, 2))).then(literal("ice").executes(ctx -> youngRaidStage(ctx.getSource(), IafDragonTypes.ICE, 2))).then(literal("lightning").executes(ctx -> youngRaidStage(ctx.getSource(), IafDragonTypes.LIGHTNING, 2))))
                .then(literal("young_raid_big").then(literal("fire").executes(ctx -> youngRaidStage(ctx.getSource(), IafDragonTypes.FIRE, 3))).then(literal("ice").executes(ctx -> youngRaidStage(ctx.getSource(), IafDragonTypes.ICE, 3))).then(literal("lightning").executes(ctx -> youngRaidStage(ctx.getSource(), IafDragonTypes.LIGHTNING, 3))))
                .then(literal("egg_stolen").executes(ctx -> eggStolen(ctx.getSource())))
                .then(literal("carry_nearest_sheep").executes(ctx -> carryNearestSheep(ctx.getSource())))
                .then(literal("drop_prey").executes(ctx -> dropPrey(ctx.getSource())))
                .then(literal("hoard_scan").executes(ctx -> hoardScan(ctx.getSource())))
                .then(literal("hoard_attack").then(literal("fire").executes(ctx -> hoardAttack(ctx.getSource(), IafDragonTypes.FIRE))).then(literal("ice").executes(ctx -> hoardAttack(ctx.getSource(), IafDragonTypes.ICE))).then(literal("lightning").executes(ctx -> hoardAttack(ctx.getSource(), IafDragonTypes.LIGHTNING))))
                .then(literal("gorgon_hoard").executes(ctx -> gorgonHoard(ctx.getSource())))
                .then(literal("home_here").executes(ctx -> homeHere(ctx.getSource())))
                .then(literal("tamed").then(literal("off").executes(ctx -> tamedMode(ctx.getSource(), HiroDragonEcologyManager.TAMED_NORMAL))).then(literal("patrol").executes(ctx -> tamedMode(ctx.getSource(), HiroDragonEcologyManager.TAMED_HOME_PATROL))).then(literal("gift").executes(ctx -> tamedMode(ctx.getSource(), HiroDragonEcologyManager.TAMED_GIFT_HUNT))))
                .then(literal("spawn_air_target").then(literal("amphithere").executes(ctx -> spawnAirTarget(ctx.getSource(), "amphithere"))).then(literal("stymphalian").executes(ctx -> spawnAirTarget(ctx.getSource(), "stymphalian"))).then(literal("hippogryph").executes(ctx -> spawnAirTarget(ctx.getSource(), "hippogryph"))).then(literal("phantom").executes(ctx -> spawnAirTarget(ctx.getSource(), "phantom"))))
                .then(literal("spawn_creature")
                        .then(literal("hippogryph").executes(ctx -> spawnCreature(ctx.getSource(), "hippogryph")))
                        .then(literal("amphithere").executes(ctx -> spawnCreature(ctx.getSource(), "amphithere")))
                        .then(literal("stymphalian").executes(ctx -> spawnCreature(ctx.getSource(), "stymphalian")))
                        .then(literal("hippocampus").executes(ctx -> spawnCreature(ctx.getSource(), "hippocampus")))
                        .then(literal("sea_serpent").executes(ctx -> spawnCreature(ctx.getSource(), "sea_serpent")))
                        .then(literal("siren").executes(ctx -> spawnCreature(ctx.getSource(), "siren")))
                        .then(literal("gorgon").executes(ctx -> spawnCreature(ctx.getSource(), "gorgon")))
                        .then(literal("pixie").executes(ctx -> spawnCreature(ctx.getSource(), "pixie"))))
                .then(literal("chase_nearest").executes(ctx -> chaseNearest(ctx.getSource())))
                .then(literal("clear_target").executes(ctx -> clearTarget(ctx.getSource()))));
    }

    private static int help(ServerCommandSource source) {
        source.sendFeedback(() -> Text.literal("/iaf_dragon_debug status | ecology_status | sky [y] | sleep <on/off> | nest_here <mother/father> | pair_here <fire/ice/lightning> | flyby | migration_pair | flock | young_raid/young_raid_small/young_raid_big | spawn_creature | egg_stolen | carry_nearest_sheep | drop_prey | hoard_scan | hoard_attack | gorgon_hoard | home_here | tamed <off/patrol/gift> | spawn_air_target | chase_nearest | clear_target"), false);
        return 1;
    }

    private static int status(ServerCommandSource source) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        String nest = dragon.hasImmersiveNest() ? dragon.immersiveNestPos.toShortString() + (dragon.immersiveNestMother ? " mãe" : " pai") : "sem ninho";
        LivingEntity target = dragon.getTarget();
        source.sendFeedback(() -> Text.literal("Dragão: tipo=" + dragon.dragonType.name()
                + " sexo=" + (dragon.isMale() ? "macho" : "femea")
                + " stage=" + dragon.getDragonStage()
                + " domado=" + dragon.isTamed()
                + " modo=" + dragon.hiroEcologyMode
                + " tamedMode=" + dragon.hiroTamedMode
                + " voando=" + dragon.isFlying()
                + " dormindo=" + dragon.isSleeping()
                + " ninho=" + nest
                + " eggMissing=" + dragon.immersiveEggMissingTicks
                + " rage=" + dragon.immersiveNestRageTicks
                + " carregando=" + (dragon.getHiroCarriedPrey() == null ? "nada" : dragon.getHiroCarriedPrey().getType().toString())
                + " alvo=" + (target == null ? "nenhum" : target.getType().toString())).formatted(Formatting.GOLD), false);
        return 1;
    }

    private static int ecologyStatus(ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        int score = HiroMineralResonance.scorePlayerInventory(player);
        source.sendFeedback(() -> Text.literal("Ressonância do inventário: " + score + " (" + HiroMineralResonance.levelName(score) + "). Ferro/cobre/ouro não contam.").formatted(Formatting.AQUA), false);
        return 1;
    }

    private static int sky(ServerCommandSource source, int y) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        Vec3d look = Vec3d.fromPolar(source.getRotation()).normalize();
        Vec3d ahead = source.getPosition().add(look.multiply(180.0D));
        Vec3d target = new Vec3d(ahead.x, y, ahead.z);
        dragon.setHiroFlyTarget(target, 20 * 60, HiroDragonEcologyManager.MODE_FLYBY);
        return ok(source, "Dragão enviado para rota alta Y=" + y + ".");
    }

    private static int sleep(ServerCommandSource source, boolean sleeping) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        dragon.setSleeping(sleeping);
        if (sleeping) { dragon.setFlying(false); dragon.setHovering(false); dragon.getNavigation().stop(); dragon.setTarget(null); }
        return ok(source, "Sono do dragão: " + sleeping);
    }

    private static int nestHere(ServerCommandSource source, boolean mother) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        BlockPos center = BlockPos.ofFloored(source.getPosition()).down();
        buildBurnedCircleNest(source.getWorld(), center, 7);
        dragon.setImmersiveNest(center, null, mother);
        return ok(source, "Ninho definido em " + center.toShortString() + ".");
    }

    private static int pairHere(ServerCommandSource source, DragonType type) {
        ServerWorld world = source.getWorld();
        Vec3d pos = source.getPosition();
        BlockPos nest = BlockPos.ofFloored(pos).down();
        buildBurnedCircleNest(world, nest, 7);
        DragonBaseEntity female = HiroDragonEcologyManager.spawnDragon(world, type, pos.add(-8, 2, 0), 4, false);
        DragonBaseEntity male = HiroDragonEcologyManager.spawnDragon(world, type, pos.add(10, 14, 8), 4, true);
        if (female != null && male != null) {
            female.setImmersiveNest(nest, male, true);
            male.setImmersiveNest(nest, female, false);
            DragonEggEntity egg = female.createEgg();
            if (egg != null) {
                egg.refreshPositionAndAngles(nest.getX() + 0.5, nest.getY() + 1.0, nest.getZ() + 0.5, 0, 0);
                world.spawnEntity(egg);
            }
        }
        return ok(source, "Casal criado com ninho e ovo.");
    }

    private static int flyby(ServerCommandSource source, DragonType type) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        HiroDragonEcologyManager.spawnFlybyNearPlayer(source.getPlayerOrThrow(), type, false);
        return ok(source, "Flyby criado.");
    }

    private static int migrationPair(ServerCommandSource source, DragonType type) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        HiroDragonEcologyManager.spawnMigrationPairNearPlayer(source.getPlayerOrThrow(), type);
        return ok(source, "Casal migratório criado em lados opostos.");
    }

    private static int flock(ServerCommandSource source, DragonType type) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        HiroDragonEcologyManager.spawnFlockNearPlayer(source.getPlayerOrThrow(), type);
        return ok(source, "Bando com ancião criado.");
    }

    private static int youngRaid(ServerCommandSource source, DragonType type) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        boolean ok = HiroDragonEcologyManager.trySpawnYoungRaidNearPlayer(source.getPlayerOrThrow(), type, true);
        return ok ? ok(source, "Raid jovem criada. Agora mistura juvenis pequenos e adolescentes. Precisa ter ovelha exposta perto.") : fail(source, "Não achei ovelha exposta perto.");
    }

    private static int youngRaidStage(ServerCommandSource source, DragonType type, int stage) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        boolean ok = HiroDragonEcologyManager.trySpawnYoungRaidNearPlayer(source.getPlayerOrThrow(), type, stage, true);
        return ok ? ok(source, "Raid jovem criada com Stage " + stage + ".") : fail(source, "Não achei ovelha exposta perto.");
    }

    private static int eggStolen(ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        PlayerEntity player = source.getPlayerOrThrow();
        DragonEggEntity egg = nearestEggForNest(source, dragon);
        if (egg != null) {
            ItemStack stack = new ItemStack(egg.getEggType().getEggItem());
            if (!player.getInventory().insertStack(stack)) player.dropItem(stack, false);
            egg.discard();
        }
        dragon.markImmersiveEggStolen(player);
        return ok(source, "Roubo de ovo simulado.");
    }

    private static int carryNearestSheep(ServerCommandSource source) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        AnimalEntity animal = dragon.getWorld().getEntitiesByClass(AnimalEntity.class, dragon.getBoundingBox().expand(48, 32, 48), a -> a.isAlive() && a.getCustomName() == null).stream().findFirst().orElse(null);
        if (animal == null) return fail(source, "Nenhum animal por perto.");
        dragon.startCarryingHiroPrey(animal);
        return ok(source, "Dragão agarrou animal vivo.");
    }

    private static int dropPrey(ServerCommandSource source) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        dragon.releaseHiroCarriedPrey(true);
        return ok(source, "Presa solta com queda protegida.");
    }

    private static int hoardScan(ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        BlockPos pos = source.getPlayerOrThrow().getBlockPos().down();
        BlockPos chest = findNearestChest(source.getWorld(), source.getPlayerOrThrow().getBlockPos(), 8);
        if (chest != null) pos = chest;
        int score = HiroDragonEcologyManager.scanHoard(source.getWorld(), pos, true);
        final BlockPos finalPos = pos;
        source.sendFeedback(() -> Text.literal("Baú/bloco em " + finalPos.toShortString() + " -> ressonância " + score + " (" + HiroMineralResonance.levelName(score) + ")").formatted(Formatting.AQUA), false);
        return 1;
    }

    private static int hoardAttack(ServerCommandSource source, DragonType type) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        BlockPos chest = findNearestChest(source.getWorld(), source.getPlayerOrThrow().getBlockPos(), 12);
        if (chest == null) return fail(source, "Nenhum baú perto.");
        DragonBaseEntity dragon = HiroDragonEcologyManager.spawnHoardAttack(source.getWorld(), chest, type);
        return dragon == null ? fail(source, "Baú não tem ressonância suficiente para ataque.") : ok(source, "Dragão enviado para destruir/roubar baú rico.");
    }

    private static int gorgonHoard(ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        BlockPos chest = findNearestChest(source.getWorld(), source.getPlayerOrThrow().getBlockPos(), 16);
        if (chest == null) return fail(source, "Nenhum baú perto.");
        HiroDragonEcologyManager.spawnGorgonNearHoard(source.getWorld(), chest);
        return ok(source, "Górgona atraída pela fortuna.");
    }

    private static int homeHere(ServerCommandSource source) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        dragon.hiroHomePatrolCenter = BlockPos.ofFloored(source.getPosition());
        dragon.homePos = new com.iafenvoy.iceandfire.entity.util.HomePosition(dragon.hiroHomePatrolCenter, dragon.getWorld());
        dragon.hasHomePosition = true;
        return ok(source, "Casa/patrulha do dragão definida aqui.");
    }

    private static int tamedMode(ServerCommandSource source, int mode) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        dragon.hiroTamedMode = mode;
        if (dragon.hiroHomePatrolCenter == null) dragon.hiroHomePatrolCenter = dragon.getBlockPos();
        return ok(source, "Modo domado definido: " + mode + " (0 off, 1 patrulha, 2 presente).");
    }

    private static int spawnAirTarget(ServerCommandSource source, String type) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        ServerWorld world = source.getWorld();
        Vec3d pos = source.getPosition().add(0, 35, 0);
        LivingEntity target;
        switch (type) {
            case "amphithere" -> { AmphithereEntity e = IafEntities.AMPHITHERE.get().create(world); if (e == null) return fail(source, "Falha ao criar amphithere."); e.setFlying(true); target = e; }
            case "stymphalian" -> { StymphalianBirdEntity e = IafEntities.STYMPHALIAN_BIRD.get().create(world); if (e == null) return fail(source, "Falha ao criar stymphalian."); target = e; }
            case "hippogryph" -> { com.iafenvoy.iceandfire.entity.HippogryphEntity e = IafEntities.HIPPOGRYPH.get().create(world); if (e == null) return fail(source, "Falha ao criar hippogryph."); e.setFlying(true); target = e; }
            default -> { PhantomEntity e = EntityType.PHANTOM.create(world); if (e == null) return fail(source, "Falha ao criar phantom."); target = e; }
        }
        target.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0, 0);
        world.spawnEntity(target);
        dragon.setTarget(target);
        dragon.setFlying(true);
        return ok(source, "Alvo aéreo criado.");
    }


    private static int spawnCreature(ServerCommandSource source, String type) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerWorld world = source.getWorld();
        Vec3d pos = source.getPlayerOrThrow().getPos().add(0, 2, 0);
        Entity entity;
        switch (type) {
            case "hippogryph" -> entity = IafEntities.HIPPOGRYPH.get().create(world);
            case "amphithere" -> entity = IafEntities.AMPHITHERE.get().create(world);
            case "stymphalian" -> entity = IafEntities.STYMPHALIAN_BIRD.get().create(world);
            case "hippocampus" -> entity = IafEntities.HIPPOCAMPUS.get().create(world);
            case "sea_serpent" -> entity = IafEntities.SEA_SERPENT.get().create(world);
            case "siren" -> entity = IafEntities.SIREN.get().create(world);
            case "gorgon" -> entity = IafEntities.GORGON.get().create(world);
            case "pixie" -> entity = IafEntities.PIXIE.get().create(world);
            default -> entity = null;
        }
        if (entity == null) return fail(source, "Falha ao criar criatura: " + type);
        entity.refreshPositionAndAngles(pos.x, pos.y, pos.z, source.getRotation().y, 0);
        world.spawnEntity(entity);
        if (entity instanceof com.iafenvoy.iceandfire.entity.HippogryphEntity h) { h.setHovering(true); }
        if (entity instanceof AmphithereEntity a) { a.setFlying(true); }
        if (entity instanceof StymphalianBirdEntity s) { s.setFlying(true); }
        return ok(source, "Criatura criada para teste: " + type);
    }

    private static int chaseNearest(ServerCommandSource source) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        LivingEntity target = source.getWorld().getEntitiesByClass(LivingEntity.class, dragon.getBoundingBox().expand(80, 80, 80), e -> e != dragon && e.isAlive()).stream().min(Comparator.comparingDouble(dragon::squaredDistanceTo)).orElse(null);
        if (target == null) return fail(source, "Nenhum alvo vivo por perto.");
        dragon.setTarget(target);
        dragon.setFlying(true);
        return ok(source, "Dragão perseguindo alvo mais próximo.");
    }

    private static int clearTarget(ServerCommandSource source) {
        DragonBaseEntity dragon = nearestDragon(source);
        if (dragon == null) return fail(source, "Nenhum dragão por perto.");
        dragon.setTarget(null);
        dragon.hiroTargetUuid = null;
        dragon.hiroEcologyMode = "";
        dragon.hiroHoardTargetPos = null;
        dragon.immersiveNestRageTicks = 0;
        dragon.immersiveEggMissingTicks = 0;
        dragon.releaseHiroCarriedPrey(true);
        return ok(source, "Alvos e estados limpos.");
    }

    private static DragonBaseEntity nearestDragon(ServerCommandSource source) {
        Vec3d pos = source.getPosition();
        return source.getWorld().getEntitiesByClass(DragonBaseEntity.class, new Box(pos.x - 96, pos.y - 96, pos.z - 96, pos.x + 96, pos.y + 96, pos.z + 96), DragonBaseEntity::isAlive).stream().min(Comparator.comparingDouble(d -> d.squaredDistanceTo(pos))).orElse(null);
    }

    private static DragonEggEntity nearestEggForNest(ServerCommandSource source, DragonBaseEntity dragon) {
        Vec3d center = dragon.hasImmersiveNest() ? Vec3d.ofCenter(dragon.immersiveNestPos) : source.getPosition();
        return source.getWorld().getEntitiesByClass(DragonEggEntity.class, new Box(center.x - 16, center.y - 10, center.z - 16, center.x + 16, center.y + 10, center.z + 16), DragonEggEntity::isAlive).stream().findFirst().orElse(null);
    }

    private static BlockPos findNearestChest(ServerWorld world, BlockPos center, int radius) {
        BlockPos best = null;
        int bestScore = -1;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.iterate(center.add(-radius, -radius, -radius), center.add(radius, radius, radius))) {
            if (!(world.getBlockState(pos).getBlock() instanceof net.minecraft.block.AbstractChestBlock)) continue;
            int score = HiroDragonEcologyManager.scanHoard(world, pos, false);
            double d = pos.getSquaredDistance(center.getX(), center.getY(), center.getZ());
            // Debug commands should target the richest nearby chest first, not merely the nearest half of a double chest.
            if (score > bestScore || (score == bestScore && d < bestDist)) {
                bestScore = score;
                bestDist = d;
                best = pos.toImmutable();
            }
        }
        return best;
    }

    private static void buildBurnedCircleNest(ServerWorld world, BlockPos center, int radius) {
        BlockState nest = IafBlocks.NEST.get().getDefaultState();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            if (x * x + z * z > radius * radius) continue;
            BlockPos pos = center.add(x, 0, z);
            BlockState state = world.getBlockState(pos);
            if (state.isAir() || state.isOf(Blocks.BEDROCK) || state.isOf(Blocks.BARRIER)) continue;
            if (state.isReplaceable() || state.isIn(BlockTags.DIRT) || state.getHardness(world, pos) < 5F || state.getHardness(world, pos) >= 0F) world.setBlockState(pos, nest);
            if (world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING) && (Math.abs(x) == radius || Math.abs(z) == radius) && world.isAir(pos.up())) world.setBlockState(pos.up(), Blocks.FIRE.getDefaultState());
        }
    }

    private static int ok(ServerCommandSource source, String message) {
        source.sendFeedback(() -> Text.literal(message).formatted(Formatting.GREEN), false);
        return 1;
    }

    private static int fail(ServerCommandSource source, String message) {
        source.sendFeedback(() -> Text.literal(message).formatted(Formatting.RED), false);
        return 0;
    }
}
