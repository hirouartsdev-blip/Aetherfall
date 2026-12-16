package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.build.WallOutline;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** A linha da muralha segue as casas (torta, curva), fecha o anel e deixa todas as casas dentro. */
class WallOutlineTest {
    static void print(WallOutline.Result r, List<WallOutline.Rect> rects) {
        java.util.Set<Long> wall = new java.util.HashSet<>();
        for (int[] c : r.loop()) wall.add(WallOutline.key(c[0], c[1]));
        StringBuilder sb = new StringBuilder();
        for (int z = r.minZ(); z <= r.maxZ(); z++) {
            for (int x = r.minX(); x <= r.maxX(); x++) {
                int fx = x, fz = z;
                boolean house = rects.stream().anyMatch(h -> fx >= h.x() && fx < h.x() + h.w() && fz >= h.z() && fz < h.z() + h.d());
                sb.append(wall.contains(WallOutline.key(x, z)) ? '#' : house ? 'H' : r.isInside(x, z) ? '.' : ' ');
            }
            sb.append('\n');
        }
        System.out.println(sb);
    }

    @Test
    void theWallHugsTheHousesAndCloses() {
        // Uma vila espalhada: três casas perto da praça e uma mais longe, para o lado.
        List<WallOutline.Rect> rects = List.of(new WallOutline.Rect(-14, -6, 7, 7), new WallOutline.Rect(4, -12, 9, 7),
                new WallOutline.Rect(-6, 8, 7, 9), new WallOutline.Rect(22, 6, 7, 7));
        WallOutline.Result r = WallOutline.of(rects, 0, 0, 8, 8, 12);
        print(r, rects);
        List<int[]> loop = r.loop();
        assertTrue(loop.size() > 40, "anel com " + loop.size());
        // Fecha: o último encosta no primeiro, e cada passo é 1 bloco para um lado.
        for (int i = 0; i < loop.size(); i++) {
            int[] a = loop.get(i), b = loop.get((i + 1) % loop.size());
            assertEquals(1, Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]), "passo " + i + " de " + loop.size());
        }
        // Todas as casas dentro, com folga.
        for (WallOutline.Rect h : rects)
            for (int x = h.x() - 2; x < h.x() + h.w() + 2; x++) for (int z = h.z() - 2; z < h.z() + h.d() + 2; z++)
                assertTrue(r.isInside(x, z), "casa em " + h + " fora em " + x + "," + z);
        // Não é o retângulo: a área é bem menor que a caixa em volta.
        long box = (long) (r.maxX() - r.minX()) * (r.maxZ() - r.minZ());
        assertTrue(r.inside().size() < box * 0.9, "segue as casas: " + r.inside().size() + " de " + box);
    }
}
