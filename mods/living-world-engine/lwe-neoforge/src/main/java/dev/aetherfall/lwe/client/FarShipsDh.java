package dev.aetherfall.lwe.client;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiBlockMaterial;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiCustomRenderRegister;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderableBoxGroup;
import com.seibel.distanthorizons.api.objects.math.DhApiVec3d;
import com.seibel.distanthorizons.api.objects.render.DhApiRenderableBox;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.ship.far.FarShapes;
import dev.aetherfall.lwe.ship.far.FarShips;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Desenha as naves distantes no Distant Horizons com a forma de verdade do modelo (FarShapes): os blocos da nave
 * girados no rumo dela e juntados em caixas. O detalhe cai com a distância, como o resto do DH: bloco a bloco perto,
 * células de 2 blocos a meia distância e de 4 no horizonte. Entre um pacote e outro (2 s) a nave desliza em vez de
 * pular. Sem a forma (servidor antigo), duas caixas. Só é carregada com o DH instalado.
 */
final class FarShipsDh {
    /** Distâncias (blocos) em que o detalhe muda: abaixo da primeira, bloco a bloco; acima da segunda, 4 blocos. */
    static final double NEAR_DETAIL = 384, MID_DETAIL = 1024;
    private static final long GLIDE_NS = 2_100_000_000L;

    private static final class Shown {
        IDhApiRenderableBoxGroup group;
        String template;
        int cell, yawStep;
        boolean real;
        Vec3 from, to;
        long t0;
    }

    private static final Map<Integer, Shown> shown = new HashMap<>();
    private static final Map<String, FarShapes.Shape> shapes = new HashMap<>();
    private static IDhApiCustomRenderRegister register;

    private FarShipsDh() {}

    static void shape(FarShapes.Shape s) {
        shapes.put(s.template(), s);
        // Naves desse modelo que estavam em caixa simples ganham a forma no próximo pacote.
        for (Shown sh : shown.values()) if (sh.template.equals(s.template())) sh.cell = -1;
    }

    static void update(FarShips.Payload p) {
        try {
            if (DhApi.Delayed.worldProxy == null || DhApi.Delayed.customRenderObjectFactory == null) return;
            IDhApiCustomRenderRegister reg = DhApi.Delayed.worldProxy.getSinglePlayerLevel().getRenderRegister();
            if (reg != register) { shown.clear(); register = reg; } // mudou de mundo: os grupos antigos já se foram
            Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            long now = System.nanoTime();
            Set<Integer> seen = new HashSet<>();
            for (FarShips.Far f : p.ships()) {
                seen.add(f.id());
                Vec3 pos = new Vec3(f.x(), f.y(), f.z());
                double dist = Math.hypot(pos.x - cam.x, pos.z - cam.z);
                int cell = dist < NEAR_DETAIL ? 1 : dist < MID_DETAIL ? 2 : 4;
                int stepDeg = cell == 1 ? 5 : cell == 2 ? 10 : 22;
                int yawStep = Math.floorMod(Math.round(f.yaw() / stepDeg), 360 / stepDeg) * stepDeg;
                FarShapes.Shape shape = shapes.get(f.template());
                Shown s = shown.get(f.id());
                if (s == null) {
                    s = new Shown();
                    s.template = f.template();
                    s.from = s.to = pos;
                    s.t0 = now;
                    s.cell = -1;
                    Shown me = s;
                    s.group = DhApi.Delayed.customRenderObjectFactory.createRelativePositionedGroup(
                            LivingWorld.MOD_ID + ":ship_" + f.id(), vec(pos), new ArrayList<>());
                    s.group.setPreRenderFunc(param -> glide(me));
                    reg.add(s.group);
                    shown.put(f.id(), s);
                } else {
                    // Desliza do ponto onde está agora até o novo (sem tranco se o pacote atrasar).
                    s.from = at(s, now);
                    s.to = pos;
                    s.t0 = now;
                    // Salto grande (nave voltou do mundo, teleporte): vai direto.
                    if (s.from.distanceTo(pos) > 200) s.from = pos;
                }
                boolean real = shape != null;
                if (s.cell != cell || s.yawStep != yawStep || s.real != real || !s.template.equals(f.template())) {
                    s.cell = cell; s.yawStep = yawStep; s.real = real; s.template = f.template();
                    List<DhApiRenderableBox> boxes = real ? build(shape, Math.toRadians(yawStep), cell) : simple(f.template(), yawStep);
                    s.group.clear();
                    s.group.addAll(boxes);
                    s.group.triggerBoxChange();
                }
            }
            for (Integer id : new ArrayList<>(shown.keySet()))
                if (!seen.contains(id)) reg.remove(shown.remove(id).group.getId());
        } catch (Throwable t) {
            LivingWorld.LOG.debug("Living World: naves distantes no DH: {}", t.toString());
        }
    }

