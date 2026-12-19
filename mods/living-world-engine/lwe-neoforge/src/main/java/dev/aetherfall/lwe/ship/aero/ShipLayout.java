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
public record ShipLayout(@javax.annotation.Nullable String base, java.util.Map<ResourceLocation, ResourceLocation> recolor,
                         List<BlockPos> remove, List<Mount> cannons, @javax.annotation.Nullable BlockPos lookout,
                         @javax.annotation.Nullable Controls controls, @javax.annotation.Nullable HelmControls helmControls, boolean turnAssist,
                         List<Add> add) {
    public record Mount(BlockPos pos, Direction facing) {}
    /** Bloco a mais no modelo (só onde o modelo tem ar): reforço de hélice, leme maior. */
    public record Add(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {}

    /**
     * Nave com timão cujos comandos não são os de sempre ("helm_controls"): qual alavanca de aceleração alimenta o
     * queimador ({@code burner}), qual dá força à hélice ({@code thrust}, por uma transmissão analógica), qual alavanca
     * comum inverte a hélice ({@code reverse}, com o estado "para a frente" em {@code reverseForward}) e onde o
     * capitão fica ({@code captain}), para onde fica a proa no modelo ({@code bow}: "north", "south"...; sem ele, +X) e se
     * o timão precisa de ajuda para virar a nave ({@code turn_assist}), e quantos cabem a bordo ({@code max_crew}; 0 sem
     * limite). Tudo em posições do modelo antes de girar;
     * qualquer um pode faltar.
     */
    public record HelmControls(@javax.annotation.Nullable BlockPos burner, @javax.annotation.Nullable BlockPos thrust,
                               @javax.annotation.Nullable BlockPos reverse, boolean reverseForward,
                               @javax.annotation.Nullable BlockPos captain, @javax.annotation.Nullable Direction bow,
                               boolean turnAssist, int maxCrew) {}

    /**
     * Controles de uma nave sem timão (ex.: a nave Pillager): o capitão fica em {@code post} diante da alavanca
     * {@code helm}; vira puxando {@code turnLeft} ou {@code turnRight} (que invertem as hélices laterais);
     * sobe e desce pelas alavancas de aceleração dos queimadores {@code lift}; anda pela alavanca de aceleração
     * {@code thrust} da hélice principal. {@code turnSign} inverte o lado se o teste mostrar o contrário.
     */
    public record Controls(BlockPos helm, BlockPos post, BlockPos turnLeft, BlockPos turnRight, List<BlockPos> lift,
                           @javax.annotation.Nullable BlockPos thrust, List<BlockPos> engines, @javax.annotation.Nullable BlockPos burner,
                           int turnSign) {}

    static final ShipLayout NONE = new ShipLayout(null, java.util.Map.of(), List.of(), List.of(), null, null, null, false, List.of());

    public static ShipLayout load(MinecraftServer server, String template) {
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
            Controls controls = null;
            if (o.has("controls")) {
                JsonObject c = o.getAsJsonObject("controls");
                List<BlockPos> lift = new ArrayList<>(), engines = new ArrayList<>();
                if (c.has("lift")) for (JsonElement e : c.getAsJsonArray("lift")) lift.add(pos(e.getAsJsonArray()));
                if (c.has("engines")) for (JsonElement e : c.getAsJsonArray("engines")) engines.add(pos(e.getAsJsonArray()));
                controls = new Controls(pos(c.getAsJsonArray("helm")), pos(c.getAsJsonArray("post")),
                        pos(c.getAsJsonArray("turn_left")), pos(c.getAsJsonArray("turn_right")), List.copyOf(lift),
                        c.has("thrust") ? pos(c.getAsJsonArray("thrust")) : null, List.copyOf(engines),
                        c.has("burner") ? pos(c.getAsJsonArray("burner")) : null, c.has("turn_sign") ? c.get("turn_sign").getAsInt() : 1);
            }
            HelmControls helmControls = null;
            if (o.has("helm_controls")) {
                JsonObject c = o.getAsJsonObject("helm_controls");
                helmControls = new HelmControls(c.has("burner") ? pos(c.getAsJsonArray("burner")) : null,
                        c.has("thrust") ? pos(c.getAsJsonArray("thrust")) : null,
                        c.has("reverse") ? pos(c.getAsJsonArray("reverse")) : null,
                        !c.has("reverse_forward") || c.get("reverse_forward").getAsBoolean(),
                        c.has("captain") ? pos(c.getAsJsonArray("captain")) : null,
                        c.has("bow") ? Direction.byName(c.get("bow").getAsString()) : null,
                        c.has("turn_assist") && c.get("turn_assist").getAsBoolean(),
                        c.has("max_crew") ? c.get("max_crew").getAsInt() : 0);
            }
            // Variante de outro modelo: mesmo arquivo de blocos ("base"), com cores trocadas ("recolor": bloco → bloco).
            String base = o.has("base") ? o.get("base").getAsString() : null;
            java.util.Map<ResourceLocation, ResourceLocation> recolor = new java.util.HashMap<>();
            if (o.has("recolor")) for (var e : o.getAsJsonObject("recolor").entrySet())
                recolor.put(ResourceLocation.parse(e.getKey()), ResourceLocation.parse(e.getValue().getAsString()));
            // Blocos a mais ("add": [{"block": "estado", "pos": [[x,y,z], ...]}]); a variante herda os do modelo base.
            List<Add> add = new ArrayList<>();
            if (o.has("add")) for (JsonElement e : o.getAsJsonArray("add")) {
                JsonObject a = e.getAsJsonObject();
                var st = net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(
                        net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), a.get("block").getAsString(), false).blockState();
                for (JsonElement q : a.getAsJsonArray("pos")) add.add(new Add(pos(q.getAsJsonArray()), st));
            } else if (base != null) add.addAll(load(server, base).add());
            return new ShipLayout(base, java.util.Map.copyOf(recolor), List.copyOf(remove), List.copyOf(cannons), lookout, controls, helmControls,
                    o.has("turn_assist") && o.get("turn_assist").getAsBoolean(), List.copyOf(add));
        } catch (Exception e) {
            LivingWorld.LOG.error("Living World: ajuste de nave {} com erro, montando sem ajustes", id, e);
            return NONE;
        }
    }

    private static BlockPos pos(JsonArray a) {
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }
}
