package dev.minezinho.ward;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public final class WardTotemBlockEntity extends BlockEntity {
    private boolean powered;
    public WardTotemBlockEntity(BlockPos pos,BlockState state) { super(WardBlocks.TOTEM_ENTITY.get(),pos,state); }
    public boolean isPowered() { return powered; }
    public void setPowered(boolean value) {
        boolean changed=powered!=value;
        powered=value;
        if(level!=null && !level.isClientSide && getBlockState().getValue(WardTotemBlock.POWERED)!=value)
            level.setBlock(worldPosition,getBlockState().setValue(WardTotemBlock.POWERED,value),3);
        if(changed) {
            setChanged();
            if(level!=null) level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);
        }
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider provider) { super.saveAdditional(tag,provider); tag.putBoolean("powered",powered); }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider provider) { super.loadAdditional(tag,provider); powered=tag.getBoolean("powered"); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider provider) { return saveWithoutMetadata(provider); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
