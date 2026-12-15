package dev.minezinho.ward;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jetbrains.annotations.Nullable;

public final class WardTotemBlock extends BaseEntityBlock {
    public static final MapCodec<WardTotemBlock> CODEC=simpleCodec(WardTotemBlock::new);
    public static final int HEIGHT=2;
    // Part 2 remains decodable only for existing three-block shrines.
    public static final IntegerProperty PART=IntegerProperty.create("part",0,2);
    public static final BooleanProperty POWERED=BooleanProperty.create("powered");
    private static final ThreadLocal<Boolean> REMOVING=ThreadLocal.withInitial(()->false);
    public WardTotemBlock(Properties properties) { super(properties); registerDefaultState(stateDefinition.any().setValue(PART,0).setValue(POWERED,false)); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(PART,POWERED); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return state.getValue(PART)==0 ? new WardTotemBlockEntity(pos,state) : null; }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext c) {
        return state.getValue(PART)>=HEIGHT ? Shapes.empty() : state.getValue(PART)==1 ? Block.box(1,0,1,15,16,15) : Shapes.block();
    }
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        var level=ctx.getLevel(); var pos=ctx.getClickedPos();
        if(pos.getY()+HEIGHT-1>=level.getMaxBuildHeight()) return null;
        for(int i=1;i<HEIGHT;i++)if(!level.getBlockState(pos.above(i)).canBeReplaced(ctx)) return null;
        if(level instanceof ServerLevel sl && ctx.getPlayer() instanceof ServerPlayer player && !WardService.canPlace(sl,pos,player)) {
            player.displayClientMessage(Component.literal("Totem não permitido: área sobreposta ou limite de totens atingido."),true); return null;
        }
        return defaultBlockState();
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,@Nullable LivingEntity placer,ItemStack stack) {
        super.setPlacedBy(level,pos,state,placer,stack);
        if(level.isClientSide) return;
        if(!(placer instanceof ServerPlayer player)) { level.removeBlock(pos,false); return; }
        for(int i=1;i<HEIGHT;i++) level.setBlock(pos.above(i),defaultBlockState().setValue(PART,i),3);
        WardService.create((ServerLevel)level,pos,player);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
        if(player instanceof ServerPlayer sp) {
            var r=WardService.get(sp.serverLevel()).at(WardBlocks.resolveBase(level,pos));
            if(r!=null) WardNetwork.open(sp,r);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected void onRemove(BlockState old,Level level,BlockPos pos,BlockState next,boolean moving) {
        if(old.getValue(PART)>=HEIGHT) {
            super.onRemove(old,level,pos,next,moving);
            return;
        }
        if(!old.is(next.getBlock()) && !REMOVING.get()) {
            REMOVING.set(true);
            try {
                var base=pos.below(old.getValue(PART));
                if(level instanceof ServerLevel sl) WardService.remove(sl,base);
                for(int i=0;i<3;i++) {
                    var p=base.above(i);
                    if(!p.equals(pos) && level.getBlockState(p).is(this)) level.removeBlock(p,false);
                }
            } finally { REMOVING.set(false); }
        }
        super.onRemove(old,level,pos,next,moving);
    }

    /** Shrinks old placed shrines without drops, loss of owner, ACL or stored mana. */
    public static void removeLegacyCap(ServerLevel level,BlockPos base) {
        BlockPos oldTop=base.above(HEIGHT);
        var state=level.getBlockState(oldTop);
        if(state.is(WardBlocks.TOTEM.get()) && state.getValue(PART)>=HEIGHT) level.removeBlock(oldTop,false);
    }
}
