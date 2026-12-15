package dev.minezinho.ward.crystal;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Static formation split into selectable, lit cells; mining any cell yields one root reward. */
public final class ArcaneCrystalClusterBlock extends DropExperienceBlock {
    public static final MapCodec<ArcaneCrystalClusterBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(0, 2).fieldOf("size").forGetter(block -> block.size),
            propertiesCodec()).apply(instance, ArcaneCrystalClusterBlock::new));
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 26);
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);
    private final int size;

    public ArcaneCrystalClusterBlock(int size, BlockBehaviour.Properties properties) {
        super(UniformInt.of(2 + size, 4 + size * 2), properties);
        this.size = size;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, 0));
    }

    public int size() { return size; }
    public BlockPos base(BlockPos pos, BlockState state) { return pos.subtract(ClusterShapeData.offset(state.getValue(PART))); }
    @Override public MapCodec<ArcaneCrystalClusterBlock> codec() { return CODEC; }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ClusterShapeData.shape(size, state.getValue(FACING), state.getValue(PART));
    }

    public boolean hasSpace(LevelReader level, BlockPos base, Direction facing) {
        for (int part=0;part<27;part++) {
            if (!ClusterShapeData.used(size,facing,part)) continue;
            BlockPos target=base.offset(ClusterShapeData.offset(part));
            if (target.getY()<level.getMinBuildHeight() || target.getY()>=level.getMaxBuildHeight()) return false;
            var existing=level.getBlockState(target);
            if (part==0 && existing.is(this) && existing.getValue(PART)==0) continue;
            if (!existing.canBeReplaced() || !existing.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    /** Placement and cave generation use the same complete formation. */
    public boolean placeFormation(LevelAccessor level, BlockPos base, BlockState root) {
        Direction facing=root.getValue(FACING);
        if (!hasSpace(level,base,facing) || !level.getBlockState(base.below()).isFaceSturdy(level,base.below(),Direction.UP)) return false;
        for(int part=0;part<27;part++) if(ClusterShapeData.used(size,facing,part))
            level.setBlock(base.offset(ClusterShapeData.offset(part)),root.setValue(PART,part),Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        return true;
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide) placeFormation(level,pos,state);
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos root=base(pos,state);
        if (!level.getBlockState(root.below()).isFaceSturdy(level,root.below(),Direction.UP)) return false;
        if(state.getValue(PART)==0) return true;
        var anchor=level.getBlockState(root);
        return anchor.is(this) && anchor.getValue(PART)==0 && anchor.getValue(FACING)==state.getValue(FACING);
    }

    @Override protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
                                               LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return !state.canSurvive(level,pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state,direction,neighbor,level,pos,neighborPos);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing=context.getHorizontalDirection().getOpposite();
        return hasSpace(context.getLevel(),context.getClickedPos(),facing) ? defaultBlockState().setValue(FACING,facing) : null;
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if(!state.is(replacement.getBlock()) && !REMOVING.get()) {
            REMOVING.set(true);
            try {
                BlockPos root=base(pos,state);
                Direction facing=state.getValue(FACING);
                for(int part=0;part<27;part++) {
                    if(!ClusterShapeData.used(size,facing,part)) continue;
                    BlockPos target=root.offset(ClusterShapeData.offset(part));
                    if(target.equals(pos)) continue;
                    var found=level.getBlockState(target);
                    if(found.is(this) && found.getValue(PART)==part && found.getValue(FACING)==facing)
                        level.setBlock(target,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            } finally { REMOVING.set(false); }
        }
        super.onRemove(state,level,pos,replacement,moving);
    }

    @Override public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state, BlockEntity entity, ItemStack tool) {
        // Native harvesting/tool checks precede this callback. Redirect once to root loot.
        super.playerDestroy(level,player,base(pos,state),state.setValue(PART,0),null,tool);
    }

    @Override public int getExpDrop(BlockState state, LevelAccessor level, BlockPos pos, BlockEntity entity,
                                    net.minecraft.world.entity.Entity breaker, ItemStack tool) {
        return state.getValue(PART)==0 && tool.isCorrectToolForDrops(state)
                ? super.getExpDrop(state,level,pos,entity,breaker,tool) : 0;
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        int part=ClusterShapeData.partFor(ClusterShapeData.offset(state.getValue(PART)).rotate(rotation));
        return state.setValue(FACING,rotation.rotate(state.getValue(FACING))).setValue(PART,part);
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        var offset=ClusterShapeData.offset(state.getValue(PART));
        offset=new BlockPos(mirror==Mirror.FRONT_BACK ? -offset.getX() : offset.getX(),offset.getY(),
                mirror==Mirror.LEFT_RIGHT ? -offset.getZ() : offset.getZ());
        return state.setValue(FACING,mirror.mirror(state.getValue(FACING))).setValue(PART,ClusterShapeData.partFor(offset));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING,PART); }

    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if(state.getValue(PART)!=0 || random.nextInt(7)!=0) return;
        level.addParticle(ParticleTypes.END_ROD,pos.getX()+.5+(random.nextDouble()-.5)*.15,
                pos.getY()+ClusterShapeData.height(size)+.035,pos.getZ()+.5+(random.nextDouble()-.5)*.15,
                (random.nextDouble()-.5)*.006,.006,(random.nextDouble()-.5)*.006);
    }
}
