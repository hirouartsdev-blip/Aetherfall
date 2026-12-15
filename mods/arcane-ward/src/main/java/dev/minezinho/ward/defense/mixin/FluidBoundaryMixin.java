package dev.minezinho.ward.defense.mixin;

import dev.minezinho.ward.defense.WardDefense;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlowingFluid.class)
abstract class FluidBoundaryMixin {
    @Inject(method="spreadTo",at=@At("HEAD"),cancellable=true)
    private void ward$fluid(LevelAccessor accessor,BlockPos target,BlockState block,Direction direction,FluidState fluid,CallbackInfo ci) {
        if (accessor instanceof ServerLevel level && WardDefense.crossesInward(level,Vec3.atCenterOf(target.relative(direction.getOpposite())),Vec3.atCenterOf(target))) ci.cancel();
    }
}
