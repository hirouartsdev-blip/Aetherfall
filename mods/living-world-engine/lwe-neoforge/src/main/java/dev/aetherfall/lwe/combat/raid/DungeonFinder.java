package dev.aetherfall.lwe.combat.raid;

import dev.aetherfall.lwe.core.LweConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Acha masmorras perto da vila (Dungeon Crawl, {@code dungeoncrawl:dungeon}, e as outras da configuração
 * {@code combat.adventureStructures}). Só olha pedaços já carregados (nunca carrega chunk). Para cada uma: a caixa, os
 * spawners que já estão carregados e a entrada (o meio da peça mais alta, na altura do chão: a escada que desce).
 */
public final class DungeonFinder {
    private DungeonFinder() {}

    public static List<DungeonRaid.Target> near(ServerLevel level, UUID settlement, BlockPos center, int radius) {
        Set<ResourceLocation> wanted = new HashSet<>();
        for (String s : LweConfig.ADVENTURE_STRUCTURES.get()) {
            ResourceLocation id = ResourceLocation.tryParse(s);
            if (id != null) wanted.add(id);
        }
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<DungeonRaid.Target> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int r = radius >> 4;
        for (int cx = (center.getX() >> 4) - r; cx <= (center.getX() >> 4) + r; cx++)
            for (int cz = (center.getZ() >> 4) - r; cz <= (center.getZ() >> 4) + r; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                for (var e : level.getChunk(cx, cz).getAllStarts().entrySet()) {
                    StructureStart start = e.getValue();
                    if (start == null || !start.isValid()) continue;
                    ResourceLocation id = reg.getKey(e.getKey());
                    if (id == null || !wanted.contains(id)) continue;
                    BoundingBox box = start.getBoundingBox();
                    String key = id + "@" + box.minX() + "," + box.minY() + "," + box.minZ();
                    if (!seen.add(key)) continue;
                    out.add(new DungeonRaid.Target(key, settlement, level.dimension(), box, spawners(level, box), List.of(entrance(level, start))));
                }
            }
        out.sort(java.util.Comparator.comparingDouble(t -> t.bounds().getCenter().distSqr(center)));
        return out;
    }

    /** Entrada: o meio da peça mais alta, no chão (no Dungeon Crawl, a construção de cima com a escada que desce). */
    static BlockPos entrance(ServerLevel level, StructureStart start) {
        StructurePiece top = null;
        for (StructurePiece p : start.getPieces())
            if (top == null || p.getBoundingBox().maxY() > top.getBoundingBox().maxY()) top = p;
        BlockPos c = top == null ? start.getBoundingBox().getCenter() : top.getBoundingBox().getCenter();
        int y = level.hasChunkAt(c) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()) : c.getY();
        return new BlockPos(c.getX(), y, c.getZ());
    }

    /** Spawners dentro da caixa, nos pedaços carregados. */
    static List<BlockPos> spawners(ServerLevel level, BoundingBox box) {
        List<BlockPos> out = new ArrayList<>();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values())
                    if (be instanceof SpawnerBlockEntity && box.isInside(be.getBlockPos())) out.add(be.getBlockPos().immutable());
            }
        return out;
    }
}
