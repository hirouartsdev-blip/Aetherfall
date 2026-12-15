package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.core.LweServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Olha a casa do jogador (em volta da cama/ponto de renascer) quando ele está perto, e guarda uma
 * descrição simples: "uma casa grande de pedra, com muitas janelas e uma horta". Os NPCs usam isso
 * quando comentam da casa dele. Só lê blocos de chunks já carregados, com o jogador ali.
 */
public final class HouseLooks {
    /** De quanto em quanto tempo (ticks) reolha a casa de cada jogador. */
    static final long EVERY = 20L * 60 * 10;

    private HouseLooks() {}

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 200 != 37) return;
        var sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return;
        long now = server.overworld().getGameTime();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            BlockPos bed = p.getRespawnPosition();
            if (bed == null || p.getRespawnDimension() != p.level().dimension()) continue;
            if (p.blockPosition().distSqr(bed) > 16 * 16) continue;
            var prof = sim.data().players().get(p.getUUID());
            if (!prof.house().isEmpty() && now - prof.houseSeen() < EVERY) continue;
            String d = describe((ServerLevel) p.level(), bed);
            if (d != null) sim.data().players().setHouse(p.getUUID(), d, now);
        }
    }

    /** Descreve a construção em volta do ponto; nulo se não parece uma casa. */
    public static String describe(ServerLevel level, BlockPos center) {
        int stone = 0, wood = 0, brick = 0, glass = 0, flowers = 0, farm = 0, light = 0, wool = 0, built = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -10; dx <= 10; dx++) for (int dz = -10; dz <= 10; dz++) for (int dy = -3; dy <= 8; dy++) {
            m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
            if (!level.isLoaded(m)) continue;
            BlockState st = level.getBlockState(m);
            if (st.isAir()) continue;
            String id = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
            if (id.contains("glass")) { glass++; built++; }
            else if (id.contains("brick")) { brick++; built++; }
            else if (id.contains("planks") || id.contains("stripped") || id.endsWith("_stairs") && id.contains("oak")
                    || id.contains("spruce_") || id.contains("birch_") || id.contains("dark_oak_") || id.contains("_door") || id.contains("fence")) { wood++; built++; }
            else if (id.contains("cobble") || id.contains("stone_brick") || id.contains("polished") || id.contains("smooth_stone")
                    || id.contains("_slab") || id.contains("deepslate_tile")) { stone++; built++; }
            else if (id.contains("lantern") || id.contains("torch") || id.contains("lamp") || id.contains("candle")) { light++; built++; }
            else if (id.contains("wool") || id.contains("carpet") || id.contains("bed")) { wool++; built++; }
            else if (id.contains("farmland")) farm++;
            else if (id.contains("tulip") || id.contains("poppy") || id.contains("dandelion") || id.contains("orchid")
                    || id.contains("allium") || id.contains("daisy") || id.contains("cornflower") || id.contains("lily") || id.contains("rose")) flowers++;
        }
        if (built < 30) return null;
        String size = built > 900 ? "uma casa enorme" : built > 400 ? "uma casa grande" : built > 150 ? "uma casa" : "uma casinha";
        String material;
        int max = Math.max(stone, Math.max(wood, brick));
        if (max == brick && brick > 20) material = "de tijolos";
        else if (stone > 20 && wood > 20 && Math.abs(stone - wood) < Math.max(stone, wood) / 2) material = "de pedra e madeira";
        else if (max == stone) material = "de pedra";
        else material = "de madeira";
        List<String> extra = new ArrayList<>();
        if (glass > 20) extra.add("muitas janelas");
        else if (glass > 4) extra.add("janelas de vidro");
        if (farm > 8) extra.add("uma horta");
        if (flowers > 5) extra.add("um jardim florido");
        if (light > 8) extra.add("bem iluminada");
        StringBuilder s = new StringBuilder(size).append(' ').append(material);
        if (!extra.isEmpty()) {
            s.append(", ");
            List<String> with = extra.stream().filter(x -> !x.equals("bem iluminada")).toList();
            if (!with.isEmpty()) {
                s.append("com ");
                for (int i = 0; i < with.size(); i++) {
                    if (i > 0) s.append(i == with.size() - 1 ? " e " : ", ");
                    s.append(with.get(i));
                }
            }
            if (extra.contains("bem iluminada")) s.append(with.isEmpty() ? "" : ", ").append("toda iluminada");
        }
        return s.toString();
    }
}
