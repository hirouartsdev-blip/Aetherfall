package dev.aetherfall.lwe.ship.aero;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

/**
 * Ajustes que o mod faz num modelo de nave ao montar ({@code data/livingworld/ship_layouts/<modelo>.json}):
 * blocos retirados e canhões postos, em posições do modelo antes de girar. O arquivo do modelo não muda.
 */
public record ShipLayout(List<BlockPos> remove, List<Mount> cannons, @javax.annotation.Nullable BlockPos lookout) {
    public record Mount(BlockPos pos, Direction facing) {}

    static final ShipLayout NONE = new ShipLayout(List.of(), List.of(), null);

    static ShipLayout load(MinecraftServer server, String template) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "ship_layouts/" + template + ".json");
        var res = server.getResourceManager().getResource(id);
        if (res.isEmpty()) return NONE;
        try (Reader r = res.get().openAsReader()) {
            JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
            List<BlockPos> remove = new ArrayList<>();
            if (o.has("remove")) for (JsonElement e : o.getAsJsonArray("remove")) remove.add(pos(e.getAsJsonArray()));
            List<Mount> cannons = new ArrayList<>();
            if (o.has("cannons")) for (JsonElement e : o.getAsJsonArray("cannons")) {
                JsonObject c = e.getAsJsonObject();
                Direction f = Direction.byName(c.get("facing").getAsString());
                if (f == null || f.getAxis().isVertical()) throw new IllegalArgumentException("direção inválida: " + c.get("facing"));
                cannons.add(new Mount(pos(c.getAsJsonArray("pos")), f));
            }
            BlockPos lookout = o.has("lookout") ? pos(o.getAsJsonArray("lookout")) : null;
            return new ShipLayout(List.copyOf(remove), List.copyOf(cannons), lookout);
        } catch (Exception e) {
            LivingWorld.LOG.error("Living World: ajuste de nave {} com erro, montando sem ajustes", id, e);
            return NONE;
        }
    }

    private static BlockPos pos(JsonArray a) {
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }
}
