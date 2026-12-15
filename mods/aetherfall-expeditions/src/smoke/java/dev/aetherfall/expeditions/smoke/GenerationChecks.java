package dev.aetherfall.expeditions.smoke;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
public final class GenerationChecks {
    public static void run(ExpeditionSmoke test,MinecraftServer server)throws Exception{
        var level=server.overworld();var gen=level.getChunkSource().getGenerator();var structures=server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var method=ChunkGenerator.class.getDeclaredMethod("tryGenerateStructure",StructureSet.StructureSelectionEntry.class,StructureManager.class,RegistryAccess.class,RandomState.class,StructureTemplateManager.class,long.class,ChunkAccess.class,ChunkPos.class,SectionPos.class);method.setAccessible(true);
        var chunk=new ChunkPos(300,300);var access=level.getChunk(chunk.x,chunk.z,net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_STARTS);
        var dungeon=new StructureSet.StructureSelectionEntry(structures.getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE,ResourceLocation.parse("dungeoncrawl:dungeon"))),1);
        boolean denied=(boolean)method.invoke(gen,dungeon,level.structureManager(),server.registryAccess(),level.getChunkSource().randomState(),level.getStructureManager(),72819L,access,chunk,SectionPos.of(chunk,0));
        test.check(!denied,"Future mod dungeon generation is suppressed in the Overworld");
        var village=new StructureSet.StructureSelectionEntry(structures.getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE,ResourceLocation.parse("minecraft:village_plains"))),1);
        boolean generated=(boolean)method.invoke(gen,village,level.structureManager(),server.registryAccess(),level.getChunkSource().randomState(),level.getStructureManager(),72819L,access,chunk,SectionPos.of(chunk,0));
        test.check(generated,"Native vanilla village generation still succeeds");
    }
}
