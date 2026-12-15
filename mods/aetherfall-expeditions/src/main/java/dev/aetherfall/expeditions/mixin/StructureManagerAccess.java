package dev.aetherfall.expeditions.mixin;
import net.minecraft.world.level.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(StructureManager.class)
public interface StructureManagerAccess { @Accessor("level") LevelAccessor expedition$level(); }
