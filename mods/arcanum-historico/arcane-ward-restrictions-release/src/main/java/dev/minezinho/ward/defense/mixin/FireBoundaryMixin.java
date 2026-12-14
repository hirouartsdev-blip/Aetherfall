package dev.minezinho.ward.defense.mixin;

import dev.minezinho.ward.defense.WardDefense;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.Level;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FireBlock.class)
abstract class FireBoundaryMixin {
    @Inject(method="tick",at=@At("HEAD"))
    private void ward$source(BlockState state,ServerLevel level,BlockPos pos,RandomSource random,CallbackInfo ci) { WardDefense.pushBlockSource(pos); }
    @Inject(method="tick",at=@At("RETURN"))
    private void ward$clear(BlockState state,ServerLevel level,BlockPos pos,RandomSource random,CallbackInfo ci) { WardDefense.popBlockSource(); }

    // checkBurnOut calls onCaughtFire before its setBlock; a protected TNT must
    // not prime and spawn an explosive even if the later block write is denied.
    @Inject(method="checkBurnOut",at=@At("HEAD"),cancellable=true)
    private void ward$burn(Level level,BlockPos target,int chance,RandomSource random,int age,Direction face,CallbackInfo ci) {
        if (level instanceof ServerLevel server && WardDefense.denyContextBlockChange(server,target)) ci.cancel();
    }
}
