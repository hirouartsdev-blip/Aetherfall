package dev.aetherfall.lwe.client;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiBlockMaterial;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiCustomRenderRegister;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderableBoxGroup;
import com.seibel.distanthorizons.api.objects.math.DhApiVec3d;
import com.seibel.distanthorizons.api.objects.render.DhApiRenderableBox;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.ship.far.FarShips;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Desenha as naves distantes no Distant Horizons, em qualidade de LOD: casco e balão como duas caixas, na cor da
 * facção, giradas só de quarto em quarto de volta (a API do DH não gira caixas). Só é carregada com o DH instalado.
 */
final class FarShipsDh {
    private record Shown(IDhApiRenderableBoxGroup group, int quarter, String template) {}

    private static final Map<Integer, Shown> shown = new HashMap<>();
    private static IDhApiCustomRenderRegister register;

    private FarShipsDh() {}

    static void update(FarShips.Payload p) {
        try {
            if (DhApi.Delayed.worldProxy == null || DhApi.Delayed.customRenderObjectFactory == null) return;
            IDhApiCustomRenderRegister reg = DhApi.Delayed.worldProxy.getSinglePlayerLevel().getRenderRegister();
            if (reg != register) { shown.clear(); register = reg; } // mudou de mundo: os grupos antigos já se foram
            Set<Integer> seen = new HashSet<>();
            for (FarShips.Far f : p.ships()) {
                seen.add(f.id());
                int quarter = Math.floorMod(Math.round(f.yaw() / 90f), 4);
                DhApiVec3d origin = new DhApiVec3d(f.x(), f.y(), f.z());
                Shown s = shown.get(f.id());
                if (s != null && s.quarter == quarter && s.template.equals(f.template())) {
                    s.group.setOriginBlockPos(origin);
                    continue;
                }
                if (s != null) reg.remove(s.group.getId());
                IDhApiRenderableBoxGroup g = DhApi.Delayed.customRenderObjectFactory.createRelativePositionedGroup(
                        LivingWorld.MOD_ID + ":ship_" + f.id(), origin, boxes(f.template(), quarter));
                reg.add(g);
                shown.put(f.id(), new Shown(g, quarter, f.template()));
            }
            for (Integer id : new ArrayList<>(shown.keySet()))
                if (!seen.contains(id)) reg.remove(shown.remove(id).group.getId());
        } catch (Throwable t) {
            LivingWorld.LOG.debug("Living World: naves distantes no DH: {}", t.toString());
        }
    }

    /** Comprimento (proa-popa), largura e altura do casco e do balão, e as cores, por modelo. */
    private static List<DhApiRenderableBox> boxes(String template, int quarter) {
        double len = 24, wid = 8, hull = 6, bal = 11;
        Color balloon = new Color(0x7FB3E6), wood = new Color(0x6B4A2B);
        switch (template) {
            case "airship_pillager" -> balloon = new Color(0x3C3C42);
            case "airship_goblin" -> balloon = new Color(0x5E8A3A);
            case "starter_airship" -> { len = 14; wid = 10; hull = 4; bal = 8; balloon = new Color(0xEDEDED); }
            case "akis_airship" -> { len = 28; wid = 14; hull = 7; bal = 11; balloon = new Color(0xB0302A); }
            default -> {}
        }
        // Proa no rumo da nave: em pé de quarto em quarto (yaw 0 = +Z, 90 = -X); a caixa só troca comprimento e largura.
        boolean alongZ = quarter % 2 == 0;
        double hx = (alongZ ? wid : len) / 2, hz = (alongZ ? len : wid) / 2;
        List<DhApiRenderableBox> l = new ArrayList<>();
        l.add(new DhApiRenderableBox(new DhApiVec3d(-hx * 0.8, -hull, -hz * 0.8), new DhApiVec3d(hx * 0.8, 0, hz * 0.8), wood, EDhApiBlockMaterial.WOOD));
        l.add(new DhApiRenderableBox(new DhApiVec3d(-hx, 1, -hz), new DhApiVec3d(hx, 1 + bal, hz), balloon, EDhApiBlockMaterial.UNKNOWN));
        return l;
    }
}
