package dev.minezinho.ward.smoke;

import dev.minezinho.ward.WardCreativeTab;
import dev.minezinho.ward.WardMod;
import dev.minezinho.ward.crystal.ArcaneCrystalClusterBlock;
import dev.minezinho.ward.crystal.ClusterShapeData;
import dev.minezinho.ward.crystal.WardCrystals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.neoforged.neoforge.common.world.BiomeModifiers;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Native server loot/registry/generation checks, excluded from the distributed jar. */
final class ClusterSmokeChecks {
    private static int assertions;
    static int run(ServerLevel level) {
        assertions = 0;
        var clusters = List.of(WardCrystals.SMALL_CLUSTER.get(), WardCrystals.MEDIUM_CLUSTER.get(), WardCrystals.LARGE_CLUSTER.get());
        var ench = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var iron = new ItemStack(Items.IRON_PICKAXE);
        var silk = iron.copy(); silk.enchant(ench.getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        var fortune = iron.copy(); fortune.enchant(ench.getHolderOrThrow(Enchantments.FORTUNE), 3);
        BlockPos pos = new BlockPos(48, -32, 48);
        for (int size = 0; size < 3; size++) {
            var block = clusters.get(size);
            var state = block.defaultBlockState();
            check(state.is(BlockTags.MINEABLE_WITH_PICKAXE) && state.is(BlockTags.NEEDS_IRON_TOOL), "cluster mining tags loaded");
            check(iron.isCorrectToolForDrops(state) && !new ItemStack(Items.STONE_PICKAXE).isCorrectToolForDrops(state), "cluster requires iron or better");
            check(state.getLightEmission() == 6 + size * 3 && !state.hasBlockEntity(), "static cluster emits the correct light without a block entity");
            check(state.getSoundType(level, pos, null).getBreakSound() == SoundEvents.AMETHYST_CLUSTER_BREAK
                    && state.getSoundType(level, pos, null).getHitSound() == SoundEvents.AMETHYST_CLUSTER_HIT, "crystalline break and mining sounds selected");
            check(WardCreativeTab.stacks().stream().anyMatch(stack -> stack.is(block.asItem())), "cluster appears in Arcanum/JEI stack list");
            check(state.rotate(Rotation.CLOCKWISE_90).getValue(ArcaneCrystalClusterBlock.FACING) == Direction.EAST, "cluster rotates consistently with model variants");
            var silkDrops = Block.getDrops(state, level, pos, null, null, silk);
            check(silkDrops.size() == 1 && silkDrops.getFirst().is(block.asItem()), "silk touch preserves this exact size");
            check(Block.getDrops(state, level, pos, null, null, ItemStack.EMPTY).isEmpty(), "bare hands cannot drop shards via loot");
            // ServerPlayerGameMode checks isCorrectToolForDrops before invoking playerDestroy.
            // Direct getDrops deliberately bypasses that gate, as it does for vanilla iron-tier ores.
            int low = new int[]{1, 3, 6}[size], high = new int[]{2, 5, 9}[size];
            boolean whole = false, shards = false, increased = false;
            for (int n = 0; n < 128; n++) {
                for (var tool : List.of(iron, fortune)) {
                    var drops = Block.getDrops(state, level, pos, null, null, tool);
                    check(drops.size() == 1, "cluster yields exactly one loot branch");
                    var drop = drops.getFirst();
                    if (drop.is(WardCrystals.CRYSTAL.get())) {
                        check(size == 2 && drop.getCount() == 1, "only large clusters drop exactly one whole crystal");
                        whole = true;
                    } else {
                        check(drop.is(WardCrystals.SHARD.get()) && drop.getCount() >= low
                                && drop.getCount() <= high + (tool == fortune ? 3 : 0), "fragment count follows size and Fortune limits");
                        shards = true;
                        increased |= tool == fortune && drop.getCount() > high;
                    }
                }
            }
            check(shards && increased && (size < 2 || whole), "all applicable loot branches and Fortune bonus are reachable");
        }
        var configured = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolderOrThrow(
                ResourceKey.create(Registries.CONFIGURED_FEATURE, id("arcane_crystal_clusters"))).value();
        var placed = level.registryAccess().registryOrThrow(Registries.PLACED_FEATURE).getHolderOrThrow(
                ResourceKey.create(Registries.PLACED_FEATURE, id("arcane_crystal_clusters")));
        check(configured.feature() == WardCrystals.CLUSTER_FEATURE.get() && placed.value().feature().value() == configured,
                "configured and placed cave feature decode and bind to the registered implementation");
        var modifier = (BiomeModifiers.AddFeaturesBiomeModifier) level.registryAccess().registryOrThrow(NeoForgeRegistries.Keys.BIOME_MODIFIERS)
                .getHolderOrThrow(ResourceKey.create(NeoForgeRegistries.Keys.BIOME_MODIFIERS, id("add_arcane_crystal_clusters"))).value();
        check(modifier.features().contains(placed) && modifier.step() == GenerationStep.Decoration.UNDERGROUND_DECORATION,
                "biome modifier injects the new cave decoration feature");

        Map<BlockPos, BlockState> original = new LinkedHashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-4, -9, -4), pos.offset(4, 9, 4)))
            original.put(p.immutable(), level.getBlockState(p));
        try {
            boolean[] seen = new boolean[3];
            for (int n = 0; n < 24; n++) {
                for (BlockPos p : original.keySet()) level.setBlock(p, p.getY() <= -33 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                check(configured.place(level, level.getChunkSource().getGenerator(), RandomSource.create(718 + n), pos), "feature places clusters on a dry stone cave floor");
                int count = 0;
                for (BlockPos p : original.keySet()) {
                    var state = level.getBlockState(p);
                    if (state.getBlock() instanceof ArcaneCrystalClusterBlock cluster) {
                        check(cluster.base(p,state).getY() == -32 && state.canSurvive(level, p), "all generated pieces belong to a supported formation");
                        seen[clusters.indexOf(state.getBlock())] = true;
                        if(state.getValue(ArcaneCrystalClusterBlock.PART)==0) count++;
                    }
                }
                check(count > 0 && count <= 4, "each successful feature contains at most four clusters");
            }
            check(seen[0] && seen[1] && seen[2], "all three sizes occur in natural generation");
            for (BlockPos p : original.keySet()) level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
            check(!configured.place(level, level.getChunkSource().getGenerator(), RandomSource.create(12), pos), "feature never carves or replaces solid terrain");
            for (BlockPos p : original.keySet()) level.setBlock(p, p.getY() <= -33 ? Blocks.STONE.defaultBlockState() : Blocks.WATER.defaultBlockState(), 2);
            check(!configured.place(level, level.getChunkSource().getGenerator(), RandomSource.create(12), pos), "feature leaves submerged cave space alone");
            level.setBlock(pos, clusters.get(0).defaultBlockState(), 3);
            level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), 3);
            check(level.getBlockState(pos).isAir(), "removing support removes the cluster");
            verifyLargeFormations(level,pos,original);
        } finally {
            for (var entry : original.entrySet()) level.setBlock(entry.getKey(), entry.getValue(), 2);
        }
        return assertions;
    }
    private static void verifyLargeFormations(ServerLevel level, BlockPos base, Map<BlockPos,BlockState> region) {
        var player=net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.fromString("a5a39d1a-4afe-47c0-bcbd-9df2a2f59921"),"CrystalMiner"));
        var bounds=new net.minecraft.world.phys.AABB(base).inflate(4);
        for(var block:List.of(WardCrystals.SMALL_CLUSTER.get(),WardCrystals.MEDIUM_CLUSTER.get(),WardCrystals.LARGE_CLUSTER.get())) {
            var root=block.defaultBlockState();
            for(int part=0;part<27;part++) {
                if(!ClusterShapeData.used(block.size(),Direction.NORTH,part)) continue;
                for(BlockPos p:region.keySet()) level.setBlock(p,p.getY()<=-33 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(),2);
                level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,bounds).forEach(net.minecraft.world.entity.Entity::discard);
                check(block.placeFormation(level,base,root),"full-size formation fits an empty cave");
                for(int piece=0;piece<27;piece++) if(ClusterShapeData.used(block.size(),Direction.NORTH,piece)) {
                    var target=base.offset(ClusterShapeData.offset(piece));
                    var state=level.getBlockState(target);
                    check(state.is(block) && state.getValue(ArcaneCrystalClusterBlock.PART)==piece && !state.getShape(level,target).isEmpty(),"every visible piece has a selectable cell");
                }
                player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_PICKAXE));
                check(player.gameMode.destroyBlock(base.offset(ClusterShapeData.offset(part))),"native survival mining can break every piece");
                check(region.keySet().stream().noneMatch(p->level.getBlockState(p).is(block)),"mining one piece removes the whole formation");
                var drops=level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,bounds);
                check(drops.size()==1 && (drops.getFirst().getItem().is(WardCrystals.SHARD.get()) || drops.getFirst().getItem().is(WardCrystals.CRYSTAL.get())),"each formation drops one reward branch, without duplicates");
            }
            for(BlockPos p:region.keySet()) level.setBlock(p,p.getY()<=-33 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(),2);
            check(block.placeFormation(level,base,root),"formation placed for support check");
            level.setBlock(base.below(),Blocks.AIR.defaultBlockState(),3);
            check(region.keySet().stream().noneMatch(p->level.getBlockState(p).is(block)),"support loss leaves no floating upper or side pieces");
        }
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,bounds).forEach(net.minecraft.world.entity.Entity::discard);
        level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class,bounds).forEach(net.minecraft.world.entity.Entity::discard);
    }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID, path); }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); assertions++; }
}