    private static Vec3 at(Shown s, long now) {
        double k = Math.min(1, Math.max(0, (now - s.t0) / (double) GLIDE_NS));
        return s.from.lerp(s.to, k);
    }

    private static void glide(Shown s) {
        try {
            s.group.setOriginBlockPos(vec(at(s, System.nanoTime())));
        } catch (Throwable ignored) {
        }
    }

    private static DhApiVec3d vec(Vec3 v) { return new DhApiVec3d(v.x, v.y, v.z); }

    /**
     * Gira os blocos da forma no rumo (yaw em radianos; 0 = proa para +Z), amostra numa grade de {@code cell} blocos
     * e junta células vizinhas da mesma cor em caixas.
     */
    static List<DhApiRenderableBox> build(FarShapes.Shape shape, double yaw, int cell) {
        // Blocos da forma por posição (quadro da proa).
        Map<Long, FarShapes.Voxel> vox = new HashMap<>();
        int maxR = 0, y0 = Integer.MAX_VALUE, y1 = Integer.MIN_VALUE;
        for (FarShapes.Voxel v : shape.voxels()) {
            vox.put(key(v.x(), v.y(), v.z()), v);
            maxR = Math.max(maxR, (int) Math.ceil(Math.hypot(v.x() + 0.5 - shape.ox(), v.z() + 0.5 - shape.oz())) + 1);
            y0 = Math.min(y0, v.y());
            y1 = Math.max(y1, v.y());
        }
        double cos = Math.cos(yaw), sin = Math.sin(yaw);
        // Grade em volta da origem: x e z de -maxR a maxR, y da base ao topo (relativo à origem).
        double base = y0 - shape.oy(), top = y1 + 1 - shape.oy();
        int gx0 = (int) Math.floor(-maxR / (double) cell), gx1 = (int) Math.ceil(maxR / (double) cell);
        int gy0 = (int) Math.floor(base / cell), gy1 = (int) Math.ceil(top / cell);
        int nx = gx1 - gx0, ny = gy1 - gy0, nz = nx;
        int[][][] grid = new int[nx][ny][nz];
        int samples = cell * cell * cell, need = cell == 1 ? 1 : Math.max(1, samples / 4);
        Map<Integer, Integer> count = new HashMap<>();
        for (int i = 0; i < nx; i++)
            for (int j = 0; j < ny; j++)
                for (int k = 0; k < nz; k++) {
                    count.clear();
                    int hits = 0;
                    for (int a = 0; a < cell; a++)
                        for (int b = 0; b < cell; b++)
                            for (int c = 0; c < cell; c++) {
                                double wx = (gx0 + i) * cell + a + 0.5, wy = (gy0 + j) * cell + b + 0.5, wz = (gx0 + k) * cell + c + 0.5;
                                // Mundo (relativo à origem) para o quadro da proa: giro inverso.
                                double bx = wx * cos + wz * sin, bz = -wx * sin + wz * cos;
                                FarShapes.Voxel v = vox.get(key((int) Math.floor(bx + shape.ox()), (int) Math.floor(wy + shape.oy()),
                                        (int) Math.floor(bz + shape.oz())));
                                if (v == null) continue;
                                hits++;
                                count.merge((v.rgb() << 3) | (v.material() & 7), 1, Integer::sum);
                            }
                    if (hits < need) continue;
                    int best = 0, bn = -1;
                    for (var e : count.entrySet()) if (e.getValue() > bn) { bn = e.getValue(); best = e.getKey(); }
                    grid[i][j][k] = best + 1;
                }
        // Caixas gulosas: estende em x, depois em z, depois em y, enquanto a cor for a mesma.
        List<DhApiRenderableBox> out = new ArrayList<>();
        boolean[][][] used = new boolean[nx][ny][nz];
        for (int j = 0; j < ny; j++)
            for (int k = 0; k < nz; k++)
                for (int i = 0; i < nx; i++) {
                    int g = grid[i][j][k];
                    if (g == 0 || used[i][j][k]) continue;
                    int i1 = i;
                    while (i1 + 1 < nx && grid[i1 + 1][j][k] == g && !used[i1 + 1][j][k]) i1++;
                    int k1 = k;
                    grow:
                    while (k1 + 1 < nz) {
                        for (int x = i; x <= i1; x++) if (grid[x][j][k1 + 1] != g || used[x][j][k1 + 1]) break grow;
                        k1++;
                    }
                    int j1 = j;
                    up:
                    while (j1 + 1 < ny) {
                        for (int x = i; x <= i1; x++)
                            for (int z = k; z <= k1; z++) if (grid[x][j1 + 1][z] != g || used[x][j1 + 1][z]) break up;
                        j1++;
                    }
                    for (int x = i; x <= i1; x++) for (int y = j; y <= j1; y++) for (int z = k; z <= k1; z++) used[x][y][z] = true;
                    int v = g - 1;
                    out.add(new DhApiRenderableBox(
                            new DhApiVec3d((gx0 + i) * cell, (gy0 + j) * cell, (gx0 + k) * cell),
                            new DhApiVec3d((gx0 + i1 + 1) * cell, (gy0 + j1 + 1) * cell, (gx0 + k1 + 1) * cell),
                            new Color(v >>> 3), material(v & 7)));
                }
        return out;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0xFFFF) << 32) | ((long) (y & 0xFFFF) << 16) | (z & 0xFFFF);
    }

    private static EDhApiBlockMaterial material(int m) {
        return switch (m) {
            case 1 -> EDhApiBlockMaterial.WOOD;
            case 2 -> EDhApiBlockMaterial.METAL;
            case 3 -> EDhApiBlockMaterial.STONE;
            case 4 -> EDhApiBlockMaterial.ILLUMINATED;
            default -> EDhApiBlockMaterial.UNKNOWN;
        };
    }

    /** Sem a forma (servidor sem ela): casco e balão como duas caixas, de quarto em quarto de volta. */
    private static List<DhApiRenderableBox> simple(String template, int yawDeg) {
        double len = 24, wid = 8, hull = 6, bal = 11;
        Color balloon = new Color(0x7FB3E6), wood = new Color(0x6B4A2B);
        switch (template) {
            case "airship_pillager" -> balloon = new Color(0x3C3C42);
            case "airship_goblin" -> balloon = new Color(0x5E8A3A);
            case "starter_airship" -> { len = 14; wid = 10; hull = 4; bal = 8; balloon = new Color(0xEDEDED); }
            case "akis_airship" -> { len = 28; wid = 14; hull = 7; bal = 11; balloon = new Color(0xB0302A); }
            default -> {}
        }
        boolean alongZ = Math.floorMod(Math.round(yawDeg / 90f), 2) == 0;
        double hx = (alongZ ? wid : len) / 2, hz = (alongZ ? len : wid) / 2;
        List<DhApiRenderableBox> l = new ArrayList<>();
        l.add(new DhApiRenderableBox(new DhApiVec3d(-hx * 0.8, -hull, -hz * 0.8), new DhApiVec3d(hx * 0.8, 0, hz * 0.8), wood, EDhApiBlockMaterial.WOOD));
        l.add(new DhApiRenderableBox(new DhApiVec3d(-hx, 1, -hz), new DhApiVec3d(hx, 1 + bal, hz), balloon, EDhApiBlockMaterial.UNKNOWN));
        return l;
    }
}
