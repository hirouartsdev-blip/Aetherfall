package dev.aetherfall.expeditions.mixin;
import dev.aetherfall.expeditions.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(ChunkGenerator.class)
public class StructureGenerationMixin {
    @Inject(method="tryGenerateStructure",at=@At("HEAD"),cancellable=true)
    private void expedition$future(StructureSet.StructureSelectionEntry entry,StructureManager manager,RegistryAccess registry,RandomState random,StructureTemplateManager templates,long seed,ChunkAccess chunk,ChunkPos pos,SectionPos section,CallbackInfoReturnable<Boolean> cir){
        var accessor=((StructureManagerAccess)manager).expedition$level();
        var level=accessor instanceof ServerLevel l?l:accessor instanceof WorldGenRegion r?r.getLevel():null;
        if(level==null||!level.dimension().equals(Level.OVERWORLD))return;
        var id=registry.registryOrThrow(Registries.STRUCTURE).getKey(entry.structure().value());
        if(id!=null&&!id.getNamespace().equals("minecraft") && (ExpeditionConfig.STRUCTURES.get().contains(id.toString())||ExpeditionConfig.SUPPRESS.get().contains(id.toString())))cir.setReturnValue(false);
    }
}
